package com.fixmer.mared.mixin;

import com.fixmer.mared.technology.world.SplitSeedChunkGenerator;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.BiomeManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Level.class)
abstract class SplitSeedLevelBiomeMixin {
    @Unique
    private BiomeManager mared$fixedBiomes;

    @Inject(method = "getBiomeManager", at = @At("HEAD"), cancellable = true)
    private void mared$getFixedBiomes(CallbackInfoReturnable<BiomeManager> result) {
        if ((Object) this instanceof ServerLevel level && level.getChunkSource() != null
            && level.getChunkSource().getGenerator() instanceof SplitSeedChunkGenerator) {
            if (mared$fixedBiomes == null) mared$fixedBiomes = new BiomeManager(level, SplitSeedChunkGenerator.BIOME_ZOOM_SEED);
            result.setReturnValue(mared$fixedBiomes);
        }
    }
}
