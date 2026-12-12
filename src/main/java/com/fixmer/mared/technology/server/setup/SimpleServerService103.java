package com.fixmer.mared.technology.server.setup;
import com.google.gson.*;import java.nio.file.*;import java.util.*;import java.util.concurrent.*;import java.util.concurrent.atomic.AtomicBoolean;
/** One-time local preparation plus startup. Owner independence is never bypassed. */
public final class SimpleServerService103 {
 private static final AtomicBoolean busy=new AtomicBoolean();private static volatile String state="IDLE",error="";
 private SimpleServerService103(){}
 public static boolean busy(){return busy.get()||DedicatedPanelService75.busy();}public static String state(){return state;}public static String error(){return error;}
 public static String pref(String key){try{return DedicatedPanelService75.preferences().get(key).getAsString();}catch(Exception e){return "";}}
 static synchronized void selectRecovered(String root){
  if(busy())throw new IllegalStateException("DEDICATED77_PANEL_BUSY");
  var p=DedicatedPanelService75.preferences();p.addProperty("root",root);DedicatedPanelService75.save(p);
  state="IDLE";error="";
 }
 public static synchronized void setup(String source){if(!busy.compareAndSet(false,true))return;state="CHECKING";error="";Thread t=new Thread(()->{try{
  if(!pref("root").isBlank())throw new IllegalStateException("SERVER103_ALREADY_CONFIGURED");
  var p=DedicatedPanelService75.preferences();p.addProperty("source",source);DedicatedPanelService75.save(p);
  DedicatedPanelService75.host("init","",source,"","r1");await();if(!DedicatedPanelService75.hostResult().equals("DONE")||pref("root").isBlank())throw new IllegalStateException(DedicatedPanelService75.hostResult());
  startNow();
 }catch(Exception e){error=code(e.getMessage());state="ERROR";}finally{busy.set(false);}},"genesis-server103-setup");t.setDaemon(true);t.start();}
 public static synchronized void start(){if(!busy.compareAndSet(false,true))return;state="STARTING";error="";Thread t=new Thread(()->{try{startNow();}catch(Exception e){error=code(e.getMessage());state="ERROR";}finally{busy.set(false);}},"genesis-server103-start");t.setDaemon(true);t.start();}
 private static void startNow()throws Exception{
  String root=pref("root");if(root.isBlank())throw new IllegalStateException("SERVER103_ROOT_REQUIRED");
  launcher(root);state="STARTING";DedicatedPanelService75.host("run",root,"","","r1");await();
  String status=DedicatedPanelService75.hostResult();
  if(status.equals("START_FROM_TERMINAL")){state="LAUNCHER";return;}
  if(!status.equals("OWNER_STARTED"))throw new IllegalStateException(status);
  for(int n=0;n<40;n++){if(Files.isRegularFile(Path.of(root).resolve("view75"))){state="STARTED";return;}Thread.sleep(250);}
  throw new IllegalStateException("SERVER103_OWNER_NOT_CONFIRMED");
 }
 private static void await()throws InterruptedException{long end=System.nanoTime()+TimeUnit.MINUTES.toNanos(11);while(DedicatedPanelService75.busy()&&System.nanoTime()<end)Thread.sleep(50);if(DedicatedPanelService75.busy())throw new IllegalStateException("SERVER103_SETUP_TIMEOUT");}
 private static String code(String s){return s!=null&&s.matches("[A-Z][A-Z0-9_]{1,100}")?s:"SERVER103_OPERATION_FAILED";}
 private static void launcher(String root)throws Exception{
  com.fixmer.genesis.technology.server.remote.ServerOwnerTool.run(DedicatedPanelService75.bundle(),
          List.of("launcher103",root),java.time.Duration.ofSeconds(30),"SERVER103_SETUP","SERVER103_OPERATION_FAILED");
 }
}
