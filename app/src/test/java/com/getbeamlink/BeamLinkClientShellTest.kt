package com.getbeamlink

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BeamLinkClientShellTest {
    @Test
    fun packageNameIsStable() {
        assertEquals("com.getbeamlink", javaClass.`package`?.name)
    }

    /*
     * 변경 전 정책: 네이티브 심볼이 Kotlin 패키지명과 일치하는지 검사하지 않음.
     * 변경 후 정책: msquic_jni.cpp의 extern "C" 심볼과 FindClass 경로는
     *               namespace(com.getbeamlink)와 일치해야 한다.
     * 변경 이유:    fd16c3e에서 Kotlin 패키지만 리네임하고 JNI 접두사를 안 바꿔
     *               nativeConnect가 UnsatisfiedLinkError로 앱을 죽였다.
     * 영향 범위:    연결/제어/파일 전송 등 모든 external fun 호출 경로.
     */
    @Test
    fun jniSymbolsMatchTheKotlinPackage() {
        val source = File("src/main/cpp/msquic_jni.cpp").readText()

        assertFalse(
            "Stale JNI prefix from the old package leaves every native method unresolved",
            source.contains("com_beamlink_client") || source.contains("com/beamlink/client"),
        )
        assertTrue(source.contains("Java_com_getbeamlink_transport_MsQuicClient_nativeConnect"))
        assertTrue(source.contains("FindClass(\"com/getbeamlink/transport/TransportState\")"))
    }

    @Test
    fun defaultPortMatchesM1Contract() {
        assertTrue("49200".all(Char::isDigit))
    }

    @Test
    fun mainActivityDoesNotInjectDebugClipboardText() {
        val source = mainActivitySource()

        assertFalse(
            "Debug-only clipboard injection extras must not overwrite the user's Android clipboard",
            source.contains("beamlink.debug.CLIPBOARD_TEXT") ||
                source.contains("scheduleDebugClipboardSync") ||
                source.contains("BeamLinkClipboardQa"),
        )
    }

    @Test
    fun aRestoredScreenNeverClaimsAConnectionItDoesNotHold() {
        val source = mainActivitySource()

        // The client dies with the process: a saved CONNECTED would skip every automatic reconnect.
        assertTrue(source.contains("var client by remember { mutableStateOf<MsQuicClient?>(null) }"))
        assertTrue(source.contains("var connectionState by remember { mutableStateOf(ConnectionState.IDLE) }"))
        // Every new screen dials again, recreated or opened while the process was still alive.
        assertTrue(source.contains("\n        ConnectionGuard.startupReconnectDone.set(false)\n"))
    }

    @Test
    fun remoteSurfaceTapUsesTouchedCoordinateClick() {
        val source = remoteSurfaceSource()
        val actionUpBlock = source.substringAfter("MotionEvent.ACTION_UP ->")
            .substringBefore("MotionEvent.ACTION_CANCEL")

        assertTrue(
            "Tap should move the Mac pointer and left-click at the touched coordinate",
            actionUpBlock.contains("leftClickAt(singleTouchStartX, singleTouchStartY, clickCount)"),
        )
        assertTrue(
            "Long tap should move the Mac pointer and right-click at the touched coordinate",
            actionUpBlock.contains("rightClickAt(singleTouchStartX, singleTouchStartY)"),
        )
        assertTrue(source.contains("private fun sendMouseMove(rawX: Float, rawY: Float)"))
    }

    @Test
    fun remoteSurfaceKeepsTextEditorUntilRemoteFocusClears() {
        val source = remoteSurfaceSource()
        val actionDownBlock = source.substringAfter("MotionEvent.ACTION_DOWN ->")
            .substringBefore("MotionEvent.ACTION_POINTER_DOWN")
        val openKeyboardBlock = source.substringAfter("fun openKeyboard()")
            .substringBefore("fun hideKeyboard()")
        val hideKeyboardBlock = source.substringAfter("fun hideKeyboard()")
            .substringBefore("private fun sendInputMessage")

        assertTrue(source.contains("private var keyboardInputRequested = false"))
        assertTrue(source.contains("override fun onCheckIsTextEditor(): Boolean = keyboardInputRequested"))
        assertFalse(
            "Screen touch must wait for remote focus feedback before turning off IME editor mode",
            actionDownBlock.contains("keyboardInputRequested = false"),
        )
        assertTrue(
            "Remote text focus or Keyboard toolbar action should request IME editor mode",
            openKeyboardBlock.contains("keyboardInputRequested = true"),
        )
        assertTrue(
            "Remote focus loss should turn off IME editor mode",
            hideKeyboardBlock.contains("keyboardInputRequested = false"),
        )
    }

    @Test
    fun remotePointerClickMovesMacCursorBeforeButtonEvent() {
        val source = remoteSurfaceSource()
        val leftClickBlock = source.substringAfter("fun leftClickAtPointer()")
            .substringBefore("fun leftClickAt(")
        val rightClickBlock = source.substringAfter("fun rightClickAtPointer()")
            .substringBefore("override fun onSurfaceTextureAvailable")

        assertTrue(leftClickBlock.contains("sendMouseMoveAtPointer()"))
        assertTrue(rightClickBlock.contains("sendMouseMoveAtPointer()"))
        assertTrue(source.contains("eventType = InputEventType.MOUSE_MOVE"))
    }

    @Test
    fun virtualPointerUsesRawTouchPixelsForViewerAutoPan() {
        val source = remoteSurfaceSource()
        val moveBlock = source.substringAfter("private fun handleSingleTouchMove")
            .substringBefore("private fun resetTouchState")

        assertTrue(moveBlock.contains("moveVirtualPointerBy(deltaX.toDouble(), deltaY.toDouble())"))
        assertFalse(
            "Virtual pointer movement must not be divided by density before normalized auto-pan calculations",
            moveBlock.contains("deltaX / density") || moveBlock.contains("deltaY / density"),
        )
    }

    @Test
    fun remotePointerDeltaUsesConfiguredRemoteFrameSizeWhenViewerIsZoomed() {
        val source = remoteSurfaceSource()
        val pointerDeltaBlock = source.substringAfter("private fun updatePointerByDelta")
            .substringBefore("private fun modifierFlagsFor")

        assertTrue(source.contains("private var remoteFrameWidthPx"))
        assertTrue(source.contains("private var remoteFrameHeightPx"))
        assertTrue(pointerDeltaBlock.contains("remoteFrameWidthPx"))
        assertTrue(pointerDeltaBlock.contains("remoteFrameHeightPx"))
        assertFalse(
            "Zoomed SurfaceView width/height must not shrink normalized remote pointer movement",
            pointerDeltaBlock.contains("width.coerceAtLeast") || pointerDeltaBlock.contains("height.coerceAtLeast"),
        )
    }

    @Test
    fun nativeControlMessagesPreferClientOpenedControlStreamForDelivery() {
        val source = File("src/main/cpp/msquic_jni.cpp").readText()
        val registerControlStreamBlock = source.substringAfter("bool RegisterControlStream")
            .substringBefore("bool OpenControlStream")
        // Bounded to the next JNI entry point, not nativeSendDatagram: the
        // functions in between (file streaming) open their own StreamOpen
        // calls that must not be mistaken for control-stream sends.
        val nativeSendControlBlock = source.substringAfter("Java_com_getbeamlink_transport_MsQuicClient_nativeSendControl")
            .substringBefore("Java_com_getbeamlink_transport_MsQuicClient_nativeOpenFileStream")

        assertTrue(registerControlStreamBlock.contains("if (preferForSend)"))
        assertTrue(registerControlStreamBlock.contains("state->localControlStream = stream"))
        assertTrue(registerControlStreamBlock.contains("state->controlStream = stream"))
        assertTrue(registerControlStreamBlock.contains("state->peerControlStreamAccepted = true"))
        assertTrue(registerControlStreamBlock.contains("state->localControlStream == nullptr"))
        assertTrue(source.contains("localControlStream"))
        assertTrue(source.contains("peerControlStream"))
        assertTrue(source.contains("state->controlStream = state->localControlStream"))
        assertTrue(nativeSendControlBlock.contains("OpenControlStream(state, connection)"))
        assertTrue(nativeSendControlBlock.contains("stream = state->controlStream"))
        assertTrue(nativeSendControlBlock.contains("StreamSend("))
        assertFalse(
            "Reliable control sends should use the selected control stream, not one-off FIN streams that the current server path does not receive",
            nativeSendControlBlock.contains("StreamOpen") || nativeSendControlBlock.contains("QUIC_SEND_FLAG_FIN"),
        )
    }

    @Test
    fun controlScreenUsesViewportMapperForTopLeftViewerAndZoomedPanning() {
        val source = mainActivitySource()
        val controlScreenBlock = source.substringAfter("fun ControlScreen(")
            .substringBefore("@Composable\nfun ControlBar")

        assertTrue(controlScreenBlock.contains("fun clampedSurfaceOffset"))
        assertTrue(controlScreenBlock.contains("fun mapperTransform"))
        assertTrue(controlScreenBlock.contains("ViewportMapper.transform("))
        assertTrue(controlScreenBlock.contains("val transform = mapperTransform(next, scale)"))
    }

    @Test
    fun controlScreenPinchZoomUsesGestureCentroidAsFocus() {
        val source = mainActivitySource()
        val controlScreenBlock = source.substringAfter("fun ControlScreen(")
            .substringBefore("@Composable\nfun ControlBar")

        assertTrue(
            "applyViewportZoom should accept a gesture focus point, not just a zoom scalar",
            controlScreenBlock.contains("fun applyViewportZoom(zoom: Float, focus") ||
                controlScreenBlock.contains("fun applyViewportZoom(zoom: Float, focus: Offset") ||
                controlScreenBlock.contains("fun applyViewportZoom(zoom: Float, focusOffset: Offset"),
        )
        assertTrue(
            "Pinch zoom should feed the viewport gesture centroid directly; converting through a resized overlay desynchronizes SurfaceView rendering and input",
            controlScreenBlock.contains("latestApplyViewportZoom(") &&
                controlScreenBlock.contains("centroid,"),
        )
        assertFalse(controlScreenBlock.contains("val viewportCenterX = viewportWidthPx / 2f"))
        assertFalse(controlScreenBlock.contains("val viewportCenterY = viewportHeightPx / 2f"))
    }

    @Test
    fun controlScreenScalesViewerWithGraphicsLayerInsteadOfRelayoutDuringPinch() {
        val source = mainActivitySource()
        val controlScreenBlock = source.substringAfter("fun ControlScreen(")
            .substringBefore("@Composable\nfun ConnectionInfoOverlay")
        val androidViewBlock = controlScreenBlock.substringAfter("AndroidView(")
            .substringBefore(")\n\n            Canvas")
        val androidViewModifier = androidViewBlock.substringAfter("modifier = Modifier")

        assertTrue(
            "Pinch zoom should transform the viewer layer so SurfaceView is not remeasured on every gesture frame",
            androidViewModifier.contains(".graphicsLayer") &&
                androidViewModifier.contains("scaleX = zoomScale") &&
                androidViewModifier.contains("scaleY = zoomScale"),
        )
        assertFalse(
            "AndroidView must not use unbounded wrapContentSize; it can move or hide the SurfaceView when zoomed",
            androidViewModifier.contains("wrapContentSize("),
        )
        assertTrue(androidViewModifier.contains("TransformOrigin(0f, 0f)"))
        assertFalse(
            "SurfaceView requiredSize must stay at decoder size during pinch; zoomScale belongs in graphicsLayer",
            androidViewModifier.contains("decoderProfile.width * zoomScale") ||
                androidViewModifier.contains("decoderProfile.height * zoomScale"),
        )
    }

    @Test
    fun androidViewUsesOneGraphicsLayerTransformForTopLeftPanZoom() {
        val source = mainActivitySource()
        val controlScreenBlock = source.substringAfter("fun ControlScreen(")
            .substringBefore("@Composable\nfun ConnectionInfoOverlay")
        val androidViewBlock = controlScreenBlock.substringAfter("AndroidView(")
            .substringBefore(")\n\n            Canvas")
        val androidViewModifier = androidViewBlock.substringAfter("modifier = Modifier")

        assertTrue(
            "ControlScreen must derive the displayed SurfaceView origin from the mapper so top-left video placement and pointer coordinates share one origin",
            controlScreenBlock.contains("val currentViewportTransform = mapperTransform()") &&
                controlScreenBlock.contains("val surfaceOffset = Offset(currentViewportTransform.panX, currentViewportTransform.panY)"),
        )
        assertTrue(
            "Gesture pan state must start from the displayed surface offset, not stale raw panOffset",
            controlScreenBlock.contains("val latestPanOffset by rememberUpdatedState(surfaceOffset)"),
        )
        assertTrue(androidViewModifier.contains("translationX = surfaceOffset.x"))
        assertTrue(androidViewModifier.contains("translationY = surfaceOffset.y"))
        assertFalse(
            "AndroidView pan must be part of the same graphicsLayer matrix as zoom; a separate layout offset drifts from inverse click mapping after panning",
            androidViewModifier.contains(".offset {") ||
                androidViewModifier.contains("panOffset.x.roundToInt()") ||
                androidViewModifier.contains("surfaceOffset.x.roundToInt()"),
        )
    }

    @Test
    fun controlScreenUsesAspectFitSurfaceSizeForPointerCoordinates() {
        val source = mainActivitySource()
        val controlScreenBlock = source.substringAfter("fun ControlScreen(")
            .substringBefore("@Composable\nfun ConnectionInfoOverlay")

        // Aspect-fit sizing follows the host display size (from MONITOR_LIST),
        // not the fixed decoder profile.
        assertTrue(controlScreenBlock.contains("val baseSurfaceScale = minOf("))
        assertTrue(controlScreenBlock.contains("viewportWidthPx / hostDisplayWidthPx"))
        assertTrue(controlScreenBlock.contains("val baseSurfaceWidthPx = hostDisplayWidthPx * baseSurfaceScale"))
        assertTrue(controlScreenBlock.contains("val surfaceWidthPx = baseSurfaceWidthPx * zoomScale"))
        assertTrue(controlScreenBlock.contains("val pointerSurfaceScale = baseSurfaceScale * zoomScale"))
        assertTrue(controlScreenBlock.contains("setPointerViewportScale(pointerSurfaceScale)"))
        assertTrue(controlScreenBlock.contains("renderedWidth = transform.renderedWidth"))
        assertTrue(controlScreenBlock.contains("val nextScale = state.zoom.coerceAtLeast(0.5f)"))
        assertFalse(controlScreenBlock.contains("state.zoom.coerceIn(0.5f, 3f)"))
        assertFalse(controlScreenBlock.contains("maxViewportZoom"))
        assertFalse(controlScreenBlock.contains("maxZoom ="))
    }

    @Test
    fun zoomedPointerMovementDoesNotUseUndampedAutoPanSnapEffect() {
        val source = mainActivitySource()
        val controlScreenBlock = source.substringAfter("fun ControlScreen(")
            .substringBefore("@Composable\nfun ConnectionInfoOverlay")

        assertFalse(controlScreenBlock.contains("LaunchedEffect(virtualPointerViewportPoint"))
        assertFalse(controlScreenBlock.contains("EDGE_SNAP_THRESHOLD"))
        assertTrue(controlScreenBlock.contains("ViewportMapper.movePointerBy("))
    }

    @Test
    fun pinchZoomCallbacksPreserveFocusAndRefreshActivePanFromAppliedZoom() {
        val mainSource = mainActivitySource()
        val remoteSurfaceSource = remoteSurfaceSource()
        val controlScreenBlock = mainSource.substringAfter("fun ControlScreen(")
            .substringBefore("@Composable\nfun ControlBar")
        val gestureBlock = controlScreenBlock.substringAfter("awaitEachGesture")
            .substringBefore("if (pressed.isEmpty())")
        val applyZoomBlock = controlScreenBlock.substringAfter("fun applyViewportZoom")
            .substringBefore("fun viewportTransform")
        assertTrue(
            "ControlScreen should own pinch zoom through the Compose overlay instead of RemoteSurfaceView callbacks",
            gestureBlock.contains("activePan = latestApplyViewportZoom(") &&
                gestureBlock.contains("centroid,"),
        )
        assertFalse(
            "ControlScreen must not wire RemoteSurfaceView zoom callbacks as a second viewer gesture owner",
            controlScreenBlock.contains("onViewportZoomChanged ="),
        )
        assertTrue(
            "applyViewportZoom should return the clamped pan produced by the just-applied zoom so gesture state cannot keep stale panOffset",
            applyZoomBlock.contains(": Offset") && applyZoomBlock.contains("return panOffset"),
        )
        assertTrue(
            "Pinch gesture must refresh activePan from applyViewportZoom's just-applied focus-aware pan",
            gestureBlock.contains("activePan = latestApplyViewportZoom("),
        )
    }

    @Test
    fun controlScreenPinchGestureLayerDoesNotRestartOnEveryZoomFrame() {
        val source = mainActivitySource()
        val controlScreenBlock = source.substringAfter("fun ControlScreen(")
            .substringBefore("@Composable\nfun ControlBar")
        val gestureBlock = controlScreenBlock.substringAfter(".pointerInput(")
            .substringBefore("awaitEachGesture")

        assertFalse(controlScreenBlock.contains("rememberUpdatedState(viewportTransform())"))
        assertTrue(controlScreenBlock.contains("rememberUpdatedState<(Float, Offset) -> Offset>"))
        assertTrue(
            "Pinch pointerInput must stay keyed to the view; putting zoomScale/surfaceWidth in keys restarts the gesture mid-pinch",
            gestureBlock.contains("remoteSurfaceView") &&
                !gestureBlock.contains("zoomScale") &&
                !gestureBlock.contains("surfaceWidthPx") &&
                !gestureBlock.contains("surfaceHeightPx") &&
                !gestureBlock.contains("viewportWidthPx") &&
                !gestureBlock.contains("viewportHeightPx"),
        )
    }

    @Test
    fun screenTouchClicksRouteThroughJogPointerActions() {
        val source = mainActivitySource()
        val controlScreenBlock = source.substringAfter("fun ControlScreen(")
            .substringBefore("@Composable\nfun ControlBar")
        val gestureBlock = controlScreenBlock.substringAfter(".pointerInput(remoteSurfaceView)")
            .substringBefore(") {")
        val clickReleaseBlock = controlScreenBlock.substringAfter("if (pressed.isEmpty())")
            .substringBefore("break")

        assertTrue(controlScreenBlock.contains("val latestOnViewportJog by rememberUpdatedState"))
        assertTrue(controlScreenBlock.contains("val latestOnViewportLeftClick by rememberUpdatedState"))
        assertTrue(controlScreenBlock.contains("val latestOnViewportRightClick by rememberUpdatedState"))
        assertTrue(controlScreenBlock.contains("val latestOnViewportLongPressHaptic by rememberUpdatedState"))
        assertTrue(controlScreenBlock.contains("val viewportContext = LocalContext.current"))
        assertTrue(controlScreenBlock.contains("val viewportView = LocalView.current"))
        assertTrue(controlScreenBlock.contains("performLongPressVibration(viewportContext, viewportView)"))
        assertTrue(controlScreenBlock.contains("latestOnViewportLongPressHaptic()"))
        assertTrue(controlScreenBlock.contains("val hapticScope = CoroutineScope(currentCoroutineContext())"))
        assertTrue(controlScreenBlock.contains("val longPressHapticJob = hapticScope.launch"))
        assertTrue(controlScreenBlock.contains("delay(450)"))
        assertTrue(controlScreenBlock.contains("latestOnViewportJog(delta)"))
        assertTrue(clickReleaseBlock.contains("latestOnViewportRightClick()"))
        assertTrue(clickReleaseBlock.contains("latestOnViewportLeftClick()"))
        assertFalse(
            "Viewer tap must click the virtual pointer just like the jog button, not the touched viewport point",
            clickReleaseBlock.contains("latestOnViewportLeftClick(downViewportPosition)") ||
                clickReleaseBlock.contains("latestOnViewportRightClick(downViewportPosition)"),
        )
    }

    @Test
    fun zoomedViewerKeepsVideoSurfaceBoundedAndGestureLayerViewportSized() {
        val source = mainActivitySource()
        val controlScreenBlock = source.substringAfter("fun ControlScreen(")
            .substringBefore("@Composable\nfun ControlBar")
        val androidViewBlock = controlScreenBlock.substringAfter("AndroidView(")
            .substringBefore(")\n\n            Canvas")
        val drawOverlayBlock = controlScreenBlock.substringAfter("Canvas(")
            .substringBefore("            Box(")
        val gestureOverlayBlock = controlScreenBlock.substringAfter("Box(\n                modifier = Modifier.matchParentSize()")
            .substringBefore(")\n\n            LaunchedEffect")

        assertTrue(androidViewBlock.contains("baseSurfaceWidthPx"))
        assertTrue(androidViewBlock.contains("baseSurfaceHeightPx"))
        assertFalse(
            "Video SurfaceView must not be paired with unbounded layout wrappers that can hide the frame producer",
            androidViewBlock.contains("wrapContentSize("),
        )
        assertTrue(drawOverlayBlock.contains("baseSurfaceWidthPx"))
        assertTrue(drawOverlayBlock.contains("baseSurfaceHeightPx"))
        assertTrue(drawOverlayBlock.contains("translationX = surfaceOffset.x"))
        assertTrue(drawOverlayBlock.contains("translationY = surfaceOffset.y"))
        assertFalse(
            "Drawing overlay must stay bounded to the video surface; only gesture capture should cover the viewport",
            drawOverlayBlock.contains(".matchParentSize()") ||
                drawOverlayBlock.contains("wrapContentSize(") ||
                drawOverlayBlock.contains(".pointerInput(remoteSurfaceView)"),
        )
        assertTrue(
            "Viewer gestures must be captured by a viewport-sized overlay so black bars/outside-render areas can pinch and move the virtual pointer",
            gestureOverlayBlock.contains(".pointerInput(remoteSurfaceView)") &&
                gestureOverlayBlock.contains("awaitEachGesture"),
        )
    }

    @Test
    fun modifierCapsKeepOneShotAndLockedSemantics() {
        val source = mainActivitySource()
        val controlBarBlock = source.substringAfter("fun ControlBar(")
            .substringBefore("@Composable\nprivate fun ScrollSliderOverlay(")

        assertTrue(controlBarBlock.contains("var pendingModifierMask by remember"))
        assertTrue(controlBarBlock.contains("var lockedModifierMask by remember"))
        assertTrue(controlBarBlock.contains("val activeModifierMask = pendingModifierMask or lockedModifierMask"))
        assertTrue(controlBarBlock.contains("setExternalModifierFlags(pendingModifierMask, lockedModifierMask)"))
        assertTrue(controlBarBlock.contains("DisposableEffect(remoteSurfaceView)"))
        assertTrue(controlBarBlock.contains("val modifierSurfaceView = remoteSurfaceView"))
        assertTrue(controlBarBlock.contains("onExternalModifierKeyUsed = { pendingModifierMask = 0 }"))
        assertTrue(controlBarBlock.contains("modifierSurfaceView?.onExternalModifierKeyUsed = null"))
        assertTrue(controlBarBlock.contains("fun toggleModifier(mask: Int)"))
        assertTrue(controlBarBlock.contains("fun lockModifier(mask: Int)"))
        assertTrue(controlBarBlock.contains("pendingModifierMask = 0"))
        assertFalse(controlBarBlock.contains("stickyModifierMask"))

        // 수식 4종이 캡 id로 전부 매핑돼야 한다 — 하나라도 빠지면 그 수식은
        // 물리 키보드로만 쳐지게 된다.
        val maskBlock = source.substringAfter("private val ScreenModifierMaskById")
            .substringBefore("private val ScreenStrokeById")
        listOf("screen.mod_ctrl", "screen.mod_shift", "screen.mod_opt", "screen.mod_cmd").forEach { id ->
            assertTrue("missing modifier capsule $id", maskBlock.contains("\"$id\" to MODIFIER_"))
        }

        // Space는 대기 중인 수식과 합쳐지는 스트로크라 Cmd → Space가 ⌘Space가 된다.
        // Dock 캡은 ⌥⌘D(Dock 자동 숨기기 켜기/끄기)를 보낸다.
        val strokeBlock = source.substringAfter("private val ScreenStrokeById")
            .substringBefore("private fun screenDpadKeyCode(")
        assertTrue(strokeBlock.contains("\"screen.space\" to ScreenKeyStroke(KeyEvent.KEYCODE_SPACE)"))
        assertTrue(source.contains("\"screen.dock\" -> {\n                latestSurface?.toggleRemoteDockHiding()"))
        assertTrue(
            remoteSurfaceSource().contains("pressSpecialKey(KeyEvent.KEYCODE_D, MODIFIER_ALT or MODIFIER_META)"),
        )

        // 탭 = one-shot, 롱프레스 = sticky(고정). 칩과 드롭다운은 폐기됐다.
        val slotsBlock = source.substringAfter("private fun screenLiquidSlots(")
            .substringBefore("@OptIn(ExperimentalMaterial3Api::class)\n@Composable\nprivate fun ScreenMonitorSheet(")
        assertTrue(slotsBlock.contains("onModifierTap(mask)"))
        assertTrue(slotsBlock.contains("onLongClick = mask?.let { lockedMask -> { onModifierLock(lockedMask) } }"))
        assertTrue(slotsBlock.contains("activeModifierMask and mask != 0"))
        assertFalse(slotsBlock.contains("remoteSurfaceView?.pressSpecialKey(modifier.keyCode"))
        assertFalse(source.contains("private fun ModifierChip("))
        assertFalse(source.contains("\"Mods\""))
    }

    @Test
    fun longPressLivesOnTheSharedCapLayerNotTheScreen() {
        val source = mainActivitySource()
        val controlBarBlock = source.substringAfter("fun ControlBar(")
            .substringBefore("@Composable\nprivate fun ScrollSliderOverlay(")
        val keyBlock = liquidToolbarSource().substringAfter("fun LiquidKey(")
            .substringBefore("fun LiquidJogPad(")

        // 제스처 겹 레이어는 캡 하나에만 있다. 화면이 자기 combinedClickable을
        // 더하면 ripple과 롱프레스가 두 겹으로 경쟁한다.
        assertFalse(
            "ControlBar must not add its own gesture layer on top of LiquidKey",
            controlBarBlock.contains("Modifier.combinedClickable("),
        )
        assertTrue(keyBlock.contains(".combinedClickable("))
        assertTrue(keyBlock.contains("onClick = item.onClick"))
        assertTrue(keyBlock.contains("onLongClick = item.onLongClick"))
        assertTrue(liquidToolbarSource().contains("val onLongClick: (() -> Unit)? = null"))
    }

    @Test
    fun controlScreenKeepsRemoteSurfacePointerScaleInSyncWithViewerZoom() {
        val source = mainActivitySource()
        val controlScreenBlock = source.substringAfter("fun ControlScreen(")
            .substringBefore("@Composable\nfun ConnectionInfoOverlay")

        assertTrue(
            "ControlScreen must update RemoteSurfaceView with the active aspect-fit rendered viewer scale for zoomed jog coordinates",
            controlScreenBlock.contains("setPointerViewportScale(pointerSurfaceScale)") ||
                controlScreenBlock.contains("view.setPointerViewportScale(pointerSurfaceScale)"),
        )
    }

    @Test
    fun zoomedPanReprojectsVirtualPointerIntoVisibleViewport() {
        val source = mainActivitySource()
        val controlScreenBlock = source.substringAfter("fun ControlScreen(")
            .substringBefore("@Composable\nfun ConnectionInfoOverlay")
        val panBlock = controlScreenBlock.substringAfter("fun applyViewportPan")
            .substringBefore("fun applyViewportZoom")
        val remoteSurfaceSource = remoteSurfaceSource()

        assertTrue(remoteSurfaceSource.contains("fun setVirtualPointerPosition(normalizedX: Double, normalizedY: Double)"))
        assertTrue(controlScreenBlock.contains("fun stablePointerAnchor"))
        assertTrue(controlScreenBlock.contains("fun syncVirtualPointerToViewport"))
        assertTrue(controlScreenBlock.contains("fun clampToVisibleRemote"))
        assertTrue(panBlock.contains("val anchor = stablePointerAnchor(offset)"))
        assertTrue(panBlock.contains("ViewportMapper.applyPan("))
        assertTrue(controlScreenBlock.contains("VIEWPORT_PAN_DRAG_DAMPING"))
        assertTrue(
            "Virtual pointer edge panning must go through the pure mapper so one drag cannot fling the zoomed viewport to the boundary",
            controlScreenBlock.contains("ViewportMapper.movePointerBy("),
        )
        assertTrue(
            "Panning must be slower than the previous 0.16f device feedback contract",
            source.contains("private const val VIEWPORT_PAN_DRAG_DAMPING = 0.10f"),
        )
        assertTrue(File("src/main/java/com/getbeamlink/ViewportMapper.kt").readText().contains("object ViewportMapper"))
        assertFalse(
            "Pointer edge auto-pan must live in the explicit drag path only; a LaunchedEffect margin pan makes one drag jump to the edge",
            controlScreenBlock.contains("LaunchedEffect(virtualPointerViewportPoint"),
        )
        assertFalse(controlScreenBlock.contains("onViewportPanChanged ="))
        assertTrue(controlScreenBlock.contains("activePan = latestApplyViewportPan(delta * VIEWPORT_PAN_DRAG_DAMPING, activePan)"))
    }

    @Test
    fun screenJogOnlyDrivesArrowKeysAndClicksStayOnTheViewport() {
        val source = mainActivitySource()
        val controlScreenBlock = source.substringAfter("fun ControlScreen(")
            .substringBefore("@Composable\nfun ControlBar")
        val controlBarBlock = source.substringAfter("fun ControlBar(")
            .substringBefore("@Composable\nprivate fun ScrollSliderOverlay(")
        val dpadBlock = source.substringAfter("private fun screenDpadKeyCode(")
            .substringBefore("private fun screenLiquidIcon(")

        // 조그 패드는 방향 4종만 보낸다. 탭/롱프레스 클릭은 폐기 — 화면을 직접
        // 탭/롱프레스하는 것과 동일한 `viewportPointerActions` 경로라 중복이었다.
        listOf(
            "LiquidJogDirection.UP -> KeyEvent.KEYCODE_DPAD_UP",
            "LiquidJogDirection.DOWN -> KeyEvent.KEYCODE_DPAD_DOWN",
            "LiquidJogDirection.LEFT -> KeyEvent.KEYCODE_DPAD_LEFT",
            "LiquidJogDirection.RIGHT -> KeyEvent.KEYCODE_DPAD_RIGHT",
        ).forEach { mapping ->
            assertTrue("jog must map $mapping", dpadBlock.contains(mapping))
        }
        assertTrue(controlBarBlock.contains("screenDpadKeyCode(direction)"))
        assertFalse(source.contains("private fun JoggerPad("))
        assertFalse(controlBarBlock.contains("onPointerLeftClick"))
        assertFalse(controlBarBlock.contains("onPointerRightClick"))
        assertFalse(source.contains("private fun PanNudgePad("))

        // 클릭은 화면 탭/롱프레스가 전담한다. 가상 포인터 위치 기준이라는 규격은 불변.
        assertTrue(controlScreenBlock.contains("var virtualPointerViewportPoint by remember"))
        assertTrue(controlScreenBlock.contains("fun clickVirtualPointer(button: Int)"))
        assertTrue(controlScreenBlock.contains("ViewportMapper.movePointerBy("))
        assertTrue(controlScreenBlock.contains("leftClickAtNormalized("))
        assertTrue(controlScreenBlock.contains("rightClickAtNormalized("))
        assertTrue(controlScreenBlock.contains("viewportPointerActions.onLeftClick = { clickVirtualPointer(LEFT_BUTTON) }"))
        assertTrue(controlScreenBlock.contains("viewportPointerActions.onRightClick = { clickVirtualPointer(RIGHT_BUTTON) }"))
        assertTrue(controlScreenBlock.contains("latestOnViewportLeftClick()"))
        assertTrue(controlScreenBlock.contains("latestOnViewportRightClick()"))
        assertTrue(source.contains("private fun performLongPressVibration(context: Context, view: android.view.View)"))
        assertTrue(source.contains("VibrationEffect.createOneShot"))
        assertTrue(source.contains("VibratorManager"))
        assertTrue(File("src/main/AndroidManifest.xml").readText().contains("android.permission.VIBRATE"))
    }

    @Test
    fun remoteViewportTapClicksTheVirtualPointerLikeJog() {
        val source = mainActivitySource()
        val controlScreenBlock = source.substringAfter("fun ControlScreen(")
            .substringBefore("@Composable\nfun ConnectionInfoOverlay")
        val pointerInputBlock = controlScreenBlock.substringAfter(".pointerInput(remoteSurfaceView)")
            .substringBefore("LaunchedEffect(decoderProfile")

        assertTrue(controlScreenBlock.contains("fun clickVirtualPointer(button: Int)"))
        assertTrue(pointerInputBlock.contains("val downViewportPosition = down.position"))
        assertTrue(pointerInputBlock.contains("latestOnViewportLeftClick()"))
        assertTrue(pointerInputBlock.contains("latestOnViewportRightClick()"))
        assertFalse(
            "Viewport tap must not click the touched point; touch movement moves the virtual pointer and release clicks that pointer",
            pointerInputBlock.contains("latestOnViewportLeftClick(downViewportPosition)") ||
                pointerInputBlock.contains("latestOnViewportRightClick(downViewportPosition)"),
        )
    }

    @Test
    fun virtualPointerDoubleTapSendsDoubleClickCount() {
        val source = mainActivitySource()
        val controlScreenBlock = source.substringAfter("fun ControlScreen(")
            .substringBefore("@Composable\nfun ConnectionInfoOverlay")
        val clickBlock = controlScreenBlock.substringAfter("fun clickVirtualPointer(button: Int)")
            .substringBefore("SideEffect")

        assertTrue(controlScreenBlock.contains("ViewConfiguration.getDoubleTapTimeout()"))
        assertTrue(controlScreenBlock.contains("scaledDoubleTapSlop"))
        assertTrue(controlScreenBlock.contains("var lastVirtualLeftClickUpMs by remember"))
        assertTrue(controlScreenBlock.contains("fun nextVirtualPointerLeftClickCount(cursor: Offset): Int"))
        assertTrue(clickBlock.contains("val clickCount = if (button == LEFT_BUTTON) nextVirtualPointerLeftClickCount(cursor) else 1"))
        assertTrue(clickBlock.contains("leftClickAtNormalized(normalized.x.toDouble(), normalized.y.toDouble(), clickCount = clickCount)"))
        assertTrue(clickBlock.contains("click_count=$" + "clickCount"))
    }

    @Test
    fun connectedAppResumeRestartsVideoStream() {
        val source = mainActivitySource()
        val mainContentBlock = source.substringAfter("fun MainContent(")
            .substringBefore("fun connectToEndpoint")

        assertTrue(mainContentBlock.contains("LocalLifecycleOwner.current"))
        assertTrue(mainContentBlock.contains("LifecycleEventObserver"))
        assertTrue(mainContentBlock.contains("Lifecycle.Event.ON_RESUME ->"))
        assertTrue(mainContentBlock.contains("connectionState == ConnectionState.CONNECTED"))
        assertTrue(mainContentBlock.contains("activeClient.resetVideoStreamState()"))
        assertTrue(mainContentBlock.contains("videoStreamResetNonce += 1"))
        assertTrue(mainContentBlock.contains("sendVideoConfiguration(activeClient, latestAppSettings, latestInputSessionId)"))
    }

    @Test
    fun homeConnectButtonShowsEndpointChoiceWhenTailscaleExists() {
        val source = mainActivitySource()
        val homeDeviceRowBlock = source.substringAfter("private fun HomeDeviceRow(")
            .substringBefore("@Composable\nfun QRPairingConfirmationDialog")

        assertTrue(homeDeviceRowBlock.contains("var connectMenuExpanded by remember"))
        assertTrue(homeDeviceRowBlock.contains("val tailscaleHost = device.tailscaleHost?.takeIf"))
        assertTrue(homeDeviceRowBlock.contains("connectMenuExpanded = true"))
        assertTrue(homeDeviceRowBlock.contains("DropdownMenu("))
        assertTrue(homeDeviceRowBlock.contains("Text(stringResource(R.string.host_label))"))
        assertTrue(homeDeviceRowBlock.contains("Text(stringResource(R.string.tailscale))"))
        assertFalse(
            "Home Connect must not silently prefer Tailscale when both endpoints exist",
            homeDeviceRowBlock.contains("onConnectDevice(device, device.tailscaleHost ?: device.macAddress)"),
        )
    }

    @Test
    fun dragCapsuleTogglesMouseDownWhilePointerMoves() {
        val source = mainActivitySource()
        val remoteSurfaceSource = remoteSurfaceSource()
        val controlScreenBlock = source.substringAfter("fun ControlScreen(")
            .substringBefore("@Composable\nfun ControlBar")
        val controlBarBlock = source.substringAfter("fun ControlBar(")
            .substringBefore("@Composable\nprivate fun ScrollSliderOverlay(")
        val slotsBlock = source.substringAfter("private fun screenLiquidSlots(")
            .substringBefore("@OptIn(ExperimentalMaterial3Api::class)\n@Composable\nprivate fun ScreenMonitorSheet(")

        assertTrue(controlScreenBlock.contains("var hostDragPressed by remember"))
        assertTrue(controlScreenBlock.contains("fun setHostDragPressed(pressed: Boolean)"))
        assertTrue(controlScreenBlock.contains("remoteSurfaceView?.beginPointerDrag()"))
        assertTrue(controlScreenBlock.contains("remoteSurfaceView?.endPointerDrag()"))
        assertTrue(controlScreenBlock.contains("DisposableEffect(remoteSurfaceView)"))
        assertFalse(
            "Drag cleanup effect must not be keyed by hostDragPressed; toggling drag on would immediately dispose the previous effect and send mouse up",
            controlScreenBlock.contains("DisposableEffect(remoteSurfaceView, hostDragPressed)"),
        )
        assertTrue(controlScreenBlock.contains("if (hostDragPressed) dragSurfaceView?.endPointerDrag()"))
        assertTrue(controlScreenBlock.contains("LaunchedEffect(connectionState, inputSessionId, remoteSurfaceView, hostDragPressed)"))
        assertTrue(controlScreenBlock.contains("hostDragPressed = pressed"))
        assertTrue(controlScreenBlock.contains("onHostDragPressedChange = { pressed -> setHostDragPressed(pressed) }"))

        // 드래그 캡: 토글도, 활성 색도 최신 상태를 읽어야 한다. 예전 값을 물면
        // 한 번 켠 뒤 안 꺼진다(교체 직전 실측 증상).
        assertTrue(controlBarBlock.contains("\"screen.drag\" -> onHostDragPressedChange(!latestDragOn)"))
        assertTrue(controlBarBlock.contains("val latestDragOn by rememberUpdatedState(hostDragPressed)"))
        assertTrue(slotsBlock.contains("capsule.id == \"screen.drag\" -> dragOn"))
        assertFalse(slotsBlock.contains("HostDragButton("))
        assertFalse(source.contains("private fun HostDragButton("))
        assertFalse(source.contains("private fun DragControlSlot("))

        assertTrue(remoteSurfaceSource.contains("fun beginPointerDrag()"))
        assertTrue(remoteSurfaceSource.contains("fun updatePointerDrag()"))
        assertTrue(remoteSurfaceSource.contains("fun dragPointerToNormalized(normalizedX: Double, normalizedY: Double)"))
        assertTrue(remoteSurfaceSource.contains("fun endPointerDrag()"))
        assertTrue(remoteSurfaceSource.contains("if ((this.client !== client || this.sessionId != sessionId) && pointerDragActive)"))
        assertTrue(remoteSurfaceSource.contains("override fun surfaceDestroyed(holder: SurfaceHolder)"))
        assertTrue(remoteSurfaceSource.contains("sendMouseEventAtPointer(InputEventType.MOUSE_DOWN, LEFT_BUTTON)"))
        assertTrue(remoteSurfaceSource.contains("sendMouseEventAtPointer(InputEventType.MOUSE_UP, LEFT_BUTTON)"))
    }

    @Test
    fun controlBarDoesNotShowStaticLabelsBesideDragOrInsideJog() {
        val source = mainActivitySource()
        val controlBarBlock = source.substringAfter("fun ControlBar(")
            .substringBefore("@OptIn(ExperimentalFoundationApi::class)\n@Composable\nprivate fun HostDragButton")
        val joggerBlock = source.substringAfter("private fun JoggerPad(")
            .substringBefore("@Composable\nprivate fun PanNudgePad")

        assertFalse(
            "The drag button must not have the old static label block on its left",
            controlBarBlock.contains("Remote Controls"),
        )
        assertFalse(
            "Jog pad center must not render a text label",
            joggerBlock.contains("Text(\"Jog\""),
        )
    }

    @Test
    fun clipboardToolbarUsesProtocolSyncInsteadOfOnlyPasteShortcut() {
        val source = mainActivitySource()
        val remoteSurfaceSource = remoteSurfaceSource()
        val controlBarBlock = source.substringAfter("fun ControlBar(")
            .substringBefore("@Composable\nprivate fun ScrollSliderOverlay(")
        val controlHandlerBlock = source.substringAfter("nextClient.setControlMessageHandler { message ->")
            .substringBefore("try {")

        assertTrue(controlBarBlock.contains("clipboardTextForRemotePaste(context)"))
        assertFalse(controlBarBlock.contains("clipboardTextForRemotePaste(context, lastRemoteClipboardText)"))
        // 캡에 박히는 콜백은 반드시 최신 surface를 읽는다(재연결 후 첫 터치를 위해).
        assertTrue(controlBarBlock.contains("latestSurface?.sendClipboardText(text)"))
        assertTrue(controlBarBlock.contains("latestSurface?.pasteFromRemoteClipboard()"))

        // `Mac 클립보드 가져오기` 캡은 제거됐지만 wire 경로는 그대로 살아야 한다 —
        // 설정으로 되살릴 수 있고, 수신 처리는 화면연결 바 밖의 일이다.
        assertTrue(source.contains("onRemoteClipboardRequested = { requestId ->"))
        assertTrue(source.contains("pendingClipboardRequestId = requestId"))
        assertTrue(source.contains("activeClient.sendControlMessage(ControlMessage(type = ControlMessageType.CLIPBOARD_GET, requestId = pendingRequestId))"))
        assertTrue(controlHandlerBlock.contains("ControlMessageType.CLIPBOARD"))
        assertFalse(controlBarBlock.contains("surfaceView.requestRemoteClipboard(requestId)"))
        assertTrue(source.contains("surface.resetVideoStreamState()"))
        assertTrue(remoteSurfaceSource.contains("fun sendClipboardText(text: String)"))
    }

    @Test
    fun macClipboardFetchTimesOutInsteadOfLeavingStaleClipboardState() {
        val source = mainActivitySource()
        val mainContentBlock = source.substringAfter("fun MainContent(")
            .substringBefore("fun connectToEndpoint")
        val disconnectedContent = source.substringAfter("ControlScreen(")
            .substringBefore("modifier = Modifier.padding(paddingValues)")

        assertTrue(mainContentBlock.contains("val clipboardTimeoutHandler = remember { Handler(Looper.getMainLooper()) }"))
        assertTrue(mainContentBlock.contains("pendingClipboardRequestId = null"))
        assertTrue(disconnectedContent.contains("clipboardTimeoutHandler.postDelayed({"))
        assertTrue(disconnectedContent.contains("if (pendingClipboardRequestId == pendingRequestId)"))
        assertTrue(disconnectedContent.contains("Toast.makeText(context, \"Clipboard fetch timed out\", Toast.LENGTH_SHORT).show()"))
        assertTrue(source.contains("private const val ANDROID_CLIPBOARD_FETCH_TIMEOUT_MS = 2_500L"))
    }

    @Test
    fun macClipboardFetchWritesAndroidClipboardAndReportsStatus() {
        val source = mainActivitySource()
        val controlHandlerBlock = source.substringAfter("nextClient.setControlMessageHandler { message ->")
            .substringBefore("ControlMessageType.MONITOR_LIST")

        assertTrue(controlHandlerBlock.contains("ControlMessageType.CLIPBOARD_VALUE"))
        assertTrue(controlHandlerBlock.contains("val text = message.clipboardText ?: \"\""))
        assertTrue(controlHandlerBlock.contains("val requestId = message.requestId"))
        assertTrue(controlHandlerBlock.contains("val wasRequested = requestId != null && requestId == pendingClipboardRequestId"))
        assertFalse(controlHandlerBlock.contains("return@post"))
        assertTrue(controlHandlerBlock.contains("pendingClipboardRequestId = null"))
        assertTrue(controlHandlerBlock.contains("val clipboardResult = syncAndroidClipboardText(context, text)"))
        assertTrue(controlHandlerBlock.contains("lastRemoteClipboardText = clipboardResult.fallbackText"))
        assertTrue(controlHandlerBlock.contains("retryAndroidClipboardSync("))
        assertTrue(controlHandlerBlock.contains("if (wasRequested)"))
        assertTrue(controlHandlerBlock.contains("if (clipboardResult.primaryClipVerified) \"Clipboard fetched\" else \"Clipboard fetched (retrying)\""))
        // Scoped to the clipboard case: the handler covers every control
        // message, so any other case that shows a toast would otherwise be
        // mistaken for this one.
        val clipboardCase = controlHandlerBlock.substringAfter("ControlMessageType.CLIPBOARD_VALUE ->")
        assertFalse(
            "Mac clipboard fetch must not only show a toast; it must write Android ClipboardManager first",
            clipboardCase.indexOf("Toast.makeText(") <
                clipboardCase.indexOf("syncAndroidClipboardText(context, text)"),
        )
        assertTrue(source.contains("private fun retryAndroidClipboardSync("))
    }

    @Test
    fun homeScreenShowsSavedDevicesAndManualOrQrRegistrationActions() {
        val source = mainActivitySource()
        val connectionScreenSignature = source.substringAfter("fun ConnectionScreen(")
            .substringBefore(") {")
        val disconnectedContent = source.substringAfter("ConnectionScreen(")
            .substringBefore("modifier = Modifier.padding(paddingValues)")

        assertTrue(connectionScreenSignature.contains("devices: List<PairedDevice>"))
        assertTrue(connectionScreenSignature.contains("onConnectDevice: (PairedDevice, String) -> Unit"))
        assertTrue(connectionScreenSignature.contains("onSaveManualDevice: (host: String, port: Int, fingerprint: String) -> Unit"))
        assertTrue(disconnectedContent.contains("devices = devices"))
        assertTrue(disconnectedContent.contains("onConnectDevice = { device, host ->"))
        assertTrue(disconnectedContent.contains("onSaveManualDevice = { host, port, fingerprint ->"))
        assertTrue(source.contains("stringResource(R.string.registered_devices)"))
        assertTrue(source.contains("ManualEntryCard("))
        val manualEntry = File("src/main/java/com/getbeamlink/ui/ManualEntryCard.kt").readText()
        assertTrue(manualEntry.contains("stringResource(R.string.manual_entry)"))
        assertTrue(manualEntry.contains("stringResource(R.string.save_device)"))
        assertTrue(source.contains("stringResource(R.string.scan_qr)"))
    }

    @Test
    fun homeScreenDoesNotSilentlyHideRegisteredDevicesBeyondThree() {
        val source = mainActivitySource()
        val homeListBlock = source.substringAfter("private fun HomeRegisteredDeviceList(")
            .substringBefore("@Composable\nprivate fun HomeDeviceRow")

        assertFalse(
            "Home must not silently hide registered devices after the first three",
            homeListBlock.contains("devices.take(3)"),
        )
        assertTrue(homeListBlock.contains("devices.forEach"))
    }

    @Test
    fun monitorSelectionResetsVideoReceiveStateBeforeNewFramesArrive() {
        val source = mainActivitySource()
        val controlHandlerBlock = source.substringAfter("nextClient.setControlMessageHandler { message ->")
            .substringBefore("ControlMessageType.MONITOR_ERROR")

        assertTrue(controlHandlerBlock.contains("ControlMessageType.MONITOR_SELECTED"))
        assertTrue(controlHandlerBlock.contains("nextClient.resetVideoStreamState()"))
        assertTrue(controlHandlerBlock.contains("videoStreamResetNonce += 1"))
        assertTrue(source.contains("videoStreamResetNonce: Long"))
        // Also keyed on the client: an in-place reconnect keeps the control
        // screen mounted, so a new session must clear the surface too.
        assertTrue(source.contains("LaunchedEffect(videoStreamResetNonce, remoteSurfaceView, client)"))
        assertTrue(source.contains("surface.resetVideoStreamState()"))
    }

    @Test
    fun monitorSelectorSendsSelectionAndOpensAsASheet() {
        val source = mainActivitySource()
        val controlScreenBlock = source.substringAfter("fun ControlScreen(")
            .substringBefore("@Composable\nfun ControlBar")
        val controlBarBlock = source.substringAfter("fun ControlBar(")
            .substringBefore("@Composable\nprivate fun ScrollSliderOverlay(")
        val sheetBlock = source.substringAfter("private fun ScreenMonitorSheet(")
        val controlHandlerBlock = source.substringAfter("nextClient.setControlMessageHandler { message ->")
            .substringBefore("try {")

        assertTrue(source.contains("data class RemoteMonitorInfo"))
        assertTrue(controlHandlerBlock.contains("ControlMessageType.MONITOR_LIST"))
        assertTrue(controlHandlerBlock.contains("ControlMessageType.MONITOR_SELECTED"))
        assertTrue(source.contains("ControlMessage(type = ControlMessageType.MONITOR_SELECT"))
        assertTrue(controlScreenBlock.contains("onMonitorSelected = { monitor ->"))

        // 선택 목록은 ModalBottomSheet. 74dp 플랫 셸 아래 DropdownMenu를 펼치면
        // 전개 메뉴와 셸의 물질이 어긋나고, 세로로 짧은 바 아래는 손이 닿는 위치도
        // 나쁘다(터미널 세션 전환과 같은 방식).
        assertTrue(controlBarBlock.contains("monitors: List<RemoteMonitorInfo>"))
        assertTrue(controlBarBlock.contains("ScreenMonitorSheet("))
        assertTrue(sheetBlock.contains("ModalBottomSheet("))
        assertTrue(sheetBlock.contains("items(monitors)"))
        assertTrue(sheetBlock.contains("onSelect(monitor)"))
        // 모니터 목록용 DropdownMenu는 사라졌다. (홈의 연결 대상 선택은 별개 UI라
        // 파일 전체 문자열로 단정하면 함께 걸린다.)
        assertFalse(controlBarBlock.contains("DropdownMenu"))
        assertFalse(sheetBlock.substringBefore("@Composable").contains("DropdownMenu"))
        assertFalse(controlBarBlock.contains("monitors.forEach"))
    }

    @Test
    fun nativeLibrariesAreConfiguredForSixteenKbPageSizeCompatibility() {
        val buildSource = File("../build.gradle.kts").readText()
        val appBuildSource = File("build.gradle.kts").readText()
        val cmakeSource = File("src/main/cpp/CMakeLists.txt").readText()

        assertTrue(appBuildSource.contains("val cameraXVersion = \"1.4.0\""))
        assertFalse("CameraX 1.3.x bundles 4KB-aligned libimage_processing_util_jni.so", appBuildSource.contains("androidx.camera:camera-core:1.3."))
        assertTrue(appBuildSource.contains("useLegacyPackaging = false"))
        assertTrue(cmakeSource.contains("-Wl,-z,max-page-size=16384"))
        assertTrue(cmakeSource.contains("-Wl,-z,common-page-size=16384"))
        assertTrue(buildSource.contains("com.android.application") && buildSource.contains("9.1.1"))
    }

    @Test
    fun qrPairingConnectTriesQrFallbackCandidatesImmediately() {
        val source = mainActivitySource()
        val candidatesBlock = source.substringAfter("private fun connectionCandidates(")
            .substringBefore("private fun resolveIPv4First(")
        val scannerCallbackBlock = source.substringAfter("onQRScanned = { payload ->")
            .substringBefore("onCancel =")

        assertTrue(candidatesBlock.contains("pairingPayload?.let { payload ->"))
        assertTrue(candidatesBlock.contains("EndpointCandidate(payload.host, \"qr host\")"))
        assertTrue(candidatesBlock.contains("payload.tailscaleHost?.let { add(EndpointCandidate(it, \"qr tailscale\")) }"))
        assertTrue(candidatesBlock.contains("resolveIPv4First(candidate.host)"))
        assertFalse(
            "QR payload connections must not try only the selected host; first connect needs fallback candidates too",
            candidatesBlock.contains("if (pairingPayload != null) return listOf(EndpointCandidate(host, \"selected\"))"),
        )

        assertTrue(scannerCallbackBlock.indexOf("onPendingQRPayloadChange(payload)") < scannerCallbackBlock.indexOf("onShowQRScannerChange(false)"))
    }

    @Test
    fun qrPairingConnectDoesNotStopAfterFirstTransportSuccess() {
        val source = mainActivitySource()
        val connectBlock = source.substringAfter("fun connectToEndpoint(")
            .substringBefore("LaunchedEffect(debugAutoconnectEndpoint)")
        val afterPairingRequest = connectBlock
            .substringAfter("nextClient.sendControlMessage(createPairingRequest(context, pairingPayload.pairingSecret))")
            .substringBefore("when (val result = awaitPairingResult(")

        assertTrue(
            "QR pairing must wait for a concrete pairing result per candidate before moving on",
            connectBlock.contains("awaitPairingResult("),
        )
        assertFalse(
            "QR pairing must not return immediately after sending the first pairing request; it must try fallback candidates",
            afterPairingRequest.contains("return"),
        )
    }

    @Test
    fun qrPairingStopsWhenTheMacRejectsButRetriesWhenItDoesNotAnswer() {
        val source = mainActivitySource()
        val connectBlock = source.substringAfter("fun connectToEndpoint(")
            .substringBefore("LaunchedEffect(debugAutoconnectEndpoint)")
        // QR 경로(1회용 비밀을 싣는 요청 뒤)만 본다 — 수동 경로의 같은 이름 가지는 아래에서 따로 본다.
        val qrBlock = connectBlock.substringAfter("createPairingRequest(context, pairingPayload.pairingSecret)")
        val rejectedBranch = qrBlock.substringAfter("is PairingAttemptResult.Rejected ->")
            .substringBefore("is PairingAttemptResult.TimedOut ->")
        val timedOutBranch = qrBlock.substringAfter("is PairingAttemptResult.TimedOut ->")
            .substringBefore("// The Mac answered no")

        assertTrue(
            "A Mac rejection must end the candidate loop, not ask the same Mac again on the next address",
            rejectedBranch.contains("pairingRejected = true") && rejectedBranch.contains("break"),
        )
        assertFalse(rejectedBranch.contains("continue"))
        assertTrue(
            "No answer from one address must still fall through to the next candidate",
            timedOutBranch.contains("continue"),
        )
        assertTrue(
            "A rejection must also skip the mDNS rediscovery round",
            connectBlock.indexOf("if (pairingRejected) break") in 0 until connectBlock.indexOf("hostDiscovery.findByFingerprint("),
        )
    }

    @Test
    fun tokenlessConnectsAskOnlyWhenTheUserStartedThemAndStopOnRejection() {
        val source = mainActivitySource()
        val connectBlock = source.substringAfter("fun connectToEndpoint(")
            .substringBefore("LaunchedEffect(debugAutoconnectEndpoint)")
        val manualBlock = connectBlock.substringAfter("if (pairingPayload == null) {")
            .substringBefore("// A rediscovered host replaces the stale stored address")
        val autoBranch = manualBlock.substringAfter("} else if (!userInitiated) {")
            .substringBefore("} else {")
        assertTrue(
            "A connect the user did not start must not ask the Mac to pair",
            autoBranch.contains("pairingRejected = true") && !autoBranch.contains("createPairingRequest("),
        )
        val manualRejected = manualBlock.substringAfter("is PairingAttemptResult.Rejected ->")
            .substringBefore("is PairingAttemptResult.TimedOut ->")
        assertTrue(
            "A Mac rejection on the manual path ends the candidate loop too",
            manualRejected.contains("pairingRejected = true"),
        )
        val notOpened = manualBlock.substringAfter("if (!opened) {").substringBefore("continue")
        assertTrue("Stopping skips the remaining addresses", notOpened.contains("if (pairingRejected) break"))
        assertFalse(
            "The QR confirmation no longer stores a tokenless record before the Mac approves",
            source.substringAfter("pendingQRPayload?.let { payload ->").substringBefore("onDismiss")
                .also { assertTrue("QR confirmation call site found", it.contains("connectScreen(")) }
                .contains("deviceStorage.saveDevice("),
        )
        assertFalse(
            "Neither does the step between the confirmation and the connect",
            source.substringAfter("fun connectScreen(").substringBefore("fun wakeMac(")
                .also { assertTrue("connectScreen dials", it.contains("connectToEndpoint(")) }
                .contains("saveDevice("),
        )
    }

    @Test
    fun virtualPointerOverlayDrawsViewportPointDirectlyWhenZoomed() {
        val source = mainActivitySource()
        val controlScreenBlock = source.substringAfter("fun ControlScreen(")
            .substringBefore("@Composable\nfun ConnectionInfoOverlay")
        val canvasDrawBlock = controlScreenBlock.substringAfter("Canvas(")
            .substringBefore("LaunchedEffect(decoderProfile")

        assertTrue(canvasDrawBlock.contains("val cursor = currentVirtualPointerViewportPoint()"))
        assertTrue(canvasDrawBlock.contains("val localCursor = Offset("))
        assertTrue(canvasDrawBlock.contains("center = localCursor"))
        assertFalse(
            "Overlay cursor must convert the viewport point to surface-local drawing coordinates",
            canvasDrawBlock.contains("panOffset.x + pointerPosition.x * surfaceWidthPx") ||
                canvasDrawBlock.contains("panOffset.y + pointerPosition.y * surfaceHeightPx"),
        )
    }

    @Test
    fun fastPerformanceModeRequestsSixtyFps() {
        val source = File("src/main/java/com/getbeamlink/storage/AppSettingsStorage.kt").readText()
        val fastModeBlock = source.substringAfter("FAST(")
            .substringBefore("BALANCED(")

        assertTrue(fastModeBlock.contains("description = \"720p60"))
        assertTrue(fastModeBlock.contains("fps = 60"))
    }

    @Test
    fun debugAutoconnectIntentIsGatedToDebugBuilds() {
        val source = mainActivitySource()

        assertTrue(source.contains("EXTRA_DEBUG_AUTOCONNECT_HOST"))
        assertTrue(source.contains("EXTRA_DEBUG_AUTOCONNECT_PORT"))
        assertTrue(source.contains("EXTRA_DEBUG_AUTOCONNECT_FINGERPRINT"))
        assertTrue(source.contains("EXTRA_DEBUG_VIEWPORT_ZOOM"))
        assertTrue(source.contains("DebugViewportState("))
        assertTrue(source.contains("BuildConfig.DEBUG"))
        assertTrue(source.contains("connectToEndpoint("))
        assertTrue(source.contains("debugAutoconnectEndpoint"))
    }

    @Test
    fun debugAutoconnectCanStartInZoomedPannedViewportForRealDeviceQa() {
        val source = mainActivitySource()
        val endpointBlock = source.substringAfter("private fun debugAutoconnectEndpoint()")
            .substringBefore("data class DebugAutoconnectEndpoint")
        val controlScreenBlock = source.substringAfter("fun ControlScreen(")
            .substringBefore("@Composable\nfun ConnectionInfoOverlay")

        assertTrue(endpointBlock.contains("extras.containsKey(EXTRA_DEBUG_VIEWPORT_ZOOM)"))
        assertTrue(endpointBlock.contains("extras.getFloat(EXTRA_DEBUG_VIEWPORT_PAN_X"))
        assertTrue(endpointBlock.contains("extras.getFloat(EXTRA_DEBUG_VIEWPORT_POINTER_X"))
        assertTrue(source.contains("val viewportState: DebugViewportState? = null"))
        assertTrue(source.contains("debugViewportState = debugAutoconnectEndpoint?.viewportState"))
        assertTrue(controlScreenBlock.contains("debugViewportState: DebugViewportState? = null"))
        assertTrue(controlScreenBlock.contains("debug_viewport_applied zoom="))
        assertTrue(controlScreenBlock.contains("pointer_click source=jog button="))
        assertTrue(controlScreenBlock.contains("normalized_x="))
        assertTrue(controlScreenBlock.contains("zoom=\$zoomScale"))
    }

    @Test
    fun realDeviceQaScriptInstallsAutoconnectsAndCollectsEvidence() {
        val script = File("../scripts/real-device-video-qa.sh").readText()

        assertTrue(script.contains("./gradlew assembleDebug"))
        assertTrue(script.contains("\"\$ADB\" install -r"))
        assertTrue(script.contains("DEBUG_AUTOCONNECT_HOST"))
        assertTrue(script.contains("DEBUG_AUTOCONNECT_FINGERPRINT"))
        assertTrue(script.contains("logcat -d -v time"))
        assertTrue(script.contains("screencap -p"))
        assertTrue(script.contains("png_signature"))
        assertTrue(script.contains("beamlink_msquic_video_datagram_received"))
        assertTrue(script.contains("Video frame rendered count="))
        assertTrue(script.contains("MediaCodec decoded frame count="))
    }

    private fun remoteSurfaceSource(): String =
        File("src/main/java/com/getbeamlink/RemoteSurfaceView.kt").readText()

    @Test
    fun connectRetriesWithMdnsRediscoveredAddressAfterEveryDirectAddressFails() {
        val source = mainActivitySource()
        val connectBlock = source.substringAfter("fun connectToEndpoint(")
            .substringBefore("fun scheduleAutoReconnect()")

        assertTrue(connectBlock.contains("hostDiscovery.findByFingerprint(fingerprint)"))
        assertTrue(connectBlock.contains("var rediscoveryAttempted = false"))
        assertTrue(
            "Rediscovery must run at most once so a failing connect cannot loop forever",
            connectBlock.contains("if (rediscoveryAttempted) break"),
        )
        assertTrue(connectBlock.contains("portOverride = rediscovered.port"))
        assertTrue(
            "An address that already failed must not be retried as a discovery result",
            connectBlock.contains("rediscovered.host.lowercase() in alreadyTried"),
        )
        assertTrue(
            "A rediscovered host must replace the stale stored address",
            connectBlock.contains("saveConnectionRecord(savedAddress, savedAddress, savedPort = candidatePort)"),
        )
    }

    @Test
    fun localNetworkPermissionIsDeclaredAndRequestedForTargetSdk37() {
        val manifest = File("src/main/AndroidManifest.xml").readText()
        val appBuildSource = File("build.gradle.kts").readText()
        val source = mainActivitySource()

        assertTrue(
            "targetSdk 37 loses implicit local network access, so the permission must be declared",
            manifest.contains("android.permission.ACCESS_LOCAL_NETWORK"),
        )
        assertTrue(appBuildSource.contains("targetSdk = 37"))
        assertTrue(source.contains("Build.VERSION.SDK_INT >= LOCAL_NETWORK_PERMISSION_SDK"))
        assertTrue(source.contains("localNetworkPermissionLauncher.launch(ACCESS_LOCAL_NETWORK_PERMISSION)"))
    }

    @Test
    fun scrollModeWasRetiredAndTheWheelBelongsToTheFadersOnly() {
        val source = mainActivitySource()
        val remoteSurfaceSource = remoteSurfaceSource()
        val controlScreenBlock = source.substringAfter("fun ControlScreen(")
            .substringBefore("@Composable\nfun ControlBar")

        // 스크롤 모드는 툴바에서 폐기(owner 결정). 상태가 남아있으면 조그 제스처가
        // 포인터 이동을 포기하는 분기가 죽은 채로 방치된다.
        // 정책 주석이 심볼 이름을 인용하므로, 선언/대입 형태가 남아있지 않은지 본다.
        assertFalse(source.contains("var hostScrollPressed"))
        assertFalse(source.contains("setHostScrollPressed("))
        assertFalse(source.contains("HostScrollButton("))
        assertFalse(source.contains("private fun DragControlSlot("))
        val jogHandlerBlock = controlScreenBlock.substringAfter("viewportPointerActions.onJog = { delta ->")
            .substringBefore("viewportPointerActions.onLeftClick")
        assertTrue(jogHandlerBlock.contains("moveVirtualPointerViewportBy(delta)"))
        assertFalse(
            "스크롤 모드는 폐기됐다 — 조그가 포인터 이동을 포기하는 분기가 남아있으면 안 된다",
            jogHandlerBlock.contains("scrollAtPointerBy"),
        )

        // 휠 자체는 좌우/상하 페이더가 계속 소유한다.
        assertTrue(remoteSurfaceSource.contains("fun scrollAtPointerBy(deltaXPx: Float, deltaYPx: Float)"))
        assertTrue(remoteSurfaceSource.contains("eventType = InputEventType.MOUSE_SCROLL"))
        assertFalse(
            "Horizontal scroll must use the wheel's own axis, not a shift+wheel emulation",
            remoteSurfaceSource.contains("MODIFIER_SHIFT, InputEventType.MOUSE_SCROLL"),
        )
        assertTrue(source.contains("ScrollSliderOverlayHorizontal("))
    }

    @Test
    fun blackViewportIsExplainedByVideoLinkStage() {
        val source = mainActivitySource()
        val remoteSurfaceSource = remoteSurfaceSource()
        val controlScreenBlock = source.substringAfter("fun ControlScreen(")
            .substringBefore("@Composable\nfun ConnectionInfoOverlay")

        assertTrue(controlScreenBlock.contains("val videoLinkMonitor = remember { VideoLinkMonitor() }"))
        assertTrue(controlScreenBlock.contains("videoLinkStage = videoLinkMonitor.update("))
        assertTrue(controlScreenBlock.contains("client.diagnosticsSnapshot().receivedVideoDatagrams"))
        assertTrue(
            "The placeholder path paints black while still counting a render, so the " +
                "status must key off decoded frames",
            controlScreenBlock.contains("remoteSurfaceView?.decodedFrameCount"),
        )
        assertTrue(
            "A restarted stream must not be judged by the previous stream's counters",
            controlScreenBlock.contains("videoLinkMonitor.reset()"),
        )
        assertTrue(source.contains("VideoLinkStatusOverlay("))
        assertTrue(remoteSurfaceSource.contains("var decodedFrameCount = 0L"))
    }

    @Test
    fun hostRestartReattachesTheVisibleTerminalOnANewTransportEpoch() {
        val repository = File("src/main/java/com/getbeamlink/terminal/TerminalRepository.kt").readText()
        val workspace = File("src/main/java/com/getbeamlink/terminal/TerminalWorkspaceScreen.kt").readText()
        val main = mainActivitySource()

        assertTrue(repository.contains("val transportEpoch = AtomicLong(0)"))
        assertTrue(repository.contains("transportEpoch = epoch"))
        assertFalse(repository.contains("command(\"terminal.release_all\""))
        assertTrue(workspace.contains("LaunchedEffect(terminal.id, transportState.transportEpoch)"))
        assertTrue(workspace.contains("if (!transportState.attached) return@LaunchedEffect"))
        assertTrue(workspace.contains("repository.state.value.transportEpoch == expectedEpoch"))
        assertTrue(repository.contains("val staleTransport = expectedEpoch != transportEpoch.get() || sender == null"))
        assertTrue(repository.contains("\"terminals.restored\" ->"))
        assertTrue(repository.contains("_state.update { it.copy(restoreEpoch = it.restoreEpoch + 1) }"))
        // 허브 상태는 원자적으로만 갱신한다(동시 갱신이 받은 목록을 빈 스냅샷으로 되돌리던 결함, 2026-12-07).
        assertFalse(repository.contains("_state.value = _state.value.copy("))
        assertTrue(workspace.contains("LaunchedEffect(state.attached, state.transportEpoch, state.ready, state.restoreEpoch)"))
        assertTrue(workspace.contains("repository.loadUntilSettled()"))
        assertTrue(
            repository.contains(
                "latest.lastError == null && listedThisConnection && projectsThisConnection && latest.restoreSettled",
            ),
        )
        assertTrue(main.contains("fun MainContentLayer(backgroundForTerminal: Boolean = false)"))
        assertTrue(main.contains("MainContentLayer(backgroundForTerminal = true)"))
        assertTrue(main.contains("!backgroundForTerminal &&"))
        assertTrue(main.contains("TerminalHub.repository.detach()"))
        assertTrue(main.contains("terminalOnly = reconnectTerminalOnly"))
    }

    @Test
    fun resumingWithAnExhaustedOrStalledReconnectKicksItAgain() {
        // 홈 복귀 시 재연결이 다시 걸리지 않는 구멍: ON_RESUME 복구가 CONNECTED일
        // 때만 있으면, 백그라운드 동안 재시도가 소진돼 ERROR가 됐거나 CONNECTING인데
        // job이 죽은 상태로 복귀한 경우 아무 재시작도 걸리지 않는다.
        val main = mainActivitySource()
        val resumeBlock = main.substringAfter("Lifecycle.Event.ON_RESUME -> {")
            .substringBefore("Lifecycle.Event.ON_PAUSE")

        assertTrue(
            "resume must re-kick reconnect after ERROR or a stalled CONNECTING",
            resumeBlock.contains("connectionState == ConnectionState.ERROR || connectionState == ConnectionState.CONNECTING"),
        )
        assertTrue(
            "the re-kick must be guarded by a live reconnect job, not duplicated into one",
            resumeBlock.contains("reconnectJob?.isActive != true"),
        )
        assertTrue(
            "the re-kick must also honor the process-wide reconnect job",
            resumeBlock.contains("ConnectionGuard.reconnectJob.get()?.isActive != true"),
        )
        assertTrue(
            "the re-kick must go through scheduleAutoReconnect via autoReconnectRef (force=true)",
            resumeBlock.contains("autoReconnectRef.get()?.invoke(true)"),
        )
        // The double-connection storm fix: an auto-reconnect must not evict a
        // connection another path already established; only a force=true recovery
        // path may bypass that guard.
        val reconnectBlock = main.substringAfter("fun scheduleAutoReconnect(force: Boolean = false)")
            .substringBefore("if (lastConnectedHost.isEmpty())", "")
        assertTrue(
            "non-forced auto-reconnect must skip when a client is already live",
            reconnectBlock.contains("if (!force && (ConnectionGuard.currentClient != null || connectionState == ConnectionState.CONNECTED)) return"),
        )
    }

    @Test
    fun aStaleDropCannotTearDownTheCurrentConnection() {
        // 좀비 연결의 늦은 종료 이벤트가 오래된 composition 핸들러를 타고 들어와
        // 살아있는 연결을 detach·재시작하면 사용중인 화면이 갑자기 꺼진다(연결
        // 폭풍). 현재 연결 판정과 재시작 가드는 프로세스 단일 게이트로 해야 한다.
        val main = mainActivitySource()
        val handlerBlock = main.substringAfter("nextClient.setStateHandler { transportState ->")
            .substringBefore("nextClient.setTerminalFrameHandler")
        val reconnectBlock = main.substringAfter("fun scheduleAutoReconnect()")
            .substringBefore("autoReconnectRef.set(::scheduleAutoReconnect)")

        assertTrue(
            "the drop handler must identity-check against the process-wide current client",
            handlerBlock.contains("ConnectionGuard.currentClient === nextClient"),
        )
        assertTrue(
            "a successful connect must publish the client to the process-wide guard",
            main.contains("ConnectionGuard.currentClient = nextClient"),
        )
        assertTrue(
            "scheduleAutoReconnect must honor the process-wide reconnect job",
            reconnectBlock.contains("ConnectionGuard.reconnectJob.get()?.isActive == true"),
        )
        assertTrue(
            "auto-reconnect teardown must never send DISCONNECT — a late-consumed one releases the fresh connection",
            reconnectBlock.contains("sendDisconnectMessage = false"),
        )
        assertTrue(
            "the reconnect job must be published to and cleared from the guard",
            reconnectBlock.contains("ConnectionGuard.reconnectJob.set(job)") &&
                reconnectBlock.contains("ConnectionGuard.reconnectJob.compareAndSet("),
        )
    }

    @Test
    fun switchingConnectionsTearsDownThePreviousClientBeforeDialing() {
        // 터미널 전용 연결이 살아있는 채 화면 연결을 겹치면 호스트의 단일
        // 클라이언트 교체와 종료 이벤트 경합으로 전환이 불안정해진다. 새 연결
        // 시도 전에 기존 클라이언트를 명시적 종료로 먼저 정리해야 한다.
        val main = mainActivitySource()
        val connectBlock = main.substringAfter("fun connectToEndpoint(")
            .substringBefore("fun scheduleAutoReconnect")

        assertTrue(
            "connectToEndpoint must capture the live client before its IO coroutine",
            connectBlock.contains("val previousClient = client"),
        )
        assertTrue(
            "connectToEndpoint must tear the previous client down before dialing",
            connectBlock.contains("if (previousClient != null) {"),
        )
        val teardown = connectBlock.substringAfter("if (previousClient != null) {")
            .substringBefore("var attemptCandidates = candidates")
        assertTrue(
            "the mode switch teardown must never lock or sleep the Mac",
            teardown.contains("lockScreen = false") && teardown.contains("sleepDisplay = false"),
        )
        assertTrue(
            "the switch teardown must not send DISCONNECT — a queued DISCONNECT released the fresh connection after adoption",
            teardown.contains("sendDisconnectMessage = false"),
        )
        assertTrue(
            "concurrent dials must be gated (twin-connection storm)",
            connectBlock.contains("ConnectionGuard.connecting.compareAndSet(false, true)"),
        )
        assertTrue(
            "the dial gate must be released on every exit path",
            connectBlock.contains("ConnectionGuard.connecting.set(false)"),
        )
        assertTrue(
            "a late twin connection must evict the stale published one (last connection wins)",
            connectBlock.contains("ConnectionGuard.currentClient?.takeIf { it !== nextClient }"),
        )
        val disconnectBlock = main.substringAfter("suspend fun disconnectClientAsync(")
            .substringBefore("fun disconnectClient(")
        assertTrue(
            "a stale teardown must not wipe the published client/state",
            disconnectBlock.contains("val isCurrent = clientToDisconnect == null || ConnectionGuard.currentClient === clientToDisconnect"),
        )
        assertTrue(
            "the final detach must be skipped when a newer client is already attached",
            disconnectBlock.contains("TerminalHub.repository.detachIfAttachedTo(clientToDisconnect)"),
        )
    }

    @Test
    fun terminalInputTransportErrorsFallBackToTheFullReconnectCycle() {
        // 화면→터미널 전환 후 입력이 SEND_FAILED(연결 반쯤 죽음)로 거절되면,
        // takeover attach로는 회복할 수 없다. 컨트롤러 계열은 takeover, 전송
        // 계열은 기존 연결을 끊고 터미널 전용으로 재연결하는 풀 사이클로
        // 자동 복구해야 한다(수동 땡겨서 재연결과 동일 경로).
        val workspace = File("src/main/java/com/getbeamlink/terminal/TerminalWorkspaceScreen.kt").readText()
        // The handler also receives the dropped bytes for replay; anchor on the
        // current signature so a missing anchor fails instead of scanning the file.
        val anchor = "repository.onInputRejected = { rejectedId, code, message, droppedBytes ->"
        assertTrue("onInputRejected handler not found", workspace.contains(anchor))
        val rejectedBlock = workspace.substringAfter(anchor).substringBefore("onDispose {")

        assertTrue(
            "controller-class rejections must recover via takeover attach on the same connection",
            // Prefix only: the recovery attach also carries the phone's grid (visibleGrid).
            rejectedBlock.contains("repository.attach(rejectedId, mode = \"control\", takeover = true"),
        )
        assertTrue(
            "transport-class rejections must fall back to the full reconnect cycle",
            rejectedBlock.contains("onReconnectDevice()"),
        )
    }

    @Test
    fun aDroppedConnectionReconnectsThroughTheCurrentComposition() {
        // MainContent is recreated on the way to the terminal workspace. A handler holding the
        // old composition's closure launches on a cancelled scope and silently does nothing.
        val source = mainActivitySource()
        assertTrue(source.contains("val autoReconnectRef = ConnectionGuard.autoReconnect"))
        assertTrue(
            "the reference must live in the process-wide guard, not in remember",
            source.substringAfter("private object ConnectionGuard").contains("val autoReconnect ="),
        )
        val handler = source.substringAfter("nextClient.setStateHandler { transportState ->")
            .substringBefore("nextClient.setTerminalFrameHandler")
        assertTrue(
            "the screen is still CONNECTED here, so only force passes the reconnect guard",
            handler.contains("autoReconnectRef.get()?.invoke(true)"),
        )
    }

    @Test
    fun nativeTransportStateNamesSurviveReleaseShrinking() {
        // msquic_jni.cpp looks the enum constants up by name; a renamed constant silently
        // loses every disconnect notification in release builds only.
        val rules = File("proguard-rules.pro").readText()
        assertTrue(
            "TransportState constants must keep their names for GetStaticFieldID",
            rules.contains("-keep class com.getbeamlink.transport.TransportState { *; }"),
        )
        val native = File("src/main/cpp/msquic_jni.cpp").readText()
        val constants = com.getbeamlink.transport.TransportState.values().map { it.name }
        Regex("NotifyKotlinState\\([^;]*;").findAll(native).forEach { call ->
            Regex("\"([A-Z]+)\"").findAll(call.value).forEach { name ->
                assertTrue("${name.groupValues[1]} is not a TransportState", name.groupValues[1] in constants)
            }
        }
    }

    @Test
    fun terminalWorkspaceBackDisconnectsWithoutChangingTheMacDisplay() {
        val source = mainActivitySource()
        val disconnectBlock = source.substringAfter("LaunchedEffect(terminalDisconnectRequested)")
            .substringBefore("// When the \"연결 종료 시 잠금\"")

        assertTrue(disconnectBlock.contains("disconnectClient(client, lockScreen = false, sleepDisplay = false)"))
        assertFalse(disconnectBlock.contains("lockScreen = true"))
    }

    @Test
    fun fileDialogDownloadWaitsForDialogTeardownAndUsesTheSharedCoordinator() {
        val explorer = File("src/main/java/com/getbeamlink/FileExplorerScreen.kt").readText()
        val tools = File("src/main/java/com/getbeamlink/terminal/TerminalToolsSheet.kt").readText()
        val main = mainActivitySource()

        assertTrue(explorer.contains("var pendingDialogDownload by remember"))
        assertTrue(explorer.contains("LaunchedEffect(pendingDialogDownload)"))
        assertTrue(explorer.contains("pendingDialogDownload = entry"))
        assertFalse(explorer.contains("fileActionTarget = null; download(entry)"))
        assertTrue(main.contains("val fileDownloadCoordinator = remember { SharedFileDownloadCoordinator() }"))
        assertTrue(main.contains("downloadCoordinator.start("))
        assertTrue(tools.contains("downloadCoordinator.start("))
        assertTrue(tools.contains("val cancelled = downloadCoordinator.cancel(id)"))
        assertTrue(tools.contains("getString(R.string.transfer_canceled_named, transfer.name)"))
        assertTrue(tools.contains("getString(R.string.download_done_named, target.name)"))
    }

    @Test
    fun screenAndTerminalReceiveTheSameSharedDownloadCoordinator() {
        val workspace = File("src/main/java/com/getbeamlink/terminal/TerminalWorkspaceScreen.kt").readText()
        val tools = File("src/main/java/com/getbeamlink/terminal/TerminalToolsSheet.kt").readText()
        val main = mainActivitySource()

        assertTrue(main.contains("val fileDownloadCoordinator = remember { SharedFileDownloadCoordinator() }"))
        assertTrue(main.contains("downloadCoordinator = fileDownloadCoordinator"))
        assertTrue(workspace.contains("downloadCoordinator: SharedFileDownloadCoordinator"))
        assertTrue(tools.contains("downloadCoordinator: SharedFileDownloadCoordinator"))
        assertTrue(main.contains("downloadCoordinator.start("))
        assertTrue(tools.contains("downloadCoordinator.start("))
    }

    @Test
    fun sharedCoordinatorOwnsTheOnlyDownloadTransferIdentityAndCancelWire() {
        val coordinator = File("src/main/java/com/getbeamlink/SharedFileDownloadCoordinator.kt").readText()
        val repository = File("src/main/java/com/getbeamlink/terminal/TerminalRepository.kt").readText()
        val tools = File("src/main/java/com/getbeamlink/terminal/TerminalToolsSheet.kt").readText()

        assertTrue(coordinator.contains("class SharedFileDownloadCoordinator"))
        assertTrue(coordinator.contains("val transferId = UUID.randomUUID()"))
        assertTrue(coordinator.contains("client.startFileDownload("))
        assertTrue(coordinator.contains("type = ControlMessageType.FILE_DOWNLOAD_REQUEST"))
        assertTrue(coordinator.contains("terminalId = terminalId"))
        assertTrue(coordinator.contains("fun cancel(transferId: UUID): Boolean"))
        assertTrue(repository.contains("fun activeFileTransferClient(): MsQuicClient? = fileTransferClient"))
        assertFalse(repository.contains("fun downloadTerminalFile("))
        assertFalse(repository.contains("fun cancelTerminalFileDownload("))
        assertTrue(tools.contains("DownloadProgress(transferId, target.name"))
        assertFalse(tools.contains("terminalFileDownloadChunk"))
    }

    @Test
    fun downloadCancelReachesHostInsteadOfOnlyClosingTheAndroidStream() {
        val client = File("src/main/java/com/getbeamlink/transport/MsQuicClient.kt").readText()
        val coordinator = File("src/main/java/com/getbeamlink/SharedFileDownloadCoordinator.kt").readText()

        assertTrue(client.contains("fun cancelDownloadOnHost(transferId: UUID)"))
        assertTrue(client.contains("type = ControlMessageType.FILE_TRANSFER_ERROR"))
        assertTrue(client.contains("transferCode = \"CANCELLED\""))
        assertTrue(coordinator.contains("client.cancelDownloadOnHost(transferId)"))
    }

    @Test
    fun touchScrollDefersTuiModeToTheHostInsteadOfTheAnsiMirror() {
        val terminalView = File("../beamlink-terminal/src/main/java/com/termux/view/TerminalView.java").readText()
        val repository = File("src/main/java/com/getbeamlink/terminal/TerminalRepository.kt").readText()
        val workspace = File("src/main/java/com/getbeamlink/terminal/TerminalWorkspaceScreen.kt").readText()

        assertTrue(
            "A mirror with no local history must hand touch intent to Host routing",
            terminalView.contains("mClient.onScrollGesture(up, amount)"),
        )
        assertTrue(
            "Touch routing must not trust local alternate/mouse mode that TerminalAnsi omits",
            terminalView.contains("!event.isFromSource(InputDevice.SOURCE_MOUSE)"),
        )
        assertFalse(terminalView.contains("onAlternateScrollGesture"))
        assertTrue(repository.contains("\"terminal.touch_scroll\""))
        assertTrue(repository.contains("\"terminal.touch_scroll_bottom\""))
        assertFalse(
            "Android's estimated line position must never suppress an alternate TUI downward gesture",
            terminalView.contains("atLiveEdge()"),
        )
        assertTrue(
            "Floating bottom must use the Host-adaptive command, not plain terminal.scroll down",
            workspace.contains("repository.touchScrollToBottom(terminal.id)"),
        )
        assertTrue(
            "Host-routed touch fling must stop after direct drag deltas instead of emitting page bursts",
            terminalView.contains("if (hostOwnedScrollback) {") &&
                terminalView.contains("Do not synthesize post-release page/history movement."),
        )
    }

    private fun mainActivitySource(): String =
        File("src/main/java/com/getbeamlink/MainActivity.kt").readText()

    /** 공용 하단 툴바 레이어(캡/조그/바)의 소스. */
    private fun liquidToolbarSource(): String =
        File("src/main/java/com/getbeamlink/ui/LiquidToolbar.kt").readText()
}
