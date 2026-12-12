package com.fixmer.genesis.technology.workspace.live122;
import com.fixmer.genesis.technology.workspace.collaboration121.*;import com.fixmer.genesis.technology.server.firstlaunch.*;import java.io.*;import java.nio.file.*;import java.nio.charset.StandardCharsets;import java.security.SecureRandom;import java.util.*;import static com.fixmer.genesis.technology.workspace.collaboration121.WorkspacePolicy121.*;
/** Single serialized IO owner. Actor and display name MUST be supplied by current server context. */
public final class WorkspaceHub122 implements AutoCloseable {
 private final WorkspaceModels147 models147=new WorkspaceModels147();private final Path root;private final java.util.function.LongSupplier watchClock130;private final byte[] key;private final String storeFingerprint;private final Map<UUID,Room> rooms=new HashMap<>();private boolean closed;private final LinkedHashMap<UUID,List<Event130>> removedEvents135=new LinkedHashMap<>();private WorkspaceInvitations131 social131;private final Map<UUID,String> names131=new HashMap<>();
 private record Join131(UUID actor,UUID project,Map<String,WorkspaceRelease121.File> files,long expires){}private final Map<UUID,Join131> joins131=new HashMap<>();
 private static final Map<String,Set<String>> FIELDS=Map.ofEntries(Map.entry("ADMIN153",Set.of("action","label")),Map.entry("AUTH_STATUS153",Set.of()),Map.entry("AUTH_HELLO153",Set.of("public")),Map.entry("AUTH_PROVE153",Set.of("ticket","proof")),Map.entry("TEST_BEGIN152",Set.of("hash","size")),Map.entry("TEST_PUT152",Set.of("token","offset","chunk")),Map.entry("TEST_REVIEW152",Set.of("token")),Map.entry("TEST_APPLY152",Set.of("token")),Map.entry("TEST_CANCEL152",Set.of("token")),Map.entry("APPEARANCE152",Set.of("color")),Map.entry("CARET151",Set.of("path","anchor","selection","color","sequence","session","editing","epoch151")),Map.entry("POINTER149",Set.of("path","mouse148","dx148","dy148","color","sequence","session")),Map.entry("MODEL_WATCH147",Set.of("path")),Map.entry("MODEL_STAT147",Set.of("path")),Map.entry("MODEL_OPEN147",Set.of("path")),Map.entry("MODEL_GET147",Set.of("path","token","offset")),Map.entry("MODEL_BEGIN147",Set.of("path","expected","hash","size")),Map.entry("MODEL_PUT147",Set.of("path","token","offset","chunk")),Map.entry("MODEL_COMMIT147",Set.of("path","token")),Map.entry("PUBLISH_CHECK131",Set.of("hash")),Map.entry("INBOX131",Set.of()),Map.entry("DISCOVER131",Set.of()),Map.entry("OFFER131",Set.of("offer")),Map.entry("ACCEPT131",Set.of("offer")),Map.entry("DECLINE131",Set.of("offer")),Map.entry("REQUEST_JOIN131",Set.of()),Map.entry("INVITE131",Set.of("target","role","prefix","deny","hidden")),Map.entry("CANCEL_INVITE131",Set.of("target")),Map.entry("RIGHTS131",Set.of("target")),Map.entry("HLOG131",Set.of("query","author","action","before")),Map.entry("JOIN_MANIFEST131",Set.of()),Map.entry("JOIN_CHUNK131",Set.of("token","path","offset")),Map.entry("CREATE_COMMAND133",Set.of("source","data")),Map.entry("CREATE_SCRIPT",Set.of("source","data")),Map.entry("SOURCE_BASE132",Set.of()),Map.entry("SOURCE_PULL",Set.of()),Map.entry("REMOVE_WORKSPACE",Set.of("rev")),Map.entry("HISTORY_DIFF",Set.of("path","history")),Map.entry("IMPORT",Set.of()),Map.entry("LIST",Set.of()),Map.entry("CREATE",Set.of("text")),Map.entry("VIEW",Set.of()),Map.entry("SYNC",Set.of("path")),Map.entry("OPEN",Set.of("path")),Map.entry("LEASE",Set.of("path")),Map.entry("POLL",Set.of("path","anchor","selection","color","sequence","session")),Map.entry("EDIT",Set.of("path","batch","lease")),Map.entry("NEW",Set.of("path","rev")),Map.entry("MEMBER",Set.of("target","role","prefix","deny","hidden","rev")),Map.entry("PREVIEW",Set.of("paths","rev")),Map.entry("APPROVE",Set.of("hash","rev")),Map.entry("DELETE_REVIEW",Set.of("path","rev")),Map.entry("DELETE",Set.of("path","ticket","rev")),Map.entry("RENAME",Set.of("path","target","rev")),Map.entry("RESTORE",Set.of("path","history","rev")),Map.entry("COMPACT",Set.of("path","rev")),Map.entry("HISTORY_FILES",Set.of()),Map.entry("HISTORY",Set.of("path")),Map.entry("TEMPLATE126",Set.of("id","rev")),Map.entry("IMPORT_TEXT126",Set.of("data","rev")),Map.entry("SEARCH126",Set.of("query","matchCase")),Map.entry("CHANGE126",Set.of("path")),Map.entry("BUILD_SOURCE",Set.of()),Map.entry("BUILD_CHUNK",Set.of("hash","path","offset")),Map.entry("EXPORT",Set.of()),Map.entry("LEAVE",Set.of()));
 private record ModelView147(String path,long time){}
 private record PointerSequence149(UUID session,long sequence){}
 private record Delta175(String path,String epoch,long base,long revision,UUID actor,String batch){}
 private static final class Room {Delta175 delta175;final Set<UUID> deltaActors175=new HashSet<>();final String pointerEpoch175=UUID.randomUUID().toString();long pointerSerial175;final Map<UUID,PointerSequence149> caretSequence151=new HashMap<>();final Map<UUID,PointerSequence149> pointerSequence149=new HashMap<>();final Set<UUID> pointerDirty149=new LinkedHashSet<>();final LinkedHashSet<UUID> leftPresence=new LinkedHashSet<>();long pointerPush149;boolean pushed149;final Map<UUID,ModelView147> models147=new HashMap<>();final UUID id,owner;final String title;String sourceHash="",sourceId132="",mode133="SCRIPTS",direction147="mods";final WorkspaceEngine121 engine;final WorkspacePresence121 presence=new WorkspacePresence121(()->System.nanoTime()/1_000_000,5000);final Map<UUID,UUID> sessions=new HashMap<>();final Map<UUID,LinkedHashMap<String,Long>> watchers130=new HashMap<>();final Map<String,WorkspaceRelease121.Snapshot> previews=new LinkedHashMap<>();Room(UUID id,UUID owner,String title,WorkspaceEngine121 engine){this.id=id;this.owner=owner;this.title=title;this.engine=engine;}}
 public WorkspaceHub122(Path root)throws IOException{this(root,System::nanoTime);}public WorkspaceHub122(Path root,java.util.function.LongSupplier watchClock130)throws IOException{this.watchClock130=Objects.requireNonNull(watchClock130);this.root=FirstLaunchFiles.safe(root);Files.createDirectories(this.root);FirstLaunchFiles.privateMode(this.root);Path secret=this.root.resolve("leases122.key");if(!Files.exists(secret)){byte[] k=new byte[32];new SecureRandom().nextBytes(k);FirstLaunchFiles.write(secret,k,false);}key=FirstLaunchFiles.read(secret,32);if(key.length!=32)throw new IOException("KEY");storeFingerprint=WorkspaceRelease121.sha(key);Path names=root.resolve("players131");try{if(Files.exists(names))for(String row:WorkspaceCodec122.decode(FirstLaunchFiles.read(names,65536),65536).getOrDefault("players","").lines().toList()){String[] p=row.split("\\|",2);if(p.length==2)names131.put(uuid(p[0]),p[1]);}}catch(IOException|IllegalArgumentException cacheError){names131.clear();}}
 private static UUID uuid(String s){if(s==null)throw new IllegalArgumentException("UUID");UUID u=UUID.fromString(s);if(!u.toString().equals(s)||u.equals(new UUID(0,0)))throw new IllegalArgumentException("UUID");return u;}
 private static long num(String s){if(s==null||!s.matches("0|[1-9][0-9]{0,18}"))throw new IllegalArgumentException("NUMBER");return Long.parseLong(s);}
 public static void request(Map<String,String> q){uuid(q.get("request"));String operation=q.get("op");var expected=FIELDS.get(operation);if(expected==null)throw new IllegalArgumentException("OP");var keys=new HashSet<>(expected);
  if ("AUTH_HELLO153".equals(operation) && q.containsKey("transfer153")) {
   keys.add("transfer153");
   if (q.get("transfer153").length()!=60) throw new IllegalArgumentException("FIELDS");
  }
  if ("AUTH_STATUS153".equals(operation) && q.containsKey("rolloutProof")) {
   keys.add("rolloutProof");
   if (!"true".equals(q.get("rolloutProof"))) throw new IllegalArgumentException("FIELDS");
  }
  if (("MEMBER".equals(operation) || "INVITE131".equals(operation)) && q.containsKey("policy135")) {
   keys.add("policy135");
   if ("NONE".equals(q.get("role")) || !WorkspaceInvitations131.rights(q).role().name().equals(q.get("role")))
    throw new IllegalArgumentException("RIGHTS");
  }
  if ("MEMBER".equals(operation) && q.containsKey("memberRev")) {
   keys.add("memberRev");
   num(q.get("memberRev"));
  }
  if(q.get("op").equals("HISTORY")&&q.containsKey("before")){keys.add("before");num(q.get("before"));}if(Set.of("CREATE_SCRIPT","CREATE_COMMAND133").contains(q.get("op"))&&q.containsKey("direction147")){keys.add("direction147");if(!Arrays.stream(com.fixmer.genesis.technology.creation.CreationCatalog145.Direction.values()).anyMatch(direction->direction.id().equals(q.get("direction147"))))throw new IllegalArgumentException("FIELDS");}if(Set.of("OPEN","SYNC","POLL","EDIT").contains(q.get("op"))&&q.containsKey("delta175")){keys.add("delta175");if(!"true".equals(q.get("delta175")))throw new IllegalArgumentException("FIELDS");}keys.addAll(Set.of("op","project","request"));if(q.get("op").equals("POINTER149")&&q.containsKey("stream154")){keys.add("stream154");if(!q.get("stream154").equals("true"))throw new IllegalArgumentException("FIELDS");}if(q.get("op").equals("POLL")&&q.containsKey("editing")){keys.add("editing");if(!Set.of("true","false").contains(q.get("editing")))throw new IllegalArgumentException("FIELDS");}if(Set.of("POLL","SYNC","EDIT").contains(q.get("op"))&&q.containsKey("known148")){keys.addAll(Set.of("known148","epoch148"));num(q.get("known148"));uuid(q.get("epoch148"));}if(q.get("op").equals("POLL")&&q.containsKey("mouse148")){keys.addAll(Set.of("mouse148","dx148","dy148"));}if(q.get("op").equals("EDIT")&&q.containsKey("compact148")){keys.add("compact148");if(!q.get("compact148").equals("true"))throw new IllegalArgumentException("FIELDS");}if(Set.of("MODEL_OPEN147","MODEL_BEGIN147").contains(q.get("op"))&&q.containsKey("encoding149")){keys.add("encoding149");if(!Set.of("raw","zlib").contains(q.get("encoding149")))throw new IllegalArgumentException("FIELDS");if(q.get("op").equals("MODEL_BEGIN147")){keys.add("rawSize149");num(q.get("rawSize149"));}}if((q.get("op").startsWith("TEST_")||q.get("op").equals("ADMIN153"))&&q.containsKey("proof153")){keys.addAll(Set.of("proof153","ticket153","counter153"));uuid(q.get("ticket153"));num(q.get("counter153"));if(q.get("proof153").length()>128)throw new IllegalArgumentException("FIELDS");}if(q.get("op").equals("TEST_APPLY152")&&q.containsKey("hash153"))keys.addAll(Set.of("hash153","target153","generation153"));if(!keys.equals(q.keySet()))throw new IllegalArgumentException("FIELDS");if(Set.of("ADMIN153","AUTH_STATUS153","AUTH_HELLO153","AUTH_PROVE153","TEST_BEGIN152","TEST_PUT152","TEST_REVIEW152","TEST_APPLY152","TEST_CANCEL152","APPEARANCE152","LIST","CREATE","CREATE_SCRIPT","CREATE_COMMAND133","INBOX131","DISCOVER131","OFFER131","ACCEPT131","DECLINE131").contains(q.get("op"))){if(!q.get("project").isEmpty())throw new IllegalArgumentException("PROJECT");}else uuid(q.get("project"));}
 public static boolean creates135(String op){return Set.of("CREATE","CREATE_SCRIPT","CREATE_COMMAND133").contains(op);}
 private Path directory(UUID project)throws IOException{return FirstLaunchFiles.safe(root.resolve(project.toString()));}
 private Room room(UUID id)throws IOException{
  Room cached=rooms.get(id);if(cached!=null)return cached;if(rooms.size()>=32)throw new IOException("LIMIT");
  Path dir=directory(id);var meta=WorkspaceCodec122.decode(FirstLaunchFiles.read(dir.resolve("meta122"),4096),4096);
  if(!meta.keySet().equals(Set.of("project","owner","title"))||!id.toString().equals(meta.get("project")))throw new IOException("CORRUPT");
  UUID owner=uuid(meta.get("owner"));var engine=new WorkspaceEngine121(dir.resolve("journal122"),id,owner);
  try{
   var room=new Room(id,owner,meta.get("title"),engine);Path source=dir.resolve("source129");
   if(Files.exists(source)){
    var binding=WorkspaceCodec122.decode(FirstLaunchFiles.read(source,32700),32700);String data=binding.get("data");if(data==null)throw new IOException("SOURCE_BINDING_MISSING");
    room.sourceHash=WorkspaceRelease121.sha(data.getBytes(StandardCharsets.UTF_8));room.sourceId132=binding.getOrDefault("source","");room.mode133=binding.getOrDefault("mode133","SCRIPTS");room.direction147=binding.getOrDefault("direction147",room.mode133.equals("COMMANDS")?"maps":"mods");
    if(!Set.of("SCRIPTS","COMMANDS").contains(room.mode133))throw new IOException("CORRUPT");
   }
   rooms.put(id,room);return room;
  }catch(IOException|RuntimeException failure){try{engine.close();}catch(IOException cleanup){failure.addSuppressed(cleanup);}throw failure;}
 }
 private List<UUID> projects()throws IOException{var ids=new ArrayList<UUID>();try(var stream=Files.list(root)){for(Path p:stream.toList())if(p.getFileName().toString().matches("[a-f0-9-]{36}")){FirstLaunchFiles.safe(p);if(Files.isRegularFile(p.resolve("meta122"),LinkOption.NOFOLLOW_LINKS)){ids.add(uuid(p.getFileName().toString()));if(ids.size()>32)throw new IOException("LIMIT");}}}ids.sort(Comparator.comparing(UUID::toString));return ids;}
 private WorkspacePolicy121 policy(Room r){return WorkspacePolicy121.restore(r.engine.policy());}
 private void member(Room r,UUID actor){if(!r.engine.policy().members().containsKey(actor))throw new SecurityException("DENIED");}
 private boolean modelVisible147(Room room,UUID actor,String path){return modelVisible147(policy(room),actor,path);}
 private boolean modelVisible147(WorkspacePolicy121 access,UUID actor,String path){return !com.fixmer.genesis.technology.creation.BlockbenchDocument146.validPath(path)||access.panel(actor,Panel.ASSETS,path);}
 private WorkspaceProfiles152 profiles152;private WorkspaceProfiles152 profiles152(){if(profiles152==null)profiles152=new WorkspaceProfiles152(root.resolve("profiles152"));return profiles152;}
 private int color152(UUID actor){try{return profiles152().color(actor);}catch(IOException error){return WorkspaceProfiles152.fallback(actor);}}
 private Map<String,String> view(Room room,UUID actor){
  var membership=room.engine.policy();
  var member=membership.members().get(actor);
  if(member==null)throw new SecurityException("DENIED");
  var access=WorkspacePolicy121.restore(membership);
  var visible=room.engine.catalog(actor);
  var data=new TreeMap<String,String>();
  addReplyMetadata(room,actor,data);
  data.put("title",room.title);
  data.put("owner",room.owner.toString());
  data.put("scriptHash129",room.sourceHash);
  data.put("source132",room.sourceId132);
  data.put("mode133",room.mode133);
  data.put("direction147",room.direction147);
  data.put("role",member.role().name());
  for(String feature:List.of("models147","sync123","sync148","pointer149","pointerStream154","caret151",
      "appearance152","compression149","history124","tools126","delta175")){
   data.put(feature,"true");
  }
  data.put("build125",Boolean.toString(!"COMMANDS".equals(room.mode133)));
  data.put("colorSaved152",Boolean.toString(profiles152().saved(actor)));
  data.put("color152",Integer.toString(color152(actor)));

  var rows=new StringBuilder();
  var selectable=new StringJoiner("\n");
  boolean canSelect=false,canPublish=false;
  for(var file:visible){
   String path=file.path();
   boolean select=access.allows(actor,Capability.SELECT_FILES,path);
   canSelect|=select;
   canPublish|=access.allows(actor,Capability.PUBLISH,path);
   if(!access.panel(actor,Panel.CODE,path)||!modelVisible147(access,actor,path))continue;
   if(select)selectable.add(path);
   boolean text=file.text();
   if(!text&&!access.panel(actor,Panel.ASSETS,path))continue;
   rows.append(path).append('|').append(text?"TEXT":"ASSET").append('|').append(file.hash()).append('\n');
  }
  data.put("files",rows.toString());
  var changes = room.engine.changes(actor);
  for (var change : changes) {
   String path = change.path();
   if (change.kind().equals("DELETED") && access.panel(actor,Panel.CODE,path)
           && access.panel(actor,Panel.RELEASES,path) && modelVisible147(access,actor,path)
           && access.allows(actor,Capability.SELECT_FILES,path)) {
    canSelect = true;
    selectable.add(path);
   }
  }
  data.put("canSelect131",Boolean.toString(canSelect));
  data.put("canPublish131",Boolean.toString(canPublish));
  data.put("selectable131",selectable.toString());
  data.put("panels131",String.join(",",Arrays.stream(Panel.values()).filter(p->access.panel(actor,p)).map(Enum::name).toList()));
  boolean showMembers=access.panel(actor,Panel.MEMBERS);
  data.put("members",showMembers?String.join("\n",membership.members().entrySet().stream()
      .sorted(Map.Entry.comparingByKey()).map(e->e.getKey()+"|"+e.getValue().role()).toList()):"");
  data.put("memberNames131",showMembers?String.join("\n",membership.members().keySet().stream()
      .map(id->id+"|"+names131.getOrDefault(id,id.toString())).toList()):"");
  if(room.owner.equals(actor)){
   try{
    data.put("pending131",String.join("\n",socialStore131().project(room.id).stream()
        .filter(o->o.kind()==WorkspaceInvitations131.Kind.INVITE).map(o->o.target()+"|"+o.rights().role()).toList()));
   }catch(IOException|IllegalArgumentException failure){data.put("pending131","");data.put("socialStatus131","IO_ERROR");}
  }
  room.models147.values().removeIf(model->System.nanoTime()-model.time>6_000_000_000L);
  var modelPeers=new StringJoiner("\n");
  var modelColors=new StringJoiner("\n");
  for(var observer:room.models147.entrySet()){
   UUID peer=observer.getKey();String path=observer.getValue().path;
   if(!membership.members().containsKey(peer)||!access.allows(peer,Capability.READ,path)
       ||!access.allows(actor,Capability.READ,path)||!access.panel(actor,Panel.CODE,path)||!access.panel(actor,Panel.ASSETS,path))continue;
   String row=peer+"|"+names131.getOrDefault(peer,peer.toString())+"|"+path;
   modelPeers.add(row);
   modelColors.add(row+"|"+color152(peer));
  }
  data.put("modelPeers147",modelPeers.toString());
  data.put("modelPeers152",modelColors.toString());
  data.put("changes",String.join("\n",changes.stream().filter(c->access.panel(actor,Panel.CODE,c.path()))
      .map(c->c.path()+"|"+c.kind()).toList()));
  return data;
 }
 private void addReplyMetadata(Room room,UUID actor,Map<String,String> data){
  data.put("result","OK");
  data.put("actor",actor.toString());
  data.put("store",storeFingerprint);
  data.put("project",room.id.toString());
  data.put("revision",Long.toString(room.engine.revision()));
 }
 private void document(Room r,UUID actor,String path,Map<String,String> out)throws IOException{
  encodeDocument(r,actor,path,out,null);
 }
 private String encodeDocument(Room r,UUID actor,String path,Map<String,String> out,String sharedSnapshot)throws IOException{
  var access=policy(r);
  if(!access.panel(actor,Panel.CODE,path))throw new SecurityException("DENIED");
  out.put("epoch",r.engine.epoch(actor,path).toString()); // Also checks this viewer's READ permission.
  String snapshot=sharedSnapshot==null?WorkspaceCodec122.document(r.engine.document(actor,path)):sharedSnapshot;
  out.put("path",path);out.put("document",snapshot);
  out.put("editable",Boolean.toString(access.allows(actor,Capability.EDIT,path)));
  out.put("peers",peers130(r,actor));
  if(!r.pointerSequence149.containsKey(actor))out.put("pointers148",pointers148.visible(r.id,access,actor));
  out.put("canErase131",Boolean.toString(access.allows(actor,Capability.ERASE_CODE,path)));
  return snapshot;
 }
 private final WorkspacePointers148 pointers148=new WorkspacePointers148(System::nanoTime);
 private void document148(Room r,UUID actor,String path,Map<String,String> q,Map<String,String> out)throws IOException{
  policy(r).require(actor,Capability.READ,path);if(!policy(r).panel(actor,Panel.CODE,path))throw new SecurityException("DENIED");
  var snapshot=r.engine.document(actor,path);String epoch=r.engine.epoch(actor,path).toString();
  if(q.containsKey("known148")&&epoch.equals(q.get("epoch148"))&&snapshot.revision()==num(q.get("known148"))){
   out.put("epoch",epoch);out.put("unchanged148","true");out.put("editable",Boolean.toString(policy(r).allows(actor,Capability.EDIT,path)));out.put("canErase131",Boolean.toString(policy(r).allows(actor,Capability.ERASE_CODE,path)));out.put("peers",peers130(r,actor));if(!r.pointerSequence149.containsKey(actor))out.put("pointers148",pointers148.visible(r.id,policy(r),actor));
  }else document(r,actor,path,out);
 }
 private void editDocument(Room room, UUID actor, String path, Map<String,String> request,
                           Map<String,String> answer) throws IOException {
  room.delta175=null;
  policy(room).require(actor, Capability.EDIT, path);
  String encodedBatch=request.get("batch");
  var batch=WorkspaceCodec122.batch(actor, encodedBatch);
  checkLease(room,actor,path,batch,request.get("lease"));
  long before=room.engine.document(actor,path).revision();
  String epoch=room.engine.epoch(actor,path).toString();
  String[] encodedDocument=new String[1];
  boolean changed=room.engine.edit(actor,path,batch,(text,snapshot)->{
   if(text.codePointCount(0,text.length())>16_384)throw new IOException("TEXT_LIMIT");
   encodedDocument[0]=WorkspaceCodec122.document(snapshot);
  });
  if(changed) {
   room.delta175=new Delta175(path,epoch,before,before+1,actor,encodedBatch);
   if("true".equals(request.get("delta175")) && epoch.equals(request.get("epoch148"))
       && Long.toString(before).equals(request.get("known148"))) {
    putDelta175(answer,room.delta175);
    answer.put("path",path);
    answer.put("epoch",epoch);
    return;
   }
  }
  encodeDocument(room,actor,path,answer,encodedDocument[0]);
 }
 private void lease(Room r,UUID actor,String path,Map<String,String> out)throws IOException{if(!policy(r).allows(actor,Capability.EDIT,path))return;var range=r.engine.reserve(actor,path,2048);out.put("first",Long.toString(range.first()));out.put("last",Long.toString(range.last()));out.put("lease",Base64.getEncoder().encodeToString(LocalApply67.sign(key,Map.of("schema","122","project",r.id.toString(),"actor",actor.toString(),"path",path,"epoch",r.engine.epoch(actor,path).toString(),"first",Long.toString(range.first()),"last",Long.toString(range.last())))));}
 private void checkLease(Room r,UUID actor,String path,CollaborativeDocument121.Batch batch,String token)throws IOException{if(token.length()>4096)throw new IOException("LEASE");Map<String,String> d;try{d=LocalApply67.verify(key,Base64.getDecoder().decode(token));}catch(IllegalArgumentException e){throw new IOException("LEASE",e);}if(!d.keySet().equals(Set.of("schema","project","actor","path","epoch","first","last"))||!"122".equals(d.get("schema"))||!r.id.toString().equals(d.get("project"))||!actor.toString().equals(d.get("actor"))||!path.equals(d.get("path"))||!r.engine.epoch(actor,path).toString().equals(d.get("epoch")))throw new IOException("LEASE");long first=num(d.get("first")),last=num(d.get("last"));for(var i:batch.inserts())if(i.id().clock()<first||i.id().clock()>last)throw new IOException("LEASE");}
 private void rememberPlayerName(UUID actor,String label) {
  if (!label.matches("[A-Za-z0-9_]{1,48}") || label.equals(names131.get(actor))) return;
  names131.put(actor,label);
  if (names131.size()>512) names131.remove(names131.keySet().iterator().next());
  String players=String.join("\n",names131.entrySet().stream().map(e->e.getKey()+"|"+e.getValue()).toList());
  try {
   FirstLaunchFiles.write(root.resolve("players131"),WorkspaceCodec122.encode(Map.of("players",players),65536),true);
  } catch (IOException failure) {
   WorkspaceFailure133.report(root.resolve("workspace-cache135.log"),failure);
  }
 }

 private Map<String,String> listProjects(UUID actor,boolean mayCreate)throws IOException {
  var projects=new ArrayList<String>();
  for (UUID id:projects()) {
   var room=room(id);
   if (room.engine.policy().members().containsKey(actor)) projects.add(id+"|"+room.title);
  }
  return Map.of("result","OK","actor",actor.toString(),"projects",String.join("\n",projects),
    "canCreate",Boolean.toString(mayCreate),"colorSaved152",Boolean.toString(profiles152().saved(actor)),
    "appearance152","true","color152",Integer.toString(color152(actor)));
 }

 private Map<String,String> createRoom(UUID actor,boolean mayCreate,Map<String,String> request)throws IOException {
  if (!mayCreate) throw new SecurityException("DENIED");
  UUID id=uuid(request.get("request"));
  String title=request.get("text");
  if (title.isBlank() || title.length()>64 || title.chars().anyMatch(c->Character.isISOControl(c)||c=='|'))
   throw new IllegalArgumentException("TITLE");
  Path directory=directory(id);
  Path metadata=directory.resolve("meta122");
  if (!Files.exists(metadata)) {
   if (projects().size()>=32) throw new IOException("LIMIT");
   Files.createDirectories(directory);
   try (var engine=new WorkspaceEngine121(directory.resolve("journal122"),id,actor)) {
    // The constructor initializes or validates the persisted engine.
   }
   FirstLaunchFiles.write(metadata,WorkspaceCodec122.encode(Map.of(
     "project",id.toString(),"owner",actor.toString(),"title",title),4096),false);
  }
  var room=room(id);
  if (!room.owner.equals(actor) || !room.title.equals(title)) throw new SecurityException("REQUEST_REUSED");
  return view(room,actor);
 }

 private static Panel requiredPanel(String operation) {
  return switch (operation) {
   case "MEMBER","RIGHTS131" -> Panel.MEMBERS;
   case "HLOG131","HISTORY_DIFF","HISTORY","HISTORY_FILES","RESTORE","COMPACT" -> Panel.HISTORY;
   case "PREVIEW","APPROVE","CHANGE126" -> Panel.RELEASES;
   case "PUBLISH_CHECK131","BUILD_SOURCE","BUILD_CHUNK","EXPORT" -> Panel.BUILD;
   default -> Panel.CODE;
  };
 }

 private void requirePanel(Room room,UUID actor,String operation,String path,WorkspacePolicy121 access) {
  if (!path.isEmpty() && !modelVisible147(room,actor,path)) throw new SecurityException("DENIED");
  if (operation.equals("VIEW") || operation.equals("LEAVE")) return;
  Panel panel=requiredPanel(operation);
  if (!(path.isEmpty()?access.panel(actor,panel):access.panel(actor,panel,path))) throw new SecurityException("DENIED");
  switch (operation) {
   case "HISTORY_DIFF","HISTORY","RESTORE","COMPACT","CHANGE126" -> {
    if (!access.panel(actor,Panel.CODE,path)) throw new SecurityException("DENIED");
   }
  }
 }

 private void updateCaret(Room r,UUID actor,String label,String path,Map<String,String> q,WorkspacePolicy121 access)throws IOException {
   if(r.leftPresence.contains(actor))throw new IllegalArgumentException("PRESENCE");
   access.require(actor,Capability.READ,path);
   if(!r.engine.epoch(actor,path).toString().equals(q.get("epoch151")))throw new IllegalArgumentException("STALE_EPOCH151");
   UUID session=uuid(q.get("session"));long seq=num(q.get("sequence"));if(seq==0||!Set.of("true","false").contains(q.get("editing")))throw new IllegalArgumentException("PRESENCE");
   var prior=r.caretSequence151.get(actor);
   if(prior==null||!prior.session.equals(session)||seq>prior.sequence){
    var anchor=WorkspaceCodec122.id(q.get("anchor"));var selected=WorkspaceCodec122.id(q.get("selection"));
    r.engine.position149(actor,path,anchor);r.engine.position149(actor,path,selected);
    if(!session.equals(r.sessions.get(actor)))r.presence.newSession(actor);
    r.presence.update(access,actor,path,label,Integer.parseInt(q.get("color")),anchor,selected,seq,Boolean.parseBoolean(q.get("editing")));
    r.sessions.put(actor,session);r.caretSequence151.put(actor,new PointerSequence149(session,seq));
   }
 }

 private void updatePointer(Room r,UUID actor,String label,String path,Map<String,String> q,WorkspacePolicy121 access)throws IOException {
   if(r.leftPresence.contains(actor))throw new IllegalArgumentException("PRESENCE");
   access.require(actor,Capability.READ,path);if(!access.panel(actor,Panel.CODE,path))throw new SecurityException("DENIED");
   UUID session=uuid(q.get("session"));long seq=num(q.get("sequence"));if(seq==0)throw new IllegalArgumentException("PRESENCE");
   var prior=r.pointerSequence149.get(actor);
   if(prior==null||!prior.session.equals(session)||seq>prior.sequence){
    String mouse=q.get("mouse148");int dx=Integer.parseInt(q.get("dx148")),dy=Integer.parseInt(q.get("dy148")),color=Integer.parseInt(q.get("color"));
    if(dx< -64||dx>64||dy<0||dy>16||color<0||color>0xffffff)throw new IllegalArgumentException("PRESENCE");
    if(mouse.isEmpty())pointers148.remove(r.id,actor);else{var anchor=WorkspaceCodec122.id(mouse);r.engine.position149(actor,path,anchor);pointers148.update(r.id,actor,path,label,color,anchor,dx,dy);}
    r.pointerSequence149.put(actor,new PointerSequence149(session,seq));r.pointerDirty149.add(actor);
   }
 }

 public synchronized Map<String,String> execute(UUID actor,boolean mayCreate,String label,Map<String,String> q)throws IOException {
  if (closed) throw new IOException("CLOSED");
  request(q);
  String op=q.get("op");
  boolean presence=op.equals("CARET151") || op.equals("POINTER149");
  if (!presence) rememberPlayerName(actor,label);
  if (op.equals("APPEARANCE152")) {
   int rgb=Integer.parseInt(q.get("color"));
   profiles152().save(actor,rgb);
   return Map.of("result","OK","actor",actor.toString(),"store",storeFingerprint,"appearance152","true",
     "colorSaved152","true","color152",Integer.toString(rgb));
  }
  if (op.endsWith("131") && !Set.of("HLOG131","RIGHTS131","JOIN_MANIFEST131","JOIN_CHUNK131","PUBLISH_CHECK131").contains(op))
   return social131(actor,label,q);
  switch (op) {
   case "LIST": return listProjects(actor,mayCreate);
   case "CREATE_SCRIPT","CREATE_COMMAND133": return createScript(actor,mayCreate,q);
   case "CREATE": return createRoom(actor,mayCreate,q);
  }

  var r=room(uuid(q.get("project")));
  member(r,actor);
  switch (op) {
   case "OPEN","SYNC","POLL" -> {
    if ("true".equals(q.get("delta175"))) r.deltaActors175.add(actor);
    else r.deltaActors175.remove(actor);
   }
  }
  String path=q.getOrDefault("path","");
  WorkspacePolicy121 access=policy(r);
  requirePanel(r,actor,op,path,access);
  if (presence) {
   if (op.equals("CARET151")) updateCaret(r,actor,label,path,q,access);
   else updatePointer(r,actor,label,path,q,access);
   watch130(r,actor,path);
   return Map.of("result","OK","actor",actor.toString(),"store",storeFingerprint,"project",r.id.toString());
  }
  var out=new TreeMap<String,String>();
  if(op.startsWith("MODEL_")&&op.endsWith("147")){
   out.putAll(models147.execute(op,r.id,r.engine,actor,q));
   if(op.equals("MODEL_WATCH147")){if(out.get("hash147").isEmpty())throw new IllegalArgumentException("MISSING");r.models147.put(actor,new ModelView147(path,System.nanoTime()));}
   if(!Set.of("MODEL_GET147","MODEL_PUT147","MODEL_BEGIN147","MODEL_STAT147","MODEL_WATCH147").contains(op))out.putAll(view(r,actor));
   else{out.put("result","OK");out.put("actor",actor.toString());out.put("store",storeFingerprint);out.put("project",r.id.toString());}
   out.put("path",path);return Map.copyOf(out);
  }
  if(op.equals("SOURCE_BASE132")){
   if(!r.owner.equals(actor))throw new SecurityException("DENIED");
   if(r.sourceId132.isEmpty())throw new IOException("SOURCE_BINDING_MISSING");
   var binding=WorkspaceCodec122.decode(FirstLaunchFiles.read(directory(r.id).resolve("source129"),32700),32700);
   return Map.of("result","OK","actor",actor.toString(),"store",storeFingerprint,"project",r.id.toString(),"source132",r.sourceId132,"data",binding.get("data"));
  }
  if(op.equals("SOURCE_PULL")){
   if(!r.owner.equals(actor))throw new SecurityException("DENIED");var texts=new TreeMap<String,String>();for(var f:r.engine.files(actor).values())if(!com.fixmer.genesis.technology.creation.BlockbenchDocument146.validPath(f.path()))texts.put(f.path(),text126(f));
   return Map.of("result","OK","actor",actor.toString(),"store",storeFingerprint,"project",r.id.toString(),"revision",Long.toString(r.engine.revision()),"data",texts.isEmpty()?"":WorkspaceProject126.pack(texts));
  }
  if(op.equals("REMOVE_WORKSPACE")){
   if(!r.owner.equals(actor))throw new SecurityException("DENIED");
   if(num(q.get("rev"))!=r.engine.revision())throw new IllegalStateException("CONFLICT");
   var revoked=new ArrayList<Event130>();for(UUID peer:r.engine.policy().members().keySet())if(!peer.equals(actor))revoked.add(new Event130(peer,Map.of("actor",peer.toString(),"store",storeFingerprint,"project",r.id.toString(),"event130","access","result","DENIED")));
   r.engine.close();rooms.remove(r.id);
   Path archive=FirstLaunchFiles.safe(root.resolve("removed129"));Files.createDirectories(archive);
   Files.move(directory(r.id),archive.resolve(r.id+"-"+UUID.randomUUID()),StandardCopyOption.ATOMIC_MOVE);
   if(removedEvents135.size()>=32)removedEvents135.remove(removedEvents135.keySet().iterator().next());removedEvents135.put(r.id,List.copyOf(revoked));
   try{socialStore131().removeProject(r.id);return Map.of("result","OK");}
   catch(IOException socialFailure){WorkspaceFailure133.report(root.resolve("workspace-cache135.log"),socialFailure);return Map.of("result","OK","socialStatus131","IO_ERROR");}
  }

  switch(op){
   case "PUBLISH_CHECK131"->{var source=buildSource(r,actor);for(String file:source.keySet())policy(r).require(actor,Capability.PUBLISH,file);String hash=r.engine.approvedHash(actor);if(!hash.equals(q.get("hash")))throw new IOException("STALE_RELEASE");out.put("sourceHash",hash);}

   case "RIGHTS131" -> {
    UUID target = uuid(q.get("target"));
    if (!r.owner.equals(actor) || target.equals(r.owner)) throw new SecurityException("DENIED");
    var rights = r.engine.policy().members().get(target);
    out.put("targetMember",Boolean.toString(rights!=null));
    if (rights==null) {
     var invitation = socialStore131().project(r.id).stream()
             .filter(o -> o.target().equals(target) && o.kind()==WorkspaceInvitations131.Kind.INVITE).findFirst();
     out.put("targetPending",Boolean.toString(invitation.isPresent()));
     rights = invitation.map(WorkspaceInvitations131.Offer::rights)
             .orElse(new Member(Role.DEVELOPER,Set.of(),Set.of(),List.of()));
    }
    out.putAll(WorkspaceInvitations131.fields(rights));
    out.put("targetRole131",rights.role().name());
   }
   case "HLOG131"->{var log=r.engine.historyLog131(actor,q.get("query"),q.get("author"),q.get("action"),num(q.get("before")));var visible147=log.rows().stream().filter(row->modelVisible147(r,actor,row.path())).toList();out.put("log131",String.join("\n",visible147.stream().map(e->e.revision()+"|"+e.actor()+"|"+e.action()+"|"+e.path()).toList()));out.put("before131",Long.toString(log.before()));out.put("historyNames131",String.join("\n",visible147.stream().map(e->e.actor()).distinct().map(id->id+"|"+names131.getOrDefault(id,id.toString())).toList()));}
   case "JOIN_MANIFEST131"->{var files=new TreeMap<>(r.engine.files(actor));files.entrySet().removeIf(e->!joinVisible131(r,actor,e.getKey()));if(files.isEmpty()){out.put("sourceFiles","");out.put("sourceHash","");break;}if(files.values().stream().mapToLong(f->f.bytes().length).sum()>WorkspaceSources125.MAX_BYTES)throw new IOException("LIMIT");joins131.values().removeIf(j->j.expires()<System.currentTimeMillis()||j.actor().equals(actor)&&j.project().equals(r.id));if(joins131.size()>=32)throw new IOException("LIMIT");UUID token=UUID.randomUUID();joins131.put(token,new Join131(actor,r.id,Map.copyOf(files),System.currentTimeMillis()+300_000));out.put("token131",token.toString());out.put("sourceHash",WorkspaceRelease121.digest(files));out.put("sourceFiles",WorkspaceSources125.manifest(files));}
   case "JOIN_CHUNK131"->{var join=joins131.get(uuid(q.get("token")));if(join==null||!join.actor().equals(actor)||!join.project().equals(r.id)||join.expires()<System.currentTimeMillis())throw new SecurityException("DENIED");policy(r).require(actor,Capability.READ,path);if(!joinVisible131(r,actor,path))throw new SecurityException("DENIED");var f=join.files().get(path);if(f==null)throw new IOException("MISSING");byte[] bytes=f.bytes();int offset=Math.toIntExact(num(q.get("offset")));if(offset>bytes.length||offset%WorkspaceSources125.CHUNK!=0)throw new IllegalArgumentException("OFFSET");out.put("chunk",Base64.getEncoder().encodeToString(Arrays.copyOfRange(bytes,offset,Math.min(bytes.length,offset+WorkspaceSources125.CHUNK))));}


   case "HISTORY_DIFF" -> {
    long revision = num(q.get("history"));
    var diff = r.engine.historyDiff129(actor,path,revision);
    boolean restore = (diff.before()!=null || diff.after()!=null) && policy(r).allows(actor,Capability.RESTORE,path);
    out.put("canRestore131",Boolean.toString(restore));
    if (restore) out.put("restoreVersion131",Long.toString(diff.after()==null?revision-1:revision));
    try {
     out.put("beforeText",text126(diff.before()));
     out.put("afterText",text126(diff.after()));
     out.put("text126","true");
    } catch(IOException binary) {
     out.put("beforeText","");
     out.put("afterText","");
     out.put("text126","false");
    }
   }

   case "TEMPLATE126","IMPORT_TEXT126"->{var texts=op.equals("TEMPLATE126")?WorkspaceProject126.template(q.get("id")):WorkspaceProject126.unpack(q.get("data"));for(String p:texts.keySet())if(!policy(r).panel(actor,Panel.CODE,p))throw new SecurityException("DENIED");r.engine.createTexts126(actor,num(q.get("rev")),texts);out.put("imported",Integer.toString(texts.size()));}
   case "SEARCH126"->{String query=q.get("query");if(query.isBlank()||query.length()>120||!Set.of("true","false").contains(q.get("matchCase")))throw new IllegalArgumentException("QUERY");boolean sensitive=Boolean.parseBoolean(q.get("matchCase"));String needle=sensitive?query:query.toLowerCase(Locale.ROOT);var hits=new ArrayList<String>();boolean more=false;search:for(var f:new TreeMap<>(r.engine.files(actor)).values()){if(!policy(r).panel(actor,Panel.CODE,f.path())||!modelVisible147(r,actor,f.path()))continue;String text;try{text=new CollaborativeDocument121(r.engine.document(actor,f.path())).text();}catch(IllegalArgumentException asset){continue;}String[] lines=text.split("\n",-1);for(int n=0;n<lines.length;n++){String line=lines[n];if(!(sensitive?line:line.toLowerCase(Locale.ROOT)).contains(needle))continue;if(hits.size()==100){more=true;break search;}String preview=line.replace('|',' ').replace('\r',' ').replace('\t',' ');hits.add(f.path()+"|"+(n+1)+"|"+preview.substring(0,Math.min(preview.length(),160)));}}out.put("hits",String.join("\n",hits));out.put("searchMore",Boolean.toString(more));}
   case "CHANGE126"->{policy(r).require(actor,Capability.VIEW_HISTORY,path);var before=r.engine.baseline(actor).get(path);var after=r.engine.files(actor).get(path);out.put("beforeExists",Boolean.toString(before!=null));out.put("afterExists",Boolean.toString(after!=null));out.put("beforeHash",before==null?"":WorkspaceRelease121.sha(before.bytes()));out.put("afterHash",after==null?"":WorkspaceRelease121.sha(after.bytes()));try{out.put("beforeText",text126(before));out.put("afterText",text126(after));out.put("text126","true");}catch(IOException binary){out.put("text126","false");out.remove("beforeText");out.remove("afterText");}}
   case "BUILD_SOURCE"->{var source=buildSource(r,actor);out.put("sourceHash",r.engine.approvedHash(actor));out.put("sourceFiles",WorkspaceSources125.manifest(source));}
   case "BUILD_CHUNK"->{var source=buildSource(r,actor);if(!r.engine.approvedHash(actor).equals(q.get("hash")))throw new IOException("STALE_RELEASE");var f=source.get(path);if(f==null)throw new IOException("MISSING");byte[] bytes=f.bytes();long offset=num(q.get("offset"));if(offset>bytes.length||offset%WorkspaceSources125.CHUNK!=0)throw new IllegalArgumentException("OFFSET");out.put("sourceHash",q.get("hash"));out.put("offset",q.get("offset"));out.put("chunk",Base64.getEncoder().encodeToString(Arrays.copyOfRange(bytes,(int)offset,Math.min(bytes.length,(int)offset+WorkspaceSources125.CHUNK))));}
   case "VIEW"->{}case "SYNC"->document148(r,actor,path,q,out);case "OPEN","LEASE"->{policy(r).require(actor,Capability.READ,path);lease(r,actor,path,out);document(r,actor,path,out);}case "NEW"->{if(!r.sourceId132.isEmpty()&&!com.fixmer.genesis.technology.scripts.GradleProjectImport.editable(path))throw new IOException("SOURCE_PATH");r.engine.createText(actor,num(q.get("rev")),path,"");lease(r,actor,path,out);document(r,actor,path,out);}case "EDIT"->editDocument(r,actor,path,q,out);case "POLL"->{UUID session=uuid(q.get("session"));if(!session.equals(r.sessions.put(actor,session)))r.presence.newSession(actor);var a=WorkspaceCodec122.id(q.get("anchor"));var b=WorkspaceCodec122.id(q.get("selection"));r.engine.position149(actor,path,a);r.engine.position149(actor,path,b);r.presence.update(policy(r),actor,path,label,Integer.parseInt(q.get("color")),a,b,num(q.get("sequence")),Boolean.parseBoolean(q.getOrDefault("editing","false")));if(q.containsKey("mouse148")){if(q.get("mouse148").isEmpty())pointers148.remove(r.id,actor);else{var mouse=WorkspaceCodec122.id(q.get("mouse148"));r.engine.position149(actor,path,mouse);pointers148.update(r.id,actor,path,label,Integer.parseInt(q.get("color")),mouse,Integer.parseInt(q.get("dx148")),Integer.parseInt(q.get("dy148")));}}document148(r,actor,path,q,out);}
   case "MEMBER" -> {
    UUID target = uuid(q.get("target"));
    if (!r.owner.equals(actor) || target.equals(r.owner)) throw new SecurityException("DENIED");
    long expected = num(q.get("rev"));
    if (q.containsKey("memberRev")) {
     if (num(q.get("memberRev")) != r.engine.policy().revision()) throw new IllegalStateException("CONFLICT");
     expected = r.engine.revision();
    }
    if (expected != r.engine.revision()) throw new IllegalStateException("CONFLICT");
    var rights = "NONE".equals(q.get("role")) ? null : WorkspaceInvitations131.rights(q);
    // Invalidate older consent before changing rights.
    socialStore131().cancel(r.id,target);
    if (rights==null) r.engine.revoke(actor,expected,target);
    else r.engine.grant(actor,expected,target,rights);
   }
   case "PREVIEW"->{var paths=new LinkedHashSet<>(List.of(q.get("paths").split("\n")));for(String p:paths)if(!policy(r).panel(actor,Panel.RELEASES,p)||!modelVisible147(r,actor,p))throw new SecurityException("DENIED");var s=r.engine.preview(actor,num(q.get("rev")),paths);for(String p:s.files().keySet())if(!policy(r).panel(actor,Panel.RELEASES,p)||!modelVisible147(r,actor,p))throw new SecurityException("DENIED");if(r.previews.size()>=16)r.previews.clear();r.previews.put(s.hash(),s);out.put("hash",s.hash());out.put("canApprove131",Boolean.toString(r.engine.canApprove(actor,s)));out.put("review",String.join("\n",s.files().values().stream().map(f->f.path()+"|"+WorkspaceRelease121.sha(f.bytes())).sorted().toList()));}
   case "APPROVE"->{var s=r.previews.get(q.get("hash"));if(s==null)throw new IllegalStateException("REVIEW_REQUIRED");for(String p:s.files().keySet())if(!policy(r).panel(actor,Panel.RELEASES,p)||!modelVisible147(r,actor,p))throw new SecurityException("DENIED");r.engine.approve(actor,num(q.get("rev")),s);out.put("hash",s.hash());}
   case "HISTORY_FILES"->out.put("historyFiles",String.join("\n",r.engine.deletedFiles(actor).stream().filter(p->policy(r).panel(actor,Panel.HISTORY,p)&&policy(r).panel(actor,Panel.CODE,p)&&modelVisible147(r,actor,p)).toList()));
   case "HISTORY"->{var page=r.engine.historyPage(actor,path,q.containsKey("before")?num(q.get("before")):Long.MAX_VALUE,64);out.put("history",String.join("\n",page.versions().stream().map(v->v.event().revision()+"|"+v.event().actor()+"|"+v.event().action()).toList()));out.put("restorable",String.join("\n",page.versions().stream().filter(WorkspaceEngine121.HistoryVersion::restorable).map(v->Long.toString(v.event().revision())).toList()));out.put("historyBefore",Long.toString(page.before()));}
   case "COMPACT"->r.engine.compact(actor,num(q.get("rev")),path);case "RESTORE"->r.engine.restore(actor,num(q.get("rev")),path,num(q.get("history")));case "RENAME"->{if(!policy(r).panel(actor,Panel.CODE,q.get("target"))||!modelVisible147(r,actor,q.get("target")))throw new SecurityException("DENIED");if(!r.sourceId132.isEmpty()&&!com.fixmer.genesis.technology.scripts.GradleProjectImport.editable(q.get("target")))throw new IOException("SOURCE_PATH");r.engine.rename(actor,num(q.get("rev")),path,q.get("target"));}case "DELETE_REVIEW"->out.put("ticket",r.engine.reviewDeletion(actor,num(q.get("rev")),path).toString());case "DELETE"->r.engine.deleteReviewed(actor,num(q.get("rev")),path,uuid(q.get("ticket")));case "LEAVE"->{markPresenceLeft(r,actor);pointers148.remove(r.id,actor);r.pointerSequence149.remove(actor);r.caretSequence151.remove(actor);r.deltaActors175.remove(actor);r.pointerDirty149.remove(actor);r.presence.newSession(actor);r.watchers130.remove(actor);}case "EXPORT"->out.put("export",export(r,actor));default->throw new IllegalArgumentException("OP");}
  if(Set.of("VIEW","OPEN","POLL","SYNC").contains(op)){
   r.leftPresence.remove(actor);
   watch130(r,actor,path);
  }
  if(q.containsKey("known148")&&Set.of("POLL","SYNC").contains(op)||op.equals("EDIT")&&q.containsKey("compact148"))
   addReplyMetadata(r,actor,out);
  else out.putAll(view(r,actor));
  if(!path.isEmpty())out.put("path",path);
  if(r.owner.equals(actor)&&Set.of("VIEW","MEMBER","RIGHTS131").contains(op))
   out.put("memberRev",Long.toString(r.engine.policy().revision()));
  if(out.containsKey("document")){
   out.remove("modelPeers147");
   out.remove("pending131");
  }
  return Map.copyOf(out);
 }
 private boolean joinVisible131(Room r,UUID actor,String path){if(!policy(r).panel(actor,Panel.CODE,path)||!modelVisible147(r,actor,path))return false;try{r.engine.document(actor,path);return true;}catch(IllegalArgumentException asset){return policy(r).panel(actor,Panel.ASSETS,path);}}
 private WorkspaceInvitations131 socialStore131()throws IOException{if(social131==null)social131=new WorkspaceInvitations131(root);return social131;}
 private Map<String,String> social131(UUID actor,String label,Map<String,String> q)throws IOException{
  String op=q.get("op");var social=socialStore131();var out=new TreeMap<String,String>();out.put("result","OK");out.put("actor",actor.toString());out.put("store",storeFingerprint);
  if(op.equals("INBOX131")){var available=new HashSet<>(projects());for(var expired:social.inbox(actor).stream().map(WorkspaceInvitations131.Offer::project).filter(id->!available.contains(id)).distinct().toList())try{social.removeProject(expired);}catch(IOException cleanup){out.put("socialStatus131","IO_ERROR");}out.put("inbox131",String.join("\n",social.inbox(actor).stream().filter(o->available.contains(o.project())).map(o->o.id()+"|"+o.project()+"|"+o.kind()+"|"+o.sender()+"|"+o.senderName()+"|"+o.title()+"|"+o.rights().role()).toList()));return out;}
  if(op.equals("DISCOVER131")){var rows=new ArrayList<String>();for(UUID id:projects()){var r=room(id);if(!r.engine.policy().members().containsKey(actor))rows.add(id+"|"+r.title+"|"+names131.getOrDefault(r.owner,r.owner.toString()));}out.put("discover131",String.join("\n",rows));return out;}
  if(Set.of("OFFER131","ACCEPT131","DECLINE131").contains(op)){
   var offer=social.get(actor,uuid(q.get("offer")));Room r=room(offer.project());
   if(op.equals("OFFER131")){out.putAll(WorkspaceInvitations131.fields(offer.rights()));out.put("offer",offer.id().toString());out.put("project",r.id.toString());out.put("title",r.title);out.put("kind131",offer.kind().name());out.put("sender131",offer.sender().toString());out.put("senderName131",offer.senderName());return out;}
   if(op.equals("DECLINE131")){social.consume(actor,offer.id());return out;}
   if(offer.kind()==WorkspaceInvitations131.Kind.JOINED){social.consume(actor,offer.id());return out;}
   if(offer.kind()==WorkspaceInvitations131.Kind.REQUEST){if(!r.owner.equals(actor))throw new SecurityException("DENIED");if(r.engine.policy().members().containsKey(offer.sender())){social.consume(actor,offer.id());return out;}social.issue(r.id,actor,offer.sender(),label,r.title,WorkspaceInvitations131.Kind.INVITE,offer.rights());social.consume(actor,offer.id());out.put("kind131","INVITE_SENT");return out;}
   if(!offer.sender().equals(r.owner))throw new SecurityException("DENIED");
   if(r.engine.policy().members().containsKey(actor)){social.consume(actor,offer.id());out.putAll(view(r,actor));out.put("joined131","true");return out;}
   if(r.engine.policy().members().size()>=MAX_MEMBERS)throw new IOException("LIMIT");
   // Commit membership first. Retrying an existing approval does not replace its policy.
   r.engine.grant(r.owner,r.engine.revision(),actor,offer.rights());
   out.putAll(view(r,actor));out.put("joined131","true");
   try {
    social.consume(actor,offer.id());
    social.issue(r.id,actor,offer.sender(),label,r.title,WorkspaceInvitations131.Kind.JOINED,
            new Member(Role.VIEWER,Set.of(),Set.of(),List.of()));
   } catch (IOException notificationFailure) {
    out.put("socialStatus131","IO_ERROR");
   }
   return out;
  }
  Room r=room(uuid(q.get("project")));
  if(op.equals("REQUEST_JOIN131")){if(r.engine.policy().members().containsKey(actor))throw new IllegalArgumentException("ALREADY_MEMBER");social.issue(r.id,actor,r.owner,label,r.title,WorkspaceInvitations131.Kind.REQUEST,new Member(Role.DEVELOPER,Set.of(),Set.of(),List.of()));return out;}
  if(!r.owner.equals(actor))throw new SecurityException("DENIED");
  UUID target=uuid(q.get("target"));if(target.equals(actor))throw new SecurityException("DENIED");
  if(op.equals("CANCEL_INVITE131")){social.cancel(r.id,target);return view(r,actor);}
  var rights=WorkspaceInvitations131.rights(q);if(r.engine.policy().members().containsKey(target))throw new IllegalArgumentException("ALREADY_MEMBER");
  social.issue(r.id,actor,target,label,r.title,WorkspaceInvitations131.Kind.INVITE,rights);return view(r,actor);
 }
 public record Event130(UUID recipient,Map<String,String> data){}
 private static void markPresenceLeft(Room room,UUID actor){
  // A pointer already queued on the transient lane can run after the durable LEAVE.
  room.leftPresence.addLast(actor);
  if(room.leftPresence.size()>WorkspacePolicy121.MAX_MEMBERS)room.leftPresence.removeFirst();
 }
 private void watch130(Room r,UUID actor,String path){
  var files=r.watchers130.computeIfAbsent(actor,k->new LinkedHashMap<>());
  files.remove(path);files.put(path,watchClock130.getAsLong());
  while(files.size()>9)files.remove(files.keySet().iterator().next());
 }
 /** A filtered push is derived after a successful authenticated request on the IO owner. */
 public synchronized List<Event130> events130(UUID sender,String project,String op,String path)throws IOException{
  if(closed||project.isEmpty())return List.of();
  if(op.equals("REMOVE_WORKSPACE")){var removed=removedEvents135.remove(uuid(project));return removed==null?List.of():removed;}
  if(!Set.of("CARET151","POINTER149","POLL","LEAVE","EDIT","NEW","DELETE","RENAME","RESTORE","COMPACT","MEMBER","TEMPLATE126","IMPORT_TEXT126","MODEL_COMMIT147").contains(op))return List.of();
  Room r=rooms.get(uuid(project));if(r==null)return List.of();
  if(op.equals("POINTER149")){
   long now=watchClock130.getAsLong();if(r.pointerDirty149.isEmpty()||r.pushed149&&now-r.pointerPush149<50_000_000L)return List.of();
   r.pushed149=true;r.pointerPush149=now;long serial175=++r.pointerSerial175;var dirty=List.copyOf(r.pointerDirty149);r.pointerDirty149.clear();var pushes=new ArrayList<Event130>();
   var access=policy(r);
   for(var watcher:r.watchers130.entrySet()){
    UUID viewer=watcher.getKey();watcher.getValue().entrySet().removeIf(e->now-e.getValue()>10_000_000_000L);
    if(watcher.getValue().isEmpty()||!access.panel(viewer,Panel.CODE))continue;
    String delta=pointers148.changes(r.id,access,viewer,dirty);if(delta.isEmpty())continue;
    var data=Map.of("result","OK","event130","pointer149","actor",viewer.toString(),"store",storeFingerprint,"project",r.id.toString(),"pointerDelta149",delta,"pointerSerial175",Long.toString(serial175),"pointerEpoch175",r.pointerEpoch175);
    WorkspaceCodec122.encode(data,WorkspaceCodec122.RESPONSE);pushes.add(new Event130(viewer,data));
   }return List.copyOf(pushes);
  }
  boolean presenceOnly=Set.of("CARET151","POLL","LEAVE").contains(op);long now=watchClock130.getAsLong();var events=new ArrayList<Event130>();
  boolean pointerSnapshot=op.equals("LEAVE")||op.equals("MEMBER");
  long pointerSerial=pointerSnapshot?++r.pointerSerial175:0;
  var membership=r.engine.policy();
  var access=WorkspacePolicy121.restore(membership);
  var caret=r.caretSequence151.get(sender);
  String sharedSnapshot=null;
  for(var observer:new ArrayList<>(r.watchers130.entrySet())){
   UUID viewer=observer.getKey();observer.getValue().entrySet().removeIf(e->now-e.getValue()>10_000_000_000L);
   if(observer.getValue().isEmpty()){r.watchers130.remove(viewer);continue;}if(viewer.equals(sender))continue;
   var data=new TreeMap<String,String>();data.put("actor",viewer.toString());data.put("store",storeFingerprint);data.put("project",r.id.toString());data.put("event130","presence");data.put("result","OK");
   if(!membership.members().containsKey(viewer)){data.put("event130","access");data.put("result","DENIED");r.watchers130.remove(viewer);}
   else if(op.equals("CARET151")&&caret!=null&&r.caretSequence151.containsKey(viewer)){
    var cursor=r.presence.visible(access,viewer,sender);
    data.put("caretDelta151",cursor==null?sender.toString():caretRow(cursor));
    data.put("caretSequence151",Long.toString(caret.sequence));data.put("caretSession151",caret.session.toString());
   }
   else if(presenceOnly){data.put("peers",peers130(r,access,viewer));if(op.equals("POLL")&&!r.pointerSequence149.containsKey(viewer))data.put("pointers148",pointers148.visible(r.id,access,viewer));}
   else if(op.equals("EDIT")&&observer.getValue().containsKey(path)&&access.panel(viewer,Panel.CODE,path)&&access.allows(viewer,Capability.READ,path)){
    data.put("event130","document");data.put("revision",Long.toString(r.engine.revision()));if(r.deltaActors175.contains(viewer)&&r.delta175!=null&&r.delta175.actor.equals(sender)&&r.delta175.path.equals(path)){putDelta175(data,r.delta175);data.put("path",path);data.put("epoch",r.delta175.epoch);}else sharedSnapshot=encodeDocument(r,viewer,path,data,sharedSnapshot);
   }else{data.put("event130","catalog");data.putAll(view(r,viewer));}
   if(pointerSnapshot&&"OK".equals(data.get("result"))){
    data.put("pointers148",pointers148.visible(r.id,access,viewer));
    data.put("pointerSerial175",Long.toString(pointerSerial));
    data.put("pointerEpoch175",r.pointerEpoch175);
   }
   if(op.equals("LEAVE"))data.put("caretRemove151",sender.toString());
   // Each event has the same bounded wire format as an ordinary response.
   WorkspaceCodec122.encode(data,WorkspaceCodec122.RESPONSE);events.add(new Event130(viewer,Map.copyOf(data)));
  }
  return List.copyOf(events);
 }
 private static void putDelta175(Map<String,String> out,Delta175 delta){out.put("deltaBatch175",delta.batch);out.put("deltaActor175",delta.actor.toString());out.put("deltaBase175",Long.toString(delta.base));out.put("deltaRevision175",Long.toString(delta.revision));}
 private String peers130(Room r,UUID viewer){return peers130(r,policy(r),viewer);}
 private static String peers130(Room r,WorkspacePolicy121 access,UUID viewer){
  return String.join("\n",r.presence.visible(access,viewer).stream().map(WorkspaceHub122::caretRow).toList());
 }
 private static String caretRow(WorkspacePresence121.Cursor cursor){
  return cursor.actor()+"|"+cursor.file()+"|"+cursor.label()+(cursor.editing()?" *":"")+"|"+cursor.rgb()+"|"+WorkspaceCodec122.id(cursor.anchor())+"|"+WorkspaceCodec122.id(cursor.selection());
 }
 public synchronized List<Event130> flushPointers154()throws IOException{
  var result=new ArrayList<Event130>();if(closed)return List.of();
  for(var room:rooms.values())if(!room.pointerDirty149.isEmpty())result.addAll(events130(room.owner,room.id.toString(),"POINTER149",""));
  return List.copyOf(result);
 }
 public synchronized List<Event130> disconnect130(UUID actor)throws IOException{
  var events=new ArrayList<Event130>();for(Room r:rooms.values()){if(r.watchers130.containsKey(actor))markPresenceLeft(r,actor);pointers148.remove(r.id,actor);r.pointerSequence149.remove(actor);r.caretSequence151.remove(actor);r.deltaActors175.remove(actor);r.pointerDirty149.remove(actor);r.presence.disconnect(actor);r.sessions.remove(actor);r.watchers130.remove(actor);events.addAll(events130(actor,r.id.toString(),"LEAVE",""));}return List.copyOf(events);
 }
 private Map<String,String> createScript(UUID actor,boolean mayCreate,Map<String,String> q)throws IOException{
  if(!mayCreate)throw new SecurityException("DENIED");
  String mode133=q.get("op").equals("CREATE_COMMAND133")?"COMMANDS":"SCRIPTS";String source=q.get("source");if(!com.fixmer.genesis.technology.scripts.SourceProjects.validProject(source)||source.length()>64||source.indexOf('|')>=0)throw new IllegalArgumentException("SOURCE");
  var texts=WorkspaceProject126.unpack(q.get("data"));UUID id=uuid(q.get("request"));
  for(UUID existing:projects()){var r=room(existing);Path binding=directory(existing).resolve("source129");if(r.owner.equals(actor)&&Files.exists(binding)){
   var prior=WorkspaceCodec122.decode(FirstLaunchFiles.read(binding,32700),32700);
   if(source.equals(prior.get("source"))&&mode133.equals(prior.getOrDefault("mode133","SCRIPTS"))){
    if(q.containsKey("direction147")&&!q.get("direction147").equals(prior.get("direction147"))){var updated=new TreeMap<>(prior);updated.put("direction147",q.get("direction147"));FirstLaunchFiles.write(binding,WorkspaceCodec122.encode(updated,32700),true);r.direction147=q.get("direction147");}return view(r,actor);
   }
  }}
  Path dir=directory(id);Files.createDirectories(dir);Path marker=dir.resolve("source129");
  byte[] seal=WorkspaceCodec122.encode(Map.of("source",source,"data",q.get("data"),"mode133",mode133,"direction147",q.getOrDefault("direction147",mode133.equals("COMMANDS")?"maps":"mods")),32700);
  if(Files.exists(marker)){if(!Arrays.equals(seal,FirstLaunchFiles.read(marker,32700)))throw new SecurityException("REQUEST_REUSED");}
  else {if(projects().size()>=32||Files.exists(dir.resolve("meta122")))throw new IOException("LIMIT");FirstLaunchFiles.write(marker,seal,false);}
  try(var engine=new WorkspaceEngine121(dir.resolve("journal122"),id,actor)){
   if(engine.files(actor).isEmpty()&&!texts.isEmpty())engine.createTexts126(actor,engine.revision(),texts);
  }
  if(!Files.exists(dir.resolve("meta122")))FirstLaunchFiles.write(dir.resolve("meta122"),WorkspaceCodec122.encode(Map.of("project",id.toString(),"owner",actor.toString(),"title",source),4096),false);
  return view(room(id),actor);
 }
 private static String text126(WorkspaceRelease121.File file)throws IOException{if(file==null)return "";byte[] b=file.bytes();if(b.length>65536)throw new IOException("BINARY");String text=StandardCharsets.UTF_8.newDecoder().onMalformedInput(java.nio.charset.CodingErrorAction.REPORT).decode(java.nio.ByteBuffer.wrap(b)).toString();if(text.indexOf(0)>=0)throw new IOException("BINARY");return text;}
 private Map<String,WorkspaceRelease121.File> buildSource(Room r,UUID actor){if("COMMANDS".equals(r.mode133))throw new IllegalArgumentException("COMMANDS_NO_BUILD");var source=r.engine.build(actor);long total=0;for(var f:source.values()){if(!policy(r).panel(actor,Panel.BUILD,f.path())||!policy(r).panel(actor,Panel.CODE,f.path())||!modelVisible147(r,actor,f.path()))throw new SecurityException("DENIED");total+=f.bytes().length;}if(source.size()>64||total>WorkspaceSources125.MAX_BYTES)throw new IllegalArgumentException("LIMIT");return source;}
 private String export(Room r,UUID actor)throws IOException{var files=buildSource(r,actor);for(String p:files.keySet())if(p.equalsIgnoreCase("input122.manifest")||p.toLowerCase(Locale.ROOT).startsWith("input122.manifest/"))throw new IOException("EXPORT_RESERVED_PATH");for(String p:files.keySet())if(!policy(r).panel(actor,Panel.BUILD,p)||!modelVisible147(r,actor,p))throw new SecurityException("DENIED");String hash=r.engine.approvedHash(actor);Path exports=FirstLaunchFiles.safe(directory(r.id).resolve("exports"));Files.createDirectories(exports);Path target=FirstLaunchFiles.safe(exports.resolve(hash));byte[] manifest=WorkspaceCodec122.encode(Map.of("project",r.id.toString(),"hash",hash,"files",String.join("\n",files.values().stream().map(f->f.path()+"|"+WorkspaceRelease121.sha(f.bytes())).sorted().toList())),32700);if(!Files.exists(target)){Path temp=Files.createTempDirectory(exports,"building-");try{for(var f:files.values()){Path dest=FirstLaunchFiles.safe(temp.resolve(f.path()));Files.createDirectories(dest.getParent());FirstLaunchFiles.write(dest,f.bytes(),false);}FirstLaunchFiles.write(temp.resolve("input122.manifest"),manifest,false);Files.move(temp,target,StandardCopyOption.ATOMIC_MOVE);}finally{if(Files.exists(temp))try(var walk=Files.walk(temp)){for(Path p:walk.sorted(Comparator.reverseOrder()).toList())Files.deleteIfExists(p);}}}for(var f:files.values())if(!Arrays.equals(f.bytes(),FirstLaunchFiles.read(target.resolve(f.path()),8*1024*1024)))throw new IOException("EXPORT_CHANGED");if(!Arrays.equals(manifest,FirstLaunchFiles.read(target.resolve("input122.manifest"),32700)))throw new IOException("EXPORT_CHANGED");try(var walk=Files.walk(target)){int count=0;for(Path p:walk.toList()){FirstLaunchFiles.safe(p);if(Files.isRegularFile(p,LinkOption.NOFOLLOW_LINKS)){String rel=target.relativize(p).toString().replace('\\','/');if(!rel.equals("input122.manifest")&&!files.containsKey(rel)||++count>513)throw new IOException("EXPORT_CHANGED");}}}return hash;}
 public synchronized void checkImport(UUID actor,UUID project)throws IOException{Path dir=directory(project),marker=dir.resolve("migration122");if(Files.exists(marker)){var d=WorkspaceCodec122.decode(FirstLaunchFiles.read(marker,32700),32700);if(!actor.toString().equals(d.get("owner"))||!project.toString().equals(d.get("project")))throw new SecurityException("DENIED");}else if(Files.exists(dir.resolve("journal122"))||Files.exists(dir.resolve("meta122")))throw new IOException("EXISTS_OR_LIMIT");}
 public synchronized Map<String,String> importLegacy(UUID actor,com.fixmer.genesis.technology.workspace.WorkspaceStore112.Export122 source)throws IOException{
  if(closed||!actor.equals(source.owner()))throw new SecurityException("DENIED");UUID id=source.project();checkImport(actor,id);Path dir=directory(id);var manifest=new TreeMap<String,String>();manifest.put("owner",actor.toString());manifest.put("project",id.toString());manifest.put("title",source.title());manifest.put("revision",Long.toString(source.revision()));manifest.put("members",String.join("\n",source.members().entrySet().stream().sorted(Map.Entry.comparingByKey()).map(e->e.getKey()+"|"+e.getValue()).toList()));manifest.put("files",String.join("\n",source.files().entrySet().stream().sorted(Map.Entry.comparingByKey()).map(e->e.getKey()+"|"+WorkspaceRelease121.sha(e.getValue().getBytes(StandardCharsets.UTF_8))).toList()));byte[] seal=WorkspaceCodec122.encode(manifest,32700);Path marker=dir.resolve("migration122");Files.createDirectories(dir);if(Files.exists(marker)){if(!Arrays.equals(FirstLaunchFiles.read(marker,32700),seal))throw new IOException("MIGRATION_CHANGED");}else FirstLaunchFiles.write(marker,seal,false);if(Files.exists(dir.resolve("meta122")))return view(room(id),actor);
  try(var engine=new WorkspaceEngine121(dir.resolve("journal122"),id,actor)){var existing=engine.files(actor);for(var e:existing.entrySet())if(!source.files().containsKey(e.getKey())||!Arrays.equals(e.getValue().bytes(),source.files().get(e.getKey()).getBytes(StandardCharsets.UTF_8)))throw new IOException("MIGRATION_CHANGED");for(var e:source.files().entrySet())if(!existing.containsKey(e.getKey()))engine.createText(actor,engine.revision(),e.getKey(),e.getValue());for(var e:source.members().entrySet())if(!e.getKey().equals(actor)){Role role=switch(e.getValue()){case OWNER->throw new IOException("OWNER");case MANAGER->Role.MAINTAINER;case EDITOR->Role.DEVELOPER;case VIEWER->Role.VIEWER;};var member=new Member(role,Set.of(),Set.of(),List.of());var prior=engine.policy().members().get(e.getKey());if(prior!=null&&!prior.equals(member))throw new IOException("MIGRATION_CHANGED");if(prior==null)engine.grant(actor,engine.revision(),e.getKey(),member);}}FirstLaunchFiles.write(dir.resolve("meta122"),WorkspaceCodec122.encode(Map.of("project",id.toString(),"owner",actor.toString(),"title",source.title()),4096),false);return view(room(id),actor);
 }
 private static <T extends Enum<T>> Set<T> enums(String s,Class<T> type){var out=EnumSet.noneOf(type);if(!s.isEmpty())for(String part:s.split(","))if(!out.add(Enum.valueOf(type,part)))throw new IllegalArgumentException("ENUM");return out;}
 @Override public synchronized void close()throws IOException{closed=true;IOException failure=null;for(var r:rooms.values())try{r.engine.close();}catch(IOException e){failure=e;}rooms.clear();removedEvents135.clear();if(failure!=null)throw failure;}
}
