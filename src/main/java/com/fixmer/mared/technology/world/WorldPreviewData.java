package com.fixmer.mared.technology.world;

import com.fixmer.genesis.technology.world.WorldSurvey;
import com.google.gson.Gson;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;

import static com.fixmer.genesis.technology.world.WorldSurvey.SIDE;
import static com.fixmer.genesis.technology.world.WorldSurvey.STEP;
import static com.fixmer.genesis.technology.world.WorldSurvey.TOTAL;

public final class WorldPreviewData {
    static final String REQUEST = "mared-preview-request.json";
    static final String RESULT = "mared-preview-result.json";
    private static final Gson JSON = new Gson();

    record Request(String mod, String sha256, WorldPreviewLauncher.Target target) {}

    public record Report(Request request, long seed, WorldSurvey.Region region,
                         List<WorldSurvey.Surface> columns, List<WorldStructureSurvey.Footprint> structures) {
        public WorldSurvey.Snapshot snapshot() {
            if (columns.size() != TOTAL) throw new IllegalArgumentException("Invalid world preview dimensions");
            var scan = new WorldSurvey.Scan(region);
            return scan.advance(TOTAL, (x, z) -> {
                var cell = columns.get((z - region.startZ()) / STEP * SIDE + (x - region.startX()) / STEP);
                if (cell != null && (cell.x() != x || cell.z() != z)) {
                    throw new IllegalArgumentException("Invalid world preview coordinates");
                }
                return new WorldSurvey.Column(cell);
            });
        }

        public String mod() { return request.mod(); }
        public String sha256() { return request.sha256(); }
    }

    private WorldPreviewData() {}

    static <T> T read(Path file, long maxSize, Class<T> type) throws IOException {
        if (Files.size(file) > maxSize) throw new IOException("World preview data is too large");
        try (var reader = Files.newBufferedReader(file)) {
            T value = JSON.fromJson(reader, type);
            if (value == null) throw new IOException("World preview data is empty");
            return value;
        }
    }

    static void write(Path file, Object value) throws IOException {
        try (var writer = Files.newBufferedWriter(file)) {
            JSON.toJson(value, writer);
        }
    }

    static String fingerprint(Path file) throws IOException {
        try {
            var digest = MessageDigest.getInstance("SHA-256");
            try (var input = new DigestInputStream(Files.newInputStream(file), digest)) {
                input.transferTo(OutputStream.nullOutputStream());
            }
            return HexFormat.of().formatHex(digest.digest());
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }
}
