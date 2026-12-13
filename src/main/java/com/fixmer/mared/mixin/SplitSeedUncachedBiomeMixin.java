package com.fixmer.mared.mixin;

import com.fixmer.mared.technology.world.SplitSeedChunkGenerator;
import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.biome.Biome;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ServerLevel.class)
abstract class SplitSeedUncachedBiomeMixin {
    @Inject(method = "getUncachedNoiseBiome", at = @At("HEAD"), cancellable = true)
    private void mared$uncachedBiome(int x, int y, int z, CallbackInfoReturnable<Holder<Biome>> result) {
        ServerLevel level = (ServerLevel) (Object) this;
        if (level.getChunkSource().getGenerator() instanceof SplitSeedChunkGenerator generator) {
            result.setReturnValue(generator.noiseBiome(x, y, z));
        }
    }
}
