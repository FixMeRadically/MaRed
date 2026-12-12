package com.fixmer.mared.technology.workspace.live122;

import com.fixmer.mared.gui2.framework.screen.MaredScreen;
import com.fixmer.mared.technology.editor.GenesisEditorVisuals;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.Arrays;
import java.util.List;

import static com.fixmer.mared.technology.workspace.live122.WorkspaceScreen122.tr;

final class WorkspaceInbox131 extends MaredScreen {
    private final Screen previous;
    private List<String[]> rows = List.of();
    private int page, perPage, pages, x, contentWidth;

    WorkspaceInbox131(Screen previous) {
        super(tr("inbox131"));
        this.previous=previous;
    }

    private Button button(Component label,int left,int y,int width,Runnable action) {
        return addRenderableWidget(WorkspaceButton131.builder(label,b -> action.run()).bounds(left,y,width,20).build());
    }

    @Override protected void init() {
        rows=WorkspaceSocial131.inbox();
        contentWidth=Math.max(1,Math.min(672,width-24));
        x=(width-contentWidth)/2;
        int footer=Math.max(0,height-28);
        pages=1;
        if (width<154 || height<118) {
            button(tr("back"),x,footer,contentWidth,this::onClose);
            return;
        }
        perPage=Math.max(1,(height-77)/29);
        pages=Math.max(1,(rows.size()+perPage-1)/perPage);
        page=Math.clamp(page,0,pages-1);
        for (int slot=0;slot<perPage && page*perPage+slot<rows.size();slot++) {
            var item=rows.get(page*perPage+slot);
            var title=tr("notice."+item[2]).copy().append(" · "+item[5]+" · "+item[4]);
            button(title,x,38+slot*29,contentWidth,() -> WorkspaceSocial131.openOffer(item[0],this));
        }
        button(Component.literal("‹"),x,footer,37,() -> turn(-1)).active=page>0;
        button(tr("back"),x+43,footer,contentWidth-86,this::onClose);
        button(Component.literal("›"),x+contentWidth-37,footer,37,() -> turn(1)).active=page+1<pages;
    }

    private void turn(int shift) {
        int next=Math.clamp(page+shift,0,pages-1);
        if (next!=page) {
            page=next;
            rebuildWidgets();
        }
    }

    private static boolean sameRows(List<String[]> earlier,List<String[]> current) {
        if (earlier.size()!=current.size()) return false;
        for (int i=0;i<earlier.size();i++) if (!Arrays.equals(earlier.get(i),current.get(i))) return false;
        return true;
    }

    @Override public void tick() {
        var current=WorkspaceSocial131.inbox();
        if (current==rows) return;
        if (sameRows(rows,current)) rows=current;
        else rebuildWidgets();
    }

    @Override public boolean mouseScrolled(double mouseX,double mouseY,double dx,double dy) {
        if (pages<=1 || dy==0) return super.mouseScrolled(mouseX,mouseY,dx,dy);
        turn(dy>0 ? -1 : 1);
        return true;
    }

    @Override public void onClose() { minecraft.setScreen(previous); }
    @Override public boolean isPauseScreen() { return false; }

    @Override public void render(GuiGraphics g,int mx,int my,float dt) {
        header151(g,title,x);
        if (rows.isEmpty() && height>=118) {
            var status=WorkspaceSocial131.ready() ? tr("inbox_empty131") : WorkspaceScreen122.status("DISCONNECTED");
            g.drawString(font,font.plainSubstrByWidth(status.getString(),contentWidth),x,53,GenesisEditorVisuals.dim(),false);
        }
        super.render(g,mx,my,dt);
    }
}
