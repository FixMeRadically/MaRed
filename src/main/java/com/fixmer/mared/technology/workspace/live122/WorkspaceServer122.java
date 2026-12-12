package com.fixmer.mared.technology.workspace.live122;
import com.fixmer.mared.Mared;import com.fixmer.genesis.technology.workspace.live122.*;import net.minecraft.server.MinecraftServer;import net.minecraft.server.level.ServerPlayer;import net.minecraft.world.level.storage.LevelResource;import net.neoforged.bus.api.SubscribeEvent;import net.neoforged.fml.common.EventBusSubscriber;import net.neoforged.neoforge.event.server.*;import net.neoforged.neoforge.network.PacketDistributor;import java.nio.file.*;import java.util.*;import java.util.concurrent.*;
/** Current player identity and Maop are captured/revalidated on the game thread; disk work is serialized. */
@EventBusSubscriber(modid=Mared.MOD_ID)
public final class WorkspaceServer122 {
 private WorkspaceServer122(){}private static final Map<MinecraftServer,Owner> owners=new IdentityHashMap<>();
 private static final class Session149{final ServerPlayer player;volatile boolean active=true;Session149(ServerPlayer player){this.player=player;}}
 private record Access135(boolean connected,boolean mayCreate){}
 private record Mouse154(MinecraftServer server,ServerPlayer player,Session149 session,String label,Map<String,String> request){}
 private static final class Rate{final double capacity,refill;double tokens;Rate(){this(64,32);}Rate(double capacity,double refill){this.capacity=capacity;this.refill=refill;tokens=capacity;}long last=System.nanoTime();boolean take(){long now=System.nanoTime();tokens=Math.min(capacity,tokens+Math.max(0,now-last)*refill/1e9);last=now;if(tokens<1)return false;tokens--;return true;}}
 private static final class Owner{final Path root;final ThreadPoolExecutor io=new ThreadPoolExecutor(1,1,0,TimeUnit.SECONDS,new ArrayBlockingQueue<>(64),r->{var t=new Thread(r,"Genesis-workspace122");t.setDaemon(true);return t;});final Map<String,Map<String,String>> signedAnswers153=new LinkedHashMap<>();final Map<UUID,Rate> authRates153=new HashMap<>();final Map<UUID,Rate> rates=new HashMap<>(),pointerRates149=new HashMap<>(),caretRates151=new HashMap<>();final Set<UUID> pending=new HashSet<>(),pointers149=new HashSet<>(),carets151=new HashSet<>();final Map<UUID,Session149> sessions149=new HashMap<>();volatile boolean stopped;com.fixmer.genesis.technology.server.remote.RemoteTest152 tests152;volatile WorkspaceHub122 hub;
 final MinecraftServer server154;final ScheduledExecutorService transient154=Executors.newSingleThreadScheduledExecutor(r->{var thread=new Thread(r,"Genesis-pointer154");thread.setDaemon(true);return thread;});
 final LatestLane154<UUID,Mouse154> mice154=new LatestLane154<>(transient154,256,value->pointer154(this,value),error->Mared.LOGGER.debug("[Workspace154] Pointer lane stopped",error));
 Owner(Path root,MinecraftServer server){this.root=root;this.server154=server;transient154.scheduleWithFixedDelay(()->flush154(this),50,50,TimeUnit.MILLISECONDS);}}
 @SubscribeEvent public static void start(ServerStartedEvent e){owners.put(e.getServer(),new Owner(e.getServer().getWorldPath(LevelResource.ROOT).resolve("genesis/workspaces122"),e.getServer()));}
 private static boolean current(ServerPlayer p,MinecraftServer s){return p.getServer()==s&&s.getPlayerList().getPlayer(p.getUUID())==p;}
 private static void reply(ServerPlayer player,String id,Map<String,String> answer){
  try{
   var envelope=new TreeMap<>(answer);
   envelope.put("request",id);
   byte[] payload;
   try{
    payload=WorkspaceCodec122.encode(envelope,WorkspaceCodec122.RESPONSE);
   }catch(java.io.IOException oversized){
    Mared.LOGGER.warn("[Workspace122] Reply could not be encoded",oversized);
    payload=WorkspaceCodec122.encode(Map.of("request",id,"result","LIMIT"),WorkspaceCodec122.RESPONSE);
   }
   PacketDistributor.sendToPlayer(player,new WorkspacePayloads122.Response(payload));
  }catch(Exception error){Mared.LOGGER.warn("[Workspace122] Reply failed",error);}
 }
 public static void receive(ServerPlayer p,byte[] bytes){var s=p.getServer();if(s!=null)s.execute(()->accept(p,s,bytes));}
 private static void accept(ServerPlayer p,MinecraftServer s,byte[] bytes){if(!current(p,s)||!net.neoforged.neoforge.network.registration.NetworkRegistry.hasChannel((net.neoforged.neoforge.common.extensions.ICommonPacketListener)(Object)p.connection,WorkspacePayloads122.Response.TYPE.id()))return;Map<String,String> q;try{q=WorkspaceCodec122.decode(bytes,WorkspaceCodec122.REQUEST);WorkspaceHub122.request(q);}catch(Exception e){return;}String id=q.get("request");Owner o=owners.get(s);if(o==null||o.stopped){reply(p,id,Map.of("result","UNAVAILABLE"));return;}
  if(q.get("op").startsWith("AUTH_")){
   if(!o.authRates153.computeIfAbsent(p.getUUID(),k->new Rate(4,2)).take()){
    reply(p,id,Map.of("result","BUSY"));
    return;
   }
   try{reply(p,id,com.fixmer.mared.technology.permissions.MaopServer113.identity153(p,q));}
   catch(Exception invalid){reply(p,id,Map.of("result","AUTH153_FAILED"));}
   return;
  }
  if(!com.fixmer.mared.technology.permissions.MaopServer113.authenticated153(p)){
   reply(p,id,Map.of("result","AUTH153_REQUIRED"));
   return;
  }
  if(q.get("op").equals("POINTER149")&&"true".equals(q.get("stream154"))){stream154(p,s,o,q);return;}UUID actor=p.getUUID();if(o.rates.size()>1024)o.rates.clear();boolean caret151=q.get("op").equals("CARET151"),pointer149=q.get("op").equals("POINTER149");var lane149=caret151?o.carets151:pointer149?o.pointers149:o.pending;if(lane149.contains(actor)||!(caret151?o.caretRates151:pointer149?o.pointerRates149:o.rates).computeIfAbsent(actor,k->caret151||pointer149?new Rate(24,20):new Rate()).take()){reply(p,id,Map.of("result","BUSY"));return;}lane149.add(actor);var session149=o.sessions149.get(actor);if(session149==null||session149.player!=p){if(session149!=null)session149.active=false;session149=new Session149(p);o.sessions149.put(actor,session149);}final var captured149=session149;boolean mayCreate149=com.fixmer.mared.technology.permissions.MaopServer113.allowed(p,"WORKSPACE_CREATE");String label=p.getName().getString();
  if(q.get("op").equals("ADMIN153")){
   if(!com.fixmer.mared.technology.permissions.MaopServer113.remoteReady(s)||!com.fixmer.mared.technology.permissions.MaopServer113.allowed(p,q.get("action"))){lane149.remove(actor);reply(p,id,Map.of("result","DENIED"));return;}
   String cache=actor+"/"+q.getOrDefault("ticket153","")+"/"+id;
   try{boolean first=com.fixmer.mared.technology.permissions.MaopServer113.verifyRequest153(p,q);var previous=o.signedAnswers153.get(cache);if(previous!=null){lane149.remove(actor);reply(p,id,previous);return;}if(!first){lane149.remove(actor);reply(p,id,Map.of("result","UNKNOWN"));return;}}
   catch(Exception invalid){lane149.remove(actor);reply(p,id,Map.of("result","DENIED"));return;}
   com.fixmer.mared.technology.server.remote.ServerAdmin75.receive153(p,q,answer->{if("BUSY".equals(answer.get("result")))com.fixmer.mared.technology.permissions.MaopServer113.rejected153(p,id);else cache153(o,cache,answer);lane149.remove(actor);if(current(p,s))reply(p,id,answer);});return;
  }
  String device153=com.fixmer.mared.technology.permissions.MaopServer113.fingerprint153(p);
  boolean test152=q.get("op").startsWith("TEST_");
  if(test152&&(!s.isDedicatedServer()||!com.fixmer.mared.technology.permissions.MaopServer113.authenticated153(p)||!com.fixmer.mared.technology.permissions.MaopServer113.remoteReady(s)||!com.fixmer.mared.technology.permissions.MaopServer113.allowed(p,"STAGE")||!com.fixmer.mared.technology.permissions.MaopServer113.allowed(p,"RESTART")||!com.fixmer.mared.technology.permissions.MaopServer113.allowed(p,"COMMIT"))){lane149.remove(actor);reply(p,id,Map.of("result","DENIED"));return;}

  String signed153=!s.usesAuthentication()&&test152?actor+"/"+q.getOrDefault("ticket153","")+"/"+id:"";
  if(!signed153.isEmpty()){try{boolean first=com.fixmer.mared.technology.permissions.MaopServer113.verifyRequest153(p,q);var previous=o.signedAnswers153.get(signed153);if(previous!=null){lane149.remove(actor);reply(p,id,previous);return;}if(!first){lane149.remove(actor);reply(p,id,Map.of("result","UNKNOWN"));return;}}catch(Exception invalid){lane149.remove(actor);reply(p,id,Map.of("result","DENIED"));return;}}
  try{o.io.execute(()->{Map<String,String> result;List<WorkspaceHub122.Event130> notifications=List.of();try{Access135 access;
   if(WorkspaceHub122.creates135(q.get("op"))){var valid=new CompletableFuture<Access135>();s.execute(()->valid.complete(new Access135(!o.stopped&&captured149.active&&current(p,s),com.fixmer.mared.technology.permissions.MaopServer113.allowed(p,"WORKSPACE_CREATE"))));access=valid.get(3,TimeUnit.SECONDS);}
   else access=new Access135(!o.stopped&&captured149.active,mayCreate149);
   if(!access.connected()||WorkspaceHub122.creates135(q.get("op"))&&!access.mayCreate())throw new SecurityException("DENIED");if(test152){
    Path managed=Path.of(Objects.requireNonNull(System.getenv("GENESIS_DEDICATED74_ROOT"),"REMOTE152_NOT_MANAGED"));var admin=com.fixmer.genesis.technology.server.remote.DedicatedAdmin75.open(managed);
    if(!admin.isInPlace104())throw new java.io.IOException("REMOTE152_FOLDER_OWNER_REQUIRED");
    Path server=admin.root.getParent().getParent();if(o.tests152==null)o.tests152=new com.fixmer.genesis.technology.server.remote.RemoteTest152(admin.root.resolve("remote-tests152"),com.fixmer.genesis.technology.server.remote.RemoteTest152.server(server),System::nanoTime);
    var response=new TreeMap<>(o.tests152.execute(actor,q.get("op"),q,device153));response.put("result","OK");result=Map.copyOf(response);
   }else{if(o.hub==null)o.hub=new WorkspaceHub122(o.root);if(q.get("op").equals("IMPORT")){UUID legacy=UUID.fromString(q.get("project"));o.hub.checkImport(actor,legacy);result=o.hub.importLegacy(actor,com.fixmer.mared.technology.workspace.WorkspaceServer112.freeze122(p,s,legacy).get(8,TimeUnit.SECONDS));}else result=o.hub.execute(actor,access.mayCreate(),label,q);}if(!test152&&"OK".equals(result.get("result")))try{notifications=o.hub.events130(actor,q.get("project"),q.get("op"),q.getOrDefault("path",""));}catch(Exception pushFailure){Mared.LOGGER.warn("[Workspace130] Push fallback to polling",pushFailure);}}catch(Exception e){while((e instanceof ExecutionException||e instanceof CompletionException)&&e.getCause() instanceof Exception cause)e=cause;String code=e.getMessage();if(e instanceof SecurityException)code="DENIED";else if(code!=null&&code.startsWith("REMOTE152_")){}else if(e instanceof IllegalArgumentException)code=code!=null&&Set.of("COMMANDS_NO_BUILD","MODEL_PATH147","MODEL_OFFSET147","MODEL_LIMIT147","ALREADY_MEMBER","TEXT_LIMIT","EXISTS_OR_LIMIT","MISSING","NOT_TEXT").contains(code)?code:"INVALID";else if(code==null||!Set.of("MODEL_CONFLICT147","MODEL_BUSY147","MODEL_HASH147","MODEL_FORMAT147","MODEL_LIMIT147","CONFLICT","LIMIT","TEXT_LIMIT","DOCUMENT_LIMIT","LEASE","MISSING","NOT_TEXT","EXISTS_OR_LIMIT","REVIEW_REQUIRED","STALE_RELEASE","STALE_APPROVAL","NOT_APPROVED","DENIED","DELETE_REVIEW_REQUIRED","REQUEST_REUSED","EXPORT_RESERVED_PATH","EXPORT_CHANGED","IMPORT126_PACKET_LIMIT","FORMAT").contains(code)){Mared.LOGGER.warn("[Workspace122] {} failed",q.get("op"),e);code="IO_ERROR";}result=Map.of("result",code);}Map<String,String> answer=result;var pushes=notifications;s.execute(()->{if(!signed153.isEmpty()){if("BUSY".equals(answer.get("result")))com.fixmer.mared.technology.permissions.MaopServer113.rejected153(p,id);else cache153(o,signed153,answer);}lane149.remove(actor);if(!o.stopped&&owners.get(s)==o&&current(p,s)&&com.fixmer.mared.technology.permissions.MaopServer113.authenticated153(p)){withRoster(p,s,id,q.get("op"),answer);}if(!o.stopped&&owners.get(s)==o)push130(s,pushes);});});}catch(RejectedExecutionException e){lane149.remove(actor);if(!signed153.isEmpty())com.fixmer.mared.technology.permissions.MaopServer113.rejected153(p,id);reply(p,id,Map.of("result","BUSY"));}
 }
 private static final Set<String> ROSTER_REPLIES=Set.of("VIEW","RIGHTS131","MEMBER","INVITE131","CANCEL_INVITE131");
 private static void withRoster(ServerPlayer player,MinecraftServer server,String request,String operation,Map<String,String> answer){
  if(!ROSTER_REPLIES.contains(operation)||!answer.containsKey("members")||answer.size()>=WorkspaceCodec122.MAX_FIELDS-1
      ||!Arrays.asList(answer.getOrDefault("panels131","").split(",")).contains("MEMBERS")){
   reply(player,request,answer);
   return;
  }
  var online=new StringBuilder();
  for(ServerPlayer peer:server.getPlayerList().getPlayers()){
   String name=peer.getName().getString();
   if(name.matches("[A-Za-z0-9_]{1,16}"))online.append(peer.getUUID()).append('|').append(name).append('\n');
   if(online.length()>32000)break;
  }
  var enriched=new TreeMap<>(answer);
  enriched.put("online",online.toString());
  reply(player,request,enriched);
 }
 private static void flush154(Owner owner){
  if(owner.stopped)return;var hub=owner.hub;if(hub==null)return;
  try{var events=hub.flushPointers154();if(!events.isEmpty())owner.server154.execute(()->{if(!owner.stopped&&owners.get(owner.server154)==owner)push130(owner.server154,events);});}
  catch(Exception stale){Mared.LOGGER.debug("[Workspace154] Deferred pointer push skipped",stale);}
 }
 private static void stream154(ServerPlayer player,MinecraftServer server,Owner owner,Map<String,String> request){
  UUID actor=player.getUUID();if(owner.hub==null||!owner.pointerRates149.computeIfAbsent(actor,k->new Rate(24,20)).take())return;
  var session=owner.sessions149.get(actor);if(session==null||session.player!=player){if(session!=null)session.active=false;session=new Session149(player);owner.sessions149.put(actor,session);}
  owner.mice154.offer(actor,new Mouse154(server,player,session,player.getName().getString(),request));
 }
 private static void pointer154(Owner owner,Mouse154 value){
  if(owner.stopped||!value.session.active)return;var hub=owner.hub;if(hub==null)return;
  try{
   UUID actor=value.player.getUUID();hub.execute(actor,false,value.label,value.request);
   var events=hub.events130(actor,value.request.get("project"),"POINTER149",value.request.get("path"));
   if(!events.isEmpty())value.server.execute(()->{if(!owner.stopped&&owners.get(value.server)==owner&&value.session.active&&current(value.player,value.server))push130(value.server,events);});
  }catch(java.io.IOException|IllegalArgumentException|SecurityException stale){/* Invalid or revoked transient state expires; never retry old positions. */}
 }
 private static void cache153(Owner owner,String key,Map<String,String> answer){owner.signedAnswers153.put(key,Map.copyOf(answer));while(owner.signedAnswers153.size()>256)owner.signedAnswers153.remove(owner.signedAnswers153.keySet().iterator().next());}
 private static void push130(MinecraftServer server,List<WorkspaceHub122.Event130> events){
  for(var event:events){ServerPlayer player=server.getPlayerList().getPlayer(event.recipient());if(player==null||!current(player,server)||!com.fixmer.mared.technology.permissions.MaopServer113.authenticated153(player)||!net.neoforged.neoforge.network.registration.NetworkRegistry.hasChannel((net.neoforged.neoforge.common.extensions.ICommonPacketListener)(Object)player.connection,WorkspacePayloads122.Response.TYPE.id()))continue;
   try{PacketDistributor.sendToPlayer(player,new WorkspacePayloads122.Response(WorkspaceCodec122.encode(event.data(),WorkspaceCodec122.RESPONSE)));}catch(Exception failure){Mared.LOGGER.warn("[Workspace130] Push delivery failed",failure);}
  }
 }
 @SubscribeEvent public static void logout130(net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerLoggedOutEvent event){
  if(!(event.getEntity() instanceof ServerPlayer player))return;MinecraftServer server=player.getServer();Owner owner=owners.get(server);if(owner==null||owner.stopped)return;UUID actor=player.getUUID();var actual154=owner.sessions149.get(actor);if(actual154!=null&&actual154.player!=player)return;owner.mice154.remove(actor);owner.rates.remove(actor);owner.authRates153.remove(actor);owner.pointerRates149.remove(actor);owner.caretRates151.remove(actor);var session149=owner.sessions149.remove(actor);if(session149!=null)session149.active=false;
  try{owner.io.execute(()->{if(owner.hub==null||owner.stopped)return;try{var events=owner.hub.disconnect130(actor);server.execute(()->{if(!owner.stopped&&owners.get(server)==owner)push130(server,events);});}catch(Exception failure){Mared.LOGGER.warn("[Workspace130] Disconnect cleanup failed",failure);}});}catch(RejectedExecutionException ignored){}
 }
 @SubscribeEvent public static void stop(ServerStoppedEvent e){Owner o=owners.remove(e.getServer());if(o==null)return;o.stopped=true;o.mice154.close();o.transient154.shutdownNow();for(var session149:o.sessions149.values())session149.active=false;o.sessions149.clear();o.io.getQueue().clear();try{o.io.execute(()->{if(o.hub!=null)try{o.hub.close();}catch(Exception ex){Mared.LOGGER.warn("[Workspace122] Close failed",ex);}});}finally{o.io.shutdown();}}
}
