package com.getbeamlink.video

import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaCodec
import android.media.MediaFormat
import android.view.Surface
import com.getbeamlink.protocol.DatagramFlags
import java.io.Closeable
import java.nio.ByteBuffer

enum class DecodeSkipReason {
    WAITING_FOR_IDR_WITH_CONFIG,
}

data class DecodeResult(
    val decodedFrame: DecodedVideoFrame? = null,
    val skippedReason: DecodeSkipReason? = null,
    val inputDropped: Boolean = false,
) {
    val decoded: Boolean = decodedFrame != null
}

interface H264FrameDecoder : Closeable {
    fun decode(frame: VideoFrame): DecodedVideoFrame?

    /** True when the last `decode` call could not queue the frame payload into
     * the codec (no input buffer). The bitstream now has a gap, so the caller
     * should request a keyframe instead of waiting for artifacts to clear. */
    fun consumeInputDropped(): Boolean = false
}

class MediaCodecDecoder(
    private val frameDecoder: H264FrameDecoder,
    private val renderSink: RenderSink,
    val codec: VideoCodec = VideoCodec.AVC,
    private val metricsCollector: com.getbeamlink.performance.PerformanceMetricsCollector? = null,
) : Closeable {
    private var decoderReady = false

    val isDecoderReady: Boolean
        get() = decoderReady

    fun decode(frame: VideoFrame): DecodeResult {
        require(AnnexBVideo.hasStartCode(frame.payload)) { "${codec.label} payload must use Annex-B start codes" }
        var gateOpenedHere = false
        if (!decoderReady) {
            if (!hasDecoderConfig(frame)) {
                return DecodeResult(skippedReason = DecodeSkipReason.WAITING_FOR_IDR_WITH_CONFIG)
            }
            gateOpenedHere = true
            decoderReady = true
        }

        val decodeStartNs = System.nanoTime()
        val decodedFrame = frameDecoder.decode(frame)
        val inputDropped = frameDecoder.consumeInputDropped()
        if (gateOpenedHere && inputDropped) {
            // The config/IDR that opened the startup gate never reached the
            // codec, so the bitstream this gate protects does not exist yet.
            // Re-arm the gate: the next config/IDR opens it for real, and
            // P-frames keep being skipped (with the view's rate-limited
            // keyframe request) instead of decoding against a missing decoder.
            decoderReady = false
        }
        if (decodedFrame == null) {
            return DecodeResult(inputDropped = inputDropped)
        }
        val decodeLatencyNs = System.nanoTime() - decodeStartNs
        metricsCollector?.recordDecodeLatency(decodeLatencyNs)

        renderSink.render(decodedFrame)
        return DecodeResult(decodedFrame = decodedFrame, inputDropped = inputDropped)
    }

    private fun hasDecoderConfig(frame: VideoFrame): Boolean {
        return VideoBitstream.hasDecoderConfig(frame, codec)
    }

    override fun close() {
        frameDecoder.close()
    }
}

class AndroidMediaCodecFrameDecoder(
    width: Int,
    height: Int,
    private val surface: Surface,
    fps: Int = 30,
    private val codecType: VideoCodec = VideoCodec.AVC,
    private val onOutputFormatChanged: (MediaFormat) -> Unit = {},
    private val codec: MediaCodec = MediaCodec.createDecoderByType(codecType.mimeType),
) : H264FrameDecoder {
    init {
        val format = MediaFormat.createVideoFormat(codecType.mimeType, width, height).apply {
            setInteger(MediaFormat.KEY_FRAME_RATE, fps)
            // 60fps 까지는 두 배로 여유를 두고, 120fps 는 그대로 — 240 을 요구하면 configure 를 거절하는 디코더가 있다.
            setFloat(MediaFormat.KEY_OPERATING_RATE, if (fps > 60) fps.toFloat() else fps.toFloat() * 2f)
            setInteger(MediaFormat.KEY_PRIORITY, 0)
            setInteger("max-width", width)
            setInteger("max-height", height)
            setInteger("low-latency", 1)
            if (fps >= 60) {
                setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, width * height * 2)
            }
            if (codecType == VideoCodec.HEVC) {
                setInteger(MediaFormat.KEY_PROFILE, 1) // Main profile
                setInteger(MediaFormat.KEY_LEVEL, 4) // Level 4
                setInteger(MediaFormat.KEY_COLOR_FORMAT, 0x15) // 4:2:0
            }
        }
        codec.configure(format, surface, null, 0)
        codec.start()
    }

    private var inputDropped = false

    override fun consumeInputDropped(): Boolean {
        val dropped = inputDropped
        inputDropped = false
        return dropped
    }

    override fun decode(frame: VideoFrame): DecodedVideoFrame? {
        val inputIndex = codec.dequeueInputBuffer(CODEC_TIMEOUT_US)
        if (inputIndex >= 0) {
            val inputBuffer = requireNotNull(codec.getInputBuffer(inputIndex))
            inputBuffer.clear()
            require(frame.payload.size <= inputBuffer.capacity()) {
                "${codecType.label} frame ${frame.frameId} exceeds decoder input buffer: ${frame.payload.size}/${inputBuffer.capacity()}"
            }
            inputBuffer.put(frame.payload)
            codec.queueInputBuffer(
                inputIndex,
                0,
                frame.payload.size,
                frame.timestampUs,
                if (frame.flags and DatagramFlags.KEYFRAME != 0) MediaCodec.BUFFER_FLAG_KEY_FRAME else 0,
            )
        } else {
            // The payload never reached the codec: the bitstream now has a gap
            // and every following P-frame will show artifacts until an IDR.
            inputDropped = true
        }

        // Drain everything the codec has ready and present only the newest,
        // releasing the superseded pictures without rendering.
        //
        // Returning on the first output left the rest queued, and the blocking
        // dequeue below it capped throughput well under the source frame rate,
        // so the decoder fell steadily behind. Catching up at the output stage
        // costs nothing and, unlike discarding input, leaves the bitstream
        // intact - dropping an input frame removes a reference picture and
        // every frame after it decodes with artifacts until the next IDR.
        val bufferInfo = MediaCodec.BufferInfo()
        var newestIndex = -1
        var timeoutUs = CODEC_TIMEOUT_US
        var attempts = 0
        while (attempts < MAX_OUTPUT_DRAIN_ATTEMPTS) {
            attempts += 1
            val outputIndex = codec.dequeueOutputBuffer(bufferInfo, timeoutUs)
            // Only the first poll waits; the rest just take what is already there.
            timeoutUs = 0
            when {
                outputIndex >= 0 -> {
                    if (newestIndex >= 0) codec.releaseOutputBuffer(newestIndex, false)
                    newestIndex = outputIndex
                }
                outputIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> onOutputFormatChanged(codec.outputFormat)
                else -> break
            }
        }
        if (newestIndex < 0) return null
        codec.releaseOutputBuffer(newestIndex, true)
        return DecodedVideoFrame(
            frameId = frame.frameId,
            timestampUs = frame.timestampUs,
            payloadSize = frame.payload.size,
        )
    }

    override fun close() {
        runCatching { codec.stop() }
        codec.release()
    }

    private companion object {
        const val CODEC_TIMEOUT_US = 10_000L
        /** Deep enough to clear a burst; every poll after the first is non-blocking. */
        const val MAX_OUTPUT_DRAIN_ATTEMPTS = 8
    }
}

class MediaCodecSurfaceDecoder(
    width: Int,
    height: Int,
    surface: Surface,
    fps: Int = 30,
    codecType: VideoCodec = VideoCodec.AVC,
    onOutputFormatChanged: (MediaFormat) -> Unit = {},
) : H264FrameDecoder {
    private val inner = AndroidMediaCodecFrameDecoder(
        width = width,
        height = height,
        surface = surface,
        fps = fps,
        codecType = codecType,
        onOutputFormatChanged = onOutputFormatChanged,
    )

    override fun decode(frame: VideoFrame): DecodedVideoFrame? = inner.decode(frame)

    override fun close() = inner.close()
}

enum class VideoCodec(val mimeType: String, val label: String) {
    AVC(MediaFormat.MIMETYPE_VIDEO_AVC, "H.264"),
    HEVC(MediaFormat.MIMETYPE_VIDEO_HEVC, "HEVC"),
}

object VideoBitstream {
    fun detectCodec(payload: ByteArray): VideoCodec? {
        if (!AnnexBVideo.hasStartCode(payload)) return null
        if (hasHevcDecoderConfig(payload)) return VideoCodec.HEVC
        if (hasAvcDecoderConfig(payload)) return VideoCodec.AVC
        return null
    }

    fun hasDecoderConfig(frame: VideoFrame, codec: VideoCodec): Boolean {
        if (frame.flags and DatagramFlags.KEYFRAME == 0) return false
        return when (codec) {
            VideoCodec.AVC -> hasAvcDecoderConfig(frame.payload)
            VideoCodec.HEVC -> hasHevcDecoderConfig(frame.payload)
        }
    }

    private fun hasAvcDecoderConfig(payload: ByteArray): Boolean {
        val nalUnits = AnnexBH264.splitNalUnits(payload)
        return nalUnits.any { it.type == H264NalType.SPS } &&
            nalUnits.any { it.type == H264NalType.PPS } &&
            nalUnits.any { it.type == H264NalType.IDR }
    }

    private fun hasHevcDecoderConfig(payload: ByteArray): Boolean {
        val nalUnits = AnnexBHevc.splitNalUnits(payload)
        return nalUnits.any { it.type == HevcNalType.VPS } &&
            nalUnits.any { it.type == HevcNalType.SPS } &&
            nalUnits.any { it.type == HevcNalType.PPS } &&
            nalUnits.any { it.type == HevcNalType.IDR_W_RADL || it.type == HevcNalType.IDR_N_LP }
    }
}

data class DecoderProfile(
    val width: Int = 1280,
    val height: Int = 720,
    val fps: Int = 30,
    val codec: VideoCodec = VideoCodec.AVC,
) {
    val label: String = "${width}x$height@$fps ${codec.label}"
}

object MediaCodecCapabilities {
    fun isDecoderSupported(profile: DecoderProfile): Boolean =
        isDecoderSupported(profile.codec, profile.width, profile.height, profile.fps)

    fun isDecoderSupported(codec: VideoCodec, width: Int, height: Int, fps: Int): Boolean = runCatching {
        decoderInfos(codec.mimeType).any { info ->
            val capabilities = info.getCapabilitiesForType(codec.mimeType)
            capabilities.videoCapabilities?.run {
                isSizeSupported(width, height) && areSizeAndRateSupported(width, height, fps.toDouble())
            } == true
        }
    }.getOrDefault(false)

    private fun decoderInfos(mimeType: String): List<MediaCodecInfo> =
        MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos
            .filter { info -> !info.isEncoder && info.supportedTypes.any { it.equals(mimeType, ignoreCase = true) } }
}

object AnnexBVideo {
    fun hasStartCode(payload: ByteArray): Boolean = startCodeLengthAt(payload, 0) > 0 ||
        payload.indices.any { startCodeLengthAt(payload, it) > 0 }

    fun nalRanges(payload: ByteArray): List<IntRange> {
        val starts = mutableListOf<Pair<Int, Int>>()
        var index = 0
        while (index < payload.size) {
            val startCodeLength = startCodeLengthAt(payload, index)
            if (startCodeLength > 0) {
                starts += index to startCodeLength
                index += startCodeLength
            } else {
                index++
            }
        }
        if (starts.isEmpty()) return emptyList()

        return starts.mapIndexedNotNull { startIndex, (startOffset, startCodeLength) ->
            val nalStart = startOffset + startCodeLength
            val nalEnd = starts.getOrNull(startIndex + 1)?.first ?: payload.size
            if (nalStart >= nalEnd) return@mapIndexedNotNull null
            nalStart until nalEnd
        }
    }

    fun startCodeLengthAt(payload: ByteArray, offset: Int): Int {
        if (offset + 3 <= payload.size &&
            payload[offset] == ZERO && payload[offset + 1] == ZERO && payload[offset + 2] == ONE
        ) {
            return 3
        }
        if (offset + 4 <= payload.size &&
            payload[offset] == ZERO && payload[offset + 1] == ZERO &&
            payload[offset + 2] == ZERO && payload[offset + 3] == ONE
        ) {
            return 4
        }
        return 0
    }

    private const val ZERO: Byte = 0x00
    private const val ONE: Byte = 0x01
}

object AnnexBH264 {
    fun hasStartCode(payload: ByteArray): Boolean = AnnexBVideo.hasStartCode(payload)

    fun splitNalUnits(payload: ByteArray): List<H264NalUnit> {
        return AnnexBVideo.nalRanges(payload).mapNotNull { range ->
            val nalStart = range.first
            val nalEnd = range.last + 1
            val header = payload[nalStart].toInt() and 0xff
            H264NalUnit(
                type = H264NalType.fromNalHeader(header),
                data = payload.copyOfRange(nalStart, nalEnd),
            )
        }
    }
}

enum class H264NalType(val wireValue: Int) {
    UNSPECIFIED(0),
    NON_IDR(1),
    IDR(5),
    SPS(7),
    PPS(8),
    OTHER(-1);

    companion object {
        fun fromNalHeader(header: Int): H264NalType = when (header and 0x1f) {
            0 -> UNSPECIFIED
            1 -> NON_IDR
            5 -> IDR
            7 -> SPS
            8 -> PPS
            else -> OTHER
        }
    }
}

data class H264NalUnit(
    val type: H264NalType,
    val data: ByteArray,
)

object AnnexBHevc {
    fun splitNalUnits(payload: ByteArray): List<HevcNalUnit> =
        AnnexBVideo.nalRanges(payload).mapNotNull { range ->
            if (range.first >= range.last) return@mapNotNull null
            val header = payload[range.first].toInt() and 0xff
            HevcNalUnit(
                type = HevcNalType.fromHeader(header),
                data = payload.copyOfRange(range.first, range.last + 1),
            )
        }
}

enum class HevcNalType(val wireValue: Int) {
    TRAIL_N(0),
    IDR_W_RADL(19),
    IDR_N_LP(20),
    VPS(32),
    SPS(33),
    PPS(34),
    OTHER(-1);

    companion object {
        fun fromHeader(header: Int): HevcNalType = when ((header and 0x7e) shr 1) {
            0 -> TRAIL_N
            19 -> IDR_W_RADL
            20 -> IDR_N_LP
            32 -> VPS
            33 -> SPS
            34 -> PPS
            else -> OTHER
        }
    }
}

data class HevcNalUnit(
    val type: HevcNalType,
    val data: ByteArray,
)

class FakeH264FrameDecoder : H264FrameDecoder {
    val submittedFrameIds = mutableListOf<Long>()

    override fun decode(frame: VideoFrame): DecodedVideoFrame {
        submittedFrameIds += frame.frameId
        return DecodedVideoFrame(
            frameId = frame.frameId,
            timestampUs = frame.timestampUs,
            payloadSize = frame.payload.size,
        )
    }

    override fun close() = Unit
}

private fun ByteBuffer.put(bytes: ByteArray) {
    put(bytes, 0, bytes.size)
}
