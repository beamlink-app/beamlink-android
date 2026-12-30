package com.getbeamlink.protocol

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.StandardCharsets
import java.util.UUID

/** FRAME_ACK flow control: the wire contract shared with the Mac host. */
class FrameAckProtocolTest {
    private val sessionId: UUID = UUID.fromString("6f9619ff-8b86-d011-b42d-00c04fc964ff")

    private fun json(encoded: ByteArray): String =
        String(encoded, 4, encoded.size - 4, StandardCharsets.UTF_8)

    private fun framed(json: String): ByteArray {
        val payload = json.toByteArray(StandardCharsets.UTF_8)
        return ByteBuffer.allocate(4 + payload.size).order(ByteOrder.BIG_ENDIAN)
            .putInt(payload.size).put(payload).array()
    }

    @Test
    fun frameAckEncodesTypeAndFrameIdTheWayTheMacDecodesThem() {
        val encoded = ControlCodec.encode(
            ControlMessage(type = ControlMessageType.FRAME_ACK, sessionId = sessionId, frameId = 4242)
        )
        val text = json(encoded)
        assertTrue(text, text.contains("\"type\":\"FRAME_ACK\""))
        assertTrue(text, text.contains("\"frame_id\":4242"))
        assertEquals(4242L, ControlCodec.decode(encoded).frameId)
    }

    @Test
    fun frameAckWithoutAFrameIdIsRejected() {
        assertThrows(ProtocolException.InvalidControlMessage::class.java) {
            ControlMessage(type = ControlMessageType.FRAME_ACK)
        }
    }

    @Test
    fun hostVideoConfigWithTheCapabilityDecodes() {
        val message = ControlCodec.decode(framed(
            """{"codec":"h264","default_fps":60,"default_height":720,"default_width":1182,"frame_ack":true,"protocol_version":3,"target_bitrate_bps":1000000,"type":"VIDEO_CONFIG"}"""
        ))
        assertEquals(true, message.frameAck)
    }

    @Test
    fun olderHostVideoConfigHasNoCapability() {
        val message = ControlCodec.decode(framed(
            """{"codec":"h264","default_fps":60,"default_height":720,"default_width":1182,"protocol_version":3,"target_bitrate_bps":1000000,"type":"VIDEO_CONFIG"}"""
        ))
        assertNull(message.frameAck)
    }

    @Test
    fun startVideoCarriesTheCapabilityUnderSnakeCase() {
        val text = json(ControlCodec.encode(
            ControlMessage(type = ControlMessageType.START_VIDEO, sessionId = sessionId, frameAck = true)
        ))
        assertTrue(text, text.contains("\"frame_ack\":true"))
    }
}
