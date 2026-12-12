package com.fixmer.genesis.supervisor;

import com.fixmer.genesis.technology.editor.WorkbenchLayout;
import com.fixmer.genesis.technology.editor.EditorLayout.Rect;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.font.LineBreakMeasurer;
import java.awt.font.TextAttribute;
import java.text.AttributedString;

/** Native desktop rendering of the shared Genesis progress layout. */
final class RestartCorePainter {
    private static final Color BACKGROUND = new Color(0x090a0d);
    private static final Color PANEL = new Color(0x111216);
    private static final Color LINE = new Color(0x2b2c34);
    private static final Color TEXT = new Color(0xd6d4dc);
    private static final Color ACCENT = new Color(0xffcc55);
    private static final Font TITLE = new Font(Font.DIALOG, Font.BOLD, 14);
    private static final Font BODY = new Font(Font.DIALOG, Font.PLAIN, 12);

    private RestartCorePainter() {}

    static void paint(Graphics2D graphics, int width, int height, double seconds,
                      String stage, boolean reducedMotion) {
        graphics.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING,
                RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        graphics.setColor(BACKGROUND);
        graphics.fillRect(0, 0, width, height);
        var layout = WorkbenchLayout.progress(width, height);
        fill(graphics, layout.card(), PANEL);
        Rect card = layout.card();
        graphics.setColor(LINE);
        graphics.drawRect(card.x(), card.y(), Math.max(0, card.width()-1), Math.max(0, card.height()-1));

        var title = layout.title();
        graphics.setColor(ACCENT);
        graphics.fillRect(title.x(), title.y()+3, 2, Math.min(9, title.height()));
        graphics.setColor(TEXT);
        graphics.setFont(TITLE);
        graphics.drawString("Перезапуск MaRed", title.x()+8, title.y()+13);
        drawStage(graphics, layout.message(), stage);
        fill(graphics, layout.activity(), LINE);
        fill(graphics, WorkbenchLayout.activity(layout.activity(), seconds, reducedMotion), ACCENT);
    }

    private static void drawStage(Graphics2D graphics, Rect bounds, String stage) {
        if (bounds.height()==0 || bounds.width()==0 || stage.isBlank()) return;
        var text = new AttributedString(stage.replace('\r',' ').replace('\n',' '));
        text.addAttribute(TextAttribute.FONT, BODY);
        var content = text.getIterator();
        var lines = new LineBreakMeasurer(content, graphics.getFontRenderContext());
        float y = bounds.y();
        while (lines.getPosition() < content.getEndIndex()) {
            var line = lines.nextLayout(bounds.width());
            float baseline = y + line.getAscent();
            if (baseline + line.getDescent() > bounds.bottom()) break;
            line.draw(graphics, bounds.x(), baseline);
            y = baseline + line.getDescent() + line.getLeading();
        }
    }

    private static void fill(Graphics2D graphics, Rect bounds, Color color) {
        graphics.setColor(color);
        graphics.fillRect(bounds.x(), bounds.y(), bounds.width(), bounds.height());
    }
}
