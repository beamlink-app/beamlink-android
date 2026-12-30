package com.getbeamlink.protocol

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.charset.StandardCharsets
import java.util.UUID

class BeamLinkProtocolTest {
    private val sessionId: UUID = UUID.fromString("00112233-4455-6677-8899-aabbccddeeff")

    @Test
    fun datagramHeaderRoundTripUsesBigEndianBinaryFormat() {
        val datagram = VideoDatagram.create(
            sessionId = sessionId,
            frameId = 42,
            chunkIndex = 1,
            chunkCount = 2,
            timestampUs = 1_234_567,
            flags = DatagramFlags.KEYFRAME or DatagramFlags.FRAME_END,
            payload = byteArrayOf(0xde.toByte(), 0xad.toByte(), 0xbe.toByte(), 0xef.toByte()),
        )

        val encoded = datagram.encode()
        assertEquals(BeamLinkProtocol.DATAGRAM_HEADER_SIZE + 4, encoded.size)
        assertArrayEquals(byteArrayOf(0x00, 0x03), encoded.copyOfRange(0, 2))
        assertArrayEquals(byteArrayOf(0, 0, 0, 0, 0, 0, 0, 42), encoded.copyOfRange(20, 28))

        val decoded = VideoDatagram.decode(encoded)
        assertEquals(datagram.header, decoded.header)
        assertArrayEquals(datagram.payload, decoded.payload)
    }

    @Test
    fun controlMessagesAreLengthPrefixedAndRoundTrip() {
        val request = ControlMessage(
            type = ControlMessageType.REQUEST_KEYFRAME,
            sessionId = sessionId,
            timestampUs = 9_000,
            reason = "incomplete_frame",
            lastCompleteFrameId = 3,
        )

        val encoded = ControlCodec.encode(request)
        assertTrue(encoded.size > 4)
        val payloadLength = ((encoded[0].toInt() and 0xff) shl 24) or
            ((encoded[1].toInt() and 0xff) shl 16) or
            ((encoded[2].toInt() and 0xff) shl 8) or
            (encoded[3].toInt() and 0xff)
        assertEquals(encoded.size - 4, payloadLength)
        assertEquals(request, ControlCodec.decode(encoded))
    }

    @Test
    fun downloadCancelUsesTheExistingTransferErrorEnvelope() {
        val cancel = ControlMessage(
            type = ControlMessageType.FILE_TRANSFER_ERROR,
            requestId = UUID.randomUUID(),
            direction = "download",
            transferCode = "CANCELLED",
            errorMessage = "cancelled by client",
        )

        val decoded = ControlCodec.decode(ControlCodec.encode(cancel))
        assertEquals(ControlMessageType.FILE_TRANSFER_ERROR, decoded.type)
        assertEquals("download", decoded.direction)
        assertEquals("CANCELLED", decoded.transferCode)
    }

    @Test
    fun terminalScopedDownloadUsesTheExistingFileDownloadRequest() {
        val request = ControlMessage(
            type = ControlMessageType.FILE_DOWNLOAD_REQUEST,
            requestId = UUID.randomUUID(),
            filePath = "/Users/demo/project/archive.tar",
            terminalId = "w-terminal",
        )

        val decoded = ControlCodec.decode(ControlCodec.encode(request))
        assertEquals(ControlMessageType.FILE_DOWNLOAD_REQUEST, decoded.type)
        assertEquals(request.filePath, decoded.filePath)
        assertEquals("w-terminal", decoded.terminalId)
    }

    @Test
    fun telemetryReportRoundTripIncludesClientPerformanceFields() {
        val report = ControlMessage(
            type = ControlMessageType.TELEMETRY_REPORT,
            timestampUs = 1_000_000,
            lastCompleteFrameId = 120,
            completeQueueDepth = 2,
            inflightFrameCount = 1,
            droppedIncompleteCount = 3,
            rttMs = 12,
            jitterMs = 2,
            packetLossPercent = 0.5,
            decodeLatencyMs = 7,
            renderLatencyMs = 4,
            renderedFps = 59.94,
            receivedFps = 60.0,
        )

        val decoded = ControlCodec.decode(ControlCodec.encode(report))
        assertEquals(report, decoded)
        assertEquals(7L, decoded.decodeLatencyMs)
        assertEquals(4L, decoded.renderLatencyMs)
        assertEquals(59.94, decoded.renderedFps!!, 0.0001)
        assertEquals(60.0, decoded.receivedFps!!, 0.0001)
    }

    @Test
    fun telemetryReportOmitsUnavailableClientPerformanceFields() {
        val report = ControlMessage(
            type = ControlMessageType.TELEMETRY_REPORT,
            timestampUs = 1_000_000,
        )

        val encoded = ControlCodec.encode(report)
        val json = String(encoded, 4, encoded.size - 4, StandardCharsets.UTF_8)
        assertFalse(json.contains("decode_latency_ms"))
        assertFalse(json.contains("render_latency_ms"))
        assertFalse(json.contains("rendered_fps"))
        assertFalse(json.contains("received_fps"))

        val decoded = ControlCodec.decode(encoded)
        assertEquals(report, decoded)
        assertNull(decoded.decodeLatencyMs)
        assertNull(decoded.renderLatencyMs)
        assertNull(decoded.renderedFps)
        assertNull(decoded.receivedFps)
    }

    @Test
    fun inputEventControlMessageRoundTrip() {
        val event = ControlMessage(
            type = ControlMessageType.INPUT_EVENT,
            sessionId = sessionId,
            timestampUs = 123_456_789,
            eventType = InputEventType.MOUSE_DOWN,
            x = 0.25,
            y = 0.75,
            button = 1,
            clickCount = 2,
        )

        val decoded = ControlCodec.decode(ControlCodec.encode(event))
        assertEquals(event, decoded)
        assertEquals(2, decoded.clickCount)
    }

    @Test
    fun textFocusChangedControlMessageRoundTrip() {
        val event = ControlMessage(
            type = ControlMessageType.TEXT_FOCUS_CHANGED,
            sessionId = sessionId,
            textFocused = true,
        )

        assertEquals(event, ControlCodec.decode(ControlCodec.encode(event)))
    }

    @Test
    fun clipboardControlMessagesRoundTrip() {
        val requestId = UUID.fromString("11112222-3333-4444-5555-666677778888")
        val set = ControlMessage(
            type = ControlMessageType.CLIPBOARD_SET,
            requestId = requestId,
            clipboardText = "hello clipboard",
            clipboardByteCount = 15,
        )
        val get = ControlMessage(
            type = ControlMessageType.CLIPBOARD_GET,
            requestId = requestId,
        )
        val value = ControlMessage(
            type = ControlMessageType.CLIPBOARD_VALUE,
            requestId = requestId,
            clipboardText = "",
            clipboardByteCount = 0,
        )
        val error = ControlMessage(
            type = ControlMessageType.CLIPBOARD_ERROR,
            requestId = requestId,
            errorMessage = "clipboard too large",
        )

        assertEquals(set, ControlCodec.decode(ControlCodec.encode(set)))
        assertEquals(get, ControlCodec.decode(ControlCodec.encode(get)))
        assertEquals(value, ControlCodec.decode(ControlCodec.encode(value)))
        assertEquals(error, ControlCodec.decode(ControlCodec.encode(error)))
    }

    @Test
    fun clipboardControlMessagesRoundTripUtf8ByteCount() {
        val requestId = UUID.fromString("11112222-3333-4444-5555-666677778888")
        val text = "맥 클립보드"
        val value = ControlMessage(
            type = ControlMessageType.CLIPBOARD_VALUE,
            requestId = requestId,
            clipboardText = text,
            clipboardByteCount = text.toByteArray(StandardCharsets.UTF_8).size,
        )

        assertEquals(value, ControlCodec.decode(ControlCodec.encode(value)))
    }

    @Test
    fun clipboardValidationRejectsMissingRequiredFields() {
        assertThrows(ProtocolException.InvalidControlMessage::class.java) {
            ControlMessage(type = ControlMessageType.CLIPBOARD_GET)
        }
        assertThrows(ProtocolException.InvalidControlMessage::class.java) {
            ControlMessage(type = ControlMessageType.CLIPBOARD_SET, requestId = UUID.randomUUID(), clipboardText = "missing byte count")
        }
        assertThrows(ProtocolException.InvalidControlMessage::class.java) {
            ControlMessage(type = ControlMessageType.CLIPBOARD_VALUE, requestId = UUID.randomUUID(), clipboardByteCount = 1)
        }
        assertThrows(ProtocolException.InvalidControlMessage::class.java) {
            ControlMessage(type = ControlMessageType.CLIPBOARD_ERROR, requestId = UUID.randomUUID())
        }
    }

    @Test
    fun clipboardValidationRejectsMismatchedByteCount() {
        assertThrows(ProtocolException.InvalidControlMessage::class.java) {
            ControlMessage(
                type = ControlMessageType.CLIPBOARD_VALUE,
                requestId = UUID.randomUUID(),
                clipboardText = "맥",
                clipboardByteCount = 1,
            )
        }
    }

    @Test
    fun clipboardValidationRejectsOversizedText() {
        val oversized = "a".repeat(64 * 1024 + 1)

        assertThrows(ProtocolException.InvalidControlMessage::class.java) {
            ControlMessage(
                type = ControlMessageType.CLIPBOARD_SET,
                requestId = UUID.randomUUID(),
                clipboardText = oversized,
                clipboardByteCount = oversized.toByteArray(StandardCharsets.UTF_8).size,
            )
        }
    }

    @Test
    fun monitorControlMessagesRoundTrip() {
        val monitor = ControlMessage(
            type = ControlMessageType.MONITOR_LIST,
            monitorId = "69733251",
            monitorName = "Built-in Display",
            monitorWidth = 3024,
            monitorHeight = 1964,
            monitorX = 0,
            monitorY = 0,
            monitorScale = 2.0,
            monitorPrimary = true,
            monitorSelected = true,
        )
        val snapshot = ControlMessage(
            type = ControlMessageType.MONITOR_LIST,
            monitors = listOf(
                MonitorInfo(
                    id = "69733251",
                    name = "Built-in Display",
                    width = 3024,
                    height = 1964,
                    x = 0,
                    y = 0,
                    scale = 2.0,
                    primary = true,
                    selected = true,
                ),
                MonitorInfo(
                    id = ControlMessage.ALL_MONITORS_ID,
                    name = "All monitors",
                    width = 6048,
                    height = 1964,
                    x = -3024,
                    y = 0,
                    scale = 1.0,
                    primary = false,
                    selected = false,
                ),
            ),
        )
        val select = ControlMessage(type = ControlMessageType.MONITOR_SELECT, monitorId = "69733251")
        val selected = ControlMessage(type = ControlMessageType.MONITOR_SELECTED, monitorId = "69733251")
        val error = ControlMessage(type = ControlMessageType.MONITOR_ERROR, monitorId = "missing", errorMessage = "display not found")

        assertEquals(monitor, ControlCodec.decode(ControlCodec.encode(monitor)))
        assertEquals(snapshot, ControlCodec.decode(ControlCodec.encode(snapshot)))
        assertEquals(select, ControlCodec.decode(ControlCodec.encode(select)))
        assertEquals(selected, ControlCodec.decode(ControlCodec.encode(selected)))
        assertEquals(error, ControlCodec.decode(ControlCodec.encode(error)))
    }

    @Test
    fun monitorListSnapshotRequiresValidEntries() {
        assertThrows(ProtocolException.InvalidControlMessage::class.java) {
            ControlMessage(
                type = ControlMessageType.MONITOR_LIST,
                monitors = listOf(
                    MonitorInfo(id = "", name = "Invalid", width = 1, height = 1, x = 0, y = 0, scale = 1.0, primary = false, selected = false),
                ),
            )
        }
    }

    @Test
    fun allMonitorsControlMessagesRoundTrip() {
        val all = ControlMessage(
            type = ControlMessageType.MONITOR_LIST,
            monitorId = ControlMessage.ALL_MONITORS_ID,
            monitorName = "All monitors",
            monitorWidth = 6048,
            monitorHeight = 1964,
            monitorX = -3024,
            monitorY = 0,
            monitorScale = 1.0,
            monitorPrimary = false,
            monitorSelected = true,
        )
        val selectAll = ControlMessage(type = ControlMessageType.MONITOR_SELECT, monitorId = ControlMessage.ALL_MONITORS_ID)

        assertEquals(all, ControlCodec.decode(ControlCodec.encode(all)))
        assertEquals(selectAll, ControlCodec.decode(ControlCodec.encode(selectAll)))
    }

    @Test
    fun inputEventGoldenVectorDecodes() {
        val message = ControlCodec.decode(GoldenVectorFixture.load().inputEventControl)

        assertEquals(ControlMessageType.INPUT_EVENT, message.type)
        assertEquals(sessionId, message.sessionId)
        assertEquals(123_456_789L, message.timestampUs)
        assertEquals(InputEventType.MOUSE_DOWN, message.eventType)
        assertEquals(0.25, message.x ?: -1.0, 0.0)
        assertEquals(0.75, message.y ?: -1.0, 0.0)
        assertEquals(1, message.button)
    }

    @Test
    fun goldenVectorsAssembleFramesOneAndThreeAndDropFrameTwo() {
        val fixture = GoldenVectorFixture.load()
        assertEquals(sessionId, fixture.sessionId)

        val reassembler = FrameReassembler()
        val assembledIds = mutableListOf<Long>()
        fixture.datagrams.forEach { datagram ->
            assembledIds += reassembler.accept(datagram, arrivalTimestampUs = 0).map { it.frameId }
        }
        val dropped = reassembler.dropExpired(BeamLinkProtocol.INCOMPLETE_FRAME_TIMEOUT_US + 1)

        assertEquals(fixture.expectedAssembledFrameIds, assembledIds)
        assertEquals(fixture.expectedDroppedFrameIds, dropped.map { it.frameId })
        assertEquals(listOf(1L, 3L), reassembler.completeFrames.map { it.frameId })
        assertArrayEquals("F1-OK".toByteArray(StandardCharsets.UTF_8), reassembler.completeFrames[0].payload)
        assertArrayEquals("F3-OK".toByteArray(StandardCharsets.UTF_8), reassembler.completeFrames[1].payload)
        assertEquals(1, reassembler.droppedIncompleteCount)
    }

    @Test
    fun malformedDatagramsAreRejected() {
        val valid = VideoDatagram.create(
            sessionId = sessionId,
            frameId = 1,
            chunkIndex = 0,
            chunkCount = 1,
            timestampUs = 1,
            flags = DatagramFlags.FRAME_START or DatagramFlags.FRAME_END,
            payload = byteArrayOf(1, 2, 3),
        ).encode()

        // v3 is the current protocol, so the wrong-version fixture must be 2.
        val wrongVersion = valid.copyOf()
        wrongVersion[1] = 0x02
        assertEquals(2, assertThrows(ProtocolException.ProtocolVersionMismatch::class.java) {
            VideoDatagram.decode(wrongVersion)
        }.actual)

        val zeroChunkCount = valid.copyOf()
        zeroChunkCount[31] = 0x00
        zeroChunkCount[32] = 0x00
        assertThrows(ProtocolException.ChunkCountZero::class.java) {
            VideoDatagram.decode(zeroChunkCount)
        }

        val payloadMismatch = valid.copyOf()
        payloadMismatch[43] = 0x04
        val error = assertThrows(ProtocolException.PayloadLengthMismatch::class.java) {
            VideoDatagram.decode(payloadMismatch)
        }
        assertEquals(4, error.expected)
        assertEquals(3, error.actual)
    }

    @Test
    fun pairingRequestRoundTrip() {
        val deviceId = UUID.fromString("aabbccdd-1122-3344-5566-778899aabbcc")
        val request = ControlMessage(
            type = ControlMessageType.PAIRING_REQUEST,
            deviceName = "Pixel 8",
            deviceId = deviceId,
            publicKeyFingerprint = "AB:CD:EF:12:34:56",
        )

        val decoded = ControlCodec.decode(ControlCodec.encode(request))
        assertEquals(ControlMessageType.PAIRING_REQUEST, decoded.type)
        assertEquals("Pixel 8", decoded.deviceName)
        assertEquals(deviceId, decoded.deviceId)
        assertEquals("AB:CD:EF:12:34:56", decoded.publicKeyFingerprint)
        assertNull("no QR secret unless set", decoded.pairingSecret)
        assertFalse(
            "an absent secret is not written",
            String(ControlCodec.encode(request), StandardCharsets.UTF_8).contains("pairing_secret"),
        )
    }

    @Test
    fun pairingRequestCarriesTheQrSecret() {
        val request = ControlMessage(
            type = ControlMessageType.PAIRING_REQUEST,
            deviceName = "Pixel 8",
            deviceId = UUID.fromString("aabbccdd-1122-3344-5566-778899aabbcc"),
            publicKeyFingerprint = "AB:CD:EF:12:34:56",
            pairingSecret = "q-r_secret",
        )
        val encoded = ControlCodec.encode(request)
        assertTrue(String(encoded, StandardCharsets.UTF_8).contains("\"pairing_secret\":\"q-r_secret\""))
        assertEquals("q-r_secret", ControlCodec.decode(encoded).pairingSecret)
    }

    @Test
    fun pairingResponseRoundTrip() {
        val response = ControlMessage(
            type = ControlMessageType.PAIRING_RESPONSE,
            accepted = true,
            deviceName = "MacBook Pro",
            message = "Pairing accepted",
        )

        val decoded = ControlCodec.decode(ControlCodec.encode(response))
        assertEquals(ControlMessageType.PAIRING_RESPONSE, decoded.type)
        assertEquals(true, decoded.accepted)
        assertEquals("MacBook Pro", decoded.deviceName)
        assertEquals("Pairing accepted", decoded.message)
    }

    @Test
    fun pairingRejectRoundTrip() {
        val reject = ControlMessage(
            type = ControlMessageType.PAIRING_REJECT,
            reason = "User declined",
        )

        val decoded = ControlCodec.decode(ControlCodec.encode(reject))
        assertEquals(ControlMessageType.PAIRING_REJECT, decoded.type)
        assertEquals("User declined", decoded.reason)
    }

    @Test
    fun pairingRequestValidationRejectsEmptyFields() {
        assertThrows(ProtocolException.InvalidControlMessage::class.java) {
            ControlMessage(
                type = ControlMessageType.PAIRING_REQUEST,
                deviceName = "",
                deviceId = UUID.randomUUID(),
                publicKeyFingerprint = "AB:CD",
            )
        }

        assertThrows(ProtocolException.InvalidControlMessage::class.java) {
            ControlMessage(
                type = ControlMessageType.PAIRING_REQUEST,
                deviceName = "Pixel",
                deviceId = null,
                publicKeyFingerprint = "AB:CD",
            )
        }

        assertThrows(ProtocolException.InvalidControlMessage::class.java) {
            ControlMessage(
                type = ControlMessageType.PAIRING_REQUEST,
                deviceName = "Pixel",
                deviceId = UUID.randomUUID(),
                publicKeyFingerprint = "",
            )
        }
    }

    @Test
    fun pairingResponseValidationRejectsEmptyFields() {
        assertThrows(ProtocolException.InvalidControlMessage::class.java) {
            ControlMessage(
                type = ControlMessageType.PAIRING_RESPONSE,
                accepted = true,
                deviceName = "",
                message = "OK",
            )
        }

        assertThrows(ProtocolException.InvalidControlMessage::class.java) {
            ControlMessage(
                type = ControlMessageType.PAIRING_RESPONSE,
                accepted = false,
                deviceName = "Mac",
                message = "",
            )
        }
    }

    @Test
    fun pairingRejectValidationRejectsEmptyReason() {
        assertThrows(ProtocolException.InvalidControlMessage::class.java) {
            ControlMessage(
                type = ControlMessageType.PAIRING_REJECT,
                reason = "",
            )
        }
    }
}

private data class GoldenVectorFixture(
    val sessionId: UUID,
    val expectedAssembledFrameIds: List<Long>,
    val expectedDroppedFrameIds: List<Long>,
    val datagrams: List<ByteArray>,
    val inputEventControl: ByteArray,
) {
    companion object {
        fun load(): GoldenVectorFixture {
            val resource = requireNotNull(
                BeamLinkProtocolTest::class.java.classLoader?.getResource("protocol/golden_vectors.txt")
            )
            var sessionId: UUID? = null
            var expectedAssembled = emptyList<Long>()
            var expectedDropped = emptyList<Long>()
            val datagrams = mutableListOf<ByteArray>()
            var inputEventControl: ByteArray? = null
            resource.readText().lineSequence()
                .map(String::trim)
                .filter { it.isNotEmpty() && !it.startsWith("#") }
                .forEach { line ->
                    val parts = line.split("=", limit = 2)
                    if (parts.size != 2) return@forEach
                    when (parts[0]) {
                        "session_id" -> sessionId = UUID.fromString(parts[1])
                        "assembled_frame_ids" -> expectedAssembled = parts[1].parseIds()
                        "dropped_frame_ids" -> expectedDropped = parts[1].parseIds()
                        "datagram_hex" -> datagrams += parts[1].hexToByteArray()
                        "control_input_event_hex" -> inputEventControl = parts[1].hexToByteArray()
                    }
                }
            return GoldenVectorFixture(
                sessionId = requireNotNull(sessionId),
                expectedAssembledFrameIds = expectedAssembled,
                expectedDroppedFrameIds = expectedDropped,
                datagrams = datagrams,
                inputEventControl = requireNotNull(inputEventControl),
            )
        }

        private fun String.parseIds(): List<Long> = split(",").filter(String::isNotBlank).map { it.trim().toLong() }

        private fun String.hexToByteArray(): ByteArray {
            require(length % 2 == 0)
            return chunked(2).map { it.toInt(16).toByte() }.toByteArray()
        }
    }
}
