package com.fixmer.genesis.technology.server.remote;
import com.fixmer.genesis.technology.server.firstlaunch.FirstLaunchFiles;
import com.fixmer.genesis.technology.server.firstlaunch.LocalApply67;
import java.io.*;import java.nio.file.*;import java.util.*;
/** Chooses an existing UI, never grants a queue permit or publisher trust. */
public final class ServerNavigation116 {
 private ServerNavigation116(){}
 public enum Destination {LOCAL_FOLDER,REMOTE_FOLDER,REMOTE_GENERATIONS,WAITING,DENIED,UNAVAILABLE}
 public enum Owner {FOLDER104,GENERATIONS75}
 public record LocalOwner(Path root,UUID run,Owner owner){}
 public record Publication(String label,UUID release){}
 public static Destination remote(boolean channel,Map<String,String> state,String result,long now){
  if(!channel)return Destination.LOCAL_FOLDER;
  if(Set.of("DENIED","ACCESS88_DENIED","ACCESS88_REVOKED_OR_EXPIRED").contains(result))return Destination.DENIED;
  if(Set.of("NOT_MANAGED","REFUSED","INVALID").contains(result))return Destination.UNAVAILABLE;
  if(state.isEmpty())return Destination.WAITING;
  try{UUID run=UUID.fromString(state.get("run"));if(!run.toString().equals(state.get("run"))||run.equals(new UUID(0,0))||!state.get("generation").matches("0|[1-9][0-9]{0,8}"))return Destination.UNAVAILABLE;
   long age=Math.subtractExact(now,Long.parseLong(state.get("updated")));if(age>10000||age< -30000)return Destination.UNAVAILABLE;
   return switch(state.getOrDefault("inplace104","")){case "true"->Destination.REMOTE_FOLDER;case "false"->Destination.REMOTE_GENERATIONS;default->Destination.UNAVAILABLE;};
  }catch(RuntimeException bad){return Destination.UNAVAILABLE;}
 }
 public static LocalOwner owner(Path root)throws Exception{
  root=FirstLaunchFiles.safe(root);var admin=DedicatedAdmin75.open(root);if(admin.run.equals(new UUID(0,0)))throw new IOException("SERVER116_OWNER_CONTEXT");
  boolean inplace=Files.exists(root.resolve("owner104"),LinkOption.NOFOLLOW_LINKS);if(inplace&&!admin.isInPlace104())throw new IOException("SERVER116_OWNER_CONTEXT");
  return new LocalOwner(root,admin.run,inplace?Owner.FOLDER104:Owner.GENERATIONS75);
 }
 public static void requirePublisherOwner(Path root)throws Exception{if(owner(root).owner()!=Owner.GENERATIONS75&&!FolderRuntime118.supported(root))throw new IOException("SERVER116_ROLLOUT_ADAPTER_REQUIRED");}
 public static boolean publication(Owner owner){return owner==Owner.GENERATIONS75;}

 /** Reads the active selection for a validated host. Archive signatures are checked when applied. */
 public static Optional<Publication> activePublication(LocalOwner owner)throws IOException{
  Path root=FirstLaunchFiles.safe(owner.root()),pointer=root.resolve("publication75");
  if(!Files.exists(pointer,LinkOption.NOFOLLOW_LINKS))return Optional.empty();
  byte[] key=FirstLaunchFiles.read(root.resolve("owner74.key"),32);
  var saved=LocalApply67.verify(key,FirstLaunchFiles.read(pointer,16384));
  try{
   if(!saved.keySet().equals(Set.of("schema","run","label","release"))||!"75".equals(saved.get("schema"))
           ||!owner.run().toString().equals(saved.get("run")))throw new IllegalArgumentException();
   if(owner.owner()==Owner.FOLDER104){
    Path journal=root.resolve("rollout118");
    if(Files.isRegularFile(journal,LinkOption.NOFOLLOW_LINKS)){
     var state=LocalApply67.verify(key,FirstLaunchFiles.read(journal,16384));
     if("1".equals(state.get("recovery")) && !Set.of("ACTIVE_UPDATED","CLOSED","CANCELLED","RESTORED").contains(state.get("phase"))){
      byte[] proof=FirstLaunchFiles.read(root.resolve("rollout118.binding"),16384);
      var before=LocalApply67.verify(key,proof);
      if(!"118".equals(state.get("schema"))||!"118".equals(before.get("schema"))
              ||!FirstLaunchFiles.sha(proof).equals(state.get("binding"))
              ||!state.get("run").equals(before.get("run"))||!state.get("label").equals(before.get("label")))
       throw new IllegalArgumentException();
      if("none".equals(before.get("priorRelease")))return Optional.empty();
      return Optional.of(publication(before.get("priorLabel"),before.get("priorRelease")));
     }
    }
   }
   return Optional.of(publication(saved.get("label"),saved.get("release")));
  }catch(RuntimeException invalid){throw new IOException("SERVER116_RELEASE_BINDING",invalid);}
 }
 private static Publication publication(String label,String value){
  UUID release=UUID.fromString(value);
  if(!label.matches("[A-Za-z0-9_-]{1,40}")||release.equals(new UUID(0,0))||!release.toString().equals(value))
   throw new IllegalArgumentException();
  return new Publication(label,release);
 }
}
