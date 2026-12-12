package com.fixmer.mared.technology.server.remote;

import com.fixmer.genesis.technology.server.remote.*;
import com.fixmer.genesis.technology.server.remote.RemoteConsent72.*;
import com.fixmer.genesis.technology.server.firstlaunch.FirstLaunchFiles;
import com.fixmer.mared.Mared;
import com.fixmer.mared.technology.permissions.MaopServer113;
import com.fixmer.mared.technology.server.firstlaunch.DedicatedServer74;
import net.minecraft.commands.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.*;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import com.mojang.brigadier.arguments.StringArgumentType;
import java.net.InetSocketAddress;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Consumer;

/** Real server-thread membership/identity. File verification is bounded and off-thread. No installer/STOP. */
@EventBusSubscriber(modid=Mared.MOD_ID)
public final class RemoteConsentServer72 {
    private static final Map<MinecraftServer,Actor> ACTORS=new IdentityHashMap<>();
    private static final class Bound {
        final ServerPlayer player;
        final Session session;
        final String device;
        long lastChoice=Long.MIN_VALUE;
        boolean kicked;
        Bound(ServerPlayer player,String device){
            this.player=player;
            this.device=device;
            session=new Session(player.getUUID(),UUID.randomUUID());
        }
    }
    private static final class Actor {
        final UUID instance=UUID.randomUUID();
        final ExecutorService io=Executors.newSingleThreadExecutor(job->{var thread=new Thread(job,"genesis-remote72-verify");thread.setDaemon(true);return thread;});
        final Map<UUID,Bound> players=new HashMap<>();
        boolean busy,localTest,deviceRound;
        long generation,ticks;
        RemoteOffer69 prepared;
        Path directory;
        RemoteConsent72 round;
    }
    private RemoteConsentServer72(){}private static long now(){return System.nanoTime()/1000000;}
    @SubscribeEvent public static void started(ServerStartedEvent e){ACTORS.put(e.getServer(),new Actor());}
    private static boolean permitted(CommandSourceStack s){return com.fixmer.mared.technology.permissions.MaopServer113.source(s,"STAGE")&&(s.getServer().usesAuthentication()||com.fixmer.mared.technology.permissions.MaopServer113.console(s));}
    private static void tell(CommandSourceStack s,String key,Object...args){s.sendSuccess(()->Component.translatable("mared.remote72."+key,args),false);}
    @SubscribeEvent public static void commands(RegisterCommandsEvent event){
        event.getDispatcher().register(Commands.literal("genesisupdate").requires(RemoteConsentServer72::permitted)
            .then(Commands.literal("prepare").then(Commands.argument("name",StringArgumentType.word()).executes(c->prepare(c.getSource(),StringArgumentType.getString(c,"name"),false))))
            .then(Commands.literal("offer").executes(c->prepare(c.getSource(),null,true)))
            .then(Commands.literal("cancel").executes(c->{Actor a=ACTORS.get(c.getSource().getServer());if(a==null)return 0;try{if(!RemoteControlServer73.canCancel(c.getSource().getServer())){tell(c.getSource(),"commit_locked");return 0;}RemoteControlServer73.cancel(c.getSource().getServer());}catch(Exception failure){tell(c.getSource(),"commit_locked");return 0;}a.generation++;a.prepared=null;a.directory=null;if(a.round!=null){a.round.cancel();broadcast(a,now());}tell(c.getSource(),"cancelled");return 1;}))
            .then(Commands.literal("status").executes(c->{Actor a=ACTORS.get(c.getSource().getServer());if(a==null)return 0;if(a.round==null||a.round.cancelled()&&(a.busy||a.prepared!=null))tell(c.getSource(),a.busy?"verifying":a.prepared==null?"no_offer":"prepared");else{var x=a.round.stats(now());tell(c.getSource(),"stats",x.cohort(),x.accepted(),x.pending(),x.declined(),x.expired(),x.late(),x.cancelled());}return 1;}))
            .then(Commands.literal("local-test").then(Commands.literal("on").executes(c->local(c.getSource(),true))).then(Commands.literal("off").executes(c->local(c.getSource(),false)))));
    }
    private static int local(CommandSourceStack source,boolean value){Actor a=ACTORS.get(source.getServer());if(a==null||source.getEntity()!=null||source.getServer().usesAuthentication()||a.round!=null&&!a.round.cancelled()){tell(source,"local_refused");return 0;}a.localTest=value;tell(source,value?"local_on":"local_off");return 1;}
    public static int prepareAndOffer118(CommandSourceStack source, String name) {
        return prepareAndOffer118(source, name, outcome -> { });
    }

    public static int prepareAndOffer118(CommandSourceStack source, String name, Consumer<OfferResult> result) {
        return prepare(source, name, false, true, result);
    }

    private static int prepare(CommandSourceStack source, String name, boolean activate) {
        return prepare(source, name, activate, false, outcome -> { });
    }

    private static int refuse(CommandSourceStack source, String message, Consumer<OfferResult> result, OfferResult code) {
        tell(source, message);
        result.accept(code);
        return 0;
    }

    private static int prepare(CommandSourceStack source, String name, boolean activate, boolean autoOffer,
                               Consumer<OfferResult> result) {
        MinecraftServer server = source.getServer();
        Actor a = ACTORS.get(server);
        if (System.getenv("GENESIS_FIRST58_ROOT") != null || System.getenv("GENESIS_WAITING57_ROOT") != null)
            return refuse(source, "managed", result, OfferResult.OFFER_REFUSED);
        if (a == null || !server.isDedicatedServer()) return refuse(source, "dedicated", result, OfferResult.OFFER_REFUSED);
        if (a.busy || a.round != null && !a.round.cancelled() || RemoteControlServer73.blocksNew(server))
            return refuse(source, "busy", result, OfferResult.OFFER_BUSY);

        Path path;
        try {
            if (activate) {
                if (a.prepared == null || a.directory == null)
                    return refuse(source, "no_offer", result, OfferResult.OFFER_INVALID);
                path = a.directory;
            } else {
                if (!name.matches("[A-Za-z0-9][A-Za-z0-9_-]{0,39}")) throw new IllegalArgumentException();
                path = FirstLaunchFiles.safe(server.getServerDirectory().resolve("config/mared/remote-updates").resolve(name));
            }
        } catch (Exception bad) {
            return refuse(source, "path", result, OfferResult.OFFER_INVALID);
        }

        long generation = ++a.generation;
        RemoteOffer69 expected = a.prepared;
        String neo = net.neoforged.fml.ModList.get().getModContainerById("neoforge").orElseThrow().getModInfo().getVersion().toString();
        if (!activate) {
            a.prepared = null;
            a.directory = null;
        }
        a.busy = true;
        tell(source, "verifying");
        a.io.execute(() -> {
            RemoteOffer69 verified = null;
            try {
                var candidate = RemoteConsent72.verifyPublished(path, "1.21.1", neo);
                if (activate || autoOffer) com.fixmer.mared.technology.server.firstlaunch.DedicatedServer74.requirePrepared(candidate);
                verified = candidate;
            }
            catch (Exception failure) { Mared.LOGGER.warn("MaRed: server update publication verification failed", failure); }
            RemoteOffer69 offer = verified;
            server.execute(() -> {
                if (ACTORS.get(server) != a) return;
                a.busy = false;
                if (a.generation != generation || !permitted(source)) {
                    result.accept(OfferResult.OFFER_REFUSED);
                    return;
                }
                if (offer == null || activate && !offer.equals(expected)) {
                    refuse(source, "invalid", result, OfferResult.OFFER_INVALID);
                    return;
                }
                if (!activate) {
                    a.prepared = offer;
                    a.directory = path;
                    tell(source, "preview", offer.release(), offer.game(), offer.endpoint(), offer.signer());
                }
                if (activate || autoOffer) result.accept(activate(source, a, offer, autoOffer));
            });
        });
        return 1;
    }
    private static boolean hasChannels(ServerPlayer player,boolean control,boolean device){
        return (!control||player.connection.hasChannel(RemoteControlPayloads73.Config.TYPE.id()))
                &&player.connection.hasChannel(RemoteConsentPayloads72.Offer.TYPE.id())
                &&player.connection.hasChannel(device?RemoteConsentPayloads72.DeviceAnswer.TYPE.id():RemoteConsentPayloads72.Answer.TYPE.id());
    }
    private static boolean loopback(ServerPlayer player){
        return player.connection.getRemoteAddress() instanceof InetSocketAddress remote
                &&remote.getAddress()!=null&&remote.getAddress().isLoopbackAddress();
    }
    private static String device(ServerPlayer player){
        return MaopServer113.rolloutKey(player)==null?"":MaopServer113.fingerprint153(player);
    }
    private static OfferResult activate(CommandSourceStack source,Actor a,RemoteOffer69 offer,boolean automatic){
        try { RemoteConsent72.requireWindow(offer, System.currentTimeMillis()); }
        catch (Exception expired) { tell(source, "invalid"); return OfferResult.OFFER_INVALID; }
        MinecraftServer s = source.getServer();
        List<ServerPlayer> players = List.copyOf(s.getPlayerList().getPlayers());
        if (players.isEmpty()) { tell(source, "empty"); return OfferResult.NO_PLAYERS; }
        boolean deviceRound=!s.usesAuthentication()&&!DeviceRollout.local(offer.game(),offer.endpoint());
        boolean control=RemoteControlServer73.enabled(s);
        if(deviceRound&&(!DedicatedServer74.managed()||!MaopServer113.remoteReady(s)||!control)){
            tell(source,"device_required");
            return OfferResult.DEVICE_REQUIRED;
        }
        boolean localAllowed=!deviceRound&&(a.localTest||automatic);
        if(!deviceRound&&players.stream().anyMatch(p->!hasChannels(p,control,false)||!s.usesAuthentication()&&(!localAllowed||!loopback(p)))){
            tell(source, "unsupported");
            return OfferResult.UNSUPPORTED_PLAYERS;
        }
        Map<UUID,Bound> next=new HashMap<>();
        Map<UUID,String> devices=new LinkedHashMap<>();
        for(ServerPlayer player:players){
            String fingerprint=deviceRound?device(player):"";
            if(deviceRound&&(fingerprint.isEmpty()||!hasChannels(player,true,true)))continue;
            var bound=new Bound(player,fingerprint);
            next.put(player.getUUID(),bound);
            devices.put(player.getUUID(),fingerprint);
        }
        if(next.isEmpty()){
            tell(source,"device_required");
            return OfferResult.DEVICE_REQUIRED;
        }
        if(next.size()>RemoteConsent72.LIMIT){
            tell(source,"unsupported");
            return OfferResult.UNSUPPORTED_PLAYERS;
        }
        if(players.size()!=next.size())tell(source,"device_skipped",players.size()-next.size());
        long time=now();
        List<Session> sessions=next.values().stream().map(bound->bound.session).toList();
        RemoteConsent72 round=new RemoteConsent72(a.instance,offer,sessions,time);
        try { RemoteControlServer73.create(s, round, sessions, devices); }
        catch (Exception refused) { tell(source, "control_refused"); return OfferResult.OFFER_REFUSED; }
        a.players.clear(); a.players.putAll(next); a.round = round;
        a.deviceRound=deviceRound;
        a.localTest=localAllowed;
        broadcast(a, time);
        tell(source, "offered", next.size());
        return OfferResult.OFFERED;
    }
    private static void deliver(ServerPlayer p,Frame frame){RemoteControlServer73.announce(p,frame);PacketDistributor.sendToPlayer(p,new RemoteConsentPayloads72.Offer(frame));}
    public static void closeControl(MinecraftServer s){Actor a=ACTORS.get(s);if(a!=null&&a.round!=null){a.round.cancel();broadcast(a,now());}}
    private static boolean current(MinecraftServer s,Actor a,Bound b){return !b.kicked&&ACTORS.get(s)==a&&a.players.get(b.player.getUUID())==b&&s.getPlayerList().getPlayer(b.player.getUUID())==b.player;}
    private static void broadcast(Actor a,long time){for(Bound b:List.copyOf(a.players.values()))if(!b.kicked)deliver(b.player,a.round.frame(b.session,time));}
    @SubscribeEvent public static void login(PlayerEvent.PlayerLoggedInEvent event){
        if(!(event.getEntity() instanceof ServerPlayer p))return;MinecraftServer s=p.getServer();Actor a=ACTORS.get(s);if(s.getPlayerList().getPlayer(p.getUUID())!=p||a==null||a.round==null||a.round.cancelled())return;
        // Offline proof arrives after login. Enrollment and the next tick bind the actual connection.
        if(a.deviceRound)return;
        if(!hasChannels(p,RemoteControlServer73.enabled(s),false)||!s.usesAuthentication()&&(!a.localTest||!loopback(p))){
            p.connection.disconnect(Component.translatableWithFallback("mared.remote72.client_required","This update requires Genesis72. Update the mod and reconnect."));return;
        }
        try{bind(a,p,"",now());}catch(IllegalStateException limit){p.connection.disconnect(Component.translatable("mared.remote72.capacity"));}
    }
    private static void bind(Actor actor,ServerPlayer player,String device,long time){
        var bound=new Bound(player,device);
        actor.round.bind(bound.session,time);
        actor.players.put(player.getUUID(),bound);
        deliver(player,actor.round.frame(bound.session,time));
    }
    @SubscribeEvent public static void logout(PlayerEvent.PlayerLoggedOutEvent event){if(!(event.getEntity() instanceof ServerPlayer p))return;Actor a=ACTORS.get(p.getServer());if(a==null)return;Bound b=a.players.get(p.getUUID());if(b!=null&&b.player==p){a.players.remove(p.getUUID());if(a.round!=null)a.round.detach(b.session);}}
    public static void choose(ServerPlayer player,Choice choice){choose(player,choice,"");}
    public static void choose(ServerPlayer player,Choice choice,String signature){
        var server=player.getServer();Actor actor=ACTORS.get(server);
        if(actor==null||actor.round==null||actor.round.cancelled())return;
        Bound bound=actor.players.get(player.getUUID());
        if(bound==null||!current(server,actor,bound))return;
        long time=now();
        if(bound.lastChoice!=Long.MIN_VALUE&&time-bound.lastChoice<200)return;
        bound.lastChoice=time;
        if(actor.deviceRound){
            if(signature.isEmpty()||!bound.device.equals(device(player)))return;
            try{
                if(!MaopServer113.verifyRolloutChoice(player,DeviceRollout.choice(choice,player.getUUID()),signature))return;
            }catch(Exception invalid){return;}
        }else if(!signature.isEmpty())return;
        if(actor.round.choose(bound.session,choice,time))deliver(player,actor.round.frame(bound.session,time));
    }

    private static void attachDevices(MinecraftServer server,Actor actor,long time){
        for(ServerPlayer player:server.getPlayerList().getPlayers()){
            if(actor.players.containsKey(player.getUUID())||!hasChannels(player,true,true))continue;
            String fingerprint=device(player);
            if(fingerprint.isEmpty())continue;
            try{
                if(RemoteControlServer73.bindDevice(server,player.getUUID(),fingerprint))bind(actor,player,fingerprint,time);
            }catch(SecurityException|IllegalStateException refused){
                // A new device or a late participant beyond the room capacity has no seat in this round.
            }
        }
    }
    @SubscribeEvent public static void tick(ServerTickEvent.Post event){
        MinecraftServer s=event.getServer();Actor a=ACTORS.get(s);if(a==null||a.round==null)return;long time=now();if(!a.round.cancelled())try{a.round.offer().validAt(System.currentTimeMillis());}catch(Exception expired){if(RemoteControlServer73.canCancel(s)){a.round.cancel();try{RemoteControlServer73.cancel(s);}catch(Exception ignored){}broadcast(a,time);}}
        a.round.tick(time);a.ticks++;boolean refresh=a.ticks%20==0;
        if(refresh){
            if(a.deviceRound&&!a.round.cancelled())attachDevices(s,a,time);
            RemoteControlServer73.sync(s,a.round);
        }
        for(Bound b:List.copyOf(a.players.values()))if(current(s,a,b)){
            if(refresh)deliver(b.player,a.round.frame(b.session,time));
            if(a.round.disconnect(b.session,time)){deliver(b.player,a.round.frame(b.session,time));b.kicked=true;b.player.connection.disconnect(Component.translatable("mared.remote72.left"));}
        }
    }
    @SubscribeEvent public static void stopping(ServerStoppingEvent e){dispose(e.getServer());}
    @SubscribeEvent public static void stopped(ServerStoppedEvent e){dispose(e.getServer());}
    private static void dispose(MinecraftServer s){Actor a=ACTORS.remove(s);if(a!=null){a.generation++;if(a.round!=null)a.round.cancel();a.players.clear();a.io.shutdownNow();}}
}
