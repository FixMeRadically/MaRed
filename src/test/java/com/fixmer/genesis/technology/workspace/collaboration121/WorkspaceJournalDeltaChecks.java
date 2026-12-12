package com.fixmer.genesis.technology.workspace.collaboration121;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class WorkspaceJournalDeltaChecks {
    private static final int DELTA=0x47574431;

    private static void check(boolean trueValue,String message) {
        if (!trueValue) throw new AssertionError(message);
    }

    private static void mixed(Path path,UUID project,UUID owner) throws Exception {
        long firstEdit;
        long reserved;
        try (var engine=new WorkspaceEngine121(path,project,owner)) {
            engine.createTexts126(owner,engine.revision(),Map.of("script.java","initial","other.java","keep"));
            firstEdit=engine.revision()+1;
            for (int i=0;i<67;i++) {
                var document=new CollaborativeDocument121(engine.document(owner,"script.java"));
                int end=document.visibleIds().size();
                check(engine.edit(owner,"script.java",document.replace(owner,end,end,"x")),"edit durable");
            }
            reserved=engine.reserve(owner,"script.java",25).last();
            check(engine.historyDiff129(owner,"script.java",firstEdit).after().bytes().length==8,"first delta history");
        }
        int deltas=0,checkpoints=0;
        try (var journal=new WorkspaceJournal121(path)) {
            for (byte[] frame:journal.records()) {
                if (java.nio.ByteBuffer.wrap(frame).getInt()==DELTA) deltas++;
                else checkpoints++;
            }
        }
        check(deltas>60 && checkpoints==3,"bounded checkpoints and delta rows");
        try (var reopened=new WorkspaceEngine121(path,project,owner)) {
            check(reopened.reserve(owner,"script.java",1).first()==reserved+1,"lease stayed durable");
            check(new CollaborativeDocument121(reopened.document(owner,"script.java")).text().endsWith("x".repeat(67)),
                    "deltas replayed on restart");
            reopened.restore(owner,reopened.revision(),"script.java",firstEdit);
            check(new CollaborativeDocument121(reopened.document(owner,"script.java")).text().equals("initialx"),
                    "restore from a delta");
            check(new String(reopened.file149(owner,"other.java").bytes()).equals("keep"),"unrelated file");
        }

        try (var journal=new WorkspaceJournal121(path)) {
            var delta=journal.records().stream().filter(frame->java.nio.ByteBuffer.wrap(frame).getInt()==DELTA).findFirst().orElseThrow();
            journal.append(delta); // Valid frame digest, invalid revision binding.
        }
        try (var ignored=new WorkspaceEngine121(path,project,owner)) {
            throw new AssertionError("replayed delta accepted");
        } catch (IOException expected) { check(expected.getMessage().equals("REVISION_CHAIN"),"stale delta rejected"); }
    }

    public static void main(String[] args) throws Exception {
        Path root=Files.createTempDirectory("workspace-delta");
        try { mixed(root.resolve("journal"),UUID.randomUUID(),UUID.randomUUID()); }
        finally {
            try (var paths=Files.walk(root)) {
                for (Path path:paths.sorted(Comparator.reverseOrder()).toList()) Files.delete(path);
            }
        }
        System.out.println("Workspace journal delta, lease, historical restore and replay checks passed");
    }
}
