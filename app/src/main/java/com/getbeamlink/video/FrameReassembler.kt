package com.getbeamlink.video

import com.getbeamlink.protocol.BeamLinkProtocol
import com.getbeamlink.protocol.ErrorCode
import com.getbeamlink.protocol.VideoDatagram
import java.io.ByteArrayOutputStream
import java.util.UUID

data class VideoFrame(
    val sessionId: UUID,
    val streamId: Int,
    val frameId: Long,
    val timestampUs: Long,
    val flags: Int,
    val payload: ByteArray,
)

enum class FrameDropReason {
    INCOMPLETE_TIMEOUT,
    INFLIGHT_LIMIT,
    STALE_COMPLETE,
    COMPLETE_QUEUE_OVERFLOW,
}

data class FrameDrop(
    val frameId: Long,
    val reason: FrameDropReason,
    val code: ErrorCode? = null,
)

data class ReassemblerResult(
    val completed: List<VideoFrame> = emptyList(),
    val dropped: List<FrameDrop> = emptyList(),
)

/**
 * [retainCompletedFrames] keeps finished frames in a bounded queue for callers
 * that poll ([pollLatestFrame], [completeFrames]). Callers that take frames
 * straight from [ReassemblerResult.completed] must pass false: nothing drains
 * the queue for them, so once it fills, every further frame evicts one and
 * reports a COMPLETE_QUEUE_OVERFLOW drop. That made a perfectly healthy stream
 * look like it was losing roughly half its frames.
 */
class FrameReassembler(
    private val incompleteTimeoutUs: Long = BeamLinkProtocol.INCOMPLETE_FRAME_TIMEOUT_US,
    private val maxCompleteFrames: Int = BeamLinkProtocol.MAX_COMPLETE_FRAMES,
    private val maxInflightFrames: Int = BeamLinkProtocol.MAX_INFLIGHT_FRAMES,
    private val retainCompletedFrames: Boolean = true,
) {
    private data class PendingFrame(
        val firstArrivalUs: Long,
        val chunkCount: Int,
        val sessionId: UUID,
        val streamId: Int,
        val frameId: Long,
        val timestampUs: Long,
        var flags: Int,
        val chunks: LinkedHashMap<Int, ByteArray> = linkedMapOf(),
    )

    private val pendingFrames = linkedMapOf<Long, PendingFrame>()
    private val completeQueue = ArrayDeque<VideoFrame>()
    private var newestCompletedFrameId: Long = 0

    var droppedIncompleteCount: Long = 0
        private set

    var droppedStaleCount: Long = 0
        private set

    val completeFrames: List<VideoFrame>
        get() = completeQueue.toList()

    val inflightFrameCount: Int
        get() = pendingFrames.size

    fun reset() {
        pendingFrames.clear()
        completeQueue.clear()
        newestCompletedFrameId = 0
        droppedIncompleteCount = 0
        droppedStaleCount = 0
    }

    fun accept(data: ByteArray, arrivalTimestampUs: Long): ReassemblerResult =
        accept(VideoDatagram.decode(data), arrivalTimestampUs)

    fun accept(datagram: VideoDatagram, arrivalTimestampUs: Long): ReassemblerResult {
        val dropped = dropExpiredInternal(arrivalTimestampUs).toMutableList()
        val header = datagram.header

        if (header.frameId <= newestCompletedFrameId) {
            dropped += dropStale(header.frameId)
            return ReassemblerResult(dropped = dropped)
        }

        val frame = pendingFrames.getOrPut(header.frameId) {
            PendingFrame(
                firstArrivalUs = arrivalTimestampUs,
                chunkCount = header.chunkCount,
                sessionId = header.sessionId,
                streamId = header.streamId,
                frameId = header.frameId,
                timestampUs = header.timestampUs,
                flags = header.flags,
            )
        }

        frame.flags = frame.flags or header.flags
        frame.chunks.putIfAbsent(header.chunkIndex, datagram.payload)
        dropped += evictOldestInflightIfNeeded()

        if (!pendingFrames.containsKey(header.frameId) || frame.chunks.size != frame.chunkCount) {
            return ReassemblerResult(dropped = dropped)
        }

        val completedFrame = frame.toVideoFrame()
        pendingFrames.remove(header.frameId)

        if (completedFrame.frameId <= newestCompletedFrameId) {
            dropped += dropStale(completedFrame.frameId)
            return ReassemblerResult(dropped = dropped)
        }

        dropped += appendComplete(completedFrame)
        newestCompletedFrameId = completedFrame.frameId
        return ReassemblerResult(completed = listOf(completedFrame), dropped = dropped)
    }

    fun dropExpired(nowUs: Long): List<FrameDrop> = dropExpiredInternal(nowUs)

    fun pollLatestFrame(): VideoFrame? {
        val latest = completeQueue.lastOrNull() ?: return null
        completeQueue.clear()
        return latest
    }

    private fun PendingFrame.toVideoFrame(): VideoFrame {
        val payload = ByteArrayOutputStream()
        for (index in 0 until chunkCount) {
            payload.write(chunks[index] ?: return missingChunk(index))
        }
        return VideoFrame(
            sessionId = sessionId,
            streamId = streamId,
            frameId = frameId,
            timestampUs = timestampUs,
            flags = flags,
            payload = payload.toByteArray(),
        )
    }

    private fun missingChunk(index: Int): Nothing = error("missing chunk $index in completed frame")

    private fun dropExpiredInternal(nowUs: Long): List<FrameDrop> {
        val expiredIds = pendingFrames.values
            .filter { nowUs >= it.firstArrivalUs && nowUs - it.firstArrivalUs >= incompleteTimeoutUs }
            .map { it.frameId }
        return expiredIds.mapNotNull { dropIncomplete(it, FrameDropReason.INCOMPLETE_TIMEOUT) }
    }

    private fun evictOldestInflightIfNeeded(): List<FrameDrop> {
        val drops = mutableListOf<FrameDrop>()
        while (pendingFrames.size > maxInflightFrames) {
            drops += dropIncomplete(pendingFrames.keys.first(), FrameDropReason.INFLIGHT_LIMIT) ?: break
        }
        return drops
    }

    private fun dropIncomplete(frameId: Long, reason: FrameDropReason): FrameDrop? {
        pendingFrames.remove(frameId) ?: return null
        droppedIncompleteCount += 1
        return FrameDrop(frameId, reason, ErrorCode.INCOMPLETE_FRAME_DROPPED)
    }

    private fun dropStale(frameId: Long): FrameDrop {
        pendingFrames.remove(frameId)
        droppedStaleCount += 1
        return FrameDrop(frameId, FrameDropReason.STALE_COMPLETE)
    }

    /**
     * True once [frameId] has been superseded by a newer completed frame. Its
     * chunks are late duplicates, not new data, so callers measuring loss must
     * not account for them.
     */
    fun isSuperseded(frameId: Long): Boolean = frameId <= newestCompletedFrameId

    private fun appendComplete(frame: VideoFrame): List<FrameDrop> {
        if (!retainCompletedFrames) return emptyList()
        completeQueue.addLast(frame)
        val drops = mutableListOf<FrameDrop>()
        while (completeQueue.size > maxCompleteFrames) {
            drops += FrameDrop(completeQueue.removeFirst().frameId, FrameDropReason.COMPLETE_QUEUE_OVERFLOW)
        }
        return drops
    }
}
