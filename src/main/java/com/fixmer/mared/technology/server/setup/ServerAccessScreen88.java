package com.fixmer.mared.technology.server.setup;

import com.fixmer.genesis.technology.editor.EmbeddedClip155;
import com.fixmer.genesis.technology.permissions.MaopPolicy113;
import com.fixmer.genesis.technology.permissions.ServerPermissionCommands;
import com.fixmer.genesis.technology.server.remote.DeviceApproval;
import com.fixmer.genesis.technology.server.remote.ServerApp104;
import com.fixmer.mared.gui2.framework.render.TextUtils;
import com.fixmer.mared.gui2.framework.screen.MaredScreen;
import com.fixmer.mared.technology.editor.GenesisEditorVisuals;
import com.fixmer.mared.technology.permissions.MaopClient153;
import com.fixmer.mared.technology.permissions.MaopServer113;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.storage.LevelResource;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

/** Connection identity and role management for the explicitly selected server folder. */
public final class ServerAccessScreen88 extends MaredScreen {
    private static final Set<String> RESULTS = Set.of("AUTH153_OWNER", "AUTH153_OWNER_UPDATE", "AUTH153_BUSY",
            "AUTH153_TIMEOUT", "AUTH153_TARGET", "AUTH153_OFFLINE", "AUTH153_NOT_PROVED", "AUTH153_FINGERPRINT",
            "AUTH153_ONLINE", "AUTH153_POLICY", "AUTH153_FAILED");

    private final Screen previous;
    private final String fixedFolder;
    private final boolean tabs;
    private boolean owner, localWorld, busy;
    private EditBox subject;
    private Button roleButton, approve, grant, revoke, selectFolder, fallback, copyProof, copyId, refresh;
    private MaopPolicy113.Role role = MaopPolicy113.Role.WORKSPACE;
    private String target = "", result = "", consoleCommand = "";
    private int left, span, top, body, scroll, maxScroll;
    private record Target(String path, MinecraftServer world, UUID owner) {}

    public ServerAccessScreen88(Screen previous) { this(previous, "", false); }
    public ServerAccessScreen88(Screen previous, String folder) { this(previous, folder, false); }

    public static ServerAccessScreen88 workbench(Screen previous) {
        return new ServerAccessScreen88(previous, "", true);
    }

    public static ServerAccessScreen88 workspace(Screen previous) {
        return new ServerAccessScreen88(previous, "", net.minecraft.client.Minecraft.getInstance().getSingleplayerServer()!=null);
    }

    private ServerAccessScreen88(Screen previous, String folder, boolean tabs) {
        super(tr("title"));
        this.previous = previous;
        fixedFolder = folder;
        this.tabs = tabs;
        localWorld = tabs && net.minecraft.client.Minecraft.getInstance().getSingleplayerServer()!=null;
        owner = !folder.isBlank() || tabs && net.minecraft.client.Minecraft.getInstance().getConnection() == null;
    }

    private static Component tr(String key, Object... args) {
        return Component.translatable("mared.serverrights." + key, args);
    }

    private String folder() { return tabs ? InPlaceServerService104.folder() : fixedFolder; }

    private Target destination() {
        var world = localWorld ? minecraft.getSingleplayerServer() : null;
        if (world == null) return new Target(folder(),null,null);
        UUID user = minecraft.player == null ? null : minecraft.player.getUUID();
        return new Target(world.getWorldPath(LevelResource.ROOT).toString(),world,user);
    }

    private Button button(String label, int x, int y, int w, Runnable action) {
        return button(label,x,y,w,false,action);
    }

    private Button button(String label, int x, int y, int w, boolean primary, Runnable action) {
        return addRenderableWidget(button151(tr(label), b -> action.run(),primary).bounds(x,y,Math.max(1,w),20).build());
    }

    @Override protected void init() {
        if (subject != null) target = subject.getValue();
        subject = null;
        span = Math.min(620, Math.max(1, width - 24));
        left = (width - span) / 2;
        int half = (span - 5) / 2, right = left + half + 5, end = span - half - 5;
        top = 36;
        if (tabs) {
            button("connection", left, top, half, !owner, () -> switchMode(false));
            button("owner", right, top, end, owner, () -> switchMode(true));
            top += 28;
        }
        if (owner) {
            if (localWorld) selectFolder = button("folder_mode",right,top,end,()->chooseScope(false));
            else if (tabs && minecraft.getSingleplayerServer()!=null) {
                int split = Math.max(1,(end-4)/2);
                selectFolder = button("choose_folder",right,top,split,this::chooseFolder);
                button("world_mode",right+split+4,top,end-split-4,()->chooseScope(true));
            } else selectFolder = tabs ? button("choose_folder",right,top,end,this::chooseFolder) : null;
            approve = button("owner_device", left, top + 24, span, this::approveDevice);
            subject = addRenderableWidget(new EditBox(font, left, top + 64, span, 20, tr("subject")));
            subject.setMaxLength(36);
            subject.setValue(target);
            subject.setHint(tr("subject"));
            roleButton = button("role." + role, left, top + 90, half, this::nextRole);
            grant = button("apply_role", right, top + 90, end, true, () -> changeRole(role));
            revoke = button("remove_role", left, top + 116, half, () -> changeRole(null));
            fallback = button("copy_console", right, top + 116, end, () -> copy(consoleCommand));
            body = top + 143;
        } else {
            copyProof = button("trust", left, top + 22, span, () -> copy(MaopClient153.command()));
            copyId = button("copy_id", left, top + 48, half,
                    () -> copy(minecraft.player == null ? "" : minecraft.player.getUUID().toString()));
            refresh = button("refresh", right, top + 48, end, MaopClient153::retry);
            body = top + 78;
        }
        if (!embedded151()) button("back", left, Math.max(0,height-27), span, this::onClose);
        tick();
    }

    private void switchMode(boolean value) {
        if (owner == value) return;
        owner = value;
        scroll = 0;
        rebuildWidgets();
    }

    private void chooseScope(boolean world) {
        if (busy) return;
        localWorld = world;
        result = consoleCommand = target = "";
        if (subject != null) subject.setValue("");
        rebuildWidgets();
    }

    private void nextRole() {
        var roles = MaopPolicy113.Role.values();
        role = roles[(role.ordinal()+1) % roles.length];
        roleButton.setMessage(tr("role." + role));
    }

    private void copy(String value) {
        if (value.isBlank()) return;
        minecraft.keyboardHandler.setClipboard(value);
        if (!owner) result = "copied_short";
        else result = "console_copied";
    }

    private void chooseFolder() {
        if (busy) return;
        Path start;
        try { start = folder().isBlank() ? minecraft.gameDirectory.toPath() : Path.of(folder()); }
        catch (RuntimeException invalid) { start = minecraft.gameDirectory.toPath(); }
        open151(new LocalPickerScreen68(parent151(this), true, start, path -> {
            InPlaceServerService104.folder(path.toString());
            result = consoleCommand = "";
            target = "";
            if (subject != null) subject.setValue("");
        }));
    }

    private void approveDevice() {
        String clipboard = minecraft.keyboardHandler.getClipboard();
        DeviceApproval.Decision choice;
        try { choice = DeviceApproval.parse(clipboard); }
        catch (IllegalArgumentException invalid) { result = "owner_device_clipboard"; return; }
        confirm(destination(), choice, "owner_device",
                tr(choice.allow() ? "owner_device_confirm" : "owner_device_revoke", choice.target(), choice.device()),
                clipboard.strip().replaceFirst("^/", ""), () -> {
                    target = choice.target();
                    if (subject != null) subject.setValue(target);
                    return "owner_device_done";
                });
    }

    private void changeRole(MaopPolicy113.Role newRole) {
        String player = subject.getValue().strip();
        String command;
        try {
            command = newRole == null ? ServerPermissionCommands.revoke(player) : ServerPermissionCommands.grant(player,newRole);
        } catch (IllegalArgumentException invalid) { result = "AUTH153_TARGET"; return; }
        boolean remove = newRole == null;
        confirm(destination(), new DeviceApproval.RoleChange(player,newRole), remove ? "remove_role" : "apply_role",
                remove ? tr("remove_role_check", player) : tr("apply_role_check", tr("role."+newRole), player),
                command, () -> remove ? "role_removed" : "role_applied");
    }

    private void confirm(Target selected, DeviceApproval.Change change, String title, Component detail,
                         String command, Supplier<String> success) {
        if (selected.path().isBlank() || busy) return;
        open151(new ConfirmScreen(yes -> {
            minecraft.setScreen(parent151(this));
            if (yes) submit(selected, change, command, success);
        }, tr(title), detail.copy().append(Component.literal("\n"+selected.path()))));
    }

    private void submit(Target selected, DeviceApproval.Change change, String command, Supplier<String> success) {
        busy = true;
        consoleCommand = "";
        result = "owner_device_wait";
        var game = minecraft;
        var answer = new CompletableFuture<String>();
        Runnable operation = () -> {
            try {
                if (selected.world() != null) {
                    MaopServer113.changeIntegrated(selected.world(),selected.owner(),change);
                    answer.complete("OK");
                } else answer.complete(DeviceApproval.submitChange(ServerApp104.root(Path.of(selected.path())),change));
            }
            catch (Exception unavailable) {
                String code = unavailable.getMessage();
                answer.complete(code != null && RESULTS.contains(code) ? code : "AUTH153_OWNER");
            }
        };
        if (selected.world() != null) {
            answer.completeOnTimeout("AUTH153_TIMEOUT",8,TimeUnit.SECONDS);
            selected.world().execute(()->{if(!answer.isDone())operation.run();});
        } else Thread.ofVirtual().name("MaRed-owner-permissions").start(operation);
        answer.thenAccept(response -> game.execute(() -> {
                busy = false;
                if (!selected.equals(destination())) return;
                if ("OK".equals(response)) {
                    result = success.get();
                    MaopClient153.retry();
                } else {
                    result = RESULTS.contains(response) ? response : "AUTH153_FAILED";
                    if (selected.world() == null && Set.of("AUTH153_OWNER","AUTH153_OWNER_UPDATE","AUTH153_TIMEOUT").contains(result))
                        consoleCommand = command;
                }
        }));
    }

    @Override public void tick() {
        if (owner && subject != null) {
            boolean selected = !destination().path().isBlank();
            approve.active = selected && !busy;
            if (selectFolder != null) selectFolder.active = !busy;
            grant.active = revoke.active = selected && !busy && !subject.getValue().isBlank();
            fallback.active = fallback.visible = !consoleCommand.isBlank();
        } else if (!owner && copyProof != null) {
            boolean connected = minecraft.player != null && minecraft.getConnection() != null;
            copyProof.active = connected && !MaopClient153.command().isBlank();
            copyId.active = refresh.active = connected;
        }
    }

    private List<Component> status() {
        var lines = new ArrayList<Component>();
        if (!result.isBlank() && (owner || result.equals("copied_short"))) lines.add(tr(result));
        if (owner) {
            if (destination().path().isBlank()) lines.add(tr("no_folder"));
            else lines.add(tr("owner_help"));
        } else if (minecraft.player == null || minecraft.getConnection() == null) {
            lines.add(tr("disconnected"));
        } else {
            String auth = MaopClient153.state(), assigned = MaopClient153.role();
            lines.add(Component.translatable("mared.auth153.state."+auth));
            if (auth.equals("READY") || auth.equals("ONLINE")) {
                lines.add(tr("assigned", tr("role."+assigned)));
                if (assigned.equals("NONE")) lines.add(tr("role_help"));
                else if (!Set.of("WORKSPACE","ADMIN").contains(assigned)) lines.add(tr("workspace_role_help"));
            }
            if (!MaopClient153.command().isBlank()) lines.add(tr("send_help"));
        }
        return lines;
    }

    @Override public void onClose() { open151(previous); }
    @Override public boolean isPauseScreen() { return false; }

    @Override public boolean mouseScrolled(double x,double y,double dx,double dy) {
        if (y < body || y >= bottom()) return super.mouseScrolled(x,y,dx,dy);
        scroll = Math.clamp(scroll + (int)(-dy*22), 0, maxScroll);
        return true;
    }

    private int bottom() { return height - (embedded151() ? 5 : 34); }

    @Override public void render(GuiGraphics graphics,int mx,int my,float dt) {
        header151(graphics,title,left);
        var server = minecraft.getCurrentServer();
        if (owner) {
            var destination = destination();
            String location = destination.world() == null ? destination.path() : tr("world_here").getString();
            int pathWidth = tabs ? (span - 5) / 2 : span;
            graphics.drawString(font, TextUtils.ellipsize(font,location,pathWidth),left,top+6,GenesisEditorVisuals.dim(),false);
            graphics.drawString(font,tr("subject"),left,top+52,GenesisEditorVisuals.dim(),false);
        } else if (server != null) {
            graphics.drawString(font,TextUtils.ellipsize(font,server.ip,span),left,top+5,GenesisEditorVisuals.dim(),false);
        }
        var rows = new ArrayList<net.minecraft.util.FormattedCharSequence>();
        for (var line : status()) rows.addAll(font.split(line, span));
        int bottom = bottom(), step = font.lineHeight + 3;
        maxScroll = Math.max(0, rows.size()*step - Math.max(0,bottom-body));
        scroll = Math.min(scroll,maxScroll);
        if (bottom > body) {
            graphics.enableScissor(EmbeddedClip155.x(left),EmbeddedClip155.y(body),
                    EmbeddedClip155.x(left+span),EmbeddedClip155.y(bottom));
            try {
                int y = body - scroll;
                for (var row : rows) {
                    if (y + step > body && y < bottom)
                        graphics.drawString(font,row,left,y,GenesisEditorVisuals.text(),false);
                    y += step;
                }
            } finally { graphics.disableScissor(); }
        }
        super.render(graphics,mx,my,dt);
    }
}
