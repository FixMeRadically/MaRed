package com.fixmer.mared;
import com.fixmer.genesis.technology.server.remote.ServerLocalTarget109;
import com.fixmer.genesis.technology.server.remote.ServerJoin128;
import com.fixmer.genesis.technology.server.remote.ServerApp104;
import com.fixmer.genesis.technology.server.firstlaunch.LocalApply67;
import java.net.*;import java.util.*;
import java.nio.file.*;
/** IPv6 scope/address facts are fixtures, not a Windows adapter/runtime certification. */
public final class ServerTargetChecks109 {
 static int checks;static void ok(boolean b){checks++;if(!b)throw new AssertionError("109 check "+checks);}
 static void bad(String input){try{ServerLocalTarget109.parse(input);}catch(IllegalArgumentException expected){checks++;return;}throw new AssertionError("accepted "+input);}
 public static void main(String[]args)throws Exception{
  String raw="fe80::7100:fcc7:c726:8eb5";
  var p=ServerLocalTarget109.parse(raw);ok(p.host().equals(raw));ok(p.port()==25565);
  p=ServerLocalTarget109.parse("["+raw+"%13]:25566");ok(p.host().equals(raw+"%13"));ok(p.port()==25566);
  p=ServerLocalTarget109.parse("[::1]");ok(p.host().equals("::1")&&p.port()==25565);
  p=ServerLocalTarget109.parse("127.0.0.1:25565");ok(p.host().equals("127.0.0.1")&&p.port()==25565);
  p=ServerLocalTarget109.parse("localhost");ok(p.host().equals("localhost")&&p.port()==25565);
  for(String bad:Arrays.asList(null,""," ","[::1","::1]","[::1]bad","[::1]:0","[::1]:65536","host:bad","host:",":25565","foo/bar","foo\\bar","user@host","host\nname","[::1]:-1"))bad(bad);
  byte[] bytes=InetAddress.getByName(raw).getAddress();var remote=Inet6Address.getByAddress(null,bytes,0);var nic=Inet6Address.getByAddress(null,bytes,13);var other=InetAddress.getByName("fe80::1234");var v4=InetAddress.getByName("192.0.2.9");
  ok(ServerLocalTarget109.evaluate(25565,25565,List.of(remote),List.of(nic),List.of(),true)==ServerLocalTarget109.Result.MATCH);
  ok(ServerLocalTarget109.evaluate(25565,25566,List.of(remote),List.of(nic),List.of(),true)==ServerLocalTarget109.Result.PORT_MISMATCH);
  ok(ServerLocalTarget109.evaluate(25565,25565,List.of(remote),List.of(other),List.of(),true)==ServerLocalTarget109.Result.HOST_NOT_LOCAL);
  ok(ServerLocalTarget109.evaluate(25565,25565,List.of(remote),List.of(nic),List.of(other),false)==ServerLocalTarget109.Result.BIND_MISMATCH);
  ok(ServerLocalTarget109.evaluate(25565,25565,List.of(remote),List.of(nic),List.of(nic),false)==ServerLocalTarget109.Result.MATCH);
  ok(ServerLocalTarget109.evaluate(25565,25565,List.of(remote),List.of(nic),List.of(InetAddress.getByName("::")),false)==ServerLocalTarget109.Result.MATCH);
  ok(ServerLocalTarget109.evaluate(25565,25565,List.of(remote),List.of(nic),List.of(InetAddress.getByName("0.0.0.0")),false)==ServerLocalTarget109.Result.BIND_MISMATCH);
  ok(ServerLocalTarget109.evaluate(25565,25565,List.of(v4),List.of(v4),List.of(InetAddress.getByName("0.0.0.0")),false)==ServerLocalTarget109.Result.MATCH);
  ok(ServerLocalTarget109.evaluate(25565,25565,List.of(),List.of(nic),List.of(),true)==ServerLocalTarget109.Result.HOST_UNRESOLVED);
  ok(ServerLocalTarget109.evaluate(25565,25565,List.of(InetAddress.getByName("::1")),List.of(),List.of(),true)==ServerLocalTarget109.Result.MATCH);
  ok(ServerLocalTarget109.evaluate(25565,25565,List.of(other,remote),List.of(nic),List.of(),true)==ServerLocalTarget109.Result.MATCH);
  checkRunningLaunch();
  checkAddresses();
  System.out.println("Target109 raw/scoped IPv6, local address bytes, endpoint/port/bind checks passed: "+checks+"; adapter addresses are explicit fixtures.");
 }

 static void checkAddresses()throws Exception{
  ok(ServerJoin128.sameAddress("[2001:db8::1]:25565","[2001:0db8:0:0:0:0:0:1]:25565"));
  ok(!ServerJoin128.sameAddress("[fe80::1%12]:25565","[fe80::1%13]:25565"));
  ok(!ServerJoin128.sameAddress("bad::host","bad::host"));
  ok(ServerJoin128.address("0::0","25565").equals("[::1]:25565"));
  var addresses=List.of(InetAddress.getByName("127.0.0.1"),InetAddress.getByName("192.168.1.12"),
      InetAddress.getByName("fd01::12"),InetAddress.getByName("fe80::2"),InetAddress.getByName("10.0.0.3"));
  ok(ServerJoin128.lanAddresses("0.0.0.0","24444",addresses).equals(List.of("10.0.0.3:24444","192.168.1.12:24444")));
  ok(ServerJoin128.lanAddresses("::","24444",addresses).equals(
      List.of("10.0.0.3:24444","192.168.1.12:24444","[fd01:0:0:0:0:0:0:12]:24444")));
  ok(ServerJoin128.lanAddresses("127.0.0.2","24444",addresses).isEmpty());
 }

 static void checkRunningLaunch()throws Exception{
  Path folder=Files.createTempDirectory("Genesis topology");
  try {
   Path owner=ServerApp104.root(folder);
   byte[] key=new byte[32];
   Files.createDirectories(owner);
   Files.write(owner.resolve("owner74.key"),key);
   String run=UUID.randomUUID().toString(),launch=UUID.randomUUID().toString();
   Path channel=Files.createDirectories(owner.resolve("runs").resolve(launch));
   var binding=Map.of("schema","104","run",run,"launch",launch,"generation","1","profile",folder.toString());
   Files.write(owner.resolve("owner104"),LocalApply67.sign(key,Map.of("schema","104","run",run,"profile",folder.toString())));
   Files.write(channel.resolve("launch104"),LocalApply67.sign(key,binding));
   Files.write(channel.resolve("server-1.session"),LocalApply67.sign(key,Map.of(
       "schema","74","run",run,"generation","1","bind","0.0.0.0","port","25565")));
   var state=new HashMap<>(Map.of("phase","RUNNING","run",run,"launch",launch,"generation","1",
       "updated",Long.toString(System.currentTimeMillis()),"busy","false"));
   Files.writeString(folder.resolve("server.properties"),"server-port=4445\nserver-ip=192.0.2.9\n");
   var dns=new ServerLocalTarget109.Endpoint("unresolvable.invalid",45565);
   var loop=new InetSocketAddress(InetAddress.getByName("127.0.0.1"),25565);
   var remote=new InetSocketAddress(InetAddress.getByName("192.0.2.9"),25565);
   ok(ServerJoin128.localMatch(folder,state,dns,loop)==ServerLocalTarget109.Result.MATCH);
   ok(ServerJoin128.localMatch(folder,state,dns,remote)==ServerLocalTarget109.Result.HOST_NOT_LOCAL);
   ok(ServerJoin128.localMatch(folder,state,dns,new InetSocketAddress(loop.getAddress(),4445))
       ==ServerLocalTarget109.Result.PORT_MISMATCH);
   ok(ServerLocalTarget109.configured(folder,dns,loop)==ServerLocalTarget109.Result.PORT_MISMATCH);
   ok(ServerJoin128.sameLaunch(state,run,"1")&&!ServerJoin128.sameLaunch(state,run,"2"));
   state.put("updated","1");
   try {
    ServerJoin128.localMatch(folder,state,dns,loop);
    throw new AssertionError("stale local owner accepted");
   } catch(java.io.IOException refused) { ok(refused.getMessage().equals("SERVER128_NOT_READY")); }
  } finally {
   try(var paths=Files.walk(folder)){for(Path path:paths.sorted(Comparator.reverseOrder()).toList())Files.delete(path);}
  }
 }
}
