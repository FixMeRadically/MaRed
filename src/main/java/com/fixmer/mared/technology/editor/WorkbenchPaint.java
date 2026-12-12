package com.fixmer.mared.technology.editor;

import com.fixmer.genesis.technology.editor.EditorLayout.Rect;
import com.fixmer.genesis.technology.editor.SectionIcons156;
import com.fixmer.genesis.technology.editor.WorkbenchLayout;
import com.fixmer.genesis.technology.editor.WorkbenchTheme;
import com.fixmer.genesis.technology.editor.WorkbenchTheme.Role;
import com.fixmer.mared.gui2.framework.render.TextUtils;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;

import java.util.List;

import static com.fixmer.mared.technology.editor.GenesisEditorVisuals.*;

public final class WorkbenchPaint {
    private WorkbenchPaint() {}

    public static void control(GuiGraphics g, Font font, Rect bounds, String label, Role role,
                               boolean enabled, boolean hovered, boolean focused) {
        if (bounds.width() < 1 || bounds.height() < 1) return;
        var control = workbenchTheme().control(role, enabled, hovered, focused);
        if (control.fill() != 0) fill(g, bounds, control.fill());
        if (control.border() != 0) outline(g, bounds, control.border());
        if (control.focus() != 0) outline(g, bounds.inset(1), control.focus());
        String shown = TextUtils.ellipsize(font, label, Math.max(0, bounds.width() - 7));
        int x = bounds.x() + (bounds.width() - font.width(shown)) / 2;
        label(g, font, bounds, shown, x, control.text());
    }

    public static void row(GuiGraphics g, Font font, Rect bounds, String label, String icon, int marker,
                           boolean active, boolean hovered, boolean focused) {
        if (bounds.width() < 1 || bounds.height() < 1) return;
        int surface = active ? selected() : hovered ? hover() : panel();
        if (active || hovered) fill(g, bounds, surface);
        int iconX = bounds.width() < 58 ? bounds.x() + (bounds.width() - 9) / 2 : bounds.x() + 8;
        if (bounds.width() >= 17)
            glyph(g, icon, iconX, bounds.y() + (bounds.height() - 7) / 2, WorkbenchTheme.readable(marker, surface, 3));
        if (bounds.width() >= 58) {
            String shown = TextUtils.ellipsize(font, label, bounds.width() - 34);
            label(g, font, bounds, shown, bounds.x() + 27, WorkbenchTheme.readable(text(), surface, 4.5));
        }
        if (active && bounds.height() > 8) g.fill(bounds.x(), bounds.y() + 4, bounds.x() + 2, bounds.bottom() - 4, marker);
        if (focused) outline(g, bounds.inset(1), WorkbenchTheme.readable(text(), surface, 3));
    }

    public static void glyph(GuiGraphics g, String name, int x, int y, int color) {
        var shape = SectionIcons156.shape(name);
        for (int row = 0; row < shape.size(); row++) {
            String pixels = shape.get(row);
            for (int column = 0; column < pixels.length(); column++) {
                if (pixels.charAt(column) == '#') g.fill(x + column, y + row, x + column + 1, y + row + 1, color);
            }
        }
    }

    public static void fill(GuiGraphics g, Rect bounds, int color) {
        if (bounds.width() > 0 && bounds.height() > 0)
            g.fill(bounds.x(), bounds.y(), bounds.right(), bounds.bottom(), color);
    }

    public static void outline(GuiGraphics g, Rect bounds, int color) {
        if (bounds.width() > 1 && bounds.height() > 1)
            g.renderOutline(bounds.x(), bounds.y(), bounds.width(), bounds.height(), color);
    }

    public static void hint(GuiGraphics g, Font font, Rect pane, List<String> content, int x, int y) {
        Rect area = pane.inset(3);
        if (content.isEmpty() || area.width() < 28 || area.height() < font.lineHeight + 8) return;
        int width = Math.min(area.width(), content.stream().mapToInt(font::width).max().orElse(0) + 12);
        int step = font.lineHeight + 2;
        int limit = Math.min(5, (area.height() - 6) / step);
        if (limit < 1) return;
        var lines = new java.util.ArrayList<String>();
        for (String value : content) lines.addAll(TextUtils.wrapLinesCached(font, value, width - 12));
        if (lines.size() > limit) {
            lines.subList(limit, lines.size()).clear();
            lines.set(limit - 1, TextUtils.ellipsize(font, lines.getLast() + "…", width - 12));
        }
        Rect card = WorkbenchLayout.hint(area, width, lines.size() * step + 6, x, y);
        g.flush();
        g.pose().pushPose();
        g.pose().translate(0, 0, 90);
        g.enableScissor(card.x(), card.y(), card.right(), card.bottom());
        try {
            int surface = WorkbenchTheme.blend(raised(), accent(), .09f);
            fill(g, card, surface);
            outline(g, card, WorkbenchTheme.blend(edge(), accent(), .40f));
            int ink = WorkbenchTheme.readable(text(), surface, 4.5);
            for (int i = 0; i < lines.size(); i++)
                g.drawString(font, lines.get(i), card.x() + 6, card.y() + 3 + i * step, ink, false);
            g.flush();
        } finally {
            g.disableScissor();
            g.pose().popPose();
        }
    }

    private static void label(GuiGraphics g, Font font, Rect bounds, String text, int x, int color) {
        if (bounds.height() >= font.lineHeight)
            g.drawString(font, text, x, bounds.y() + (bounds.height() - font.lineHeight) / 2, color, false);
    }
}
