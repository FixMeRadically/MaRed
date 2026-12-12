package com.fixmer.genesis.technology.workspace.live122;

import com.fixmer.genesis.technology.workspace.collaboration121.CollaborativeDocument121.Id;
import com.fixmer.genesis.technology.workspace.collaboration121.WorkspacePolicy121;
import com.fixmer.genesis.technology.workspace.collaboration121.WorkspacePolicy121.Capability;
import com.fixmer.genesis.technology.workspace.collaboration121.WorkspacePolicy121.Panel;

import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.StringJoiner;
import java.util.TreeMap;
import java.util.UUID;
import java.util.function.LongSupplier;

/** Document-anchored pointers scoped to a project, with access checks on each recipient. */
public final class WorkspacePointers148 {
    private static final long TTL = 2_000_000_000L;
    private static final int MAX_POINTERS = 2048;

    private record Pointer(String path, String label, int color, Id anchor, int dx, int dy, long at) {
        String wire(UUID actor) {
            return actor + "|" + path + "|" + label + "|" + color + "|" + WorkspaceCodec122.id(anchor) + "|" + dx + "|" + dy + "|148";
        }
    }

    private final Map<UUID, Map<UUID, Pointer>> rooms = new HashMap<>();
    private final LongSupplier clock;
    private int size;

    public WorkspacePointers148(LongSupplier clock) {
        this.clock = Objects.requireNonNull(clock);
    }

    public synchronized void update(UUID room, UUID actor, String path, String label, int color, Id anchor, int dx, int dy) {
        WorkspacePolicy121.path(path);
        Objects.requireNonNull(anchor);
        if (label == null || label.isBlank() || label.length() > 48 || label.chars().anyMatch(c -> Character.isISOControl(c) || c == '|')
            || color < 0 || color > 0xffffff || dx < -64 || dx > 64 || dy < 0 || dy > 16)
            throw new IllegalArgumentException("PRESENCE");

        var present = rooms.get(room);
        if (present == null || !present.containsKey(actor)) {
            if (size >= MAX_POINTERS) prune();
            if (size >= MAX_POINTERS) throw new IllegalArgumentException("LIMIT");
            present = rooms.computeIfAbsent(room, ignored -> new TreeMap<>());
            size++;
        }
        present.put(actor, new Pointer(path, label, color, anchor, dx, dy, clock.getAsLong()));
    }

    public synchronized void remove(UUID room, UUID actor) {
        var present = rooms.get(room);
        if (present == null || present.remove(actor) == null) return;
        size--;
        if (present.isEmpty()) rooms.remove(room);
    }

    public synchronized String visible(UUID room, WorkspacePolicy121 policy, UUID viewer) {
        var present = rooms.get(room);
        if (present == null) return "";
        long now = clock.getAsLong();
        var rows = new StringJoiner("\n");
        present.forEach((actor, pointer) -> {
            if (visible(pointer, policy, viewer, actor, now)) rows.add(pointer.wire(actor));
        });
        return rows.toString();
    }

    public synchronized String changes(UUID room, WorkspacePolicy121 policy, UUID viewer, Collection<UUID> changedActors) {
        var present = rooms.getOrDefault(room, Map.of());
        long now = clock.getAsLong();
        var rows = new StringJoiner("\n");
        for (UUID actor : changedActors) {
            if (actor.equals(viewer)) continue;
            Pointer pointer = present.get(actor);
            rows.add(visible(pointer, policy, viewer, actor, now) ? pointer.wire(actor) : actor.toString());
        }
        return rows.toString();
    }

    private static boolean visible(Pointer pointer, WorkspacePolicy121 policy, UUID viewer, UUID actor, long now) {
        return pointer != null && now - pointer.at() <= TTL
            && policy.allows(actor, Capability.READ, pointer.path()) && policy.panel(actor, Panel.CODE, pointer.path())
            && policy.allows(viewer, Capability.READ, pointer.path()) && policy.panel(viewer, Panel.CODE, pointer.path());
    }

    private void prune() {
        long now = clock.getAsLong();
        for (var it = rooms.values().iterator(); it.hasNext();) {
            var present = it.next();
            int before = present.size();
            present.values().removeIf(pointer -> now - pointer.at() > TTL);
            size -= before - present.size();
            if (present.isEmpty()) it.remove();
        }
    }
}
