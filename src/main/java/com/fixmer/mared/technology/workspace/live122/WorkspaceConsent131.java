package com.fixmer.mared.technology.workspace.live122;

import com.fixmer.genesis.technology.workspace.collaboration121.WorkspacePolicy121;
import com.fixmer.genesis.technology.workspace.collaboration121.WorkspacePolicy121.Capability;
import com.fixmer.genesis.technology.workspace.collaboration121.WorkspacePolicy121.Panel;
import com.fixmer.genesis.technology.workspace.live122.WorkspaceInvitations131;
import com.fixmer.mared.gui2.framework.screen.MaredScreen;
import com.fixmer.mared.technology.editor.GenesisEditorVisuals;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import static com.fixmer.mared.technology.workspace.live122.WorkspaceScreen122.tr;

final class WorkspaceConsent131 extends MaredScreen {
    private final Screen previous;
    private final Map<String,String> offer;
    private final List<Component> rights = new ArrayList<>();
    private final boolean request, joined;
    private Button accept, decline, customize;
    private int scroll, x, panelWidth, footer;

    WorkspaceConsent131(Screen previous,Map<String,String> offer) {
        super(tr("notice."+offer.get("kind131")));
        this.previous=previous;
        this.offer=Map.copyOf(offer);
        request="REQUEST".equals(offer.get("kind131"));
        joined="JOINED".equals(offer.get("kind131"));
        if (!joined) {
            var policy=WorkspaceInvitations131.rights(offer);
            rights.add(tr("role."+policy.role().name()));
            rights.add(tr("whole_project"));
            for (Capability cap:Capability.values()) {
                if (cap==Capability.MANAGE_MEMBERS) continue;
                boolean allowed=WorkspacePolicy121.roleAllows(policy.role(),cap) && !policy.denied().contains(cap);
                rights.add(Component.literal(allowed?"✓ ":"□ ").append(tr("cap."+cap.name())));
            }
            for (Panel panel:policy.hidden())
                rights.add(Component.literal("□ ").append(tr("panel."+panel.name())));
            for (var scope : policy.rules()) {
                rights.add(Component.literal(scope.prefix()));
                for (Capability cap:scope.denied()) rights.add(Component.literal("□ ").append(tr("cap."+cap.name())));
                for (Panel panel:scope.hidden()) rights.add(Component.literal("□ ").append(tr("panel."+panel.name())));
            }
        }
    }

    @Override protected void init() {
        panelWidth=Math.max(1,Math.min(650,width-24));
        x=(width-panelWidth)/2;
        footer=height-28;
        int half=Math.max(1,(panelWidth-6)/2);
        accept=button(tr(joined?"close131":request?"invite131":"accept131"),x,footer,joined?panelWidth:half,
                () -> { if (joined) decline(); else WorkspaceSocial131.accept(offer,previous); });
        decline=joined?null:button(tr("decline131"),x+half+6,footer,half,this::decline);
        customize=request && height>=130 ? button(tr("permissions131"),x,footer-24,panelWidth,this::edit) : null;
    }

    private Button button(Component text,int x,int y,int width,Runnable action) {
        return addRenderableWidget(WorkspaceButton131.builder(text,b -> action.run())
                .bounds(x,Math.max(0,y),width,20).build());
    }

    private void decline() { WorkspaceSocial131.dismiss(offer.get("offer"),result -> {
        if ("OK".equals(result)) onClose();
    }); }

    private void edit() {
        minecraft.setScreen(new WorkspacePermissions131(this,offer,(rights,done) -> {
            var fields=new TreeMap<>(rights);
            fields.put("target",offer.get("sender131"));
            WorkspaceSocial131.call("INVITE131",offer.get("project"),fields,answer -> {
                String result=answer.getOrDefault("result","INVALID");
                if (!"OK".equals(result)) {
                    done.accept(result);
                    return;
                }
                WorkspaceSocial131.dismiss(offer.get("offer"),dismissed -> {
                    done.accept(dismissed);
                    if ("OK".equals(dismissed)) minecraft.setScreen(previous);
                });
            });
        },() -> {}));
    }

    @Override public void tick() {
        boolean enabled=WorkspaceSocial131.ready() && !WorkspaceSocial131.replying();
        accept.active=enabled;
        if (decline!=null) decline.active=enabled;
        if (customize!=null) customize.active=enabled;
    }

    @Override public boolean mouseScrolled(double mx,double my,double dx,double dy) {
        scroll+=dy>0?-2:2;
        return true;
    }

    @Override public void onClose() { minecraft.setScreen(previous); }
    @Override public boolean isPauseScreen() { return false; }

    @Override public void render(GuiGraphics graphics,int mouseX,int mouseY,float delta) {
        header151(graphics,title,x);
        String subtitle=offer.getOrDefault("title","")+" · "+offer.getOrDefault("senderName131","");
        graphics.drawString(font,font.plainSubstrByWidth(subtitle,panelWidth),x,36,GenesisEditorVisuals.dim(),false);
        int rows=Math.max(0,(footer-(customize==null?52:76))/16);
        scroll=Math.clamp(scroll,0,Math.max(0,rights.size()-rows));
        for (int i=0;i<rows && scroll+i<rights.size();i++) graphics.drawString(font,
                font.plainSubstrByWidth(rights.get(scroll+i).getString(),panelWidth),x,52+i*16,GenesisEditorVisuals.text(),false);
        super.render(graphics,mouseX,mouseY,delta);
    }
}
