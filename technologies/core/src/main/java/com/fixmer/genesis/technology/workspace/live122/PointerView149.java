package com.fixmer.genesis.technology.workspace.live122;

import com.fixmer.genesis.technology.workspace.collaboration121.CollaborativeDocument121.Id;
import com.fixmer.genesis.technology.workspace.collaboration121.WorkspacePolicy121;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.UUID;
import java.util.function.LongSupplier;

/** Transient document pointers with bounded, frame-rate-independent interpolation. */
public final class PointerView149 {
    private static final long TTL = 2_000_000_000L;

    public record Row(String actor, String path, String label, int rgb, String anchor, int dx, int dy) {}
    public record Sample(Row row, Id anchor) {}

    public static final class Motion {
        private long lastFrame;
        private String surface;
        private double x;
        private double y;

        public int[] position(String surface, double targetX, double targetY, long now, double cadence) {
            double dt = (now - lastFrame) / 1e9;
            if (!surface.equals(this.surface) || dt > 1) {
                x = targetX;
                y = targetY;
                this.surface = surface;
            } else {
                double weight = -Math.expm1(-Math.max(0, dt) / Math.clamp(cadence * .65, .025, .08));
                x += (targetX - x) * weight;
                y += (targetY - y) * weight;
            }
            lastFrame = now;
            return new int[] {(int) Math.round(x), (int) Math.round(y)};
        }
    }

    private static final class Entry {
        String wire;
        Sample sample;
        long at;
        double cadence = .05;
        final Motion[] panes = {new Motion(), new Motion()};

        Entry(String wire, Sample sample, long at) {
            this.wire = wire;
            this.sample = sample;
            this.at = at;
        }
    }

    private final Map<String, Entry> peers = new TreeMap<>();
    private final LongSupplier clock;
    private final LinkedHashSet<String> retiredEpochs = new LinkedHashSet<>();
    private String epoch;
    private long snapshotSequence;
    private final LinkedHashMap<String, Long> deltaSequences = new LinkedHashMap<>();
    private boolean changed;
    private List<Row> rows = List.of();
    private Map<String, List<Sample>> files = Map.of();

    public PointerView149(LongSupplier clock) {
        this.clock = Objects.requireNonNull(clock);
    }

    public void clear175() {
        peers.clear();
        retiredEpochs.clear();
        epoch = null;
        snapshotSequence = 0;
        deltaSequences.clear();
        changed = false;
        rows = List.of();
        files = Map.of();
    }

    public void orderedDelta175(String wire, long sequence, String epoch) {
        if (!acceptEpoch(sequence, epoch) || sequence <= snapshotSequence) return;
        long now = clock.getAsLong();
        prune(now);
        for (var lines = wire.lines().iterator(); lines.hasNext();) {
            String row = lines.next();
            String actor = actor(row);
            if (sequence <= deltaSequences.getOrDefault(actor, 0L)) continue;
            if (row.length() == actor.length()) {
                if (!validActor(actor)) continue;
                changed |= peers.remove(actor) != null;
            } else if (!accept(peers, row, actor, now)) {
                continue;
            }
            deltaSequences.putLast(actor, sequence);
            if (deltaSequences.size() > 2 * WorkspacePolicy121.MAX_MEMBERS) deltaSequences.pollFirstEntry();
        }
    }

    /** A delayed snapshot replaces older entries and preserves any newer samples or removals. */
    public void orderedSnapshot(String wire, long sequence, String epoch) {
        if (!acceptEpoch(sequence, epoch) || sequence <= snapshotSequence) return;
        snapshotSequence = sequence;
        deltaSequences.values().removeIf(update -> update <= sequence);
        replace(wire);
    }

    private boolean acceptEpoch(long sequence, String nextEpoch) {
        if (sequence <= 0 || nextEpoch == null || nextEpoch.isEmpty() || retiredEpochs.contains(nextEpoch)) return false;
        if (nextEpoch.equals(epoch)) return true;
        if (epoch != null) {
            retiredEpochs.add(epoch);
            if (retiredEpochs.size() > 4) retiredEpochs.removeFirst();
            peers.clear();
            changed = true;
        }
        epoch = nextEpoch;
        snapshotSequence = 0;
        deltaSequences.clear();
        return true;
    }

    public void snapshot(String wire) {
        if (epoch == null) replace(wire);
    }

    private void replace(String wire) {
        long now = clock.getAsLong();
        prune(now);
        var replacement = new TreeMap<String, Entry>();
        peers.forEach((actor, entry) -> {
            if (deltaSequences.containsKey(actor)) replacement.put(actor, entry);
        });
        for (var lines = wire.lines().iterator(); lines.hasNext();) {
            String row = lines.next();
            String actor = actor(row);
            if (row.length() > actor.length() && !deltaSequences.containsKey(actor))
                accept(replacement, row, actor, now);
        }
        changed |= !peers.keySet().equals(replacement.keySet());
        peers.clear();
        peers.putAll(replacement);
    }

    public void delta(String wire) {
        if (epoch != null) return;
        long now = clock.getAsLong();
        prune(now);
        for (var lines = wire.lines().iterator(); lines.hasNext();) {
            String row = lines.next();
            String actor = actor(row);
            if (row.length() == actor.length()) changed |= peers.remove(actor) != null;
            else accept(peers, row, actor, now);
        }
    }

    private static String actor(String wire) {
        int separator = wire.indexOf('|');
        return separator < 0 ? wire : wire.substring(0, separator);
    }

    private static boolean validActor(String actor) {
        try { return UUID.fromString(actor).toString().equals(actor); }
        catch (IllegalArgumentException invalid) { return false; }
    }

    private boolean accept(Map<String, Entry> target, String wire, String actor, long now) {
        if (target.size() >= WorkspacePolicy121.MAX_MEMBERS && !target.containsKey(actor)) return false;
        Entry old = peers.get(actor);
        if (old != null && old.wire.equals(wire)) {
            old.at = now;
            target.put(actor, old);
            return true;
        }

        Sample sample = parse(wire, actor);
        if (sample == null) return false;
        if (old == null) {
            target.put(actor, new Entry(wire, sample, now));
            changed = true;
        } else {
            if (!old.sample.equals(sample)) {
                double gap = (now - old.at) / 1e9;
                if (gap > 0 && gap < .5) old.cadence = Math.clamp((old.cadence + gap) * .5, .04, .12);
                old.sample = sample;
                changed = true;
            }
            old.wire = wire;
            old.at = now;
            target.put(actor, old);
        }
        return true;
    }

    private static Sample parse(String wire, String actor) {
        String[] fields = wire.split("\\|", -1);
        if (fields.length != 8 || fields[2].length() > 48 || fields[2].chars().anyMatch(Character::isISOControl) || !validActor(actor)) return null;
        try {
            String path = WorkspacePolicy121.path(fields[1]);
            int rgb = Integer.parseInt(fields[3]);
            int dx = Integer.parseInt(fields[5]);
            int dy = Integer.parseInt(fields[6]);
            if (rgb < 0 || rgb > 0xffffff || dx < -64 || dx > 64 || dy < 0 || dy > 16) return null;
            return new Sample(new Row(actor, path, fields[2], rgb, fields[4], dx, dy), WorkspaceCodec122.id(fields[4]));
        } catch (IllegalArgumentException invalid) {
            return null;
        }
    }

    private void prune(long now) {
        changed |= peers.values().removeIf(entry -> now - entry.at > TTL);
    }

    private void refresh() {
        prune(clock.getAsLong());
        if (!changed) return;
        var next = new HashMap<String, List<Sample>>();
        var all = new ArrayList<Row>(peers.size());
        for (Entry entry : peers.values()) {
            Row row = entry.sample.row();
            all.add(row);
            next.computeIfAbsent(row.path(), ignored -> new ArrayList<>()).add(entry.sample);
        }
        next.replaceAll((path, samples) -> List.copyOf(samples));
        files = next;
        rows = List.copyOf(all);
        changed = false;
    }

    public List<Row> visible() {
        refresh();
        return rows;
    }

    public List<Sample> samples(String path) {
        refresh();
        return files.getOrDefault(path, List.of());
    }

    public int[] position(String actor, String surface, double x, double y) {
        return position(actor, 0, surface, x, y);
    }

    public int[] position(String actor, int pane, String surface, double x, double y) {
        Entry entry = peers.get(actor);
        if (entry == null) return new int[] {(int) Math.round(x), (int) Math.round(y)};
        return entry.panes[pane].position(surface, x, y, clock.getAsLong(), entry.cadence);
    }
}
