package com.getbeamlink

import android.app.Activity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import com.getbeamlink.protocol.InputEventType
import com.getbeamlink.transport.FakeTransport
import com.getbeamlink.transport.ManualEndpoint
import java.util.UUID
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.Shadows.shadowOf

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class RemoteSurfaceViewBehaviorTest {
    @Test
    fun tapMovesMacPointerAndClicksAtRawTouchCoordinate() {
        val surface = remoteSurface(width = 1_000, height = 1_000)
        val transport = connectedTransport()
        val sessionId = UUID.randomUUID()
        surface.bindControlClient(transport, sessionId)

        surface.jogMouse(100.0, 200.0)
        val messagesBeforeTap = transport.sentControlMessages.size
        surface.dispatchTouch(MotionEvent.ACTION_DOWN, x = 900f, y = 900f, eventTimeMs = 0L)
        surface.dispatchTouch(MotionEvent.ACTION_UP, x = 900f, y = 900f, eventTimeMs = 100L)

        val clickMessages = transport.sentControlMessages.drop(messagesBeforeTap)
        assertEquals(
            listOf(InputEventType.MOUSE_MOVE, InputEventType.MOUSE_DOWN, InputEventType.MOUSE_UP),
            clickMessages.map { it.eventType },
        )
        clickMessages.forEach { message ->
            assertEquals("tap should click at touched remote x", 0.9, message.x ?: -1.0, 0.0001)
            assertEquals("tap should click at touched remote y", 0.9, message.y ?: -1.0, 0.0001)
        }
    }

    @Test
    fun secondTapWithinDoubleTapWindowSendsDoubleClickCount() {
        val surface = remoteSurface(width = 1_000, height = 1_000)
        val transport = connectedTransport()
        val sessionId = UUID.randomUUID()
        surface.bindControlClient(transport, sessionId)

        surface.dispatchTouch(MotionEvent.ACTION_DOWN, x = 500f, y = 500f, eventTimeMs = 0L)
        surface.dispatchTouch(MotionEvent.ACTION_UP, x = 500f, y = 500f, eventTimeMs = 80L)
        surface.dispatchTouch(MotionEvent.ACTION_DOWN, x = 505f, y = 505f, eventTimeMs = 180L)
        surface.dispatchTouch(MotionEvent.ACTION_UP, x = 505f, y = 505f, eventTimeMs = 230L)

        val clickMessages = transport.sentControlMessages.filter {
            it.eventType == InputEventType.MOUSE_DOWN || it.eventType == InputEventType.MOUSE_UP
        }
        assertEquals(4, clickMessages.size)
        assertEquals(1, clickMessages[0].clickCount)
        assertEquals(1, clickMessages[1].clickCount)
        assertEquals(2, clickMessages[2].clickCount)
        assertEquals(2, clickMessages[3].clickCount)
    }

    @Test
    fun longTapMovesMacPointerAndRightClicksAtRawTouchCoordinate() {
        val surface = remoteSurface(width = 1_000, height = 1_000)
        val transport = connectedTransport()
        val sessionId = UUID.randomUUID()
        surface.bindControlClient(transport, sessionId)

        surface.jogMouse(-150.0, 100.0)
        val messagesBeforeTap = transport.sentControlMessages.size
        surface.dispatchTouch(MotionEvent.ACTION_DOWN, x = 100f, y = 100f, eventTimeMs = 0L)
        Thread.sleep(500L)
        surface.dispatchTouch(MotionEvent.ACTION_UP, x = 100f, y = 100f, eventTimeMs = 700L)

        val clickMessages = transport.sentControlMessages.drop(messagesBeforeTap)
        assertEquals(
            listOf(InputEventType.MOUSE_MOVE, InputEventType.MOUSE_DOWN, InputEventType.MOUSE_UP),
            clickMessages.map { it.eventType },
        )
        clickMessages.forEach { message ->
            assertEquals("long tap should right-click at touched remote x", 0.1, message.x ?: -1.0, 0.0001)
            assertEquals("long tap should right-click at touched remote y", 0.1, message.y ?: -1.0, 0.0001)
        }
        assertEquals(1, clickMessages[1].button)
        assertEquals(1, clickMessages[2].button)
    }

    @Test
    fun directTapDoesNotMoveVirtualPointer() {
        val surface = remoteSurface(width = 1_000, height = 1_000)
        val transport = connectedTransport()
        val sessionId = UUID.randomUUID()
        surface.bindControlClient(transport, sessionId)

        surface.jogMouse(100.0, 200.0)
        surface.dispatchTouch(MotionEvent.ACTION_DOWN, x = 900f, y = 900f, eventTimeMs = 0L)
        surface.dispatchTouch(MotionEvent.ACTION_UP, x = 900f, y = 900f, eventTimeMs = 100L)
        surface.leftClickAtPointer()

        val pointerClickMessages = transport.sentControlMessages.takeLast(3)
        assertEquals(
            listOf(InputEventType.MOUSE_MOVE, InputEventType.MOUSE_DOWN, InputEventType.MOUSE_UP),
            pointerClickMessages.map { it.eventType },
        )
        pointerClickMessages.forEach { message ->
            assertEquals("direct tap must not move virtual pointer x", 0.6, message.x ?: -1.0, 0.0001)
            assertEquals("direct tap must not move virtual pointer y", 0.7, message.y ?: -1.0, 0.0001)
        }
    }

    @Test
    fun surfaceViewViewerGesturesCanBeDisabled() {
        val surface = remoteSurface(width = 1_000, height = 1_000)
        val transport = connectedTransport()
        val sessionId = UUID.randomUUID()
        surface.bindControlClient(transport, sessionId)

        val gestureModeMethod = RemoteSurfaceView::class.java.methods.firstOrNull {
            it.name == "setViewerGestureHandlingEnabled"
        }
        assertTrue(
            "ControlScreen must be able to disable SurfaceView viewer gestures so Compose is the single gesture owner",
            gestureModeMethod != null,
        )
        gestureModeMethod!!.invoke(surface, false)

        surface.dispatchTouch(MotionEvent.ACTION_DOWN, x = 900f, y = 900f, eventTimeMs = 0L)
        surface.dispatchTouch(MotionEvent.ACTION_MOVE, x = 950f, y = 950f, eventTimeMs = 100L)
        surface.dispatchTouch(MotionEvent.ACTION_UP, x = 950f, y = 950f, eventTimeMs = 150L)

        assertTrue(
            "disabled SurfaceView viewer gestures must not send host mouse events",
            transport.sentControlMessages.none { it.eventType != null },
        )
    }

    @Test
    fun zoomedJogUsesRenderedViewerPixelsForHostPointerCoordinates() {
        val surface = remoteSurface(width = 1_000, height = 1_000)
        val transport = connectedTransport()
        val sessionId = UUID.randomUUID()
        surface.bindControlClient(transport, sessionId)
        surface.configureDecoder(
            com.getbeamlink.video.DecoderProfile(width = 1_000, height = 1_000),
            showLatencyOverlay = false,
        )
        surface.setPointerViewportScale(3f)

        surface.jogMouse(300.0, -300.0)
        surface.leftClickAtPointer()

        val clickMessages = transport.sentControlMessages.filter { it.eventType != null }
        assertEquals(
            listOf(InputEventType.MOUSE_MOVE, InputEventType.MOUSE_DOWN, InputEventType.MOUSE_UP),
            clickMessages.map { it.eventType },
        )
        clickMessages.forEach { message ->
            assertEquals("Zoomed jog should convert 300 visible px to 100 remote px on x", 0.6, message.x ?: -1.0, 0.0001)
            assertEquals("Zoomed jog should convert 300 visible px to 100 remote px on y", 0.4, message.y ?: -1.0, 0.0001)
        }
    }

    @Test
    fun committedSoftKeyboardTextIsForwardedAsUnicodeTextInput() {
        val surface = remoteSurface(width = 1_000, height = 1_000)
        val transport = connectedTransport()
        val sessionId = UUID.randomUUID()
        surface.bindControlClient(transport, sessionId)

        val inputConnection = surface.onCreateInputConnection(EditorInfo())
        inputConnection.commitText("한글 Abc !@#", 1)

        val message = transport.sentControlMessages.single()
        assertEquals(InputEventType.TEXT_INPUT, message.eventType)
        assertEquals("한글 Abc !@#", message.text)
    }

    @Test
    fun recompositionAfterPunctuationCommitDoesNotReplayCommittedText() {
        // On-device Samsung IME sequence for typing "a.a": the punctuation is
        // committed, then the next keystroke recomposes the whole word —
        // setComposingText("a.a") reaches back over the committed "a.".
        val surface = remoteSurface(width = 1_000, height = 1_000)
        val transport = connectedTransport()
        val sessionId = UUID.randomUUID()
        surface.bindControlClient(transport, sessionId)
        val inputConnection = surface.onCreateInputConnection(EditorInfo())

        inputConnection.setComposingText("a", 1)
        inputConnection.finishComposingText()
        inputConnection.commitText(".", 1)
        inputConnection.finishComposingText()
        inputConnection.setComposingText("a.a", 1)

        val textMessages = transport.sentControlMessages.filter {
            it.eventType == InputEventType.TEXT_INPUT
        }
        assertEquals(listOf("a", ".", "a"), textMessages.map { it.text })
    }

    @Test
    fun repeatedCommitOfSameTextIsNotSwallowedByTailMatching() {
        // The mirror tail must never eat genuinely new input: committing the
        // same character twice in a row must type it twice.
        val surface = remoteSurface(width = 1_000, height = 1_000)
        val transport = connectedTransport()
        val sessionId = UUID.randomUUID()
        surface.bindControlClient(transport, sessionId)
        val inputConnection = surface.onCreateInputConnection(EditorInfo())

        inputConnection.commitText("a", 1)
        inputConnection.commitText("a", 1)

        val textMessages = transport.sentControlMessages.filter {
            it.eventType == InputEventType.TEXT_INPUT
        }
        assertEquals(listOf("a", "a"), textMessages.map { it.text })
    }

    @Test
    fun zoomedViewportTapMapsViewerCoordinateToRemoteHostCoordinate() {
        val surface = remoteSurface(width = 1_000, height = 1_000)
        val transport = connectedTransport()
        val sessionId = UUID.randomUUID()
        surface.bindControlClient(transport, sessionId)

        surface.leftClickAtViewportPoint(
            viewportX = 750f,
            viewportY = 250f,
            transform = RemoteSurfaceViewport(
                offsetX = -500f,
                offsetY = -500f,
                renderedWidth = 2_000f,
                renderedHeight = 2_000f,
            ),
        )

        val clickMessages = transport.sentControlMessages
        assertEquals(
            listOf(InputEventType.MOUSE_MOVE, InputEventType.MOUSE_DOWN, InputEventType.MOUSE_UP),
            clickMessages.map { it.eventType },
        )
        clickMessages.forEach { message ->
            assertEquals(0.625, message.x ?: -1.0, 0.0001)
            assertEquals(0.375, message.y ?: -1.0, 0.0001)
        }
    }

    @Test
    fun normalizedClickSendsMapperCoordinateWithoutViewportRemapping() {
        val surface = remoteSurface(width = 1_000, height = 1_000)
        val transport = connectedTransport()
        val sessionId = UUID.randomUUID()
        surface.bindControlClient(transport, sessionId)

        surface.leftClickAtNormalized(0.5298811793327332, 0.46747830510139465)

        val clickMessages = transport.sentControlMessages
        assertEquals(
            listOf(InputEventType.MOUSE_MOVE, InputEventType.MOUSE_DOWN, InputEventType.MOUSE_UP),
            clickMessages.map { it.eventType },
        )
        clickMessages.forEach { message ->
            assertEquals(0.5298811793327332, message.x ?: -1.0, 0.0000001)
            assertEquals(0.46747830510139465, message.y ?: -1.0, 0.0000001)
        }
    }

    @Test
    fun zoomedSurfaceViewTouchMapsThroughViewportTransformBeforeClickingHost() {
        val surface = remoteSurface(width = 1_000, height = 1_000)
        val transport = connectedTransport()
        val sessionId = UUID.randomUUID()
        surface.bindControlClient(transport, sessionId)

        val transformMethod = RemoteSurfaceView::class.java.methods.firstOrNull {
            it.name == "setTouchViewportTransform"
        }
        assertTrue(
            "RemoteSurfaceView touch events must be mapped through the active Compose viewport transform when zoomed",
            transformMethod != null,
        )
        transformMethod!!.invoke(surface, -500f, -250f, 2f)

        surface.dispatchTouch(MotionEvent.ACTION_DOWN, x = 600f, y = 250f, eventTimeMs = 0L)
        surface.dispatchTouch(MotionEvent.ACTION_UP, x = 600f, y = 250f, eventTimeMs = 100L)

        val clickMessages = transport.sentControlMessages
        assertEquals(
            listOf(InputEventType.MOUSE_MOVE, InputEventType.MOUSE_DOWN, InputEventType.MOUSE_UP),
            clickMessages.map { it.eventType },
        )
        clickMessages.forEach { message ->
            assertEquals("zoomed SurfaceView touch x should include pan offset and zoom scale", 0.6, message.x ?: -1.0, 0.0001)
            assertEquals("zoomed SurfaceView touch y should preserve the touched rendered-surface coordinate", 0.25, message.y ?: -1.0, 0.0001)
        }
    }

    @Test
    fun zoomedSurfaceViewDragReportsViewportPixelDeltaForVirtualPointerControl() {
        val surface = remoteSurface(width = 1_000, height = 1_000)
        val dragDeltas = mutableListOf<Pair<Float, Float>>()
        val dragCallbackSetter = RemoteSurfaceView::class.java.methods.firstOrNull {
            it.name == "setOnViewportPointerDragChanged"
        }
        val transformMethod = RemoteSurfaceView::class.java.methods.firstOrNull {
            it.name == "setTouchViewportTransform"
        }
        assertTrue(
            "RemoteSurfaceView must expose a viewport-delta drag callback for zoomed pointer control",
            dragCallbackSetter != null,
        )
        assertTrue(
            "RemoteSurfaceView must expose the active viewport touch transform",
            transformMethod != null,
        )
        dragCallbackSetter!!.invoke(surface, { dx: Float, dy: Float -> dragDeltas += dx to dy })
        transformMethod!!.invoke(surface, -500f, -250f, 2f)

        surface.dispatchTouch(MotionEvent.ACTION_DOWN, x = 100f, y = 100f, eventTimeMs = 0L)
        surface.dispatchTouch(MotionEvent.ACTION_MOVE, x = 160f, y = 130f, eventTimeMs = 100L)
        surface.dispatchTouch(MotionEvent.ACTION_UP, x = 160f, y = 130f, eventTimeMs = 140L)

        assertTrue("dragging the zoomed SurfaceView should delegate virtual pointer movement to ControlScreen", dragDeltas.isNotEmpty())
        assertEquals("x drag delta must be viewport pixels after zoom", 120f, dragDeltas.last().first, 0.0001f)
        assertEquals("y drag delta must be viewport pixels after zoom", 60f, dragDeltas.last().second, 0.0001f)
    }

    @Test
    fun aspectFitViewportTapMapsVisibleRightEdgeToRemoteRightEdge() {
        val surface = remoteSurface(width = 1_280, height = 720)
        val transport = connectedTransport()
        val sessionId = UUID.randomUUID()
        surface.bindControlClient(transport, sessionId)

        surface.leftClickAtViewportPoint(
            viewportX = 1_200f,
            viewportY = 337.5f,
            transform = RemoteSurfaceViewport(
                offsetX = 0f,
                offsetY = 0f,
                renderedWidth = 1_200f,
                renderedHeight = 675f,
            ),
        )

        val clickMessages = transport.sentControlMessages
        assertEquals(
            listOf(InputEventType.MOUSE_MOVE, InputEventType.MOUSE_DOWN, InputEventType.MOUSE_UP),
            clickMessages.map { it.eventType },
        )
        clickMessages.forEach { message ->
            assertEquals("visible right edge should click host right edge", 1.0, message.x ?: -1.0, 0.0001)
            assertEquals("visible center y should click host center y", 0.5, message.y ?: -1.0, 0.0001)
        }
    }

    @Test
    fun aspectFitZoomedJogUsesVisibleSurfaceScaleForPointerClick() {
        val surface = remoteSurface(width = 1_280, height = 720)
        val transport = connectedTransport()
        val sessionId = UUID.randomUUID()
        surface.bindControlClient(transport, sessionId)
        surface.configureDecoder(
            com.getbeamlink.video.DecoderProfile(width = 1_280, height = 720),
            showLatencyOverlay = false,
        )
        surface.setPointerViewportScale(1_200f / 1_280f * 2f)

        surface.jogMouse(1_200.0, 0.0)
        surface.leftClickAtPointer()

        val clickMessages = transport.sentControlMessages.filter { it.eventType != null }
        assertEquals(
            listOf(InputEventType.MOUSE_MOVE, InputEventType.MOUSE_DOWN, InputEventType.MOUSE_UP),
            clickMessages.map { it.eventType },
        )
        clickMessages.forEach { message ->
            assertEquals("zoomed jog should reach host right edge using visible aspect-fit scale", 1.0, message.x ?: -1.0, 0.0001)
            assertEquals(0.5, message.y ?: -1.0, 0.0001)
        }
    }

    @Test
    fun syncedVirtualPointerClickUsesVisibleZoomedViewportCoordinate() {
        val surface = remoteSurface(width = 1_280, height = 720)
        val transport = connectedTransport()
        val sessionId = UUID.randomUUID()
        surface.bindControlClient(transport, sessionId)
        surface.configureDecoder(
            com.getbeamlink.video.DecoderProfile(width = 1_280, height = 720),
            showLatencyOverlay = false,
        )

        surface.setVirtualPointerPosition(0.25, 0.50)
        surface.leftClickAtPointer()

        val clickMessages = transport.sentControlMessages.filter { it.eventType != null }
        assertEquals(
            listOf(InputEventType.MOUSE_MOVE, InputEventType.MOUSE_DOWN, InputEventType.MOUSE_UP),
            clickMessages.map { it.eventType },
        )
        clickMessages.forEach { message ->
            assertEquals("synced virtual pointer x must be the host click x", 0.25, message.x ?: -1.0, 0.0001)
            assertEquals("synced virtual pointer y must be the host click y", 0.50, message.y ?: -1.0, 0.0001)
        }
    }

    @Test
    fun virtualPointerMoveDoesNotSendHostJogBeforePointerClick() {
        val surface = remoteSurface(width = 1_000, height = 1_000)
        val transport = connectedTransport()
        val sessionId = UUID.randomUUID()
        surface.bindControlClient(transport, sessionId)

        surface.moveVirtualPointerBy(-500.0, -500.0)

        assertTrue(transport.sentControlMessages.isEmpty())

        surface.leftClickAtPointer()

        val clickMessages = transport.sentControlMessages
        assertEquals(
            listOf(InputEventType.MOUSE_MOVE, InputEventType.MOUSE_DOWN, InputEventType.MOUSE_UP),
            clickMessages.map { it.eventType },
        )
        clickMessages.forEach { message ->
            assertEquals(0.0, message.x ?: -1.0, 0.0001)
            assertEquals(0.0, message.y ?: -1.0, 0.0001)
        }
    }

    @Test
    fun composingSoftKeyboardTextIsForwardedBeforeCommit() {
        val surface = remoteSurface(width = 1_000, height = 1_000)
        val transport = connectedTransport()
        val sessionId = UUID.randomUUID()
        surface.bindControlClient(transport, sessionId)

        val inputConnection = surface.onCreateInputConnection(EditorInfo())
        inputConnection.setComposingText("ㅎ", 1)
        inputConnection.setComposingText("하", 1)
        inputConnection.commitText("한", 1)

        val textMessages = transport.sentControlMessages.filter { it.eventType == InputEventType.TEXT_INPUT }
        assertEquals(listOf("ㅎ", "하", "한"), textMessages.map { it.text })
    }

    @Test
    fun specialKeyInputForwardsActiveModifierFlags() {
        val surface = remoteSurface(width = 1_000, height = 1_000)
        val transport = connectedTransport()
        val sessionId = UUID.randomUUID()
        surface.bindControlClient(transport, sessionId)

        surface.pressSpecialKey(KeyEvent.KEYCODE_TAB, modifierFlags = 10)

        val keyMessages = transport.sentControlMessages.filter {
            it.eventType == InputEventType.KEY_DOWN || it.eventType == InputEventType.KEY_UP
        }
        assertEquals(listOf(InputEventType.KEY_DOWN, InputEventType.KEY_UP), keyMessages.map { it.eventType })
        keyMessages.forEach { message ->
            assertEquals(61, message.keyCode)
            assertEquals(10, message.modifierFlags)
        }
    }

    @Test
    fun externalModifierFlagsApplyToNextSpecialKeyAndNotifyConsumed() {
        val surface = remoteSurface(width = 1_000, height = 1_000)
        val transport = connectedTransport()
        val sessionId = UUID.randomUUID()
        var consumedCount = 0
        surface.bindControlClient(transport, sessionId)
        surface.onExternalModifierKeyUsed = { consumedCount += 1 }
        surface.setExternalModifierFlags(MODIFIER_CTRL)

        surface.pressSpecialKey(KeyEvent.KEYCODE_C, modifierFlags = 0)
        surface.pressSpecialKey(KeyEvent.KEYCODE_V, modifierFlags = 0)

        val keyMessages = transport.sentControlMessages.filter {
            it.eventType == InputEventType.KEY_DOWN || it.eventType == InputEventType.KEY_UP
        }
        assertEquals(
            listOf(
                InputEventType.KEY_DOWN,
                InputEventType.KEY_UP,
                InputEventType.KEY_DOWN,
                InputEventType.KEY_UP,
            ),
            keyMessages.map { it.eventType },
        )
        keyMessages.take(2).forEach { message ->
            assertEquals(KeyEvent.KEYCODE_C, message.keyCode)
            assertEquals(MODIFIER_CTRL, message.modifierFlags)
        }
        keyMessages.drop(2).forEach { message ->
            assertEquals(KeyEvent.KEYCODE_V, message.keyCode)
            assertEquals("one-shot modifier must not leak to the next immediate key", 0, message.modifierFlags)
        }
        assertEquals("one-shot modifier should be consumed after a non-modifier key", 1, consumedCount)
    }

    @Test
    fun lockedExternalModifierFlagsRemainAfterKeyUse() {
        val surface = remoteSurface(width = 1_000, height = 1_000)
        val transport = connectedTransport()
        val sessionId = UUID.randomUUID()
        var consumedCount = 0
        surface.bindControlClient(transport, sessionId)
        surface.onExternalModifierKeyUsed = { consumedCount += 1 }
        surface.setExternalModifierFlags(pendingFlags = 0, lockedFlags = MODIFIER_META)

        surface.pressSpecialKey(KeyEvent.KEYCODE_A, modifierFlags = 0)
        surface.pressSpecialKey(KeyEvent.KEYCODE_B, modifierFlags = 0)

        val keyMessages = transport.sentControlMessages.filter {
            it.eventType == InputEventType.KEY_DOWN || it.eventType == InputEventType.KEY_UP
        }
        assertEquals(4, keyMessages.size)
        keyMessages.forEach { message ->
            assertEquals(MODIFIER_META, message.modifierFlags)
        }
        assertEquals("locked modifier should not be consumed by key use", 0, consumedCount)
    }

    @Test
    fun externalModifierFlagsStayThroughHardwareKeyUpBeforeConsumed() {
        val surface = remoteSurface(width = 1_000, height = 1_000)
        val transport = connectedTransport()
        val sessionId = UUID.randomUUID()
        var consumedCount = 0
        surface.bindControlClient(transport, sessionId)
        surface.onExternalModifierKeyUsed = { consumedCount += 1 }
        surface.setExternalModifierFlags(MODIFIER_META)

        surface.onKeyDown(KeyEvent.KEYCODE_A, KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_A))
        surface.onKeyUp(KeyEvent.KEYCODE_A, KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_A))

        val keyMessages = transport.sentControlMessages.filter {
            it.eventType == InputEventType.KEY_DOWN || it.eventType == InputEventType.KEY_UP
        }
        assertEquals(listOf(InputEventType.KEY_DOWN, InputEventType.KEY_UP), keyMessages.map { it.eventType })
        keyMessages.forEach { message ->
            assertEquals(KeyEvent.KEYCODE_A, message.keyCode)
            assertEquals(MODIFIER_META, message.modifierFlags)
        }
        assertEquals("one-shot modifier should be consumed after hardware key up", 1, consumedCount)
    }

    @Test
    fun oneShotExternalModifierDoesNotLeakToOverlappingHardwareKey() {
        val surface = remoteSurface(width = 1_000, height = 1_000)
        val transport = connectedTransport()
        val sessionId = UUID.randomUUID()
        var consumedCount = 0
        surface.bindControlClient(transport, sessionId)
        surface.onExternalModifierKeyUsed = { consumedCount += 1 }
        surface.setExternalModifierFlags(MODIFIER_META)

        surface.onKeyDown(KeyEvent.KEYCODE_F1, KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_F1))
        surface.onKeyDown(KeyEvent.KEYCODE_F2, KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_F2))
        surface.onKeyUp(KeyEvent.KEYCODE_F2, KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_F2))
        surface.onKeyUp(KeyEvent.KEYCODE_F1, KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_F1))

        val keyMessages = transport.sentControlMessages.filter {
            it.eventType == InputEventType.KEY_DOWN || it.eventType == InputEventType.KEY_UP
        }
        assertEquals(
            listOf(
                InputEventType.KEY_DOWN,
                InputEventType.KEY_DOWN,
                InputEventType.KEY_UP,
                InputEventType.KEY_UP,
            ),
            keyMessages.map { it.eventType },
        )
        assertEquals(MODIFIER_META, keyMessages[0].modifierFlags)
        assertEquals("one-shot modifier must not leak to a second key before the first key is released", 0, keyMessages[1].modifierFlags)
        assertEquals(0, keyMessages[2].modifierFlags)
        assertEquals(MODIFIER_META, keyMessages[3].modifierFlags)
        assertEquals(1, consumedCount)
    }

    @Test
    fun theBackAndVolumeKeysAreLeftToThePhone() {
        val surface = remoteSurface(width = 1_000, height = 1_000)
        val transport = connectedTransport()
        surface.bindControlClient(transport, UUID.randomUUID())

        listOf(KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_VOLUME_UP).forEach { key ->
            assertEquals(false, surface.onKeyDown(key, KeyEvent(KeyEvent.ACTION_DOWN, key)))
            assertEquals(false, surface.onKeyUp(key, KeyEvent(KeyEvent.ACTION_UP, key)))
        }
        assertEquals(
            emptyList<InputEventType>(),
            transport.sentControlMessages.mapNotNull { it.eventType }
                .filter { it == InputEventType.KEY_DOWN || it == InputEventType.KEY_UP },
        )
    }

    @Test
    fun lockedExternalModifierFlagsApplyAcrossMultipleHardwareKeysWithoutConsumption() {
        val surface = remoteSurface(width = 1_000, height = 1_000)
        val transport = connectedTransport()
        val sessionId = UUID.randomUUID()
        var consumedCount = 0
        surface.bindControlClient(transport, sessionId)
        surface.onExternalModifierKeyUsed = { consumedCount += 1 }
        surface.setExternalModifierFlags(pendingFlags = 0, lockedFlags = MODIFIER_CTRL)

        surface.onKeyDown(KeyEvent.KEYCODE_A, KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_A))
        surface.onKeyUp(KeyEvent.KEYCODE_A, KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_A))
        surface.onKeyDown(KeyEvent.KEYCODE_B, KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_B))
        surface.onKeyUp(KeyEvent.KEYCODE_B, KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_B))

        val keyMessages = transport.sentControlMessages.filter {
            it.eventType == InputEventType.KEY_DOWN || it.eventType == InputEventType.KEY_UP
        }
        assertEquals(
            listOf(
                InputEventType.KEY_DOWN,
                InputEventType.KEY_UP,
                InputEventType.KEY_DOWN,
                InputEventType.KEY_UP,
            ),
            keyMessages.map { it.eventType },
        )
        keyMessages.forEach { message ->
            assertEquals(MODIFIER_CTRL, message.modifierFlags)
        }
        assertEquals("locked modifier should stay active until toolbar tap unlocks it", 0, consumedCount)
    }

    @Test
    fun committedSingleTextWithExternalModifierSendsModifiedKeyEvents() {
        val surface = remoteSurface(width = 1_000, height = 1_000)
        val transport = connectedTransport()
        val sessionId = UUID.randomUUID()
        var consumedCount = 0
        surface.bindControlClient(transport, sessionId)
        surface.onExternalModifierKeyUsed = { consumedCount += 1 }
        surface.setExternalModifierFlags(MODIFIER_CTRL)

        val inputConnection = surface.onCreateInputConnection(EditorInfo())
        inputConnection.commitText("c", 1)

        val keyMessages = transport.sentControlMessages.filter {
            it.eventType == InputEventType.KEY_DOWN || it.eventType == InputEventType.KEY_UP
        }
        assertEquals(listOf(InputEventType.KEY_DOWN, InputEventType.KEY_UP), keyMessages.map { it.eventType })
        keyMessages.forEach { message ->
            assertEquals(KeyEvent.KEYCODE_C, message.keyCode)
            assertEquals(MODIFIER_CTRL, message.modifierFlags)
        }
        assertTrue("modified committed text must not be sent as plain text", transport.sentControlMessages.none { it.text == "c" })
        assertEquals(1, consumedCount)
    }

    @Test
    fun oneShotExternalModifierIsConsumedBySoftKeyboardDelete() {
        val surface = remoteSurface(width = 1_000, height = 1_000)
        val transport = connectedTransport()
        val sessionId = UUID.randomUUID()
        var consumedCount = 0
        surface.bindControlClient(transport, sessionId)
        surface.onExternalModifierKeyUsed = { consumedCount += 1 }
        surface.setExternalModifierFlags(MODIFIER_CTRL)

        val inputConnection = surface.onCreateInputConnection(EditorInfo())
        inputConnection.deleteSurroundingText(1, 0)
        surface.pressSpecialKey(KeyEvent.KEYCODE_V, modifierFlags = 0)

        val keyMessages = transport.sentControlMessages.filter {
            it.eventType == InputEventType.KEY_DOWN || it.eventType == InputEventType.KEY_UP
        }
        assertEquals(
            listOf(
                InputEventType.KEY_DOWN,
                InputEventType.KEY_UP,
                InputEventType.KEY_DOWN,
                InputEventType.KEY_UP,
            ),
            keyMessages.map { it.eventType },
        )
        keyMessages.take(2).forEach { message ->
            assertEquals(KeyEvent.KEYCODE_DEL, message.keyCode)
            assertEquals(MODIFIER_CTRL, message.modifierFlags)
        }
        keyMessages.drop(2).forEach { message ->
            assertEquals(KeyEvent.KEYCODE_V, message.keyCode)
            assertEquals("one-shot modifier must not leak after soft keyboard delete", 0, message.modifierFlags)
        }
        assertEquals(1, consumedCount)
    }

    @Test
    fun zoomedViewerPointerMovementUsesRemoteFrameSizeForVirtualPointerClick() {
        val surface = remoteSurface(width = 3_000, height = 3_000)
        val transport = connectedTransport()
        val sessionId = UUID.randomUUID()
        surface.bindControlClient(transport, sessionId)
        surface.configureDecoder(
            com.getbeamlink.video.DecoderProfile(width = 1_000, height = 1_000),
            showLatencyOverlay = false,
        )
        surface.setRemoteDisplaySize(1_000f, 1_000f)

        surface.jogMouse(-500.0, -500.0)
        assertTrue(transport.sentControlMessages.none { it.eventType != null })

        surface.leftClickAtPointer()

        val clickMessages = transport.sentControlMessages.filter { it.eventType != null }
        assertEquals(
            listOf(InputEventType.MOUSE_MOVE, InputEventType.MOUSE_DOWN, InputEventType.MOUSE_UP),
            clickMessages.map { it.eventType },
        )
        clickMessages.forEach { message ->
            assertEquals(
                "Zoomed viewer panning must let the virtual pointer reach the remote left edge",
                0.0,
                message.x ?: -1.0,
                0.0001,
            )
            assertEquals(
                "Zoomed viewer panning must let the virtual pointer reach the remote top edge",
                0.0,
                message.y ?: -1.0,
                0.0001,
            )
        }
    }

    @Test
    fun repeatedJogToViewportTopLeftClicksAtRemoteFrameBoundary() {
        val surface = remoteSurface(width = 3_000, height = 3_000)
        val transport = connectedTransport()
        val sessionId = UUID.randomUUID()
        surface.bindControlClient(transport, sessionId)
        surface.configureDecoder(
            com.getbeamlink.video.DecoderProfile(width = 1_000, height = 1_000),
            showLatencyOverlay = false,
        )
        surface.setRemoteDisplaySize(1_000f, 1_000f)

        repeat(8) {
            surface.jogMouse(-125.0, -125.0)
        }

        assertTrue(
            "Jogging the viewer pointer must not send host events until an explicit pointer click",
            transport.sentControlMessages.none { it.eventType != null },
        )

        surface.leftClickAtPointer()

        val clickMessages = transport.sentControlMessages.filter { it.eventType != null }
        assertEquals(
            listOf(InputEventType.MOUSE_MOVE, InputEventType.MOUSE_DOWN, InputEventType.MOUSE_UP),
            clickMessages.map { it.eventType },
        )
        clickMessages.forEach { message ->
            assertEquals("Repeated left jog should clamp to remote host x=0", 0.0, message.x ?: -1.0, 0.0001)
            assertEquals("Repeated up jog should clamp to remote host y=0", 0.0, message.y ?: -1.0, 0.0001)
        }
    }

    @Test
    fun jogMouseDoesNotSendHostEventBeforePointerClick() {
        val surface = remoteSurface(width = 1_000, height = 1_000)
        val transport = connectedTransport()
        val sessionId = UUID.randomUUID()
        surface.bindControlClient(transport, sessionId)

        surface.jogMouse(-500.0, -500.0)

        assertTrue(transport.sentControlMessages.isEmpty())

        surface.leftClickAtPointer()

        val clickMessages = transport.sentControlMessages
        assertEquals(
            listOf(InputEventType.MOUSE_MOVE, InputEventType.MOUSE_DOWN, InputEventType.MOUSE_UP),
            clickMessages.map { it.eventType },
        )
        clickMessages.forEach { message ->
            assertEquals(0.0, message.x ?: -1.0, 0.0001)
            assertEquals(0.0, message.y ?: -1.0, 0.0001)
        }
    }

    @Test
    fun pointerDragSendsMouseDownMoveAndMouseUpAtVirtualPointer() {
        val surface = remoteSurface(width = 1_000, height = 1_000)
        val transport = connectedTransport()
        val sessionId = UUID.randomUUID()
        surface.bindControlClient(transport, sessionId)

        surface.jogMouse(100.0, 200.0)
        surface.beginPointerDrag()
        surface.jogMouse(100.0, 0.0)
        surface.updatePointerDrag()
        surface.endPointerDrag()

        val messages = transport.sentControlMessages.filter { it.eventType != null }
        assertEquals(
            listOf(
                InputEventType.MOUSE_MOVE,
                InputEventType.MOUSE_DOWN,
                InputEventType.MOUSE_MOVE,
                InputEventType.MOUSE_UP,
            ),
            messages.map { it.eventType },
        )
        assertEquals(0.6, messages[0].x ?: -1.0, 0.0001)
        assertEquals(0.7, messages[0].y ?: -1.0, 0.0001)
        assertEquals(0.6, messages[1].x ?: -1.0, 0.0001)
        assertEquals(0.7, messages[1].y ?: -1.0, 0.0001)
        assertEquals(0.7, messages[2].x ?: -1.0, 0.0001)
        assertEquals(0.7, messages[2].y ?: -1.0, 0.0001)
        assertEquals(0.7, messages[3].x ?: -1.0, 0.0001)
        assertEquals(0.7, messages[3].y ?: -1.0, 0.0001)
        assertEquals(0, messages[1].button)
        assertEquals(0, messages[3].button)
    }

    @Test
    fun pointerDragSendsImmediateMouseMoveAtProvidedHostCoordinate() {
        val surface = remoteSurface(width = 1_000, height = 1_000)
        val transport = connectedTransport()
        val sessionId = UUID.randomUUID()
        surface.bindControlClient(transport, sessionId)

        surface.setVirtualPointerPosition(0.6, 0.7)
        surface.beginPointerDrag()
        surface.dragPointerToNormalized(0.8, 0.4)
        surface.endPointerDrag()

        val messages = transport.sentControlMessages.filter { it.eventType != null }
        assertEquals(
            listOf(
                InputEventType.MOUSE_MOVE,
                InputEventType.MOUSE_DOWN,
                InputEventType.MOUSE_MOVE,
                InputEventType.MOUSE_UP,
            ),
            messages.map { it.eventType },
        )
        assertEquals("drag begin should press at the current pointer x", 0.6, messages[1].x ?: -1.0, 0.0001)
        assertEquals("drag begin should press at the current pointer y", 0.7, messages[1].y ?: -1.0, 0.0001)
        assertEquals("drag move must use the newly computed host x immediately", 0.8, messages[2].x ?: -1.0, 0.0001)
        assertEquals("drag move must use the newly computed host y immediately", 0.4, messages[2].y ?: -1.0, 0.0001)
        assertEquals("drag release should release at the last dragged x", 0.8, messages[3].x ?: -1.0, 0.0001)
        assertEquals("drag release should release at the last dragged y", 0.4, messages[3].y ?: -1.0, 0.0001)
    }

    @Test
    fun pointerDragTouchMoveDoesNotSendTapClickOnTouchUp() {
        val surface = remoteSurface(width = 1_000, height = 1_000)
        val transport = connectedTransport()
        val sessionId = UUID.randomUUID()
        surface.bindControlClient(transport, sessionId)

        surface.setVirtualPointerPosition(0.5, 0.5)
        surface.beginPointerDrag()
        surface.dispatchTouch(MotionEvent.ACTION_DOWN, x = 500f, y = 500f, eventTimeMs = 0L)
        surface.dispatchTouch(MotionEvent.ACTION_MOVE, x = 700f, y = 500f, eventTimeMs = 100L)
        surface.dispatchTouch(MotionEvent.ACTION_UP, x = 700f, y = 500f, eventTimeMs = 120L)
        surface.endPointerDrag()

        val messages = transport.sentControlMessages.filter { it.eventType != null }
        assertEquals(
            listOf(
                InputEventType.MOUSE_MOVE,
                InputEventType.MOUSE_DOWN,
                InputEventType.MOUSE_MOVE,
                InputEventType.MOUSE_UP,
            ),
            messages.map { it.eventType },
        )
        assertEquals("touch drag should move the pressed host pointer", 0.7, messages[2].x ?: -1.0, 0.0001)
        assertEquals("touch up during pointer drag must not synthesize a tap click", 1, messages.count { it.eventType == InputEventType.MOUSE_DOWN })
    }

    @Test
    fun pointerDragDoesNotSendWithoutRealSessionId() {
        val surface = remoteSurface(width = 1_000, height = 1_000)
        val transport = connectedTransport()
        surface.bindControlClient(transport, sessionId = null)

        surface.beginPointerDrag()
        surface.updatePointerDrag()
        surface.endPointerDrag()

        assertTrue("host drag must not send input without a real session id", transport.sentControlMessages.isEmpty())
    }

    @Test
    fun pointerDragReleasesBeforeControlClientUnbind() {
        val surface = remoteSurface(width = 1_000, height = 1_000)
        val transport = connectedTransport()
        val sessionId = UUID.randomUUID()
        surface.bindControlClient(transport, sessionId)

        surface.beginPointerDrag()
        surface.bindControlClient(client = null, sessionId = null)
        surface.endPointerDrag()

        val messages = transport.sentControlMessages.filter { it.eventType != null }
        assertEquals(
            listOf(InputEventType.MOUSE_MOVE, InputEventType.MOUSE_DOWN, InputEventType.MOUSE_UP),
            messages.map { it.eventType },
        )
        assertEquals(0, messages[1].button)
        assertEquals(0, messages[2].button)
    }

    @Test
    fun pointerDragReleasesOldTransportBeforeControlClientRebind() {
        val surface = remoteSurface(width = 1_000, height = 1_000)
        val oldTransport = connectedTransport()
        val newTransport = connectedTransport()
        surface.bindControlClient(oldTransport, UUID.randomUUID())

        surface.beginPointerDrag()
        surface.bindControlClient(newTransport, UUID.randomUUID())
        surface.endPointerDrag()

        val oldMessages = oldTransport.sentControlMessages.filter { it.eventType != null }
        assertEquals(
            listOf(InputEventType.MOUSE_MOVE, InputEventType.MOUSE_DOWN, InputEventType.MOUSE_UP),
            oldMessages.map { it.eventType },
        )
        assertEquals(0, oldMessages[1].button)
        assertEquals(0, oldMessages[2].button)
        assertTrue("new transport must not receive the release for an old drag", newTransport.sentControlMessages.isEmpty())
    }

    @Test
    fun pointerDragReleasesWhenSurfaceIsDestroyed() {
        val surface = remoteSurface(width = 1_000, height = 1_000)
        val transport = connectedTransport()
        val sessionId = UUID.randomUUID()
        surface.bindControlClient(transport, sessionId)

        surface.beginPointerDrag()
        surface.surfaceDestroyed(surface.holder)

        val messages = transport.sentControlMessages.filter { it.eventType != null }
        assertEquals(
            listOf(InputEventType.MOUSE_MOVE, InputEventType.MOUSE_DOWN, InputEventType.MOUSE_UP),
            messages.map { it.eventType },
        )
        assertEquals(0, messages[1].button)
        assertEquals(0, messages[2].button)
    }

    @Test
    fun keyboardEditorModeStaysOnUntilRemoteFocusClears() {
        val surface = remoteSurface(width = 1_000, height = 1_000)

        assertFalse(surface.onCheckIsTextEditor())
        surface.openKeyboard()
        shadowOf(android.os.Looper.getMainLooper()).idle()
        assertTrue(surface.onCheckIsTextEditor())

        surface.dispatchTouch(MotionEvent.ACTION_DOWN, x = 500f, y = 500f, eventTimeMs = 0L)

        assertTrue(surface.onCheckIsTextEditor())
        surface.hideKeyboard()
        shadowOf(android.os.Looper.getMainLooper()).idle()

        assertFalse(surface.onCheckIsTextEditor())
    }

    @Test
    fun remoteTextFocusCanHideKeyboardAfterItWasShown() {
        val surface = remoteSurface(width = 1_000, height = 1_000)

        surface.openKeyboard()
        shadowOf(android.os.Looper.getMainLooper()).idle()
        assertTrue(surface.onCheckIsTextEditor())

        surface.hideKeyboard()
        shadowOf(android.os.Looper.getMainLooper()).idle()

        assertFalse(surface.onCheckIsTextEditor())
    }

    @Test
    fun scrollJogSendsVerticalWheelAtPointerWithoutMovingIt() {
        val surface = remoteSurface(width = 1_000, height = 1_000)
        val transport = connectedTransport()
        surface.bindControlClient(transport, UUID.randomUUID())
        surface.setVirtualPointerPosition(0.4, 0.6)

        surface.scrollAtPointerBy(deltaXPx = 0f, deltaYPx = 40f)

        val scroll = transport.sentControlMessages.single { it.eventType == InputEventType.MOUSE_SCROLL }
        assertEquals("scroll must happen at the virtual pointer x", 0.4, scroll.x ?: -1.0, 0.0001)
        assertEquals("scroll must happen at the virtual pointer y", 0.6, scroll.y ?: -1.0, 0.0001)
        assertTrue("jogging down must scroll down", (scroll.scrollDeltaY ?: 0.0) < 0.0)
        assertEquals("a vertical jog must not scroll horizontally", 0.0, scroll.scrollDeltaX ?: -1.0, 0.0001)

        // The pointer must stay where the user aimed it, so a following click
        // lands on the same spot.
        surface.leftClickAtPointer()
        val click = transport.sentControlMessages.last { it.eventType == InputEventType.MOUSE_DOWN }
        assertEquals(0.4, click.x ?: -1.0, 0.0001)
        assertEquals(0.6, click.y ?: -1.0, 0.0001)
    }

    @Test
    fun scrollJogSendsHorizontalWheelForHorizontalMovement() {
        val surface = remoteSurface(width = 1_000, height = 1_000)
        val transport = connectedTransport()
        surface.bindControlClient(transport, UUID.randomUUID())

        surface.scrollAtPointerBy(deltaXPx = 40f, deltaYPx = 0f)

        val scroll = transport.sentControlMessages.single { it.eventType == InputEventType.MOUSE_SCROLL }
        assertTrue("jogging right must scroll right", (scroll.scrollDeltaX ?: 0.0) < 0.0)
        assertEquals("a horizontal jog must not scroll vertically", 0.0, scroll.scrollDeltaY ?: -1.0, 0.0001)
    }

    @Test
    fun scrollJogSmallerThanOneUnitSendsNothingRatherThanAZeroDelta() {
        val surface = remoteSurface(width = 1_000, height = 1_000)
        val transport = connectedTransport()
        surface.bindControlClient(transport, UUID.randomUUID())

        surface.scrollAtPointerBy(deltaXPx = 0f, deltaYPx = 0.01f)

        assertTrue(
            "a sub-unit jog would round to zero on the host, so it must not be sent",
            transport.sentControlMessages.none { it.eventType == InputEventType.MOUSE_SCROLL },
        )
    }

    @Test
    fun repeatedSubUnitScrollJogsAccumulateUntilTheyScroll() {
        val surface = remoteSurface(width = 1_000, height = 1_000)
        val transport = connectedTransport()
        surface.bindControlClient(transport, UUID.randomUUID())

        repeat(200) { surface.scrollAtPointerBy(deltaXPx = 0f, deltaYPx = 0.01f) }

        assertTrue(
            "a slow jog must still scroll once the remainder adds up to a whole unit",
            transport.sentControlMessages.any { it.eventType == InputEventType.MOUSE_SCROLL },
        )
    }

    @Test
    fun resettingTheScrollAccumulatorDropsTheCarriedRemainder() {
        val surface = remoteSurface(width = 1_000, height = 1_000)
        val transport = connectedTransport()
        surface.bindControlClient(transport, UUID.randomUUID())

        repeat(40) { surface.scrollAtPointerBy(deltaXPx = 0f, deltaYPx = 0.01f) }
        surface.resetPointerScrollAccumulator()
        surface.scrollAtPointerBy(deltaXPx = 0f, deltaYPx = 0.01f)

        assertTrue(
            "a new gesture must not inherit the previous gesture's remainder",
            transport.sentControlMessages.none { it.eventType == InputEventType.MOUSE_SCROLL },
        )
    }

    private fun remoteSurface(width: Int, height: Int): RemoteSurfaceView {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        return RemoteSurfaceView(activity).apply {
            configureDecoder(
                com.getbeamlink.video.DecoderProfile(width = width, height = height),
                showLatencyOverlay = false,
            )
            // Pointer deltas normalize against the HOST DISPLAY size, which in
            // production arrives via MONITOR_LIST — the decoder profile no
            // longer implies it.
            setRemoteDisplaySize(width.toFloat(), height.toFloat())
            activity.addContentView(this, ViewGroup.LayoutParams(width, height))
            measure(
                android.view.View.MeasureSpec.makeMeasureSpec(width, android.view.View.MeasureSpec.EXACTLY),
                android.view.View.MeasureSpec.makeMeasureSpec(height, android.view.View.MeasureSpec.EXACTLY),
            )
            layout(0, 0, width, height)
        }
    }

    private fun connectedTransport(): FakeTransport =
        FakeTransport().apply {
            connect(ManualEndpoint("127.0.0.1", 49_200, "test-fingerprint"))
        }

    private fun RemoteSurfaceView.dispatchTouch(action: Int, x: Float, y: Float, eventTimeMs: Long) {
        val event = MotionEvent.obtain(0L, eventTimeMs, action, x, y, 0)
        try {
            onTouchEvent(event)
        } finally {
            event.recycle()
        }
    }

    private companion object {
        private const val MODIFIER_CTRL = 1 shl 1
        private const val MODIFIER_META = 1 shl 3
    }
}
