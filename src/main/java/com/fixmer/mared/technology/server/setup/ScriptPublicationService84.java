package com.fixmer.mared.technology.server.setup;
import com.google.gson.*;import java.nio.file.*;import java.util.*;import java.util.concurrent.*;import java.util.concurrent.atomic.AtomicBoolean;
/** Local host workflow only. Snapshot/owner/side/label/TTL/seed must still match the preview. */
public final class ScriptPublicationService84 {
 private final AtomicBoolean busy=new AtomicBoolean();private volatile String result="IDLE",ticket="",selection="",createdOwner="",createdLabel="";private volatile JsonObject data=new JsonObject(),composition=new JsonObject();
 public boolean busy(){return busy.get();}public String result(){return result;}public JsonObject data(){return data.deepCopy();}public JsonObject composition(){return composition.deepCopy();}
 private static String seed(){try{return DedicatedPanelService75.preferences().get("export").getAsString();}catch(Exception e){return "";}}
 private static String selected(String owner,Path snapshot,String side,String label,long ttl){return owner+"\n"+snapshot+"\n"+side+"\n"+label+"\n"+ttl+"\n"+seed();}
 public boolean canAuthor(String owner,Path snapshot,String side,String label,long ttl){return !busy()&&!ticket.isEmpty()&&selection.equals(selected(owner,snapshot,side,label,ttl));}
 public boolean canOpen(String owner){return !busy()&&!createdLabel.isEmpty()&&createdOwner.equals(owner);}
 public String createdLabel(){return createdLabel;}
 public void run(boolean author,String owner,Path snapshot,String side,String label,long ttl){
  if(author&&!canAuthor(owner,snapshot,side,label,ttl)){result="SCRIPT84_PREVIEW_REQUIRED";return;}if(!busy.compareAndSet(false,true))return;String current=selected(owner,snapshot,side,label,ttl),expected=ticket,baseline=seed();ticket="";createdOwner=createdLabel="";result="WORKING";
  Thread t=new Thread(()->{try{
   if(owner.isBlank()||!label.matches("[A-Za-z0-9_-]{1,40}")||!Set.of("CLIENT","SERVER","BOTH").contains(side))throw new IllegalStateException("SCRIPT84_ARGUMENTS");
   com.fixmer.genesis.technology.server.remote.ServerNavigation116.requirePublisherOwner(Path.of(owner));
   Path home=DedicatedPanelService75.bundle();JsonObject prepared=composition;String draft;
   if(author){draft=prepared.get("draft").getAsString();}
   else {prepared=call(home,args("script-prepare",owner,snapshot.toString(),baseline,List.of("--side",side)));composition=prepared;draft=prepared.get("draft").getAsString();}
   var extra=new ArrayList<>(List.of("--label",label,"--ttl",Long.toString(ttl)));if(author)extra.addAll(List.of("--ticket",expected));JsonObject response=call(home,args(author?"script-author":"script-preview",owner,draft,baseline,extra));data=response;
   if(author){createdOwner=owner;createdLabel=response.get("authored").getAsString();result="AUTHORED";}else{ticket=response.get("ticket").getAsString();selection=current;result="PREVIEW";}
  }catch(Exception e){ticket="";String c=e.getMessage();result=c!=null&&c.matches("(?:SCRIPT84|PUBLICATION79|PUBLICATION83|SERVER116|SERVER105|SERVER104)_[A-Z_]{1,60}")?c:"SCRIPT84_REJECTED";}finally{busy.set(false);}},"genesis-script-publication84");t.setDaemon(true);t.start();
 }
 private static List<String> args(String action,String owner,String input,String baseline,List<String> extra){
  var arguments=new ArrayList<>(List.of(action,owner,input));
  arguments.addAll(extra);
  if(!baseline.isBlank())arguments.addAll(List.of("--baseline",baseline));
  return arguments;
 }
 private static JsonObject call(Path home,List<String> arguments)throws Exception{
  return JsonParser.parseString(com.fixmer.genesis.technology.server.remote.ServerOwnerTool.run(home,arguments,
          java.time.Duration.ofSeconds(660),"SCRIPT84","SCRIPT84_REJECTED")).getAsJsonObject();
 }
}
