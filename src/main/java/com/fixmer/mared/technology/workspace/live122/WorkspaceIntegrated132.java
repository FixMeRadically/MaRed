package com.fixmer.mared.technology.workspace.live122;

import com.fixmer.mared.Mared;
import com.fixmer.mared.gui2.navigation.SpaceId;
import com.fixmer.mared.gui2.runtime.RuntimeProvider;
import com.fixmer.mared.gui2.shell.MaredShellScreen;
import com.fixmer.mared.gui2.spaces.StudioSpace;
import com.fixmer.mared.technology.blockbench.WorkspaceModelClient147;
import com.fixmer.mared.technology.blockbench.WorkspaceModelMirror147;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.event.GameShuttingDownEvent;

import java.util.Map;

/** Attaches a shared project to the existing workbench on the current game connection. */
@EventBusSubscriber(modid=Mared.MOD_ID,value=Dist.CLIENT)
public final class WorkspaceIntegrated132 {
    private static WorkspaceEditorSession current;
    private static Object connection;

    private WorkspaceIntegrated132() {}

    public static WorkspaceEditorSession current132() { return current; }

    public static boolean matches132(String project) {
        return current != null && project.equals(current.context132().get("project"));
    }

    public static Screen shell132(Screen fallback) {
        if (RuntimeProvider.isInstalled() && RuntimeProvider.get().host() instanceof MaredShellScreen shell) return shell;
        if (fallback instanceof MaredShellScreen) return fallback;
        return new MaredShellScreen().setInitialSpace(SpaceId.STUDIO);
    }

    public static void enter(Map<String,String> context, Screen previous) {
        tryEnter135(context,previous);
    }

    public static boolean tryEnter135(Map<String,String> context, Screen previous) {
        var mc = Minecraft.getInstance();
        Object actual = mc.getConnection();
        if (actual != connection) leave132();
        if (actual == null) {
            WorkspaceSocial131.error("DISCONNECTED");
            return false;
        }
        boolean same = current != null && current.matches(context);
        if (current != null && !same && !current.settled132()) {
            WorkspaceSocial131.error("SYNCING130");
            return false;
        }
        if (!same) {
            final WorkspaceEditorSession next;
            try {
                next = new WorkspaceEditorSession(context);
            } catch (IllegalArgumentException | NullPointerException invalid) {
                WorkspaceSocial131.error("INVALID");
                Mared.LOGGER.warn("Workspace view could not be opened",invalid);
                return false;
            }
            leave132();
            current = next;
            connection = actual;
        } else {
            current.modelMetadata147(context);
        }
        if (previous instanceof WorkspaceScreen122 manager) manager.detachClient175();
        Screen editor = shell132(previous);
        if (mc.screen != editor) {
            if (mc.screen instanceof MaredShellScreen shell) shell.suspendForSettings();
            mc.setScreen(editor);
        }
        if (RuntimeProvider.isInstalled()) {
            var runtime = RuntimeProvider.get();
            if (!(runtime.navigation().current() instanceof StudioSpace))
                runtime.navigation().open(SpaceId.STUDIO);
            runtime.session().workbench().openShared132(current);
        }
        return true;
    }

    public static void openAt132(String path, int line) {
        if (current == null) return;
        var mc = Minecraft.getInstance();
        var editor = shell132(mc.screen);
        if (mc.screen != editor) mc.setScreen(editor);
        if (RuntimeProvider.isInstalled()) {
            var runtime = RuntimeProvider.get();
            if (!(runtime.navigation().current() instanceof StudioSpace)) runtime.navigation().open(SpaceId.STUDIO);
            runtime.session().workbench().openSharedFile132(current,path,line);
        }
    }

    public static void leave132() {
        if (current != null) current.close();
        current = null;
        connection = null;
    }

    @SubscribeEvent public static void closing(GameShuttingDownEvent event) {
        try {
            leave132();
        } finally {
            WorkspaceEditorSession.finishDraftIO();
        }
    }

    @SubscribeEvent public static void tick(ClientTickEvent.Post event) {
        WorkspaceModelClient147.tickAll147();
        if (current == null) return;
        if (Minecraft.getInstance().getConnection() != connection) {
            leave132();
        } else {
            current.tick();
            WorkspaceModelMirror147.tick(current);
        }
    }
}
