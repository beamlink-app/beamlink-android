package com.getbeamlink.video

import com.getbeamlink.protocol.BeamLinkProtocol
import com.getbeamlink.protocol.DatagramFlags
import com.getbeamlink.protocol.VideoDatagram
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.charset.StandardCharsets
import java.util.UUID

class FrameReassemblerVideoTest {
    private val sessionId: UUID = UUID.fromString("00112233-4455-6677-8899-aabbccddeeff")

    @Test
    fun framesOneAndThreeCompleteWhileFrameTwoMissingChunkDropsAfterTimeout() {
        val reassembler = FrameReassembler()
        val completed = mutableListOf<Long>()

        completed += reassembler.accept(datagram(1, 0, 1, "F1-OK"), 0).completed.map { it.frameId }
        completed += reassembler.accept(datagram(2, 0, 2, "F2-"), 1).completed.map { it.frameId }
        completed += reassembler.accept(datagram(3, 0, 1, "F3-OK"), 2).completed.map { it.frameId }
        val dropped = reassembler.dropExpired(1 + BeamLinkProtocol.INCOMPLETE_FRAME_TIMEOUT_US)

        assertEquals(listOf(1L, 3L), completed)
        assertEquals(listOf(2L), dropped.map { it.frameId })
        assertEquals(1, reassembler.droppedIncompleteCount)
        assertEquals(listOf(1L, 3L), reassembler.completeFrames.map { it.frameId })
    }

    @Test
    fun chunksForSameFrameCanArriveOutOfOrder() {
        val reassembler = FrameReassembler()

        assertEquals(emptyList<VideoFrame>(), reassembler.accept(datagram(10, 1, 2, "BB"), 0).completed)
        val completed = reassembler.accept(datagram(10, 0, 2, "AA"), 1).completed.single()

        assertEquals(10L, completed.frameId)
        assertArrayEquals("AABB".toByteArray(StandardCharsets.UTF_8), completed.payload)
    }

    @Test
    fun staleCompleteFramesAreDroppedAfterNewerFrameWins() {
        val reassembler = FrameReassembler()

        assertEquals(listOf(2L), reassembler.accept(datagram(2, 0, 1, "new"), 0).completed.map { it.frameId })
        val stale = reassembler.accept(datagram(1, 0, 1, "old"), 1)

        assertEquals(emptyList<VideoFrame>(), stale.completed)
        assertEquals(listOf(FrameDropReason.STALE_COMPLETE), stale.dropped.map { it.reason })
        assertEquals(1, reassembler.droppedStaleCount)
        assertEquals(listOf(2L), reassembler.completeFrames.map { it.frameId })
    }

    @Test
    fun resetAllowsRestartedMonitorStreamToBeginAtFrameOneAgain() {
        val reassembler = FrameReassembler()

        assertEquals(listOf(42L), reassembler.accept(datagram(42, 0, 1, "old-monitor"), 0).completed.map { it.frameId })
        reassembler.reset()
        val restarted = reassembler.accept(datagram(1, 0, 1, "new-monitor"), 1)

        assertEquals(listOf(1L), restarted.completed.map { it.frameId })
        assertEquals(emptyList<FrameDrop>(), restarted.dropped)
        assertEquals(listOf(1L), reassembler.completeFrames.map { it.frameId })
    }

    @Test
    fun completeQueueKeepsNewestThreeAndFakeSinkRendersLatest() {
        val reassembler = FrameReassembler()
        (1L..4L).forEach { frameId ->
            reassembler.accept(datagram(frameId, 0, 1, "F$frameId"), frameId)
        }

        assertEquals(listOf(2L, 3L, 4L), reassembler.completeFrames.map { it.frameId })

        val sink = FakeRenderSink()
        sink.renderLatestFrom(reassembler)

        assertEquals(1, sink.renderedFrameCount)
        assertEquals(4L, sink.lastRenderedFrameId)
        assertEquals(emptyList<VideoFrame>(), reassembler.completeFrames)
    }

    @Test
    fun inflightQueueDropsOldestIncompleteFrameAboveEight() {
        val reassembler = FrameReassembler()
        val drops = (1L..9L).flatMap { frameId ->
            reassembler.accept(datagram(frameId, 0, 2, "half"), frameId).dropped
        }

        assertEquals(8, reassembler.inflightFrameCount)
        assertEquals(listOf(1L), drops.map { it.frameId })
        assertEquals(listOf(FrameDropReason.INFLIGHT_LIMIT), drops.map { it.reason })
        assertEquals(1, reassembler.droppedIncompleteCount)
    }

    @Test
    fun pushStyleConsumerSeesNoDropsOnAHealthyStream() {
        // Retaining completed frames for a consumer that takes them from the
        // result means the queue fills and then evicts one frame per new
        // frame, reporting a drop every time. That read as ~50% packet loss on
        // a stream that lost nothing, which drove quality down and forced
        // keyframes until the link genuinely congested.
        val reassembler = FrameReassembler(retainCompletedFrames = false)
        val completed = mutableListOf<Long>()
        val dropped = mutableListOf<FrameDrop>()

        val frameCount = BeamLinkProtocol.MAX_COMPLETE_FRAMES * 3L
        for (frameId in 1..frameCount) {
            val result = reassembler.accept(datagram(frameId, 0, 1, "frame-$frameId"), frameId)
            completed += result.completed.map { it.frameId }
            dropped += result.dropped
        }

        assertEquals((1..frameCount).toList(), completed)
        assertEquals(emptyList<FrameDrop>(), dropped)
    }

    @Test
    fun lateChunkForAnAlreadyCompletedFrameIsReportedAsSuperseded() {
        val reassembler = FrameReassembler(retainCompletedFrames = false)

        reassembler.accept(datagram(5, 0, 1, "current"), 0)

        assertTrue(reassembler.isSuperseded(4))
        assertTrue(reassembler.isSuperseded(5))
        assertFalse(reassembler.isSuperseded(6))
    }

    private fun datagram(frameId: Long, chunkIndex: Int, chunkCount: Int, payload: String): VideoDatagram =
        VideoDatagram.create(
            sessionId = sessionId,
            frameId = frameId,
            chunkIndex = chunkIndex,
            chunkCount = chunkCount,
            timestampUs = frameId * 1_000,
            flags = flags(chunkIndex, chunkCount),
            payload = payload.toByteArray(StandardCharsets.UTF_8),
        )

    private fun flags(chunkIndex: Int, chunkCount: Int): Int {
        var flags = 0
        if (chunkIndex == 0) flags = flags or DatagramFlags.FRAME_START
        if (chunkIndex == chunkCount - 1) flags = flags or DatagramFlags.FRAME_END
        return flags
    }
}
