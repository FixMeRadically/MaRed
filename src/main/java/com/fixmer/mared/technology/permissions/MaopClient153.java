package com.fixmer.mared.technology.permissions;

import com.fixmer.genesis.technology.permissions.DeviceKey153;
import com.fixmer.genesis.technology.permissions.DeviceSessions153;
import com.fixmer.genesis.technology.permissions.ServerPermissionCommands;
import com.fixmer.genesis.technology.server.firstlaunch.FirstLaunchFiles;
import com.fixmer.genesis.technology.server.remote.DeviceRollout;
import com.fixmer.mared.Mared;
import com.fixmer.mared.technology.server.firstlaunch.RemoteClient70;
import com.fixmer.mared.technology.workspace.live122.WorkspaceClient122;
import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.KeyPair;
import java.util.Base64;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Installation keys and per-connection proofs for MaRed permissions and rollout. */
@EventBusSubscriber(modid=Mared.MOD_ID,value=Dist.CLIENT)
public final class MaopClient153 {
    private enum Step { STATUS, HELLO, PROVE }

    private static final ExecutorService IO=Executors.newSingleThreadExecutor(job -> {
        var thread=new Thread(job,"MaRed-device153");
        thread.setDaemon(true);
        return thread;
    });
    private static Object connection;
    private static WorkspaceClient122 client;
    private static DeviceKey153 key;
    private static KeyPair transfer;
    private static boolean required, working, controller, rollout;
    private static String state="CONNECTING", ticket="", proof="", role="NONE";
    private static String confirmation="", publisher="";
    private static Step step=Step.STATUS;
    private static long next, counter;

    private MaopClient153(){}

    public static void retry(){
        state="CONNECTING";
        step=Step.STATUS;
        next=0;
    }
    public static String role(){return role;}
    public static String state(){return state;}
    public static boolean controllerReady(){return controller;}
    public static String fingerprint(){return key==null?"":key.fingerprint();}
    public static boolean required(){return required;}

    public static String command(){
        var game=Minecraft.getInstance();
        if(connection!=game.getConnection()||game.player==null||!"TRUST_REQUIRED".equals(state)||ticket.isEmpty())return "";
        return ServerPermissionCommands.trust(game.player.getUUID().toString(),fingerprint());
    }

    public static Map<String,String> openRollout(Map<String,String> envelope)throws Exception{
        if(transfer==null||key==null||connection!=Minecraft.getInstance().getConnection())
            throw new IllegalStateException("AUTH153_REQUIRED");
        return DeviceRollout.open(envelope,transfer,key.fingerprint());
    }

    public static String signRollout(byte[] body)throws Exception{
        if(transfer==null||key==null||connection!=Minecraft.getInstance().getConnection())
            throw new IllegalStateException("AUTH153_REQUIRED");
        return key.sign(Base64.getEncoder().encodeToString(body));
    }

    public static boolean readyForRollout(String device,String signer){
        return connection==Minecraft.getInstance().getConnection() && state.equals("READY")
                && device.equals(fingerprint()) && signer.equals(publisher);
    }

    public static Map<String,String> sign(Map<String,String> request)throws Exception{
        if(!required||!(request.get("op").startsWith("TEST_")||request.get("op").equals("ADMIN153")))return request;
        if(!state.equals("READY")||key==null||ticket.isEmpty())throw new IllegalStateException("AUTH153_REQUIRED");
        var signed=new TreeMap<>(request);
        signed.put("ticket153",ticket);
        signed.put("counter153",Long.toString(++counter));
        signed.put("proof153",key.sign(DeviceSessions153.requestBody(signed)));
        return Map.copyOf(signed);
    }

    public static void admin(UUID request,String action,String label,java.util.function.Consumer<Map<String,String>> done){
        if(client==null){
            done.accept(Map.of("result","AUTH153_REQUIRED"));
            return;
        }
        var fields=new TreeMap<>(WorkspaceClient122.request("ADMIN153","",Map.of("action",action,"label",label)));
        fields.put("request",request.toString());
        client.send(fields,done);
    }

    @SubscribeEvent public static void tick(ClientTickEvent.Post event){
        var mc=Minecraft.getInstance();
        if(connection!=mc.getConnection())changeConnection(mc.getConnection());
        if(client==null)return;
        client.tick();
        if(mc.player==null||client.busy()||working||System.nanoTime()-next<0||state.equals("KEY_ERROR"))return;
        if(!client.connected()){
            state="LEGACY";
            waitSeconds(3);
            return;
        }
        switch(step){
            case STATUS -> status(mc);
            case HELLO -> hello(mc);
            case PROVE -> client.send(WorkspaceClient122.request("AUTH_PROVE153","",Map.of("ticket",ticket,"proof",proof)),answer->{
                step=Step.STATUS;
                counter=0;
                if(!"OK".equals(answer.get("result"))){retryStatus(answer);return;}
                applyStatus(mc,answer);
                waitSeconds(1);
            });
        }
    }

    private static void changeConnection(Object nextConnection){
        if(client!=null)client.detach();
        connection=nextConnection;
        client=null;
        key=null;
        transfer=null;
        role="NONE";
        required=working=controller=rollout=false;
        counter=0;
        ticket=proof=confirmation=publisher="";
        retry();
        if(connection!=null){
            client=new WorkspaceClient122();
            client.attach();
        }
    }

    private static void status(Minecraft mc){
        var fields=transfer!=null&&publisher.isEmpty()&&!ticket.isEmpty()?Map.of("rolloutProof","true"):Map.<String,String>of();
        client.send(WorkspaceClient122.request("AUTH_STATUS153","",fields),answer->{
            if(!"OK".equals(answer.get("result"))){retryStatus(answer);return;}
            applyStatus(mc,answer);
        });
    }

    private static void applyStatus(Minecraft mc,Map<String,String> answer){
        required=Boolean.parseBoolean(answer.get("required153"));
        controller=Boolean.parseBoolean(answer.get("controller153"));
        rollout=Boolean.parseBoolean(answer.get("deviceRollout"));
        role=answer.getOrDefault("role153","NONE");
        if(!required){state="ONLINE";waitSeconds(3);return;}
        if(key!=null&&!ticket.isEmpty()&&key.fingerprint().equals(answer.get("fingerprint153"))){
            state=Boolean.parseBoolean(answer.get("authenticated153"))?"READY":"TRUST_REQUIRED";
            if(state.equals("READY"))acceptConfirmation(mc,answer);
            waitSeconds(2);
            return;
        }
        ticket=proof=confirmation=publisher="";
        state="CONNECTING";
        if(key==null)load(mc);
        else step=Step.HELLO;
    }

    private static void retryStatus(Map<String,String> answer){
        step=Step.STATUS;
        if("AUTH153_FAILED".equals(answer.get("result")))state="SERVER_ERROR";
        else if(!state.equals("READY")&&!state.equals("TRUST_REQUIRED"))state="CONNECTING";
        waitSeconds(2);
    }

    private static void hello(Minecraft mc){
        if(mc.player==null)return;
        if(rollout && transfer==null){
            try{transfer=DeviceRollout.transferKey();}
            catch(Exception failure){state="KEY_ERROR";return;}
        }
        String encoded=transfer==null?"":DeviceRollout.encodeKey(transfer.getPublic());
        var fields=new TreeMap<>(Map.of("public",key.publicEncoded()));
        if(!encoded.isEmpty())fields.put("transfer153",encoded);
        UUID actor=mc.player.getUUID();
        var device=key;
        client.send(WorkspaceClient122.request("AUTH_HELLO153","",fields),answer->{
            if(!"OK".equals(answer.get("result"))){retryStatus(answer);return;}
            String issued=answer.get("ticket153"), challenge=answer.get("challenge153");
            Object pinned=connection;
            working=true;
            IO.execute(()->{
                try{
                    DeviceSessions153.requireChallenge(challenge,actor,issued,encoded);
                    String signature=device.sign(challenge);
                    mc.execute(()->{if(connection==pinned){
                        working=false;
                        ticket=issued;
                        proof=signature;
                        step=Step.PROVE;
                    }});
                }catch(Exception failure){
                    mc.execute(()->{if(connection==pinned){working=false;state="KEY_ERROR";}});
                }
            });
        });
    }

    private static void acceptConfirmation(Minecraft mc,Map<String,String> response){
        String signed=response.getOrDefault("rolloutProof","");
        if(signed.isEmpty()||signed.equals(confirmation)||transfer==null||mc.player==null)return;
        confirmation=signed;
        try{
            publisher=DeviceRollout.verifySession(signed,response.get("rolloutPublisher"),mc.player.getUUID(),
                    ticket,fingerprint(),transfer.getPublic());
        }catch(Exception invalid){publisher="";}
    }

    private static void load(Minecraft mc){
        var server=mc.getCurrentServer();
        String endpoint=endpoint(mc);
        if(endpoint.isEmpty()){state="CONNECTING";waitSeconds(1);return;}
        String account=mc.getUser().getName();
        var directory=mc.gameDirectory.toPath().resolve("config/mared/devices153");
        String expected=server==null?"":RemoteClient70.rolloutDevice(server);
        Object pinned=connection;
        working=true;
        state="CREATING_KEY";
        IO.execute(()->{
            try{
                var legacy=directory.resolve(deviceDirectory(endpoint,account));
                String normalized=com.fixmer.genesis.technology.server.remote.RemoteJoinRoute.normalize(endpoint);
                var canonical=directory.resolve(deviceDirectory(normalized,account));
                DeviceKey153 loaded;
                if(!expected.isEmpty()){
                    loaded=DeviceKey153.find(directory,expected);
                }else{
                    loaded=DeviceKey153.load(Files.isRegularFile(legacy.resolve("device153.key"))?legacy:canonical);
                }
                mc.execute(()->{if(connection==pinned){
                    key=loaded;
                    working=false;
                    step=Step.HELLO;
                }});
            }catch(Exception failure){
                mc.execute(()->{if(connection==pinned){working=false;state="KEY_ERROR";}});
            }
        });
    }

    private static String endpoint(Minecraft mc){
        var server=mc.getCurrentServer();
        if(server!=null&&!server.ip.isBlank())return server.ip.strip().toLowerCase(Locale.ROOT);
        var listener=mc.getConnection();
        if(listener==null||!(listener.getConnection().getRemoteAddress() instanceof InetSocketAddress socket))return "";
        String host=socket.getHostString().toLowerCase(Locale.ROOT);
        return (host.contains(":")?"["+host+"]":host)+":"+socket.getPort();
    }

    private static String deviceDirectory(String endpoint,String account){
        return FirstLaunchFiles.sha((endpoint+"\n"+account).getBytes(StandardCharsets.UTF_8));
    }

    private static void waitSeconds(long seconds){
        next=System.nanoTime()+seconds*1_000_000_000L;
    }
}
