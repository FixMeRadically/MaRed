package com.fixmer.mared.technology.server.setup;
import com.fixmer.genesis.technology.server.remote.*;import com.fixmer.mared.technology.server.remote.ServerAdminPayloads75;
import com.google.gson.*;import net.minecraft.client.Minecraft;import net.neoforged.neoforge.network.PacketDistributor;
import java.nio.file.*;import java.nio.charset.StandardCharsets;import java.util.*;import java.util.concurrent.atomic.AtomicBoolean;
/** Native-screen service. Local OS-owner tools and ServerPlayer-authorized remote requests stay separate. */
public final class DedicatedPanelService75 {
 private static final Gson JSON=new GsonBuilder().setPrettyPrinting().create();private static final AtomicBoolean busy=new AtomicBoolean(),polling=new AtomicBoolean();private static volatile JsonObject local=new JsonObject();private static volatile Map<String,String> remote=Map.of();private static volatile String result="IDLE";private static volatile Path bundle;private static long polled;private static volatile String localRoot103="";private static Object connection;private static final Map<UUID,Long> requests=new LinkedHashMap<>();private static JsonObject prefs;private static final ServerReplies105 replies105=new ServerReplies105();
 private static volatile String hostResult="IDLE";
 static{ServerAdminPayloads75.clientSink=DedicatedPanelService75::receive;}
 private DedicatedPanelService75(){}
 public static synchronized JsonObject preferences(){if(prefs==null){prefs=new JsonObject();try{Path p=preferencesPath();if(Files.isRegularFile(p)&&Files.size(p)<512*1024)prefs=JsonParser.parseString(Files.readString(p)).getAsJsonObject();}catch(Exception ignored){}}return prefs.deepCopy();}
 private static Path preferencesPath(){return Minecraft.getInstance().gameDirectory.toPath().resolve("config/mared/dedicated-panel75.json");}
 public static synchronized void save(JsonObject p){prefs=p.deepCopy();try{Path path=preferencesPath();Files.createDirectories(path.getParent());com.fixmer.genesis.technology.server.firstlaunch.FirstLaunchFiles.write(path,JSON.toJson(p).getBytes(StandardCharsets.UTF_8),true);}catch(Exception ignored){}}
 public static boolean busy(){return busy.get();}public static String result(){return result;}public static Map<String,String> remote(){refreshConnection();return Map.copyOf(remote);}public static JsonObject local(){return local.deepCopy();}
 private static void refreshConnection(){Object now=Minecraft.getInstance().getConnection();if(connection!=now){connection=now;requests.clear();replies105.connection(now);remote=Map.of();result="IDLE";polled=0;}}
 public static boolean hasRemote(){refreshConnection();var c=Minecraft.getInstance().getConnection();return c!=null&&c.hasChannel(ServerAdminPayloads75.Request.TYPE.id());}
 public static boolean canRemote88(String action){refreshConnection();var c=Minecraft.getInstance().getConnection();if(c==null)return false;if(!c.hasChannel(com.fixmer.mared.technology.server.remote.ServerAccessPayloads88.Request.TYPE.id()))return true;return Arrays.asList(remote.getOrDefault("access88","").split(",")).contains(action);}
 public static void request(String action,String label){refreshConnection();if(!action.equals("PING")&&!canRemote88(action)){result="ACCESS88_DENIED";return;}Minecraft mc=Minecraft.getInstance();if(!hasRemote()){result="NOT_MANAGED";return;}if(connection!=mc.getConnection()){connection=mc.getConnection();requests.clear();remote=Map.of();}UUID id=UUID.randomUUID();requests.entrySet().removeIf(e->System.nanoTime()-e.getValue()>10_000_000_000L);if(requests.size()>=8){result="BUSY";return;}requests.put(id,System.nanoTime());replies105.register(id,action,System.nanoTime());if(action.equals("RESTART"))ServerReturnClient108.begin(id);try{if(!action.equals("PING"))result="SENT";if(com.fixmer.mared.technology.permissions.MaopClient153.required())com.fixmer.mared.technology.permissions.MaopClient153.admin(id,action,label,answer->{try{receive(new ServerAdminPayloads75.View(id,ControlWire73.encode(answer)));}catch(Exception invalid){result="REFUSED";}});else PacketDistributor.sendToServer(new ServerAdminPayloads75.Request(id,action,label));}catch(RuntimeException failed){requests.remove(id);replies105.receive(id,"REFUSED",System.nanoTime());ServerReturnClient108.answer(id,false);result="REFUSED";}}
 private static void receive(ServerAdminPayloads75.View p){refreshConnection();Minecraft mc=Minecraft.getInstance();if(connection!=mc.getConnection()||requests.remove(p.request())==null)return;try{var d=ControlWire73.decode(p.bytes());if(d.containsKey("result")){if(!replies105.receive(p.request(),d.get("result"),System.nanoTime()))return;result=d.get("result");ServerReturnClient108.answer(p.request(),result.equals("QUEUED"));if(d.containsKey("run"))remote=d;else if(Set.of("DENIED","ACCESS88_DENIED","NOT_MANAGED").contains(result))remote=Map.of();}}catch(Exception bad){remote=Map.of();result="REFUSED";}}
 public static UUID submitted105(){refreshConnection();return replies105.submitted();}
 public static ServerReplies105.Reply control105(){refreshConnection();return replies105.control();}
 public static void poll(boolean host,String root){if(!host)refreshConnection();if(host&&!root.equals(localRoot103)){localRoot103=root;local=new JsonObject();polled=0;}long now=System.nanoTime();if(now-polled<2_000_000_000L)return;polled=now;if(host){if(!root.isBlank()&&polling.compareAndSet(false,true)){Thread task=new Thread(()->{try{Path path=Path.of(root);if(Files.isRegularFile(path.resolve("view75"))){var admin=DedicatedAdmin75.open(path);var d=new java.util.TreeMap<>(admin.view());d.put("restart103",Boolean.toString(admin.supportsRestart103()));JsonObject j=new JsonObject();d.forEach(j::addProperty);long age=System.currentTimeMillis()-Long.parseLong(d.get("updated"));if(age>10000){j.addProperty("phase","OWNER_UNAVAILABLE");}if(root.equals(localRoot103))local=j;}else{JsonObject j=new JsonObject();j.addProperty("phase","INITIALIZED");if(root.equals(localRoot103))local=j;}}catch(Exception bad){if(root.equals(localRoot103)){JsonObject failed=new JsonObject();failed.addProperty("phase","OWNER_UNAVAILABLE");local=failed;result="OWNER_UNAVAILABLE";}}finally{polling.set(false);}},"genesis-panel75-view");task.setDaemon(true);task.start();}}else if(hasRemote())request("PING","r1");}
 static synchronized Path bundle()throws Exception{
  if(bundle!=null)return bundle;
  if(!ServerOwnerTool.supported())throw new java.io.IOException("SERVER104_HOST_PLATFORM_UNSUPPORTED");
  Path user=Path.of(System.getProperty("user.home"));
  String home=System.getenv(ServerApp104.windows()?"LOCALAPPDATA":"XDG_CACHE_HOME");
  Path cache=home!=null&&!home.isBlank()&&Path.of(home).isAbsolute()?Path.of(home)
          :user.resolve(ServerApp104.windows()?Path.of("AppData","Local"):Path.of(".cache"));
  Path parent=cache.resolve("Genesis").resolve("dedicated-panel75");
  ServerSetupBundle59.ensureDirectory(parent);
  Path dir=Files.createTempDirectory(parent,"bundle-");
  ServerSetupBundle59.privateDirectory(dir);
  ServerSetupBundle59.unpack(dir,DedicatedPanelService75.class.getResourceAsStream("/genesis/server59/controller.zip"));
  bundle=dir;
  return dir;
 }
 static Path java(){return ServerApp104.javaExecutable();}
 static String hostResult(){return hostResult;}
 private static void reportHost(String code){hostResult=code;result=code;}
 public static void host(String operation,String root,String source,String mods,String label){if(operation.equals("run")&&(System.getenv("GENESIS_REMOTE70_ROOT")!=null||System.getenv("GENESIS_FIRST58_ROOT")!=null||System.getenv("GENESIS_PANEL67_ROOT")!=null)){reportHost("START_FROM_TERMINAL");return;}if(!busy.compareAndSet(false,true))return;reportHost("WORKING");
  Thread worker=new Thread(()->{
   Process process=null;
   boolean detached=false;
   try{
    Path home=bundle();
    var args=new ArrayList<>(List.of(operation));
    switch(operation){
     case "init"->{args.add(source);args.add("--java");args.add(java().toString());}
     case "author"->{args.add(root);args.add(source);args.add(mods);args.add("--label");args.add(label);}
     case "command"->{args.add(root);args.add(source);args.add("--label");args.add(label);}
     case "run","status","history"->args.add(root);
     default->throw new IllegalArgumentException("SERVER116_HELPER_ARGUMENTS");
    }
    if(operation.equals("run")){
     if(!ServerApp104.windows()){reportHost("START_FROM_TERMINAL");return;}
     Path error=home.resolve("panel75-error.log");
     var command=new ArrayList<>(List.of(home.resolve("tools/dedicated_server75.py").toString(),home.toString()));
     command.addAll(args);
     process=ServerApp104.startPython(command,home,home.resolve("panel75-owner.log"),error);
     if(process.waitFor(800,java.util.concurrent.TimeUnit.MILLISECONDS)&&process.exitValue()!=0){
      String detail=Files.isRegularFile(error)&&Files.size(error)<4096?Files.readString(error):"";
      reportHost(detail.contains("DEDICATED75_START_FROM_TERMINAL")?"START_FROM_TERMINAL"
              :detail.contains("DEDICATED77_USE_RECOVERY")?"RECOVERY_REQUIRED":errorCode(detail.strip()));
      return;
     }
     detached=true;reportHost("OWNER_STARTED");return;
    }
    String response=ServerOwnerTool.run(home,args,java.time.Duration.ofSeconds(operation.equals("init")?600:180),
            "DEDICATED75","REFUSED");
    JsonElement parsed=JsonParser.parseString(response);
    if(parsed.isJsonObject()){
     local=parsed.getAsJsonObject();
     if(operation.equals("init")){
      String created=local.get("root").getAsString();
      synchronized(DedicatedPanelService75.class){
       JsonObject p=preferences();p.addProperty("root",created);save(p);
      }
     }
    }
    reportHost(operation.equals("command")?"QUEUED":"DONE");
   }catch(Exception error){
    reportHost(errorCode(error.getMessage()));
   }finally{
    if(!detached&&process!=null&&process.isAlive())process.destroyForcibly();
    busy.set(false);
   }
  },"genesis-panel75-local");
  worker.setDaemon(true);worker.start();
 }
 private static String errorCode(String code){return code!=null&&code.matches("[A-Z][A-Z0-9_]{1,120}")?code:"REFUSED";}
}
