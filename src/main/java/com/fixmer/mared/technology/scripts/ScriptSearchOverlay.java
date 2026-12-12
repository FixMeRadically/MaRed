package com.fixmer.mared.technology.scripts;

import com.fixmer.genesis.technology.scripts.ScriptSearch;
import com.fixmer.genesis.technology.editor.EditorLayout.Rect;
import com.fixmer.genesis.technology.editor.WorkbenchLayout;
import com.fixmer.genesis.technology.editor.WorkbenchTheme.Role;
import com.fixmer.mared.technology.editor.WorkbenchPaint;
import com.fixmer.mared.MaredLang;
import com.fixmer.mared.gui2.framework.overlay.*;
import com.fixmer.mared.gui2.framework.render.TextUtils;
import com.fixmer.mared.technology.editor.EditorDialogStyle;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Consumer;

/** Keyboard-first search over a captured project list or open-document snapshot. */
public final class ScriptSearchOverlay implements Overlay {
    @FunctionalInterface public interface SearchJob {ScriptSearch.Result run(String query,java.util.function.BooleanSupplier cancelled)throws Exception;}
    public record Mode(String label, boolean enabled, Consumer<String> select) {}
    private List<Mode> modes=List.of();
    private int modeIndex;
    private List<Rect> modeBounds=List.of();
    private boolean laidOut;
    public ScriptSearchOverlay modes(int current,List<Mode> values){modes=List.copyOf(values);modeIndex=modes.isEmpty()?0:Math.max(0,Math.min(current,modes.size()-1));return this;}
    private final SearchJob job;
    private final String title;
    private final int accent;
    private final Consumer<ScriptSearch.Hit> selected;
    private final ThreadPoolExecutor worker=new ThreadPoolExecutor(1,1,0,TimeUnit.MILLISECONDS,new ArrayBlockingQueue<>(1),r->{var t=new Thread(r,"Genesis Scripts search");t.setDaemon(true);return t;});
    private java.util.concurrent.atomic.AtomicBoolean cancellation=new java.util.concurrent.atomic.AtomicBoolean();
    private final EditBox query;
    private Future<ScriptSearch.Result> pending;
    private List<ScriptSearch.Hit> rows=List.of();
    private String pendingQuery="",message="";
    private boolean dirty=true,limited,closeRequested;
    private volatile boolean closed;
    private long due;
    private int index,scroll,x,y,w,h,listY,listBottom,visible=1;
    public ScriptSearchOverlay(String title,List<String> files,String path,String source,String initial,int accent,Consumer<ScriptSearch.Hit> selected) {
        this(title,snapshotJob(files,path,source),source==null,initial,accent,selected);
    }
    private static SearchJob snapshotJob(List<String> files,String path,String source){
        var snapshot=List.copyOf(files);
        return source==null?(value,stop)->ScriptSearch.files(snapshot,value,stop):(value,stop)->ScriptSearch.text(path,source,value,stop);
    }
    private final boolean browse;
    public ScriptSearchOverlay(String title,SearchJob job,boolean browse,String initial,int accent,Consumer<ScriptSearch.Hit> selected) {
        this.title=title;this.job=job;this.browse=browse;this.accent=accent;this.selected=selected;
        query=new EditBox(Minecraft.getInstance().font,0,0,80,18,Component.literal(tr("search_query")));
        query.setMaxLength(ScriptSearch.MAX_QUERY);query.setBordered(false);query.setHint(Component.literal(tr("search_query")));
        query.setResponder(value->{dirty=true;due=System.nanoTime()+120_000_000L;rows=List.of();index=scroll=0;limited=false;message="";cancellation.set(true);if(pending!=null){pending.cancel(true);worker.remove((Runnable)pending);pending=null;}});
        query.setValue(initial);query.setFocused(true);
    }
    private static String tr(String key){return MaredLang.get("mared.scripts."+key);}
    @Override public OverlayLayer layer(){return OverlayLayer.MODAL;}
    @Override public boolean isInputBarrier(){return true;}
    @Override public boolean consumeCloseRequest(){boolean value=closeRequested;closeRequested=false;return value;}
    @Override public void onClose(){if(closed)return;closed=true;cancellation.set(true);if(pending!=null)pending.cancel(true);worker.shutdownNow();}
    private void poll() {
        if(closed)return;
        if(dirty&&System.nanoTime()>=due) {
            dirty=false;String value=query.getValue();pendingQuery=value;
            cancellation=new java.util.concurrent.atomic.AtomicBoolean();var stop=cancellation;
            try{worker.purge();pending=worker.submit(()->job.run(value,()->closed||stop.get()||Thread.currentThread().isInterrupted()));}
            catch(RejectedExecutionException busy){if(!closed){dirty=true;due=System.nanoTime()+120_000_000L;}}
        }
        if(pending!=null&&pending.isDone()) {
            var task=pending;pending=null;
            try {var result=task.get();if(pendingQuery.equals(query.getValue())){rows=result.hits();limited=result.limited();message=result.errors().isEmpty()?"":tr("search_read_errors")+": "+result.errors().size()+" · "+result.errors().keySet().iterator().next();reveal();}}
            catch(CancellationException ignored){}
            catch(InterruptedException bad){Thread.currentThread().interrupt();}
            catch(ExecutionException bad){message=Objects.toString(bad.getCause().getMessage(),bad.getCause().toString());}
        }
    }
    private void reveal(){index=Math.max(0,Math.min(index,Math.max(0,rows.size()-1)));if(index<scroll)scroll=index;if(index>=scroll+visible)scroll=index-visible+1;scroll=Math.max(0,Math.min(scroll,Math.max(0,rows.size()-visible)));}
    private void accept(){if(!rows.isEmpty()){selected.accept(rows.get(index));closeRequested=true;}}
    @Override public void render(GuiGraphics g,Font font,int screenW,int screenH,int mx,int my) {
        poll();w=Math.min(620,Math.max(1,screenW-16));y=Math.min(23,Math.max(8,screenH/5));
        h=Math.min(430,Math.max(1,screenH-y-8));x=(screenW-w)/2;
        var style=EditorDialogStyle.active(accent);g.fill(0,0,screenW,screenH,0x88000000);style.panel(g,x,y,w,h);
        laidOut=w>=150&&h>=78;
        if(!laidOut){
            g.drawString(font,TextUtils.ellipsize(font,tr("search_resize"),Math.max(1,w-16)),x+8,y+20,style.muted(),false);
            return;
        }
        query.setX(x+12);query.setY(y+9);query.setWidth(Math.max(1,w-24));
        query.setTextColor(style.text());query.setTextColorUneditable(style.muted());
        g.fill(x+8,y+4,x+w-8,y+25,style.input());query.render(g,mx,my,0);
        modeBounds=h>=119?WorkbenchLayout.searchModes(new Rect(x+8,y+27,w-16,36),modes.size()):List.of();
        for(int i=0;i<modeBounds.size();i++){
            var mode=modes.get(i);var bounds=modeBounds.get(i);
            WorkbenchPaint.control(g,font,bounds,mode.label(),i==modeIndex?Role.PRIMARY:Role.QUIET,
                    mode.enabled(),bounds.contains(mx,my),false);
        }
        int statusY=modeBounds.isEmpty()?y+29:modeBounds.getLast().bottom()+3;
        String status=dirty||pending!=null?tr("search_loading"):rows.size()+""+(limited?" · "+tr("search_limit"):"");
        g.drawString(font,TextUtils.ellipsize(font,message.isEmpty()?title+" · "+status:message,w-16),
                x+8,statusY,style.muted(),false);
        listY=statusY+12;listBottom=y+h-16;visible=Math.max(1,(listBottom-listY)/21);reveal();
        g.enableScissor(x+8,listY,x+w-8,listBottom);
        try {
            if(rows.isEmpty()&&!dirty&&pending==null){
                String empty=tr(!browse&&query.getValue().isEmpty()?"search_query":"search_empty");
                g.drawString(font,TextUtils.ellipsize(font,empty,w-24),x+12,listY+3,style.muted(),false);
            }
            for(int i=scroll;i<Math.min(rows.size(),scroll+visible);i++) {
                int top=listY+(i-scroll)*21;var hit=rows.get(i);
                if(i==index||mx>=x+8&&mx<x+w-8&&my>=top&&my<top+21)
                    g.fill(x+8,top,x+w-8,top+21,i==index?style.selection():style.hover());
                String label=hit.path()+(hit.line()<0?"":":"+(hit.line()+1)+":"+(hit.column()+1));
                g.drawString(font,TextUtils.ellipsize(font,label,w-24),x+12,top+2,style.text(),false);
                if(hit.line()>=0)g.drawString(font,TextUtils.ellipsize(font,hit.preview(),w-24),x+12,top+11,style.muted(),false);
            }
        }finally{g.disableScissor();}
        g.drawString(font,TextUtils.ellipsize(font,tr("search_keys"),w-16),x+8,y+h-12,style.muted(),false);
    }
    private void switchMode(int target){
        if(target<0||target>=modes.size()||target==modeIndex)return;
        var mode=modes.get(target);
        if(mode.enabled()){closeRequested=true;mode.select().accept(query.getValue());}
    }
    @Override public boolean mouseClicked(double mx,double my,int button) {
        if(mx<x||mx>=x+w||my<y||my>=y+h){closeRequested=true;return true;}
        if(!laidOut||button!=0)return true;
        for(int i=0;i<modeBounds.size();i++)if(modeBounds.get(i).contains(mx,my)){switchMode(i);return true;}
        if(mx>=x+8&&mx<x+w-8&&my>=listY&&my<listBottom){
            int clicked=((int)my-listY)/21;
            if(clicked<visible&&scroll+clicked<rows.size()){index=scroll+clicked;accept();}
        }else query.mouseClicked(mx,my,button);
        query.setFocused(true);
        return true;
    }
    @Override public boolean mouseScrolled(double mx,double my,double dx,double dy){index+=dy<0?3:dy>0?-3:0;reveal();return true;}
    @Override public boolean charTyped(char c,int modifiers){
        if(c=='>'&&modeIndex==0&&query.getValue().isEmpty()&&modes.size()>5&&modes.get(5).enabled())switchMode(5);
        else query.charTyped(c,modifiers);
        return true;
    }
    @Override public boolean keyPressed(int key,int scan,int modifiers) {
        poll();
        if((modifiers&2)!=0&&!modes.isEmpty()){
            int target=key==80?((modifiers&1)!=0?5:0):key==70?((modifiers&1)!=0?2:1):key==71?3:key==79?4:-1;
            if(target>=0&&target<modes.size()){switchMode(target);return true;}
        }
        if(key==256)closeRequested=true;
        else if(key==257||key==335){if(laidOut)accept();}
        else if((modifiers&3)==0&&(key==264||key==265||key==266||key==267)){
            index+=(key==264?1:key==265?-1:key==267?visible:-visible);reveal();
        }else if(key==258&&!modes.isEmpty()){
            int step=(modifiers&1)!=0?-1:1;
            for(int i=1;i<modes.size();i++){
                int next=Math.floorMod(modeIndex+step*i,modes.size());
                if(modes.get(next).enabled()){switchMode(next);break;}
            }
        }else query.keyPressed(key,scan,modifiers);
        return true;
    }
}
