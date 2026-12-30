package com.termux.view;

import com.termux.terminal.TerminalBuffer;
import com.termux.terminal.TerminalEmulator;
import com.termux.terminal.TerminalRow;
import com.termux.terminal.WcWidth;

import java.util.Arrays;
import java.util.Locale;

/**
 * BeamLink addition: find-in-terminal matches over one emulator's rows
 * (transcript and screen), sorted by row then column. Columns are cell
 * columns, so wide (CJK) characters count as two. A match never spans a line
 * break, including a soft wrap.
 */
public final class TerminalHighlights {

    /** Match background drawn behind the text. */
    public static final int MATCH_COLOR = 0x66FFC107;
    /** The selected match (the one next/previous moved to). */
    public static final int CURRENT_MATCH_COLOR = 0xCCFF6D00;

    private final int[] mRows;
    private final int[] mStartColumns;
    private final int[] mEndColumns;
    private final int mCurrent;

    private TerminalHighlights(int[] rows, int[] startColumns, int[] endColumns, int current) {
        mRows = rows;
        mStartColumns = startColumns;
        mEndColumns = endColumns;
        mCurrent = current;
    }

    public int size() {
        return mRows.length;
    }

    public int rowAt(int index) {
        return mRows[index];
    }

    public int startColumnAt(int index) {
        return mStartColumns[index];
    }

    /** Exclusive end column. */
    public int endColumnAt(int index) {
        return mEndColumns[index];
    }

    /** Index of the selected match, or -1. */
    public int current() {
        return mCurrent;
    }

    /** The same matches with another one selected. */
    public TerminalHighlights withCurrent(int index) {
        int current = mRows.length == 0 ? -1 : Math.floorMod(index, mRows.length);
        return new TerminalHighlights(mRows, mStartColumns, mEndColumns, current);
    }

    /** First match whose row is {@code >= row}; {@link #size()} when none. */
    int firstIndexAtOrAfter(int row) {
        int low = 0;
        int high = mRows.length;
        while (low < high) {
            int mid = (low + high) >>> 1;
            if (mRows[mid] < row) low = mid + 1;
            else high = mid;
        }
        return low;
    }

    /**
     * All case-insensitive matches of {@code query} in the emulator, oldest row
     * first, with the last one (closest to the live edge) selected.
     */
    public static TerminalHighlights find(TerminalEmulator emulator, String query) {
        if (emulator == null || query == null || query.isEmpty()) return empty();
        final String needle = query.toLowerCase(Locale.ROOT);
        final TerminalBuffer screen = emulator.getScreen();
        final int columns = emulator.mColumns;
        final int firstRow = -screen.getActiveTranscriptRows();
        int[] rows = new int[16];
        int[] starts = new int[16];
        int[] ends = new int[16];
        int count = 0;
        StringBuilder text = new StringBuilder(columns);
        int[] columnOfChar = new int[columns * 2 + 2];
        for (int row = firstRow; row < emulator.mRows; row++) {
            TerminalRow line = screen.allocateFullLineIfNecessary(screen.externalToInternalRow(row));
            char[] chars = line.mText;
            int used = line.getSpaceUsed();
            text.setLength(0);
            if (columnOfChar.length < used + 1) columnOfChar = new int[used + 1];
            int column = 0;
            for (int i = 0; i < used && column < columns; ) {
                char c = chars[i];
                int codePoint = Character.isHighSurrogate(c) && i + 1 < used ? Character.toCodePoint(c, chars[i + 1]) : c;
                int charCount = Character.charCount(codePoint);
                int width = WcWidth.width(codePoint);
                for (int k = 0; k < charCount; k++) {
                    columnOfChar[text.length()] = column;
                    text.append(chars[i + k]);
                }
                if (width > 0) column += width;
                i += charCount;
            }
            columnOfChar[text.length()] = column;
            String haystack = text.toString().toLowerCase(Locale.ROOT);
            if (haystack.length() != text.length()) continue; // case folding changed lengths; skip rather than misplace
            int from = 0;
            while (true) {
                int at = haystack.indexOf(needle, from);
                if (at < 0) break;
                if (count == rows.length) {
                    rows = Arrays.copyOf(rows, count * 2);
                    starts = Arrays.copyOf(starts, count * 2);
                    ends = Arrays.copyOf(ends, count * 2);
                }
                rows[count] = row;
                starts[count] = columnOfChar[at];
                ends[count] = Math.max(columnOfChar[at] + 1, columnOfChar[at + needle.length()]);
                count++;
                from = at + Math.max(1, needle.length());
            }
        }
        return new TerminalHighlights(Arrays.copyOf(rows, count), Arrays.copyOf(starts, count),
            Arrays.copyOf(ends, count), count - 1);
    }

    public static TerminalHighlights empty() {
        return new TerminalHighlights(new int[0], new int[0], new int[0], -1);
    }
}
