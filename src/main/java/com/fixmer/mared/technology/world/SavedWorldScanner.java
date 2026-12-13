package com.fixmer.mared.technology.world;

import com.fixmer.mared.Mared;
import com.fixmer.mared.mixin.WorldScanChunkMapAccess;
import java.awt.image.BufferedImage;
import java.io.BufferedWriter;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.regex.Pattern;
import javax.imageio.ImageIO;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.LongArrayTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.nbt.visitors.CollectFields;
import net.minecraft.nbt.visitors.FieldSelector;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ChunkHolder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.util.SimpleBitStorage;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.storage.ChunkScanAccess;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.neoforge.network.PacketDistributor;

final class SavedWorldScanner {
    static final int MAX_RADIUS = 20_000;
    static final int SIDE = 512;
    private static final int BATCH = 8;
    private static final int LIVE_PER_TICK = 48;
    private static final int POINTS = 16;
    private static final int MAX_MARKERS = 512;
    private static final Pattern REGION = Pattern.compile("r\\.(-?\\d+)\\.(-?\\d+)\\.mca");
    private static final String SURFACE = "WORLD_SURFACE";
    private static final String GROUND = "OCEAN_FLOOR";
    private static final Map<ServerLevel, Job> JOBS = new HashMap<>();
    private static final Executor SCAN_IO = Executors.newSingleThreadExecutor(task -> {
        var thread = new Thread(task, "MaRed saved world scan");
        thread.setDaemon(true);
        return thread;
    });

    private SavedWorldScanner() {}

    static boolean start(CommandSourceStack source, int x, int z, int radius) {
        ServerLevel level = source.getLevel();
        if (JOBS.keySet().stream().anyMatch(world -> world.getServer() == level.getServer())) return false;
        var root = level.getServer().getWorldPath(LevelResource.ROOT);
        Path regions = DimensionType.getStorageFolder(level.dimension(), root).resolve("region");
        ServerPlayer player = source.getPlayer();
        StoryCity city = StoryCity.get(level);
        var job = new Job(x, z, radius, regions, root.resolve("mared-scans"), level.getMinBuildHeight(),
            level.getHeight(), level.getSeaLevel(), level.getChunkSource().chunkMap.chunkScanner(), city.markers(),
            level.dimension().location().toString(), source, player);
        for (ChunkHolder holder : ((WorldScanChunkMapAccess) level.getChunkSource().chunkMap).mared$visibleChunks()) {
            if (job.contains(holder.getPos())) job.live.add(holder.getPos());
        }
        JOBS.put(level, job);
        return true;
    }

    static void tick(ServerLevel level) {
        Job job = JOBS.get(level);
        if (job == null || job.started) return;
        for (int count = 0; count < LIVE_PER_TICK && job.liveIndex < job.live.size(); count++) {
            ChunkPos pos = job.live.get(job.liveIndex++);
            LevelChunk chunk = level.getChunkSource().getChunkNow(pos.x, pos.z);
            if (chunk != null) job.liveChunks.put(pos.toLong(), readLive(level, chunk, job));
        }
        if (job.liveIndex < job.live.size()) return;
        job.started = true;
        CompletableFuture.supplyAsync(job::run, SCAN_IO).whenComplete((result, error) -> level.getServer().execute(() -> {
            JOBS.remove(level, job);
            if (job.cancelled.get()) return;
            if (error != null) {
                Mared.LOGGER.warn("World scanner failed", error);
                job.source.sendFailure(Component.translatable("mared.world.scan.failed"));
            } else {
                    job.source.sendSuccess(() -> Component.translatable("mared.world.scan.ready", result.chunks(),
                        result.folder().toAbsolutePath().normalize().toString()), false);
                if (job.player != null && level.getServer().getPlayerList().getPlayer(job.player.getUUID()) == job.player
                    && job.player.connection.hasChannel(WorldScanPayload.TYPE.id())) {
                    PacketDistributor.sendToPlayer(job.player, result.payload());
                }
            }
        }));
    }

    static boolean cancel(ServerLevel level) {
        Job job = JOBS.get(level);
        if (job == null) return false;
        job.cancelled.set(true);
        if (!job.started) JOBS.remove(level, job);
        return true;
    }

    static void stop(ServerLevel level) {
        Job job = JOBS.remove(level);
        if (job != null) job.cancelled.set(true);
    }

    static String status(ServerLevel level) {
        Job job = JOBS.get(level);
        if (job == null) return "";
        return job.cancelled.get() ? "cancelling" : job.started ? job.checked + " chunks read" : "capturing loaded chunks";
    }

    private static Sample readLive(ServerLevel level, LevelChunk chunk, Job job) {
        int height = 0;
        int land = 0;
        for (int z = 2; z < 16; z += 4) {
            for (int x = 2; x < 16; x += 4) {
                int surface = chunk.getHeight(Heightmap.Types.WORLD_SURFACE, x, z);
                int ground = chunk.getHeight(Heightmap.Types.OCEAN_FLOOR, x, z);
                height += ground;
                if (!job.water(surface, ground)) land++;
            }
        }
        var registry = level.registryAccess().registryOrThrow(Registries.STRUCTURE);
        List<Marker> markers = new ArrayList<>();
        chunk.getAllStarts().forEach((structure, start) -> {
            var id = registry.getKey(structure);
            if (id == null || !start.isValid()) return;
            var anchor = start.getBoundingBox().getCenter();
            markers.add(new Marker(id.toString(), anchor.getX(), anchor.getZ(), "generated"));
        });
        return new Sample(height, land, markers);
    }

    private static final class Job {
        final int x, z, radius, minY, height, seaLevel;
        final Path regions, output;
        final ChunkScanAccess scanner;
        final List<Marker> story;
        final String dimension;
        final CommandSourceStack source;
        final ServerPlayer player;
        final AtomicBoolean cancelled = new AtomicBoolean();
        final List<ChunkPos> live = new ArrayList<>();
        final Map<Long, Sample> liveChunks = new HashMap<>();
        final int[] ground = new int[SIDE * SIDE], land = new int[SIDE * SIDE], samples = new int[SIDE * SIDE];
        final List<Marker> markers = new ArrayList<>();
        final byte[] marks = new byte[SIDE * SIDE];
        int liveIndex, chunks, warnings;
        volatile int checked;
        boolean started;

        Job(int x, int z, int radius, Path regions, Path output, int minY, int height, int seaLevel,
            ChunkScanAccess scanner, List<Marker> story, String dimension, CommandSourceStack source, ServerPlayer player) {
            this.x = x;
            this.z = z;
            this.radius = radius;
            this.regions = regions;
            this.output = output;
            this.minY = minY;
            this.height = height;
            this.seaLevel = seaLevel;
            this.scanner = scanner;
            this.story = story;
            this.dimension = dimension;
            this.source = source;
            this.player = player;
        }

        boolean contains(ChunkPos pos) {
            // Include boundary chunks even when their centres fall outside the circle.
            int nearX = Mth.clamp(x, pos.getMinBlockX(), pos.getMaxBlockX());
            int nearZ = Mth.clamp(z, pos.getMinBlockZ(), pos.getMaxBlockZ());
            return inside(nearX, nearZ);
        }

        boolean inside(int px, int pz) {
            long dx = (long) px - x;
            long dz = (long) pz - z;
            return dx * dx + dz * dz <= (long) radius * radius;
        }

        boolean water(int surface, int ground) {
            return surface > ground && surface <= seaLevel + 2;
        }

        Result run() {
            try {
                Files.createDirectories(output);
                Path folder = Files.createTempDirectory(output, "scan-");
                try {
                    try (BufferedWriter csv = Files.newBufferedWriter(folder.resolve("structures.csv"))) {
                        csv.write("id,x,z,status\n");
                        for (Marker entry : story) marker(csv, entry);
                        scanRegions(csv);
                        for (var entry : liveChunks.entrySet()) add(csv, new ChunkPos(entry.getKey()), entry.getValue());
                    }
                    checkCancelled();
                    var image = render();
                    try (var bytes = new ByteArrayOutputStream()) {
                        if (!ImageIO.write(image, "png", bytes)) throw new IOException("Missing PNG writer");
                        byte[] png = bytes.toByteArray();
                        Files.write(folder.resolve("map.png"), png);
                        Files.writeString(folder.resolve("scan.txt"), dimension + " " + x + " " + z + " " + radius
                            + "\nFULL chunks with terrain: " + chunks + "\nSkipped unreadable entries: " + warnings
                            + "\nOutside the circle: black\nUnknown: gray\nLand: green\nWater: blue\nStructures: gold\nStory plan: orange\n");
                        return new Result(folder, chunks, new WorldScanPayload(dimension, x, z, radius, chunks, png, List.copyOf(markers)));
                    }
                } catch (IOException | RuntimeException error) {
                    for (String file : List.of("structures.csv", "map.png", "scan.txt")) Files.deleteIfExists(folder.resolve(file));
                    Files.deleteIfExists(folder);
                    throw error;
                }
            } catch (IOException error) {
                throw new java.io.UncheckedIOException(error);
            }
        }

        private void scanRegions(BufferedWriter csv) throws IOException {
            if (!Files.isDirectory(regions)) return;
            var batch = new ArrayList<Pending>(BATCH);
            try (var files = Files.newDirectoryStream(regions, "r.*.mca")) {
                for (Path region : files) {
                    checkCancelled();
                    var match = REGION.matcher(region.getFileName().toString());
                    if (!match.matches()) continue;
                    int rx, rz;
                    try {
                        rx = Integer.parseInt(match.group(1));
                        rz = Integer.parseInt(match.group(2));
                    } catch (NumberFormatException invalid) {
                        continue;
                    }
                    if (rx < (x - radius >> 9) || rx > (x + radius >> 9) || rz < (z - radius >> 9) || rz > (z + radius >> 9)) continue;
                    ByteBuffer locations = ByteBuffer.allocate(4096);
                    try (var file = FileChannel.open(region, StandardOpenOption.READ)) {
                        while (locations.hasRemaining() && file.read(locations) > 0) { /* Read only the allocation table. */ }
                    } catch (IOException unreadable) {
                        warnings++;
                        continue;
                    }
                    locations.flip();
                    for (int index = 0; locations.remaining() >= Integer.BYTES; index++) {
                        if (locations.getInt() == 0) continue;
                        var pos = new ChunkPos((rx << 5) + (index & 31), (rz << 5) + (index >> 5));
                        if (!contains(pos) || liveChunks.containsKey(pos.toLong())) continue;
                        var fields = new CollectFields(new FieldSelector(StringTag.TYPE, "Status"),
                            new FieldSelector("Heightmaps", LongArrayTag.TYPE, SURFACE),
                            new FieldSelector("Heightmaps", LongArrayTag.TYPE, GROUND),
                            new FieldSelector("structures", CompoundTag.TYPE, "starts"));
                        batch.add(new Pending(pos, fields, scanner.scanChunk(pos, fields).orTimeout(15, TimeUnit.SECONDS)));
                        if (batch.size() == BATCH) finish(csv, batch);
                    }
                }
            }
            finish(csv, batch);
        }

        private void finish(BufferedWriter csv, List<Pending> batch) throws IOException {
            if (batch.isEmpty()) return;
            for (Pending read : batch) {
                checkCancelled();
                try {
                    read.complete().join();
                    if (read.fields().getResult() instanceof CompoundTag tag) readSaved(csv, read.pos(), tag);
                } catch (IllegalArgumentException | java.util.concurrent.CompletionException unreadable) {
                    warnings++;
                }
                checked++;
            }
            batch.clear();
            // Yield between batches so the storage mailbox can service foreground gameplay reads and pending writes.
            java.util.concurrent.locks.LockSupport.parkNanos(2_000_000L);
        }

        private void readSaved(BufferedWriter csv, ChunkPos pos, CompoundTag tag) throws IOException {
            String status = tag.getString("Status");
            if (!status.equals("minecraft:full") && !status.equals("full")) return;
            var starts = tag.getCompound("structures").getCompound("starts");
            for (String id : starts.getAllKeys()) {
                var start = starts.getCompound(id);
                if (start.getString("id").equals("INVALID")) continue;
                var parts = start.getList("Children", Tag.TAG_COMPOUND);
                int minX = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
                for (Tag part : parts) {
                    int[] box = ((CompoundTag) part).getIntArray("BB");
                    if (box.length != 6) continue;
                    minX = Math.min(minX, box[0]);
                    minZ = Math.min(minZ, box[2]);
                    maxX = Math.max(maxX, box[3]);
                    maxZ = Math.max(maxZ, box[5]);
                }
                if (minX > maxX || minZ > maxZ) continue;
                marker(csv, new Marker(id, minX + (int) (((long) maxX - minX + 1) / 2),
                    minZ + (int) (((long) maxZ - minZ + 1) / 2), "generated"));
            }
            var maps = tag.getCompound("Heightmaps");
            if (!maps.contains(SURFACE, Tag.TAG_LONG_ARRAY) || !maps.contains(GROUND, Tag.TAG_LONG_ARRAY)) return;
            int bits = Mth.ceillog2(height + 1);
            var surface = new SimpleBitStorage(bits, 256, maps.getLongArray(SURFACE));
            var floor = new SimpleBitStorage(bits, 256, maps.getLongArray(GROUND));
            int elevations = 0;
            int dry = 0;
            for (int z = 2; z < 16; z += 4) {
                for (int x = 2; x < 16; x += 4) {
                    int index = z * 16 + x;
                    int top = surface.get(index) + minY - 1;
                    int ground = floor.get(index) + minY - 1;
                    elevations += ground;
                    if (!water(top, ground)) dry++;
                }
            }
            add(csv, pos, new Sample(elevations, dry, List.of()));
        }

        private void add(BufferedWriter csv, ChunkPos pos, Sample sample) throws IOException {
            int pixel = pixel(pos.getMiddleBlockX(), x) + SIDE * pixel(pos.getMiddleBlockZ(), z);
            ground[pixel] += sample.height();
            land[pixel] += sample.land();
            samples[pixel] += POINTS;
            chunks++;
            for (Marker marker : sample.markers()) marker(csv, marker);
        }

        private void marker(BufferedWriter csv, Marker marker) throws IOException {
            if (!inside(marker.x(), marker.z())) return;
            csv.write("\"" + marker.id().replace("\"", "\"\"") + "\"," + marker.x() + "," + marker.z()
                + ",\"" + marker.status().replace("\"", "\"\"") + "\"\n");
            int pixel = pixel(marker.x(), x) + SIDE * pixel(marker.z(), z);
            byte mark = (byte) (marker.status().equals("generated") ? 1 : 2);
            marks[pixel] = (byte) Math.max(marks[pixel], mark);
            if (markers.size() < MAX_MARKERS && marker.id().length() <= 192 && marker.status().length() <= 128) markers.add(marker);
        }

        private BufferedImage render() {
            var image = new BufferedImage(SIDE, SIDE, BufferedImage.TYPE_INT_RGB);
            for (int i = 0; i < samples.length; i++) {
                int px = i % SIDE;
                int pz = i / SIDE;
                int dx = 2 * px + 1 - SIDE;
                int dz = 2 * pz + 1 - SIDE;
                int rgb = 0x12141a;
                if (dx * dx + dz * dz <= SIDE * SIDE) {
                    rgb = 0x363945;
                    if (samples[i] > 0) {
                        int shade = Mth.clamp((ground[i] / samples[i] - seaLevel) / 2, -24, 35);
                        if (land[i] * 2 >= samples[i]) rgb = ((90 + shade) << 16) | ((143 + shade) << 8) | (93 + shade);
                        else rgb = ((59 + shade) << 16) | ((119 + shade) << 8) | (175 + shade);
                    }
                }
                image.setRGB(px, pz, rgb);
            }
            for (int index = 0; index < marks.length; index++) {
                if (marks[index] == 0) continue;
                int px = index % SIDE, pz = index / SIDE;
                int color = marks[index] == 1 ? 0xefd078 : 0xec8b58;
                for (int i = -2; i <= 2; i++) {
                    if (px + i >= 0 && px + i < SIDE) image.setRGB(px + i, pz, color);
                    if (pz + i >= 0 && pz + i < SIDE) image.setRGB(px, pz + i, color);
                }
            }
            return image;
        }

        private int pixel(int block, int center) {
            return Mth.clamp((int) (((long) block - center + radius) * SIDE / (2 * radius + 1)), 0, SIDE - 1);
        }

        private void checkCancelled() {
            if (cancelled.get()) throw new CancellationException();
        }
    }

    record Marker(String id, int x, int z, String status) {}
    private record Sample(int height, int land, List<Marker> markers) {}
    private record Pending(ChunkPos pos, CollectFields fields, CompletableFuture<Void> complete) {}
    private record Result(Path folder, int chunks, WorldScanPayload payload) {}
}
