package com.fixmer.genesis.technology.editor;

import com.fixmer.genesis.technology.editor.EditorLayout.Rect;

/** Logical layout shared by clients that host the Genesis editor. */
public final class WorkbenchLayout {
    /** An anchored card whose text and frame share the same pane bounds. */
    public static Rect hint(Rect area, int desiredWidth, int desiredHeight, int anchorX, int anchorY) {
        int w = Math.clamp(desiredWidth, 0, area.width()), h = Math.clamp(desiredHeight, 0, area.height());
        int x = Math.clamp(anchorX + 8, area.x(), area.right() - w);
        int y = anchorY + 12;
        if (y + h > area.bottom()) y = anchorY - h - 4;
        return new Rect(x, Math.clamp(y, area.y(), area.bottom() - h), w, h);
    }
    public static final int HEADER_HEIGHT = 44;
    public static final int TITLE_HEIGHT = 23;

    public record Header(Rect collection, Rect search, Rect palette, Rect menu,
                         Rect section, Rect project, Rect run, Rect runOptions) {}

    public record Progress(Rect card, Rect title, Rect message, Rect activity, Rect footer) {}

    private WorkbenchLayout() {}

    public static Header header(Rect bounds, boolean hasProjectSelector, boolean hasRun) {
        int padding = Math.min(6, bounds.width() / 2);
        int left = bounds.x() + padding;
        int right = bounds.right() - padding;
        int width = right - left;
        int firstY = bounds.y() + Math.min(3, bounds.height());
        int firstH = Math.min(18, bounds.bottom() - firstY);
        int secondY = bounds.y() + Math.min(24, bounds.height());
        int secondH = Math.min(17, bounds.bottom() - secondY);

        int icon = Math.min(20, width / 6);
        int gap = Math.min(4, (width - 2 * icon) / 4);
        var menu = new Rect(right - icon, firstY, icon, firstH);
        var palette = new Rect(menu.x() - gap - icon, firstY, icon, firstH);
        int topFree = palette.x() - left;
        int collectionWidth = Math.min(125, topFree / 2);
        var collection = new Rect(left, firstY, collectionWidth, firstH);
        int searchLeft = collection.right() + gap;
        int searchSpace = Math.max(0, palette.x() - gap - searchLeft);
        int searchWidth = Math.min(330, searchSpace);
        var search = new Rect(searchLeft + (searchSpace - searchWidth) / 2, firstY, searchWidth, firstH);

        int runWidth = hasRun ? Math.min(116, width / 3) : 0;
        int optionsWidth = hasRun ? icon : 0;
        var runOptions = new Rect(right - optionsWidth, secondY, optionsWidth, secondH);
        var run = new Rect(runOptions.x() - runWidth, secondY, runWidth, secondH);
        int navigationWidth = Math.max(0, run.x() - (hasRun ? gap : 0) - left);
        int sectionWidth = hasProjectSelector ? Math.min(184, navigationWidth * 2 / 5) : navigationWidth;
        var section = new Rect(left, secondY, sectionWidth, secondH);
        int projectGap = Math.min(gap, navigationWidth - sectionWidth);
        var project = new Rect(section.right() + projectGap, secondY,
                navigationWidth - sectionWidth - projectGap, secondH);
        return new Header(collection, search, palette, menu, section, project, run, runOptions);
    }

    public record Chrome(Rect back, Rect forward, Rect search, Rect more,
                         Rect project, Rect run, Rect runOptions) {}

    public static Chrome chrome(Rect bar, boolean run) {
        var inner = bar.inset(4);
        int w = inner.width(), h = Math.min(18, inner.height());
        int button = Math.min(19, w / 6);
        var back = new Rect(inner.x(), inner.y(), button, h);
        var forward = new Rect(back.right(), back.y(), button, h);
        var more = new Rect(inner.right() - button, back.y(), button, h);
        int gap = Math.min(6, (more.x() - forward.right()) / 3);
        int available = more.x() - forward.right() - gap * 2;
        int width = Math.min(350, available);
        var search = new Rect(forward.right() + gap + (available - width) / 2, back.y(), width, h);
        int lower = Math.min(inner.bottom(), back.bottom() + 3);
        int rowHeight = Math.min(18, inner.bottom() - lower);
        int optionWidth = run ? button : 0;
        int runWidth = run ? Math.min(132, w / 3) : 0;
        var options = new Rect(inner.right() - optionWidth, lower, optionWidth, rowHeight);
        var primary = new Rect(options.x() - runWidth, lower, runWidth, rowHeight);
        var project = new Rect(inner.x(), lower, Math.min(280, primary.x() - inner.x()), rowHeight);
        return new Chrome(back, forward, search, more, project, primary, options);
    }

    public record Sidebar(Rect genesis, Rect direction, Rect rows, Rect workspace) {}

    public static Sidebar sidebar(Rect column) {
        var inner = column.inset(3);
        int button = Math.min(21, inner.height() / 3);
        var genesis = new Rect(inner.x(), inner.y(), inner.width(), button);
        var direction = new Rect(inner.x(), genesis.bottom(), inner.width(), button);
        var workspace = new Rect(inner.x(), inner.bottom() - button, inner.width(), button);
        int space = workspace.y() - direction.bottom();
        int gap = Math.min(5, space);
        var rows = new Rect(inner.x(), direction.bottom() + gap, inner.width(), space - gap);
        return new Sidebar(genesis, direction, rows, workspace);
    }

    public record Overview(Rect heading, Rect navigation, Rect scene, Rect guide, Rect tips, Rect editor) {}

    public static Overview overview(int width, int height, boolean showGuide) {
        var inner = new Rect(0, 0, Math.max(0, width), Math.max(0, height)).inset(9);
        int top = Math.min(30, inner.height() / 3);
        int bottom = Math.min(24, (inner.height() - top) / 2);
        var heading = new Rect(inner.x(), inner.y(), inner.width(), top);
        int column = width >= 275 ? Math.min(176, inner.width() * 2 / 5) : inner.width();
        int gap = Math.min(8, inner.width() - column);
        int body = inner.height() - top - bottom;
        var navigation = new Rect(inner.x(), heading.bottom(), column, body);
        int sceneWidth = inner.width() - column - gap;
        int guideHeight = showGuide && sceneWidth >= 137 && body >= 92 ? Math.min(64, body / 2) : 0;
        var scene = new Rect(navigation.right() + gap, navigation.y(), sceneWidth,
                body - guideHeight - (guideHeight == 0 ? 0 : 4));
        var guide = new Rect(scene.x(), navigation.bottom() - guideHeight, sceneWidth, guideHeight);
        int controlsY = navigation.bottom() + Math.min(4, bottom);
        int controlsH = inner.bottom() - controlsY;
        int editorWidth = Math.min(142, inner.width() / 2);
        var editor = new Rect(inner.right() - editorWidth, controlsY, editorWidth, controlsH);
        var tips = new Rect(inner.x(), controlsY, Math.min(142, inner.width() - editorWidth), controlsH);
        return new Overview(heading, navigation, scene, guide, tips, editor);
    }

    public record Rows(Rect bounds, int first, int count, int size, int height) {
        public Rect at(int index) {
            return new Rect(bounds.x(), bounds.y() + (index - first) * height, bounds.width(), height);
        }
        public int reveal(int index) {
            if (index < first) return Math.max(0, index);
            return Math.clamp(Math.max(first, index - count + 1), 0, Math.max(0, size - count));
        }
    }

    public static Rows rows(Rect bounds, int size, int first) {
        int height = Math.clamp(bounds.height() / Math.max(1, size), 17, 25);
        int count = Math.min(size, bounds.height() / height);
        return new Rows(bounds, Math.clamp(first, 0, size - count), count, size, height);
    }

    public static java.util.List<Rect> searchModes(Rect area, int size) {
        int columns = Math.min(Math.max(1, size), Math.max(1, area.width() / 64));
        int height = Math.min(18, area.height() / Math.max(1, (size + columns - 1) / columns));
        var result = new java.util.ArrayList<Rect>(size);
        for (int i = 0; i < size; i++) {
            int left = i % columns * area.width() / columns;
            int right = (i % columns + 1) * area.width() / columns;
            result.add(new Rect(area.x() + left, area.y() + i / columns * height, right - left, height).inset(1));
        }
        return java.util.List.copyOf(result);
    }

    public static Progress progress(int width, int height) {
        int w = Math.max(0, width);
        int h = Math.max(0, height);
        int cardWidth = Math.min(380, w - Math.min(w, 24));
        int cardHeight = Math.min(128, h - Math.min(h, 20));
        var card = new Rect((w - cardWidth) / 2, (h - cardHeight) / 2, cardWidth, cardHeight);
        var inner = card.inset(12);
        int titleHeight = Math.min(16, inner.height());
        int footerHeight = Math.min(20, (inner.height() - titleHeight) / 2);
        int activityHeight = Math.min(2, inner.height() - footerHeight - titleHeight);
        int gutter = Math.min(7, (inner.height() - footerHeight - titleHeight - activityHeight) / 3);
        var title = new Rect(inner.x(), inner.y(), inner.width(), titleHeight);
        var footer = new Rect(inner.x(), inner.bottom() - footerHeight, inner.width(), footerHeight);
        var activity = new Rect(inner.x(), footer.y() - gutter - activityHeight, inner.width(), activityHeight);
        var message = new Rect(inner.x(), title.bottom() + gutter, inner.width(),
                activity.y() - gutter - title.bottom() - gutter);
        return new Progress(card, title, message, activity, footer);
    }

    /** An indeterminate progress segment. Its travel stays inside the available track. */
    public static Rect activity(Rect track, double seconds, boolean reduceMotion) {
        int length = track.width() / 5;
        int travel = track.width() - length;
        double phase = Double.isFinite(seconds) ? (Math.max(0, seconds) % 2) / 2 : 0;
        int offset = reduceMotion ? travel / 2 : (int) (travel * (1 - Math.abs(2 * phase - 1)));
        return new Rect(track.x() + offset, track.y(), length, track.height());
    }
}
