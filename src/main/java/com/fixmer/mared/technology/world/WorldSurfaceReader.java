package com.fixmer.mared.technology.world;

import com.fixmer.genesis.technology.world.WorldSurvey;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.MapColor;

final class WorldSurfaceReader {
    private WorldSurfaceReader() {}

    static WorldSurvey.Surface read(Level level, ChunkAccess chunk, int x, int z) {
        int y = chunk.getHeight(Heightmap.Types.WORLD_SURFACE, x & 15, z & 15);
        if (y < level.getMinBuildHeight()) return null;
        var pos = new BlockPos(x, y, z);
        var block = chunk.getBlockState(pos);
        if (block.isAir()) return null;
        var biome = chunk.getNoiseBiome(x >> 2, y >> 2, z >> 2);
        var color = block.getMapColor(level, pos);
        return new WorldSurvey.Surface(x, y, z,
                BuiltInRegistries.BLOCK.getKey(block.getBlock()).toString(),
                biome.unwrapKey().map(key -> key.location().toString()).orElse(""),
                color == MapColor.NONE ? 0xff727680 : 0xff000000 | color.col);
    }
}
