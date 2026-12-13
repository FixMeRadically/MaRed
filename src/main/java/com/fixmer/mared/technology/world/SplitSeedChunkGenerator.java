package com.fixmer.mared.technology.world;

import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.concurrent.CompletableFuture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderGetter;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.NoiseColumn;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.DensityFunctions;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.NoiseRouter;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.blending.Blender;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.levelgen.synth.NormalNoise;

public final class SplitSeedChunkGenerator extends NoiseBasedChunkGenerator {
    public static final long TERRAIN_SEED = 0x4D61526564574F52L;
    public static final long BIOME_ZOOM_SEED = BiomeManager.obfuscateSeed(TERRAIN_SEED);
    public static final MapCodec<SplitSeedChunkGenerator> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
        BiomeSource.CODEC.fieldOf("biome_source").forGetter(SplitSeedChunkGenerator::getBiomeSource),
        RegistryOps.retrieveGetter(Registries.NOISE_SETTINGS),
        RegistryOps.retrieveGetter(Registries.DENSITY_FUNCTION),
        RegistryOps.retrieveGetter(Registries.NOISE)
    ).apply(instance, SplitSeedChunkGenerator::new));
    private static final ResourceKey<DensityFunction> BASE_DENSITY = ResourceKey.create(
        Registries.DENSITY_FUNCTION, ResourceLocation.withDefaultNamespace("overworld/sloped_cheese")
    );
    private static final int CAVE_STEP = 4;
    private final RandomState terrain;
    private CaveFields caves;

    private SplitSeedChunkGenerator(BiomeSource biomes, HolderGetter<NoiseGeneratorSettings> settings,
                                   HolderGetter<DensityFunction> density, HolderGetter<NormalNoise.NoiseParameters> noises) {
        this(biomes, terrainSettings(settings.getOrThrow(NoiseGeneratorSettings.OVERWORLD).value(), density.getOrThrow(BASE_DENSITY).value()), noises);
    }

    private SplitSeedChunkGenerator(BiomeSource biomes, NoiseGeneratorSettings settings, HolderGetter<NormalNoise.NoiseParameters> noises) {
        super(biomes, Holder.direct(settings));
        terrain = RandomState.create(settings, noises, TERRAIN_SEED);
    }

    private static NoiseGeneratorSettings terrainSettings(NoiseGeneratorSettings source, DensityFunction terrain) {
        NoiseRouter router = source.noiseRouter();
        int bottom = source.noiseSettings().minY();
        int top = bottom + source.noiseSettings().height();
        DensityFunction topFade = DensityFunctions.yClampedGradient(top - 80, top - 64, 1, 0);
        DensityFunction bottomFade = DensityFunctions.yClampedGradient(bottom, bottom + 24, 0, 1);
        DensityFunction slid = DensityFunctions.lerp(bottomFade, 0.1171875, DensityFunctions.lerp(topFade, -0.078125, terrain));
        DensityFunction solid = DensityFunctions.mul(
            DensityFunctions.interpolated(DensityFunctions.blendDensity(slid)), DensityFunctions.constant(0.64)
        ).squeeze();
        DensityFunction zero = DensityFunctions.zero();
        NoiseRouter base = new NoiseRouter(router.barrierNoise(), router.fluidLevelFloodednessNoise(),
            router.fluidLevelSpreadNoise(), router.lavaNoise(), router.temperature(), router.vegetation(),
            router.continents(), router.erosion(), router.depth(), router.ridges(),
            router.initialDensityWithoutJaggedness(), solid, zero, zero, zero);
        return new NoiseGeneratorSettings(source.noiseSettings(), source.defaultBlock(), source.defaultFluid(), base,
            source.surfaceRule(), source.spawnTarget(), source.seaLevel(), source.disableMobGeneration(),
            false, false, source.useLegacyRandomSource());
    }

    @Override
    protected MapCodec<? extends NoiseBasedChunkGenerator> codec() {
        return CODEC;
    }

    @Override
    public ChunkGeneratorStructureState createState(HolderLookup<StructureSet> sets, RandomState ignored, long worldSeed) {
        return super.createState(sets, terrain, worldSeed);
    }

    public Holder<Biome> noiseBiome(int x, int y, int z) {
        return getBiomeSource().getNoiseBiome(x, y, z, terrain.sampler());
    }

    @Override
    public CompletableFuture<ChunkAccess> createBiomes(RandomState ignored, Blender blender, StructureManager structures, ChunkAccess chunk) {
        return super.createBiomes(terrain, blender, structures, chunk);
    }

    @Override
    public CompletableFuture<ChunkAccess> fillFromNoise(Blender blender, RandomState ignored, StructureManager structures, ChunkAccess chunk) {
        return super.fillFromNoise(blender, terrain, structures, chunk);
    }

    @Override
    public void buildSurface(WorldGenRegion region, StructureManager structures, RandomState ignored, ChunkAccess chunk) {
        super.buildSurface(region, structures, terrain, chunk);
    }

    @Override
    public int getBaseHeight(int x, int z, Heightmap.Types type, LevelHeightAccessor height, RandomState ignored) {
        return super.getBaseHeight(x, z, type, height, terrain);
    }

    @Override
    public NoiseColumn getBaseColumn(int x, int z, LevelHeightAccessor height, RandomState ignored) {
        return super.getBaseColumn(x, z, height, terrain);
    }

    @Override
    public void applyCarvers(WorldGenRegion region, long worldSeed, RandomState ignored, BiomeManager biomes,
                             StructureManager structures, ChunkAccess chunk, GenerationStep.Carving step) {
        if (step != GenerationStep.Carving.AIR) return;
        CaveFields field = caveFields(worldSeed);
        int minY = Math.max(chunk.getMinBuildHeight() + 8, -56);
        int maxY = Math.min(chunk.getMaxBuildHeight() - 1, getSeaLevel() + 24);
        if (maxY <= minY) return;
        int minX = chunk.getPos().getMinBlockX();
        int minZ = chunk.getPos().getMinBlockZ();
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        int height = Mth.positiveCeilDiv(maxY - minY + 1, CAVE_STEP) + 1;
        double[][][] density = new double[5][5][height];
        for (int x = 0; x <= 4; x++) {
            for (int z = 0; z <= 4; z++) {
                for (int y = 0; y < height; y++) {
                    density[x][z][y] = field.density(minX + x * CAVE_STEP, minY + y * CAVE_STEP, minZ + z * CAVE_STEP);
                }
            }
        }
        for (int x = 0; x < 16; x++) {
            for (int z = 0; z < 16; z++) {
                int upper = Math.min(maxY, chunk.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, x, z) - 9);
                int gx = x / CAVE_STEP;
                int gz = z / CAVE_STEP;
                double dx = (x % CAVE_STEP) / (double) CAVE_STEP;
                double dz = (z % CAVE_STEP) / (double) CAVE_STEP;
                for (int y = minY; y <= upper; y++) {
                    int gy = (y - minY) / CAVE_STEP;
                    double dy = ((y - minY) % CAVE_STEP) / (double) CAVE_STEP;
                    double near = Mth.lerp2(dx, dy, density[gx][gz][gy], density[gx + 1][gz][gy],
                        density[gx][gz][gy + 1], density[gx + 1][gz][gy + 1]);
                    double far = Mth.lerp2(dx, dy, density[gx][gz + 1][gy], density[gx + 1][gz + 1][gy],
                        density[gx][gz + 1][gy + 1], density[gx + 1][gz + 1][gy + 1]);
                    if (Mth.lerp(dz, near, far) <= 0) continue;
                    cursor.set(minX + x, y, minZ + z);
                    if (chunk.getBlockState(cursor).is(BlockTags.BASE_STONE_OVERWORLD)) {
                        chunk.setBlockState(cursor, Blocks.CAVE_AIR.defaultBlockState(), false);
                    }
                }
            }
        }
    }

    private synchronized CaveFields caveFields(long seed) {
        if (caves == null || caves.seed() != seed) {
            RandomSource random = RandomSource.create(seed ^ 0x08A1F3C72E59D46BL);
            caves = new CaveFields(seed, NormalNoise.create(random, -5, 1, 0.5), NormalNoise.create(random, -5, 1, 0.5));
        }
        return caves;
    }

    private record CaveFields(long seed, NormalNoise tunnel, NormalNoise turn) {
        double density(int x, int y, int z) {
            return 0.15 - Math.max(Math.abs(tunnel.getValue(x, y * 1.4, z)), Math.abs(turn.getValue(x, y * 1.4, z)));
        }
    }
}
