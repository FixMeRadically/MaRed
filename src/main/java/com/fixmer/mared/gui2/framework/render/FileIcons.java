package com.fixmer.mared.gui2.framework.render;

import com.fixmer.genesis.technology.editor.WorkbenchTheme;
import com.fixmer.mared.technology.editor.WorkbenchPaint;
import net.minecraft.client.gui.GuiGraphics;

import java.util.Locale;

import static com.fixmer.mared.technology.editor.GenesisEditorVisuals.*;

/** Type silhouettes on the same pixel grid as the workbench navigation. */
public final class FileIcons {
    private FileIcons() {}

    public static void folder(GuiGraphics g, int x, int y, int surface, boolean open) {
        icon(g, open ? "folder_open" : "folder", x, y, folderIcon(), surface);
    }

    public static void file(GuiGraphics g, int x, int y, int surface, String path) {
        int dot = path.lastIndexOf('.');
        String suffix = dot < 0 ? "" : path.substring(dot + 1).toLowerCase(Locale.ROOT);
        int base = fileIcon();
        switch (suffix) {
            case "java","kt","mr","mcfunction","js","gradle","glsl","vsh","fsh" ->
                    icon(g, "file_code", x, y, WorkbenchTheme.blend(base, accent(), .32f), surface);
            case "json","toml","properties","yml","yaml","mcmeta" ->
                    icon(g, "file_data", x, y, WorkbenchTheme.blend(base, warn(), .30f), surface);
            case "png","jpg","webp","bbmodel","ogg" ->
                    icon(g, "file_asset", x, y, WorkbenchTheme.blend(base, success(), .34f), surface);
            default -> icon(g, "file", x, y, base, surface);
        }
    }

    public static void drive(GuiGraphics g, int x, int y, int surface) {
        icon(g, "drive", x, y, fileIcon(), surface);
    }

    private static void icon(GuiGraphics g, String key, int x, int y, int color, int surface) {
        WorkbenchPaint.glyph(g, key, x, y, WorkbenchTheme.readable(color, surface, 3));
    }
}
