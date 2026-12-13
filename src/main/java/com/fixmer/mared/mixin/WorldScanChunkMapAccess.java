package com.fixmer.mared.mixin;

import net.minecraft.server.level.ChunkHolder;
import net.minecraft.server.level.ChunkMap;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(ChunkMap.class)
public interface WorldScanChunkMapAccess {
    @Invoker("getChunks")
    Iterable<ChunkHolder> mared$visibleChunks();
}
