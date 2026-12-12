package com.fixmer.mared.technology.workspace.live122;

import com.fixmer.genesis.technology.workspace.collaboration121.WorkspacePolicy121;
import com.fixmer.genesis.technology.workspace.collaboration121.WorkspacePolicy121.Capability;
import com.fixmer.genesis.technology.workspace.collaboration121.WorkspacePolicy121.Member;
import com.fixmer.genesis.technology.workspace.collaboration121.WorkspacePolicy121.Panel;
import com.fixmer.genesis.technology.workspace.collaboration121.WorkspacePolicy121.Role;
import com.fixmer.genesis.technology.workspace.collaboration121.WorkspacePolicy121.Rule;
import com.fixmer.genesis.technology.workspace.live122.WorkspaceInvitations131;
import com.fixmer.mared.gui2.framework.screen.MaredScreen;
import com.fixmer.mared.technology.editor.GenesisEditorVisuals;
import com.fixmer.mared.technology.workspace.WorkspacePickerScreen112;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import static com.fixmer.mared.technology.workspace.live122.WorkspaceScreen122.tr;

/** A profile has a role, project-wide restrictions and independently editable folder rules. */
final class WorkspacePermissions131 extends MaredScreen {
    @FunctionalInterface
    interface Submit {
        void send(Map<String,String> fields, Consumer<String> completed);
    }

    private static final List<Role> ROLES = List.of(Role.DEVELOPER,Role.REVIEWER,Role.VIEWER,Role.MAINTAINER);
    private static final class Scope {
        final String path;
        final EnumSet<Capability> denied = EnumSet.noneOf(Capability.class);
        final EnumSet<Panel> hidden = EnumSet.noneOf(Panel.class);
        Scope(String path) { this.path=path; }
    }

    private record Flag(Capability capability, Panel panel) {
        String key() { return capability==null ? "panel."+panel.name() : "cap."+capability.name(); }
    }

    private final Screen previous;
    private final Submit submit;
    private final Runnable pulse;
    private final Scope project = new Scope("");
    private final List<Scope> folders = new ArrayList<>();
    private final List<Flag> flags = new ArrayList<>();
    private final boolean pendingInvite;
    private final String submitLabel;
    private Role role;
    private Scope scope = project;
    private EditBox folder;
    private String folderText = "", message = "";
    private int x, contentWidth, page;
    private boolean waiting;

    WorkspacePermissions131(Screen previous,Map<String,String> view,Submit submit,Runnable pulse) {
        super(tr("permissions131").copy().append(" · "+view.getOrDefault("targetName131",view.getOrDefault("senderName131",""))));
        this.previous=previous;
        this.submit=submit;
        this.pulse=pulse;
        pendingInvite = Boolean.parseBoolean(view.getOrDefault("pending131","false"));
        submitLabel = view.getOrDefault("submitLabel131",
                "REQUEST".equals(view.get("kind131")) ? "invite_with_rights131" : "save_rights131");
        var policy = new HashMap<>(view);
        if (view.containsKey("targetRole131")) policy.put("role",view.get("targetRole131"));
        Member member = WorkspaceInvitations131.rights(policy);
        role=member.role();
        project.denied.addAll(member.denied());
        project.hidden.addAll(member.hidden());
        for (Rule existing : member.rules()) {
            Scope rule = folders.stream().filter(value -> value.path.equalsIgnoreCase(existing.prefix()))
                    .findFirst().orElseGet(() -> {
                        var next = new Scope(existing.prefix());
                        folders.add(next);
                        return next;
                    });
            rule.denied.addAll(existing.denied());
            rule.hidden.addAll(existing.hidden());
        }
        for (Capability capability : Capability.values()) if (capability!=Capability.MANAGE_MEMBERS)
            flags.add(new Flag(capability,null));
        for (Panel panel : Panel.values()) flags.add(new Flag(null,panel));
    }

    private Button button(Component label,int x,int y,int w,Runnable action) {
        return addRenderableWidget(WorkspaceButton131.builder(label,b -> action.run())
                .bounds(x,y,Math.max(1,w),20).build());
    }

    @Override protected void init() {
        if (folder!=null) folderText=folder.getValue();
        folder=null;
        contentWidth=Math.max(1,Math.min(760,width-24));
        x=(width-contentWidth)/2;
        if (width<210 || height<175) {
            button(tr("back"),x,Math.max(0,height-26),contentWidth,this::onClose);
            return;
        }
        int half=(contentWidth-5)/2;
        button(tr("role."+role.name()),x,36,half,this::roles).active=!waiting;
        button(scope.path.isEmpty() ? tr("whole_project") : Component.literal(scope.path),
                x+half+5,36,contentWidth-half-5,this::scopes).active=!waiting;
        int addWidth=Math.min(134,contentWidth/2);
        folder=addRenderableWidget(new EditBox(font,x,63,contentWidth-addWidth-5,20,tr("folder_scope")));
        folder.setMaxLength(240);
        folder.setHint(tr("folder_scope"));
        folder.setValue(folderText);
        folder.setEditable(!waiting);
        button(tr("add_scope"),x+contentWidth-addWidth,63,addWidth,this::addScope).active=!waiting;

        int rows=Math.max(1,(height-145)/23), perPage=rows*2;
        page=Math.clamp(page,0,(flags.size()-1)/perPage);
        for (int slot=0; slot<perPage && page*perPage+slot<flags.size();slot++) {
            var flag=flags.get(page*perPage+slot);
            boolean supported=flag.capability==null || WorkspacePolicy121.roleAllows(role,flag.capability);
            boolean inherited=scope!=project && denied(project,flag);
            boolean on=supported && !inherited && !denied(scope,flag);
            var control=button(Component.literal(on ? "✓ " : "□ ").append(tr(flag.key())),
                    x+(slot%2)*(half+5),94+slot/2*23,half,() -> {
                        toggle(scope,flag);
                        rebuildWidgets();
                    });
            control.active=supported && !inherited && !waiting;
            control.setTooltip(Tooltip.create(tr(flag.key()+".help")));
        }
        button(Component.literal("‹"),x,height-51,32,() -> {page--; rebuildWidgets();}).active=page>0;
        button(Component.literal("›"),x+contentWidth-32,height-51,32,() -> {page++; rebuildWidgets();})
                .active=(page+1)*perPage<flags.size();
        if (scope!=project) button(tr("drop_scope"),x+37,height-51,contentWidth-74,() -> {
            folders.remove(scope);
            scope=project;
            rebuildWidgets();
        }).active=!waiting;
        else if (pendingInvite) button(tr("cancel_invite131"),x+37,height-51,contentWidth-74,
                () -> save(Map.of("cancel131","true"))).active=!waiting;
        button(tr("back"),x,height-25,half,this::onClose).active=!waiting;
        button(tr(submitLabel),x+half+5,height-25,contentWidth-half-5,this::savePolicy).active=!waiting;
    }

    private static boolean denied(Scope rule, Flag flag) {
        return flag.capability==null ? rule.hidden.contains(flag.panel) : rule.denied.contains(flag.capability);
    }

    private static void toggle(Scope rule, Flag flag) {
        if (flag.capability==null) {
            if (!rule.hidden.remove(flag.panel)) rule.hidden.add(flag.panel);
        } else if (!rule.denied.remove(flag.capability)) {
            rule.denied.add(flag.capability);
        }
    }

    private void roles() {
        var items=ROLES.stream().map(value -> new WorkspacePickerScreen112.Item(tr("role."+value.name()).getString(),
                () -> {role=value; rebuildWidgets();})).toList();
        minecraft.setScreen(new WorkspacePickerScreen112(this,tr("permissions131"),items,pulse));
    }

    private void scopes() {
        var entries=new ArrayList<WorkspacePickerScreen112.Item>();
        entries.add(new WorkspacePickerScreen112.Item(tr("whole_project").getString(),() -> select(project)));
        for (var folder : folders) entries.add(new WorkspacePickerScreen112.Item(folder.path,() -> select(folder)));
        minecraft.setScreen(new WorkspacePickerScreen112(this,tr("folder_scope"),entries,pulse));
    }

    private void select(Scope selected) {
        scope=selected;
        page=0;
        rebuildWidgets();
    }

    private void addScope() {
        String path=folder.getValue().strip();
        try {
            WorkspacePolicy121.path(path);
            Scope existing=folders.stream().filter(value -> value.path.equalsIgnoreCase(path)).findFirst().orElse(null);
            if (existing==null && folders.size()>=128) {
                message="LIMIT";
                return;
            }
            if (existing==null) {
                existing=new Scope(path);
                folders.add(existing);
            }
            folder.setValue("");
            message="";
            select(existing);
        } catch (IllegalArgumentException invalid) {
            message="INVALID_SCOPE";
        }
    }

    private void savePolicy() {
        List<Rule> rules=folders.stream().map(value -> new Rule(value.path,value.denied,value.hidden)).toList();
        save(WorkspaceInvitations131.requestFields(new Member(role,project.denied,project.hidden,rules)));
    }

    private void save(Map<String,String> payload) {
        if (waiting) return;
        waiting=true;
        message="WAITING";
        rebuildWidgets();
        submit.send(payload,result -> {
            waiting=false;
            message=result;
            if (minecraft.screen!=this) return;
            if ("OK".equals(result)) onClose();
            else rebuildWidgets();
        });
    }

    @Override public void tick() { pulse.run(); }
    @Override public void onClose() { if (!waiting) minecraft.setScreen(previous); }
    @Override public boolean isPauseScreen() { return false; }

    @Override public void render(GuiGraphics graphics,int mouseX,int mouseY,float delta) {
        header151(graphics,title,x);
        if (!message.isEmpty())
            graphics.drawString(font,font.plainSubstrByWidth(WorkspaceScreen122.status(message).getString(),contentWidth),
                    x,26,GenesisEditorVisuals.warn(),false);
        super.render(graphics,mouseX,mouseY,delta);
    }
}
