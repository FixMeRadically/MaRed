package com.fixmer.mared.technology.server.setup;
import com.google.gson.*;import java.nio.file.*;import java.util.*;import java.util.concurrent.*;import java.util.concurrent.atomic.AtomicBoolean;
/** Fixed local CLI operations. A queued request never means the owner completed it. */
public final class RenewalService85 {
 private final AtomicBoolean busy=new AtomicBoolean();private volatile JsonObject data=new JsonObject();private volatile String result="IDLE",observed="",notice="";
 public boolean busy(){return busy.get();}public JsonObject data(){return data.deepCopy();}public String result(){return result;}public String observed(){return observed;}public String notice(){return notice;}
 public void run(String root,String action,boolean enabled,long ttl,long margin){
  if(!Set.of("status","save","RENEW","REPAIR","ABORT").contains(action)||!busy.compareAndSet(false,true))return;result="WORKING";
  Thread t=new Thread(()->{try{
   if(root.isBlank())throw new IllegalStateException("RENEWAL85_ROOT_REQUIRED");Path home=DedicatedPanelService75.bundle();var args=new ArrayList<>(List.of(action.equals("status")?"renewal-status":action.equals("save")?"renewal-save":"renewal-request",root));if(action.equals("save"))args.addAll(List.of("--enabled",Boolean.toString(enabled),"--ttl",Long.toString(ttl),"--margin",Long.toString(margin)));else if(!action.equals("status"))args.add(action);
   String json=com.fixmer.genesis.technology.server.remote.ServerOwnerTool.run(home,args,
           java.time.Duration.ofSeconds(30),"RENEWAL85","RENEWAL85_REJECTED");
   var d=JsonParser.parseString(json).getAsJsonObject();if(action.equals("status")){data=d;observed=root;}else notice=action.equals("save")?"SAVED":"QUEUED";result="READ";
  }catch(Exception e){String c=e.getMessage();result=c!=null&&c.matches("(?:RENEWAL85|SERVER105|SERVER104)_[A-Z0-9_]{1,100}")?c:"RENEWAL85_REJECTED";}finally{busy.set(false);}},"genesis-renewal85");t.setDaemon(true);t.start();
 }
}
