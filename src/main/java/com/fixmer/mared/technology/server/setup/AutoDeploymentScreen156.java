package com.fixmer.mared.technology.server.setup;

import com.fixmer.genesis.technology.editor.EditorLayout.Rect;
import com.fixmer.genesis.technology.editor.WorkbenchLayout;
import com.fixmer.genesis.technology.scripts.BuildSnapshot84;
import com.fixmer.mared.MaredSettings;
import com.fixmer.mared.gui2.framework.render.TextUtils;
import com.fixmer.mared.gui2.framework.screen.MaredScreen;
import com.fixmer.mared.technology.editor.GenesisEditorVisuals;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import java.util.Set;

public final class AutoDeploymentScreen156 extends MaredScreen {
    private final boolean once;
    private final boolean applyWhenOpened;
    private final Screen previous;
    private final BuildSnapshot84.Snapshot snapshot;
    private final long openedAt = System.nanoTime();
    private Button primary, side, connection;
    private boolean started, hasServer;
    private int left, contentWidth, detailsScroll, detailsLimit, footer;
    private String sideValue;

    public AutoDeploymentScreen156(Screen previous, BuildSnapshot84.Snapshot snapshot) {
        this(previous, snapshot, snapshot == null && AutoDeploymentService156.selectedJob() && AutoDeploymentService156.once());
    }

    public AutoDeploymentScreen156(Screen previous, BuildSnapshot84.Snapshot snapshot, boolean once) {
        this(previous,snapshot,once,false);
    }

    public static AutoDeploymentScreen156 applying(Screen previous, BuildSnapshot84.Snapshot snapshot, boolean once) {
        return new AutoDeploymentScreen156(previous,snapshot,once,true);
    }

    private AutoDeploymentScreen156(Screen previous, BuildSnapshot84.Snapshot snapshot, boolean once, boolean apply) {
        super(tr(once ? "once.title" : "title"));
        this.previous = previous;
        this.snapshot = snapshot;
        this.once = once;
        this.applyWhenOpened = apply;
    }

    private static Component tr(String key, Object... args) {
        return Component.translatable("mared.apply156." + key, args);
    }

    @Override protected void init() {
        contentWidth = Math.min(575,Math.max(1,width-24));
        left = (width-contentWidth)/2;
        footer = height-30;
        hasServer = AutoDeploymentService156.available();
        sideValue = snapshot == null ? "" : AutoDeploymentService156.side(snapshot,once);
        if (snapshot != null) {
            side = addRenderableWidget(button151(tr("side."+sideValue),button->nextSide())
                    .bounds(left,34,contentWidth,20).build());
        }
        int backWidth = Math.min(105,contentWidth/3);
        addRenderableWidget(button151(tr("back"), button->onClose())
                .bounds(left,footer,backWidth,20).build());
        primary = addRenderableWidget(button151(tr("offer_short"),button->advance(),true)
                .bounds(left+backWidth+6,footer,Math.max(1,contentWidth-backWidth-6),20).build());
        connection = addRenderableWidget(button151(Component.translatable("mared.server156.connection_short"),
                button->minecraft.setScreen(new ServerConnectionScreen156(this)))
                .bounds(left,footer-24,contentWidth,18).build());
        if(snapshot!=null&&!started&&hasServer){
            started=true;
            if(applyWhenOpened)AutoDeploymentService156.apply(snapshot,once);
            else AutoDeploymentService156.prepare(snapshot,once);
        }
        tick();
    }

    private void nextSide() {
        String next = sideValue.equals("BOTH") ? "SERVER" : sideValue.equals("SERVER") && !once ? "CLIENT" : "BOTH";
        var prefs = DedicatedPanelService75.preferences();
        var sides = prefs.has("projectSides156") ? prefs.getAsJsonObject("projectSides156") : new com.google.gson.JsonObject();
        if(sides.size()>=128&&!sides.has(snapshot.projectId()))return;
        sides.addProperty(snapshot.projectId(),next);
        prefs.add("projectSides156",sides);
        DedicatedPanelService75.save(prefs);
        sideValue=next;
        side.setMessage(tr("side."+next));
        AutoDeploymentService156.prepare(snapshot,once);
    }

    private String phase() {
        return AutoDeploymentService156.matches(snapshot,once) ? AutoDeploymentService156.state() : "IDLE";
    }

    private boolean canOffer() {
        return AutoDeploymentService156.matches(snapshot,once) && AutoDeploymentService156.canLaunch();
    }

    private boolean canPrepare() {
        return snapshot!=null&&hasServer&&!AutoDeploymentService156.busy()&&!AutoDeploymentService156.activeJob()
                && (phase().equals("ERROR")||phase().equals("IDLE"));
    }

    private void advance() {
        if(!hasServer){
            minecraft.setScreen(new ServerWorkspaceScreen156(this));
        }else if(otherJob()){
            minecraft.setScreen(new AutoDeploymentScreen156(this,null));
        }else if(AutoDeploymentService156.canCancelWait()){
            AutoDeploymentService156.cancelWait();
        }else if(canOffer()){
            AutoDeploymentService156.launch(snapshot==null?AutoDeploymentService156.once():once);
        }else if(canPrepare()){
            if(applyWhenOpened)AutoDeploymentService156.apply(snapshot,once);
            else AutoDeploymentService156.prepare(snapshot,once);
        }
    }

    private boolean otherJob(){
        return AutoDeploymentService156.activeJob()&&!AutoDeploymentService156.matches(snapshot,once);
    }

    @Override public void tick() {
        hasServer=AutoDeploymentService156.available();
        if(hasServer)InPlaceServerService104.poll(InPlaceServerService104.folder());
        AutoDeploymentService156.refresh();
        String phase=phase();
        boolean offer=canOffer();
        boolean prepare=canPrepare();
        boolean cancelWait=AutoDeploymentService156.canCancelWait();
        Component caption=!hasServer?Component.translatable("mared.server156.choose")
                :otherJob()?tr("show_active")
                :cancelWait?tr("cancel_wait")
                :offer&&AutoDeploymentService156.retryCommit(AutoDeploymentService156.error())?tr("retry_commit")
                :offer?tr("offer_short")
                :applyWhenOpened?Component.translatable(once?"mared.scripts.apply_server_once171":"mared.scripts.apply_server156")
                :tr("prepare_short");
        if(!primary.getMessage().equals(caption))primary.setMessage(caption);
        primary.active=!hasServer||otherJob()||cancelWait||offer||prepare;
        primary.visible=primary.active;
        if(side!=null)side.active=hasServer&&!AutoDeploymentService156.busy()&&!AutoDeploymentService156.activeJob()
                &&Set.of("IDLE","READY","ERROR").contains(phase)&&!AutoDeploymentService156.retryCommit(AutoDeploymentService156.error());
        connection.visible=hasServer;
        connection.active=hasServer&&!AutoDeploymentService156.busy();
        if(minecraft.screen==this&&AutoDeploymentService156.matches(snapshot,once))
            AutoDeploymentService156.joinWhenWaiting(this);
    }

    @Override public void onClose(){minecraft.setScreen(previous);}
    @Override public boolean isPauseScreen(){return false;}

    @Override public boolean mouseScrolled(double x,double y,double dx,double dy) {
        if (detailsLimit==0 || y>=footer || x<left || x>=left+contentWidth)
            return super.mouseScrolled(x,y,dx,dy);
        detailsScroll=Math.clamp(detailsScroll-(int)(dy*18),0,detailsLimit);
        return true;
    }

    @Override public void render(GuiGraphics g,int mx,int my,float dt) {
        header151(g,title,left);
        int top=snapshot==null?38:62;
        int bottom=Math.max(top,footer-(connection.visible?30:7));
        var card=new Rect(left,top,contentWidth,bottom-top);
        GenesisEditorVisuals.face(g,card,GenesisEditorVisuals.panel(),false);
        if(card.height()>16&&card.width()>24)renderStatus(g,card);
        super.render(g,mx,my,dt);
    }

    private void renderStatus(GuiGraphics g,Rect card) {
        var inner=card.inset(10);
        String phase=phase();
        String error=phase.equals("IDLE")?"":AutoDeploymentService156.error();
        var heading=tr(phase.equals("READY")?"ready_short":"state."+phase).getString();
        g.drawString(font,TextUtils.ellipsize(font,heading,inner.width()),inner.x(),inner.y(),
                phase.equals("COMMITTED")?GenesisEditorVisuals.success():GenesisEditorVisuals.text(),false);
        int y=inner.y()+16;
        boolean inProgress=AutoDeploymentService156.matches(snapshot,once)
                && (AutoDeploymentService156.busy()||Set.of("COMMIT_QUEUED","HANDED_OFF").contains(phase));
        if(inProgress&&inner.bottom()-y>6){
            var track=new Rect(inner.x(),y,inner.width(),2);
            g.fill(track.x(),track.y(),track.right(),track.bottom(),GenesisEditorVisuals.edge());
            var segment=WorkbenchLayout.activity(track,(System.nanoTime()-openedAt)/1_000_000_000.0,
                    MaredSettings.isReducedMotion());
            g.fill(segment.x(),segment.y(),segment.right(),segment.bottom(),GenesisEditorVisuals.accent());
            y+=9;
        }
        if(y>=inner.bottom())return;
        String codeKey="mared.apply156.error."+error;
        String folder=InPlaceServerService104.folder();
        var text=new java.util.ArrayList<net.minecraft.util.FormattedCharSequence>();
        if(!error.isBlank())
            text.addAll(font.split(net.minecraft.client.resources.language.I18n.exists(codeKey)
                    ?Component.translatable(codeKey):Component.literal(error),inner.width()));
        else if(!folder.isBlank())text.addAll(font.split(Component.literal(folder),inner.width()));
        if(!phase.equals("IDLE")&&!AutoDeploymentService156.label().isBlank())
            text.addAll(font.split(Component.literal(AutoDeploymentService156.label()),inner.width()));
        int step=font.lineHeight+2;
        detailsLimit=Math.max(0,text.size()*step-(inner.bottom()-y));
        detailsScroll=Math.min(detailsScroll,detailsLimit);
        g.enableScissor(inner.x(),y,inner.right(),inner.bottom());
        try {
            int lineY=y-detailsScroll;
            for(var row:text){
                if(lineY+step>y&&lineY<inner.bottom())
                    g.drawString(font,row,inner.x(),lineY,error.isBlank()?GenesisEditorVisuals.dim():GenesisEditorVisuals.warn(),false);
                lineY+=step;
            }
        } finally {
            g.disableScissor();
        }
    }
}
