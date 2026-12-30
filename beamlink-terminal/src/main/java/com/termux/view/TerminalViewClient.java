package com.termux.view;

import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;

import com.termux.terminal.TerminalSession;

/**
 * The interface for communication between {@link TerminalView} and its client. It allows for getting
 * various  configuration options from the client and for sending back data to the client like logs,
 * key events, both hardware and IME (which makes it different from that available with
 * {@link View#setOnKeyListener(View.OnKeyListener)}, etc. It must be set for the
 * {@link TerminalView} through {@link TerminalView#setTerminalViewClient(TerminalViewClient)}.
 */
public interface TerminalViewClient {

    /**
     * Callback function on scale events according to {@link ScaleGestureDetector#getScaleFactor()}.
     */
    float onScale(float scale);



    /**
     * On a single tap on the terminal if terminal mouse reporting not enabled.
     */
    void onSingleTapUp(MotionEvent e);

    /**
     * The user dragged the viewport, but this view mirrors a full-screen host
     * (herdr) so the local transcript is empty by construction. Return true to
     * say the scroll was handled elsewhere (i.e. forwarded to the Host, which
     * owns both scrollback and the authoritative alternate/mouse pane mode).
     * Default false keeps stock Termux behaviour.
     */
    default boolean onScrollGesture(boolean up, int lines) { return false; }

    /** BeamLink: whether the soft keyboard currently covers part of the
     * window. While it does, a shrinking view keeps its row count (the PTY is
     * not resized) and the content is lifted to keep the cursor visible. */
    default boolean isSoftKeyboardShowing(View view) { return false; }

    /** {@link #onLiveDrag} result: the view handles the drag itself (host-routed scroll). */
    int LIVE_DRAG_PASS = 0;
    /** {@link #onLiveDrag} result: the client took the drag (history fetch or decision pending). */
    int LIVE_DRAG_CONSUMED = 1;

    /** BeamLink: a finger went down on the live (non-history) surface. Clients use it
     * to reset per-gesture state and to prefetch the pane's input modes. */
    default void onLiveTouchDown() {}

    /** BeamLink: a vertical touch drag on the live surface, in pixels; positive means
     * toward older lines. Return {@link #LIVE_DRAG_CONSUMED} when the client opens a
     * local history snapshot for this pane instead of routing the drag to the host. */
    default int onLiveDrag(float upPx) { return LIVE_DRAG_PASS; }

    /** BeamLink: a fetched history snapshot was shown ({@code true}) or the view went
     * back to the live screen ({@code false}). */
    default void onHistoryModeChanged(boolean showing) {}

    /** BeamLink: the history snapshot was scrolled close to its oldest loaded row;
     * a client that can page further back loads the next older page now. */
    default void onHistoryNearTop() {}

    /** BeamLink: a quick single tap on the live surface at a 0-based cell. */
    default void onTerminalTap(int column, int row) {}

    /** BeamLink: a sideways drag across the terminal is in progress; {@code dx} is the
     * finger's horizontal travel since touch-down (negative = toward the next tab). */
    default void onHorizontalDrag(float dx) {}

    /** BeamLink: the sideways drag ended (or was cancelled with {@code dx = 0}).
     * {@code velocityX} is the release fling speed in px/s, 0 when there was none. */
    default void onHorizontalDragEnd(float dx, float velocityX) {}

    boolean shouldBackButtonBeMappedToEscape();

    boolean shouldEnforceCharBasedInput();

    boolean shouldUseCtrlSpaceWorkaround();

    boolean isTerminalViewSelected();



    void copyModeChanged(boolean copyMode);



    boolean onKeyDown(int keyCode, KeyEvent e, TerminalSession session);

    boolean onKeyUp(int keyCode, KeyEvent e);

    boolean onLongPress(MotionEvent event);



    boolean readControlKey();

    boolean readAltKey();

    boolean readShiftKey();

    boolean readFnKey();



    boolean onCodePoint(int codePoint, boolean ctrlDown, TerminalSession session);


    void onEmulatorSet();


    void logError(String tag, String message);

    void logWarn(String tag, String message);

    void logInfo(String tag, String message);

    void logDebug(String tag, String message);

    void logVerbose(String tag, String message);

    void logStackTraceWithMessage(String tag, String message, Exception e);

    void logStackTrace(String tag, Exception e);

}
