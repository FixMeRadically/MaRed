package com.fixmer.genesis.technology.workspace.live122;
import com.fixmer.genesis.technology.workspace.collaboration121.*;import java.io.*;import java.nio.*;import java.nio.charset.*;import java.util.*;import java.util.zip.*;
/** Bounded canonical transport. No authorization identity is accepted in request fields. */
public final class WorkspaceCodec122 {
 public static final int REQUEST=32700,RESPONSE=512000,MAX_NODES=32768,MAX_FIELDS=48;
 private WorkspaceCodec122(){}
 private static final java.util.regex.Pattern FIELD=java.util.regex.Pattern.compile("[A-Za-z][A-Za-z0-9]{0,31}");

 public static byte[] encode(Map<String,String> fields,int max)throws IOException {
  if(fields.isEmpty()||fields.size()>MAX_FIELDS)throw new IOException("FORMAT");
  var bytes=new ByteArrayOutputStream();
  try(var out=new DataOutputStream(bytes)){
   out.writeInt(fields.size());
   var encoder=StandardCharsets.UTF_8.newEncoder().onMalformedInput(CodingErrorAction.REPORT);
   for(var field:new TreeMap<>(fields).entrySet()){
    if(!FIELD.matcher(field.getKey()).matches())throw new IOException("FORMAT");
    out.writeUTF(field.getKey());
    if(field.getValue().length()>max)throw new IOException("LIMIT");
    ByteBuffer encoded=encoder.encode(CharBuffer.wrap(field.getValue()));
    byte[] value=new byte[encoded.remaining()];
    if(bytes.size()+4L+value.length>max)throw new IOException("LIMIT");
    encoded.get(value);
    out.writeInt(value.length);
    out.write(value);
   }
  }
  return bytes.toByteArray();
 }

 public static Map<String,String> decode(byte[] bytes,int max)throws IOException {
  if(bytes.length>max)throw new IOException("LIMIT");
  try(var input=new DataInputStream(new ByteArrayInputStream(bytes))){
   int fields=count(input,MAX_FIELDS);
   if(fields==0)throw new IOException("FORMAT");
   var result=new LinkedHashMap<String,String>();
   var decoder=StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT);
   String previous="";
   for(int n=0;n<fields;n++){
    // writeUTF uses a two-byte length. Field names admit only ASCII in canonical order.
    int keyLength=input.readUnsignedShort();
    if(keyLength<1||keyLength>32)throw new IOException("FORMAT");
    byte[] keyBytes=input.readNBytes(keyLength);
    if(keyBytes.length!=keyLength)throw new EOFException();
    String key=new String(keyBytes,StandardCharsets.US_ASCII);
    if(!FIELD.matcher(key).matches()||key.compareTo(previous)<=0)throw new IOException("FORMAT");
    int length=count(input,max);
    byte[] value=input.readNBytes(length);
    if(value.length!=length)throw new EOFException();
    result.put(key,decoder.decode(ByteBuffer.wrap(value)).toString());
    previous=key;
   }
   if(input.read()!=-1)throw new IOException("FORMAT");
   return Map.copyOf(result);
  }
 }
 public static void id(DataOutputStream o,CollaborativeDocument121.Id id)throws IOException{o.writeLong(id.actor().getMostSignificantBits());o.writeLong(id.actor().getLeastSignificantBits());o.writeLong(id.clock());}
 public static CollaborativeDocument121.Id id(DataInputStream i)throws IOException{return new CollaborativeDocument121.Id(new UUID(i.readLong(),i.readLong()),i.readLong());}
 public static String id(CollaborativeDocument121.Id id){return id.actor()+":"+id.clock();}public static CollaborativeDocument121.Id id(String value){int n=value.lastIndexOf(':');if(n<1)throw new IllegalArgumentException("ANCHOR");return new CollaborativeDocument121.Id(UUID.fromString(value.substring(0,n)),Long.parseLong(value.substring(n+1)));}
 public static String batch(CollaborativeDocument121.Batch batch)throws IOException{var bytes=new ByteArrayOutputStream();try(var o=new DataOutputStream(bytes)){o.writeInt(batch.inserts().size());for(var n:batch.inserts()){id(o,n.id());id(o,n.after());o.writeInt(n.codepoint());}o.writeInt(batch.deletes().size());for(var id:batch.deletes())id(o,id);}if(bytes.size()>20000)throw new IOException("LIMIT");return Base64.getEncoder().encodeToString(bytes.toByteArray());}
 public static CollaborativeDocument121.Batch batch(UUID actor,String value)throws IOException{try(var i=new DataInputStream(new ByteArrayInputStream(unbase(value,20000)))){int n=count(i,256);var inserts=new ArrayList<CollaborativeDocument121.Insert>();for(int k=0;k<n;k++)inserts.add(new CollaborativeDocument121.Insert(id(i),id(i),i.readInt()));int nd=count(i,256);var deletes=new ArrayList<CollaborativeDocument121.Id>();for(int k=0;k<nd;k++)deletes.add(id(i));if(i.available()!=0)throw new IOException("FORMAT");return new CollaborativeDocument121.Batch(actor,inserts,deletes);}catch(IllegalArgumentException e){throw new IOException("FORMAT",e);}}
 public static String document(CollaborativeDocument121.Snapshot doc)throws IOException{if(doc.nodes().size()>MAX_NODES)throw new IOException("DOCUMENT_LIMIT");var bytes=new ByteArrayOutputStream();try(var o=new DataOutputStream(new DeflaterOutputStream(bytes))){o.writeLong(doc.revision());o.writeInt(doc.nodes().size());for(var n:doc.nodes()){id(o,n.id());id(o,n.after());o.writeInt(n.codepoint());o.writeBoolean(doc.deleted().contains(n.id()));}}if(bytes.size()>280000)throw new IOException("DOCUMENT_LIMIT");return Base64.getEncoder().encodeToString(bytes.toByteArray());}
 public static CollaborativeDocument121.Snapshot document(String value)throws IOException{byte[] bytes=inflate142(unbase(value,280000),MAX_NODES*53+12,"DOCUMENT_LIMIT");try(var i=new DataInputStream(new ByteArrayInputStream(bytes))){long rev=i.readLong();int n=count(i,MAX_NODES);var nodes=new ArrayList<CollaborativeDocument121.Insert>();var deleted=new HashSet<CollaborativeDocument121.Id>();for(int k=0;k<n;k++){var node=new CollaborativeDocument121.Insert(id(i),id(i),i.readInt());nodes.add(node);if(i.readBoolean())deleted.add(node.id());}if(i.available()!=0)throw new IOException("FORMAT");var d=new CollaborativeDocument121.Snapshot(nodes,deleted,rev);new CollaborativeDocument121(d);return d;}catch(IllegalArgumentException e){throw new IOException("FORMAT",e);}}
 /** One bounded zlib stream, without ignored padding or concatenated extra streams. */
 static byte[] inflate142(byte[] packed,int limit,String limitCode)throws IOException {
  Inflater inflater=new Inflater();
  try(var input=new ByteArrayInputStream(packed);var stream=new InflaterInputStream(input,inflater)){
   byte[] raw=stream.readNBytes(limit+1);
   if(raw.length>limit)throw new IOException(limitCode);
   if(!inflater.finished()||inflater.getRemaining()!=0||input.available()!=0)throw new IOException("FORMAT");
   return raw;
  }finally{inflater.end();}
 }
 private static int count(DataInputStream i,int max)throws IOException{int n=i.readInt();if(n<0||n>max)throw new IOException("LIMIT");return n;}
 private static byte[] unbase(String s,int max)throws IOException{if(s.length()>(max+2)/3*4)throw new IOException("LIMIT");try{byte[] b=Base64.getDecoder().decode(s);if(b.length>max||!Base64.getEncoder().encodeToString(b).equals(s))throw new IOException("FORMAT");return b;}catch(IllegalArgumentException e){throw new IOException("FORMAT",e);}}
}
