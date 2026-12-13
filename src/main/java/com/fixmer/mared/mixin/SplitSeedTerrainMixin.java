package com.fixmer.mared.mixin;

import com.fixmer.mared.technology.world.SplitSeedChunkGenerator;
import it.unimi.dsi.fastutil.objects.ObjectLists;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.levelgen.Beardifier;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.structure.pools.JigsawJunction;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(NoiseBasedChunkGenerator.class)
abstract class SplitSeedTerrainMixin {
    @Redirect(method = "createNoiseChunk", at = @At(value = "INVOKE", target =
        "Lnet/minecraft/world/level/levelgen/Beardifier;forStructuresInChunk(Lnet/minecraft/world/level/StructureManager;Lnet/minecraft/world/level/ChunkPos;)Lnet/minecraft/world/level/levelgen/Beardifier;"))
    private Beardifier mared$structureTerrain(StructureManager structures, ChunkPos chunk) {
        if ((Object) this instanceof SplitSeedChunkGenerator) {
            return new Beardifier(ObjectLists.<Beardifier.Rigid>emptyList().listIterator(),
                ObjectLists.<JigsawJunction>emptyList().listIterator());
        }
        return Beardifier.forStructuresInChunk(structures, chunk);
    }
}
