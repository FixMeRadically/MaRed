package com.fixmer.genesis.technology.editor;

import java.util.ArrayList;
import java.util.List;

/** Connectors for the visible preorder rows of a forest. Columns start at zero. */
public final class FileTreeBranches {
    private FileTreeBranches() {}

    public record Row(List<Integer> continuingColumns, boolean lastSibling, boolean expanded) {}

    public static List<Row> layout(int[] depth) {
        int n = depth.length;
        int[] pending = new int[n];
        boolean[] hasSibling = new boolean[n];
        int size = 0;
        for (int i = n - 1; i >= 0; i--) {
            if (depth[i] < 0 || (i == 0 ? depth[i] != 0 : depth[i] > depth[i - 1] + 1))
                throw new IllegalArgumentException("Invalid depth in the file tree");
            while (size > 0 && depth[pending[size - 1]] > depth[i]) size--;
            hasSibling[i] = size > 0 && depth[pending[size - 1]] == depth[i];
            pending[size++] = i;
        }
        boolean[] continuation = new boolean[n];
        var result = new ArrayList<Row>(n);
        for (int i = 0; i < n; i++) {
            int level = depth[i];
            var columns = new ArrayList<Integer>();
            for (int parent = 1; parent < level; parent++) {
                if (continuation[parent]) columns.add(parent - 1);
            }
            continuation[level] = hasSibling[i];
            result.add(new Row(List.copyOf(columns), !hasSibling[i], i + 1 < n && depth[i + 1] > level));
        }
        return List.copyOf(result);
    }
}
