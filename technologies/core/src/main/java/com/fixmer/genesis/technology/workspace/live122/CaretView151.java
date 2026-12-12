package com.fixmer.genesis.technology.workspace.live122;

import com.fixmer.genesis.technology.workspace.collaboration121.CollaborativeDocument121.Id;
import com.fixmer.genesis.technology.workspace.collaboration121.WorkspacePolicy121;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.StringJoiner;
import java.util.TreeMap;
import java.util.UUID;
import java.util.function.LongSupplier;

/** Keeps recent caret positions, with decoded snapshots for renderers and legacy presence replies. */
public final class CaretView151 {
    private static final long TTL = 6_000_000_000L;

    public record Row(String actor, String path, String label, int rgb, Id anchor, Id selection) {}

    public static final class Snapshot {
        private static final Snapshot EMPTY = new Snapshot(List.of());
        private final List<Row> rows;
        private final Map<String, List<Row>> files = new HashMap<>();

        private Snapshot(List<Row> rows) {
            this.rows = List.copyOf(rows);
            for (Row row : rows) files.computeIfAbsent(row.path(), ignored -> new ArrayList<>()).add(row);
            files.replaceAll((path, positions) -> List.copyOf(positions));
        }

        public List<Row> rows() { return rows; }
        public List<Row> at(String path) { return files.getOrDefault(path, List.of()); }

        public static Snapshot decode(String wire) {
            if (wire.isEmpty()) return EMPTY;
            var rows = new TreeMap<String, Row>();
            for (var lines = wire.lines().iterator(); lines.hasNext();) {
                Row row = parse(lines.next());
                if (row != null && (rows.size() < WorkspacePolicy121.MAX_MEMBERS || rows.containsKey(row.actor())))
                    rows.put(row.actor(), row);
            }
            return rows.isEmpty() ? EMPTY : new Snapshot(List.copyOf(rows.values()));
        }
    }

    private record Entry(String wire, Row row, long sequence, String session, long time) {}

    private final Map<String, Entry> entries = new TreeMap<>();
    private final LongSupplier clock;
    private Snapshot snapshot = Snapshot.EMPTY;
    private boolean changed;

    public CaretView151(LongSupplier clock) {
        this.clock = Objects.requireNonNull(clock);
    }

    public void clear() {
        entries.clear();
        snapshot = Snapshot.EMPTY;
        changed = false;
    }

    public void remove(String actor) {
        Entry old = entries.get(actor);
        if (old == null || old.row() == null) return;
        entries.put(actor, new Entry("", null, old.sequence(), old.session(), clock.getAsLong()));
        changed = true;
    }

    public void delta(String wire, long sequence, String session) {
        if (sequence <= 0 || session == null || wire.isEmpty()) return;
        int separator = wire.indexOf('|');
        String actor = separator < 0 ? wire : wire.substring(0, separator);
        long now = clock.getAsLong();
        expire(now);
        Entry old = entries.get(actor);
        if (old != null && session.equals(old.session()) && sequence <= old.sequence()) return;
        if (old == null && entries.size() >= WorkspacePolicy121.MAX_MEMBERS) return;

        Row row;
        if (old != null && wire.equals(old.wire())) {
            row = old.row();
        } else if (separator >= 0) {
            row = parse(wire);
            if (row == null) return;
        } else {
            try { UUID.fromString(actor); }
            catch (IllegalArgumentException invalid) { return; }
            row = null;
        }
        // Keep the sender's sequence when its position becomes hidden or it leaves.
        entries.put(actor, new Entry(row == null ? "" : wire, row, sequence, session, now));
        changed |= old == null ? row != null : !Objects.equals(old.row(), row);
    }

    public Snapshot snapshot() {
        expire(clock.getAsLong());
        if (changed) {
            var rows = entries.values().stream().map(Entry::row).filter(Objects::nonNull).toList();
            snapshot = rows.isEmpty() ? Snapshot.EMPTY : new Snapshot(rows);
            changed = false;
        }
        return snapshot;
    }

    public String rows() {
        expire(clock.getAsLong());
        var wire = new StringJoiner("\n");
        for (Entry entry : entries.values()) if (entry.row() != null) wire.add(entry.wire());
        return wire.toString();
    }

    private void expire(long now) {
        for (var it = entries.values().iterator(); it.hasNext();) {
            Entry entry = it.next();
            if (now - entry.time() >= TTL) {
                changed |= entry.row() != null;
                it.remove();
            }
        }
    }

    private static Row parse(String wire) {
        String[] fields = wire.split("\\|", -1);
        if (fields.length != 6 || fields[2].length() > 50 || fields[2].chars().anyMatch(Character::isISOControl))
            return null;
        try {
            UUID.fromString(fields[0]);
            String path = WorkspacePolicy121.path(fields[1]);
            int rgb = Integer.parseInt(fields[3]);
            if (rgb < 0 || rgb > 0xffffff) return null;
            return new Row(fields[0], path, fields[2], rgb, WorkspaceCodec122.id(fields[4]), WorkspaceCodec122.id(fields[5]));
        } catch (IllegalArgumentException invalid) {
            return null;
        }
    }
}
