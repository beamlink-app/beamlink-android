package com.termux.terminal;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

/**
 * BeamLink replacement of Termux's JNI {@code TerminalSession} (same class
 * name and call surface so {@code terminal-view} code is used unmodified).
 *
 * 변경 전 (upstream) - 이 클래스는 JNI로 로컬 PTY/shell을 fork하고 I/O
 * 스레드를 돌린다.
 * 변경 후 (BeamLink) - 로컬 프로세스가 없다: 출력 바이트는 {@link DataSink}
 * 을 통해 BeamLink transport로 향하고(terminal.input), PTY 출력은 Host가
 * {@link #append(String)}로 주입한다. 리사이즈는 emulator만 조절하고
 * 실제 PTY 크기는 Host/runtime이 ownership connection으로 반영한다.
 * 변경 이유 - guide §21: Android는 renderer/input surface일 뿐, local PTY 금지.
 * 영향 범위 - terminal-view vendor 코드 전체가 이 shim을 사용한다.
 *
 * All methods must be called on the main (UI) thread — same constraint the
 * upstream class documents for its handler-dispatched equivalents.
 */
public final class TerminalSession extends TerminalOutput {

    /** Sink for bytes the PTY-side (host) must receive: input echo, keys,
     * paste. Implementations forward to TERMINAL_REQUEST terminal.input. */
    public interface DataSink {
        void send(byte[] data, int offset, int count);
    }

    public final String mHandle = UUID.randomUUID().toString();

    TerminalEmulator mEmulator;
    private final TerminalSessionClient mClient;
    private final DataSink mDataSink;
    private String mTitle;
    private boolean mSessionFinished;

    /** UTF-8 staging buffer for {@link #writeCodePoint}. */
    private final byte[] mUtf8InputBuffer = new byte[4];

    public TerminalSession(int columns, int rows, int cellWidthPixels, int cellHeightPixels,
                           int transcriptRows, DataSink dataSink, TerminalSessionClient client) {
        mDataSink = dataSink;
        mClient = client;
        initializeEmulator(columns, rows, cellWidthPixels, cellHeightPixels, transcriptRows);
    }

    private void initializeEmulator(int columns, int rows, int cellWidthPixels, int cellHeightPixels, int transcriptRows) {
        mEmulator = new TerminalEmulator(this, columns, rows, cellWidthPixels, cellHeightPixels, transcriptRows, mClient);
    }

    public TerminalEmulator getEmulator() {
        return mEmulator;
    }

    public String getHandle() {
        return mHandle;
    }

    public boolean isSessionFinished() {
        return mSessionFinished;
    }

    /** The terminal title as set through escape sequences, or null. */
    public String getTitle() {
        return mEmulator == null ? null : mEmulator.getTitle();
    }

    /** Notified after the emulated grid size changes (app debounces the
     * host-side terminal.resize off this; guide §32). */
    public interface GridChangeListener {
        void onGridChanged(int columns, int rows);
    }

    private GridChangeListener mGridChangeListener;

    public void setGridChangeListener(GridChangeListener listener) {
        mGridChangeListener = listener;
    }

    /**
     * Resize the emulated grid. The matching host-side PTY resize is issued
     * by the app layer (it owns the control bridge), not here.
     *
     * 변경 전 정책 - 로컬 리사이즈(글자 크기, 폴드 펼침, 회전)에서 에뮬레이터가
     *   화면 위 줄을 로컬 transcript로 밀어 넣고 줄바꿈을 다시 했다.
     * 변경 후 정책 - 리사이즈 직후 로컬 transcript를 비운다. 화면은 Host가 새
     *   크기로 다시 그려 보낸다.
     * 변경 이유 - 이 세션은 Host 화면의 미러라 로컬 transcript에는 리사이즈
     *   찌꺼기만 쌓인다. 그게 남으면 TerminalView가 터치 드래그를 Host로 넘기지
     *   않고 찌꺼기를 로컬 스크롤해서, opencode 같은 TUI 스크롤이 화면 전체가
     *   밀리는 것처럼 보였다.
     * 영향 범위 - 로컬 그리드 크기가 바뀌는 순간의 transcript만. 실제 스크롤백은
     *   Host(herdr)가 계속 보관하고 terminal.touch_scroll로 접근한다.
     */
    public void updateSize(int columns, int rows, int cellWidthPixels, int cellHeightPixels) {
        if (mEmulator == null) {
            initializeEmulator(columns, rows, cellWidthPixels, cellHeightPixels,
                    TerminalEmulator.DEFAULT_TERMINAL_TRANSCRIPT_ROWS);
        } else {
            mEmulator.resize(columns, rows, cellWidthPixels, cellHeightPixels);
            mEmulator.getScreen().clearTranscript();
        }
        if (mGridChangeListener != null && mEmulator != null) {
            mGridChangeListener.onGridChanged(mEmulator.mColumns, mEmulator.mRows);
        }
    }

    /** Feed PTY output received from the BeamLink host into the emulator. */
    public void append(String text) {
        if (text == null || text.isEmpty() || mEmulator == null) return;
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        mEmulator.append(bytes, bytes.length);
    }

    /** Feed raw PTY output bytes from the host. */
    public void append(byte[] bytes, int length) {
        if (mEmulator != null && length > 0) {
            mEmulator.append(bytes, length);
        }
    }

    /** Write data toward the host PTY. */
    @Override
    public void write(byte[] data, int offset, int count) {
        if (mDataSink != null && count > 0) {
            mDataSink.send(data, offset, count);
        }
    }

    /** Write the Unicode code point encoded in UTF-8 toward the host PTY.
     * Byte-for-byte identical to upstream's staging logic. */
    public void writeCodePoint(boolean prependEscape, int codePoint) {
        if (codePoint > 1114111 || (codePoint >= 0xD800 && codePoint <= 0xDFFF)) {
            throw new IllegalArgumentException("Invalid code point: " + codePoint);
        }

        int bufferPosition = 0;
        if (prependEscape) mUtf8InputBuffer[bufferPosition++] = 27;

        if (codePoint <= 0b1111111) {
            mUtf8InputBuffer[bufferPosition++] = (byte) codePoint;
        } else if (codePoint <= 0b11111111111) {
            mUtf8InputBuffer[bufferPosition++] = (byte) (0b11000000 | (codePoint >> 6));
            mUtf8InputBuffer[bufferPosition++] = (byte) (0b10000000 | (codePoint & 0b111111));
        } else if (codePoint <= 0b1111111111111111) {
            mUtf8InputBuffer[bufferPosition++] = (byte) (0b11100000 | (codePoint >> 12));
            mUtf8InputBuffer[bufferPosition++] = (byte) (0b10000000 | ((codePoint >> 6) & 0b111111));
            mUtf8InputBuffer[bufferPosition++] = (byte) (0b10000000 | (codePoint & 0b111111));
        } else {
            mUtf8InputBuffer[bufferPosition++] = (byte) (0b11110000 | (codePoint >> 18));
            mUtf8InputBuffer[bufferPosition++] = (byte) (0b10000000 | ((codePoint >> 12) & 0b111111));
            mUtf8InputBuffer[bufferPosition++] = (byte) (0b10000000 | ((codePoint >> 6) & 0b111111));
            mUtf8InputBuffer[bufferPosition++] = (byte) (0b10000000 | (codePoint & 0b111111));
        }
        write(mUtf8InputBuffer, 0, bufferPosition);
    }

    // --- TerminalOutput callbacks (emulator → here) ------------------------

    @Override
    public void titleChanged(String oldTitle, String newTitle) {
        mTitle = newTitle;
        if (mClient != null) {
            mClient.onTitleChanged(this);
        }
    }

    @Override
    public void onCopyTextToClipboard(String text) {
        if (mClient != null) {
            mClient.onCopyTextToClipboard(this, text);
        }
    }

    @Override
    public void onPasteTextFromClipboard() {
        if (mClient != null) {
            mClient.onPasteTextFromClipboard(this);
        }
    }

    @Override
    public void onBell() {
        if (mClient != null) {
            mClient.onBell(this);
        }
    }

    @Override
    public void onColorsChanged() {
        if (mClient != null) {
            mClient.onColorsChanged(this);
        }
    }

    /** PTY-side finish signal (terminal.closed / PTY exit). */
    public void finishIfRunning() {
        if (mSessionFinished) return;
        mSessionFinished = true;
        if (mClient != null) {
            mClient.onSessionFinished(this);
        }
    }
}
