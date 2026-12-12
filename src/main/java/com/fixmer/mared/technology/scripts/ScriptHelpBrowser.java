package com.fixmer.mared.technology.scripts;

import com.fixmer.genesis.technology.editor.EditorLayout.Rect;
import com.fixmer.genesis.technology.editor.NavigationHistory;
import com.fixmer.genesis.technology.editor.WorkbenchTheme;
import com.fixmer.genesis.technology.editor.WorkbenchTheme.Role;
import com.fixmer.mared.MaredLang;
import com.fixmer.mared.gui2.framework.core.MaredComponent;
import com.fixmer.mared.gui2.framework.core.MaredRenderContext;
import com.fixmer.mared.gui2.framework.render.TextUtils;
import com.fixmer.mared.technology.editor.WorkbenchPaint;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static com.fixmer.mared.technology.editor.GenesisEditorVisuals.*;

/** Offline help with a topic index, page navigation and examples of workbench controls. */
public final class ScriptHelpBrowser extends MaredComponent {
    private static final int TOPIC_HEIGHT=28;
    private record Hit(Rect area,Runnable action) {}
    private record Section(ScriptHelpManual.Block block,List<String> lines,int y,int height) {}
    private record Page(String article,int width,Font font,List<String> title,List<String> summary,
                        List<Section> sections,int intro,int height) {}

    private final NavigationHistory<String> history=new NavigationHistory<>(64);
    private final Set<String> bookmarks=new LinkedHashSet<>();
    private final Map<String,Integer> positions=new HashMap<>();
    private final List<Hit> hits=new ArrayList<>();
    private ScriptHelpManual manual;
    private boolean commands, compactIndex, bookmarksOnly;
    private String language="", selected="start", group="";
    private List<ScriptHelpManual.Article> results=List.of();
    private EditBox search;
    private Page page;
    private Rect index=new Rect(0,0,0,0), reading=new Rect(0,0,0,0);
    private int scroll, maxScroll, indexScroll, indexLimit, focusedTopic, tutorialStep;

    public void commands133(boolean value) { if(commands!=value){commands=value;manual=null;} }
    public ScriptHelpManual.Article article(){ ensure();return manual.article(selected); }
    public void openArticle(String id){
        ensure();
        positions.put(selected,scroll);
        String next=manual.article(id).id();
        history.visit(next);
        go(next);
    }

    private void go(String id){
        if(id==null)return;
        selected=id;
        scroll=positions.getOrDefault(id,0);
        compactIndex=false;
        if(search!=null)search.setFocused(false);
        hits.clear();
    }

    private void walk(boolean forward){
        positions.put(selected,scroll);
        go(forward?history.forward():history.back());
    }

    private void ensure(){
        String code=MaredLang.getCurrentCode();
        if(manual!=null&&language.equals(code))return;
        language=code;
        manual=commands?ScriptHelpManual.loadCommands133(code):ScriptHelpManual.load(code);
        selected=manual.article(selected).id();
        history.visit(selected);
        page=null;
        group="";
        if(search!=null)search.setHint(Component.literal(tr("search")));
        updateIndex();
    }

    private void updateIndex(){
        String query=search==null?"":search.getValue();
        results=manual.search(query).stream().filter(article->
                (group.isEmpty()||group.equals(article.group()))&&(!bookmarksOnly||bookmarks.contains(article.id()))).toList();
        indexScroll=focusedTopic=0;
        hits.clear();
    }

    private static String tr(String key){return MaredLang.get("mared.scripts.help_ui."+key);}
    private static void copy(String value){Minecraft.getInstance().keyboardHandler.setClipboard(value);}
    @Override public boolean focusable(){return true;}
    @Override public void onFocusLost(){if(search!=null)search.setFocused(false);}

    @Override protected void safeRender(MaredRenderContext ctx){
        ensure();
        hits.clear();
        var g=ctx.graphics();var font=ctx.font();
        Rect inset=new Rect(bounds.x(),bounds.y(),bounds.width(),bounds.height()).inset(5);
        if(inset.width()<79||inset.height()<49)return;
        WorkbenchPaint.fill(g,inset,navigation());
        Rect searchArea=new Rect(inset.x(),inset.y(),inset.width(),20);
        paintSearch(ctx,searchArea);
        Rect tools=new Rect(inset.x(),searchArea.bottom()+3,inset.width(),18);
        boolean wide=inset.width()>=380;
        toolbar(ctx,tools,wide);
        int top=tools.bottom()+4, remaining=Math.max(0,inset.bottom()-top);
        int side=wide?Math.min(154,inset.width()/3):compactIndex?inset.width():0;
        index=new Rect(inset.x(),top,side,remaining);
        int gap=wide?5:0;
        reading=new Rect(index.right()+gap,top,Math.max(0,inset.width()-side-gap),remaining);
        if(side>0)paintIndex(ctx,index);
        if(reading.width()>20&&reading.height()>0)paintArticle(ctx,reading);
    }

    private void paintSearch(MaredRenderContext ctx,Rect area){
        if(search==null){
            search=new EditBox(ctx.font(),area.x(),area.y(),area.width(),area.height(),Component.literal(tr("search")));
            search.setMaxLength(160);
            search.setBordered(false);
            search.setHint(Component.literal(tr("search")));
            search.setResponder(query->{compactIndex=true;updateIndex();});
        }
        search.setX(area.x()+21);search.setY(area.y());search.setWidth(Math.max(1,area.width()-26));
        search.setHeight(area.height());
        search.setTextColor(text());
        WorkbenchPaint.fill(ctx.graphics(),area,paper());
        WorkbenchPaint.outline(ctx.graphics(),area,search.isFocused()?accent():edge());
        WorkbenchPaint.glyph(ctx.graphics(),"help_search",area.x()+6,area.y()+6,dim());
        search.render(ctx.graphics(),ctx.mouseX(),ctx.mouseY(),0);
        hits.add(new Hit(area,()->focusSearch()));
    }

    private void focusSearch(){
        if(search!=null){search.setFocused(true);compactIndex=true;}
    }

    private void toolbar(MaredRenderContext ctx,Rect r,boolean wide){
        int x=r.x(), y=r.y(), w=r.width();
        WorkbenchPaint.fill(ctx.graphics(),r,header());
        button(ctx,new Rect(x,y,17,18),"‹",Role.QUIET,history.canBack(),()->walk(false),r);
        button(ctx,new Rect(x+18,y,17,18),"›",Role.QUIET,history.canForward(),()->walk(true),r);
        int copyWidth=w>=235?78:w>=144?32:0;
        int bookmarkWidth=w>=230?86:23;
        int middle=Math.max(0,w-37-bookmarkWidth-copyWidth);
        String caption=wide||!compactIndex?tr("contents"):tr("article");
        button(ctx,new Rect(x+37,y,middle,18),caption,Role.QUIET,true,()->{
            if(wide){
                group="";bookmarksOnly=false;
                if(search!=null)search.setValue("");
                updateIndex();
            }else compactIndex=!compactIndex;
        },r);
        boolean marked=bookmarks.contains(selected);
        button(ctx,new Rect(r.right()-bookmarkWidth-copyWidth,y,bookmarkWidth,18),
                bookmarkWidth>30?tr(marked?"unbookmark":"bookmark"):marked?"★":"☆",
                marked?Role.PRIMARY:Role.QUIET,true,()->{
                    if(!bookmarks.remove(selected))bookmarks.add(selected);
                    if(bookmarksOnly)updateIndex();
                },r);
        if(copyWidth>0)button(ctx,new Rect(r.right()-copyWidth,y,copyWidth,18),copyWidth>40?tr("copy_page"):tr("copy_short"),
                Role.QUIET,true,()->copy(article().copyText()),r);
    }

    private void paintIndex(MaredRenderContext ctx,Rect r){
        var g=ctx.graphics();var font=ctx.font();
        WorkbenchPaint.fill(g,r,navigation());
        WorkbenchPaint.outline(g,r,edge());
        if(r.height()<20)return;
        int split=r.width()/2;
        button(ctx,new Rect(r.x()+2,r.y()+2,Math.max(0,split-3),17),tr(bookmarksOnly?"all":"bookmarks"),
                bookmarksOnly?Role.PRIMARY:Role.QUIET,true,()->{bookmarksOnly=!bookmarksOnly;updateIndex();},r);
        button(ctx,new Rect(r.x()+split,r.y()+2,Math.max(0,r.width()-split-2),17),group.isEmpty()?tr("groups"):group,
                Role.QUIET,true,this::nextGroup,r);
        int top=r.y()+21;
        int count=Math.max(0,(r.bottom()-top-1)/TOPIC_HEIGHT);
        indexLimit=Math.max(0,results.size()-count);
        if(search!=null&&search.isFocused()&&count>0){
            if(focusedTopic<indexScroll)indexScroll=focusedTopic;
            if(focusedTopic>=indexScroll+count)indexScroll=focusedTopic-count+1;
        }
        indexScroll=Math.clamp(indexScroll,0,indexLimit);
        if(results.isEmpty())label(g,font,tr("empty"),r.x()+7,top+7,r.width()-14,dim());
        for(int i=indexScroll;i<Math.min(results.size(),indexScroll+count);i++){
            var a=results.get(i);
            var row=new Rect(r.x()+2,top+(i-indexScroll)*TOPIC_HEIGHT,r.width()-4,TOPIC_HEIGHT-1);
            boolean current=a.id().equals(selected), hover=row.contains(ctx.mouseX(),ctx.mouseY());
            int tone=current?selected():hover?hover():navigation();
            WorkbenchPaint.fill(g,row,tone);
            if(current)g.fill(row.x(),row.y()+4,row.x()+2,row.bottom()-3,accent());
            if(search!=null&&search.isFocused()&&i==focusedTopic)WorkbenchPaint.outline(g,row,edge());
            label(g,font,a.title(),row.x()+7,row.y()+4,row.width()-14,WorkbenchTheme.readable(text(),tone,4.5));
            label(g,font,a.group(),row.x()+7,row.y()+16,row.width()-14,WorkbenchTheme.readable(dim(),tone,4.5));
            hits.add(new Hit(row,()->openArticle(a.id())));
        }
    }

    private void nextGroup(){
        var groups=manual.articles().stream().map(ScriptHelpManual.Article::group).distinct().toList();
        int at=groups.indexOf(group)+1;
        group=at==groups.size()?"":groups.get(at);
        updateIndex();
    }

    private Page page(Font font,int width){
        if(page!=null&&page.font==font&&page.width==width&&page.article.equals(selected))return page;
        var a=article();
        List<String> title=wrap(font,a.title(),width-20), summary=wrap(font,a.summary(),width-20);
        int intro=25+title.size()*13+summary.size()*12;
        int y=intro+9;
        var sections=new ArrayList<Section>();
        for(var b:a.blocks()){
            List<String> lines=List.of();
            int h;
            switch(b.kind()){
                case TEXT,HEADING -> {lines=wrap(font,b.text(),width-20);h=lines.size()*12+6;}
                case CODE -> {lines=wrapCode(font,b.text(),width-24);h=25+lines.size()*11+5;}
                case LINK -> h=22;
                case DIAGRAM -> h=HelpIllustrations.height(b.target(),b.text());
                default -> throw new IllegalStateException();
            }
            sections.add(new Section(b,lines,y,h));
            y+=h+6;
        }
        return page=new Page(selected,width,font,title,summary,List.copyOf(sections),intro,y+4);
    }

    private static List<String> wrap(Font font,String text,int width){
        return TextUtils.wrapLinesCached(font,text,Math.max(1,width));
    }

    private static List<String> wrapCode(Font font,String code,int width){
        var lines=new ArrayList<String>();
        for(String line:code.split("\n",-1)){
            String rest=line;
            do{
                String part=font.plainSubstrByWidth(rest,Math.max(1,width));
                if(part.isEmpty()&&!rest.isEmpty())part=rest.substring(0,1);
                lines.add(part);
                rest=rest.substring(part.length());
            }while(!rest.isEmpty());
        }
        return List.copyOf(lines);
    }

    private void paintArticle(MaredRenderContext ctx,Rect pane){
        var g=ctx.graphics();var font=ctx.font();
        WorkbenchPaint.fill(g,pane,paper());
        WorkbenchPaint.outline(g,pane,edge());
        Page current=page(font,pane.width());
        maxScroll=Math.max(0,current.height-pane.height());
        scroll=Math.clamp(scroll,0,maxScroll);
        int top=pane.y()-scroll;
        g.enableScissor(pane.x(),pane.y(),pane.right(),pane.bottom());
        try{
            var title=new Rect(pane.x()+1,top+1,Math.max(0,pane.width()-2),current.intro);
            int head=header();
            WorkbenchPaint.fill(g,title,head);
            g.fill(title.x(),title.y(),title.x()+2,title.bottom(),accent());
            label(g,font,article().group(),pane.x()+10,top+6,pane.width()-20,WorkbenchTheme.readable(accent(),head,4.5));
            int y=top+21;
            y=paintLines(g,font,current.title,pane.x()+10,y,13,WorkbenchTheme.readable(text(),head,4.5));
            paintLines(g,font,current.summary,pane.x()+10,y+2,12,WorkbenchTheme.readable(dim(),head,4.5));
            for(var section:current.sections){
                int sy=top+section.y;
                if(sy+section.height<=pane.y()||sy>=pane.bottom())continue;
                paintSection(ctx,section,new Rect(pane.x()+9,sy,pane.width()-18,section.height),pane);
            }
        }finally{g.disableScissor();}
        if(maxScroll>0){
            int h=Math.max(5,pane.height()*pane.height()/Math.max(1,current.height));
            h=Math.min(pane.height(),h);
            int y=pane.y()+(pane.height()-h)*scroll/maxScroll;
            g.fill(pane.right()-3,y,pane.right()-1,y+h,WorkbenchTheme.blend(edge(),accent(),.40f));
        }
    }

    private void paintSection(MaredRenderContext ctx,Section section,Rect card,Rect clip){
        var g=ctx.graphics();var font=ctx.font();var block=section.block;
        switch(block.kind()){
            case TEXT -> paintLines(g,font,section.lines,card.x()+1,card.y()+2,12,WorkbenchTheme.readable(text(),paper(),4.5));
            case HEADING -> paintLines(g,font,section.lines,card.x()+1,card.y()+2,12,WorkbenchTheme.readable(accent(),paper(),4.5));
            case CODE -> {
                WorkbenchPaint.fill(g,card,bg());
                WorkbenchPaint.outline(g,card,edge());
                int w=Math.min(108,card.width());
                button(ctx,new Rect(card.right()-w,card.y()+2,w,17),tr("copy_code"),Role.NORMAL,true,()->copy(block.text()),clip);
                paintLines(g,font,section.lines,card.x()+3,card.y()+22,11,WorkbenchTheme.readable(success(),bg(),4.5));
            }
            case LINK -> button(ctx,new Rect(card.x(),card.y(),card.width(),19),"›  "+block.text(),Role.NORMAL,true,()->openArticle(block.target()),clip);
            case DIAGRAM -> {
                HelpIllustrations.paint(ctx,card,block.target(),block.text(),tutorialStep);
                if(block.target().equals("tutorial")){
                    int w=Math.min(60,card.width()/3);
                    button(ctx,new Rect(card.x()+4,card.bottom()-21,w,17),tr("back"),Role.QUIET,tutorialStep>0,()->tutorialStep--,clip);
                    button(ctx,new Rect(card.right()-w-4,card.bottom()-21,w,17),tr("next"),Role.QUIET,tutorialStep<4,()->tutorialStep++,clip);
                }
            }
        }
    }

    private static void label(GuiGraphics g,Font font,String value,int x,int y,int width,int color){
        g.drawString(font,TextUtils.ellipsize(font,value,Math.max(0,width)),x,y,color,false);
    }
    private static int paintLines(GuiGraphics g,Font font,List<String> lines,int x,int y,int step,int color){
        for(var line:lines){g.drawString(font,line,x,y,color,false);y+=step;}
        return y;
    }
    private void button(MaredRenderContext ctx,Rect r,String label,Role role,boolean enabled,Runnable action,Rect clip){
        int y=Math.max(r.y(),clip.y()), end=Math.min(r.bottom(),clip.bottom());
        if(r.width()==0||end<=y)return;
        WorkbenchPaint.control(ctx.graphics(),ctx.font(),r,label,role,enabled,r.contains(ctx.mouseX(),ctx.mouseY()),false);
        if(enabled)hits.add(new Hit(new Rect(r.x(),y,r.width(),end-y),action));
    }

    @Override public boolean mouseClicked(double x,double y,int button){
        if(!contains(x,y))return false;
        requestFocus();
        if(button!=0)return true;
        if(search!=null&&search.mouseClicked(x,y,button)){focusSearch();return true;}
        if(search!=null)search.setFocused(false);
        for(var hit:hits)if(hit.area.contains(x,y)){hit.action.run();break;}
        return true;
    }

    @Override public boolean mouseScrolled(double x,double y,double dx,double dy){
        if(!contains(x,y))return false;
        if(index.contains(x,y)){
            if(search!=null)search.setFocused(false);
            indexScroll=Math.clamp(indexScroll-(int)Math.signum(dy)*3,0,indexLimit);
        }else scroll=Math.clamp(scroll-(int)Math.signum(dy)*36,0,maxScroll);
        return true;
    }

    @Override public boolean charTyped(char c,int mods){return isFocused()&&search!=null&&search.isFocused()&&search.charTyped(c,mods);}
    @Override public boolean keyPressed(int key,int scan,int mods){
        if(!isFocused())return false;
        if((mods&2)!=0&&key==70){focusSearch();return true;}
        if(search!=null&&search.isFocused()){
            if(key==256){search.setFocused(false);return true;}
            if(!results.isEmpty()){
                if(key==264||key==265){focusedTopic=Math.clamp(focusedTopic+(key==264?1:-1),0,results.size()-1);return true;}
                if(key==257||key==335){openArticle(results.get(focusedTopic).id());return true;}
            }
            return search.keyPressed(key,scan,mods);
        }
        if(key==256&&compactIndex){compactIndex=false;return true;}
        if((mods&2)!=0&&key==67){copy(article().copyText());return true;}
        if((mods&4)!=0&&(key==263||key==262)){walk(key==262);return true;}
        if(key==268)scroll=0;else if(key==269)scroll=maxScroll;
        else if(key==267)scroll=Math.min(maxScroll,scroll+120);
        else if(key==266)scroll=Math.max(0,scroll-120);
        else if(key==264)scroll=Math.min(maxScroll,scroll+36);
        else if(key==265)scroll=Math.max(0,scroll-36);
        else return false;
        return true;
    }
}
