package com.fixmer.mared.technology.server.setup;

import com.fixmer.genesis.technology.server.firstlaunch.FirstLaunchFiles;
import com.fixmer.genesis.technology.server.remote.LegacyServerRecovery;
import com.fixmer.genesis.technology.server.remote.LegacyServerRecovery.Action;
import com.fixmer.genesis.technology.server.remote.LegacyServerRecovery.Catalog;
import com.fixmer.genesis.technology.server.remote.LegacyServerRecovery.Checkpoint;
import com.fixmer.genesis.technology.server.remote.LegacyServerRecovery.CopyState;
import com.fixmer.mared.gui2.framework.render.TextUtils;
import com.fixmer.mared.gui2.framework.screen.MaredScreen;
import com.fixmer.mared.technology.editor.GenesisEditorVisuals;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;

import static org.lwjgl.glfw.GLFW.GLFW_KEY_DOWN;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_ENTER;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_F5;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_KP_ENTER;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_UP;

/** Reviews a stopped session and lets the operator choose a separate, verified copy. */
public final class RecoveryScreen77 extends MaredScreen {
    private static final int LIST_TOP=86, ROW_HEIGHT=23;
    private final Screen previous;
    private final Consumer<String> chosen;
    private final boolean modern;
    private final RecoveryService77 service=new RecoveryService77();
    private final List<Button> rows=new ArrayList<>();
    private String sourceText;
    private Path source;
    private RecoveryService77.Snapshot observed;
    private EditBox input;
    private Button scan,browse,primary,back,reports;
    private int left,contentWidth,footer,selection,offset;
    private boolean initialScan;
    private Component status=Component.empty();
    private List<Component> notes=List.of();

    public RecoveryScreen77(Screen previous,String root,Consumer<String> chosen) {
        this(previous,root,chosen,false);
    }

    private RecoveryScreen77(Screen previous,String root,Consumer<String> chosen,boolean modern) {
        super(tr("title"));
        this.previous=previous;
        this.chosen=chosen;
        this.modern=modern;
        sourceText=root;
        source=path(root);
    }

    static RecoveryScreen77 fromServerMenu(Screen previous) {
        return new RecoveryScreen77(previous,SimpleServerService103.pref("root"),folder -> {
            InPlaceServerService104.folder(folder);
            InPlaceServerService104.poll(folder);
        },true);
    }

    private static Component tr(String key,Object...args) {
        return Component.translatable("mared.recovery77."+key,args);
    }

    private Button control(Component caption,int x,int y,int w,Runnable action,boolean main) {
        return addRenderableWidget(button151(caption,button -> action.run(),main).bounds(x,y,Math.max(1,w),20).build());
    }

    @Override protected void init() {
        rows.clear();
        contentWidth=Math.min(650,Math.max(1,width-24));
        left=(width-contentWidth)/2;
        footer=height-27;
        int scanWidth=Math.min(100,contentWidth/3);
        int fieldWidth=Math.max(1,contentWidth-scanWidth-34);
        input=addRenderableWidget(new EditBox(font,left,35,fieldWidth,20,tr("root")));
        input.setMaxLength(4096);
        input.setHint(tr("root"));
        input.setValue(sourceText);
        input.setResponder(this::sourceChanged);
        browse=control(Component.literal("…"),left+fieldWidth+4,35,24,this::chooseFolder,false);
        browse.setTooltip(Tooltip.create(tr("root")));
        scan=control(tr("scan"),left+contentWidth-scanWidth,35,scanWidth,this::scan,false);
        scan.setTooltip(Tooltip.create(tr("scan_shortcut")));
        int visible=Math.clamp((footer-LIST_TOP-45)/ROW_HEIGHT,1,8);
        for (int i=0;i<visible;i++) {
            int slot=i;
            rows.add(control(Component.empty(),left,LIST_TOP+i*ROW_HEIGHT,contentWidth,
                    () -> select(offset+slot),false));
        }
        int secondary=Math.min(110,contentWidth/4);
        back=control(tr("back"),left,footer,secondary,this::onClose,false);
        reports=control(tr("reports"),left+secondary+4,footer,secondary,this::openFolder,false);
        primary=control(tr("recover"),left+2*(secondary+4),footer,contentWidth-2*(secondary+4),this::advance,true);
        if (!initialScan) {
            initialScan=true;
            if (source!=null) scan();
        }
        updateControls();
    }

    private static Path path(String value) {
        if (value.isBlank()) return null;
        try {
            Path typed=Path.of(value.trim());
            return typed.isAbsolute()?typed.normalize():null;
        } catch (InvalidPathException invalid) { return null; }
    }

    private void sourceChanged(String value) {
        sourceText=value;
        Path actual=path(value);
        if (!Objects.equals(source,actual)) selection=offset=0;
        source=actual;
        updateControls();
    }

    private void chooseFolder() {
        open151(new LocalPickerScreen68(this,true,source==null?minecraft.gameDirectory.toPath():source,folder -> {
            sourceText=folder.toString();
            source=folder;
            scan();
        }));
    }

    private void scan() {
        if (source==null || service.snapshot().busy()) return;
        selection=offset=0;
        service.scan(source);
        updateControls();
    }

    private boolean current(RecoveryService77.Snapshot snapshot) {
        return source!=null && source.equals(snapshot.source());
    }

    private Catalog catalog(RecoveryService77.Snapshot snapshot) {
        return current(snapshot)?snapshot.catalog():null;
    }

    private static List<Checkpoint> checkpoints(Catalog catalog) {
        return catalog!=null && catalog.successor().state()==CopyState.NONE ? catalog.checkpoints() : List.of();
    }

    private List<Checkpoint> checkpoints() { return checkpoints(catalog(observed)); }

    private Checkpoint selected(List<Checkpoint> choices) {
        return selection>=choices.size()?null:choices.get(selection);
    }

    private void select(int index) {
        int count=checkpoints().size();
        if (count==0 || service.snapshot().busy()) return;
        selection=Math.clamp(index,0,count-1);
        if (selection<offset) offset=selection;
        if (selection>=offset+rows.size()) offset=selection-rows.size()+1;
        updateControls();
    }

    private void advance() {
        var snapshot=service.snapshot();
        if (!current(snapshot) || snapshot.busy()) return;
        if (modern && snapshot.phase()!=RecoveryService77.Phase.MIGRATED
                && snapshot.catalog()!=null && snapshot.catalog().action(null)==Action.OPEN) {
            var catalog=snapshot.catalog();
            confirm(tr("migrate"),tr("migrate_confirm"),() -> service.migrate(catalog));
            return;
        }
        if (snapshot.copy()!=null) {
            try { chosen.accept(snapshot.copy().folder().toString()); }
            catch (IllegalStateException busy) { status=message("DEDICATED77_PANEL_BUSY"); return; }
            if (minecraft.screen==this) open151(modern?new ServerWorkspaceScreen156(previous):previous);
            return;
        }
        var catalog=snapshot.catalog();
        if (catalog==null) return;
        Checkpoint row=selected(checkpoints(catalog));
        switch (catalog.action(row)) {
            case OPEN -> service.open(catalog);
            case FINISH -> confirm(tr("finish"),tr("finish_confirm"),() -> service.finish(catalog));
            case COPY -> { proposeCopy(catalog,row); return; }
            case NONE -> { }
        }
        updateControls();
    }

    private void proposeCopy(Catalog catalog,Checkpoint row) {
        try {
            Path target=LegacyServerRecovery.proposedCopy(catalog.source());
            boolean older=row.generation()!=catalog.latest();
            String question=older?"copy_older_to":row.kind()==LegacyServerRecovery.Kind.LEGACY76?"copy_legacy_to":"copy_to";
            confirm(tr("confirm_title"),tr(question,row.generation(),target),() -> service.copy(catalog,row,target,older));
        } catch (IOException unavailable) {
            status=message(unavailable.getMessage());
        }
    }

    private void confirm(Component title,Component message,Runnable action) {
        open151(new ConfirmScreen(yes -> {
            minecraft.setScreen(this);
            if (yes) action.run();
            updateControls();
        },title,message));
    }

    private Path reportFolder(RecoveryService77.Snapshot snapshot) {
        if (!current(snapshot) || snapshot.busy()) return null;
        if (snapshot.copy()!=null) return snapshot.copy().folder();
        if (snapshot.partial()!=null) return snapshot.partial();
        var catalog=snapshot.catalog();
        if (catalog==null) return null;
        var successor=catalog.successor();
        return switch (successor.state()) {
            case READY,PENDING -> successor.folder();
            default -> catalog.source();
        };
    }

    private void openFolder() {
        Path path=reportFolder(service.snapshot());
        if (path==null) return;
        try {
            Path folder=FirstLaunchFiles.safe(path);
            if (!Files.isDirectory(folder)) throw new IOException("DEDICATED77_REPORT_OPEN");
            Util.getPlatform().openFile(folder.toFile());
        } catch (IOException | RuntimeException unavailable) {
            status=message("DEDICATED77_REPORT_OPEN");
        }
    }

    private static Component message(String code) {
        return Component.translatableWithFallback("mared.recovery77.result."+code,code);
    }

    private void updateControls() {
        observed=service.snapshot();
        boolean busy=observed.busy();
        boolean present=current(observed);
        input.setEditable(!busy);
        browse.active=!busy;
        scan.active=!busy && source!=null;
        back.active=!busy || observed.phase()==RecoveryService77.Phase.SCANNING;
        reports.visible=reportFolder(observed)!=null;
        Catalog catalog=catalog(observed);
        List<Checkpoint> choices=checkpoints(catalog);
        offset=Math.clamp(offset,0,Math.max(0,choices.size()-rows.size()));
        for (int i=0;i<rows.size();i++) {
            Button button=rows.get(i);
            int row=offset+i;
            button.visible=row<choices.size();
            button.active=button.visible && !busy;
            if (!button.visible) continue;
            Checkpoint checkpoint=choices.get(row);
            Component caption=tr(row==selection?"row_selected":"row",checkpoint.generation(),
                    tr(checkpoint.eligible()?"row_ready":"row_unavailable"));
            button.setMessage(caption);
            button.setTooltip(Tooltip.create(reason(checkpoint)));
        }
        Checkpoint selected=selected(choices);
        Action action=catalog==null?Action.NONE:catalog.action(selected);
        boolean completed=present && observed.copy()!=null;
        primary.visible=catalog!=null || completed;
        primary.active=!busy && (completed || action!=Action.NONE);
        primary.setMessage(tr(observed.phase()==RecoveryService77.Phase.MIGRATED?"use_server":
                modern && action==Action.OPEN?"migrate":completed?"use_copy":switch(action) {
            case OPEN -> "verify_copy";
            case FINISH -> "finish";
            default -> "recover";
        }));
        buildNotes(present,catalog,selected);
    }

    private static Component reason(Checkpoint row) {
        return Component.translatableWithFallback("mared.recovery77.reason."+row.reason(),row.reason());
    }

    private void buildNotes(boolean present,Catalog catalog,Checkpoint row) {
        status=present ? switch (observed.phase()) {
            case FAILED -> message(observed.error());
            case IDLE -> tr("result.IDLE");
            default -> tr("state."+observed.phase().name());
        } : tr(sourceText.isBlank()?"result.IDLE":source==null?"source_invalid":"rescan");
        if (!present) { notes=List.of(); return; }
        if (observed.copy()!=null) { notes=List.of(Component.literal(observed.copy().folder().toString())); return; }
        if (observed.partial()!=null) { notes=List.of(tr("partial_folder",observed.partial())); return; }
        if (catalog==null) { notes=List.of(); return; }
        var successor=catalog.successor();
        if (successor.state()!=CopyState.NONE) {
            status=tr("successor."+successor.state().name());
            notes=successor.state()==CopyState.CHECK_REQUIRED
                    ?List.of(message(successor.code()),Component.literal(successor.folder().toString()))
                    :List.of(Component.literal(successor.folder().toString()));
            return;
        }
        if (row==null) { notes=List.of(); return; }
        var details=new ArrayList<Component>();
        details.add(tr("selected_checkpoint",row.generation()));
        details.add(reason(row));
        if (row.generation()!=catalog.latest()) details.add(tr("older"));
        if (row.savedAt()>0) details.add(tr("saved",Instant.ofEpochMilli(row.savedAt()).truncatedTo(ChronoUnit.SECONDS)));
        if (!row.release().equals("none")) details.add(tr("release",row.release()));
        notes=details;
    }

    @Override public void tick() {
        if (input!=null && observed!=service.snapshot()) updateControls();
    }

    @Override public boolean keyPressed(int key,int scan,int modifiers) {
        if (key==GLFW_KEY_F5 || input.isFocused() && (key==GLFW_KEY_ENTER || key==GLFW_KEY_KP_ENTER)) {
            scan();
            return true;
        }
        if (!input.isFocused() && !checkpoints().isEmpty() && (key==GLFW_KEY_UP || key==GLFW_KEY_DOWN)) {
            select(selection+(key==GLFW_KEY_UP?-1:1));
            return true;
        }
        return super.keyPressed(key,scan,modifiers);
    }

    @Override public boolean mouseScrolled(double x,double y,double horizontal,double vertical) {
        if (!service.snapshot().busy() && vertical!=0 && x>=left && x<left+contentWidth
                && y>=LIST_TOP && y<LIST_TOP+rows.size()*ROW_HEIGHT && checkpoints().size()>rows.size()) {
            offset+=vertical<0?1:-1;
            updateControls();
            return true;
        }
        return super.mouseScrolled(x,y,horizontal,vertical);
    }

    @Override public void onClose() {
        var state=service.snapshot();
        if (!state.busy() || state.phase()==RecoveryService77.Phase.SCANNING) open151(previous);
    }

    @Override public boolean isPauseScreen() { return false; }

    @Override public void render(GuiGraphics graphics,int mx,int my,float delta) {
        header151(graphics,title,left);
        graphics.drawString(font,TextUtils.ellipsize(font,status.getString(),contentWidth),left,62,
                observed.phase()==RecoveryService77.Phase.FAILED?GenesisEditorVisuals.warn():GenesisEditorVisuals.text(),false);
        int activeRows=Math.min(rows.size(),checkpoints().size());
        int y=LIST_TOP+activeRows*ROW_HEIGHT;
        for (Component note:notes) {
            for (var line:font.split(note,contentWidth)) {
                if (y+font.lineHeight>=footer-4) break;
                graphics.drawString(font,line,left,y,GenesisEditorVisuals.dim(),false);
                y+=font.lineHeight+2;
            }
        }
        super.render(graphics,mx,my,delta);
    }
}
