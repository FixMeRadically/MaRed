package com.fixmer.mared.technology.server.setup;

import com.fixmer.mared.gui2.framework.render.TextUtils;
import com.fixmer.mared.gui2.framework.screen.MaredScreen;
import com.fixmer.mared.technology.editor.GenesisEditorVisuals;
import com.google.gson.JsonElement;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

public final class PublicationScreen79 extends MaredScreen {
    private final Screen previous;
    private final String owner;
    private final PublicationService79 service=new PublicationService79();
    private final List<EditBox> inputs=new ArrayList<>();
    private final List<String> fields=new ArrayList<>();
    private enum Page { INPUT, ADDRESS, REVIEW }

    private Page page=Page.INPUT;
    private String client="",server="",label="",game,https;
    private long ttl=86400;
    private boolean first;
    private Button main,next;
    private int left,span,body,scroll,maxScroll;

    public PublicationScreen79(Screen previous,String owner) { this(previous,owner,false); }

    public PublicationScreen79(Screen previous,String owner,boolean first) {
        super(tr("title"));
        this.previous=previous;
        this.owner=owner;
        this.first=first;
        var preferences=ServerConnectionScreen156.forRoot(owner);
        game=preferences.has("publication79game")?preferences.get("publication79game").getAsString():"localhost:25565";
        https=preferences.has("publication79endpoint")?preferences.get("publication79endpoint").getAsString():"https://localhost:8443/";
        if (game.isBlank()) game="localhost:25565";
    }

    private static Component tr(String key,Object...args) { return Component.translatable("mared.publication79."+key,args); }

    private Button button(String key,int x,int y,int w,Runnable run,boolean primary) {
        return addRenderableWidget(button151(tr(key),b -> run.run(),primary).bounds(x,y,Math.max(1,w),20).build());
    }

    @Override protected void init() {
        inputs.clear();
        fields.clear();
        span=Math.min(620,Math.max(1,width-24));
        left=(width-span)/2;
        int half=(span-4)/2;
        next=null;
        int y=52;
        switch (page) {
            case INPUT -> {
                field("client",client,y,true,value -> client=value);
                field("server",server,y+24,true,value -> server=value);
                field("label",label,y+48,false,value -> label=value);
                button(first?"first83":"next83",left,y+72,half,() -> {
                    if (service.busy()) return;
                    first=!first;
                    rebuildWidgets();
                },false);
                button("ttl."+ttl,left+half+4,y+72,span-half-4,() -> {
                    if (service.busy()) return;
                    ttl=ttl==3600?86400:ttl==86400?604800:3600;
                    rebuildWidgets();
                },false);
                body=y+99;
            }
            case ADDRESS -> {
                field("game83",game,y,false,value -> game=value);
                field("endpoint83",https,y+24,false,value -> https=value);
                body=y+52;
            }
            case REVIEW -> {
                next=button("review_inputs",left,y,half,() -> show(Page.INPUT),false);
                button("https83",left+half+4,y,span-half-4,this::https,false);
                body=y+27;
            }
        }
        String action=page==Page.INPUT?"continue":page==Page.ADDRESS?"preview":"author";
        button(page==Page.ADDRESS?"review_inputs":"back",left,height-28,half,
                () -> { if (page==Page.ADDRESS) show(Page.INPUT); else onClose(); },false);
        main=button(action,left+half+4,height-28,span-half-4,this::advance,true);
        tick();
    }

    private void field(String name,String value,int y,boolean choose,java.util.function.Consumer<String> update) {
        int labelWidth=Math.min(103,span/3);
        int boxWidth=span-labelWidth-(choose?29:0);
        var box=addRenderableWidget(new EditBox(font,left+labelWidth,y,Math.max(1,boxWidth),20,tr(name)));
        box.setMaxLength(name.equals("label")?40:4096);
        box.setValue(value);
        box.setResponder(text -> update.accept(text.trim()));
        if (name.equals("label")) box.setHint(tr("automatic_label"));
        inputs.add(box);
        fields.add(name);
        if (choose) addRenderableWidget(button151(Component.literal("…"),b -> browse(box))
                .bounds(left+span-25,y,25,20).build());
    }

    private void browse(EditBox box) {
        if (service.busy()) return;
        Path start;
        try { start=box.getValue().isBlank()?minecraft.gameDirectory.toPath():Path.of(box.getValue()); }
        catch (RuntimeException invalid) { start=minecraft.gameDirectory.toPath(); }
        open151(new LocalPickerScreen68(this,true,start,folder -> box.setValue(folder.toString())));
    }

    private void show(Page next) {
        page=next;
        scroll=0;
        rebuildWidgets();
    }

    private boolean validSets() { return !owner.isBlank() && !client.isBlank() && !server.isBlank(); }

    private void advance() {
        if (!main.active || service.busy()) return;
        if (page==Page.INPUT && first) { show(Page.ADDRESS); return; }
        if (page!=Page.REVIEW) {
            if (label.isBlank()) label=PublicationService79.automaticLabel();
            service.run(false,owner,client,server,label,ttl,first,game,https);
            show(Page.REVIEW);
            return;
        }
        String authored=service.authored(owner);
        if (!authored.isBlank()) openAuthored(authored);
        else confirm(tr("author"),tr("confirm"),
                () -> service.run(true,owner,client,server,label,ttl,first,game,https));
    }

    private void openAuthored(String release) {
        if (first) {
            confirm(tr("activate83"),tr("activate_confirm83",release),() -> service.activate(owner,release));
            return;
        }
        Path root=Path.of(owner);
        if (root.endsWith(Path.of(".genesis","server104"))) {
            open151(new FolderUpdateScreen118(this,root.getParent().getParent().toString(),false,release));
        } else {
            confirm(tr("offer_release"),tr("offer_confirm",release),() -> service.offer(owner,release));
        }
    }
    private void confirm(Component title,Component message,Runnable action) {
        open151(new ConfirmScreen(yes -> {
            minecraft.setScreen(this);
            if (yes) action.run();
        },title,message));
    }

    private void https() {
        String path=service.authoredPath(owner);
        Path suggestion=null;
        if (!path.isBlank()) try { suggestion=Path.of(path).resolve("public"); }
        catch (RuntimeException invalid) { return; }
        open151(new HttpsScreen78(this,owner,suggestion));
    }

    @Override public void tick() {
        if (main==null) return;
        boolean busy=service.busy();
        for (var field:inputs) field.setEditable(!busy);
        if (next!=null) next.active=!busy;
        boolean authored=!service.authored(owner).isBlank();
        main.active=!busy && switch (page) {
            case INPUT -> validSets();
            case ADDRESS -> validSets() && !game.isBlank() && !https.isBlank();
            case REVIEW -> !DedicatedPanelService75.busy() && (authored
                    ||service.canAuthor(owner,client,server,label,ttl,first,game,https));
        };
        if (page==Page.REVIEW) {
            var caption=tr(authored?(first?"activate83":"offer_release"):"author");
            if (!main.getMessage().equals(caption)) main.setMessage(caption);
        }
    }

    private List<Component> review() {
        var rows=new ArrayList<Component>();
        if (page==Page.INPUT) { rows.add(tr("full_sets")); return rows; }
        if (page==Page.ADDRESS) { rows.add(tr("address_hint83")); return rows; }
        String result=service.result();
        if (Set.of("IDLE","WORKING","PREVIEW","AUTHORED").contains(result)) rows.add(tr("result."+result));
        else {
            rows.add(tr("review_error",result));
            String hint=switch (result) {
                case "PUBLICATION79_INPUT_CHANGED","PUBLICATION83_INPUT_CHANGED" -> "changed";
                case "PUBLICATION83_FIRST_IDENTITY_REQUIRED","PUBLICATION83_IDENTITY",
                     "PUBLICATION83_USE_NEXT_RELEASE","PUBLICATION83_LEGACY_IDENTITY" -> "first83";
                case "PUBLICATION79_BASELINE_REQUIRED" -> "baseline_required";
                case "PUBLICATION79_LABEL_EXISTS" -> "label";
                case "PUBLICATION79_JAR_SET","PUBLICATION79_MOD_DIRECTORY","PUBLICATION79_LIMIT",
                     "PUBLICATION79_BOOTSTRAP_DUPLICATE" -> "sets";
                case "PUBLICATION79_UPDATE_BUSY" -> "busy";
                case "PUBLICATION79_LIVE_SOURCE" -> "live";
                case "PUBLICATION79_IDENTITY","PUBLICATION79_BASELINE","PUBLICATION79_COUNTER_BINDING" -> "identity";
                case "PUBLICATION79_RECOVERED_ROOT","PUBLICATION79_INCOMPLETE_ROOT" -> "owner";
                case "PUBLICATION79_PREVIEW_REQUIRED" -> "preview";
                case "PUBLICATION79_TIMEOUT" -> "timeout";
                default -> "";
            };
            if (!hint.isEmpty()) rows.add(tr("error."+hint));
        }
        var data=service.data();
        if (data.has("authored")) {
            rows.add(tr("created",data.get("authored").getAsString()));
            rows.add(tr(first?"published_hint83":"authored_next"));
            if (!DedicatedPanelService75.hostResult().equals("IDLE"))
                rows.add(tr("queue83",Component.translatableWithFallback(
                        "mared.dedicated75.result."+DedicatedPanelService75.hostResult(),DedicatedPanelService75.hostResult())));
            return rows;
        }
        for (String key:List.of("game","endpoint","parent","sequence"))
            if (data.has(key)) rows.add(tr(key,data.get(key).getAsString()));
        for (String side:List.of("client","server")) if (data.has(side+"Count")) {
            rows.add(tr("set."+side,data.get(side+"Count").getAsString(),data.get(side+"Bytes").getAsString()));
            for (JsonElement entry:data.getAsJsonArray(side))
                rows.add(Component.literal(entry.getAsJsonObject().get("path").getAsString()));
            if (data.get(side+"Count").getAsInt()>20) rows.add(tr("more"));
        }
        return rows;
    }

    @Override public void onClose() { if (!service.busy()) open151(previous); }
    @Override public boolean isPauseScreen() { return false; }

    @Override public boolean mouseScrolled(double x,double y,double dx,double dy) {
        if (y<body || y>=height-34) return super.mouseScrolled(x,y,dx,dy);
        scroll=Math.clamp(scroll+(int)(-dy*23),0,maxScroll);
        return true;
    }

    @Override public void render(GuiGraphics g,int mx,int my,float dt) {
        header151(g,title,left);
        g.drawString(font,TextUtils.ellipsize(font,owner,span),left,32,GenesisEditorVisuals.dim(),false);
        for (int i=0;i<fields.size();i++) g.drawString(font,
                TextUtils.ellipsize(font,tr(fields.get(i)).getString(),Math.min(103,span/3)-3),left,58+i*24,
                GenesisEditorVisuals.text(),false);
        var lines=new ArrayList<net.minecraft.util.FormattedCharSequence>();
        for (var row:review()) lines.addAll(font.split(row,span));
        int bottom=height-34,step=font.lineHeight+4;
        maxScroll=Math.max(0,lines.size()*step-Math.max(0,bottom-body));
        scroll=Math.min(scroll,maxScroll);
        if (bottom>body) {
            g.enableScissor(left,body,left+span,bottom);
            int y=body-scroll;
            for (var row:lines) {
                if (y+step>=body && y<bottom) g.drawString(font,row,left,y,GenesisEditorVisuals.text(),false);
                y+=step;
            }
            g.disableScissor();
        }
        super.render(g,mx,my,dt);
    }
}
