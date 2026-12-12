package com.fixmer.mared.gui2.framework.components.editor;

import com.fixmer.genesis.technology.editor.WorkbenchTheme;
import com.fixmer.mared.gui2.framework.render.TextUtils;
import com.fixmer.mared.technology.editor.GenesisEditorVisuals;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** Draws visual rows and maps them back to the document's logical coordinates. */
public final class EditorView {

    private static final int LINE_HEIGHT    = 10;
    private static final int PADDING        = 4;
    private static final int LINE_NUM_WIDTH = 20;
    private static final int SCROLLBAR_W    = 5;
    private static final long CURSOR_BLINK_NANOS = 500_000_000L;

    private static int COLOR_NUMBERS(){return GenesisEditorVisuals.dim();}
    private static int COLOR_SELECT(){return GenesisEditorVisuals.selected();}
    private static int COLOR_BG(){return GenesisEditorVisuals.paper();}
    private static int COLOR_SB_TRACK(){return GenesisEditorVisuals.track();}

    // ============================================================
    //  Wrap-кэш
    // ============================================================

    private record LineWrap(String source, List<String> physical, int[] charStart) {}

    private final List<LineWrap> wrapCache = new ArrayList<>();
    private EditorDocument wrappedDocument;
    private Font wrappedFont;
    private int wrapRevision;
    private int wrapWidth;
    private int firstDirtyRow;
    private int[] visualRowStarts = new int[0];
    private int cachedTotalVisualRows;

    // ============================================================
    //  Span resolver
    // ============================================================

    private SpanResolver spanResolver = SpanResolver.plain();

    // ============================================================
    //  Scroll / cursor-blink state
    // ============================================================

    private int caretX, caretY;
    public int caretX() { return caretX; }
    public int caretY() { return caretY; }
    private int scrollLine = 0;
    private long blinkStarted = System.nanoTime();

    private boolean draggingScrollbar = false;
    private double dragStartY = 0;
    private int dragStartScroll = 0;

    public EditorView() {}

    public void invalidateWidth() { wrappedDocument = null; }

    public void resetScroll() {
        scrollLine = 0;
        resetBlink();
        draggingScrollbar = false;
    }

    public void resetBlink() {
        blinkStarted = System.nanoTime();
    }

    public int scrollLine() { return scrollLine; }
    public boolean isDraggingScrollbar() { return draggingScrollbar; }

    /**
     * 0.3.2: установить кастомный resolver (например, для подсветки).
     * null → plain().
     */
    public void setSpanResolver(SpanResolver r) {
        this.spanResolver = r != null ? r : SpanResolver.plain();
    }

    public SpanResolver spanResolver() { return spanResolver; }

    // ============================================================
    //  Wrap cache (не менялось)
    // ============================================================

    private int availableTextWidth(int w) {
        return w - PADDING * 2 - LINE_NUM_WIDTH - SCROLLBAR_W;
    }

    private LineWrap getWrapFor(int row, int w, EditorDocument doc, Font font) {
        ensureWrapCache(w, doc, font);
        if (row < 0 || row >= doc.lineCount()) return null;
        return wrapRow(row, doc, font);
    }

    private LineWrap wrapRow(int row, EditorDocument doc, Font font) {
        String text = doc.line(row);
        LineWrap cached = wrapCache.get(row);
        if (cached != null && cached.source == text) return cached;

        List<String> physical = TextUtils.wrapLines(font, text, wrapWidth);
        int[] starts = new int[physical.size()];
        for (int i = 1; i < starts.length; i++) starts[i] = starts[i - 1] + physical.get(i - 1).length();
        var wrapped = new LineWrap(text, physical, starts);
        wrapCache.set(row, wrapped);
        return wrapped;
    }

    private void ensureWrapCache(int w, EditorDocument doc, Font font) {
        int width = availableTextWidth(w);
        int revision = doc.contentVersion();
        if (wrappedDocument != doc || wrappedFont != font || wrapWidth != width) {
            wrappedDocument = doc;
            wrappedFont = font;
            wrapWidth = width;
            firstDirtyRow = 0;
            wrapCache.clear();
        } else if (wrapRevision != revision) {
            firstDirtyRow = Math.min(firstDirtyRow, doc.changedLineSince(wrapRevision));
        } else {
            return;
        }
        wrapRevision = revision;
        int rows = doc.lineCount();
        if (wrapCache.size() > rows) wrapCache.subList(rows, wrapCache.size()).clear();
        if (wrapCache.size() < rows) wrapCache.addAll(Collections.nCopies(rows - wrapCache.size(), null));
    }

    private void ensureVisualRowStarts(int w, EditorDocument doc, Font font) {
        ensureWrapCache(w, doc, font);
        int rows = doc.lineCount();
        if (visualRowStarts.length != rows + 1) visualRowStarts = Arrays.copyOf(visualRowStarts, rows + 1);
        if (firstDirtyRow == 0) visualRowStarts[0] = 0;
        for (int row = firstDirtyRow; row < rows; row++)
            visualRowStarts[row + 1] = visualRowStarts[row] + wrapRow(row, doc, font).physical.size();
        firstDirtyRow = rows;
        cachedTotalVisualRows = visualRowStarts[rows];
    }

    private int totalVisualRows(int w, EditorDocument doc, Font font) {
        ensureVisualRowStarts(w, doc, font);
        return cachedTotalVisualRows;
    }

    private int findLogicalLineByVisualRow(int visualRow, int w,
                                           EditorDocument doc, Font font) {
        ensureVisualRowStarts(w, doc, font);
        int n = doc.lineCount();
        if (n == 0) return 0;
        int lo = 0, hi = n - 1;
        while (lo < hi) {
            int mid = (lo + hi + 1) >>> 1;
            if (visualRowStarts[mid] <= visualRow) lo = mid;
            else hi = mid - 1;
        }
        return lo;
    }

    private int visibleVisualRows(int h) {
        return Math.max(1, (h - PADDING * 2) / LINE_HEIGHT);
    }

    // ============================================================
    //  Cursor visibility
    // ============================================================

    /**
     * 0.3.2 (audit #81):
     *   Раньше скролл шёл к visual row начала логической строки.
     *   Если строка обёрнута на 5 visual rows и курсор на пятой —
     *   скролл не сдвигался (visual row начала уже виден), и
     *   курсор оставался за пределами viewport.
     *
     *   Теперь находим visual row именно курсора: начало строки +
     *   число визуальных строк, пройденных до cursorCol.
     */
    public void ensureCursorVisible(int w, int h, EditorDocument doc, Font font) {
        ensureVisualRowStarts(w, doc, font);
        int cl = Math.min(doc.cursorLine(), doc.lineCount() - 1);
        int cc = doc.cursorCol();

        LineWrap wrap = getWrapFor(cl, w, doc, font);
        int physicalStart = visualRowStarts[cl];

        int cursorVisual;
        if (wrap == null || wrap.physical.size() <= 1) {
            cursorVisual = physicalStart;
        } else {
            int physIdx = 0;
            for (int i = 0; i < wrap.physical.size(); i++) {
                int nextStart = (i + 1 < wrap.charStart.length)
                    ? wrap.charStart[i + 1]
                    : Integer.MAX_VALUE;
                if (cc >= wrap.charStart[i] && cc < nextStart) {
                    physIdx = i;
                    break;
                }
                if (i == wrap.physical.size() - 1) physIdx = i;
            }
            cursorVisual = physicalStart + physIdx;
        }

        int visibleRows = visibleVisualRows(h);
        if (cursorVisual < scrollLine) {
            scrollLine = cursorVisual;
        } else if (cursorVisual >= scrollLine + visibleRows) {
            scrollLine = cursorVisual - visibleRows + 1;
        }
        if (scrollLine < 0) scrollLine = 0;
    }

    // ============================================================
    //  Pixel hit
    // ============================================================

    public int[] pixelToPos(double mx, double my, int x, int y, int w, int h,
                            EditorDocument doc, Font font) {
        int relX = (int) mx - x - PADDING - LINE_NUM_WIDTH;
        int relY = (int) my - y - PADDING;
        int clickedVisual = Math.floorDiv(relY, LINE_HEIGHT) + scrollLine;
        int maxVisual = Math.max(0, totalVisualRows(w, doc, font) - 1);
        clickedVisual = Math.clamp(clickedVisual, 0, maxVisual);

        int logLine = findLogicalLineByVisualRow(clickedVisual, w, doc, font);
        LineWrap wrap = getWrapFor(logLine, w, doc, font);
        if (wrap == null) return new int[]{0, 0};

        int physicalStart = visualRowStarts[logLine];
        int physIdx = clickedVisual - physicalStart;
        if (physIdx < 0) physIdx = 0;
        if (physIdx >= wrap.physical.size()) physIdx = wrap.physical.size() - 1;

        String physicalText = wrap.physical.get(physIdx);
        int baseChar = wrap.charStart[physIdx];

        int column = 0, advance = 0;
        while (column < physicalText.length()) {
            int end = column + Character.charCount(physicalText.codePointAt(column));
            int width = visualWidth(font, physicalText.substring(column, end));
            if (relX < advance + (width + 1) / 2) break;
            column = end;
            advance += width;
        }
        return new int[]{logLine, baseChar + column};
    }

    // ============================================================
    //  Scroll
    // ============================================================

    public boolean mouseScrolled(double deltaY, int w, int h,
                                 EditorDocument doc, Font font) {
        int maxScroll = Math.max(0,
            totalVisualRows(w, doc, font) - visibleVisualRows(h));
        if (deltaY < 0) scrollLine = Math.min(maxScroll, scrollLine + 1);
        else if (deltaY > 0) scrollLine = Math.max(0, scrollLine - 1);
        return true;
    }

    public boolean isScrollable(int w, int h, EditorDocument doc, Font font) {
        return totalVisualRows(w, doc, font) > visibleVisualRows(h);
    }

    public boolean isOverScrollbar(double mx, double my,
                                   int x, int y, int w, int h,
                                   EditorDocument doc, Font font) {
        if (!isScrollable(w, h, doc, font)) return false;
        int sbX = x + w - SCROLLBAR_W - 1;
        return mx >= sbX - 2 && mx < x + w
            && my >= y && my < y + h;
    }

    private int scrollbarTrackH(int h) { return h - 2; }

    private int scrollbarThumbH(int h, int w, EditorDocument doc, Font font) {
        int total = Math.max(1, totalVisualRows(w, doc, font));
        return Math.max(10, scrollbarTrackH(h) * visibleVisualRows(h) / total);
    }

    private int scrollbarThumbY(int y, int h, int w, EditorDocument doc, Font font) {
        int maxScroll = Math.max(0,
            totalVisualRows(w, doc, font) - visibleVisualRows(h));
        if (maxScroll == 0) return y + 1;
        int travel = scrollbarTrackH(h) - scrollbarThumbH(h, w, doc, font);
        return y + 1 + travel * scrollLine / maxScroll;
    }

    public void beginScrollbarDrag(double my) {
        draggingScrollbar = true;
        dragStartY = my;
        dragStartScroll = scrollLine;
    }

    public void dragScrollbar(double my, int w, int h,
                              EditorDocument doc, Font font) {
        int maxScroll = Math.max(0,
            totalVisualRows(w, doc, font) - visibleVisualRows(h));
        int travel = Math.max(1,
            scrollbarTrackH(h) - scrollbarThumbH(h, w, doc, font));
        int delta = (int) Math.round((my - dragStartY) * maxScroll / travel);
        scrollLine = Math.clamp(dragStartScroll + delta, 0, maxScroll);
    }

    public void endScrollbarDrag() {
        draggingScrollbar = false;
    }

    // ============================================================
    //  Render — span-based
    // ============================================================

    public int[] positionPixel148(int line,int column,int x,int y,int w,EditorDocument doc,Font font){
        if(line<0||line>=doc.lineCount())return null;ensureVisualRowStarts(w,doc,font);LineWrap wrap=getWrapFor(line,w,doc,font);if(wrap==null)return null;
        for(int n=wrap.physical.size()-1;n>=0;n--){int from=wrap.charStart[n];String part=wrap.physical.get(n);if(column>=from&&column<=from+part.length())return new int[]{x+PADDING+LINE_NUM_WIDTH+visualWidth(font,part.substring(0,column-from)),y+PADDING+(visualRowStarts[line]+n-scrollLine)*LINE_HEIGHT};}return null;
    }

    /** Peer offsets are code points, while editor columns are UTF-16. */
    public void renderPeer122(GuiGraphics g,Font font,int x,int y,int w,int h,EditorDocument doc,int anchor,int selection,int rgb,String label){
        renderPeer122(g,font,x,y,w,h,doc,anchor,selection,rgb,label,(px,py)->new int[]{px,py});
    }

    public void renderPeer122(GuiGraphics g,Font font,int x,int y,int w,int h,EditorDocument doc,
                              int anchor,int selection,int rgb,String label,java.util.function.BiFunction<Integer,Integer,int[]> motion){
        int[] caret=doc.codePointPosition(anchor);
        int[] low=doc.codePointPosition(Math.min(anchor,selection));
        int[] high=doc.codePointPosition(Math.max(anchor,selection));
        ensureVisualRowStarts(w,doc,font);
        int visibleEnd=Math.min(cachedTotalVisualRows,scrollLine+visibleVisualRows(h));
        int first=Math.max(low[0],findLogicalLineByVisualRow(scrollLine,w,doc,font));
        int last=Math.min(high[0],findLogicalLineByVisualRow(Math.max(0,visibleEnd-1),w,doc,font));
        int left=x+PADDING+LINE_NUM_WIDTH;
        g.enableScissor(x+1,y+1,x+w-1,y+h-1);
        try{
            for(int line=first;anchor!=selection&&line<=last;line++){
                LineWrap wrap=getWrapFor(line,w,doc,font);
                if(wrap==null)continue;
                for(int i=Math.max(0,scrollLine-visualRowStarts[line]);i<wrap.physical.size()&&visualRowStarts[line]+i<visibleEnd;i++){
                    String part=wrap.physical.get(i);
                    int start=wrap.charStart[i];
                    int from=line==low[0]?Math.max(0,low[1]-start):0;
                    int to=line==high[0]?Math.min(part.length(),high[1]-start):part.length();
                    if(to<=from)continue;
                    int top=y+PADDING+(visualRowStarts[line]+i-scrollLine)*LINE_HEIGHT;
                    g.fill(left+visualWidth(font,part.substring(0,from)),top,left+visualWidth(font,part.substring(0,to)),top+LINE_HEIGHT,0x40000000|(rgb&0xffffff));
                }
            }
            int[] pixel=positionPixel148(caret[0],caret[1],x,y,w,doc,font);
            if(pixel!=null&&pixel[1]>=y+PADDING&&pixel[1]<y+PADDING+visibleVisualRows(h)*LINE_HEIGHT){
                int[] smoothed=motion.apply(pixel[0],pixel[1]);
                int ink=0xff000000|(rgb&0xffffff);
                g.fill(smoothed[0],smoothed[1],smoothed[0]+2,smoothed[1]+LINE_HEIGHT,ink);
                g.drawString(font,label,smoothed[0]+3,smoothed[1]-1,ink,false);
            }
        }finally{g.disableScissor();}
    }

    public void render(GuiGraphics g, Font font,
                       int x, int y, int w, int h,
                       EditorDocument doc,
                       boolean focused, boolean editable, int accentColor) {

        if (w < 3 || h < 3) return;
        int paper = COLOR_BG();
        int gutter = WorkbenchTheme.blend(paper,
                GenesisEditorVisuals.navigation(), .70f);
        int activeLine = WorkbenchTheme.blend(paper, accentColor, focused ? .13f : .05f);
        int activeNumber = WorkbenchTheme.readable(accentColor, activeLine, 4.5);
        int numberInk = WorkbenchTheme.readable(COLOR_NUMBERS(),gutter,4.5);
        g.fill(x, y, x + w, y + h, paper);
        int gutterRight = Math.min(x+w-1,x+PADDING+LINE_NUM_WIDTH-3);
        g.fill(x,y,gutterRight,y+h,gutter);
        g.fill(gutterRight,y,gutterRight+1,y+h,GenesisEditorVisuals.edge());

        SpanResolver resolver = spanResolver;
        g.enableScissor(x + 1, y + 1, x + w - 1, y + h - 1);
        try {
            int visibleRows = visibleVisualRows(h);
            caretX = x + PADDING + LINE_NUM_WIDTH; caretY = y + PADDING;
            int textX0 = x + PADDING + LINE_NUM_WIDTH;
            int lineNumX = x + PADDING;

            ensureVisualRowStarts(w, doc, font);
            int totalVisual = cachedTotalVisualRows;
            scrollLine = Math.clamp(scrollLine, 0, Math.max(0, totalVisual - visibleRows));

            int visualStart = scrollLine;
            int visualEnd = Math.min(totalVisual, scrollLine + visibleRows);

            int cursorLine = doc.cursorLine();
            int cursorCol  = doc.cursorCol();

            int selStartL = -1, selStartC = -1, selEndL = -1, selEndC = -1;
            int[] sel = doc.orderedSelection();
            if (sel != null) {
                selStartL = sel[0]; selStartC = sel[1];
                selEndL   = sel[2]; selEndC   = sel[3];
            }

            int startLog = findLogicalLineByVisualRow(visualStart, w, doc, font);
            int endLog = (visualEnd > 0)
                ? findLogicalLineByVisualRow(visualEnd - 1, w, doc, font)
                : startLog;
            if (endLog >= doc.lineCount()) endLog = doc.lineCount() - 1;

            int cursorVisualRow = -1;
            int cursorX = textX0;

            boolean syntaxAvailable;
            try {
                resolver.beginFrame(doc);
                syntaxAvailable = true;
            } catch (RuntimeException ignored) {
                syntaxAvailable = false;
            }
            int baseColor = resolver.baseColor();

            for (int li = startLog; li <= endLog; li++) {
                LineWrap wrap = getWrapFor(li, w, doc, font);
                if (wrap == null) continue;

                List<TextSpan> spans = List.of();
                if (syntaxAvailable) {
                    try {
                        List<TextSpan> resolved = resolver.resolveSpans(li, doc.line(li), doc);
                        if (resolved != null) spans = resolved;
                    } catch (RuntimeException ignored) {
                        // Draw the line using the foreground when a custom resolver fails.
                    }
                }

                int physicalStart = visualRowStarts[li];
                List<String> physical = wrap.physical;
                int firstVisible = Math.max(0, visualStart - physicalStart);
                int lastVisible = Math.min(physical.size(), visualEnd - physicalStart);

                for (int pIdx = firstVisible; pIdx < lastVisible; pIdx++) {
                    int currentVisual = physicalStart + pIdx;

                    int drawRow = currentVisual - scrollLine;
                    int lineY = y + PADDING + drawRow * LINE_HEIGHT;
                    if (lineY >= y + h - PADDING) continue;

                    String physicalText = physical.get(pIdx);
                    int baseChar = wrap.charStart[pIdx];
                    int physLen = physicalText.length();
                    int physLo = baseChar;
                    int physHi = baseChar + physLen;

                    if(li==cursorLine){
                        int right=Math.max(gutterRight+1,x+w-SCROLLBAR_W-1);
                        g.fill(x+1,lineY,right,lineY+LINE_HEIGHT,activeLine);
                        if(focused)g.fill(x+1,lineY,x+2,lineY+LINE_HEIGHT,accentColor);
                    }
                    if (pIdx == 0) {
                        String number=String.valueOf(li+1);
                        g.drawString(font,number,Math.max(lineNumX,gutterRight-3-font.width(number)),
                                lineY,li==cursorLine?activeNumber:numberInk,false);
                    }

                    // --- Selection fill (один rect на строку) ---
                    if (selStartL >= 0) {
                        int[] range = selectionRangeFor(
                            li, physLo, physHi, physicalText, baseChar,
                            selStartL, selStartC, selEndL, selEndC, font);
                        if (range != null) {
                            int xFrom = textX0 + range[0];
                            int xTo   = textX0 + range[1];
                            if (xTo > xFrom) {
                                g.fill(xFrom, lineY, xTo, lineY + LINE_HEIGHT - 1,
                                    COLOR_SELECT());
                            }
                        }
                    }

                    // --- Spans draw ---
                    drawSpans(g, font, physicalText, physLo, physHi,
                        spans, baseColor, textX0, lineY);

                    // --- Cursor position ---
                    if (cursorLine == li
                        && cursorCol >= baseChar
                        && cursorCol <= baseChar + physLen) {
                        int prefix = cursorCol - baseChar;
                        cursorVisualRow = currentVisual;
                        cursorX = textX0 + visualWidth(
                            font, physicalText.substring(0, prefix));
                    }
                }
            }

            if (cursorVisualRow >= 0) {
                caretX = cursorX;
                caretY = y + PADDING + (cursorVisualRow - scrollLine) * LINE_HEIGHT;
            }
            boolean blinkVisible = (System.nanoTime() - blinkStarted) / CURSOR_BLINK_NANOS % 2 == 0;
            if (editable && focused && cursorVisualRow >= 0 && blinkVisible) {
                g.fill(caretX, caretY + 1, caretX + 1, caretY + LINE_HEIGHT - 1, accentColor);
            }
        } finally {
            g.disableScissor();
            resolver.endFrame();
        }

        if (isScrollable(w, h, doc, font)) {
            int sbX = x + w - SCROLLBAR_W - 1;
            int sbY = y + 1;
            int sbH = scrollbarTrackH(h);

            g.fill(sbX, sbY, sbX + SCROLLBAR_W, sbY + sbH, COLOR_SB_TRACK());
            int thumbH = scrollbarThumbH(h, w, doc, font);
            int thumbY = scrollbarThumbY(y, h, w, doc, font);
            g.fill(sbX, thumbY, sbX + SCROLLBAR_W, thumbY + thumbH, accentColor);
        }
    }

    // ============================================================
    //  Span drawing
    // ============================================================

    /** Clip spans to this visual row and combine adjacent runs of the same colour. */
    private static void drawSpans(GuiGraphics g, Font font, String physicalText, int physLo, int physHi,
                                  List<TextSpan> spans, int baseColor, int x, int y) {
        int runStart = 0, cursor = 0, color = baseColor;
        for (TextSpan span : spans) {
            int start = Math.max(cursor, span.start() - physLo);
            int end = Math.min(physHi, span.end()) - physLo;
            if (end <= start) continue;
            if (start > cursor && color != baseColor) {
                x = drawRun(g, font, physicalText, runStart, cursor, x, y, color);
                runStart = cursor;
                color = baseColor;
            }
            if (span.color() != color) {
                x = drawRun(g, font, physicalText, runStart, start, x, y, color);
                runStart = start;
                color = span.color();
            }
            cursor = end;
            if (cursor == physicalText.length()) break;
        }
        if (cursor < physicalText.length() && color != baseColor) {
            x = drawRun(g, font, physicalText, runStart, cursor, x, y, color);
            runStart = cursor;
            color = baseColor;
        }
        drawRun(g, font, physicalText, runStart, physicalText.length(), x, y, color);
    }

    private static int drawRun(GuiGraphics g, Font font,
                               String text, int start, int end,
                               int drawX, int y, int color) {
        if (end <= start) return drawX;
        String visual = visualize(text, start, end);
        if (visual.isEmpty()) return drawX;
        g.drawString(font, visual, drawX, y, color, false);
        return drawX + font.width(visual);
    }

    /**
     * Selection → [xFrom, xTo] в координатах физической строки,
     * или null если пересечения нет.
     */
    private static int[] selectionRangeFor(int li,
                                           int physLo, int physHi,
                                           String physicalText, int baseChar,
                                           int selStartL, int selStartC,
                                           int selEndL, int selEndC,
                                           Font font) {
        // Пересечение по строкам?
        if (li < selStartL || li > selEndL) return null;

        // Границы selection в logical columns для этой строки.
        int logicalFrom;
        int logicalTo;

        if (li == selStartL && li == selEndL) {
            logicalFrom = selStartC;
            logicalTo   = selEndC;
        } else if (li == selStartL) {
            logicalFrom = selStartC;
            logicalTo   = Integer.MAX_VALUE;
        } else if (li == selEndL) {
            logicalFrom = 0;
            logicalTo   = selEndC;
        } else {
            logicalFrom = 0;
            logicalTo   = Integer.MAX_VALUE;
        }

        // Пересечение с физической строкой [physLo, physHi).
        int from = Math.max(logicalFrom, physLo);
        int to   = Math.min(logicalTo, physHi);
        if (to <= from) return null;

        int pFrom = from - physLo;
        int pTo   = to   - physLo;
        int pLen  = physicalText.length();
        pFrom = Math.max(0, Math.min(pLen, pFrom));
        pTo   = Math.max(0, Math.min(pLen, pTo));

        int xFrom = visualWidth(font,
            physicalText.substring(0, pFrom));
        int xTo = visualWidth(font,
            physicalText.substring(0, pTo));

        return new int[]{xFrom, xTo};
    }

    /**
     * Визуальный текст: \t → "    ".
     * Без лишних аллокаций, если \t нет.
     */
    private static String visualize(String text, int start, int end) {
        if (start == 0 && end == text.length()) {
            return visualize(text);
        }
        return visualize(text.substring(start, end));
    }

    private static String visualize(String s) {
        if (s.isEmpty()) return s;
        if (s.indexOf('\t') < 0) return s;
        return s.replace("\t", "    ");
    }

    private static int visualWidth(Font font, String s) {
        return font.width(visualize(s));
    }
}
