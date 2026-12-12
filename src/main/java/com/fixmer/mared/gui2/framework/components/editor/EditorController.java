package com.fixmer.mared.gui2.framework.components.editor;

import com.fixmer.mared.MaredSettings;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;

/** Translates editor input into one document edit and one history entry. */
public final class EditorController {
    private static final int SHIFT = 1, CONTROL = 2, ALT = 4;
    private static final int DOWN = 264, UP = 265;

    private final EditorHost host;
    private final EditorDocument document;
    private final EditorHistory history;
    private final EditorView view;
    private final Runnable onChanged;
    private boolean selecting;

    public interface EditorHost {
        int x();
        int y();
        int w();
        int h();
        boolean focused();
        void requestFocus();
        boolean editable();
        String clipboardGet();
        void clipboardSet(String text);
    }

    public EditorController(EditorHost host, EditorDocument document, EditorHistory history,
                            EditorView view, Runnable onChanged) {
        this.host = host;
        this.document = document;
        this.history = history;
        this.view = view;
        this.onChanged = onChanged;
        history.finishGroup();
    }

    private Font font() { return Minecraft.getInstance().font; }

    public boolean charTyped(char character, int modifiers) {
        if (!host.focused() || !host.editable()) return false;
        if (character == '\r') return true;
        if (character < 32) return false;

        if (character == '{' && shouldAutoIndentOnBrace()) insertBraceBlock();
        else replaceSelection(String.valueOf(character), true);
        return true;
    }

    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (!host.focused()) return false;
        boolean ctrl = (modifiers & CONTROL) != 0;
        boolean shift = (modifiers & SHIFT) != 0;

        if (host.editable() && (modifiers & ALT) != 0 && !ctrl && !shift && (keyCode == UP || keyCode == DOWN))
            return lineAction(keyCode == UP ? EditorLineActions.Action.UP : EditorLineActions.Action.DOWN);
        if (document.navigate(keyCode, ctrl, shift)) {
            history.finishGroup();
            refreshCaret();
            return true;
        }
        if (ctrl && keyCode == 67) {
            copySelection();
            return true;
        }
        if (ctrl && keyCode == 65) {
            history.finishGroup();
            document.selectAll();
            refreshCaret();
            return true;
        }
        if (!host.editable()) return false;
        if (keyCode == 258 && !ctrl)
            return lineAction(shift ? EditorLineActions.Action.OUTDENT : EditorLineActions.Action.INDENT);
        if (ctrl && keyCode == 68 && !shift)
            return lineAction(EditorLineActions.Action.DUPLICATE);
        return ctrl ? shortcut(keyCode, shift) : editKey(keyCode);
    }

    private boolean shortcut(int key, boolean shift) {
        switch (key) {
            case 86 -> {
                String text = EditorDocument.normalizeLineEndings(host.clipboardGet());
                if (!text.isEmpty()) replaceSelection(text, false);
            }
            case 88 -> {
                if (document.hasSelection()) {
                    copySelection();
                    replaceSelection("", false);
                }
            }
            case 90 -> {
                if (shift ? history.redo(document) : history.undo(document)) notifyEdit();
            }
            case 89 -> {
                if (history.redo(document)) notifyEdit();
            }
            default -> { return false; }
        }
        return true;
    }

    private boolean editKey(int key) {
        switch (key) {
            case 257, 335 -> insertNewLine();
            case 259 -> erase(true);
            case 261 -> erase(false);
            default -> { return false; }
        }
        return true;
    }

    private boolean lineAction(EditorLineActions.Action action) {
        if (EditorLineActions.apply(document, history, action, MaredSettings.indentUnit(), "")) notifyEdit();
        return true;
    }

    private void copySelection() {
        if (document.hasSelection()) host.clipboardSet(document.getSelectedText());
    }

    // Enter, paste, typing, and cut all operate on the same range, ordered from the selection's beginning.
    private int[] selectedRange() {
        int[] range = document.orderedSelection();
        if (range != null) return range;
        int row = document.cursorLine(), column = document.cursorCol();
        return new int[]{row, column, row, column};
    }

    private void replaceSelection(String inserted, boolean typing) {
        int[] range = selectedRange();
        int[] caret = Edit.advancePosition(range[0], range[1], inserted);
        replace(range, inserted, caret, typing && !document.hasSelection());
    }

    private void replace(int[] range, String inserted, int[] caret, boolean coalescible) {
        String removed = document.getTextRange(range[0], range[1], range[2], range[3]);
        var edit = new Edit(range[0], range[1], removed, inserted, document.cursorLine(), document.cursorCol(),
            caret[0], caret[1]);
        if (history.apply(document, edit, coalescible)) notifyEdit();
    }

    private void insertNewLine() {
        int[] range = selectedRange();
        int row = range[0], column = range[1];
        String indent = shouldAutoIndentOnEnter() ? indentAfter(row, column) : "";
        replace(range, "\n" + indent, new int[]{row + 1, indent.length()}, false);
    }

    private void erase(boolean backward) {
        if (document.hasSelection()) {
            replaceSelection("", false);
            return;
        }
        int row = document.cursorLine(), column = document.cursorCol();
        String line = document.line(row);

        if (backward && column > 0) {
            int start = deletionStart(line, column);
            replace(new int[]{row, start, row, column}, "", new int[]{row, start}, true);
        } else if (!backward && column < line.length()) {
            int end = line.offsetByCodePoints(column, 1);
            replace(new int[]{row, column, row, end}, "", new int[]{row, column}, true);
        } else if (backward && row > 0) {
            int previousEnd = document.lineLength(row - 1);
            replace(new int[]{row - 1, previousEnd, row, 0}, "", new int[]{row - 1, previousEnd}, false);
        } else if (!backward && row + 1 < document.lineCount()) {
            replace(new int[]{row, column, row + 1, 0}, "", new int[]{row, column}, false);
        }
    }

    private static int deletionStart(String line, int column) {
        if (!MaredSettings.isBackspaceRemovesIndent() || column > indentLength(line))
            return line.offsetByCodePoints(column, -1);
        String unit = MaredSettings.indentUnit();
        if (!unit.isEmpty() && line.startsWith(unit, column - unit.length())) return column - unit.length();
        if (line.charAt(column - 1) == '\t') return column - 1;
        int start = column - 1;
        int limit = Math.max(0, column - unit.length());
        while (start > limit && line.charAt(start - 1) == ' ') start--;
        return start;
    }

    private static boolean shouldAutoIndentOnBrace() {
        var mode = MaredSettings.getAutoIndent();
        return mode == MaredSettings.AutoIndent.SIMPLE || mode == MaredSettings.AutoIndent.FULL;
    }

    private static boolean shouldAutoIndentOnEnter() {
        var mode = MaredSettings.getAutoIndent();
        return mode == MaredSettings.AutoIndent.SMART || mode == MaredSettings.AutoIndent.FULL;
    }

    private void insertBraceBlock() {
        int[] range = selectedRange();
        String line = document.line(range[0]);
        String indent = line.substring(0, indentLength(line));
        String innerIndent = indent + MaredSettings.indentUnit();
        String inserted = "{\n" + innerIndent + "\n" + indent + "}";
        replace(range, inserted, new int[]{range[0] + 1, innerIndent.length()}, false);
    }

    private String indentAfter(int row, int column) {
        String line = document.line(row);
        String indent = line.substring(0, indentLength(line));
        int last = column;
        while (last > 0 && line.charAt(last - 1) <= ' ') last--;
        if (last > 0 && line.charAt(last - 1) == '{') return indent + MaredSettings.indentUnit();
        return indent;
    }

    private static int indentLength(String line) {
        int column = 0;
        while (column < line.length()) {
            char character = line.charAt(column);
            if (character != ' ' && character != '\t') break;
            column++;
        }
        return column;
    }

    private void refreshCaret() {
        view.resetBlink();
        ensureCursorVisible();
    }

    private void notifyEdit() {
        refreshCaret();
        onChanged.run();
    }

    public void onMouseClicked(double mx, double my) {
        int x = host.x();
        int y = host.y();
        int w = host.w();
        int h = host.h();

        if (view.isOverScrollbar(mx, my, x, y, w, h, document, font())) {
            view.beginScrollbarDrag(my);
            return;
        }

        history.finishGroup();
        host.requestFocus();
        int[] pos = view.pixelToPos(mx, my, x, y, w, h, document, font());
        document.setCursor(pos[0], pos[1]);
        document.startSelection(pos[0], pos[1]);
        selecting = true;
        view.resetBlink();
        ensureCursorVisible();
    }

    public boolean onMouseDragged(double mx, double my, int button,
                                  double dx, double dy) {
        int w = host.w();
        int h = host.h();

        if (view.isDraggingScrollbar()) {
            view.dragScrollbar(my, w, h, document, font());
            return true;
        }
        if (!selecting) return false;

        int x = host.x();
        int y = host.y();

        int[] pos = view.pixelToPos(mx, my, x, y, w, h, document, font());
        document.setCursor(pos[0], pos[1]);
        document.extendSelection(pos[0], pos[1]);
        ensureCursorVisible();
        return true;
    }

    public void onMouseReleased(double mx, double my, int button) {
        selecting = false;
        view.endScrollbarDrag();
    }

    public boolean onMouseScrolled(double deltaY) {
        return view.mouseScrolled(deltaY, host.w(), host.h(), document, font());
    }

    private void ensureCursorVisible() {
        view.ensureCursorVisible(host.w(), host.h(), document, font());
    }
}
