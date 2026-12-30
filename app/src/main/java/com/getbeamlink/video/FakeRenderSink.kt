package com.getbeamlink.video

data class DecodedVideoFrame(
    val frameId: Long,
    val timestampUs: Long,
    val payloadSize: Int,
)

interface RenderSink {
    val renderedFrameCount: Long
    val lastRenderedFrameId: Long?
    fun render(frame: DecodedVideoFrame)
}

class FakeRenderSink : RenderSink {
    private val frames = mutableListOf<DecodedVideoFrame>()

    override val renderedFrameCount: Long
        get() = frames.size.toLong()

    override val lastRenderedFrameId: Long?
        get() = frames.lastOrNull()?.frameId

    val renderedFrames: List<DecodedVideoFrame>
        get() = frames.toList()

    override fun render(frame: DecodedVideoFrame) {
        frames += frame
    }

    fun renderLatestFrom(reassembler: FrameReassembler) {
        val latest = reassembler.pollLatestFrame() ?: return
        render(
            DecodedVideoFrame(
                frameId = latest.frameId,
                timestampUs = latest.timestampUs,
                payloadSize = latest.payload.size,
            )
        )
    }
}
