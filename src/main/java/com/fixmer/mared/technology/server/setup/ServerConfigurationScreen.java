package com.fixmer.mared.technology.server.setup;

import com.fixmer.genesis.technology.server.remote.ServerControl;
import com.fixmer.genesis.technology.server.workbench156.ServerFiles156;
import com.fixmer.mared.Mared;
import com.fixmer.mared.gui2.framework.components.editor.MaredMultiLineEditBox;
import com.fixmer.mared.gui2.framework.render.TextUtils;
import com.fixmer.mared.gui2.framework.screen.MaredScreen;
import com.fixmer.mared.technology.editor.GenesisEditorVisuals;
import com.google.gson.JsonParser;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.Callable;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/** The selected server owns the catalog and drafts. GUI state never retargets an in-flight write. */
public final class ServerConfigurationScreen extends MaredScreen {
    private static final ThreadPoolExecutor IO=new ThreadPoolExecutor(1,1,0,TimeUnit.SECONDS,
            new ArrayBlockingQueue<>(32),job -> {
                var thread=new Thread(job,"MaRed-server-config");
                thread.setDaemon(true);
                return thread;
            });

    private record Catalog(ServerFiles156 files,List<ServerFiles156.Entry> entries) {}
    private record Row(String label,Runnable open) {}
    private record SaveResult(ServerFiles156.Edit edit,boolean conflict) {}

    private final Screen previous;
    private final boolean settings;
    private final List<Button> rowButtons=new ArrayList<>();
    private Catalog catalog;
    private ServerFiles156.Edit edit;
    private List<ConfigValues156.Value> values=List.of();
    private ConfigValues156.Value field;
    private List<Row> shown=List.of();
    private EditBox filter,value;
    private MaredMultiLineEditBox editor;
    private Button save,lower,higher;
    private String scope="",query="";
    private Component notice=Component.empty();
    private int page,x,contentWidth,generation;
    private boolean loaded, closed, busy, saving, form;
    private boolean editorTouched;

    public ServerConfigurationScreen(Screen previous,boolean settings) {
        super(tr(settings?"settings":"configs"));
        this.previous=previous;
        this.settings=settings;
    }

    private static Component tr(String key,Object...args) {
        return Component.translatable("mared.server156."+key,args);
    }

    private Button button(Component label,int left,int y,int w,Runnable action) {
        var control=addRenderableWidget(button151(label,ignored -> action.run()).bounds(left,y,Math.max(1,w),20).build());
        if (font.width(label)>w-8) control.setTooltip(Tooltip.create(label));
        return control;
    }

    private void capture() {
        if (editor!=null && editorTouched && edit!=null) edit=edit.withText(editor.getValue());
    }

    @Override protected void init() {
        capture();
        editor=null;
        editorTouched=false;
        filter=value=null;
        save=lower=higher=null;
        rowButtons.clear();
        contentWidth=Math.max(1,Math.min(880,width-24));
        x=(width-contentWidth)/2;
        syncScope();
        if (scope.isBlank()) {
            button(tr("choose"),x,43,contentWidth,this::choose);
            return;
        }
        if (!loaded && !busy) load();
        if (edit==null) catalogControls();
        else documentControls();
        updateButtons();
    }

    private void syncScope() {
        String actual=ServerControl.scope(InPlaceServerService104.folder());
        if (actual.equals(scope)) return;
        retain();
        scope=actual;
        edit=null;
        editor=null;
        catalog=null;
        field=null;
        query="";
        page=0;
        generation++;
        loaded=busy=saving=false;
        notice=Component.empty();
    }

    private void load() {
        if (busy || scope.isBlank()) return;
        String selected=scope;
        loaded=true;
        work(() -> {
            var files=new ServerFiles156(Path.of(selected));
            return new Catalog(files,files.catalog(settings));
        },loadedCatalog -> {
            catalog=loadedCatalog;
            notice=Component.empty();
        });
    }

    private void choose() {
        if (busy) return;
        var game=minecraft.gameDirectory.toPath();
        Path start=scope.isBlank()?game:Path.of(scope);
        open151(new LocalPickerScreen68(parent151(this),true,start,path -> InPlaceServerService104.folder(path.toString())));
    }

    private void catalogControls() {
        int action=Math.min(105,contentWidth/3);
        filter=addRenderableWidget(new EditBox(font,x,42,Math.max(1,contentWidth-action-6),20,tr("filter")));
        filter.setMaxLength(200);
        filter.setHint(tr("filter"));
        filter.setValue(query);
        filter.setResponder(text -> {
            query=text;
            page=0;
            updateRows();
        });
        button(tr("refresh_config"),x+contentWidth-action,42,action,this::load).active=!busy;
        initRows(71);
    }

    private void documentControls() {
        int end=x+contentWidth;
        int cell=Math.max(24,Math.min(120,(contentWidth-12)/3));
        button(tr(field==null?"files":"form"),x,41,cell,this::back).active=!busy;
        save=button(tr(field==null?"save":"apply"),end-cell,41,cell,() -> { if (field==null) save(); else applyField(); });
        if (field!=null) {
            value=addRenderableWidget(new EditBox(font,x,87,contentWidth,20,Component.literal(field.key())));
            value.setMaxLength(16384);
            value.setValue(field.value());
            setInitialFocus(value);
            return;
        }
        if (edit.conflict()) {
            button(tr("use_disk"),end-2*cell-6,41,cell,this::reload).active=!busy;
        } else {
            button(tr(form?"raw":"form"),end-2*cell-6,41,cell,this::switchEditor).active=!busy;
        }
        if (form && !values.isEmpty()) {
            initRows(70);
        } else {
            editor=addRenderableWidget(new MaredMultiLineEditBox(x,70,contentWidth,Math.max(20,height-102),
                    GenesisEditorVisuals.accent(),() -> {editorTouched=true; updateButtons();}));
            editor.setValue(edit.text());
            editorTouched=false;
            editor.setEditable(!busy);
        }
    }

    private void initRows(int top) {
        int count=Math.min(28,Math.max(1,(height-top-51)/24));
        for (int i=0;i<count;i++) {
            final int slot=i;
            rowButtons.add(button(Component.empty(),x,top+i*24,contentWidth,() -> {
                int index=page*rowButtons.size()+slot;
                if (!busy && index<shown.size()) shown.get(index).open().run();
            }));
        }
        int y=height-47;
        lower=button(Component.literal("‹"),x,y,32,() -> turn(-1));
        higher=button(Component.literal("›"),x+contentWidth-32,y,32,() -> turn(1));
        updateRows();
    }

    private void updateRows() {
        if (rowButtons.isEmpty()) return;
        if (edit!=null) {
            shown=values.stream().map(item -> new Row(item.key()+" = "+item.value(),() -> openValue(item))).toList();
        } else {
            String needle=query.strip().toLowerCase(Locale.ROOT);
            var entries=catalog==null?List.<ServerFiles156.Entry>of():catalog.entries();
            shown=entries.stream().filter(item -> item.path().toLowerCase(Locale.ROOT).contains(needle))
                    .map(item -> new Row(item.path(),() -> open(item.path()))).toList();
        }
        int count=rowButtons.size();
        page=Math.clamp(page,0,Math.max(0,(shown.size()-1)/count));
        for (int i=0;i<count;i++) {
            var button=rowButtons.get(i);
            int index=page*count+i;
            button.visible=index<shown.size();
            button.active=button.visible && !busy;
            if (button.visible) {
                String label=shown.get(index).label();
                button.setMessage(Component.literal(TextUtils.ellipsize(font,label,contentWidth-12)));
                button.setTooltip(Tooltip.create(Component.literal(label)));
            }
        }
        lower.visible=higher.visible=shown.size()>count;
        lower.active=!busy && page>0;
        higher.active=!busy && (page+1)*count<shown.size();
    }

    private void turn(int shift) {
        page+=shift;
        updateRows();
    }

    private void open(String path) {
        var selected=catalog;
        work(() -> selected.files().open(path),opened -> {
            edit=opened;
            values=ConfigValues156.list(path,opened.text());
            form=!opened.conflict()&&!values.isEmpty()&&settings;
            page=0;
            notice=opened.conflict()?tr("config_conflict"):opened.dirty()?tr("config_draft"):Component.empty();
        });
    }

    private void switchEditor() {
        capture();
        if (editor!=null) {
            values=ConfigValues156.list(edit.disk().path(),edit.text());
            if (values.isEmpty()) {
                notice=tr("config_raw_only");
                return;
            }
        }
        form=!form;
        page=0;
        editor=null;
        rebuildWidgets();
    }

    private void openValue(ConfigValues156.Value next) {
        field=next;
        rebuildWidgets();
    }

    private void applyField() {
        if (value==null || busy) return;
        try {
            String updated=ConfigValues156.replace(edit.disk().path(),edit.text(),field.key(),value.getValue());
            edit=edit.withText(updated);
            values=ConfigValues156.list(edit.disk().path(),updated);
            field=null;
            notice=tr("config_dirty");
            rebuildWidgets();
        } catch (RuntimeException invalid) {
            notice=message(invalid);
        }
    }

    private void save() {
        if (edit==null || busy) return;
        capture();
        var original=edit;
        var files=catalog.files();
        if (!original.dirty() || original.conflict()) return;
        saving=true;
        work(() -> {
            if (original.disk().path().endsWith(".json")) {
                try { JsonParser.parseString(original.text()); }
                catch (RuntimeException invalid) {
                    files.keep(original);
                    throw new IOException("SERVER156_INVALID_JSON",invalid);
                }
            }
            try { return new SaveResult(files.saveEdit(original),false); }
            catch (IOException changed) {
                if (!"SERVER156_CHANGED_RELOAD".equals(changed.getMessage())) throw changed;
                return new SaveResult(files.open(original.disk().path()),true);
            }
        },saved -> {
            editor=null;
            edit=saved.edit();
            if (saved.conflict()) {
                form=false;
                notice=tr("config_conflict");
            } else notice=tr("saved156");
        });
    }

    private void reload() {
        var disk=edit.disk();
        var files=catalog.files();
        open151(new net.minecraft.client.gui.screens.ConfirmScreen(proceed -> {
            minecraft.setScreen(parent151(this));
            if (!proceed || edit==null || !disk.equals(edit.disk())
                    || !scope.equals(ServerControl.scope(InPlaceServerService104.folder()))) return;
            work(() -> {
                var current=files.read(disk.path());
                files.remember(current,current.text());
                return new ServerFiles156.Edit(current,current.hash(),current.text());
            },loadedFile -> {
                editor=null;
                edit=loadedFile;
                values=ConfigValues156.list(edit.disk().path(),edit.text());
                form=false;
                notice=tr("config_reloaded");
            });
        },tr("use_disk"),tr("config_reload_confirm")));
    }

    private void back() {
        if (busy) return;
        if (field!=null) {
            field=null;
        } else if (edit!=null) {
            retain();
            editor=null;
            edit=null;
            page=0;
            notice=Component.empty();
        }
        rebuildWidgets();
    }

    private void retain() {
        capture();
        if (edit==null || catalog==null || saving || !edit.dirty()) return;
        var files=catalog.files();
        var draft=edit;
        try {
            IO.execute(() -> {
                try { files.keep(draft); }
                catch (IOException error) { Mared.LOGGER.warn("Could not save the server configuration draft",error); }
            });
        } catch (RejectedExecutionException error) {
            Mared.LOGGER.warn("Server configuration draft queue is full",error);
        }
    }

    private <T> void work(Callable<T> task,Consumer<T> complete) {
        if (closed || busy) return;
        if (!scope.equals(ServerControl.scope(InPlaceServerService104.folder()))) {
            saving=false;
            rebuildWidgets();
            return;
        }
        busy=true;
        int stamp=++generation;
        if (editor!=null) editor.setEditable(false);
        updateButtons();
        try {
            IO.execute(() -> {
                try {
                    T result=task.call();
                    minecraft.execute(() -> finish(stamp,() -> complete.accept(result)));
                } catch (Exception problem) {
                    minecraft.execute(() -> finish(stamp,() -> notice=message(problem)));
                }
            });
        } catch (RejectedExecutionException busyQueue) {
            finish(stamp,() -> notice=tr("config_queue_busy"));
        }
    }

    private void finish(int stamp,Runnable completion) {
        if (closed || stamp!=generation) return;
        busy=saving=false;
        capture();
        completion.run();
        rebuildWidgets();
    }

    private static Component message(Exception error) {
        String code=error.getMessage();
        if (code==null || !code.matches("[A-Z][A-Z0-9_]{1,100}")) code="SERVER156_IO";
        return Component.translatableWithFallback("mared.server156.config."+code,code);
    }

    private void updateButtons() {
        if (save!=null) {
            boolean changed=edit!=null && (edit.dirty() || editorTouched);
            save.active=!busy && (field!=null || changed && edit!=null && !edit.conflict());
            save.setTooltip(Tooltip.create(tr("save_shortcut")));
        }
        updateRows();
    }

    @Override public void tick() {
        String actual=ServerControl.scope(InPlaceServerService104.folder());
        if (!actual.equals(scope)) rebuildWidgets();
    }

    @Override public boolean keyPressed(int key,int scan,int mods) {
        boolean control=(mods&15)==2;
        if (control && key==83 && edit!=null) {
            if (field!=null) applyField();
            if (field==null) save();
            return true;
        }
        if (control && key==70 && filter!=null) { setFocused(filter); filter.setFocused(true); return true; }
        if (key==294 && edit==null) { load(); return true; }
        if ((key==257||key==335) && value!=null && value.isFocused()) { applyField(); return true; }
        if (key==256) {
            if (edit!=null) { back(); return true; }
            if (embedded151()) return false;
        }
        return super.keyPressed(key,scan,mods);
    }

    @Override public boolean mouseScrolled(double mx,double my,double dx,double dy) {
        if (!rowButtons.isEmpty() && dy!=0) { turn(dy>0?-1:1);return true; }
        return super.mouseScrolled(mx,my,dx,dy);
    }

    public void dispose() {
        retain();
        closed=true;
        generation++;
    }

    @Override public void onClose() {
        dispose();
        open151(previous);
    }

    @Override public boolean isPauseScreen() { return false; }

    @Override public void render(GuiGraphics graphics,int mx,int my,float delta) {
        header151(graphics,title,x);
        if (!scope.isBlank()) {
            String active=edit==null?scope:edit.disk().path();
            graphics.drawString(font,TextUtils.ellipsize(font,active,contentWidth),x,31,GenesisEditorVisuals.dim(),false);
            if (field!=null) graphics.drawString(font,TextUtils.ellipsize(font,field.key(),contentWidth),
                    x,73,GenesisEditorVisuals.text(),false);
            Component status=busy?tr("working"):notice;
            if (edit==null && catalog!=null && shown.isEmpty() && status.getString().isBlank())
                status=tr(query.isBlank()?"empty":"no_results");
            graphics.drawString(font,TextUtils.ellipsize(font,status.getString(),contentWidth),x,height-19,
                    edit!=null && edit.conflict()?GenesisEditorVisuals.warn():GenesisEditorVisuals.dim(),false);
        }
        super.render(graphics,mx,my,delta);
    }
}
