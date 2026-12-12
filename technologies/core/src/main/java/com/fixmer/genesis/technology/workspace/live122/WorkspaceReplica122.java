package com.fixmer.genesis.technology.workspace.live122;

import com.fixmer.genesis.technology.workspace.collaboration121.CollaborativeDocument121;

import java.io.IOException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;

/** Optimistic document and batches with stable request IDs. Owned by one application thread. */
public final class WorkspaceReplica122 {
    private static final int BATCH_SIZE = 256;
    private static final int MAX_PENDING = 256;
    private static final int MAX_GRANTS = 16;

    public record Pending(UUID request, String batch, String lease) {}
    private record Grant(String token, long next, long last) {}

    /** Immutable state that can be encoded by a background writer. */
    public static final class Checkpoint {
        private final CollaborativeDocument121.Snapshot confirmed;
        private final String target;
        private final List<Pending> pending;
        private final List<Grant> grants;

        private Checkpoint(CollaborativeDocument121.Snapshot confirmed, String target,
                           List<Pending> pending, List<Grant> grants) {
            this.confirmed = confirmed;
            this.target = target;
            this.pending = pending;
            this.grants = grants;
        }

        public Map<String, String> encode() throws IOException {
            var queue = new StringBuilder();
            for (var edit : pending) {
                queue.append(edit.request).append('|').append(edit.batch).append('|').append(edit.lease).append('\n');
            }
            var leases = new StringBuilder();
            for (var grant : grants) {
                leases.append(grant.next).append('|').append(grant.last).append('|').append(grant.token).append('\n');
            }
            return Map.of("document", WorkspaceCodec122.document(confirmed), "target", target,
                          "queue", queue.toString(), "grants", leases.toString());
        }
    }

    private final UUID actor;
    private final ArrayDeque<Pending> pending = new ArrayDeque<>();
    private final ArrayList<Grant> grants = new ArrayList<>();
    private CollaborativeDocument121.Snapshot confirmed;
    private CollaborativeDocument121 optimistic;
    private Set<CollaborativeDocument121.Id> confirmedIds;
    private long version;

    public WorkspaceReplica122(UUID actor, CollaborativeDocument121.Snapshot snapshot) {
        this.actor = actor;
        confirmed = snapshot;
        optimistic = new CollaborativeDocument121(snapshot);
    }

    public void grant(String token, long first, long last) {
        if (token.isEmpty() || token.length() > 4096 || first < 1 || last < first
                || last == Long.MAX_VALUE || last - first > 4095) {
            throw new IllegalArgumentException("LEASE");
        }
        for (var grant : grants) {
            if (grant.token.equals(token)) {
                if (grant.last != last || first > grant.next) throw new IllegalArgumentException("LEASE");
                return;
            }
            if (first <= grant.last && last >= grant.next) throw new IllegalArgumentException("LEASE_OVERLAP");
        }
        grants.add(new Grant(token, first, last));
        if (grants.size() > MAX_GRANTS) grants.removeFirst();
        version++;
    }

    public long version148() { return version; }
    public long confirmedRevision148() { return confirmed.revision(); }
    public int pendingCount130() { return pending.size(); }
    public boolean pending() { return !pending.isEmpty(); }
    public Pending first() { return pending.peekFirst(); }
    public CollaborativeDocument121 document() { return optimistic; }
    public String text() { return optimistic.text(); }

    public CollaborativeDocument121.Id confirmedAnchor130(CollaborativeDocument121.Id id) {
        if (id.equals(CollaborativeDocument121.ROOT)) return id;
        if (confirmedIds == null) {
            confirmedIds = new HashSet<>();
            for (var node : confirmed.nodes()) confirmedIds.add(node.id());
        }
        if (confirmedIds.contains(id)) return id;
        var visible = optimistic.visibleIds();
        for (int index = visible.indexOf(id) - 1; index >= 0; index--) {
            if (confirmedIds.contains(visible.get(index))) return visible.get(index);
        }
        return CollaborativeDocument121.ROOT;
    }

    /** Turn the local text change into exact operations, if the current leases allow it. */
    public boolean prepare(String target) throws IOException {
        String current = text();
        if (current.equals(target)) return true;
        int[] old = current.codePoints().toArray();
        int[] next = target.codePoints().toArray();
        if (next.length > 16384) throw new IOException("TEXT_LIMIT");
        for (int point : next) {
            if (point == 0 || point >= 0xD800 && point <= 0xDFFF) throw new IOException("UNICODE");
        }

        int start = 0;
        while (start < old.length && start < next.length && old[start] == next[start]) start++;
        int oldEnd = old.length;
        int newEnd = next.length;
        while (oldEnd > start && newEnd > start && old[oldEnd - 1] == next[newEnd - 1]) {
            oldEnd--;
            newEnd--;
        }
        int batches = (Math.max(oldEnd - start, newEnd - start) + BATCH_SIZE - 1) / BATCH_SIZE;
        if (pending.size() + batches + grants.size() > MAX_PENDING) throw new IOException("LOCAL_LIMIT");

        long maxClock = optimistic.maxClock();
        if (maxClock == Long.MAX_VALUE) throw new IOException("LIMIT");
        var reservations = new ArrayList<Grant>(grants.size());
        long available = 0;
        for (var grant : grants) {
            long nextClock = Math.min(grant.last + 1, Math.max(grant.next, maxClock + 1));
            reservations.add(new Grant(grant.token, nextClock, grant.last));
            available += grant.last - nextClock + 1;
        }
        if (available < newEnd - start || reservations.isEmpty()) return false;

        var visible = optimistic.visibleIds();
        var deletes = visible.subList(start, oldEnd);
        var anchor = start == 0 ? CollaborativeDocument121.ROOT : visible.get(start - 1);
        var generated = new ArrayList<Pending>();
        var edited = optimistic.copy();
        int inserted = start;
        int removed = 0;
        int reservation = 0;
        while (inserted < newEnd || removed < deletes.size()) {
            while (reservation < reservations.size() - 1
                    && reservations.get(reservation).next > reservations.get(reservation).last) {
                reservation++;
            }
            var grant = reservations.get(reservation);
            var inserts = new ArrayList<CollaborativeDocument121.Insert>();
            long clock = grant.next;
            while (inserted < newEnd && inserts.size() < BATCH_SIZE && clock <= grant.last) {
                var id = new CollaborativeDocument121.Id(actor, clock++);
                inserts.add(new CollaborativeDocument121.Insert(id, anchor, next[inserted++]));
                anchor = id;
            }
            reservations.set(reservation, new Grant(grant.token, clock, grant.last));
            int removeEnd = Math.min(removed + BATCH_SIZE, deletes.size());
            var batch = new CollaborativeDocument121.Batch(actor, inserts, deletes.subList(removed, removeEnd));
            removed = removeEnd;
            edited.apply(batch);
            generated.add(new Pending(UUID.randomUUID(), WorkspaceCodec122.batch(batch), grant.token));
        }
        if (!edited.text().equals(target)) throw new IOException("LOCAL_ORDER");

        grants.clear();
        grants.addAll(reservations);
        pending.addAll(generated);
        optimistic = edited;
        version++;
        return true;
    }

    /** Apply a small, revision-bound wire change. A gap requires an ordinary SYNC snapshot. */
    public boolean mergeDelta175(long base, long revision, CollaborativeDocument121.Batch batch) throws IOException {
        if (revision <= confirmed.revision()) return true;
        var document = applyDelta(base, revision, batch);
        if (document == null) return false;
        var snapshot = document.snapshot();
        replayPending(document, pending.iterator());
        install(snapshot, document);
        return true;
    }

    private CollaborativeDocument121 applyDelta(long base, long revision,
                                                 CollaborativeDocument121.Batch batch) throws IOException {
        if (base != confirmed.revision() || revision != base + 1) return null;
        try {
            var document = new CollaborativeDocument121(confirmed);
            if (!document.apply(batch) || document.revision() != revision) throw new IOException("DELTA_REVISION");
            return document;
        } catch (IllegalArgumentException bad) {
            throw new IOException("DELTA_DEPENDENCY", bad);
        }
    }

    public void acknowledgeDelta175(UUID request, long base, long revision, CollaborativeDocument121.Batch batch)
            throws IOException {
        if (revision <= confirmed.revision()) {
            acknowledge(request, confirmed);
            return;
        }
        var document = applyDelta(base, revision, batch);
        if (document == null) throw new IOException("DELTA_GAP");
        acknowledge(request, document.snapshot(), document);
    }

    public void acknowledge(UUID request, CollaborativeDocument121.Snapshot snapshot) throws IOException {
        var accepted = snapshot.revision() <= confirmed.revision() ? confirmed : snapshot;
        acknowledge(request, accepted, null);
    }

    private void acknowledge(UUID request, CollaborativeDocument121.Snapshot accepted,
                             CollaborativeDocument121 document) throws IOException {
        var iterator = pending.iterator();
        if (!iterator.hasNext()) throw new IOException("ACK");
        var head = iterator.next();
        if (!head.request.equals(request)) throw new IOException("ACK");

        var local = document == null ? new CollaborativeDocument121(accepted) : document;
        if (!local.containsBatch150(WorkspaceCodec122.batch(actor, head.batch))) throw new IOException("ACK");
        replayPending(local, iterator);
        pending.removeFirst();
        install(accepted, local);
    }

    public void merge(CollaborativeDocument121.Snapshot snapshot) throws IOException {
        if (snapshot.revision() <= confirmed.revision()) return;
        var local = new CollaborativeDocument121(snapshot);
        replayPending(local, pending.iterator());
        install(snapshot, local);
    }

    private void replayPending(CollaborativeDocument121 document, Iterator<Pending> edits) throws IOException {
        while (edits.hasNext()) document.apply(WorkspaceCodec122.batch(actor, edits.next().batch));
    }

    private void install(CollaborativeDocument121.Snapshot snapshot, CollaborativeDocument121 local) {
        if (confirmed != snapshot) confirmedIds = null;
        confirmed = snapshot;
        optimistic = local;
        version++;
    }

    public Checkpoint snapshotCheckpoint(String target) {
        return new Checkpoint(confirmed, target, List.copyOf(pending), List.copyOf(grants));
    }

    public Map<String, String> checkpoint(String target) throws IOException {
        return snapshotCheckpoint(target).encode();
    }

    public record Recovery(WorkspaceReplica122 replica, String target, String epoch, boolean stale) {}

    /** Recover pending operations and keep uncaptured text relative to its original document. */
    public static Recovery recover(UUID actor, Map<String, String> saved, String currentEpoch,
                                   CollaborativeDocument121.Snapshot snapshot) throws IOException {
        var checkpoint = new TreeMap<>(saved);
        String epoch = checkpoint.remove("epoch");
        String target = checkpoint.get("target");
        if (epoch == null || target == null || !UUID.fromString(epoch).toString().equals(epoch)) {
            throw new IOException("CACHE");
        }
        var replica = restore(actor, checkpoint);
        boolean dirty = !target.equals(replica.text());
        if (!currentEpoch.equals(epoch)) {
            var replacement = new WorkspaceReplica122(actor, snapshot);
            if (dirty || replica.pending()) return new Recovery(replacement, target, epoch, true);
            return new Recovery(replacement, replacement.text(), currentEpoch, false);
        }
        // Capturing the text after replacing its base would convert remote edits into local deletions.
        if (dirty) return new Recovery(replica, target, epoch, false);
        replica.merge(snapshot);
        return new Recovery(replica, replica.text(), epoch, false);
    }

    public static WorkspaceReplica122 restore(UUID actor, Map<String, String> saved) throws IOException {
        if (!saved.keySet().equals(Set.of("document", "target", "queue", "grants"))) throw new IOException("CACHE");
        var replica = new WorkspaceReplica122(actor, WorkspaceCodec122.document(saved.get("document")));
        for (String row : saved.get("queue").lines().toList()) {
            if (row.isEmpty()) continue;
            String[] fields = row.split("\\|", -1);
            if (replica.pending.size() >= MAX_PENDING || fields.length != 3) throw new IOException("CACHE");
            var batch = WorkspaceCodec122.batch(actor, fields[1]);
            replica.pending.add(new Pending(UUID.fromString(fields[0]), fields[1], fields[2]));
            replica.optimistic.apply(batch);
        }
        for (String row : saved.get("grants").lines().toList()) {
            if (row.isEmpty()) continue;
            String[] fields = row.split("\\|", -1);
            if (replica.grants.size() >= MAX_GRANTS || fields.length != 3) throw new IOException("CACHE");
            long next = Long.parseLong(fields[0]);
            long last = Long.parseLong(fields[1]);
            if (next < 1 || last < 0 || last == Long.MAX_VALUE || next > last + 1) throw new IOException("CACHE");
            replica.grants.add(new Grant(fields[2], next, last));
        }
        return replica;
    }
}
