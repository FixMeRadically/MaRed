package com.fixmer.mared.dev.client;

import com.fixmer.genesis.technology.editor.WorkbenchLayout;
import com.fixmer.genesis.technology.editor.EditorLayout.Rect;
import com.fixmer.mared.MaredSettings;
import com.fixmer.mared.technology.editor.GenesisEditorVisuals;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

/** Workbench-style progress card for in-game restart and connection transitions. */
public final class GenesisRestartPainter110 {
    private GenesisRestartPainter110() {}

    public static WorkbenchLayout.Progress render(GuiGraphics graphics, Font font, int width,
                                                   int height, Component title, Component status,
                                                   Component hint, double seconds) {
        var layout = WorkbenchLayout.progress(width, height);
        graphics.fill(0, 0, width, height, GenesisEditorVisuals.bg());
        GenesisEditorVisuals.face(graphics, layout.card(), GenesisEditorVisuals.panel(), false);
        Rect heading = layout.title();
        boolean reduced = MaredSettings.isReducedMotion();
        int inset = heading.width() >= 46 && heading.height() >= 14 ? 18 : 0;
        if (inset > 0) GenesisEditorVisuals.octahedron(graphics,heading.x()+7,heading.y()+heading.height()/2,6,
                reduced || !Double.isFinite(seconds) ? .8 : .8 + seconds * .75, GenesisEditorVisuals.accent());
        label(graphics,font,title,new Rect(heading.x()+inset,heading.y(),heading.width()-inset,
                heading.height()),GenesisEditorVisuals.text());
        var body = layout.message();
        if(body.width()>0&&body.height()>=font.lineHeight) {
            int y = body.y();
            var lines = font.split(status, body.width());
            for (var line : lines) {
                if (y + font.lineHeight > body.bottom()) break;
                graphics.drawString(font, line, body.x(), y, GenesisEditorVisuals.text(), false);
                y += font.lineHeight + 2;
            }
        }
        fill(graphics,layout.activity(),GenesisEditorVisuals.edge());
        fill(graphics,WorkbenchLayout.activity(layout.activity(),seconds,reduced),
                GenesisEditorVisuals.accent());
        label(graphics,font,hint,layout.footer(),GenesisEditorVisuals.dim());
        return layout;
    }

    private static void fill(GuiGraphics graphics, Rect rect, int color) {
        if (rect.width()>0 && rect.height()>0) {
            graphics.fill(rect.x(),rect.y(),rect.right(),rect.bottom(),color);
        }
    }

    private static void label(GuiGraphics g,Font font,Component label,Rect rect,int color) {
        if(rect.height()<font.lineHeight||rect.width()==0||label.getString().isEmpty())return;
        g.drawString(font,font.plainSubstrByWidth(label.getString(),rect.width()),rect.x(),
                rect.y()+(rect.height()-font.lineHeight)/2,color,false);
    }
}
