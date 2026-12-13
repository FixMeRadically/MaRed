package com.fixmer.mared.technology.world;

import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.templatesystem.BlockIgnoreProcessor;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

final class StoryCity extends SavedData {
    static final ResourceLocation DEFAULT = ResourceLocation.fromNamespaceAndPath("mared", "crossroads");
    private static final SavedData.Factory<StoryCity> FACTORY = new SavedData.Factory<>(StoryCity::new, StoryCity::read);
    private static final int FOUNDATION = 1;
    private static final int SUPPORT_DEPTH = 12;
    private static final int MAX_CHUNK_PHASE_BLOCKS = 4096;
    private static final int MAX_ARCHIVED_SITES = 16;
    private static final BlockIgnoreProcessor IGNORE = new BlockIgnoreProcessor(List.of(Blocks.AIR, Blocks.CAVE_AIR,
        Blocks.VOID_AIR, Blocks.STRUCTURE_VOID, Blocks.STRUCTURE_BLOCK));
    private static DeferredHolder<AttachmentType<?>, AttachmentType<String>> chunkPhase;

    private Plan plan;
    private int unlocked = FOUNDATION;
    private final Set<Long> completed = new HashSet<>();
    private final Set<Long> blocked = new HashSet<>();
    private final Map<Long, Integer> lastPlaced = new HashMap<>();
    private final List<ArchivedSite> archive = new ArrayList<>();
    private boolean paused;
    private StoryAssembly assembly;
    private Map<ChunkPos, List<Section>> sections = Map.of();
    private int nextCandidate;
    private long nextPlacement;
    private String problem = "";

    static void register(DeferredRegister<AttachmentType<?>> types) {
        chunkPhase = types.register("story_city_phase", () -> AttachmentType.builder(() -> "").serialize(Codec.STRING).build());
    }

    static StoryCity get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(FACTORY, "mared_story_city");
    }

    static boolean active(ServerLevel level) {
        return level.dimension() == Level.OVERWORLD && level.getChunkSource().getGenerator() instanceof SplitSeedChunkGenerator;
    }

    private static StoryCity read(CompoundTag tag, HolderLookup.Provider lookups) {
        StoryCity result = new StoryCity();
        for (Tag row : tag.getList("archive", Tag.TAG_COMPOUND)) {
            if (result.archive.size() >= MAX_ARCHIVED_SITES) break;
            CompoundTag site = (CompoundTag) row;
            var chunks = new HashSet<Long>();
            for (long pos : site.getLongArray("chunks")) chunks.add(pos);
            var markers = new ArrayList<SavedWorldScanner.Marker>();
            for (Tag column : site.getList("markers", Tag.TAG_COMPOUND)) {
                var marker = (CompoundTag) column;
                markers.add(new SavedWorldScanner.Marker(marker.getString("id"), marker.getInt("x"), marker.getInt("z"), marker.getString("status")));
            }
            result.archive.add(new ArchivedSite(Set.copyOf(chunks), List.copyOf(markers)));
        }
        ResourceLocation id = ResourceLocation.tryParse(tag.getString("template"));
        if (id != null && tag.hasUUID("id") && tag.contains("origin", Tag.TAG_LONG)) {
            result.plan = new Plan(id, tag.getUUID("id"), BlockPos.of(tag.getLong("origin")), tag.getIntArray("floors"), tag.getString("revision"));
            result.unlocked = Math.clamp(tag.getInt("unlocked"), FOUNDATION, 8);
            result.paused = tag.getBoolean("paused");
            for (long chunk : tag.getLongArray("complete")) result.completed.add(chunk);
            for (long chunk : tag.getLongArray("blocked")) result.blocked.add(chunk);
            var placed = tag.getList("placed", Tag.TAG_COMPOUND);
            for (Tag row : placed) {
                CompoundTag chunk = (CompoundTag) row;
                result.lastPlaced.put(chunk.getLong("pos"), chunk.getInt("phase"));
            }
        }
        return result;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider lookups) {
        if (plan != null) {
            tag.putString("template", plan.template().toString());
            tag.putUUID("id", plan.id());
            tag.putLong("origin", plan.origin().asLong());
            tag.putIntArray("floors", plan.floors());
            tag.putString("revision", plan.revision());
            tag.putInt("unlocked", unlocked);
            tag.putBoolean("paused", paused);
            tag.putLongArray("complete", completed.stream().mapToLong(Long::longValue).toArray());
            tag.putLongArray("blocked", blocked.stream().mapToLong(Long::longValue).toArray());
            var placed = new ListTag();
            lastPlaced.forEach((pos, phase) -> {
                var row = new CompoundTag();
                row.putLong("pos", pos);
                row.putInt("phase", phase);
                placed.add(row);
            });
            tag.put("placed", placed);
        }
        var old = new ListTag();
        for (ArchivedSite site : archive) {
            var row = new CompoundTag();
            row.putLongArray("chunks", site.chunks().stream().mapToLong(Long::longValue).toArray());
            var markers = new ListTag();
            for (var marker : site.markers()) {
                var column = new CompoundTag();
                column.putString("id", marker.id());
                column.putInt("x", marker.x());
                column.putInt("z", marker.z());
                column.putString("status", marker.status());
                markers.add(column);
            }
            row.put("markers", markers);
            old.add(row);
        }
        tag.put("archive", old);
        return tag;
    }

    Plan plan() {
        return plan;
    }

    String status() {
        if (plan == null) return "searching";
        if (!problem.isEmpty()) return problem;
        if (!blocked.isEmpty()) return "blocked (" + blocked.size() + ")";
        if (!sections.isEmpty() && completed.size() == sections.size()) return "complete";
        if (assembly == null) return "loading";
        String phase = "phase " + unlocked + "/" + assembly.phases();
        if (unlocked < assembly.phases()) phase += " · " + new ItemStack(assembly.milestones().get(unlocked - 1)).getHoverName().getString();
        return (paused ? "paused · " : "") + phase + " · " + completed.size() + "/" + sections.size() + " chunks complete";
    }

    List<SavedWorldScanner.Marker> markers() {
        var result = new ArrayList<>(currentMarkers());
        for (ArchivedSite site : archive) result.addAll(site.markers());
        return result;
    }

    private List<SavedWorldScanner.Marker> currentMarkers() {
        if (plan == null) return List.of();
        var result = new ArrayList<SavedWorldScanner.Marker>();
        var origin = plan.origin();
        result.add(new SavedWorldScanner.Marker(plan.template().toString(), origin.getX(), origin.getZ(), status()));
        if (assembly != null && plan.floors().length == assembly.pieces().size()) {
            for (int i = 0; i < assembly.pieces().size(); i++) {
                var part = assembly.pieces().get(i);
                var pivot = part.pivot(origin.getX(), plan.floors()[i], origin.getZ());
                var center = part.template().getBoundingBox(new StructurePlaceSettings().setRotation(part.specification().rotation()), pivot).getCenter();
                boolean finished = !sections.isEmpty() && sections.entrySet().stream()
                    .filter(entry -> entry.getValue().stream().anyMatch(section -> section.piece() == part))
                    .allMatch(entry -> completed.contains(entry.getKey().toLong())
                        || lastPlaced.getOrDefault(entry.getKey().toLong(), 0) >= part.specification().phase());
                result.add(new SavedWorldScanner.Marker(part.specification().template().toString(), center.getX(),
                    center.getZ(), finished ? "assembly piece placed" : "assembly piece planned"));
            }
        }
        return result;
    }

    void unlock() {
        if (assembly != null && plan != null && unlocked < assembly.phases()) {
            unlocked++;
            setDirty();
        }
    }

    void retry() {
        blocked.clear();
        problem = "";
        setDirty();
    }

    void pause(boolean paused) {
        if (plan != null && this.paused != paused) {
            this.paused = paused;
            setDirty();
        }
    }

    boolean mayAutoSchedule() {
        return archive.isEmpty();
    }

    void archive(ServerLevel level) {
        if (plan == null || sections.isEmpty()) throw new IllegalStateException("No loaded assembly plan to archive");
        if (archive.size() >= MAX_ARCHIVED_SITES) throw new IllegalStateException("The assembly archive is full");
        var chunks = new HashSet<Long>();
        sections.keySet().forEach(pos -> chunks.add(pos.toLong()));
        archive.add(new ArchivedSite(Set.copyOf(chunks), currentMarkers().stream().map(marker ->
            new SavedWorldScanner.Marker(marker.id(), marker.x(), marker.z(), "archived · " + marker.status())).toList()));
        plan = null;
        assembly = null;
        sections = Map.of();
        completed.clear();
        blocked.clear();
        lastPlaced.clear();
        unlocked = FOUNDATION;
        paused = false;
        problem = "";
        setDirty();
        level.getDataStorage().save();
    }

    static SitePreview check(ServerLevel level, int x, int z, ResourceLocation template) {
        StoryAssembly assembly = StoryAssembly.load(level, template);
        Fit fit = get(level).fitAvailable(level, x, z, assembly);
        return new SitePreview(new BlockPos(x, fit.floors()[0], z), assembly.pieces().size(), fit.sections().size(), assembly.phases());
    }

    BlockPos schedule(ServerLevel level, int x, int z, ResourceLocation template) {
        if (plan != null) throw new IllegalStateException("An assembly is already scheduled in this dimension");
        StoryAssembly layout = StoryAssembly.load(level, template);
        return commit(level, x, z, template, layout, fitAvailable(level, x, z, layout));
    }

    private BlockPos commit(ServerLevel level, int x, int z, ResourceLocation template, StoryAssembly layout, Fit fit) {
        BlockPos origin = new BlockPos(x, fit.floors()[0], z);
        plan = new Plan(template, UUID.randomUUID(), origin, fit.floors(), layout.revision());
        assembly = layout;
        sections = fit.sections();
        setDirty();
        // Store the anchor before any chunk can persist construction beneath it.
        level.getDataStorage().save();
        return origin;
    }

    void tick(ServerLevel level) {
        long time = level.getGameTime();
        if (time < nextPlacement) return;
        nextPlacement = time + 10;
        if (plan == null) {
            if (mayAutoSchedule() && active(level) && !level.players().isEmpty()) search(level);
            return;
        }
        if (sections.isEmpty()) {
            try {
                assembly = StoryAssembly.load(level, plan.template());
                if (plan.floors().length != assembly.pieces().size() || !plan.revision().equals(assembly.revision())) {
                    throw new IllegalArgumentException("The saved assembly requires its original layout and templates");
                }
                sections = sections(plan.origin().getX(), plan.origin().getZ(), plan.floors(), assembly);
            } catch (IllegalArgumentException unavailable) {
                problem = unavailable.getMessage();
                nextPlacement = time + 200;
                return;
            }
        }
        problem = "";
        if (paused) return;
        if (unlocked < assembly.phases()) {
            var milestone = assembly.milestones().get(unlocked - 1);
            if (level.players().stream().anyMatch(player -> !player.isSpectator()
                && player.blockPosition().distSqr(plan.origin()) <= 96L * 96L
                && player.getInventory().contains(stack -> stack.is(milestone)))) {
                unlock();
            }
        }
        for (var entry : sections.entrySet()) {
            ChunkPos pos = entry.getKey();
            if (blocked.contains(pos.toLong())) continue;
            LevelChunk chunk = level.getChunkSource().getChunkNow(pos.x, pos.z);
            if (chunk == null) continue;
            int previous = placedStage(chunk);
            if (previous > 0 && !Integer.valueOf(previous).equals(lastPlaced.put(pos.toLong(), previous))) setDirty();
            int stage = previous + 1;
            if (stage > assembly.phases()) {
                if (completed.add(pos.toLong())) setDirty();
                continue;
            }
            if (stage > unlocked) continue;
            for (Section section : entry.getValue()) {
                if (!safeToBuild(chunk, section, stage)) {
                    blocked.add(pos.toLong());
                    setDirty();
                    return;
                }
            }
            for (Section section : entry.getValue()) {
                if (stage == FOUNDATION && !section.floors().isEmpty()) placeSupports(level, chunk, section);
                placeSection(level, pos, section, stage);
            }
            chunk.setData(chunkPhase.get(), plan.id() + ":" + stage);
            lastPlaced.put(pos.toLong(), stage);
            if (stage == assembly.phases()) completed.add(pos.toLong());
            setDirty();
            return;
        }
    }

    private int placedStage(LevelChunk chunk) {
        String marker = chunk.getExistingDataOrNull(chunkPhase.get());
        String prefix = plan.id() + ":";
        if (marker == null || marker.length() != prefix.length() + 1 || !marker.startsWith(prefix)) return 0;
        return Math.clamp(marker.charAt(prefix.length()) - '0', 0, assembly.phases());
    }

    private void search(ServerLevel level) {
        try {
            if (assembly == null) assembly = StoryAssembly.load(level, DEFAULT);
            var players = level.players();
            int attempt = nextCandidate++;
            BlockPos center = attempt % 3 == 0 ? level.getSharedSpawnPos()
                : players.get(Math.floorMod(attempt / 3, players.size())).blockPosition();
            RandomSource random = RandomSource.create(level.getSeed() ^ 0x4DC12E685DA71FBL ^ attempt);
            int x = center.getX() + random.nextInt(353) - 176;
            int z = center.getZ() + random.nextInt(353) - 176;
            commit(level, x, z, DEFAULT, assembly, fitAvailable(level, x, z, assembly));
        } catch (IllegalArgumentException unsuitable) {
            // Search another candidate as nearby chunks become available.
        }
    }

    private Fit fitAvailable(ServerLevel level, int x, int z, StoryAssembly layout) {
        var fit = fit(level, x, z, layout);
        for (ChunkPos pos : fit.sections().keySet()) {
            if (archive.stream().anyMatch(site -> site.chunks().contains(pos.toLong()))) {
                throw new IllegalArgumentException("The footprint overlaps an archived assembly chunk");
            }
        }
        return fit;
    }

    private static Fit fit(ServerLevel level, int x, int z, StoryAssembly assembly) {
        var pieces = assembly.pieces();
        int[] floors = new int[pieces.size()];
        int[] lows = new int[pieces.size()];
        int sharedHigh = level.getMinBuildHeight();
        for (int i = 0; i < pieces.size(); i++) {
            var piece = pieces.get(i);
            var horizontal = piece.pivot(x, 0, z);
            int high = level.getMinBuildHeight();
            int low = level.getMaxBuildHeight();
            for (BlockPos floor : piece.floors()) {
                BlockPos target = horizontal.offset(floor);
                if (!level.getWorldBorder().isWithinBounds(target)) throw new IllegalArgumentException("Assembly crosses the world border");
                LevelChunk chunk = loaded(level, target);
                int y = ground(chunk, target);
                if (y < level.getSeaLevel() - 1 || !stableGround(chunk, target.atY(y))) {
                    throw new IllegalArgumentException("Piece " + (i + 1) + " needs dry ground with a stable roof");
                }
                high = Math.max(high, y);
                low = Math.min(low, y);
            }
            floors[i] = high + 1;
            lows[i] = low;
            if (!piece.specification().terrainAnchor()) sharedHigh = Math.max(sharedHigh, high + 1);
        }
        for (int i = 0; i < pieces.size(); i++) {
            var piece = pieces.get(i);
            floors[i] = (piece.specification().terrainAnchor() ? floors[i] : sharedHigh) + piece.specification().offset().getY();
            if (floors[i] - lows[i] > SUPPORT_DEPTH || floors[i] + piece.template().getSize().getY() > level.getMaxBuildHeight()) {
                throw new IllegalArgumentException("Piece " + (i + 1) + " exceeds the allowed slope or height");
            }
        }
        Map<ChunkPos, List<Section>> sections = sections(x, z, floors, assembly);
        for (var entry : sections.entrySet()) {
            ChunkPos pos = entry.getKey();
            LevelChunk chunk = level.getChunkSource().getChunkNow(pos.x, pos.z);
            for (Section section : entry.getValue()) {
                var pivot = section.pivot();
                var bounds = section.piece().template().getBoundingBox(new StructurePlaceSettings()
                    .setRotation(section.piece().specification().rotation()), pivot);
                var protectedArea = new BoundingBox(bounds.minX(), bounds.minY() - SUPPORT_DEPTH, bounds.minZ(), bounds.maxX(), bounds.maxY(), bounds.maxZ());
                if (overlapsStructure(level, chunk, protectedArea)) throw new IllegalArgumentException("Assembly overlaps a generated structure or its start is unavailable");
                if (!safeToBuild(chunk, section, FOUNDATION)
                    || section.points().stream().anyMatch(point -> !clear(chunk.getBlockState(point)))) {
                    throw new IllegalArgumentException("Assembly footprint is obstructed");
                }
            }
        }
        return new Fit(floors, sections);
    }

    private static LevelChunk loaded(ServerLevel level, BlockPos target) {
        LevelChunk chunk = level.getChunkSource().getChunkNow(target.getX() >> 4, target.getZ() >> 4);
        if (chunk == null) throw new IllegalArgumentException("Assembly footprint needs loaded chunks");
        return chunk;
    }

    private static Map<ChunkPos, List<Section>> sections(int x, int z, int[] floors, StoryAssembly assembly) {
        Map<ChunkPos, List<Section>> result = new LinkedHashMap<>();
        for (int i = 0; i < assembly.pieces().size(); i++) {
            var piece = assembly.pieces().get(i);
            BlockPos pivot = piece.pivot(x, floors[i], z);
            Map<ChunkPos, Section> byChunk = new LinkedHashMap<>();
            for (BlockPos floor : piece.floors()) {
                BlockPos world = pivot.offset(floor);
                byChunk.computeIfAbsent(new ChunkPos(world), key -> new Section(piece, pivot, new ArrayList<>(), new ArrayList<>())).floors().add(world);
            }
            for (BlockPos point : piece.points()) {
                BlockPos world = pivot.offset(point);
                byChunk.get(new ChunkPos(world)).points().add(world);
            }
            byChunk.forEach((pos, section) -> result.computeIfAbsent(pos, key -> new ArrayList<>()).add(section));
        }
        for (var chunkSections : result.values()) {
            int[] work = new int[assembly.phases() + 1];
            for (Section section : chunkSections) {
                work[FOUNDATION] += section.floors().size() * SUPPORT_DEPTH;
                work[section.piece().specification().phase()] += section.points().size();
            }
            for (int count : work) if (count > MAX_CHUNK_PHASE_BLOCKS) {
                throw new IllegalArgumentException("Too many assembly blocks in one chunk and phase");
            }
        }
        return result;
    }

    private static boolean overlapsStructure(ServerLevel level, LevelChunk chunk, BoundingBox area) {
        for (var entry : chunk.getAllReferences().entrySet()) {
            for (long reference : entry.getValue()) {
                ChunkPos start = new ChunkPos(reference);
                LevelChunk source = level.getChunkSource().getChunkNow(start.x, start.z);
                if (source == null) return true;
                var existing = source.getStartForStructure(entry.getKey());
                if (existing != null && existing.isValid() && existing.getBoundingBox().intersects(area)) return true;
            }
        }
        return chunk.getAllStarts().values().stream().anyMatch(start -> start.isValid() && start.getBoundingBox().intersects(area));
    }

    private static boolean safeToBuild(LevelChunk chunk, Section section, int stage) {
        if (stage == FOUNDATION) {
            for (BlockPos target : section.floors()) {
                int y = ground(chunk, target);
                if (y >= target.getY() || target.getY() - y > SUPPORT_DEPTH || !stableGround(chunk, target.atY(y))) return false;
                for (int fill = y + 1; fill <= target.getY(); fill++) if (!clear(chunk.getBlockState(target.atY(fill)))) return false;
            }
        }
        return stage != section.piece().specification().phase()
            || section.points().stream().allMatch(point -> clear(chunk.getBlockState(point)));
    }

    private static void placeSupports(ServerLevel level, LevelChunk chunk, Section section) {
        for (BlockPos target : section.floors()) {
            int y = ground(chunk, target);
            for (int fill = y + 1; fill < target.getY(); fill++) {
                level.setBlock(target.atY(fill), Blocks.COBBLESTONE.defaultBlockState(), Block.UPDATE_CLIENTS);
            }
        }
    }

    private static void placeSection(ServerLevel level, ChunkPos pos, Section section, int stage) {
        boolean floor = stage == FOUNDATION && !section.floors().isEmpty();
        boolean upper = stage == section.piece().specification().phase() && !section.points().isEmpty();
        if (!floor && !upper) return;
        var pivot = section.pivot();
        int bottom = pivot.getY() + (floor ? 0 : 1);
        int top = upper ? pivot.getY() + section.piece().template().getSize().getY() - 1 : bottom;
        var box = new BoundingBox(pos.getMinBlockX(), bottom, pos.getMinBlockZ(), pos.getMaxBlockX(), top, pos.getMaxBlockZ());
        var options = new StructurePlaceSettings().setBoundingBox(box).setIgnoreEntities(true)
            .setRotation(section.piece().specification().rotation()).addProcessor(IGNORE);
        var random = RandomSource.create(level.getSeed() ^ pos.toLong() ^ pivot.asLong());
        section.piece().template().placeInWorld(level, pivot, pivot, options, random, Block.UPDATE_CLIENTS);
    }

    private static int ground(LevelChunk chunk, BlockPos pos) {
        return chunk.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, pos.getX() & 15, pos.getZ() & 15);
    }

    private static boolean clear(BlockState state) {
        return state.isAir() || state.is(BlockTags.REPLACEABLE) && state.getFluidState().isEmpty() && !state.hasBlockEntity();
    }

    private static boolean stableGround(LevelChunk chunk, BlockPos top) {
        for (int i = 0; i < 3; i++) {
            BlockState state = chunk.getBlockState(top.below(i));
            if (!state.getFluidState().isEmpty() || !(state.is(BlockTags.DIRT) || state.is(BlockTags.BASE_STONE_OVERWORLD)
                || state.is(BlockTags.SAND) || state.is(Blocks.GRAVEL) || state.is(Blocks.CLAY))) return false;
        }
        return true;
    }

    record Plan(ResourceLocation template, UUID id, BlockPos origin, int[] floors, String revision) {}
    record SitePreview(BlockPos origin, int pieces, int chunks, int phases) {}
    private record Fit(int[] floors, Map<ChunkPos, List<Section>> sections) {}
    private record Section(StoryAssembly.Piece piece, BlockPos pivot, List<BlockPos> floors, List<BlockPos> points) {}
    private record ArchivedSite(Set<Long> chunks, List<SavedWorldScanner.Marker> markers) {}
}
