package com.fixmer.genesis.technology.permissions;
import com.fixmer.genesis.technology.server.firstlaunch.FirstLaunchFiles;import com.fixmer.genesis.technology.server.remote.ControlWire73;import com.fixmer.genesis.technology.server.remote.DeviceRollout;
import java.security.*;import java.security.spec.*;import java.util.*;import java.util.function.LongSupplier;
/** Signed one-use challenges pinned to the actual connection object, account and server instance. */
public final class DeviceSessions153 {
 private static final String DOMAIN="MaRed-device153";
 private record Session(Object connection,String ticket,PublicKey key,PublicKey transfer,String fingerprint,byte[] challenge,long at,boolean verified){}
 private static final class Replay{long counter;final Set<String> retry=new HashSet<>();final Map<String,String> seen=new LinkedHashMap<>();}
 private final Map<UUID,Replay> replay=new HashMap<>();
 private final Map<UUID,Session> sessions=new HashMap<>();private final DeviceTrust153 trust;private final LongSupplier clock;private final String server=UUID.randomUUID().toString();
 public DeviceSessions153(DeviceTrust153 trust,LongSupplier clock){this.trust=trust;this.clock=clock;}
 public synchronized Map<String,String> begin(UUID actor,Object connection,String encoded)throws Exception{
  return begin(actor,connection,encoded,"");
 }
 public synchronized Map<String,String> begin(UUID actor,Object connection,String encoded,String transferKey)throws Exception{
  if(encoded.length()>128||sessions.size()>=256&&!sessions.containsKey(actor))throw new IllegalArgumentException("AUTH153_LIMIT");var key=KeyFactory.getInstance("Ed25519").generatePublic(new X509EncodedKeySpec(Base64.getDecoder().decode(encoded)));String ticket=UUID.randomUUID().toString();byte[] nonce=new byte[32];new SecureRandom().nextBytes(nonce);
  var fields=new HashMap<>(Map.of("domain",DOMAIN,"actor",actor.toString(),"server",server,"nonce",Base64.getEncoder().encodeToString(nonce),"ticket",ticket));
  PublicKey transfer=transferKey.isEmpty()?null:DeviceRollout.decodeKey(transferKey);
  if(transfer!=null)fields.put("transfer",transferKey);
  byte[] challenge=ControlWire73.encode(fields);String fingerprint=FirstLaunchFiles.sha(key.getEncoded());sessions.put(actor,new Session(connection,ticket,key,transfer,fingerprint,challenge,clock.getAsLong(),false));replay.put(actor,new Replay());return Map.of("ticket153",ticket,"challenge153",Base64.getEncoder().encodeToString(challenge),"fingerprint153",fingerprint);
 }
 public static void requireChallenge(String encoded,UUID actor,String ticket,String transfer)throws Exception{
  if(encoded==null||encoded.length()>1400||ticket==null||!UUID.fromString(ticket).toString().equals(ticket))throw new SecurityException("AUTH153_CHALLENGE");
  var fields=ControlWire73.decode(Base64.getDecoder().decode(encoded));
  Set<String> expected=transfer.isEmpty()?Set.of("domain","actor","server","nonce","ticket"):Set.of("domain","actor","server","nonce","ticket","transfer");
  if(!fields.keySet().equals(expected)||!DOMAIN.equals(fields.get("domain"))||!actor.toString().equals(fields.get("actor"))
    ||!ticket.equals(fields.get("ticket"))||!transfer.equals(fields.getOrDefault("transfer",""))||Base64.getDecoder().decode(fields.get("nonce")).length!=32
    ||!UUID.fromString(fields.get("server")).toString().equals(fields.get("server")))throw new SecurityException("AUTH153_CHALLENGE");
 }
 public synchronized void prove(UUID actor,Object connection,String ticket,String encoded)throws Exception{
  var session=sessions.get(actor);if(session==null||session.connection!=connection||session.verified||!session.ticket.equals(ticket)||clock.getAsLong()-session.at>=30_000_000_000L||encoded.length()>128)throw new SecurityException("AUTH153_CHALLENGE");
  sessions.remove(actor);if(!verify(session.key,session.challenge,encoded))throw new SecurityException("AUTH153_SIGNATURE");sessions.put(actor,new Session(connection,ticket,session.key,session.transfer,session.fingerprint,session.challenge,session.at,true));
 }
 public synchronized PublicKey transfer(UUID actor,Object connection){
  return verified(actor,connection)?sessions.get(actor).transfer:null;
 }
 public synchronized Map<String,String> rolloutSession(UUID actor,Object connection){
  var transfer=transfer(actor,connection);
  if(transfer==null)return Map.of();
  var session=sessions.get(actor);
  return DeviceRollout.session(actor,session.ticket,session.fingerprint,transfer);
 }
 public synchronized boolean verify(UUID actor,Object connection,byte[] message,String signature)throws Exception{
  return verified(actor,connection)&&verify(sessions.get(actor).key,message,signature);
 }
 private static boolean verify(PublicKey key,byte[] message,String encoded)throws GeneralSecurityException{
  if(encoded.length()>128)return false;
  var verifier=Signature.getInstance("Ed25519");
  verifier.initVerify(key);verifier.update(message);return verifier.verify(Base64.getDecoder().decode(encoded));
 }
 public static String requestBody(Map<String,String> request)throws Exception{var fields=new TreeMap<>(request);fields.remove("proof153");return Base64.getEncoder().encodeToString(("MaRed-request153\n"+FirstLaunchFiles.sha(com.fixmer.genesis.technology.workspace.live122.WorkspaceCodec122.encode(fields,32700))).getBytes(java.nio.charset.StandardCharsets.US_ASCII));}
 public synchronized boolean request(UUID actor,Object connection,Map<String,String> request)throws Exception{
  var session=sessions.get(actor);if(!verified(actor,connection)||session==null||!session.ticket.equals(request.get("ticket153")))throw new SecurityException("AUTH153_SESSION");
  String proof=request.get("proof153");if(proof==null||proof.length()>128)throw new SecurityException("AUTH153_SIGNATURE");
  String body=requestBody(request);var verifier=Signature.getInstance("Ed25519");verifier.initVerify(session.key);verifier.update(Base64.getDecoder().decode(body));if(!verifier.verify(Base64.getDecoder().decode(proof)))throw new SecurityException("AUTH153_SIGNATURE");
  long counter=Long.parseLong(request.get("counter153"));var state=replay.get(actor);String id=request.get("request");String previous=state.seen.get(id);
  if(previous!=null){if(!previous.equals(body))throw new SecurityException("AUTH153_REUSED");return state.retry.remove(id);}
  if(counter<=state.counter)throw new SecurityException("AUTH153_REPLAY");state.counter=counter;state.seen.put(id,body);while(state.seen.size()>64){String oldest=state.seen.keySet().iterator().next();state.seen.remove(oldest);state.retry.remove(oldest);}return true;
 }
 public synchronized void rejected(UUID actor,Object connection,String request){var session=sessions.get(actor);var state=replay.get(actor);if(session!=null&&session.connection==connection&&state!=null&&state.seen.containsKey(request))state.retry.add(request);}
 public synchronized String fingerprint(UUID actor,Object connection){var session=sessions.get(actor);return session!=null&&session.connection==connection&&session.verified?session.fingerprint:"";}
 public synchronized boolean verified(UUID actor,Object connection){String fingerprint=fingerprint(actor,connection);return !fingerprint.isEmpty()&&trust.allows(actor,fingerprint);}
 public synchronized void disconnect(UUID actor,Object connection){var session=sessions.get(actor);if(session!=null&&session.connection==connection){sessions.remove(actor);replay.remove(actor);}}
}
