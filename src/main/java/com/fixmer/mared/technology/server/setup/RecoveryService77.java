package com.fixmer.mared.technology.server.setup;

import com.fixmer.genesis.technology.server.firstlaunch.FirstLaunchFiles;
import com.fixmer.genesis.technology.server.remote.LegacyServerRecovery;
import com.fixmer.genesis.technology.server.remote.LegacyServerRecovery.Catalog;
import com.fixmer.genesis.technology.server.remote.LegacyServerRecovery.Checkpoint;
import com.fixmer.genesis.technology.server.remote.LegacyServerRecovery.Copy;

import java.nio.file.Files;
import java.nio.file.Path;

/** Runs local recovery on a worker and publishes an immutable snapshot to the recovery screen. */
final class RecoveryService77 {
    enum Phase { IDLE, SCANNING, REVIEW, COPYING, VERIFYING, MIGRATING, COMPLETE, MIGRATED, FAILED }

    record Snapshot(Path source, Phase phase, Catalog catalog, Copy copy, Path partial, String error) {
        boolean busy() { return phase==Phase.SCANNING || phase==Phase.COPYING || phase==Phase.VERIFYING || phase==Phase.MIGRATING; }
    }

    @FunctionalInterface
    private interface Work { Snapshot run(LegacyServerRecovery recovery) throws Exception; }

    private volatile Snapshot state=new Snapshot(null,Phase.IDLE,null,null,null,"");

    Snapshot snapshot() { return state; }

    synchronized void scan(Path root) {
        start(root,Phase.SCANNING,null,tool -> new Snapshot(root,Phase.REVIEW,tool.scan(root),null,null,""));
    }

    synchronized void copy(Catalog catalog,Checkpoint selected,Path destination,boolean older) {
        if (state.catalog()!=catalog) return;
        Path selection=state.source();
        start(selection,Phase.COPYING,destination,tool -> {
            Copy copy=tool.recover(catalog,selected,destination,older);
            return complete(selection,tool.scan(catalog.source()),copy);
        });
    }

    synchronized void finish(Catalog catalog) {
        if (state.catalog()!=catalog) return;
        Path selection=state.source();
        start(selection,Phase.VERIFYING,catalog.successor().folder(),tool -> {
            Copy copy=tool.finishRegistration(catalog);
            return complete(selection,tool.scan(catalog.source()),copy);
        });
    }

    synchronized void open(Catalog catalog) {
        if (state.catalog()!=catalog) return;
        Path selection=state.source();
        start(selection,Phase.VERIFYING,null,tool -> complete(selection,catalog,tool.openSuccessor(catalog)));
    }

    synchronized void migrate(Catalog catalog) {
        if (state.catalog()!=catalog) return;
        Path selection=state.source();
        start(selection,Phase.MIGRATING,null,tool ->
                new Snapshot(selection,Phase.MIGRATED,catalog,tool.migrate(catalog),null,""));
    }

    private void start(Path root,Phase phase,Path possiblePartial,Work work) {
        if (state.busy()) return;
        state=new Snapshot(root,phase,null,null,null,"");
        Thread.ofPlatform().daemon().name("genesis-recovery77").start(() -> {
            try {
                var recovery=new LegacyServerRecovery(DedicatedPanelService75.bundle(),DedicatedPanelService75.java());
                state=work.run(recovery);
            } catch (Exception failure) {
                if (failure instanceof InterruptedException) Thread.currentThread().interrupt();
                String code=failure.getMessage();
                if (code==null || !code.matches("[A-Z][A-Z0-9_]{1,100}")) code="DEDICATED77_REFUSED";
                state=new Snapshot(root,Phase.FAILED,null,null,partial(possiblePartial),code);
            }
        });
    }

    private static Snapshot complete(Path selection,Catalog catalog,Copy copy) {
        return new Snapshot(selection,Phase.COMPLETE,catalog,copy,null,"");
    }

    private static Path partial(Path target) {
        if (target==null) return null;
        try {
            return Files.isRegularFile(FirstLaunchFiles.safe(target.resolve("import77.pending"))) ? target : null;
        } catch (Exception inaccessible) { return null; }
    }
}
