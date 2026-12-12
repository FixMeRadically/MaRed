package com.fixmer.mared.technology.world;

import com.fixmer.genesis.technology.world.WorldSurvey;
import com.fixmer.mared.Mared;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.server.ServerStartedEvent;

import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;

@EventBusSubscriber(modid = Mared.MOD_ID)
public final class WorldPreviewWorker {
    private WorldPreviewWorker() {}

    @SubscribeEvent
    public static void onStarted(ServerStartedEvent event) {
        var server = event.getServer();
        if (!server.isDedicatedServer() || !Boolean.getBoolean("mared.world.preview")) return;
        var folder = server.getServerDirectory().toAbsolutePath().normalize();
        try {
            var request = WorldPreviewData.read(folder.resolve(WorldPreviewData.REQUEST), 4096,
                    WorldPreviewData.Request.class);
            var packageFile = ModList.get().getModFileById(request.mod());
            var jar = folder.resolve("mods/candidate.jar");
            if (packageFile == null || !Files.isSameFile(packageFile.getFile().getFilePath(), jar)
                    || !WorldPreviewData.fingerprint(jar).equals(request.sha256())) {
                throw new IOException("Loaded preview artifact does not match the selected build");
            }
            var target = request.target();
            var preset = ResourceLocation.parse(target.preset());
            if (!server.registryAccess().registryOrThrow(Registries.WORLD_PRESET).containsKey(preset)) {
                throw new IOException("Unknown world preset: " + preset);
            }
            var dimension = ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse(target.dimension()));
            var world = server.getLevel(dimension);
            if (world == null) throw new IOException("Unknown generated dimension: " + target.dimension());
            BlockPos spawn = world.getSharedSpawnPos();
            int x = target.x() == null ? spawn.getX() : target.x();
            int z = target.z() == null ? spawn.getZ() : target.z();
            var region = WorldSurvey.Region.centered(dimension.location().toString(), x, z);
            var cells = new ArrayList<WorldSurvey.Surface>(WorldSurvey.TOTAL);
            for (int i = 0; i < WorldSurvey.TOTAL; i++) {
                int blockX = region.x(i);
                int blockZ = region.z(i);
                var chunk = world.getChunk(blockX >> 4, blockZ >> 4, ChunkStatus.FULL);
                cells.add(WorldSurfaceReader.read(world, chunk, blockX, blockZ));
            }
            var structures = WorldStructureSurvey.read(world, region);
            var report = new WorldPreviewData.Report(request, world.getSeed(), region, cells, structures.structures());
            var temporary = folder.resolve(WorldPreviewData.RESULT + ".tmp");
            WorldPreviewData.write(temporary, report);
            var output = folder.resolve(WorldPreviewData.RESULT);
            try {
                Files.move(temporary, output, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException unsupported) {
                Files.move(temporary, output);
            }
            Mared.LOGGER.info("World preview generated {} surface samples; {} structures",
                    cells.stream().filter(java.util.Objects::nonNull).count(), structures.structures().size());
        } catch (Exception error) {
            Mared.LOGGER.error("Could not generate requested world preview", error);
        } finally {
            server.halt(false);
        }
    }
}
