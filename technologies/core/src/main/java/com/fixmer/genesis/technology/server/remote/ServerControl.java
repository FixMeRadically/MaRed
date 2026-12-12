package com.fixmer.genesis.technology.server.remote;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;
import java.util.function.LongSupplier;

/**
 * Local server control shared by game and desktop hosts. Each instance serializes filesystem
 * work and publishes immutable snapshots. Commands still use the owner's signed request queue.
 */
public final class ServerControl implements AutoCloseable {
    public enum Action {
        START, RESTART, STOP, REPAIR, ACKNOWLEDGE, REPORT;

        public static Action parse(String name) {
            return valueOf(name.toUpperCase(Locale.ROOT));
        }
    }

    @FunctionalInterface
    public interface Deployment {
        Path prepare(Path server, Action action) throws Exception;
    }

    public record Options(Path java, Path clientLog, Deployment deployment) {}

    public record Result(String code, Path report, ServerLocal105.Receipt receipt) {
        public Result {
            Objects.requireNonNull(code);
        }
    }

    public record Observation(Map<String, String> state, ServerJoin128.Target target) {
        public Observation {
            state = Map.copyOf(state);
        }
    }

    public record Snapshot(String folder, Map<String, String> state, ServerJoin128.Target target,
                           Action action, boolean waiting, String result, Path report) {
        public Snapshot {
            state = Map.copyOf(state);
        }

        public boolean working() { return action != null; }
        public boolean busy() { return working() || waiting; }
        public ServerView105.View view() { return ServerView105.of(state, !folder.isBlank(), busy()); }
    }

    interface Backend {
        Observation observe(Path server) throws Exception;
        Result run(Path server, Action action, Options options) throws Exception;
        void diagnostic(Path server, Exception failure);
    }

    private record Pending(ServerLocal105.Receipt receipt, long sent, boolean accepted) {}

    private static final long POLL_PERIOD = Duration.ofSeconds(1).toNanos();
    private static final long ACK_TIMEOUT = Duration.ofSeconds(30).toNanos();
    private static final long COMPLETION_TIMEOUT = Duration.ofMinutes(6).toNanos();
    private static final long LOG_PERIOD = Duration.ofSeconds(30).toNanos();
    private static final Set<String> COMMAND_RESULTS = Set.of("COMPLETED", "REJECTED", "FAILED");
    private static final Set<String> TERMINAL = Set.of("FAILED", "STOPPED", "RECOVERY_REQUIRED",
            "BOOTSTRAP_FAILED_RESTORED", "INVALID_FOLDER");

    private final ExecutorService worker;
    private final Backend backend;
    private final LongSupplier clock;
    private volatile Snapshot snapshot = new Snapshot("", Map.of("phase", "UNSELECTED"),
            null, null, false, "", null);
    private long revision;
    private long nextPoll;
    private long lastLog;
    private String pollError = "";
    private boolean polling;
    private boolean closed;
    private Pending pending;

    /** Creates an independent desktop or game host session. Close it when the host is disposed. */
    public ServerControl(boolean resolveJoinTarget) {
        this(Executors.newSingleThreadExecutor(task -> {
            var thread = new Thread(task, "genesis-server-control");
            thread.setDaemon(true);
            return thread;
        }), new Backend() {
            @Override public Observation observe(Path server) throws Exception {
                return read(server, resolveJoinTarget);
            }
            @Override public Result run(Path server, Action action, Options options) throws Exception {
                return execute(server, action, options);
            }
            @Override public void diagnostic(Path server, Exception failure) {
                ServerApp104.diagnostic(server, failure);
            }
        }, System::nanoTime);
    }

    ServerControl(ExecutorService worker, Backend backend, LongSupplier clock) {
        this.worker = worker;
        this.backend = backend;
        this.clock = clock;
        this.nextPoll = clock.getAsLong();
    }

    public Snapshot snapshot() { return snapshot; }

    public static String scope(String folder) {
        String value = folder.trim();
        if (value.isEmpty()) return value;
        try {
            return Path.of(value).toAbsolutePath().normalize().toString();
        } catch (InvalidPathException invalid) {
            return value;
        }
    }

    /** Updates the selection immediately and schedules at most one asynchronous observation. */
    public synchronized void poll(String folder) {
        if (closed) return;
        select(scope(folder));
        long now = clock.getAsLong();
        if (snapshot.folder().isEmpty() || polling || snapshot.working() || now - nextPoll < 0) return;
        var selected = snapshot.folder();
        long revisionAtStart = revision;
        polling = true;
        nextPoll = now + POLL_PERIOD;
        worker.execute(() -> observe(selected, revisionAtStart));
    }

    public synchronized boolean submit(String folder, Action action, Options options, Consumer<Result> completed) {
        Objects.requireNonNull(action);
        Objects.requireNonNull(options);
        Objects.requireNonNull(completed);
        if (closed || snapshot.working()) return false;
        select(scope(folder));
        if (pending != null) return false;
        var before = snapshot;
        if (before.folder().isBlank()) {
            snapshot = new Snapshot(before.folder(), before.state(), null, null, false,
                    "SERVER105_FOLDER_REQUIRED", before.report());
            return false;
        }
        snapshot = new Snapshot(before.folder(), before.state(), before.target(), action, false, "", before.report());
        long revisionAtStart = revision;
        worker.execute(() -> perform(before.folder(), revisionAtStart, action, options, completed));
        return true;
    }

    private void select(String folder) {
        if (snapshot.folder().equals(folder)) return;
        revision++;
        pending = null;
        nextPoll = clock.getAsLong();
        pollError = "";
        snapshot = new Snapshot(folder, Map.of("phase", folder.isEmpty() ? "UNSELECTED" : "READING"),
                null, snapshot.action(), false, "", null);
    }

    private void observe(String folder, long revisionAtStart) {
        Observation latest;
        try {
            latest = backend.observe(path(folder));
        } catch (Exception failure) {
            String code = ServerLifecycle.errorCode(failure);
            boolean log;
            synchronized (this) {
                long now = clock.getAsLong();
                log = !closed && revision == revisionAtStart
                        && (!code.equals(pollError) || now - lastLog >= LOG_PERIOD);
                if (log) {
                    pollError = code;
                    lastLog = now;
                }
            }
            if (log) diagnose(folder, failure);
            latest = new Observation(Map.of("phase", code.equals("SERVER105_FOLDER_REQUIRED")
                    ? "INVALID_FOLDER" : "OWNER_UNAVAILABLE", "error", code), null);
        }
        synchronized (this) {
            polling = false;
            if (closed || revision != revisionAtStart) return;
            var state = latest.state();
            String result = response(state);
            snapshot = new Snapshot(folder, state, latest.target(), snapshot.action(), pending != null,
                    result, snapshot.report());
        }
    }

    private String response(Map<String, String> state) {
        if (pending == null) return snapshot.result();
        var receipt = pending.receipt();
        String phase = state.getOrDefault("phase", "");
        String reply = state.getOrDefault("requestResult", "");
        if (receipt.request().toString().equals(state.get("request"))
                && receipt.run().equals(state.get("run")) && COMMAND_RESULTS.contains(reply)) {
            pending = null;
            return reply.equals("COMPLETED") ? "DONE" : failureCode(state);
        }
        String run = state.getOrDefault("run", "");
        if (TERMINAL.contains(phase) || !run.isBlank() && !receipt.run().equals(run)) {
            pending = null;
            return state.getOrDefault("phase", "").equals("STOPPED")
                    && receipt.action() == Action.STOP && receipt.run().equals(run)
                    ? "DONE" : failureCode(state);
        }
        // Restart changes generation before emitting its final acknowledgement.
        if (!pending.accepted() && receipt.request().toString().equals(state.get("request"))
                && receipt.run().equals(run) && reply.equals("ACCEPTED")) {
            pending = new Pending(receipt, pending.sent(), true);
        }
        if (clock.getAsLong() - pending.sent() >= (pending.accepted() ? COMPLETION_TIMEOUT : ACK_TIMEOUT)) {
            pending = null;
            return "SERVER105_ACK_TIMEOUT";
        }
        return snapshot.result();
    }

    private static String failureCode(Map<String, String> state) {
        String error = state.getOrDefault("error", "");
        return error.isBlank() ? "SERVER104_OPERATION_FAILED" : error;
    }

    private void perform(String folder, long revisionAtStart, Action action, Options options,
                         Consumer<Result> completed) {
        Result result;
        try {
            result = backend.run(path(folder), action, options);
        } catch (Exception failure) {
            diagnose(folder, failure);
            result = new Result(ServerLifecycle.errorCode(failure), null, null);
        }
        synchronized (this) {
            if (!closed) {
                var current = snapshot;
                nextPoll = clock.getAsLong();
                boolean same = revisionAtStart == revision;
                if (same && result.receipt() != null) pending = new Pending(result.receipt(), nextPoll, false);
                Path report = same && result.report() != null ? result.report() : current.report();
                boolean recheck = same && result.code().equals("DONE")
                        && (action == Action.START || action == Action.REPAIR || action == Action.ACKNOWLEDGE);
                snapshot = new Snapshot(current.folder(), recheck ? Map.of("phase", "READING") : current.state(),
                        recheck ? null : current.target(), null, pending != null,
                        same ? result.code() : current.result(), report);
            }
        }
        completed.accept(result);
    }

    private void diagnose(String folder, Exception failure) {
        try {
            backend.diagnostic(path(folder), failure);
        } catch (Exception ignored) {
            // Diagnostics must never keep an operation in progress.
        }
    }

    private static Path path(String folder) throws IOException {
        try {
            return Path.of(folder).toAbsolutePath().normalize();
        } catch (InvalidPathException invalid) {
            throw new IOException("SERVER105_FOLDER_REQUIRED", invalid);
        }
    }

    /** Blocking observation for headless callers and custom hosts. */
    public static Observation read(Path server, boolean resolveJoinTarget) throws Exception {
        var state = ServerLocal105.observe(server);
        try {
            state = ServerLocal105.withRollout(server, state);
        } catch (Exception unavailable) {
            // Rollout diagnostics are optional. The independently verified owner is still usable.
        }
        ServerJoin128.Target target = null;
        if (resolveJoinTarget && "RUNNING".equals(ServerView105.of(state, true, false).phase())
                && !"true".equals(state.get("busy"))) {
            try {
                target = ServerJoin128.target(server, state);
            } catch (Exception unavailable) {
                // The session can exit between verifying the status and the endpoint.
            }
        }
        return new Observation(state, target);
    }

    /** Blocking command for command-line tools and hosts with their own scheduler. */
    public static Result execute(Path server, Action action, Options options) throws Exception {
        if (!Files.isDirectory(server)) throw new IOException("SERVER105_FOLDER_REQUIRED");
        return switch (action) {
            case REPORT -> new Result("REPORT_SAVED", options.clientLog() == null
                    ? ServerDiagnostics105.export(server) : ServerDiagnostics105.export(server, options.clientLog()), null);
            case RESTART, STOP -> new Result("QUEUED", null, ServerLocal105.queue(server, action));
            case START, REPAIR, ACKNOWLEDGE -> {
                Path application = options.deployment().prepare(server, action);
                if (action == Action.ACKNOWLEDGE) ServerLifecycle.acknowledge(server, application, options.java());
                else ServerLifecycle.start(server, application, options.java());
                yield new Result("DONE", null, null);
            }
        };
    }

    @Override
    public synchronized void close() {
        closed = true;
        worker.shutdown();
    }
}
