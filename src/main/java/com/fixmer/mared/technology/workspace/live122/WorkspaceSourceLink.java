package com.fixmer.mared.technology.workspace.live122;

import com.fixmer.genesis.technology.server.firstlaunch.LocalApply67;
import com.fixmer.genesis.technology.workspace.live122.WorkspaceScripts129;
import com.fixmer.mared.Mared;
import net.minecraft.client.Minecraft;
import net.neoforged.fml.loading.FMLPaths;

import java.io.IOException;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.function.Supplier;

/** Mirrors server text into the owner's existing local project using the durable source binding. */
final class WorkspaceSourceLink {
    @FunctionalInterface
    interface Exchange {
        void send(String operation, Map<String,String> fields, Consumer<Map<String,String>> reply);
    }

    private record Binding(UUID actor, String store, UUID room, boolean commands) {
        static Binding from(Map<String,String> data) {
            if (data.getOrDefault("scriptHash129","").isEmpty()
                    || !Objects.equals(data.get("actor"),data.get("owner"))) return null;
            return new Binding(UUID.fromString(data.get("actor")),data.get("store"),
                    UUID.fromString(data.get("project")),"COMMANDS".equals(data.get("mode133")));
        }

        boolean matches(Map<String,String> reply) {
            return actor.toString().equals(reply.get("actor")) && store.equals(reply.get("store"))
                    && room.toString().equals(reply.get("project"));
        }
    }

    private static final ThreadPoolExecutor FILES = new ThreadPoolExecutor(1, 1, 0, TimeUnit.MILLISECONDS,
            new ArrayBlockingQueue<>(32), task -> {
        var thread = new Thread(task, "MaRed-workspace-source");
        thread.setDaemon(true);
        return thread;
    });

    private final Exchange exchange;
    private final Supplier<Map<String,String>> context;
    private Binding bound, failed;
    private boolean busy;
    private long sequence;
    private String mirrored = "", detail = "";
    private String catalogInput = "", textFiles = "";

    WorkspaceSourceLink(Exchange exchange, Supplier<Map<String,String>> context) {
        this.exchange = exchange;
        this.context = context;
    }

    static WorkspaceScripts129 local(boolean commands) {
        var config = FMLPaths.CONFIGDIR.get().resolve("mared");
        return new WorkspaceScripts129(
                LocalApply67.workspace(config.resolve(commands ? "command_projects" : "script_projects")),
                config.resolve("workspace-script-bindings129"));
    }

    static <T> CompletableFuture<T> onDisk(Callable<T> work) {
        var result = new CompletableFuture<T>();
        try {
            FILES.execute(() -> {
                try {
                    result.complete(work.call());
                } catch (Exception failure) {
                    result.completeExceptionally(failure);
                }
            });
        } catch (RejectedExecutionException failure) {
            result.completeExceptionally(failure);
        }
        return result;
    }

    static void bind(Map<String,String> data, String source, String packed) throws IOException {
        UUID actor = UUID.fromString(data.get("actor"));
        UUID project = UUID.fromString(data.get("project"));
        local("COMMANDS".equals(data.get("mode133"))).bind(actor, data.get("store"), project, source, packed);
    }

    boolean busy() { return busy; }
    String detail() { return detail; }

    void reset() {
        sequence++;
        busy = false;
        bound = failed = null;
        mirrored = detail = "";
        catalogInput = textFiles = "";
    }

    boolean due() {
        var data = context.get();
        var binding = Binding.from(data);
        return !busy && binding!=null && !binding.equals(failed)
                && (!binding.equals(bound) || !mirrored.equals(textCatalog(data)));
    }

    private String textCatalog(Map<String,String> data) {
        String files=data.getOrDefault("files","");
        if (!files.equals(catalogInput)) {
            catalogInput=files;
            textFiles=String.join("\n",files.lines().filter(row -> row.contains("|TEXT|")).toList());
        }
        return textFiles;
    }

    void sync(Runnable complete, Runnable error) {
        var data = context.get();
        var binding = Binding.from(data);
        if (binding==null) {
            complete.run();
            return;
        }
        if (busy) {
            error.run();
            return;
        }
        busy = true;
        failed = null;
        detail = "";
        var attempt = ++sequence;
        var catalog = textCatalog(data);
        if (binding.equals(bound)) {
            pull(binding,attempt,catalog,complete,error);
            return;
        }
        exchange.send("SOURCE_BASE132", Map.of(), reply -> {
            if (!accept(binding,attempt,reply,error)) return;
            onDisk(() -> {
                local(binding.commands).bind(binding.actor,binding.store,binding.room,
                        reply.get("source132"),reply.get("data"));
                return null;
            }).whenComplete((ignored, problem) -> Minecraft.getInstance().execute(() -> {
                if (!current(binding,attempt)) return;
                if (problem != null) {
                    fail(binding,problem,error);
                    return;
                }
                bound = binding;
                pull(binding,attempt,catalog,complete,error);
            }));
        });
    }

    private void pull(Binding binding,long attempt,String catalog,Runnable complete,Runnable error) {
        exchange.send("SOURCE_PULL", Map.of(), reply -> {
            if (!accept(binding,attempt,reply,error)) return;
            onDisk(() -> {
                local(binding.commands).sync(binding.actor,binding.store,binding.room,reply.get("data"));
                return null;
            }).whenComplete((ignored, problem) -> Minecraft.getInstance().execute(() -> {
                if (!current(binding,attempt)) return;
                if (problem != null) {
                    fail(binding,problem,error);
                    return;
                }
                mirrored = catalog;
                busy = false;
                complete.run();
            }));
        });
    }

    private boolean current(Binding binding,long attempt) {
        if (attempt!=sequence) return false;
        if (binding.equals(Binding.from(context.get()))) return true;
        reset();
        return false;
    }

    private boolean accept(Binding binding,long attempt,Map<String,String> reply,Runnable error) {
        if (!current(binding,attempt)) return false;
        String result = reply.getOrDefault("result","INVALID");
        if ("OK".equals(result) && binding.matches(reply)) return true;
        fail(binding,"OK".equals(result) ? "STORE_CHANGED" : result,error);
        return false;
    }

    private void fail(Binding binding,Throwable problem,Runnable error) {
        Mared.LOGGER.warn("Workspace could not synchronize the local source project", problem);
        String code = problem.getMessage();
        fail(binding,Set.of("SOURCE_CHANGED","SOURCE_DRAFT","SOURCE_BINDING_MISSING","SOURCE_PATH","TEXT_LIMIT","LIMIT")
                .contains(code == null ? "" : code) ? code : "SOURCE_ERROR", error);
    }

    private void fail(Binding binding,String code,Runnable error) {
        busy = false;
        failed = binding;
        detail = WorkspaceScreen122.status(code).getString();
        error.run();
    }
}
