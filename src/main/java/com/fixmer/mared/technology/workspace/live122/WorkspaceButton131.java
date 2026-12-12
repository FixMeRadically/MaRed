package com.fixmer.mared.technology.workspace.live122;
import com.fixmer.genesis.technology.editor.EditorLayout.Rect;
import com.fixmer.genesis.technology.editor.WorkbenchTheme.Role;
import com.fixmer.mared.technology.editor.WorkbenchPaint;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;
/** Shared Workspace controls use the same surfaces and focus as the workbench. */
public final class WorkspaceButton131 extends Button {
    private WorkspaceButton131(Button.Builder builder){super(builder);}
    public static Button.Builder builder(Component label,Button.OnPress action){return new Button.Builder(label,action){@Override public Button build(){return new WorkspaceButton131(this);}};}
    @Override protected void renderWidget(GuiGraphics g,int mx,int my,float dt){
        WorkbenchPaint.control(g,Minecraft.getInstance().font,new Rect(getX(),getY(),getWidth(),getHeight()),
                getMessage().getString(),Role.NORMAL,active,isHoveredOrFocused(),isFocused());
    }
}
