package com.fixmer.mared.technology.scripts;

import com.fixmer.genesis.technology.editor.EditorLayout.Rect;
import com.fixmer.genesis.technology.editor.WorkbenchTheme;
import com.fixmer.genesis.technology.editor.WorkbenchTheme.Role;
import com.fixmer.mared.MaredLang;
import com.fixmer.mared.gui2.framework.core.MaredRenderContext;
import com.fixmer.mared.gui2.framework.render.FileIcons;
import com.fixmer.mared.gui2.framework.render.TextUtils;
import com.fixmer.mared.technology.editor.WorkbenchPaint;

import static com.fixmer.mared.technology.editor.GenesisEditorVisuals.*;

/** Diagrams use the workbench controls and palette so that Help describes the visible interface. */
final class HelpIllustrations {
    private HelpIllustrations() {}

    static int height(String kind,String caption){
        return switch(kind){
            case "editor","explorer","permissions","genesis" -> 100;
            case "tutorial" -> 124;
            default -> 12+caption.split(" → ").length*24;
        };
    }

    static void paint(MaredRenderContext ctx,Rect card,String kind,String caption,int step){
        var g=ctx.graphics();
        WorkbenchPaint.fill(g,card,navigation());
        WorkbenchPaint.outline(g,card,edge());
        if(card.width()<35)return;
        if(kind.equals("flow")){
            flow(ctx,card,caption);return;
        }
        label(ctx,card.x()+7,card.y()+5,card.width()-14,caption,WorkbenchTheme.readable(accent(),navigation(),4.5));
        Rect frame=new Rect(card.x()+6,card.y()+18,card.width()-12,card.height()-25-(kind.equals("tutorial")?18:0));
        WorkbenchPaint.fill(g,frame,paper());
        WorkbenchPaint.outline(g,frame,edge());
        if(frame.width()<29)return;
        switch(kind){
            case "editor" -> editor(ctx,frame,"Main.java");
            case "explorer" -> explorer(ctx,frame);
            case "permissions" -> permissions(ctx,frame);
            case "genesis" -> genesis(ctx,frame);
            case "tutorial" -> tutorial(ctx,frame,step);
            default -> flow(ctx,frame,caption);
        }
    }

    private static void editor(MaredRenderContext ctx,Rect frame,String file){
        var g=ctx.graphics();
        int x=frame.x()+4,y=frame.y()+4,w=frame.width()-8;
        int tabW=Math.min(w,84);
        WorkbenchPaint.fill(g,new Rect(x,y,tabW,16),header());
        g.fill(x,y,x+tabW,y+1,accent());
        if(tabW>28)FileIcons.file(g,x+5,y+5,header(),file);
        label(ctx,x+18,y+4,tabW-18,file,text());
        label(ctx,x+4,y+20,w-8,"src  ›  "+file,dim());
        WorkbenchPaint.fill(g,new Rect(x,y+33,w,18),WorkbenchTheme.blend(paper(),accent(),.15f));
        label(ctx,x+3,y+37,16,"1",accent());
        label(ctx,x+19,y+37,w-21,"System.out.println(\"Hello\");",success());
        label(ctx,x+3,y+53,w-6,MaredLang.format("mared.workbench.position",1,5),dim());
    }

    private static void explorer(MaredRenderContext ctx,Rect frame){
        var g=ctx.graphics();
        int x=frame.x()+5,y=frame.y()+5,w=frame.width()-10;
        label(ctx,x+1,y+1,w-2,"↑   demo  ›  src",text());
        int row=y+15;
        for(int i=0;i<3;i++){
            int yy=row+i*15, xx=x+(i==0?0:i==1?12:24);
            int tone=i==2?selected():paper();
            if(i==2)WorkbenchPaint.fill(g,new Rect(x,yy,w,14),tone);
            if(i>0&&xx-x+10<w){
                int branch=xx-7;
                g.fill(branch,yy-4,branch+1,yy+8,WorkbenchTheme.blend(edge(),accent(),.42f));
                g.fill(branch,yy+7,xx,yy+8,WorkbenchTheme.blend(edge(),accent(),.42f));
            }
            if(xx-x+11<w){
                if(i<2)FileIcons.folder(g,xx,yy+4,tone,true);
                else FileIcons.file(g,xx,yy+4,tone,"Main.java");
            }
            label(ctx,xx+13,yy+3,w-(xx-x)-13,i==0?"demo":i==1?"src":"Main.java",text());
        }
    }

    private static void permissions(MaredRenderContext ctx,Rect frame){
        int x=frame.x()+4,y=frame.y()+4,w=frame.width()-8;
        label(ctx,x,y+1,w,MaredLang.get("mared.creation145.direction.servers")+"  ›  "+MaredLang.get("mared.creation145.section.server_rights"),text());
        control(ctx,new Rect(x,y+15,w,16),MaredLang.get("mared.serverrights.owner"),Role.NORMAL);
        control(ctx,new Rect(x,y+34,w,16),MaredLang.get("mared.serverrights.owner_device"),Role.NORMAL);
        control(ctx,new Rect(x,y+53,w,16),MaredLang.get("mared.serverrights.apply_role"),Role.PRIMARY);
    }

    private static void genesis(MaredRenderContext ctx,Rect frame){
        var g=ctx.graphics();
        int x=frame.x()+5,y=frame.y()+5,w=frame.width()-10;
        int side=Math.min(94,w*3/5);
        label(ctx,x,y+4,side,"Genesis",text());
        label(ctx,x,y+21,side,MaredLang.get("mared.creation145.direction.maps"),dim());
        label(ctx,x,y+36,side,MaredLang.get("mared.creation145.direction.servers"),dim());
        if(w-side>=22){
            int center=frame.right()-5-(w-side)/2;
            octahedron(g,center,y+26,Math.min(17,(w-side-4)/2),.4,0xfff0f0f0);
        }
        label(ctx,x,y+53,w,MaredLang.get("mared.genesis.home.drag"),dim());
    }

    private static void tutorial(MaredRenderContext ctx,Rect frame,int step){
        if(step==0){explorer(ctx,frame);return;}
        if(step==1){editor(ctx,frame,"Main.java");return;}
        int x=frame.x()+6,y=frame.y()+7,w=frame.width()-12;
        label(ctx,x,y,w,tr("step."+step),text());
        if(step<4)control(ctx,new Rect(x,y+22,w,19),step==2?tr("frame.2"):"▶  "+tr("frame.3"),Role.PRIMARY);
        else label(ctx,x,y+22,w,">  Hello, Genesis",success());
    }

    private static void flow(MaredRenderContext ctx,Rect frame,String caption){
        int y=frame.y()+4;
        for(String label:caption.split(" → ")){
            int w=Math.max(0,frame.width()-12);
            Rect row=new Rect(frame.x()+6,y,w,19);
            WorkbenchPaint.fill(ctx.graphics(),row,header());
            ctx.graphics().fill(row.x(),row.y()+2,row.x()+2,row.bottom()-2,accent());
            label(ctx,row.x()+7,row.y()+5,row.width()-12,label,text());
            y+=24;
        }
    }

    private static void control(MaredRenderContext ctx,Rect rect,String label,Role role){
        WorkbenchPaint.control(ctx.graphics(),ctx.font(),rect,label,role,true,false,false);
    }
    private static void label(MaredRenderContext ctx,int x,int y,int width,String value,int color){
        ctx.graphics().drawString(ctx.font(),TextUtils.ellipsize(ctx.font(),value,Math.max(0,width)),x,y,color,false);
    }
    private static String tr(String key){return MaredLang.get("mared.scripts.help_ui."+key);}
}
