package com.getbeamlink

import android.app.Activity
import android.graphics.PixelFormat
import android.os.Looper
import android.view.ViewGroup
import com.getbeamlink.protocol.ControlMessage
import com.getbeamlink.protocol.ControlMessageType
import com.getbeamlink.protocol.VideoDatagram
import com.getbeamlink.transport.BaseTransport
import com.getbeamlink.transport.ManualEndpoint
import com.getbeamlink.transport.TransportState
import com.getbeamlink.video.DecoderProfile
import com.getbeamlink.video.VideoFrame
import java.time.Duration
import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class RemoteSurfaceViewFrameAckTest {
    private val sessionId: UUID = UUID.fromString("00112233-4455-6677-8899-aabbccddeeff")

    /** Records FRAME_ACKs the way MsQuicClient would send them. */
    private class AckRecordingTransport(override val frameAckEnabled: Boolean) : BaseTransport() {
        val acked = CopyOnWriteArrayList<Long>()
        val controls = CopyOnWriteArrayList<ControlMessageType>()

        override fun connect(endpoint: ManualEndpoint) {
            this.endpoint = endpoint
            transition(TransportState.CONNECTING)
            transition(TransportState.CONNECTED)
        }

        override fun sendControlMessage(message: ControlMessage) {
            controls += message.type
        }
        override fun sendVideoDatagram(datagram: VideoDatagram) = Unit
        override fun disconnect() = transition(TransportState.DISCONNECTED)

        override fun acknowledgeVideoFrame(sessionId: UUID?, frameId: Long) {
            acked += frameId
        }
    }

    private fun remoteSurface(transport: AckRecordingTransport): RemoteSurfaceView {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        return RemoteSurfaceView(activity).apply {
            configureDecoder(DecoderProfile(width = 640, height = 360), showLatencyOverlay = false)
            activity.addContentView(this, ViewGroup.LayoutParams(640, 360))
            bindControlClient(transport, sessionId)
        }
    }

    private fun frame(id: Long) = VideoFrame(
        sessionId = sessionId,
        streamId = 1,
        frameId = id,
        timestampUs = id * 16_666,
        flags = 0,
        payload = ByteArray(64),
    )

    private fun awaitAcks(transport: AckRecordingTransport, count: Int) {
        val deadline = System.currentTimeMillis() + 5_000
        while (transport.acked.size < count && System.currentTimeMillis() < deadline) {
            Thread.sleep(10)
        }
    }

    @Test
    fun everyFrameTheDecoderThreadHandlesIsAcknowledgedInOrder() {
        val transport = AckRecordingTransport(frameAckEnabled = true).apply {
            connect(ManualEndpoint("127.0.0.1", 49_200, "test-fingerprint"))
        }
        val view = remoteSurface(transport)

        // No decoder is ready in this test (no surface), so every frame takes the
        // placeholder path; it must still be acknowledged or the host's window fills.
        (1L..5L).forEach { view.acceptVideoFrame(frame(it)) }
        awaitAcks(transport, 5)

        assertEquals(listOf(1L, 2L, 3L, 4L, 5L), transport.acked.toList())
    }

    @Test
    fun framesKeepFlowingWhenTheTransportHasNoFrameAck() {
        val transport = AckRecordingTransport(frameAckEnabled = false).apply {
            connect(ManualEndpoint("127.0.0.1", 49_200, "test-fingerprint"))
        }
        val view = remoteSurface(transport)

        (1L..3L).forEach { view.acceptVideoFrame(frame(it)) }
        awaitAcks(transport, 3)

        // The view always reports; the transport decides whether anything is sent.
        assertTrue(transport.acked.containsAll(listOf(1L, 2L, 3L)))
    }

    private fun keyframeRequests(transport: AckRecordingTransport) =
        transport.controls.count { it == ControlMessageType.REQUEST_KEYFRAME }

    private fun connected(frameAck: Boolean) = AckRecordingTransport(frameAckEnabled = frameAck).apply {
        connect(ManualEndpoint("127.0.0.1", 49_200, "test-fingerprint"))
    }

    @Test
    fun aKeyframeRequestHeldBackByTheIntervalGoesOutOnceItPasses() {
        val transport = connected(frameAck = true)
        val view = remoteSurface(transport)
        val mainLooper = shadowOf(Looper.getMainLooper())

        // A new surface reports created and changed back to back. The second
        // request follows the decoder rebuild and falls inside the 1 s interval.
        view.surfaceCreated(view.holder)
        view.surfaceChanged(view.holder, PixelFormat.RGBA_8888, 640, 360)
        assertEquals(1, keyframeRequests(transport))

        mainLooper.idleFor(Duration.ofMillis(990))
        assertEquals("still inside the interval", 1, keyframeRequests(transport))
        mainLooper.idleFor(Duration.ofMillis(20))
        assertEquals("sent once the interval passed", 2, keyframeRequests(transport))

        mainLooper.idleFor(Duration.ofSeconds(5))
        assertEquals("only one request was waiting", 2, keyframeRequests(transport))
    }

    @Test
    fun aRequestThatGoesOutCancelsTheWaitingOne() {
        val transport = connected(frameAck = true)
        val view = remoteSurface(transport)
        val mainLooper = shadowOf(Looper.getMainLooper())

        view.surfaceCreated(view.holder)
        view.surfaceChanged(view.holder, PixelFormat.RGBA_8888, 640, 360)
        mainLooper.idleFor(Duration.ofMillis(500))
        // A stream reset asks right away and covers the waiting request.
        view.resetVideoStreamState()
        assertEquals(2, keyframeRequests(transport))

        mainLooper.idleFor(Duration.ofSeconds(5))
        assertEquals(2, keyframeRequests(transport))
    }

    @Test
    fun withoutFrameAckARequestInsideTheIntervalIsStillDropped() {
        val transport = connected(frameAck = false)
        val view = remoteSurface(transport)
        val mainLooper = shadowOf(Looper.getMainLooper())

        view.surfaceCreated(view.holder)
        view.surfaceChanged(view.holder, PixelFormat.RGBA_8888, 640, 360)
        mainLooper.idleFor(Duration.ofSeconds(5))

        // Older hosts still send a keyframe every 2 s, which repairs the picture.
        assertEquals(1, keyframeRequests(transport))
    }
}
