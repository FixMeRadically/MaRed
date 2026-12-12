package com.fixmer.mared.technology.server.remote;

import com.fixmer.genesis.technology.server.remote.ControlRoom73;
import com.fixmer.genesis.technology.server.remote.ControlWire73;
import com.fixmer.genesis.technology.server.remote.DeviceRollout;
import com.fixmer.genesis.technology.server.remote.RemoteCommit73;
import com.fixmer.genesis.technology.server.remote.RemoteConsent72;
import com.fixmer.genesis.technology.server.remote.RemoteConsent72.Frame;
import com.fixmer.genesis.technology.server.remote.RemoteConsent72.Session;
import com.fixmer.mared.Mared;
import com.fixmer.mared.technology.permissions.MaopServer113;
import com.fixmer.mared.technology.server.firstlaunch.DedicatedServer74;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.PublicKey;
import java.util.Collection;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/** Game-thread coordinator for the signed round. One publisher at a time owns the journal. */
@EventBusSubscriber(modid=Mared.MOD_ID)
public final class RemoteControlServer73 {
    private static final Map<MinecraftServer,Actor> ACTORS = new IdentityHashMap<>();
    private static final Set<String> TERMINAL = Set.of("CANCELLED","CLOSED");

    private record DeviceTarget(UUID ticket,PublicKey recipient,String stage){}
    private record DeviceConfig(DeviceTarget target,RemoteControlPayloads73.Config packet){}

    private static final class Actor {
        final ExecutorService io = Executors.newSingleThreadExecutor(job -> {
            var thread=new Thread(job,"genesis-control73-publisher");
            thread.setDaemon(true);
            return thread;
        });
        final Map<UUID,String> decisions=new HashMap<>();
        final Map<UUID,DeviceConfig> envelopes=new HashMap<>();
        final Map<UUID,DeviceTarget> sealing=new HashMap<>();
        ControlRoom73 room;
        boolean busy, unavailable, delegated;
        int failures;
        long nextPublish;
    }

    private RemoteControlServer73() {}

    private static Path root(MinecraftServer server) {
        String folder=System.getenv("GENESIS_DEDICATED74_ROOT");
        return folder==null ? server.getServerDirectory().resolve("config/mared") : Path.of(folder);
    }

    private static Path control(MinecraftServer server) { return root(server).resolve("control73"); }
    private static Path publisher(MinecraftServer server) { return root(server).resolve("publisher73"); }

    public static boolean enabled(MinecraftServer server) {
        return Files.isRegularFile(publisher(server).resolve("private.der"));
    }

    public static boolean blocksNew(MinecraftServer server) {
        var actor=ACTORS.get(server);
        return actor!=null && (actor.busy || actor.unavailable
                || (actor.room==null ? Files.exists(control(server).resolve("active73")) : !TERMINAL.contains(actor.room.phase())));
    }

    public static boolean canCancel(MinecraftServer server) {
        var actor=ACTORS.get(server);
        return actor==null || !actor.busy && (actor.room==null
                || actor.room.phase().equals("PREPARING") || TERMINAL.contains(actor.room.phase()));
    }

    public static void cancel(MinecraftServer server) throws Exception {
        var actor=ACTORS.get(server);
        if (actor==null || actor.room==null) return;
        if (!canCancel(server)) throw new IOException("CONTROL73_PHASE");
        if (!TERMINAL.contains(actor.room.phase())) actor.room.cancel();
    }

    public static void create(MinecraftServer server,RemoteConsent72 round,Collection<Session> cohort,
                              Map<UUID,String> devices) throws Exception {
        if (!enabled(server)) {
            if (DedicatedServer74.managed()) throw new IOException("CONTROL73_PUBLISHER");
            return;
        }
        var actor=ACTORS.get(server);
        if (actor==null || actor.unavailable || actor.busy || cohort.isEmpty())
            throw new IOException("CONTROL73_BUSY");
        if (actor.room!=null && actor.room.phase().equals("CANCELLED")) {
            actor.room.closeRound();
            actor.room=null;
        }
        if (Files.exists(control(server).resolve("active73"))) throw new IOException("CONTROL73_RECOVERY_REQUIRED");
        actor.room=ControlRoom73.create(control(server),publisher(server),round.offer(),
                round.frame(cohort.iterator().next(),System.nanoTime()/1_000_000).instance(),round.round(),devices);
        actor.decisions.clear();
        actor.envelopes.clear();
        actor.sealing.clear();
        actor.delegated=false;
        actor.failures=0;
        actor.nextPublish=0;
    }

    /** A new connection can reclaim a seat only with the device originally bound to it. */
    static boolean bindDevice(MinecraftServer server,UUID account,String fingerprint) {
        var actor=ACTORS.get(server);
        if(actor==null||actor.busy||actor.delegated||actor.unavailable||actor.room==null)return false;
        actor.room.member(account,false,fingerprint);
        return true;
    }

    public static void sync(MinecraftServer server,RemoteConsent72 round) {
        var actor=ACTORS.get(server);
        if (actor!=null && !actor.delegated && actor.room!=null && actor.room.round.equals(round.round()))
            actor.decisions.putAll(round.decisions());
    }

    public static void announce(ServerPlayer player,Frame frame) {
        var actor=ACTORS.get(player.getServer());
        if (actor==null || actor.unavailable || actor.delegated || actor.room==null
                || !actor.room.round.equals(frame.round()) || !actor.room.instance.equals(frame.instance())) return;
        actor.decisions.put(player.getUUID(),frame.decision());
        // The publisher may hold the room lock while forcing its journal.
        if (actor.busy) return;
        try {
            var member=actor.room.member(player.getUUID());
            if(member==null)member=actor.room.member(player.getUUID(),false);
            actor.room.decision(player.getUUID(),frame.decision());
            if(!member.device.isEmpty()){
                announceDevice(player,actor,frame,member);
                return;
            }
            var config=new HashMap<>(actor.room.config(member,frame.ticket()));
            config.put("stage",member.state);
            config.put("authMode",player.getServer().usesAuthentication()?"ONLINE":"LOCAL_OFFLINE");
            PacketDistributor.sendToPlayer(player,new RemoteControlPayloads73.Config(ControlWire73.encode(config)));
        } catch (Exception error) {
            Mared.LOGGER.debug("[Genesis control73] Could not send member configuration",error);
        }
    }

    private static void announceDevice(ServerPlayer player,Actor actor,Frame frame,ControlRoom73.Member member){
        var key=MaopServer113.rolloutKey(player);
        if(key==null||!member.device.equals(MaopServer113.fingerprint153(player)))return;
        var target=new DeviceTarget(frame.ticket(),key,member.state);
        var existing=actor.envelopes.get(member.account);
        if(existing!=null&&existing.target().equals(target)){
            PacketDistributor.sendToPlayer(player,existing.packet());
            return;
        }
        if(actor.sealing.containsKey(member.account))return;
        actor.sealing.put(member.account,target);
        ControlRoom73 room=actor.room;
        var server=player.getServer();
        actor.io.execute(()->{
            RemoteControlPayloads73.Config packet=null;
            try{packet=new RemoteControlPayloads73.Config(room.deviceConfig(member,target.ticket(),target.recipient()));}
            catch(Exception unavailable){Mared.LOGGER.debug("[Genesis control73] Could not seal device configuration",unavailable);}
            RemoteControlPayloads73.Config sealed=packet;
            server.execute(()->{
                if(ACTORS.get(server)!=actor||actor.room!=room||!actor.sealing.remove(member.account,target))return;
                if(sealed!=null)actor.envelopes.put(member.account,new DeviceConfig(target,sealed));
            });
        });
    }

    private static Map<UUID,String> decisions(Actor actor) {
        return Map.copyOf(actor.decisions);
    }

    private static void applyDecisions(ControlRoom73 room,Map<UUID,String> collected) {
        collected.forEach(room::decision);
    }

    private static boolean publishDue(Actor actor,long now) {
        return actor.nextPublish==0 || now-actor.nextPublish>=0;
    }

    private static void completedPublish(Actor actor,Exception failure) {
        long delay=1;
        if (failure==null) {
            actor.failures=0;
        } else if (failure instanceof IOException) {
            boolean report=actor.failures==0 || actor.failures==4;
            actor.failures=Math.min(5,actor.failures+1);
            delay=Math.min(15,1L<<actor.failures);
            if (report)
                Mared.LOGGER.warn("[Genesis control73] Publish could not complete; retrying in {} seconds",delay,failure);
        } else {
            actor.unavailable=true;
            Mared.LOGGER.warn("[Genesis control73] Publisher state could not be verified",failure);
        }
        actor.nextPublish=System.nanoTime()+TimeUnit.SECONDS.toNanos(delay);
    }

    private static void publish(MinecraftServer server,Actor actor,boolean handoff) {
        actor.busy=true;
        ControlRoom73 room=actor.room;
        var pending=decisions(actor);
        actor.io.execute(() -> {
            Exception failure=null;
            try {
                if (!handoff) {
                    applyDecisions(room,pending);
                    room.drain();
                }
                room.publish(System.currentTimeMillis());
            } catch (Exception error) {
                failure=error;
            }
            Exception error=failure;
            server.execute(() -> {
                if (ACTORS.get(server)!=actor) return;
                actor.busy=false;
                if (actor.room!=room) return;
                completedPublish(actor,error);
                if (handoff && error==null) {
                    actor.delegated=true;
                    actor.decisions.clear();
                }
            });
        });
    }

    /** Only the owner takes over publication, after the final signed handoff succeeds. */
    public static boolean delegate74(MinecraftServer server,UUID round) throws Exception {
        var actor=ACTORS.get(server);
        if (actor==null || actor.unavailable || actor.room==null || !actor.room.round.equals(round))
            throw new IOException("DEDICATED74_COMMIT_REQUIRED");
        if (actor.busy) return false;
        if (!actor.room.phase().equals("COMMITTED") || actor.room.admission())
            throw new IOException("DEDICATED74_COMMIT_REQUIRED");
        if (actor.delegated) return true;
        if (publishDue(actor,System.nanoTime())) publish(server,actor,true);
        return false;
    }

    private static boolean allowed(CommandSourceStack source) {
        return MaopServer113.source(source,"COMMIT")
                && (source.getServer().usesAuthentication() || MaopServer113.console(source));
    }

    private static boolean stillAllowed(CommandSourceStack source,Actor actor) throws Exception {
        var server=source.getServer();
        var valid=new CompletableFuture<Boolean>();
        server.execute(() -> valid.complete(ACTORS.get(server)==actor && allowed(source)));
        return valid.get(3,TimeUnit.SECONDS);
    }

    public static boolean commit(CommandSourceStack source,String expectedRound,Consumer<RemoteCommit73> result) {
        var server=source.getServer();
        var actor=ACTORS.get(server);
        if (!allowed(source)) {
            result.accept(RemoteCommit73.REFUSED);
            return false;
        }
        if (actor==null || actor.unavailable || actor.room==null || actor.delegated) {
            result.accept(RemoteCommit73.UNAVAILABLE);
            return false;
        }
        if (!expectedRound.equals("none") && !actor.room.round.toString().equals(expectedRound)) {
            result.accept(RemoteCommit73.STALE_ROUND);
            return false;
        }
        if (actor.busy) {
            result.accept(RemoteCommit73.BUSY);
            return false;
        }
        actor.busy=true;
        var room=actor.room;
        var pending=decisions(actor);
        actor.io.execute(() -> {
            RemoteCommit73 completed=commit(source,actor,room,pending);
            server.execute(() -> {
                if (ACTORS.get(server)!=actor) return;
                actor.busy=false;
                if (completed==RemoteCommit73.COMMITTED) actor.nextPublish=0;
                result.accept(completed);
            });
        });
        return true;
    }

    private static RemoteCommit73 commit(CommandSourceStack source,Actor actor,ControlRoom73 room,Map<UUID,String> pending) {
        try {
            if (!stillAllowed(source,actor)) return RemoteCommit73.REFUSED;
            if (room.phase().equals("COMMITTED")) return RemoteCommit73.COMMITTED;
            if (!room.phase().equals("PREPARING")) return RemoteCommit73.STALE_ROUND;
            applyDecisions(room,pending);
            room.drain();
            room.requireReadyToCommit(System.currentTimeMillis());
            try { DedicatedServer74.requirePrepared(room.offer); }
            catch (Exception changed) {
                Mared.LOGGER.warn("[Genesis control73] Prepared release could not be checked",changed);
                return RemoteCommit73.ARTIFACT_CHANGED;
            }
            if (!stillAllowed(source,actor)) return RemoteCommit73.REFUSED;
            room.drain();
            room.commit();
            return RemoteCommit73.COMMITTED;
        } catch (IOException error) {
            String code=error.getMessage();
            if (code!=null && Set.of("CONTROL73_NOT_PREPARED","CONTROL73_EMPTY").contains(code)) return RemoteCommit73.WAITING_PLAYERS;
            if ("CONTROL73_EXPIRING".equals(code)||"REMOTE_OFFER_EXPIRED".equals(code)) return RemoteCommit73.EXPIRED;
            Mared.LOGGER.warn("[Genesis control73] Commit could not be written",error);
            return RemoteCommit73.IO_RETRY;
        } catch (Exception error) {
            Mared.LOGGER.warn("[Genesis control73] Commit could not complete",error);
            return RemoteCommit73.REFUSED;
        }
    }

    private static void tell(CommandSourceStack source,String key,Object...args) {
        source.sendSuccess(() -> Component.translatable("mared.remote73."+key,args),false);
    }

    private static int status(CommandSourceStack source) {
        var actor=ACTORS.get(source.getServer());
        if (actor==null || actor.room==null) { tell(source,"no_round"); return 0; }
        if (actor.busy) { tell(source,"busy"); return 0; }
        var room=actor.room;
        tell(source,"stats",room.phase(),room.denominator(),room.installed(),room.needed(),room.admission());
        for (var member:room.members())
            tell(source,"member",member.account,member.decision,member.state,member.counted);
        return 1;
    }

    private static int action(CommandSourceStack source,String operation) {
        var server=source.getServer();
        var actor=ACTORS.get(server);
        if (operation.equals("admit") && DedicatedServer74.managed()) { tell(source,"refused",operation); return 0; }
        if (actor==null || actor.busy || actor.delegated) { tell(source,"busy"); return 0; }
        boolean resume=operation.equals("resume");
        if (resume ? actor.room!=null : actor.room==null || actor.unavailable) {
            tell(source,"refused",operation);
            return 0;
        }
        actor.busy=true;
        tell(source,"queued",operation);
        var before=actor.room;
        var pending=decisions(actor);
        actor.io.execute(() -> {
            ControlRoom73 room=before;
            boolean success=false;
            try {
                if (!stillAllowed(source,actor)) throw new IOException("MAOP113_REVOKED");
                if (resume) room=ControlRoom73.restore(control(server),publisher(server));
                else {
                    applyDecisions(before,pending);
                    before.drain();
                    if (operation.equals("admit")) before.admit();
                    else before.closeRound();
                }
                success=true;
            } catch (Exception error) {
                Mared.LOGGER.warn("[Genesis control73] Command {} failed",operation,error);
            }
            var ready=room;
            boolean completed=success;
            server.execute(() -> {
                if (ACTORS.get(server)!=actor) return;
                actor.busy=false;
                if (completed) {
                    actor.room=ready;
                    actor.unavailable=false;
                    actor.nextPublish=0;
                    if (operation.equals("close")) RemoteConsentServer72.closeControl(server);
                }
                tell(source,completed?"done":"refused",operation);
            });
        });
        return 1;
    }

    @SubscribeEvent public static void commands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("genesiscontrol").requires(RemoteControlServer73::allowed)
            .then(Commands.literal("status").executes(context -> status(context.getSource())))
            .then(Commands.literal("commit").executes(context -> {
                var source=context.getSource();
                boolean queued=commit(source,"none",outcome ->
                        tell(source,outcome==RemoteCommit73.COMMITTED?"done":"refused","commit"));
                if (queued) tell(source,"queued","commit");
                return queued?1:0;
            }))
            .then(Commands.literal("admit-current-server").executes(context -> action(context.getSource(),"admit")))
            .then(Commands.literal("resume").executes(context -> action(context.getSource(),"resume")))
            .then(Commands.literal("close-round").then(Commands.literal("confirm")
                    .executes(context -> action(context.getSource(),"close")))));
    }

    @SubscribeEvent public static void started(ServerStartedEvent event) {
        if ("75".equals(System.getenv("GENESIS_DEDICATED75_VERSION"))
                || !"1".equals(System.getenv("GENESIS_DEDICATED74_GENERATION")))
            ACTORS.put(event.getServer(),new Actor());
    }

    @SubscribeEvent public static void tick(ServerTickEvent.Post event) {
        var server=event.getServer();
        var actor=ACTORS.get(server);
        if (actor!=null && actor.room!=null && !actor.busy && !actor.unavailable && !actor.delegated
                && !actor.room.phase().equals("CLOSED") && publishDue(actor,System.nanoTime()))
            publish(server,actor,false);
    }

    @SubscribeEvent public static void stopping(ServerStoppingEvent event) { dispose(event.getServer()); }
    @SubscribeEvent public static void stopped(ServerStoppedEvent event) { dispose(event.getServer()); }

    private static void dispose(MinecraftServer server) {
        var actor=ACTORS.remove(server);
        if (actor!=null) actor.io.shutdownNow();
    }
}
