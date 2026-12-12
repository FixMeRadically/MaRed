package com.fixmer.mared.technology.server.setup;

import com.fixmer.genesis.technology.server.remote.ServerHttps;
import com.fixmer.mared.gui2.framework.render.TextUtils;
import com.fixmer.mared.gui2.framework.screen.MaredScreen;
import com.fixmer.mared.technology.editor.GenesisEditorVisuals;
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

public final class HttpsScreen78 extends MaredScreen {
    private final Screen previous;
    private final Path owner;
    private final Path suggestedPublic;
    private final HttpsService78 service;
    private final List<EditBox> fields=new ArrayList<>();
    private final List<Button> pickers=new ArrayList<>();
    private HttpsService78.Input draft=HttpsService78.Input.blank();
    private Button settings,primary,secondary,disable;
    private int left,span,body,scroll,maxScroll;
    private long due;
    private boolean editing,changed,hydrated;
    private static final List<String> LABELS=List.of("public","cert","key","bind");

    public HttpsScreen78(Screen previous,String root) {
        this(previous,root,null);
    }

    HttpsScreen78(Screen previous,String root,Path suggestion) {
        super(tr("title"));
        this.previous=previous;
        owner=path(root);
        suggestedPublic=suggestion;
        if (suggestion!=null) {
            var configured=ServerConnectionScreen156.forRoot(root);
            draft=new HttpsService78.Input(suggestion.toString(),field(configured,"auto156cert",""),
                    field(configured,"auto156key",""),field(configured,"auto156bind","127.0.0.1"));
        }
        service=new HttpsService78(owner);
    }

    private static String field(com.google.gson.JsonObject fields,String key,String fallback) {
        return fields.has(key) && !fields.get(key).getAsString().isBlank()?fields.get(key).getAsString():fallback;
    }

    private static Path path(String root) {
        try { return root.isBlank()?null:Path.of(root).toAbsolutePath().normalize(); }
        catch (RuntimeException invalid) { return null; }
    }

    private static Component tr(String key,Object...args) {
        return Component.translatable("mared.https78."+key,args);
    }

    private Button button(String label,int x,int y,int width,Runnable run,boolean main) {
        return addRenderableWidget(button151(tr(label),b -> run.run(),main)
                .bounds(x,y,Math.max(1,width),20).build());
    }

    @Override protected void init() {
        fields.clear();
        pickers.clear();
        disable=null;
        span=Math.min(560,Math.max(1,width-24));
        left=(width-span)/2;
        int y=44;
        settings=button(editing?"show_status":"show_settings",left,y,span,() -> {
            capture();
            editing=!editing;
            scroll=0;
            rebuildWidgets();
        },false);
        y+=28;
        if (editing) {
            String[] values={draft.publicFolder(),draft.cert(),draft.key(),draft.bind()};
            for (int i=0;i<LABELS.size();i++) {
                int pick=i;
                int labelWidth=Math.min(98,span/3);
                int fieldWidth=span-labelWidth-(i==3?0:29);
                var input=addRenderableWidget(new EditBox(font,left+labelWidth,y,Math.max(1,fieldWidth),19,tr(LABELS.get(i))));
                input.setMaxLength(4096);
                input.setValue(values[i]);
                input.setResponder(value -> { changed=true; capture(); });
                fields.add(input);
                if (i<3) pickers.add(addRenderableWidget(button151(Component.literal("…"),b -> browse(pick))
                        .bounds(left+span-25,y,25,19).build()));
                y+=23;
            }
        }
        int half=(span-4)/2;
        primary=button(editing?"save":"probe",left,y,half,() -> {
            if (editing) confirm("save_confirm",HttpsService78.Action.SAVE);
            else issue(HttpsService78.Action.PROBE);
        },true);
        secondary=button(editing?"check":"refresh",left+half+4,y,span-half-4,
                () -> issue(editing?HttpsService78.Action.CHECK:HttpsService78.Action.STATUS),false);
        body=y+27;
        if (!editing) disable=button("disable",left,height-27,half,
                () -> confirm("disable_confirm",HttpsService78.Action.DISABLE),false);
        button("back",editing?left:left+half+4,height-27,editing?span:span-half-4,this::onClose,false);
        tick();
    }

    private void capture() {
        if (fields.size()!=LABELS.size()) return;
        draft=new HttpsService78.Input(fields.get(0).getValue().trim(),fields.get(1).getValue().trim(),
                fields.get(2).getValue().trim(),fields.get(3).getValue().trim());
    }

    private void browse(int index) {
        boolean directory=index==0;
        Path initial=path(fields.get(index).getValue());
        open151(new LocalPickerScreen68(this,directory,initial==null?minecraft.gameDirectory.toPath():initial,
                selected -> fields.get(index).setValue(selected.toString()),!directory));
    }

    private void issue(HttpsService78.Action action) {
        capture();
        due=System.nanoTime()+4_000_000_000L;
        service.run(action,draft);
    }

    private void confirm(String label,HttpsService78.Action action) {
        capture();
        open151(new ConfirmScreen(yes -> {
            minecraft.setScreen(this);
            if (yes) issue(action);
        },tr("title"),tr(label)));
    }

    @Override public void tick() {
        if (settings==null) return;
        var state=service.snapshot();
        var configuration=state.view()==null?null:state.view().settings();
        if (!hydrated && !changed && configuration!=null) {
            hydrated=true;
            draft=input(configuration,suggestedPublic);
            if (editing) { rebuildWidgets(); return; }
        }
        if (owner!=null && !state.busy() && (!editing || state.view()==null) && System.nanoTime()-due>=0)
            issue(HttpsService78.Action.STATUS);
        settings.active=owner!=null;
        boolean available=owner!=null && !state.busy();
        primary.active=available && (editing?draft.ready():configuration!=null && configuration.enabled());
        secondary.active=available && (!editing || draft.ready());
        for (var input:fields) input.setEditable(available);
        for (var picker:pickers) picker.active=available;
        if (disable!=null) disable.active=available && configuration!=null && configuration.enabled();
    }

    private static HttpsService78.Input input(ServerHttps.Settings configuration,Path suggestion) {
        return new HttpsService78.Input(suggestion==null?configuration.publicFolder().toString():suggestion.toString(),configuration.certificate().toString(),
                configuration.key().toString(),configuration.bind());
    }

    private void addStatus(List<Component> text,HttpsService78.State state) {
        if (owner==null) { text.add(tr("owner_missing")); return; }
        String result=state.result();
        if (!result.equals("IDLE")) text.add(tr(Set.of("WORKING","CHECKED","SAVED","PROBE_OK").contains(result)
                ?"result."+result:"result.ERROR"));
        if (result.matches("[A-Z0-9_]+") && !Set.of("IDLE","WORKING","CHECKED","SAVED","PROBE_OK").contains(result))
            text.add(error(result));
        if (state.view()==null) return;
        var view=state.view();
        text.add(tr("state."+view.state()));
        if (!view.code().isBlank()) text.add(error(view.code()));
        var configuration=view.settings();
        if (configuration==null) return;
        text.add(tr("endpoint_value",configuration.endpoint()));
        text.add(tr("expires_value",configuration.expires()));
        if (service.verified(configuration)) text.add(tr("clientTrust.VERIFIED_THIS_CLIENT"));
    }

    private static Component error(String code) {
        String topic=switch (code) {
            case "HTTPS78_HOSTNAME" -> "hostname";
            case "HTTPS78_CERTIFICATE_DATE" -> "date";
            case "HTTPS78_KEY_PAIR" -> "key";
            case "HTTPS78_OFFLINE_LOOPBACK" -> "offline";
            case "HTTPS78_LISTEN_FAILED" -> "listen";
            case "HTTPS78_TLS_TRUST" -> "trust";
            case "HTTPS78_UPDATE_BUSY" -> "busy";
            case "HTTPS78_CERTIFICATE_CHANGED","HTTPS78_CONFIG_CHANGED" -> "changed";
            case "HTTPS78_OFFER_TIME" -> "offer_time";
            case "HTTPS78_PUBLIC_REJECTED" -> "public";
            case "HTTPS78_TIMEOUT" -> "timeout";
            case "HTTPS78_NOT_CONFIGURED" -> "not_configured";
            case "HTTPS78_VERSION_OR_GAME" -> "version";
            case "HTTPS78_PRIVATE_KEY_LOCATION" -> "private_location";
            case "HTTPS78_CERTIFICATE_FILES" -> "files";
            case "HTTPS78_NEW_OWNER_REQUIRED" -> "owner";
            case "HTTPS78_ENDPOINT_IDENTITY","HTTPS78_WRONG_RELEASE" -> "identity";
            default -> "";
        };
        return topic.isEmpty()?tr("detail_code",code)
                :Component.translatableWithFallback("mared.https78.error."+topic,code);
    }

    @Override public boolean mouseScrolled(double x,double y,double dx,double dy) {
        if (y<body || y>=height-34) return super.mouseScrolled(x,y,dx,dy);
        scroll=Math.clamp(scroll+(int)(-dy*24),0,maxScroll);
        return true;
    }

    @Override public boolean isPauseScreen() { return false; }
    @Override public void onClose() { open151(previous); }

    @Override public void render(GuiGraphics g,int mx,int my,float dt) {
        header151(g,title,left);
        if (owner!=null) g.drawString(font,TextUtils.ellipsize(font,owner.toString(),span),left,29,GenesisEditorVisuals.dim(),false);
        for (int i=0;i<fields.size();i++)
            g.drawString(font,TextUtils.ellipsize(font,tr(LABELS.get(i)).getString(),span/3-3),
                    left,77+i*23,GenesisEditorVisuals.text(),false);
        var status=new ArrayList<Component>();
        addStatus(status,service.snapshot());
        var rows=new ArrayList<net.minecraft.util.FormattedCharSequence>();
        for (var component:status) rows.addAll(font.split(component,span));
        int bottom=height-34,step=font.lineHeight+4;
        maxScroll=Math.max(0,rows.size()*step-Math.max(0,bottom-body));
        scroll=Math.min(scroll,maxScroll);
        if (bottom>body) {
            g.enableScissor(left,body,left+span,bottom);
            int y=body-scroll;
            for (var row:rows) {
                if (y+step>=body && y<bottom) g.drawString(font,row,left,y,GenesisEditorVisuals.text(),false);
                y+=step;
            }
            g.disableScissor();
        }
        super.render(g,mx,my,dt);
    }
}
