package com.fixmer.mared.technology.world;

import com.fixmer.genesis.supervisor.ModJarMetadata;
import com.fixmer.genesis.technology.scripts.BuildArtifacts;
import com.fixmer.genesis.technology.scripts.SourceProjects;
import com.fixmer.mared.Mared;
import net.neoforged.fml.ModList;
import net.neoforged.fml.loading.FMLPaths;

import java.io.IOException;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.Set;
import java.util.function.BooleanSupplier;

/** Runs the packaged mod in a separate NeoForge profile. Only JARs cross the profile boundary. */
public final class WorldPreviewLauncher {
    private static final Set<String> BASE_MODS = Set.of("mared", "minecraft", "neoforge");
    private static final List<String> LAUNCH_VARIABLES = List.of("JAVA_TOOL_OPTIONS", "_JAVA_OPTIONS",
            "JDK_JAVA_OPTIONS", "JDK_JAVAC_OPTIONS", "JAVA_OPTS", "GRADLE_OPTS", "CLASSPATH", "MOD_CLASSES");
    private static final String RESOURCES = "/mared/world-preview/";
    private static volatile Job latest;

    private WorldPreviewLauncher() {}

    public record Target(long seed, Integer x, Integer z, String preset, String dimension) {
        public static Target parse(String input) {
            String[] fields = input.strip().split("\\s+");
            if (fields.length == 2 || fields.length > 5) throw new IllegalArgumentException("Expected seed, optional X Z, preset and dimension");
            return new Target(Long.parseLong(fields[0]), fields.length >= 3 ? coordinate(fields[1]) : null,
                    fields.length >= 3 ? coordinate(fields[2]) : null,
                    fields.length >= 4 ? resource(fields[3]) : "minecraft:normal",
                    fields.length >= 5 ? resource(fields[4]) : "minecraft:overworld");
        }

        private static int coordinate(String value) {
            int position = Integer.parseInt(value);
            if (position < -29_999_900 || position > 29_999_900) throw new IllegalArgumentException("Invalid world coordinate");
            return position;
        }

        private static String resource(String value) {
            if (!value.matches("[a-z0-9_.-]+:[a-z0-9_./-]+") || value.length() > 100) {
                throw new IllegalArgumentException("Invalid resource ID");
            }
            return value;
        }
    }

    public record Job(String mod, Target target, Path log, Process process,
                      CompletableFuture<WorldPreviewData.Report> result) {
        public void cancel() {
            result.cancel(false);
            process.descendants().forEach(ProcessHandle::destroy);
            process.destroy();
        }
    }

    private static Path root() {
        return FMLPaths.GAMEDIR.get().toAbsolutePath().normalize().resolve("mared/world-previews");
    }

    public static Job latest() { return latest; }

    public static boolean available() {
        var mared = ModList.get().getModFileById(Mared.MOD_ID);
        return mared != null && isJar(mared.getFile().getFilePath());
    }

    public static synchronized Job start(SourceProjects storage, String project, BuildArtifacts.Artifact artifact,
                            Target target, BooleanSupplier cancelled) throws IOException {
        if (latest != null && latest.process().isAlive()) throw new IOException("A world preview is already running");
        if (!available()) throw new IOException("World preview requires MaRed installed as a JAR");
        var tools = storage.buildTools(project);
        if (cancelled.getAsBoolean()) throw new IOException("World preview cancelled");
        var root = root();
        Files.createDirectories(root);
        Path launch = Files.createTempDirectory(root, "preview-");
        Path game = launch.resolve("game");
        Path mods = Files.createDirectories(game.resolve("mods"));
        Path packaged = storage.deliverArtifact(project, artifact, cancelled);
        ModJarMetadata.Info candidate;
        try {
            candidate = ModJarMetadata.read(packaged);
            Files.copy(packaged, mods.resolve("candidate.jar"));
        } finally {
            Files.deleteIfExists(packaged);
            Files.deleteIfExists(packaged.getParent());
        }
        Files.copy(ModList.get().getModFileById(Mared.MOD_ID).getFile().getFilePath(), mods.resolve("mared.jar"));
        copyDependencies(candidate, mods, cancelled);
        installTemplate("build.gradle", launch.resolve("build.gradle"));
        installTemplate("settings.gradle", launch.resolve("settings.gradle"));
        // UserDev requires a source set in addition to the packaged mods in game/mods.
        Path metadata = launch.resolve("src/main/resources/META-INF/neoforge.mods.toml");
        Files.createDirectories(metadata.getParent());
        installTemplate("runtime.mods.toml", metadata);
        var request = new WorldPreviewData.Request(candidate.id(), artifact.sha256(), target);
        WorldPreviewData.write(game.resolve(WorldPreviewData.REQUEST), request);
        Files.writeString(game.resolve("server.properties"), """
                server-ip=127.0.0.1
                server-port=0
                online-mode=false
                enable-query=false
                enable-rcon=false
                view-distance=3
                simulation-distance=3
                level-name=preview
                level-seed=%s
                level-type=%s
                generate-structures=true
                """.formatted(target.seed(), target.preset()));
        if (cancelled.getAsBoolean()) throw new IOException("World preview cancelled");
        boolean windows = System.getProperty("os.name").toLowerCase(Locale.ROOT).contains("win");
        Path java = tools.javaHome().resolve("bin").resolve(windows ? "javaw.exe" : "java");
        Path log = launch.resolve("preview.log");
        var builder = new ProcessBuilder(java.toString(), "-cp", tools.wrapperJar().toString(),
                "org.gradle.wrapper.GradleWrapperMain", "--no-daemon", "--build-cache", "--console=plain", "runServer");
        builder.directory(launch.toFile()).redirectErrorStream(true).redirectOutput(log.toFile());
        var environment = builder.environment();
        environment.keySet().removeIf(key -> key.startsWith("GENESIS_") || LAUNCH_VARIABLES.contains(key));
        environment.put("JAVA_HOME", tools.javaHome().toString());
        var process = builder.start();
        process.getOutputStream().close();
        var result = process.onExit().thenApply(exited -> {
            try {
                if (exited.exitValue() != 0) throw new IOException("World generation exited with " + exited.exitValue());
                var report = WorldPreviewData.read(game.resolve(WorldPreviewData.RESULT), 2 * 1024 * 1024L,
                        WorldPreviewData.Report.class);
                if (!request.equals(report.request())) throw new IOException("World preview report belongs to another build");
                return report;
            } catch (IOException | RuntimeException error) {
                throw new CompletionException(error);
            }
        });
        return latest = new Job(candidate.id(), target, log, process, result);
    }

    private static void copyDependencies(ModJarMetadata.Info candidate, Path mods, BooleanSupplier cancelled)
            throws IOException {
        var queue = new ArrayDeque<ModJarMetadata.Dependency>(candidate.dependencies());
        var copied = new HashSet<>(BASE_MODS);
        copied.add(candidate.id());
        while (!queue.isEmpty()) {
            if (cancelled.getAsBoolean()) throw new IOException("World preview cancelled");
            var dependency = queue.removeFirst();
            if (!dependency.type().equals("required") || !copied.add(dependency.id())) continue;
            var installed = ModList.get().getModFileById(dependency.id());
            if (installed == null) continue;
            Path file = installed.getFile().getFilePath();
            // Nested dependencies are resolved by NeoForge from their parent JAR.
            if (!isJar(file)) continue;
            var required = ModJarMetadata.read(file);
            Files.copy(file, mods.resolve("dependency-" + required.id() + ".jar"));
            queue.addAll(required.dependencies());
        }
    }

    private static boolean isJar(Path file) {
        return file.getFileSystem() == FileSystems.getDefault() && Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)
                && file.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".jar");
    }

    private static void installTemplate(String name, Path target) throws IOException {
        try (var resource = WorldPreviewLauncher.class.getResourceAsStream(RESOURCES + name)) {
            if (resource == null) throw new IOException("World preview template unavailable: " + name);
            Files.copy(resource, target);
        }
    }
}
