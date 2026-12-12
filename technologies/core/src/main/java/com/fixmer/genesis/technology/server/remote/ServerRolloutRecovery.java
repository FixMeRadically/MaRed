package com.fixmer.genesis.technology.server.remote;

import com.fixmer.genesis.technology.server.firstlaunch.FirstLaunchFiles;
import com.fixmer.genesis.technology.server.firstlaunch.LocalApply67;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Read-only recovery decisions for a stopped, owner-managed dedicated server. */
public final class ServerRolloutRecovery {
    static final Set<String> TERMINAL = Set.of("CLOSED", "CANCELLED", "RESTORED");
    private static final Set<String> BEFORE_TARGET = Set.of(
            "PREPARED", "COMMIT_SEEN", "COMMITTED", "STOPPED_SAVED", "APPLYING_TARGET", "INTERRUPTED");
    private static final Set<String> LAUNCH_FIELDS = Set.of("schema", "run", "generation", "launch", "profile");
    private static final Set<String> RECEIPT_FIELDS = Set.of(
            "schema", "run", "generation", "inventory", "sequence", "request", "phase", "round", "at");
    private static final String BINDING = "FOLDER118_RECOVERY_BINDING";
    private static final String RECORD = "FOLDER118_RECOVERY_RECORD";
    private static final String NO_PROOF = "FOLDER118_RECOVERY_EVIDENCE_MISSING";
    private static final String WRONG_INVENTORY = "FOLDER118_RECOVERY_INVENTORY_CHANGED";
    private static final String WORLD_OPEN = "FOLDER118_RECOVERY_WORLD_OPEN";

    public enum Action { NONE, RESTORE_PRIOR, KEEP_TARGET, REVIEW }

    public record Plan(Action action, String reason, Map<String, String> binding, String round) {
        public Plan {
            binding = Map.copyOf(binding);
        }
        Map<String, Object> response() {
            return Map.of("action", action.name(), "reason", reason, "binding", binding, "round", round);
        }
    }

    private enum Launch { ABSENT, BEFORE_WORLD, WORLD_OPEN, READY, UNKNOWN }
    private static final UUID ZERO = new UUID(0, 0);

    private ServerRolloutRecovery() {}

    public static boolean pending(Path root) throws IOException {
        Path journal = FirstLaunchFiles.safe(root.resolve("rollout118"));
        if (!exists(journal)) return false;
        try {
            var record = read(key(root), journal);
            return !"118".equals(record.get("schema")) || !TERMINAL.contains(record.getOrDefault("phase", ""));
        } catch (IOException damaged) {
            return true;
        }
    }

    /** Callers performing writes must retain the owner, game and world locks around this decision. */
    public static Plan plan(Path server, boolean reviewed) throws IOException {
        server = FirstLaunchFiles.safe(server);
        Path root = ServerApp104.root(server);
        Path journalPath = FirstLaunchFiles.safe(root.resolve("rollout118"));
        if (!exists(journalPath)) return none();
        byte[] key = key(root);
        var journal = read(key, journalPath);
        if (!"118".equals(journal.get("schema"))) throw new IOException(RECORD);
        String phase = journal.getOrDefault("phase", "");
        if (TERMINAL.contains(phase)) return none();

        String run = uuid(journal.get("run"), RECORD);
        String round = journal.getOrDefault("round", "none");
        if (!round.equals("none")) uuid(round, RECORD);
        Path path = root.resolve("rollout118.binding");
        byte[] raw = FirstLaunchFiles.read(path, 16_384);
        if (!FirstLaunchFiles.sha(raw).equals(journal.get("binding"))) throw new IOException(BINDING);
        var binding = LocalApply67.verify(key, raw);
        if (!"118".equals(binding.get("schema")) || !run.equals(binding.get("run"))
                || !label(binding.get("label")).equals(journal.get("label"))) throw new IOException(BINDING);
        label(binding.get("priorLabel"));
        for (String field : Set.of("release", "priorRelease")) uuid(binding.get(field), BINDING);
        for (String field : Set.of("oldInventory", "newInventory", "client", "server", "codeSeal"))
            if (!hash(binding.get(field))) throw new IOException(BINDING);
        if (!"none".equals(binding.get("change"))) uuid(binding.get("change"), BINDING);
        int source = generation(binding.get("source"));
        int target = generation(binding.get("target"));
        if (target != source + 1) throw new IOException(BINDING);
        String level = binding.get("level");
        if (level != null && (!level.matches("[A-Za-z0-9_-]{1,80}")
                || Set.of("mods", "config", "libraries").contains(level.toLowerCase(java.util.Locale.ROOT))))
            throw new IOException(BINDING);

        String current = FirstLaunchFiles.inventory(server);
        boolean oldSet = current.equals(binding.get("oldInventory"));
        boolean newSet = current.equals(binding.get("newInventory"));
        boolean changedSet = !binding.get("oldInventory").equals(binding.get("newInventory"));
        boolean retainedPlan = !"none".equals(binding.get("change")) && exists(root.resolve("change104"));
        boolean tracked = "1".equals(journal.get("recovery"));

        if (tracked && "RETURNING_PRIOR".equals(phase)) {
            return oldSet || retainedPlan ? new Plan(Action.RESTORE_PRIOR, "", binding, round)
                    : new Plan(Action.REVIEW, WRONG_INVENTORY, binding, round);
        }
        if ("ACTIVE_UPDATED".equals(phase)) {
            return newSet ? new Plan(Action.KEEP_TARGET, "", binding, round)
                    : new Plan(Action.REVIEW, WRONG_INVENTORY, binding, round);
        }

        var launch = target(server, root, key, journal, run, phase, target, binding.get("newInventory"),
                tracked, changedSet);
        if (launch == Launch.READY) {
            return newSet ? new Plan(Action.KEEP_TARGET, "", binding, round)
                    : new Plan(Action.REVIEW, WRONG_INVENTORY, binding, round);
        }
        if (launch == Launch.WORLD_OPEN) {
            if (reviewed && newSet) return new Plan(Action.KEEP_TARGET, "", binding, round);
            return new Plan(Action.REVIEW, newSet ? WORLD_OPEN : WRONG_INVENTORY, binding, round);
        }
        if (launch == Launch.UNKNOWN)
            return new Plan(Action.REVIEW, NO_PROOF, binding, round);
        if (launch == Launch.BEFORE_WORLD || BEFORE_TARGET.contains(phase)
                || tracked && "FAILED".equals(phase)) {
            return oldSet || retainedPlan ? new Plan(Action.RESTORE_PRIOR, "", binding, round)
                    : new Plan(Action.REVIEW, WRONG_INVENTORY, binding, round);
        }
        if (reviewed && !tracked && newSet && changedSet)
            return new Plan(Action.KEEP_TARGET, "", binding, round);
        return new Plan(Action.REVIEW, NO_PROOF, binding, round);
    }

    private static Launch target(Path server, Path root, byte[] key, Map<String, String> journal, String run,
                                 String phase, int generation, String inventory, boolean tracked,
                                 boolean changedSet) throws IOException {
        String launch = journal.get("targetLaunch");
        String textGeneration = Integer.toString(generation);
        if (launch == null) {
            if (tracked) {
                return Set.of("ACTIVE_UPDATED", "STARTING_TARGET").contains(phase) ? Launch.UNKNOWN : Launch.ABSENT;
            }
            // Legacy controllers didn't record the UUID in the journal. A STARTING_TARGET record
            // precedes the launch. On FAILED an equal inventory could be a restarted prior release.
            if (!phase.equals("STARTING_TARGET") && !(phase.equals("FAILED") && changedSet))
                return Launch.ABSENT;
            Path mapping = root.resolve("channels118").resolve(textGeneration);
            if (!exists(mapping)) return Launch.UNKNOWN;
            var record = read(key, mapping);
            if (!matches(record, "118", server, run, textGeneration)) return Launch.UNKNOWN;
            launch = record.get("launch");
        }
        launch = uuid(launch, BINDING);
        Path channel = root.resolve("runs").resolve(launch);
        var binding = read(key, channel.resolve("launch104"));
        if (!matches(binding, "104", server, run, textGeneration) || !launch.equals(binding.get("launch")))
            return Launch.UNKNOWN;

        var session = read(key, channel.resolve("server-" + generation + ".session"));
        if (!"74".equals(session.get("schema")) || !run.equals(session.get("run"))
                || !textGeneration.equals(session.get("generation")) || !inventory.equals(session.get("inventory")))
            return Launch.UNKNOWN;

        Path mark = channel.resolve("ready104");
        if (exists(mark)) {
            var ready = read(key, mark);
            if (!ready.equals(Map.of("schema", "104", "run", run, "launch", launch, "generation", textGeneration,
                    "inventory", inventory, "phase", "READY"))) return Launch.UNKNOWN;
            return Launch.READY;
        }

        Path receiptPath = channel.resolve("server-" + generation + ".status");
        if (exists(receiptPath)) {
            var receipt = read(key, receiptPath);
            if (!receipt.keySet().equals(RECEIPT_FIELDS) || !"74".equals(receipt.get("schema"))
                    || !run.equals(receipt.get("run")) || !textGeneration.equals(receipt.get("generation"))
                    || !inventory.equals(receipt.get("inventory"))) return Launch.UNKNOWN;
            String phaseOfLaunch = receipt.get("phase");
            if ("READY".equals(phaseOfLaunch)) {
                return "0".equals(receipt.get("sequence")) && ZERO.toString().equals(receipt.get("request"))
                        && "none".equals(receipt.get("round")) && receipt.get("at").matches("[1-9][0-9]{0,16}")
                        ? Launch.READY : Launch.UNKNOWN;
            }
            if (Set.of("SAVED", "STOPPED_SAVED", "COMMAND_ACCEPTED", "QUIESCED").contains(phaseOfLaunch))
                return Launch.WORLD_OPEN;
        }

        Path worldPath = channel.resolve("world104");
        if (exists(worldPath)) {
            var world = read(key, worldPath);
            return world.equals(Map.of("schema", "104", "run", run, "launch", launch,
                    "generation", textGeneration, "phase", "WORLD_OPENING")) ? Launch.WORLD_OPEN : Launch.UNKNOWN;
        }
        // Only the new owner binds the launch before spawning the verified before-world adapter.
        return tracked ? Launch.BEFORE_WORLD : Launch.UNKNOWN;
    }

    private static Plan none() {
        return new Plan(Action.NONE, "", Map.of(), "none");
    }

    private static boolean matches(Map<String, String> record, String schema, Path server, String run, String generation) {
        return record.keySet().equals(LAUNCH_FIELDS) && schema.equals(record.get("schema"))
                && run.equals(record.get("run")) && generation.equals(record.get("generation"))
                && server.toString().equals(record.get("profile"));
    }

    private static Map<String, String> read(byte[] key, Path path) throws IOException {
        return LocalApply67.verify(key, FirstLaunchFiles.read(path, 16_384));
    }

    private static byte[] key(Path root) throws IOException {
        byte[] key = FirstLaunchFiles.read(root.resolve("owner74.key"), 32);
        if (key.length != 32) throw new IOException(RECORD);
        return key;
    }

    private static boolean exists(Path path) throws IOException {
        return Files.exists(FirstLaunchFiles.safe(path), LinkOption.NOFOLLOW_LINKS);
    }

    private static boolean hash(String value) {
        return value != null && value.matches("[a-f0-9]{64}");
    }

    private static String label(String value) throws IOException {
        if (value == null || !value.matches("[A-Za-z0-9][A-Za-z0-9_-]{0,39}")) throw new IOException(BINDING);
        return value;
    }

    private static String uuid(String value, String error) throws IOException {
        try {
            if (value != null) {
                UUID parsed = UUID.fromString(value);
                if (!ZERO.equals(parsed) && parsed.toString().equals(value)) return value;
            }
        } catch (IllegalArgumentException invalid) {
            throw new IOException(error, invalid);
        }
        throw new IOException(error);
    }

    private static int generation(String value) throws IOException {
        if (value == null || !value.matches("[1-9][0-9]{0,8}")) throw new IOException(BINDING);
        return Integer.parseInt(value);
    }
}
