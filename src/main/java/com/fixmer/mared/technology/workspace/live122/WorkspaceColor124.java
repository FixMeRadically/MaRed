package com.fixmer.mared.technology.workspace.live122;

import com.fixmer.genesis.technology.workspace.live122.WorkspaceAppearance124;
import com.fixmer.genesis.technology.workspace.live122.WorkspaceColorMath131;
import com.fixmer.mared.gui2.framework.screen.MaredScreen;
import com.fixmer.mared.technology.editor.GenesisEditorVisuals;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.Locale;
import java.util.function.IntConsumer;

import static com.fixmer.mared.technology.workspace.live122.WorkspaceScreen122.tr;

/** Cursor palette with keyboard entry and a bounded saturation, value and hue picker. */
public final class WorkspaceColor124 extends MaredScreen {
    private static final int[] PRESETS = {0xffffff,0x121212,0xff5252,0xffad42,0xffe45c,
            0x73d47a,0x40ccd4,0x639bff,0xa879f5,0xf080c8};
    private static final String[] LABELS = {"R","G","B","HEX"};
    private static final int TOP = 38;
    private enum Drag { NONE, SHADE, HUE }

    private final Screen previous;
    private final IntConsumer accepted;
    private final Runnable before,back,pulse;
    private final EditBox[] fields = new EditBox[LABELS.length];
    private Button save;
    private int rgb, x, contentWidth, size, paletteY;
    private int[] hueRows = new int[0];
    private float hue,saturation,value;
    private Drag drag = Drag.NONE;
    private boolean updating;

    WorkspaceColor124(WorkspaceScreen122 previous,int rgb,IntConsumer accepted) {
        this(previous,rgb,accepted,previous::attachClient,previous::backFromPersonal131,previous::tickClient,tr("color"));
    }

    public WorkspaceColor124(Screen previous,int rgb,IntConsumer accepted,Runnable before,Runnable back,Runnable pulse,
                             Component title) {
        super(title);
        this.previous=previous;
        this.accepted=accepted;
        this.before=before;
        this.back=back;
        this.pulse=pulse;
        setColor(rgb);
    }

    private void setColor(int color) {
        rgb=color;
        float[] hsv=WorkspaceColorMath131.hsv(rgb);
        hue=hsv[0];
        saturation=hsv[1];
        value=hsv[2];
    }

    @Override protected void init() {
        before.run();
        contentWidth=Math.max(1,Math.min(356,width-24));
        x=(width-contentWidth)/2;
        size=0;
        drag=Drag.NONE;
        save=null;
        int footer=Math.max(0,height-28);
        if (contentWidth<140 || height<136) {
            button(tr("back"),x,footer,contentWidth,this::onClose);
            return;
        }
        if (contentWidth>=235 && height>=192) {
            size=Math.min(164,Math.min(contentWidth-137,height-104));
            hueRows=new int[size];
            for (int row=0;row<size;row++) hueRows[row]=0xff000000|WorkspaceColorMath131.rgb(row/(float)size,1,1);
        }
        int fieldX=x+size+38;
        int compactWidth=contentWidth/4;
        for (int i=0;i<fields.length;i++) {
            int index=i;
            int left=size==0 ? x+i*compactWidth : fieldX+26;
            int top=size==0 ? TOP+14 : TOP+i*23;
            int fieldWidth=size==0 ? compactWidth-5 : x+contentWidth-left;
            var field=addRenderableWidget(new EditBox(font,left,top,fieldWidth,18,Component.literal(LABELS[i])));
            field.setMaxLength(i==3 ? 7 : 3);
            fields[i]=field;
            field.setResponder(ignored -> edit(index));
        }
        paletteY=size==0 ? TOP+39 : TOP+Math.max(size,86)+8;
        int half=(contentWidth-6)/2;
        button(tr("back"),x,footer,half,this::onClose);
        save=button(tr("color_save"),x+half+6,footer,contentWidth-half-6,() -> {
            if (waiting() || !valid()) return;
            accepted.accept(rgb);
            if (!(previous instanceof WorkspaceScreen122)) back.run();
        });
        updateFields(-1);
        setInitialFocus(fields[3]);
    }

    private Button button(Component label,int x,int y,int width,Runnable action) {
        return addRenderableWidget(WorkspaceButton131.builder(label,b -> action.run()).bounds(x,y,width,20).build());
    }

    private boolean waiting() {
        return previous instanceof WorkspaceScreen122 workspace && workspace.colorSaving152();
    }

    private int parseChannel(int field) {
        int channel=Integer.parseInt(fields[field].getValue());
        if (channel<0 || channel>255) throw new NumberFormatException();
        return channel;
    }

    private int parseRgb() { return parseChannel(0)<<16 | parseChannel(1)<<8 | parseChannel(2); }

    private boolean valid() {
        try {
            return WorkspaceAppearance124.parse(fields[3].getValue())==parseRgb();
        } catch (IllegalArgumentException invalid) {
            return false;
        }
    }

    private void edit(int index) {
        if (updating || waiting()) return;
        try {
            setColor(index==3 ? WorkspaceAppearance124.parse(fields[3].getValue()) : parseRgb());
            updateFields(index);
        } catch (IllegalArgumentException invalid) {
            // Keep the unfinished value while the player types.
        }
    }

    private void updateFields(int edited) {
        updating=true;
        try {
            for (int i=0;i<3;i++) if (i!=edited) fields[i].setValue(Integer.toString(rgb >> (16-8*i) & 255));
            if (edited!=3) fields[3].setValue(String.format(Locale.ROOT,"#%06X",rgb));
        } finally {
            updating=false;
        }
    }

    private void pick(double mouseX,double mouseY) {
        float y=(float)Math.clamp((mouseY-TOP)/(size-1),0,1);
        if (drag==Drag.SHADE) {
            saturation=(float)Math.clamp((mouseX-x)/(size-1),0,1);
            value=1-y;
        } else {
            hue=Math.min(y,0.999999f);
        }
        rgb=WorkspaceColorMath131.rgb(hue,saturation,value);
        updateFields(-1);
    }

    private int swatchWidth() { return contentWidth/(PRESETS.length+1); }

    @Override public boolean mouseClicked(double mx,double my,int button) {
        if (button==0 && save!=null && !waiting()) {
            if (size>0 && my>=TOP && my<TOP+size) {
                if (mx>=x && mx<x+size) drag=Drag.SHADE;
                if (mx>=x+size+10 && mx<x+size+27) drag=Drag.HUE;
                if (drag!=Drag.NONE) {
                    pick(mx,my);
                    return true;
                }
            }
            if (my>=paletteY && my<paletteY+14 && mx>=x && mx<x+swatchWidth()*PRESETS.length) {
                setColor(PRESETS[(int)(mx-x)/swatchWidth()]);
                updateFields(-1);
                return true;
            }
        }
        return super.mouseClicked(mx,my,button);
    }

    @Override public boolean mouseDragged(double mx,double my,int button,double dx,double dy) {
        if (drag==Drag.NONE || waiting()) return super.mouseDragged(mx,my,button,dx,dy);
        pick(mx,my);
        return true;
    }

    @Override public boolean mouseReleased(double mx,double my,int button) {
        drag=Drag.NONE;
        return super.mouseReleased(mx,my,button);
    }

    @Override public void tick() {
        pulse.run();
        if (save!=null) save.active=!waiting() && valid();
    }

    @Override public void onClose() { if (!waiting()) back.run(); }
    @Override public boolean isPauseScreen() { return false; }

    @Override public void render(GuiGraphics g,int mx,int my,float dt) {
        header151(g,title,x);
        if (save!=null) {
            int textColor=GenesisEditorVisuals.text();
            if (size>0) {
                for (int col=0;col<size;col++) g.fillGradient(x+col,TOP,x+col+1,TOP+size,
                        0xff000000|WorkspaceColorMath131.rgb(hue,col/(float)(size-1),1),0xff000000);
                for (int row=0;row<size;row++) g.fill(x+size+10,TOP+row,x+size+27,TOP+row+1,hueRows[row]);
                int sx=x+(int)(saturation*(size-1)), sy=TOP+(int)((1-value)*(size-1));
                g.renderOutline(sx-4,sy-4,9,9,0xff17191e);
                g.renderOutline(sx-3,sy-3,7,7,0xffffffff);
                g.renderOutline(x+size+8,TOP+(int)(hue*(size-1))-2,21,5,0xffffffff);
            }
            for (int i=0;i<fields.length;i++) {
                var field=fields[i];
                g.drawString(font,LABELS[i],size==0 ? field.getX() : field.getX()-26,
                        size==0 ? field.getY()-12 : field.getY()+5,textColor,false);
            }
            for (int i=0;i<PRESETS.length;i++) {
                int left=x+i*swatchWidth(), right=left+swatchWidth()-4;
                g.fill(left,paletteY,right,paletteY+14,0xff000000|PRESETS[i]);
                g.renderOutline(left,paletteY,right-left,14,PRESETS[i]==rgb ? 0xffffffff : GenesisEditorVisuals.edge());
            }
            int sample=x+swatchWidth()*PRESETS.length;
            g.fill(sample,paletteY,x+contentWidth,paletteY+14,0xff000000|rgb);
            g.renderOutline(sample,paletteY,x+contentWidth-sample,14,0xffffffff);
            if (previous instanceof WorkspaceScreen122 workspace && workspace.colorError152())
                g.drawString(font,font.plainSubstrByWidth(tr("color_error152").getString(),contentWidth),
                        x,height-41,0xffed9393,false);
        }
        super.render(g,mx,my,dt);
    }
}
