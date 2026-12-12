package com.fixmer.mared.technology.workspace.live122;

import com.fixmer.genesis.technology.workspace.live122.WorkspaceAppearance124;
import com.fixmer.genesis.technology.workspace.live122.WorkspaceProfiles152;
import com.fixmer.genesis.technology.workspace.live122.WorkspaceProject126;
import com.fixmer.mared.Mared;
import com.fixmer.mared.gui2.framework.screen.MaredScreen;
import com.fixmer.mared.technology.blockbench.WorkspaceModelClient147;
import com.fixmer.mared.technology.editor.GenesisEditorVisuals;
import com.fixmer.mared.technology.permissions.MaopClient153;
import com.fixmer.mared.technology.server.setup.ServerAccessScreen88;
import com.fixmer.mared.technology.workspace.WorkspaceClient112;
import com.fixmer.mared.technology.workspace.WorkspacePickerScreen112;
import com.fixmer.mared.technology.workspace.WorkspaceScreen112;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.*;
import java.util.function.Consumer;

import static com.fixmer.mared.technology.workspace.WorkspacePickerScreen112.Item;

/** Workspace management. Shared files always open in the standard project editor. */
public class WorkspaceScreen122 extends MaredScreen {
    private enum Section {
        PROJECT("section_project"), MEMBERS("section_members"), HISTORY("section_history"),
        PERSONAL("section_personal"), REMOVE("section_delete"), ADVANCED("section_advanced");
        final String key;
        Section(String key) { this.key = key; }
    }

    private record Room(String id, String name) {}
    private record Source(String id, boolean commands) {}
    private record Seed(Source source, String text, String direction, Map<String,String> models) {}

    private final Screen previous;
    private final Source initialSource;
    private final EnumMap<Section,Button> controls = new EnumMap<>(Section.class);
    private Object connection;
    private WorkspaceClient122 client;
    private WorkspaceClient112 legacy;
    private Map<String,String> selected = Map.of(), profile = Map.of();
    private final WorkspaceSourceLink sourceLink = new WorkspaceSourceLink(this::send, () -> selected);
    private List<Room> projects = List.of();
    private Section requested;
    private boolean listed, diskBusy, createAllowed, colorPending, colorError;
    private int color = 0xffffff, x, contentWidth;
    private String notice = "", lastRole = "";
    private long operation, nextList;
    private Button serverRights;

    public WorkspaceScreen122(Screen previous) {
        this(previous, null);
    }

    public WorkspaceScreen122(Screen previous, String project, boolean commands) {
        this(previous, project == null || project.isBlank() ? null : new Source(project, commands));
    }

    private WorkspaceScreen122(Screen previous, Source source) {
        super(tr("title"));
        this.previous = previous;
        initialSource = source;
        var current = WorkspaceIntegrated132.current132();
        if (current != null && current.connected132()) adopt131(current.context132());
    }

    public static Component tr(String key, Object... args) {
        return Component.translatable("mared.workspace122." + key, args);
    }

    static Component status(String code) {
        return Component.translatableWithFallback("mared.workspace122.status." + code, code);
    }

    @Override protected void init() {
        attachClient();
        controls.clear();
        contentWidth = Math.max(1,Math.min(620,width-24));
        x = (width-contentWidth)/2;
        int footer = Math.max(0,height-28), half = Math.max(1,(contentWidth-5)/2);
        serverRights = button(tr("server_rights"), x, footer, half,
                () -> open151(ServerAccessScreen88.workspace(this)));
        var back = button(tr("back"), x+half+5, footer, contentWidth-half-5, this::onClose);
        setInitialFocus(back);
        if (width < 160 || height < 144) return;
        var sections = List.of(Section.PROJECT,Section.MEMBERS,Section.HISTORY,
                Section.PERSONAL,Section.ADVANCED,Section.REMOVE);
        int columns = width >= 420 || height < 260 ? 2 : 1;
        int rows = (sections.size()+columns-1)/columns;
        int gap = 6, top = 52;
        int size = Math.min(28, Math.max(12,(height-top-36-(rows-1)*gap)/rows));
        int columnWidth = (contentWidth-gap*(columns-1))/columns;
        for (int i=0; i<sections.size(); i++) {
            var section = sections.get(i);
            var item = addRenderableWidget(WorkspaceButton131.builder(tr(section.key),b -> open(section))
                    .bounds(x+i%columns*(columnWidth+gap), top+i/columns*(size+gap),columnWidth,size).build());
            item.setTooltip(Tooltip.create(tr(section.key+".help131")));
            controls.put(section,item);
        }
        updateButtons();
    }

    private Button button(Component label, int x, int y, int width, Runnable action) {
        return addRenderableWidget(WorkspaceButton131.builder(label,b -> action.run())
                .bounds(x,y,Math.max(1,width),20).build());
    }

    private void updateButtons() {
        boolean ready = available() && listed;
        var current = WorkspaceIntegrated132.current132();
        for (var control : controls.entrySet()) {
            boolean personal = control.getKey() == Section.PERSONAL;
            boolean lookup = control.getKey() == Section.PROJECT || control.getKey() == Section.ADVANCED;
            control.getValue().active = ready && (personal || lookup || !selected.isEmpty() || !projects.isEmpty());
        }
        if (current != null && selected.isEmpty() && current.connected132()) adopt131(current.context132());
        if (serverRights != null) serverRights.active = minecraft.getConnection() != null;
    }

    public void startSection131(int section) {
        if (section >= 0 && section < Section.values().length) requested = Section.values()[section];
    }

    public void adopt131(Map<String,String> data) {
        if (!data.containsKey("owner") || !data.containsKey("project")
                || !data.containsKey("store") || !data.containsKey("actor")) return;
        selected = Map.copyOf(data);
        updateProfile(data);
    }

    private void updateProfile(Map<String,String> data) {
        if (!data.containsKey("actor")) return;
        if (!data.containsKey("color152") && Objects.equals(data.get("actor"),profile.get("actor"))) return;
        profile = Map.copyOf(data);
        try {
            UUID actor = UUID.fromString(data.get("actor"));
            color = Integer.parseInt(data.getOrDefault("color152",Integer.toString(WorkspaceProfiles152.fallback(actor))));
        } catch (IllegalArgumentException invalid) {
            color = 0xffffff;
        }
    }

    @Override public void tick() {
        tickClient();
        if (!lastRole.equals(MaopClient153.role())) {
            lastRole = MaopClient153.role();
            listed = false;
            nextList = 0;
        }
        long now = System.nanoTime();
        if ("AUTH153_REQUIRED".equals(notice)) listed = false;
        boolean waitingTrust = "AUTH153_REQUIRED".equals(notice)
                && !Set.of("READY","ONLINE").contains(MaopClient153.state());
        if (!listed && !waitingTrust && available() && (nextList == 0 || now-nextList >= 0)) {
            nextList = now + 1_000_000_000L;
            refreshProjects();
        }
        if (listed && requested != null && available()) {
            var section = requested;
            requested = null;
            open(section);
        }
        updateButtons();
    }

    void attachClient() {
        var current = net.minecraft.client.Minecraft.getInstance().getConnection();
        if (client != null && connection != current) {
            detachClient175();
            client = null;
            selected = profile = Map.of();
            projects = List.of();
            listed = false;
            nextList = 0;
            notice = "";
        }
        if (client == null) {
            connection = current;
            client = new WorkspaceClient122();
        }
        client.attach();
    }

    void detachClient175() {
        operation++;
        diskBusy = false;
        sourceLink.reset();
        if (client != null) client.detach();
        if (legacy != null) legacy.detach();
        legacy = null;
    }

    public void tickClient() {
        attachClient();
        client.tick();
        if (legacy != null) legacy.tick();
    }

    boolean available() {
        return client != null && client.connected() && !client.busy() && !diskBusy && !sourceLink.busy();
    }

    boolean panelAllowed131(String panel) {
        return !selected.isEmpty() && (!selected.containsKey("panels131")
                || Arrays.asList(selected.get("panels131").split(",")).contains(panel));
    }

    String transportState126() { return client == null ? "DISCONNECTED" : client.result(); }

    void send(String operation, Map<String,String> fields, Consumer<Map<String,String>> done) {
        request(operation, selected.getOrDefault("project",""), fields, done);
    }

    private void request(String action, String project, Map<String,String> fields, Consumer<Map<String,String>> done) {
        attachClient();
        Object expected = connection;
        long stamp = operation;
        client.send(WorkspaceClient122.request(action,project,fields),data -> {
            if (expected != connection || stamp != operation) return;
            String result = data.getOrDefault("result","INVALID");
            if ("OK".equals(result) && data.containsKey("revision") && project.equals(data.get("project"))) {
                if (!selected.isEmpty() && project.equals(selected.get("project")) && !sameWorkspace(selected,data)) {
                    result = "STORE_CHANGED";
                } else {
                    adopt131(data);
                }
            }
            notice = "OK".equals(result) ? "" : result;
            done.accept(result.equals(data.get("result")) ? data : Map.of("result",result));
        });
    }

    private static boolean sameWorkspace(Map<String,String> current, Map<String,String> incoming) {
        return Set.of("project","store","actor").stream().allMatch(key -> Objects.equals(current.get(key),incoming.get(key)));
    }

    private void refreshProjects() {
        request("LIST","",Map.of(),data -> {
            if (!"OK".equals(data.get("result"))) return;
            createAllowed = Boolean.parseBoolean(data.get("canCreate"));
            projects = data.getOrDefault("projects","").lines().map(row -> row.split("\\|",2)).filter(row -> row.length==2)
                    .map(row -> new Room(row[0],row[1])).sorted(Comparator.comparing(Room::name,String.CASE_INSENSITIVE_ORDER)
                            .thenComparing(Room::id)).toList();
            listed = true;
            updateProfile(data);
        });
    }

    private void open(Section section) {
        if (!available()) return;
        switch (section) {
            case PROJECT -> projectMenu();
            case PERSONAL -> minecraft.setScreen(new WorkspaceColor124(this,color,this::saveAppearance));
            case ADVANCED -> advanced();
            case MEMBERS, HISTORY, REMOVE -> withProject(section);
        }
    }

    private void withProject(Section section) {
        if (selected.isEmpty()) {
            chooseProjects(section);
            return;
        }
        request("VIEW",selected.get("project"),Map.of(),data -> {
            if (!"OK".equals(data.get("result"))) {
                if (!"DENIED".equals(data.get("result"))) return;
                selected = Map.of();
                chooseProjects(section);
                return;
            }
            switch (section) {
                case MEMBERS -> openPanel("MEMBERS",new WorkspaceMembers122(this,data));
                case HISTORY -> openPanel("HISTORY",new WorkspaceHistory131(this,data));
                case REMOVE -> remove();
                default -> enter(data);
            }
        });
    }

    private void openPanel(String panel, Screen screen) {
        if (panelAllowed131(panel)) minecraft.setScreen(screen);
        else notice = "DENIED";
    }

    private void projectMenu() {
        var items = new ArrayList<Item>();
        if (initialSource != null && createAllowed)
            items.add(item(tr("share_current",initialSource.id()),() -> share(initialSource)));
        if (!selected.isEmpty()) items.add(item(tr("resume_project",selected.get("title")),() -> withProject(Section.PROJECT)));
        items.add(item(tr("projects"),() -> chooseProjects(Section.PROJECT)));
        if (createAllowed) items.add(item(tr("share_script"),this::localProjects));
        items.add(item(tr("inbox131"),WorkspaceSocial131::openInbox));
        items.add(item(tr("request_join131"),this::discover));
        choose(tr("section_project"),items);
    }

    private void chooseProjects(Section section) {
        var choices = projects.stream().map(room -> new Item(room.name(),() ->
                request("VIEW",room.id(),Map.of(),data -> {
                    if (!"OK".equals(data.get("result"))) return;
                    switch (section) {
                        case PROJECT -> enter(data);
                        case HISTORY -> openPanel("HISTORY",new WorkspaceHistory131(this,data));
                        case MEMBERS -> openPanel("MEMBERS",new WorkspaceMembers122(this,data));
                        case REMOVE -> remove();
                        default -> advanced();
                    }
                }))).toList();
        if (choices.isEmpty()) notice = "NO_WORKSPACE131";
        else choose(tr("projects"),choices);
    }

    private void discover() {
        request("DISCOVER131","",Map.of(),data -> {
            if (!"OK".equals(data.get("result"))) return;
            var projects = data.getOrDefault("discover131","").lines().map(line -> line.split("\\|",3))
                    .filter(row -> row.length==3).map(row -> new Item(row[1]+" · "+row[2],() ->
                            request("REQUEST_JOIN131",row[0],Map.of(),answer -> {
                                if ("OK".equals(answer.get("result"))) notice = "REQUEST_SENT";
                            }))).toList();
            if (projects.isEmpty()) notice = "NO_DISCOVERABLE_WORKSPACES";
            else choose(tr("request_join131"),projects);
        });
    }

    private void localProjects() {
        disk(() -> {
            var sources = new ArrayList<Source>();
            WorkspaceSourceLink.local(false).projects().forEach(p -> sources.add(new Source(p.id(),false)));
            WorkspaceSourceLink.local(true).projects().forEach(p -> sources.add(new Source(p.id(),true)));
            return List.copyOf(sources);
        },sources -> {
            if (sources.isEmpty()) notice = "SOURCE_EMPTY";
            else choose(tr("share_script"),sources.stream().map(source -> new Item(
                    tr(source.commands() ? "commands_project" : "scripts_project",source.id()).getString(),
                    () -> share(source))).toList());
        });
    }

    private void share(Source source) {
        var current = WorkspaceIntegrated132.current132();
        if (current != null && !current.settled132()) {
            notice = "SYNCING130";
            return;
        }
        confirm("share_script",tr("share_existing_confirm",source.id()),() -> disk(() -> {
            var local = WorkspaceSourceLink.local(source.commands());
            return new Seed(source, WorkspaceProject126.pack(local.snapshot(source.id())),
                    source.commands() ? "maps" : local.direction147(source.id()),local.models147(source.id()));
        },this::create));
    }

    private void create(Seed seed) {
        request(seed.source().commands() ? "CREATE_COMMAND133" : "CREATE_SCRIPT","",Map.of(
                "source",seed.source().id(),"data",seed.text(),"direction147",seed.direction()),data -> {
            if (!"OK".equals(data.get("result"))) return;
            adopt131(data);
            listed = false;
            // Reopening an existing binding keeps its server baseline.
            disk(() -> {
                var local = WorkspaceSourceLink.local(seed.source().commands());
                UUID actor = UUID.fromString(data.get("actor")), room = UUID.fromString(data.get("project"));
                if (!local.bound(actor,data.get("store"),room)
                        && !com.fixmer.genesis.technology.workspace.collaboration121.WorkspaceRelease121
                        .sha(seed.text().getBytes(java.nio.charset.StandardCharsets.UTF_8)).equals(data.get("scriptHash129"))) {
                    return false;
                }
                WorkspaceSourceLink.bind(data,seed.source().id(),seed.text());
                return true;
            },bound -> {
                if (!bound || seed.models().isEmpty()) {
                    enter(data);
                    return;
                }
                var uploader = new WorkspaceModelClient147(data,ignored -> {});
                diskBusy = true;
                long stamp = operation;
                uploader.seed(seed.models()).whenComplete((ignored,problem) -> {
                    uploader.close();
                    if (stamp != operation) return;
                    diskBusy = false;
                    if (problem != null) {
                        notice = "MODEL_SYNC147";
                        Mared.LOGGER.warn("Workspace model import did not complete",problem);
                        return;
                    }
                    request("VIEW",data.get("project"),Map.of(),fresh -> {
                        if ("OK".equals(fresh.get("result"))) enter(fresh);
                    });
                });
            });
        });
    }

    private <T> void disk(java.util.concurrent.Callable<T> work, Consumer<T> done) {
        diskBusy = true;
        long stamp = operation;
        WorkspaceSourceLink.onDisk(work).whenComplete((value,problem) ->
                net.minecraft.client.Minecraft.getInstance().execute(() -> {
                    if (stamp != operation) return;
                    diskBusy = false;
                    if (problem != null) {
                        notice = "SOURCE_ERROR";
                        WorkspaceDiagnostics133.report(problem instanceof Exception e ? e : new Exception(problem));
                    } else {
                        done.accept(value);
                    }
                }));
    }

    void openAt126(String file, int line) {
        if (enter(selected)) WorkspaceIntegrated132.openAt132(file,line);
    }

    private boolean enter(Map<String,String> context) {
        return !context.isEmpty() && WorkspaceIntegrated132.tryEnter135(context,this);
    }

    private void advanced() {
        var choices = new ArrayList<Item>();
        choices.add(item(tr("legacy"),this::legacy));
        choices.add(item(tr("error_details133"),() -> minecraft.setScreen(new WorkspaceDiagnostics133(this,sourceLink.detail()))));
        if (!selected.isEmpty()) {
            if (panelAllowed131("RELEASES") && !"COMMANDS".equals(selected.get("mode133"))) {
                choices.add(item(tr("review"),() -> send("VIEW",Map.of(),data -> {
                    if ("OK".equals(data.get("result"))) minecraft.setScreen(new WorkspaceReview122(this,data));
                })));
            }
            if (panelAllowed131("CODE")) choices.add(item(tr("tools126"),
                    () -> minecraft.setScreen(new WorkspaceTools126(this,selected))));
            if (isOwner()) choices.add(item(tr("sync_source"),() -> syncSource(() -> notice="SOURCE_SYNCED",() -> notice="SOURCE_ERROR")));
            if (activeSession() != null) choices.add(item(tr("leave_keep_draft"),this::leave));
        }
        choose(tr("section_advanced"),choices);
    }

    private WorkspaceEditorSession activeSession() {
        var current = WorkspaceIntegrated132.current132();
        return current != null && sameWorkspace(selected,current.context132()) ? current : null;
    }

    boolean readyForStructuralEdit() {
        var active = activeSession();
        return available() && (active==null || active.settled132());
    }

    private void syncSource(Runnable done, Runnable fail) {
        var active = activeSession();
        if (active == null) sourceLink.sync(done,fail);
        else active.syncSource(done,fail);
    }

    private void leave() {
        var active = activeSession();
        if (active == null) return;
        confirm("leave_keep_draft",tr("leave_keep_draft_confirm"),() -> {
            diskBusy = true;
            long stamp = operation;
            active.saveBeforeLeaving().whenComplete((ignored,problem) -> minecraft.execute(() -> {
                if (stamp != operation) return;
                diskBusy = false;
                if (problem != null) {
                    notice = "CACHE_ERROR";
                    return;
                }
                if (active == WorkspaceIntegrated132.current132()) WorkspaceIntegrated132.leave132();
                notice = "LEFT_WORKSPACE";
            }));
        });
    }

    private boolean isOwner() {
        return "OWNER".equals(selected.get("role"));
    }

    private void remove() {
        if (!isOwner()) {
            notice = "DENIED";
            return;
        }
        var active = activeSession();
        if (active != null && !active.settled132()) {
            notice = "SYNCING130";
            return;
        }
        var reviewed = selected;
        Runnable remove = () -> removeSelected(reviewed);
        confirm("remove_workspace",tr("remove_workspace_confirm"),() ->
                syncSource(remove,() -> confirm("remove_workspace",tr("remove_unsynced"),remove)));
    }

    private void removeSelected(Map<String,String> reviewed) {
        if (!sameWorkspace(selected,reviewed)) {
            notice = "STORE_CHANGED";
            return;
        }
        send("REMOVE_WORKSPACE",Map.of("rev",reviewed.get("revision")),answer -> {
            if (!"OK".equals(answer.get("result"))) return;
            if (activeSession()!=null) WorkspaceIntegrated132.leave132();
            selected = Map.of();
            listed = false;
            notice = "WORKSPACE_REMOVED";
        });
    }

    private void legacy() {
        legacy = new WorkspaceClient112();
        legacy.attach();
        if (!legacy.connected()) {
            legacy.detach();
            legacy = null;
            notice = "UNAVAILABLE";
            return;
        }
        legacy.send(WorkspaceClient112.request("LIST","","","","",0,0,"","",""),data -> {
            legacy.detach();
            legacy = null;
            var entries = new ArrayList<Item>();
            entries.add(item(tr("legacy_open"),() -> minecraft.setScreen(new WorkspaceScreen112(this))));
            for (String row : data.getOrDefault("projects","").lines().toList()) {
                var fields = row.split("\\|",3);
                if (fields.length == 3 && fields[1].equals("OWNER")) entries.add(item(tr("migrate",fields[2]),() ->
                        confirm("migrate_title",tr("confirm"),() -> request("IMPORT",fields[0],Map.of(),answer -> {
                            if ("OK".equals(answer.get("result"))) { listed=false; enter(answer); }
                        }))));
            }
            choose(tr("legacy"),entries);
        });
    }

    private void saveAppearance(int rgb) {
        if (colorPending || !profile.containsKey("actor")) return;
        colorPending = true;
        colorError = false;
        UUID actor = UUID.fromString(profile.get("actor"));
        if ("true".equals(profile.get("appearance152"))) {
            request("APPEARANCE152","",Map.of("color",Integer.toString(rgb)),data -> {
                colorPending = false;
                if (!"OK".equals(data.get("result"))) {
                    colorError = true;
                    return;
                }
                updateProfile(data);
                var current = WorkspaceIntegrated132.current132();
                if (current != null) current.updateColor(data);
                if (minecraft.screen instanceof WorkspaceColor124) backFromPersonal131();
            });
        } else {
            long stamp = operation;
            WorkspaceSourceLink.onDisk(() -> {
                new WorkspaceAppearance124(minecraft.gameDirectory.toPath().resolve("config/mared/workspace-colors124"))
                        .save(actor,rgb);
                return null;
            }).whenComplete((ignored,problem) -> minecraft.execute(() -> {
                if (stamp != operation) return;
                colorPending = false;
                colorError = problem != null;
                if (problem == null) {
                    color = rgb;
                    var current = WorkspaceIntegrated132.current132();
                    if (current != null) {
                        var appearance = new HashMap<>(current.context132());
                        appearance.put("color152",Integer.toString(rgb));
                        current.updateColor(appearance);
                    }
                    if (minecraft.screen instanceof WorkspaceColor124) backFromPersonal131();
                }
            }));
        }
    }

    boolean colorSaving152() { return colorPending; }
    boolean colorError152() { return colorError; }

    void backFromPersonal131() {
        if (!colorPending) minecraft.setScreen(this);
    }

    private void confirm(String key, Component message, Runnable action) {
        minecraft.setScreen(new ConfirmScreen(yes -> {
            minecraft.setScreen(this);
            if (yes) action.run();
        },tr(key),message));
    }

    private static Item item(Component label, Runnable choose) {
        return new Item(label.getString(),choose);
    }

    private void choose(Component title, List<Item> items) {
        minecraft.setScreen(new WorkspacePickerScreen112(this,title,items,this::tickClient));
    }

    @Override public void onClose() {
        detachClient175();
        minecraft.setScreen(previous);
    }

    @Override public boolean isPauseScreen() { return false; }

    @Override public void render(GuiGraphics g, int mouseX, int mouseY, float delta) {
        header151(g,title,x);
        Component room = selected.isEmpty()
                ? tr("choose_or_share")
                : Component.literal(selected.getOrDefault("title","")).append(" · ").append(tr("role."+selected.get("role")));
        g.drawString(font,font.plainSubstrByWidth(room.getString(),contentWidth),x,38,GenesisEditorVisuals.dim(),false);
        String current = !client.connected() ? "DISCONNECTED" : diskBusy || sourceLink.busy() ? "WAITING" : notice;
        if (current.isBlank() && listed && !createAllowed && projects.isEmpty()) current = "SERVER_ROLE";
        if (!current.isBlank() && height >= 144)
            g.drawString(font,font.plainSubstrByWidth(status(current).getString(),contentWidth),
                    x,Math.max(0,height-42),GenesisEditorVisuals.dim(),false);
        super.render(g,mouseX,mouseY,delta);
    }
}
