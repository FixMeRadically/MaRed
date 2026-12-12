package com.fixmer.genesis.technology.world;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** A bounded survey of visible surface columns. The reader belongs to the calling thread. */
public final class WorldSurvey {
    public static final int SIDE = 32;
    public static final int STEP = 2;
    public static final int TOTAL = SIDE * SIDE;
    private static final int BANDS = 8;

    private WorldSurvey() {}

    public record Region(String dimension, int startX, int startZ) {
        public static Region centered(String dimension, int x, int z) {
            int half = SIDE / 2 * STEP;
            return new Region(dimension, Math.floorDiv(x, STEP) * STEP - half,
                    Math.floorDiv(z, STEP) * STEP - half);
        }

        public int x(int index) { return startX + index % SIDE * STEP; }
        public int z(int index) { return startZ + index / SIDE * STEP; }
    }

    public record Surface(int x, int y, int z, String block, String biome, int color) {
        public String coordinates() { return x + " " + y + " " + z; }
    }

    /** A null column means a chunk is unavailable. A column with a null surface contains only air. */
    public record Column(Surface surface) {}

    @FunctionalInterface
    public interface Reader {
        Column read(int x, int z);
    }

    public record Material(String id, int color, int count) {}

    public record Summary(int available, int surfaces, int minY, int maxY,
                          List<Integer> elevations, List<Material> materials) {
        public Summary {
            elevations = List.copyOf(elevations);
            materials = List.copyOf(materials);
        }
    }

    public static final class Snapshot {
        private final Region region;
        private final Surface[] cells;
        private final Summary summary;

        private Snapshot(Region region, Surface[] cells, int available) {
            this.region = region;
            this.cells = cells.clone();
            this.summary = summarize(this.cells, available);
        }

        public Region region() { return region; }
        public Summary summary() { return summary; }
        public Surface at(int index) { return cells[index]; }

        public String toCsv() {
            var csv = new StringBuilder("dimension,x,y,z,block,biome\n");
            for (Surface cell : cells) {
                if (cell == null) continue;
                csv.append(region.dimension()).append(',').append(cell.x()).append(',').append(cell.y()).append(',')
                        .append(cell.z()).append(',').append(cell.block()).append(',').append(cell.biome()).append('\n');
            }
            return csv.toString();
        }
    }

    public static final class Scan {
        private final Region region;
        private final Surface[] cells = new Surface[TOTAL];
        private int next;
        private int available;
        private Snapshot result;

        public Scan(Region region) {
            this.region = Objects.requireNonNull(region);
        }

        public int progress() { return next; }

        /** Returns the same snapshot on subsequent calls once the scan is complete. */
        public Snapshot advance(int budget, Reader reader) {
            for (int count = 0; count < budget && next < TOTAL; count++, next++) {
                Column column = reader.read(region.x(next), region.z(next));
                if (column != null) {
                    available++;
                    cells[next] = column.surface();
                }
            }
            if (next == TOTAL && result == null) result = new Snapshot(region, cells, available);
            return result;
        }
    }

    private static Summary summarize(Surface[] cells, int available) {
        int min = Integer.MAX_VALUE;
        int max = Integer.MIN_VALUE;
        int count = 0;
        Map<String, Material> materials = new HashMap<>();
        for (Surface cell : cells) {
            if (cell == null) continue;
            min = Math.min(min, cell.y());
            max = Math.max(max, cell.y());
            count++;
            materials.compute(cell.block(), (id, material) ->
                    new Material(id, cell.color(), material == null ? 1 : material.count() + 1));
        }
        if (count == 0) return new Summary(available, 0, 0, 0, List.of(), List.of());

        int[] bands = new int[BANDS];
        for (Surface cell : cells) {
            if (cell != null) bands[(int) ((long) (cell.y() - min) * BANDS / (max - min + 1))]++;
        }
        List<Integer> elevations = new ArrayList<>(BANDS);
        for (int band : bands) elevations.add(band);
        var sorted = materials.values().stream()
                .sorted(Comparator.comparingInt(Material::count).reversed().thenComparing(Material::id)).toList();
        return new Summary(available, count, min, max, elevations, sorted);
    }
}
