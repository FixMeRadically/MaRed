package com.fixmer.mared.technology.server.setup;

import com.fixmer.mared.gui2.framework.overlay.FileBrowserOverlay;
import com.fixmer.mared.gui2.framework.overlay.FileBrowserOverlay.Selection;
import com.fixmer.mared.gui2.framework.overlay.OverlayManager;
import com.fixmer.mared.gui2.framework.screen.MaredScreen;
import com.fixmer.mared.technology.editor.GenesisEditorVisuals;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.nio.file.Path;
import java.util.List;
import java.util.function.Consumer;

/** The Explorer used for server folders, mod artifacts and TLS certificates. */
public final class LocalPickerScreen68 extends MaredScreen {
    private final Screen previous;
    private final Path initial;
    private final Consumer<Path> chosen;
    private final Selection mode;
    private final OverlayManager overlays = new OverlayManager();
    private FileBrowserOverlay picker;

    public LocalPickerScreen68(Screen previous, boolean directories, Path initial, Consumer<Path> chosen) {
        this(previous,directories,initial,chosen,false);
    }

    public LocalPickerScreen68(Screen previous, boolean directories, Path initial, Consumer<Path> chosen, boolean tls) {
        super(Component.translatable(tls ? "mared.https78.pick_file"
                : directories ? "mared.browser68.folder_title" : "mared.browser68.jar_title"));
        this.previous = previous;
        this.initial = initial;
        this.chosen = chosen;
        mode = tls ? Selection.TLS : directories ? Selection.FOLDER : Selection.MOD;
    }

    @Override protected void init() {
        if (picker != null) return;
        picker = new FileBrowserOverlay(overlays,title.getString(),mode,initial,chosen,GenesisEditorVisuals.accent(),false);
        overlays.push(picker);
    }

    @Override public void tick() {
        if (picker == null) return;
        picker.tick();
        if (picker.consumeCloseRequest()) overlays.remove(picker);
        if (overlays.isEmpty() && minecraft.screen == this) onClose();
    }

    @Override public boolean isPauseScreen() { return false; }

    @Override public void removed() {
        overlays.clear();
        picker = null;
    }

    @Override public void onClose() { minecraft.setScreen(previous); }

    @Override public boolean keyPressed(int key,int scan,int mods) {
        if (key == 256) { onClose(); return true; }
        return overlays.keyPressed(key,scan,mods) || super.keyPressed(key,scan,mods);
    }

    @Override public boolean charTyped(char character,int mods) { return overlays.charTyped(character,mods); }
    @Override public boolean mouseClicked(double x,double y,int button) { return overlays.mouseClicked(x,y,button); }
    @Override public boolean mouseScrolled(double x,double y,double dx,double dy) { return overlays.mouseScrolled(x,y,dx,dy); }
    @Override public void onFilesDrop(List<Path> paths) { if (picker != null) picker.drop(paths); }

    @Override public void render(GuiGraphics g,int mx,int my,float delta) {
        g.fill(0,0,width,height,panelBackground151());
        overlays.render(g,font,width,height,mx,my);
    }
}
