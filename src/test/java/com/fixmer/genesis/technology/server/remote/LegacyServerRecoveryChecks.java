package com.fixmer.genesis.technology.server.remote;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public final class LegacyServerRecoveryChecks {
    private static final String SEAL="a".repeat(64);
    private static int checks;

    private interface Work { void apply() throws Exception; }

    private static void check(boolean result,String label) {
        if (!result) throw new AssertionError(label);
        checks++;
    }

    private static void rejects(String code, Work work) throws Exception {
        try { work.apply(); }
        catch (IOException refused) {
            check(code.equals(refused.getMessage()),"Expected "+code+", got "+refused.getMessage());
            return;
        }
        throw new AssertionError("Expected "+code);
    }

    private static Map<String,String> catalog(Path root,UUID run) {
        return Map.of("schema","77","root",root.toString(),"run",run.toString(),"world","Старый мир","latest","2",
                "rows","2\tfalse\tNONE\tDEDICATED77_NO_CLEAN_CHECKPOINT\t\t\tnone\n1\ttrue\tSEALED77\tCLEAN_CHECKPOINT\t"
                        +SEAL+"\t1784512000000\tnone",
                "successorState","NONE","successor","","successorCode","","successorTicket","");
    }

    private static Map<String,String> successor(Map<String,String> catalog,Path target,String phase) {
        var result=new HashMap<>(catalog);
        result.put("rows","2\tfalse\tNONE\tDEDICATED77_ALREADY_RECOVERED\t\t\tnone");
        result.put("successorState",phase);
        result.put("successor",target.toString());
        result.put("successorTicket",phase.equals("CHECK_REQUIRED")?"":SEAL);
        result.put("successorCode",phase.equals("CHECK_REQUIRED")?"RECOVERY78_BINDING":"");
        return result;
    }

    private static void models(Path root) throws Exception {
        UUID run=UUID.randomUUID();
        var record=catalog(root,run);
        var catalog=LegacyServerRecovery.catalog(root,record);
        check(catalog.run().equals(run)&&catalog.world().equals("Старый мир"),"Unicode snapshot and identity");
        check(catalog.action(catalog.checkpoints().getFirst())==LegacyServerRecovery.Action.NONE,"Latest incomplete stays selected");
        check(catalog.action(catalog.checkpoints().getLast())==LegacyServerRecovery.Action.COPY,"Older saved world is selectable");
        Path next=root.resolveSibling("Next folder");
        check(LegacyServerRecovery.catalog(root,successor(record,next,"PENDING")).action(null)
                ==LegacyServerRecovery.Action.FINISH,"Pending registration can be finished");
        check(LegacyServerRecovery.catalog(root,successor(record,next,"READY")).action(null)
                ==LegacyServerRecovery.Action.OPEN,"Registered copy can be opened");
        check(LegacyServerRecovery.catalog(root,successor(record,next,"CHECK_REQUIRED")).action(null)
                ==LegacyServerRecovery.Action.NONE,"A conflicting copy offers no action");
        var unrelated=new HashMap<>(record);
        unrelated.put("root",next.toString());
        rejects("DEDICATED77_RESULT_BINDING",() -> LegacyServerRecovery.catalog(root,unrelated));
        var malformed=new HashMap<>(record);
        malformed.put("rows",record.get("rows").replace("1\ttrue","2\ttrue"));
        rejects("DEDICATED77_RESULT_FORMAT",() -> LegacyServerRecovery.catalog(root,malformed));
    }

    private static void transport(Path temporary,Path root) throws Exception {
        Path bundle=Files.createDirectory(temporary.resolve("Recovery toolkit"));
        Path target=LegacyServerRecovery.proposedCopy(root);
        check(target.getParent().equals(root.getParent())&&!Files.exists(target),"Fresh sibling destination");
        Files.createDirectory(bundle.resolve("tools"));
        Files.writeString(bundle.resolve("tools/dedicated_server75.py"),"""
                from pathlib import Path
                import sys
                home = Path(sys.argv[1])
                command = sys.argv[2]
                assert Path(sys.argv[3]) == Path((home / 'root').read_text(encoding='utf-8'))
                assert '--record' in sys.argv
                if command == 'recover':
                    assert sys.argv[4:6] == ['1', 'a' * 64]
                    assert '--allow-older' in sys.argv
                    assert Path(sys.argv[sys.argv.index('--target') + 1]) == Path((home / 'target').read_text(encoding='utf-8'))
                elif command == 'repair':
                    assert sys.argv[sys.argv.index('--expected') + 1] == 'a' * 64
                    assert Path(sys.argv[sys.argv.index('--java') + 1]) == Path((home / 'java').read_text(encoding='utf-8'))
                elif command == 'open-recovery':
                    assert sys.argv[4] == 'a' * 64
                sys.stdout.buffer.write((home / (command + '.result')).read_bytes())
                """);
        Files.writeString(bundle.resolve("root"),root.toString());
        Files.writeString(bundle.resolve("target"),target.toString());
        Path java=ServerApp104.javaExecutable();
        Files.writeString(bundle.resolve("java"),java.toString());
        var fields=catalog(root,UUID.randomUUID());
        var recovery=new LegacyServerRecovery(bundle,java);
        Files.write(bundle.resolve("catalog.result"),ControlWire73.encode(fields));
        Files.write(bundle.resolve("recover.result"),ControlWire73.encode(Map.of(
                "schema","77","root",target.toString(),"generation","1","release","none")));
        var review=recovery.scan(root);
        var row=review.checkpoints().getLast();
        rejects("DEDICATED77_OLDER_WORLD_REQUIRES_CHOICE",() -> recovery.recover(review,row,target,false));
        check(recovery.recover(review,row,target,true).folder().equals(target),"Older copy is explicitly authorized");
        byte[] existing=ControlWire73.encode(Map.of("schema","78","root",target.toString(),"generation","1","release","none"));
        Files.write(bundle.resolve("repair.result"),existing);
        var pending=LegacyServerRecovery.catalog(root,successor(fields,target,"PENDING"));
        check(recovery.finishRegistration(pending).folder().equals(target),"Repair carries the selected claim token");
        Files.write(bundle.resolve("open-recovery.result"),existing);
        var ready=LegacyServerRecovery.catalog(root,successor(fields,target,"READY"));
        check(recovery.openSuccessor(ready).folder().equals(target),"Opening a ready copy keeps the bound destination");
    }

    public static void main(String[] args) throws Exception {
        Path temp=Files.createTempDirectory("MaRed legacy checks ").toRealPath();
        try {
            Path root=Files.createDirectory(temp.resolve("Старая сессия"));
            models(root);
            if (ServerOwnerTool.supported()) transport(temp,root);
        } finally {
            try (var paths=Files.walk(temp)) {
                for (var path:paths.sorted(Comparator.reverseOrder()).toList()) Files.delete(path);
            }
        }
        System.out.println("Legacy server recovery checks passed: "+checks);
    }
}
