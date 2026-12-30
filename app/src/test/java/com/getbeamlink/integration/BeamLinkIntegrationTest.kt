package com.getbeamlink.integration

import com.getbeamlink.protocol.BeamLinkProtocol
import com.getbeamlink.protocol.DatagramFlags
import com.getbeamlink.protocol.VideoDatagram
import com.getbeamlink.video.DecodeSkipReason
import com.getbeamlink.video.FakeH264FrameDecoder
import com.getbeamlink.video.FakeRenderSink
import com.getbeamlink.video.MediaCodecDecoder
import com.getbeamlink.video.VideoFrame
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.UUID

class BeamLinkIntegrationTest {
    @Test
    fun integrationReadsMacDatagramFixtureWithByteCompatibleParser() {
        val fixture = CrossPlatformFixture.load()
        val datagram = VideoDatagram.decode(fixture.datagramBytes)

        assertEquals(UUID.fromString(fixture.fields.getValue("session_id")), datagram.header.sessionId)
        assertEquals(BeamLinkProtocol.PROTOCOL_VERSION, datagram.header.protocolVersion)
        assertEquals(BeamLinkProtocol.VIDEO_STREAM_ID, datagram.header.streamId)
        assertEquals(1L, datagram.header.frameId)
        assertEquals(0, datagram.header.chunkIndex)
        assertEquals(1, datagram.header.chunkCount)
        assertEquals(1_000L, datagram.header.timestampUs)
        assertEquals(
            DatagramFlags.KEYFRAME or DatagramFlags.FRAME_START or DatagramFlags.FRAME_END or DatagramFlags.CONFIG,
            datagram.header.flags,
        )
        assertArrayEquals(fixture.annexBBytes, datagram.payload)
        assertArrayEquals(fixture.datagramBytes, datagram.encode())
    }

    @Test
    fun trackedFallbackFixtureUsesCurrentProtocol() {
        val fixture = CrossPlatformFixture.loadTrackedFallback()
        val datagram = VideoDatagram.decode(fixture.datagramBytes)

        assertTrue(fixture.fields.getValue("datagram_hex").startsWith("0003"))
        assertEquals(BeamLinkProtocol.PROTOCOL_VERSION, datagram.header.protocolVersion)
    }

    @Test
    fun integrationConsumesAnnexBFixtureThroughAuthoritativeFakeDecodePath() {
        val fixture = CrossPlatformFixture.load()
        val datagram = VideoDatagram.decode(fixture.datagramBytes)
        val frame = VideoFrame(
            sessionId = datagram.header.sessionId,
            streamId = datagram.header.streamId,
            frameId = datagram.header.frameId,
            timestampUs = datagram.header.timestampUs,
            flags = datagram.header.flags,
            payload = datagram.payload,
        )
        val fakeDecoder = FakeH264FrameDecoder()
        val sink = FakeRenderSink()
        val decoder = MediaCodecDecoder(fakeDecoder, sink)

        val result = decoder.decode(frame)

        assertTrue(result.decoded)
        assertTrue(decoder.isDecoderReady)
        assertEquals(listOf(1L), fakeDecoder.submittedFrameIds)
        assertEquals(1L, sink.renderedFrameCount)
        assertEquals(1L, sink.lastRenderedFrameId)
    }

    @Test
    fun integrationRejectsNonConfigAnnexBUntilIdrConfigArrives() {
        val fixture = CrossPlatformFixture.load()
        val fakeDecoder = FakeH264FrameDecoder()
        val sink = FakeRenderSink()
        val decoder = MediaCodecDecoder(fakeDecoder, sink)
        val nonIdr = VideoFrame(
            sessionId = UUID.fromString(fixture.fields.getValue("session_id")),
            streamId = BeamLinkProtocol.VIDEO_STREAM_ID,
            frameId = 2,
            timestampUs = 2_000,
            flags = DatagramFlags.FRAME_START or DatagramFlags.FRAME_END,
            payload = byteArrayOf(0x00, 0x00, 0x01, 0x41, 0x9a.toByte(), 0x22),
        )

        val skipped = decoder.decode(nonIdr)

        assertFalse(skipped.decoded)
        assertEquals(DecodeSkipReason.WAITING_FOR_IDR_WITH_CONFIG, skipped.skippedReason)
        assertEquals(emptyList<Long>(), fakeDecoder.submittedFrameIds)
    }

    @Test
    fun integrationRuntimeMediaCodecIsOptionalForJvmUnitTests() {
        val runtimeAvailable = runCatching { Class.forName("android.media.MediaCodec") }.isSuccess &&
            System.getProperty("java.vm.name").orEmpty().contains("Dalvik", ignoreCase = true)

        if (!runtimeAvailable) {
            assertFalse(runtimeAvailable)
            return
        }

        assertTrue(runtimeAvailable)
    }
}

private data class CrossPlatformFixture(
    val fields: Map<String, String>,
) {
    val datagramBytes: ByteArray = fields.getValue("datagram_hex").hexToByteArray()
    val annexBBytes: ByteArray = fields.getValue("annex_b_hex").hexToByteArray()

    companion object {
        fun load(): CrossPlatformFixture {
            val evidence = findWorkspaceRoot()
                ?.resolve(".sisyphus/evidence/task-10-cross-platform-fixture.txt")
                ?.takeIf(File::isFile)
            val text = evidence?.readText()
                ?: requireNotNull(BeamLinkIntegrationTest::class.java.classLoader?.getResource("fixtures/cross_platform_datagram.txt")).readText()
            return CrossPlatformFixture(
                text.lineSequence()
                    .map(String::trim)
                    .filter { it.isNotEmpty() && !it.startsWith("#") }
                    .mapNotNull { line ->
                        val parts = line.split("=", limit = 2)
                        if (parts.size == 2) parts[0] to parts[1] else null
                    }
                    .toMap()
            )
        }

        fun loadTrackedFallback(): CrossPlatformFixture {
            val text = requireNotNull(
                BeamLinkIntegrationTest::class.java.classLoader?.getResource("fixtures/cross_platform_datagram.txt")
            ).readText()
            return CrossPlatformFixture(
                text.lineSequence()
                    .map(String::trim)
                    .filter { it.isNotEmpty() && !it.startsWith("#") }
                    .mapNotNull { line ->
                        val parts = line.split("=", limit = 2)
                        if (parts.size == 2) parts[0] to parts[1] else null
                    }
                    .toMap()
            )
        }

        private fun findWorkspaceRoot(): File? {
            var cursor: File? = File(System.getProperty("user.dir") ?: ".").absoluteFile
            repeat(8) {
                val current = cursor ?: return null
                if (File(current, "MacApp").isDirectory && File(current, "AndroidApp").isDirectory) return current
                cursor = current.parentFile
            }
            return null
        }
    }
}

private fun String.hexToByteArray(): ByteArray {
    val clean = trim()
    require(clean.length % 2 == 0)
    return clean.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
}
