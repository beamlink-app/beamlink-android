package com.getbeamlink.video

import org.junit.Assert.assertEquals
import org.junit.Test

class VideoLinkMonitorTest {
    @Test
    fun reportsWaitingForHostBeforeAnyVideoArrives() {
        val monitor = VideoLinkMonitor()

        assertEquals(
            VideoLinkStage.WAITING_FOR_HOST,
            monitor.update(receivedDatagrams = 0, renderedFrames = 0, nowMs = 0),
        )
        assertEquals(
            "silence from the host stays 'waiting', not a decode failure",
            VideoLinkStage.WAITING_FOR_HOST,
            monitor.update(receivedDatagrams = 0, renderedFrames = 0, nowMs = 30_000),
        )
    }

    @Test
    fun reportsWaitingForFirstFrameWhileVideoArrivesButNothingIsDecodedYet() {
        val monitor = VideoLinkMonitor()
        monitor.update(receivedDatagrams = 0, renderedFrames = 0, nowMs = 0)

        assertEquals(
            VideoLinkStage.WAITING_FOR_FIRST_FRAME,
            monitor.update(receivedDatagrams = 120, renderedFrames = 0, nowMs = 500),
        )
    }

    @Test
    fun escalatesToDecodeStalledWhenTheFirstFrameNeverArrives() {
        val monitor = VideoLinkMonitor()
        monitor.update(receivedDatagrams = 10, renderedFrames = 0, nowMs = 0)

        assertEquals(
            VideoLinkStage.WAITING_FOR_FIRST_FRAME,
            monitor.update(receivedDatagrams = 500, renderedFrames = 0, nowMs = 3_000),
        )
        assertEquals(
            "video that keeps arriving without ever decoding is a failure, not startup",
            VideoLinkStage.DECODE_STALLED,
            monitor.update(receivedDatagrams = 900, renderedFrames = 0, nowMs = 5_000),
        )
    }

    @Test
    fun reportsLiveWhileFramesKeepReachingTheScreen() {
        val monitor = VideoLinkMonitor()
        monitor.update(receivedDatagrams = 100, renderedFrames = 5, nowMs = 0)

        assertEquals(
            VideoLinkStage.LIVE,
            monitor.update(receivedDatagrams = 200, renderedFrames = 12, nowMs = 500),
        )
    }

    @Test
    fun distinguishesDecodeStallFromReceiveStall() {
        val monitor = VideoLinkMonitor()
        monitor.update(receivedDatagrams = 100, renderedFrames = 5, nowMs = 0)

        // Datagrams still flowing, screen frozen: the decoder is the problem.
        assertEquals(
            VideoLinkStage.DECODE_STALLED,
            monitor.update(receivedDatagrams = 400, renderedFrames = 5, nowMs = 3_000),
        )
        // Now nothing arrives either: the host or the link is the problem.
        assertEquals(
            VideoLinkStage.RECEIVE_STALLED,
            monitor.update(receivedDatagrams = 400, renderedFrames = 5, nowMs = 6_000),
        )
    }

    @Test
    fun recoversToLiveWhenFramesResume() {
        val monitor = VideoLinkMonitor()
        monitor.update(receivedDatagrams = 100, renderedFrames = 5, nowMs = 0)
        monitor.update(receivedDatagrams = 400, renderedFrames = 5, nowMs = 3_000)

        assertEquals(
            VideoLinkStage.LIVE,
            monitor.update(receivedDatagrams = 500, renderedFrames = 9, nowMs = 3_500),
        )
    }

    @Test
    fun resetForgetsThePreviousStreamsHistory() {
        val monitor = VideoLinkMonitor()
        monitor.update(receivedDatagrams = 100, renderedFrames = 5, nowMs = 0)
        monitor.update(receivedDatagrams = 100, renderedFrames = 5, nowMs = 10_000)

        monitor.reset()

        assertEquals(
            "a restarted stream starts from zeroed counters, not a stall",
            VideoLinkStage.WAITING_FOR_HOST,
            monitor.update(receivedDatagrams = 0, renderedFrames = 0, nowMs = 10_100),
        )
    }
}
