package com.fixmer.mared.technology.server.setup;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonParser;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/** Scalar fields for small configurations. Other content remains directly editable in the text view. */
public final class ConfigValues156 {
    public record Value(String key,String value) {}
    private record Span(Value value,int start,int end) {}
    private static final int TEXT_LIMIT=131072, FIELD_LIMIT=512;
    private static final Pattern LINES=Pattern.compile("[^\\r\\n]+");
    private static final Pattern ASSIGNMENT=Pattern.compile("^\\s*([A-Za-z0-9_.-]+)\\s*[=:]\\s*(.*)$");
    private static final Gson PRETTY=new GsonBuilder().setPrettyPrinting().create();

    private ConfigValues156() {}

    public static List<Value> list(String path,String text) {
        String name=path.toLowerCase(Locale.ROOT);
        if (text.length()>TEXT_LIMIT || name.endsWith(".yaml") || name.endsWith(".yml")
                || text.contains("\"\"\"") || text.contains("'''")) return List.of();
        if (name.endsWith(".json")) {
            try {
                var fields=new ArrayList<Value>();
                JsonElement root=JsonParser.parseString(text.startsWith("\ufeff")?text.substring(1):text);
                if (root.isJsonObject()) flatten(root,"",0,fields);
                return List.copyOf(fields);
            } catch (RuntimeException unsupported) {
                return List.of();
            }
        }
        return spans(name,text).stream().map(Span::value).toList();
    }

    private static void flatten(JsonElement node,String parent,int depth,List<Value> out) {
        if (depth>24 || out.size()>=FIELD_LIMIT) throw new IllegalArgumentException("SERVER156_FORM_LIMIT");
        if (node.isJsonObject()) {
            for (var property:node.getAsJsonObject().entrySet()) {
                String name=property.getKey().replace("~","~0").replace("/","~1");
                flatten(property.getValue(),parent.isEmpty()?name:parent+"/"+name,depth+1,out);
            }
        } else if (node.isJsonPrimitive() || node.isJsonNull()) {
            out.add(new Value(parent,node.toString()));
        }
    }

    private static List<Span> spans(String name,String text) {
        boolean toml=name.endsWith(".toml");
        boolean properties=name.endsWith(".properties");
        var fields=new ArrayList<Span>();
        var lines=LINES.matcher(text);
        String table="";
        while (lines.find()) {
            String line=lines.group();
            int bom=lines.start()==0 && line.startsWith("\ufeff")?1:0;
            String body=line.substring(bom);
            int comment=toml?commentOffset(body):body.length();
            String trimmed=body.substring(0,comment).strip();
            if (trimmed.startsWith("[") && trimmed.endsWith("]")) {
                if (trimmed.startsWith("[[")) return List.of();
                table=trimmed.substring(1,trimmed.length()-1);
                continue;
            }
            if (properties && continuation(body)) return List.of();
            var match=ASSIGNMENT.matcher(body.substring(0,comment));
            if (!match.matches()) continue;
            String key=table.isEmpty()?match.group(1):table+"/"+match.group(1);
            String value=match.group(2).stripTrailing();
            int start=lines.start()+bom+match.start(2);
            fields.add(new Span(new Value(key,value),start,start+value.length()));
            if (fields.size()>FIELD_LIMIT) return List.of();
        }
        return List.copyOf(fields);
    }

    private static int commentOffset(String line) {
        char quote=0;
        boolean escaped=false;
        for (int i=0;i<line.length();i++) {
            char c=line.charAt(i);
            if (escaped) { escaped=false; continue; }
            if (quote=='"' && c=='\\') { escaped=true; continue; }
            if (c==quote) quote=0;
            else if (quote==0 && (c=='"' || c=='\'')) quote=c;
            else if (quote==0 && c=='#') return i;
        }
        return line.length();
    }

    private static boolean continuation(String line) {
        int end=line.length(), start=end;
        while (start>0 && line.charAt(start-1)=='\\') start--;
        return (end-start)%2!=0;
    }

    public static String replace(String path,String text,String key,String value) {
        if (value.indexOf('\n')>=0 || value.indexOf('\r')>=0) throw new IllegalArgumentException("SERVER156_VALUE_NEWLINE");
        String name=path.toLowerCase(Locale.ROOT);
        if (name.endsWith(".json")) return replaceJson(text,key,value);
        if (text.length()>TEXT_LIMIT) throw new IllegalArgumentException("SERVER156_FORM_LIMIT");
        Span selected=null;
        for (var span:spans(name,text)) {
            if (!span.value().key().equals(key)) continue;
            if (selected!=null) throw new IllegalArgumentException("SERVER156_DUPLICATE_KEY");
            selected=span;
        }
        if (selected==null) throw new IllegalArgumentException("SERVER156_KEY_MISSING");
        return text.substring(0,selected.start())+value+text.substring(selected.end());
    }

    private static String replaceJson(String text,String key,String value) {
        boolean bom=text.startsWith("\ufeff");
        var root=JsonParser.parseString(bom?text.substring(1):text);
        var node=root.getAsJsonObject();
        String[] keys=key.split("/",-1);
        for (int i=0;i<keys.length-1;i++) node=node.getAsJsonObject(unescape(keys[i]));
        var replacement=JsonParser.parseString(value);
        if (!replacement.isJsonPrimitive() && !replacement.isJsonNull()) throw new IllegalArgumentException("SERVER156_SCALAR_REQUIRED");
        node.add(unescape(keys[keys.length-1]),replacement);
        String result=PRETTY.toJson(root)+"\n";
        return (bom?"\ufeff":"")+(text.contains("\r\n")?result.replace("\n","\r\n"):result);
    }

    private static String unescape(String key) { return key.replace("~1","/").replace("~0","~"); }
}
