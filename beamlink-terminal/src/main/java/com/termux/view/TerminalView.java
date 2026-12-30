package com.termux.view;

import android.annotation.SuppressLint;
import android.annotation.TargetApi;
import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Typeface;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.Editable;
import android.text.InputType;
import android.text.TextUtils;
import android.util.AttributeSet;
import android.view.ActionMode;
import android.view.HapticFeedbackConstants;
import android.view.InputDevice;
import android.view.KeyCharacterMap;
import android.view.KeyEvent;
import android.view.Menu;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewTreeObserver;
import android.view.accessibility.AccessibilityManager;
import android.view.autofill.AutofillManager;
import android.view.autofill.AutofillValue;
import android.view.inputmethod.BaseInputConnection;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import android.view.inputmethod.InputMethodManager;
import android.widget.Scroller;

import androidx.annotation.Nullable;
import androidx.annotation.RequiresApi;

import com.termux.terminal.KeyHandler;
import com.termux.terminal.TerminalEmulator;
import com.termux.terminal.TerminalSession;
import com.termux.view.textselection.TextSelectionCursorController;

/** View displaying and interacting with a {@link TerminalSession}. */
public final class TerminalView extends View {

    /** Log terminal view key and IME events. */
    private static boolean TERMINAL_VIEW_KEY_LOGGING_ENABLED = false;

    /** The currently displayed terminal session, whose emulator is {@link #mEmulator}. */
    public TerminalSession mTermSession;
    /** Our terminal emulator whose session is {@link #mTermSession}. */
    public TerminalEmulator mEmulator;

    public TerminalRenderer mRenderer;

    public TerminalViewClient mClient;

    private TextSelectionCursorController mTextSelectionCursorController;

    private Handler mTerminalCursorBlinkerHandler;
    private TerminalCursorBlinkerRunnable mTerminalCursorBlinkerRunnable;
    private int mTerminalCursorBlinkerRate;
    private boolean mCursorInvisibleIgnoreOnce;
    public static final int TERMINAL_CURSOR_BLINK_RATE_MIN = 100;
    public static final int TERMINAL_CURSOR_BLINK_RATE_MAX = 2000;

    /** The top row of text to display. Ranges from -activeTranscriptRows to 0. */
    int mTopRow;
    int[] mDefaultSelectors = new int[]{-1,-1,-1,-1};

    float mScaleFactor = 1.f;
    final GestureAndScaleRecognizer mGestureRecognizer;

    /** Keep track of where mouse touch event started which we report as mouse scroll. */
    private int mMouseScrollStartX = -1, mMouseScrollStartY = -1;
    /** Keep track of the time when a touch event leading to sending mouse scroll events started. */
    private long mMouseStartDownTime = -1;

    /** Virtual fling extent for a host-owned scrollback (rows, each direction).
     * Long enough that the Scroller's curve — not this number — decides where
     * the glide ends; the host clamps at its scrollback top and at the live edge. */
    static final int HOST_SCROLLBACK_FLING_ROWS = 4000;

    final Scroller mScroller;

    /** What was left in from scrolling movement. */
    float mScrollRemainder;

    /** If non-zero, this is the last unicode code point received if that was a combining character. */
    int mCombiningAccent;

    /** BeamLink: what the current IME editable has already delivered to the PTY. */
    private final ImeTextSync mImeSync = new ImeTextSync();
    /** BeamLink: the live InputConnection's editable (null before the IME binds). */
    @Nullable private Editable mImeEditable;
    /** BeamLink: Hangul/CJK preedit drawn at the cursor until the IME commits it. */
    @Nullable private String mImeComposing;
    /** BeamLink: clear the IME editable once it holds this much sent text, so
     * keyboards never diff against an ever-growing history. */
    private static final int IME_EDITABLE_RESET_CHARS = 256;
    /** BeamLink: how far the content is lifted so the cursor row stays above the
     * soft keyboard while the PTY keeps its full row count (see updateSize). */
    private int mViewportLiftPx;
    /** BeamLink: whether {@link #mViewportLiftPx} has been placed for the
     * current keyboard session (reset when the grid fits again). */
    private boolean mViewportLiftAnchored;
    /** BeamLink: the overflow seen by the previous lift computation, so a growing
     * keyboard keeps the lift glued to the bottom while it animates in. */
    private int mLastViewportOverflowPx;

    /** BeamLink: a fetched scrollback snapshot shown instead of the live mirror.
     * {@link #mTermSession} stays the live session (input still goes there), only
     * {@link #mEmulator} points at the snapshot while this is non-null. */
    @Nullable private TerminalSession mHistorySession;
    /** BeamLink: pixels scrolled up from the bottom of {@link #mHistorySession}. */
    private float mHistoryScrollPx;
    /** BeamLink: how far the first drawn row is pushed above the view top, in
     * (-lineSpacing, 0]. Non-zero only while a history snapshot is scrolled. */
    private int mSubRowOffsetPx;
    /** BeamLink: a bar stacked above the terminal (find) shortens the view without
     * resizing the PTY, like the soft keyboard does. */
    private boolean mHoldRowsOnShrink;
    /** BeamLink: find is open — keep the snapshot even when scrolled to its bottom. */
    private boolean mHistoryPinned;
    /** BeamLink: find-in-terminal matches drawn over the current emulator. */
    @Nullable private TerminalHighlights mHighlights;

    /** BeamLink: per-gesture touch bookkeeping (tap, axis lock, swipe). */
    private float mGestureDownX, mGestureDownY;
    /** Screen x at touch-down: a paging drag moves this view, so its own x would chase the finger. */
    private float mGestureDownRawX;
    private long mGestureDownTime;
    private boolean mGestureScaled;
    private boolean mGestureMultiTouch;
    /** 0 = undecided, 1 = vertical, 2 = horizontal. */
    private int mGestureAxis;
    /** Screen-space velocity of a sideways (paging) drag; the view itself moves with the finger. */
    @Nullable private android.view.VelocityTracker mPagingVelocity;
    private static final int GESTURE_AXIS_VERTICAL = 1;
    private static final int GESTURE_AXIS_HORIZONTAL = 2;

    /** BeamLink: selection handle auto-scroll while it is held at the top/bottom edge. */
    private int mSelectionAutoScrollDir;
    @Nullable private com.termux.view.textselection.TextSelectionHandleView mSelectionAutoScrollHandle;
    private int mSelectionAutoScrollX, mSelectionAutoScrollY;

    /**
     * The current AutoFill type returned for {@link View#getAutofillType()} by {@link #getAutofillType()}.
     *
     * The default is {@link #AUTOFILL_TYPE_NONE} so that AutoFill UI, like toolbar above keyboard
     * is not shown automatically, like on Activity starts/View create. This value should be updated
     * to required value, like {@link #AUTOFILL_TYPE_TEXT} before calling
     * {@link AutofillManager#requestAutofill(View)} so that AutoFill UI shows. The updated value
     * set will automatically be restored to {@link #AUTOFILL_TYPE_NONE} in
     * {@link #autofill(AutofillValue)} so that AutoFill UI isn't shown anymore by calling
     * {@link #resetAutoFill()}.
     */
    @RequiresApi(api = Build.VERSION_CODES.O)
    private int mAutoFillType = AUTOFILL_TYPE_NONE;

    /**
     * The current AutoFill type returned for {@link View#getImportantForAutofill()} by
     * {@link #getImportantForAutofill()}.
     *
     * The default is {@link #IMPORTANT_FOR_AUTOFILL_NO} so that view is not considered important
     * for AutoFill. This value should be updated to required value, like
     * {@link #IMPORTANT_FOR_AUTOFILL_YES} before calling {@link AutofillManager#requestAutofill(View)}
     * so that Android and apps consider the view as important for AutoFill to process the request.
     * The updated value set will automatically be restored to {@link #IMPORTANT_FOR_AUTOFILL_NO} in
     * {@link #autofill(AutofillValue)} by calling {@link #resetAutoFill()}.
     */
    @RequiresApi(api = Build.VERSION_CODES.O)
    private int mAutoFillImportance = IMPORTANT_FOR_AUTOFILL_NO;

    /**
     * The current AutoFill hints returned for {@link View#getAutofillHints()} ()} by {@link #getAutofillHints()} ()}.
     *
     * The default is an empty `string[]`. This value should be updated to required value. The
     * updated value set will automatically be restored an empty `string[]` in
     * {@link #autofill(AutofillValue)} by calling {@link #resetAutoFill()}.
     */
    private String[] mAutoFillHints = new String[0];

    private final boolean mAccessibilityEnabled;

    /** The {@link KeyEvent} is generated from a virtual keyboard, like manually with the {@link KeyEvent#KeyEvent(int, int)} constructor. */
    public final static int KEY_EVENT_SOURCE_VIRTUAL_KEYBOARD = KeyCharacterMap.VIRTUAL_KEYBOARD; // -1

    /** The {@link KeyEvent} is generated from a non-physical device, like if 0 value is returned by {@link KeyEvent#getDeviceId()}. */
    public final static int KEY_EVENT_SOURCE_SOFT_KEYBOARD = 0;

    private static final String LOG_TAG = "TerminalView";

    public TerminalView(Context context, AttributeSet attributes) { // NO_UCD (unused code)
        super(context, attributes);
        mGestureRecognizer = new GestureAndScaleRecognizer(context, new GestureAndScaleRecognizer.Listener() {

            boolean scrolledWithFinger;

            /*
             * 변경 전 정책 - 손을 떼면 로컬 에뮬레이터가 마우스 추적 중일 때만 클릭을
             *   보냈다. 미러 화면은 Host의 마우스 모드를 모르므로 TUI 탭은 아무 일도
             *   하지 않았고, 대신 탭이 키보드를 올렸다.
             * 변경 후 정책 - 스크롤·핀치·롱프레스가 아닌 짧은 탭은 셀 좌표와 함께 바로
             *   client에 알린다(Host가 pane의 실제 마우스 모드로 클릭을 만든다). 기록
             *   화면에서는 탭 대신, 맨 아래까지 내려온 상태로 손을 떼면 라이브로 돌아간다.
             * 변경 이유 - TUI에서 터치가 클릭으로 동작해야 하고, 키보드는 툴바 토글로만 연다.
             * 영향 범위 - 터치 탭과 손 뗌 처리만. 물리 마우스, 롱프레스 선택, 플링은 그대로다.
             */
            @Override
            public boolean onUp(MotionEvent event) {
                mScrollRemainder = 0.0f;
                if (mEmulator != null && mEmulator.isMouseTrackingActive() && !event.isFromSource(InputDevice.SOURCE_MOUSE) && !isSelectingText() && !scrolledWithFinger) {
                    // Quick event processing when mouse tracking is active - do not wait for check of double tapping
                    // for zooming.
                    sendMouseEventCode(event, TerminalEmulator.MOUSE_LEFT_BUTTON, true);
                    sendMouseEventCode(event, TerminalEmulator.MOUSE_LEFT_BUTTON, false);
                    return true;
                }
                if (mEmulator != null && mHistorySession == null && isQuickTap(event)) {
                    int[] cell = getColumnAndRow(event, false);
                    int column = Math.max(0, Math.min(mEmulator.mColumns - 1, cell[0]));
                    int row = Math.max(0, Math.min(mEmulator.mRows - 1, cell[1]));
                    mClient.onTerminalTap(column, row);
                }
                if (mHistorySession != null && mScroller.isFinished()) exitHistoryIfAtBottom();
                scrolledWithFinger = false;
                return false;
            }

            @Override
            public boolean onSingleTapUp(MotionEvent event) {
                if (mEmulator == null) return true;

                if (isSelectingText()) {
                    stopTextSelectionMode();
                    return true;
                }
                requestFocus();
                mClient.onSingleTapUp(event);
                return true;
            }

            @Override
            public boolean onScroll(MotionEvent e, float distanceX, float distanceY) {
                if (mEmulator == null) return true;
                boolean fromMouse = e.isFromSource(InputDevice.SOURCE_MOUSE);
                if (!fromMouse && mGestureAxis == 0) {
                    float totalX = Math.abs(e.getX() - mGestureDownX);
                    float totalY = Math.abs(e.getY() - mGestureDownY);
                    mGestureAxis = totalX > totalY * 1.6f ? GESTURE_AXIS_HORIZONTAL : GESTURE_AXIS_VERTICAL;
                }
                // A sideways drag pages between tabs (reported from onTouchEvent in screen
                // space); it must not also nudge the scrollback.
                if (!fromMouse && mGestureAxis == GESTURE_AXIS_HORIZONTAL) return true;
                if (!fromMouse && mHistorySession != null) {
                    scrolledWithFinger = true;
                    scrollHistoryBy(-distanceY);
                    return true;
                }
                if (!fromMouse && isSelectingText()) {
                    // The live mirror has no local history: a drag here would scroll
                    // the Mac while the selection stays on the old rows.
                    return true;
                }
                if (!fromMouse && mClient.onLiveDrag(-distanceY) == TerminalViewClient.LIVE_DRAG_CONSUMED) {
                    scrolledWithFinger = true;
                    return true;
                }
                if (mEmulator.isMouseTrackingActive() && fromMouse) {
                    // If moving with mouse pointer while pressing button, report that instead of scroll.
                    // This means that we never report moving with button press-events for touch input,
                    // since we cannot just start sending these events without a starting press event,
                    // which we do not do for touch input, only mouse in onTouchEvent().
                    sendMouseEventCode(e, TerminalEmulator.MOUSE_LEFT_BUTTON_MOVED, true);
                } else {
                    scrolledWithFinger = true;
                    distanceY += mScrollRemainder;
                    int deltaRows = (int) (distanceY / mRenderer.mFontLineSpacing);
                    mScrollRemainder = distanceY - deltaRows * mRenderer.mFontLineSpacing;
                    doScroll(e, deltaRows);
                }
                return true;
            }

            @Override
            public boolean onScale(float focusX, float focusY, float scale) {
                if (mEmulator == null || isSelectingText()) return true;
                mGestureScaled = true;
                mScaleFactor *= scale;
                mScaleFactor = mClient.onScale(mScaleFactor);
                return true;
            }

            /*
             * 변경 전 정책 - local transcript가 없는 mirror touch fling에도 virtual
             * Scroller를 돌려 terminal.scroll/Page key를 손을 뗀 뒤 계속 보냈다.
             * alternate TUI는 page 단위 이동이라 이 관성 burst가 실제 위치와 client
             * 추정 위치를 쉽게 어긋나게 만들었다.
             * 변경 후 정책 - Host-routed touch(local history=0)는 fling을 시작하지
             * 않고 drag 중 발생한 intent만 보낸다. local transcript/physical mouse는
             * 기존 native inertia를 유지한다.
             * 변경 이유 - alternate/primary mode 선택은 Host가 하지만, release 후
             * page burst를 어느 mode에서도 정확한 위치로 환산할 수 없기 때문이다.
             * 영향 범위 - remote Host-routed touch fling만. direct drag, local history,
             * physical mouse wheel과 keyboard navigation은 변경되지 않는다.
             */
            @Override
            public boolean onFling(final MotionEvent e2, float velocityX, float velocityY) {
                if (mEmulator == null) return true;
                final boolean physicalMouseFling = e2.isFromSource(InputDevice.SOURCE_MOUSE);
                if (!physicalMouseFling && mGestureAxis == GESTURE_AXIS_HORIZONTAL) return true;
                if (!physicalMouseFling && mHistorySession != null) {
                    startHistoryFling(velocityY);
                    return true;
                }
                // Do not start scrolling until last fling has been taken care of:
                if (!mScroller.isFinished()) return true;

                final boolean mouseTrackingAtStartOfFling = mEmulator.isMouseTrackingActive();
                final int localHistory = mEmulator.getScreen().getActiveTranscriptRows();
                // BeamLink: a mirrored pane keeps no local transcript, so the
                // stock fling range (-activeTranscriptRows..0) collapses to 0..0
                // and the Scroller finishes instantly — that is exactly why the
                // view stopped dead on finger-up instead of gliding. Give the
                // deceleration curve something to run on and drive the host from
                // per-frame deltas, which is the accounting the mouse-report path
                // already uses. herdr clamps at its own scrollback top, so an
                // over-long fling simply ends there.
                // The local mirror has no scrollback in either a full TUI
                // alternate buffer or a Host-owned primary history. In both
                // cases Scroller must generate deltas; Host adaptive touch
                // routing decides what each delta means.
                final boolean hostOwnedScrollback = !physicalMouseFling && localHistory == 0;
                if (hostOwnedScrollback) {
                    // Direct drag events already reached terminal.touch_scroll.
                    // Do not synthesize post-release page/history movement.
                    return true;
                }
                final boolean virtualFling = physicalMouseFling && mouseTrackingAtStartOfFling;
                float SCALE = 0.25f;
                if (virtualFling) {
                    mScroller.fling(0, 0, 0, -(int) (velocityY * SCALE), 0, 0, -mEmulator.mRows / 2, mEmulator.mRows / 2);
                } else {
                    mScroller.fling(0, mTopRow, 0, -(int) (velocityY * SCALE), 0, 0, -localHistory, 0);
                }

                post(new Runnable() {
                    private int mLastY = 0;

                    @Override
                    public void run() {
                        if (physicalMouseFling && mouseTrackingAtStartOfFling != mEmulator.isMouseTrackingActive()) {
                            mScroller.abortAnimation();
                            return;
                        }
                        if (mScroller.isFinished()) return;
                        boolean more = mScroller.computeScrollOffset();
                        int newY = mScroller.getCurrY();
                        // mTopRow never moves when the host owns the scrollback,
                        // so the absolute form would re-send the whole travelled
                        // distance every frame; use frame deltas instead.
                        int diff = virtualFling
                                ? (newY - mLastY)
                                : (newY - mTopRow);
                        doScroll(e2, diff);
                        mLastY = newY;
                        if (more) post(this);
                    }
                });

                return true;
            }

            @Override
            public boolean onDown(float x, float y) {
                // Why is true not returned here?
                // https://developer.android.com/training/gestures/detector.html#detect-a-subset-of-supported-gestures
                // Although setting this to true still does not solve the following errors when long pressing in terminal view text area
                // ViewDragHelper: Ignoring pointerId=0 because ACTION_DOWN was not received for this pointer before ACTION_MOVE
                // Commenting out the call to mGestureDetector.onTouchEvent(event) in GestureAndScaleRecognizer#onTouchEvent() removes
                // the error logging, so issue is related to GestureDetector
                return false;
            }

            @Override
            public boolean onDoubleTap(MotionEvent event) {
                // Do not treat is as a single confirmed tap - it may be followed by zoom.
                return false;
            }

            @Override
            public void onLongPress(MotionEvent event) {
                if (mGestureRecognizer.isInProgress()) return;
                if (mClient.onLongPress(event)) return;
                if (!isSelectingText()) {
                    performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
                    startTextSelectionMode(event);
                }
            }
        });
        mScroller = new Scroller(context);
        AccessibilityManager am = (AccessibilityManager) context.getSystemService(Context.ACCESSIBILITY_SERVICE);
        mAccessibilityEnabled = am.isEnabled();
    }



    /**
     * @param client The {@link TerminalViewClient} interface implementation to allow
     *                           for communication between {@link TerminalView} and its client.
     */
    public void setTerminalViewClient(TerminalViewClient client) {
        this.mClient = client;
    }

    /**
     * Sets whether terminal view key logging is enabled or not.
     *
     * @param value The boolean value that defines the state.
     */
    public void setIsTerminalViewKeyLoggingEnabled(boolean value) {
        TERMINAL_VIEW_KEY_LOGGING_ENABLED = value;
    }



    // BeamLink addition: read-only viewport state for the LIVE pill (guide
    // §29) and unread-line badge. mTopRow == 0 means the user is watching
    // the live bottom; negative rows are scrolled into history.
    public boolean isScrolledToLiveBottom() {
        return mHistorySession == null && mTopRow == 0;
    }

    /** BeamLink addition: jump the viewport back to the live bottom. */
    public void backToBottom() {
        if (mHistorySession != null) {
            exitHistory();
            return;
        }
        mScroller.forceFinished(true);
        mTopRow = 0;
        holdViewportWhereUserPutIt();
        invalidate();
    }

    /** BeamLink addition: expose the attached session for extra-key writes. */
    public com.termux.terminal.TerminalSession getTermSession() {
        return mTermSession;
    }

    public int getScrolledUpRows() {
        return -mTopRow;
    }

    /**
     * Attach a {@link TerminalSession} to this view.
     *
     * @param session The {@link TerminalSession} this view will be displaying.
     */
    public boolean attachSession(TerminalSession session) {
        if (session == mTermSession) return false;
        mTopRow = 0;

        mTermSession = session;
        mEmulator = null;
        mCombiningAccent = 0;

        updateSize();

        // Wait with enabling the scrollbar until we have a terminal to get scroll position from.
        setVerticalScrollBarEnabled(true);

        return true;
    }

    @Override
    public InputConnection onCreateInputConnection(EditorInfo outAttrs) {
        // Ensure that inputType is only set if TerminalView is selected view with the keyboard and
        // an alternate view is not selected, like an EditText. This is necessary if an activity is
        // initially started with the alternate view or if activity is returned to from another app
        // and the alternate view was the one selected the last time.
        if (mClient.isTerminalViewSelected()) {
            if (mClient.shouldEnforceCharBasedInput()) {
                // Some keyboards seems do not reset the internal state on TYPE_NULL.
                // Affects mostly Samsung stock keyboards.
                // https://github.com/termux/termux-app/issues/686
                // However, this is not a valid value as per AOSP since `InputType.TYPE_CLASS_*` is
                // not set and it logs a warning:
                // W/InputAttributes: Unexpected input class: inputType=0x00080090 imeOptions=0x02000000
                // https://cs.android.com/android/platform/superproject/+/android-11.0.0_r40:packages/inputmethods/LatinIME/java/src/com/android/inputmethod/latin/InputAttributes.java;l=79
                outAttrs.inputType = InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS;
            } else {
                // Using InputType.NULL is the most correct input type and avoids issues with other hacks.
                //
                // Previous keyboard issues:
                // https://github.com/termux/termux-packages/issues/25
                // https://github.com/termux/termux-app/issues/87.
                // https://github.com/termux/termux-app/issues/126.
                // https://github.com/termux/termux-app/issues/137 (japanese chars and TYPE_NULL).
                outAttrs.inputType = InputType.TYPE_NULL;
            }
        } else {
            // Corresponds to android:inputType="text"
            outAttrs.inputType =  InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_NORMAL;
        }

        // Note that IME_ACTION_NONE cannot be used as that makes it impossible to input newlines using the on-screen
        // keyboard on Android TV (see https://github.com/termux/termux-app/issues/221).
        outAttrs.imeOptions = EditorInfo.IME_FLAG_NO_FULLSCREEN;

        // A new connection starts with an empty editable, so the PTY-side record
        // of what that editable already delivered starts empty too.
        mImeSync.reset();
        setImeComposing(null);

        return new BaseInputConnection(this, true) {

            /*
             * 변경 전 정책 - commitText / finishComposingText가 넘긴 문자열을 그대로
             *   PTY로 보내고, setComposingText/replaceText의 조합값을 기억했다가 확정
             *   때 보냈다. editable은 비우지 않아 계속 쌓였고, IME가 이미 보낸 음절을
             *   다시 조합하면(setComposingRegion) 옛 글자를 지우지 않고 새 글자를 덧붙였다.
             *   조합 중인 글자는 앱이 터미널 밖 칩으로 따로 보여줬다.
             * 변경 후 정책 - 모든 IME 연산 뒤에 editable 전체를 ImeTextSync로 PTY 상태와
             *   맞춰 최소 편집(DEL n개 + 덧붙일 텍스트)만 보낸다. 한·중·일 조합 구간은
             *   확정 전까지 보내지 않고 커서 위치에 밑줄로 직접 그린다. 엔터를 보냈거나
             *   editable이 길어지면 비우고 IME에 restartInput으로 알린다.
             * 변경 이유 - 재조합·자동수정·키보드별 백스페이스 방식 차이를 결과 문자열
             *   기준으로 흡수하기 위해서다. editable을 IME 몰래 비우면 다음 키가 어긋나므로
             *   비울 때는 반드시 restartInput을 같이 한다.
             * 영향 범위 - 소프트 키보드 텍스트 입력 전체(한·중·일 조합 포함). 하드웨어 키,
             *   하단 키 바, 붙여넣기는 이 경로를 거치지 않는다.
             */

            @Override
            public boolean setComposingText(CharSequence text, int newCursorPosition) {
                super.setComposingText(text, newCursorPosition);
                syncWithTerminal();
                return true;
            }

            @Override
            public boolean setComposingRegion(int start, int end) {
                super.setComposingRegion(start, end);
                syncWithTerminal();
                return true;
            }

            @Override
            public boolean replaceText(int start, int end, CharSequence text, int newCursorPosition,
                                       android.view.inputmethod.TextAttribute attributes) {
                // Samsung delivers Korean composition updates through replaceText
                // rather than setComposingText. This is the overload
                // BaseInputConnection declares; the 4-arg interface method delegates here.
                super.replaceText(start, end, text, newCursorPosition, attributes);
                syncWithTerminal();
                return true;
            }

            @Override
            public boolean finishComposingText() {
                if (TERMINAL_VIEW_KEY_LOGGING_ENABLED) mClient.logInfo(LOG_TAG, "IME: finishComposingText()");
                super.finishComposingText();
                syncWithTerminal();
                return true;
            }

            @Override
            public boolean commitText(CharSequence text, int newCursorPosition) {
                if (TERMINAL_VIEW_KEY_LOGGING_ENABLED) {
                    mClient.logInfo(LOG_TAG, "IME: commitText(\"" + text + "\", " + newCursorPosition + ")");
                }
                super.commitText(text, newCursorPosition);
                if (mEmulator == null) return true;
                syncWithTerminal();
                return true;
            }

            @Override
            public boolean deleteSurroundingText(int leftLength, int rightLength) {
                if (TERMINAL_VIEW_KEY_LOGGING_ENABLED) {
                    mClient.logInfo(LOG_TAG, "IME: deleteSurroundingText(" + leftLength + ", " + rightLength + ")");
                }
                // The editable is cleared after every Enter, so the IME may ask to
                // delete text the PTY still shows but the editable no longer holds
                // (the stock Samsung keyboard with 'Auto check spelling' also sends
                // leftLength > 1). That part goes out as plain DEL keys.
                int beforeCursor = charsBeforeCursor();
                super.deleteSurroundingText(leftLength, rightLength);
                syncWithTerminal();
                sendDeletes(Math.max(0, leftLength - beforeCursor));
                return true;
            }

            @Override
            public boolean deleteSurroundingTextInCodePoints(int beforeLength, int afterLength) {
                Editable editable = getEditable();
                int beforeCursor = editable == null ? 0
                    : Character.codePointCount(editable, 0, charsBeforeCursor());
                super.deleteSurroundingTextInCodePoints(beforeLength, afterLength);
                syncWithTerminal();
                sendDeletes(Math.max(0, beforeLength - beforeCursor));
                return true;
            }

            private int charsBeforeCursor() {
                Editable editable = getEditable();
                if (editable == null) return 0;
                int cursor = android.text.Selection.getSelectionStart(editable);
                return cursor < 0 ? editable.length() : cursor;
            }

            private void sendDeletes(int count) {
                for (int i = 0; i < count; i++) handleKeyCode(KeyEvent.KEYCODE_DEL, 0);
            }

            private void syncWithTerminal() {
                Editable editable = getEditable();
                if (editable == null) return;
                mImeEditable = editable;
                ImeTextSync.Edit edit = mImeSync.sync(editable, getComposingSpanStart(editable), getComposingSpanEnd(editable));
                setImeComposing(edit.composing);
                if (edit.backspaces > 0 || !edit.text.isEmpty()) stopTextSelectionMode();
                // DEL goes through the same synchronous key path as the text below,
                // so the PTY sees deletes and inserts in the order they were decided.
                sendDeletes(edit.backspaces);
                if (!edit.text.isEmpty()) sendTextToTerminal(edit.text);

                boolean lineSent = edit.text.indexOf('\n') >= 0 || edit.text.indexOf('\r') >= 0;
                if (lineSent || mImeSync.sentLength() > IME_EDITABLE_RESET_CHARS) resetImeEditable();
            }

            void sendTextToTerminal(CharSequence text) {
                stopTextSelectionMode();
                final int textLengthInChars = text.length();
                for (int i = 0; i < textLengthInChars; i++) {
                    char firstChar = text.charAt(i);
                    int codePoint;
                    if (Character.isHighSurrogate(firstChar)) {
                        if (++i < textLengthInChars) {
                            codePoint = Character.toCodePoint(firstChar, text.charAt(i));
                        } else {
                            // At end of string, with no low surrogate following the high:
                            codePoint = TerminalEmulator.UNICODE_REPLACEMENT_CHAR;
                        }
                    } else {
                        codePoint = firstChar;
                    }

                    // Check onKeyDown() for details.
                    if (mClient.readShiftKey())
                        codePoint = Character.toUpperCase(codePoint);

                    boolean ctrlHeld = false;
                    if (codePoint <= 31 && codePoint != 27) {
                        if (codePoint == '\n') {
                            // The AOSP keyboard and descendants seems to send \n as text when the enter key is pressed,
                            // instead of a key event like most other keyboard apps. A terminal expects \r for the enter
                            // key (although when icrnl is enabled this doesn't make a difference - run 'stty -icrnl' to
                            // check the behaviour).
                            codePoint = '\r';
                        }

                        // E.g. penti keyboard for ctrl input.
                        ctrlHeld = true;
                        switch (codePoint) {
                            case 31:
                                codePoint = '_';
                                break;
                            case 30:
                                codePoint = '^';
                                break;
                            case 29:
                                codePoint = ']';
                                break;
                            case 28:
                                codePoint = '\\';
                                break;
                            default:
                                codePoint += 96;
                                break;
                        }
                    }

                    inputCodePoint(KEY_EVENT_SOURCE_SOFT_KEYBOARD, codePoint, ctrlHeld, false);
                }
            }

        };
    }

    /**
     * A DEL that reached the PTY as a key event (hardware keyboard, or an IME that
     * sends KEYCODE_DEL instead of deleteSurroundingText) also drops the last
     * character from the IME editable, so a later IME edit is not diffed against
     * text the shell already erased. BeamLink addition.
     */
    private void trimImeEditableAfterDelete() {
        Editable editable = mImeEditable;
        if (editable == null || editable.length() == 0) return;
        if (BaseInputConnection.getComposingSpanStart(editable) >= 0) return;
        int end = editable.length();
        int start = Character.offsetByCodePoints(editable, end, -1);
        editable.delete(start, end);
        mImeSync.acknowledge(editable, -1, -1);
    }

    /**
     * Empty the IME editable once a line has been submitted (or it grew past
     * {@link #IME_EDITABLE_RESET_CHARS}) and tell the IME, otherwise its next
     * keystroke is applied against text that no longer exists. Never while a
     * composition is open. BeamLink addition.
     */
    private void resetImeEditable() {
        Editable editable = mImeEditable;
        if (editable == null || editable.length() == 0) return;
        if (BaseInputConnection.getComposingSpanStart(editable) >= 0) return;
        editable.clear();
        mImeSync.reset();
        post(() -> {
            InputMethodManager imm = (InputMethodManager) getContext().getSystemService(Context.INPUT_METHOD_SERVICE);
            if (imm != null) imm.restartInput(TerminalView.this);
        });
    }

    /** BeamLink addition: preedit drawn inline at the cursor; null when idle. */
    private void setImeComposing(String composing) {
        String next = (composing == null || composing.isEmpty()) ? null : composing;
        if (next == null ? mImeComposing == null : next.equals(mImeComposing)) return;
        mImeComposing = next;
        invalidate();
    }

    @Override
    protected int computeVerticalScrollRange() {
        return mEmulator == null ? 1 : mEmulator.getScreen().getActiveRows();
    }

    @Override
    protected int computeVerticalScrollExtent() {
        return mEmulator == null ? 1 : mEmulator.mRows;
    }

    @Override
    protected int computeVerticalScrollOffset() {
        return mEmulator == null ? 1 : mEmulator.getScreen().getActiveRows() + mTopRow - mEmulator.mRows;
    }

    public void onScreenUpdated() {
        onScreenUpdated(false);
    }

    public void onScreenUpdated(boolean skipScrolling) {
        if (mEmulator == null) return;

        int rowsInHistory = mEmulator.getScreen().getActiveTranscriptRows();
        if (mTopRow < -rowsInHistory) mTopRow = -rowsInHistory;

        if (isSelectingText() || mEmulator.isAutoScrollDisabled()) {

            // Do not scroll when selecting text.
            int rowShift = mEmulator.getScrollCounter();
            if (-mTopRow + rowShift > rowsInHistory) {
                // .. unless we're hitting the end of history transcript, in which
                // case we abort text selection and scroll to end.
                if (isSelectingText())
                    stopTextSelectionMode();

                if (mEmulator.isAutoScrollDisabled()) {
                    mTopRow = -rowsInHistory;
                    skipScrolling = true;
                }
            } else {
                skipScrolling = true;
                mTopRow -= rowShift;
                decrementYTextSelectionCursors(rowShift);
            }
        }

        if (!skipScrolling && mTopRow != 0) {
            // Scroll down if not already there.
            if (mTopRow < -3) {
                // Awaken scroll bars only if scrolling a noticeable amount
                // - we do not want visible scroll bars during normal typing
                // of one row at a time.
                awakenScrollBars();
            }
            mTopRow = 0;
        }

        mEmulator.clearScrollCounter();

        invalidate();
        if (mAccessibilityEnabled) setContentDescription(getText());
    }

    /** This must be called by the hosting activity in {@link Activity#onContextMenuClosed(Menu)}
     * when context menu for the {@link TerminalView} is started by
     * {@link TextSelectionCursorController#ACTION_MORE} is closed. */
    public void onContextMenuClosed(Menu menu) {
        // Unset the stored text since it shouldn't be used anymore and should be cleared from memory
        unsetStoredSelectedText();
    }

    /**
     * Sets the text size, which in turn sets the number of rows and columns.
     *
     * @param textSize the new font size, in density-independent pixels.
     */
    public void setTextSize(int textSize) {
        mRenderer = new TerminalRenderer(textSize, mRenderer == null ? Typeface.MONOSPACE : mRenderer.mTypeface);
        updateSize();
    }

    public void setTypeface(Typeface newTypeface) {
        mRenderer = new TerminalRenderer(mRenderer.mTextSize, newTypeface);
        updateSize();
        invalidate();
    }

    @Override
    public boolean onCheckIsTextEditor() {
        return true;
    }

    @Override
    public boolean isOpaque() {
        return true;
    }

    /**
     * Get the zero indexed column and row of the terminal view for the
     * position of the event.
     *
     * @param event The event with the position to get the column and row for.
     * @param relativeToScroll If true the column number will take the scroll
     * position into account. E.g. if scrolled 3 lines up and the event
     * position is in the top left, column will be -3 if relativeToScroll is
     * true and 0 if relativeToScroll is false.
     * @return Array with the column and row.
     */
    public int[] getColumnAndRow(MotionEvent event, boolean relativeToScroll) {
        int column = (int) (event.getX() / mRenderer.mFontWidth);
        int row = (int) ((event.getY() - mSubRowOffsetPx - mRenderer.mFontLineSpacingAndAscent) / mRenderer.mFontLineSpacing);
        if (relativeToScroll) {
            row += mTopRow;
        }
        return new int[] { column, row };
    }

    /** Send a single mouse event code to the terminal. */
    void sendMouseEventCode(MotionEvent e, int button, boolean pressed) {
        int[] columnAndRow = getColumnAndRow(e, false);
        int x = columnAndRow[0] + 1;
        int y = columnAndRow[1] + 1;
        if (pressed && (button == TerminalEmulator.MOUSE_WHEELDOWN_BUTTON || button == TerminalEmulator.MOUSE_WHEELUP_BUTTON)) {
            if (mMouseStartDownTime == e.getDownTime()) {
                x = mMouseScrollStartX;
                y = mMouseScrollStartY;
            } else {
                mMouseStartDownTime = e.getDownTime();
                mMouseScrollStartX = x;
                mMouseScrollStartY = y;
            }
        }
        mEmulator.sendMouseEvent(button, x, y, pressed);
    }

    /** Perform a scroll, either from dragging the screen or by scrolling a mouse wheel. */
    /**
     * Keep the viewport where the user left it. BeamLink addition.
     *
     * 기존 동작: onScreenUpdated()는 프레임이 들어올 때마다 mTopRow != 0이면
     *   0으로 되돌렸다. 즉 히스토리를 보고 있어도 다음 프레임(커서 blink,
     *   프롬프트 재계산)에서 바닥으로 리셋됐다. termux 원조는 수동
     *   "toggle auto-scroll" 메뉴로만 이 동작을 껐는데, BeamLink 터미널은 Host
     *   화면을 미러링해 프레임이 상시 유입되므로 결과적으로 스크롤이 불가능했다.
     * 변경: 라이브 바닥에서 한 줄이라도 올라간 순간 auto-scroll을 끄고, 바닥으로
     *   돌아오면 켠다. 꺼진 동안 onScreenUpdated는 기존 코드 경로로 rowShift만큼
     *   mTopRow를 보정하므로, 보고 있던 라인이 밀려나지 않는다.
     * 이유: 원격 화면 미러에서 읽기 스크롤은 최소 기능이다.
     * 영향 범위: doScroll의 primary-screen 분기만. alternate buffer(vim/less)와
     *   마우스 리포팅 앱은 각각 DPAD/휠 분기를 타므로 무영향. backToBottom()
     *   (LIVE pill 탭)가 auto-scroll을 다시 켠다.
     */
    private void holdViewportWhereUserPutIt() {
        if (mEmulator == null) return;
        boolean offLiveEdge = mTopRow != 0;
        if (mEmulator.isAutoScrollDisabled() != offLiveEdge) {
            mEmulator.toggleAutoScrollDisabled();
        }
    }

    /*
     * 변경 전 정책 - Android mirror가 alternate/mouse mode를 직접 보고 Page key,
     * wheel 또는 HostScroll을 골랐다. Herdr TerminalAnsi frame은 mode transition을
     * 보존하지 않으므로 OpenCode full TUI가 primary shell로 오인됐다.
     * 변경 후 정책 - local history가 부족한 모든 touch drag/fling은 Host의
     * terminal.touch_scroll로 넘긴다. Host/Herdr가 실제 pane state를 기준으로
     * shell HostScroll 또는 TUI PageUp/PageDown을 선택한다.
     * 변경 이유 - alternate/mouse input state의 권위는 rendered Android mirror가
     * 아니라 Host terminal runtime에 있기 때문이다.
     * 영향 범위 - physical mouse를 제외한 remote touch scroll만. local transcript,
     * physical mouse wheel/click, keyboard key input은 기존 경로를 유지한다.
     */
    void doScroll(MotionEvent event, int rowsDown) {
        if (mHistorySession != null) {
            // A snapshot scrolls locally; wheel rows become pixels.
            scrollHistoryBy(-rowsDown * mRenderer.mFontLineSpacing);
            return;
        }
        boolean up = rowsDown < 0;
        int amount = Math.abs(rowsDown);
        // BeamLink: this view mirrors one pane of a host terminal multiplexer.
        // herdr streams what is currently on screen, so lines that already
        // scrolled off the Mac do not exist in the local transcript at all. The
        // device log proved it: 84 onScroll events, mouseTrack=false, alternate
        // buffer off, mTopRow stuck at 0 — there was nothing local to move, and
        // the old code just typed arrow keys into the PTY. Forward such a
        // gesture to the Host adaptive route, which owns the real pane mode and
        // scrollback decision. Physical mouse keeps its wheel events.
        // TerminalAnsi is a rendered mirror and does not preserve every VT
        // input mode (notably 1049/SGR mouse). When Android has no local history
        // to move, let the Host use the authoritative pane state instead of
        // guessing whether this is a shell or a full-screen TUI.
        if (mEmulator != null && !event.isFromSource(InputDevice.SOURCE_MOUSE)) {
            int localHistory = mEmulator.getScreen().getActiveTranscriptRows();
            boolean localCanCover = up ? amount <= localHistory + (-mTopRow) : mTopRow < 0;
            if (!localCanCover && mClient.onScrollGesture(up, amount)) {
                return;
            }
        }
        for (int i = 0; i < amount; i++) {
            if (mEmulator.isMouseTrackingActive()) {
                sendMouseEventCode(event, up ? TerminalEmulator.MOUSE_WHEELUP_BUTTON : TerminalEmulator.MOUSE_WHEELDOWN_BUTTON, true);
            } else if (mEmulator.isAlternateBufferActive()) {
                // Defensive fallback if the terminal switched screens between
                // the pre-check and this loop.
                handleKeyCode(up ? KeyEvent.KEYCODE_PAGE_UP : KeyEvent.KEYCODE_PAGE_DOWN, 0);
            } else {
                mTopRow = Math.min(0, Math.max(-(mEmulator.getScreen().getActiveTranscriptRows()), mTopRow + (up ? -1 : 1)));
                holdViewportWhereUserPutIt();
                if (!awakenScrollBars()) invalidate();
            }
        }
    }

    /** Overriding {@link View#onGenericMotionEvent(MotionEvent)}. */
    @Override
    public boolean onGenericMotionEvent(MotionEvent event) {
        if (mEmulator != null && event.isFromSource(InputDevice.SOURCE_MOUSE) && event.getAction() == MotionEvent.ACTION_SCROLL) {
            // Handle mouse wheel scrolling.
            boolean up = event.getAxisValue(MotionEvent.AXIS_VSCROLL) > 0.0f;
            doScroll(event, up ? -3 : 3);
            return true;
        }
        return false;
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override
    @TargetApi(23)
    public boolean onTouchEvent(MotionEvent event) {
        // A preview (render-only, no client) never takes touches.
        if (mClient == null) return false;
        if (mEmulator == null) return true;
        final int action = event.getAction();

        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                mGestureDownX = event.getX();
                mGestureDownY = event.getY();
                mGestureDownRawX = event.getRawX();
                mGestureDownTime = event.getEventTime();
                mGestureScaled = false;
                mGestureMultiTouch = false;
                mGestureAxis = 0;
                if (mPagingVelocity != null) mPagingVelocity.recycle();
                mPagingVelocity = android.view.VelocityTracker.obtain();
                trackPagingVelocity(event);
                // A finger on a gliding snapshot stops it, like any scroll view.
                if (mHistorySession != null) mScroller.forceFinished(true);
                if (mHistorySession == null && !event.isFromSource(InputDevice.SOURCE_MOUSE)) mClient.onLiveTouchDown();
                break;
            case MotionEvent.ACTION_POINTER_DOWN:
                mGestureMultiTouch = true;
                break;
            case MotionEvent.ACTION_MOVE:
                trackPagingVelocity(event);
                if (mGestureAxis == GESTURE_AXIS_HORIZONTAL && !isSelectingText()) {
                    mClient.onHorizontalDrag(event.getRawX() - mGestureDownRawX);
                }
                break;
            case MotionEvent.ACTION_UP:
                trackPagingVelocity(event);
                if (mGestureAxis == GESTURE_AXIS_HORIZONTAL) {
                    mGestureAxis = 0;
                    float velocityX = 0;
                    if (mPagingVelocity != null) {
                        mPagingVelocity.computeCurrentVelocity(1000);
                        velocityX = mPagingVelocity.getXVelocity();
                    }
                    mClient.onHorizontalDragEnd(event.getRawX() - mGestureDownRawX, velocityX);
                }
                break;
            case MotionEvent.ACTION_CANCEL:
                // A parent took the gesture: put a half-dragged page back.
                if (mGestureAxis == GESTURE_AXIS_HORIZONTAL) {
                    mGestureAxis = 0;
                    mClient.onHorizontalDragEnd(0, 0);
                }
                break;
        }

        if (isSelectingText()) {
            updateFloatingToolbarVisibility(event);
            mGestureRecognizer.onTouchEvent(event);
            return true;
        } else if (event.isFromSource(InputDevice.SOURCE_MOUSE)) {
            if (event.isButtonPressed(MotionEvent.BUTTON_SECONDARY)) {
                if (action == MotionEvent.ACTION_DOWN) showContextMenu();
                return true;
            } else if (event.isButtonPressed(MotionEvent.BUTTON_TERTIARY)) {
                ClipboardManager clipboardManager = (ClipboardManager) getContext().getSystemService(Context.CLIPBOARD_SERVICE);
                ClipData clipData = clipboardManager.getPrimaryClip();
                if (clipData != null) {
                    ClipData.Item clipItem = clipData.getItemAt(0);
                    if (clipItem != null) {
                        CharSequence text = clipItem.coerceToText(getContext());
                        if (!TextUtils.isEmpty(text)) mEmulator.paste(text.toString());
                    }
                }
            } else if (mEmulator.isMouseTrackingActive()) { // BUTTON_PRIMARY.
                switch (event.getAction()) {
                    case MotionEvent.ACTION_DOWN:
                    case MotionEvent.ACTION_UP:
                        sendMouseEventCode(event, TerminalEmulator.MOUSE_LEFT_BUTTON, event.getAction() == MotionEvent.ACTION_DOWN);
                        break;
                    case MotionEvent.ACTION_MOVE:
                        sendMouseEventCode(event, TerminalEmulator.MOUSE_LEFT_BUTTON_MOVED, true);
                        break;
                }
            }
        }

        mGestureRecognizer.onTouchEvent(event);
        return true;
    }

    @Override
    public boolean onKeyPreIme(int keyCode, KeyEvent event) {
        if (TERMINAL_VIEW_KEY_LOGGING_ENABLED)
            mClient.logInfo(LOG_TAG, "onKeyPreIme(keyCode=" + keyCode + ", event=" + event + ")");
        if (keyCode == KeyEvent.KEYCODE_BACK) {
            cancelRequestAutoFill();
            if (isSelectingText()) {
                stopTextSelectionMode();
                return true;
            } else if (mHistorySession != null) {
                // Back leaves the snapshot first instead of typing ESC into the pane.
                if (event.getAction() == KeyEvent.ACTION_UP) exitHistory();
                return true;
            } else if (mClient.shouldBackButtonBeMappedToEscape()) {
                // Intercept back button to treat it as escape:
                switch (event.getAction()) {
                    case KeyEvent.ACTION_DOWN:
                        return onKeyDown(keyCode, event);
                    case KeyEvent.ACTION_UP:
                        return onKeyUp(keyCode, event);
                }
            }
        } else if (mClient.shouldUseCtrlSpaceWorkaround() &&
                   keyCode == KeyEvent.KEYCODE_SPACE && event.isCtrlPressed()) {
            /* ctrl+space does not work on some ROMs without this workaround.
               However, this breaks it on devices where it works out of the box. */
            return onKeyDown(keyCode, event);
        }
        return super.onKeyPreIme(keyCode, event);
    }

    /**
     * Key presses in software keyboards will generally NOT trigger this listener, although some
     * may elect to do so in some situations. Do not rely on this to catch software key presses.
     * Gboard calls this when shouldEnforceCharBasedInput() is disabled (InputType.TYPE_NULL) instead
     * of calling commitText(), with deviceId=-1. However, Hacker's Keyboard, OpenBoard, LG Keyboard
     * call commitText().
     *
     * This function may also be called directly without android calling it, like by
     * `TerminalExtraKeys` which generates a KeyEvent manually which uses {@link KeyCharacterMap#VIRTUAL_KEYBOARD}
     * as the device (deviceId=-1), as does Gboard. That would normally use mappings defined in
     * `/system/usr/keychars/Virtual.kcm`. You can run `dumpsys input` to find the `KeyCharacterMapFile`
     * used by virtual keyboard or hardware keyboard. Note that virtual keyboard device is not the
     * same as software keyboard, like Gboard, etc. Its a fake device used for generating events and
     * for testing.
     *
     * We handle shift key in `commitText()` to convert codepoint to uppercase case there with a
     * call to {@link Character#toUpperCase(int)}, but here we instead rely on getUnicodeChar() for
     * conversion of keyCode, for both hardware keyboard shift key (via effectiveMetaState) and
     * `mClient.readShiftKey()`, based on value in kcm files.
     * This may result in different behaviour depending on keyboard and android kcm files set for the
     * InputDevice for the event passed to this function. This will likely be an issue for non-english
     * languages since `Virtual.kcm` in english only by default or at least in AOSP. For both hardware
     * shift key (via effectiveMetaState) and `mClient.readShiftKey()`, `getUnicodeChar()` is used
     * for shift specific behaviour which usually is to uppercase.
     *
     * For fn key on hardware keyboard, android checks kcm files for hardware keyboards, which is
     * `Generic.kcm` by default, unless a vendor specific one is defined. The event passed will have
     * {@link KeyEvent#META_FUNCTION_ON} set. If the kcm file only defines a single character or unicode
     * code point `\\uxxxx`, then only one event is passed with that value. However, if kcm defines
     * a `fallback` key for fn or others, like `key DPAD_UP { ... fn: fallback PAGE_UP }`, then
     * android will first pass an event with original key `DPAD_UP` and {@link KeyEvent#META_FUNCTION_ON}
     * set. But this function will not consume it and android will pass another event with `PAGE_UP`
     * and {@link KeyEvent#META_FUNCTION_ON} not set, which will be consumed.
     *
     * Now there are some other issues as well, firstly ctrl and alt flags are not passed to
     * `getUnicodeChar()`, so modified key values in kcm are not used. Secondly, if the kcm file
     * for other modifiers like shift or fn define a non-alphabet, like { fn: '\u0015' } to act as
     * DPAD_LEFT, the `getUnicodeChar()` will correctly return `21` as the code point but action will
     * not happen because the `handleKeyCode()` function that transforms DPAD_LEFT to `\033[D`
     * escape sequence for the terminal to perform the left action would not be called since its
     * called before `getUnicodeChar()` and terminal will instead get `21 0x15 Negative Acknowledgement`.
     * The solution to such issues is calling `getUnicodeChar()` before the call to `handleKeyCode()`
     * if user has defined a custom kcm file, like done in POC mentioned in #2237. Note that
     * Hacker's Keyboard calls `commitText()` so don't test fn/shift with it for this function.
     * https://github.com/termux/termux-app/pull/2237
     * https://github.com/agnostic-apollo/termux-app/blob/terminal-code-point-custom-mapping/terminal-view/src/main/java/com/termux/view/TerminalView.java
     *
     * Key Character Map (kcm) and Key Layout (kl) files info:
     * https://source.android.com/devices/input/key-character-map-files
     * https://source.android.com/devices/input/key-layout-files
     * https://source.android.com/devices/input/keyboard-devices
     * AOSP kcm and kl files:
     * https://cs.android.com/android/platform/superproject/+/android-11.0.0_r40:frameworks/base/data/keyboards
     * https://cs.android.com/android/platform/superproject/+/android-11.0.0_r40:frameworks/base/packages/InputDevices/res/raw
     *
     * KeyCodes:
     * https://cs.android.com/android/platform/superproject/+/android-11.0.0_r40:frameworks/base/core/java/android/view/KeyEvent.java
     * https://cs.android.com/android/platform/superproject/+/master:frameworks/native/include/android/keycodes.h
     *
     * `dumpsys input`:
     * https://cs.android.com/android/platform/superproject/+/android-11.0.0_r40:frameworks/native/services/inputflinger/reader/EventHub.cpp;l=1917
     *
     * Loading of keymap:
     * https://cs.android.com/android/platform/superproject/+/android-11.0.0_r40:frameworks/native/services/inputflinger/reader/EventHub.cpp;l=1644
     * https://cs.android.com/android/platform/superproject/+/android-11.0.0_r40:frameworks/native/libs/input/Keyboard.cpp;l=41
     * https://cs.android.com/android/platform/superproject/+/android-11.0.0_r40:frameworks/native/libs/input/InputDevice.cpp
     * OVERLAY keymaps for hardware keyboards may be combined as well:
     * https://cs.android.com/android/platform/superproject/+/android-11.0.0_r40:frameworks/native/libs/input/KeyCharacterMap.cpp;l=165
     * https://cs.android.com/android/platform/superproject/+/android-11.0.0_r40:frameworks/native/libs/input/KeyCharacterMap.cpp;l=831
     *
     * Parse kcm file:
     * https://cs.android.com/android/platform/superproject/+/android-11.0.0_r40:frameworks/native/libs/input/KeyCharacterMap.cpp;l=727
     * Parse key value:
     * https://cs.android.com/android/platform/superproject/+/android-11.0.0_r40:frameworks/native/libs/input/KeyCharacterMap.cpp;l=981
     *
     * `KeyEvent.getUnicodeChar()`
     * https://cs.android.com/android/platform/superproject/+/android-11.0.0_r40:frameworks/base/core/java/android/view/KeyEvent.java;l=2716
     * https://cs.android.com/android/platform/superproject/+/master:frameworks/base/core/java/android/view/KeyCharacterMap.java;l=368
     * https://cs.android.com/android/platform/superproject/+/android-11.0.0_r40:frameworks/base/core/jni/android_view_KeyCharacterMap.cpp;l=117
     * https://cs.android.com/android/platform/superproject/+/android-11.0.0_r40:frameworks/native/libs/input/KeyCharacterMap.cpp;l=231
     *
     * Keyboard layouts advertised by applications, like for hardware keyboards via #ACTION_QUERY_KEYBOARD_LAYOUTS
     * Config is stored in `/data/system/input-manager-state.xml`
     * https://github.com/ris58h/custom-keyboard-layout
     * Loading from apps:
     * https://cs.android.com/android/platform/superproject/+/master:frameworks/base/services/core/java/com/android/server/input/InputManagerService.java;l=1221
     * Set:
     * https://cs.android.com/android/platform/superproject/+/android-11.0.0_r40:frameworks/base/core/java/android/hardware/input/InputManager.java;l=89
     * https://cs.android.com/android/platform/superproject/+/android-11.0.0_r40:frameworks/base/core/java/android/hardware/input/InputManager.java;l=543
     * https://cs.android.com/android/platform/superproject/+/android-11.0.0_r40:packages/apps/Settings/src/com/android/settings/inputmethod/KeyboardLayoutDialogFragment.java;l=167
     * https://cs.android.com/android/platform/superproject/+/master:frameworks/base/services/core/java/com/android/server/input/InputManagerService.java;l=1385
     * https://cs.android.com/android/platform/superproject/+/master:frameworks/base/services/core/java/com/android/server/input/PersistentDataStore.java
     * Get overlay keyboard layout
     * https://cs.android.com/android/platform/superproject/+/master:frameworks/base/services/core/java/com/android/server/input/InputManagerService.java;l=2158
     * https://cs.android.com/android/platform/superproject/+/android-11.0.0_r40:frameworks/base/services/core/jni/com_android_server_input_InputManagerService.cpp;l=616
     */
    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (TERMINAL_VIEW_KEY_LOGGING_ENABLED)
            mClient.logInfo(LOG_TAG, "onKeyDown(keyCode=" + keyCode + ", isSystem()=" + event.isSystem() + ", event=" + event + ")");
        if (mEmulator == null) return true;
        // Typing goes to the live pane, so leave a history snapshot first.
        if (mHistorySession != null && !event.isSystem()) exitHistory();
        if (isSelectingText()) {
            stopTextSelectionMode();
        }

        if (mClient.onKeyDown(keyCode, event, mTermSession)) {
            invalidate();
            return true;
        } else if (event.isSystem() && (!mClient.shouldBackButtonBeMappedToEscape() || keyCode != KeyEvent.KEYCODE_BACK)) {
            return super.onKeyDown(keyCode, event);
        } else if (event.getAction() == KeyEvent.ACTION_MULTIPLE && keyCode == KeyEvent.KEYCODE_UNKNOWN) {
            mTermSession.write(event.getCharacters());
            return true;
        } else if (keyCode == KeyEvent.KEYCODE_LANGUAGE_SWITCH) {
            return super.onKeyDown(keyCode, event);
        }

        final int metaState = event.getMetaState();
        final boolean controlDown = event.isCtrlPressed() || mClient.readControlKey();
        final boolean leftAltDown = (metaState & KeyEvent.META_ALT_LEFT_ON) != 0 || mClient.readAltKey();
        final boolean shiftDown = event.isShiftPressed() || mClient.readShiftKey();
        final boolean rightAltDownFromEvent = (metaState & KeyEvent.META_ALT_RIGHT_ON) != 0;

        int keyMod = 0;
        if (controlDown) keyMod |= KeyHandler.KEYMOD_CTRL;
        if (event.isAltPressed() || leftAltDown) keyMod |= KeyHandler.KEYMOD_ALT;
        if (shiftDown) keyMod |= KeyHandler.KEYMOD_SHIFT;
        if (event.isNumLockOn()) keyMod |= KeyHandler.KEYMOD_NUM_LOCK;
        // https://github.com/termux/termux-app/issues/731
        if (!event.isFunctionPressed() && handleKeyCode(keyCode, keyMod)) {
            if (TERMINAL_VIEW_KEY_LOGGING_ENABLED) mClient.logInfo(LOG_TAG, "handleKeyCode() took key event");
            if (keyCode == KeyEvent.KEYCODE_DEL) trimImeEditableAfterDelete();
            else if (keyCode == KeyEvent.KEYCODE_ENTER || keyCode == KeyEvent.KEYCODE_NUMPAD_ENTER) resetImeEditable();
            return true;
        }

        // Clear Ctrl since we handle that ourselves:
        int bitsToClear = KeyEvent.META_CTRL_MASK;
        if (rightAltDownFromEvent) {
            // Let right Alt/Alt Gr be used to compose characters.
        } else {
            // Use left alt to send to terminal (e.g. Left Alt+B to jump back a word), so remove:
            bitsToClear |= KeyEvent.META_ALT_ON | KeyEvent.META_ALT_LEFT_ON;
        }
        int effectiveMetaState = event.getMetaState() & ~bitsToClear;

        if (shiftDown) effectiveMetaState |= KeyEvent.META_SHIFT_ON | KeyEvent.META_SHIFT_LEFT_ON;
        if (mClient.readFnKey()) effectiveMetaState |= KeyEvent.META_FUNCTION_ON;

        int result = event.getUnicodeChar(effectiveMetaState);
        if (TERMINAL_VIEW_KEY_LOGGING_ENABLED)
            mClient.logInfo(LOG_TAG, "KeyEvent#getUnicodeChar(" + effectiveMetaState + ") returned: " + result);
        if (result == 0) {
            return false;
        }

        int oldCombiningAccent = mCombiningAccent;
        if ((result & KeyCharacterMap.COMBINING_ACCENT) != 0) {
            // If entered combining accent previously, write it out:
            if (mCombiningAccent != 0)
                inputCodePoint(event.getDeviceId(), mCombiningAccent, controlDown, leftAltDown);
            mCombiningAccent = result & KeyCharacterMap.COMBINING_ACCENT_MASK;
        } else {
            if (mCombiningAccent != 0) {
                int combinedChar = KeyCharacterMap.getDeadChar(mCombiningAccent, result);
                if (combinedChar > 0) result = combinedChar;
                mCombiningAccent = 0;
            }
            inputCodePoint(event.getDeviceId(), result, controlDown, leftAltDown);
        }

        if (mCombiningAccent != oldCombiningAccent) invalidate();

        return true;
    }

    public void inputCodePoint(int eventSource, int codePoint, boolean controlDownFromEvent, boolean leftAltDownFromEvent) {
        if (TERMINAL_VIEW_KEY_LOGGING_ENABLED) {
            mClient.logInfo(LOG_TAG, "inputCodePoint(eventSource=" + eventSource + ", codePoint=" + codePoint + ", controlDownFromEvent=" + controlDownFromEvent + ", leftAltDownFromEvent="
                + leftAltDownFromEvent + ")");
        }
        if (mHistorySession != null) exitHistory();

        if (mTermSession == null) return;

        // Ensure cursor is shown when a key is pressed down like long hold on (arrow) keys
        if (mEmulator != null)
            mEmulator.setCursorBlinkState(true);

        final boolean controlDown = controlDownFromEvent || mClient.readControlKey();
        final boolean altDown = leftAltDownFromEvent || mClient.readAltKey();

        if (mClient.onCodePoint(codePoint, controlDown, mTermSession)) return;

        if (controlDown) {
            if (codePoint >= 'a' && codePoint <= 'z') {
                codePoint = codePoint - 'a' + 1;
            } else if (codePoint >= 'A' && codePoint <= 'Z') {
                codePoint = codePoint - 'A' + 1;
            } else if (codePoint == ' ' || codePoint == '2') {
                codePoint = 0;
            } else if (codePoint == '[' || codePoint == '3') {
                codePoint = 27; // ^[ (Esc)
            } else if (codePoint == '\\' || codePoint == '4') {
                codePoint = 28;
            } else if (codePoint == ']' || codePoint == '5') {
                codePoint = 29;
            } else if (codePoint == '^' || codePoint == '6') {
                codePoint = 30; // control-^
            } else if (codePoint == '_' || codePoint == '7' || codePoint == '/') {
                // "Ctrl-/ sends 0x1f which is equivalent of Ctrl-_ since the days of VT102"
                // - http://apple.stackexchange.com/questions/24261/how-do-i-send-c-that-is-control-slash-to-the-terminal
                codePoint = 31;
            } else if (codePoint == '8') {
                codePoint = 127; // DEL
            }
        }

        if (codePoint > -1) {
            // If not virtual or soft keyboard.
            if (eventSource > KEY_EVENT_SOURCE_SOFT_KEYBOARD) {
                // Work around bluetooth keyboards sending funny unicode characters instead
                // of the more normal ones from ASCII that terminal programs expect - the
                // desire to input the original characters should be low.
                switch (codePoint) {
                    case 0x02DC: // SMALL TILDE.
                        codePoint = 0x007E; // TILDE (~).
                        break;
                    case 0x02CB: // MODIFIER LETTER GRAVE ACCENT.
                        codePoint = 0x0060; // GRAVE ACCENT (`).
                        break;
                    case 0x02C6: // MODIFIER LETTER CIRCUMFLEX ACCENT.
                        codePoint = 0x005E; // CIRCUMFLEX ACCENT (^).
                        break;
                }
            }

            // If left alt, send escape before the code point to make e.g. Alt+B and Alt+F work in readline:
            mTermSession.writeCodePoint(altDown, codePoint);
        }
    }

    /** Input the specified keyCode if applicable and return if the input was consumed. */
    public boolean handleKeyCode(int keyCode, int keyMod) {
        if (mHistorySession != null) exitHistory();
        // Ensure cursor is shown when a key is pressed down like long hold on (arrow) keys
        if (mEmulator != null)
            mEmulator.setCursorBlinkState(true);

        if (handleKeyCodeAction(keyCode, keyMod))
            return true;

        TerminalEmulator term = mTermSession.getEmulator();
        String code = KeyHandler.getCode(keyCode, keyMod, term.isCursorKeysApplicationMode(), term.isKeypadApplicationMode());
        if (code == null) return false;
        mTermSession.write(code);
        return true;
    }

    public boolean handleKeyCodeAction(int keyCode, int keyMod) {
        boolean shiftDown = (keyMod & KeyHandler.KEYMOD_SHIFT) != 0;

        switch (keyCode) {
            case KeyEvent.KEYCODE_PAGE_UP:
            case KeyEvent.KEYCODE_PAGE_DOWN:
                // shift+page_up and shift+page_down should scroll scrollback history instead of
                // scrolling command history or changing pages
                if (shiftDown) {
                    long time = SystemClock.uptimeMillis();
                    MotionEvent motionEvent = MotionEvent.obtain(time, time, MotionEvent.ACTION_DOWN, 0, 0, 0);
                    doScroll(motionEvent, keyCode == KeyEvent.KEYCODE_PAGE_UP ? -mEmulator.mRows : mEmulator.mRows);
                    motionEvent.recycle();
                    return true;
                }
        }

       return false;
    }

    /**
     * Called when a key is released in the view.
     *
     * @param keyCode The keycode of the key which was released.
     * @param event   A {@link KeyEvent} describing the event.
     * @return Whether the event was handled.
     */
    @Override
    public boolean onKeyUp(int keyCode, KeyEvent event) {
        if (TERMINAL_VIEW_KEY_LOGGING_ENABLED)
            mClient.logInfo(LOG_TAG, "onKeyUp(keyCode=" + keyCode + ", event=" + event + ")");

        // Do not return for KEYCODE_BACK and send it to the client since user may be trying
        // to exit the activity.
        if (mEmulator == null && keyCode != KeyEvent.KEYCODE_BACK) return true;

        if (mClient.onKeyUp(keyCode, event)) {
            invalidate();
            return true;
        } else if (event.isSystem()) {
            // Let system key events through.
            return super.onKeyUp(keyCode, event);
        }

        return true;
    }

    /**
     * This is called during layout when the size of this view has changed. If you were just added to the view
     * hierarchy, you're called with the old values of 0.
     */
    /*
     * 변경 전 정책 - 소프트 키보드가 올라오면 뷰 높이가 줄어든 만큼 행 수를 줄여
     *   PTY까지 리사이즈했다. 키보드를 열고 닫을 때마다 셸·TUI가 다시 그려지고
     *   (vim·claude 화면이 재배치), Host에도 리사이즈가 두 번씩 갔다.
     * 변경 후 정책 - 폭이 그대로인 높이 변화에서 키보드가 떠 있거나 뷰가 커지는
     *   중이면 행 수를 줄이지 않는다. 대신 onDraw가 커서 행이 보이도록 화면을 위로
     *   올린다(mViewportLiftPx). 키보드가 없는 진짜 크기 변화(분할 화면, 회전,
     *   글자 크기)는 그대로 리사이즈한다.
     * 변경 이유 - 키보드는 화면을 가릴 뿐 터미널 크기를 바꿀 이유가 아니다.
     * 영향 범위 - 키보드 표시/숨김에 따른 행 수 변화만. 열 수 변화와 그 밖의
     *   리사이즈 경로는 기존과 같다.
     */
    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        boolean heightOnly = w == oldw && oldh > 0;
        // BeamLink: while a history snapshot is open (e.g. the find field raised the
        // keyboard), a height-only change must not shrink the grid and drop the snapshot.
        boolean holdRows = heightOnly && (h > oldh || mHistorySession != null || mHoldRowsOnShrink
            || (mClient != null && mClient.isSoftKeyboardShowing(this)));
        updateSize(holdRows);
        // A taller view leaves less hidden below the snapshot: keep the scroll in range.
        if (mHistorySession != null) setHistoryScrollPx(mHistoryScrollPx);
    }

    /** Check if the terminal size in rows and columns should be updated. */
    public void updateSize() {
        updateSize(false);
    }

    private void updateSize(boolean holdRows) {
        int viewWidth = getWidth();
        int viewHeight = getHeight();
        if (viewWidth == 0 || viewHeight == 0 || mTermSession == null) return;

        // Set to 80 and 24 if you want to enable vttest.
        int newColumns = Math.max(4, (int) (viewWidth / mRenderer.mFontWidth));
        int newRows = Math.max(4, (viewHeight - mRenderer.mFontLineSpacingAndAscent) / mRenderer.mFontLineSpacing);
        if (holdRows && mEmulator != null && newRows < mEmulator.mRows) newRows = mEmulator.mRows;

        // A snapshot was laid out for the old grid; the live pane is redrawn for the new one.
        if (mHistorySession != null && (newColumns != mEmulator.mColumns || newRows != mEmulator.mRows)) exitHistory();

        if (mEmulator == null || (newColumns != mEmulator.mColumns || newRows != mEmulator.mRows)) {
            mTermSession.updateSize(newColumns, newRows, (int) mRenderer.getFontWidth(), mRenderer.getFontLineSpacing());
            mEmulator = mTermSession.getEmulator();
            mClient.onEmulatorSet();

            // Update mTerminalCursorBlinkerRunnable inner class mEmulator on session change
            if (mTerminalCursorBlinkerRunnable != null)
                mTerminalCursorBlinkerRunnable.setEmulator(mEmulator);

            mTopRow = 0;
            scrollTo(0, 0);
            invalidate();
        }
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (mEmulator == null) {
            canvas.drawColor(0XFF000000);
        } else {
            // render the terminal view and highlight any selected text
            int[] sel = mDefaultSelectors;
            if (mTextSelectionCursorController != null) {
                mTextSelectionCursorController.getSelectors(sel);
            }

            mViewportLiftPx = computeViewportLift();
            canvas.save();
            canvas.translate(0, -mViewportLiftPx + mSubRowOffsetPx);
            // A row cut by the sub-row offset leaves a strip at the bottom; draw one more row there.
            int rowCount = mEmulator.mRows + (mSubRowOffsetPx != 0 ? 1 : 0);
            mRenderer.render(mEmulator, canvas, mTopRow, rowCount, sel[0], sel[1], sel[2], sel[3], mHighlights);
            if (mImeComposing != null && mHistorySession == null) mRenderer.renderComposingText(mEmulator, canvas, mTopRow, mImeComposing);
            canvas.restore();

            // render the text selection handles
            renderTextSelection();
        }
    }

    /**
     * BeamLink: pixels to lift the grid when the view is shorter than the grid
     * (soft keyboard showing). The lift is sticky: it starts at the bottom (where
     * shells and agents take input) and only moves when a visible cursor leaves
     * the visible window. A TUI moves a hidden cursor all over the screen while
     * it redraws; following that every frame made the whole screen jump.
     */
    private int computeViewportLift() {
        /*
         * 변경 전 정책 - 기록 스냅샷도 라이브 화면처럼 맨 아래 줄 기준으로 lift를 걸어, 찾기 입력
         *   키보드가 올라오면 내용 전체가 키보드 높이만큼 위로 올라가 찾기 바 아래로 사라졌다.
         *   (lift만큼 스크롤을 되돌리는 보정은 키보드 애니메이션 중간 값을 다 따라가지 못했다.)
         * 변경 후 정책 - 스냅샷은 lift 없이 위쪽 고정으로 그린다. 키보드나 찾기 바 때문에 뷰가
         *   짧아져도 보던 줄은 제자리이고, 가려진 아래 줄은 스냅샷 스크롤 범위가 그만큼 늘어나
         *   아래로 스크롤해 꺼내 본다(historyMinScrollPx).
         * 변경 이유 - 찾기 중 키보드가 올라오면 내용이 찾기 영역 뒤로 가려진다는 피드백.
         * 영향 범위 - 스냅샷을 보는 동안의 그리기·터치 위치만. 라이브 화면의 lift(입력 줄을
         *   키보드 위로 올리는 동작)는 그대로다.
         */
        // Find open (a bar pushes the terminal down): top-anchored too, so the rows stay just
        // below the bar while the keyboard comes up instead of riding up behind it.
        if (mHistorySession != null || mHoldRowsOnShrink) {
            mViewportLiftAnchored = false;
            return 0;
        }
        int gridBottom = mRenderer.mFontLineSpacingAndAscent + mEmulator.mRows * mRenderer.mFontLineSpacing;
        int overflow = gridBottom - getHeight();
        boolean cursorEnabled = mEmulator.isCursorEnabled();
        int cursorScreenRow = mEmulator.getCursorRow() - mTopRow;
        int cursorBottom = mRenderer.mFontLineSpacingAndAscent + (cursorScreenRow + 1) * mRenderer.mFontLineSpacing;
        int cursorTop = cursorBottom - mRenderer.mFontLineSpacing;
        int lift = viewportLift(overflow, mLastViewportOverflowPx, mViewportLiftPx, mViewportLiftAnchored,
            cursorEnabled, cursorTop, cursorBottom, getHeight());
        mViewportLiftAnchored = overflow > 0;
        mLastViewportOverflowPx = Math.max(0, overflow);
        return lift;
    }

    /*
     * 변경 전 정책 - 한 번 자리를 잡은 lift는 min(이전 lift, overflow)로 줄어들기만 했다.
     *   키보드는 애니메이션으로 올라오므로 첫 프레임의 작은 overflow에 lift가 고정됐고,
     *   이후 키보드가 다 올라와도 화면이 덜 올라가 터미널 하단 줄을 키보드가 가렸다
     *   (커서를 숨긴 TUI는 커서 보정도 없어 그대로 가려졌다).
     * 변경 후 정책 - overflow가 커지는 만큼(키보드가 더 올라온 만큼) lift도 같이 키운다.
     *   overflow가 그대로이거나 줄 때는 예전처럼 끈적하게 유지하고, 보이는 커서가 창을
     *   벗어날 때만 따라간다.
     * 변경 이유 - 키보드가 올라올 때 터미널 하단이 키보드에 가려지는 문제.
     * 영향 범위 - 소프트 키보드로 뷰가 그리드보다 짧아졌을 때의 그리기/터치 lift만.
     *   PTY 행 수, 키보드가 없을 때의 화면은 바뀌지 않는다.
     */
    public static int viewportLift(int overflow, int previousOverflow, int previousLift, boolean anchored,
                            boolean cursorEnabled, int cursorTop, int cursorBottom, int viewHeight) {
        if (overflow <= 0) return 0;
        int lift;
        if (!anchored) {
            lift = overflow;
        } else {
            int grown = Math.max(0, overflow - previousOverflow);
            lift = Math.min(previousLift + grown, overflow);
        }
        if (cursorEnabled) {
            if (cursorBottom - lift > viewHeight) lift = cursorBottom - viewHeight;
            else if (cursorTop - lift < 0) lift = cursorTop;
        }
        return Math.max(0, Math.min(overflow, lift));
    }

    /** Touches land on the lifted grid, so map them back before any handler
     * converts a y coordinate into a row. BeamLink addition. */
    @Override
    public boolean dispatchTouchEvent(MotionEvent event) {
        if (mViewportLiftPx == 0) return super.dispatchTouchEvent(event);
        event.offsetLocation(0, mViewportLiftPx);
        try {
            return super.dispatchTouchEvent(event);
        } finally {
            event.offsetLocation(0, -mViewportLiftPx);
        }
    }

    /** BeamLink: current font size in pixels (for pinch zoom). */
    public int getTextSizePx() {
        return mRenderer == null ? 0 : mRenderer.mTextSize;
    }

    public TerminalSession getCurrentSession() {
        return mTermSession;
    }

    private CharSequence getText() {
        return mEmulator.getScreen().getSelectedText(0, mTopRow, mEmulator.mColumns, mTopRow + mEmulator.mRows);
    }

    public int getCursorX(float x) {
        return (int) (x / mRenderer.mFontWidth);
    }

    public int getCursorY(float y) {
        return (int) (((y + mViewportLiftPx - mSubRowOffsetPx - 40) / mRenderer.mFontLineSpacing) + mTopRow);
    }

    public int getPointX(int cx) {
        if (cx > mEmulator.mColumns) {
            cx = mEmulator.mColumns;
        }
        return Math.round(cx * mRenderer.mFontWidth);
    }

    public int getPointY(int cy) {
        return Math.round((cy - mTopRow) * mRenderer.mFontLineSpacing) - mViewportLiftPx + mSubRowOffsetPx;
    }

    public int getTopRow() {
        return mTopRow;
    }

    public void setTopRow(int mTopRow) {
        this.mTopRow = mTopRow;
    }

    // MARK: - BeamLink history snapshot (local scrollback viewer)

    /*
     * 변경 전 정책 - 폰 화면은 Mac(herdr)이 그린 현재 화면의 거울이라 로컬 스크롤백이
     *   없었다. 위로 끌면 매 2줄씩 Host에 요청하고 돌아온 화면으로 다시 그려서 줄 단위로
     *   툭툭 끊겼고, 관성도 없었으며, 드래그 선택·찾기는 보이는 화면 밖으로 갈 수 없었다.
     * 변경 후 정책 - 셸·에이전트처럼 Host 스크롤백을 쓰는 pane을 위로 끌면 client가 받아 온
     *   스크롤백 스냅샷(terminal.history ANSI)을 별도 에뮬레이터로 보여 준다. 스냅샷은 폰에서
     *   픽셀 단위로 스크롤하고 관성으로 미끄러지며, 선택·찾기가 그 안에서 동작한다. 맨
     *   아래까지 내려와 손을 떼거나 키를 입력하면 라이브 화면으로 돌아간다.
     * 변경 이유 - 스크롤이 부드럽지 않고, 드래그 선택이 화면 밖으로 늘어나지 않으며,
     *   찾기 기능이 없다는 요청을 한 기반으로 해결한다.
     * 영향 범위 - 스냅샷이 떠 있는 동안의 그리기·터치·선택만. 입력은 계속 라이브 세션으로
     *   가고, 전체 화면 TUI(대체 화면/마우스 모드)는 기존 Host 스크롤을 그대로 쓴다.
     */
    public boolean isShowingHistory() {
        return mHistorySession != null;
    }

    /** The snapshot being shown, or null while live. */
    @Nullable
    public TerminalSession getHistorySession() {
        return mHistorySession;
    }

    /** Show a fetched scrollback snapshot, scrolled {@code scrollPx} up from its bottom. */
    public void showHistory(TerminalSession history, float scrollPx) {
        if (history == null || history.getEmulator() == null || mTermSession == null || mRenderer == null) return;
        boolean wasShowing = mHistorySession != null;
        mScroller.forceFinished(true);
        if (!wasShowing && isSelectingText()) stopTextSelectionMode();
        mHistorySession = history;
        mEmulator = history.getEmulator();
        // Matches found on the live rows do not point at the snapshot's rows.
        mHighlights = null;
        // A drag measures from the newest row on the view bottom (like the live screen it
        // replaces); find (pinned) opens top-anchored, exactly where the live rows were.
        setHistoryScrollPx((mHistoryPinned ? 0f : historyMinScrollPx()) + scrollPx);
        if (!wasShowing) mClient.onHistoryModeChanged(true);
        invalidate();
    }

    /** Swap in a longer snapshot of the same pane; the distance from the bottom is kept. */
    public void replaceHistory(TerminalSession history) {
        if (mHistorySession == null) return;
        float keep = mHistoryScrollPx;
        mHistorySession = history;
        mEmulator = history.getEmulator();
        setHistoryScrollPx(keep);
        invalidate();
    }

    /** Leave the snapshot and show the live mirror again. */
    public void exitHistory() {
        if (mHistorySession == null) return;
        mScroller.forceFinished(true);
        stopSelectionAutoScroll();
        if (isSelectingText()) stopTextSelectionMode();
        mHistorySession = null;
        mHighlights = null;
        mEmulator = mTermSession == null ? null : mTermSession.getEmulator();
        mHistoryScrollPx = 0;
        mSubRowOffsetPx = 0;
        mTopRow = 0;
        holdViewportWhereUserPutIt();
        mClient.onHistoryModeChanged(false);
        invalidate();
    }

    /** Pixels scrolled up from the bottom of the snapshot (0 while live). */
    public float getHistoryScrollPx() {
        return mHistorySession == null ? 0 : mHistoryScrollPx - historyMinScrollPx();
    }

    /** Rows of the snapshot above its last screen (0 while live). */
    public int getHistoryRows() {
        return mHistorySession == null ? 0 : mEmulator.getScreen().getActiveTranscriptRows();
    }

    /** Scroll the snapshot so {@code row} (emulator row, negative = transcript) sits near the middle. */
    public void scrollHistoryToRow(int row) {
        if (mHistorySession == null) return;
        mScroller.forceFinished(true);
        int lineSpacing = mRenderer.mFontLineSpacing;
        // Centre the row in what is actually visible: the view may be shorter than the grid
        // (keyboard, find bar) and its content lifted by mViewportLiftPx.
        float rowCentreAtZero = mRenderer.mFontLineSpacingAndAscent + row * (float) lineSpacing + lineSpacing / 2f - mViewportLiftPx;
        setHistoryScrollPx(getHeight() / 2f - rowCentreAtZero);
        invalidate();
    }



    /**
     * BeamLink: draw {@code emulator} without owning a session — a neighbour tab shown
     * beside the current one while paging. Nothing is resized, focused or sent.
     */
    public void showPreview(TerminalEmulator emulator, int textSizePx, @Nullable Typeface typeface) {
        if (mRenderer == null || mRenderer.mTextSize != textSizePx || (typeface != null && mRenderer.mTypeface != typeface)) {
            mRenderer = new TerminalRenderer(textSizePx, typeface != null ? typeface : Typeface.MONOSPACE);
        }
        mTermSession = null;
        mEmulator = emulator;
        mTopRow = 0;
        invalidate();
    }

    /**
     * While true, a height-only shrink keeps the row count (the content is lifted
     * instead), so a bar pushing the terminal down does not resize the Mac's PTY.
     */
    public void setHoldRowsOnShrink(boolean hold) {
        mHoldRowsOnShrink = hold;
    }

    /** Find-in-terminal matches to draw, or null to clear them. */
    public void setHighlights(@Nullable TerminalHighlights highlights) {
        mHighlights = highlights;
        invalidate();
    }

    void scrollHistoryBy(float upPx) {
        if (mHistorySession == null || upPx == 0) return;
        setHistoryScrollPx(mHistoryScrollPx + upPx);
        if (!awakenScrollBars()) invalidate();
    }

    /** The snapshot's newest row sits on the view bottom at this scroll (negative when the
     * view is shorter than the grid: the hidden bottom rows are reached by scrolling). */
    private float historyMinScrollPx() {
        int gridBottom = mRenderer.mFontLineSpacingAndAscent + mEmulator.mRows * mRenderer.mFontLineSpacing;
        return -Math.max(0, gridBottom - getHeight());
    }

    private void setHistoryScrollPx(float px) {
        int lineSpacing = mRenderer.mFontLineSpacing;
        float maxPx = mEmulator.getScreen().getActiveTranscriptRows() * (float) lineSpacing;
        mHistoryScrollPx = Math.max(historyMinScrollPx(), Math.min(maxPx, px));
        int top = (int) Math.floor(-mHistoryScrollPx / lineSpacing);
        mTopRow = top;
        mSubRowOffsetPx = Math.round(top * lineSpacing + mHistoryScrollPx);
        if (mSubRowOffsetPx > 0 || mSubRowOffsetPx <= -lineSpacing) mSubRowOffsetPx = 0;
        // Ask for older rows while there is still about two screens left to read.
        if (mHistorySession != null && mClient != null && maxPx - mHistoryScrollPx < 2f * Math.max(getHeight(), lineSpacing * mEmulator.mRows)) {
            mClient.onHistoryNearTop();
        }
    }

    private void exitHistoryIfAtBottom() {
        if (mHistorySession != null && !mHistoryPinned && mHistoryScrollPx < historyMinScrollPx() + 1f && !isSelectingText()) {
            exitHistory();
        }
    }

    /** While pinned (find is open), reaching the snapshot's bottom does not return to live. */
    public void setHistoryPinned(boolean pinned) {
        mHistoryPinned = pinned;
    }

    private void startHistoryFling(float velocityY) {
        mScroller.forceFinished(true);
        int maxPx = mEmulator.getScreen().getActiveTranscriptRows() * mRenderer.mFontLineSpacing;
        mScroller.fling(0, Math.round(mHistoryScrollPx), 0, Math.round(velocityY), 0, 0, Math.round(historyMinScrollPx()), maxPx);
        postOnAnimation(new Runnable() {
            @Override
            public void run() {
                if (mHistorySession == null) return;
                if (mScroller.computeScrollOffset()) {
                    setHistoryScrollPx(mScroller.getCurrY());
                    invalidate();
                    postOnAnimation(this);
                } else {
                    exitHistoryIfAtBottom();
                }
            }
        });
    }

    /** Feed the paging velocity tracker in screen coordinates. */
    private void trackPagingVelocity(MotionEvent event) {
        if (mPagingVelocity == null) return;
        MotionEvent screen = MotionEvent.obtain(event);
        screen.setLocation(event.getRawX(), event.getRawY());
        mPagingVelocity.addMovement(screen);
        screen.recycle();
    }

    private boolean isQuickTap(MotionEvent up) {
        if (mGestureScaled || mGestureMultiTouch || isSelectingText()) return false;
        if (up.getEventTime() - mGestureDownTime > ViewConfiguration.getLongPressTimeout()) return false;
        float slop = ViewConfiguration.get(getContext()).getScaledTouchSlop();
        return Math.hypot(up.getX() - mGestureDownX, up.getY() - mGestureDownY) <= slop;
    }

    /**
     * Called by the selection controller on every handle move. A handle held on the
     * first/last visible row keeps scrolling the snapshot (and extending the selection)
     * until it is released or moved back inside. BeamLink addition.
     */
    public void updateSelectionAutoScroll(com.termux.view.textselection.TextSelectionHandleView handle, int x, int y, int selRow) {
        int dir = 0;
        if (mHistorySession != null && mEmulator != null) {
            // The view can be shorter than the grid (keyboard, find bar): use what is visible.
            int visibleRows = Math.max(1, Math.min(mEmulator.mRows,
                (getHeight() - mRenderer.mFontLineSpacingAndAscent) / mRenderer.mFontLineSpacing));
            if (selRow <= mTopRow) dir = -1;
            else if (selRow >= mTopRow + visibleRows - 1) dir = 1;
        }
        mSelectionAutoScrollHandle = handle;
        mSelectionAutoScrollX = x;
        mSelectionAutoScrollY = y;
        if (dir == mSelectionAutoScrollDir) return;
        boolean wasRunning = mSelectionAutoScrollDir != 0;
        mSelectionAutoScrollDir = dir;
        if (dir != 0 && !wasRunning) postOnAnimation(mSelectionAutoScroll);
    }

    /** Stop the handle auto-scroll (handle released). BeamLink addition. */
    public void stopSelectionAutoScroll() {
        mSelectionAutoScrollDir = 0;
        mSelectionAutoScrollHandle = null;
        removeCallbacks(mSelectionAutoScroll);
    }

    private final Runnable mSelectionAutoScroll = new Runnable() {
        @Override
        public void run() {
            if (mSelectionAutoScrollDir == 0 || mHistorySession == null || !isSelectingText() || mSelectionAutoScrollHandle == null) {
                mSelectionAutoScrollDir = 0;
                return;
            }
            float before = mHistoryScrollPx;
            // About 20 rows per second: fast enough to cross a screen, slow enough to stop on a line.
            scrollHistoryBy(-mSelectionAutoScrollDir * mRenderer.mFontLineSpacing / 3f);
            if (before == mHistoryScrollPx) {
                // Reached the top or bottom of the snapshot.
                mSelectionAutoScrollDir = 0;
                return;
            }
            getTextSelectionCursorController().updatePosition(mSelectionAutoScrollHandle, mSelectionAutoScrollX, mSelectionAutoScrollY);
            postOnAnimation(this);
        }
    };



    /**
     * Define functions required for AutoFill API
     */
    @RequiresApi(api = Build.VERSION_CODES.O)
    @Override
    public void autofill(AutofillValue value) {
        if (value.isText()) {
            mTermSession.write(value.getTextValue().toString());
        }

        resetAutoFill();
    }

    @RequiresApi(api = Build.VERSION_CODES.O)
    @Override
    public int getAutofillType() {
        return mAutoFillType;
    }

    @RequiresApi(api = Build.VERSION_CODES.O)
    @Override
    public String[] getAutofillHints() {
        return mAutoFillHints;
    }

    @RequiresApi(api = Build.VERSION_CODES.O)
    @Override
    public AutofillValue getAutofillValue() {
        return AutofillValue.forText("");
    }

    @RequiresApi(api = Build.VERSION_CODES.O)
    @Override
    public int getImportantForAutofill() {
        return mAutoFillImportance;
    }

    @RequiresApi(api = Build.VERSION_CODES.O)
    private synchronized void resetAutoFill() {
        // Restore none type so that AutoFill UI isn't shown anymore.
        mAutoFillType = AUTOFILL_TYPE_NONE;
        mAutoFillImportance = IMPORTANT_FOR_AUTOFILL_NO;
        mAutoFillHints = new String[0];
    }

    public AutofillManager getAutoFillManagerService() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return null;

        try {
            Context context = getContext();
            if (context == null) return null;
            return context.getSystemService(AutofillManager.class);
        } catch (Exception e) {
            mClient.logStackTraceWithMessage(LOG_TAG, "Failed to get AutofillManager service", e);
            return null;
        }
    }

    public boolean isAutoFillEnabled() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return false;

        try {
            AutofillManager autofillManager = getAutoFillManagerService();
            return autofillManager != null && autofillManager.isEnabled();
        } catch (Exception e) {
            mClient.logStackTraceWithMessage(LOG_TAG, "Failed to check if Autofill is enabled", e);
            return false;
        }
    }

    public synchronized void requestAutoFillUsername() {
        requestAutoFill(
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.O ? new String[]{View.AUTOFILL_HINT_USERNAME} :
                null);
    }

    public synchronized void requestAutoFillPassword() {
        requestAutoFill(
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.O ? new String[]{View.AUTOFILL_HINT_PASSWORD} :
            null);
    }

    public synchronized void requestAutoFill(String[] autoFillHints) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return;
        if (autoFillHints == null || autoFillHints.length < 1) return;

        try {
            AutofillManager autofillManager = getAutoFillManagerService();
            if (autofillManager != null && autofillManager.isEnabled()) {
                // Update type that will be returned by `getAutofillType()` so that AutoFill UI is shown.
                mAutoFillType = AUTOFILL_TYPE_TEXT;
                // Update importance that will be returned by `getImportantForAutofill()` so that
                // AutoFill considers the view as important.
                mAutoFillImportance = IMPORTANT_FOR_AUTOFILL_YES;
                // Update hints that will be returned by `getAutofillHints()` for which to show AutoFill UI.
                mAutoFillHints = autoFillHints;
                autofillManager.requestAutofill(this);
            }
        } catch (Exception e) {
            mClient.logStackTraceWithMessage(LOG_TAG, "Failed to request Autofill", e);
        }
    }

    public synchronized void cancelRequestAutoFill() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return;
        if (mAutoFillType == AUTOFILL_TYPE_NONE) return;

        try {
            AutofillManager autofillManager = getAutoFillManagerService();
            if (autofillManager != null && autofillManager.isEnabled()) {
                resetAutoFill();
                autofillManager.cancel();
            }
        } catch (Exception e) {
            mClient.logStackTraceWithMessage(LOG_TAG, "Failed to cancel Autofill request", e);
        }
    }





    /**
     * Set terminal cursor blinker rate. It must be between {@link #TERMINAL_CURSOR_BLINK_RATE_MIN}
     * and {@link #TERMINAL_CURSOR_BLINK_RATE_MAX}, otherwise it will be disabled.
     *
     * The {@link #setTerminalCursorBlinkerState(boolean, boolean)} must be called after this
     * for changes to take effect if not disabling.
     *
     * @param blinkRate The value to set.
     * @return Returns {@code true} if setting blinker rate was successfully set, otherwise [@code false}.
     */
    public synchronized boolean setTerminalCursorBlinkerRate(int blinkRate) {
        boolean result;

        // If cursor blinking rate is not valid
        if (blinkRate != 0 && (blinkRate < TERMINAL_CURSOR_BLINK_RATE_MIN || blinkRate > TERMINAL_CURSOR_BLINK_RATE_MAX)) {
            mClient.logError(LOG_TAG, "The cursor blink rate must be in between " + TERMINAL_CURSOR_BLINK_RATE_MIN + "-" + TERMINAL_CURSOR_BLINK_RATE_MAX + ": " + blinkRate);
            mTerminalCursorBlinkerRate = 0;
            result = false;
        } else {
            mClient.logVerbose(LOG_TAG, "Setting cursor blinker rate to " + blinkRate);
            mTerminalCursorBlinkerRate = blinkRate;
            result = true;
        }

        if (mTerminalCursorBlinkerRate == 0) {
            mClient.logVerbose(LOG_TAG, "Cursor blinker disabled");
            stopTerminalCursorBlinker();
        }

        return result;
    }

    /**
     * Sets whether cursor blinker should be started or stopped. Cursor blinker will only be
     * started if {@link #mTerminalCursorBlinkerRate} does not equal 0 and is between
     * {@link #TERMINAL_CURSOR_BLINK_RATE_MIN} and {@link #TERMINAL_CURSOR_BLINK_RATE_MAX}.
     *
     * This should be called when the view holding this activity is resumed or stopped so that
     * cursor blinker does not run when activity is not visible. If you call this on onResume()
     * to start cursor blinking, then ensure that {@link #mEmulator} is set, otherwise wait for the
     * {@link TerminalViewClient#onEmulatorSet()} event after calling {@link #attachSession(TerminalSession)}
     * for the first session added in the activity since blinking will not start if {@link #mEmulator}
     * is not set, like if activity is started again after exiting it with double back press. Do not
     * call this directly after {@link #attachSession(TerminalSession)} since {@link #updateSize()}
     * may return without setting {@link #mEmulator} since width/height may be 0. Its called again in
     * {@link #onSizeChanged(int, int, int, int)}. Calling on onResume() if emulator is already set
     * is necessary, since onEmulatorSet() may not be called after activity is started after device
     * display timeout with double tap and not power button.
     *
     * It should also be called on the
     * {@link com.termux.terminal.TerminalSessionClient#onTerminalCursorStateChange(boolean)}
     * callback when cursor is enabled or disabled so that blinker is disabled if cursor is not
     * to be shown. It should also be checked if activity is visible if blinker is to be started
     * before calling this.
     *
     * It should also be called after terminal is reset with {@link TerminalSession#reset()} in case
     * cursor blinker was disabled before reset due to call to
     * {@link com.termux.terminal.TerminalSessionClient#onTerminalCursorStateChange(boolean)}.
     *
     * How cursor blinker starting works is by registering a {@link Runnable} with the looper of
     * the main thread of the app which when run, toggles the cursor blinking state and re-registers
     * itself to be called with the delay set by {@link #mTerminalCursorBlinkerRate}. When cursor
     * blinking needs to be disabled, we just cancel any callbacks registered. We don't run our own
     * "thread" and let the thread for the main looper do the work for us, whose usage is also
     * required to update the UI, since it also handles other calls to update the UI as well based
     * on a queue.
     *
     * Note that when moving cursor in text editors like nano, the cursor state is quickly
     * toggled `-> off -> on`, which would call this very quickly sequentially. So that if cursor
     * is moved 2 or more times quickly, like long hold on arrow keys, it would trigger
     * `-> off -> on -> off -> on -> ...`, and the "on" callback at index 2 is automatically
     * cancelled by next "off" callback at index 3 before getting a chance to be run. For this case
     * we log only if {@link #TERMINAL_VIEW_KEY_LOGGING_ENABLED} is enabled, otherwise would clutter
     * the log. We don't start the blinking with a delay to immediately show cursor in case it was
     * previously not visible.
     *
     * @param start If cursor blinker should be started or stopped.
     * @param startOnlyIfCursorEnabled If set to {@code true}, then it will also be checked if the
     *                                 cursor is even enabled by {@link TerminalEmulator} before
     *                                 starting the cursor blinker.
     */
    public synchronized void setTerminalCursorBlinkerState(boolean start, boolean startOnlyIfCursorEnabled) {
        // Stop any existing cursor blinker callbacks
        stopTerminalCursorBlinker();

        if (mEmulator == null) return;

        mEmulator.setCursorBlinkingEnabled(false);

        if (start) {
            // If cursor blinker is not enabled or is not valid
            if (mTerminalCursorBlinkerRate < TERMINAL_CURSOR_BLINK_RATE_MIN || mTerminalCursorBlinkerRate > TERMINAL_CURSOR_BLINK_RATE_MAX)
                return;
            // If cursor blinder is to be started only if cursor is enabled
            else if (startOnlyIfCursorEnabled && ! mEmulator.isCursorEnabled()) {
                if (TERMINAL_VIEW_KEY_LOGGING_ENABLED)
                    mClient.logVerbose(LOG_TAG, "Ignoring call to start cursor blinker since cursor is not enabled");
                return;
            }

            // Start cursor blinker runnable
            if (TERMINAL_VIEW_KEY_LOGGING_ENABLED)
                mClient.logVerbose(LOG_TAG, "Starting cursor blinker with the blink rate " + mTerminalCursorBlinkerRate);
            if (mTerminalCursorBlinkerHandler == null)
                mTerminalCursorBlinkerHandler = new Handler(Looper.getMainLooper());
            mTerminalCursorBlinkerRunnable = new TerminalCursorBlinkerRunnable(mEmulator, mTerminalCursorBlinkerRate);
            mEmulator.setCursorBlinkingEnabled(true);
            mTerminalCursorBlinkerRunnable.run();
        }
    }

    /**
     * Cancel the terminal cursor blinker callbacks
     */
    private void stopTerminalCursorBlinker() {
        if (mTerminalCursorBlinkerHandler != null && mTerminalCursorBlinkerRunnable != null) {
            if (TERMINAL_VIEW_KEY_LOGGING_ENABLED)
                mClient.logVerbose(LOG_TAG, "Stopping cursor blinker");
            mTerminalCursorBlinkerHandler.removeCallbacks(mTerminalCursorBlinkerRunnable);
        }
    }

    private class TerminalCursorBlinkerRunnable implements Runnable {

        private TerminalEmulator mEmulator;
        private final int mBlinkRate;

        // Initialize with false so that initial blink state is visible after toggling
        boolean mCursorVisible = false;

        public TerminalCursorBlinkerRunnable(TerminalEmulator emulator, int blinkRate) {
            mEmulator = emulator;
            mBlinkRate = blinkRate;
        }

        public void setEmulator(TerminalEmulator emulator) {
            mEmulator = emulator;
        }

        public void run() {
            try {
                if (mEmulator != null) {
                    // Toggle the blink state and then invalidate() the view so
                    // that onDraw() is called, which then calls TerminalRenderer.render()
                    // which checks with TerminalEmulator.shouldCursorBeVisible() to decide whether
                    // to draw the cursor or not
                    mCursorVisible = !mCursorVisible;
                    //mClient.logVerbose(LOG_TAG, "Toggling cursor blink state to " + mCursorVisible);
                    mEmulator.setCursorBlinkState(mCursorVisible);
                    invalidate();
                }
            } finally {
                // Recall the Runnable after mBlinkRate milliseconds to toggle the blink state
                mTerminalCursorBlinkerHandler.postDelayed(this, mBlinkRate);
            }
        }
    }



    /**
     * Define functions required for text selection and its handles.
     */
    TextSelectionCursorController getTextSelectionCursorController() {
        if (mTextSelectionCursorController == null) {
            mTextSelectionCursorController = new TextSelectionCursorController(this);

            final ViewTreeObserver observer = getViewTreeObserver();
            if (observer != null) {
                observer.addOnTouchModeChangeListener(mTextSelectionCursorController);
            }
        }

        return mTextSelectionCursorController;
    }

    private void showTextSelectionCursors(MotionEvent event) {
        getTextSelectionCursorController().show(event);
    }

    private boolean hideTextSelectionCursors() {
        return getTextSelectionCursorController().hide();
    }

    private void renderTextSelection() {
        if (mTextSelectionCursorController != null)
            mTextSelectionCursorController.render();
    }

    public boolean isSelectingText() {
        if (mTextSelectionCursorController != null) {
            return mTextSelectionCursorController.isActive();
        } else {
            return false;
        }
    }

    /** Get the currently selected text if selecting. */
    public String getSelectedText() {
        if (isSelectingText() && mTextSelectionCursorController != null)
            return mTextSelectionCursorController.getSelectedText();
        else
            return null;
    }

    /** Get the selected text stored before "MORE" button was pressed on the context menu. */
    @Nullable
    public String getStoredSelectedText() {
        return mTextSelectionCursorController != null ? mTextSelectionCursorController.getStoredSelectedText() : null;
    }

    /** Unset the selected text stored before "MORE" button was pressed on the context menu. */
    public void unsetStoredSelectedText() {
        if (mTextSelectionCursorController != null) mTextSelectionCursorController.unsetStoredSelectedText();
    }

    private ActionMode getTextSelectionActionMode() {
        if (mTextSelectionCursorController != null) {
            return mTextSelectionCursorController.getActionMode();
        } else {
            return null;
        }
    }

    public void startTextSelectionMode(MotionEvent event) {
        if (!requestFocus()) {
            return;
        }

        showTextSelectionCursors(event);
        mClient.copyModeChanged(isSelectingText());

        invalidate();
    }

    public void stopTextSelectionMode() {
        if (hideTextSelectionCursors()) {
            mClient.copyModeChanged(isSelectingText());
            invalidate();
        }
    }

    private void decrementYTextSelectionCursors(int decrement) {
        if (mTextSelectionCursorController != null) {
            mTextSelectionCursorController.decrementYTextSelectionCursors(decrement);
        }
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();

        if (mTextSelectionCursorController != null) {
            getViewTreeObserver().addOnTouchModeChangeListener(mTextSelectionCursorController);
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();

        if (mTextSelectionCursorController != null) {
            // Might solve the following exception
            // android.view.WindowLeaked: Activity com.termux.app.TermuxActivity has leaked window android.widget.PopupWindow
            stopTextSelectionMode();

            getViewTreeObserver().removeOnTouchModeChangeListener(mTextSelectionCursorController);
            mTextSelectionCursorController.onDetached();
        }
    }



    /**
     * Define functions required for long hold toolbar.
     */
    private final Runnable mShowFloatingToolbar = new Runnable() {
        @RequiresApi(api = Build.VERSION_CODES.M)
        @Override
        public void run() {
            if (getTextSelectionActionMode() != null) {
                getTextSelectionActionMode().hide(0);  // hide off.
            }
        }
    };

    @RequiresApi(api = Build.VERSION_CODES.M)
    private void showFloatingToolbar() {
        if (getTextSelectionActionMode() != null) {
            int delay = ViewConfiguration.getDoubleTapTimeout();
            postDelayed(mShowFloatingToolbar, delay);
        }
    }

    @RequiresApi(api = Build.VERSION_CODES.M)
    void hideFloatingToolbar() {
        if (getTextSelectionActionMode() != null) {
            removeCallbacks(mShowFloatingToolbar);
            getTextSelectionActionMode().hide(-1);
        }
    }

    public void updateFloatingToolbarVisibility(MotionEvent event) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && getTextSelectionActionMode() != null) {
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_MOVE:
                    hideFloatingToolbar();
                    break;
                case MotionEvent.ACTION_UP:  // fall through
                case MotionEvent.ACTION_CANCEL:
                    showFloatingToolbar();
            }
        }
    }

}
