package com.getbeamlink.video

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DecoderBacklogTest {
    @Test
    fun framesWithinTheLimitStayInOneGeneration() {
        val backlog = DecoderBacklog(maxFrames = 3, maxBytes = 1_000)
        val generations = (1..3).map { backlog.enqueue(10) }
        assertEquals(listOf(0, 0, 0), generations)
        generations.forEach { assertFalse(backlog.dequeue(10, it)) }
    }

    @Test
    fun theFrameThatOverflowsOpensANewGenerationAndEverythingBeforeItIsStale() {
        val backlog = DecoderBacklog(maxFrames = 3, maxBytes = 1_000)
        val old = (1..3).map { backlog.enqueue(10) }
        val overflow = backlog.enqueue(10)
        assertEquals(1, overflow)
        old.forEach { assertTrue("queued before the flush", backlog.dequeue(10, it)) }
        assertFalse("the frame that overflowed is kept", backlog.dequeue(10, overflow))
    }

    @Test
    fun staleFramesLeavingTheQueueDoNotCountAgainstTheNewGeneration() {
        val backlog = DecoderBacklog(maxFrames = 3, maxBytes = 1_000)
        repeat(3) { backlog.enqueue(10) }
        backlog.enqueue(10) // generation 1 with one frame
        // Two more fit in generation 1 even though the three stale frames are still queued.
        assertEquals(1, backlog.enqueue(10))
        assertEquals(1, backlog.enqueue(10))
        assertEquals("the fourth frame of generation 1 overflows again", 2, backlog.enqueue(10))
    }

    @Test
    fun bytesOverflowTheSameWayAsFrames() {
        val backlog = DecoderBacklog(maxFrames = 100, maxBytes = 100)
        assertEquals(0, backlog.enqueue(60))
        assertEquals(1, backlog.enqueue(60))
    }

    @Test
    fun defaultsMatchTheHostSideContract() {
        assertEquals(12, DecoderBacklog.MAX_FRAMES)
        assertEquals(32L * 1024 * 1024, DecoderBacklog.MAX_BYTES)
    }
}
