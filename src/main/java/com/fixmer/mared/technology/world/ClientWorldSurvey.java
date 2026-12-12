package com.fixmer.mared.technology.world;

import com.fixmer.genesis.technology.world.WorldSurvey;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.Heightmap;

/** Reads the client's loaded chunks on the game thread, without requesting additional chunks. */
public final class ClientWorldSurvey {
    private static final WorldSurvey.Column EMPTY = new WorldSurvey.Column(null);

    private ClientWorldSurvey() {}

    public static WorldSurvey.Column read(ClientLevel level, int x, int z) {
        var chunk = level.getChunkSource().getChunk(x >> 4, z >> 4, ChunkStatus.FULL, false);
        if (chunk == null || !chunk.hasPrimedHeightmap(Heightmap.Types.WORLD_SURFACE)) return null;

        var surface = WorldSurfaceReader.read(level, chunk, x, z);
        return surface == null ? EMPTY : new WorldSurvey.Column(surface);
    }
}
