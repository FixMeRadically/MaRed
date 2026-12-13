package com.fixmer.mared.technology.world;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;

/** Datapack layout with reusable vanilla structure templates and inventory-gated phases. */
record StoryAssembly(List<Piece> pieces, List<Item> milestones, String revision) {
    private static final int MAX_PARTS = 32;
    private static final int MAX_SPAN = 160;
    private static final int MAX_PIECE_SIDE = 48;
    private static final int MAX_BLOCKS = 32_000;
    private static final int MAX_MILESTONES = 7;
    private static final Set<String> IGNORED_BLOCKS = Set.of("minecraft:air", "minecraft:cave_air", "minecraft:void_air",
        "minecraft:structure_void", "minecraft:structure_block");

    static StoryAssembly load(ServerLevel level, ResourceLocation id) {
        var path = id.withPrefix("story_assemblies/").withSuffix(".json");
        var layout = level.getServer().getResourceManager().getResource(path);
        var specifications = new ArrayList<Specification>();
        var milestones = new ArrayList<Item>();
        try {
            if (layout.isEmpty()) {
                specifications.add(new Specification(id, BlockPos.ZERO, Rotation.NONE, false, 2));
                milestones.add(Items.TORCH);
            } else {
                try (var stream = layout.get().open()) {
                    byte[] content = stream.readNBytes(65_537);
                    if (content.length > 65_536) throw new IllegalArgumentException("Assembly layout exceeds 64 KiB");
                    JsonObject root = JsonParser.parseString(new String(content, StandardCharsets.UTF_8)).getAsJsonObject();
                    var parts = root.getAsJsonArray("pieces");
                    var phases = root.getAsJsonArray("phase_items");
                    if (parts == null || parts.isEmpty() || parts.size() > MAX_PARTS || phases == null || phases.size() > MAX_MILESTONES) {
                        throw new IllegalArgumentException("Assembly needs 1–32 pieces and up to 7 phase items");
                    }
                    for (JsonElement element : phases) {
                        ResourceLocation itemId = ResourceLocation.parse(element.getAsString());
                        Item item = BuiltInRegistries.ITEM.getOptional(itemId)
                            .orElseThrow(() -> new IllegalArgumentException("Unknown phase item: " + itemId));
                        if (item == Items.AIR) throw new IllegalArgumentException("A phase item cannot be air");
                        milestones.add(item);
                    }
                    for (JsonElement element : parts) {
                        JsonObject piece = element.getAsJsonObject();
                        ResourceLocation template = ResourceLocation.parse(piece.get("template").getAsString());
                        int x = integer(piece, "x", 0), y = integer(piece, "y", 0), z = integer(piece, "z", 0);
                        int phase = integer(piece, "phase", milestones.isEmpty() ? 1 : 2);
                        Rotation rotation = switch (integer(piece, "rotation", 0)) {
                            case 0 -> Rotation.NONE;
                            case 90 -> Rotation.CLOCKWISE_90;
                            case 180 -> Rotation.CLOCKWISE_180;
                            case 270 -> Rotation.COUNTERCLOCKWISE_90;
                            default -> throw new IllegalArgumentException("Piece rotation must be 0, 90, 180 or 270");
                        };
                        String anchor = piece.has("anchor") ? piece.get("anchor").getAsString() : "shared";
                        if (!anchor.equals("terrain") && !anchor.equals("shared")) throw new IllegalArgumentException("Unknown anchor: " + anchor);
                        if (x < 0 || x >= MAX_SPAN || z < 0 || z >= MAX_SPAN || y < 0 || y > 8 || phase < 1 || phase > milestones.size() + 1) {
                            throw new IllegalArgumentException("Piece offset or phase out of range: " + template);
                        }
                        specifications.add(new Specification(template, new BlockPos(x, y, z), rotation, anchor.equals("terrain"), phase));
                    }
                }
            }
        } catch (IOException | RuntimeException invalid) {
            throw new IllegalArgumentException("Invalid assembly " + id + ": " + invalid.getMessage(), invalid);
        }
        var pieces = new ArrayList<Piece>();
        var occupiedColumns = new HashSet<BlockPos>();
        var revision = com.google.common.hash.Hashing.sha256().newHasher();
        revision.putUnencodedChars(milestones.stream().map(BuiltInRegistries.ITEM::getKey).toList().toString());
        int blocks = 0;
        for (Specification specification : specifications) {
            Piece piece = piece(level, specification, revision);
            if ((blocks += piece.points().size() + piece.floors().size()) > MAX_BLOCKS) {
                throw new IllegalArgumentException("Assembly exceeds " + MAX_BLOCKS + " blocks");
            }
            var size = piece.template().getSize(piece.specification().rotation());
            if (specification.offset().getX() + size.getX() > MAX_SPAN || specification.offset().getZ() + size.getZ() > MAX_SPAN) {
                throw new IllegalArgumentException("Assembly footprint exceeds " + MAX_SPAN + " blocks per side");
            }
            for (BlockPos floor : piece.floors()) {
                if (!occupiedColumns.add(piece.pivot(0, 0, 0).offset(floor).atY(0))) {
                    throw new IllegalArgumentException("Two pieces share a foundation column: " + specification.template());
                }
            }
            pieces.add(piece);
        }
        return new StoryAssembly(List.copyOf(pieces), List.copyOf(milestones), revision.hash().toString());
    }

    private static int integer(JsonObject object, String key, int fallback) {
        if (!object.has(key)) return fallback;
        return object.get(key).getAsBigDecimal().intValueExact();
    }

    private static Piece piece(ServerLevel level, Specification specification, com.google.common.hash.Hasher revision) {
        ResourceLocation id = specification.template();
        var template = level.getStructureManager().get(id)
            .orElseThrow(() -> new IllegalArgumentException("Structure template missing: " + id));
        var size = template.getSize();
        if (size.getX() < 1 || size.getY() < 1 || size.getZ() < 1
            || size.getX() > MAX_PIECE_SIDE || size.getY() > MAX_PIECE_SIDE || size.getZ() > MAX_PIECE_SIDE) {
            throw new IllegalArgumentException("Piece must fit in 48 × 48 × 48: " + id);
        }
        CompoundTag tag = template.save(new CompoundTag());
        var rows = tag.getList("blocks", Tag.TAG_COMPOUND);
        if (rows.size() > MAX_BLOCKS || !tag.getList("entities", Tag.TAG_COMPOUND).isEmpty() || tag.contains("palettes")) {
            throw new IllegalArgumentException("Piece requires one palette and no embedded entities: " + id);
        }
        revision.putUnencodedChars(specification.toString()).putUnencodedChars(tag.toString());
        var palette = tag.getList("palette", Tag.TAG_COMPOUND);
        var floors = new HashSet<BlockPos>();
        var upper = new ArrayList<BlockPos>();
        var options = new StructurePlaceSettings().setRotation(specification.rotation());
        for (Tag row : rows) {
            CompoundTag block = (CompoundTag) row;
            int state = block.getInt("state");
            if (state < 0 || state >= palette.size()) throw new IllegalArgumentException("Invalid block palette index: " + id);
            if (IGNORED_BLOCKS.contains(palette.getCompound(state).getString("Name"))) continue;
            var coordinates = block.getList("pos", Tag.TAG_INT);
            if (coordinates.size() != 3) throw new IllegalArgumentException("Invalid block position: " + id);
            BlockPos point = new BlockPos(coordinates.getInt(0), coordinates.getInt(1), coordinates.getInt(2));
            if (point.getX() < 0 || point.getY() < 0 || point.getZ() < 0
                || point.getX() >= size.getX() || point.getY() >= size.getY() || point.getZ() >= size.getZ()) {
                throw new IllegalArgumentException("Block outside declared template dimensions: " + id);
            }
            BlockPos transformed = StructureTemplate.calculateRelativePosition(options, point);
            if (transformed.getY() == 0) floors.add(transformed);
            else upper.add(transformed);
        }
        if (floors.isEmpty() || upper.stream().anyMatch(point -> !floors.contains(point.atY(0)))) {
            throw new IllegalArgumentException("Each building column needs a foundation block at local Y=0: " + id);
        }
        return new Piece(specification, template, Set.copyOf(floors), List.copyOf(upper));
    }

    int phases() {
        return milestones.size() + 1;
    }

    record Specification(ResourceLocation template, BlockPos offset, Rotation rotation, boolean terrainAnchor, int phase) {}

    record Piece(Specification specification, StructureTemplate template, Set<BlockPos> floors, List<BlockPos> points) {
        BlockPos pivot(int siteX, int floorY, int siteZ) {
            var offset = specification.offset();
            return template.getZeroPositionWithTransform(new BlockPos(siteX + offset.getX(), floorY, siteZ + offset.getZ()),
                Mirror.NONE, specification.rotation());
        }
    }
}
