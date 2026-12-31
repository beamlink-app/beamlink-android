package com.termux.view;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.Typeface;

import com.termux.terminal.TerminalBuffer;
import com.termux.terminal.TerminalEmulator;
import com.termux.terminal.TerminalRow;
import com.termux.terminal.TextStyle;
import com.termux.terminal.WcWidth;

/**
 * Renderer of a {@link TerminalEmulator} into a {@link Canvas}.
 * <p/>
 * Saves font metrics, so needs to be recreated each time the typeface or font size changes.
 */
public final class TerminalRenderer {

    final int mTextSize;
    final Typeface mTypeface;
    private final Paint mTextPaint = new Paint();

    /** The width of a single mono spaced character obtained by {@link Paint#measureText(String)} on a single 'X'. */
    final float mFontWidth;
    /** The {@link Paint#getFontSpacing()}. See http://www.fampennings.nl/maarten/android/08numgrid/font.png */
    final int mFontLineSpacing;
    /** The {@link Paint#ascent()}. See http://www.fampennings.nl/maarten/android/08numgrid/font.png */
    private final int mFontAscent;
    /** The {@link #mFontLineSpacing} + {@link #mFontAscent}. */
    final int mFontLineSpacingAndAscent;

    private final float[] asciiMeasures = new float[127];

    public TerminalRenderer(int textSize, Typeface typeface) {
        mTextSize = textSize;
        mTypeface = typeface;

        mTextPaint.setTypeface(typeface);
        mTextPaint.setAntiAlias(true);
        mTextPaint.setTextSize(textSize);

        mFontLineSpacing = (int) Math.ceil(mTextPaint.getFontSpacing());
        mFontAscent = (int) Math.ceil(mTextPaint.ascent());
        mFontLineSpacingAndAscent = mFontLineSpacing + mFontAscent;
        mFontWidth = mTextPaint.measureText("X");

        StringBuilder sb = new StringBuilder(" ");
        for (int i = 0; i < asciiMeasures.length; i++) {
            sb.setCharAt(0, (char) i);
            asciiMeasures[i] = mTextPaint.measureText(sb, 0, 1);
        }
    }

    /** Render the terminal to a canvas with at a specified row scroll, and an optional rectangular selection. */
    public final void render(TerminalEmulator mEmulator, Canvas canvas, int topRow,
                             int selectionY1, int selectionY2, int selectionX1, int selectionX2) {
        render(mEmulator, canvas, topRow, mEmulator.mRows, selectionY1, selectionY2, selectionX1, selectionX2, null);
    }

    /**
     * BeamLink: render {@code rowCount} rows from {@code topRow} (one more than the screen
     * while a pixel-scrolled snapshot cuts the first row), with optional find matches
     * painted behind the text.
     */
    public final void render(TerminalEmulator mEmulator, Canvas canvas, int topRow, int rowCount,
                             int selectionY1, int selectionY2, int selectionX1, int selectionX2,
                             TerminalHighlights highlights) {
        final boolean reverseVideo = mEmulator.isReverseVideo();
        final int endRow = Math.min(topRow + rowCount, mEmulator.mRows);
        final int columns = mEmulator.mColumns;
        final int cursorCol = mEmulator.getCursorCol();
        final int cursorRow = mEmulator.getCursorRow();
        final boolean cursorVisible = mEmulator.shouldCursorBeVisible();
        final TerminalBuffer screen = mEmulator.getScreen();
        final int[] palette = mEmulator.mColors.mCurrentColors;
        final int cursorShape = mEmulator.getCursorStyle();

        if (reverseVideo)
            canvas.drawColor(palette[TextStyle.COLOR_INDEX_FOREGROUND], PorterDuff.Mode.SRC);

        float heightOffset = mFontLineSpacingAndAscent;
        int highlightIndex = highlights == null ? -1 : highlights.firstIndexAtOrAfter(topRow);
        for (int row = topRow; row < endRow; row++) {
            heightOffset += mFontLineSpacing;

            if (highlightIndex >= 0) {
                while (highlightIndex < highlights.size() && highlights.rowAt(highlightIndex) == row) {
                    mTextPaint.setColor(highlightIndex == highlights.current()
                        ? TerminalHighlights.CURRENT_MATCH_COLOR : TerminalHighlights.MATCH_COLOR);
                    canvas.drawRect(highlights.startColumnAt(highlightIndex) * mFontWidth,
                        heightOffset - mFontLineSpacingAndAscent + mFontAscent,
                        highlights.endColumnAt(highlightIndex) * mFontWidth, heightOffset, mTextPaint);
                    highlightIndex++;
                }
            }

            final int cursorX = (row == cursorRow && cursorVisible) ? cursorCol : -1;
            int selx1 = -1, selx2 = -1;
            if (row >= selectionY1 && row <= selectionY2) {
                if (row == selectionY1) selx1 = selectionX1;
                selx2 = (row == selectionY2) ? selectionX2 : mEmulator.mColumns;
            }

            TerminalRow lineObject = screen.allocateFullLineIfNecessary(screen.externalToInternalRow(row));
            final char[] line = lineObject.mText;
            final int charsUsedInLine = lineObject.getSpaceUsed();

            long lastRunStyle = 0;
            boolean lastRunInsideCursor = false;
            boolean lastRunInsideSelection = false;
            int lastRunStartColumn = -1;
            int lastRunStartIndex = 0;
            boolean lastRunFontWidthMismatch = false;
            int currentCharIndex = 0;
            float measuredWidthForRun = 0.f;

            for (int column = 0; column < columns; ) {
                final char charAtIndex = line[currentCharIndex];
                final boolean charIsHighsurrogate = Character.isHighSurrogate(charAtIndex);
                final int charsForCodePoint = charIsHighsurrogate ? 2 : 1;
                final int codePoint = charIsHighsurrogate ? Character.toCodePoint(charAtIndex, line[currentCharIndex + 1]) : charAtIndex;
                final int codePointWcWidth = WcWidth.width(codePoint);
                final boolean insideCursor = (cursorX == column || (codePointWcWidth == 2 && cursorX == column + 1));
                final boolean insideSelection = column >= selx1 && column <= selx2;
                final long style = lineObject.getStyle(column);

                // Check if the measured text width for this code point is not the same as that expected by wcwidth().
                // This could happen for some fonts which are not truly monospace, or for more exotic characters such as
                // smileys which android font renders as wide.
                // If this is detected, we draw this code point scaled to match what wcwidth() expects.
                final float measuredCodePointWidth = (codePoint < asciiMeasures.length) ? asciiMeasures[codePoint] : mTextPaint.measureText(line,
                    currentCharIndex, charsForCodePoint);
                final boolean fontWidthMismatch = Math.abs(measuredCodePointWidth / mFontWidth - codePointWcWidth) > 0.01;

                if (style != lastRunStyle || insideCursor != lastRunInsideCursor || insideSelection != lastRunInsideSelection || fontWidthMismatch || lastRunFontWidthMismatch) {
                    if (column == 0) {
                        // Skip first column as there is nothing to draw, just record the current style.
                    } else {
                        final int columnWidthSinceLastRun = column - lastRunStartColumn;
                        final int charsSinceLastRun = currentCharIndex - lastRunStartIndex;
                        int cursorColor = lastRunInsideCursor ? mEmulator.mColors.mCurrentColors[TextStyle.COLOR_INDEX_CURSOR] : 0;
                        boolean invertCursorTextColor = false;
                        if (lastRunInsideCursor && cursorShape == TerminalEmulator.TERMINAL_CURSOR_STYLE_BLOCK) {
                            invertCursorTextColor = true;
                        }
                        drawTextRun(canvas, line, palette, heightOffset, lastRunStartColumn, columnWidthSinceLastRun,
                            lastRunStartIndex, charsSinceLastRun, measuredWidthForRun,
                            cursorColor, cursorShape, lastRunStyle, reverseVideo || invertCursorTextColor || lastRunInsideSelection);
                    }
                    measuredWidthForRun = 0.f;
                    lastRunStyle = style;
                    lastRunInsideCursor = insideCursor;
                    lastRunInsideSelection = insideSelection;
                    lastRunStartColumn = column;
                    lastRunStartIndex = currentCharIndex;
                    lastRunFontWidthMismatch = fontWidthMismatch;
                }
                measuredWidthForRun += measuredCodePointWidth;
                column += codePointWcWidth;
                currentCharIndex += charsForCodePoint;
                while (currentCharIndex < charsUsedInLine && WcWidth.width(line, currentCharIndex) <= 0) {
                    // Eat combining chars so that they are treated as part of the last non-combining code point,
                    // instead of e.g. being considered inside the cursor in the next run.
                    currentCharIndex += Character.isHighSurrogate(line[currentCharIndex]) ? 2 : 1;
                }
            }

            final int columnWidthSinceLastRun = columns - lastRunStartColumn;
            final int charsSinceLastRun = currentCharIndex - lastRunStartIndex;
            int cursorColor = lastRunInsideCursor ? mEmulator.mColors.mCurrentColors[TextStyle.COLOR_INDEX_CURSOR] : 0;
            boolean invertCursorTextColor = false;
            if (lastRunInsideCursor && cursorShape == TerminalEmulator.TERMINAL_CURSOR_STYLE_BLOCK) {
                invertCursorTextColor = true;
            }
            drawTextRun(canvas, line, palette, heightOffset, lastRunStartColumn, columnWidthSinceLastRun, lastRunStartIndex, charsSinceLastRun,
                measuredWidthForRun, cursorColor, cursorShape, lastRunStyle, reverseVideo || invertCursorTextColor || lastRunInsideSelection);
        }
        renderImages(mEmulator, canvas, topRow, endRow);
    }

    private final android.graphics.Rect mImageSource = new android.graphics.Rect();
    private final android.graphics.RectF mImageTarget = new android.graphics.RectF();
    private final android.graphics.Paint mImagePaint = new android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG);

    /*
     * kitty 그림 그리기
     *
     * 변경 전 정책 - (없음) 터미널은 글자만 그렸다.
     * 변경 후 정책 - 글자를 다 그린 뒤 배치를 순서대로(런타임이 z 오름차순으로 보낸다) 그린다. 배치의 화면 행에서
     *   topRow 를 뺀 자리(행 위쪽 = 하이라이트와 같은 식)의 왼쪽 위부터 원본 영역을 그린다. 크기: 런타임이 실제
     *   표시 크기(j·k, 1/1000 칸)를 주면 그 크기, 아니면 kitty 표준 — c·r 둘 다면 그 칸을 채우고, 하나만이면 다른
     *   쪽은 비율대로, 둘 다 없으면 원본 픽셀 크기. 보이는 행 밖이면 건너뛴다. z<0(글자 아래)도 글자 위에
     *   그린다(1단계).
     * 변경 이유 - 폰 터미널에서도 그림을 보이게(2026-12-08).
     * 영향 범위 - 그림 배치가 있는 화면만. 없으면 빈 목록 확인 하나로 끝난다.
     */
    private void renderImages(TerminalEmulator emulator, Canvas canvas, int topRow, int endRow) {
        com.termux.terminal.KittyGraphics graphics = emulator.getKittyGraphics();
        if (graphics.isEmpty()) return;
        final float cellWidth = mFontWidth;
        final float cellHeight = mFontLineSpacing;
        graphics.beginDraw();
        for (com.termux.terminal.KittyGraphics.Placement placement : graphics.getPlacements()) {
            com.termux.terminal.KittyGraphics.Image image = graphics.getImage(placement.imageId);
            if (image == null) continue;
            android.graphics.Bitmap bitmap = graphics.bitmapForDraw(image);
            if (bitmap == null || bitmap.isRecycled()) continue;
            int sourceX = Math.min(placement.sourceX, bitmap.getWidth());
            int sourceY = Math.min(placement.sourceY, bitmap.getHeight());
            int sourceWidth = placement.sourceWidth > 0 ? placement.sourceWidth : bitmap.getWidth() - sourceX;
            int sourceHeight = placement.sourceHeight > 0 ? placement.sourceHeight : bitmap.getHeight() - sourceY;
            sourceWidth = Math.min(sourceWidth, bitmap.getWidth() - sourceX);
            sourceHeight = Math.min(sourceHeight, bitmap.getHeight() - sourceY);
            if (sourceWidth <= 0 || sourceHeight <= 0) continue;
            float width, height;
            if (placement.widthMilli > 0 && placement.heightMilli > 0) {
                width = placement.widthMilli / 1000f * cellWidth;
                height = placement.heightMilli / 1000f * cellHeight;
            } else if (placement.columns > 0 && placement.rows > 0) {
                width = placement.columns * cellWidth;
                height = placement.rows * cellHeight;
            } else if (placement.columns > 0) {
                width = placement.columns * cellWidth;
                height = width * sourceHeight / sourceWidth;
            } else if (placement.rows > 0) {
                height = placement.rows * cellHeight;
                width = height * sourceWidth / sourceHeight;
            } else {
                width = sourceWidth;
                height = sourceHeight;
            }
            int rows = Math.max(1, (int) Math.ceil(height / cellHeight));
            if (placement.row + rows <= topRow || placement.row >= endRow) continue;
            float left = placement.column * cellWidth;
            float top = mFontLineSpacingAndAscent + (placement.row - topRow) * cellHeight;
            mImageSource.set(sourceX, sourceY, sourceX + sourceWidth, sourceY + sourceHeight);
            mImageTarget.set(left, top, left + width, top + height);
            canvas.drawBitmap(bitmap, mImageSource, mImageTarget, mImagePaint);
        }
        graphics.endDraw();
    }

    private void drawTextRun(Canvas canvas, char[] text, int[] palette, float y, int startColumn, int runWidthColumns,
                             int startCharIndex, int runWidthChars, float mes, int cursor, int cursorStyle,
                             long textStyle, boolean reverseVideo) {
        int foreColor = TextStyle.decodeForeColor(textStyle);
        final int effect = TextStyle.decodeEffect(textStyle);
        int backColor = TextStyle.decodeBackColor(textStyle);
        final boolean bold = (effect & (TextStyle.CHARACTER_ATTRIBUTE_BOLD | TextStyle.CHARACTER_ATTRIBUTE_BLINK)) != 0;
        final boolean underline = (effect & TextStyle.CHARACTER_ATTRIBUTE_UNDERLINE) != 0;
        final boolean italic = (effect & TextStyle.CHARACTER_ATTRIBUTE_ITALIC) != 0;
        final boolean strikeThrough = (effect & TextStyle.CHARACTER_ATTRIBUTE_STRIKETHROUGH) != 0;
        final boolean dim = (effect & TextStyle.CHARACTER_ATTRIBUTE_DIM) != 0;

        if ((foreColor & 0xff000000) != 0xff000000) {
            // Let bold have bright colors if applicable (one of the first 8):
            if (bold && foreColor >= 0 && foreColor < 8) foreColor += 8;
            foreColor = palette[foreColor];
        }

        if ((backColor & 0xff000000) != 0xff000000) {
            backColor = palette[backColor];
        }

        // Reverse video here if _one and only one_ of the reverse flags are set:
        final boolean reverseVideoHere = reverseVideo ^ (effect & (TextStyle.CHARACTER_ATTRIBUTE_INVERSE)) != 0;
        if (reverseVideoHere) {
            int tmp = foreColor;
            foreColor = backColor;
            backColor = tmp;
        }

        float left = startColumn * mFontWidth;
        float right = left + runWidthColumns * mFontWidth;

        mes = mes / mFontWidth;
        boolean savedMatrix = false;
        if (Math.abs(mes - runWidthColumns) > 0.01) {
            canvas.save();
            canvas.scale(runWidthColumns / mes, 1.f);
            left *= mes / runWidthColumns;
            right *= mes / runWidthColumns;
            savedMatrix = true;
        }

        if (backColor != palette[TextStyle.COLOR_INDEX_BACKGROUND]) {
            // Only draw non-default background.
            mTextPaint.setColor(backColor);
            canvas.drawRect(left, y - mFontLineSpacingAndAscent + mFontAscent, right, y, mTextPaint);
        }

        if (cursor != 0) {
            mTextPaint.setColor(cursor);
            float cursorHeight = mFontLineSpacingAndAscent - mFontAscent;
            if (cursorStyle == TerminalEmulator.TERMINAL_CURSOR_STYLE_UNDERLINE) cursorHeight /= 4.;
            else if (cursorStyle == TerminalEmulator.TERMINAL_CURSOR_STYLE_BAR) right -= ((right - left) * 3) / 4.;
            canvas.drawRect(left, y - cursorHeight, right, y, mTextPaint);
        }

        if ((effect & TextStyle.CHARACTER_ATTRIBUTE_INVISIBLE) == 0) {
            if (dim) {
                int red = (0xFF & (foreColor >> 16));
                int green = (0xFF & (foreColor >> 8));
                int blue = (0xFF & foreColor);
                // Dim color handling used by libvte which in turn took it from xterm
                // (https://bug735245.bugzilla-attachments.gnome.org/attachment.cgi?id=284267):
                red = red * 2 / 3;
                green = green * 2 / 3;
                blue = blue * 2 / 3;
                foreColor = 0xFF000000 + (red << 16) + (green << 8) + blue;
            }

            mTextPaint.setFakeBoldText(bold);
            mTextPaint.setUnderlineText(underline);
            mTextPaint.setTextSkewX(italic ? -0.35f : 0.f);
            mTextPaint.setStrikeThruText(strikeThrough);
            mTextPaint.setColor(foreColor);

            // The text alignment is the default Paint.Align.LEFT.
            canvas.drawTextRun(text, startCharIndex, runWidthChars, startCharIndex, runWidthChars, left, y - mFontLineSpacingAndAscent, false, mTextPaint);
        }

        if (savedMatrix) canvas.restore();
    }

    /**
     * BeamLink addition: draw an IME preedit (e.g. a Hangul syllable still being
     * composed) over the cursor cell, underlined, in the terminal's own font and
     * cell grid. Nothing here reaches the PTY; the next committed text replaces it.
     */
    public final void renderComposingText(TerminalEmulator emulator, Canvas canvas, int topRow, String text) {
        final int screenRow = emulator.getCursorRow() - topRow;
        if (screenRow < 0 || screenRow >= emulator.mRows || text.isEmpty()) return;

        int cells = 0;
        for (int i = 0; i < text.length(); ) {
            int cp = text.codePointAt(i);
            i += Character.charCount(cp);
            cells += Math.max(1, WcWidth.width(cp));
        }
        final float width = cells * mFontWidth;
        final float gridRight = emulator.mColumns * mFontWidth;
        float left = emulator.getCursorCol() * mFontWidth;
        if (left + width > gridRight) left = Math.max(0, gridRight - width);

        final float y = mFontLineSpacingAndAscent + (screenRow + 1) * mFontLineSpacing;
        final float top = y - mFontLineSpacing;
        final int[] palette = emulator.mColors.mCurrentColors;

        mTextPaint.setFakeBoldText(false);
        mTextPaint.setUnderlineText(false);
        mTextPaint.setTextSkewX(0.f);
        mTextPaint.setStrikeThruText(false);
        mTextPaint.setColor(palette[TextStyle.COLOR_INDEX_BACKGROUND]);
        canvas.drawRect(left, top, left + width, y, mTextPaint);

        mTextPaint.setColor(palette[TextStyle.COLOR_INDEX_FOREGROUND]);
        final float measured = mTextPaint.measureText(text);
        canvas.save();
        if (measured > 0 && Math.abs(measured - width) > 0.5f) canvas.scale(width / measured, 1.f, left, 0);
        canvas.drawText(text, left, y - mFontLineSpacingAndAscent, mTextPaint);
        canvas.restore();

        final float thickness = Math.max(1.f, mFontLineSpacing / 14.f);
        canvas.drawRect(left, y - thickness, left + width, y, mTextPaint);
    }

    public float getFontWidth() {
        return mFontWidth;
    }

    public int getFontLineSpacing() {
        return mFontLineSpacing;
    }
}
