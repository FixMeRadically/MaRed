package com.fixmer.mared.gui2.framework.components.editor;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Line-based text buffer. The editor uses UTF-16 columns and Workspace uses code point offsets. */
public final class EditorDocument {
    private static final int JOURNAL_SIZE = 128;
    private static final int RIGHT = 262, LEFT = 263, DOWN = 264, UP = 265, HOME = 268, END = 269;

    private final List<String> lines = new ArrayList<>(List.of(""));
    private final int[] changedLines = new int[JOURNAL_SIZE];
    private int contentVersion;
    private String cachedValue = "";

    // Row zero always begins at offset zero. Edits invalidate only the affected suffix.
    private int[] pointStarts = new int[16];
    private int indexedThrough;

    private int cursorLine, cursorCol;
    private int selectionLine = -1, selectionCol;
    private int selectionEndLine, selectionEndCol;
    private int desiredColumn = -1;

    public int contentVersion() { return contentVersion; }
    public int lineCount() { return lines.size(); }
    public int lineLength(int line) { return line(line).length(); }
    public String line(int line) { return validLine(line) ? lines.get(line) : ""; }
    public int cursorLine() { return cursorLine; }
    public int cursorCol() { return cursorCol; }

    private boolean validLine(int line) {
        return line >= 0 && line < lines.size();
    }

    private void changed(int firstLine) {
        cachedValue = null;
        indexedThrough = Math.min(indexedThrough, firstLine);
        desiredColumn = -1;
        contentVersion++;
        changedLines[Math.floorMod(contentVersion, JOURNAL_SIZE)] = firstLine;
    }

    /** Each renderer reads the edit journal from its own observed revision. */
    public int changedLineSince(int version) {
        long distance = Integer.toUnsignedLong(contentVersion - version);
        if (distance > JOURNAL_SIZE) return 0;
        int first = lineCount();
        for (int offset = 1; offset <= distance; offset++)
            first = Math.min(first, changedLines[Math.floorMod(version + offset, JOURNAL_SIZE)]);
        return first;
    }

    public String getValue() {
        if (cachedValue == null) cachedValue = String.join("\n", lines);
        return cachedValue;
    }

    private void indexNextRow() {
        int next = indexedThrough + 1;
        if (next >= pointStarts.length) {
            int capacity = Math.min(lines.size(), pointStarts.length + (pointStarts.length >> 1));
            pointStarts = Arrays.copyOf(pointStarts, capacity);
        }
        String previous = lines.get(indexedThrough);
        pointStarts[next] = pointStarts[indexedThrough] + previous.codePointCount(0, previous.length()) + 1;
        indexedThrough = next;
    }

    public int codePointOffset(int line, int column) {
        int end = cursorBoundary(line, column);
        while (indexedThrough < line) indexNextRow();
        return pointStarts[line] + lines.get(line).codePointCount(0, end);
    }

    public int[] codePointPosition(int offset) {
        int target = Math.max(0, offset);
        while (indexedThrough < lines.size() - 1 && pointStarts[indexedThrough] < target) indexNextRow();
        int row = Arrays.binarySearch(pointStarts, 0, indexedThrough + 1, target);
        if (row < 0) row = -row - 2;
        String text = lines.get(row);
        int column = target - pointStarts[row];
        if (row == lines.size() - 1) column = Math.min(column, text.codePointCount(0, text.length()));
        return new int[]{row, text.offsetByCodePoints(0, column)};
    }

    public boolean hasSelection() {
        return selectionLine >= 0 && (selectionLine != selectionEndLine || selectionCol != selectionEndCol);
    }

    public int[] orderedSelection() {
        if (!hasSelection()) return null;
        if (selectionLine < selectionEndLine || selectionLine == selectionEndLine && selectionCol <= selectionEndCol)
            return new int[]{selectionLine, selectionCol, selectionEndLine, selectionEndCol};
        return new int[]{selectionEndLine, selectionEndCol, selectionLine, selectionCol};
    }

    public String getSelectedText() {
        var selection = orderedSelection();
        return selection == null ? "" : getTextRange(selection[0], selection[1], selection[2], selection[3]);
    }

    private boolean validRange(int firstLine, int firstCol, int lastLine, int lastCol) {
        return validLine(firstLine) && validLine(lastLine)
            && firstCol >= 0 && firstCol <= lineLength(firstLine)
            && lastCol >= 0 && lastCol <= lineLength(lastLine)
            && (firstLine < lastLine || firstLine == lastLine && firstCol <= lastCol);
    }

    public String getTextRange(int firstLine, int firstCol, int lastLine, int lastCol) {
        if (!validRange(firstLine, firstCol, lastLine, lastCol)) return "";
        if (firstLine == lastLine) return lines.get(firstLine).substring(firstCol, lastCol);
        String start = lines.get(firstLine);
        var value = new StringBuilder().append(start, firstCol, start.length());
        for (int line = firstLine + 1; line < lastLine; line++) value.append('\n').append(lines.get(line));
        return value.append('\n').append(lines.get(lastLine), 0, lastCol).toString();
    }

    private int cursorBoundary(int line, int column) {
        String text = lines.get(line);
        int end = Math.clamp(column, 0, text.length());
        if (end > 0 && end < text.length() && Character.isSurrogatePair(text.charAt(end - 1), text.charAt(end)))
            return end - 1;
        return end;
    }

    public void setCursor(int line, int column) {
        desiredColumn = -1;
        cursorLine = Math.clamp(line, 0, lines.size() - 1);
        cursorCol = cursorBoundary(cursorLine, column);
    }

    public void clearSelection() { selectionLine = -1; }

    public void startSelection(int line, int column) {
        selectionLine = Math.clamp(line, 0, lines.size() - 1);
        selectionCol = cursorBoundary(selectionLine, column);
        selectionEndLine = selectionLine;
        selectionEndCol = selectionCol;
    }

    public void extendSelection(int line, int column) {
        selectionEndLine = Math.clamp(line, 0, lines.size() - 1);
        selectionEndCol = cursorBoundary(selectionEndLine, column);
    }

    public void selectAll() {
        startSelection(0, 0);
        int last = lineCount() - 1;
        setCursor(last, lineLength(last));
        extendSelection(cursorLine, cursorCol);
    }

    /** Stores LF. CRLF and bare CR input retain their line boundaries. */
    public static String normalizeLineEndings(String text) {
        if (text == null) return "";
        if (text.indexOf('\r') < 0) return text;
        return text.replace("\r\n", "\n").replace('\r', '\n');
    }

    public void setValue(String text) {
        String value = normalizeLineEndings(text);
        lines.clear();
        lines.addAll(Arrays.asList(value.split("\n", -1)));
        pointStarts = new int[16];
        clearSelection();
        setCursor(0, 0);
        changed(0);
        cachedValue = value;
    }

    public void replaceRange(int firstLine, int firstCol, int lastLine, int lastCol, String text) {
        if (!validRange(firstLine, firstCol, lastLine, lastCol)) return;
        replaceValidated(firstLine, firstCol, lastLine, lastCol, normalizeLineEndings(text));
    }

    private void replaceValidated(int firstLine, int firstCol, int lastLine, int lastCol, String inserted) {
        String first = lines.get(firstLine);
        String last = lines.get(lastLine);
        String prefix = first.substring(0, firstCol);
        String suffix = last.substring(lastCol);
        int newline = inserted.indexOf('\n');
        int endLine = firstLine;
        int endColumn = firstCol + inserted.length();
        if (newline < 0) {
            lines.set(firstLine, prefix + inserted + suffix);
            if (firstLine != lastLine) lines.subList(firstLine + 1, lastLine + 1).clear();
        } else {
            String[] rows = inserted.split("\n", -1);
            endLine = firstLine + rows.length - 1;
            endColumn = rows[rows.length - 1].length();
            rows[0] = prefix + rows[0];
            rows[rows.length - 1] += suffix;
            lines.subList(firstLine, lastLine + 1).clear();
            lines.addAll(firstLine, Arrays.asList(rows));
        }
        clearSelection();
        setCursor(endLine, endColumn);
        changed(firstLine);
    }

    /** Replay uses exact UTF-16 ranges, including edits that split or join a surrogate pair. */
    boolean replay(Edit edit, boolean undo) {
        if (edit == null || edit.isEmpty()) return false;
        String expected = undo ? edit.insertedText() : edit.removedText();
        int row = edit.startLine(), column = edit.startCol();
        if (!matchesAt(row, column, expected)) return false;
        int[] end = Edit.advancePosition(row, column, expected);
        String replacement = undo ? edit.removedText() : edit.insertedText();
        replaceValidated(row, column, end[0], end[1], replacement);
        if (undo) setCursor(edit.cursorBeforeLine(), edit.cursorBeforeCol());
        else setCursor(edit.cursorAfterLine(), edit.cursorAfterCol());
        return true;
    }

    private boolean matchesAt(int row, int column, String expected) {
        int offset = 0;
        while (validLine(row)) {
            int newline = expected.indexOf('\n', offset);
            int end = newline < 0 ? expected.length() : newline;
            String line = lines.get(row);
            int length = end - offset;
            if (!line.regionMatches(column, expected, offset, length)) return false;
            if (newline < 0) return true;
            if (column + length != line.length()) return false;
            row++;
            column = 0;
            offset = newline + 1;
        }
        return false;
    }

    public void applyEdit(Edit edit) { replay(edit, false); }
    public void revertEdit(Edit edit) { replay(edit, true); }

    public void insertChar(char c) { insertString(String.valueOf(c)); }

    public void insertString(String text) {
        if (text == null || text.isEmpty()) return;
        var selected = orderedSelection();
        if (selected == null) replaceRange(cursorLine, cursorCol, cursorLine, cursorCol, text);
        else replaceRange(selected[0], selected[1], selected[2], selected[3], text);
    }

    public void deleteBeforeCursor() {
        if (cursorCol > 0) {
            int start = lines.get(cursorLine).offsetByCodePoints(cursorCol, -1);
            replaceRange(cursorLine, start, cursorLine, cursorCol, "");
        }
    }

    public void deleteNBeforeCursor(int count) {
        if (count > 0 && cursorCol > 0) {
            int start = cursorBoundary(cursorLine, cursorCol - count);
            replaceRange(cursorLine, start, cursorLine, cursorCol, "");
        }
    }

    public void deleteAfterCursor() {
        String line = lines.get(cursorLine);
        if (cursorCol < line.length()) {
            int end = line.offsetByCodePoints(cursorCol, 1);
            replaceRange(cursorLine, cursorCol, cursorLine, end, "");
        }
    }

    public void mergeWithPreviousLine() {
        if (cursorLine > 0) replaceRange(cursorLine - 1, lineLength(cursorLine - 1), cursorLine, 0, "");
    }

    public void mergeWithNextLine() {
        if (cursorLine + 1 < lineCount()) {
            int column = cursorCol;
            replaceRange(cursorLine, lineLength(cursorLine), cursorLine + 1, 0, "");
            setCursor(cursorLine, column);
        }
    }

    public void insertNewLine(String indent) { insertString("\n" + normalizeLineEndings(indent)); }

    public void deleteSelection() {
        var selected = orderedSelection();
        if (selected != null) replaceRange(selected[0], selected[1], selected[2], selected[3], "");
    }

    public boolean navigate(int key, boolean ctrl, boolean shift) {
        if (key < RIGHT || key > UP && key != HOME && key != END) return false;
        if (!shift && hasSelection() && !ctrl && (key == RIGHT || key == LEFT)) {
            int[] range = orderedSelection();
            int side = key == LEFT ? 0 : 2;
            setCursor(range[side], range[side + 1]);
            clearSelection();
            return true;
        }
        if (shift && !hasSelection()) startSelection(cursorLine, cursorCol);
        if (!shift) clearSelection();
        switch (key) {
            case RIGHT, LEFT -> {
                desiredColumn = -1;
                if (ctrl) moveWord(key == RIGHT);
                else step(key == RIGHT);
            }
            case HOME, END -> {
                if (ctrl) cursorLine = key == HOME ? 0 : lineCount() - 1;
                setCursor(cursorLine, key == HOME ? 0 : lineLength(cursorLine));
            }
            default -> moveVertical(key == UP ? -1 : 1, ctrl);
        }
        if (shift) extendSelection(cursorLine, cursorCol);
        return true;
    }

    private void moveVertical(int direction, boolean paragraph) {
        if (desiredColumn < 0) desiredColumn = cursorCol;
        int row = cursorLine + direction;
        if (paragraph) {
            while (row > 0 && row < lineCount() - 1 && !lines.get(row).isBlank()) row += direction;
        }
        cursorLine = Math.clamp(row, 0, lineCount() - 1);
        cursorCol = cursorBoundary(cursorLine, desiredColumn);
    }

    private int neighbor(boolean right) {
        String line = lines.get(cursorLine);
        if (right) {
            if (cursorCol < line.length()) return line.codePointAt(cursorCol);
            return cursorLine + 1 < lineCount() ? '\n' : -1;
        }
        if (cursorCol > 0) return line.codePointBefore(cursorCol);
        return cursorLine > 0 ? '\n' : -1;
    }

    private void step(boolean right) {
        int code = neighbor(right);
        if (code < 0) return;
        if (right && cursorCol == lineLength(cursorLine)) {
            cursorLine++;
            cursorCol = 0;
        } else if (!right && cursorCol == 0) {
            cursorLine--;
            cursorCol = lineLength(cursorLine);
        } else {
            cursorCol += (right ? 1 : -1) * Character.charCount(code);
        }
    }

    private static int wordKind(int code) {
        if (code < 0) return -1;
        if (Character.isWhitespace(code)) return 0;
        return Character.isJavaIdentifierPart(code) ? 1 : 2;
    }

    private void moveWord(boolean right) {
        if (!right) while (wordKind(neighbor(false)) == 0) step(false);
        int kind = wordKind(neighbor(right));
        if (kind >= 0) while (wordKind(neighbor(right)) == kind) step(right);
        if (right) while (wordKind(neighbor(true)) == 0) step(true);
    }

    public void moveLeft() { navigate(LEFT, false, false); }
    public void moveRight() { navigate(RIGHT, false, false); }
    public void moveUp() { navigate(UP, false, false); }
    public void moveDown() { navigate(DOWN, false, false); }
    public void moveHome() { setCursor(cursorLine, 0); }
    public void moveEnd() { setCursor(cursorLine, lineLength(cursorLine)); }

    /** @deprecated Use the document value and delta history. */
    @Deprecated
    public String[] snapshotLines() { return lines.toArray(String[]::new); }

    /** @deprecated Use the document value and delta history. */
    @Deprecated
    public void applySnapshot(String[] snapshot, int line, int column) {
        setValue(String.join("\n", snapshot));
        setCursor(line, column);
    }
}
