package com.fixmer.mared.technology.server.setup;
import com.google.gson.*;import java.nio.file.*;import java.util.*;import java.util.concurrent.*;import java.util.concurrent.atomic.AtomicBoolean;
/** Local host authoring. No arbitrary paths or signing keys are accepted over the game network. */
public final class PublicationService79 {
 private final AtomicBoolean busy=new AtomicBoolean();private volatile JsonObject data=new JsonObject();private volatile String result="IDLE",previewSelection="",ticket="",authorRoot="";
 public boolean busy(){return busy.get();}public String result(){return result;}public JsonObject data(){return data.deepCopy();}
 static String automaticLabel(){return "release-"+java.time.format.DateTimeFormatter.ofPattern("uuuuMMdd-HHmmss")
         .withZone(java.time.ZoneOffset.UTC).format(java.time.Instant.now())+"-"+UUID.randomUUID().toString().substring(0,8);}
 private static String selection(String root,String client,String server,String label,long ttl,boolean first,String game,String endpoint){return root+"\n"+client+"\n"+server+"\n"+label+"\n"+ttl+"\n"+baseline(root)+"\n"+first+"\n"+game+"\n"+endpoint;}
 private static String baseline(String root){try{var prefs=DedicatedPanelService75.preferences();return root.equals(prefs.get("root").getAsString())?prefs.get("export").getAsString():"";}catch(Exception bad){return "";}}
 public boolean canAuthor(String root,String client,String server,String label,long ttl,boolean first,String game,String endpoint){return !busy()&&!ticket.isEmpty()&&previewSelection.equals(selection(root,client,server,label,ttl,first,game,endpoint));}
 public void run(boolean author,String root,String client,String server,String label,long ttl,boolean first,String game,String endpoint){
  String selected=selection(root,client,server,label,ttl,first,game,endpoint);if(author&&!canAuthor(root,client,server,label,ttl,first,game,endpoint)){result="PUBLICATION79_PREVIEW_REQUIRED";return;}if(!busy.compareAndSet(false,true))return;String expected=ticket,seed=baseline(root);ticket="";if(!author)authorRoot="";result="WORKING";
  Thread task=new Thread(()->{try{
   if(root.isBlank()||client.isBlank()||server.isBlank()||!label.matches("[A-Za-z0-9_-]{1,40}"))throw new IllegalStateException("PUBLICATION79_ARGUMENTS");
   Path home=DedicatedPanelService75.bundle();List<String> args=new ArrayList<>(List.of(first?(author?"release-first-author":"release-first-preview"):(author?"release-author":"release-preview"),root,client,server,"--label",label,"--ttl",Long.toString(ttl)));if(author)args.addAll(List.of("--ticket",expected));if(first)args.addAll(List.of("--game",game,"--endpoint",endpoint));if(!first&&!seed.isBlank())args.addAll(List.of("--baseline",seed));
   String json=com.fixmer.genesis.technology.server.remote.ServerOwnerTool.run(home,args,
           java.time.Duration.ofSeconds(660),"PUBLICATION79","PUBLICATION79_REJECTED");
   data=JsonParser.parseString(json).getAsJsonObject();if(!author){previewSelection=selected;ticket=data.get("ticket").getAsString();}if(author)authorRoot=root;result=author?"AUTHORED":"PREVIEW";
  }catch(Exception bad){data=new JsonObject();String c=bad.getMessage();result=c!=null&&c.matches("(?:PUBLICATION79|PUBLICATION83|SERVER105|SERVER104)_[A-Z_]{1,60}")?c:"PUBLICATION79_REJECTED";}finally{busy.set(false);}},"genesis-publication79");task.setDaemon(true);task.start();
 }
 String authored(String root){var snapshot=data;return !busy()&&authorRoot.equals(root)&&snapshot.has("authored")?snapshot.get("authored").getAsString():"";}
 String authoredPath(String root){var snapshot=data;return !authored(root).isBlank()&&snapshot.has("path")?snapshot.get("path").getAsString():"";}
 public void activate(String root,String label){if(label.isBlank()||!label.equals(authored(root)))return;DedicatedPanelService75.host("command",root,"publish-baseline","",label);}
 void offer(String root,String label){if(label.isBlank()||!label.equals(authored(root)))return;DedicatedPanelService75.host("command",root,"stage","",label);}
}
