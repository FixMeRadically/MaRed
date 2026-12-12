package com.fixmer.genesis.technology.workspace.live122;

import java.io.IOException;
import java.nio.file.Path;
import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/** Ordered, background access to a client's Workspace draft store. Share one instance per cache root. */
public final class WorkspaceDraftIO implements AutoCloseable {
    public record Key(UUID actor, String store, UUID project, String path) {}

    public record Opened(WorkspaceReplica122.Recovery recovery, String serverText, Exception cacheError) {}

    private record Write(String epoch, WorkspaceReplica122.Checkpoint checkpoint) {}

    private static final class QueuedWrite {
        private Write value;
        private CompletableFuture<Void> completion;

        private QueuedWrite(Write value) { this.value = value; }
    }

    private final WorkspaceCache122 cache;
    private final ThreadPoolExecutor worker;
    private final Map<Key, QueuedWrite> replaceable = new HashMap<>();

    public WorkspaceDraftIO(Path root) {
        this(root, runnable -> {
            var thread = new Thread(runnable, "Genesis-workspace-drafts");
            thread.setDaemon(true);
            return thread;
        });
    }

    WorkspaceDraftIO(Path root, ThreadFactory threads) {
        cache = new WorkspaceCache122(root);
        worker = new ThreadPoolExecutor(1, 1, 0, TimeUnit.MILLISECONDS, new ArrayBlockingQueue<>(64), threads);
    }

    /** Recovery and decoding happen on the writer so reopening reads the latest queued draft. */
    public synchronized CompletableFuture<Opened> open(Key key, String epoch, String document, boolean discard) {
        replaceable.remove(key);
        return enqueue(() -> {
            var snapshot = WorkspaceCodec122.document(document);
            var replica = new WorkspaceReplica122(key.actor, snapshot);
            var fallback = new WorkspaceReplica122.Recovery(replica, replica.text(), epoch, false);
            try {
                var saved = discard ? null : cache.load(key.actor, key.store, key.project, key.path);
                var recovery = saved == null ? fallback : WorkspaceReplica122.recover(key.actor, saved, epoch, snapshot);
                return new Opened(recovery, fallback.target(), null);
            } catch (IOException | IllegalArgumentException failure) {
                return new Opened(fallback, fallback.target(), failure);
            }
        });
    }

    /** A later autosave of the same file can replace a queued autosave. */
    public synchronized CompletableFuture<Void> save(Key key, String epoch, WorkspaceReplica122.Checkpoint state) {
        return queueWrite(key, new Write(epoch, state), true);
    }

    /** Completes only after this exact checkpoint has been written. Use before sending edits. */
    public synchronized CompletableFuture<Void> stage(Key key, String epoch, WorkspaceReplica122.Checkpoint state) {
        return queueWrite(key, new Write(epoch, state), false);
    }

    private CompletableFuture<Void> queueWrite(Key key, Write value, boolean autosave) {
        if (worker.isShutdown()) return CompletableFuture.failedFuture(new RejectedExecutionException("DRAFTS_CLOSED"));
        var waiting = autosave ? replaceable.get(key) : replaceable.remove(key);
        if (waiting != null && !waiting.completion.isDone()) {
            waiting.value = value;
            return waiting.completion;
        }

        var entry = new QueuedWrite(value);
        if (autosave) replaceable.put(key, entry);
        entry.completion = enqueue(() -> {
            store(key, entry);
            return null;
        });
        if (entry.completion.isCompletedExceptionally()) replaceable.remove(key, entry);
        return entry.completion;
    }

    private void store(Key key, QueuedWrite entry) throws IOException {
        Write accepted;
        synchronized (this) {
            replaceable.remove(key, entry);
            accepted = entry.value;
        }
        var fields = new HashMap<>(accepted.checkpoint.encode());
        fields.put("epoch", accepted.epoch);
        cache.save(key.actor, key.store, key.project, key.path, fields);
    }

    private <T> CompletableFuture<T> enqueue(Callable<T> action) {
        var completion = new CompletableFuture<T>();
        try {
            worker.execute(() -> {
                try {
                    completion.complete(action.call());
                } catch (Exception failure) {
                    completion.completeExceptionally(failure);
                }
            });
        } catch (RejectedExecutionException failure) {
            completion.completeExceptionally(failure);
        }
        return completion;
    }

    /** Finish already accepted operations without taking new ones. */
    @Override public synchronized void close() { worker.shutdown(); }

    public boolean awaitTermination(Duration timeout) throws InterruptedException {
        return worker.awaitTermination(timeout.toNanos(), TimeUnit.NANOSECONDS);
    }
}
