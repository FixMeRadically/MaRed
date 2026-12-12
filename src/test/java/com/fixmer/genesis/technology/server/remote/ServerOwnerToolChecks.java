package com.fixmer.genesis.technology.server.remote;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

public final class ServerOwnerToolChecks {
    private static int checks;
    private static void check(boolean value,String message) {
        if (!value) throw new AssertionError(message);
        checks++;
    }

    private static void refusal(Path root,String mode,String reason,Duration time) throws Exception {
        try {
            ServerOwnerTool.run(root,List.of(mode),time,"OWNER_TOOL","OWNER_TOOL_REFUSED");
            throw new AssertionError("Expected "+reason);
        } catch (IOException rejected) {
            check(reason.equals(rejected.getMessage()),"Expected "+reason+", got "+rejected.getMessage());
        }
    }

    private static void cancelWithChild(Path root) throws Exception {
        Path ready=root.resolve("child-pid");
        var result=new FutureTask<Boolean>(() -> {
            try {
                ServerOwnerTool.run(root,List.of("wait-child",ready.toString()),Duration.ofSeconds(30),
                        "OWNER_TOOL","OWNER_TOOL_REFUSED");
                throw new AssertionError("Expected the caller to be interrupted");
            } catch (InterruptedException stopped) {
                return Thread.currentThread().isInterrupted();
            }
        });
        Thread caller=Thread.ofPlatform().daemon().start(result);
        ProcessHandle child=null;
        try {
            long deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(12);
            while (!Files.isRegularFile(ready) && !result.isDone() && System.nanoTime()-deadline<0)
                Thread.sleep(25);
            check(Files.isRegularFile(ready),"The helper's child reached its wait");
            long pid=Long.parseLong(Files.readString(ready));
            child=ProcessHandle.of(pid).orElseThrow();
            caller.interrupt();
            check(result.get(8,TimeUnit.SECONDS),"The cancellation reached the caller with its interrupt flag");
            child.onExit().get(4,TimeUnit.SECONDS);
            check(!child.isAlive(),"The helper's child exited too");
        } finally {
            caller.interrupt();
            if (child!=null && child.isAlive()) child.destroyForcibly();
            caller.join(Duration.ofSeconds(5));
            Files.deleteIfExists(ready);
        }
    }

    public static void main(String[] args) throws Exception {
        if (!ServerOwnerTool.supported()) {
            System.out.println("Server owner helper checks require Windows or Linux");
            return;
        }
        Path root=Files.createTempDirectory("MaRed owner tests ");
        try {
            Path tools=Files.createDirectory(root.resolve("tools"));
            Files.writeString(tools.resolve("dedicated_server75.py"),"""
                    import subprocess, sys, time
                    from pathlib import Path

                    action = sys.argv[2]
                    if action == 'echo':
                        assert {entry.name for entry in Path(sys.argv[1]).iterdir()} == {'tools'}
                        print(sys.argv[3])
                    if action == 'refuse':
                        print('CONTROL73_COMMIT_EXPIRED', file=sys.stderr)
                        sys.exit(2)
                    if action == 'noisy':
                        sys.stderr.write('e' * 250000)
                        print('quiet result')
                    if action == 'long-error':
                        sys.stderr.write('e' * 250000)
                        sys.exit(2)
                    if action == 'long':
                        print('x' * 65537)
                    if action == 'wait':
                        time.sleep(20)
                    if action == 'wait-child':
                        code = (
                            "import os, sys, time; from pathlib import Path; "
                            "ready = Path(sys.argv[1]); staging = ready.with_suffix('.tmp'); "
                            "staging.write_text(str(os.getpid()), encoding='ascii'); "
                            "staging.replace(ready); time.sleep(20)"
                        )
                        subprocess.run([sys.executable, '-c', code, sys.argv[3]], check=False)
                    """);
            var normal=Duration.ofSeconds(8);
            String payload="Папка с пробелами / server settings";
            check(payload.equals(ServerOwnerTool.run(root,List.of("echo",payload),normal,"OWNER_TOOL","OWNER_TOOL_REFUSED").strip()),
                    "UTF-8 arguments and output are intact");
            check("quiet result".equals(ServerOwnerTool.run(root,List.of("noisy"),normal,"OWNER_TOOL","OWNER_TOOL_REFUSED").strip()),
                    "A full stderr pipe leaves stdout readable");
            refusal(root,"refuse","CONTROL73_COMMIT_EXPIRED",normal);
            refusal(root,"long","OWNER_TOOL_RESULT_LIMIT",normal);
            refusal(root,"long-error","OWNER_TOOL_REFUSED",normal);
            refusal(root,"wait","OWNER_TOOL_TIMEOUT",Duration.ofMillis(250));
            cancelWithChild(root);
            try (var output=Files.list(root)) {
                var files=output.toList();
                check(files.equals(List.of(tools)),"Unexpected entries in the owner bundle: "+files);
            }
        } finally {
            try (var tree=Files.walk(root)) {
                for(Path entry:tree.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(entry);
            }
        }
        System.out.println("Server owner tool checks passed: "+checks);
    }
}
