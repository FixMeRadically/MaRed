package com.fixmer.genesis.technology.server.remote;

import com.fixmer.genesis.technology.permissions.MaopPolicy113;
import com.fixmer.genesis.technology.permissions.ServerPermissionCommands;
import com.fixmer.genesis.technology.server.firstlaunch.LocalApply67;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public final class ServerPanelChecks {
    private static int count;
    private static final byte[] KEY=new byte[32];
    private static final String HASH="a".repeat(64);

    private interface Check { void run() throws Exception; }
    private static void check(boolean result,String message) {
        if (!result) throw new AssertionError(message);
        count++;
    }
    private static void refused(Check call) throws Exception {
        try { call.run(); } catch (IOException | IllegalArgumentException expected) { count++; return; }
        throw new AssertionError("Invalid field accepted");
    }
    private static void write(Path root,String filename,Map<String,String> fields) throws IOException {
        Files.write(root.resolve(filename),LocalApply67.sign(KEY,fields));
    }

    private static void panels(Path server) throws Exception {
        Path root=Files.createDirectories(ServerApp104.root(server));
        Files.write(root.resolve("owner74.key"),KEY);
        String run=UUID.randomUUID().toString();
        String release=UUID.randomUUID().toString();
        check(ServerHistory.read(server).isEmpty(),"Empty server history");
        String row="1730000000000|1|SERVER|RUNNING|1|none|none|";
        String rows=row+"\n1730000001000|2|RELEASE|PREPARED|1|autumn|"+release+"|";
        write(root,"events104",Map.of("schema","104","profile",server.toString(),"rows",rows));
        var entries=ServerHistory.read(server);
        check(entries.size()==2 && entries.getFirst().release().equals(release),"Newest release first");
        refused(() -> ServerHistory.decode(row+"\n"+row));
        write(root,"events104",Map.of("schema","104","profile",root.toString(),"rows",rows));
        refused(() -> ServerHistory.read(server));
        var owner=new ServerNavigation116.LocalOwner(root,UUID.fromString(run),ServerNavigation116.Owner.FOLDER104);
        write(root,"publication75",Map.of("schema","75","run",run,"label","autumn","release",release));
        check(ServerNavigation116.activePublication(owner).orElseThrow().label().equals("autumn"),"Bound publication");
        refused(() -> ServerNavigation116.activePublication(
                new ServerNavigation116.LocalOwner(root,UUID.randomUUID(),owner.owner())));
        byte[] binding=LocalApply67.sign(KEY,Map.of("schema","118","run",run,"label","autumn",
                "priorLabel","summer","priorRelease",UUID.randomUUID().toString()));
        Files.write(root.resolve("rollout118.binding"),binding);
        write(root,"rollout118",Map.of("schema","118","run",run,"label","autumn","phase","PREPARED","recovery","1",
                "binding",com.fixmer.genesis.technology.server.firstlaunch.FirstLaunchFiles.sha(binding)));
        check(ServerNavigation116.activePublication(owner).orElseThrow().label().equals("summer"),
                "A prepared target does not replace the running release in the panel");
        Files.writeString(root.resolve("rollout118.binding"),"invalid");
        refused(() -> ServerNavigation116.activePublication(owner));
        check(ServerHttps.read(root,0).state().equals("NOT_CONFIGURED"),"Not configured");
        write(root,"owner77",Map.of("schema","77","run",run));
        String endpoint="https://example.test/";
        String revision=UUID.randomUUID().toString();
        Map<String,String> tls=Map.ofEntries(Map.entry("schema","78"),Map.entry("run",run),Map.entry("revision",revision),
                Map.entry("enabled","true"),Map.entry("public",root.resolve("public").toString()),
                Map.entry("cert",root.resolve("cert.pem").toString()),Map.entry("key",root.resolve("key.pem").toString()),
                Map.entry("bind","0.0.0.0"),Map.entry("port","443"),Map.entry("endpoint",endpoint),
                Map.entry("certSha",HASH),Map.entry("keySha",HASH),Map.entry("publicSeal",HASH),
                Map.entry("fingerprint",HASH),Map.entry("expires","1900000000000"));
        write(root,"https78.cfg",tls);
        check(ServerHttps.read(root,1730000000000L).state().equals("SAVED_FOR_OWNER"),"Saved settings");
        var status=new HashMap<>(Map.of("schema","78","run",run,"at","1730000000000","state","RUNNING_TLS","code","",
                "revision",revision,"endpoint",endpoint,"fingerprint",HASH));
        write(root,"https78.status",status);
        check(ServerHttps.read(root,1730000005000L).state().equals("RUNNING_TLS"),"Fresh status");
        check(ServerHttps.read(root,1730000020000L).state().equals("OWNER_UNAVAILABLE"),"Stale status");
        status.put("revision",UUID.randomUUID().toString());
        write(root,"https78.status",status);
        check(ServerHttps.read(root,1730000005000L).state().equals("CHANGE_PENDING"),"Pending revision");
        status.put("revision",revision);
        status.put("endpoint","https://different.test/");
        write(root,"https78.status",status);
        refused(() -> ServerHttps.read(root,1730000005000L));
    }

    private static void commands() throws Exception {
        check(ServerPermissionCommands.grant("builder",MaopPolicy113.Role.PUBLISHER).equals("maop builder publisher"),"Role command");
        check(ServerPermissionCommands.revoke("user").equals("madeop user"),"Revoke command");
        check(ServerPermissionCommands.trust("builder",HASH).equals("maop trust builder "+HASH),"Trust command");
        refused(() -> ServerPermissionCommands.grant("list",MaopPolicy113.Role.ADMIN));
        refused(() -> ServerPermissionCommands.grant("builder\nstop",MaopPolicy113.Role.ADMIN));
        refused(() -> ServerPermissionCommands.trust("builder","invalid"));
    }

    public static void main(String[] args) throws Exception {
        Path server=Files.createTempDirectory("mared-panel").toRealPath();
        try { panels(server); commands(); }
        finally {
            try (var paths=Files.walk(server)) {
                for (Path path:paths.sorted(Comparator.reverseOrder()).toList()) Files.delete(path);
            }
        }
        System.out.println("Server panel checks passed: "+count);
    }
}
