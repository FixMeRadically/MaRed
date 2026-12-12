package com.fixmer.mared.technology.workspace.live122;

import com.fixmer.genesis.technology.creation.BlockbenchDocument146;
import com.fixmer.genesis.technology.workspace.collaboration121.CollaborativeDocument121;
import com.fixmer.genesis.technology.workspace.live122.*;
import com.fixmer.mared.Mared;
import com.fixmer.mared.gui2.framework.components.editor.*;
import com.fixmer.mared.gui2.framework.theme.MaredThemeRegistry;
import com.fixmer.mared.gui2.studio.panels.workspace.DocumentSession;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;

import java.io.IOException;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Consumer;

import static com.fixmer.mared.technology.workspace.live122.WorkspaceScreen122.tr;

/** The live layer of the regular project editor. All state belongs to one play connection and room. */
public final class WorkspaceEditorSession {
 private static WorkspaceDraftIO draftIO;
 private final WorkspaceClient122 client = new WorkspaceClient122();
 private final WorkspaceClient122 caretClient151 = new WorkspaceClient122(true);
 private final WorkspaceClient122 pointerClient149 = new WorkspaceClient122(true);
 private final CaretView151 caretView151 = new CaretView151(System::nanoTime);
 private final CaretSchedule151 caretSchedule151 = new CaretSchedule151();
 private final PointerView149 pointerView149 = new PointerView149(System::nanoTime);
 private final WorkspaceSchedule130 schedule130 = new WorkspaceSchedule130();
 private final UUID presence = UUID.randomUUID();
 private final UUID actor;
 private final String project, store;
 private final Map<String, Object> draftLoads = new HashMap<>();
 private final Map<String, DocumentSession> preferred132 = new HashMap<>();
 private final Map<String, Consumer<DocumentSession>> opening132 = new HashMap<>();
 private final Map<String, Draft> drafts = new LinkedHashMap<>();
 private final MaredMultiLineEditBox[] boxes = new MaredMultiLineEditBox[2];
 private final Draft[] displayed = new Draft[2];
 private final WorkspaceSourceLink sourceLink;
 private Map<String,String> meta;
 private List<String> visibleFiles;
 private String active = "", secondary = "", notice = "";
 private long sequence, cacheAt;
 private int color, background130, edit130;
 private boolean closed, updating;

 WorkspaceEditorSession(Map<String,String> context) {
  actor = UUID.fromString(context.get("actor"));
  project = UUID.fromString(context.get("project")).toString();
  store = Objects.requireNonNull(context.get("store"));
  if (!store.matches("[a-f0-9]{64}")) throw new IllegalArgumentException("STORE");
  meta = Map.copyOf(context);
  visibleFiles = readableFiles(context);
  color = WorkspaceProfiles152.fallback(actor);
  updateColor(context);
  sourceLink = new WorkspaceSourceLink(this::operation132, this::context132);
  client.events130(this::event130);
  client.attach();
  pointerClient149.attach();
  caretClient151.attach();
  acceptPresence(context);
 }

 void updateColor(Map<String,String> data) {
  if (!actor.toString().equals(data.get("actor")) || !store.equals(data.get("store"))) return;
  var chosen = data.get("color152");
  if (chosen == null) return;
  try {
   int rgb = Integer.parseInt(chosen);
   if (rgb < 0 || rgb > 0xffffff || rgb == color) return;
   color = rgb;
   caretSchedule151.retry();
   pointerStamp149 = "";
   for (var box : boxes) if (box != null) box.setAccentColor(0xff000000 | color);
  } catch (NumberFormatException invalid) {
   Mared.LOGGER.debug("Workspace profile color is invalid", invalid);
  }
 }

 private boolean idle() { return connected132() && !client.busy(); }
 private boolean settled() {
  return draftLoads.isEmpty() && opening132.isEmpty() && drafts.values().stream().noneMatch(Draft::localChanges);
 }
 private record SavedDraft(long version, String text, boolean localChanges, boolean exact,
                           CompletableFuture<Void> result) {}
 private record EditAcknowledgment(UUID request, Map<String,String> data) {}

 private static final class Draft {
  final WorkspaceDraftIO.Key key;
  final String path, epoch;
  final WorkspaceReplica122 replica;
  final EditorDocument doc;
  final EditorHistory history;
  final EditorView view;
  final DocumentSession session132;
  String text;
  SavedDraft checkpoint;
  EditAcknowledgment acknowledgment;
  boolean editable, blocked, leaseNeeded, accessBlocked, resync130, staging148;
  boolean canErase131 = true, cacheWritable = true, resetCache, cacheFailed;
  long capturedAt, retryAfter;

  Draft(WorkspaceDraftIO.Key key, WorkspaceReplica122.Recovery recovered, DocumentSession session) {
   this.key = key;
   path = key.path();
   replica = recovered.replica();
   epoch = recovered.epoch();
   text = recovered.target();
   session132 = session;
   session.storageId = path;
   doc = session.document;
   history = session.history;
   view = session.view;
   var theme = MaredThemeRegistry.active();
   view.setSpanResolver(SpanResolver.forFile(path, false, theme.light, theme.text, view.spanResolver()));
  }
  String projectionSource,projectionTarget;CaretSchedule151.Projection projection;
  boolean dirty(){return !text.equals(replica.text());}
  boolean localChanges() { return dirty() || replica.pending(); }
 }

 private static WorkspaceDraftIO draftIO() {
  if (draftIO == null) {
   draftIO = new WorkspaceDraftIO(Minecraft.getInstance().gameDirectory.toPath().resolve("config/mared/workspace-drafts122"));
  }
  return draftIO;
 }
 static void finishDraftIO() {
  if (draftIO == null) return;
  draftIO.close();
  try {
   if (!draftIO.awaitTermination(Duration.ofSeconds(3))) Mared.LOGGER.warn("Workspace draft writer is still busy at shutdown");
  } catch (InterruptedException interrupted) {
   Thread.currentThread().interrupt();
  }
 }
 private void rebuild132(){
  for(var entry:new ArrayList<>(opening132.entrySet())){var draft=drafts.get(entry.getKey());if(draft!=null){bindSession132(draft);opening132.remove(entry.getKey());entry.getValue().accept(draft.session132);}}
 }
 private void bindSession132(Draft draft){if(!draft.replica.pending()&&!draft.dirty())draft.session132.lastSavedText=draft.text;draft.session132.recomputeDirty();}
 public Map<String,String> context132(){return meta;}
 public void modelMetadata147(Map<String,String> data) {
  if (!closed && matches(data)) metadata130(data);
 }
 public boolean registered132(String path){return drafts.containsKey(path);}
 public boolean connected132(){return !closed && client.connected();}
 public boolean settled132(){return !sourceLink.busy() && settled();}
 public boolean writable132(String file){var d=drafts.get(file);return d!=null&&connected132()&&!client.blocksEdits()&&d.editable&&!d.blocked&&!d.leaseNeeded&&d.replica.pendingCount130()<32&&!draftLoads.containsKey(file);}
 public String status132() {
  String status = !connected132() ? "DISCONNECTED"
          : drafts.values().stream().anyMatch(d -> d.cacheFailed) ? "CACHE_ERROR"
          : !notice.isEmpty() ? notice : settled() ? "LIVE130" : "SYNCING130";
  long elapsed = client.editConfirmationMillis149();
  String detail = sourceLink.detail();
  return tr("role." + meta.getOrDefault("role","VIEWER")).getString() + " · " + tr("status." + status).getString()
          + (elapsed < 0 ? "" : " · " + tr("confirmation149", elapsed).getString())
          + (detail.isBlank() ? "" : " · " + detail);
 }
 public List<String> files132() { return visibleFiles; }
 private static List<String> readableFiles(Map<String,String> data) {
  return data.getOrDefault("files", "").lines().map(row -> row.split("\\|",3))
          .filter(row -> row.length==3 && (row[1].equals("TEXT") || BlockbenchDocument146.validPath(row[0])))
          .map(row -> row[0]).toList();
 }
 public void open132(String file,DocumentSession existing,java.util.function.Consumer<DocumentSession> ready){
  if (!files132().contains(file)) return;
  var draft=drafts.get(file);
  if(draft!=null){ready.accept(draft.session132);return;}
  if(existing!=null)preferred132.put(file,existing);
  if(opening132.put(file,ready)!=null)return;
  send("OPEN",Map.of("path",file),d->{
   if("OK".equals(d.get("result"))&&matches(d)&&d.containsKey("document"))file(d,true,false);
   else clearOpenRequest(file);
  });
 }
 public void open132(String file,java.util.function.Consumer<DocumentSession> ready){open132(file,null,ready);}
 private void clearOpenRequest(String file){opening132.remove(file);preferred132.remove(file);}
 public boolean canRecoverDraft(String file) {
  var draft = drafts.get(file);
  return draft != null && draft.blocked && client.connected() && !presenceDenied && !draftLoads.containsKey(file)
          && (!draft.accessBlocked || files132().contains(file));
 }
 public void recoverServerCopy(String file) {
  if (!canRecoverDraft(file)) return;
  send("OPEN", Map.of("path",file), answer -> file(answer, false, true));
 }
 public void changed132(String path){var d=drafts.get(path);if(d==null||updating)return;String next=d.doc.getValue();if(!d.canErase131&&!WorkspaceColorMath131.insertionOnly(d.text,next)){d.doc.setValue(d.text);d.history.clear();notice="ERASE_DENIED131";}else d.text=next;d.session132.recomputeDirty();}
 public void display132(String first,MaredMultiLineEditBox left,String second,MaredMultiLineEditBox right) {
  active=visibleFiles.contains(first)?first:"";
  secondary=visibleFiles.contains(second)?second:"";
  display(0,active,left);
  display(1,secondary,right);
 }
 private void display(int pane,String path,MaredMultiLineEditBox box) {
  var draft=drafts.get(path);
  if (boxes[pane]==box && displayed[pane]==draft) return;
  boxes[pane]=box;
  displayed[pane]=draft;
  if (box!=null && draft!=null) bind(pane);
 }
 public void renderPeers132(GuiGraphics graphics){peerCursors(graphics);renderPointers148(graphics);}
 private final WorkspaceActivity152.Index activity152=new WorkspaceActivity152.Index();
 private static final CaretView151.Snapshot NO_CARETS=CaretView151.Snapshot.decode("");
 private CaretView151.Snapshot legacyCarets=NO_CARETS;
 private String legacyCaretWire="";
 private long legacyCaretAt;
 private boolean presenceDenied;

 public WorkspaceActivity152.Index activity152(){
  var mc=Minecraft.getInstance();
  boolean showLocal=!presenceDenied&&actor!=null&&!active.isEmpty()&&mc.screen instanceof com.fixmer.mared.gui2.shell.MaredShellScreen;
  var local=showLocal?new WorkspaceActivity152.Person(actor.toString(),mc.getUser().getName(),color,"Code"):null;
  activity152.update(visibleCarets(),presenceDenied?"":meta.getOrDefault("modelPeers152",""),showLocal?active:null,local);
  return activity152;
 }

 private CaretView151.Snapshot visibleCarets(){
  if(presenceDenied)return NO_CARETS;
  if("true".equals(meta.get("caret151")))return caretView151.snapshot();
  return System.nanoTime()-legacyCaretAt<6_000_000_000L?legacyCarets:NO_CARETS;
 }

 private void acceptPresence(Map<String,String> data){
  if(!"true".equals(meta.get("caret151"))&&data.containsKey("peers")){
   String peers=data.get("peers");
   if(!legacyCaretWire.equals(peers)){
    legacyCarets=CaretView151.Snapshot.decode(peers);
    legacyCaretWire=peers;
   }
   legacyCaretAt=System.nanoTime();
  }
  String pointers=data.get("pointers148");
  if(pointers==null)return;
  if(data.containsKey("pointerSerial175")){
   try{pointerView149.orderedSnapshot(pointers,Long.parseLong(data.get("pointerSerial175")),data.get("pointerEpoch175"));}
   catch(NumberFormatException ignored){}
  }else pointerView149.snapshot(pointers);
 }

 private void clearPresence(){
  pointerView149.clear175();
  caretView151.clear();
  peerMotion.clear();
  legacyCarets=NO_CARETS;
  legacyCaretWire="";
  legacyCaretAt=0;
  activity152.update(NO_CARETS,"",null,null);
  mousePath148="";
  pointerStamp149="";
  caretSchedule151.retry();
 }
 public void flush132() {
  for (var draft : drafts.values()) changed132(draft.path);
  saveAll();
 }

 public void close() {
  if (closed) return;
  flush132();
  if (client.readyForSend152()) send("LEAVE", Map.of(), ignored -> {});
  closed = true;
  client.detach();
  pointerClient149.detach();
  caretClient151.detach();
  draftLoads.clear();
  opening132.clear();
  preferred132.clear();
  clearPresence();
  releaseViews132();
 }

 public void releaseViews132() {
  mousePath148 = "";
  active = secondary = "";
  Arrays.fill(boxes, null);
  Arrays.fill(displayed, null);
 }

 public void manage132(Screen back, int section) {
  var screen = new WorkspaceScreen122(back);
  screen.adopt131(meta);
  screen.startSection131(section);
  if (back instanceof com.fixmer.mared.gui2.shell.MaredShellScreen shell) shell.suspendForSettings();
  Minecraft.getInstance().setScreen(screen);
 }

 public void operation132(String op, Map<String,String> fields, Consumer<Map<String,String>> done) {
  send(op, fields, done);
 }

 public CompletableFuture<Void> saveBeforeLeaving() {
  flush132();
  var writes = new ArrayList<CompletableFuture<Void>>();
  for (var draft : drafts.values()) {
   if (!draft.localChanges()) continue;
   if (!draft.cacheWritable) return CompletableFuture.failedFuture(new IllegalStateException("CACHE_ERROR"));
   writes.add(persistDraft(draft, true));
  }
  return CompletableFuture.allOf(writes.toArray(CompletableFuture[]::new));
 }

 void syncSource(Runnable complete, Runnable failed) {
  if (!settled132()) {
   notice = "SYNCING130";
   failed.run();
   return;
  }
  sourceLink.sync(complete, failed);
 }

 private void send(String op, Map<String,String> fields, Consumer<Map<String,String>> done) {
  if (!connected132()) {
   done.accept(Map.of("result","DISCONNECTED"));
   return;
  }
  client.send(WorkspaceClient122.request(op, project, deltaFields175(op, fields)), data -> {
   if (closed) return;
   if ("OK".equals(data.get("result")) && !matches(data)) {
    done.accept(Map.of("result","STORE_CHANGED"));
    return;
   }
   if ("OK".equals(data.get("result")) && data.containsKey("revision")) applyMetadata(data);
   else if (!"OK".equals(data.get("result"))) notice = data.getOrDefault("result","INVALID");
   done.accept(data);
  });
  if (client.blocksEdits()) lockWrites();
 }
 private void bind(int slot){var box=boxes[slot];var d=displayed[slot];if(box==null)return;updating=true;try{if(d==null){box.setEditable(false);return;}int l=d.doc.cursorLine(),c=d.doc.cursorCol();if(!d.doc.getValue().equals(d.text)){d.doc.setValue(d.text);d.doc.setCursor(l,c);d.history.clear();}if(box.document()!=d.doc)box.attachDocument(d.doc,d.history,d.view);box.setWriteEnabled(writable132(d.path));}finally{updating=false;}}
 private void refresh(Draft d){updating=true;try{if(!d.doc.getValue().equals(d.text)){d.doc.setValue(d.text);d.history.clear();}bindSession132(d);}finally{updating=false;}for(int n=0;n<2;n++)if(displayed[n]==d)bind(n);}
 private void grant(Draft d,Map<String,String> a){if(a.containsKey("lease"))d.replica.grant(a.get("lease"),Long.parseLong(a.get("first")),Long.parseLong(a.get("last")));}
 private Map<String,String> deltaFields175(String op,Map<String,String> fields){if(!"true".equals(meta.get("delta175"))||!Set.of("OPEN","SYNC","POLL","EDIT").contains(op))return fields;var copy=new TreeMap<>(fields);copy.put("delta175","true");return copy;}
 private static void stripTransientResponse(Map<String,String> metadata){
  metadata.keySet().removeAll(Set.of("document","data","lease","first","last","deltaBatch175","deltaActor175","deltaBase175","deltaRevision175","peers","pointers148","pointerSerial175","pointerEpoch175"));
 }
 private record RemoteDelta(long base,long revision,CollaborativeDocument121.Batch batch) {
  static RemoteDelta decode(Map<String,String> answer)throws IOException {
   long base=Long.parseLong(answer.get("deltaBase175"));
   long revision=Long.parseLong(answer.get("deltaRevision175"));
   var actor=UUID.fromString(answer.get("deltaActor175"));
   return new RemoteDelta(base,revision,WorkspaceCodec122.batch(actor,answer.get("deltaBatch175")));
  }
 }

 private void showReplica(Draft draft,Mark caret) {
  draft.text=draft.replica.text();
  refresh(draft);
  restoreMark(draft,caret);
 }

 private void mergeDelta(Draft draft, Map<String,String> answer) {
  if (draft == null) return;
  try {
   if (!draft.epoch.equals(answer.get("epoch")) || !captureBeforeMerge(draft)) {
    draft.resync130 = true;
    return;
   }
   var caret = mark(draft);
   var delta=RemoteDelta.decode(answer);
   if (!draft.replica.mergeDelta175(delta.base(),delta.revision(),delta.batch())) {
    draft.resync130 = true;
    return;
   }
   showReplica(draft,caret);
  } catch (Exception gap) {
   draft.resync130 = true;
  }
 }

 private boolean captureBeforeMerge(Draft draft) {
  return !draft.dirty() || draft.editable && !draft.blocked && capture130(draft);
 }

 private void file(Map<String,String> answer, boolean select, boolean discard) {
  if (!matches(answer)) return;
  String file = answer.get("path");
  var draft = drafts.get(file);
  if (answer.containsKey("deltaBatch175")) {
   mergeDelta(draft, answer);
   return;
  }
  boolean unchanged = "true".equals(answer.get("unchanged148"));
  if (answer.containsKey("document") || unchanged) {
   presenceDenied = false;
   acceptPresence(answer);
  }
  String epoch = answer.get("epoch");
  if (unchanged) {
   if (draft != null && draft.epoch.equals(epoch)) {
    draft.resync130 = false;
    updateAccess(draft, answer);
   }
   return;
  }
  if (!answer.containsKey("document") || file == null || epoch == null) return;
  if (draft == null || discard || !draft.epoch.equals(epoch) && !draft.localChanges()) {
   openDraft(file, draft, answer, select, discard);
   return;
  }
  if (!draft.epoch.equals(epoch)) {
   problem130(draft, "STALE_FILE");
   return;
  }
  try {
   updateAccess(draft, answer);
   grant(draft, answer);
   boolean captured = captureBeforeMerge(draft);
   if (captured) {
    var caret = mark(draft);
    draft.replica.merge(WorkspaceCodec122.document(answer.get("document")));
    showReplica(draft,caret);
   }
   draft.resync130 = !captured;
   if (select && !active.equals(file)) selectDraft(file);
  } catch (Exception invalid) {
   problem130(draft, "INVALID");
  }
 }

 private void updateAccess(Draft draft, Map<String,String> answer) {
  draft.editable = Boolean.parseBoolean(answer.get("editable"));
  draft.canErase131 = Boolean.parseBoolean(answer.getOrDefault("canErase131", "true"));
  if (!draft.editable && draft.cacheWritable && draft.localChanges()) {
   draft.accessBlocked = draft.blocked = true;
   notice = "DENIED";
  } else if (draft.accessBlocked) {
   draft.blocked = !draft.cacheWritable;
   draft.accessBlocked = false;
   draft.retryAfter = 0;
   if ("DENIED".equals(notice)) notice = "";
  }
 }

 private void selectDraft(String file) {
  if (!active.equals(file)) secondary = active;
  active = file;
  rebuild132();
 }

 private void openDraft(String file, Draft previous, Map<String,String> answer, boolean select, boolean discard) {
  if (draftLoads.containsKey(file) && !discard) return;
  var key = new WorkspaceDraftIO.Key(actor, store, UUID.fromString(project), file);
  var request = new Object();
  draftLoads.put(file, request);
  draftIO().open(key, answer.get("epoch"), answer.get("document"), discard).whenComplete((loaded, failure) ->
   client.execute149(() -> {
    if (closed || !draftLoads.remove(file, request)) return;
    if (!connected132() || !matches(answer) || drafts.get(file) != previous) {
     clearOpenRequest(file);
     return;
    }
    if (failure != null) {
     clearOpenRequest(file);
     notice = failure instanceof RejectedExecutionException ? "BUSY" : "INVALID";
     Mared.LOGGER.warn("Workspace could not open {}", file, failure);
     return;
    }
    if (previous == null && drafts.size() >= 16) {
     var evict = drafts.values().stream().filter(tab -> !tab.path.equals(active) && !tab.path.equals(secondary)
             && !tab.localChanges() && !draftLoads.containsKey(tab.path)).findFirst().orElse(null);
     if (evict == null) {
      clearOpenRequest(file);
      notice = "TAB_LIMIT";
      return;
     }
     saveAll();
     drafts.remove(evict.path);
    }
    try {
     installDraft(key, previous, answer, loaded, select, discard);
    } catch (RuntimeException invalid) {
     clearOpenRequest(file);
     notice = "INVALID";
     Mared.LOGGER.warn("Workspace could not bind {}", file, invalid);
    }
   }));
 }

 private void installDraft(WorkspaceDraftIO.Key key, Draft previous, Map<String,String> answer,
                           WorkspaceDraftIO.Opened loaded, boolean select, boolean discard) {
  var nativeSession = preferred132.remove(key.path());
  if (nativeSession == null && previous != null) nativeSession = previous.session132;
  var fresh = new Draft(key, loaded.recovery(), nativeSession == null ? new DocumentSession() : nativeSession);
  if (loaded.recovery().stale()) {
   fresh.blocked = true;
   fresh.cacheWritable = false;
   notice = "STALE_FILE";
  } else {
   grant(fresh, answer);
  }
  if (loaded.cacheError() != null) {
   fresh.blocked = true;
   fresh.cacheWritable = false;
   fresh.cacheFailed = true;
   Mared.LOGGER.warn("Workspace could not read the draft for {}", key.path(), loaded.cacheError());
  }
  if (!discard && nativeSession != null && nativeSession.dirty && !nativeSession.currentText().equals(fresh.text)) {
   if (fresh.localChanges() || !nativeSession.lastSavedText.equals(loaded.serverText())) {
    fresh.blocked = true;
    fresh.cacheWritable = false;
    notice = "SOURCE_CHANGED";
   }
   fresh.text = nativeSession.currentText();
  }
  updateAccess(fresh, answer);
  fresh.resetCache = discard;
  drafts.put(key.path(), fresh);
  if (!fresh.doc.getValue().equals(fresh.text)) {
   fresh.doc.setValue(fresh.text);
   fresh.history.clear();
  }
  fresh.session132.lastSavedText = loaded.serverText();
  fresh.session132.recomputeDirty();
  if (discard) {
   persistDraft(fresh, false);
   if (Set.of("SOURCE_CHANGED","STALE_FILE","CACHE_ERROR").contains(notice)) notice = "";
  }
  if (select || active.isEmpty()) selectDraft(key.path());
  else rebuild132();
 }

 private CompletableFuture<Void> persistDraft(Draft draft, boolean exact) {
  var previous = draft.checkpoint;
  long version = draft.replica.version148();
  if (previous != null && previous.version() == version && previous.text().equals(draft.text)
          && (!exact || previous.exact()) && !previous.result().isCompletedExceptionally()) {
   return previous.result();
  }
  var state = draft.replica.snapshotCheckpoint(draft.text);
  var result = exact ? draftIO().stage(draft.key, draft.epoch, state)
                     : draftIO().save(draft.key, draft.epoch, state);
  draft.checkpoint = new SavedDraft(version, draft.text, draft.localChanges(), exact, result);
  if (previous == null || previous.result() != result) {
   result.whenComplete((ignored, failure) -> client.execute149(() -> {
    if (closed || draft.checkpoint.result() != result) return;
    if (failure != null && !draft.cacheFailed) Mared.LOGGER.warn("Workspace could not save the draft for {}", draft.path, failure);
    draft.cacheFailed = failure != null;
    if (failure == null) draft.resetCache = false;
   }));
  }
  return result;
 }

 private void saveAll() {
  for (var draft : drafts.values()) {
   if (!draft.cacheWritable) continue;
   var previous = draft.checkpoint;
   if (draft.resetCache || draft.localChanges() || previous != null
           && (previous.localChanges() || previous.result().isCompletedExceptionally())) {
    persistDraft(draft, false);
   }
  }
 }

 private void lockWrites(){for(var box:boxes)if(box!=null)box.setWriteEnabled(false);}

 private boolean currentDraft(Draft draft) {
  return connected132() && drafts.get(draft.path) == draft;
 }

 private void submit(Draft draft) {
  if (draft.staging148 || draft.blocked || draftLoads.containsKey(draft.path)) return;
  if (!capture130(draft)) {
   if (!draft.blocked) renewLease(draft);
   return;
  }
  if (draft.acknowledgment != null) {
   applyAcknowledgment(draft);
   return;
  }
  var pending = draft.replica.first();
  if (pending == null) return;
  draft.staging148 = true;
  persistDraft(draft, true).whenComplete((ignored, failure) -> client.execute149(() -> {
   draft.staging148 = false;
   if (!currentDraft(draft) || draft.blocked || !draft.editable || draft.replica.first() != pending
           || draftLoads.containsKey(draft.path)) return;
   if (failure != null) {
    draft.retryAfter = System.nanoTime() + 2_000_000_000L;
    return;
   }
   var fields = Map.of("path", draft.path, "lease", pending.lease(), "batch", pending.batch());
   var request = new TreeMap<>(WorkspaceClient122.request("EDIT", project, fields));
   request.put("request", pending.request().toString());
   if ("true".equals(meta.get("sync148"))) request.put("compact148", "true");
   if ("true".equals(meta.get("delta175"))) {
    request.put("delta175", "true");
    request.putAll(known148(draft));
   }
   client.send(request, answer -> receiveAcknowledgment(draft, pending.request(), answer));
  }));
 }

 private void renewLease(Draft draft) {
  send("LEASE", Map.of("path", draft.path), answer -> {
   if (!currentDraft(draft)) return;
   String result = answer.getOrDefault("result", "INVALID");
   if (!"OK".equals(result)) {
    problem130(draft, result);
   } else if (!draft.epoch.equals(answer.get("epoch"))) {
    problem130(draft, "STALE_FILE");
   } else if (!answer.containsKey("lease")) {
    problem130(draft, "DENIED");
   } else {
    grant(draft, answer);
    draft.leaseNeeded = false;
    if (capture130(draft) && draft.acknowledgment != null) applyAcknowledgment(draft);
   }
  });
 }

 private void receiveAcknowledgment(Draft draft, UUID request, Map<String,String> answer) {
  if (!currentDraft(draft)) return;
  String result = answer.getOrDefault("result", "INVALID");
  if (!"OK".equals(result)) {
   problem130(draft, result);
  } else if (!matches(answer)) {
   problem130(draft, "INVALID");
  } else if (!draft.epoch.equals(answer.get("epoch"))) {
   problem130(draft, "STALE_FILE");
  } else {
   draft.acknowledgment = new EditAcknowledgment(request, answer);
   if (captureBeforeMerge(draft)) applyAcknowledgment(draft);
  }
 }

 private void applyAcknowledgment(Draft draft) {
  var acknowledgment = draft.acknowledgment;
  draft.acknowledgment = null;
  var answer = acknowledgment.data();
  try {
   var caret = mark(draft);
   if (answer.containsKey("deltaBatch175")) {
    var delta=RemoteDelta.decode(answer);
    draft.replica.acknowledgeDelta175(acknowledgment.request(),delta.base(),delta.revision(),delta.batch());
   } else {
    draft.replica.acknowledge(acknowledgment.request(), WorkspaceCodec122.document(answer.get("document")));
   }
   draft.text = draft.replica.text();
   acceptPresence(answer);
   var merged = new TreeMap<>(meta);
   merged.putAll(answer);
   stripTransientResponse(merged);
   meta = Map.copyOf(merged);
   refresh(draft);
   restoreMark(draft, caret);
   if (Set.of("INVALID","UNKNOWN","BUSY").contains(notice)) notice = "";
   saveAll();
  } catch (Exception invalid) {
   // The batch is still in the durable queue. A full SYNC and its idempotent retry can confirm it.
   problem130(draft, "INVALID");
  }
 }
 private boolean capture130(Draft d){
  if(!d.dirty()){d.leaseNeeded=false;return true;}
  try{if(!d.replica.prepare(d.text)){d.leaseNeeded=true;return false;}d.leaseNeeded=false;d.capturedAt=System.nanoTime();return true;}
  catch(Exception failure){d.blocked=true;notice="LOCAL_LIMIT";return false;}
 }
 private void problem130(Draft d,String result){
  notice=result;if(result.equals("INVALID"))d.resync130=true;if(result.equals("DENIED"))d.accessBlocked=true;else if(Set.of("MISSING","NOT_TEXT","STALE_FILE","LEASE").contains(result))d.accessBlocked=false;if(Set.of("DENIED","MISSING","NOT_TEXT","STALE_FILE","LEASE").contains(result)){d.blocked=true;d.editable=false;}
  else d.retryAfter=System.nanoTime()+2_000_000_000L;
 }
 boolean matches(Map<String,String> data){
  return actor.toString().equals(data.get("actor"))
      &&project.equals(data.get("project"))&&Objects.equals(store,data.get("store"));
 }
 private void denyWorkspace(){
  clearPresence();
  presenceDenied=true;
  visibleFiles=List.of();
  for(Draft d:drafts.values()){d.blocked=d.accessBlocked=true;d.editable=false;d.retryAfter=System.nanoTime()+2_000_000_000L;}
  notice="DENIED";
  lockWrites();
  saveAll();
 }
 private void event130(Map<String,String> data){
  if(!matches(data))return;
  if("DENIED".equals(data.get("result"))){denyWorkspace();return;}
  String kind=data.get("event130");
  if("catalog".equals(kind)){metadata130(data);return;}
  if(presenceDenied)return;
  if(data.containsKey("caretRemove151")){
   String removed=data.get("caretRemove151");
   caretView151.remove(removed);
   peerMotion.remove("0|"+removed);
   peerMotion.remove("1|"+removed);
  }
  if(data.containsKey("caretDelta151")){
   try{caretView151.delta(data.get("caretDelta151"),Long.parseLong(data.get("caretSequence151")),data.get("caretSession151"));}
   catch(NumberFormatException ignored){}
   return;
  }
  if("pointer149".equals(kind)){
   String delta=data.getOrDefault("pointerDelta149","");
   if(data.containsKey("pointerSerial175")){
    try{pointerView149.orderedDelta175(delta,Long.parseLong(data.get("pointerSerial175")),data.get("pointerEpoch175"));}
    catch(NumberFormatException ignored){}
   }else pointerView149.delta(delta);
   return;
  }
  if("presence".equals(kind)){acceptPresence(data);return;}
  if("document".equals(kind)){
   var draft=drafts.get(data.get("path"));if(draft==null)return;
   file(data,false,false);
  }
 }
 private void metadata130(Map<String,String> data){
  if(!"OK".equals(data.get("result"))){
   if("DENIED".equals(data.get("result")))denyWorkspace();
   else notice=data.getOrDefault("result","INVALID");
   return;
  }
  if(!matches(data))return;
  presenceDenied=false;
  acceptPresence(data);
  applyMetadata(data);
  if(!data.containsKey("files"))return;var visible=new HashSet<String>();for(String row:data.get("files").split("\n")){String[] fields=row.split("\\|",3);if(fields.length==3)visible.add(fields[0]);}
  for(Draft d:drafts.values())if(!visible.contains(d.path)){d.blocked=d.accessBlocked=true;d.editable=false;notice="STALE_FILE";}
 }
 private void applyMetadata(Map<String,String> data) {
  var merged = new TreeMap<>(meta);
  merged.putAll(data);
  merged.remove("event130");
  stripTransientResponse(merged);
  meta = Map.copyOf(merged);
  if (data.containsKey("files")) visibleFiles = readableFiles(data);
  updateColor(data);
 }

 void tick() {
  if (closed) return;
  client.tick();
  pointerClient149.tick();
  caretClient151.tick();
  long now=System.nanoTime();
  for(Draft d:drafts.values()){
   changed132(d.path);
   if(!d.blocked&&d.editable&&d.dirty()&&now-d.capturedAt>=50_000_000L)capture130(d);
  }
  for(int n=0;n<2;n++)if(boxes[n]!=null&&displayed[n]!=null){Draft d=displayed[n];boxes[n].setWriteEnabled(writable132(d.path));}
  caret151(now);
  pointer149(now);
  if(now-cacheAt>500_000_000L){cacheAt=now;saveAll();}
  if (!idle()) return;
  int focused=boxes[1]!=null&&boxes[1].isFocused()?1:0;Draft primary=displayed[focused];
  var edits=drafts.values().stream().filter(d->!d.staging148&&!d.blocked&&d.editable&&!draftLoads.containsKey(d.path)&&now>=d.retryAfter&&(d.replica.pending()||d.dirty()||d.leaseNeeded)).toList();
  var background=drafts.values().stream().filter(d->(d!=primary||d.accessBlocked||d.resync130)&&(!d.blocked||d.accessBlocked)&&now>=d.retryAfter).toList();
  var lane=schedule130.next(now,!edits.isEmpty(),primary!=null&&!primary.blocked&&!primary.resync130&&now>=primary.retryAfter&&(!"true".equals(meta.get("caret151"))||now-caretRecovery151>=1_200_000_000L),!background.isEmpty(),true,settled() && sourceLink.due());
  if(lane==null)return;
  switch(lane){
   case EDIT->submit(edits.get(Math.floorMod(edit130++,edits.size())));
   case PRESENCE->{caretRecovery151=now;if("true".equals(meta.get("caret151")))send("SYNC",known148(primary),a->{if("OK".equals(a.get("result")))file(a,false,false);else problem130(primary,a.getOrDefault("result","INVALID"));});else poll130(primary);}
   case BACKGROUND->{Draft d=background.get(Math.floorMod(background130++,background.size()));send("SYNC",d.resync130?Map.of("path",d.path):known148(d),a->{if("OK".equals(a.get("result")))file(a,false,false);else problem130(d,a.getOrDefault("result","INVALID"));});}
   case CATALOG->send("VIEW",Map.of(),this::metadata130);
   case SOURCE->sourceLink.sync(()->{},()->{});
  }
 }
 private void poll130(Draft d){
  if(actor==null||d==null)return;
  capture130(d);var ids=d.replica.document().visibleIds();int[] selection=d.doc.orderedSelection();
  int cp=selection==null?cursor(d.doc):offset(d.doc,selection[0],selection[1]);int end=selection==null?cp:offset(d.doc,selection[2],selection[3]);
  var anchor=cp<=0||ids.isEmpty()?CollaborativeDocument121.ROOT:ids.get(Math.min(cp,ids.size())-1);
  var selected=end<=0||ids.isEmpty()?CollaborativeDocument121.ROOT:ids.get(Math.min(end,ids.size())-1);
  // Pending local IDs are not known by the server until EDIT is acknowledged. Use confirmed anchors.
  anchor=d.replica.confirmedAnchor130(anchor);selected=d.replica.confirmedAnchor130(selected);
  var fields=new TreeMap<>(Map.of("path",d.path,"anchor",WorkspaceCodec122.id(anchor),"selection",WorkspaceCodec122.id(selected),"color",Integer.toString(color),"sequence",Long.toString(++sequence),"session",presence.toString(),"editing",Boolean.toString(d.dirty()||d.replica.pending())));
  fields.putAll(known148(d));if(!"true".equals(meta.get("pointer149")))mouseFields148(d,fields);send("POLL",fields,a->{if("OK".equals(a.get("result")))file(a,false,false);else problem130(d,a.getOrDefault("result","INVALID"));});
 }
 private record Mark(CollaborativeDocument121.Id caret,CollaborativeDocument121.Id start,CollaborativeDocument121.Id end){}
 private static int offset(EditorDocument d,int line,int col){return d.codePointOffset(line,col);}
 private static int cursor(EditorDocument d){return offset(d,d.cursorLine(),d.cursorCol());}
 private static CollaborativeDocument121.Id at(Draft d,int cp){var ids=d.replica.document().visibleIds();return cp<=0||ids.isEmpty()?CollaborativeDocument121.ROOT:ids.get(Math.min(cp,ids.size())-1);}
 private static Mark mark(Draft d){int[] sel=d.doc.orderedSelection();return new Mark(at(d,cursor(d.doc)),sel==null?null:at(d,offset(d.doc,sel[0],sel[1])),sel==null?null:at(d,offset(d.doc,sel[2],sel[3])));}
 private static int[] point(Draft d,CollaborativeDocument121.Id id){int cp=d.replica.document().position(id),line=0;for(;line<d.doc.lineCount()-1;line++){String s=d.doc.line(line);int n=s.codePointCount(0,s.length());if(cp<=n)break;cp-=n+1;}String s=d.doc.line(line);return new int[]{line,s.offsetByCodePoints(0,Math.max(0,Math.min(cp,s.codePointCount(0,s.length()))))};}
 private static void restoreMark(Draft d,Mark mark){try{int[] p=point(d,mark.caret);d.doc.setCursor(p[0],p[1]);if(mark.start!=null){int[] a=point(d,mark.start),b=point(d,mark.end);d.doc.startSelection(a[0],a[1]);d.doc.extendSelection(b[0],b[1]);}}catch(Exception ignored){}}
 private String mousePath148="";private int mouseLine148,mouseCol148,mouseDx148,mouseDy148;
 private Map<String,String> known148(Draft d){if(!"true".equals(meta.get("sync148")))return Map.of("path",d.path);return Map.of("path",d.path,"epoch148",d.epoch,"known148",Long.toString(d.replica.confirmedRevision148()));}
 private void mouseFields148(Draft d,Map<String,String> fields){
  if(!"true".equals(meta.get("sync148")))return;
  fields.put("mouse148","");fields.put("dx148","0");fields.put("dy148","0");
  if(!d.path.equals(mousePath148))return;
  try{int cp=offset(d.doc,Math.min(mouseLine148,d.doc.lineCount()-1),mouseCol148);var id=d.replica.confirmedAnchor130(at(d,CaretSchedule151.project(d.doc.getValue(),d.replica.text(),cp)));fields.put("mouse148",WorkspaceCodec122.id(id));fields.put("dx148",Integer.toString(mouseDx148));fields.put("dy148",Integer.toString(mouseDy148));}catch(RuntimeException ignored){}
 }
 private long caretRecovery151;
 private void caret151(long now){
  if(actor==null||project.isEmpty()||!"true".equals(meta.get("caret151"))||caretClient151.busy()||client.blocksEdits())return;
  if(!(Minecraft.getInstance().screen instanceof com.fixmer.mared.gui2.shell.MaredShellScreen)||!Minecraft.getInstance().isWindowActive())return;
  int focus=boxes[1]!=null&&boxes[1].isFocused()?1:0;Draft d=displayed[focus];if(d==null||d.blocked||d.resync130)return;
  int[] selection=d.doc.orderedSelection();int cp=selection==null?cursor(d.doc):offset(d.doc,selection[0],selection[1]);int end=selection==null?cp:offset(d.doc,selection[2],selection[3]);
  String local=d.doc.getValue(),replica=d.replica.text();
  var anchor=d.replica.confirmedAnchor130(at(d,CaretSchedule151.project(local,replica,cp)));
  var selected=d.replica.confirmedAnchor130(at(d,CaretSchedule151.project(local,replica,end)));
  var fields=new TreeMap<>(Map.of("path",d.path,"epoch151",d.epoch,"anchor",WorkspaceCodec122.id(anchor),"selection",WorkspaceCodec122.id(selected),"color",Integer.toString(color),"editing",Boolean.toString(d.dirty()||d.replica.pending())));
  if(!caretSchedule151.take(now,fields.toString()))return;
  fields.put("sequence",Long.toString(++sequence));fields.put("session",presence.toString());
  caretClient151.send(WorkspaceClient122.request("CARET151",project,fields),answer->{if(!"OK".equals(answer.get("result")))caretSchedule151.retry();});
 }
 private long pointerSequence149,pointerAt149;private String pointerStamp149="";
 private void pointer149(long now){
  if(actor==null||project.isEmpty()||!"true".equals(meta.get("pointer149"))||(!"true".equals(meta.get("pointerStream154"))&&pointerClient149.busy())||client.blocksEdits()||now-pointerAt149<50_000_000L)return;
  if(!(Minecraft.getInstance().screen instanceof com.fixmer.mared.gui2.shell.MaredShellScreen)||!Minecraft.getInstance().isWindowActive())mousePath148="";
  Draft draft=drafts.get(mousePath148.isEmpty()?active:mousePath148);if(draft==null||draft.blocked)return;
  var fields=new TreeMap<String,String>();mouseFields148(draft,fields);fields.put("path",draft.path);fields.put("color",Integer.toString(color));
  String stamp=fields.toString();if(stamp.equals(pointerStamp149)&&now-pointerAt149<500_000_000L)return;
  pointerAt149=now;pointerStamp149=stamp;fields.put("session",presence.toString());fields.put("sequence",Long.toString(++pointerSequence149));
  if("true".equals(meta.get("pointerStream154"))){fields.put("stream154","true");if(!pointerClient149.stream154(WorkspaceClient122.request("POINTER149",project,fields)))pointerStamp149="";}
  else pointerClient149.send(WorkspaceClient122.request("POINTER149",project,fields),answer->{if(!"OK".equals(answer.get("result")))pointerStamp149="";});
 }
 private void renderPointers148(GuiGraphics g) {
  var font = Minecraft.getInstance().font;
  mousePath148="";
  var mc=Minecraft.getInstance();
  if (!(mc.screen instanceof com.fixmer.mared.gui2.shell.MaredShellScreen) || presenceDenied) return;
  var window=mc.getWindow();
  double mx=mc.mouseHandler.xpos()*window.getGuiScaledWidth()/window.getScreenWidth();
  double my=mc.mouseHandler.ypos()*window.getGuiScaledHeight()/window.getScreenHeight();
  String self=String.valueOf(actor);
  for (int pane=0; pane<boxes.length; pane++) {
   Draft d=displayed[pane];
   var box=boxes[pane];
   if (d==null || box==null || d.blocked || d.accessBlocked) continue;
   int left=box.getX(), top=box.getY(), width=box.getWidth(), height=box.getHeight();
   if (mc.isWindowActive() && mx>=left && mx<left+width && my>=top && my<top+height) {
    var pos=d.view.pixelToPos(mx,my,left,top,width,height,d.doc,font);
    var pixel=d.view.positionPixel148(pos[0],pos[1],left,top,width,d.doc,font);
    if (pixel!=null) {
     mousePath148=d.path;
     mouseLine148=pos[0];
     mouseCol148=pos[1];
     mouseDx148=Math.clamp((int)mx-pixel[0],-64,64);
     mouseDy148=Math.clamp((int)my-pixel[1],0,16);
    }
   }
   var samples=pointerView149.samples(d.path);
   if (samples.isEmpty()) continue;

   String surface=d.epoch+"/"+left+"/"+top+"/"+width+"/"+height+"/"+d.view.scrollLine();
   g.enableScissor(left+1,top+1,left+width-1,top+height-1);
   try {
    for (var sample:samples) {
     var pointer=sample.row();
     if (pointer.actor().equals(self)) continue;
     int[] point;
     try { point=pointerPoint154(d,sample.anchor()); }
     catch (IllegalArgumentException unknownAnchor) { continue; }
     var pixel=d.view.positionPixel148(point[0],point[1],left,top,width,d.doc,font);
     if (pixel==null) continue;
     var smooth=pointerView149.position(pointer.actor(),pane,surface,pixel[0]+pointer.dx(),pixel[1]+pointer.dy());
     int x=smooth[0], y=smooth[1], rgb=0xff000000|pointer.rgb();
     for (var run:com.fixmer.genesis.technology.editor.PointerGlyph149.RUNS) {
      int ink=run.ink()==1?0xff101010:run.ink()==2?rgb:0xfffafafa;
      g.fill(x+run.x(),y+run.y(),x+run.x()+run.length(),y+run.y()+1,ink);
     }
     g.fill(x+12,y+14,x+16+font.width(pointer.label()),y+25,0xd0202020);
     g.drawString(font,pointer.label(),x+14,y+16,rgb,false);
    }
   } finally {
    g.disableScissor();
   }
  }
 }
 private static int[] pointerPoint154(Draft d,CollaborativeDocument121.Id anchor){
  return d.doc.codePointPosition(projection(d).map(d.replica.document().position(anchor)));
 }

 private static CaretSchedule151.Projection projection(Draft d){
  String source=d.replica.text(),target=d.doc.getValue();
  if(d.projection==null||d.projectionSource!=source||d.projectionTarget!=target){
   d.projection=CaretSchedule151.between(source,target);
   d.projectionSource=source;d.projectionTarget=target;
  }
  return d.projection;
 }

 private final LinkedHashMap<String,PointerView149.Motion> peerMotion=new LinkedHashMap<>(64,.75f,true);
 private void peerCursors(GuiGraphics g){
  var font = Minecraft.getInstance().font;
  long now=System.nanoTime();
  var carets=visibleCarets();
  String self=String.valueOf(actor);
  for(int n=0;n<2;n++){
   Draft d=displayed[n];var box=boxes[n];
   if(d==null||box==null||d.blocked||d.accessBlocked)continue;
   var rows=carets.at(d.path);
   if(rows.isEmpty())continue;
   var mapping=projection(d);
   String surface=d.path+"|"+d.epoch+"|"+d.view.scrollLine()+"|"+box.getX()+"|"+box.getY()+"|"+box.getWidth()+"|"+box.getHeight();
   for(var row:rows){
    if(row.actor().equals(self))continue;
    try{
     int a=mapping.map(d.replica.document().position(row.anchor()));
     int b=mapping.map(d.replica.document().position(row.selection()));
     var motion=peerMotion.computeIfAbsent(n+"|"+row.actor(),key->new PointerView149.Motion());
     if(peerMotion.size()>128)peerMotion.pollFirstEntry();
     d.view.renderPeer122(g,font,box.getX(),box.getY(),box.getWidth(),box.getHeight(),d.doc,a,b,
      row.rgb(),row.label(),(x,y)->motion.position(surface,x,y,now,.05));
    }catch(IllegalArgumentException unknownAnchor){}
   }
  }
 }
}
