package com.fixmer.mared.technology.server.setup;
import com.fixmer.genesis.technology.scripts.BuildSnapshot84;
import com.fixmer.genesis.technology.server.remote.*;
import com.google.gson.*;
import java.nio.file.*;import java.util.*;import java.util.concurrent.*;
/** Prepares one selected release and follows the signed controller status after authorizing its offer. */
public final class AutoDeploymentService156 {
 private static final ExecutorService IO=Executors.newSingleThreadExecutor(r->{var t=new Thread(r,"MaRed-apply156");t.setDaemon(true);return t;});
 private static volatile boolean busy, preparedOnce;private static volatile String state="IDLE",label="",job="",root="",error="",preparedSeal="",commitRequest="",preparedRun="",preparedSide="BOTH";
 private static volatile boolean followingOwner;
 private static boolean triedMenuJoin;
 private record ConnectionState(Object connection, boolean playing, boolean integrated,
                                java.net.InetSocketAddress socket) {}
 private AutoDeploymentService156(){}
 public static boolean busy(){return busy;}public static String state(){return state;}public static String label(){return label;}public static String error(){return error;}public static String root(){return root;}
 public static boolean available(){
  String folder=InPlaceServerService104.folder();
  if(folder.isBlank())return false;
  var selected=InPlaceServerService104.snapshot();
  return !ServerControl.scope(folder).equals(selected.folder())||!selected.view().phase().equals("INVALID_FOLDER");
 }
 public static boolean once(){return preparedOnce;}
 public static boolean selectedJob(){return !root.isEmpty()&&root.equals(selectedRoot());}
 static boolean activeJob(){return selectedJob()&&followingOwner;}
 static synchronized void connectionChanged(String owner){
  if(!busy&&root.equals(owner)&&Set.of("READY","ERROR").contains(state)&&!retryCommit(error)){
   preparedSeal="";label="";state="IDLE";error="";
  }
 }
 public static boolean matches(BuildSnapshot84.Snapshot snapshot,boolean once){
  return selectedJob()&&(snapshot==null||once==preparedOnce&&snapshot.seal().equals(preparedSeal));
 }
 private static String selectedRoot(){
  String folder=InPlaceServerService104.folder();
  if(folder.isBlank())return "";
  try{return Path.of(ServerControl.scope(folder)).resolve(".genesis/server104").toString();}
  catch(InvalidPathException invalid){return "";}
 }
 public static boolean canLaunch(){
  return !busy&&selectedJob()&&!job.isBlank()&&(state.equals("READY")
          ||(state.equals("COMMIT_REJECTED")||state.equals("ERROR"))&&!label.isBlank()&&canRetryOffer(error));
 }
 private static boolean canRetryOffer(String error){
  return error.startsWith("HTTPS78_")||error.startsWith("HTTPS159_")||retryCommit(error)
          ||Set.of("AUTO156_WAITING_FOR_CONSENT","AUTO156_CONNECT_TIMEOUT","AUTO156_DIFFERENT_CONNECTION",
                   "AUTO156_DISTRIBUTION_SETUP_REQUIRED","AUTO156_TIMEOUT","AUTO156_OWNER_VIEW",
                   "FOLDER118_PAIR_CHANGED","FOLDER118_ARTIFACT_CHANGED","FOLDER118_SOURCE_CHANGED",
                   "REMOTE72_NO_PLAYERS","REMOTE72_UNSUPPORTED_PLAYERS","REMOTE72_DEVICE_REQUIRED","REMOTE72_OFFER_BUSY","REMOTE72_OFFER_REFUSED",
                   "DEDICATED75_BUSY_OR_STALE","DEDICATED75_REQUEST_PENDING","DEDICATED75_OWNER_UNAVAILABLE").contains(error);
 }
 public static boolean retryCommit(String reason){
  return Set.of("FOLDER118_COMMIT_UNCONFIRMED","CONTROL73_COMMIT_BUSY",
          "CONTROL73_COMMIT_WAITING_PLAYERS","CONTROL73_COMMIT_IO_RETRY").contains(reason);
 }
 public static synchronized void refresh(){
  var owner=InPlaceServerService104.snapshot();
  if(busy||!owner.folder().equals(ServerControl.scope(InPlaceServerService104.folder())))return;
  String currentRun=owner.state().getOrDefault("run","");
  String activeOffer=owner.state().getOrDefault("rolloutOfferState", "");
  String activeLabel=owner.state().getOrDefault("rolloutLabel", "");
  if(!currentRun.isBlank()&&selectedJob()&&!preparedRun.isBlank()&&!preparedRun.equals(currentRun)){
   if(followingOwner&&!label.isBlank()&&label.equals(activeLabel)){
    preparedRun=currentRun;job="";commitRequest="";
   }else{
    label="";preparedRun="";state="ERROR";error="AUTO156_STALE_JOB";followingOwner=false;
   }
  }
  boolean observableQueue=switch(owner.view().phase()){
   case "STOPPED","STARTING","RESTARTING","STOPPING" -> activeOffer.equals("PAUSED");
   case "RUNNING" -> activeOffer.equals("PAUSED")||activeOffer.equals("WAITING_PLAYERS")||activeOffer.equals("OFFERING");
   default -> false;
  };
  if ((!selectedJob() || !followingOwner && !Set.of("READY","OFFERING").contains(state))
          && !currentRun.isBlank() && !activeLabel.isBlank() && observableQueue) {
   root=selectedRoot();preparedRun=currentRun;label=activeLabel;
   job="";preparedSeal="";commitRequest="";followingOwner=true;triedMenuJoin=true;
  }
  if(selectedJob()&&followingOwner){
   var deployment=ServerLocal105.deployment(owner.state(),preparedRun,label,commitRequest);
   state=deployment.phase();error=deployment.error();
   if(Set.of("ERROR","COMMIT_REJECTED","COMMITTED").contains(state))followingOwner=false;
  }
 }
 static synchronized void joinWhenWaiting(net.minecraft.client.gui.screens.Screen screen){
  if(triedMenuJoin||!selectedJob()||!state.equals("WAITING_PLAYERS")||!InPlaceServerService104.canJoin128())return;
  var owner=InPlaceServerService104.snapshot();
  if(!InPlaceServerService104.matchesFolder128(InPlaceServerService104.folder())
          ||!preparedRun.equals(owner.state().get("run")))return;
  triedMenuJoin=true;
  InPlaceServerService104.join128(screen);
 }
 static boolean canCancelWait(){
  return !busy&&selectedJob()&&followingOwner&&state.equals("WAITING_PLAYERS")&&!label.isBlank();
 }
 static synchronized void cancelWait(){
  if(!canCancelWait())return;
  String owner=root,target=label,run=preparedRun;
  busy=true;
  IO.execute(()->{
   try{
    requireSelected(owner);
    var observed=ServerLocal105.observe(Path.of(owner).getParent().getParent());
    if(!run.equals(observed.get("run")))throw new IllegalStateException("AUTO156_STALE_JOB");
    call(List.of("command",owner,"cancel","--label",target));
   }catch(Exception failure){error=code(failure);}
   finally{busy=false;}
  });
 }
 public static String side(BuildSnapshot84.Snapshot snapshot){return side(snapshot,false);}
 public static String side(BuildSnapshot84.Snapshot snapshot,boolean once){
  try{
   String value=DedicatedPanelService75.preferences().getAsJsonObject("projectSides156").get(snapshot.projectId()).getAsString();
   if(value.equals("SERVER")||value.equals("CLIENT")&&!once)return value;
  }catch(Exception absent){}
  return "BOTH";
 }
 public static void prepare(BuildSnapshot84.Snapshot snapshot){prepare(snapshot,false);}
 public static void prepare(BuildSnapshot84.Snapshot snapshot,boolean once){start(snapshot,once,false);}
 public static void apply(BuildSnapshot84.Snapshot snapshot,boolean once){start(snapshot,once,true);}
 private static synchronized void start(BuildSnapshot84.Snapshot snapshot,boolean once,boolean autoOffer){
  refresh();
  if(busy||snapshot==null||selectedJob()&&followingOwner)return;
  String owner=selectedRoot();
  if(owner.isBlank()){state="ERROR";error="SERVER156_SELECT_FOLDER";return;}
  String selectedSide=side(snapshot,once);
  if(state.equals("READY")&&matches(snapshot,once)&&preparedSide.equals(selectedSide)&&canLaunch()){
   if(autoOffer)launch(once);
   return;
  }
  preparedSeal=snapshot.seal();preparedSide=selectedSide;preparedOnce=once;root=owner;
  followingOwner=false;triedMenuJoin=false;
  busy=true;state="PREPARING";error="";label="";preparedRun="";commitRequest="";job=UUID.randomUUID().toString();
  String id=job;
  var mc=net.minecraft.client.Minecraft.getInstance();
  IO.execute(()->{Path clientSet=null;try{
   var prefs=ServerConnectionScreen156.forRoot(owner);
   String game=preference(prefs,"publication79game",""),endpoint=preference(prefs,"publication79endpoint","");
   var checked=BuildSnapshot84.verify(snapshot.directory(),()->Thread.currentThread().isInterrupted());if(!checked.seal().equals(snapshot.seal()))throw new IllegalStateException("SCRIPT84_SNAPSHOT_CHANGED");
   Path selected=Path.of(owner).getParent().getParent();
   if(!ServerApp104.root(selected).toString().equals(owner)||!Files.isRegularFile(selected.resolve("server.properties")))
    throw new IllegalStateException("SERVER156_SELECT_FOLDER");
   String folder=selected.toString();
   ensureRunning(owner,folder,mc);
   state="PREPARING";
   mc.execute(()->InPlaceServerService104.poll(folder));
   requireSelected(owner);
   var arguments=new ArrayList<>(List.of("auto-prepare156",owner,snapshot.directory().toString(),id,
           "--game",game,"--endpoint",endpoint,"--side",selectedSide,
           "--cert",preference(prefs,"auto156cert",""),"--key",preference(prefs,"auto156key",""),
           "--bind",preference(prefs,"auto156bind","")));
   JsonObject response;
   try{response=call(arguments);}
   catch(Exception first){
    if(!code(first).equals("AUTO156_CLIENT_SET_REQUIRED"))throw first;
    requireSelected(owner);
    clientSet=clientSet157();
    requireSelected(owner);
    arguments.add(3,clientSet.toString());
    response=call(arguments);
   }
   label=response.get("label").getAsString();preparedRun=response.get("run").getAsString();
   if(autoOffer)offer(owner,id,preparedRun,once,mc);
   else state="READY";
  }catch(Exception e){state="ERROR";error=code(e);}finally{if(clientSet!=null)ClientModSet157.cleanup(clientSet);busy=false;}});
 }
 private static void requireSelected(String owner)throws Exception{
  if(!owner.equals(selectedRoot()))
   throw new IllegalStateException("AUTO156_TARGET_CHANGED");
 }
 private static void ensureRunning(String owner,String folder,net.minecraft.client.Minecraft mc)throws Exception{
  boolean attempted=false;
  long deadline=System.nanoTime()+450_000_000_000L;
  while(System.nanoTime()<deadline){
   requireSelected(owner);
   var observed=ServerLocal105.observe(Path.of(folder));
   var start=ServerLocal105.deploymentStart(observed,InPlaceServerService104.working());
   if(start.equals("READY"))return;
   if(start.equals("BLOCKED")){
    String reason=observed.getOrDefault("error","");
    throw new IllegalStateException(reason.isBlank()?"AUTO156_SERVER_NOT_READY":reason);
   }
   if(!attempted&&Set.of("START","REPAIR").contains(start)){
    state=start.equals("REPAIR")?"RECOVERING_SERVER":"STARTING_SERVER";
    String action=start.equals("REPAIR")?"repair":"start";
    var queued=new CompletableFuture<Void>();
    mc.execute(()->{
     try{requireSelected(owner);InPlaceServerService104.action(folder,action);queued.complete(null);}
     catch(Exception invalid){queued.completeExceptionally(invalid);}
    });
    queued.get(5,TimeUnit.SECONDS);
    attempted=true;
   }
   if(!attempted)state="STARTING_SERVER";
   if(attempted&&!InPlaceServerService104.working()){
    String result=InPlaceServerService104.result();
    if(!result.isBlank()&&!result.equals("DONE"))throw new IllegalStateException(result);
   }
   Thread.sleep(500);
  }
  throw new IllegalStateException("AUTO156_SERVER_START_TIMEOUT");
 }
 public static synchronized void launch(){launch(preparedOnce);}
 public static synchronized void launch(boolean once){
  refresh();
  if(once!=preparedOnce||!canLaunch())return;
  busy=true;state="OFFERING";error="";
  String owner=root,id=job,run=preparedRun;
  var mc=net.minecraft.client.Minecraft.getInstance();
  IO.execute(()->{
   try{offer(owner,id,run,once,mc);}
   catch(Exception failure){state="ERROR";error=code(failure);}
   finally{busy=false;}
  });
 }
 private static void offer(String owner,String id,String run,boolean once,net.minecraft.client.Minecraft mc)throws Exception{
  state="OFFERING";
  Path folder=Path.of(owner).getParent().getParent();
  var prefs=ServerConnectionScreen156.forRoot(owner);
  String cert=preference(prefs,"auto156cert",""),key=preference(prefs,"auto156key","");
  String bind=preference(prefs,"auto156bind","");
  requireSelected(owner);
  var arguments=new ArrayList<>(List.of("auto-launch156",owner,id,"--cert",cert,"--key",key,"--bind",bind,"--autonomous"));
  if(once)arguments.add("--once");
  JsonObject response;
  try {
   response=call(arguments);
  } catch(Exception refusal) {
   if(!code(refusal).equals("REMOTE72_NO_PLAYERS"))throw refusal;
   var current=readConnection(mc);
   if(current.playing()||current.integrated()||current.connection()!=null)throw refusal;
   var connected=awaitSelectedGame(mc,owner,folder,run);
   requireSelected(owner);
   if(readConnection(mc).connection()!=connected)throw new IllegalStateException("AUTO156_DIFFERENT_CONNECTION");
   state="OFFERING";
   response=call(arguments);
  }
  label=response.get("label").getAsString();
  commitRequest=response.has("request")?response.get("request").getAsString():"";
  state=response.get("phase").getAsString();
  followingOwner=Set.of("HANDED_OFF","COMMIT_QUEUED").contains(state);
 }

 private static ConnectionState readConnection(net.minecraft.client.Minecraft mc)throws Exception {
  var future=new CompletableFuture<ConnectionState>();
  mc.execute(()->{
   try {
    var connection=mc.getConnection();
    future.complete(new ConnectionState(connection,mc.level!=null&&mc.player!=null,
            mc.getSingleplayerServer()!=null,ServerReturnClient108.socket(mc)));
   } catch(Exception failed) { future.completeExceptionally(failed); }
  });
  return future.get(5,TimeUnit.SECONDS);
 }

 private static Object awaitSelectedGame(net.minecraft.client.Minecraft mc,String owner,Path folder,String run)throws Exception {
  long deadline=System.nanoTime()+120_000_000_000L;
  boolean joined=false;
  while(System.nanoTime()<deadline){
   requireSelected(owner);
   var current=readConnection(mc);
   if(current.integrated())throw new IllegalStateException("AUTO156_DIFFERENT_CONNECTION");
   if(current.playing()){
    var observed=ServerLocal105.observe(folder);
    if(!run.equals(observed.get("run")))throw new IllegalStateException("AUTO156_STALE_JOB");
    if(current.connection()==null||current.socket()==null||
       ServerJoin128.localMatch(folder,observed,null,current.socket())!=ServerLocalTarget109.Result.MATCH)
     throw new IllegalStateException("AUTO156_DIFFERENT_CONNECTION");
    return current.connection();
   }
   state="CONNECTING";
   var requested=new CompletableFuture<Boolean>();
   boolean shouldJoin=!joined&&current.connection()==null;
   mc.execute(()->{
    try {
     requireSelected(owner);
     InPlaceServerService104.poll(folder.toString());
     var snapshot=InPlaceServerService104.snapshot();
     if(shouldJoin&&InPlaceServerService104.matchesFolder128(folder.toString())
         &&run.equals(snapshot.state().get("run"))&&InPlaceServerService104.canJoin128()
         &&!(mc.screen instanceof net.minecraft.client.gui.screens.ConnectScreen)){
      InPlaceServerService104.join128(mc.screen);
      requested.complete(true);
     }else requested.complete(false);
    }catch(Exception failed){requested.completeExceptionally(failed);}
   });
   joined|=requested.get(5,TimeUnit.SECONDS);
   Thread.sleep(500);
  }
  throw new IllegalStateException("AUTO156_CONNECT_TIMEOUT");
 }
 private static String preference(JsonObject preferences,String name,String fallback){
  JsonElement value=preferences.get(name);
  return value!=null&&value.isJsonPrimitive()&&value.getAsJsonPrimitive().isString()?value.getAsString():fallback;
 }
 private static Path clientSet157()throws Exception{
  var sources=new LinkedHashSet<Path>();
  for(var info:net.neoforged.fml.ModList.get().getModFiles()){
   var ids=info.getMods().stream().map(mod->mod.getModId()).toList();
   if(ids.stream().allMatch(id->Set.of("minecraft","neoforge").contains(id)))continue;
   if(ids.contains("mared")){
    if(ids.stream().anyMatch(id->!id.equals("mared")))throw new java.io.IOException("AUTO157_DEV_MOD_JAR_REQUIRED");
    continue;
   }
   Path source=info.getFile().getFilePath();
   if(source.getFileSystem()!=FileSystems.getDefault()||!Files.isRegularFile(source)||!source.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".jar"))throw new java.io.IOException("AUTO157_DEV_MOD_JAR_REQUIRED");
   sources.add(source.toAbsolutePath().normalize());
  }
  var mared=InPlaceServerService104.modJar(net.neoforged.fml.loading.FMLPaths.GAMEDIR.get().toAbsolutePath().normalize());
  return ClientModSet157.stage(DedicatedPanelService75.bundle(),sources,mared.bytes());
 }
 private static String code(Exception error){while((error instanceof ExecutionException||error instanceof CompletionException)&&error.getCause() instanceof Exception cause)error=cause;String code=error.getMessage();return code!=null&&code.matches("[A-Z][A-Z0-9_]{1,120}")?code:"AUTO156_OPERATION_FAILED";}
 private static List<String> helperInput158(List<String> input){
  var result=new ArrayList<String>();for(int i=0;i<input.size();i++){String arg=input.get(i);if(Set.of("--game","--endpoint","--cert","--key","--bind").contains(arg)&&i+1<input.size()&&input.get(i+1).isBlank()){i++;continue;}result.add(arg);}return result;
 }
 private static JsonObject call(List<String> input)throws Exception{
  return JsonParser.parseString(ServerOwnerTool.run(DedicatedPanelService75.bundle(),helperInput158(input),
          java.time.Duration.ofSeconds(660),"AUTO156","AUTO156_OPERATION_FAILED")).getAsJsonObject();
 }
}
