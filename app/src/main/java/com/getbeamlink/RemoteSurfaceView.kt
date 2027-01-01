package com.getbeamlink

import android.content.Context
import android.media.MediaFormat
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.os.SystemClock
import android.text.InputType
import android.util.AttributeSet
import android.util.Log
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.ViewConfiguration
import android.view.inputmethod.BaseInputConnection
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputMethodManager
import com.getbeamlink.performance.PerformanceMetricsCollector
import com.getbeamlink.protocol.ControlMessage
import com.getbeamlink.protocol.ControlMessageType
import com.getbeamlink.protocol.InputEventType
import com.getbeamlink.protocol.VideoDatagram
import com.getbeamlink.transport.TransportInterface
import com.getbeamlink.video.AndroidMediaCodecFrameDecoder
import com.getbeamlink.video.DecodeSkipReason
import com.getbeamlink.video.DecoderBacklog
import com.getbeamlink.video.DecoderProfile
import com.getbeamlink.video.DecodedVideoFrame
import com.getbeamlink.video.FrameDropReason
import com.getbeamlink.video.FrameReassembler
import com.getbeamlink.video.MediaCodecCapabilities
import com.getbeamlink.video.MediaCodecDecoder
import com.getbeamlink.video.RenderSink
import com.getbeamlink.video.VideoBitstream
import com.getbeamlink.video.VideoFrame
import com.getbeamlink.video.VideoCodec
import java.nio.charset.StandardCharsets
import java.util.UUID
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs
import kotlin.math.hypot

data class RemoteSurfaceViewport(
    val offsetX: Float,
    val offsetY: Float,
    val renderedWidth: Float,
    val renderedHeight: Float,
)

class RemoteSurfaceView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : SurfaceView(context, attrs, defStyleAttr), SurfaceHolder.Callback, RenderSink {
    @Volatile private var ready = false
    private var client: TransportInterface? = null
    private var sessionId: UUID? = null
    private var leftButtonDown = false
    private var pointerDragActive = false
    private var lastDragMoveSentAt = 0L
    private val dragMoveThrottleUs = 16_000L
    private var lastScrollSentAt = 0L
    private var pendingScrollDeltaX = 0f
    private var pendingScrollDeltaY = 0f
    private var pendingScrollUnitsX = 0f
    private var pendingScrollUnitsY = 0f
    private var suppressSingleTouchUntilUp = false
    private var singleTouchStartX = 0f
    private var singleTouchStartY = 0f
    private var singleTouchStartUs = 0L
    private var lastSingleTouchX = 0f
    private var lastSingleTouchY = 0f
    private var singleTouchDragged = false
    private var lastLeftClickUpUs = -1L
    private var lastLeftClickX = Float.NaN
    private var lastLeftClickY = Float.NaN
    private var pointerX = 0.5
    private var pointerY = 0.5
    private var twoFingerGestureStartUs = 0L
    private var twoFingerStartX = 0f
    private var twoFingerStartY = 0f
    private var twoFingerStartDistance = 0f
    private var lastTwoFingerDistance = 0f
    private var lastTwoFingerX = 0f
    private var lastTwoFingerY = 0f
    private var twoFingerMaxMove = 0f
    private var twoFingerScrolled = false
    private var twoFingerZoomed = false
    private var modifierFlags = 0
    private var externalPendingModifierFlags = 0
    private var externalLockedModifierFlags = 0
    private var externalOneShotKeyCode: Int? = null
    private var externalOneShotModifierFlags = 0
    private var keyboardInputRequested = false
    private val composingLock = Any()
    /** Tail of the text already mirrored to the remote field. Samsung IME
     * recomposes the whole word after committing punctuation (it sends
     * setComposingText("a.a") right after commitText(".")), so diffs must also
     * consider recently committed text — not just the live composing region —
     * or the committed part is typed twice. */
    private var mirroredTextTail: String = ""
    /** Chars at the end of [mirroredTextTail] that form the live composing region. */
    private var mirroredComposingLength: Int = 0
    private var latencyOverlayEnabled = true
    private var decoderProfile = DecoderProfile()
    private var remoteFrameWidthPx = decoderProfile.width.toFloat()
    private var remoteFrameHeightPx = decoderProfile.height.toFloat()
    private var pointerViewportScale = 1f
    private var touchViewportOffsetX = 0f
    private var touchViewportOffsetY = 0f
    private var touchViewportScale = 1f
    private var touchViewportTransformEnabled = false
    private var viewerGestureHandlingEnabled = true
    private var mediaDecoder: MediaCodecDecoder? = null
    // Unbounded, as it was before. Dropping queued input to catch up removes a
    // reference picture, so everything after it decodes with artifacts until
    // the next IDR — it trades latency for a broken picture. The decoder keeps
    // pace by discarding decoded output instead (see MediaCodecDecoder), which
    // leaves the bitstream whole, so nothing needs to be dropped here.
    private val decoderExecutor = Executors.newSingleThreadExecutor { runnable ->
        Thread({
            // Display priority, not the default. This thread feeds the codec
            // for a live 60fps screen; at normal priority it loses the CPU to
            // ordinary app work, and because it is the only consumer of an
            // unbounded queue, every slice it loses becomes latency that never
            // comes back.
            Process.setThreadPriority(Process.THREAD_PRIORITY_DISPLAY)
            runnable.run()
        }, "beamlink-decoder").apply { isDaemon = true }
    }
    private var metricsCollector: PerformanceMetricsCollector? = null
    var onPointerPositionChanged: ((Double, Double) -> Unit)? = null
    var onViewportZoomChanged: ((Float, Float, Float) -> Unit)? = null
    var onViewportPanChanged: ((Float, Float) -> Unit)? = null
    var onViewportPointerDragChanged: ((Float, Float) -> Unit)? = null
    var onExternalModifierKeyUsed: (() -> Unit)? = null
    private val directDatagramReassembler = FrameReassembler(retainCompletedFrames = false)
    /** Frames waiting for the decoder thread; see [DecoderBacklog]. */
    private val decoderBacklog = DecoderBacklog()
    /** Backlog generation the decoder was last rebuilt for. Decoder thread only. */
    private var flushedBacklogGeneration = 0
    /**
     * When the last keyframe request went out, on [SystemClock.uptimeMillis] —
     * the clock [keyframeRetryHandler] schedules on. Null lets the next one go now.
     */
    @Volatile private var lastKeyframeRequestAtMs: Long? = null
    /** A request held back by the interval is waiting to go out. */
    private val keyframeRetryScheduled = AtomicBoolean(false)
    private val keyframeRetryHandler = Handler(Looper.getMainLooper())
    private val keyframeRetry = Runnable {
        keyframeRetryScheduled.set(false)
        requestKeyframeIfNeeded()
    }
    private var acceptedFrameCount = 0L
    /**
     * Frames the hardware decoder actually presented to the surface. Unlike
     * [renderedFrameCount] this excludes the placeholder path that paints
     * black when no decoder could be created, so callers can tell a real
     * picture from a blank one.
     */
    var decodedFrameCount = 0L
        private set
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop.toFloat()
    private val scrollSlop = touchSlop * 1.5f
    private val twoFingerTapTimeoutUs = 300_000L
    private val doubleTapTimeoutUs = ViewConfiguration.getDoubleTapTimeout().toLong() * 1_000L
    private val doubleTapSlopPx = ViewConfiguration.get(context).scaledDoubleTapSlop.toFloat()
    // 읽을 때마다 현재 값: MainActivity 가 density 변경을 재생성 없이 받으므로(매니페스트 configChanges) 생성 시점 값이 낡을 수 있다.
    private val density: Float get() = resources.displayMetrics.density.coerceAtLeast(1f)
    // Source of truth for pointer normalization. Kept in sync with the host-sized
    // baseSurface and refreshed on surfaceChanged to avoid stale measured width/height
    // during async relayout (fold/unfold race).
    private var renderedSurfaceWidthPx = 0f
    private var renderedSurfaceHeightPx = 0f

    override var renderedFrameCount: Long = 0
        private set

    override var lastRenderedFrameId: Long? = null
        private set

    init {
        holder.addCallback(this)
        // No background on purpose. A SurfaceView shows its surface through a
        // hole punched in the view hierarchy, and an opaque background paints
        // over that hole — the decoded picture is composited behind it and
        // never becomes visible. The empty state is covered by the viewport's
        // own background instead.
        setWillNotDraw(false)
        isClickable = true
        isLongClickable = true
        isFocusable = true
        isFocusableInTouchMode = true
    }

    fun bindControlClient(client: TransportInterface?, sessionId: UUID?) {
        if ((this.client !== client || this.sessionId != sessionId) && pointerDragActive) {
            endPointerDrag()
        }
        if (this.client !== client || this.sessionId != sessionId) {
            synchronized(composingLock) {
                mirroredTextTail = ""
                mirroredComposingLength = 0
            }
        }
        this.client = client
        this.sessionId = sessionId
    }

    fun configureDecoder(profile: DecoderProfile, showLatencyOverlay: Boolean) {
        latencyOverlayEnabled = showLatencyOverlay
        // remoteFrameWidthPx/HeightPx intentionally NOT derived from the fixed
        // decoderProfile here — they are the HOST DISPLAY size, set via
        // setRemoteDisplaySize() from MONITOR_LIST, so pointer delta
        // normalization matches the host's coordinate basis.
        if (decoderProfile != profile) {
            decoderProfile = profile
            resetDecoder()
            requestKeyframeIfNeeded()
        }
    }

    fun setPointerViewportScale(scale: Float) {
        pointerViewportScale = scale.coerceAtLeast(0.1f)
    }

    fun setRenderedSurfaceSize(widthPx: Float, heightPx: Float) {
        renderedSurfaceWidthPx = widthPx.coerceAtLeast(0f)
        renderedSurfaceHeightPx = heightPx.coerceAtLeast(0f)
    }

    /** Host display size from MONITOR_LIST; drives pointer delta normalization. */
    fun setRemoteDisplaySize(widthPx: Float, heightPx: Float) {
        remoteFrameWidthPx = widthPx.coerceAtLeast(1f)
        remoteFrameHeightPx = heightPx.coerceAtLeast(1f)
    }

    fun setTouchViewportTransform(offsetX: Float, offsetY: Float, scale: Float) {
        touchViewportOffsetX = offsetX
        touchViewportOffsetY = offsetY
        touchViewportScale = scale.coerceAtLeast(0.1f)
        touchViewportTransformEnabled = true
    }

    fun setViewerGestureHandlingEnabled(enabled: Boolean) {
        viewerGestureHandlingEnabled = enabled
        if (!enabled) resetTouchState()
    }

    fun setExternalModifierFlags(pendingFlags: Int, lockedFlags: Int = 0) {
        externalPendingModifierFlags = pendingFlags
        externalLockedModifierFlags = lockedFlags
    }

    fun setMetricsCollector(collector: PerformanceMetricsCollector?) {
        this.metricsCollector = collector
    }

    fun acceptVideoDatagram(datagram: VideoDatagram) {
        if (HOT_PATH_LOGS) Log.d(TAG, "Video datagram accepted frame=${datagram.header.frameId} chunk=${datagram.header.chunkIndex}/${datagram.header.chunkCount} bytes=${datagram.payload.size}")
        val result = directDatagramReassembler.accept(datagram, nowUs())
        result.completed.forEach(::acceptVideoFrame)
        // Only a real gap in the bitstream justifies an IDR. Asking on every
        // drop meant asking once a second forever, and a keyframe every second
        // is a large enough bitrate spike to congest the link it was meant to
        // recover from.
        val hasLossDrops = result.dropped.any {
            it.reason == FrameDropReason.INCOMPLETE_TIMEOUT || it.reason == FrameDropReason.INFLIGHT_LIMIT
        }
        if (hasLossDrops) requestKeyframeIfNeeded()
    }

    /*
     * 변경 전 정책 - 받은 프레임은 상한 없이 디코더 스레드 대기열에 쌓였고, Mac에 아무것도 알리지
     *   않았다.
     * 변경 후 정책 - 대기열이 DecoderBacklog 상한을 넘으면 그 전 프레임은 건너뛰고 디코더를 다시
     *   만든 뒤 키프레임을 요청한다. 프레임 하나를 처리하면(디코딩·건너뜀·실패 모두) Mac에
     *   FRAME_ACK를 보낸다(Mac이 지원할 때만, 전송 계층이 판단).
     * 변경 이유 - 느린 망·느린 디코더에서 화면이 쌓여 뒤처지는 것을 Mac의 동시 전송 창과 함께 막는다
     *   (airhand 방식, 2026-11-10).
     * 영향 범위 - 화면 연결의 영상 수신 경로. 건너뛴 프레임도 ACK하므로 Mac의 창이 막히지 않는다.
     */
    fun acceptVideoFrame(frame: VideoFrame) {
        val size = frame.payload.size
        val generation = decoderBacklog.enqueue(size)
        decoderExecutor.execute {
            try {
                if (decoderBacklog.dequeue(size, generation)) return@execute
                if (generation != flushedBacklogGeneration) {
                    flushedBacklogGeneration = generation
                    Log.w(TAG, "Decoder backlog over ${DecoderBacklog.MAX_FRAMES} frames; skipped to frame=${frame.frameId} and asked for a keyframe")
                    resetDecoder()
                    lastKeyframeRequestAtMs = null
                    requestKeyframeIfNeeded()
                }
                acceptedFrameCount += 1
                metricsCollector?.onFrameReceived()
                if (HOT_PATH_LOGS) Log.d(TAG, "Video frame accepted count=$acceptedFrameCount frame=${frame.frameId} flags=${frame.flags} bytes=${frame.payload.size}")
                decodeOrRenderFrame(frame)
            } finally {
                client?.acknowledgeVideoFrame(sessionId, frame.frameId)
            }
        }
    }

    fun resetVideoStreamState() {
        directDatagramReassembler.reset()
        acceptedFrameCount = 0
        decodedFrameCount = 0
        renderedFrameCount = 0
        lastRenderedFrameId = null
        lastKeyframeRequestAtMs = null
        resetDecoder()
        requestKeyframeIfNeeded()
        invalidate()
    }

    fun pressSpecialKey(keyCode: Int, modifierFlags: Int = 0) {
        sendKeyEvent(InputEventType.KEY_DOWN, keyCode, modifierFlags)
        sendKeyEvent(InputEventType.KEY_UP, keyCode, modifierFlags)
        consumeExternalModifierIfNeeded(keyCode)
    }

    fun pasteFromRemoteClipboard() {
        pressSpecialKey(KeyEvent.KEYCODE_V, MODIFIER_META)
    }

    /*
     * 변경 전 정책 - Dock 자동 숨기기를 켠 Mac에서 Dock을 보려면 포인터를 Dock이
     *   있는 화면 바닥에 대야 했다. 다른 모니터에 있는 Dock은 원격에서 꺼낼 수 없었다.
     * 변경 후 정책 - macOS 기본 단축키 ⌥⌘D(Dock 자동 숨기기 켜기/끄기)를 보낸다.
     *   한 번 누르면 Dock이 계속 보이고, 다시 누르면 다시 숨는다.
     *   폰 맞춤·가리기처럼 주 모니터가 아닌 화면을 보고 있으면, 새 Mac 앱은 이 키를
     *   받아 자동 숨기기를 바꾸는 대신 그 화면으로 Dock을 부른다.
     * 변경 이유 - 원격에서 Dock을 꺼낼 방법이 없었다. ⌃F3(Dock 포커스)는 실제 키보드가
     *   싣는 fn 플래그가 원격 입력에 없어 안 먹을 수 있다.
     * 영향 범위 - 주 모니터를 볼 때와 옛 Mac 앱에서는 Dock 자동 숨기기 설정 자체가
     *   바뀐다(세션이 끝나도 유지). 그때 사용자가 단축키를 끈 Mac에서는 아무 일도 없다.
     */
    fun toggleRemoteDockHiding() {
        pressSpecialKey(KeyEvent.KEYCODE_D, MODIFIER_ALT or MODIFIER_META)
    }

    /**
     * 임의 문자열을 TEXT_INPUT으로 보낸다. 커스텀 툴바 키(WON-221)가 US 배치 표에
     * 없는 문자(한글 등)를 화면연결로 보낼 때 쓰는 폴백 경로다. 호스트가 텍스트
     * 주입에 수식 플래그를 적용하지 않으므로 이 경로에는 플래그를 얹지 않는다.
     */
    fun sendText(text: String) {
        sendTextInput(text)
    }

    fun sendClipboardText(text: String) {
        sendControlMessage(
            ControlMessage(
                type = ControlMessageType.CLIPBOARD_SET,
                requestId = UUID.randomUUID(),
                clipboardText = text,
                clipboardByteCount = text.toByteArray(StandardCharsets.UTF_8).size,
            )
        )
    }

    fun requestRemoteClipboard(requestId: UUID) {
        sendControlMessage(
            ControlMessage(
                type = ControlMessageType.CLIPBOARD_GET,
                requestId = requestId,
            )
        )
    }

    fun moveVirtualPointerBy(deltaX: Double, deltaY: Double) {
        updatePointerByDelta(deltaX.toFloat(), deltaY.toFloat())
    }

    /**
     * Scrolls at the virtual pointer by a jog delta in viewer pixels, without
     * moving the pointer. Deltas are converted to scroll units and accumulated;
     * only whole units are sent, so a slow jog still scrolls instead of being
     * lost to the host's integer rounding, and a fast one cannot flood the
     * control stream with sub-pixel events.
     *
     * The horizontal axis is a real horizontal scroll (the host emits a
     * two-axis wheel event), not a shift+wheel emulation, so it works in apps
     * that do not implement the shift convention.
     */
    fun scrollAtPointerBy(deltaXPx: Float, deltaYPx: Float) {
        pendingScrollUnitsX += -deltaXPx / density * SCROLL_JOG_GAIN
        pendingScrollUnitsY += -deltaYPx / density * SCROLL_JOG_GAIN
        val unitsX = pendingScrollUnitsX.toInt()
        val unitsY = pendingScrollUnitsY.toInt()
        if (unitsX == 0 && unitsY == 0) return
        pendingScrollUnitsX -= unitsX
        pendingScrollUnitsY -= unitsY
        sendInputMessage(
            ControlMessage(
                type = ControlMessageType.INPUT_EVENT,
                sessionId = sessionId ?: return,
                timestampUs = nowUs(),
                eventType = InputEventType.MOUSE_SCROLL,
                x = pointerX,
                y = pointerY,
                scrollDeltaX = unitsX.toDouble(),
                scrollDeltaY = unitsY.toDouble(),
            )
        )
    }

    /** Drops the sub-unit scroll remainder so a new gesture starts clean. */
    fun resetPointerScrollAccumulator() {
        pendingScrollUnitsX = 0f
        pendingScrollUnitsY = 0f
    }

    fun setVirtualPointerPosition(normalizedX: Double, normalizedY: Double) {
        pointerX = normalizedX.coerceIn(0.0, 1.0)
        pointerY = normalizedY.coerceIn(0.0, 1.0)
        onPointerPositionChanged?.invoke(pointerX, pointerY)
    }

    fun jogMouse(deltaX: Double, deltaY: Double) {
        moveVirtualPointerBy(deltaX, deltaY)
    }

    fun leftClickAtPointer(clickCount: Int = 1) {
        sendMouseMoveAtPointer()
        sendMouseEventAtPointer(InputEventType.MOUSE_DOWN, LEFT_BUTTON, clickCount)
        sendMouseEventAtPointer(InputEventType.MOUSE_UP, LEFT_BUTTON, clickCount)
    }

    fun leftClickAtViewportPoint(viewportX: Float, viewportY: Float, transform: RemoteSurfaceViewport, clickCount: Int = 1) {
        clickNormalized(viewportPointToNormalized(viewportX, viewportY, transform), LEFT_BUTTON, clickCount)
    }

    fun leftClickAtNormalized(normalizedX: Double, normalizedY: Double, clickCount: Int = 1) {
        clickNormalized(normalizedX to normalizedY, LEFT_BUTTON, clickCount)
    }

    fun leftClickAt(rawX: Float, rawY: Float, clickCount: Int = 1) {
        clickNormalized(normalize(rawX, rawY, updateVirtualPointer = false), LEFT_BUTTON, clickCount)
    }

    fun rightClickAtPointer() {
        sendMouseMoveAtPointer()
        sendMouseEventAtPointer(InputEventType.MOUSE_DOWN, RIGHT_BUTTON)
        sendMouseEventAtPointer(InputEventType.MOUSE_UP, RIGHT_BUTTON)
    }

    fun rightClickAtViewportPoint(viewportX: Float, viewportY: Float, transform: RemoteSurfaceViewport) {
        clickNormalized(viewportPointToNormalized(viewportX, viewportY, transform), RIGHT_BUTTON)
    }

    fun rightClickAtNormalized(normalizedX: Double, normalizedY: Double) {
        clickNormalized(normalizedX to normalizedY, RIGHT_BUTTON)
    }

    fun rightClickAt(rawX: Float, rawY: Float) {
        clickNormalized(normalize(rawX, rawY, updateVirtualPointer = false), RIGHT_BUTTON)
    }

    fun beginPointerDrag() {
        if (pointerDragActive || sessionId == null) return
        sendMouseMoveAtPointer()
        sendMouseEventAtPointer(InputEventType.MOUSE_DOWN, LEFT_BUTTON)
        pointerDragActive = true
    }

    fun updatePointerDrag() {
        if (!pointerDragActive) return
        sendMouseMoveAtPointer()
    }

    fun dragPointerToNormalized(normalizedX: Double, normalizedY: Double) {
        if (!pointerDragActive) return
        setVirtualPointerPosition(normalizedX, normalizedY)
        sendMouseMoveAtPointer()
    }

    fun endPointerDrag() {
        if (!pointerDragActive) return
        sendMouseEventAtPointer(InputEventType.MOUSE_UP, LEFT_BUTTON)
        pointerDragActive = false
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        requestFocus()
        if (!viewerGestureHandlingEnabled) return true
        if (HOT_PATH_LOGS) Log.d(TAG, "Touch event action=${event.actionMasked} x=${event.x} y=${event.y} pointers=${event.pointerCount}")

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                suppressSingleTouchUntilUp = false
                singleTouchStartX = event.x
                singleTouchStartY = event.y
                singleTouchStartUs = nowUs()
                lastSingleTouchX = event.x
                lastSingleTouchY = event.y
                singleTouchDragged = false
            }

            MotionEvent.ACTION_POINTER_DOWN -> {
                if (event.pointerCount == 2) {
                    beginTwoFingerGesture(event)
                    suppressSingleTouchUntilUp = true
                    if (leftButtonDown) {
                        sendMouseEvent(InputEventType.MOUSE_UP, event.x, event.y, button = LEFT_BUTTON)
                        leftButtonDown = false
                    }
                }
            }

            MotionEvent.ACTION_MOVE -> {
                if (event.pointerCount >= 2 && suppressSingleTouchUntilUp) {
                    handleTwoFingerMove(event)
                } else if (!suppressSingleTouchUntilUp) {
                    handleSingleTouchMove(event)
                }
            }

            MotionEvent.ACTION_POINTER_UP -> {
                if (event.pointerCount == 2 && suppressSingleTouchUntilUp) {
                    finishTwoFingerGesture(event)
                }
            }

            MotionEvent.ACTION_UP -> {
                if (suppressSingleTouchUntilUp) {
                    resetTouchState()
                } else {
                    if (!singleTouchDragged) {
                        if (nowUs() - singleTouchStartUs >= LONG_PRESS_TIMEOUT_US) {
                            if (touchViewportTransformEnabled) {
                                rightClickAtViewportPoint(
                                    viewportX = viewportTouchX(singleTouchStartX),
                                    viewportY = viewportTouchY(singleTouchStartY),
                                    transform = touchViewportTransform(),
                                )
                            } else {
                                rightClickAt(singleTouchStartX, singleTouchStartY)
                            }
                        } else {
                            val clickCount = nextLeftClickCount(event.eventTime * 1_000L, singleTouchStartX, singleTouchStartY)
                            if (touchViewportTransformEnabled) {
                                leftClickAtViewportPoint(
                                    viewportX = viewportTouchX(singleTouchStartX),
                                    viewportY = viewportTouchY(singleTouchStartY),
                                    transform = touchViewportTransform(),
                                    clickCount = clickCount,
                                )
                            } else {
                                leftClickAt(singleTouchStartX, singleTouchStartY, clickCount)
                            }
                        }
                    }
                    resetTouchState()
                }
            }

            MotionEvent.ACTION_CANCEL -> {
                if (leftButtonDown) {
                    sendMouseEvent(InputEventType.MOUSE_UP, event.x, event.y, button = LEFT_BUTTON)
                }
                resetTouchState()
            }
        }

        return true
    }

    /*
     * 폰의 뒤로 가기
     *
     * 변경 전 정책 - 볼륨 키만 폰에 남기고 나머지는 모두 Mac 에 보낼 키로 가져갔다. Android 15 이하는 뒤로 가기도
     *   키로 전달해, Mac 화면에서 뒤로 가기가 아무 일도 하지 않았다.
     * 변경 후 정책 - 뒤로 가기도 폰에 남긴다.
     * 변경 이유 - 뒤로 가기는 화면 연결을 끝내고 워크스페이스로 돌아가는 동작이다. Mac 에는 대응하는 키가 없다.
     * 영향 범위 - Android 15 이하의 Mac 화면 뒤로 가기. 그 뒤 버전은 키로 전달하지 않아 원래 됐다.
     */
    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        // 볼륨 키는 호스트로 전송하지 않고 안드로이드 시스템 볼륨(STREAM_MUSIC)을
        // 조절하도록 넘긴다. Activity가 setVolumeControlStream(STREAM_MUSIC)을
        // 설정했으므로 하드웨어 볼륨 키가 AudioTrack 출력 볼륨을 직접 바꾼다.
        if (isPhoneKey(keyCode)) return false
        if (sendPrintableText(event)) return true
        modifierFlags = modifierFlagsFor(event, keyCode, pressed = true)
        sendKeyEvent(InputEventType.KEY_DOWN, keyCode, modifierFlags)
        return true
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent): Boolean {
        if (isPhoneKey(keyCode)) return false
        if (isPrintableTextEvent(event) && externalModifierFlags() == 0 && externalOneShotKeyCode != keyCode) return true
        modifierFlags = modifierFlagsFor(event, keyCode, pressed = false)
        sendKeyEvent(InputEventType.KEY_UP, keyCode, modifierFlags)
        consumeExternalModifierIfNeeded(keyCode)
        return true
    }

    /** Mac 에 보내지 않고 폰이 처리하는 키. */
    private fun isPhoneKey(keyCode: Int): Boolean =
        keyCode == KeyEvent.KEYCODE_BACK ||
            keyCode == KeyEvent.KEYCODE_VOLUME_UP ||
            keyCode == KeyEvent.KEYCODE_VOLUME_DOWN ||
            keyCode == KeyEvent.KEYCODE_VOLUME_MUTE

    override fun onCheckIsTextEditor(): Boolean = keyboardInputRequested

    override fun onCreateInputConnection(outAttrs: EditorInfo): InputConnection {
        outAttrs.inputType = InputType.TYPE_CLASS_TEXT or
            InputType.TYPE_TEXT_FLAG_MULTI_LINE or
            InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        outAttrs.imeOptions = EditorInfo.IME_ACTION_NONE
        return object : BaseInputConnection(this, true) {
            override fun commitText(text: CharSequence?, newCursorPosition: Int): Boolean {
                val t = text?.toString() ?: return false
                synchronized(composingLock) {
                    applyComposingChange(t)
                    mirroredComposingLength = 0
                    if (t.endsWith('\n')) mirroredTextTail = ""
                }
                return true
            }

            override fun setComposingText(text: CharSequence?, newCursorPosition: Int): Boolean {
                val t = text?.toString() ?: ""
                synchronized(composingLock) {
                    applyComposingChange(t)
                }
                return true
            }

            override fun finishComposingText(): Boolean {
                synchronized(composingLock) {
                    // The span closes but the text stays committed in the field.
                    // Keeping it in mirroredTextTail is what stops the next
                    // recomposition from replaying the whole word ("a." → "a.a.a").
                    mirroredComposingLength = 0
                }
                return true
            }

            override fun deleteSurroundingText(beforeLength: Int, afterLength: Int): Boolean {
                val deletions = beforeLength.coerceAtLeast(1)
                repeat(deletions) {
                    sendKeyEvent(InputEventType.KEY_DOWN, KeyEvent.KEYCODE_DEL, modifierFlags = 0)
                    sendKeyEvent(InputEventType.KEY_UP, KeyEvent.KEYCODE_DEL, modifierFlags = 0)
                }
                synchronized(composingLock) {
                    mirroredTextTail = mirroredTextTail.dropLast(deletions)
                    mirroredComposingLength = mirroredComposingLength.coerceAtMost(mirroredTextTail.length)
                }
                return true
            }

            override fun sendKeyEvent(event: KeyEvent): Boolean {
                if (event.action == KeyEvent.ACTION_DOWN) {
                    synchronized(composingLock) {
                        when (event.keyCode) {
                            KeyEvent.KEYCODE_DEL -> {
                                mirroredTextTail = mirroredTextTail.dropLast(1)
                                mirroredComposingLength = mirroredComposingLength.coerceAtMost(mirroredTextTail.length)
                            }
                            KeyEvent.KEYCODE_ENTER -> {
                                mirroredTextTail = ""
                                mirroredComposingLength = 0
                            }
                        }
                    }
                }
                return when (event.action) {
                    KeyEvent.ACTION_DOWN -> this@RemoteSurfaceView.onKeyDown(event.keyCode, event)
                    KeyEvent.ACTION_UP -> this@RemoteSurfaceView.onKeyUp(event.keyCode, event)
                    else -> true
                }
            }

            /** Forwards the minimal remote edit that turns the mirrored text into
             * [newComposing]: backspace the shrunk tail of the live region, then
             * type only the new suffix. When the region grows over text committed
             * a moment ago (IME recomposition), the already-mirrored prefix is
             * skipped instead of being typed again. A full-region match is never
             * skipped: with no new suffix the text is genuinely new input (e.g.
             * the same character typed twice in a row). */
            private fun applyComposingChange(newComposing: String) {
                val composing = mirroredTextTail.takeLast(mirroredComposingLength)
                var common = 0
                val maxCommon = minOf(composing.length, newComposing.length)
                while (common < maxCommon && composing[common] == newComposing[common]) {
                    common += 1
                }
                repeat(composing.length - common) {
                    sendKeyEvent(InputEventType.KEY_DOWN, KeyEvent.KEYCODE_DEL, modifierFlags = 0)
                    sendKeyEvent(InputEventType.KEY_UP, KeyEvent.KEYCODE_DEL, modifierFlags = 0)
                }
                var tail = mirroredTextTail.dropLast(composing.length - common)
                var toType = newComposing.substring(common)
                if (common == composing.length && toType.isNotEmpty()) {
                    val overlap = longestSuffixPrefixOverlap(tail.dropLast(common), toType)
                    if (overlap < toType.length) {
                        toType = toType.substring(overlap)
                    }
                }
                if (toType.isNotEmpty()) {
                    sendCommittedText(toType)
                    tail += toType
                }
                mirroredTextTail = tail.takeLast(MIRRORED_TAIL_LIMIT)
                mirroredComposingLength = newComposing.length.coerceAtMost(mirroredTextTail.length)
            }
        }
    }

    fun renderAssembledFrame(frame: VideoFrame) {
        render(
            DecodedVideoFrame(
                frameId = frame.frameId,
                timestampUs = frame.timestampUs,
                payloadSize = frame.payload.size,
            )
        )
    }

    override fun render(frame: DecodedVideoFrame) {
        val renderStartNs = System.nanoTime()
        renderedFrameCount += 1
        lastRenderedFrameId = frame.frameId
        metricsCollector?.onFrameRendered()
        val renderLatencyNs = System.nanoTime() - renderStartNs
        metricsCollector?.recordRenderLatency(renderLatencyNs)
        if (HOT_PATH_LOGS) Log.d(TAG, "Video frame rendered count=$renderedFrameCount frame=${frame.frameId} bytes=${frame.payloadSize}")
        // Nothing is painted here on purpose.
        //
        // This used to fill the surface with black via holder.lockCanvas() when
        // no decoder existed. That call connects the surface's BufferQueue as a
        // CPU producer, and a BufferQueue accepts only one producer API at a
        // time — so every later MediaCodec.configure(format, surface, …) failed
        // with IllegalArgumentException ("connect: already connected cur=2
        // req=3"). One frame arriving while the decoder was momentarily nil,
        // which happens on every surfaceChanged, was enough to lock the surface
        // to the canvas for as long as it lived: no picture could ever be
        // decoded again, and the fallback kept repainting black, which kept the
        // surface claimed. The view's own background covers the empty state,
        // and VideoLinkStatusOverlay says why it is empty.
    }

    override fun surfaceCreated(holder: SurfaceHolder) {
        ready = true
        Log.d(TAG, "Surface ready for video rendering")
        requestFocus()
        requestKeyframeIfNeeded()
    }

    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
        renderedSurfaceWidthPx = width.toFloat().coerceAtLeast(0f)
        renderedSurfaceHeightPx = height.toFloat().coerceAtLeast(0f)
        Log.d(TAG, "Surface changed: format=$format size=${width}x${height} decoderProfile=${decoderProfile.label}")
        decoderExecutor.execute { resetDecoder() }
        requestKeyframeIfNeeded()
    }

    override fun surfaceDestroyed(holder: SurfaceHolder) {
        resetConnectionState()
        ready = false
        Log.d(TAG, "Surface destroyed; decoder reset")
        decoderExecutor.execute { resetDecoder() }
    }

    private fun decodeOrRenderFrame(frame: VideoFrame) {
        alignDecoderProfileWithFrame(frame)
        val decoder = ensureDecoder() ?: run {
            Log.w(TAG, "No MediaCodec decoder available; rendering placeholder frame=${frame.frameId} profile=${decoderProfile.label}")
            return renderAssembledFrame(frame)
        }
        val result = runCatching { decoder.decode(frame) }
            .onFailure {
                Log.w(TAG, "MediaCodec decode failed; falling back to software placeholder", it)
                resetDecoder()
                requestKeyframeIfNeeded()
            }
            .getOrNull()
        if (result == null) {
            Log.w(TAG, "MediaCodec returned no decode result for frame=${frame.frameId}")
            renderAssembledFrame(frame)
            return
        }
        /*
         * 변경 전 정책 - 입력 버퍼가 없어 프레임을 못 넣어도 키프레임을 요청하지 않았다. 이미 밀린
         *   디코더에 큰 IDR을 밀어 넣어 더 밀렸고, Mac의 2초 주기 IDR이 화면을 고쳤다.
         * 변경 후 정책 - FRAME_ACK 연결에서는 요청한다(1초 제한 그대로). 그 밖의 연결은 그대로다.
         * 변경 이유 - FRAME_ACK 연결은 Mac이 동시 전송을 몇 장으로 묶어 디코더가 밀리지 않고, 주기
         *   IDR도 없어서 빠진 프레임 뒤로 화면이 계속 깨진 채 남는다.
         * 영향 범위 - 입력 버퍼를 못 얻은 드문 경우의 키프레임 요청만.
         */
        if (result.inputDropped) {
            if (HOT_PATH_LOGS) Log.d(TAG, "Decoder input buffer unavailable; frame=${frame.frameId} not queued")
            if (client?.frameAckEnabled == true) requestKeyframeIfNeeded()
        }
        if (result.skippedReason == DecodeSkipReason.WAITING_FOR_IDR_WITH_CONFIG) {
            Log.d(TAG, "Waiting for keyframe with decoder config frame=${frame.frameId} flags=${frame.flags}")
            requestKeyframeIfNeeded()
        } else if (result.decoded) {
            decodedFrameCount += 1
            if (HOT_PATH_LOGS) Log.d(TAG, "MediaCodec decoded frame count=$decodedFrameCount frame=${frame.frameId}")
        }
    }

    private fun alignDecoderProfileWithFrame(frame: VideoFrame) {
        if (frame.flags and com.getbeamlink.protocol.DatagramFlags.CONFIG == 0) return
        val detectedCodec = VideoBitstream.detectCodec(frame.payload) ?: return
        if (detectedCodec == decoderProfile.codec) return
        decoderProfile = decoderProfile.copy(codec = detectedCodec)
        resetDecoder()
        Log.d(TAG, "Decoder profile switched to actual stream codec: ${decoderProfile.label}")
    }

    private fun ensureDecoder(): MediaCodecDecoder? {
        if (!ready) return null
        mediaDecoder?.let { return it }
        val activeProfile = supportedProfile(decoderProfile) ?: return null
        return runCatching {
            MediaCodecDecoder(
                frameDecoder = AndroidMediaCodecFrameDecoder(
                    width = activeProfile.width,
                    height = activeProfile.height,
                    surface = holder.surface,
                    fps = activeProfile.fps,
                    codecType = activeProfile.codec,
                    onOutputFormatChanged = ::handleDecoderFormatChange,
                ),
                renderSink = this,
                codec = activeProfile.codec,
                metricsCollector = metricsCollector,
            )
        }.onFailure { Log.w(TAG, "MediaCodec decoder unavailable for ${activeProfile.label}", it) }
            .getOrNull()
            ?.also {
                requestSurfaceFrameRate(activeProfile.fps)
                mediaDecoder = it
                Log.d(TAG, "MediaCodec decoder ready: ${activeProfile.label}")
            }
    }

    private fun handleDecoderFormatChange(format: android.media.MediaFormat) {
        Log.d(TAG, "Decoder output format changed: $format")
    }

    /**
     * 60fps 를 넘으면 영상 Surface 에 그 주사율을 요청한다(API 30+). 제조사 적응형 주사율이 영상 화면을
     * 60Hz 로 낮추지 않게 한다. 60fps 이하는 지금처럼 시스템에 맡긴다.
     */
    private fun requestSurfaceFrameRate(fps: Int) {
        if (fps <= 60 || android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.R) return
        runCatching {
            holder.surface.setFrameRate(fps.toFloat(), android.view.Surface.FRAME_RATE_COMPATIBILITY_FIXED_SOURCE)
        }.onFailure { Log.w(TAG, "Surface frame rate $fps not applied", it) }
    }

    private fun supportedProfile(profile: DecoderProfile): DecoderProfile? {
        if (MediaCodecCapabilities.isDecoderSupported(profile)) return profile
        val avcFallback = profile.copy(codec = VideoCodec.AVC)
        if (profile.codec == VideoCodec.HEVC && MediaCodecCapabilities.isDecoderSupported(avcFallback)) return avcFallback
        // 120fps 를 못 받으면 720p30 으로 내려가기 전에 같은 해상도 60fps 부터.
        if (profile.fps > 60) {
            val sixty = profile.copy(fps = 60)
            if (MediaCodecCapabilities.isDecoderSupported(sixty)) return sixty
            val sixtyAvc = sixty.copy(codec = VideoCodec.AVC)
            if (MediaCodecCapabilities.isDecoderSupported(sixtyAvc)) return sixtyAvc
        }
        val baseline = DecoderProfile(width = 1280, height = 720, fps = 30, codec = VideoCodec.AVC)
        return baseline.takeIf(MediaCodecCapabilities::isDecoderSupported)
    }

    private fun resetDecoder() {
        mediaDecoder?.close()
        mediaDecoder = null
        val currentClient = client
        if (decoderProfile.codec == VideoCodec.HEVC && currentClient != null) {
            Log.d(TAG, "HEVC decoder reset - requesting immediate IDR frame")
            // Best-effort: a decoder reset often coincides with the surface going
            // away, and on a link that is already down an uncaught failure here
            // took the whole process with it from this decoder thread.
            runCatching {
                currentClient.sendControlMessage(ControlMessage(
                    type = ControlMessageType.REQUEST_KEYFRAME,
                    sessionId = sessionId
                ))
            }.onFailure { Log.w(TAG, "Keyframe request after decoder reset skipped", it) }
        }
    }

    /*
     * 변경 전 정책 - 키프레임 요청은 1초에 한 번까지만 보내고, 그 안에 들어온 요청은 그냥 버렸다.
     *   화면이 생길 때 surfaceCreated와 surfaceChanged가 연달아 불려, 디코더를 다시 만든 쪽
     *   (surfaceChanged) 요청은 늘 버려졌다. Mac의 2초 주기 IDR이 그 틈을 덮었다.
     * 변경 후 정책 - FRAME_ACK 연결에서는 1초 제한에 걸린 요청을 버리지 않고 제한이 풀리는 순간
     *   한 번 보낸다(대기 중인 것은 하나만). 그 사이 다른 요청이 실제로 나가면 대기 요청은 취소한다.
     *   제한 시계는 재시도를 예약하는 Handler와 같은 SystemClock.uptimeMillis다. FRAME_ACK가 아닌
     *   연결은 예전처럼 버린다.
     * 변경 이유 - FRAME_ACK Mac은 주기 IDR을 보내지 않아(요청할 때만), 버려진 요청 뒤로 깨진 화면이
     *   다음 계기가 올 때까지 남을 수 있었다(2026-11-10 점검).
     * 영향 범위 - FRAME_ACK 연결의 키프레임 요청 시점만. 요청 간격 1초 상한은 그대로다.
     */
    private fun requestKeyframeIfNeeded() {
        val activeClient = client ?: return
        val activeSessionId = sessionId ?: return
        val nowMs = SystemClock.uptimeMillis()
        val lastMs = lastKeyframeRequestAtMs
        if (lastMs != null && nowMs - lastMs < KEYFRAME_REQUEST_INTERVAL_MS) {
            if (activeClient.frameAckEnabled && keyframeRetryScheduled.compareAndSet(false, true)) {
                keyframeRetryHandler.postDelayed(keyframeRetry, lastMs + KEYFRAME_REQUEST_INTERVAL_MS - nowMs)
            }
            return
        }
        lastKeyframeRequestAtMs = nowMs
        // This request covers whatever was waiting.
        if (keyframeRetryScheduled.getAndSet(false)) keyframeRetryHandler.removeCallbacks(keyframeRetry)
        runCatching {
            activeClient.sendControlMessage(
                ControlMessage(
                    type = ControlMessageType.REQUEST_KEYFRAME,
                    sessionId = activeSessionId,
                )
            )
        }.onFailure { Log.w(TAG, "Failed to request keyframe", it) }
    }

    private fun beginTwoFingerGesture(event: MotionEvent) {
        val centroid = event.centroid()
        twoFingerGestureStartUs = nowUs()
        twoFingerStartX = centroid.first
        twoFingerStartY = centroid.second
        twoFingerStartDistance = event.pointerDistance()
        lastTwoFingerDistance = twoFingerStartDistance
        lastTwoFingerX = centroid.first
        lastTwoFingerY = centroid.second
        twoFingerMaxMove = 0f
        twoFingerScrolled = false
        twoFingerZoomed = false
    }

    private fun handleTwoFingerMove(event: MotionEvent) {
        val centroid = event.centroid()
        val distance = event.pointerDistance()
        val totalDx = centroid.first - twoFingerStartX
        val totalDy = centroid.second - twoFingerStartY
        twoFingerMaxMove = maxOf(twoFingerMaxMove, abs(totalDx), abs(totalDy))

        if (twoFingerStartDistance > 0f && abs(distance - lastTwoFingerDistance) > PINCH_DISTANCE_EPSILON_PX) {
            val zoom = (distance / lastTwoFingerDistance.coerceAtLeast(1f)).coerceIn(
                MIN_PINCH_ZOOM_STEP,
                MAX_PINCH_ZOOM_STEP,
            )
            lastTwoFingerDistance = distance
            lastTwoFingerX = centroid.first
            lastTwoFingerY = centroid.second
            twoFingerZoomed = true
            onViewportZoomChanged?.invoke(zoom, viewportTouchX(centroid.first), viewportTouchY(centroid.second))
            return
        }

        val deltaX = centroid.first - lastTwoFingerX
        val deltaY = centroid.second - lastTwoFingerY
        lastTwoFingerX = centroid.first
        lastTwoFingerY = centroid.second

        if (twoFingerMaxMove < scrollSlop) return

        if (onViewportPanChanged != null) {
            onViewportPanChanged?.invoke(viewportDelta(deltaX), viewportDelta(deltaY))
            twoFingerScrolled = true
            return
        }

        twoFingerScrolled = true
        // Scroll deltas are coalesced and flushed at most once per 16ms.
        // MotionEvents can arrive at 120Hz+, and unthrottled per-event sends
        // back up the host's control queue during fast flicks.
        pendingScrollDeltaX += deltaX
        pendingScrollDeltaY += deltaY
        val now = nowUs()
        if (now - lastScrollSentAt < SCROLL_THROTTLE_US) return
        lastScrollSentAt = now
        flushPendingScroll(centroid.first, centroid.second)
    }

    private fun flushPendingScroll(rawX: Float, rawY: Float) {
        if (pendingScrollDeltaX == 0f && pendingScrollDeltaY == 0f) return
        sendMouseEvent(
            eventType = InputEventType.MOUSE_SCROLL,
            rawX = rawX,
            rawY = rawY,
            scrollDeltaX = (-pendingScrollDeltaX / density).toDouble(),
            scrollDeltaY = (-pendingScrollDeltaY / density).toDouble(),
        )
        pendingScrollDeltaX = 0f
        pendingScrollDeltaY = 0f
    }

    private fun finishTwoFingerGesture(event: MotionEvent) {
        val centroid = event.centroid()
        if (twoFingerScrolled) {
            flushPendingScroll(centroid.first, centroid.second)
        }
        val elapsedUs = nowUs() - twoFingerGestureStartUs
        if (!twoFingerScrolled && !twoFingerZoomed && twoFingerMaxMove <= touchSlop && elapsedUs <= twoFingerTapTimeoutUs) {
            sendMouseEvent(InputEventType.MOUSE_DOWN, centroid.first, centroid.second, button = RIGHT_BUTTON)
            sendMouseEvent(InputEventType.MOUSE_UP, centroid.first, centroid.second, button = RIGHT_BUTTON)
        }
    }

    private fun handleSingleTouchMove(event: MotionEvent) {
        val deltaX = event.x - lastSingleTouchX
        val deltaY = event.y - lastSingleTouchY
        lastSingleTouchX = event.x
        lastSingleTouchY = event.y

        if (pointerDragActive) {
            val now = nowUs()
            if (now - lastDragMoveSentAt < dragMoveThrottleUs) return
            lastDragMoveSentAt = now
            singleTouchDragged = true
            moveVirtualPointerBy(deltaX.toDouble(), deltaY.toDouble())
            sendMouseMoveAtPointer()
            return
        }

        val totalX = event.x - singleTouchStartX
        val totalY = event.y - singleTouchStartY
        if (!singleTouchDragged && hypot(totalX, totalY) <= touchSlop) return

        singleTouchDragged = true
        if (touchViewportTransformEnabled && onViewportPointerDragChanged != null) {
            onViewportPointerDragChanged?.invoke(viewportDelta(deltaX), viewportDelta(deltaY))
        } else {
            moveVirtualPointerBy(deltaX.toDouble(), deltaY.toDouble())
        }
    }

    private fun resetConnectionState() {
        synchronized(composingLock) {
            mirroredTextTail = ""
            mirroredComposingLength = 0
        }
        endPointerDrag()
        leftButtonDown = false
        suppressSingleTouchUntilUp = false
        singleTouchDragged = false
        twoFingerScrolled = false
        twoFingerZoomed = false
        twoFingerMaxMove = 0f
        modifierFlags = 0
        externalPendingModifierFlags = 0
        externalOneShotKeyCode = null
        externalOneShotModifierFlags = 0
    }

    private fun resetTouchState() {
        leftButtonDown = false
        suppressSingleTouchUntilUp = false
        singleTouchDragged = false
        twoFingerScrolled = false
        twoFingerZoomed = false
        twoFingerMaxMove = 0f
    }

    private fun MotionEvent.centroid(): Pair<Float, Float> {
        var totalX = 0f
        var totalY = 0f
        val count = minOf(pointerCount, 2)
        for (index in 0 until count) {
            totalX += getX(index)
            totalY += getY(index)
        }
        return totalX / count to totalY / count
    }

    private fun MotionEvent.pointerDistance(): Float {
        if (pointerCount < 2) return 0f
        return hypot(getX(1) - getX(0), getY(1) - getY(0))
    }

    private fun sendMouseEvent(
        eventType: InputEventType,
        rawX: Float,
        rawY: Float,
        button: Int? = null,
        scrollDeltaX: Double? = null,
        scrollDeltaY: Double? = null,
        updateVirtualPointer: Boolean = true,
    ) {
        val normalized = normalize(rawX, rawY, updateVirtualPointer)
        val timestampUs = nowUs()
        sendInputMessage(
            ControlMessage(
                type = ControlMessageType.INPUT_EVENT,
                sessionId = sessionId ?: return,
                timestampUs = timestampUs,
                eventType = eventType,
                x = normalized.first,
                y = normalized.second,
                button = button,
                scrollDeltaX = scrollDeltaX,
                scrollDeltaY = scrollDeltaY,
            )
        )
    }

    private fun sendMouseMove(rawX: Float, rawY: Float) {
        sendMouseEvent(InputEventType.MOUSE_MOVE, rawX, rawY, updateVirtualPointer = false)
    }

    private fun sendMouseMove(normalizedX: Double, normalizedY: Double) {
        sendNormalizedInputMessage(
            eventType = InputEventType.MOUSE_MOVE,
            normalizedX = normalizedX,
            normalizedY = normalizedY,
        )
    }

    private fun sendMouseEventAtPointer(eventType: InputEventType, button: Int, clickCount: Int = 1) {
        sendNormalizedInputMessage(
            eventType = eventType,
            normalizedX = pointerX,
            normalizedY = pointerY,
            button = button,
            clickCount = clickCount,
        )
    }

    private fun sendMouseMoveAtPointer() {
        sendMouseMove(pointerX, pointerY)
    }

    private fun sendNormalizedInputMessage(
        eventType: InputEventType,
        normalizedX: Double,
        normalizedY: Double,
        button: Int? = null,
        clickCount: Int? = null,
    ) {
        sendInputMessage(
            ControlMessage(
                type = ControlMessageType.INPUT_EVENT,
                sessionId = sessionId ?: return,
                timestampUs = nowUs(),
                eventType = eventType,
                x = normalizedX,
                y = normalizedY,
                button = button,
                clickCount = clickCount,
            )
        )
    }

    private fun sendKeyEvent(eventType: InputEventType, androidKeyCode: Int, modifierFlags: Int) {
        val timestampUs = nowUs()
        val effectiveModifierFlags = modifierFlags or externalModifierFlagsForKeyEvent(eventType, androidKeyCode)
        sendInputMessage(
            ControlMessage(
                type = ControlMessageType.INPUT_EVENT,
                sessionId = sessionId ?: return,
                timestampUs = timestampUs,
                eventType = eventType,
                keyCode = mapKeyCode(androidKeyCode),
                modifierFlags = effectiveModifierFlags,
            )
        )
    }

    private fun sendTextInput(text: String) {
        sendInputMessage(
            ControlMessage(
                type = ControlMessageType.INPUT_EVENT,
                sessionId = sessionId ?: return,
                timestampUs = nowUs(),
                eventType = InputEventType.TEXT_INPUT,
                text = text,
            )
        )
    }

    private fun sendCommittedText(text: String) {
        if (text == "\n") {
            sendKeyEvent(InputEventType.KEY_DOWN, KeyEvent.KEYCODE_ENTER, modifierFlags = 0)
            sendKeyEvent(InputEventType.KEY_UP, KeyEvent.KEYCODE_ENTER, modifierFlags = 0)
            return
        }
        val keyCode = keyCodeForCommittedText(text)
        if (externalModifierFlags() != 0 && keyCode != null) {
            sendKeyEvent(InputEventType.KEY_DOWN, keyCode, modifierFlags = 0)
            sendKeyEvent(InputEventType.KEY_UP, keyCode, modifierFlags = 0)
            consumeExternalModifierIfNeeded(keyCode)
            return
        }

        sendTextInput(text)
        consumeExternalModifierIfNeeded(keyCode ?: 0)
    }

    private fun clickNormalized(normalized: Pair<Double, Double>, button: Int, clickCount: Int = 1) {
        sendMouseMove(normalized.first, normalized.second)
        sendNormalizedInputMessage(
            eventType = InputEventType.MOUSE_DOWN,
            normalizedX = normalized.first,
            normalizedY = normalized.second,
            button = button,
            clickCount = clickCount,
        )
        sendNormalizedInputMessage(
            eventType = InputEventType.MOUSE_UP,
            normalizedX = normalized.first,
            normalizedY = normalized.second,
            button = button,
            clickCount = clickCount,
        )
    }

    private fun nextLeftClickCount(upTimeUs: Long, rawX: Float, rawY: Float): Int {
        val isDoubleTap = lastLeftClickUpUs >= 0 &&
            upTimeUs - lastLeftClickUpUs in 0..doubleTapTimeoutUs &&
            hypot(rawX - lastLeftClickX, rawY - lastLeftClickY) <= doubleTapSlopPx
        lastLeftClickUpUs = upTimeUs
        lastLeftClickX = rawX
        lastLeftClickY = rawY
        return if (isDoubleTap) 2 else 1
    }

    private fun sendPrintableText(event: KeyEvent): Boolean {
        if (!isPrintableTextEvent(event)) return false
        if (externalModifierFlags() != 0) return false
        sendTextInput(String(Character.toChars(event.unicodeChar)))
        return true
    }

    private fun isPrintableTextEvent(event: KeyEvent): Boolean {
        if (event.isCtrlPressed || event.isMetaPressed || event.isAltPressed) return false
        return event.unicodeChar > 0 && event.keyCode !in nonTextKeyCodes
    }

    private fun consumeExternalModifierIfNeeded(keyCode: Int) {
        if (externalPendingModifierFlags == 0 || isModifierKey(keyCode)) return
        externalPendingModifierFlags = 0
        onExternalModifierKeyUsed?.invoke()
    }

    private fun externalModifierFlagsForKeyEvent(eventType: InputEventType, keyCode: Int): Int {
        if (isModifierKey(keyCode)) return externalModifierFlags()
        val oneShotFlags = when (eventType) {
            InputEventType.KEY_DOWN -> consumeExternalModifierForKeyDown(keyCode)
            InputEventType.KEY_UP -> releaseExternalModifierForKeyUp(keyCode)
            else -> 0
        }
        return externalLockedModifierFlags or oneShotFlags
    }

    private fun consumeExternalModifierForKeyDown(keyCode: Int): Int {
        if (externalOneShotKeyCode == keyCode) return externalOneShotModifierFlags
        if (externalOneShotKeyCode != null) return 0
        val pendingFlags = externalPendingModifierFlags
        if (pendingFlags == 0) return 0
        externalOneShotKeyCode = keyCode
        externalOneShotModifierFlags = pendingFlags
        externalPendingModifierFlags = 0
        onExternalModifierKeyUsed?.invoke()
        return pendingFlags
    }

    private fun releaseExternalModifierForKeyUp(keyCode: Int): Int {
        if (externalOneShotKeyCode != keyCode) return 0
        val oneShotFlags = externalOneShotModifierFlags
        externalOneShotKeyCode = null
        externalOneShotModifierFlags = 0
        return oneShotFlags
    }

    private fun externalModifierFlags(): Int = externalPendingModifierFlags or externalLockedModifierFlags

    private fun isModifierKey(keyCode: Int): Boolean = when (keyCode) {
        KeyEvent.KEYCODE_SHIFT_LEFT,
        KeyEvent.KEYCODE_SHIFT_RIGHT,
        KeyEvent.KEYCODE_CTRL_LEFT,
        KeyEvent.KEYCODE_CTRL_RIGHT,
        KeyEvent.KEYCODE_ALT_LEFT,
        KeyEvent.KEYCODE_ALT_RIGHT,
        KeyEvent.KEYCODE_META_LEFT,
        KeyEvent.KEYCODE_META_RIGHT -> true
        else -> false
    }

    fun openKeyboard() {
        post {
            keyboardInputRequested = true
            requestFocus()
            val inputMethodManager = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
            inputMethodManager?.restartInput(this)
            inputMethodManager?.showSoftInput(this, InputMethodManager.SHOW_IMPLICIT)
        }
    }

    fun hideKeyboard() {
        post {
            keyboardInputRequested = false
            val inputMethodManager = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
            inputMethodManager?.hideSoftInputFromWindow(windowToken, 0)
        }
    }

    private fun sendInputMessage(message: ControlMessage) {
        sendControlMessage(message)
    }

    private fun sendControlMessage(message: ControlMessage) {
        val activeClient = client ?: return
        runCatching { activeClient.sendControlMessage(message) }
            .onSuccess {
                if (HOT_PATH_LOGS) {
                    Log.i(TAG, "Input event sent type=${message.eventType} x=${message.x} y=${message.y} button=${message.button} clickCount=${message.clickCount} text=${message.text?.length ?: 0}")
                    message.timestampUs?.let { timestampUs ->
                        Log.d(LATENCY_TAG, "sent: $timestampUs")
                    }
                }
            }
            .onFailure { Log.w(TAG, "Failed to send input event", it) }
    }

    private fun normalize(rawX: Float, rawY: Float, updateVirtualPointer: Boolean = true): Pair<Double, Double> {
        val safeWidth = (if (renderedSurfaceWidthPx > 0f) renderedSurfaceWidthPx else width.toFloat()).coerceAtLeast(1f)
        val safeHeight = (if (renderedSurfaceHeightPx > 0f) renderedSurfaceHeightPx else height.toFloat()).coerceAtLeast(1f)
        val normalizedX = (rawX / safeWidth).coerceIn(0f, 1f).toDouble()
        val normalizedY = (rawY / safeHeight).coerceIn(0f, 1f).toDouble()
        if (updateVirtualPointer) {
            pointerX = normalizedX
            pointerY = normalizedY
            onPointerPositionChanged?.invoke(normalizedX, normalizedY)
        }
        return normalizedX to normalizedY
    }

    private fun viewportPointToNormalized(
        viewportX: Float,
        viewportY: Float,
        transform: RemoteSurfaceViewport,
    ): Pair<Double, Double> {
        val safeWidth = transform.renderedWidth.coerceAtLeast(1f)
        val safeHeight = transform.renderedHeight.coerceAtLeast(1f)
        val normalizedX = ((viewportX - transform.offsetX) / safeWidth).coerceIn(0f, 1f).toDouble()
        val normalizedY = ((viewportY - transform.offsetY) / safeHeight).coerceIn(0f, 1f).toDouble()
        return normalizedX to normalizedY
    }

    private fun touchViewportTransform(): RemoteSurfaceViewport =
        RemoteSurfaceViewport(
            offsetX = touchViewportOffsetX,
            offsetY = touchViewportOffsetY,
            renderedWidth = (if (renderedSurfaceWidthPx > 0f) renderedSurfaceWidthPx else width.toFloat()).coerceAtLeast(1f) * touchViewportScale,
            renderedHeight = (if (renderedSurfaceHeightPx > 0f) renderedSurfaceHeightPx else height.toFloat()).coerceAtLeast(1f) * touchViewportScale,
        )

    private fun viewportTouchX(rawX: Float): Float = touchViewportOffsetX + rawX * touchViewportScale

    private fun viewportTouchY(rawY: Float): Float = touchViewportOffsetY + rawY * touchViewportScale

    private fun viewportDelta(delta: Float): Float = delta * touchViewportScale

    private fun updatePointerByDelta(deltaX: Float, deltaY: Float) {
        val safeWidth = (remoteFrameWidthPx * pointerViewportScale).coerceAtLeast(1f)
        val safeHeight = (remoteFrameHeightPx * pointerViewportScale).coerceAtLeast(1f)
        pointerX = (pointerX + deltaX / safeWidth).coerceIn(0.0, 1.0)
        pointerY = (pointerY + deltaY / safeHeight).coerceIn(0.0, 1.0)
        onPointerPositionChanged?.invoke(pointerX, pointerY)
    }

    private fun modifierFlagsFor(event: KeyEvent, keyCode: Int, pressed: Boolean): Int {
        var flags = 0
        if (event.isShiftPressed) flags = flags or MODIFIER_SHIFT
        if (event.isCtrlPressed) flags = flags or MODIFIER_CTRL
        if (event.isAltPressed) flags = flags or MODIFIER_ALT
        if (event.isMetaPressed) flags = flags or MODIFIER_META

        val modifier = when (keyCode) {
            KeyEvent.KEYCODE_SHIFT_LEFT,
            KeyEvent.KEYCODE_SHIFT_RIGHT -> MODIFIER_SHIFT
            KeyEvent.KEYCODE_CTRL_LEFT,
            KeyEvent.KEYCODE_CTRL_RIGHT -> MODIFIER_CTRL
            KeyEvent.KEYCODE_ALT_LEFT,
            KeyEvent.KEYCODE_ALT_RIGHT -> MODIFIER_ALT
            KeyEvent.KEYCODE_META_LEFT,
            KeyEvent.KEYCODE_META_RIGHT -> MODIFIER_META
            else -> 0
        }

        return if (pressed) flags or modifier else flags and modifier.inv()
    }

    private fun mapKeyCode(keyCode: Int): Int = when (keyCode) {
        KeyEvent.KEYCODE_A,
        KeyEvent.KEYCODE_B,
        KeyEvent.KEYCODE_C,
        KeyEvent.KEYCODE_D,
        KeyEvent.KEYCODE_E,
        KeyEvent.KEYCODE_F,
        KeyEvent.KEYCODE_G,
        KeyEvent.KEYCODE_H,
        KeyEvent.KEYCODE_I,
        KeyEvent.KEYCODE_J,
        KeyEvent.KEYCODE_K,
        KeyEvent.KEYCODE_L,
        KeyEvent.KEYCODE_M,
        KeyEvent.KEYCODE_N,
        KeyEvent.KEYCODE_O,
        KeyEvent.KEYCODE_P,
        KeyEvent.KEYCODE_Q,
        KeyEvent.KEYCODE_R,
        KeyEvent.KEYCODE_S,
        KeyEvent.KEYCODE_T,
        KeyEvent.KEYCODE_U,
        KeyEvent.KEYCODE_V,
        KeyEvent.KEYCODE_W,
        KeyEvent.KEYCODE_X,
        KeyEvent.KEYCODE_Y,
        KeyEvent.KEYCODE_Z,
        KeyEvent.KEYCODE_0,
        KeyEvent.KEYCODE_1,
        KeyEvent.KEYCODE_2,
        KeyEvent.KEYCODE_3,
        KeyEvent.KEYCODE_4,
        KeyEvent.KEYCODE_5,
        KeyEvent.KEYCODE_6,
        KeyEvent.KEYCODE_7,
        KeyEvent.KEYCODE_8,
        KeyEvent.KEYCODE_9,
        KeyEvent.KEYCODE_ENTER,
        KeyEvent.KEYCODE_ESCAPE,
        KeyEvent.KEYCODE_DEL,
        KeyEvent.KEYCODE_FORWARD_DEL,
        KeyEvent.KEYCODE_TAB,
        KeyEvent.KEYCODE_SPACE,
        KeyEvent.KEYCODE_DPAD_LEFT,
        KeyEvent.KEYCODE_DPAD_RIGHT,
        KeyEvent.KEYCODE_DPAD_UP,
        KeyEvent.KEYCODE_DPAD_DOWN,
        KeyEvent.KEYCODE_MOVE_HOME,
        KeyEvent.KEYCODE_MOVE_END,
        KeyEvent.KEYCODE_PAGE_UP,
        KeyEvent.KEYCODE_PAGE_DOWN,
        KeyEvent.KEYCODE_MINUS,
        KeyEvent.KEYCODE_EQUALS,
        KeyEvent.KEYCODE_LEFT_BRACKET,
        KeyEvent.KEYCODE_RIGHT_BRACKET,
        KeyEvent.KEYCODE_BACKSLASH,
        KeyEvent.KEYCODE_SEMICOLON,
        KeyEvent.KEYCODE_APOSTROPHE,
        KeyEvent.KEYCODE_COMMA,
        KeyEvent.KEYCODE_PERIOD,
        KeyEvent.KEYCODE_SLASH,
        KeyEvent.KEYCODE_GRAVE,
        KeyEvent.KEYCODE_F1,
        KeyEvent.KEYCODE_F2,
        KeyEvent.KEYCODE_F3,
        KeyEvent.KEYCODE_F4,
        KeyEvent.KEYCODE_F5,
        KeyEvent.KEYCODE_F6,
        KeyEvent.KEYCODE_F7,
        KeyEvent.KEYCODE_F8,
        KeyEvent.KEYCODE_F9,
        KeyEvent.KEYCODE_F10,
        KeyEvent.KEYCODE_F11,
        KeyEvent.KEYCODE_F12 -> keyCode
        else -> keyCode
    }

    private fun keyCodeForCommittedText(text: String): Int? {
        if (text.length != 1) return null
        val ch = text[0]
        return when {
            ch in 'a'..'z' -> KeyEvent.KEYCODE_A + (ch - 'a')
            ch in 'A'..'Z' -> KeyEvent.KEYCODE_A + (ch - 'A')
            ch in '0'..'9' -> KeyEvent.KEYCODE_0 + (ch - '0')
            ch == ' ' -> KeyEvent.KEYCODE_SPACE
            ch == '-' -> KeyEvent.KEYCODE_MINUS
            ch == '=' -> KeyEvent.KEYCODE_EQUALS
            ch == '[' -> KeyEvent.KEYCODE_LEFT_BRACKET
            ch == ']' -> KeyEvent.KEYCODE_RIGHT_BRACKET
            ch == '\\' -> KeyEvent.KEYCODE_BACKSLASH
            ch == ';' -> KeyEvent.KEYCODE_SEMICOLON
            ch == '\'' -> KeyEvent.KEYCODE_APOSTROPHE
            ch == ',' -> KeyEvent.KEYCODE_COMMA
            ch == '.' -> KeyEvent.KEYCODE_PERIOD
            ch == '/' -> KeyEvent.KEYCODE_SLASH
            ch == '`' -> KeyEvent.KEYCODE_GRAVE
            else -> null
        }
    }

    private fun nowUs(): Long = System.nanoTime() / 1_000L

    /** Longest prefix of [prefixSource] that is also a suffix of [tail]. Used to
     * detect IME recompositions that reach back into already-committed text. */
    private fun longestSuffixPrefixOverlap(tail: String, prefixSource: String): Int {
        val max = minOf(tail.length, prefixSource.length)
        for (length in max downTo 1) {
            if (tail.regionMatches(tail.length - length, prefixSource, 0, length)) return length
        }
        return 0
    }

    companion object {
        private const val TAG = "RemoteSurfaceView"
        private const val LATENCY_TAG = "BeamLinkLatency"
        /** Cap on the mirrored remote-text tail kept for IME recomposition diffs. */
        private const val MIRRORED_TAIL_LIMIT = 64
        /** Per-event/per-frame logs run thousands of times per second; the
         * string interpolation alone is measurable CPU in release builds. */
        private val HOT_PATH_LOGS = BuildConfig.DEBUG
        private const val LEFT_BUTTON = 0
        private const val RIGHT_BUTTON = 1
        private const val MODIFIER_SHIFT = 1 shl 0
        private const val MODIFIER_CTRL = 1 shl 1
        private const val MODIFIER_ALT = 1 shl 2
        private const val MODIFIER_META = 1 shl 3
        private const val KEYFRAME_REQUEST_INTERVAL_MS = 1_000L
        private const val LONG_PRESS_TIMEOUT_US = 450_000L
        private const val SCROLL_THROTTLE_US = 16_000L
        /** Scroll units emitted per dp of jog travel. Tune for feel. */
        private const val SCROLL_JOG_GAIN = 2f
        private const val PINCH_DISTANCE_EPSILON_PX = 0.01f
        private const val MIN_PINCH_ZOOM_STEP = 0.92f
        private const val MAX_PINCH_ZOOM_STEP = 1.08f
        private val nonTextKeyCodes = setOf(
            KeyEvent.KEYCODE_ENTER,
            KeyEvent.KEYCODE_ESCAPE,
            KeyEvent.KEYCODE_DEL,
            KeyEvent.KEYCODE_FORWARD_DEL,
            KeyEvent.KEYCODE_TAB,
            KeyEvent.KEYCODE_DPAD_LEFT,
            KeyEvent.KEYCODE_DPAD_RIGHT,
            KeyEvent.KEYCODE_DPAD_UP,
            KeyEvent.KEYCODE_DPAD_DOWN,
            KeyEvent.KEYCODE_MOVE_HOME,
            KeyEvent.KEYCODE_MOVE_END,
            KeyEvent.KEYCODE_PAGE_UP,
            KeyEvent.KEYCODE_PAGE_DOWN,
        )
    }
}

private fun MediaFormat.describeVideoFormat(): String = buildString {
    append(getString(MediaFormat.KEY_MIME))
    if (containsKey(MediaFormat.KEY_WIDTH) && containsKey(MediaFormat.KEY_HEIGHT)) {
        append(' ')
        append(getInteger(MediaFormat.KEY_WIDTH))
        append('x')
        append(getInteger(MediaFormat.KEY_HEIGHT))
    }
}
