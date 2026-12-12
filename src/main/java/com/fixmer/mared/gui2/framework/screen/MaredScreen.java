package com.fixmer.mared.gui2.framework.screen;

import com.fixmer.genesis.technology.editor.EditorLayout.Rect;
import com.fixmer.genesis.technology.editor.WorkbenchTheme.Role;
import com.fixmer.mared.technology.editor.WorkbenchPaint;
import com.fixmer.mared.technology.editor.GenesisEditorVisuals;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** Custom MaRed screens own their background. Vanilla Screen.render must never blur their completed frame. */
public abstract class MaredScreen extends Screen {
    protected MaredScreen(Component title) { super(title); }
    private Screen embeddedRoot151;
    public final void embedded151(Screen root){embeddedRoot151=root;}
    protected final boolean embedded151(){return embeddedRoot151!=null;}
    protected final Screen parent151(Screen usual){return embeddedRoot151==null?usual:embeddedRoot151;}
    protected final void open151(Screen next){
        if(embeddedRoot151 instanceof com.fixmer.mared.gui2.shell.MaredShellScreen shell)shell.suspendForSettings();
        net.minecraft.client.Minecraft.getInstance().setScreen(next);
    }
    protected final int panelBackground151(){return GenesisEditorVisuals.bg();}
    protected final void header151(GuiGraphics graphics, Component heading, int left) {
        graphics.fill(0, 0, width, height, panelBackground151());
        graphics.fill(0, 0, width, 28, GenesisEditorVisuals.panel());
        graphics.fill(0, 27, width, 28, GenesisEditorVisuals.edge());
        graphics.drawString(font, font.plainSubstrByWidth(heading.getString(), Math.max(0, width - left - 12)),
                left, 10, GenesisEditorVisuals.text(), false);
    }
    protected final Button.Builder button151(Component label, Button.OnPress action) {
        return button151(label, action, false);
    }
    protected final Button.Builder button151(Component label, Button.OnPress action, boolean primary) {
        return new Button.Builder(label,action){
            @Override public Button build(){return new PanelButton151(this, primary);}
        };
    }
    private static final class PanelButton151 extends Button {
        private final boolean primary;
        PanelButton151(Button.Builder builder, boolean primary){super(builder);this.primary=primary;}
        @Override protected void renderWidget(GuiGraphics graphics,int mouseX,int mouseY,float partialTick){
            WorkbenchPaint.control(graphics,net.minecraft.client.Minecraft.getInstance().font,
                    new Rect(getX(),getY(),getWidth(),getHeight()),getMessage().getString(),
                    primary?Role.PRIMARY:Role.NORMAL,active,isHoveredOrFocused(),isFocused());
        }
    }
    @Override public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) { }
}
