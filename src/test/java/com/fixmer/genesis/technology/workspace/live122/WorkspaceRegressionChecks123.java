package com.fixmer.genesis.technology.workspace.live122;

import com.fixmer.genesis.technology.workspace.collaboration121.*;
import com.fixmer.mared.gui2.framework.components.editor.*;
import java.nio.file.*;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import static com.fixmer.genesis.technology.workspace.collaboration121.WorkspacePolicy121.*;

/** Production recovery/retry/authorization code, real journals and export directories. */
public final class WorkspaceRegressionChecks123 {
    private static int checks;
    private static final UUID OWNER=new UUID(123,1), DEV=new UUID(123,2), PEER=new UUID(123,3);
    private static void check(boolean value) { checks++; if(!value)throw new AssertionError("Regression123 #"+checks); }
    private interface Checked { void run() throws Exception; }
    private static void rejects(Checked action) throws Exception {
        try { action.run(); } catch(Exception expected) { check(true); return; }
        throw new AssertionError("Expected rejection #"+(checks+1));
    }
    private static Map<String,String> q(String op,String project,Map<String,String> fields) {
        var q=new TreeMap<>(fields);q.put("op",op);q.put("project",project);q.put("request",UUID.randomUUID().toString());return q;
    }
    private static Map<String,String> call(WorkspaceHub122 hub,UUID actor,String op,String project,Map<String,String> fields)throws Exception {
        return hub.execute(actor,true,"Player",q(op,project,fields));
    }
    private static String rev(WorkspaceHub122 hub,String project)throws Exception { return call(hub,OWNER,"VIEW",project,Map.of()).get("revision"); }
    private static void requests() {
        var create=q("CREATE","",Map.of("text","Project"));
        var pending=new WorkspaceRequest123(create,0);
        check(pending.tick(2_999_999_999L)==WorkspaceRequest123.Action.WAIT);
        check(pending.tick(3_000_000_000L)==WorkspaceRequest123.Action.UNKNOWN);
        pending=new WorkspaceRequest123(create,0);pending.busy(10);
        check(pending.tick(500_000_009L)==WorkspaceRequest123.Action.WAIT);
        check(pending.tick(500_000_010L)==WorkspaceRequest123.Action.SEND);
        check(pending.request().equals(create));
        // A lost response after the BUSY retry must NOT cause another CREATE.
        check(pending.tick(3_500_000_010L)==WorkspaceRequest123.Action.UNKNOWN);
        var edit=q("EDIT",OWNER.toString(),Map.of("path","a.java","batch","opaque","lease","opaque"));
        pending=new WorkspaceRequest123(edit,0);
        check(pending.tick(3_000_000_000L)==WorkspaceRequest123.Action.SEND);
        check(pending.tick(6_000_000_000L)==WorkspaceRequest123.Action.SEND);
        check(pending.request().equals(edit));
        pending.busy(6_000_000_000L);
        check(pending.tick(15_000_000_000L)==WorkspaceRequest123.Action.UNKNOWN);
    }
    private static void recovery(Path root)throws Exception {
        var original=new CollaborativeDocument121();original.apply(original.replace(OWNER,0,0,"original"));
        var replacement=new CollaborativeDocument121();replacement.apply(replacement.replace(PEER,0,0,"new file"));
        var replica=new WorkspaceReplica122(DEV,original.snapshot());
        String oldEpoch=UUID.randomUUID().toString(),currentEpoch=UUID.randomUUID().toString(),store="a".repeat(64);
        var saved=new TreeMap<>(replica.checkpoint("unsent local draft"));saved.put("epoch",oldEpoch);
        var cache=new WorkspaceCache122(root.resolve("cache"));
        cache.save(DEV,store,OWNER,"src/A.java",saved);
        // Repeated close/reopen MUST NOT relabel the stale target with the new epoch.
        for(int n=0;n<3;n++) {
            var recovered=WorkspaceReplica122.recover(DEV,cache.load(DEV,store,OWNER,"src/A.java"),currentEpoch,replacement.snapshot());
            check(recovered.stale());check(recovered.epoch().equals(oldEpoch));
            check(recovered.target().equals("unsent local draft"));check(recovered.replica().text().equals("new file"));
            var next=new TreeMap<>(recovered.replica().checkpoint(recovered.target()));next.put("epoch",recovered.epoch());
            cache.save(DEV,store,OWNER,"src/A.java",next);
        }
        var clean=new TreeMap<>(replica.checkpoint(replica.text()));clean.put("epoch",oldEpoch);
        // Within one epoch, the server advances the revision of the existing document.
        var updated=new CollaborativeDocument121(original.snapshot());
        updated.apply(updated.replace(PEER,0,updated.visibleIds().size(),"new file"));
        var current=WorkspaceReplica122.recover(DEV,clean,oldEpoch,updated.snapshot());
        check(!current.stale());check(current.target().equals("new file"));
        var cleanReplacement = WorkspaceReplica122.recover(DEV, clean, currentEpoch, replacement.snapshot());
        check(!cleanReplacement.stale());
        check(cleanReplacement.epoch().equals(currentEpoch));
        check(cleanReplacement.target().equals("new file"));
    }

    private static void recoverAfterLostReply(Path root) throws Exception {
        String path = "src/Main.java";
        try (var hub = new WorkspaceHub122(root.resolve("mixed-hub"));
             var drafts = new WorkspaceDraftIO(root.resolve("mixed-drafts"))) {
            String project = call(hub, OWNER, "CREATE", "", Map.of("text", "Mixed draft")).get("project");
            call(hub, OWNER, "MEMBER", project, Map.of("target", DEV.toString(), "role", "DEVELOPER",
                    "prefix", "", "deny", "", "hidden", "", "rev", rev(hub, project)));
            call(hub, OWNER, "NEW", project, Map.of("path", path, "rev", rev(hub, project)));
            var opened = call(hub, DEV, "OPEN", project, Map.of("path", path));
            var local = new WorkspaceReplica122(DEV, WorkspaceCodec122.document(opened.get("document")));
            grant(local, opened);
            check(local.prepare("local"));
            var first = local.first();
            var key = new WorkspaceDraftIO.Key(DEV, opened.get("store"), UUID.fromString(project), path);
            String target = "local λ";
            drafts.stage(key, opened.get("epoch"), local.snapshotCheckpoint(target)).get(10, TimeUnit.SECONDS);
            commitEdit(hub, DEV, project, path, first);

            var peerOpen = call(hub, OWNER, "OPEN", project, Map.of("path", path));
            var peer = new WorkspaceReplica122(OWNER, WorkspaceCodec122.document(peerOpen.get("document")));
            grant(peer, peerOpen);
            check(peer.prepare("local + peer 😀"));
            commitEdit(hub, OWNER, project, path, peer.first());

            var reopened = call(hub, DEV, "OPEN", project, Map.of("path", path));
            var loaded = drafts.open(key, reopened.get("epoch"), reopened.get("document"), false).get(10, TimeUnit.SECONDS);
            check(loaded.cacheError() == null && !loaded.recovery().stale());
            var recovered = loaded.recovery().replica();
            check(loaded.serverText().equals("local + peer 😀"));
            check(loaded.recovery().target().equals(target));
            check(recovered.text().equals("local") && recovered.first().equals(first));
            grant(recovered, reopened);
            check(recovered.prepare(loaded.recovery().target()));

            String beforeRetry = rev(hub, project);
            while (recovered.pending()) {
                var edit = recovered.first();
                var result = commitEdit(hub, DEV, project, path, edit);
                if (edit.equals(first)) check(rev(hub, project).equals(beforeRetry));
                recovered.acknowledge(edit.request(), WorkspaceCodec122.document(result.get("document")));
            }
            check(recovered.text().equals("local + peer 😀 λ"));
            var synced = call(hub, OWNER, "SYNC", project, Map.of("path", path));
            check(new CollaborativeDocument121(WorkspaceCodec122.document(synced.get("document"))).text().equals(recovered.text()));
        }
    }

    private static void grant(WorkspaceReplica122 replica, Map<String,String> grant) {
        replica.grant(grant.get("lease"), Long.parseLong(grant.get("first")), Long.parseLong(grant.get("last")));
    }

    private static Map<String,String> commitEdit(WorkspaceHub122 hub, UUID actor, String project,
                                                 String path, WorkspaceReplica122.Pending edit) throws Exception {
        return hub.execute(actor, true, "Player", Map.of("op", "EDIT", "project", project,
                "path", path, "request", edit.request().toString(), "batch", edit.batch(), "lease", edit.lease()));
    }

    private static void orderedDraftWrites(Path root) throws Exception {
        var gate = new CountDownLatch(1);
        var cache = root.resolve("ordered-drafts");
        var key = new WorkspaceDraftIO.Key(DEV, "a".repeat(64), OWNER, "src/A.java");
        var other = new WorkspaceDraftIO.Key(PEER, key.store(), key.project(), key.path());
        String epoch = UUID.randomUUID().toString();
        var empty = new CollaborativeDocument121().snapshot();
        String document = WorkspaceCodec122.document(empty);
        var replica = new WorkspaceReplica122(DEV, empty);
        replica.grant("lease", 1, 512);
        check(replica.prepare("queued"));
        var first = replica.first();

        try (var io = new WorkspaceDraftIO(cache, work -> new Thread(() -> {
            try { gate.await(); }
            catch (InterruptedException stopped) { Thread.currentThread().interrupt(); return; }
            work.run();
        }))) {
            try {
                var automatic = io.save(key, epoch, replica.snapshotCheckpoint("queued A"));
                boolean coalesced = true;
                for (int i = 0; i < 128; i++) {
                    coalesced &= io.save(key, epoch, replica.snapshotCheckpoint("queued " + i)) == automatic;
                }
                check(coalesced);
                var staged = io.stage(key, epoch, replica.snapshotCheckpoint("queued exact"));
                check(staged == automatic && !staged.isDone());
                var stagedRead = io.open(key, epoch, document, false);

                check(replica.prepare("queued and changed"));
                var latest = io.save(key, epoch, replica.snapshotCheckpoint("queued and changed again"));
                check(latest != staged);
                var latestRead = io.open(key, epoch, document, false);
                var otherRead = io.open(other, epoch, document, false);
                var cancelledKey = new WorkspaceDraftIO.Key(DEV, key.store(), key.project(), "src/B.java");
                var cancelled = io.save(cancelledKey, epoch, replica.snapshotCheckpoint("cancelled autosave"));
                check(cancelled.cancel(false));
                var replacement = io.stage(cancelledKey, epoch, replica.snapshotCheckpoint("exact after cancellation"));
                check(!replacement.isDone());
                var replacementRead = io.open(cancelledKey, epoch, document, false);
                io.close();
                gate.countDown();

                var exact = stagedRead.get(10, TimeUnit.SECONDS).recovery();
                check(exact.target().equals("queued exact"));
                check(exact.replica().first().equals(first) && exact.replica().pendingCount130() == 1);
                var newest = latestRead.get(10, TimeUnit.SECONDS).recovery();
                check(newest.target().equals("queued and changed again") && newest.replica().pendingCount130() == 2);
                check(otherRead.get(10, TimeUnit.SECONDS).recovery().target().isEmpty());
                replacement.get(10, TimeUnit.SECONDS);
                check(replacementRead.get(10, TimeUnit.SECONDS).recovery().target().equals("exact after cancellation"));
                check(io.awaitTermination(Duration.ofSeconds(10)));
                check(io.stage(key, epoch, replica.snapshotCheckpoint("closed")).isCompletedExceptionally());
            } finally {
                gate.countDown();
            }
        }
        try (var io = new WorkspaceDraftIO(cache)) {
            var reopened = io.open(key, epoch, document, false).get(10, TimeUnit.SECONDS);
            check(reopened.recovery().target().equals("queued and changed again"));
        }
        String fileName = WorkspaceRelease121.sha(key.path().getBytes(java.nio.charset.StandardCharsets.UTF_8)) + ".draft122";
        Path draftFile;
        try (var files = Files.walk(cache)) {
            draftFile = files.filter(path -> path.getFileName().toString().equals(fileName)).findFirst().orElseThrow();
        }
        byte[] corrupt = {0, 1, 2, 3};
        Files.write(draftFile, corrupt);
        try (var io = new WorkspaceDraftIO(cache)) {
            var broken = io.open(key, epoch, document, false).get(10, TimeUnit.SECONDS);
            check(broken.cacheError() instanceof java.io.IOException && broken.recovery().target().isEmpty());
            check(Arrays.equals(Files.readAllBytes(draftFile), corrupt));
        }

        // A failing write leaves the exact staging future failed. A healthy cache can accept a retry.
        Path blocked = Files.createFile(root.resolve("blocked-drafts"));
        try (var io = new WorkspaceDraftIO(blocked)) {
            try {
                io.stage(key, epoch, replica.snapshotCheckpoint("retry")).get(10, TimeUnit.SECONDS);
                throw new AssertionError("A failed disk write cannot release an edit");
            } catch (ExecutionException failure) {
                check(failure.getCause() instanceof java.io.IOException);
            }
            Files.delete(blocked);
            io.stage(key, epoch, replica.snapshotCheckpoint("retry")).get(10, TimeUnit.SECONDS);
            check(io.open(key, epoch, document, false).get(10, TimeUnit.SECONDS).recovery().target().equals("retry"));
        }
    }
    private static void hub(Path root)throws Exception {
        try(var hub=new WorkspaceHub122(root.resolve("hub"))) {
            String p=call(hub,OWNER,"CREATE","",Map.of("text","Regression")).get("project");
            call(hub,OWNER,"MEMBER",p,Map.of("target",DEV.toString(),"role","DEVELOPER","prefix","","deny","","hidden","","rev",rev(hub,p)));
            call(hub,OWNER,"NEW",p,Map.of("path","src/A.java","rev",rev(hub,p)));
            call(hub,OWNER,"NEW",p,Map.of("path","private/Secret.java","rev",rev(hub,p)));
            var opened=call(hub,DEV,"OPEN",p,Map.of("path","src/A.java"));
            String revision=rev(hub,p);
            for(int n=0;n<4;n++) {
                var synced=call(hub,DEV,"SYNC",p,Map.of("path","src/A.java"));
                check(synced.containsKey("document"));check(!synced.containsKey("lease"));
                check(synced.get("revision").equals(revision));
            }
            rejects(()->call(hub,OWNER,"NEW",p,Map.of("path","src/A.java/child","rev",rev(hub,p))));
            rejects(()->call(hub,OWNER,"NEW",p,Map.of("path","SRC","rev",rev(hub,p))));
            rejects(()->call(hub,OWNER,"RENAME",p,Map.of("path","private/Secret.java","target","src/a.JAVA/nested","rev",rev(hub,p))));
            check(call(hub,OWNER,"OPEN",p,Map.of("path","private/Secret.java")).containsKey("document"));
            call(hub,OWNER,"MEMBER",p,Map.of("target",DEV.toString(),"role","DEVELOPER","prefix","private","deny","","hidden","CODE","rev",rev(hub,p)));
            var view=call(hub,DEV,"VIEW",p,Map.of());
            check(!view.get("files").contains("Secret"));check(!view.get("changes").contains("Secret"));
            rejects(()->call(hub,DEV,"SYNC",p,Map.of("path","private/Secret.java")));
            // Owner presence in a hidden document must not reveal its path through another document.
            call(hub,OWNER,"POLL",p,Map.of("path","private/Secret.java","anchor",WorkspaceCodec122.id(CollaborativeDocument121.ROOT),"selection",WorkspaceCodec122.id(CollaborativeDocument121.ROOT),"color","123","sequence","1","session",UUID.randomUUID().toString()));
            check(!call(hub,DEV,"SYNC",p,Map.of("path","src/A.java")).get("peers").contains("Secret"));
            call(hub,DEV,"POLL",p,Map.of("path","src/A.java","anchor",WorkspaceCodec122.id(CollaborativeDocument121.ROOT),"selection",WorkspaceCodec122.id(CollaborativeDocument121.ROOT),"color","123","sequence","1","session",UUID.randomUUID().toString(),"editing","true"));
            check(call(hub,OWNER,"SYNC",p,Map.of("path","src/A.java")).get("peers").contains("Player *"));
            rejects(()->call(hub,DEV,"POLL",p,Map.of("path","src/A.java","anchor",WorkspaceCodec122.id(CollaborativeDocument121.ROOT),"selection",WorkspaceCodec122.id(CollaborativeDocument121.ROOT),"color","123","sequence","2","session",UUID.randomUUID().toString(),"editing","invalid")));
            call(hub,OWNER,"NEW",p,Map.of("path","input122.manifest","rev",rev(hub,p)));
            var preview=call(hub,OWNER,"PREVIEW",p,Map.of("paths","input122.manifest","rev",rev(hub,p)));
            call(hub,OWNER,"APPROVE",p,Map.of("hash",preview.get("hash"),"rev",preview.get("revision")));
            rejects(()->call(hub,OWNER,"EXPORT",p,Map.of()));
            check(!Files.exists(root.resolve("hub").resolve(p).resolve("exports")));
            // A release that mixes a retained file with its new child cannot be exported.
            var a=new WorkspaceRelease121.File("tree",1,new byte[]{1});
            var b=new WorkspaceRelease121.File("TREE/child",1,new byte[]{2});
            rejects(()->WorkspaceRelease121.freeze(OWNER,1,OWNER,Map.of(a.path(),a,b.path(),b)));
            var local=new WorkspaceReplica122(DEV,WorkspaceCodec122.document(opened.get("document")));
            local.grant(opened.get("lease"),Long.parseLong(opened.get("first")),Long.parseLong(opened.get("last")));
            check(local.prepare("not approved"));var op=local.first();
            call(hub,OWNER,"MEMBER",p,Map.of("target",DEV.toString(),"role","VIEWER","prefix","","deny","","hidden","","rev",rev(hub,p)));
            rejects(()->call(hub,DEV,"EDIT",p,Map.of("path","src/A.java","batch",op.batch(),"lease",op.lease())));
        }
    }
    private static void readOnly() {
        var doc=new EditorDocument();doc.setValue("copy me");doc.startSelection(0,0);doc.extendSelection(0,7);
        var clipboard=new StringBuilder();
        var host=new EditorController.EditorHost() {
            public int x(){return 0;}public int y(){return 0;}public int w(){return 400;}public int h(){return 300;}
            public boolean focused(){return true;}public void requestFocus(){}public boolean editable(){return false;}
            public String clipboardGet(){return "overwrite";}public void clipboardSet(String text){clipboard.append(text);}
        };
        var controller=new EditorController(host,doc,new EditorHistory(),new EditorView(),()->{throw new AssertionError("read-only mutation");});
        check(controller.keyPressed(67,0,2));check(clipboard.toString().equals("copy me"));
        check(!controller.charTyped('x',0));
        for(int key:new int[]{86,88,90,89,259,261,257})check(!controller.keyPressed(key,0,2));
        check(doc.getValue().equals("copy me"));check(doc.getSelectedText().equals("copy me"));
    }
    public static void main(String[] args)throws Exception {
        requests();readOnly();Path root=Files.createTempDirectory("Genesis regression123 ");
        try { recovery(root);recoverAfterLostReply(root);orderedDraftWrites(root);hub(root); }
        finally { try(var walk=Files.walk(root)){for(Path p:walk.sorted(Comparator.reverseOrder()).toList())Files.deleteIfExists(p);} }
        System.out.println("Regression123 passed: "+checks+"; actual retry/recovery/ACL/split-sync/export/readonly code; no Minecraft render acceptance.");
    }
}
