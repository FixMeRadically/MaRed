package com.fixmer.genesis.technology.server.remote;

import com.fixmer.genesis.technology.server.firstlaunch.FirstLaunchFiles;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/** Runs an operation from the packaged owner toolkit. A result is transport data, not a control receipt. */
public final class ServerOwnerTool {
    private static final int OUTPUT_LIMIT = 65536;
    private static final int ERROR_LIMIT = 4096;

    private ServerOwnerTool() {}

    public static boolean supported() { return ServerApp104.windows() || ServerApp104.linux(); }

    public static String run(Path bundle, List<String> arguments, Duration timeout, String operation,
                             String refused) throws IOException, InterruptedException {
        if (!supported()) throw new IOException("SERVER104_HOST_PLATFORM_UNSUPPORTED");
        if (arguments.isEmpty() || arguments.size()>92 || timeout.isZero() || timeout.isNegative())
            throw new IllegalArgumentException("SERVER116_HELPER_ARGUMENTS");
        for (String argument:arguments)
            if (argument.isEmpty() || argument.length()>32767 || argument.indexOf(0)>=0
                    || argument.indexOf('\n')>=0 || argument.indexOf('\r')>=0)
                throw new IllegalArgumentException("SERVER116_HELPER_ARGUMENTS");
        Path home=FirstLaunchFiles.safe(bundle);
        Path tool=FirstLaunchFiles.safe(home.resolve("tools/dedicated_server75.py"));
        if (!Files.isRegularFile(tool)) throw new IOException("SERVER116_HELPER_MISSING");
        var command=new ArrayList<>(List.of(tool.toString(),home.toString()));
        command.addAll(arguments);
        long budget=timeout.toNanos();
        Process process=ServerApp104.startPythonCaptured(command,home);
        long deadline=System.nanoTime()+budget;
        try {
            var stdout=capture(process.getInputStream(),OUTPUT_LIMIT,"stdout");
            var stderr=capture(process.getErrorStream(),ERROR_LIMIT,"stderr");
            process.getOutputStream().close();
            if (!process.waitFor(remaining(deadline),TimeUnit.NANOSECONDS)) throw new TimeoutException();
            byte[] out=stdout.get(remaining(deadline),TimeUnit.NANOSECONDS);
            byte[] error=stderr.get(remaining(deadline),TimeUnit.NANOSECONDS);
            if (process.exitValue()!=0) throw new IOException(errorCode(error,refused));
            if (out.length>OUTPUT_LIMIT) throw new IOException(operation+"_RESULT_LIMIT");
            return new String(out,StandardCharsets.UTF_8);
        } catch (TimeoutException expired) {
            throw new IOException(operation+"_TIMEOUT",expired);
        } catch (ExecutionException failed) {
            throw new IOException(operation+"_RESULT_UNAVAILABLE",failed.getCause());
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw interrupted;
        } finally {
            if (process.isAlive()) ServerHelperProcess116.stopOwnerTool(process);
        }
    }

    private static long remaining(long deadline) {
        return Math.max(0,deadline-System.nanoTime());
    }

    private static FutureTask<byte[]> capture(InputStream stream,int limit,String channel) {
        var output=new FutureTask<byte[]>(() -> {
            try (stream) {
                byte[] bytes=stream.readNBytes(limit+1);
                if (bytes.length>limit) stream.transferTo(OutputStream.nullOutputStream());
                return bytes;
            }
        });
        Thread.ofPlatform().daemon().name("genesis-owner-"+channel).start(output);
        return output;
    }

    private static String errorCode(byte[] stderr,String refused) {
        if (stderr.length>ERROR_LIMIT) return refused;
        String code=new String(stderr,StandardCharsets.UTF_8).strip();
        if (code.matches("[A-Z][A-Z0-9_]{1,120}")) return code;
        return refused;
    }
}
