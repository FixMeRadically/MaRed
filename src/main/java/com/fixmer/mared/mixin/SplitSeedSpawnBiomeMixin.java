package com.fixmer.mared.mixin;

import com.fixmer.mared.technology.world.SplitSeedChunkGenerator;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.biome.BiomeManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(ServerPlayer.class)
abstract class SplitSeedSpawnBiomeMixin {
    @Redirect(method = "createCommonSpawnInfo", at = @At(value = "INVOKE", target =
        "Lnet/minecraft/world/level/biome/BiomeManager;obfuscateSeed(J)J"))
    private long mared$clientBiomeZoom(long seed, ServerLevel level) {
        return level.getChunkSource().getGenerator() instanceof SplitSeedChunkGenerator
            ? SplitSeedChunkGenerator.BIOME_ZOOM_SEED : BiomeManager.obfuscateSeed(seed);
    }
}
