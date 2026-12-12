package com.fixmer.mared.technology.server.setup;

import com.fixmer.genesis.technology.server.remote.ServerHistory;
import com.fixmer.mared.gui2.framework.render.TextUtils;
import com.fixmer.mared.gui2.framework.screen.MaredScreen;
import com.fixmer.mared.technology.editor.GenesisEditorVisuals;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.io.IOException;
import java.nio.file.Path;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;

final class ServerHistoryScreen extends MaredScreen {
    private static final int TOP=60,ROW=22;
    private static final DateTimeFormatter DATE=DateTimeFormatter.ofPattern("dd.MM HH:mm:ss");
    private final Screen previous;
    private final Path server;
    private final Object connection;
    private record View(List<ServerHistory.Entry> entries,String issue) {}
    private volatile View view=new View(List.of(),"");
    private volatile boolean reading;
    private String packet="";
    private int left,span,offset;

    ServerHistoryScreen(Screen previous,Path server) {
        super(tr("title"));
        this.previous=previous;
        this.server=server;
        connection=Minecraft.getInstance().getConnection();
    }

    private static Component tr(String key,Object...args) { return Component.translatable("mared.serverhistory."+key,args); }

    @Override protected void init() {
        span=Math.min(640,Math.max(1,width-24));
        left=(width-span)/2;
        int half=(span-4)/2;
        addRenderableWidget(button151(tr("refresh"),b -> refresh()).bounds(left,height-27,half,20).build());
        addRenderableWidget(button151(tr("back"),b -> onClose()).bounds(left+half+4,height-27,span-half-4,20).build());
        refresh();
    }

    private void refresh() {
        if (server==null) {
            if (connection==minecraft.getConnection()) DedicatedPanelService75.poll(false,"");
        } else if (!reading) {
            reading=true;
            Thread.ofPlatform().daemon().name("genesis-server-history").start(() -> {
                try { view=new View(ServerHistory.read(server),""); }
                catch (IOException unavailable) { view=new View(List.of(),"history_error"); }
                finally { reading=false; }
            });
        }
    }

    @Override public void tick() {
        if (server!=null) return;
        if (connection==null || connection!=minecraft.getConnection()) {
            view=new View(List.of(),"changed");
            packet="";
            return;
        }
        DedicatedPanelService75.poll(false,"");
        var state=DedicatedPanelService75.remote();
        if (!state.containsKey("serverHistory")) {
            view=new View(List.of(),state.containsKey("serverHistoryError")?"history_error":"unavailable");
            packet="";
            return;
        }
        String rows=state.get("serverHistory");
        if (!rows.equals(packet) || !view.issue().isEmpty()) {
            packet=rows;
            try { view=new View(ServerHistory.decode(rows),""); }
            catch (IOException corrupted) { view=new View(List.of(),"history_error"); }
        }
    }

    private int capacity() { return Math.max(0,(height-93)/ROW); }

    @Override public boolean mouseScrolled(double x,double y,double dx,double dy) {
        if (y<TOP || y>=height-34 || dy==0) return super.mouseScrolled(x,y,dx,dy);
        offset=Math.clamp(offset+(dy<0?1:-1),0,Math.max(0,view.entries().size()-capacity()));
        return true;
    }

    @Override public void onClose() { open151(previous); }
    @Override public boolean isPauseScreen() { return false; }

    @Override public void render(GuiGraphics g,int mx,int my,float dt) {
        header151(g,title,left);
        var observed=view;
        if (server!=null) g.drawString(font,TextUtils.ellipsize(font,server.toString(),span),
                left,36,GenesisEditorVisuals.dim(),false);
        if (observed.entries().isEmpty()) g.drawString(font,tr(reading?"reading":
                observed.issue().isEmpty()?"empty":observed.issue()),left,TOP,GenesisEditorVisuals.text(),false);
        offset=Math.clamp(offset,0,Math.max(0,observed.entries().size()-capacity()));
        for (int i=offset;i<Math.min(observed.entries().size(),offset+capacity());i++) {
            var row=observed.entries().get(i);
            int y=TOP+(i-offset)*ROW;
            String prefix=row.kind()==ServerHistory.Kind.RELEASE?"release":"server";
            String time=DATE.format(row.time().atZone(ZoneId.systemDefault()));
            var phase=Component.translatableWithFallback("mared.serverhistory."+prefix+"."+row.phase(),row.phase());
            var caption=tr(prefix+"_row",time,phase,row.kind()==ServerHistory.Kind.RELEASE?row.label():row.generation());
            g.drawString(font,TextUtils.ellipsize(font,caption.getString(),span),left,y,GenesisEditorVisuals.text(),false);
            if (!row.reason().isEmpty()) g.drawString(font,TextUtils.ellipsize(font,row.reason(),span),
                    left,y+10,GenesisEditorVisuals.warn(),false);
        }
        super.render(g,mx,my,dt);
    }
}
