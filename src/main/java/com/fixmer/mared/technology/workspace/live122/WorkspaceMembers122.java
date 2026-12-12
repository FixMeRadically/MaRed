package com.fixmer.mared.technology.workspace.live122;

import com.fixmer.genesis.technology.workspace.live122.WorkspaceRoster;
import com.fixmer.genesis.technology.workspace.live122.WorkspaceRoster.Player;
import com.fixmer.mared.gui2.framework.screen.MaredScreen;
import com.fixmer.mared.technology.editor.GenesisEditorVisuals;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import static com.fixmer.mared.technology.workspace.live122.WorkspaceScreen122.tr;

/** The roster uses fixed row controls. Incoming updates keep search focus and pagination. */
public final class WorkspaceMembers122 extends MaredScreen {
    private record Row(Button toggle, Button rights) {}
    private final WorkspaceScreen122 previous;
    private final List<Row> rows = new ArrayList<>();
    private Map<String,String> snapshot;
    private List<Player> players, visible = List.of();
    private EditBox query;
    private Button backPage, nextPage;
    private int x, panelWidth, page, rowHeight;
    private long refreshAt;
    private boolean pending;
    private String filter = "", notice = "";

    public WorkspaceMembers122(WorkspaceScreen122 previous, Map<String,String> data) {
        super(tr("section_members"));
        this.previous = previous;
        snapshot = Map.copyOf(data);
        players = WorkspaceRoster.read(data);
    }

    private Button button(Component label,int x,int y,int w,Runnable action) {
        return addRenderableWidget(WorkspaceButton131.builder(label,b -> action.run())
                .bounds(x,y,Math.max(1,w),20).build());
    }

    @Override protected void init() {
        previous.attachClient();
        rows.clear();
        panelWidth = Math.max(1,Math.min(780,width-24));
        x = (width-panelWidth)/2;
        button(tr("back"),x,Math.max(0,height-27),panelWidth,this::onClose);
        if (width < 160 || height < 150) return;
        query = addRenderableWidget(new EditBox(font,x,37,panelWidth,20,tr("player_search131")));
        query.setValue(filter);
        query.setHint(tr("player_search131"));
        query.setMaxLength(64);
        query.setResponder(text -> {
            filter = text;
            page = 0;
            refill();
        });
        rowHeight = height < 222 ? 23 : 32;
        int count = Math.max(1,(height-120)/rowHeight);
        int rightsWidth = panelWidth < 290 ? 28 : 78;
        for (int i=0; i<count; i++) {
            final int slot = i;
            int y = 64+i*rowHeight;
            var membership = button(Component.empty(),x+panelWidth-rightsWidth-33,y,28,() -> toggle(player(slot)));
            var rights = button(panelWidth<290 ? Component.literal("…") : tr("permissions131"),
                    x+panelWidth-rightsWidth,y,rightsWidth,() -> edit(player(slot)));
            rights.setTooltip(Tooltip.create(tr("permissions131")));
            rows.add(new Row(membership,rights));
        }
        backPage = button(Component.literal("‹"),x,height-53,37,() -> {page--; updateRows();});
        nextPage = button(Component.literal("›"),x+panelWidth-37,height-53,37,() -> {page++; updateRows();});
        refill();
    }

    private Player player(int slot) {
        int index = page*rows.size()+slot;
        return index >= visible.size() ? null : visible.get(index);
    }

    private void refill() {
        visible = WorkspaceRoster.filter(players,filter);
        updateRows();
    }

    private void updateRows() {
        if (rows.isEmpty()) return;
        int pages = Math.max(1,(visible.size()+rows.size()-1)/rows.size());
        page = Math.clamp(page,0,pages-1);
        boolean owner = "OWNER".equals(snapshot.get("role"));
        for (int i=0; i<rows.size(); i++) {
            var row = rows.get(i);
            var player = player(i);
            boolean actionable = owner && player!=null && player.canManage() && !pending;
            row.toggle.visible = row.rights.visible = player!=null;
            row.toggle.active = row.rights.active = actionable;
            if (player==null) continue;
            row.toggle.setMessage(Component.literal(player.joined() ? "−" : player.invited() ? "×" : "+"));
            row.toggle.setTooltip(Tooltip.create(tr(player.joined() ? "revoke" :
                    player.invited() ? "cancel_invite131" : "invite131")));
        }
        backPage.active = page>0;
        nextPage.active = page+1<pages;
    }

    private boolean actionable(Player player) {
        return player!=null && player.canManage() && "OWNER".equals(snapshot.get("role"))
                && !pending && previous.available();
    }

    private void toggle(Player player) {
        if (!actionable(player)) return;
        String target = player.id().toString();
        if (player.joined()) {
            var fields = mutation(Map.of("target",target,"role","NONE","prefix","","deny","","hidden",""),snapshot);
            minecraft.setScreen(new ConfirmScreen(yes -> {
                minecraft.setScreen(this);
                if (yes) send("MEMBER",fields,this::complete);
            },tr("revoke"),tr("revoke_confirm",player.name())));
        } else if (player.invited()) {
            send("CANCEL_INVITE131",Map.of("target",target),this::complete);
        } else {
            send("INVITE131",Map.of("target",target,"role","DEVELOPER","prefix","","deny","","hidden",""),this::complete);
        }
    }

    private static Map<String,String> mutation(Map<String,String> fields, Map<String,String> base) {
        var payload = new TreeMap<>(fields);
        payload.put("rev",base.get("revision"));
        if (base.containsKey("memberRev")) payload.put("memberRev",base.get("memberRev"));
        return payload;
    }

    private void edit(Player player) {
        if (!actionable(player)) return;
        String uuid = player.id().toString();
        send("RIGHTS131",Map.of("target",uuid),answer -> {
            complete(answer);
            if (!"OK".equals(answer.get("result")) || minecraft.screen!=this) return;
            boolean member = Boolean.parseBoolean(answer.getOrDefault("targetMember",Boolean.toString(player.joined())));
            boolean invited = !member && Boolean.parseBoolean(answer.getOrDefault("targetPending",Boolean.toString(player.invited())));
            var form = new TreeMap<>(answer);
            form.put("targetName131",player.name());
            form.put("pending131",Boolean.toString(invited));
            if (!member) form.put("submitLabel131",invited ? "update_invite131" : "invite_with_rights131");
            minecraft.setScreen(new WorkspacePermissions131(this,form,(fields,result) -> {
                var payload = new TreeMap<>(fields);
                payload.put("target",uuid);
                boolean cancel = payload.remove("cancel131")!=null;
                send(cancel ? "CANCEL_INVITE131" : member ? "MEMBER" : "INVITE131",
                        cancel ? Map.of("target",uuid) : member ? mutation(payload,answer) : payload,updated -> {
                            complete(updated);
                            result.accept(updated.getOrDefault("result","INVALID"));
                        });
            },previous::tickClient));
        });
    }

    private void send(String action, Map<String,String> fields,
                      java.util.function.Consumer<Map<String,String>> done) {
        if (pending || !previous.available()) {
            done.accept(Map.of("result","BUSY"));
            return;
        }
        pending = true;
        updateRows();
        previous.send(action,fields,answer -> {
            pending = false;
            done.accept(answer);
            updateRows();
        });
    }

    private void complete(Map<String,String> reply) {
        String result = reply.getOrDefault("result","INVALID");
        notice = "OK".equals(result) ? "" : result;
        if (reply.containsKey("members")) {
            snapshot = reply;
            players = WorkspaceRoster.read(snapshot);
            refill();
        }
        if ("CONFLICT".equals(result)) refreshAt = 0;
    }

    @Override public void tick() {
        previous.tickClient();
        if (!previous.panelAllowed131("MEMBERS")) {
            onClose();
            return;
        }
        long now = System.nanoTime();
        if (!pending && previous.available() && (refreshAt==0 || now-refreshAt>=0)) {
            refreshAt = now+2_000_000_000L;
            previous.send("VIEW",Map.of(),this::complete);
        }
    }

    @Override public boolean mouseScrolled(double mouseX,double mouseY,double dx,double dy) {
        if (!rows.isEmpty() && mouseY>=62 && mouseY<height-54 && dy!=0) {
            page += dy>0 ? -1 : 1;
            updateRows();
            return true;
        }
        return super.mouseScrolled(mouseX,mouseY,dx,dy);
    }

    @Override public void onClose() { minecraft.setScreen(previous); }
    @Override public boolean isPauseScreen() { return false; }

    @Override public void render(GuiGraphics graphics,int mouseX,int mouseY,float delta) {
        header151(graphics,title,x);
        for (int i=0; i<rows.size(); i++) {
            var player = player(i);
            if (player==null) break;
            int y = 64+i*rowHeight;
            int allowed = Math.max(1,panelWidth-(panelWidth<290 ? 73 : 123));
            graphics.fill(x,y-1,x+panelWidth,y+rowHeight-3,GenesisEditorVisuals.panel());
            int dot = player.online() ? GenesisEditorVisuals.success() : GenesisEditorVisuals.dim();
            graphics.fill(x+6,y+8,x+9,y+11,dot);
            graphics.drawString(font,font.plainSubstrByWidth(player.name(),allowed),x+15,y+4,GenesisEditorVisuals.text(),false);
            if (rowHeight>24) {
                Component state = player.joined() ? tr("role."+player.role().name())
                        : tr(player.invited() ? "invite_pending131" : "not_member131");
                graphics.drawString(font,font.plainSubstrByWidth(state.getString(),allowed),x+15,y+17,GenesisEditorVisuals.dim(),false);
            }
        }
        if (!rows.isEmpty() && visible.isEmpty())
            graphics.drawString(font,tr("players_empty"),x,72,GenesisEditorVisuals.dim(),false);
        if (!rows.isEmpty() && !notice.isEmpty())
            graphics.drawCenteredString(font,font.plainSubstrByWidth(WorkspaceScreen122.status(notice).getString(),Math.max(1,panelWidth-80)),
                    width/2,height-48,GenesisEditorVisuals.warn());
        super.render(graphics,mouseX,mouseY,delta);
    }
}
