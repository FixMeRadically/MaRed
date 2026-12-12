package com.fixmer.mared.handbook;

import java.util.ArrayList;
import java.util.List;

/** A section is built by its provider and read through immutable snapshots. */
public final class MaredHandbookSection {
    public final String id;
    public final String name;
    public final String parent;
    public final boolean vanilla;
    public final int order;

    private final List<MaredHandbookEntry> entries = new ArrayList<>();
    private List<MaredHandbookEntry> snapshot = List.of();

    public MaredHandbookSection(String id, String name, String parent, int order, boolean vanilla) {
        this.id = id;
        this.name = name;
        this.parent = parent;
        this.order = order;
        this.vanilla = vanilla;
    }

    public synchronized void addEntry(MaredHandbookEntry entry) {
        if (entry == null) return;
        entries.add(entry);
        snapshot = null;
    }

    public synchronized List<MaredHandbookEntry> entries() {
        if (snapshot == null) snapshot = List.copyOf(entries);
        return snapshot;
    }

    public synchronized int size() { return entries.size(); }
    public synchronized boolean isEmpty() { return entries.isEmpty(); }
}
