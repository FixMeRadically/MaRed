package com.fixmer.mared.gui2.framework.components.editor;

import com.fixmer.mared.technology.editor.GenesisEditorVisuals;

import java.util.List;

/** Uses the foreground directly, without allocating a span for every line. */
final class PlainSpanResolver implements SpanResolver {
    static final PlainSpanResolver INSTANCE = new PlainSpanResolver();

    private final Integer color;

    private PlainSpanResolver() { color = null; }

    PlainSpanResolver(int color) { this.color = color; }

    @Override public int baseColor() { return color == null ? GenesisEditorVisuals.text() : color; }

    @Override public List<TextSpan> resolveSpans(int line, String text, EditorDocument document) {
        return List.of();
    }
}
