package com.fixmer.mared.gui2.development;

import com.fixmer.mared.gui2.framework.theme.MaredThemeRegistry;
import com.fixmer.genesis.technology.editor.EditorLayout.Rect;
import com.fixmer.genesis.technology.editor.WorkbenchTheme.Role;
import com.fixmer.mared.technology.editor.WorkbenchPaint;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;

/** Standard Button input/narration, with theme colors and bounded labels. */
public final class DevelopmentButton129 extends Button {
    private final boolean primary;
    private int icon = -1;
    public void icon(int value) { icon = value; }
    public DevelopmentButton129(int x, int y, int width, Component label, boolean primary, Runnable action) {
        super(x, y, width, 24, label, b -> action.run(), DEFAULT_NARRATION);
        this.primary = primary;
    }
    @Override protected void renderWidget(GuiGraphics g, int mx, int my, float dt) {
        WorkbenchPaint.control(g,Minecraft.getInstance().font,new Rect(getX(),getY(),getWidth(),getHeight()),
                icon<0?getMessage().getString():"",primary?Role.PRIMARY:Role.NORMAL,
                active,isHoveredOrFocused(),isFocused());
        if (icon >= 0) com.fixmer.mared.technology.editor.LogicRailIcons.draw(g, icon,
            getX() + (getWidth() - 12) / 2, getY() + (getHeight() - 10) / 2, MaredThemeRegistry.active().text);
    }
    public static void draw(GuiGraphics g, int x, int y, int w, int h, Component label,
                            boolean active, boolean focused, boolean primary) {
        WorkbenchPaint.control(g, Minecraft.getInstance().font, new Rect(x,y,Math.max(0,w),Math.max(0,h)),
                label.getString(),primary?Role.PRIMARY:Role.NORMAL,active,focused,false);
    }
}
