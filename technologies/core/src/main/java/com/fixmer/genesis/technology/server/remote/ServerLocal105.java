package com.fixmer.genesis.technology.server.remote;

import com.fixmer.genesis.technology.server.firstlaunch.*;
import java.io.*;
import java.nio.channels.*;
import java.nio.file.*;
import java.util.*;

/** OS-owner controls do not redeploy the mod, need Python, or require a fresh build. */
public final class ServerLocal105 {
    private ServerLocal105() {}
    public static Map<String,String> observe(Path server) throws Exception {
        server = FirstLaunchFiles.safe(server);
        if(!Files.isDirectory(server)) return Map.of("phase","INVALID_FOLDER","error","SERVER105_FOLDER_REQUIRED");
        var state=ServerOffline107.observe(server,ServerApp104.state(server));
        String phase=state.getOrDefault("phase", "");
        if (!Set.of("RECOVERY_REQUIRED", "FAILED", "STOPPED", "BOOTSTRAP_FAILED_RESTORED").contains(phase))
            return state;
        Path root=ServerApp104.root(server);
        Path review=FirstLaunchFiles.safe(root.resolve("review104"));
        boolean pending=ServerOffline107.pendingRecovery(root);
        boolean reviewed=Files.exists(review,LinkOption.NOFOLLOW_LINKS);
        if (!reviewed && !pending && !phase.equals("RECOVERY_REQUIRED")) return state;

        String reason="";
        if (reviewed) {
            byte[] key=FirstLaunchFiles.read(root.resolve("owner74.key"),32);
            var record=LocalApply67.verify(key,FirstLaunchFiles.read(review,16384));
            if (!"104".equals(record.get("schema"))) throw new IOException("SERVER105_REVIEW_RECORD");
            reason=record.getOrDefault("reason", "");
        }
        var copy=new HashMap<>(state);
        copy.put("phase", "RECOVERY_REQUIRED");
        copy.put("recoveryReason", reason);
        copy.put("repairPending", Boolean.toString(pending && !reason.equals("FOLDER118_RECOVERY_WORLD_OPEN")));
        if (reason.startsWith("FOLDER118_RECOVERY_")) copy.put("error",reason);
        else if (pending && state.getOrDefault("error", "").isBlank()) copy.put("error", "SERVER105_RECOVERY_PENDING");
        return Map.copyOf(copy);
    }
    public static Map<String,String> withRollout(Path server, Map<String,String> owner) throws IOException {
        if(owner.getOrDefault("run","").isBlank())return owner;
        Path root=ServerApp104.root(server);
        Path journal=FirstLaunchFiles.safe(root.resolve("rollout118"));
        if(!Files.exists(journal))return owner;
        byte[] key=FirstLaunchFiles.read(root.resolve("owner74.key"),32);
        var rollout=LocalApply67.verify(key,FirstLaunchFiles.read(journal,16384));
        boolean paused = "RESTORED".equals(rollout.get("phase")) && !rollout.getOrDefault("queuedOffer", "").isBlank();
        if(!"118".equals(rollout.get("schema"))||(!paused&&!owner.get("run").equals(rollout.get("run"))))return owner;
        var observed=new HashMap<>(owner);
        observed.put("rolloutLabel",rollout.getOrDefault("label",""));
        observed.put("rolloutPhase",rollout.getOrDefault("phase",""));
        observed.put("rolloutReason",rollout.getOrDefault("reason",""));
        observed.put("rolloutCommitError",rollout.getOrDefault("commitError",""));
        observed.put("rolloutCommitRequest",rollout.getOrDefault("commitRequest",""));
        observed.put("rolloutOfferState",paused ? "PAUSED" : rollout.getOrDefault("offerState",""));
        return Map.copyOf(observed);
    }

    public static String deploymentStart(Map<String,String> owner,boolean working) {
        String phase=owner.getOrDefault("phase","");
        if (phase.equals("RECOVERY_REQUIRED") && "true".equals(owner.get("repairPending"))
                && !"WORLD_MAY_HAVE_CHANGED".equals(owner.get("recoveryReason")))
            return working ? "WAIT" : "REPAIR";
        if(Set.of("RECOVERY_REQUIRED","OWNER_UNAVAILABLE","INVALID_FOLDER","WAITING_FOR_STOP").contains(phase))
            return "BLOCKED";
        if(working||"true".equals(owner.get("busy"))||
            Set.of("STARTING","STOPPING","CHECKING","RESTARTING","WAITING_ALL_INSTALLED").contains(phase))
            return "WAIT";
        if(phase.equals("RUNNING"))return "READY";
        if(Set.of("STOPPED","FAILED","BOOTSTRAP_FAILED_RESTORED").contains(phase))return "START";
        return "BLOCKED";
    }

    public record Deployment(String phase,String error) {}
    public static Deployment deployment(Map<String,String> owner,String run,String label,String request) {
        var waiting=new Deployment("COMMIT_QUEUED","");
        if(run.isBlank()||label.isBlank()||!run.equals(owner.get("run")))return waiting;
        String serverPhase=owner.getOrDefault("phase","");
        boolean stopped=Set.of("FAILED","STOPPED","RECOVERY_REQUIRED","BOOTSTRAP_FAILED_RESTORED").contains(serverPhase);
        if(label.equals(owner.get("rolloutLabel"))) {
            String phase=owner.getOrDefault("rolloutPhase","");
            String offer = owner.getOrDefault("rolloutOfferState", "");
            if (offer.equals("PAUSED")) {
                if (!stopped || serverPhase.equals("STOPPED")) return new Deployment("OFFER_PAUSED", "");
                String error=owner.getOrDefault("error", "");
                return new Deployment("ERROR",error.isBlank()?"AUTO156_SERVER_NOT_READY":error);
            }
            if(Set.of("RESTORED","FAILED","INTERRUPTED","CANCELLED").contains(phase)) {
                String reason=owner.getOrDefault("rolloutReason","");
                return new Deployment("ERROR",reason.isBlank()?"FOLDER118_"+phase:reason);
            }
            if(Set.of("ACTIVE_UPDATED","CLOSED").contains(phase)&&"RUNNING".equals(owner.get("phase")))
                return new Deployment("COMMITTED","");
            String refused=owner.getOrDefault("rolloutCommitError","");
            if(phase.equals("PREPARED")&&!refused.isBlank()
                    &&(request.isBlank()||request.equals(owner.get("rolloutCommitRequest"))))
                return new Deployment("COMMIT_REJECTED",refused);
            if (!stopped && phase.equals("PREPARED") && offer.equals("WAITING_PLAYERS"))
                return new Deployment("WAITING_PLAYERS", "");
            if (!stopped && phase.equals("PREPARED") && offer.equals("OFFERING"))
                return new Deployment("HANDED_OFF", "");
        }
        if(!request.isBlank()&&request.equals(owner.get("request"))&&Set.of("REJECTED","FAILED").contains(owner.getOrDefault("requestResult",""))){
            String error=owner.getOrDefault("error","");
            String phase="REJECTED".equals(owner.get("requestResult"))?"COMMIT_REJECTED":"ERROR";
            return new Deployment(phase,error.isBlank()?"AUTO156_COMMAND_REJECTED":error);
        }
        if(stopped){
            String error=owner.getOrDefault("error","");
            return new Deployment("ERROR",error.isBlank()?"AUTO156_SERVER_NOT_READY":error);
        }
        return waiting;
    }

    public record Receipt(UUID request, String run, String generation, ServerControl.Action action) {}

    public static UUID command(Path server,String operation) throws Exception {
        if (!Set.of("restart", "stop").contains(operation)) throw new IOException("SERVER104_ACTION");
        return queue(server, ServerControl.Action.parse(operation)).request();
    }

    static Receipt queue(Path server, ServerControl.Action action) throws Exception {
        boolean restart = action == ServerControl.Action.RESTART;
        var state = observe(server);
        var view = ServerView105.of(state,true,false);
        if(restart ? !view.canStart() || !view.operation().equals("restart") : !view.canStop()) throw new IOException("SERVER104_BUSY_OR_STOPPED");
        var admin = DedicatedAdmin75.open(ServerApp104.root(server));
        if(!admin.isInPlace104()) throw new IOException("SERVER105_NOT_MANAGED");
        if (!admin.run.toString().equals(state.get("run"))) throw new IOException("SERVER104_STALE_REQUEST");
        UUID request = UUID.randomUUID();
        String generation = state.get("generation");
        admin.submitLocal(request, restart ? "RESTART" : "SHUTDOWN", generation);
        return new Receipt(request, admin.run.toString(), generation, action);
    }
    private static FileChannel lockFile(Path path) throws IOException {
        FirstLaunchFiles.safe(path);
        FileChannel channel = FileChannel.open(path,StandardOpenOption.CREATE,StandardOpenOption.WRITE,LinkOption.NOFOLLOW_LINKS);
        try{FirstLaunchFiles.privateMode(path);return channel;}catch(IOException failed){channel.close();throw failed;}
    }
    private static FileLock lock(FileChannel c) throws IOException {
        try { FileLock held=c.tryLock(0,1,false); if(held==null) throw new IOException("SERVER105_DIRECTORY_BUSY"); return held; }
        catch(OverlappingFileLockException busy) { throw new IOException("SERVER105_DIRECTORY_BUSY",busy); }
    }
    /** Legacy profiles without an unfinished rollout can clear their completed local review. */
    public static void acknowledge(Path server) throws Exception {
        server=FirstLaunchFiles.safe(server);Path root=ServerApp104.root(server);
        if(!Files.isDirectory(root)) throw new IOException("SERVER105_NOT_MANAGED");
        try(var owner=lockFile(root.resolve("owner104.lock"));var ownerLock=lock(owner);
            var game=lockFile(root.resolve("game104.lock"));var gameLock=lock(game)) {
            var state=observe(server);
            if(!state.getOrDefault("phase","").equals("RECOVERY_REQUIRED")) throw new IOException("SERVER105_NO_REVIEW");
            byte[] key=FirstLaunchFiles.read(root.resolve("owner74.key"),32);
            var review=LocalApply67.verify(key,FirstLaunchFiles.read(root.resolve("review104"),16384));
            if(!review.getOrDefault("schema","").equals("104")) throw new IOException("SERVER105_REVIEW_RECORD");
            if(Boolean.parseBoolean(state.get("repairPending"))) throw new IOException("SERVER105_RECOVERY_PENDING");
            Path rollout=FirstLaunchFiles.safe(root.resolve("rollout118"));
            if(Files.exists(rollout,LinkOption.NOFOLLOW_LINKS)){
                var journal=LocalApply67.verify(key,FirstLaunchFiles.read(rollout,16384));
                if(!"118".equals(journal.get("schema"))||!Set.of("CLOSED","CANCELLED","RESTORED").contains(journal.getOrDefault("phase","")))
                    throw new IOException("SERVER105_RECOVERY_PENDING");
            }
            var properties=new Properties();Path settings=FirstLaunchFiles.safe(server.resolve("server.properties"));
            if(Files.isRegularFile(settings)) {
                byte[] raw = FirstLaunchFiles.read(settings, 262144);
                String text = new String(raw, java.nio.charset.StandardCharsets.UTF_8);
                if (text.startsWith("\uFEFF")) text = text.substring(1);
                try (var reader = new StringReader(text)) { properties.load(reader); }
            }
            String level=properties.getProperty("level-name","world");
            if(!level.matches("[A-Za-z0-9_-]{1,80}") || Set.of("mods","config","libraries").contains(level.toLowerCase(Locale.ROOT))) throw new IOException("SERVER104_WORLD_NAME");
            Path world=FirstLaunchFiles.safe(server.resolve(level));
            if(Files.exists(world)) {
                Path session=FirstLaunchFiles.safe(world.resolve("session.lock"));
                try(var worldChannel=FileChannel.open(session,StandardOpenOption.READ,StandardOpenOption.WRITE,LinkOption.NOFOLLOW_LINKS);var worldLock=lock(worldChannel)) { complete(root,key,state); }
            } else complete(root,key,state);
        }
    }
    private static void complete(Path root,byte[] key,Map<String,String> old) throws Exception {
        // Publish STOPPED before removing the review marker; a crash still leaves the marker blocking startup.
        var state=new HashMap<>(old);state.remove("repairPending");state.remove("recoveryReason");state.put("phase","STOPPED");state.put("error","");state.put("busy","false");state.put("updated",Long.toString(System.currentTimeMillis()));
        FirstLaunchFiles.write(root.resolve("state104"),LocalApply67.sign(key,state),true);
        Files.delete(root.resolve("review104"));
    }
}
