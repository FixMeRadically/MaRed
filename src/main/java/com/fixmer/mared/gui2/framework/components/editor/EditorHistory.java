package com.fixmer.mared.gui2.framework.components.editor;

import java.util.ArrayDeque;
import java.util.Deque;

/** Bounded undo/redo for one document. Only adjacent short typing and deletion edits merge. */
public final class EditorHistory {
    private static final int MAX_UNDO = 500;
    private static final long MAX_RETAINED_CHARS = 8L * 1024 * 1024;
    private static final int MAX_MERGED_CHARS = 4096;
    private static final long COALESCE_WINDOW_NANOS = 500_000_000L;

    private final Deque<Edit> undoStack = new ArrayDeque<>();
    private final Deque<Edit> redoStack = new ArrayDeque<>();
    private long retainedCharacters;
    private long lastRecordNanos;
    private boolean groupOpen;

    public void record(Edit edit) {
        if (edit == null || edit.isEmpty()) return;
        add(edit);
        finishGroup();
    }

    public void recordCoalescible(Edit edit) {
        if (edit == null || edit.isEmpty()) return;
        long now = System.nanoTime();
        Edit previous = undoStack.peek();
        if (groupOpen && now - lastRecordNanos < COALESCE_WINDOW_NANOS && previous != null) {
            Edit combined = merge(previous, edit);
            if (combined != null) {
                retainedCharacters -= undoStack.pop().size();
                edit = combined;
            }
        }
        add(edit);
        groupOpen = true;
        lastRecordNanos = now;
    }

    boolean apply(EditorDocument document, Edit edit, boolean coalescible) {
        if (!document.replay(edit, false)) return false;
        if (coalescible) recordCoalescible(edit);
        else record(edit);
        return true;
    }

    void finishGroup() { groupOpen = false; }

    private void add(Edit edit) {
        while (!redoStack.isEmpty()) retainedCharacters -= redoStack.pop().size();
        undoStack.push(edit);
        retainedCharacters += edit.size();
        // Keep at least the most recent edit, even for a large paste or replacement.
        while (undoStack.size() > MAX_UNDO || undoStack.size() > 1 && retainedCharacters > MAX_RETAINED_CHARS)
            retainedCharacters -= undoStack.removeLast().size();
    }

    public boolean undo(EditorDocument document) { return replay(document, true); }
    public boolean redo(EditorDocument document) { return replay(document, false); }

    private boolean replay(EditorDocument document, boolean undo) {
        finishGroup();
        Deque<Edit> source = undo ? undoStack : redoStack;
        Edit edit = source.peek();
        if (edit == null || !document.replay(edit, undo)) return false;
        (undo ? redoStack : undoStack).push(source.pop());
        return true;
    }

    public void clear() {
        undoStack.clear();
        redoStack.clear();
        retainedCharacters = 0;
        finishGroup();
    }

    public long retainedCharacters() { return retainedCharacters; }
    public int undoSize() { return undoStack.size(); }
    public int redoSize() { return redoStack.size(); }

    private static Edit merge(Edit previous, Edit next) {
        if (previous.startLine() != next.startLine() || previous.size() + next.size() > MAX_MERGED_CHARS
            || !previous.isSingleLine() || !next.isSingleLine()) return null;

        int previousCol = previous.startCol();
        int nextCol = next.startCol();
        if (previous.isPureInsert() && next.isPureInsert()
            && nextCol == previousCol + previous.insertedText().length()) {
            return combine(previous, next, previousCol, "", previous.insertedText() + next.insertedText());
        }
        if (!previous.isPureDelete() || !next.isPureDelete()) return null;
        if (previousCol == nextCol + next.removedText().length())
            return combine(previous, next, nextCol, next.removedText() + previous.removedText(), "");
        if (previousCol == nextCol)
            return combine(previous, next, previousCol, previous.removedText() + next.removedText(), "");
        return null;
    }

    private static Edit combine(Edit first, Edit last, int column, String removed, String inserted) {
        return new Edit(first.startLine(), column, removed, inserted,
            first.cursorBeforeLine(), first.cursorBeforeCol(), last.cursorAfterLine(), last.cursorAfterCol());
    }
}
