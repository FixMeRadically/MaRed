package com.fixmer.mared.technology.workspace.live122;

import com.fixmer.mared.gui2.framework.screen.MaredScreen;
import com.fixmer.mared.technology.editor.GenesisEditorVisuals;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;

import static com.fixmer.mared.technology.workspace.live122.WorkspaceScreen122.tr;

/** Shown while checking an invitation whose delivery receipt was interrupted. */
final class WorkspaceJoinScreen131 extends MaredScreen {
    private final Screen previous;
    private String status="WAITING";

    WorkspaceJoinScreen131(Screen previous) {
        super(tr("sync_project131"));
        this.previous=previous;
    }

    void fail(String result) { status=result; }

    @Override protected void init() {
        addRenderableWidget(WorkspaceButton131.builder(tr("back"),button -> onClose())
                .bounds(12,Math.max(0,height-28),Math.max(1,width-24),20).build());
    }

    @Override public void onClose() { minecraft.setScreen(previous); }
    @Override public boolean isPauseScreen() { return false; }

    @Override public void render(GuiGraphics g,int mx,int my,float delta) {
        header151(g,title,12);
        g.drawCenteredString(font,font.plainSubstrByWidth(WorkspaceScreen122.status(status).getString(),
                Math.max(1,width-24)),width/2,height/2,GenesisEditorVisuals.dim());
        super.render(g,mx,my,delta);
    }
}
