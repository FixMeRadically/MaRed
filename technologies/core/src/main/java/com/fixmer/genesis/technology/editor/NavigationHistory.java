package com.fixmer.genesis.technology.editor;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/** Bounded navigation with a forward branch that resets after a new destination. */
public final class NavigationHistory<T> {
    private final List<T> entries = new ArrayList<>();
    private final int capacity;
    private int index = -1;

    public NavigationHistory(int capacity) {
        if (capacity < 1) throw new IllegalArgumentException("Empty history");
        this.capacity = capacity;
    }

    public T current() { return index < 0 ? null : entries.get(index); }
    public boolean canBack() { return index > 0; }
    public boolean canForward() { return index + 1 < entries.size(); }
    public T back() { return canBack() ? entries.get(--index) : null; }
    public T forward() { return canForward() ? entries.get(++index) : null; }

    public void replaceCurrent(T entry) {
        Objects.requireNonNull(entry);
        if (index < 0) visit(entry);
        else entries.set(index, entry);
    }

    public void visit(T entry) {
        Objects.requireNonNull(entry);
        if (entry.equals(current())) return;
        entries.subList(index + 1, entries.size()).clear();
        entries.add(entry);
        if (entries.size() > capacity) entries.removeFirst();
        index = entries.size() - 1;
    }
}
