package com.getbeamlink.protocol

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.util.UUID

/** Pins the v3 terminal wire format on the client side; the golden bytes are
 * shared with the macOS `TerminalProtocolV3Tests`. */
class TerminalProtocolV3Test {
    @Test
    fun protocolVersionIsThree() {
        assertEquals(3, BeamLinkProtocol.PROTOCOL_VERSION)
    }

    @Test
    fun channelTagsDoNotCollide() {
        assertEquals(0x02.toByte(), BeamLinkProtocol.FILE_CHANNEL_TAG)
        assertEquals(0x03.toByte(), BeamLinkProtocol.TERMINAL_CHANNEL_TAG)
    }

    @Test
    fun terminalStreamFrameGoldenVector() {
        val frame = TerminalStreamFrame(
            terminalId = "w1",
            kind = TerminalFrameKind.DELTA,
            seq = 9,
            cols = 80,
            rows = 24,
            payload = byteArrayOf(0x1b, 0x5b, 0x32, 0x4a, 0x68, 0x69),
        )
        val encoded = frame.encode()
        val expected = byteArrayOf(
            0x00, 0x00, 0x00, 0x1c,
            0x00, 0x03,
            0x01,
            0x02,
            0x77, 0x31,
            0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x09,
            0x00, 0x50,
            0x00, 0x18,
            0x00, 0x00, 0x00, 0x06,
            0x1b, 0x5b, 0x32, 0x4a, 0x68, 0x69,
        )
        assertArrayEquals(expected, encoded)
        // The stream framer strips the 4-byte record length before decode.
        val decoded = TerminalStreamFrame.decode(encoded.copyOfRange(4, encoded.size))
        assertEquals(frame, decoded)
    }

    @Test
    fun controlTerminalRequestRequiresPayload() {
        val id = UUID.randomUUID()
        assertThrows(ProtocolException.InvalidControlMessage::class.java) {
            ControlMessage(type = ControlMessageType.TERMINAL_REQUEST, requestId = id)
        }
        ControlMessage(
            type = ControlMessageType.TERMINAL_REQUEST,
            requestId = id,
            terminalPayload = "{\"type\":\"terminal.list\"}",
        )
    }

    @Test
    fun terminalMessagesRoundTripThroughCodec() {
        val id = UUID.randomUUID()
        val payload = "{\"type\":\"terminal.create\",\"cols\":80}"
        val request = ControlMessage(
            type = ControlMessageType.TERMINAL_REQUEST,
            requestId = id,
            terminalPayload = payload,
        )
        val decoded = ControlCodec.decode(ControlCodec.encode(request))
        assertEquals(request, decoded)
        assertEquals(payload, decoded.terminalPayload)
    }

    @Test
    fun terminalEventNeedsNoRequestId() {
        ControlMessage(
            type = ControlMessageType.TERMINAL_EVENT,
            terminalPayload = "{\"type\":\"agent.status\",\"terminalId\":\"w1\",\"status\":\"blocked\"}",
        )
    }

    @Test
    fun terminalStreamLifecycleNeedsNoFields() {
        ControlMessage(type = ControlMessageType.TERMINAL_STREAM_START)
        ControlMessage(type = ControlMessageType.TERMINAL_STREAM_STOP)
    }
}
