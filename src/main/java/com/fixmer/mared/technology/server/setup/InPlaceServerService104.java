package com.fixmer.mared.technology.server.setup;

import com.fixmer.genesis.technology.server.remote.*;
import com.fixmer.mared.Mared;
import com.fixmer.mared.mixin.FirstLaunchConnectAccessor58;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import java.nio.file.*;
import java.io.*;
import java.util.*;
import java.util.concurrent.TimeUnit;

/** Folder-scoped results. Control and report actions never depend on finding or rebuilding a JAR. */
@EventBusSubscriber(modid=Mared.MOD_ID,value=Dist.CLIENT)
public final class InPlaceServerService104 {
    private static final ServerControl CONTROL = new ServerControl(true);
    private static volatile String folderPreference;
    private static String remembered = "";
    private static final long JOIN_TIMEOUT_NANOS=TimeUnit.SECONDS.toNanos(45);
    private record JoinAttempt(ConnectScreen screen,Screen previous,String address,
                               String folder,String run,String generation,long started) {}
    private static JoinAttempt joinAttempt;
    private InPlaceServerService104() {}
    public static ServerControl.Snapshot snapshot() { return CONTROL.snapshot(); }
    public static boolean busy() { return snapshot().busy(); }
    public static boolean working() { return snapshot().working(); }
    public static String result() { return snapshot().result(); }
    public static boolean matchesFolder128(String value) {
        return snapshot().folder().equals(ServerControl.scope(value));
    }

    public static List<String> lanAddresses128() {
        var target = snapshot().target();
        return target == null ? List.of() : target.lan();
    }

    public static String joinAddress128() {
        var target = snapshot().target();
        return target == null ? "" : target.address();
    }

    public static boolean canJoin128() {
        return canJoin(snapshot());
    }

    private static boolean canJoin(ServerControl.Snapshot state) {
        var mc = Minecraft.getInstance();
        return !state.busy() && state.target() != null && state.view().phase().equals("RUNNING")
                && mc.level == null && mc.getConnection() == null;
    }

    private static void remember128(ServerJoin128.Target target){
        var mc=net.minecraft.client.Minecraft.getInstance();var list=new net.minecraft.client.multiplayer.ServerList(mc);list.load();
        for(int n=0;n<list.size();n++)if(ServerJoin128.sameAddress(list.get(n).ip,target.address()))return;
        list.add(new net.minecraft.client.multiplayer.ServerData(target.label(),target.address(),net.minecraft.client.multiplayer.ServerData.Type.OTHER),false);list.save();
        Mared.LOGGER.info("[Genesis join128] Local server added to Multiplayer: {}",target.address());
    }
    public static synchronized void join128(Screen previous){
        var state = snapshot();
        if (!canJoin(state)) return;
        var mc=Minecraft.getInstance();
        if(mc.screen instanceof ConnectScreen)return;
        var target = state.target();
        try{remember128(target);}
        catch(Exception failure){Mared.LOGGER.warn("[Genesis join128] Could not save local Multiplayer entry",failure);}
        Mared.LOGGER.info("[Genesis join128] Connecting to the active server at {}",target.address());
        ConnectScreen.startConnecting(previous,mc,net.minecraft.client.multiplayer.resolver.ServerAddress.parseString(target.address()),
                new net.minecraft.client.multiplayer.ServerData(target.label(),target.address(),net.minecraft.client.multiplayer.ServerData.Type.OTHER),false,null);
        if(mc.screen instanceof ConnectScreen screen)
            joinAttempt=new JoinAttempt(screen,previous,target.address(),state.folder(),state.state().get("run"),
                    state.state().get("generation"),System.nanoTime());
    }

    @SubscribeEvent
    public static void tickJoin128(ClientTickEvent.Post event){
        var attempt=joinAttempt;
        if(attempt==null)return;
        var mc=Minecraft.getInstance();
        if(mc.screen!=attempt.screen()||mc.level!=null){joinAttempt=null;return;}
        var access=(FirstLaunchConnectAccessor58)(Object)attempt.screen();
        if(access.genesisFirst58Aborted()){joinAttempt=null;return;}
        if(System.nanoTime()-attempt.started()<JOIN_TIMEOUT_NANOS)return;
        joinAttempt=null;
        var connection=access.genesisFirst58Connection();
        var future=access.genesisFirst58Future();
        String reason=connection==null?"mared.server156.join_timeout_tcp":"mared.server156.join_timeout_login";
        var message=Component.translatable(reason,attempt.address());
        Mared.LOGGER.warn("[Genesis join128] Timed out at {}. Connection created: {}",attempt.address(),connection!=null);
        access.genesisFirst58SetAborted(true);
        if(future!=null)future.cancel(true);
        if(connection!=null)connection.disconnect(message);
        mc.setScreen(new ConfirmScreen(retry->{
            mc.setScreen(attempt.previous());
            var current=snapshot();
            if(retry&&attempt.folder().equals(current.folder())&&attempt.address().equals(joinAddress128())
                    &&ServerJoin128.sameLaunch(current.state(),attempt.run(),attempt.generation()))
                join128(attempt.previous());
        },Component.translatable("mared.server156.join_timeout_title"),message));
    }
    public static String report() {
        Path report = snapshot().report();
        return report == null ? "" : report.toString();
    }

    public static Map<String, String> state() { return snapshot().state(); }

    public static String folder() {
        String cached = folderPreference;
        if (cached != null) return cached;
        try {
            var prefs = DedicatedPanelService75.preferences();
            if (prefs.has("folder104")) {
                folderPreference = prefs.get("folder104").getAsString();
                return folderPreference;
            }
            if (prefs.has("source")) return prefs.get("source").getAsString();
            return ServerPanelService66.preferencesRead().get("server").getAsString();
        } catch (Exception unavailable) {
            return "";
        }
    }

    public static void folder(String value) {
        if (value.equals(folderPreference)) return;
        synchronized (DedicatedPanelService75.class) {
            var prefs = DedicatedPanelService75.preferences();
            prefs.addProperty("folder104", value);
            DedicatedPanelService75.save(prefs);
            folderPreference = value;
        }
    }

    public static void poll(String folder) {
        CONTROL.poll(folder);
        var current = snapshot();
        var target = current.target();
        if (target == null || current.busy() || !current.view().phase().equals("RUNNING")) return;
        String key = current.folder() + "|" + current.state().get("run") + "|" + current.state().get("generation");
        if (key.equals(remembered)) return;
        remembered = key;
        try {
            remember128(target);
        } catch (Exception failure) {
            Mared.LOGGER.warn("[Genesis] Could not save local Multiplayer entry", failure);
        }
    }

    static ServerArtifact105.Artifact modJar(Path game)throws Exception{
        var candidates=new LinkedHashSet<Path>();var bases=new LinkedHashSet<Path>();Path preferred=null;
        try{Path source=Path.of(Mared.class.getProtectionDomain().getCodeSource().getLocation().toURI());if(Files.isRegularFile(source)){candidates.add(source);preferred=source;}bases.add(source);}catch(Exception ignored){}
        bases.add(Path.of(System.getProperty("user.dir")));bases.add(game);
        for(Path origin:bases){Path base=origin;for(int n=0;base!=null&&n<7;n++,base=base.getParent())if(Files.isRegularFile(base.resolve("build.gradle"))&&Files.isDirectory(base.resolve("build/libs"))){try(var paths=Files.list(base.resolve("build/libs"))){for(Path p:paths.limit(64).toList())if(p.getFileName().toString().endsWith(".jar"))candidates.add(p);}break;}}
        Path mods=game.resolve("mods");if(Files.isDirectory(mods))try(var paths=Files.list(mods)){for(Path p:paths.limit(256).toList())if(p.getFileName().toString().endsWith(".jar"))candidates.add(p);}
        byte[] marker,bundle;
        try(var in=InPlaceServerService104.class.getResourceAsStream("/com/fixmer/mared/technology/server/firstlaunch/InPlaceWorld104.class")){if(in==null)throw new IOException("SERVER104_CLIENT_BUILD");marker=in.readNBytes(1024*1024);}
        try(var in=InPlaceServerService104.class.getResourceAsStream("/genesis/server59/controller.zip")){if(in==null)throw new IOException("SERVER104_CLIENT_BUILD");bundle=in.readNBytes(100*1024*1024);}
        return ServerArtifact105.select(candidates,preferred,marker,bundle);
    }
    public static void action(String folder, String name) {
        var action = ServerControl.Action.parse(name);
        String selected = ServerControl.scope(folder);
        if (busy()) return;
        if (!selected.isBlank()) folder(selected);

        var mc = Minecraft.getInstance();
        Path game = mc.gameDirectory.toPath();
        var ticket = action == ServerControl.Action.RESTART ? ServerReturnClient108.begin(UUID.randomUUID()) : null;
        boolean needsJava = action == ServerControl.Action.START || action == ServerControl.Action.REPAIR
                || action == ServerControl.Action.ACKNOWLEDGE;
        Path java = needsJava ? ServerApp104.javaExecutable() : null;
        var observed = snapshot();
        var launch = observed.folder().equals(selected) ? observed.state() : Map.<String,String>of();
        var options = new ServerControl.Options(java, game.resolve("logs/latest.log"),
                (server, operation) -> deploy(server, game, operation));
        boolean submitted = CONTROL.submit(selected, action, options, outcome -> {
            if (ticket == null) return;
            boolean matches = false;
            if (outcome.receipt() != null
                    && ServerJoin128.sameLaunch(launch, outcome.receipt().run(), outcome.receipt().generation())) {
                try {
                    matches = ServerReturnClient108.matchesRunning(ticket, Path.of(selected),
                            outcome.receipt().run(), outcome.receipt().generation());
                } catch (Exception unavailable) {
                    Mared.LOGGER.debug("[Genesis] The original restart target is no longer current", unavailable);
                }
            }
            boolean accepted = matches;
            mc.execute(() -> ServerReturnClient108.answer(ticket.id(), accepted));
        });
        if (!submitted && ticket != null) ServerReturnClient108.answer(ticket.id(), false);
    }

    private static Path deploy(Path server, Path game, ServerControl.Action action) throws Exception {
        var prefs = DedicatedPanelService75.preferences();
        if (action == ServerControl.Action.START && prefs.has("root") && prefs.has("source")
                && ServerControl.scope(prefs.get("source").getAsString()).equals(server.toString())) {
            String legacy = prefs.get("root").getAsString();
            if (!legacy.isBlank() && Files.exists(Path.of(legacy).resolve("started74"))) {
                throw new IOException("SERVER104_LEGACY_WORLD_REVIEW");
            }
        }
        try {
            var artifact = modJar(game);
            return ServerApp104.deploy(server,
                    InPlaceServerService104.class.getResourceAsStream("/genesis/server59/controller.zip"),
                    new ByteArrayInputStream(artifact.bytes()));
        } catch (IOException unavailable) {
            if (!"SERVER104_BUILD_JAR_REQUIRED".equals(unavailable.getMessage())) throw unavailable;
            Path previous = ServerApp104.reuseLastDeployment(server);
            Mared.LOGGER.info("[Genesis] Starting with the last verified server deployment");
            return previous;
        }
    }
}
