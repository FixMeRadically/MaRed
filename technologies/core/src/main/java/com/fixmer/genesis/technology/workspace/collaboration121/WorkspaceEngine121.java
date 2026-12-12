package com.fixmer.genesis.technology.workspace.collaboration121;
import java.io.*;import java.nio.charset.StandardCharsets;import java.nio.file.*;import java.util.*;
import static com.fixmer.genesis.technology.workspace.collaboration121.WorkspacePolicy121.Capability;
/** New opt-in backend; NO network, editor, Gradle or supervisor registration in patch121.
 * Each acknowledged mutation has a forced journal frame. Revision CAS prevents stale whole-file actions. */
public final class WorkspaceEngine121 implements AutoCloseable {
 private static final int MAGIC=0x47573121,DELTA_MAGIC=0x47574431,MAX_FILES=64;
 private static final int CHECKPOINT_INTERVAL=64;
 private static final int DELTA_EDIT=1,DELTA_LEASE=2;
 private final UUID project,owner;private final WorkspaceJournal121 journal;
 private State state;private boolean closed;
 private final LinkedHashMap<String,Long> historicalPaths=new LinkedHashMap<>();
 private final List<IndexedChange> timeline = new ArrayList<>();
 private final NavigableSet<Long> checkpoints=new TreeSet<>();
 private long firstRevision, lastReviewChange;
 private record IndexedChange(HistoryRow131 row, boolean restorable) {}
 private record EditDelta(String path,CollaborativeDocument121.Batch batch,int sizeChange) {}

 private record Deletion(UUID actor,String path,long revision,String hash,long deadline){}
 private final Map<UUID,Deletion> deletionTickets=new HashMap<>();
 public record Change(String path,String kind,String beforeHash,String afterHash){}
 public record CatalogFile(String path,boolean text,String hash) {}
 private record CachedFile(Object source,CatalogFile entry) {}
 private final TreeMap<String,CachedFile> catalog = new TreeMap<>();
 private Map<String,String> approvedHashes = Map.of();
 private WorkspaceRelease121.Snapshot catalogRelease;
 private long catalogRevision;

 private void refreshCatalog() {
  if (catalogRevision==state.revision) return;
  var paths=paths(state);
  catalog.keySet().retainAll(paths);
  for (String path:paths) {
   var document=state.text.get(path);
   Object source=document==null ? state.assets.get(path) : document;
   var previous=catalog.get(path);
   if (previous==null || previous.source!=source) catalog.put(path,new CachedFile(source,
           new CatalogFile(path,document!=null,file(state,path).contentHash())));
  }
  if (catalogRelease!=state.release) {
   var hashes=new TreeMap<String,String>();
   if (state.release!=null) state.release.files().forEach((path,file) -> hashes.put(path,file.contentHash()));
   approvedHashes=Map.copyOf(hashes);
   catalogRelease=state.release;
  }
  catalogRevision=state.revision;
 }

 /** File listing without materializing source bytes for every connected viewer. */
 public synchronized List<CatalogFile> catalog(UUID actor) {
  refreshCatalog();
  return catalog.values().stream().map(CachedFile::entry)
          .filter(entry -> state.policy.allows(actor,Capability.READ,entry.path)).toList();
 }

 public synchronized List<Change> changes(UUID actor) {
  refreshCatalog();
  var paths=new TreeSet<>(approvedHashes.keySet());
  paths.addAll(catalog.keySet());
  var result=new ArrayList<Change>();
  for (String path:paths) {
   if (!state.policy.allows(actor,Capability.READ,path)) continue;
   var current=catalog.get(path);
   String before=approvedHashes.getOrDefault(path,""), after=current==null ? "" : current.entry.hash;
   if (!before.equals(after)) result.add(new Change(path,before.isEmpty() ? "ADDED"
           : current==null ? "DELETED" : "MODIFIED",before,after));
  }
  return List.copyOf(result);
 }
 public synchronized UUID reviewDeletion(UUID actor,long expected,String path){exact(expected);state.policy.require(actor,Capability.DELETE,path);var file=files(state).get(path);if(file==null)throw new IllegalArgumentException("MISSING");long now=System.nanoTime();deletionTickets.entrySet().removeIf(e->now-e.getValue().deadline>=0);if(deletionTickets.size()>=32)throw new IllegalStateException("LIMIT");UUID ticket=UUID.randomUUID();deletionTickets.put(ticket,new Deletion(actor,path,expected,WorkspaceRelease121.sha(file.bytes()),now+60_000_000_000L));return ticket;}
 public synchronized void deleteReviewed(UUID actor,long expected,String path,UUID ticket)throws IOException{exact(expected);state.policy.require(actor,Capability.DELETE,path);if(state.text.containsKey(path))state.policy.require(actor,Capability.ERASE_CODE,path);var t=deletionTickets.get(ticket);var f=files(state).get(path);if(t==null||!t.actor.equals(actor)||!t.path.equals(path)||t.revision!=expected||System.nanoTime()-t.deadline>=0||f==null||!t.hash.equals(WorkspaceRelease121.sha(f.bytes())))throw new SecurityException("DELETE_REVIEW_REQUIRED");var n=copy();n.text.remove(path);n.epochs.remove(path);n.assets.remove(path);commit(n,actor,"DELETE");deletionTickets.remove(ticket);}

 private static final class State {long highwater;long revision;int snapshotSize;UUID actor;String action;WorkspacePolicy121 policy;TreeMap<String,CollaborativeDocument121> text=new TreeMap<>();TreeMap<String,UUID> epochs=new TreeMap<>();TreeMap<String,WorkspaceRelease121.File> assets=new TreeMap<>();WorkspaceRelease121.Snapshot release;WorkspaceRelease121.Approval approval;}
 public record Event(long revision,UUID actor,String action){}
 public record HistoryVersion(Event event,boolean restorable){}
 public record HistoryPage(List<HistoryVersion> versions,long before){public HistoryPage{versions=List.copyOf(versions);}}
 private static Set<String> paths(State snapshot) {
  var result = new TreeSet<>(snapshot.text.keySet());
  result.addAll(snapshot.assets.keySet());
  return result;
 }

 private static WorkspaceRelease121.File file(State snapshot, String path) {
  if (snapshot == null) return null;
  var asset = snapshot.assets.get(path);
  if (asset != null) return asset;
  var document = snapshot.text.get(path);
  return document == null ? null : new WorkspaceRelease121.File(path,
          Math.max(1,document.revision()+1),document.text().getBytes(StandardCharsets.UTF_8));
 }

 private static boolean changed(State before, State after, String path) {
  if (before == null) return true;
  var oldText = before.text.get(path);
  var newText = after.text.get(path);
  if (oldText != null && newText != null) {
   if (oldText == newText) return false;
   if (oldText.revision() != newText.revision()) return true;
   if (Objects.equals(before.epochs.get(path),after.epochs.get(path))) return false;
   return !oldText.text().equals(newText.text());
  }
  var oldFile = file(before,path);
  var newFile = file(after,path);
  return oldFile != newFile && (oldFile == null || newFile == null || !same(oldFile,newFile));
 }

 private void rememberHistory(State before, State next) {
  var paths = paths(next);
  for (String path : paths) {
   historicalPaths.remove(path);
   historicalPaths.put(path,next.revision);
  }
  while (historicalPaths.size()>4096) historicalPaths.remove(historicalPaths.keySet().iterator().next());
  if (before != null) paths.addAll(paths(before));
  for (String path : paths) {
   if (changed(before,next,path)) timeline.add(new IndexedChange(
           new HistoryRow131(next.revision,next.actor,next.action,path),
           next.text.containsKey(path)||next.assets.containsKey(path)));
  }
 }

 /** Bounded derived index. The journal remains the authority. */
 public synchronized List<String> deletedFiles(UUID actor) {
  return historicalPaths.sequencedKeySet().reversed().stream()
          .filter(path -> !state.text.containsKey(path) && !state.assets.containsKey(path)
                  && state.policy.allows(actor,Capability.VIEW_HISTORY,path)).limit(64).toList();
 }

 public synchronized HistoryPage historyPage(UUID actor,String path,long before,int limit) throws IOException {
  state.policy.require(actor,Capability.VIEW_HISTORY,path);
  if (before<1 || limit<1 || limit>128) throw new IllegalArgumentException("HISTORY_PAGE");
  var page = new ArrayList<HistoryVersion>();
  for (var change : timeline.reversed()) {
   var row = change.row;
   if (row.revision>=before || !row.path.equals(path)) continue;
   if (page.size()==limit) return new HistoryPage(page,page.getLast().event.revision);
   page.add(new HistoryVersion(new Event(row.revision,row.actor,row.action),change.restorable));
  }
  return new HistoryPage(page,0);
 }
 /** A reviewed maintenance operation: same visible text, new identity, history retained. */
 public synchronized void compact(UUID actor,long expected,String path)throws IOException{
  exact(expected);state.policy.require(actor,Capability.EDIT,path);state.policy.require(actor,Capability.RESTORE,path);
  var source=state.text.get(path);if(source==null)throw new IllegalArgumentException("NOT_TEXT");
  var next=copy();var document=new CollaborativeDocument121();int[] points=source.text().codePoints().toArray();
  for(int start=0;start<points.length;start+=4096){String part=new String(points,start,Math.min(4096,points.length-start));document.apply(document.replace(actor,start,start,part));}
  next.text.put(path,document);next.epochs.put(path,UUID.randomUUID());commit(next,actor,"COMPACT");
 }
 public WorkspaceEngine121(Path journalPath,UUID project,UUID owner)throws IOException{
  this.project=Objects.requireNonNull(project);this.owner=Objects.requireNonNull(owner);journal=new WorkspaceJournal121(journalPath);
  try {
   var records=journal.records();
   if (records.isEmpty()) {
    state=new State();
    state.revision=1;
    state.actor=owner;
    state.action="CREATE";
    state.policy=new WorkspacePolicy121(owner);
    byte[] initial=encode(state);
    journal.append(initial);
    state.snapshotSize=initial.length;
    checkpoints.add(state.revision);
    firstRevision=lastReviewChange=1;
   } else {
    for (byte[] bytes:records) {
     boolean delta=isDelta(bytes);
     State next=delta?decodeDelta(state,bytes):decode(bytes);
     if (!delta) checkpoints.add(next.revision);
     if (state==null) firstRevision=next.revision;
     else if (next.revision!=state.revision+1) throw new IOException("REVISION_CHAIN");
     rememberHistory(state,next);
     if (state==null || !"LEASE".equals(next.action)) lastReviewChange=next.revision;
     state=next;
    }
   }
  } catch (Exception failure) {
   try { journal.close(); } catch (IOException cleanup) { failure.addSuppressed(cleanup); }
   if (failure instanceof IOException io) throw io;
   throw new IOException("CORRUPT",failure);
  }
 }
 private State copy()throws IOException{
  if(closed)throw new IOException("CLOSED");
  return copy(state);
 }
 private static State copy(State source){
  var n=new State();n.highwater=source.highwater;n.revision=source.revision;n.actor=source.actor;n.action=source.action;
  // Existing documents are shared until a transaction replaces one.
  n.policy=WorkspacePolicy121.restore(source.policy.snapshot());n.text.putAll(source.text);
  n.epochs.putAll(source.epochs);n.assets.putAll(source.assets);n.release=source.release;n.approval=source.approval;return n;
 }
 private void commit(State next,UUID actor,String action)throws IOException{
  commit(next,actor,action,null);
 }
 private void commit(State next,UUID actor,String action,EditDelta edit)throws IOException {
  if (state.revision==Long.MAX_VALUE) throw new IOException("LIMIT");
  next.revision=state.revision+1;
  next.actor=actor;
  next.action=action;
  boolean lease=action.equals("LEASE");
  boolean delta=(edit!=null || lease) && state.snapshotSize>0
    && next.revision-checkpoints.getLast()<CHECKPOINT_INTERVAL;

  journal.append(encodeCommit(next,edit,delta));
  if (!delta) checkpoints.add(next.revision);
  rememberHistory(state,next);
  state=next;
  if (!lease) lastReviewChange=next.revision;
 }

 private byte[] encodeCommit(State next,EditDelta edit,boolean delta)throws IOException {
  if (!delta) {
   byte[] snapshot=encode(next);
   next.snapshotSize=snapshot.length;
   return snapshot;
  }
  int editSize=edit==null?0:edit.sizeChange();
  next.snapshotSize=state.snapshotSize+next.action.length()-state.action.length()+editSize;
  if (next.snapshotSize>WorkspaceJournal121.MAX_RECORD) throw new IOException("STATE_LIMIT");
  return encodeDelta(next,edit);
 }
 private void exact(long revision){if(closed)throw new IllegalStateException("CLOSED");if(state.revision!=revision)throw new IllegalStateException("CONFLICT");}
 public synchronized long revision(){return state.revision;}
 public synchronized WorkspacePolicy121.Snapshot policy(){return state.policy.snapshot();}
 public synchronized void grant(UUID actor,long expected,UUID target,WorkspacePolicy121.Member member)throws IOException{exact(expected);var n=copy();n.policy.grant(actor,n.policy.revision(),target,member);n.approval=null;commit(n,actor,"GRANT");}
 public synchronized void revoke(UUID actor,long expected,UUID target)throws IOException{exact(expected);var n=copy();n.policy.revoke(actor,n.policy.revision(),target);n.approval=null;commit(n,actor,"REVOKE");}
 public synchronized void createText(UUID actor,long expected,String path,String text)throws IOException {
  exact(expected);
  path=WorkspacePolicy121.path(path);
  state.policy.require(actor,Capability.CREATE,path);
  if (collision(state,path) || state.text.size()+state.assets.size()>=MAX_FILES)
   throw new IllegalArgumentException("EXISTS_OR_LIMIT");
  var next=copy();
  addText(next,actor,path,text);
  commit(next,actor,"CREATE_TEXT");
 }

 /** One durable transaction for a reviewed import; existing files are never overwritten. */
 public synchronized void createTexts126(UUID actor,long expected,Map<String,String> texts)throws IOException {
  exact(expected);
  if (texts.isEmpty() || texts.size()+state.text.size()+state.assets.size()>MAX_FILES)
   throw new IllegalArgumentException("LIMIT");
  var next=copy();
  for (var entry:new TreeMap<>(texts).entrySet()) {
   String path=WorkspacePolicy121.path(entry.getKey());
   state.policy.require(actor,Capability.CREATE,path);
   if (collision(next,path)) throw new IllegalArgumentException("EXISTS_OR_LIMIT");
   addText(next,actor,path,entry.getValue());
  }
  commit(next,actor,"IMPORT_TEXT126");
 }

 private static void addText(State next,UUID actor,String path,String text) {
  if (text.codePointCount(0,text.length())>16384) throw new IllegalArgumentException("TEXT_LIMIT");
  int[] points=text.codePoints().toArray();
  var document=new CollaborativeDocument121();
  for (int start=0;start<points.length;start+=4096) {
   String part=new String(points,start,Math.min(4096,points.length-start));
   document.apply(document.replace(actor,start,start,part));
  }
  next.text.put(path,document);
  next.epochs.put(path,UUID.randomUUID());
 }
 @FunctionalInterface
 public interface EditValidation {
  void check(String text, CollaborativeDocument121.Snapshot snapshot) throws IOException;
 }

 /** A CRDT edit is copied and validated before the durable commit. Other files are shared. */
 public synchronized boolean edit(UUID actor, String path, CollaborativeDocument121.Batch batch,
                                  EditValidation validate) throws IOException {
  if(closed) throw new IOException("CLOSED");
  state.policy.require(actor, Capability.EDIT, path);
  if(!batch.deletes().isEmpty()) state.policy.require(actor, Capability.ERASE_CODE, path);
  if(!actor.equals(batch.actor())) throw new SecurityException("ACTOR");
  var original=state.text.get(path);
  if(original==null) throw new IllegalArgumentException("NOT_TEXT");
  if(original.containsBatch150(batch)) return false;

  var edited=original.copy();
  if(!edited.apply(batch)) return false;
  validate.check(edited.text(), edited.snapshot());
  var next=copy();
  next.text.put(path, edited);
  commit(next,actor,"EDIT",new EditDelta(path,batch,edited.journalNodeBytes()-original.journalNodeBytes()));
  return true;
 }

 public synchronized boolean edit(UUID actor, String path, CollaborativeDocument121.Batch batch) throws IOException {
  return edit(actor, path, batch, (text,snapshot)->{});
 }
 public synchronized boolean isText(String path){return state.text.containsKey(path);}
 public synchronized int position149(UUID actor,String path,CollaborativeDocument121.Id anchor){state.policy.require(actor,Capability.READ,path);var document=state.text.get(path);if(document==null)throw new IllegalArgumentException("NOT_TEXT");return document.position(anchor);}
 public synchronized CollaborativeDocument121.Snapshot document(UUID actor,String path){state.policy.require(actor,Capability.READ,path);var d=state.text.get(path);if(d==null)throw new IllegalArgumentException("NOT_TEXT");return d.snapshot();}
 public synchronized WorkspaceRelease121.File file149(UUID actor,String path){state.policy.require(actor,Capability.READ,path);var asset=state.assets.get(path);if(asset!=null)return asset;var text=state.text.get(path);return text==null?null:new WorkspaceRelease121.File(path,Math.max(1,text.revision()+1),text.text().getBytes(StandardCharsets.UTF_8));}
 public synchronized Map<String,WorkspaceRelease121.File> files(UUID actor){var all=files(state);all.entrySet().removeIf(e->!state.policy.allows(actor,Capability.READ,e.getKey()));return Map.copyOf(all);}
 /** Atomic whole-model CAS, including migration from an older short text document. */
 public synchronized void putModel147(UUID actor,String path,String expected,byte[] bytes)throws IOException{
  com.fixmer.genesis.technology.workspace.live122.WorkspaceModels147.path(path);
  com.fixmer.genesis.technology.workspace.live122.WorkspaceModels147.validate(bytes);
  state.policy.require(actor,Capability.READ,path);var current=files(state).get(path);
  String actual=current==null?"":WorkspaceRelease121.sha(current.bytes());
  if(!actual.equals(expected))throw new IllegalStateException("MODEL_CONFLICT147");
  state.policy.require(actor,current==null?Capability.CREATE:Capability.EDIT,path);
  if(current!=null)state.policy.require(actor,Capability.ERASE_CODE,path);
  if(current==null&&(collision(state,path)||state.text.size()+state.assets.size()>=MAX_FILES))throw new IllegalArgumentException("EXISTS_OR_LIMIT");
  if(actual.equals(WorkspaceRelease121.sha(bytes)))return;
  var n=copy();n.text.remove(path);n.epochs.remove(path);n.assets.put(path,new WorkspaceRelease121.File(path,state.revision+1,bytes));commit(n,actor,"MODEL147");
 }
 public synchronized void putAsset(UUID actor,long expected,String path,byte[] bytes)throws IOException{
  exact(expected);path=WorkspacePolicy121.path(path);boolean exists=state.assets.containsKey(path);state.policy.require(actor,exists?Capability.EDIT:Capability.CREATE,path);if(state.text.containsKey(path)||!exists&&collision(state,path)||!exists&&state.text.size()+state.assets.size()>=MAX_FILES)throw new IllegalArgumentException("EXISTS_OR_LIMIT");var n=copy();n.assets.put(path,new WorkspaceRelease121.File(path,state.revision+1,bytes));commit(n,actor,"ASSET");
 }
 /** Old unreviewed API deliberately fails closed. */
 public synchronized void delete(UUID actor,long expected,String path)throws IOException{throw new SecurityException("DELETE_REVIEW_REQUIRED");}
 public synchronized void rename(UUID actor,long expected,String path,String target)throws IOException{exact(expected);target=WorkspacePolicy121.path(target);state.policy.require(actor,Capability.DELETE,path);state.policy.require(actor,Capability.CREATE,target);var n=copy();if(collision(n,target))throw new IllegalArgumentException("EXISTS");if(n.text.containsKey(path)){n.text.put(target,n.text.remove(path));n.epochs.put(target,n.epochs.remove(path));}else{var a=n.assets.remove(path);if(a==null)throw new IllegalArgumentException("MISSING");n.assets.put(target,new WorkspaceRelease121.File(target,state.revision+1,a.bytes()));}commit(n,actor,"RENAME");}
 public synchronized List<Event> history(UUID actor,String path) throws IOException {
  state.policy.require(actor,Capability.VIEW_HISTORY,path);
  return timeline.stream().map(IndexedChange::row).filter(row -> row.path.equals(path))
          .map(row -> new Event(row.revision,row.actor,row.action)).toList();
 }

 public record HistoryRow131(long revision,UUID actor,String action,String path) {}
 public record HistoryLog131(List<HistoryRow131> rows,long before) {}

 public synchronized HistoryLog131 historyLog131(UUID actor,String query,String author,String action,long before) throws IOException {
  if (query.length()>120) throw new IllegalArgumentException("QUERY");
  String needle=query.toLowerCase(Locale.ROOT);
  var page = new ArrayList<HistoryRow131>();
  for (var change:timeline.reversed()) {
   var row=change.row;
   if (row.revision>=before || !author.isEmpty()&&!row.actor.toString().equals(author)
           || !action.isEmpty()&&!row.action.equals(action) || !row.path.toLowerCase(Locale.ROOT).contains(needle)
           || !state.policy.allows(actor,Capability.VIEW_HISTORY,row.path)
           || !state.policy.panel(actor,WorkspacePolicy121.Panel.CODE,row.path)
           || !state.policy.panel(actor,WorkspacePolicy121.Panel.HISTORY,row.path)) continue;
   if (page.size()>=32 && row.revision!=page.getLast().revision)
    return new HistoryLog131(List.copyOf(page),page.getLast().revision);
   page.add(row);
  }
  return new HistoryLog131(List.copyOf(page),0);
 }

 private State historical(long revision) throws IOException {
  if (revision<firstRevision || revision>state.revision) throw new IllegalArgumentException("HISTORY");
  if (revision==state.revision) return state;
  long checkpoint=checkpoints.floor(revision);
  int index=Math.toIntExact(checkpoint-firstRevision);
  State restored=decode(journal.record(index));
  for (long position=checkpoint;position<revision;position++)
   restored=decodeDelta(restored,journal.record(++index));
  return restored;
 }

 public record HistoryDiff129(WorkspaceRelease121.File before,WorkspaceRelease121.File after) {}

 public synchronized HistoryDiff129 historyDiff129(UUID actor,String path,long revision) throws IOException {
  state.policy.require(actor,Capability.VIEW_HISTORY,path);
  var after = historical(revision);
  var before = revision==firstRevision ? null : historical(revision-1);
  return new HistoryDiff129(file(before,path),file(after,path));
 }
 public synchronized void restore(UUID actor,long expected,String path,long historicalRevision)throws IOException{
  exact(expected);state.policy.require(actor,Capability.RESTORE,path);if(com.fixmer.genesis.technology.creation.BlockbenchDocument146.validPath(path)){state.policy.require(actor,Capability.EDIT,path);state.policy.require(actor,Capability.ERASE_CODE,path);}State source=historical(historicalRevision);if(state.text.containsKey(path)&&(!source.text.containsKey(path)||!com.fixmer.genesis.technology.workspace.live122.WorkspaceColorMath131.insertionOnly(state.text.get(path).text(),source.text.get(path).text())))state.policy.require(actor,Capability.ERASE_CODE,path);var n=copy();n.text.remove(path);n.assets.remove(path);if(collision(n,path))throw new IllegalArgumentException("PATH_COLLISION");if(source.text.containsKey(path))n.text.put(path,source.text.get(path));else if(source.assets.containsKey(path))n.assets.put(path,source.assets.get(path));else throw new IllegalArgumentException("HISTORY_PATH");if(n.text.size()+n.assets.size()>MAX_FILES)throw new IllegalArgumentException("LIMIT");if(n.text.containsKey(path))n.epochs.put(path,UUID.randomUUID());else n.epochs.remove(path);commit(n,actor,"RESTORE");
 }
 private void reviewRevision(long expected) {
  if (closed) throw new IllegalStateException("CLOSED");
  // Reserving text IDs is durable but does not change the contents or rights shown in review.
  if (expected<lastReviewChange || expected>state.revision) throw new IllegalStateException("CONFLICT");
 }

 public synchronized boolean canApprove(UUID actor, WorkspaceRelease121.Snapshot candidate) {
  if (candidate.files().keySet().stream().anyMatch(path -> !canApprovePath(actor,path)))
   return false;
  return state.release==null || state.release.files().keySet().stream().filter(path -> !candidate.files().containsKey(path))
          .allMatch(path -> canApprovePath(actor,path));
 }

 private boolean canApprovePath(UUID actor,String path) {
  return state.policy.allows(actor,Capability.APPROVE,path)
          && state.policy.panel(actor,WorkspacePolicy121.Panel.RELEASES,path)
          && state.policy.panel(actor,WorkspacePolicy121.Panel.CODE,path);
 }

 /** Selected paths overlay last approved build. Unselected edits stay drafts; selected deletions are explicit. */
 public synchronized WorkspaceRelease121.Snapshot preview(UUID actor,long expected,Set<String> selected){
  reviewRevision(expected);if(selected.isEmpty()||selected.size()>MAX_FILES*2)throw new IllegalArgumentException("SELECTION");var result=new TreeMap<String,WorkspaceRelease121.File>();if(state.release!=null)result.putAll(state.release.files());var working=files(state);
  for(String p:selected){state.policy.require(actor,Capability.SELECT_FILES,p);state.policy.require(actor,Capability.READ,p);if(working.containsKey(p))result.put(p,working.get(p));else if(result.remove(p)==null)throw new IllegalArgumentException("MISSING");}
  // Cannot leak previously approved content through preview after access restrictions change.
  for(String p:result.keySet())state.policy.require(actor,Capability.READ,p);
  return WorkspaceRelease121.freeze(project,state.revision,actor,result);
 }
 public synchronized void approve(UUID reviewer,long expected,WorkspaceRelease121.Snapshot candidate)throws IOException{
  reviewRevision(expected);if(!project.equals(candidate.project())||candidate.revision()!=expected)throw new IllegalStateException("STALE_RELEASE");
  // Candidate must consist exclusively of current working data or exact retained baseline files.
  var working=files(state);for(var e:candidate.files().entrySet()){var f=working.get(e.getKey());var old=state.release==null?null:state.release.files().get(e.getKey());if(!same(f,e.getValue())&&!same(old,e.getValue()))throw new SecurityException("FORGED_FILE");}
  if(!canApprove(reviewer,candidate))throw new SecurityException("DENIED");
  var n=copy();n.approval=WorkspaceRelease121.approve(n.policy,reviewer,candidate);n.release=candidate;commit(n,reviewer,"APPROVE");
 }
 public record ClockRange(long first,long last){}
 public synchronized UUID epoch(UUID actor,String path){state.policy.require(actor,Capability.READ,path);if(!state.text.containsKey(path))throw new IllegalArgumentException("NOT_TEXT");return state.epochs.get(path);}
 public synchronized ClockRange reserve(UUID actor,String path,int count)throws IOException{state.policy.require(actor,Capability.EDIT,path);if(count<1||count>4096||!state.text.containsKey(path))throw new IllegalArgumentException("LEASE");long clock=state.highwater;for(var d:state.text.values())clock=Math.max(clock,d.maxClock());if(clock>Long.MAX_VALUE-count)throw new IllegalArgumentException("LIMIT");var n=copy();n.highwater=clock+count;commit(n,actor,"LEASE");return new ClockRange(clock+1,clock+count);}
 public synchronized Map<String,WorkspaceRelease121.File> baseline(UUID actor){var out=new TreeMap<String,WorkspaceRelease121.File>();if(state.release!=null)for(var e:state.release.files().entrySet())if(state.policy.allows(actor,Capability.READ,e.getKey())&&state.policy.allows(actor,Capability.VIEW_HISTORY,e.getKey()))out.put(e.getKey(),e.getValue());return Map.copyOf(out);}
 public synchronized String approvedHash(UUID actor){if(state.release==null)return "";for(String p:state.release.files().keySet())state.policy.require(actor,Capability.READ,p);return state.approval==null?"":state.release.hash();}
 private static boolean same(WorkspaceRelease121.File a,WorkspaceRelease121.File b){return a!=null&&a.path().equals(b.path())&&a.revision()==b.revision()&&Arrays.equals(a.bytes(),b.bytes());}
 public synchronized Map<String,WorkspaceRelease121.File> build(UUID actor){if(closed)throw new IllegalStateException("CLOSED");if(state.release==null||state.approval==null)throw new IllegalStateException("NOT_APPROVED");return WorkspaceRelease121.build(state.policy,actor,state.release,state.approval);}
 private static boolean collision(State s,String path){String target=path.toLowerCase(Locale.ROOT);return java.util.stream.Stream.concat(s.text.keySet().stream(),s.assets.keySet().stream()).map(p->p.toLowerCase(Locale.ROOT)).anyMatch(p->p.equals(target)||p.startsWith(target+"/")||target.startsWith(p+"/"));}
 private TreeMap<String,WorkspaceRelease121.File> files(State s){var r=new TreeMap<>(s.assets);s.text.forEach((p,d)->r.put(p,new WorkspaceRelease121.File(p,Math.max(1,d.revision()+1),d.text().getBytes(StandardCharsets.UTF_8))));return r;}
 private static void id(DataOutputStream o,UUID u)throws IOException{o.writeLong(u.getMostSignificantBits());o.writeLong(u.getLeastSignificantBits());}private static UUID id(DataInputStream i)throws IOException{return new UUID(i.readLong(),i.readLong());}
 private static void node(DataOutputStream o,CollaborativeDocument121.Id n)throws IOException{id(o,n.actor());o.writeLong(n.clock());}private static CollaborativeDocument121.Id node(DataInputStream i)throws IOException{return new CollaborativeDocument121.Id(id(i),i.readLong());}
 private static <E extends Enum<E>> void enums(DataOutputStream o,Set<E> s)throws IOException{o.writeInt(s.size());for(E e:s)o.writeUTF(e.name());}
 private static <E extends Enum<E>> Set<E> enums(DataInputStream i,Class<E> type)throws IOException{int n=count(i,64);var s=EnumSet.noneOf(type);for(int x=0;x<n;x++)if(!s.add(Enum.valueOf(type,i.readUTF())))throw new IOException("DUPLICATE");return s;}
 private static int count(DataInputStream i,int max)throws IOException{int n=i.readInt();if(n<0||n>max)throw new IOException("LIMIT");return n;}
 private static void file(DataOutputStream o,WorkspaceRelease121.File f)throws IOException{o.writeUTF(f.path());o.writeLong(f.revision());byte[] b=f.bytes();o.writeInt(b.length);o.write(b);}private static WorkspaceRelease121.File file(DataInputStream i)throws IOException{String p=i.readUTF();long r=i.readLong();int n=count(i,8*1024*1024);byte[] b=i.readNBytes(n);if(b.length!=n)throw new EOFException();return new WorkspaceRelease121.File(p,r,b);}
 private static boolean isDelta(byte[] frame) {
  return frame.length>=4 && java.nio.ByteBuffer.wrap(frame).getInt()==DELTA_MAGIC;
 }
 private byte[] encodeDelta(State next,EditDelta edit)throws IOException {
  var bytes=new ByteArrayOutputStream();
  try (var out=new DataOutputStream(bytes)) {
   out.writeInt(DELTA_MAGIC);
   id(out,project);
   id(out,owner);
   out.writeLong(next.revision);
   id(out,next.actor);
   out.writeByte(edit==null?DELTA_LEASE:DELTA_EDIT);
   if (edit==null) out.writeLong(next.highwater);
   else {
    out.writeUTF(edit.path());
    id(out,next.epochs.get(edit.path()));
    out.writeInt(edit.batch().inserts().size());
    for (var insert:edit.batch().inserts()) {
     node(out,insert.id());
     node(out,insert.after());
     out.writeInt(insert.codepoint());
    }
    out.writeInt(edit.batch().deletes().size());
    for (var deletion:edit.batch().deletes()) node(out,deletion);
   }
  }
  return bytes.toByteArray();
 }
 private State decodeDelta(State prior,byte[] frame)throws IOException {
  try (var in=new DataInputStream(new ByteArrayInputStream(frame))) {
   if (prior==null || in.readInt()!=DELTA_MAGIC || !id(in).equals(project) || !id(in).equals(owner))
    throw new IOException("IDENTITY");
   long revision=in.readLong();
   if (prior.revision==Long.MAX_VALUE || revision!=prior.revision+1)
    throw new IOException("REVISION_CHAIN");
   var next=copy(prior);
   next.revision=revision;
   next.actor=id(in);
   switch (in.readUnsignedByte()) {
    case DELTA_LEASE -> {
     long clock=in.readLong();
     if (clock<=prior.highwater) throw new IOException("CLOCK");
     next.highwater=clock;
     next.action="LEASE";
    }
    case DELTA_EDIT -> {
     String path=WorkspacePolicy121.path(in.readUTF());
     UUID epoch=id(in);
     if (!epoch.equals(prior.epochs.get(path))) throw new IOException("EPOCH");
     prior.policy.require(next.actor,Capability.EDIT,path);
     int count=count(in,CollaborativeDocument121.MAX_BATCH);
     var inserts=new ArrayList<CollaborativeDocument121.Insert>(count);
     for (int i=0;i<count;i++) inserts.add(new CollaborativeDocument121.Insert(node(in),node(in),in.readInt()));
     int deletions=count(in,CollaborativeDocument121.MAX_BATCH-count);
     var removed=new ArrayList<CollaborativeDocument121.Id>(deletions);
     for (int i=0;i<deletions;i++) removed.add(node(in));
     if (deletions>0) prior.policy.require(next.actor,Capability.ERASE_CODE,path);
     var edited=prior.text.get(path).copy();
     if (!edited.apply(new CollaborativeDocument121.Batch(next.actor,inserts,removed)))
      throw new IOException("EDIT_DELTA");
     next.text.put(path,edited);
     next.action="EDIT";
    }
    default -> throw new IOException("DELTA_KIND");
   }
   if (in.read()!=-1) throw new IOException("TRAILING");
   return next;
  } catch (IllegalArgumentException | SecurityException invalid) {
   throw new IOException("CORRUPT",invalid);
  }
 }
 private byte[] encode(State s)throws IOException{
  var bytes=new ByteArrayOutputStream();try(var o=new DataOutputStream(bytes)){o.writeInt(MAGIC);id(o,project);id(o,owner);o.writeLong(s.revision);id(o,s.actor);o.writeUTF(s.action);var policy=s.policy.snapshot();o.writeLong(policy.revision());o.writeInt(policy.members().size());for(var e:new TreeMap<>(policy.members()).entrySet()){id(o,e.getKey());var m=e.getValue();o.writeUTF(m.role().name());enums(o,m.denied());enums(o,m.hidden());o.writeInt(m.rules().size());for(var rule:m.rules()){o.writeUTF(rule.prefix());enums(o,rule.denied());enums(o,rule.hidden());}}
   o.writeInt(s.text.size());for(var e:s.text.entrySet()){o.writeUTF(e.getKey());var d=e.getValue().snapshot();o.writeLong(d.revision());o.writeInt(d.nodes().size());for(var n:d.nodes()){node(o,n.id());node(o,n.after());o.writeInt(n.codepoint());}o.writeInt(d.deleted().size());for(var n:new TreeSet<>(d.deleted()))node(o,n);}
   o.writeInt(s.assets.size());for(var f:s.assets.values())file(o,f);o.writeBoolean(s.release!=null);if(s.release!=null){o.writeLong(s.release.revision());id(o,s.release.author());o.writeUTF(s.release.hash());o.writeInt(s.release.files().size());for(var f:new TreeMap<>(s.release.files()).values())file(o,f);}
   o.writeBoolean(s.approval!=null);if(s.approval!=null){id(o,s.approval.reviewer());o.writeUTF(s.approval.hash());o.writeLong(s.approval.policyRevision());}o.writeLong(s.highwater);o.writeInt(s.epochs.size());for(var e:s.epochs.entrySet()){o.writeUTF(e.getKey());id(o,e.getValue());}}
  if(bytes.size()>WorkspaceJournal121.MAX_RECORD)throw new IOException("STATE_LIMIT");return bytes.toByteArray();
 }
 private State decode(byte[] bytes)throws IOException{
  try(var i=new DataInputStream(new ByteArrayInputStream(bytes))){if(i.readInt()!=MAGIC||!id(i).equals(project)||!id(i).equals(owner))throw new IOException("IDENTITY");var s=new State();s.revision=i.readLong();s.actor=id(i);s.action=i.readUTF();if(s.revision<1)throw new IOException("REVISION");long pr=i.readLong();int members=count(i,64);var ms=new HashMap<UUID,WorkspacePolicy121.Member>();for(int n=0;n<members;n++){UUID u=id(i);var role=WorkspacePolicy121.Role.valueOf(i.readUTF());var denied=enums(i,Capability.class);var hidden=enums(i,WorkspacePolicy121.Panel.class);int nr=count(i,128);var rules=new ArrayList<WorkspacePolicy121.Rule>();for(int r=0;r<nr;r++)rules.add(new WorkspacePolicy121.Rule(i.readUTF(),enums(i,Capability.class),enums(i,WorkspacePolicy121.Panel.class)));if(ms.put(u,new WorkspacePolicy121.Member(role,denied,hidden,rules))!=null)throw new IOException("DUPLICATE");}s.policy=WorkspacePolicy121.restore(new WorkspacePolicy121.Snapshot(owner,pr,ms));
   int docs=count(i,MAX_FILES);for(int n=0;n<docs;n++){String p=WorkspacePolicy121.path(i.readUTF());long rev=i.readLong();int nn=count(i,CollaborativeDocument121.MAX_NODES);var nodes=new ArrayList<CollaborativeDocument121.Insert>();for(int k=0;k<nn;k++)nodes.add(new CollaborativeDocument121.Insert(node(i),node(i),i.readInt()));int nd=count(i,nn);var deleted=new HashSet<CollaborativeDocument121.Id>();for(int k=0;k<nd;k++)if(!deleted.add(node(i)))throw new IOException("DUPLICATE");if(s.text.put(p,new CollaborativeDocument121(new CollaborativeDocument121.Snapshot(nodes,deleted,rev)))!=null)throw new IOException("DUPLICATE");}
   int assets=count(i,MAX_FILES);for(int n=0;n<assets;n++){var f=file(i);if(s.text.containsKey(f.path())||s.assets.put(f.path(),f)!=null)throw new IOException("DUPLICATE");}if(docs+assets>MAX_FILES)throw new IOException("LIMIT");
   if(i.readBoolean()){long rev=i.readLong();UUID a=id(i);String h=i.readUTF();int nf=count(i,512);var fs=new TreeMap<String,WorkspaceRelease121.File>();for(int n=0;n<nf;n++){var f=file(i);if(fs.put(f.path(),f)!=null)throw new IOException("DUPLICATE");}s.release=new WorkspaceRelease121.Snapshot(project,rev,a,fs,h);}
   if(i.readBoolean()){s.approval=new WorkspaceRelease121.Approval(id(i),i.readUTF(),i.readLong());if(s.release==null||!s.release.hash().equals(s.approval.hash()))throw new IOException("APPROVAL");}if(i.available()>=8){s.highwater=i.readLong();if(s.highwater<0)throw new IOException("CLOCK");}if(i.available()>0){int ne=count(i,MAX_FILES);for(int n=0;n<ne;n++){String path=i.readUTF();if(!s.text.containsKey(path)||s.epochs.put(path,id(i))!=null)throw new IOException("EPOCH");}}for(String path:s.text.keySet())s.epochs.putIfAbsent(path,UUID.nameUUIDFromBytes((project+"/"+path).getBytes(StandardCharsets.UTF_8)));if(i.available()!=0)throw new IOException("TRAILING");return s;
  }catch(IllegalArgumentException e){throw new IOException("CORRUPT",e);}
 }
 @Override public synchronized void close()throws IOException{closed=true;journal.close();}
}
