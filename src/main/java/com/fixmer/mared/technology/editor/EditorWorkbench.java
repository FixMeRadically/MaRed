package com.fixmer.mared.technology.editor;

import com.fixmer.genesis.technology.editor.EditorLayout;
import com.fixmer.genesis.technology.editor.EditorLayout.Rect;
import com.fixmer.genesis.technology.editor.WorkbenchLayout;
import com.fixmer.genesis.technology.editor.NavigationHistory;
import com.fixmer.genesis.technology.editor.WorkbenchTheme;
import com.fixmer.genesis.technology.editor.WorkbenchTheme.Role;
import com.fixmer.mared.technology.scripts.ScriptHelpBrowser;
import com.fixmer.mared.gui2.launcher.MaredScreenManager;
import com.fixmer.mared.MaredSettings;
import com.fixmer.mared.MaredLang;
import com.fixmer.mared.gui2.framework.core.*;
import com.fixmer.mared.gui2.navigation.SpaceId;
import com.fixmer.mared.gui2.runtime.RuntimeProvider;
import com.fixmer.mared.gui2.framework.overlay.ContextMenuEntry;
import com.fixmer.mared.gui2.framework.overlay.ContextMenuOverlay;
import com.fixmer.mared.gui2.studio.StudioSession;
import com.fixmer.mared.gui2.studio.action.StudioActions;
import com.fixmer.mared.gui2.studio.panels.workspace.WorkspaceComponent;
import net.minecraft.client.gui.GuiGraphics;
import org.lwjgl.glfw.GLFW;
import java.util.*;
import com.fixmer.genesis.technology.creation.CreationCatalog145;
import com.fixmer.genesis.technology.creation.CreationCatalog145.Direction;
import com.fixmer.genesis.technology.creation.CreationCatalog145.Section;
import com.fixmer.genesis.technology.creation.CreationCatalog145.Tool;
import static com.fixmer.mared.technology.editor.GenesisEditorVisuals.*;

/** Session-owned Logic workbench. Adapts existing document/actions without copying their storage or save logic. */
public final class EditorWorkbench implements Disposable {
    private record Button(Rect bounds,String label,String hint,Runnable action,boolean floating) {}
    private static final String[] TABS={"Commands","Scripts","Events / Triggers","Blueprint","Behavior / States","Variables / Data","Network","Sandbox"};
    private final StudioSession session;
    public WorkbenchPreferences preferences152(){return prefs;}
    private final WorkbenchPreferences prefs=WorkbenchPreferences.load();
    private final CommandHelpBrowser help;
    private final com.fixmer.mared.technology.scripts.ScriptProjectEditor scripts;
    private final com.fixmer.mared.technology.scripts.ScriptProjectEditor commands;
    private Direction direction145;
    private Section section145;
    private record Location(Direction direction, String section) {}
    private final NavigationHistory<Location> history = new NavigationHistory<>(32);
    private WorkbenchLayout.Rows sectionRows;
    private boolean revealSection;
    private String chromeFocus;
    private record Control(String id, Runnable action) {}
    private final List<Control> controls = new ArrayList<>();

    private boolean serverTool145(){return section145!=null&&(section145.tool()==Tool.SERVER||section145.tool()==Tool.SUPERVISOR||section145.tool()==Tool.SERVER_TOOLS);}
    private boolean documentArea() { return nativeEditor133() || legacyCommands133; }
    public void enterDirection145(Direction direction) {
        Objects.requireNonNull(direction);
        if (direction145 != direction)
            navigate(new Location(direction, prefs.creationSections145.get(direction.id())), true);
    }
    public void openServer() { navigate(new Location(Direction.SERVERS, "server"), true); }
    private void selectSection145(Section section) { navigate(new Location(direction145, section.id()), true); }

    private void navigate(Location location, boolean visit) {
        if (location == null) return;
        if (direction145 != location.direction()) railScroll = 0;
        direction145 = location.direction();
        var section = CreationCatalog145.section(direction145, location.section());
        if (!section.equals(section145)) development151.close();
        section145 = section;
        prefs.creationDirection145 = direction145.id();
        prefs.creationSections145.put(direction145.id(), section.id());
        if (visit) history.visit(new Location(direction145, section.id()));
        revealSection = true;
        GenesisEditorVisuals.colors152(prefs, direction145);
        selected=section.tool()==Tool.COMMANDS||section.tool()==Tool.EXTENSIONS&&direction145==Direction.MAPS&&selected==0?0:1;
        prefs.selectedTab=selected;prefs.sourceTab133=selected;commandContext133=selected==0;
        legacyCommands133=false;showSharedProject=showLinks=showProjectSearch=false;pluginPanelId=null;settings=false;
        sourceEditor().setReadOnly(false);sourceEditor().context145(direction145,section);
        session.actionContext().setCommandsActive(false);clearFocus();
    }

    private String directionTitle145(){return MaredLang.get(direction145.key());}
    private String sectionTitle145(){return MaredLang.get(section145.key());}
    private void chooseCollection(Rect anchor) {
        var entries = new ArrayList<ContextMenuEntry>();
        for (Direction direction : Direction.values()) {
            String mark = direction == direction145 ? "✓ " : "";
            entries.add(ContextMenuEntry.of(mark + MaredLang.get(direction.key()), () -> enterDirection145(direction)));
        }
        menu(anchor, entries);
    }

    private void menu(Rect anchor, List<ContextMenuEntry> entries) {
        session.overlayManager().push(new ContextMenuOverlay(anchor.x(), anchor.bottom() + 2, entries).category(accent()));
    }

    public boolean canMirrorModel147(String id,String file){return !scripts.modelDraft147(id,file)&&!commands.modelDraft147(id,file);}
    private void showLinks147(boolean ai){selectSection145(CreationCatalog145.section(direction145,"tools147"));showLinks=true;links.setAi(ai);clearFocus();}
    private void codeSection147(){selectSection145(CreationCatalog145.section(direction145,direction145==Direction.MAPS&&selected==0?"commands":"scripts"));}
    private java.util.List<com.fixmer.mared.gui2.framework.overlay.ContextMenuEntry> toolEntries151(int x,int y){
        var entries=new ArrayList<com.fixmer.mared.gui2.framework.overlay.ContextMenuEntry>();
        var runtime = RuntimeProvider.peek();
        if (runtime != null) {
            entries.add(ContextMenuEntry.of(MaredLang.get("mared.world.title"), () -> runtime.navigation().open(SpaceId.WORLD)));
        }
        var preview = com.fixmer.mared.technology.world.WorldPreviewLauncher.latest();
        if (preview != null) {
            entries.add(ContextMenuEntry.of(MaredLang.get("mared.world.preview.latest"), () -> MaredScreenManager.openWorldPreview(preview)));
        }
        entries.add(com.fixmer.mared.gui2.framework.overlay.ContextMenuEntry.of(MaredLang.get("mared.tools147.code"),()->{codeSection147();sourceEditor().codeToolsMenu(x,y);}));
        entries.add(com.fixmer.mared.gui2.framework.overlay.ContextMenuEntry.of(MaredLang.get("mared.tools147.search"),()->{codeSection147();sourceEditor().searchProjectText();}));
        entries.add(com.fixmer.mared.gui2.framework.overlay.ContextMenuEntry.of(MaredLang.get("mared.tools147.snippets"),()->{codeSection147();sourceEditor().snippetsMenu(x,y);}));
        entries.add(com.fixmer.mared.gui2.framework.overlay.ContextMenuEntry.of(MaredLang.get("mared.tools147.links"),()->showLinks147(false)));
        entries.add(com.fixmer.mared.gui2.framework.overlay.ContextMenuEntry.of(MaredLang.get("mared.tools147.ai"),()->showLinks147(true)));
        entries.add(com.fixmer.mared.gui2.framework.overlay.ContextMenuEntry.of(MaredLang.get("mared.tools147.palette"),()->{codeSection147();session.executeAction(StudioActions.VIEW_COMMAND_PALETTE);}));
        entries.add(com.fixmer.mared.gui2.framework.overlay.ContextMenuEntry.of(MaredLang.get("mared.tools147.workflow"),sourceEditor()::showWorkflow));
        entries.add(com.fixmer.mared.gui2.framework.overlay.ContextMenuEntry.of(MaredLang.get("mared.tools147.export"),sourceEditor()::exportJava));
        entries.add(com.fixmer.mared.gui2.framework.overlay.ContextMenuEntry.of(MaredLang.get("mared.tools147.seed_models"),sourceEditor()::seedModels147));
        for(var extension:session.controller().extensionPanels())entries.add(com.fixmer.mared.gui2.framework.overlay.ContextMenuEntry.of(extension.id(),()->{selectSection145(CreationCatalog145.section(direction145,"tools147"));pluginPanelId=extension.id();clearFocus();}));
        entries.add(com.fixmer.mared.gui2.framework.overlay.ContextMenuEntry.of(wt("editor_settings"),this::openAllSettings));
        return java.util.List.copyOf(entries);
    }
    private void toolsMenu147(int x,int y){session.overlayManager().push(new com.fixmer.mared.gui2.framework.overlay.ContextMenuOverlay(x,y,toolEntries151(x,y)).category(accent()));}
    private boolean toolCatalog147(){return section145!=null&&section145.tool()==Tool.EXTENSIONS&&!showLinks&&pluginPanelId==null&&!showProjectSearch;}
    private int toolsScroll151,toolsMax151;
    private void renderTools147(MaredRenderContext ctx,Rect area){
        face(ctx.graphics(),area,panel(),prefs.depth);int x=area.x()+12,y=area.y()+12,w=Math.max(1,area.width()-24);
        var entries=toolEntries151(x,y);toolsMax151=Math.max(0,entries.size()*26-Math.max(0,area.height()-24));toolsScroll151=Math.max(0,Math.min(toolsScroll151,toolsMax151));
        for(int i=0;i<entries.size();i++){var entry=entries.get(i);int yy=y+i*26-toolsScroll151;
            if(yy<area.y()+2||yy+22>area.bottom()-2)continue;
            button(ctx,new Rect(x,yy,w,22),entry.label(),entry.label(),entry.action());
        }
    }
    private boolean modelTool146(){return direction145!=Direction.MODS&&section145!=null&&(section145.id().equals("models")||section145.id().equals("animations"));}
    private void renderBlockbench146(MaredRenderContext ctx,Rect area){
        face(ctx.graphics(),area,panel(),prefs.depth);int x=area.x()+12,y=area.y()+12,w=Math.max(1,area.width()-24);
        ctx.graphics().drawString(ctx.font(),sectionTitle145()+" · Blockbench",x,y,text(),false);y+=22;
        for(String line:com.fixmer.mared.gui2.framework.render.TextUtils.wrapLinesCached(ctx.font(),MaredLang.get("mared.blockbench146.description"),w)){
            if(y>area.bottom()-86)break;ctx.graphics().drawString(ctx.font(),line,x,y,dim(),false);y+=12;
        }
        if(area.height()>100){
            y=Math.min(y+12,area.bottom()-66);
            var mode = section145.id().equals("animations") ? com.fixmer.mared.technology.blockbench.BlockbenchMode.ANIMATE
                : com.fixmer.mared.technology.blockbench.BlockbenchMode.EDIT;
            button(ctx,new Rect(x,y,Math.min(280,w),22),MaredLang.get("mared.blockbench146.create"),"Blockbench",()->{suspended();sourceEditor().openBlockbench(true, mode);});
            button(ctx,new Rect(x,y+28,Math.min(280,w),22),MaredLang.get("mared.blockbench.mode." + mode.id()),"Blockbench",()->{suspended();sourceEditor().openBlockbench(false, mode);});
        }
    }
    private final DevelopmentPane151 development151=new DevelopmentPane151();
    private void renderServer145(MaredRenderContext ctx,Rect area){
        development151.select(section145.id());renderComponent(development151,area,ctx);
    }
    private boolean commandReference133,commandContext133,legacyCommands133;
    private boolean nativeEditor133(){return (selected<=1||showSharedProject)&&!legacyCommands133&&!serverTool145()&&!modelTool146()&&!toolCatalog147();}
    private com.fixmer.mared.technology.scripts.ScriptProjectEditor sourceEditor(){return selected==0||selected>1&&commandContext133?commands:scripts;}
    private MaredComponent handbook(){
        return selected==0&&commandReference133?help:
                nativeEditor133()||legacyCommands133?sourceEditor().guide():scripts.guide();
    }
    private MaredComponent focusBeforeHelp;
    private final ScriptLinksPanel links;
    private boolean showLinks;
    private boolean showProjectSearch,showSharedProject;
    private final ProjectSearchPanel projectSearch;
    private final com.fixmer.mared.gui2.studio.events.SubscriptionGroup searchSubscriptions=new com.fixmer.mared.gui2.studio.events.SubscriptionGroup();
    private final List<Button> buttons=new ArrayList<>();
    private EditorLayout.Frame frame;
    private Rect helpWindow;
    private double dragMouseX,dragMouseY;
    private Rect dragWindow;
    private int width,height,selected,railScroll,drag,settingsScroll;
    private boolean settings,buildingHelpWindow;
    private double phase;
    private MaredComponent captured;
    private String pluginPanelId;
    private com.fixmer.mared.gui2.docking.DockPanel pluginPanel(){return session.controller().extensionPanels().stream().filter(p->p.id().equals(pluginPanelId)).findFirst().orElse(null);}
    private void nextPluginPanel(){showSharedProject=false;sourceEditor().setReadOnly(false);var panels=session.controller().extensionPanels();int current=-1;for(int i=0;i<panels.size();i++)if(panels.get(i).id().equals(pluginPanelId))current=i;pluginPanelId=current+1<panels.size()?panels.get(current+1).id():null;showLinks=false;showProjectSearch=false;if(selected==4){selected=1;prefs.selectedTab=1;}clearFocus();}
    public EditorWorkbench(StudioSession session){
        this.session=session;session.focusManager().attachTo(development151);
        selected=prefs.selectedTab;commandContext133=selected<=1?selected==0:prefs.sourceTab133==0;showSharedProject=selected>=2;
        var controller=session.controller();
        controller.workspacePanel().workspaceComponent().setSpanResolver(com.fixmer.mared.gui2.framework.components.editor.MaredScriptSpanResolver.INSTANCE);
        controller.explorerPanel().explorerComponent().setFilesOnly(true);
        controller.consolePanel().consoleComponent().logPanel().setCompact(true);
        help=new CommandHelpBrowser(controller.bus(),controller.inspectorPanel().inspectorComponent());
        session.focusManager().attachTo(help);
        links=new ScriptLinksPanel(controller.bus(),()->{enterDirection145(Direction.MAPS);selectSection145(CreationCatalog145.section(Direction.MAPS,"commands"));legacyCommands133=true;session.actionContext().setCommandsActive(true);clearFocus();});
        links.setAi(selected==4);session.focusManager().attachTo(links);
        projectSearch=new ProjectSearchPanel(hit->workspace().openSearchHit(hit),this::closeProjectSearch);
        session.focusManager().attachTo(projectSearch);
        searchSubscriptions.add(controller.bus().subscribe(com.fixmer.mared.gui2.studio.events.StudioEvents.RequestProjectSearchEvent.class,event->openProjectSearch()));
        scripts=new com.fixmer.mared.technology.scripts.ScriptProjectEditor(session.overlayManager(),session.actionContext()::log);
        commands=new com.fixmer.mared.technology.scripts.ScriptProjectEditor(session.overlayManager(),session.actionContext()::log,true);commands.preferences(prefs);session.focusManager().attachTo(commands);session.focusManager().attachTo(commands.filesPane());session.focusManager().attachTo(commands.guide());session.focusManager().attachTo(commands.logsPane());
        scripts.quickActions(()->session.executeAction(StudioActions.VIEW_COMMAND_PALETTE));
        commands.quickActions(()->session.executeAction(StudioActions.VIEW_COMMAND_PALETTE));
        scripts.fileOpened147(()->{if(toolCatalog147())codeSection147();});commands.fileOpened147(()->{if(toolCatalog147())codeSection147();});
        scripts.preferences(prefs);session.focusManager().attachTo(scripts);session.focusManager().attachTo(scripts.filesPane());session.focusManager().attachTo(scripts.guide());session.focusManager().attachTo(scripts.logsPane());
        session.actions().register(new com.fixmer.mared.gui2.studio.action.EditorAction("genesis:scripts.new_project","mared.scripts.new_project","",ctx->!ctx.commandsActive()&&!serverTool145()&&!modelTool146()&&!toolCatalog147()&&!sourceEditor().readOnly(),ctx->sourceEditor().newProject()));
        session.actions().register(new com.fixmer.mared.gui2.studio.action.EditorAction("genesis:scripts.next_diagnostic","mared.scripts.next_diagnostic","F8",ctx->!ctx.commandsActive()&&!serverTool145()&&!modelTool146()&&!toolCatalog147()&&sourceEditor().hasBuildReport(),ctx->sourceEditor().nextDiagnostic(false)));
        session.actions().register(new com.fixmer.mared.gui2.studio.action.EditorAction("genesis:scripts.previous_diagnostic","mared.scripts.previous_diagnostic","Shift+F8",ctx->!ctx.commandsActive()&&!serverTool145()&&!modelTool146()&&!toolCatalog147()&&sourceEditor().hasBuildReport(),ctx->sourceEditor().nextDiagnostic(true)));
        session.actions().register(new com.fixmer.mared.gui2.studio.action.EditorAction("genesis:scripts.new_file","mared.scripts.new_file","Ctrl+N",ctx->!ctx.commandsActive()&&!serverTool145()&&!modelTool146()&&!toolCatalog147()&&!sourceEditor().readOnly(),ctx->sourceEditor().newFile()).inScope(com.fixmer.mared.gui2.studio.action.EditorAction.Scope.SCRIPTS));
        session.actions().register(new com.fixmer.mared.gui2.studio.action.EditorAction("genesis:scripts.save","mared.scripts.save","Ctrl+S",ctx->!ctx.commandsActive()&&!serverTool145()&&!modelTool146()&&!toolCatalog147()&&!sourceEditor().readOnly(),ctx->sourceEditor().save()).inScope(com.fixmer.mared.gui2.studio.action.EditorAction.Scope.SCRIPTS));
        session.actions().register(new com.fixmer.mared.gui2.studio.action.EditorAction("genesis:scripts.close","mared.scripts.close","",ctx->!ctx.commandsActive()&&!serverTool145()&&!modelTool146()&&!toolCatalog147()&&!sourceEditor().readOnly(),ctx->sourceEditor().closeDocument()));
        session.actions().register(new com.fixmer.mared.gui2.studio.action.EditorAction("genesis:scripts.run_java","mared.scripts.launch_primary","Ctrl+R",ctx->!ctx.commandsActive()&&!serverTool145()&&!modelTool146()&&!toolCatalog147()&&!sourceEditor().readOnly()&&sourceEditor().canLaunchPrimary(),ctx->{if(prefs.scriptsAutoOpenLogs)prefs.logsOpen=true;sourceEditor().launchPrimary();}).inScope(com.fixmer.mared.gui2.studio.action.EditorAction.Scope.SCRIPTS));
        session.actions().register(new com.fixmer.mared.gui2.studio.action.EditorAction("genesis:scripts.stop_java","mared.scripts.stop_java","Ctrl+Shift+R",ctx->!ctx.commandsActive()&&!serverTool145()&&!modelTool146()&&!toolCatalog147()&&!sourceEditor().readOnly()&&sourceEditor().canStopPrimary(),ctx->sourceEditor().stopPrimary()).inScope(com.fixmer.mared.gui2.studio.action.EditorAction.Scope.SCRIPTS));
        session.actions().register(new com.fixmer.mared.gui2.studio.action.EditorAction("genesis:scripts.entry_point","mared.scripts.entry_point","",ctx->!ctx.commandsActive()&&!serverTool145()&&!modelTool146()&&!toolCatalog147()&&!sourceEditor().readOnly()&&sourceEditor().canRunJava(),ctx->sourceEditor().configureEntryPoint()));
        session.actions().register(new com.fixmer.mared.gui2.studio.action.EditorAction("genesis:scripts.copy_output","mared.scripts.copy_output","Ctrl+Shift+L",ctx->!ctx.commandsActive()&&!serverTool145()&&!modelTool146()&&!toolCatalog147()&&!sourceEditor().readOnly()&&sourceEditor().hasRunOutput(),ctx->sourceEditor().copyRunOutput()));
        session.actions().register(new com.fixmer.mared.gui2.studio.action.EditorAction("genesis:scripts.libraries_path","mared.scripts.libraries_path","",ctx->!ctx.commandsActive()&&!serverTool145()&&!modelTool146()&&!toolCatalog147()&&!sourceEditor().readOnly()&&sourceEditor().canUseLocalJavaInputs(),ctx->sourceEditor().copyLibrariesPath()));
        session.actions().register(new com.fixmer.mared.gui2.studio.action.EditorAction("genesis:scripts.resources_path","mared.scripts.resources_path","",ctx->!ctx.commandsActive()&&!serverTool145()&&!modelTool146()&&!toolCatalog147()&&!sourceEditor().readOnly()&&sourceEditor().canUseLocalJavaInputs(),ctx->sourceEditor().copyResourcesPath()));
        session.actions().register(new com.fixmer.mared.gui2.studio.action.EditorAction("genesis:scripts.export_java","mared.scripts.export_java","",ctx->!ctx.commandsActive()&&!serverTool145()&&!modelTool146()&&!toolCatalog147()&&!sourceEditor().readOnly()&&sourceEditor().canExportJava(),ctx->sourceEditor().exportJava()));
        session.actions().register(new com.fixmer.mared.gui2.studio.action.EditorAction("genesis:scripts.init_gradle","mared.scripts.gradle_init","",ctx->!ctx.commandsActive()&&!serverTool145()&&!modelTool146()&&!toolCatalog147()&&!sourceEditor().readOnly()&&sourceEditor().canConfigureGradle(),ctx->sourceEditor().initializeGradle()));
        session.actions().register(new com.fixmer.mared.gui2.studio.action.EditorAction("genesis:scripts.jdk_home","mared.scripts.jdk_home","",ctx->!ctx.commandsActive()&&!serverTool145()&&!modelTool146()&&!toolCatalog147()&&!sourceEditor().readOnly()&&sourceEditor().canConfigureBuildTools(),ctx->sourceEditor().configureBuildTool("java_home")));
        session.actions().register(new com.fixmer.mared.gui2.studio.action.EditorAction("genesis:scripts.wrapper_jar","mared.scripts.wrapper_jar","",ctx->!ctx.commandsActive()&&!serverTool145()&&!modelTool146()&&!toolCatalog147()&&!sourceEditor().readOnly()&&sourceEditor().canConfigureBuildTools(),ctx->sourceEditor().configureBuildTool("wrapper_jar")));
        session.actions().register(new com.fixmer.mared.gui2.studio.action.EditorAction("genesis:scripts.gradle_task","mared.scripts.gradle_task","",ctx->!ctx.commandsActive()&&!serverTool145()&&!modelTool146()&&!toolCatalog147()&&!sourceEditor().readOnly()&&sourceEditor().canConfigureGradle(),ctx->sourceEditor().configureGradleTask()));
        session.actions().register(new com.fixmer.mared.gui2.studio.action.EditorAction("genesis:scripts.build_gradle","mared.scripts.build_gradle","Ctrl+B",ctx->!ctx.commandsActive()&&!serverTool145()&&!modelTool146()&&!toolCatalog147()&&!sourceEditor().readOnly()&&sourceEditor().canBuildGradle(),ctx->buildScript()));
        session.actions().register(new com.fixmer.mared.gui2.studio.action.EditorAction("genesis:scripts.save_all","mared.scripts.save_all","Ctrl+Alt+S",ctx->!ctx.commandsActive()&&!serverTool145()&&!modelTool146()&&!toolCatalog147()&&!sourceEditor().readOnly(),ctx->sourceEditor().saveAll()));
        session.actions().register(new com.fixmer.mared.gui2.studio.action.EditorAction("genesis:scripts.dependencies","mared.scripts.dependencies","",ctx->!ctx.commandsActive()&&!serverTool145()&&!modelTool146()&&!toolCatalog147()&&!sourceEditor().readOnly()&&sourceEditor().canBuildGradle(),ctx->sourceEditor().manageDependencies()));
        session.actions().register(new com.fixmer.mared.gui2.studio.action.EditorAction("genesis:scripts.check_build_tools","mared.scripts.check_build_tools","",ctx->!ctx.commandsActive()&&!serverTool145()&&!modelTool146()&&!toolCatalog147()&&!sourceEditor().readOnly()&&sourceEditor().canConfigureBuildTools(),ctx->sourceEditor().checkBuildTools()));
        session.actions().register(new com.fixmer.mared.gui2.studio.action.EditorAction("genesis:scripts.reveal_file","mared.workbench.focus_files","Ctrl+Shift+E",ctx->!serverTool145(),ctx->showExplorer(true)));
        session.actions().register(new com.fixmer.mared.gui2.studio.action.EditorAction("genesis:scripts.collapse_folders","mared.scripts.collapse_folders","",ctx->!ctx.commandsActive()&&!serverTool145()&&!modelTool146()&&!toolCatalog147()&&!sourceEditor().readOnly()&&sourceEditor().canBrowseFiles(),ctx->sourceEditor().collapseFolders()));
        session.actions().register(new com.fixmer.mared.gui2.studio.action.EditorAction("genesis:scripts.expand_folders","mared.scripts.expand_folders","",ctx->!ctx.commandsActive()&&!serverTool145()&&!modelTool146()&&!toolCatalog147()&&!sourceEditor().readOnly()&&sourceEditor().canBrowseFiles(),ctx->sourceEditor().expandFolders()));
        session.actions().register(new com.fixmer.mared.gui2.studio.action.EditorAction("genesis:scripts.new_neoforge","mared.scripts.new_neoforge","",ctx->!ctx.commandsActive()&&!serverTool145()&&!modelTool146()&&!toolCatalog147()&&!sourceEditor().readOnly()&&sourceEditor().canConfigureBuildTools(),ctx->sourceEditor().newNeoForgeProject()));
        session.actions().register(new com.fixmer.mared.gui2.studio.action.EditorAction("genesis:scripts.import_folder","mared.scripts.import_folder","",ctx->!ctx.commandsActive()&&!serverTool145()&&!modelTool146()&&!toolCatalog147()&&!sourceEditor().readOnly()&&sourceEditor().canImportGradle(),ctx->sourceEditor().browseImportFolder()));
        session.actions().register(new com.fixmer.mared.gui2.studio.action.EditorAction("genesis:scripts.import_minecraft","mared.scripts.import_minecraft","",ctx->!ctx.commandsActive()&&!serverTool145()&&!modelTool146()&&!toolCatalog147()&&!sourceEditor().readOnly()&&sourceEditor().canImportGradle(),ctx->sourceEditor().importMinecraftMod()));
        session.actions().register(new com.fixmer.mared.gui2.studio.action.EditorAction("genesis:scripts.minecraft_info","mared.scripts.minecraft_project_info","",ctx->!ctx.commandsActive()&&!serverTool145()&&!modelTool146()&&!toolCatalog147()&&!sourceEditor().readOnly()&&sourceEditor().hasProject(),ctx->sourceEditor().showMinecraftProjectInfo()));
        session.actions().register(new com.fixmer.mared.gui2.studio.action.EditorAction("genesis:scripts.new_folder","mared.scripts.new_folder","",ctx->!ctx.commandsActive()&&!serverTool145()&&!modelTool146()&&!toolCatalog147()&&!sourceEditor().readOnly()&&sourceEditor().canManageFiles(),ctx->sourceEditor().newFolder()));
        session.actions().register(new com.fixmer.mared.gui2.studio.action.EditorAction("genesis:scripts.rename","mared.scripts.rename","",ctx->!ctx.commandsActive()&&!serverTool145()&&!modelTool146()&&!toolCatalog147()&&!sourceEditor().readOnly()&&sourceEditor().canManageFiles(),ctx->sourceEditor().renameSelected()));
        session.actions().register(new com.fixmer.mared.gui2.studio.action.EditorAction("genesis:scripts.delete","mared.scripts.delete","",ctx->!ctx.commandsActive()&&!serverTool145()&&!modelTool146()&&!toolCatalog147()&&!sourceEditor().readOnly()&&sourceEditor().canManageFiles(),ctx->sourceEditor().deleteSelected()));
        session.actions().register(new com.fixmer.mared.gui2.studio.action.EditorAction("genesis:scripts.import_gradle","mared.scripts.import_gradle","",ctx->!ctx.commandsActive()&&!serverTool145()&&!modelTool146()&&!toolCatalog147()&&!sourceEditor().readOnly()&&sourceEditor().canImportGradle(),ctx->sourceEditor().importGradleProject()));
        Direction initial=prefs.creationDirection145.isEmpty()?(selected==0?Direction.MAPS:Direction.MODS):Direction.fromId(prefs.creationDirection145);
        enterDirection145(initial);
    }
    private void selectShared133(com.fixmer.mared.technology.workspace.live122.WorkspaceEditorSession shared){
        boolean commands="COMMANDS".equals(shared.context132().get("mode133"));
        enterDirection145(commands?Direction.MAPS:Direction.fromId(shared.context132().getOrDefault("direction147","mods")));
        selectSection145(CreationCatalog145.section(direction145,commands?"commands":"scripts"));
    }

    public void openShared132(com.fixmer.mared.technology.workspace.live122.WorkspaceEditorSession shared){selectShared133(shared);sourceEditor().joinShared132(shared);}
    public void openSharedFile132(com.fixmer.mared.technology.workspace.live122.WorkspaceEditorSession shared,String path,int line){selectShared133(shared);sourceEditor().joinShared132(shared);sourceEditor().openSharedFile132(path,line);}
    private void buildScript(){if(sourceEditor().canBuildGradle()){if(prefs.scriptsAutoOpenLogs)prefs.logsOpen=true;sourceEditor().buildGradle();}}
    private void runScript(){boolean available=sourceEditor().canRunJava();sourceEditor().runJava();if(available&&prefs.scriptsAutoOpenLogs)prefs.logsOpen=true;}
    private WorkspaceComponent workspace(){return session.controller().workspacePanel().workspaceComponent();}
    private MaredComponent files(){if(nativeEditor133())return sourceEditor().filesPane();return session.controller().explorerPanel().component();}
    private MaredComponent logs(){if(nativeEditor133())return sourceEditor().logsPane();return session.controller().consolePanel().component();}
    public void tick(float dt){if(serverTool145())development151.tick();scripts.tick();commands.tick();if(prefs.animation&&!MaredSettings.isReducedMotion())phase=(phase+Math.max(0,Math.min(.1,dt))*.18)%(Math.PI*2);}
    public void suspended(){drag=0;captured=null;help.cancelInteraction();links.cancelInteraction();projectSearch.cancelInteraction();session.pointerManager().releaseAll();session.focusManager().clear();}
    @Override public void dispose(){development151.close();suspended();searchSubscriptions.dispose();projectSearch.dispose();scripts.dispose();commands.dispose();prefs.save();}
    private void layout(int w,int h){
        width=w;height=h;
        frame=EditorLayout.calculate(w,h,prefs.filesRatio,prefs.helpRatio,prefs.logsRatio,prefs.filesOpen,
                helpColumn(),prefs.logsOpen,documentArea()?WorkbenchLayout.HEADER_HEIGHT:WorkbenchLayout.TITLE_HEIGHT,
                Math.min(prefs.railWidth152,Math.max(34,w/3)),documentArea());
        helpWindow=HelpWindowGeometry.calculate(w,h,prefs.helpWindowX,prefs.helpWindowY,prefs.helpWindowW,prefs.helpWindowH);
    }
    private boolean helpColumn(){return settings||(prefs.helpOpen&&prefs.helpDocked);}
    private boolean helpFloating(){return prefs.helpOpen&&!prefs.helpDocked;}
    public void render(MaredRenderContext ctx){
        GenesisEditorVisuals.colors152(prefs,direction145);
        session.actionContext().runs().update(session.controller().consolePanel().consoleComponent().logPanel());
        sourceEditor().setReadOnly(selected!=1&&showSharedProject);session.actionContext().setCommandsActive(legacyCommands133&&selected==0);layout(ctx.width(),ctx.height());buttons.clear();controls.clear();var g=ctx.graphics();var font=ctx.font();
        if(width<260||height<150){g.fill(0,0,width,height,bg());g.drawString(font,EditorText.translate("Reduce GUI scale · Esc to return"),6,8,text(),false);return;}
        g.fill(0,0,width,height,bg());
        Rect editor=frame.editor();
        if(prefs.background&&editor.width()>0&&editor.height()>0){
            g.enableScissor(editor.x(),editor.y(),editor.right(),editor.bottom());
            int cx=editor.x()+editor.width()*3/4,cy=editor.y()+editor.height()/2;
            int radius=Math.min(95,Math.min(editor.width(),editor.height())/3);
            octahedron(g,cx,cy,radius,phase,quiet());
            for(int i=0;i<24;i++){double a=i*Math.PI/12+phase*.4;int x=cx+(int)(Math.cos(a)*radius*1.4),y=cy+(int)(Math.sin(a)*radius*.35);g.fill(x,y,x+1,y+1,quiet());}
            g.disableScissor();
        }
        rail(ctx);toolbar(ctx);
        if(documentArea())renderExplorer(ctx);
        var plugin=pluginPanel();
        if(toolCatalog147()){renderTools147(ctx,editor.inset(3));}
        else if(modelTool146()){renderBlockbench146(ctx,editor.inset(3));}
        else if(serverTool145()){
            renderServer145(ctx,new Rect(frame.toolbar().x(),editor.y(),
                    frame.toolbar().width()-frame.help().width(),frame.status().y()-editor.y()));
        }
        else if(showProjectSearch){renderComponent(projectSearch,editor.inset(3),ctx);}
        else if(showSharedProject){renderComponent(sourceEditor(),editor.inset(3),ctx);}
        else if(showLinks||selected==4){renderComponent(links,editor.inset(3),ctx);}
        else if(plugin!=null){renderComponent(plugin.component(),editor.inset(3),ctx);}
        else if(selected<=1&&!legacyCommands133){renderComponent(sourceEditor(),editor.inset(3),ctx);}
        else if(selected==0){
            renderComponent(workspace(),editor.inset(3),ctx);
            if(workspace().host().isEmpty()&&editor.width()>150&&editor.height()>100){
                // The projected core is deliberately quiet; the text remains the primary focus.
                if(prefs.background)octahedron(g,editor.x()+editor.width()/2,editor.y()+editor.height()/2-3,Math.min(36,editor.height()/5),phase,quiet());
                g.drawString(font,EditorText.translate(TABS[selected]).toUpperCase(Locale.ROOT),editor.x()+12,editor.y()+43,text(),false);
                g.drawString(font,EditorText.translate("Open a file, or create one with Ctrl+N"),editor.x()+12,editor.y()+57,dim(),false);
            }
        }else{
            face(g,editor.inset(3),panel(),prefs.depth);
            g.enableScissor(editor.x(),editor.y(),editor.right(),editor.bottom());
            g.drawString(font,EditorText.translate(TABS[selected]),editor.x()+12,editor.y()+15,text(),false);
            g.drawString(font,EditorText.translate("This editor is planned for a later stage."),editor.x()+12,editor.y()+33,dim(),false);
            g.drawString(font,EditorText.translate("Your open documents remain in Commands / Scripts."),editor.x()+12,editor.y()+47,dim(),false);g.disableScissor();
        }
        if(documentArea()){face(g,frame.logs(),panel(),prefs.depth);
        Rect logHead=new Rect(frame.logs().x(),frame.logs().y(),frame.logs().width(),Math.min(15,frame.logs().height()));
        WorkbenchPaint.fill(g,logHead,header());
        button(ctx,new Rect(logHead.x()+2,logHead.y()+1,Math.min(90,Math.max(0,logHead.width()-4)),Math.max(0,logHead.height()-2)),(prefs.logsOpen?"▾  ":"▸  ")+wt("output"),wt("output")+" · Ctrl+J",this::toggleOutput);
        if(selected!=1&&logHead.width()>225){
            var runs=session.actionContext().runs();
            int lx=logHead.x()+94;
            button(ctx,new Rect(lx,logHead.y()+1,18,13),"<","Previous run",runs::previous);
            button(ctx,new Rect(lx+20,logHead.y()+1,18,13),">","Next run",runs::next);
            String caption=runs.logCaption();
            button(ctx,new Rect(lx+40,logHead.y()+1,Math.max(1,logHead.right()-lx-44),13),font.plainSubstrByWidth(caption,Math.max(1,logHead.right()-lx-52)),"Switch all logs / selected run",runs::toggleAllLogs);
        }
        if(prefs.logsOpen&&frame.logs().height()>20)renderComponent(logs(),new Rect(frame.logs().x()+2,frame.logs().y()+16,Math.max(0,frame.logs().width()-4),Math.max(0,frame.logs().height()-18)),ctx);
        }if(helpColumn()&&frame.help().width()>20){
            face(g,frame.help(),panel(),prefs.depth);
            if(settings){g.enableScissor(frame.help().x(),frame.help().y(),frame.help().right(),frame.help().bottom());try{renderSettings(ctx);}finally{g.disableScissor();}}
            else {
                button(ctx,new Rect(frame.help().x()+4,frame.help().y()+2,Math.max(1,frame.help().width()-28),16),wt("float_help"),wt("float_help"),()->dockHelp(false));
                button(ctx,new Rect(frame.help().right()-20,frame.help().y()+2,16,16),"×",wt("hide_help"),this::closeHelp);
                help.setWide(false);
                renderComponent(handbook(),new Rect(frame.help().x()+2,frame.help().y()+20,Math.max(0,frame.help().width()-4),Math.max(0,frame.help().height()-22)),ctx);
            }
        }
        face(g,frame.status(),WorkbenchTheme.blend(navigation(),accent(),.07f),false);
        var doc=nativeEditor133()?sourceEditor().document():workspace().editor().document();
        String state=nativeEditor133()?sourceEditor().state():workspace().isSaving()?"SAVING":workspace().isDirty()?"UNSAVED":"READY";
        String runStatus=nativeEditor133()?sourceEditor().runStatus():session.actionContext().runs().status();
        String status = serverTool145() ? sectionTitle145()
                : showSharedProject && selected != 1 ? wt("read_only")
                : (runStatus.isEmpty() ? "" : runStatus + "   ·   ") + EditorText.translate(state);
        g.drawString(font,font.plainSubstrByWidth(status,Math.max(0,frame.status().width()-104)),
                frame.status().x()+6,frame.status().y()+3,dim(),false);
        if(!serverTool145()&&frame.status().width()>150) {
            String position = MaredLang.format("mared.workbench.position", doc.cursorLine()+1, doc.cursorCol()+1);
            g.drawString(font,position,frame.status().right()-font.width(position)-6,frame.status().y()+3,dim(),false);
        }
        divider(ctx,frame.rail().right(),WorkbenchLayout.HEADER_HEIGHT,frame.status().y(),true);
        if(!serverTool145())divider(ctx,frame.files().right(),frame.files().y(),frame.files().bottom(),prefs.filesOpen);
        if(helpColumn())divider(ctx,frame.help().x(),frame.help().y(),frame.help().bottom(),true);
        if(prefs.logsOpen&&!serverTool145())g.fill(frame.logs().x(),frame.logs().y(),frame.logs().right(),frame.logs().y()+1,drag==3?accent():edge());
        if(helpFloating())renderHelpWindow(ctx);
        for(Button b:buttons)if((!helpFloating()||!helpWindow.contains(ctx.mouseX(),ctx.mouseY())||b.floating)&&b.bounds.contains(ctx.mouseX(),ctx.mouseY())){
            int tw=Math.max(1,Math.min(width-8,font.width(b.hint)+10));
            var tooltipLines=com.fixmer.mared.gui2.framework.render.TextUtils.wrapLinesCached(font,b.hint,Math.max(1,tw-10));
            int th=Math.min(Math.max(1,height-8),tooltipLines.size()*10+8),tx=Math.max(0,Math.min(width-tw,ctx.mouseX()+10)),ty=Math.max(0,Math.min(height-th,ctx.mouseY()+14));
            g.pose().pushPose();g.pose().translate(0,0,200);g.fill(tx,ty,tx+tw,ty+th,raised());
            g.enableScissor(tx,ty,tx+tw,ty+th);
            try{for(int i=0;i<tooltipLines.size();i++)g.drawString(font,tooltipLines.get(i),tx+5,ty+4+i*10,text(),false);}finally{g.disableScissor();g.pose().popPose();}break;
        }
    }
    private void renderExplorer(MaredRenderContext ctx){
        Rect panelBounds=frame.files();
        face(ctx.graphics(),panelBounds,navigation(),prefs.depth);
        if(!prefs.filesOpen||panelBounds.width()<=25){
            button(ctx,new Rect(panelBounds.x(),panelBounds.y(),panelBounds.width(),
                    Math.min(22,panelBounds.height())),">",wt("show_files"),()->showExplorer(false));
            return;
        }

        int x=panelBounds.x()+3;
        int y=panelBounds.y()+2;
        int width=panelBounds.width()-6;
        int rowHeight=19;
        int collapseWidth=Math.min(19,width);
        boolean create = nativeEditor133() && sourceEditor().canManageFiles() && width>=45;
        int createWidth = create ? 20 : 0;
        String heading = ctx.font().plainSubstrByWidth(wt("explorer_title"),
                Math.max(0,width-collapseWidth-createWidth-8));
        ctx.graphics().drawString(ctx.font(),heading,x+3,y+5,text(),false);
        button(ctx,new Rect(x+width-collapseWidth,y,collapseWidth,rowHeight),"‹",wt("hide_files"),()->{
            prefs.filesOpen=false;
            clearFocus();
        });
        if(create) {
            Rect add = new Rect(x+width-collapseWidth-createWidth,y,createWidth,rowHeight);
            button(ctx,add,"+",wt("create_item"),()->{
                var editor = sourceEditor();
                var entries = new ArrayList<ContextMenuEntry>();
                entries.add(ContextMenuEntry.hotkey(wt("new_file"),"Ctrl+N",editor::newFile));
                if(editor.canCreateFolder()) entries.add(ContextMenuEntry.of(wt("new_folder"),editor::newFolder));
                menu(add,entries);
            });
        }
        int bodyY=y+rowHeight+2;
        int bodyHeight=Math.max(0,panelBounds.bottom()-bodyY-2);
        renderComponent(files(),new Rect(x,bodyY,width,bodyHeight),ctx);
    }

    private void rail(MaredRenderContext ctx) {
        var g=ctx.graphics();face(g,frame.rail(),navigation(),false);
        var layout=WorkbenchLayout.sidebar(frame.rail());
        railRow(ctx,layout.genesis(),"genesis","Genesis","genesis",accent(),false,()->showGenesis(false));
        Rect direction=layout.direction().inset(1);
        chrome(ctx,direction,"direction",direction.width()<62?"▾":directionTitle145()+"  ▾",
                wt("choose_collection")+" · "+directionTitle145(),Role.NORMAL,true,()->chooseCollection(direction));
        var sections=CreationCatalog145.sections(direction145);
        sectionRows=WorkbenchLayout.rows(layout.rows(),sections.size(),railScroll);
        if (revealSection) {
            sectionRows=WorkbenchLayout.rows(layout.rows(),sections.size(),sectionRows.reveal(sections.indexOf(section145)));
            revealSection=false;
        }
        railScroll=sectionRows.first();
        for(int i=railScroll;i<railScroll+sectionRows.count();i++) {
            Section section=sections.get(i);
            boolean active=section.equals(section145);
            railRow(ctx,sectionRows.at(i),"section."+section.id(),MaredLang.get(section.key()),section.id(),
                    active?accent():dim(),active,()->{if(!section.equals(section145))selectSection145(section);});
        }
        railRow(ctx,layout.workspace(),"workspace",wt("workspace"),"workspace",text(),false,this::openTeam);
    }

    private void showGenesis(boolean guide) {
        if (!RuntimeProvider.isInstalled()) return;
        suspended();
        MaredScreenManager.openGenesis(guide);
    }

    private void openTeam() {
        suspended();
        if (nativeEditor133()) sourceEditor().openWorkspace();
        else com.fixmer.mared.gui2.development.DevelopmentNavigation129.open(
                com.fixmer.mared.gui2.development.DevelopmentHub129.Section.TEAM);
    }

    private void openProjectSearch(){if(nativeEditor133()&&!legacyCommands133){sourceEditor().searchProjectText();return;}showSharedProject=false;sourceEditor().setReadOnly(false);selected=0;session.actionContext().setCommandsActive(true);prefs.selectedTab=0;showLinks=false;pluginPanelId=null;showProjectSearch=true;clearFocus();session.focusManager().request(projectSearch);projectSearch.focusQuery();}
    private void closeProjectSearch(){showProjectSearch=false;clearFocus();workspace().requestFocus();}
    private String wt(String key){return MaredLang.get("mared.workbench."+key);}
    private void editProject(){legacyCommands133=false;selected=commandContext133?0:1;prefs.selectedTab=selected;showSharedProject=false;showLinks=false;showProjectSearch=false;pluginPanelId=null;sourceEditor().setReadOnly(false);session.actionContext().setCommandsActive(legacyCommands133&&selected==0);clearFocus();}
    private void projectMenu(int x,int y){
        if(legacyCommands133){session.overlayManager().push(new com.fixmer.mared.gui2.framework.overlay.ContextMenuOverlay(x,y,List.of(com.fixmer.mared.gui2.framework.overlay.ContextMenuEntry.of(MaredLang.get("mared.commands133.projects_view"),()->{legacyCommands133=false;session.actionContext().setCommandsActive(false);clearFocus();}),com.fixmer.mared.gui2.framework.overlay.ContextMenuEntry.of(wt("transfer"),()->session.executeAction(StudioActions.PROJECT_TRANSFER)))).category(accent()));return;}
        if(selected<=1){sourceEditor().projectMenu(x,y);return;}
        session.overlayManager().push(new com.fixmer.mared.gui2.framework.overlay.ContextMenuOverlay(x,y,List.of(
            com.fixmer.mared.gui2.framework.overlay.ContextMenuEntry.of(wt("edit_project"),this::editProject),
            com.fixmer.mared.gui2.framework.overlay.ContextMenuEntry.of(wt("view_project"),()->{showSharedProject=true;showProjectSearch=false;showLinks=false;pluginPanelId=null;sourceEditor().setReadOnly(true);session.actionContext().setCommandsActive(legacyCommands133&&selected==0);clearFocus();}),
            com.fixmer.mared.gui2.framework.overlay.ContextMenuEntry.of(wt("new_project"),()->{editProject();sourceEditor().newProject();}),
            com.fixmer.mared.gui2.framework.overlay.ContextMenuEntry.of(wt("import_project"),()->{editProject();sourceEditor().browseImportFolder();}),
            com.fixmer.mared.gui2.framework.overlay.ContextMenuEntry.of(MaredLang.get("mared.scripts.import_minecraft"),()->{editProject();sourceEditor().importMinecraftMod();}),
            com.fixmer.mared.gui2.framework.overlay.ContextMenuEntry.of(wt("plugins"),this::nextPluginPanel),
            com.fixmer.mared.gui2.framework.overlay.ContextMenuEntry.of(wt("return_tools"),()->{showSharedProject=false;sourceEditor().setReadOnly(false);session.actionContext().setCommandsActive(legacyCommands133&&selected==0);clearFocus();})
        )).category(accent()));
    }
    private void commandMenu(int x,int y,boolean run){
        var list=new ArrayList<com.fixmer.mared.gui2.framework.overlay.ContextMenuEntry>();
        if(run){
            list.add(com.fixmer.mared.gui2.framework.overlay.ContextMenuEntry.hotkey(wt("run"),"Ctrl+R",()->session.executeAction(StudioActions.FILE_RUN)));
            list.add(com.fixmer.mared.gui2.framework.overlay.ContextMenuEntry.hotkey(wt("stop"),"Ctrl+Shift+R",()->session.executeAction(StudioActions.FILE_STOP)));
            list.add(com.fixmer.mared.gui2.framework.overlay.ContextMenuEntry.hotkey(wt("check"),"F7",()->session.executeAction(StudioActions.EDIT_CHECK)));
        }else{
            list.add(com.fixmer.mared.gui2.framework.overlay.ContextMenuEntry.hotkey(wt("new_file"),"Ctrl+N",()->session.executeAction(StudioActions.FILE_NEW)));
            list.add(com.fixmer.mared.gui2.framework.overlay.ContextMenuEntry.hotkey(wt("save"),"Ctrl+S",()->session.executeAction(StudioActions.FILE_SAVE)));
            list.add(com.fixmer.mared.gui2.framework.overlay.ContextMenuEntry.of(wt("refresh"),()->session.executeAction(StudioActions.FILE_RELOAD_PERSISTENT)));
            list.add(com.fixmer.mared.gui2.framework.overlay.ContextMenuEntry.hotkey(wt("find"),"Ctrl+F",()->session.executeAction(StudioActions.EDIT_FIND)));
            list.add(com.fixmer.mared.gui2.framework.overlay.ContextMenuEntry.of(wt("search_project"),this::openProjectSearch));
            list.add(com.fixmer.mared.gui2.framework.overlay.ContextMenuEntry.of(wt("transfer"),()->session.executeAction(StudioActions.PROJECT_TRANSFER)));
            list.add(com.fixmer.mared.gui2.framework.overlay.ContextMenuEntry.of(wt("links"),()->{showProjectSearch=false;showLinks=true;pluginPanelId=null;links.setAi(false);clearFocus();}));
        }
        session.overlayManager().push(new com.fixmer.mared.gui2.framework.overlay.ContextMenuOverlay(x,y,list).category(accent()));
    }
    private void showExplorer(boolean reveal) {
        prefs.filesOpen=true;
        if(reveal&&nativeEditor133())sourceEditor().revealActiveFile();
        session.focusManager().request(files());
    }

    private void viewMenu(int x,int y){
        var entries=new ArrayList<com.fixmer.mared.gui2.framework.overlay.ContextMenuEntry>();
        entries.add(com.fixmer.mared.gui2.framework.overlay.ContextMenuEntry.of(MaredLang.get("mared.tools147.open"),()->toolsMenu147(x,y)));
        if(selected==0)entries.add(com.fixmer.mared.gui2.framework.overlay.ContextMenuEntry.of(MaredLang.get(legacyCommands133?"mared.commands133.projects_view":"mared.commands133.legacy_view"),()->{legacyCommands133=!legacyCommands133;showSharedProject=showLinks=showProjectSearch=false;pluginPanelId=null;session.actionContext().setCommandsActive(legacyCommands133);clearFocus();}));
        if(selected==0)entries.add(com.fixmer.mared.gui2.framework.overlay.ContextMenuEntry.of(MaredLang.get("mared.commands133.reference"),()->{commandReference133=true;prefs.helpOpen=true;clearFocus();}));
        entries.add(com.fixmer.mared.gui2.framework.overlay.ContextMenuEntry.hotkey(wt("focus_files"),"Ctrl+Shift+E",()->showExplorer(true)));
        entries.add(com.fixmer.mared.gui2.framework.overlay.ContextMenuEntry.hotkey(wt("focus_next"),"F6",()->cyclePaneFocus(false)));
        entries.add(com.fixmer.mared.gui2.framework.overlay.ContextMenuEntry.hotkey(wt("focus_previous"),"Shift+F6",()->cyclePaneFocus(true)));
        entries.add(com.fixmer.mared.gui2.framework.overlay.ContextMenuEntry.of(wt(prefs.filesOpen?"hide_files":"show_files"),()->{if(prefs.filesOpen){prefs.filesOpen=false;clearFocus();}else showExplorer(false);}));
        entries.add(com.fixmer.mared.gui2.framework.overlay.ContextMenuEntry.of(wt(prefs.logsOpen?"hide_logs":"show_logs"),()->{prefs.logsOpen=!prefs.logsOpen;clearFocus();}));
        entries.add(com.fixmer.mared.gui2.framework.overlay.ContextMenuEntry.of(wt(prefs.helpOpen?"hide_help":"show_help"),this::toggleHelp));
        entries.add(com.fixmer.mared.gui2.framework.overlay.ContextMenuEntry.of(wt("editor_settings"),()->{if(nativeEditor133()){openAllSettings();return;}settings=true;prefs.helpOpen=false;clearFocus();}));
        session.overlayManager().push(new com.fixmer.mared.gui2.framework.overlay.ContextMenuOverlay(x,y,entries).category(accent()));
    }
    private void openMenu(String key,int x,int y){
        if(key.equals("view_menu")){viewMenu(x,y);return;}
        if(key.equals("project_menu")){projectMenu(x,y);return;}
        if(nativeEditor133()){if(key.equals("file_menu"))sourceEditor().fileMenu(x,y);else{sourceEditor().runMenu(x,y);}}
        else commandMenu(x,y,key.equals("run_menu"));
    }
    private void toolbar(MaredRenderContext ctx) {
        Rect area=frame.toolbar();
        boolean source=nativeEditor133();
        boolean hasRun=source&&sourceEditor().hasProject()&&!sourceEditor().readOnly();
        var layout=WorkbenchLayout.chrome(area,hasRun);
        var g=ctx.graphics();
        g.fillGradient(area.x(),area.y(),area.right(),area.bottom(),header(),navigation());
        g.fill(area.x(),area.bottom()-1,area.right(),area.bottom(),edge());
        chrome(ctx,layout.back(),"back","‹",wt("back"),Role.QUIET,history.canBack(),()->navigate(history.back(),false));
        chrome(ctx,layout.forward(),"forward","›",wt("forward"),Role.QUIET,history.canForward(),()->navigate(history.forward(),false));
        boolean files=source&&sourceEditor().canBrowseFiles();
        chrome(ctx,layout.search(),"quick",files?wt("quick_files"):wt("actions_hint"),
                files?wt("quick_files_hint"):wt("actions_hint"),Role.NORMAL,true,this::quickAccess);
        chrome(ctx,layout.more(),"more","…",wt("more_menus"),Role.QUIET,true,()->moreMenu(layout.more()));
        if(documentArea()){
            var project=layout.project();
            String label=source&&sourceEditor().hasProject()?sourceEditor().projectName():wt("open_project");
            chrome(ctx,project,"project",label+"  ▾",wt("project_menu"),Role.QUIET,true,()->projectMenu(project.x(),project.bottom()+2));
        }
        if(hasRun){
            var run=layout.run();
            boolean stop=sourceEditor().canStopPrimary();
            String label=run.width()<48?(stop?"■":"▶"):stop?wt("stop"):"▶ "+sourceEditor().launchLabel();
            chrome(ctx,run,"run",label,wt("primary_action")+" · F5",Role.PRIMARY,
                    stop||sourceEditor().canLaunchPrimary(),()->primaryAction(run));
            var options=layout.runOptions();
            chrome(ctx,options,"run-options","▾",MaredLang.get("mared.scripts.launch_choose"),
                    Role.NORMAL,true,()->sourceEditor().launchMenu(run.x(),options.bottom()+2));
        }
    }

    private void quickAccess() {
        if(nativeEditor133()&&sourceEditor().canBrowseFiles())sourceEditor().searchFiles();
        else session.executeAction(StudioActions.VIEW_COMMAND_PALETTE);
    }

    private void primaryAction(Rect run) {
        if(!nativeEditor133()||sourceEditor().readOnly()||!sourceEditor().hasProject())return;
        var editor=sourceEditor();
        if(editor.canStopPrimary())editor.stopPrimary();
        else if(editor.canLaunchPrimary()){
            if(prefs.scriptsAutoOpenLogs)prefs.logsOpen=true;
            editor.launchPrimary();
        }else editor.launchMenu(run.x(),run.bottom()+2);
    }

    private void toggleOutput() {
        prefs.logsOpen=!prefs.logsOpen;
        clearFocus();
    }

    private void moreMenu(Rect anchor) {
        int x=anchor.x(),y=anchor.bottom()+2;
        var entries=new ArrayList<ContextMenuEntry>();
        if(documentArea())for(String key:List.of("file_menu","run_menu","view_menu"))
            entries.add(ContextMenuEntry.of(wt(key),()->openMenu(key,x,y)));
        if (net.minecraft.client.Minecraft.getInstance().screen instanceof com.fixmer.mared.gui2.shell.MaredShellScreen shell
            && com.fixmer.mared.technology.blockbench.DesktopBlockbenchScreen148.canResume(shell)) {
            entries.add(ContextMenuEntry.of(MaredLang.get("mared.desktop148.resume"),
                () -> com.fixmer.mared.technology.blockbench.DesktopBlockbenchScreen148.resume(shell)));
        }
        if (direction145 == Direction.MODS && nativeEditor133()) {
            var actions = sourceEditor().modSectionActions(section145.id(), x, y);
            if (!actions.isEmpty()) {
                entries.add(ContextMenuEntry.divider());
                entries.addAll(actions);
            }
        }
        entries.add(ContextMenuEntry.hotkey(wt("help"),"F1",this::toggleHelp));
        entries.add(ContextMenuEntry.of(wt("editor_settings"),this::openAllSettings));
        entries.add(ContextMenuEntry.of(MaredLang.get("mared.genesis.home.show"),()->showGenesis(true)));
        menu(anchor,entries);
    }

    private void renderSettings(MaredRenderContext ctx){
        settingsScroll=Math.max(0,Math.min(settingsScroll,Math.max(0,197-frame.help().height())));
        int x=frame.help().x()+8,y=frame.help().y()+8,w=Math.max(1,frame.help().width()-16);
        ctx.graphics().drawString(ctx.font(),EditorText.translate("EDITOR SETTINGS"),x,y,text(),false);y+=22-settingsScroll;
        settingsButton(ctx,new Rect(x,y,w,18),EditorText.translate("Theme")+": "+com.fixmer.mared.gui2.framework.theme.MaredThemeRegistry.active().displayName,"Change interface theme",this::nextTheme);y+=22;
        settingsButton(ctx,new Rect(x,y,w,18),EditorText.translate("Background")+": "+EditorText.translate(prefs.background?"ON":"OFF"),"Genesis background",()->prefs.background=!prefs.background);y+=22;
        settingsButton(ctx,new Rect(x,y,w,18),EditorText.translate("Animation")+": "+EditorText.translate(prefs.animation?"ON":"OFF"),"Also respects Reduced Motion",()->prefs.animation=!prefs.animation);y+=22;
        settingsButton(ctx,new Rect(x,y,w,18),EditorText.translate("Pixel depth")+": "+EditorText.translate(prefs.depth?"ON":"OFF"),"Bevelled panel faces",()->prefs.depth=!prefs.depth);y+=26;
        settingsButton(ctx,new Rect(x,y,w,18),"Reset panel sizes","Restore compact layout",()->{prefs.filesRatio=.18;prefs.helpRatio=.29;prefs.logsRatio=.24;prefs.filesOpen=true;prefs.logsOpen=false;prefs.helpWindowX=.18;prefs.helpWindowY=.10;prefs.helpWindowW=.70;prefs.helpWindowH=.80;});y+=22;
        settingsButton(ctx,new Rect(x,y,w,18),"All settings…","Open existing settings",this::openAllSettings);
    }
    public void openAllSettings(){
        if(nativeEditor133()){
            var mc=net.minecraft.client.Minecraft.getInstance();
            MaredScreenManager.open(new com.fixmer.mared.gui2.settings.MaredSettingsScreen(mc.screen,prefs,()->sourceEditor().trimLogs(),action->{
                if(action.equals("dependencies"))sourceEditor().manageDependencies();else if(action.equals("check"))sourceEditor().checkBuildTools();else if(action.startsWith("build_"))sourceEditor().configureBuildOption(action);else sourceEditor().configureBuildTool(action);
            },selected==0));
        }else session.executeAction(StudioActions.VIEW_SETTINGS);
    }
    private static String onOff(boolean value){return EditorText.translate(value?"ON":"OFF");}
    private void nextTheme(){
        var registry=com.fixmer.mared.gui2.framework.theme.MaredThemeRegistry.all();
        if(registry.isEmpty())return;
        int current=registry.indexOf(com.fixmer.mared.gui2.framework.theme.MaredThemeRegistry.active());
        var next=registry.get((current+1)%registry.size());
        com.fixmer.mared.MaredSettings.setThemeId(next.id);
        com.fixmer.mared.gui2.framework.theme.MaredThemeRegistry.setActive(next);
        com.fixmer.mared.MaredSettings.save();
    }
    private void focusHelp(){
        clearFocus();
        if(prefs.helpOpen)session.focusManager().request(handbook());
    }
    private void toggleHelp(){
        if(prefs.helpOpen){closeHelp();return;}
        focusBeforeHelp=session.focusManager().owner();
        commandReference133=false;
        prefs.helpOpen=true;settings=false;
        if(handbook() instanceof ScriptHelpBrowser browser&&serverTool145())
            browser.openArticle(section145.id().equals("server_rights")?"permissions051":"server156");
        focusHelp();
    }
    private void dockHelp(boolean docked){
        prefs.helpDocked=docked;prefs.helpOpen=true;settings=false;help.cancelInteraction();focusHelp();
    }
    private void closeHelp(){
        prefs.helpOpen=false;help.cancelInteraction();clearFocus();
        if(focusBeforeHelp!=null&&visible().contains(focusBeforeHelp))session.focusManager().request(focusBeforeHelp);
        focusBeforeHelp=null;
    }
    private void beginWindowDrag(int kind,double mx,double my){
        clearFocus();help.cancelInteraction();drag=kind;dragWindow=helpWindow;dragMouseX=mx;dragMouseY=my;
    }
    private void renderHelpWindow(MaredRenderContext ctx){
        Rect r=helpWindow;var g=ctx.graphics();
        g.pose().pushPose();g.pose().translate(0,0,150);
        buildingHelpWindow=true;
        try {
            EditorDialogStyle.active(LOGIC).panel(g,r.x(),r.y(),r.width(),r.height());
            WorkbenchPaint.fill(g,new Rect(r.x()+1,r.y()+1,r.width()-2,20),header());
            g.drawString(ctx.font(),ctx.font().plainSubstrByWidth(handbook()==help?EditorText.translate("Command handbook"):wt("help"),Math.max(0,r.width()-141)),r.x()+10,r.y()+7,text(),false);
            button(ctx,new Rect(r.right()-125,r.y()+3,100,16),wt("dock_help"),wt("dock_help"),()->dockHelp(true));
            button(ctx,new Rect(r.right()-21,r.y()+3,16,16),"×",wt("hide_help"),this::closeHelp);
            help.setWide(true);
            renderComponent(handbook(),new Rect(r.x()+3,r.y()+23,Math.max(0,r.width()-6),Math.max(0,r.height()-35)),ctx);
            g.fill(r.right()-11,r.bottom()-4,r.right()-3,r.bottom()-3,dim());
            g.fill(r.right()-7,r.bottom()-8,r.right()-3,r.bottom()-7,dim());
        } finally { buildingHelpWindow=false;g.pose().popPose(); }
    }
    private void settingsButton(MaredRenderContext ctx,Rect rect,String label,String hint,Runnable action){
        if(rect.y()>=frame.help().y()+26&&rect.bottom()<=frame.help().bottom()-2)button(ctx,rect,label,hint,action);
    }
    private void button(MaredRenderContext ctx,Rect r,String label,String hint,Runnable action){
        if(r.width()<1||r.height()<1)return;
        label=EditorText.translate(label);hint=EditorText.translate(hint);
        WorkbenchPaint.control(ctx.graphics(),ctx.font(),r,label,Role.QUIET,true,r.contains(ctx.mouseX(),ctx.mouseY()),false);
        buttons.add(new Button(r,label,hint,action,buildingHelpWindow));
    }
    private void chrome(MaredRenderContext ctx,Rect r,String id,String label,String hint,Role role,boolean enabled,Runnable action){
        if(r.width()<1||r.height()<1)return;
        WorkbenchPaint.control(ctx.graphics(),ctx.font(),r,label,role,enabled,r.contains(ctx.mouseX(),ctx.mouseY()),id.equals(chromeFocus));
        if(enabled){
            controls.add(new Control(id,action));
            buttons.add(new Button(r,label,hint,action,false));
        }
    }
    private void railRow(MaredRenderContext ctx,Rect area,String id,String label,String icon,int color,boolean active,Runnable action){
        if(area.width()<1||area.height()<1)return;
        WorkbenchPaint.row(ctx.graphics(),ctx.font(),area,label,icon,color,active,area.contains(ctx.mouseX(),ctx.mouseY()),id.equals(chromeFocus));
        controls.add(new Control(id,action));
        buttons.add(new Button(area,label,label,action,false));
    }
    private void renderComponent(MaredComponent c,Rect r,MaredRenderContext ctx){
        if(r.width()<1||r.height()<1)return;
        c.layout(new MaredBounds(r.x(),r.y(),r.width(),r.height()));c.mouseMoved(ctx.mouseX(),ctx.mouseY());
        ctx.graphics().enableScissor(r.x(),r.y(),r.right(),r.bottom());
        try {c.render(ctx);} finally {ctx.graphics().disableScissor();}
        if(c.isFocused())ctx.graphics().renderOutline(r.x(),r.y(),r.width(),r.height(),text());
    }
    private void divider(MaredRenderContext ctx,int x,int y,int bottom,boolean resizable){boolean hover=resizable&&Math.abs(ctx.mouseX()-x)<=2&&ctx.mouseY()>=y&&ctx.mouseY()<bottom;ctx.graphics().fill(x,y,x+1,bottom,hover?accent():edge());}
    private void clearFocus(){if(!showProjectSearch)projectSearch.cancelInteraction();captured=null;chromeFocus=null;session.pointerManager().releaseAll();session.focusManager().clear();}
    private List<MaredComponent> visible(){var result=new ArrayList<MaredComponent>(4);if(prefs.filesOpen&&documentArea())result.add(files());var plugin=pluginPanel();if(serverTool145())result.add(development151);else if(showProjectSearch)result.add(projectSearch);else if(showSharedProject)result.add(sourceEditor());else if(showLinks||selected==4)result.add(links);else if(plugin!=null)result.add(plugin.component());else if(selected<=1&&!legacyCommands133&&!serverTool145()&&!modelTool146()&&!toolCatalog147())result.add(sourceEditor());else if(selected==0)result.add(workspace());if(prefs.logsOpen&&documentArea())result.add(logs());if(prefs.helpOpen&&!settings)result.add(handbook());return result;}
    public boolean click(double mx,double my,int button){
        if(frame==null)return false;
        if(session.overlayManager().mouseClicked(mx,my,button)||session.overlayManager().shouldBlockGenericInput())return true;
        if(helpFloating()&&helpWindow!=null&&helpWindow.contains(mx,my)){
            if(button==0){
                for(int i=buttons.size()-1;i>=0;i--){Button b=buttons.get(i);if(b.floating&&b.bounds.contains(mx,my)){b.action.run();return true;}}
                if(mx>=helpWindow.right()-12&&my>=helpWindow.bottom()-12){beginWindowDrag(5,mx,my);return true;}
                if(my<helpWindow.y()+22){beginWindowDrag(4,mx,my);return true;}
            }
            if(handbook().mouseClicked(mx,my,button))captured=handbook();
            return true;
        }
        if(button==0&&Math.abs(mx-frame.rail().right())<=3&&my>=WorkbenchLayout.HEADER_HEIGHT&&my<frame.status().y()){drag=6;clearFocus();return true;}
        if(button==0){
            // Header buttons have priority over neighbouring resize handles.
            for(Button b:buttons)if(!b.floating&&b.bounds.contains(mx,my)){chromeFocus=null;b.action.run();return true;}
            if(my>=frame.files().y()&&my<frame.files().bottom()){
                if(documentArea()&&prefs.filesOpen&&Math.abs(mx-frame.files().right())<=3){drag=1;clearFocus();return true;}
                if(helpColumn()&&Math.abs(mx-frame.help().x())<=3){drag=2;clearFocus();return true;}
            }
            if(documentArea()&&prefs.logsOpen&&mx>=frame.logs().x()&&mx<frame.logs().right()&&Math.abs(my-frame.logs().y())<=3){drag=3;clearFocus();return true;}
        }
        chromeFocus=null;
        for(var c:visible())if(!(c==handbook()&&helpFloating())&&c.mouseClicked(mx,my,button)){captured=c;return true;}
        clearFocus();return true;
    }
    public boolean drag(double mx,double my,int button,double dx,double dy){
        if(session.overlayManager().shouldBlockGenericInput())return true;
        if(drag==4||drag==5){
            double offsetX=mx-dragMouseX,offsetY=my-dragMouseY;
            Rect next=HelpWindowGeometry.calculate(width,height,
                drag==4?(dragWindow.x()+offsetX)/Math.max(1,width):prefs.helpWindowX,
                drag==4?(dragWindow.y()+offsetY)/Math.max(1,height):prefs.helpWindowY,
                drag==5?(dragWindow.width()+offsetX)/Math.max(1,width):prefs.helpWindowW,
                drag==5?(dragWindow.height()+offsetY)/Math.max(1,height):prefs.helpWindowH);
            prefs.helpWindowX=next.x()/(double)Math.max(1,width);prefs.helpWindowY=next.y()/(double)Math.max(1,height);
            prefs.helpWindowW=next.width()/(double)Math.max(1,width);prefs.helpWindowH=next.height()/(double)Math.max(1,height);
            return true;
        }
        if(drag!=0){
            if(drag==6)prefs.railWidth152=Math.max(34,Math.min(Math.min(300,width/3),(int)Math.round(mx)));
            if(drag==1)prefs.filesRatio=Math.max(.08,Math.min(.6,(mx-frame.rail().width())/Math.max(1,width-frame.rail().width())));
            if(drag==2)prefs.helpRatio=Math.max(.08,Math.min(.6,(width-mx)/Math.max(1,width-frame.rail().width())));
            if(drag==3)prefs.logsRatio=Math.max(.08,Math.min(.65,(frame.status().y()-my)/Math.max(1,frame.status().y()-frame.toolbar().height())));
            return true;
        }
        return captured!=null&&captured.mouseDragged(mx,my,button,dx,dy);
    }
    public boolean release(double mx,double my,int button){boolean handled=drag!=0;if(drag==6)prefs.save();drag=0;if(captured!=null){handled|=captured.mouseReleased(mx,my,button);captured=null;}return handled;}
    public boolean scroll(double mx,double my,double dx,double dy){
        if(session.overlayManager().mouseScrolled(mx,my,dx,dy)||session.overlayManager().shouldBlockGenericInput())return true;
        if(helpFloating()&&helpWindow!=null&&helpWindow.contains(mx,my)){handbook().mouseScrolled(mx,my,dx,dy);return true;}
        if(frame!=null&&toolCatalog147()&&frame.editor().contains(mx,my)){toolsScroll151=Math.max(0,Math.min(toolsMax151,toolsScroll151+(int)(-dy*26)));return true;}
        if(sectionRows!=null&&sectionRows.bounds().contains(mx,my)){
            railScroll=Math.clamp(railScroll-(int)Math.signum(dy),0,sectionRows.size()-sectionRows.count());
            chromeFocus=null;
            return true;
        }
        if(frame!=null&&settings&&frame.help().contains(mx,my)){settingsScroll=Math.max(0,Math.min(Math.max(0,197-frame.help().height()),settingsScroll+(dy<0?22:dy>0?-22:0)));return true;}
        for(var c:visible())if(c.mouseScrolled(mx,my,dx,dy))return true;return false;
    }
    private boolean cyclePaneFocus(boolean reverse){
        if(frame==null||width<260||height<150)return false;
        var panes=visible().stream().filter(MaredComponent::focusable)
                .filter(pane->pane!=files()||frame.files().width()>25)
                .filter(pane->pane!=logs()||frame.logs().height()>20)
                .toList();
        int offset=controls.isEmpty()?0:1;
        int count=panes.size()+offset;
        if(count==0)return false;
        int pane=panes.indexOf(session.focusManager().owner());
        int current=chromeFocus!=null&&offset>0?0:pane<0?-1:pane+offset;
        int next=current<0?(reverse?count-1:0):Math.floorMod(current+(reverse?-1:1),count);
        clearFocus();
        if(next<offset)chromeFocus=controls.getFirst().id();
        else session.focusManager().request(panes.get(next-offset));
        return true;
    }

    private boolean keyboardControls(int key,int mods) {
        if(chromeFocus==null)return false;
        if(key==GLFW.GLFW_KEY_ESCAPE){chromeFocus=null;return true;}
        if(key==GLFW.GLFW_KEY_TAB&&sectionRows!=null&&sectionRows.count()>0){
            int step=(mods&GLFW.GLFW_MOD_SHIFT)!=0?-1:1;
            var sections=CreationCatalog145.sections(direction145);
            int next=-1;
            if("direction".equals(chromeFocus)&&step>0)next=0;
            else if("workspace".equals(chromeFocus)&&step<0)next=sections.size()-1;
            else for(int i=0;i<sections.size();i++)if(("section."+sections.get(i).id()).equals(chromeFocus)){next=i+step;break;}
            if(next>=0&&next<sections.size()){
                chromeFocus="section."+sections.get(next).id();
                railScroll=sectionRows.reveal(next);
                return true;
            }
        }
        for(int i=0;i<controls.size();i++)if(controls.get(i).id().equals(chromeFocus)){
            if(key==GLFW.GLFW_KEY_TAB){
                int step=(mods&GLFW.GLFW_MOD_SHIFT)!=0?-1:1;
                chromeFocus=controls.get(Math.floorMod(i+step,controls.size())).id();
                return true;
            }
            if(mods==0&&(key==GLFW.GLFW_KEY_ENTER||key==GLFW.GLFW_KEY_KP_ENTER||key==GLFW.GLFW_KEY_SPACE)){
                controls.get(i).action().run();
                return true;
            }
            break;
        }
        return false;
    }

    public boolean key(int key,int scan,int mods){
        session.actionContext().setCommandsActive(legacyCommands133&&selected==0);
        if(session.overlayManager().keyPressed(key,scan,mods)||session.overlayManager().shouldBlockGenericInput())return true;
        int commandModifiers=mods&(GLFW.GLFW_MOD_CONTROL|GLFW.GLFW_MOD_SHIFT|GLFW.GLFW_MOD_ALT|GLFW.GLFW_MOD_SUPER);
        if(key==GLFW.GLFW_KEY_P&&commandModifiers==(GLFW.GLFW_MOD_CONTROL|GLFW.GLFW_MOD_SHIFT)){
            return session.executeAction(StudioActions.VIEW_COMMAND_PALETTE);
        }
        if(commandModifiers==GLFW.GLFW_MOD_ALT&&(key==GLFW.GLFW_KEY_LEFT||key==GLFW.GLFW_KEY_RIGHT)){
            navigate(key==GLFW.GLFW_KEY_LEFT?history.back():history.forward(),false);
            return true;
        }
        if(key==GLFW.GLFW_KEY_J&&commandModifiers==GLFW.GLFW_MOD_CONTROL&&documentArea()){
            toggleOutput();
            return true;
        }
        if(key==GLFW.GLFW_KEY_F5&&commandModifiers==0&&nativeEditor133()&&frame!=null
                &&sourceEditor().hasProject()&&!sourceEditor().readOnly()){
            primaryAction(WorkbenchLayout.chrome(frame.toolbar(),true).run());
            return true;
        }
        if(key==GLFW.GLFW_KEY_B&&commandModifiers==(GLFW.GLFW_MOD_CONTROL|GLFW.GLFW_MOD_SHIFT)
                &&nativeEditor133()&&sourceEditor().canBuildGradle()){
            buildScript();
            return true;
        }
        if(key==GLFW.GLFW_KEY_F1&&commandModifiers==0){
            toggleHelp();
            return true;
        }
        if(key==GLFW.GLFW_KEY_F6&&(commandModifiers==0||commandModifiers==GLFW.GLFW_MOD_SHIFT)){
            if(cyclePaneFocus(commandModifiers!=0))return true;
        }
        if(keyboardControls(key,commandModifiers))return true;
        if(key==GLFW.GLFW_KEY_E&&commandModifiers==(GLFW.GLFW_MOD_CONTROL|GLFW.GLFW_MOD_SHIFT)&&!serverTool145()){
            return session.executeAction("genesis:scripts.reveal_file");
        }
        if(commandModifiers==GLFW.GLFW_MOD_CONTROL&&key==GLFW.GLFW_KEY_P){
            quickAccess();return true;
        }
        if(nativeEditor133()&&commandModifiers==(GLFW.GLFW_MOD_CONTROL|GLFW.GLFW_MOD_SHIFT)&&key==GLFW.GLFW_KEY_F){
            sourceEditor().searchProjectText();return true;
        }
        // Plain Find stays within the active help, logs or editor pane.
        // Scripts Help owns its input in both floating and docked layouts.
        if(prefs.helpOpen&&!settings&&session.focusManager().owner()==handbook()){
            if(key==256){if(!handbook().keyPressed(key,scan,mods))closeHelp();return true;}
            if(key!=295)return handbook().keyPressed(key,scan,mods);
        }
        if((nativeEditor133())&&session.focusManager().owner()==sourceEditor().logsPane()&&sourceEditor().logsPane().keyPressed(key,scan,mods))return true;
        if(serverTool145())return session.focusManager().owner()==development151&&development151.keyPressed(key,scan,mods);
        if(nativeEditor133()&&commandModifiers==GLFW.GLFW_MOD_CONTROL){
            switch(key){
                case GLFW.GLFW_KEY_F -> {sourceEditor().searchText();return true;}
                case GLFW.GLFW_KEY_G -> {sourceEditor().goToLine();return true;}
                case GLFW.GLFW_KEY_O -> {sourceEditor().searchOpenFiles();return true;}
            }
        }
        if(selected!=1&&!showSharedProject&&key==70&&(mods&3)==3){openProjectSearch();return true;}
        if(selected!=1&&key==80&&(mods&6)==6){nextPluginPanel();return true;}
        if(key==256&&helpFloating()){
            if(handbook().keyPressed(key,scan,mods))return true;
            closeHelp();return true;
        }
        if(helpFloating()&&key!=295&&session.focusManager().owner()==handbook())return handbook().keyPressed(key,scan,mods);
        if(selected==0&&!legacyCommands133&&key==296){commands.checkCommands133();return true;}
        if(key==256){var owner=session.focusManager().owner();return owner!=null&&visible().contains(owner)&&owner.keyPressed(key,scan,mods);}
        if(showProjectSearch&&session.focusManager().owner()==projectSearch&&key!=295)return projectSearch.keyPressed(key,scan,mods);
        if((showLinks||selected==4)&&session.focusManager().owner()==links&&links.keyPressed(key,scan,mods))return true;
        if(session.actions().executeByKey(key,mods,session.actionContext()))return true;
        MaredComponent owner=session.focusManager().owner();if(owner!=null&&visible().contains(owner))return owner.keyPressed(key,scan,mods);return false;
    }
    public boolean character(char c,int mods){if(session.overlayManager().charTyped(c,mods)||session.overlayManager().shouldBlockGenericInput())return true;var owner=session.focusManager().owner();return owner!=null&&visible().contains(owner)&&owner.charTyped(c,mods);}
}
