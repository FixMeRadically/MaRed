package com.fixmer.mared.technology.server.setup;

import com.fixmer.genesis.technology.editor.EditorLayout.Rect;
import com.fixmer.genesis.technology.server.remote.ServerControl;
import com.fixmer.genesis.technology.server.remote.ServerView105;
import com.fixmer.mared.gui2.framework.screen.MaredScreen;
import com.fixmer.mared.technology.editor.GenesisEditorVisuals;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Set;

/** The selected server and its current primary action. */
public final class ServerWorkspaceScreen156 extends MaredScreen {
 private final Screen previous;
 private Button primary,more;
 private Rect overview;

 public ServerWorkspaceScreen156(Screen previous){super(tr("title"));this.previous=previous;}
 private static Component tr(String key,Object...args){return Component.translatable("mared.server156."+key,args);}

 private void choose(){
  String folder=InPlaceServerService104.folder();
  Path start=folder.isBlank()?minecraft.gameDirectory.toPath():Path.of(folder);
  open151(new LocalPickerScreen68(parent151(this),true,start,path->{
   InPlaceServerService104.folder(path.toString());
   InPlaceServerService104.poll(path.toString());
  }));
 }
 @Override protected void init(){serverControls();}
 private void serverControls(){
  int w=Math.min(490,Math.max(1,width-24)),x=(width-w)/2;
  overview=new Rect(x,44,w,128);
  primary=addRenderableWidget(button151(tr("choose"),button->primaryAction(),true)
          .bounds(x+12,128,Math.max(1,w-58),22).build());
  more=addRenderableWidget(button151(Component.literal("…"),button->openActions())
          .bounds(x+w-41,128,29,22).build());
  more.setTooltip(Tooltip.create(tr("actions")));
  if(!embedded151())addRenderableWidget(button151(tr("back"),button->onClose()).bounds(x,height-28,w,20).build());
  tick();
 }

 private ServerView105.Controls controls(ServerControl.Snapshot state){
  return ServerView105.controls(state.view(),!state.folder().isBlank(),state.busy(),state.working(),
          InPlaceServerService104.canJoin128());
 }

 private void primaryAction(){
  String folder=InPlaceServerService104.folder();
  var control=controls(InPlaceServerService104.snapshot());
  if(!control.enabled())return;
  if(control.primary()!=ServerView105.PrimaryAction.SELECT&&!InPlaceServerService104.matchesFolder128(folder))return;
  switch(control.primary()){
   case RECOVER -> open151(new InPlaceAdvanced104(parent151(this),folder,false));
   case JOIN -> InPlaceServerService104.join128(parent151(this));
   case ACTIONS -> openActions();
   case START -> InPlaceServerService104.action(folder,"start");
   case SELECT -> choose();
  }
 }

 private void openActions(){
  String folder=InPlaceServerService104.folder();
  open151(new ServerActions(InPlaceServerService104.matchesFolder128(folder)?folder:""));
 }

 private final class ServerActions extends MaredScreen {
  private String folder;
  private Button stop,restart;
  ServerActions(String folder){super(tr("actions"));this.folder=folder;}
  @Override protected void init(){
   int w=Math.min(400,Math.max(1,width-24)),x=(width-w)/2;
   record Entry(Component label,Runnable action){}
   var items=new ArrayList<Entry>();
   stop=restart=null;
   if(!folder.isBlank()){
    items.add(new Entry(tr("stop_short"),()->control("stop")));
    items.add(new Entry(tr("restart"),()->control("restart")));
    items.add(new Entry(tr("deployment"),()->minecraft.setScreen(new AutoDeploymentScreen156(this,null))));
    items.add(new Entry(tr("connection_short"),()->minecraft.setScreen(new ServerConnectionScreen156(this))));
    items.add(new Entry(tr("manage_tools"),()->open151(new ServerToolsScreen116(this,false,folder))));
    items.add(new Entry(tr("diagnostics"),()->minecraft.setScreen(new InPlaceAdvanced104(this,folder,false))));
   }
   if(DedicatedPanelService75.hasRemote())
    items.add(new Entry(tr("connected_management"),()->minecraft.setScreen(new ServerRouteScreen116(this))));
   if(!SimpleServerService103.pref("root").isBlank())
    items.add(new Entry(tr("legacy_management"),()->open151(new SimpleServerScreen103(this,true))));
   items.add(new Entry(tr("legacy_recovery"),()->open151(RecoveryScreen77.fromServerMenu(this))));
   items.add(new Entry(tr("choose"),this::chooseFromActions));
   int columns=height>=37+24*items.size()+29?1:2;
   int itemWidth=(w-4*(columns-1))/columns;
   int rows=(items.size()+columns-1)/columns;
   int spacing=Math.max(12,Math.min(24,(height-63)/rows));
   for(int i=0;i<items.size();i++){
    var item=items.get(i);
    var control=addRenderableWidget(button151(item.label(),b->item.action().run())
            .bounds(x+(i%columns)*(itemWidth+4),36+(i/columns)*spacing,
                    Math.max(1,itemWidth),Math.min(20,spacing-3)).build());
    if(!folder.isBlank()&&i==0)stop=control;
    else if(!folder.isBlank()&&i==1)restart=control;
   }
   addRenderableWidget(button151(tr("back"),b->onClose()).bounds(x,height-24,w,18).build());
   tick();
  }
  private void chooseFromActions(){
   var initial=folder.isBlank()?minecraft.gameDirectory.toPath():Path.of(folder);
   minecraft.setScreen(new LocalPickerScreen68(this,true,initial,selected->{
    folder=selected.toString();
    InPlaceServerService104.folder(folder);
    InPlaceServerService104.poll(folder);
   }));
  }
  private void control(String action){
   minecraft.setScreen(new net.minecraft.client.gui.screens.ConfirmScreen(yes->{
    minecraft.setScreen(this);
    if(yes&&InPlaceServerService104.matchesFolder128(folder)
            &&folder.equals(InPlaceServerService104.folder())){
     InPlaceServerService104.action(folder,action);
     onClose();
    }
   },tr(action.equals("stop")?"stop_short":"restart"),tr(action+"_confirm")));
  }
  @Override public void tick(){
   if(stop==null||restart==null)return;
   if(!folder.equals(InPlaceServerService104.folder())){
    stop.active=restart.active=false;
    return;
   }
   InPlaceServerService104.poll(folder);
   var state=InPlaceServerService104.snapshot();
   boolean same=InPlaceServerService104.matchesFolder128(folder);
   var control=controls(state);
   stop.active=same&&control.canStop();
   restart.active=same&&control.canRestart();
  }
  @Override public void onClose(){
   minecraft.setScreen(parent151(ServerWorkspaceScreen156.this));
  }
  @Override public boolean isPauseScreen(){return false;}
  @Override public void render(GuiGraphics g,int mx,int my,float dt){
   header151(g,title,12);
   super.render(g,mx,my,dt);
  }
 }

 @Override public void tick(){
  if(primary==null)return;
  InPlaceServerService104.poll(InPlaceServerService104.folder());
  var state=InPlaceServerService104.snapshot();
  var control=controls(state);
  var label=tr(switch(control.primary()){
   case SELECT -> "choose";
   case RECOVER -> "recovery_short";
   case JOIN -> "join_short";
   case ACTIONS -> "actions";
   case START -> "start_short";
  });
  if(!primary.getMessage().equals(label))primary.setMessage(label);
  primary.active=control.enabled();
  more.visible=control.primary()!=ServerView105.PrimaryAction.ACTIONS
          &&(control.showMore()||control.primary()==ServerView105.PrimaryAction.SELECT);
  more.active=more.visible;
  if(overview!=null)primary.setWidth(Math.max(1,overview.width()-(more.visible?58:24)));
 }

 @Override public void onClose(){open151(previous);}
 @Override public boolean isPauseScreen(){return false;}
 @Override public void render(GuiGraphics graphics,int mx,int my,float delta){
  header151(graphics,title,12);
  if(overview!=null)renderOverview(graphics,InPlaceServerService104.snapshot());
  super.render(graphics,mx,my,delta);
 }
 private void renderOverview(GuiGraphics g,ServerControl.Snapshot state){
  var view=state.view();
  var card=overview;
  GenesisEditorVisuals.face(g,card,GenesisEditorVisuals.panel(),false);
  int x=card.x()+12,available=Math.max(1,card.width()-24);
  String phase=view.phase();
  int indicator=view.failed()?GenesisEditorVisuals.warn():phase.equals("RUNNING")?GenesisEditorVisuals.success():GenesisEditorVisuals.accent();
  g.fill(x,card.y()+14,x+5,card.y()+19,indicator);
  String name=tr("status."+phase).getString();
  g.drawString(font,font.plainSubstrByWidth(name,Math.max(0,available-13)),x+13,card.y()+12,GenesisEditorVisuals.text(),false);
  if(!state.folder().isBlank()){
   String path=com.fixmer.mared.gui2.framework.render.TextUtils.ellipsize(font,state.folder(),available);
   g.drawString(font,path,x,card.y()+31,GenesisEditorVisuals.dim(),false);
  }
  String detail;
  int detailColor=GenesisEditorVisuals.dim();
  if(state.working()){
   detail=tr("operating").getString();
  }else if(state.waiting()){
   detail=tr("queued").getString();
  }else{
   String error=state.result();
   if(Set.of("","DONE","QUEUED","REPORT_SAVED").contains(error))error=view.error();
   if(!error.isBlank()){
    detail=Component.translatable("mared.server104.error."+ServerView105.hint(error)).getString();
    detailColor=GenesisEditorVisuals.warn();
   }else if(state.target()!=null){
    detail=tr("address",state.target().address()).getString();
   }else{
    detail=tr("help."+phase).getString();
    if(detail.startsWith("mared.server156.help."))detail="";
   }
  }
  int dy=card.y()+49;
  for(var row:font.split(Component.literal(detail),available)){
   if(dy>card.y()+72)break;
   g.drawString(font,row,x,dy,detailColor,false);
   dy+=font.lineHeight+2;
  }
 }
}
