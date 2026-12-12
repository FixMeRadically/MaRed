package com.fixmer.mared.technology.workspace.live122;

import com.fixmer.genesis.technology.workspace.live122.WorkspaceProject126;
import com.fixmer.mared.gui2.framework.screen.MaredScreen;
import com.fixmer.mared.technology.editor.GenesisEditorVisuals;
import com.fixmer.mared.technology.server.setup.LocalPickerScreen68;
import com.fixmer.mared.technology.workspace.WorkspacePickerScreen112;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.network.chat.Component;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

import static com.fixmer.mared.technology.workspace.WorkspacePickerScreen112.Item;

/** Context-sensitive project search and staged source import. */
public final class WorkspaceTools126 extends MaredScreen {
    private record Import(WorkspaceProject126.Scan scan,String packed,String revision) {}

    private final WorkspaceScreen122 previous;
    private Map<String,String> context;
    private EditBox query,mod;
    private Button find,confirm,inspect;
    private String text="", modId="examplemod";
    private Component notice=Component.empty();
    private Import staged;
    private boolean reading,matchCase;
    private int generation,x,contentWidth;

    public WorkspaceTools126(WorkspaceScreen122 previous,Map<String,String> context) {
        super(tr("title"));
        this.previous=previous;
        this.context=Map.copyOf(context);
    }

    static Component tr(String key,Object...args) { return Component.translatable("mared.workspace126."+key,args); }

    private Button button(Component label,int x,int y,int width,Runnable action) {
        return addRenderableWidget(WorkspaceButton131.builder(label,b -> action.run())
                .bounds(x,y,Math.max(1,width),20).build());
    }

    private boolean ready() { return !reading && previous.available(); }

    private boolean canCreate() {
        return Set.of("OWNER","MAINTAINER","DEVELOPER").contains(context.getOrDefault("role",""));
    }

    @Override protected void init() {
        if (query!=null) text=query.getValue();
        if (mod!=null) modId=mod.getValue();
        query=mod=null;
        find=confirm=inspect=null;
        previous.attachClient();
        contentWidth=Math.max(1,Math.min(704,width-24));
        x=(width-contentWidth)/2;
        int half=(contentWidth-6)/2;
        int footer=Math.max(0,height-28);
        button(tr("back"),x,footer,half,this::onClose);
        button(WorkspaceScreen122.tr("refresh"),x+half+6,footer,contentWidth-half-6,
                () -> send("VIEW",Map.of(),answer -> notice=tr("refreshed")));
        if (width<165 || height<126) return;

        int actionWidth=Math.min(110,contentWidth/3);
        query=addRenderableWidget(new EditBox(font,x,37,contentWidth-actionWidth-6,20,tr("query")));
        query.setMaxLength(120);
        query.setValue(text);
        query.setHint(tr("query"));
        find=button(tr("search"),x+contentWidth-actionWidth,37,actionWidth,this::search);
        button(tr(matchCase ? "case_on" : "case_off"),x,62,half,() -> {
            matchCase=!matchCase;
            rebuildWidgets();
        });
        setInitialFocus(query);
        if (height<155 || !canCreate()) return;
        button(tr("choose"),x+half+6,62,contentWidth-half-6,() -> {
            if (ready()) minecraft.setScreen(new LocalPickerScreen68(this,true,minecraft.gameDirectory.toPath(),this::scan));
        });
        confirm=button(tr("import"),x+half+6,87,contentWidth-half-6,this::importFiles);
        inspect=button(tr("inspect"),x,87,half,this::inspectFiles);
        if (height>=181 && !"COMMANDS".equals(context.get("mode133"))
                && "mods".equals(context.getOrDefault("direction147","mods"))) {
            mod=addRenderableWidget(new EditBox(font,x,112,half,20,tr("mod_id")));
            mod.setMaxLength(48);
            mod.setValue(modId);
            mod.setHint(tr("mod_id"));
            button(tr("template"),x+half+6,112,contentWidth-half-6,this::template);
        }
        updateButtons();
    }

    private void updateButtons() {
        if (find!=null) find.active=ready() && !query.getValue().isBlank();
        if (inspect!=null) inspect.active=staged!=null && !reading;
        if (confirm!=null) confirm.active=staged!=null && ready() && canCreate();
    }

    private void send(String operation,Map<String,String> fields,Consumer<Map<String,String>> done) {
        if (!ready()) return;
        previous.send(operation,fields,answer -> {
            String result=answer.getOrDefault("result","INVALID");
            if (!"OK".equals(result)) notice=WorkspaceScreen122.status(result);
            else if (minecraft.screen==this) {
                if (answer.containsKey("role")) context=answer;
                done.accept(answer);
            }
            updateButtons();
        });
    }

    private void scan(Path folder) {
        if (!ready() || !canCreate()) return;
        reading=true;
        staged=null;
        notice=tr("scanning");
        int attempt=++generation;
        String revision=context.get("revision");
        WorkspaceSourceLink.onDisk(() -> {
            var scan=WorkspaceProject126.scan(folder);
            return new Import(scan,WorkspaceProject126.pack(scan.files()),revision);
        }).whenComplete((result,failure) -> minecraft.execute(() -> {
            if (attempt!=generation) return;
            reading=false;
            staged=result;
            if (failure!=null) {
                WorkspaceDiagnostics133.report(failure instanceof Exception error ? error : new Exception(failure));
                notice=WorkspaceScreen122.status("SOURCE_ERROR");
            } else {
                notice=tr("preview",result.scan().files().size(),result.scan().skipped().size());
            }
            updateButtons();
        }));
    }

    private void inspectFiles() {
        var review=staged;
        if (review==null) return;
        var items=new ArrayList<Item>();
        review.scan().files().entrySet().stream().sorted(Map.Entry.comparingByKey()).forEach(file ->
                items.add(new Item(file.getKey(),() -> minecraft.setScreen(new WorkspaceDiffScreen126(this,
                        Map.of("path",file.getKey(),"beforeText","","afterText",file.getValue(),
                                "text126","true","revision",review.revision()))))));
        if (!review.scan().skipped().isEmpty()) items.add(new Item(tr("skipped").getString(),() ->
                choose(tr("skipped"),review.scan().skipped().stream().map(path -> new Item(path,() -> {})).toList())));
        choose(tr("inspect"),items);
    }

    private void importFiles() {
        var review=staged;
        if (review==null || !ready() || !canCreate()) return;
        confirm(tr("import"),tr("import_confirm",review.scan().files().size()),() ->
                send("IMPORT_TEXT126",Map.of("data",review.packed(),"rev",review.revision()),this::imported));
    }

    private void template() {
        if (mod==null || !ready() || !canCreate()) return;
        String name=mod.getValue().trim(), revision=context.get("revision");
        confirm(tr("template"),tr("template_confirm",name),() ->
                send("TEMPLATE126",Map.of("id",name,"rev",revision),this::imported));
    }

    private void imported(Map<String,String> reply) {
        staged=null;
        notice=tr("imported",reply.get("imported"));
    }

    private void confirm(Component title,Component message,Runnable accepted) {
        minecraft.setScreen(new ConfirmScreen(yes -> {
            minecraft.setScreen(this);
            if (yes && canCreate() && previous.readyForStructuralEdit()) accepted.run();
        },title,message));
    }

    private void search() {
        if (query==null || query.getValue().isBlank()) return;
        send("SEARCH126",Map.of("query",query.getValue(),"matchCase",Boolean.toString(matchCase)),answer -> {
            var items=answer.getOrDefault("hits","").lines().map(row -> row.split("\\|",3))
                    .filter(row -> row.length==3).map(row -> new Item(row[0]+":"+row[1]+" · "+row[2],
                            () -> previous.openAt126(row[0],Integer.parseInt(row[1])))).toList();
            choose(tr(Boolean.parseBoolean(answer.get("searchMore")) ? "results_more" : "results",items.size()),items);
        });
    }

    private void choose(Component title,List<Item> items) {
        minecraft.setScreen(new WorkspacePickerScreen112(this,title,items,previous::tickClient));
    }

    @Override public void tick() {
        previous.tickClient();
        if (!previous.panelAllowed131("CODE")) onClose();
        else updateButtons();
    }

    @Override public void onClose() {
        generation++;
        reading=false;
        minecraft.setScreen(previous);
    }

    @Override public boolean isPauseScreen() { return false; }

    @Override public void render(GuiGraphics graphics,int mx,int my,float delta) {
        header151(graphics,title,x);
        if (query!=null) graphics.drawString(font,font.plainSubstrByWidth(notice.getString(),contentWidth),
                x,height-43,GenesisEditorVisuals.dim(),false);
        super.render(graphics,mx,my,delta);
    }
}
