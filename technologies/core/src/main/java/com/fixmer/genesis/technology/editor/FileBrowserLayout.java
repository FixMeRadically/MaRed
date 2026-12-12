package com.fixmer.genesis.technology.editor;

import com.fixmer.genesis.technology.editor.EditorLayout.Rect;

/** Responsive geometry shared by MaRed's folder and file dialogs. */
public final class FileBrowserLayout {
    public static final int ROW_HEIGHT = 18;
    private FileBrowserLayout() {}

    public record View(Rect window, Rect title, Rect toolbar, Rect filters, Rect places, Rect columns,
                       Rect files, Rect status, Rect actions) {
        public int visibleRows() { return files.height() / ROW_HEIGHT; }
    }

    public static View layout(int width, int height) {
        int w = Math.min(800, Math.max(0, width-12));
        int h = Math.min(500, Math.max(0, height-12));
        Rect window = new Rect((width-w)/2, (height-h)/2, w, h);
        Rect box = window.inset(7);
        int x = box.x(), y = box.y(), span = box.width();
        int title = Math.min(17, box.height());
        int toolbar = Math.min(21, box.height()-title);
        int footer = Math.min(22, box.height()-title-toolbar);
        int remaining = box.height()-title-toolbar-footer;
        int filters = remaining >= 67 ? 22 : 0;
        int status = remaining >= 49 ? 15 : 0;
        int body = remaining-filters-status;
        int side = span >= 380 && body >= 106 ? Math.min(162, span*3/10) : 0;
        int gap = side == 0 ? 0 : 5;
        int listX = x+side+gap, listWidth = span-side-gap;
        int bodyY = y+title+toolbar+filters;
        int headings = Math.min(17, Math.max(0, body-ROW_HEIGHT));
        return new View(window, new Rect(x,y,span,title), new Rect(x,y+title,span,toolbar),
                new Rect(x,y+title+toolbar,span,filters), new Rect(x,bodyY,side,body),
                new Rect(listX,bodyY,listWidth,headings), new Rect(listX,bodyY+headings,listWidth,body-headings),
                new Rect(x,box.bottom()-footer-status,span,status), new Rect(x,box.bottom()-footer,span,footer));
    }
}
