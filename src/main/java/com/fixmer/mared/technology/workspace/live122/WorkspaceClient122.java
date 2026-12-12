package com.fixmer.mared.technology.workspace.live122;

import com.fixmer.genesis.technology.workspace.live122.WorkspaceSession;
import com.fixmer.mared.Mared;
import com.fixmer.mared.technology.permissions.MaopClient153;
import net.minecraft.client.Minecraft;
import net.neoforged.neoforge.common.extensions.ICommonPacketListener;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.registration.NetworkRegistry;

import java.io.IOException;
import java.util.Map;
import java.util.function.Consumer;

/** Binds the portable Workspace session to the current NeoForge play connection. */
public final class WorkspaceClient122 {
    public interface Host135 extends WorkspaceSession.Host {
        void execute(Runnable action);
    }

    private static final WorkspaceSession.Connections connections = new WorkspaceSession.Connections();
    private final Host135 host;
    private final WorkspaceSession session;

    public WorkspaceClient122() {
        this(false);
    }

    public WorkspaceClient122(boolean transientOnly) {
        this(new NeoForgeHost(), transientOnly);
    }

    public WorkspaceClient122(Host135 host) {
        this(host, false);
    }

    public WorkspaceClient122(Host135 host, boolean transientOnly) {
        this.host = host;
        session = new WorkspaceSession(connections, host, transientOnly);
    }

    private static final class NeoForgeHost implements Host135 {
        @Override public Object connection() { return Minecraft.getInstance().getConnection(); }

        @Override public boolean channel(Object connection) {
            return connection instanceof ICommonPacketListener listener
                    && NetworkRegistry.hasChannel(listener, WorkspacePayloads122.Request.TYPE.id());
        }

        @Override public void send(byte[] bytes) {
            PacketDistributor.sendToServer(new WorkspacePayloads122.Request(bytes));
        }

        @Override public Map<String, String> sign(Map<String, String> request) throws Exception {
            return MaopClient153.sign(request);
        }

        @Override public void execute(Runnable action) { Minecraft.getInstance().execute(action); }
        @Override public long now() { return System.nanoTime(); }
        @Override public void failed(Exception failure) {
            Mared.LOGGER.warn("[Workspace135] Transport or callback failed", failure);
        }
    }

    static void receiveFromPlayConnection(Object connection, byte[] packet) {
        try {
            connections.receive(connection, packet);
        } catch (IOException invalid) {
            Mared.LOGGER.debug("[Workspace135] Invalid response frame", invalid);
        }
    }

    static void detachDisconnected135(Object connection) { connections.detachDisconnected(connection); }
    void receive135(byte[] bytes) { session.receive(bytes); }
    public void attach() { session.attach(); }
    public void detach() { session.detach(); }
    public void tick() { session.tick(); }

    /** Schedules model transfer completions on this transport's client thread. */
    public void execute149(Runnable action) {
        host.execute(action);
    }

    public boolean connected() { return session.connected(); }
    public boolean readyForSend152() { return session.readyForSend152(); }
    public boolean busy() { return session.busy(); }
    public boolean blocksEdits() { return session.blocksEdits(); }
    public long editConfirmationMillis149() { return session.editConfirmationMillis149(); }
    public String result() { return session.result(); }
    public void events130(Consumer<Map<String, String>> events) { session.events(events); }
    public boolean stream154(Map<String, String> request) { return session.stream154(request); }

    public void send(Map<String, String> request, Consumer<Map<String, String>> callback) {
        session.send(request, callback);
    }

    public static Map<String, String> request(String operation, String project, Map<String, String> fields) {
        return WorkspaceSession.request(operation, project, fields);
    }
}
