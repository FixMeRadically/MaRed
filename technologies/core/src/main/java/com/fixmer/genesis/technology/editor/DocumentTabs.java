package com.fixmer.genesis.technology.editor;

import com.fixmer.genesis.technology.editor.EditorLayout.Rect;
import java.util.ArrayList;
import java.util.List;

/** Keeps the selected document reachable even when one tab is wider than the strip. */
public final class DocumentTabs {
    private DocumentTabs() {}

    public record Tab(int index, Rect bounds) {}
    public record Strip(List<Tab> tabs, Rect previous, Rect next, int first, boolean more) {}

    public static Strip layout(Rect bar, int[] widths, int requested, int reveal) {
        long total = 0;
        for (int width : widths) total += Math.max(1,width)+1L;
        boolean overflow = widths.length > 1 && total-1 > bar.width();
        int control = overflow && bar.width() >= 70 ? 18 : 0;
        int right = bar.right()-control*2;
        int span = right-bar.x();
        int first = overflow ? Math.clamp(requested,0,widths.length-1) : 0;
        if (overflow && reveal >= 0 && reveal < widths.length) {
            first = reveal;
            int occupied = Math.max(1,widths[reveal]);
            while (first > 0 && (long)occupied + Math.max(1,widths[first-1]) + 1 <= span)
                occupied += Math.max(1,widths[--first])+1;
        }
        var tabs = new ArrayList<Tab>();
        int x = bar.x(), i = first;
        for (; i < widths.length && x < right; i++) {
            int w = Math.max(1,widths[i]);
            if (!tabs.isEmpty() && w > right-x) break;
            w = Math.min(w,right-x);
            tabs.add(new Tab(i,new Rect(x,bar.y(),w,bar.height())));
            x += w+1;
        }
        return new Strip(List.copyOf(tabs),new Rect(right,bar.y(),control,bar.height()),
                new Rect(right+control,bar.y(),control,bar.height()),first,i<widths.length);
    }
}
