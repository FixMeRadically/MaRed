package com.fixmer.genesis.technology.creation;

import java.util.Comparator;
import java.util.HashMap;
import java.util.Map;

public final class ArtworkPalette {
    private ArtworkPalette() {}

    // The frequency ordering follows the palette shared by the Blank Canvas art editors.
    public static int[] used(int limit, int[]... images) {
        var counts = new HashMap<Integer, Integer>();
        for (int[] image : images) {
            for (int color : image) if (color >>> 24 != 0) counts.merge(color, 1, Integer::sum);
        }
        return counts.entrySet().stream()
            .sorted(Map.Entry.<Integer, Integer>comparingByValue(Comparator.reverseOrder())
                .thenComparing(Map.Entry.comparingByKey(Integer::compareUnsigned)))
            .limit(limit).mapToInt(Map.Entry::getKey).toArray();
    }

    public static String gimp(int[] colors) {
        var palette = new StringBuilder("GIMP Palette\nName: MaRed terrain\nColumns: 8\n");
        for (int color : colors) {
            palette.append((color >> 16) & 255).append('\t').append((color >> 8) & 255)
                .append('\t').append(color & 255).append('\n');
        }
        return palette.toString();
    }
}
