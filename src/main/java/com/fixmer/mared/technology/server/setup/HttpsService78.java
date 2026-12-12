package com.fixmer.mared.technology.server.setup;

import com.fixmer.genesis.technology.server.remote.ServerHttps;
import com.fixmer.genesis.technology.server.remote.ServerOwnerTool;

import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Checks the owner and certificate without blocking the render thread. */
final class HttpsService78 {
    enum Action { STATUS, CHECK, SAVE, PROBE, DISABLE }

    record Input(String publicFolder,String cert,String key,String bind) {
        static Input blank() { return new Input("","","","127.0.0.1"); }
        boolean ready() { return !publicFolder.isBlank() && !cert.isBlank() && !key.isBlank(); }
    }

    record State(ServerHttps.View view,String result,boolean busy) {}

    private final Path owner;
    private volatile State state = new State(null,"IDLE",false);
    private volatile UUID trusted;
    private volatile long trustAt;

    HttpsService78(Path owner) { this.owner=owner; }

    State snapshot() { return state; }

    boolean verified(ServerHttps.Settings configuration) {
        return configuration!=null && configuration.revision().equals(trusted)
                && System.nanoTime()-trustAt<Duration.ofMinutes(5).toNanos();
    }

    void run(Action action,Input input) {
        State previous=state;
        if (owner==null || previous.busy()) return;
        state=new State(previous.view(),action==Action.STATUS?previous.result():"WORKING",true);
        Thread.ofPlatform().daemon().name("genesis-https-owner").start(() -> {
            try {
                String result=switch (action) {
                    case STATUS -> previous.result();
                    case PROBE -> {
                        var configuration=ServerHttps.read(owner,System.currentTimeMillis()).settings();
                        ServerHttps.verify(owner,configuration);
                        trustAt=System.nanoTime();
                        trusted=configuration.revision();
                        yield "PROBE_OK";
                    }
                    case CHECK, SAVE, DISABLE -> {
                        execute(action,input);
                        yield action==Action.CHECK?"CHECKED":"SAVED";
                    }
                };
                state=new State(ServerHttps.read(owner,System.currentTimeMillis()),result,false);
            } catch (Exception failure) {
                if (failure instanceof InterruptedException) Thread.currentThread().interrupt();
                String code=failure.getMessage();
                if (failure instanceof javax.net.ssl.SSLException) code="HTTPS78_TLS_TRUST";
                if (code==null || !code.matches("(?:HTTPS78|HTTPS159|SERVER105|SERVER104|FOLDER118)_[A-Z0-9_]{1,100}"))
                    code="HTTPS78_FAILED";
                state=new State(action==Action.STATUS?null:previous.view(),code,false);
            }
        });
    }

    private void execute(Action action,Input input) throws Exception {
        var args=new ArrayList<>(List.of("tls-"+action.name().toLowerCase(java.util.Locale.ROOT),owner.toString()));
        if (action!=Action.DISABLE) {
            if (!input.ready()) throw new IllegalArgumentException("HTTPS78_CERTIFICATE_FILES");
            args.addAll(List.of(input.publicFolder(),input.cert(),input.key(),
                    "--java",DedicatedPanelService75.java().toString()));
            if (!input.bind().isBlank()) args.add("--bind="+input.bind());
        }
        ServerOwnerTool.run(DedicatedPanelService75.bundle(),args,Duration.ofMinutes(4),"HTTPS78","HTTPS78_FAILED");
    }
}
