package com.fixmer.mared.technology.server.setup;

import com.fixmer.genesis.technology.server.remote.ServerApp104;
import com.fixmer.genesis.technology.server.remote.ServerControl;
import com.fixmer.genesis.technology.server.remote.ServerNavigation116;
import com.fixmer.genesis.technology.server.remote.ServerNavigation116.LocalOwner;
import com.fixmer.genesis.technology.server.remote.ServerNavigation116.Publication;
import com.fixmer.mared.gui2.framework.render.TextUtils;
import com.fixmer.mared.gui2.framework.screen.MaredScreen;
import com.fixmer.mared.technology.editor.GenesisEditorVisuals;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.Objects;

/** Owner-local actions and connected-server actions are bound to their separate scopes. */
public final class ServerToolsScreen116 extends MaredScreen {
    private record Host(LocalOwner owner,Publication release,boolean reading,String problem) {}
    private final Screen previous;
    private final boolean remote;
    private final String folder;
    private final Path server,legacy;
    private final Object connection;
    private volatile Host host=new Host(null,null,false,"");
    private long next;
    private Button apply,release,https,history,rights,extra;
    private int left,span;

    public ServerToolsScreen116(Screen previous,boolean remote) {
        this(previous,remote,remote?"":InPlaceServerService104.folder());
    }

    public ServerToolsScreen116(Screen previous,boolean remote,String folder) {
        super(tr("title"));
        this.previous=previous;
        this.remote=remote;
        this.folder=remote?"":ServerControl.scope(folder);
        server=path(this.folder);
        legacy=remote||server!=null?null:path(SimpleServerService103.pref("root"));
        connection=Minecraft.getInstance().getConnection();
    }

    private static Path path(String value) {
        try { return value.isBlank()?null:Path.of(value).toAbsolutePath().normalize(); }
        catch (InvalidPathException invalid) { return null; }
    }

    private static Component tr(String key,Object...args) {
        return Component.translatable("mared.servertools."+key,args);
    }

    private Button button(String label,int x,int y,int w,Runnable run) {
        return addRenderableWidget(button151(tr(label),b -> run.run()).bounds(x,y,Math.max(1,w),20).build());
    }

    @Override protected void init() {
        span=Math.min(620,Math.max(1,width-24));
        left=(width-span)/2;
        int half=(span-5)/2,right=left+half+5,remain=span-half-5;
        apply=button("apply",left,85,half,this::application);
        release=button("publish",right,85,remain,this::publication);
        https=button("https",left,111,half,this::https);
        history=button("history",right,111,remain,this::history);
        rights=button("rights",left,137,half,this::rights);
        extra=button("renew",right,137,remain,this::renew);
        button("back",left,height-27,span,this::onClose);
        tick();
    }

    private boolean same() {
        return remote?connection!=null && minecraft.getConnection()==connection
                : server==null || folder.equals(ServerControl.scope(InPlaceServerService104.folder()));
    }

    private void inspect() {
        if (host.reading() || !same() || remote || server==null && legacy==null) return;
        next=System.nanoTime()+4_000_000_000L;
        var previous=host;
        host=new Host(previous.owner(),previous.release(),true,previous.problem());
        Thread.ofPlatform().daemon().name("genesis-server-tools").start(() -> {
            LocalOwner found=null;
            try {
                Path path=server==null?legacy:ServerApp104.root(server);
                if (!java.nio.file.Files.isRegularFile(path.resolve("owner75"))) {
                    host=new Host(null,null,false,"needs_start");
                    return;
                }
                found=ServerNavigation116.owner(path);
                ServerNavigation116.requirePublisherOwner(path);
                host=new Host(found,ServerNavigation116.activePublication(found).orElse(null),false,"");
            } catch (Exception unavailable) { host=new Host(null,null,false,"owner_unavailable"); }
        });
    }

    private LocalOwner selected() { return same()?host.owner():null; }

    private void application() {
        if (!same()) return;
        if (remote) {
            open151(new FolderUpdateScreen118(this,"",true));
        } else if (server!=null) {
            open151(new AutoDeploymentScreen156(this,null));
        } else if (legacy!=null) {
            open151(new DedicatedPanelScreen75(this,true));
        }
    }

    private void publication() {
        var owner=selected();
        if (owner!=null) open151(new PublicationScreen79(this,owner.root().toString(),host.release()==null));
    }

    private void https() {
        var owner=selected();
        if (owner!=null || same() && server!=null) try {
            String root=owner==null?ServerApp104.root(server).toString():owner.root().toString();
            open151(new HttpsScreen78(this,root));
        } catch (java.io.IOException unsafe) { host=new Host(null,null,false,"owner_unavailable"); }
    }

    private void history() {
        if (!same()) return;
        if (remote || server!=null) open151(new ServerHistoryScreen(this,server));
        else if (legacy!=null) open151(new DedicatedPanelScreen75(this,true));
    }

    private void rights() {
        if (!same()) return;
        open151(new ServerAccessScreen88(this,remote?"":Objects.toString(server==null?legacy:server,"")));
    }

    private void renew() {
        var owner=selected();
        if (owner!=null) open151(new RenewalScreen85(this,owner.root().toString()));
    }

    @Override public void tick() {
        if (rights==null) return;
        boolean valid=same();
        if (valid && remote) DedicatedPanelService75.poll(false,"");
        if (valid && !remote && System.nanoTime()-next>=0) inspect();
        var owner=selected();
        var view=remote?DedicatedPanelService75.remote():java.util.Map.<String,String>of();
        boolean connected=valid && remote && DedicatedPanelService75.hasRemote();
        apply.active=valid && (remote?connected && "true".equals(view.get("inplace104")):server!=null || owner!=null);
        release.visible=https.visible=extra.visible=!remote;
        release.active=extra.active=owner!=null && !DedicatedPanelService75.busy();
        https.active=valid && !remote && (server!=null || owner!=null);
        history.active=valid && (remote?connected:server!=null || owner!=null);
        rights.active=valid && (remote?connected:server!=null || legacy!=null);
    }

    @Override public void onClose() { open151(previous); }
    @Override public boolean isPauseScreen() { return false; }

    @Override public void render(GuiGraphics g,int mx,int my,float dt) {
        header151(g,title,left);
        String scope=remote?(minecraft.getCurrentServer()==null?"":minecraft.getCurrentServer().ip)
                :Objects.toString(server==null?legacy:server,"");
        Component target=scope.isBlank()?tr(remote?"connected":"choose"):Component.literal(scope);
        g.drawString(font,TextUtils.ellipsize(font,target.getString(),span),left,42,GenesisEditorVisuals.dim(),false);
        var current=host;
        Component detail;
        if (!same()) detail=tr("changed");
        else if (remote) detail=tr("connected_help");
        else if (current.release()!=null) detail=tr("active_release",current.release().label());
        else if (!current.problem().isEmpty()) detail=tr(current.problem());
        else detail=tr(current.reading()?"reading":"no_release");
        g.drawString(font,TextUtils.ellipsize(font,detail.getString(),span),left,61,GenesisEditorVisuals.text(),false);
        super.render(g,mx,my,dt);
    }
}
