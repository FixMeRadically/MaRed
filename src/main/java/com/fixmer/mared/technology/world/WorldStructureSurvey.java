package com.fixmer.mared.technology.world;

import com.fixmer.genesis.technology.world.WorldSurvey;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureStart;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;

/** Read on the integrated server thread. Includes starts referenced by the sampled chunks. */
public final class WorldStructureSurvey {
    private WorldStructureSurvey() {}

    public record Footprint(String id, int minX, int minZ, int maxX, int maxZ) {
        public boolean contains(int x, int z) {
            return x >= minX && x <= maxX && z >= minZ && z <= maxZ;
        }
    }

    public record Result(long seed, List<Footprint> structures) {
        public Result { structures = List.copyOf(structures); }
    }

    private record Reference(Structure structure, long chunk) {}

    public static Result read(ServerLevel world, WorldSurvey.Region region) {
        int maxX = region.startX() + WorldSurvey.SIDE * WorldSurvey.STEP - 1;
        int maxZ = region.startZ() + WorldSurvey.SIDE * WorldSurvey.STEP - 1;
        var source = world.getChunkSource();
        var starts = new HashSet<StructureStart>();
        var references = new HashSet<Reference>();
        for (int z = region.startZ() >> 4; z <= maxZ >> 4; z++) {
            for (int x = region.startX() >> 4; x <= maxX >> 4; x++) {
                var chunk = source.getChunkNow(x, z);
                if (chunk == null) continue;
                starts.addAll(chunk.getAllStarts().values());
                chunk.getAllReferences().forEach((structure, chunks) -> {
                    for (long start : chunks) references.add(new Reference(structure, start));
                });
            }
        }
        for (var reference : references) {
            var pos = new ChunkPos(reference.chunk());
            var chunk = source.getChunkNow(pos.x, pos.z);
            if (chunk != null) {
                var start = chunk.getStartForStructure(reference.structure());
                if (start != null) starts.add(start);
            }
        }
        var registry = world.registryAccess().registryOrThrow(Registries.STRUCTURE);
        var footprints = new ArrayList<Footprint>();
        for (var start : starts) {
            if (!start.isValid()) continue;
            var box = start.getBoundingBox();
            if (box.maxX() < region.startX() || box.minX() > maxX
                    || box.maxZ() < region.startZ() || box.minZ() > maxZ) continue;
            var id = registry.getKey(start.getStructure());
            if (id != null) footprints.add(new Footprint(id.toString(), box.minX(), box.minZ(), box.maxX(), box.maxZ()));
        }
        footprints.sort(Comparator.comparing(Footprint::id).thenComparingInt(Footprint::minX)
                .thenComparingInt(Footprint::minZ));
        return new Result(world.getSeed(), footprints);
    }
}
