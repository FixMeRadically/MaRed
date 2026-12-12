package com.fixmer.mared.technology.workspace.live122;

import com.fixmer.mared.gui2.framework.screen.MaredScreen;
import com.fixmer.mared.technology.editor.GenesisEditorVisuals;
import com.fixmer.mared.technology.workspace.WorkspacePickerScreen112;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.network.chat.Component;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static com.fixmer.mared.technology.workspace.live122.WorkspaceScreen122.tr;

final class WorkspaceHistory131 extends MaredScreen {
    private static final String LATEST = Long.toString(Long.MAX_VALUE);
    private static final List<String> ACTIONS = List.of("","EDIT","CREATE_TEXT","DELETE","RENAME",
            "RESTORE","IMPORT_TEXT126","MODEL147","COMPACT");
    private record Entry(String revision, String author, String action, String path) {}
    private record Restore(String path, String from, String base) {}

    private final WorkspaceScreen122 previous;
    private final WorkspaceDiffPanel131 diff = new WorkspaceDiffPanel131();
    private final ArrayDeque<String> cursors = new ArrayDeque<>();
    private final Map<String,String> names = new HashMap<>();
    private List<Entry> rows = List.of();
    private Entry selected;
    private Restore restore;
    private Button restoreButton;
    private EditBox filter;
    private String query="",author="",action="",before=LATEST,next="0",notice="";
    private int generation,page,rowCount,x,panelWidth,listWidth,diffX,diffY,diffWidth,diffHeight;
    private boolean needLoad=true,loading;

    WorkspaceHistory131(WorkspaceScreen122 previous,Map<String,String> context) {
        super(tr("section_history"));
        this.previous=previous;
        names(context);
    }

    private Button button(Component label,int x,int y,int width,Runnable action) {
        return addRenderableWidget(WorkspaceButton131.builder(label,b -> action.run())
                .bounds(x,y,Math.max(1,width),20).build());
    }

    @Override protected void init() {
        previous.attachClient();
        if (filter!=null) query=filter.getValue();
        filter=null;
        rowCount=0;
        x=12;
        panelWidth=Math.max(1,width-24);
        if (width<170 || height<195) {
            button(tr("back"),x,Math.max(0,height-27),panelWidth,this::onClose);
            return;
        }
        int searchWidth=Math.min(110,panelWidth/3);
        filter=addRenderableWidget(new EditBox(font,x,37,panelWidth-searchWidth-5,20,tr("file_filter131")));
        filter.setMaxLength(120);
        filter.setValue(query);
        filter.setHint(tr("file_filter131"));
        button(tr("refresh"),x+panelWidth-searchWidth,37,searchWidth,this::reset);
        int half=(panelWidth-5)/2;
        button(author.isEmpty()?tr("all_authors131"):Component.literal(name(author)),x,63,half,this::authors);
        button(tr(action.isEmpty()?"all_actions131":"action."+action),x+half+5,63,panelWidth-half-5,this::actions);
        boolean split=width>=540;
        listWidth=split?Math.min(360,panelWidth*2/5):panelWidth;
        int body=height-150;
        rowCount=Math.max(1,(split?body:body/2)/25);
        diffX=split?x+listWidth+7:x;
        diffY=split?90:90+rowCount*25+3;
        diffWidth=split?panelWidth-listWidth-7:panelWidth;
        diffHeight=Math.max(1,height-56-diffY);
        page=Math.clamp(page,0,Math.max(0,(rows.size()-1)/rowCount));
        for (int n=0;n<rowCount && page*rowCount+n<rows.size();n++) {
            var entry=rows.get(page*rowCount+n);
            String label=(selected==entry ? "● " : "")+entry.path()+" · "+name(entry.author());
            button(Component.literal(label),x,90+n*25,listWidth,() -> select(entry));
        }
        button(Component.literal("‹"),x,height-51,40,this::previousPage).active=!loading&&(page>0||!cursors.isEmpty());
        button(Component.literal("›"),x+panelWidth-40,height-51,40,this::nextPage)
                .active=!loading&&((page+1)*rowCount<rows.size()||!next.equals("0"));
        button(tr(diff.changesOnly?"changed_only131":"all_lines131"),x+45,height-51,panelWidth-90,() -> {
            diff.changesOnly=!diff.changesOnly;
            diff.scroll=0;
            rebuildWidgets();
        });
        button(tr("back"),x,height-26,half,this::onClose);
        restoreButton=button(tr("restore"),x+half+5,height-26,panelWidth-half-5,this::restore);
        restoreButton.active=restore!=null && !loading;
    }

    private void names(Map<String,String> context) {
        for (String field:List.of("memberNames131","historyNames131")) {
            context.getOrDefault(field,"").lines().map(row -> row.split("\\|",2))
                    .filter(row -> row.length==2).forEach(row -> names.put(row[0],row[1]));
        }
    }

    private String name(String id) {
        return names.getOrDefault(id,id.substring(0,Math.min(8,id.length())));
    }

    private void authors() {
        var items=new ArrayList<WorkspacePickerScreen112.Item>();
        items.add(new WorkspacePickerScreen112.Item(tr("all_authors131").getString(),() -> {author=""; reset();}));
        names.keySet().stream().sorted(java.util.Comparator.comparing(this::name)).forEach(id ->
                items.add(new WorkspacePickerScreen112.Item(name(id),() -> {author=id; reset();})));
        minecraft.setScreen(new WorkspacePickerScreen112(this,tr("all_authors131"),items,previous::tickClient));
    }

    private void actions() {
        var items=ACTIONS.stream().map(value -> new WorkspacePickerScreen112.Item(
                tr(value.isEmpty()?"all_actions131":"action."+value).getString(),() -> {action=value; reset();})).toList();
        minecraft.setScreen(new WorkspacePickerScreen112(this,tr("all_actions131"),items,previous::tickClient));
    }

    private void reset() {
        cursors.clear();
        before=LATEST;
        page=0;
        requestPage();
    }

    private void requestPage() {
        if (filter!=null) query=filter.getValue();
        needLoad=true;
        generation++;
        selected=null;
        restore=null;
        diff.set(Map.of());
        if (restoreButton!=null) restoreButton.active=false;
    }

    private void load() {
        needLoad=false;
        loading=true;
        int request=++generation;
        previous.send("HLOG131",Map.of("query",query,"author",author,"action",action,"before",before),data -> {
            loading=false;
            if (request!=generation || minecraft.screen!=this) return;
            notice=data.getOrDefault("result","INVALID");
            if (!"OK".equals(notice)) {
                rows=List.of();
                next="0";
            } else {
                names(data);
                rows=data.getOrDefault("log131","").lines().map(row -> row.split("\\|",4))
                        .filter(row -> row.length==4).map(row -> new Entry(row[0],row[1],row[2],row[3])).toList();
                next=data.getOrDefault("before131","0");
                notice=rows.isEmpty()?"HISTORY_EMPTY":"";
            }
            page=0;
            rebuildWidgets();
            if (!rows.isEmpty()) select(rows.getFirst());
        });
    }

    private void previousPage() {
        if (page>0) {page--; rebuildWidgets();}
        else if (!cursors.isEmpty()) {before=cursors.pop(); requestPage();}
    }

    private void nextPage() {
        if ((page+1)*rowCount<rows.size()) {page++; rebuildWidgets();}
        else if (!next.equals("0")) {
            cursors.push(before);
            before=next;
            requestPage();
        }
    }

    private void select(Entry entry) {
        if (!previous.available()) return;
        selected=entry;
        restore=null;
        diff.set(Map.of());
        int request=++generation;
        if (restoreButton!=null) restoreButton.active=false;
        previous.send("HISTORY_DIFF",Map.of("path",entry.path(),"history",entry.revision()),data -> {
            if (request!=generation || minecraft.screen!=this) return;
            notice=data.getOrDefault("result","INVALID");
            if ("OK".equals(notice)) {
                diff.set(data);
                if (Boolean.parseBoolean(data.getOrDefault("canRestore131","false")))
                    restore=new Restore(entry.path(),data.getOrDefault("restoreVersion131",entry.revision()),data.get("revision"));
                notice="";
            }
            rebuildWidgets();
        });
    }

    private void restore() {
        var change=restore;
        if (change==null || !previous.available()) return;
        if (!previous.readyForStructuralEdit()) {
            notice="SYNCING130";
            return;
        }
        minecraft.setScreen(new ConfirmScreen(yes -> {
            minecraft.setScreen(this);
            if (!yes || !previous.readyForStructuralEdit()) return;
            previous.send("RESTORE",Map.of("path",change.path(),"history",change.from(),"rev",change.base()),data -> {
                notice=data.getOrDefault("result","INVALID");
                if ("OK".equals(notice)) reset();
            });
        },tr("restore"),tr("restore_confirm",change.path(),change.from())));
    }

    @Override public void tick() {
        previous.tickClient();
        if (!previous.panelAllowed131("HISTORY")) {
            onClose();
        } else if (rowCount>0 && needLoad && !loading && previous.available()) {
            load();
        }
    }

    @Override public boolean keyPressed(int key,int scan,int mods) {
        if ((key==257 || key==335) && filter!=null && filter.isFocused()) {
            reset();
            return true;
        }
        return super.keyPressed(key,scan,mods);
    }

    @Override public boolean mouseScrolled(double x,double y,double dx,double dy) {
        if (rowCount>0 && x>=diffX && x<diffX+diffWidth && y>=diffY && y<diffY+diffHeight) {
            if (hasShiftDown()) diff.horizontal=Math.max(0,diff.horizontal+(int)(-dy*8));
            else diff.scroll=Math.max(0,diff.scroll+(int)(-dy*3));
            return true;
        }
        return super.mouseScrolled(x,y,dx,dy);
    }

    @Override public void onClose() { generation++; minecraft.setScreen(previous); }
    @Override public boolean isPauseScreen() { return false; }

    @Override public void render(GuiGraphics graphics,int mouseX,int mouseY,float delta) {
        header151(graphics,title,x);
        if (rowCount>0 && diffHeight>=30) diff.render(graphics,font,diffX,diffY,diffWidth,diffHeight);
        if (rowCount>0 && (!notice.isEmpty() || loading)) graphics.drawString(font,
                font.plainSubstrByWidth(WorkspaceScreen122.status(loading?"WAITING":notice).getString(),panelWidth),
                x,26,GenesisEditorVisuals.dim(),false);
        super.render(graphics,mouseX,mouseY,delta);
    }
}
