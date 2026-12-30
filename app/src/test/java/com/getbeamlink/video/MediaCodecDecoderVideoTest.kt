package com.getbeamlink.video

import com.getbeamlink.protocol.DatagramFlags
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.UUID

class MediaCodecDecoderVideoTest {
    private val sessionId: UUID = UUID.fromString("00112233-4455-6677-8899-aabbccddeeff")

    @Test
    fun annexBFixtureWithSpsPpsAndIdrDecodesThroughMediaCodecWrapper() {
        val fakeDecoder = FakeH264FrameDecoder()
        val sink = FakeRenderSink()
        val decoder = MediaCodecDecoder(fakeDecoder, sink)
        val frame = frame(
            frameId = 1,
            flags = DatagramFlags.KEYFRAME or DatagramFlags.CONFIG or DatagramFlags.FRAME_START or DatagramFlags.FRAME_END,
            payload = annexBIdrFixture(),
        )

        val result = decoder.decode(frame)

        assertTrue(result.decoded)
        assertTrue(decoder.isDecoderReady)
        assertEquals(listOf(1L), fakeDecoder.submittedFrameIds)
        assertEquals(1, sink.renderedFrameCount)
        assertEquals(1L, sink.lastRenderedFrameId)
    }

    @Test
    fun decoderWaitsForKeyframeWithConfigurationBeforeSubmittingFrames() {
        val fakeDecoder = FakeH264FrameDecoder()
        val sink = FakeRenderSink()
        val decoder = MediaCodecDecoder(fakeDecoder, sink)
        val nonIdr = frame(
            frameId = 1,
            flags = DatagramFlags.FRAME_START or DatagramFlags.FRAME_END,
            payload = annexBNonIdrFixture(),
        )

        val result = decoder.decode(nonIdr)

        assertFalse(result.decoded)
        assertEquals(DecodeSkipReason.WAITING_FOR_IDR_WITH_CONFIG, result.skippedReason)
        assertEquals(emptyList<Long>(), fakeDecoder.submittedFrameIds)
        assertEquals(0, sink.renderedFrameCount)
    }

    @Test
    fun droppedInitialConfigReArmsTheStartupGateInsteadOfStayingReady() {
        // MediaCodec can refuse the input buffer for the very config/IDR that
        // unlocks the gate. The payload never reached the codec, so the gate
        // must close again: staying ready let every following P-frame decode
        // against a missing decoder. The next config/IDR opens it for real.
        val fakeDecoder = DroppingFirstFrameDecoder()
        val sink = FakeRenderSink()
        val decoder = MediaCodecDecoder(fakeDecoder, sink)

        val droppedConfig = decoder.decode(
            frame(
                frameId = 1,
                flags = DatagramFlags.KEYFRAME or DatagramFlags.CONFIG or DatagramFlags.FRAME_START or DatagramFlags.FRAME_END,
                payload = annexBIdrFixture(),
            ),
        )
        assertTrue("fixture must simulate codec refusing the config frame", droppedConfig.inputDropped)
        assertFalse("a refused config must not leave the decoder ready", decoder.isDecoderReady)

        val skippedPFrame = decoder.decode(
            frame(
                frameId = 2,
                flags = DatagramFlags.FRAME_START or DatagramFlags.FRAME_END,
                payload = annexBNonIdrFixture(),
            ),
        )
        assertEquals(DecodeSkipReason.WAITING_FOR_IDR_WITH_CONFIG, skippedPFrame.skippedReason)
        assertEquals(emptyList<Long>(), fakeDecoder.submittedFrameIds)

        decoder.decode(
            frame(
                frameId = 3,
                flags = DatagramFlags.KEYFRAME or DatagramFlags.CONFIG or DatagramFlags.FRAME_START or DatagramFlags.FRAME_END,
                payload = annexBIdrFixture(),
            ),
        )
        assertTrue("an accepted config opens the gate again", decoder.isDecoderReady)

        val acceptedPFrame = decoder.decode(
            frame(
                frameId = 4,
                flags = DatagramFlags.FRAME_START or DatagramFlags.FRAME_END,
                payload = annexBNonIdrFixture(),
            ),
        )
        assertEquals(listOf(3L, 4L), fakeDecoder.submittedFrameIds)
        assertTrue(acceptedPFrame.decoded || acceptedPFrame.skippedReason == null)
    }

    /** Test double whose codec refuses the very first input buffer, then
     *  accepts everything afterwards (decode yields no output; the wrapper's
     *  gate logic is what is under test). */
    private class DroppingFirstFrameDecoder : H264FrameDecoder {
        val submittedFrameIds = mutableListOf<Long>()
        private var firstFrame = true
        private var dropped = false

        override fun decode(frame: VideoFrame): DecodedVideoFrame? {
            if (firstFrame) {
                firstFrame = false
                dropped = true
                return null
            }
            submittedFrameIds += frame.frameId
            return null
        }

        override fun consumeInputDropped(): Boolean = dropped.also { dropped = false }

        override fun close() = Unit
    }

    @Test
    fun annexBParserSplitsNalUnitsByStartCodes() {
        val units = AnnexBH264.splitNalUnits(annexBIdrFixture())

        assertEquals(listOf(H264NalType.SPS, H264NalType.PPS, H264NalType.IDR), units.map { it.type })
    }

    @Test
    fun videoBitstreamDetectsHevcConfigurationFrame() {
        val frame = frame(
            frameId = 2,
            flags = DatagramFlags.KEYFRAME or DatagramFlags.CONFIG or DatagramFlags.FRAME_START or DatagramFlags.FRAME_END,
            payload = annexBHevcIdrFixture(),
        )

        assertEquals(VideoCodec.HEVC, VideoBitstream.detectCodec(frame.payload))
        assertTrue(VideoBitstream.hasDecoderConfig(frame, VideoCodec.HEVC))
    }

    private fun frame(frameId: Long, flags: Int, payload: ByteArray): VideoFrame = VideoFrame(
        sessionId = sessionId,
        streamId = 1,
        frameId = frameId,
        timestampUs = frameId * 1_000,
        flags = flags,
        payload = payload,
    )

    private fun annexBIdrFixture(): ByteArray = byteArrayOf(
        0x00, 0x00, 0x00, 0x01, 0x67, 0x42, 0x00, 0x1F, 0xE5.toByte(), 0x00,
        0x00, 0x00, 0x01, 0x68, 0xCE.toByte(), 0x3C, 0x80.toByte(),
        0x00, 0x00, 0x01, 0x65, 0x88.toByte(), 0x84.toByte(), 0x21,
    )

    private fun annexBNonIdrFixture(): ByteArray = byteArrayOf(
        0x00, 0x00, 0x01, 0x41, 0x9A.toByte(), 0x22,
    )

    private fun annexBHevcIdrFixture(): ByteArray = byteArrayOf(
        0x00, 0x00, 0x00, 0x01, 0x40, 0x01,
        0x00, 0x00, 0x00, 0x01, 0x42, 0x01,
        0x00, 0x00, 0x00, 0x01, 0x44, 0x01,
        0x00, 0x00, 0x00, 0x01, 0x26, 0x01, 0x88.toByte(),
    )
}
