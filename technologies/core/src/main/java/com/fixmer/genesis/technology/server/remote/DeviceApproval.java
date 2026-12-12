package com.fixmer.genesis.technology.server.remote;

import com.fixmer.genesis.technology.server.firstlaunch.FirstLaunchFiles;
import com.fixmer.genesis.technology.server.firstlaunch.LocalApply67;
import com.fixmer.genesis.technology.permissions.MaopPolicy113;

import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.channels.OverlappingFileLockException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.regex.Pattern;

/** Owner-local device and role changes bound to the running server generation. */
public final class DeviceApproval {
    private static final Pattern COMMAND = Pattern.compile("/?maop (trust|untrust) ([A-Za-z0-9_]{1,16}|[0-9a-fA-F-]{36}) ([0-9a-fA-F]{64})");
    private static final Set<String> DEVICE_FIELDS = Set.of("schema", "run", "generation", "request", "target", "device", "allow", "at");
    private static final Set<String> ROLE_FIELDS = Set.of("schema", "run", "generation", "request", "target", "role", "at");
    private static final Set<String> REFUSALS = Set.of("AUTH153_TARGET", "AUTH153_OFFLINE", "AUTH153_NOT_PROVED",
            "AUTH153_FINGERPRINT", "AUTH153_ONLINE", "AUTH153_POLICY");
    private static final long LIFETIME = 8_000L;

    public sealed interface Change permits Decision, RoleChange { String target(); }

    public record Decision(String target, String device, boolean allow) implements Change {
        public Decision {
            requireTarget(target);
            if (!device.matches("[a-f0-9]{64}")) throw new IllegalArgumentException("AUTH153_FINGERPRINT");
        }
    }

    /** A null role revokes the assignment. */
    public record RoleChange(String target, MaopPolicy113.Role role) implements Change {
        public RoleChange { requireTarget(target); }
    }

    private static void requireTarget(String target) {
        if (target.length() == 36) {
            if (UUID.fromString(target).toString().equalsIgnoreCase(target)) return;
        } else if (target.matches("[A-Za-z0-9_]{1,16}")) return;
        throw new IllegalArgumentException("AUTH153_TARGET");
    }

    @FunctionalInterface public interface Apply {
        void change(Decision decision) throws Exception;
    }

    @FunctionalInterface public interface ApplyChange {
        void change(Change change) throws Exception;
    }

    private final Path root;
    private final UUID run;
    private final String generation;
    private final byte[] key;
    private UUID handled;

    public DeviceApproval(Path root, UUID run, String generation, byte[] key) throws IOException {
        this.root = FirstLaunchFiles.safe(root);
        this.run = run;
        this.generation = generation;
        this.key = key.clone();
        if (!generation.matches("[1-9][0-9]{0,8}") || key.length != 32) throw new IOException("AUTH153_OWNER");
    }

    public static Decision parse(String command) {
        if (command.length() > 128) throw new IllegalArgumentException("AUTH153_COMMAND");
        var match = COMMAND.matcher(command.strip());
        if (!match.matches()) throw new IllegalArgumentException("AUTH153_COMMAND");
        return new Decision(match.group(2), match.group(3).toLowerCase(Locale.ROOT), "trust".equals(match.group(1)));
    }

    private Map<String,String> read(Path file) throws Exception {
        return LocalApply67.verify(key, FirstLaunchFiles.read(file, 8192));
    }

    private void write(Path file, Map<String,String> values) throws Exception {
        FirstLaunchFiles.write(file, LocalApply67.sign(key, values), true);
    }

    public static String submit(Path root, Decision decision) throws Exception {
        return submitChange(root, decision);
    }

    public static String submitChange(Path root, Change change) throws Exception {
        if (!Files.isRegularFile(root.resolve("owner104"), LinkOption.NOFOLLOW_LINKS)) throw new IOException("AUTH153_OWNER");
        var admin = DedicatedAdmin75.open(root);
        if (!admin.isInPlace104()) throw new IOException("AUTH153_OWNER");
        var view = admin.view();
        long age = System.currentTimeMillis()-Long.parseLong(view.get("updated"));
        if (!"true".equals(view.get("ready")) || age < -1000L || age >= 5000L)
            throw new IOException("AUTH153_OWNER");
        if (!"false".equals(view.get("busy"))) throw new IOException("AUTH153_BUSY");
        var key = FirstLaunchFiles.read(admin.root.resolve("owner74.key"), 32);
        var channel = new DeviceApproval(admin.root, admin.run, view.get("generation"), key);
        if (change instanceof RoleChange && !channel.supportsRoles()) throw new IOException("AUTH153_OWNER_UPDATE");
        return channel.submit(change);
    }

    public void enableRoles() throws Exception {
        write(root.resolve("device-approval.capability"), capability());
    }

    private boolean supportsRoles() throws Exception {
        Path file = root.resolve("device-approval.capability");
        return Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS) && read(file).equals(capability());
    }

    private Map<String,String> capability() {
        return Map.of("schema", "2", "run", run.toString(), "generation", generation);
    }

    private String submit(Change change) throws Exception {
        Path lock = FirstLaunchFiles.safe(root.resolve("device-approval.lock"));
        try (var file = FileChannel.open(lock, StandardOpenOption.CREATE, StandardOpenOption.WRITE, LinkOption.NOFOLLOW_LINKS);
             var held = file.tryLock()) {
            if (held == null) throw new IOException("AUTH153_BUSY");
            String request = UUID.randomUUID().toString();
            long now = System.currentTimeMillis();
            var fields = new TreeMap<>(Map.of("run", run.toString(), "generation", generation,
                    "request", request, "target", change.target(), "at", Long.toString(now)));
            if (change instanceof Decision decision) {
                fields.put("schema", "1");
                fields.put("device", decision.device());
                fields.put("allow", Boolean.toString(decision.allow()));
            } else if (change instanceof RoleChange role) {
                fields.put("schema", "2");
                fields.put("role", role.role() == null ? "NONE" : role.role().name());
            }
            write(root.resolve("device-approval.request"), fields);
            Path response = root.resolve("device-approval.result");
            long deadline = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(10);
            while (System.nanoTime() < deadline) {
                if (Files.isRegularFile(response, LinkOption.NOFOLLOW_LINKS)) {
                    var result = read(response);
                    if (request.equals(result.get("request")) && run.toString().equals(result.get("run"))
                            && generation.equals(result.get("generation"))) return result.get("result");
                }
                Thread.sleep(100);
            }
            throw new IOException("AUTH153_TIMEOUT");
        } catch (OverlappingFileLockException busy) {
            throw new IOException("AUTH153_BUSY", busy);
        }
    }

    public void poll(Apply apply, long now) throws Exception {
        poll(change -> apply.change((Decision) change), now, false);
    }

    public void pollChanges(ApplyChange apply, long now) throws Exception {
        poll(apply, now, true);
    }

    private void poll(ApplyChange apply, long now, boolean roles) throws Exception {
        Path file = root.resolve("device-approval.request");
        if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) return;
        var values = read(file);
        boolean device = "1".equals(values.get("schema")) && values.keySet().equals(DEVICE_FIELDS);
        boolean role = roles && "2".equals(values.get("schema")) && values.keySet().equals(ROLE_FIELDS);
        if (!(device || role) || !run.toString().equals(values.get("run")) || !generation.equals(values.get("generation"))) return;
        UUID request = UUID.fromString(values.get("request"));
        if (request.equals(handled)) return;
        handled = request;
        long age = now-Long.parseLong(values.get("at"));
        if (age < 0 || age >= LIFETIME) return;
        String result;
        try {
            apply.change(decode(values, device));
            result = "OK";
        } catch (Exception refused) {
            String code = refused.getMessage();
            result = code != null && REFUSALS.contains(code) ? code : "AUTH153_FAILED";
        }
        write(root.resolve("device-approval.result"), Map.of("run", run.toString(), "generation", generation,
                "request", request.toString(), "result", result));
    }

    private static Change decode(Map<String,String> values, boolean device) throws IOException {
        String target = values.get("target");
        if (!device) {
            String role = values.get("role");
            return new RoleChange(target, role.equals("NONE") ? null : MaopPolicy113.Role.valueOf(role));
        }
        String allow = values.get("allow");
        if (!Set.of("true", "false").contains(allow)) throw new IOException("AUTH153_COMMAND");
        return new Decision(target, values.get("device"), Boolean.parseBoolean(allow));
    }
}
