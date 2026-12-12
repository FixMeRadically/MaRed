package com.fixmer.mared.technology.workspace.live122;

import com.fixmer.mared.gui2.framework.screen.MaredScreen;
import com.fixmer.mared.technology.editor.GenesisEditorVisuals;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static com.fixmer.mared.technology.workspace.live122.WorkspaceScreen122.tr;

/** Select revisions for one release, inspect the exact preview and approve it with server authority. */
public final class WorkspaceReview122 extends MaredScreen {
    private record Change(String path,String kind,boolean selectable) {}
    private record Preview(String hash,String revision,boolean canApprove) {}

    private final WorkspaceScreen122 previous;
    private final Screen buildReturn;
    private final Set<String> selection = new LinkedHashSet<>();
    private Map<String,String> context;
    private List<Change> changes = List.of();
    private Preview preview;
    private String notice = "";
    private int page, x, contentWidth, rowCount;
    private boolean pending, first = true, reload = false;

    public WorkspaceReview122(WorkspaceScreen122 previous, Map<String,String> data) {
        this(previous,data,null);
    }

    public WorkspaceReview122(WorkspaceScreen122 previous,Map<String,String> data,Screen buildReturn) {
        super(tr("review"));
        this.previous=previous;
        this.buildReturn=buildReturn;
        catalog(data);
    }

    private void catalog(Map<String,String> data) {
        context=Map.copyOf(data);
        var allowed = Set.copyOf(data.getOrDefault("selectable131","").lines().toList());
        boolean canSelect=Boolean.parseBoolean(data.getOrDefault("canSelect131","true"));
        changes=data.getOrDefault("changes","").lines().map(row -> row.split("\\|",2))
                .filter(row -> row.length==2)
                .map(row -> new Change(row[0],row[1],canSelect && (!data.containsKey("selectable131") || allowed.contains(row[0]))))
                .toList();
        var selectable = changes.stream().filter(Change::selectable).map(Change::path).toList();
        selection.retainAll(selectable);
        if (first) {
            first=false;
            selection.addAll(selectable);
        }
    }

    private Button button(Component text,int x,int y,int width,Runnable action) {
        return addRenderableWidget(WorkspaceButton131.builder(text,b -> action.run())
                .bounds(x,y,Math.max(1,width),20).build());
    }

    @Override protected void init() {
        previous.attachClient();
        contentWidth=Math.max(1,Math.min(850,width-24));
        x=(width-contentWidth)/2;
        rowCount=0;
        if (width<190 || height<172) {
            button(tr("back"),x,Math.max(0,height-27),contentWidth,this::onClose);
            return;
        }
        int control=Math.min(154,contentWidth/3);
        button(tr("refresh"),x,48,control,this::refresh).active=!pending;
        button(tr("all"),x+control+5,48,control,this::toggleAll).active=!pending && changes.stream().anyMatch(Change::selectable);
        button(tr("export"),x+contentWidth-control,48,control,this::export)
                .active=!pending && previous.panelAllowed131("BUILD") && buildEnabled();

        rowCount=Math.max(1,(height-146)/24);
        int pages=Math.max(1,(changes.size()+rowCount-1)/rowCount);
        page=Math.clamp(page,0,pages-1);
        int small=contentWidth<340?52:80;
        for (int slot=0;slot<rowCount && page*rowCount+slot<changes.size();slot++) {
            var change=changes.get(page*rowCount+slot);
            int y=75+slot*24;
            var label=Component.literal((selection.contains(change.path())?"✓ ":"□ ")+change.path()+" · ")
                    .append(tr("change."+change.kind()));
            button(label,x,y,contentWidth-small-5,() -> toggle(change)).active=change.selectable() && !pending;
            button(tr("diff126"),x+contentWidth-small,y,small,() -> diff(change)).active=!pending;
        }
        button(Component.literal("‹"),x,height-72,36,() -> {page--; rebuildWidgets();}).active=page>0;
        button(Component.literal("›"),x+contentWidth-36,height-72,36,() -> {page++; rebuildWidgets();}).active=page+1<pages;
        int half=(contentWidth-6)/2;
        button(tr("preview"),x,height-48,half,this::preview).active=!pending && !selection.isEmpty();
        button(tr("approve"),x+half+6,height-48,contentWidth-half-6,this::approve)
                .active=!pending && preview!=null && preview.canApprove();
        button(tr("back"),x,height-26,half,this::onClose);
        button(tr("build125"),x+half+6,height-26,contentWidth-half-6,this::build)
                .active=!pending && buildEnabled() && previous.panelAllowed131("BUILD");
    }

    private boolean buildEnabled() {
        return !"COMMANDS".equals(context.get("mode133")) && Boolean.parseBoolean(context.get("build125"));
    }

    private void toggle(Change change) {
        if (!selection.remove(change.path())) selection.add(change.path());
        preview=null;
        notice="";
        rebuildWidgets();
    }

    private void toggleAll() {
        var paths=changes.stream().filter(Change::selectable).map(Change::path).toList();
        if (selection.containsAll(paths)) selection.clear();
        else selection.addAll(paths);
        preview=null;
        notice="";
        rebuildWidgets();
    }

    private void request(String op,Map<String,String> fields,java.util.function.Consumer<Map<String,String>> done) {
        if (pending || !previous.available()) {
            notice="BUSY";
            return;
        }
        pending=true;
        notice="WAITING";
        rebuildWidgets();
        previous.send(op,fields,data -> {
            pending=false;
            if (minecraft.screen!=this) return;
            String result=data.getOrDefault("result","INVALID");
            notice="OK".equals(result)?"":result;
            if ("OK".equals(result)) done.accept(data);
            else if (Set.of("STALE_RELEASE","REVIEW_REQUIRED","CONFLICT","DENIED").contains(result)) {
                preview=null;
                reload="CONFLICT".equals(result) || "STALE_RELEASE".equals(result);
            }
            if (minecraft.screen==this) rebuildWidgets();
        });
    }

    private void refresh() {
        request("VIEW",Map.of(),data -> {
            catalog(data);
            preview=null;
        });
    }

    private void preview() {
        if (!previous.readyForStructuralEdit()) {
            notice="SYNCING130";
            return;
        }
        request("PREVIEW",Map.of("paths",String.join("\n",selection),"rev",context.get("revision")),data -> {
            catalog(data);
            String hash=data.getOrDefault("hash","");
            if (!hash.matches("[a-f0-9]{64}")) {
                preview=null;
                notice="INVALID";
                return;
            }
            boolean canApprove=Boolean.parseBoolean(data.getOrDefault("canApprove131",
                    Boolean.toString(Set.of("OWNER","MAINTAINER","REVIEWER").contains(context.get("role")))));
            preview=new Preview(hash,data.get("revision"),canApprove);
            notice=canApprove?"RELEASE_PREVIEWED":"REVIEWER_REQUIRED";
        });
    }

    private void approve() {
        var approved=preview;
        if (approved==null || !approved.canApprove() || !previous.readyForStructuralEdit()) return;
        minecraft.setScreen(new ConfirmScreen(yes -> {
            minecraft.setScreen(this);
            if (!yes || !previous.readyForStructuralEdit()) return;
            request("APPROVE",Map.of("hash",approved.hash(),"rev",approved.revision()),data -> {
                preview=null;
                selection.clear();
                catalog(data);
                notice="RELEASE_APPROVED";
            });
        },tr("approve"),tr("approve_confirm",selection.size(),approved.hash().substring(0,12))));
    }

    private void diff(Change change) {
        request("CHANGE126",Map.of("path",change.path()),data ->
                minecraft.setScreen(new WorkspaceDiffScreen126(this,data)));
    }

    private void export() {
        request("EXPORT",Map.of(),data -> notice="EXPORTED");
    }

    private void build() {
        if (!previous.readyForStructuralEdit()) {
            notice="SYNCING130";
            return;
        }
        if (buildReturn!=null) {
            previous.detachClient175();
            minecraft.setScreen(buildReturn);
        } else {
            minecraft.setScreen(new WorkspaceBuild125(this,context));
        }
    }

    @Override public void tick() {
        previous.tickClient();
        if (!previous.panelAllowed131("RELEASES")) onClose();
        else if (reload && previous.available()) {reload=false; refresh();}
    }

    @Override public void onClose() {
        if (buildReturn!=null) previous.detachClient175();
        minecraft.setScreen(buildReturn==null?previous:buildReturn);
    }

    @Override public boolean isPauseScreen() { return false; }

    @Override public void render(GuiGraphics graphics,int mouseX,int mouseY,float delta) {
        header151(graphics,title,x);
        if (rowCount>0) {
            var status=notice.isEmpty()?tr("review_count",selection.size(),changes.size()):WorkspaceScreen122.status(notice);
            graphics.drawString(font,font.plainSubstrByWidth(status.getString(),contentWidth),x,33,GenesisEditorVisuals.dim(),false);
            if (changes.isEmpty())
                graphics.drawString(font,tr("release_no_changes"),x,83,GenesisEditorVisuals.dim(),false);
        }
        super.render(graphics,mouseX,mouseY,delta);
    }
}
