package com.fixmer.mared.gui2.framework.components.editor;

/** Text replacement and the caret positions before and after it. Columns count UTF-16 units. */
public record Edit(
    int startLine, int startCol,
    String removedText, String insertedText,
    int cursorBeforeLine, int cursorBeforeCol,
    int cursorAfterLine, int cursorAfterCol
) {
    public Edit {
        removedText = EditorDocument.normalizeLineEndings(removedText);
        insertedText = EditorDocument.normalizeLineEndings(insertedText);
    }

    public boolean isEmpty() { return removedText.isEmpty() && insertedText.isEmpty(); }
    public boolean isPureInsert() { return removedText.isEmpty() && !insertedText.isEmpty(); }
    public boolean isPureDelete() { return insertedText.isEmpty() && !removedText.isEmpty(); }
    public boolean isSingleLine() { return removedText.indexOf('\n') < 0 && insertedText.indexOf('\n') < 0; }

    long size() { return (long) removedText.length() + insertedText.length(); }

    public static int[] advancePosition(int line, int column, String text) {
        String value = EditorDocument.normalizeLineEndings(text);
        int lastBreak = -1;
        for (int i = value.indexOf('\n'); i >= 0; i = value.indexOf('\n', i + 1)) {
            line++;
            lastBreak = i;
        }
        int endColumn = lastBreak < 0 ? column + value.length() : value.length() - lastBreak - 1;
        return new int[]{line, endColumn};
    }
}
