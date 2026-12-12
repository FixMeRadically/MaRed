package com.fixmer.mared.technology.workspace.live122;

import com.fixmer.genesis.technology.scripts.*;
import com.fixmer.genesis.technology.workspace.live122.WorkspaceSources125;
import com.fixmer.mared.gui2.framework.screen.MaredScreen;
import com.fixmer.mared.technology.editor.GenesisEditorVisuals;
import com.fixmer.mared.technology.server.setup.*;
import com.fixmer.mared.technology.workspace.WorkspacePickerScreen112;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.*;
import net.minecraft.client.gui.screens.*;
import net.minecraft.network.chat.Component;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;

/** Explicit local build of the server-approved input, then the existing paired publication workflow. */
public final class WorkspaceBuild125 extends MaredScreen {
    private final Screen previous;
    private final boolean once175;
    private final boolean applyAfterBuild;
    private final String deploymentFolder;
    private String wrappedLog175="";private int wrappedWidth175=-1;
    private List<net.minecraft.util.FormattedCharSequence> wrapped175=List.of();
    private final Map<String,String> context;
    private final WorkspaceClient122 client=new WorkspaceClient122();
    private final GradleBuildRunner runner=new GradleBuildRunner();
    private final ExecutorService io=Executors.newSingleThreadExecutor(r->{var t=new Thread(r,"workspace-build125");t.setDaemon(true);return t;});
    private WorkspaceSources125.Download download;
    private Path project;
    private GradleBuildRunner.Result result;
    private EditBox jdk,wrapper,task;
    private Button start,publish,back,remote152,device175,review175,cancelButton,options;
    private boolean remoteChoice152, showOptions;
    private int formX, formWidth, fieldWidth, logTop;
    private String buildTask="";
    private String jdkValue=System.getProperty("java.home"),wrapperValue="",taskValue="build",status="IDLE",log="";
    private boolean transferring,working;
    private volatile boolean closed;
    private int scroll;private boolean follow175=true;private long buildAt175,outputAt175;
    public WorkspaceBuild125(Screen previous,Map<String,String> context){this(previous,context,false,false);}
    public WorkspaceBuild125(Screen previous,Map<String,String> context,boolean once){this(previous,context,once,once);}
    public WorkspaceBuild125(Screen previous,Map<String,String> context,boolean once,boolean apply){
        super(once?Component.translatable("mared.scripts.apply_server_once171"):apply
                ?Component.translatable("mared.scripts.apply_server156"):tr("title"));
        this.once175=once;
        this.applyAfterBuild=apply;
        this.deploymentFolder=apply?InPlaceServerService104.folder():"";
        this.previous=previous;
        this.context=Map.copyOf(context);
        var preferences=DedicatedPanelService75.preferences();
        if(preferences.has("workspaceJdk125"))jdkValue=preferences.get("workspaceJdk125").getAsString();
        if(preferences.has("workspaceWrapper125"))wrapperValue=preferences.get("workspaceWrapper125").getAsString();
        if(preferences.has("workspaceTask125"))taskValue=preferences.get("workspaceTask125").getAsString();
    }
    private static Component tr(String key,Object...args){return Component.translatable("mared.workspace125."+key,args);}
    private void collect(){if(jdk!=null){jdkValue=jdk.getValue().trim();wrapperValue=wrapper.getValue().trim();taskValue=task.getValue().trim();}}
    private EditBox field(int y,String key,String value){
        var box=addRenderableWidget(new EditBox(font,formX+formWidth-fieldWidth,y,fieldWidth,18,tr(key)));
        box.setMaxLength(2048);
        box.setValue(value);
        return box;
    }

    private Button control(int x,int y,int w,String key,Runnable action,boolean primary){
        return addRenderableWidget(button151(tr(key),button->action.run(),primary).bounds(x,y,Math.max(1,w),20).build());
    }

    @Override protected void init(){
        collect();
        jdk=wrapper=task=null;
        start=publish=remote152=device175=review175=cancelButton=options=null;
        client.attach();
        formWidth=Math.min(740,Math.max(1,width-24));
        formX=(width-formWidth)/2;
        fieldWidth=formWidth-Math.min(132,formWidth/3);
        if(width<240||height<148){
            back=control(formX,height-24,formWidth,"back",this::onClose,false);
            return;
        }

        int third=(formWidth-8)/3;
        int x=formX;
        review175=control(x,49,third,"review175",this::openReview,false);
        device175=control(x+third+4,49,third,"device175",this::copyDeviceCommand,false);
        options=control(x+(third+4)*2,49,formWidth-2*(third+4),
                showOptions?"options_hide":"options",()->{
                    showOptions=!showOptions;
                    rebuildWidgets();
                },false);
        if(showOptions&&height>=211){
            jdk=field(76,"jdk",jdkValue);
            wrapper=field(99,"wrapper",wrapperValue);
            wrapper.setHint(tr("wrapper_auto126"));
            task=field(122,"task",taskValue);
        }
        logTop=jdk!=null?163:89;
        int footer=height-29, backWidth=Math.min(84,formWidth/3);
        int primaryWidth=Math.min(164,formWidth-backWidth-8);
        int primaryX=x+formWidth-primaryWidth;
        start=control(primaryX,footer,primaryWidth,"start_short",()->{
            collect();
            minecraft.setScreen(new ConfirmScreen(yes->{
                minecraft.setScreen(this);
                if(yes)begin();
            },tr("start_short"),tr("confirm")));
        },true);
        publish=control(primaryX,footer,primaryWidth,applyAfterBuild?"apply175":"publish",()->{
            remoteChoice152=false;
            selectArtifact();
        },true);
        cancelButton=control(primaryX,footer,primaryWidth,"cancel175",runner::stop,false);
        back=control(x,footer,backWidth,"back",this::onClose,false);
        int middle=primaryX-x-backWidth-8;
        if(!once175){
            int remoteY=middle>=70?footer:height-52;
            int remoteW=middle>=70?middle:formWidth;
            int remoteX=middle>=70?x+backWidth+4:x;
            remote152=addRenderableWidget(button151(Component.translatable("mared.scripts.remote_test152"),ignored->{
                String unavailable=RemoteTestScreen152.unavailable154();
                if(!unavailable.isEmpty()){
                    status=Component.translatable(unavailable).getString();
                    return;
                }
                remoteChoice152=true;
                selectArtifact();
            }).bounds(remoteX,remoteY,remoteW,20).build());
        }
        updateButtons();
    }

    private void copyDeviceCommand(){
        if(com.fixmer.mared.technology.permissions.MaopClient153.fingerprint().isEmpty())return;
        String command=com.fixmer.mared.technology.permissions.MaopClient153.command();
        minecraft.keyboardHandler.setClipboard(command);
        status="DEVICE_COMMAND_COPIED";
    }
    private void openReview(){
        if(busy())return;
        send("VIEW",Map.of(),data->{
            var controller=new WorkspaceScreen122(this);
            controller.init(minecraft,width,height);
            controller.adopt131(data);
            minecraft.setScreen(new WorkspaceReview122(controller,data,this));
        });
    }
    boolean running131(){return busy();}
    private boolean busy(){return working||transferring||runner.busy()||client.busy();}
    private void fail(String text){working=transferring=false;status=text;}
    private void send(String op,Map<String,String> fields,java.util.function.Consumer<Map<String,String>> done){if(!client.connected()){fail("DISCONNECTED");return;}client.send(WorkspaceClient122.request(op,context.get("project"),fields),d->{if(!d.getOrDefault("result","").equals("OK")){fail(d.getOrDefault("result","INVALID"));return;}if(!Objects.equals(context.get("store"),d.get("store"))||!Objects.equals(context.get("actor"),d.get("actor"))){fail("IDENTITY_CHANGED");return;}try{done.accept(d);}catch(Exception e){fail(e.toString());}});}
    private void begin(){
        if ("COMMANDS".equals(context.get("mode133"))) { fail("COMMANDS_NO_BUILD"); return; }
        if(busy()||closed)return;result=null;project=null;download=null;log="";follow175=true;scroll=0;
        try{BuildTools.javaHome(jdkValue);if(!wrapperValue.isBlank())BuildTools.wrapperJar(wrapperValue);if(!GradleBuildRunner.validTask(taskValue))throw new IllegalArgumentException("TASK");}catch(Exception e){fail(e.toString());return;}
        var prefs=DedicatedPanelService75.preferences();prefs.addProperty("workspaceJdk125",jdkValue);prefs.addProperty("workspaceWrapper125",wrapperValue);prefs.addProperty("workspaceTask125",taskValue);DedicatedPanelService75.save(prefs);
        buildTask=taskValue;transferring=true;status="DOWNLOADING";send("BUILD_SOURCE",Map.of(),d->{download=new WorkspaceSources125.Download(d.get("sourceHash"),d.get("sourceFiles"));next();});
    }
    private void next(){
        if(closed)return;var entry=download.next();if(entry==null){
            send("BUILD_SOURCE",Map.of(),d->{if(!download.hash().equals(d.get("sourceHash"))){fail("STALE_RELEASE");return;}transferring=false;working=true;status="MATERIALIZING";String selectedJdk=jdkValue,selectedWrapper=wrapperValue,selectedTask=buildTask;
                io.execute(()->{try{Path p=download.materialize(Minecraft.getInstance().gameDirectory.toPath().resolve("genesis/workspace-builds125"));var tools=new GradleBuildRunner.Settings(BuildTools.javaHome(selectedJdk),selectedWrapper.isBlank()?com.fixmer.genesis.technology.workspace.live122.WorkspaceProject126.wrapper(Minecraft.getInstance().gameDirectory.toPath().resolve("config/mared/workspace-wrapper126")):BuildTools.wrapperJar(selectedWrapper),GradleBuildRunner.workspaceCache175());Minecraft.getInstance().execute(()->{working=false;if(closed)return;project=p;status="BUILDING";if(!runner.start(p,tools,selectedTask,new GradleBuildRunner.Options(1_800_000,1)))fail("BUILD_BUSY");else buildAt175=outputAt175=System.nanoTime();});}catch(Exception e){Minecraft.getInstance().execute(()->fail(e.toString()));}});
            });return;
        }
        int offset=download.offset();send("BUILD_CHUNK",Map.of("hash",download.hash(),"path",entry.path(),"offset",Integer.toString(offset)),d->{if(!download.hash().equals(d.get("sourceHash"))||!Integer.toString(offset).equals(d.get("offset")))throw new IllegalArgumentException("CHUNK");download.accept(d.get("path"),offset,d.get("chunk"));next();});
    }
    private boolean canPublish(){
        return client.connected()&&result!=null&&result.status()==GradleBuildRunner.Status.SUCCESS;
    }
    private boolean sameDeployment(){
        return !applyAfterBuild||deploymentFolder.isBlank()||deploymentFolder.equals(InPlaceServerService104.folder());
    }
    private void selectArtifact(){
        if(busy()||!canPublish())return;
        if(!remoteChoice152&&!sameDeployment()){fail("SERVER_CHANGED");return;}
        var mods=result.inventory().artifacts().stream()
                .filter(artifact->Set.of("mod","mod_embedded").contains(artifact.kind())).toList();
        if(mods.isEmpty()){fail("NO_MOD_ARTIFACT");return;}
        if(mods.size()==1){snapshot(mods.getFirst());return;}
        var choices=mods.stream().map(artifact->new WorkspacePickerScreen112.Item(artifact.path(),()->snapshot(artifact))).toList();
        minecraft.setScreen(new WorkspacePickerScreen112(this,tr("artifact"),choices));
    }
    private void snapshot(BuildArtifacts.Artifact artifact){
        if(busy()||closed)return;
        if(!remoteChoice152&&!sameDeployment()){fail("SERVER_CHANGED");return;}
        transferring=true;status="VERIFYING";
        send("PUBLISH_CHECK131",Map.of("hash",download.hash()),d->{if(!download.hash().equals(d.get("sourceHash"))){fail("STALE_RELEASE");return;}
            transferring=false;
            working=true;
            boolean remote=remoteChoice152;
            io.execute(()->{
                try {
                    for(var file:download.verified().values()) {
                        if(!Arrays.equals(file.bytes(),Files.readAllBytes(project.resolve(file.path()))))
                            throw new IllegalStateException("APPROVED_SOURCE_CHANGED");
                    }
                    var snapshot=BuildSnapshot84.create(project,context.get("project"),buildTask,result,artifact,
                            project.getParent().resolve("exports"),()->closed);
                    Minecraft.getInstance().execute(()->{
                        working=false;
                        if(closed)return;
                        if(!remote&&!sameDeployment()){fail("SERVER_CHANGED");return;}
                        status="SNAPSHOT_READY";
                        if(remote)minecraft.setScreen(new RemoteTestScreen152(this,snapshot));
                        else if(applyAfterBuild)minecraft.setScreen(AutoDeploymentScreen156.applying(this,snapshot,once175));
                        else minecraft.setScreen(new AutoDeploymentScreen156(this,snapshot,once175));
                    });
                } catch(Exception failed) {
                    Minecraft.getInstance().execute(()->fail(failed.toString()));
                }
            });
        });
    }
    private String status175(){String value=tr("status175."+status).getString();if(value.equals("mared.workspace125.status175."+status))value=status;if(runner.busy()&&buildAt175!=0){long now=System.nanoTime();value+=" · "+tr("elapsed175",(now-buildAt175)/1_000_000_000L).getString();if(now-outputAt175>15_000_000_000L)value+=" · "+tr("quiet175",(now-outputAt175)/1_000_000_000L).getString();}return value;}
    private void updateButtons(){
        if(start==null)return;
        boolean busy=busy();
        boolean connected=client.connected();
        device175.active=!com.fixmer.mared.technology.permissions.MaopClient153.fingerprint().isEmpty();
        review175.active=!busy&&connected&&(!context.containsKey("panels131")
                ||Arrays.asList(context.get("panels131").split(",")).contains("RELEASES"));
        boolean built=result!=null&&result.status()==GradleBuildRunner.Status.SUCCESS;
        cancelButton.visible=runner.busy();
        cancelButton.active=cancelButton.visible;
        start.visible=!built&&!cancelButton.visible;
        start.active=!busy&&connected;
        publish.visible=built&&!cancelButton.visible;
        publish.active=!busy&&built&&connected;
        if(remote152!=null){
            remote152.visible=built;
            remote152.active=!busy&&built&&connected;
        }
        options.active=height>=211;
        back.active=!working;
        if(jdk!=null)for(var field:List.of(jdk,wrapper,task))field.setEditable(!busy);
    }
    @Override public void tick(){
        client.tick();
        if(transferring&&!client.busy()&&!client.connected())fail("DISCONNECTED");
        else if(transferring&&!client.busy()&&Set.of("UNKNOWN","INVALID","IDENTITY_CHANGED","STORE_CHANGED").contains(client.result()))
            fail(client.result());
        String output=runner.drainOutput();
        if(!output.isEmpty()){
            outputAt175=System.nanoTime();
            log=tail(log+normalizeLog(output));
        }
        runner.poll(outcome->{
            result=outcome;
            status=outcome.status().name();
            log=tail(normalizeLog(outcome.output()));
            if(applyAfterBuild&&outcome.status()==GradleBuildRunner.Status.SUCCESS){
                if(!canPublish()){fail("DENIED");return;}
                remoteChoice152=false;
                selectArtifact();
            }
        });
        updateButtons();
    }
    private static String normalizeLog(String output){return output.replace("\r\n","\n").replace('\r','\n');}
    private static String tail(String output){return output.substring(Math.max(0,output.length()-65536));}
    @Override public void removed(){collect();if(transferring||working||runner.busy()){closed=true;transferring=false;runner.close();io.shutdown();}client.detach();}
    @Override public void onClose(){if(working)return;closed=true;transferring=false;runner.close();io.shutdown();minecraft.setScreen(previous);}
    @Override public boolean isPauseScreen(){return false;}
    @Override public boolean mouseScrolled(double x,double y,double dx,double dy){if(dy>0)follow175=false;scroll=Math.max(0,scroll+(int)(-dy*3));return true;}
    @Override public void render(GuiGraphics g,int mx,int my,float dt){
        header151(g,title,formX);
        if(start!=null){
            int right=formX+formWidth;
            int statusColor=canPublish()?GenesisEditorVisuals.success():GenesisEditorVisuals.text();
            g.drawString(font,font.plainSubstrByWidth(status175(),formWidth),formX,34,statusColor,false);
            if(jdk!=null){
                int labelWidth=Math.max(0,formWidth-fieldWidth-4);
                String[] fields={"jdk","wrapper","task"};
                for(int i=0;i<fields.length;i++){
                    g.drawString(font,font.plainSubstrByWidth(tr(fields[i]).getString(),labelWidth),
                            formX,81+23*i,GenesisEditorVisuals.dim(),false);
                }
            }
            int logBottom=height-(remote152!=null&&remote152.visible&&remote152.getY()!=back.getY()?58:35);
            if(logBottom>logTop){
                g.drawString(font,tr("output"),formX,logTop-13,GenesisEditorVisuals.dim(),false);
                g.fill(formX,logTop,right,logBottom,GenesisEditorVisuals.sunken());
                g.fill(formX,logTop,right,logTop+1,GenesisEditorVisuals.edge());
                renderLog(g,logBottom);
            }
        }
        super.render(g,mx,my,dt);
    }

    private void renderLog(GuiGraphics g,int bottom){
        if(wrappedWidth175!=formWidth||!wrappedLog175.equals(log)){
            var wrapped=new ArrayList<net.minecraft.util.FormattedCharSequence>();
            for(String line:log.split("\n")){
                wrapped.addAll(font.split(Component.literal(line),Math.max(1,formWidth-12)));
            }
            wrapped175=List.copyOf(wrapped);
            wrappedWidth175=formWidth;
            wrappedLog175=log;
        }
        int visible=Math.max(0,(bottom-logTop-8)/12);
        int end=Math.max(0,wrapped175.size()-visible);
        if(follow175||scroll>=end){
            follow175=true;
            scroll=end;
        }
        g.enableScissor(formX,logTop,formX+formWidth,bottom);
        try{
            for(int i=0;i<visible&&scroll+i<wrapped175.size();i++){
                g.drawString(font,wrapped175.get(scroll+i),formX+6,logTop+5+i*12,GenesisEditorVisuals.text(),false);
            }
        }finally{g.disableScissor();}
    }
}
