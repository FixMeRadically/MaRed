package com.fixmer.genesis.technology.server.remote;
import com.fixmer.genesis.technology.server.firstlaunch.*;
import java.nio.file.*;import java.util.*;import java.util.zip.*;
/** Actual crypto/archives and separate-JVM control steps; game/save/Job are explicit test inputs. */
public final class FolderChecks118 {
 static void jar(Path file,String id,String version,boolean boot)throws Exception{
  Files.createDirectories(file.getParent());try(var z=new ZipOutputStream(Files.newOutputStream(file))){
   z.putNextEntry(new ZipEntry("META-INF/neoforge.mods.toml"));z.write(("modLoader=\"javafml\"\nloaderVersion=\"[1,)\"\nlicense=\"MIT\"\n[[mods]]\nmodId=\""+id+"\"\nversion=\""+version+"\"\n").getBytes(java.nio.charset.StandardCharsets.UTF_8));z.closeEntry();
   z.putNextEntry(new ZipEntry("version.txt"));z.write(version.getBytes());z.closeEntry();
   if(boot){z.putNextEntry(new ZipEntry("com/fixmer/mared/Mared.class"));z.write(new byte[]{0});z.closeEntry();z.putNextEntry(new ZipEntry("com/fixmer/mared/technology/server/firstlaunch/RemoteClient70.class"));z.write(new byte[]{0});z.closeEntry();}
  }
 }
 public static void main(String[] args)throws Exception{
  Path base=Path.of(args[1]),server=base.resolve("server"),root=server.resolve(".genesis/server104"),id=root.resolve("publisher73");String op=args[0];
  if(op.startsWith("setup")){
   jar(server.resolve("mods/mared.jar"),"mared","1",true);jar(server.resolve("mods/demo.jar"),"demo","1",false);
   boolean partial=op.equals("setup-partial");
   if(partial)jar(server.resolve("mods/second.jar"),"second","1",false);
   Path c=Files.createDirectories(base.resolve("clientMods")),s=Files.createDirectories(base.resolve("serverMods"));
   // Baseline packages must contain the exact installed artifact, too.
   Files.copy(server.resolve("mods/demo.jar"),c.resolve("demo.jar"));
   Files.copy(server.resolve("mods/demo.jar"),s.resolve("demo.jar"));
   if(partial){Files.copy(server.resolve("mods/second.jar"),c.resolve("second.jar"));Files.copy(server.resolve("mods/second.jar"),s.resolve("second.jar"));}
   boolean device=op.equals("setup-device-offline");
   String address=device?"play.example.org:35565":"localhost:25565", endpoint=device?"https://mods.example.org:8443/":"https://localhost:8443/";
   Publication83.initialize(id);var p=Publication83.preview(id,root.resolve("releases"),c,s,"r1",3600,address,endpoint,"1.21.1","21.1.264");Publication83.author(id,root.resolve("releases"),c,s,"r1",3600,address,endpoint,"1.21.1","21.1.264",p.get("ticket").toString());
   if(op.equals("setup-baseline120"))return;
   jar(c.resolve("demo.jar"),"demo","2",false);
   // Client-only means byte-identical server artifacts, not a regenerated ZIP
   // with the same version and potentially different entry timestamps.
   if(op.equals("setup-client-only")){
    Files.copy(server.resolve("mods/demo.jar"),s.resolve("demo.jar"),StandardCopyOption.REPLACE_EXISTING);
    if(Files.mismatch(server.resolve("mods/demo.jar"),s.resolve("demo.jar"))!=-1)
     throw new AssertionError("client-only fixture changed server JAR bytes");
   }else jar(s.resolve("demo.jar"),"demo","2",false);
   if(partial){jar(c.resolve("second.jar"),"second","2",false);jar(s.resolve("second.jar"),"second","2",false);}
   var n=Publication79.preview(id,root.resolve("releases/r1/public"),c,s,"r2",3600);Publication79.author(id,root.resolve("releases/r1/public"),c,s,root.resolve("releases"),"r2",3600,n.get("ticket").toString());return;
  }
  if (op.equals("expire-offers")) {
   long now=System.currentTimeMillis();
   for (String label:List.of("r1","r2")) {
    Path folder=root.resolve("releases").resolve(label).resolve("public");
    var offer=RemoteUpdateCli69.verifyPublic(folder);
    var expired=new RemoteOffer69(offer.game(),offer.endpoint(),offer.distribution(),offer.release(),
       offer.parent(),offer.minecraft(),offer.neoforge(),offer.sequence(),now-7200000,now-3600000,
       offer.bytes(),offer.archiveSha(),offer.signer());
    Files.write(folder.resolve("offer.bin"),expired.encode());
    Files.write(folder.resolve("offer.sig"),expired.sign(DedicatedRelease74.privateKey(id)));
   }
   return;
  }
  byte[] key=Files.readAllBytes(root.resolve("owner74.key"));var session=LocalApply67.verify(key,Files.readAllBytes(FolderRuntime118.channel(root,"1").resolve("server-1.session")));
  if (op.startsWith("offer-result-") || op.startsWith("presence-")) {
   var channel = FolderRuntime118.channel(root, "1");
   var adapter = DedicatedSession74.open(Map.of("GENESIS_DEDICATED74_ROOT", root.toString(),
           "GENESIS_DEDICATED74_RUN", session.get("run"), "GENESIS_DEDICATED74_GENERATION", "1",
           "GENESIS_INPLACE_VERSION", "104", "GENESIS_DEDICATED75_VERSION", "75",
           "GENESIS_INPLACE_LAUNCH", channel.getFileName().toString()));
   if (op.startsWith("presence-")) {
    adapter.presence(Integer.parseInt(op.substring("presence-".length())));
    return;
   }
   var command = new HashMap<>(adapter.command());
   if (op.equals("offer-result-stale")) command.put("request", UUID.randomUUID().toString());
   adapter.offerResult(command, RemoteConsent72.OfferResult.NO_PLAYERS);
   return;
  }
  if(Set.of("consent","consent-device").contains(op)){
   var offer=DedicatedRelease74.verify(root.resolve("releases/r2"),Files.readAllBytes(id.resolve("public.der"))).offer();FolderRuntime118.prepared(root,session,offer);
   boolean device=op.equals("consent-device");
   var accounts=List.of(UUID.randomUUID(),UUID.randomUUID(),UUID.randomUUID());
   var devices=new LinkedHashMap<UUID,String>();
   for(UUID account:accounts)devices.put(account,device?FirstLaunchFiles.sha(account.toString().getBytes(java.nio.charset.StandardCharsets.US_ASCII)):"");
   var room=ControlRoom73.create(root.resolve("control73"),id,offer,UUID.randomUUID(),UUID.randomUUID(),devices);
   for(UUID account:accounts){
    var m=room.member(account);
    byte[] secret=m.secret;
    if(device){
     var receiver=DeviceRollout.transferKey();
     var envelope=ControlWire73.decode(room.deviceConfig(m,UUID.randomUUID(),receiver.getPublic()));
     var cfg=new HashMap<>(DeviceRollout.open(envelope,receiver,m.device));
     cfg.remove("stage");
     ControlHttp73.validateConfig(cfg);
     secret=HexFormat.of().parseHex(cfg.get("secret"));
    }
    room.decision(account,"ACCEPTED");
    room.receipt(LocalApply67.sign(secret,Map.of("schema","73","round",room.round.toString(),"client",m.id.toString(),
            "request",UUID.randomUUID().toString(),"action","PREPARED","archive",offer.archiveSha(),"inventory","a".repeat(64))));
   }
   room.publish(System.currentTimeMillis());return;
  }
  if(op.equals("publish")){byte[] data=new BootstrapPublisher76(root).publish(System.currentTimeMillis());var offer=RemoteUpdateCli69.verifyPublic(root.resolve("releases/r2/public"));var state=Bootstrap76.verify(data,Files.readAllBytes(id.resolve("public.der")),offer.game(),offer.endpoint(),"1.21.1","21.1.264",System.currentTimeMillis());if(!state.phase().equals("READY")||!state.values().get("generation").equals("2"))throw new AssertionError("target bootstrap missing");return;}
  var room=ControlRoom73.restore(root.resolve("control73"),id);
  if(op.equals("commit"))room.commit();
  else if(op.equals("cancel"))room.cancel();
  else if(op.equals("install"))for(var m:room.members())room.receipt(LocalApply67.sign(m.secret,Map.of("schema","73","round",room.round.toString(),"client",m.id.toString(),"request",UUID.randomUUID().toString(),"action","INSTALLED","archive",room.offer.archiveSha(),"inventory",m.inventory)));
  else if(op.equals("joined"))for(var m:room.members())room.receipt(LocalApply67.sign(m.secret,Map.of("schema","73","round",room.round.toString(),"client",m.id.toString(),"request",UUID.randomUUID().toString(),"action","JOINED","archive",room.offer.archiveSha(),"inventory",m.inventory)));
  else if(op.equals("unprepared")){var o=room.offer;try{FolderRuntime118.prepared(root,session,o);throw new AssertionError("accepted changed prepared set");}catch(java.io.IOException expected){}return;}
  else throw new IllegalArgumentException(op);
  room.publish(System.currentTimeMillis());
 }
}
