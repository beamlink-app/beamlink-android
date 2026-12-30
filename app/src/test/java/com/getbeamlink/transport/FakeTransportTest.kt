package com.getbeamlink.transport

import com.getbeamlink.protocol.ControlMessage
import com.getbeamlink.protocol.ControlMessageType
import com.getbeamlink.protocol.DatagramFlags
import com.getbeamlink.protocol.VideoDatagram
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.UUID

class FakeTransportTest {
    private val endpoint = ManualEndpoint(
        host = "192.168.1.10",
        port = 49200,
        certificateFingerprint = "AABBCC",
    )
    private val sessionId = UUID.fromString("00112233-4455-6677-8899-aabbccddeeff")

    @Test
    fun manualEndpointRejectsBlankHostOrFingerprint() {
        assertThrows(IllegalArgumentException::class.java) {
            ManualEndpoint(host = "", port = 49200, certificateFingerprint = "AABB")
        }
        assertThrows(IllegalArgumentException::class.java) {
            ManualEndpoint(host = "host", port = 0, certificateFingerprint = "AABB")
        }
        assertThrows(IllegalArgumentException::class.java) {
            ManualEndpoint(host = "host", port = 49200, certificateFingerprint = "")
        }
    }

    @Test
    fun fakeTransportConnectsOnlyToManualEndpointAndSeparatesControlFromVideo() {
        val transport = FakeTransport()
        val states = mutableListOf<TransportState>()
        transport.setStateHandler { states += it }

        transport.connect(endpoint)

        val hello = ControlMessage(
            type = ControlMessageType.HELLO,
            clientName = "android-test",
            supportsDatagram = true,
            requestedVideoStreamId = 1,
        )
        val video = VideoDatagram.create(
            sessionId = sessionId,
            frameId = 1,
            chunkIndex = 0,
            chunkCount = 1,
            timestampUs = 1_000,
            flags = DatagramFlags.FRAME_START or DatagramFlags.FRAME_END,
            payload = byteArrayOf(1, 2, 3),
        )

        transport.sendControlMessage(hello)
        transport.sendVideoDatagram(video)

        assertEquals(listOf(TransportState.CONNECTING, TransportState.CONNECTED), states)
        assertEquals(endpoint, transport.endpoint)
        assertEquals(listOf(hello), transport.sentControlMessages)
        assertEquals(listOf(video), transport.sentVideoDatagrams)
    }

    @Test
    fun fakeTransportDeliversIncomingControlAndVideoCallbacks() {
        val transport = FakeTransport()
        val receivedControl = mutableListOf<ControlMessage>()
        val receivedVideo = mutableListOf<VideoDatagram>()
        transport.setControlMessageHandler { receivedControl += it }
        transport.setVideoDatagramHandler { receivedVideo += it }
        transport.connect(endpoint)

        val startVideo = ControlMessage(type = ControlMessageType.START_VIDEO, sessionId = sessionId, streamId = 1)
        val video = VideoDatagram.create(
            sessionId = sessionId,
            frameId = 2,
            chunkIndex = 0,
            chunkCount = 1,
            timestampUs = 2_000,
            flags = DatagramFlags.KEYFRAME or DatagramFlags.FRAME_START or DatagramFlags.FRAME_END,
            payload = byteArrayOf(4, 5, 6),
        )

        transport.receiveControlMessage(startVideo)
        transport.receiveVideoDatagram(video)

        assertEquals(listOf(startVideo), receivedControl)
        assertEquals(listOf(video), receivedVideo)
    }

    @Test
    fun fakeTransportRejectsSendsBeforeConnect() {
        val transport = FakeTransport()
        assertFalse(transport.state == TransportState.CONNECTED)

        assertThrows(IllegalStateException::class.java) {
            transport.sendControlMessage(ControlMessage(type = ControlMessageType.REQUEST_KEYFRAME, sessionId = sessionId))
        }
        assertTrue(transport.sentControlMessages.isEmpty())
    }
}
