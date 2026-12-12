package com.fixmer.genesis.technology.server.remote;

import com.fixmer.genesis.technology.server.firstlaunch.*;
import java.io.*;
import java.net.*;
import java.nio.file.*;
import java.util.*;

/** The address comes from the signed running session, not edited next-start properties or a remote packet. */
public final class ServerJoin128 {
    public record Target(String address,String label,List<String> lan){public Target{lan=List.copyOf(lan);}}
    private ServerJoin128(){}
    public static String address(String bind,String port)throws IOException{
        if(bind==null||port==null||!port.matches("[0-9]{1,5}"))throw new IOException("SERVER128_ADDRESS");
        int value=Integer.parseInt(port);if(value<1||value>65535)throw new IOException("SERVER128_ADDRESS");
        String host = bind;
        if (ServerLocalTarget109.wildcard(bind))
            host = ipv4Wildcard(bind) || bind.isEmpty() ? "127.0.0.1" : "::1";
        if(host.startsWith("[")&&host.endsWith("]"))host=host.substring(1,host.length()-1);
        String result=(host.contains(":")?"["+host+"]":host)+":"+value;
        try{var parsed=ServerLocalTarget109.parse(result);if(!parsed.host().equals(host)||parsed.port()!=value)throw new IllegalArgumentException();}catch(IllegalArgumentException invalid){throw new IOException("SERVER128_ADDRESS",invalid);}
        return result;
    }
    public static boolean sameAddress(String a,String b){try{return canonical(a).equals(canonical(b));}catch(IllegalArgumentException bad){return false;}}
    private static String canonical(String value) {
        var endpoint = ServerLocalTarget109.parse(value);
        String host = endpoint.host().toLowerCase(Locale.ROOT);
        if (host.equals("localhost")) return "loopback|" + endpoint.port();
        if (host.indexOf(':') >= 0) {
            int zone = host.indexOf('%');
            String literal = zone < 0 ? host : host.substring(0, zone);
            try {
                var address = ServerLocalTarget109.literal(literal);
                if (address.isLoopbackAddress()) return "loopback|" + endpoint.port();
                host = address.getHostAddress() + (zone < 0 ? "" : host.substring(zone));
            } catch (IllegalArgumentException invalid) {
                throw new IllegalArgumentException("SERVER128_ADDRESS", invalid);
            }
        }
        if (host.matches("127\\.[0-9]{1,3}\\.[0-9]{1,3}\\.[0-9]{1,3}")) {
            if (ServerLocalTarget109.literal(host).isLoopbackAddress()) host = "loopback";
        }
        return host + "|" + endpoint.port();
    }

    private static boolean ipv4Wildcard(String bind) {
        if (bind.isEmpty()) return false;
        String literal = bind.startsWith("[") && bind.endsWith("]") ? bind.substring(1,bind.length()-1) : bind;
        return ServerLocalTarget109.literal(literal) instanceof Inet4Address;
    }

    public static List<String> lanAddresses(String bind, String port) throws Exception {
        var addresses = ServerLocalTarget109.wildcard(bind) ? ServerLocalTarget109.localAddresses() : List.<InetAddress>of();
        return lanAddresses(bind, port, addresses);
    }

    public static List<String> lanAddresses(String bind, String port, List<InetAddress> addresses) throws Exception {
        var endpoint = ServerLocalTarget109.parse(address(bind, port));
        if (!ServerLocalTarget109.wildcard(bind)) {
            var bound = InetAddress.getByName(endpoint.host());
            return bound.isLoopbackAddress() ? List.of() : List.of(address(bind, port));
        }
        boolean ipv4Only = ipv4Wildcard(bind);
        var eligible = addresses.stream()
                .filter(candidate -> !candidate.isAnyLocalAddress() && !candidate.isLoopbackAddress()
                        && !candidate.isMulticastAddress() && !candidate.isLinkLocalAddress())
                .filter(candidate -> !ipv4Only || candidate instanceof Inet4Address)
                .sorted(Comparator.comparingInt(ServerJoin128::lanPriority).thenComparing(InetAddress::getHostAddress))
                .map(candidate -> candidate.getHostAddress().split("%", 2)[0])
                .distinct().limit(8).toList();
        var result = new ArrayList<String>();
        for (String host : eligible) result.add(address(host, port));
        return List.copyOf(result);
    }

    private static int lanPriority(InetAddress address) {
        if (address instanceof Inet4Address && address.isSiteLocalAddress()) return 0;
        if (address instanceof Inet6Address && (address.getAddress()[0] & 0xfe) == 0xfc) return 1;
        return address instanceof Inet4Address ? 2 : 3;
    }

    /** Resolves a connection against the authenticated, currently running folder and launch. */
    public static ServerLocalTarget109.Result localMatch(Path server, ServerLocalTarget109.Endpoint game,
                                                        InetSocketAddress socket) throws Exception {
        return localMatch(server, ServerLocal105.observe(server), game, socket);
    }

    public static ServerLocalTarget109.Result localMatch(Path server, Map<String, String> state,
                                                        ServerLocalTarget109.Endpoint game,
                                                        InetSocketAddress socket) throws Exception {
        var session = liveSession(server, state);
        return ServerLocalTarget109.match(game, socket, session.get("bind"), Integer.parseInt(session.get("port")));
    }

    public static boolean sameLaunch(Map<String, String> state, String run, String generation) {
        return run != null && !run.isBlank() && run.equals(state.get("run"))
                && generation != null && generation.equals(state.get("generation"));
    }

    public static Target target(Path server, Map<String, String> state) throws Exception {
        if ("true".equals(state.get("busy"))) throw new IOException("SERVER128_NOT_READY");
        server = FirstLaunchFiles.safe(server);
        var session = liveSession(server, state);
        String name = server.getFileName() == null ? "server" : server.getFileName().toString();
        name = name.replaceAll("[\\p{Cntrl}]", "");
        if (name.length() > 64) name = name.substring(0, 64);
        List<String> lan;
        try { lan = lanAddresses(session.get("bind"), session.get("port")); }
        catch (Exception unavailable) { lan = List.of(); }
        return new Target(address(session.get("bind"), session.get("port")), "Genesis · " + name, lan);
    }

    private static Map<String, String> liveSession(Path server, Map<String, String> state) throws Exception {
        if (!ServerView105.of(state, true, false).phase().equals("RUNNING"))
            throw new IOException("SERVER128_NOT_READY");
        server=FirstLaunchFiles.safe(server);Path root=ServerApp104.root(server);byte[] key=FirstLaunchFiles.read(root.resolve("owner74.key"),32);
        var owner=LocalApply67.verify(key,FirstLaunchFiles.read(root.resolve("owner104"),16384));
        if(!"104".equals(owner.get("schema"))||!server.toString().equals(owner.get("profile"))||!Objects.equals(state.get("run"),owner.get("run")))throw new IOException("SERVER128_SESSION_CHANGED");
        UUID launch;String generation=state.getOrDefault("generation","");try{launch=UUID.fromString(state.get("launch"));if(!launch.toString().equals(state.get("launch"))||launch.equals(new UUID(0,0))||!generation.matches("[0-9]{1,9}"))throw new IllegalArgumentException();}catch(Exception bad){throw new IOException("SERVER128_SESSION_CHANGED",bad);}
        Path channel=FirstLaunchFiles.safe(root.resolve("runs").resolve(launch.toString()));
        var binding=LocalApply67.verify(key,FirstLaunchFiles.read(channel.resolve("launch104"),16384));
        if(!binding.equals(Map.of("schema","104","run",owner.get("run"),"launch",launch.toString(),"generation",generation,"profile",server.toString())))throw new IOException("SERVER128_SESSION_CHANGED");
        var session=LocalApply67.verify(key,FirstLaunchFiles.read(channel.resolve("server-"+generation+".session"),16384));
        if(!"74".equals(session.get("schema"))||!owner.get("run").equals(session.get("run"))||!generation.equals(session.get("generation")))throw new IOException("SERVER128_SESSION_CHANGED");
        address(session.get("bind"), session.get("port"));
        return session;
    }
}
