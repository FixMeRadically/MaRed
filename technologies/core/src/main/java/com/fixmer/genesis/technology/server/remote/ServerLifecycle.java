package com.fixmer.genesis.technology.server.remote;

import com.fixmer.genesis.technology.server.firstlaunch.FirstLaunchFiles;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

/** Local, blocking start workflow for a preinstalled server and a deployed Genesis controller. */
public final class ServerLifecycle {
    private static final Pattern ERROR = Pattern.compile("[A-Z][A-Z0-9_]{1,100}");

    private ServerLifecycle() {}

    /**
     * Recovers an interrupted preparation when present and asks the independent owner to start.
     * On Windows it also prepares the BAT bootstrap. A successful handoff precedes world readiness.
     * Observe the owner with {@link ServerLocal105#observe(Path)} for subsequent state changes.
     */
    public static void start(Path server, Path application, Path java) throws Exception {
        if (!ServerApp104.windows() && !ServerApp104.linux())
            throw new IOException("SERVER104_HOST_PLATFORM_UNSUPPORTED");
        Path root = ServerApp104.root(server);
        Path logs = root.resolve("logs");
        Files.createDirectories(FirstLaunchFiles.safe(logs));

        ServerOffline107.awaitStoppedOwner(server);
        if (ServerOffline107.pendingRecovery(root)) {
            runHelper(server, application, java, "recover-prepared", logs.resolve("recovery161.log"),
                    180, "SERVER161_RECOVERY_TIMEOUT", "SERVER161_RECOVERY_FAILED");
        }
        if (ServerApp104.windows())
            ServerAgent106.prepareStopped(server, application, ServerBootstrap106.key(server));
        runHelper(server, application, java, "start", logs.resolve("launch.log"),
                60, "SERVER104_HELPER_TIMEOUT", "SERVER104_START_FAILED");
    }

    /** Resolves the signed rollout under the owner and world locks after local review. */
    public static void acknowledge(Path server, Path application, Path java) throws Exception {
        Path log = ServerApp104.root(server).resolve("logs/review104.log");
        Files.createDirectories(FirstLaunchFiles.safe(log.getParent()));
        runHelper(server, application, java, "acknowledge", log, 180,
                "SERVER161_RECOVERY_TIMEOUT", "SERVER161_RECOVERY_FAILED");
    }

    private static void runHelper(Path server, Path application, Path java, String operation,
                                  Path log, int timeout, String timeoutCode, String failureCode)
            throws IOException, InterruptedException {
        Process helper = ServerApp104.helper(application, operation, server, java, log);
        if (!ServerHelperProcess116.await(helper, timeout, TimeUnit.SECONDS)) {
            throw new IOException(timeoutCode);
        }
        if (helper.exitValue() != 0) {
            throw new IOException(helperError(log, failureCode));
        }
    }

    private static String helperError(Path log, String fallback) {
        try {
            String output = new String(FirstLaunchFiles.read(log, 32 * 1024), StandardCharsets.UTF_8);
            return output.lines().filter(line -> ERROR.matcher(line).matches()).reduce((a, b) -> b)
                    .orElse(fallback);
        } catch (IOException unavailable) {
            return fallback;
        }
    }

    public static String errorCode(Exception failure) {
        String message = failure.getMessage();
        return message != null && ERROR.matcher(message).matches() ? message : "SERVER104_OPERATION_FAILED";
    }
}
