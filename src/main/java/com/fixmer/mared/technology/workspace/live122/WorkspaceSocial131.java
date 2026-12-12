package com.fixmer.mared.technology.workspace.live122;

import com.fixmer.mared.Mared;
import com.fixmer.mared.gui2.shell.MaredShellScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

/** One inbox per play connection. Opening a room fetches its catalog, then files as they are opened. */
@EventBusSubscriber(modid = Mared.MOD_ID, value = Dist.CLIENT)
public final class WorkspaceSocial131 {
    private static Object connection;
    private static WorkspaceClient122 client;
    private static List<String[]> inbox = List.of();
    private static final Set<String> seen = new HashSet<>();
    private static long nextPoll, toastUntil;
    private static String[] toast;
    private static boolean replying;

    private WorkspaceSocial131() {}

    static List<String[]> inbox() { return inbox; }
    static boolean ready() { return client != null && client.connected(); }
    static boolean replying() { return replying; }

    static void call(String op, String project, Map<String,String> fields, Consumer<Map<String,String>> done) {
        if (!ready()) {
            done.accept(Map.of("result","DISCONNECTED"));
            return;
        }
        var owner = client;
        owner.send(WorkspaceClient122.request(op,project,fields),answer -> {
            if (client != owner || connection != Minecraft.getInstance().getConnection()) return;
            if (!"OK".equals(answer.get("result")) && !op.equals("INBOX131"))
                error(answer.getOrDefault("result","INVALID"));
            done.accept(answer);
        });
    }

    static void error(String code) {
        show(new String[]{"","","ERROR","",WorkspaceScreen122.status(code).getString(),"Workspace",""});
    }

    private static void show(String[] row) {
        toast = row;
        toastUntil = System.nanoTime()+9_000_000_000L;
    }

    @SubscribeEvent public static void tick(ClientTickEvent.Post event) {
        Object current = Minecraft.getInstance().getConnection();
        WorkspaceClient122.detachDisconnected135(current);
        if (current != connection) {
            if (client != null) client.detach();
            connection = current;
            client = current == null ? null : new WorkspaceClient122();
            if (client != null) client.attach();
            inbox = List.of();
            seen.clear();
            toast = null;
            replying = false;
            nextPoll = 0;
        }
        if (client == null) return;
        client.tick();
        long now = System.nanoTime();
        if (!ready() || client.busy() || replying || nextPoll != 0 && now-nextPoll < 0) return;
        nextPoll = now+2_000_000_000L;
        call("INBOX131","",Map.of(),answer -> {
            if (!"OK".equals(answer.get("result"))) return;
            inbox = answer.getOrDefault("inbox131","").lines().map(row -> row.split("\\|",7))
                    .filter(row -> row.length==7).toList();
            seen.retainAll(inbox.stream().map(row -> row[0]).toList());
            if (toast != null && !toast[0].isEmpty() && !seen.contains(toast[0])) toast = null;
            for (var row : inbox) if (seen.add(row[0])) show(row);
        });
    }

    private static boolean canOpen(Screen current) {
        if (current instanceof WorkspaceBuild125 build && build.running131()) {
            error("BUILD_BUSY");
            return false;
        }
        return true;
    }

    static void openInbox() {
        var mc = Minecraft.getInstance();
        if (!canOpen(mc.screen)) return;
        if (mc.screen instanceof MaredShellScreen shell) shell.suspendForSettings();
        mc.setScreen(new WorkspaceInbox131(mc.screen));
    }

    static void openOffer(String id, Screen previous) {
        if (!canOpen(previous)) return;
        call("OFFER131","",Map.of("offer",id),data -> {
            var mc = Minecraft.getInstance();
            if (!"OK".equals(data.get("result")) || mc.screen != previous) return;
            if (previous instanceof MaredShellScreen shell) shell.suspendForSettings();
            mc.setScreen(new WorkspaceConsent131(previous,data));
        });
    }

    static void dismiss(String id, Consumer<String> complete) {
        if (replying) {
            complete.accept("BUSY");
            return;
        }
        var screen = Minecraft.getInstance().screen;
        replying = true;
        call("DECLINE131","",Map.of("offer",id),answer -> {
            replying = false;
            if ("OK".equals(answer.get("result"))) changedInbox();
            if (Minecraft.getInstance().screen == screen) complete.accept(answer.getOrDefault("result","INVALID"));
        });
    }

    static void accept(Map<String,String> offer, Screen previous) {
        if (replying) return;
        replying = true;
        var screen = Minecraft.getInstance().screen;
        call("ACCEPT131","",Map.of("offer",offer.get("offer")),answer -> {
            String result = answer.getOrDefault("result","INVALID");
            if ("INVITE".equals(offer.get("kind131")) && Set.of("UNKNOWN","INVALID").contains(result)) {
                // A committed membership can be read back even if the consent response was lost.
                var mc = Minecraft.getInstance();
                if (mc.screen != screen) {
                    replying=false;
                    return;
                }
                var recovery = new WorkspaceJoinScreen131(previous);
                mc.setScreen(recovery);
                call("VIEW",offer.get("project"),Map.of(),data -> finishJoin(data,recovery,previous));
                return;
            }
            replying = false;
            if (!"OK".equals(result)) return;
            changedInbox();
            var mc = Minecraft.getInstance();
            if (mc.screen != screen) return;
            if ("true".equals(answer.get("joined131"))) {
                if (!WorkspaceIntegrated132.tryEnter135(answer,previous)) mc.setScreen(previous);
            } else {
                mc.setScreen(previous);
            }
        });
    }

    private static void finishJoin(Map<String,String> data, WorkspaceJoinScreen131 screen, Screen previous) {
        replying = false;
        if (!"OK".equals(data.get("result"))) {
            screen.fail(data.getOrDefault("result","INVALID"));
            return;
        }
        changedInbox();
        var mc = Minecraft.getInstance();
        if (mc.screen == screen && !WorkspaceIntegrated132.tryEnter135(data,previous)) mc.setScreen(previous);
    }

    private static void changedInbox() {
        nextPoll = 0;
        toast = null;
    }

    private static void drawToast(GuiGraphics g) {
        if (toast == null || System.nanoTime()-toastUntil >= 0) return;
        var mc = Minecraft.getInstance();
        int width = Math.min(310,mc.getWindow().getGuiScaledWidth()-20);
        if (width < 96) return;
        int x = mc.getWindow().getGuiScaledWidth()-width-10;
        g.pose().pushPose();
        try {
            g.pose().translate(0,0,800);
            g.fill(x,10,x+width,75,0xf0222832);
            g.renderOutline(x,10,width,65,0xffdfe6ef);
            g.drawString(mc.font,WorkspaceScreen122.tr("notice."+toast[2]),x+10,19,0xffeff3f8,false);
            g.drawString(mc.font,mc.font.plainSubstrByWidth(toast[4]+" · "+toast[5],width-20),
                    x+10,36,0xffcbd4e1,false);
            if (!toast[0].isEmpty())
                g.drawString(mc.font,WorkspaceScreen122.tr("notice_open131"),x+10,55,0xffaebfd3,false);
        } finally {
            g.pose().popPose();
        }
    }

    @SubscribeEvent public static void hud(RenderGuiEvent.Post event) {
        if (Minecraft.getInstance().screen == null) drawToast(event.getGuiGraphics());
    }

    @SubscribeEvent public static void screen(ScreenEvent.Render.Post event) { drawToast(event.getGuiGraphics()); }

    @SubscribeEvent public static void key(ScreenEvent.KeyPressed.Pre event) {
        if (event.getKeyCode() == 298 && ready()) {
            openInbox();
            event.setCanceled(true);
        }
    }

    @SubscribeEvent public static void gameKey(InputEvent.Key event) {
        if (event.getKey()==298 && event.getAction()==1 && Minecraft.getInstance().screen==null && ready())
            openInbox();
    }

    @SubscribeEvent public static void click(ScreenEvent.MouseButtonPressed.Pre event) {
        if (toast==null || toast[0].isEmpty() || System.nanoTime()-toastUntil>=0 || event.getButton()!=0) return;
        int viewport = Minecraft.getInstance().getWindow().getGuiScaledWidth();
        int width = Math.min(310,viewport-20), x = viewport-width-10;
        if (width>=96 && event.getMouseX()>=x && event.getMouseX()<=x+width
                && event.getMouseY()>=10 && event.getMouseY()<=75) {
            String id = toast[0];
            toast = null;
            openOffer(id,event.getScreen());
            event.setCanceled(true);
        }
    }
}
