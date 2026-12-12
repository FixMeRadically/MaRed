package com.fixmer.genesis.technology.workspace.live122;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * Workspace request queue, retries and response dispatch. Call from a single application thread.
 * A session is pinned to the connection identity captured by its host at construction.
 */
public final class WorkspaceSession {
    public interface Host {
        Object connection();
        boolean channel(Object connection);
        void send(byte[] packet);
        long now();
        void failed(Exception failure);

        default Map<String, String> sign(Map<String, String> request) throws Exception {
            return request;
        }
    }

    /** One dispatcher per client application, sharing a serial request lane per connection. */
    public static final class Connections {
        private final Set<WorkspaceSession> attached =
                Collections.newSetFromMap(new IdentityHashMap<>());
        private long order;

        public void detachDisconnected(Object current) {
            for (var session : new ArrayList<>(attached)) {
                if (current == null || session.connection != current) {
                    session.suspended = true;
                    session.fail135("DISCONNECTED", true);
                    session.detach();
                }
            }
        }

        /** Delivers a frame only to the connection that actually received it. */
        public void receive(Object sender, byte[] packet) throws IOException {
            if (sender == null || attached.isEmpty()) return;
            var answer = WorkspaceCodec122.decode(packet, WorkspaceCodec122.RESPONSE);
            for (var session : new ArrayList<>(attached)) {
                if (session.connection == sender) session.accept(answer);
            }
        }
    }

    private final boolean pointerOnly149;
    private final Host host;
    private final Connections connections;
    private final Object connection;
    private final WorkspaceOutbox130 outbox130=new WorkspaceOutbox130();
    private Consumer<Map<String,String>> events130=d->{};
    private Map<String,String> pending;
    private Consumer<Map<String,String>> callback;
    private WorkspaceRequest123 retry;
    private boolean attached,suspended;
    private String actor,store;
    private String result="IDLE";

    public WorkspaceSession(Connections connections, Host host, boolean transientOnly) {
        this.connections = Objects.requireNonNull(connections);
        this.host = Objects.requireNonNull(host);
        this.pointerOnly149 = transientOnly;
        this.connection = host.connection();
    }

    public void events(Consumer<Map<String, String>> handler) {
        events130 = Objects.requireNonNull(handler);
    }

    public void attach() {
        attached = true;
        connections.attached.add(this);
    }

    public void detach() {
        attached = false;
        connections.attached.remove(this);
        pending = null;
        callback = null;
        retry = null;
        outbox130.clear();
    }

    public String result() {
        return result;
    }

    public boolean connected(){Object current=host.connection();return !suspended&&current!=null&&current==connection&&host.channel(current);}
    public boolean readyForSend152(){return connected()&&!busy()&&!blocked147();}
    public boolean busy(){return pending!=null||outbox130.size()>0;}
    private long sent147,pendingAt149,editRtt149=-1;
    public long editConfirmationMillis149(){return editRtt149<0?-1:editRtt149/1_000_000L;}
    private boolean blocked147(){
        if(pointerOnly149)return false;
        for(var peer:connections.attached)if(peer!=this&&!peer.pointerOnly149&&peer.connection==connection&&peer.connected()&&(peer.pending!=null||peer.outbox130.size()>0&&peer.sent147<sent147))return true;
        return false;
    }
    private boolean structural130(Map<String,String> request){return Set.of("REMOVE_WORKSPACE","NEW","DELETE_REVIEW","DELETE","RENAME","RESTORE","COMPACT","TEMPLATE126","IMPORT_TEXT126").contains(request.get("op"));}
    public boolean blocksEdits(){return pending!=null&&structural130(pending)||outbox130.any(this::structural130);}
    private void notify135(Consumer<Map<String,String>> done,Map<String,String> answer){if(done!=null)try{done.accept(answer);}catch(RuntimeException failure){host.failed(failure);}}
    private void fail135(String code,boolean all){
        var done=callback;pending=null;callback=null;retry=null;result=code;
        var waiting=new ArrayList<WorkspaceOutbox130.Entry>();
        if(all)for(var entry=outbox130.poll();entry!=null;entry=outbox130.poll())waiting.add(entry);
        notify135(done,Map.of("result",code));
        for(var entry:waiting)notify135(entry.callback(),Map.of("result",code));
    }
    public void send(Map<String,String> request,Consumer<Map<String,String>> done){
        if(!attached||!connected()){result="DISCONNECTED";notify135(done,Map.of("result",result));return;}
        if(pointerOnly149&&!Set.of("POINTER149","CARET151").contains(request.get("op"))){notify135(done,Map.of("result","INVALID"));return;}
        try{WorkspaceHub122.request(request);}catch(RuntimeException invalid){notify135(done,Map.of("result","INVALID"));return;}
        if(pending!=null||outbox130.size()>0||blocked147()){
            if(!outbox130.offer(request,done))notify135(done,Map.of("result","BUSY"));
            return;
        }
        start147(request,done);
    }
    public boolean stream154(Map<String,String> request){
        if(!pointerOnly149||!attached||!connected()||!"POINTER149".equals(request.get("op"))||!"true".equals(request.get("stream154")))return false;
        long now=host.now();if(streamSent154&&now-streamAt154<40_000_000L)return false;
        try{WorkspaceHub122.request(request);host.send(WorkspaceCodec122.encode(request,WorkspaceCodec122.REQUEST));streamSent154=true;streamAt154=now;return true;}
        catch(Exception failure){host.failed(failure);return false;}
    }
    private boolean streamSent154;private long streamAt154;
    private void start147(Map<String,String> request,Consumer<Map<String,String>> done){
        try{request=host.sign(request);}catch(Exception failure){notify135(done,Map.of("result","AUTH153_REQUIRED"));return;}sent147=++connections.order;pendingAt149=host.now();pending=Map.copyOf(request);callback=done;retry=new WorkspaceRequest123(pending,host.now());result="WAITING";
        try{transmit();}catch(Exception failure){fail135("INVALID",false);host.failed(failure);}
    }
    private void transmit()throws java.io.IOException{host.send(WorkspaceCodec122.encode(pending,WorkspaceCodec122.REQUEST));}
    private void pump130(){if(attached&&connected()&&pending==null&&!blocked147()){var next=outbox130.poll();if(next!=null)start147(next.request(),next.callback());}}
    public void tick() {
        if (!connected()) {
            fail135("DISCONNECTED",true);
            return;
        }
        if (pending == null) {
            pump130();
            return;
        }
        if (pointerOnly149) {
            if (host.now()-pendingAt149 >= 250_000_000L) fail135("UNKNOWN",false);
            return;
        }
        advanceRequest(host.now());
    }

    private void advanceRequest(long now) {
        switch (retry.tick(now)) {
            case UNKNOWN -> {
                fail135("UNKNOWN",false);
                pump130();
            }
            case SEND -> {
                result="RETRY";
                try {
                    transmit();
                } catch (Exception failure) {
                    fail135("DISCONNECTED",true);
                    host.failed(failure);
                }
            }
        }
    }

    /** Direct receive for a transport dedicated to a single session. */
    public void receive(byte[] bytes) {
        if (!attached || !connected()) return;
        try {
            accept(WorkspaceCodec122.decode(bytes, WorkspaceCodec122.RESPONSE));
        } catch (java.io.IOException invalid) {
            host.failed(invalid);
        }
    }

    private void accept(Map<String, String> answer) {
        if (!attached || !connected()) return;
        try {
            if (answer.containsKey("event130")) {
                if (actor!=null && store!=null && actor.equals(answer.get("actor")) && store.equals(answer.get("store")))
                    notify135(events130,answer);
                return;
            }
            if (pending==null || !pending.get("request").equals(answer.get("request"))) return;
            if ("BUSY".equals(answer.get("result"))) {
                if (pointerOnly149) fail135("BUSY",false);
                else {
                    retry.busy(host.now());
                    result="RETRY";
                }
                return;
            }
            if (!acceptIdentity(answer)) return;

            String project=pending.get("project");
            if (!project.isEmpty() && answer.containsKey("project") && !project.equals(answer.get("project")))
                throw new IllegalArgumentException("PROJECT");
            recordConfirmation(answer);

            var done=callback;
            pending=null;
            callback=null;
            retry=null;
            result=answer.getOrDefault("result","INVALID");
            notify135(done,answer);
            pump130();
        } catch (Exception failure) {
            fail135("INVALID",false);
            host.failed(failure);
        }
    }

    private boolean acceptIdentity(Map<String,String> answer) {
        if (answer.containsKey("actor")) {
            if (actor!=null && !actor.equals(answer.get("actor"))) {
                suspended=true;
                fail135("IDENTITY_CHANGED",true);
                return false;
            }
            actor=answer.get("actor");
        }
        if (answer.containsKey("store")) {
            if (store!=null && !store.equals(answer.get("store"))) {
                suspended=true;
                fail135("STORE_CHANGED",true);
                return false;
            }
            store=answer.get("store");
        }
        return true;
    }

    private void recordConfirmation(Map<String,String> answer) {
        if (!"EDIT".equals(pending.get("op")) || !"OK".equals(answer.get("result"))) return;
        long elapsed=host.now()-pendingAt149;
        if (elapsed>=0) editRtt149=editRtt149<0?elapsed:(long)(editRtt149*.75+elapsed*.25);
    }
    public static Map<String,String> request(String op,String project,Map<String,String> fields){var request=new TreeMap<>(fields);request.put("request",UUID.randomUUID().toString());request.put("op",op);request.put("project",project);return Map.copyOf(request);}
}
