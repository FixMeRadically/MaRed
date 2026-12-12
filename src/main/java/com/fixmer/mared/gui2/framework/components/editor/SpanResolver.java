package com.fixmer.mared.gui2.framework.components.editor;

import com.fixmer.genesis.technology.editor.CodeSyntaxLexer;

import java.util.List;
import java.util.Locale;

/** Colours logical UTF-16 ranges. Uncoloured positions use the default foreground. */
public interface SpanResolver {
    default void beginFrame(EditorDocument document) {}
    default void endFrame() {}

    List<TextSpan> resolveSpans(int line, String text, EditorDocument document);

    default int baseColor() { return 0xFFDDDDDD; }

    static SpanResolver plain() { return PlainSpanResolver.INSTANCE; }

    static SpanResolver plain(int color) { return new PlainSpanResolver(color); }

    /** Keep the existing lexer checkpoints when only the theme changes. */
    static SpanResolver forFile(String file, boolean commandsText, boolean light, int color, SpanResolver current) {
        String path = file == null ? "" : file.toLowerCase(Locale.ROOT);
        if (path.endsWith(".mcfunction")) return MaredScriptSpanResolver.MINECRAFT_FUNCTION;
        if (path.endsWith(".mr") || (commandsText && path.endsWith(".txt")))
            return MaredScriptSpanResolver.INSTANCE;

        CodeSyntaxLexer.Language language = CodeSyntaxLexer.languageFor(path);
        if (current instanceof CodeSyntaxSpanResolver syntax && syntax.language() == language) {
            syntax.theme(light, color);
            return syntax;
        }
        return new CodeSyntaxSpanResolver(language, light, color);
    }
}
