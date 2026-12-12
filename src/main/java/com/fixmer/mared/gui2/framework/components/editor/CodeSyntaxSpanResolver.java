package com.fixmer.mared.gui2.framework.components.editor;

import com.fixmer.genesis.technology.editor.CodeSyntaxLexer;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** Carries multiline state through the document and caches tokens only for requested lines. */
public final class CodeSyntaxSpanResolver implements SpanResolver {
    private static final int MAX_LINES = 200_000;
    private static final int MAX_HIGHLIGHT_CHARS = 32_768;
    private static final int MAX_FRAME_LINES = 2048;
    private static final int MAX_FRAME_CHARS = 65_536;
    private static final int CACHE_LINES = 256;
    private static final long FRAME_NANOS = 3_000_000L;
    private static final int[] DARK = {0xFF569CD6,0xFFC586C0,0xFFCE9178,0xFFB5CEA8,0xFF6A9955,0xFF4EC9B0,0xFFDCDCAA,0xFFDCDCAA,0xFF569CD6,0xFF4FC1FF,0xFF9CDCFE,0xFF9CDCFE,0};
    private static final int[] LIGHT = {0xFF0000FF,0xFFAF00DB,0xFFA31515,0xFF098658,0xFF008000,0xFF267F99,0xFF795E26,0xFF795E26,0xFF0000FF,0xFF0070C1,0xFF001080,0xFF0451A5,0};

    private static final class Entry {
        final List<CodeSyntaxLexer.Token> tokens;
        List<TextSpan> spans;
        int palette;

        Entry(List<CodeSyntaxLexer.Token> tokens) { this.tokens = tokens; }
    }

    private final CodeSyntaxLexer.Language language;
    // Index n holds the lexer state before line n.
    private final ArrayList<CodeSyntaxLexer.State> boundaries = new ArrayList<>();
    private final Map<Integer, Entry> cache = new LinkedHashMap<>(32, .75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<Integer, Entry> eldest) {
            return size() > CACHE_LINES;
        }
    };
    private EditorDocument document;
    private int revision, palette, baseColor;
    private int linesRemaining, charsRemaining;
    private int unsupportedFrom = Integer.MAX_VALUE;
    private long frameStart;
    private boolean light, frameOpen, scanStarted;

    public CodeSyntaxSpanResolver(CodeSyntaxLexer.Language language, boolean light, int baseColor) {
        this.language = Objects.requireNonNull(language);
        this.light = light;
        this.baseColor = baseColor;
    }

    public CodeSyntaxLexer.Language language() { return language; }

    public void theme(boolean light, int baseColor) {
        if (this.light == light && this.baseColor == baseColor) return;
        this.light = light;
        this.baseColor = baseColor;
        palette++;
    }

    @Override public int baseColor() { return baseColor; }

    public int color(CodeSyntaxLexer.Kind kind) {
        return kind == CodeSyntaxLexer.Kind.OPERATOR ? baseColor : (light ? LIGHT : DARK)[kind.ordinal()];
    }

    private void sync(EditorDocument next) {
        int updated = next.contentVersion();
        if (document != next) {
            document = next;
            boundaries.clear();
            boundaries.add(CodeSyntaxLexer.State.NORMAL);
            cache.clear();
            unsupportedFrom = Integer.MAX_VALUE;
        } else if (revision != updated) {
            int dirty = next.changedLineSince(revision);
            if (dirty < boundaries.size() - 1) boundaries.subList(dirty + 1, boundaries.size()).clear();
            cache.keySet().removeIf(line -> line >= dirty);
            if (dirty <= unsupportedFrom) unsupportedFrom = Integer.MAX_VALUE;
        }
        revision = updated;
    }

    @Override public void beginFrame(EditorDocument doc) {
        sync(doc);
        frameOpen = true;
        scanStarted = false;
        linesRemaining = MAX_FRAME_LINES;
        charsRemaining = MAX_FRAME_CHARS;
    }

    @Override public void endFrame() { frameOpen = false; }

    @Override public List<TextSpan> resolveSpans(int line, String text, EditorDocument doc) {
        if (doc == null || text == null || line < 0 || line >= doc.lineCount() || line >= MAX_LINES
            || language == CodeSyntaxLexer.Language.PLAIN) return List.of();

        boolean standalone = !frameOpen;
        if (standalone) beginFrame(doc);
        else sync(doc);

        try {
            return resolve(line, doc);
        } finally {
            if (standalone) endFrame();
        }
    }

    private List<TextSpan> resolve(int row, EditorDocument doc) {
        Entry cached = cache.get(row);
        if (cached != null) return spans(cached);
        if (row >= unsupportedFrom) return List.of();
        if (!scanStarted) {
            frameStart = System.nanoTime();
            scanStarted = true;
        }

        for (int line = boundaries.size() - 1; line < row; line++) {
            String source = doc.line(line);
            if (!consume(line, source.length())) return List.of();
            boundaries.add(CodeSyntaxLexer.stateAfter(language, source, boundaries.get(line)));
        }

        String source = doc.line(row);
        boolean newBoundary = row == boundaries.size() - 1;
        if (source.length() > MAX_HIGHLIGHT_CHARS) {
            if (newBoundary && consume(row, source.length()))
                boundaries.add(CodeSyntaxLexer.stateAfter(language, source, boundaries.get(row)));
            return List.of();
        }
        if (!consume(row, source.length())) return List.of();

        var parsed = CodeSyntaxLexer.lex(language, source, boundaries.get(row));
        if (newBoundary) boundaries.add(parsed.next());
        Entry entry = new Entry(parsed.tokens());
        cache.put(row, entry);
        return spans(entry);
    }

    private boolean consume(int row, int length) {
        if (length > MAX_FRAME_CHARS) {
            unsupportedFrom = row;
            return false;
        }
        int cost = Math.max(1, length);
        if (linesRemaining == 0 || charsRemaining < cost || System.nanoTime() - frameStart >= FRAME_NANOS) return false;
        linesRemaining--;
        charsRemaining -= cost;
        return true;
    }

    private List<TextSpan> spans(Entry entry) {
        if (entry.spans == null || entry.palette != palette) {
            var spans = new ArrayList<TextSpan>(entry.tokens.size());
            for (var token : entry.tokens)
                spans.add(new TextSpan(token.start(), token.end(), color(token.kind())));
            entry.spans = List.copyOf(spans);
            entry.palette = palette;
        }
        return entry.spans;
    }
}
