package com.getbeamlink.video

/**
 * What the black screen actually means. A connected session shows nothing both
 * while it is still starting up and when the video path is broken, so the
 * stages below are derived from where the pipeline stopped advancing:
 * datagrams arriving, and frames reaching the screen.
 */
enum class VideoLinkStage {
    /** Connected, but the host has not sent any video yet. */
    WAITING_FOR_HOST,

    /** Video is arriving; the decoder has not produced a picture yet. */
    WAITING_FOR_FIRST_FRAME,

    /** Frames are reaching the screen. */
    LIVE,

    /** Video is still arriving but has stopped reaching the screen. */
    DECODE_STALLED,

    /** Video stopped arriving from the host. */
    RECEIVE_STALLED,
}

/**
 * Classifies the video path from successive counter samples. Counters are
 * monotonic while a stream lives and reset with it, so only their movement
 * matters — this never needs to know absolute rates.
 */
class VideoLinkMonitor(
    private val stallTimeoutMs: Long = DEFAULT_STALL_TIMEOUT_MS,
    private val firstFrameGraceMs: Long = DEFAULT_FIRST_FRAME_GRACE_MS,
) {
    private var lastDatagrams = -1L
    private var lastRendered = -1L
    private var lastDatagramChangeMs = 0L
    private var lastRenderChangeMs = 0L
    private var firstDatagramMs: Long? = null
    private var everRendered = false

    /** Call when the stream restarts, so a new session is not judged by the old one's history. */
    fun reset() {
        lastDatagrams = -1L
        lastRendered = -1L
        lastDatagramChangeMs = 0L
        lastRenderChangeMs = 0L
        firstDatagramMs = null
        everRendered = false
    }

    fun update(receivedDatagrams: Long, renderedFrames: Long, nowMs: Long): VideoLinkStage {
        if (receivedDatagrams != lastDatagrams) {
            lastDatagrams = receivedDatagrams
            lastDatagramChangeMs = nowMs
            if (receivedDatagrams > 0 && firstDatagramMs == null) firstDatagramMs = nowMs
        }
        if (renderedFrames != lastRendered) {
            lastRendered = renderedFrames
            lastRenderChangeMs = nowMs
            if (renderedFrames > 0) everRendered = true
        }

        if (renderedFrames > 0 && nowMs - lastRenderChangeMs < stallTimeoutMs) return VideoLinkStage.LIVE

        if (!everRendered) {
            val startedAt = firstDatagramMs ?: return VideoLinkStage.WAITING_FOR_HOST
            // The decoder cannot show anything until an IDR arrives, so give it
            // a grace period before calling a silent picture a failure.
            return if (nowMs - startedAt < firstFrameGraceMs) {
                VideoLinkStage.WAITING_FOR_FIRST_FRAME
            } else {
                VideoLinkStage.DECODE_STALLED
            }
        }

        val receiving = receivedDatagrams > 0 && nowMs - lastDatagramChangeMs < stallTimeoutMs
        return if (receiving) VideoLinkStage.DECODE_STALLED else VideoLinkStage.RECEIVE_STALLED
    }

    private companion object {
        const val DEFAULT_STALL_TIMEOUT_MS = 2_000L
        const val DEFAULT_FIRST_FRAME_GRACE_MS = 4_000L
    }
}
