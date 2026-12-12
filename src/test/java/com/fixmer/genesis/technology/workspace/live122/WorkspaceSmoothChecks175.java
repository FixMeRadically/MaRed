package com.fixmer.genesis.technology.workspace.live122;
import com.fixmer.genesis.technology.workspace.collaboration121.*;
import com.fixmer.genesis.technology.scripts.GradleBuildRunner;
import com.fixmer.genesis.technology.editor.PointerGlyph149;
import java.nio.file.*;import java.util.*;import java.util.concurrent.atomic.AtomicLong;
public class WorkspaceSmoothChecks175 {
 static int count;static long fullBytes,deltaBytes;
 static void check(boolean b,String message){if(!b)throw new AssertionError(message);count++;}
 static Map<String,String> call(WorkspaceHub122 h,UUID actor,String p,String op,Map<String,String> f)throws Exception{return WorkspaceRealtimeChecks130.call(h,actor,p,op,f);}
 static void accept(WorkspaceReplica122 replica,Map<String,String> data,UUID request)throws Exception{
  if(data.containsKey("deltaBatch175")){var batch=WorkspaceCodec122.batch(UUID.fromString(data.get("deltaActor175")),data.get("deltaBatch175"));long base=Long.parseLong(data.get("deltaBase175")),revision=Long.parseLong(data.get("deltaRevision175"));if(request!=null)replica.acknowledgeDelta175(request,base,revision,batch);else check(replica.mergeDelta175(base,revision,batch),"in-order delta");}
  else if(request!=null)replica.acknowledge(request,WorkspaceCodec122.document(data.get("document")));else replica.merge(WorkspaceCodec122.document(data.get("document")));
 }
 static WorkspaceReplica122 open(WorkspaceHub122 h,UUID actor,String p,boolean modern)throws Exception{var f=new TreeMap<String,String>();f.put("path","src/A.java");if(modern)f.put("delta175","true");var d=call(h,actor,p,"OPEN",f);var r=new WorkspaceReplica122(actor,WorkspaceCodec122.document(d.get("document")));WorkspaceRealtimeChecks130.grant(r,d);return r;}
 static Map<String,String> edit(WorkspaceHub122 h,UUID actor,String p,WorkspaceReplica122 r)throws Exception{var pending=r.first();var q=new TreeMap<String,String>();q.putAll(Map.of("path","src/A.java","batch",pending.batch(),"lease",pending.lease(),"op","EDIT","project",p,"request",pending.request().toString(),"delta175","true","compact148","true"));q.put("known148",Long.toString(r.confirmedRevision148()));q.put("epoch148",epoch);var ack=h.execute(actor,true,"Player",q);accept(r,ack,pending.request());return ack;}
 static String epoch;
 public static void main(String[] args)throws Exception{
  Path root=Files.createTempDirectory("smooth175-");UUID a=new UUID(175,1),b=new UUID(175,2),legacy=new UUID(175,3);
  var serverClock=new AtomicLong(1);
  try(var h=new WorkspaceHub122(root,serverClock::get)){
   String p=call(h,a,"","CREATE_SCRIPT",Map.of("source","Fixture","data",WorkspaceProject126.pack(Map.of("src/A.java","a".repeat(4000))))).get("project");
   for(UUID actor:List.of(b,legacy)){String rev=call(h,a,p,"VIEW",Map.of()).get("revision");call(h,a,p,"MEMBER",Map.of("target",actor.toString(),"role","DEVELOPER","prefix","","deny","","hidden","","rev",rev));}
   var ra=open(h,a,p,true);var rb=open(h,b,p,true);open(h,legacy,p,false);epoch=call(h,a,p,"SYNC",Map.of("path","src/A.java","delta175","true")).get("epoch");
   for(int i=0;i<100;i++){
    WorkspaceRealtimeChecks130.prepare(h,a,p,ra,ra.text()+"A");WorkspaceRealtimeChecks130.prepare(h,b,p,rb,rb.text()+"😀");
    var ack=edit(h,a,p,ra);check(ack.containsKey("deltaBatch175"),"delta acknowledgement");
    var events=h.events130(a,p,"EDIT","src/A.java");var modern=events.stream().filter(e->e.recipient().equals(b)).findFirst().orElseThrow().data();var old=events.stream().filter(e->e.recipient().equals(legacy)).findFirst().orElseThrow().data();check(modern.containsKey("deltaBatch175")&&!modern.containsKey("document"),"modern small event");check(old.containsKey("document"),"legacy full fallback");deltaBytes+=WorkspaceCodec122.encode(modern,WorkspaceCodec122.RESPONSE).length;fullBytes+=WorkspaceCodec122.encode(old,WorkspaceCodec122.RESPONSE).length;accept(rb,modern,null);accept(rb,modern,null);
    edit(h,b,p,rb);for(var event:h.events130(b,p,"EDIT","src/A.java"))if(event.recipient().equals(a))accept(ra,event.data(),null);
    check(ra.text().equals(rb.text()),"simultaneous unicode edits converge");
   }
   // Drop an event, then deliver the next. Never silently accept an unknown revision.
   WorkspaceRealtimeChecks130.prepare(h,a,p,ra,ra.text()+"missing");edit(h,a,p,ra);h.events130(a,p,"EDIT","src/A.java");WorkspaceRealtimeChecks130.prepare(h,a,p,ra,ra.text()+"next");edit(h,a,p,ra);var gap=h.events130(a,p,"EDIT","src/A.java").stream().filter(e->e.recipient().equals(b)).findFirst().orElseThrow().data();check(!rb.mergeDelta175(Long.parseLong(gap.get("deltaBase175")),Long.parseLong(gap.get("deltaRevision175")),WorkspaceCodec122.batch(a,gap.get("deltaBatch175"))),"gap requests resync");accept(rb,call(h,b,p,"SYNC",Map.of("path","src/A.java")),null);check(ra.text().equals(rb.text()),"full snapshot repairs gap");
   check(deltaBytes*10<fullBytes,"traffic reduction greater than tenfold");
   checkPointerEvents(h,p,a,b,serverClock);
  }finally{try(var stream=Files.walk(root)){for(var p:stream.sorted(Comparator.reverseOrder()).toList())Files.delete(p);}}
  var clock=new AtomicLong(1);var pointer=new PointerView149(clock::get);String actor=a.toString(),row=actor+"|src/A.java|Player|123456|"+WorkspaceCodec122.id(CollaborativeDocument121.ROOT)+"|0|0|";
  pointer.orderedDelta175(row,2,"session");pointer.orderedDelta175(actor,1,"session");check(pointer.visible().size()==1,"old pointer removal rejected");var motion=new PointerView149.Motion();motion.position("pane",0,0,clock.get(),.05);clock.addAndGet(16_666_667);int x=motion.position("pane",500,0,clock.get(),.05)[0];check(x>0&&x<500,"large mouse movement interpolates");for(int i=0;i<60;i++){clock.addAndGet(16_666_667);x=motion.position("pane",500,0,clock.get(),.05)[0];}check(x==500,"motion settles");check(PointerGlyph149.RUNS.stream().allMatch(run->run.x()+run.length()<=13&&run.y()<17),"small glyph");check(PointerGlyph149.RUNS.stream().map(PointerGlyph149.Run::ink).collect(java.util.stream.Collectors.toSet()).equals(Set.of(1,2,3)),"glyph contrast");
  checkPresenceViews(a,b);
  var settings=new GradleBuildRunner.Settings(Path.of("/jdk"),Path.of("/wrapper.jar"),Path.of("/shared/cache"));check(settings.cacheFor(Path.of("/snapshot1/project")).equals(settings.cacheFor(Path.of("/snapshot2/project"))),"distinct snapshots reuse cache");check(new GradleBuildRunner.Settings(Path.of("/jdk"),Path.of("/wrapper.jar")).cacheFor(Path.of("/old/project")).equals(Path.of("/old/.genesis-gradle-cache")),"ordinary builds preserve settings");
  System.out.println("Workspace175: "+count+" checks passed; full="+fullBytes+" bytes, delta="+deltaBytes+" bytes; ratio="+(fullBytes/deltaBytes)+"x (4000-character fixture, 100 concurrent rounds).");
 }

 private static void checkPresenceViews(UUID a,UUID b) {
  var clock=new AtomicLong(1);
  var view=new CaretView151(clock::get);
  String anchor=WorkspaceCodec122.id(CollaborativeDocument121.ROOT);
  String caret=a+"|src/A.java|Ada|123|"+anchor+"|"+anchor;
  view.delta(caret,1,"caret");
  var initial=view.snapshot();
  check(initial.at("src/A.java").getFirst().anchor().equals(CollaborativeDocument121.ROOT),"decoded caret anchor");
  check(initial.at("src/B.java").isEmpty(),"caret index is file scoped");
  view.delta(caret,2,"caret");
  check(initial==view.snapshot(),"identical caret heartbeat keeps the same snapshot");

  var activity=new WorkspaceActivity152.Index();
  String model=a+"|Ada|src/A.java|500";
  var self=new WorkspaceActivity152.Person(b.toString(),"Bea",700,"Code");
  activity.update(initial,model,"src/A.java",self);
  var people=activity.people("src/A.java");
  check(people.size()==2&&people.getFirst().tool().equals("Blockbench"),"one person per file with model activity taking precedence");
  activity.update(view.snapshot(),model,"src/A.java",self);
  check(people==activity.people("src/A.java"),"explorer reuses immutable activity between frames");
  view.delta(caret.replace("src/A.java","src/B.java"),3,"caret");
  activity.update(view.snapshot(),model,"src/A.java",self);
  check(activity.people("src/A.java")==people&&activity.people("src/B.java").getFirst().actor().equals(a.toString()),"only affected activity lists change");
  view.remove(a.toString());
  view.delta(caret,2,"caret");
  check(view.snapshot().rows().isEmpty(),"leave suppresses delayed caret packets");
  view.delta(caret,4,"caret");
  clock.addAndGet(6_000_000_000L);
  check(view.snapshot().rows().isEmpty(),"caret expires without traffic");
  var legacy=CaretView151.Snapshot.decode(caret+"\n"+b+"|src/A.java|Broken|300|invalid|"+anchor);
  check(legacy.at("src/A.java").size()==1,"legacy caret decoder rejects malformed anchors");

  var pointers=new PointerView149(clock::get);
  String rowA=a+"|src/A.java|Ada|123|"+anchor+"|1|3|148";
  String rowB=b+"|src/B.java|Bea|700|"+anchor+"|2|3|148";
  pointers.orderedDelta175(rowA,1,"room");
  pointers.orderedDelta175(rowB,3,"room");
  var sample=pointers.samples("src/B.java").getFirst();
  pointers.orderedSnapshot("",2,"room");
  check(pointers.visible().size()==1&&pointers.samples("src/B.java").getFirst()==sample,"delayed leave snapshot clears old pointer and keeps newer participants");
  pointers.orderedDelta175(rowA,1,"room");
  check(pointers.samples("src/A.java").isEmpty(),"snapshot blocks earlier deltas");
  pointers.orderedDelta175(b.toString(),5,"room");
  pointers.orderedSnapshot(rowA+"\n"+rowB,4,"room");
  check(pointers.visible().size()==1&&pointers.samples("src/B.java").isEmpty(),"snapshot preserves newer removal and restores disjoint samples");
  var same=pointers.samples("src/A.java");
  pointers.orderedDelta175(rowA,6,"room");
  check(same==pointers.samples("src/A.java"),"unchanged pointer heartbeat keeps decoded samples");
  pointers.orderedDelta175(rowB,1,"next-room");
  pointers.orderedDelta175(rowA,7,"room");
  check(pointers.samples("src/A.java").isEmpty()&&pointers.samples("src/B.java").size()==1,"next room clears prior epoch and rejects delayed events");
  pointers.clear175();
  pointers.snapshot(rowA);
  check(pointers.samples("src/A.java").size()==1,"legacy snapshots usable after switching context");
 }

 private static void checkPointerEvents(WorkspaceHub122 hub,String project,UUID actor,UUID viewer,AtomicLong clock)throws Exception {
  String root=WorkspaceCodec122.id(CollaborativeDocument121.ROOT);
  var point=new TreeMap<>(Map.of("path","src/A.java","mouse148",root,"dx148","1","dy148","2",
      "color","100","session",UUID.randomUUID().toString(),"sequence","1"));
  call(hub,actor,project,"POINTER149",point);
  var pushed=eventFor(hub.events130(actor,project,"POINTER149","src/A.java"),viewer);
  var view=new PointerView149(clock::get);
  view.orderedDelta175(pushed.get("pointerDelta149"),Long.parseLong(pushed.get("pointerSerial175")),pushed.get("pointerEpoch175"));
  check(view.samples("src/A.java").size()==1,"server delivers one changed actor");
  call(hub,actor,project,"LEAVE",Map.of());
  var leave=eventFor(hub.events130(actor,project,"LEAVE",""),viewer);
  view.orderedSnapshot(leave.get("pointers148"),Long.parseLong(leave.get("pointerSerial175")),leave.get("pointerEpoch175"));
  check(view.visible().isEmpty(),"leave snapshot removes pointer immediately");

  clock.addAndGet(50_000_000L);
  point.put("sequence","2");
  try {
   call(hub,actor,project,"POINTER149",point);
   throw new AssertionError("queued pointer reopened a workspace after leaving");
  } catch(IllegalArgumentException left) {
   check("PRESENCE".equals(left.getMessage()),"queued pointer is rejected after leave");
  }
  call(hub,actor,project,"VIEW",Map.of());
  call(hub,actor,project,"POINTER149",point);
  var returned=eventFor(hub.events130(actor,project,"POINTER149","src/A.java"),viewer);
  view.orderedDelta175(returned.get("pointerDelta149"),Long.parseLong(returned.get("pointerSerial175")),returned.get("pointerEpoch175"));
  check(view.visible().size()==1,"returning participant is visible");
  call(hub,actor,project,"MEMBER",Map.of("target",viewer.toString(),"role","VIEWER","prefix","src/A.java",
      "deny","READ","hidden","","rev",call(hub,actor,project,"VIEW",Map.of()).get("revision")));
  var permissions=eventFor(hub.events130(actor,project,"MEMBER",""),viewer);
  view.orderedSnapshot(permissions.get("pointers148"),Long.parseLong(permissions.get("pointerSerial175")),permissions.get("pointerEpoch175"));
  check(view.visible().isEmpty(),"permission update removes pointer for the affected viewer");
 }

 private static Map<String,String> eventFor(List<WorkspaceHub122.Event130> events,UUID viewer) {
  return events.stream().filter(event->event.recipient().equals(viewer)).findFirst().orElseThrow().data();
 }

}
