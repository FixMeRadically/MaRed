package com.fixmer.genesis.technology.server.remote;
import java.io.IOException;
import java.net.*;
import java.nio.file.*;
import com.fixmer.genesis.technology.server.firstlaunch.FirstLaunchFiles;
import java.util.*;

/** Parses the saved endpoint, preserving bare/scoped IPv6. Host ownership compares address bytes,
 * not a scope-sensitive NetworkInterface.getByInetAddress lookup. No address text is changed for the actual connection. */
public final class ServerLocalTarget109 {
    private ServerLocalTarget109(){}
    public record Endpoint(String host,int port){}
    public enum Result { MATCH, NO_PROPERTIES, PORT_MISMATCH, HOST_UNRESOLVED, HOST_NOT_LOCAL, BIND_MISMATCH }
    public static Endpoint parse(String value){
        if(value==null||value.isBlank()||value.length()>512||value.chars().anyMatch(c->Character.isWhitespace(c)||Character.isISOControl(c)))throw new IllegalArgumentException("RETURN109_ENDPOINT");
        String host=value;int port=25565;
        if(value.startsWith("[")){
            int end=value.indexOf(']');if(end<2||value.indexOf(']',end+1)>=0)throw new IllegalArgumentException("RETURN109_ENDPOINT");
            host=value.substring(1,end);String suffix=value.substring(end+1);
            if(!suffix.isEmpty()){if(!suffix.startsWith(":"))throw new IllegalArgumentException("RETURN109_ENDPOINT");port=port(suffix.substring(1));}
        }else{
            if(value.contains("[")||value.contains("]"))throw new IllegalArgumentException("RETURN109_ENDPOINT");
            int colon=value.indexOf(':');if(colon>=0&&colon==value.lastIndexOf(':')){host=value.substring(0,colon);port=port(value.substring(colon+1));}
        }
        if(host.isBlank()||host.contains("/")||host.contains("\\")||host.contains("@"))throw new IllegalArgumentException("RETURN109_ENDPOINT");
        return new Endpoint(host,port);
    }
    private static int port(String text){
        if(!text.matches("[0-9]{1,5}"))throw new IllegalArgumentException("RETURN109_PORT");
        int p=Integer.parseInt(text);if(p<1||p>65535)throw new IllegalArgumentException("RETURN109_PORT");return p;
    }
    private static boolean same(InetAddress a, InetAddress b) {
        if (!Arrays.equals(a.getAddress(), b.getAddress())) return false;
        if (a instanceof Inet6Address left && b instanceof Inet6Address right && a.isLinkLocalAddress())
            return left.getScopeId() == 0 || right.getScopeId() == 0 || left.getScopeId() == right.getScopeId();
        return true;
    }

    static boolean wildcard(String bind) {
        if (bind == null) throw new IllegalArgumentException("RETURN109_ENDPOINT");
        if (bind.isEmpty()) return true;
        String host = unbracket(bind);
        if (!host.equals("0.0.0.0") && host.indexOf(':') < 0) return false;
        try { return literal(host).isAnyLocalAddress(); }
        catch (IllegalArgumentException invalid) { return false; }
    }

    static InetAddress literal(String host) {
        if (!host.matches("[0-9A-Fa-f.:]+") || host.indexOf(':') < 0 && !host.matches("[0-9.]+"))
            throw new IllegalArgumentException("RETURN109_ENDPOINT");
        try { return InetAddress.getByName(host); }
        catch (UnknownHostException invalid) { throw new IllegalArgumentException("RETURN109_ENDPOINT", invalid); }
    }

    private static String unbracket(String host) {
        return host.startsWith("[") && host.endsWith("]") ? host.substring(1, host.length() - 1) : host;
    }

    static List<InetAddress> localAddresses() throws SocketException {
        var local = new ArrayList<InetAddress>();
        var interfaces = NetworkInterface.getNetworkInterfaces();
        int count = 0;
        while (interfaces != null && interfaces.hasMoreElements()) {
            if (++count > 256) throw new SocketException("RETURN109_INTERFACE_LIMIT");
            var network = interfaces.nextElement();
            if (!network.isUp()) continue;
            var addresses = network.getInetAddresses();
            while (addresses.hasMoreElements()) {
                if (local.size() >= 1024) throw new SocketException("RETURN109_ADDRESS_LIMIT");
                local.add(addresses.nextElement());
            }
        }
        return local;
    }

    public static Result match(Endpoint requested, InetSocketAddress socket, String bind, int port) throws IOException {
        if (requested == null && socket == null) return Result.HOST_UNRESOLVED;
        int requestedPort = socket == null ? requested.port() : socket.getPort();
        if (requestedPort != port) return Result.PORT_MISMATCH;
        List<InetAddress> targets;
        if (socket != null) {
            if (socket.isUnresolved()) return Result.HOST_UNRESOLVED;
            targets = List.of(socket.getAddress());
        } else {
            try { targets = List.of(InetAddress.getAllByName(requested.host())); }
            catch (UnknownHostException unknown) { return Result.HOST_UNRESOLVED; }
        }
        var binds = bind.isEmpty() ? List.<InetAddress>of() : List.of(InetAddress.getAllByName(unbracket(bind)));
        return evaluate(requestedPort, port, targets, localAddresses(), binds, bind.isEmpty());
    }

    /** Endpoint in a non-managed folder, only for callers inspecting the next startup settings. */
    public static Result configured(Path server, Endpoint requested, InetSocketAddress socket) throws IOException {
        Path file = FirstLaunchFiles.safe(server.resolve("server.properties"));
        if (!Files.isRegularFile(file) || Files.size(file) > 1024 * 1024) return Result.NO_PROPERTIES;
        Properties properties = new Properties();
        try (var reader = Files.newBufferedReader(file)) { properties.load(reader); }
        return match(requested, socket, properties.getProperty("server-ip", "").trim(),
                port(properties.getProperty("server-port", "25565")));
    }
    public static Result evaluate(int requestedPort,int serverPort,List<InetAddress> targets,List<InetAddress> local,List<InetAddress> binds,boolean defaultBind){
        if(requestedPort!=serverPort)return Result.PORT_MISMATCH;
        if(targets.isEmpty())return Result.HOST_UNRESOLVED;
        boolean onHost=false;
        for(InetAddress target:targets){
            if(!target.isLoopbackAddress()&&local.stream().noneMatch(a->same(target,a)))continue;
            onHost=true;
            if(defaultBind||binds.stream().anyMatch(a->same(target,a)||a.isAnyLocalAddress()&&a.getAddress().length==target.getAddress().length))return Result.MATCH;
        }
        return onHost?Result.BIND_MISMATCH:Result.HOST_NOT_LOCAL;
    }
}
