package com.fixmer.mared.gui2.framework.components.editor;

import com.fixmer.mared.gui2.framework.theme.MaredThemeRegistry;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Line highlighting for MaRed scripts and vanilla Minecraft functions. */
public final class MaredScriptSpanResolver implements SpanResolver {
    public static final MaredScriptSpanResolver INSTANCE = new MaredScriptSpanResolver(false, false);
    public static final MaredScriptSpanResolver DARK_EDITOR = new MaredScriptSpanResolver(false, true);
    static final MaredScriptSpanResolver MINECRAFT_FUNCTION = new MaredScriptSpanResolver(true, false);

    private static final int MAX_LINE_CHARS = 32_768;
    private static final int MAX_SPANS = 1024;
    private static final int MAX_CACHE_LINE_CHARS = 2048;
    private static final int CACHE_LINES = 192;
    private static final int FRAME_CHARS = 65_536;

    private record Palette(int comment, int keyword, int literal, int builtin, int variable,
                           int string, int operator, int identifier) {}
    private record Key(String text, boolean light) {}

    private static final Palette DARK = new Palette(
        0xFF5C6370, 0xFFC678DD, 0xFFD19A66, 0xFF61AFEF, 0xFFE06C75, 0xFF98C379, 0xFF56B6C2, 0xFFABB2BF);
    private static final Palette LIGHT = new Palette(
        0xFF62656B, 0xFFA626A4, 0xFF986801, 0xFF4078F2, 0xFFE45649, 0xFF28712A, 0xFF0184BC, 0xFF383A42);

    private static final Set<String> COMMANDS = Set.of(
        "say", "print", "log", "debug", "assert", "exit",
        "set", "array", "give", "mc",
        "jump", "attack", "use", "drop", "swap_hands", "select_slot",
        "look", "look_at", "move", "stop",
        "block", "unblock", "toggle",
        "bind", "on", "off", "every", "after", "wait_until",
        "once", "first_join",
        "wait", "delay",
        "call", "return", "break", "continue",
        "if", "elif", "else", "repeat", "for", "while", "func"
    );

    private static final Set<String> CONTROL = Set.of(
        "if", "elif", "else",
        "for", "while", "repeat",
        "func", "call", "return",
        "break", "continue", "exit",
        "in", "to"
    );

    private static final Set<String> LITERALS = Set.of(
        "true", "false", "null"
    );

    private static final Set<String> BUILTIN_FUNCTIONS = Set.of(
        "abs", "min", "max", "clamp", "sign",
        "sqrt", "cbrt", "pow", "floor", "ceil", "round",
        "sin", "cos", "tan", "asin", "acos", "atan", "atan2",
        "log", "log10",
        "random", "uuid", "now", "timestamp",
        "len", "upper", "lower", "trim", "trimStart", "trimEnd",
        "sub", "find", "replace", "replaceAll", "matches",
        "split", "join", "format", "concat", "charAt",
        "startsWith", "endsWith", "startsWithAny",
        "contains", "indexOf",
        "repeat", "padStart", "padEnd",
        "sum", "minList", "maxList", "avg",
        "range", "list", "dist", "dist2d", "lerp",
        "toDeg", "toRad", "wrap",
        "int", "float", "str", "num", "bool",
        "type"
    );

    private final boolean minecraftFunction;
    private final boolean darkOnly;
    private final Map<Key, List<TextSpan>> cache = new LinkedHashMap<>(32, .75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<Key, List<TextSpan>> eldest) {
            return size() > CACHE_LINES;
        }
    };
    private boolean frameOpen;
    private int remainingChars;

    private MaredScriptSpanResolver(boolean minecraftFunction, boolean darkOnly) {
        this.minecraftFunction = minecraftFunction;
        this.darkOnly = darkOnly;
    }

    @Override public int baseColor() {
        return darkOnly ? DARK.identifier() : MaredThemeRegistry.active().text;
    }

    @Override public void beginFrame(EditorDocument document) {
        frameOpen = true;
        remainingChars = FRAME_CHARS;
    }

    @Override public void endFrame() { frameOpen = false; }

    @Override public List<TextSpan> resolveSpans(int line, String text, EditorDocument document) {
        if (text == null || text.isEmpty() || text.length() > MAX_LINE_CHARS) return List.of();
        boolean light = !darkOnly && MaredThemeRegistry.active().light;
        Key key = text.length() <= MAX_CACHE_LINE_CHARS ? new Key(text, light) : null;
        if (key != null) {
            List<TextSpan> cached = cache.get(key);
            if (cached != null) return cached;
        }
        if (frameOpen) {
            if (text.length() > remainingChars) return List.of();
            remainingChars -= text.length();
        }
        List<TextSpan> result = lex(text, light ? LIGHT : DARK);
        if (key != null) cache.put(key, result);
        return result;
    }

    private List<TextSpan> lex(String text, Palette palette) {
        int length = text.length();
        int first = skipSpace(text, 0);
        if (first == length) return List.of();
        if (text.charAt(first) == '#') return List.of(new TextSpan(first, length, palette.comment()));

        List<TextSpan> spans = new ArrayList<>();
        int index = first;
        boolean statementStart = true;
        if (minecraftFunction && text.charAt(index) == '$') {
            spans.add(new TextSpan(index, index + 1, palette.variable()));
            index++;
        }
        while (index < length) {
            int start = index;
            char c = text.charAt(index);
            if (Character.isWhitespace(c)) {
                index = skipSpace(text, index);
                continue;
            }
            if (spans.size() >= MAX_SPANS) return List.of();
            if (!minecraftFunction && text.startsWith("//", index)) {
                spans.add(new TextSpan(index, length, palette.comment()));
                break;
            }

            int color = palette.identifier();
            if (c == '"' || c == '\'') {
                index = quotedEnd(text, index);
                color = palette.string();
            } else if (c == '$' && minecraftFunction && text.startsWith("$(", index)) {
                index = wordEnd(text, index + 2);
                if (index > start + 2 && index < length && text.charAt(index) == ')') {
                    index++;
                    color = palette.variable();
                } else {
                    index = start + 1;
                }
            } else if (c == '$' && !minecraftFunction) {
                index = text.startsWith("${", index) ? interpolationEnd(text, index + 2) : wordEnd(text, index + 1);
                color = index > start + 1 ? palette.variable() : palette.operator();
            } else if (digit(c) || c == '.' && index + 1 < length && digit(text.charAt(index + 1))) {
                index = numberEnd(text, index);
                color = palette.literal();
            } else if (wordStart(c)) {
                index = wordEnd(text, index + 1);
                color = wordColor(text, start, index, statementStart, palette);
            } else {
                index += Character.charCount(text.codePointAt(index));
                if ("=!<>+-*/%&|^~?".indexOf(c) >= 0) {
                    color = palette.operator();
                    if (index < length && pairedOperator(c, text.charAt(index))) index++;
                }
            }
            spans.add(new TextSpan(start, index, color));
            statementStart = !minecraftFunction && (c == ';' || c == '{' || c == '}');
        }
        return List.copyOf(spans);
    }

    private int wordColor(String text, int start, int end, boolean statementStart, Palette palette) {
        if (minecraftFunction) return statementStart ? palette.keyword() : palette.identifier();
        String word = text.substring(start, end);
        if (CONTROL.contains(word) || statementStart && COMMANDS.contains(word)) return palette.keyword();
        if (LITERALS.contains(word)) return palette.literal();
        int next = skipSpace(text, end);
        return next < text.length() && text.charAt(next) == '(' && BUILTIN_FUNCTIONS.contains(word)
            ? palette.builtin() : palette.identifier();
    }

    private static boolean pairedOperator(char first, char second) {
        return second == '=' || (first == second && "&|+-".indexOf(first) >= 0);
    }

    private static int quotedEnd(String text, int start) {
        char quote = text.charAt(start);
        int index = start + 1;
        while (index < text.length()) {
            char c = text.charAt(index++);
            if (c == quote) break;
            if (c == '\\' && index < text.length()) index++;
        }
        return index;
    }

    private static int interpolationEnd(String text, int index) {
        int depth = 1;
        while (index < text.length()) {
            char c = text.charAt(index);
            if (c == '"' || c == '\'') {
                index = quotedEnd(text, index);
                continue;
            }
            index++;
            if (c == '{') depth++;
            if (c == '}' && --depth == 0) break;
        }
        return index;
    }

    private static int numberEnd(String text, int index) {
        int length = text.length();
        while (index < length && digit(text.charAt(index))) index++;
        if (index < length && text.charAt(index) == '.' && index + 1 < length && digit(text.charAt(index + 1))) {
            index++;
            while (index < length && digit(text.charAt(index))) index++;
        }
        if (index >= length || (text.charAt(index) != 'e' && text.charAt(index) != 'E')) return index;
        int digits = index + 1;
        if (digits < length && (text.charAt(digits) == '+' || text.charAt(digits) == '-')) digits++;
        if (digits >= length || !digit(text.charAt(digits))) return index;
        while (digits < length && digit(text.charAt(digits))) digits++;
        return digits;
    }

    private static int skipSpace(String text, int index) {
        while (index < text.length() && Character.isWhitespace(text.charAt(index))) index++;
        return index;
    }

    private static int wordEnd(String text, int index) {
        while (index < text.length() && (wordStart(text.charAt(index)) || digit(text.charAt(index)))) index++;
        return index;
    }

    private static boolean digit(char c) { return c >= '0' && c <= '9'; }

    private static boolean wordStart(char c) {
        return c >= 'a' && c <= 'z' || c >= 'A' && c <= 'Z' || c == '_';
    }
}
