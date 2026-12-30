package com.getbeamlink.protocol

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.StandardCharsets
import java.util.UUID

object ProtocolPackage {
    const val PROTOCOL_VERSION = BeamLinkProtocol.PROTOCOL_VERSION
}

object BeamLinkProtocol {
    // v3: Terminal Workspace (TERMINAL_* control messages + the 0x03
    // terminal-frame stream). Strict lockstep with the macOS host.
    const val PROTOCOL_VERSION = 3
    const val VIDEO_STREAM_ID = 1
    const val AUDIO_STREAM_ID = 2
    const val DATAGRAM_HEADER_SIZE = 44
    /** version(2) sessionId(16) frameId(8) timestampUs(8) flags(2); the 4-byte
     * length prefix is consumed by the stream reader before this. */
    const val VIDEO_STREAM_FRAME_HEADER_SIZE = 36
    const val FILE_CHUNK_HEADER_SIZE = 40
    const val MAX_FILE_CHUNK_PAYLOAD_BYTES = 256 * 1024
    /** First byte sent on a file-transfer stream; the receiver peeks it to
     * classify the stream away from the control stream (whose first byte is
     * always the high byte of a 4-byte BE length, i.e. 0x00). */
    const val FILE_CHANNEL_TAG: Byte = 0x02
    /** First byte sent on the host->client terminal-frame stream. */
    const val TERMINAL_CHANNEL_TAG: Byte = 0x03
    /** Terminal frame stream: fixed header after the 4-byte record length,
     * excluding the variable terminal-id bytes: version(2) kind(1) idLen(1)
     * seq(8) cols(2) rows(2) payloadLength(4) = 20. */
    const val TERMINAL_FRAME_HEADER_SIZE = 20
    const val TERMINAL_FRAME_MAX_ID_BYTES = 255
    const val TERMINAL_FRAME_MAX_PAYLOAD_BYTES = 4_000_000
    /** Cap on TERMINAL_* control JSON payloads (256 KiB). */
    const val TERMINAL_CONTROL_MAX_PAYLOAD_BYTES = 256 * 1024
    const val AUDIO_DATAGRAM_HEADER_SIZE = 20
    const val MAX_AUDIO_DATAGRAM_SIZE = AUDIO_DATAGRAM_HEADER_SIZE + 16 * 1024
    const val INCOMPLETE_FRAME_TIMEOUT_US = 100_000L
    const val MAX_COMPLETE_FRAMES = 3
    const val MAX_INFLIGHT_FRAMES = 8
}

sealed class ProtocolException(message: String) : IllegalArgumentException(message) {
    object MessageTooShort : ProtocolException("message too short")
    data class ProtocolVersionMismatch(val actual: Int) : ProtocolException("protocol version mismatch: $actual")
    object ChunkCountZero : ProtocolException("chunk_count must be >= 1")
    data class ChunkIndexOutOfRange(val index: Int, val count: Int) : ProtocolException("chunk_index $index out of range $count")
    data class PayloadLengthMismatch(val expected: Int, val actual: Int) : ProtocolException("payload length mismatch: expected $expected actual $actual")
    data class UnsupportedFlags(val flags: Int) : ProtocolException("unsupported flags: $flags")
    object InvalidControlMessage : ProtocolException("invalid control message")
    data class ControlPayloadLengthMismatch(val expected: Long, val actual: Int) : ProtocolException("control payload length mismatch: expected $expected actual $actual")
}

enum class ErrorCode(val wireValue: String) {
    PIN_MISMATCH("PIN_MISMATCH"),
    PROTOCOL_VERSION_MISMATCH("PROTOCOL_VERSION_MISMATCH"),
    INCOMPLETE_FRAME_DROPPED("INCOMPLETE_FRAME_DROPPED"),
    REQUEST_KEYFRAME("REQUEST_KEYFRAME"),
    SCREEN_RECORDING_PERMISSION_DENIED("SCREEN_RECORDING_PERMISSION_DENIED"),
    MSQUIC_UNAVAILABLE("MSQUIC_UNAVAILABLE");

    companion object {
        fun fromWireValue(value: String): ErrorCode = entries.firstOrNull { it.wireValue == value }
            ?: throw ProtocolException.InvalidControlMessage
    }
}

object DatagramFlags {
    const val KEYFRAME = 1 shl 0
    const val FRAME_START = 1 shl 1
    const val FRAME_END = 1 shl 2
    const val CONFIG = 1 shl 3
    const val KNOWN_MASK = 0x000f
}

object FileChunkFlags {
    const val END_OF_FILE = 1 shl 0
    const val ERROR = 1 shl 1
    const val KNOWN_MASK = 0x0003
}

data class DatagramHeader(
    val protocolVersion: Int = BeamLinkProtocol.PROTOCOL_VERSION,
    val sessionId: UUID,
    val streamId: Int = BeamLinkProtocol.VIDEO_STREAM_ID,
    val frameId: Long,
    val chunkIndex: Int,
    val chunkCount: Int,
    val timestampUs: Long,
    val flags: Int,
    val payloadLength: Int,
) {
    init {
        validate(payloadLength)
    }

    fun encode(): ByteArray {
        val buffer = ByteBuffer.allocate(BeamLinkProtocol.DATAGRAM_HEADER_SIZE).order(ByteOrder.BIG_ENDIAN)
        buffer.putShort(protocolVersion.toShort())
        buffer.putLong(sessionId.mostSignificantBits)
        buffer.putLong(sessionId.leastSignificantBits)
        buffer.putShort(streamId.toShort())
        buffer.putLong(frameId)
        buffer.putShort(chunkIndex.toShort())
        buffer.putShort(chunkCount.toShort())
        buffer.putLong(timestampUs)
        buffer.putShort(flags.toShort())
        buffer.putShort(payloadLength.toShort())
        return buffer.array()
    }

    fun validate(payloadByteCount: Int) {
        if (protocolVersion != BeamLinkProtocol.PROTOCOL_VERSION) throw ProtocolException.ProtocolVersionMismatch(protocolVersion)
        if (chunkCount == 0) throw ProtocolException.ChunkCountZero
        if (chunkIndex !in 0 until chunkCount) throw ProtocolException.ChunkIndexOutOfRange(chunkIndex, chunkCount)
        if (flags and DatagramFlags.KNOWN_MASK.inv() != 0) throw ProtocolException.UnsupportedFlags(flags)
        if (payloadLength != payloadByteCount) throw ProtocolException.PayloadLengthMismatch(payloadLength, payloadByteCount)
        validateUInt16(protocolVersion)
        validateUInt16(streamId)
        validateUInt16(chunkIndex)
        validateUInt16(chunkCount)
        validateUInt16(flags)
        validateUInt16(payloadLength)
    }

    companion object {
        fun decode(data: ByteArray, payloadByteCount: Int? = null): DatagramHeader {
            if (data.size < BeamLinkProtocol.DATAGRAM_HEADER_SIZE) throw ProtocolException.MessageTooShort
            val buffer = ByteBuffer.wrap(data).order(ByteOrder.BIG_ENDIAN)
            val version = buffer.readUInt16()
            val sessionId = UUID(buffer.long, buffer.long)
            val streamId = buffer.readUInt16()
            val frameId = buffer.long
            val chunkIndex = buffer.readUInt16()
            val chunkCount = buffer.readUInt16()
            val timestampUs = buffer.long
            val flags = buffer.readUInt16()
            val payloadLength = buffer.readUInt16()
            return DatagramHeader(
                protocolVersion = version,
                sessionId = sessionId,
                streamId = streamId,
                frameId = frameId,
                chunkIndex = chunkIndex,
                chunkCount = chunkCount,
                timestampUs = timestampUs,
                flags = flags,
                payloadLength = payloadLength,
            ).also { it.validate(payloadByteCount ?: payloadLength) }
        }
    }
}

/**
 * A whole encoded frame received on the reliable video stream.
 *
 * The datagram header could not describe one — its payload length is 16 bits,
 * which is why frames were split across datagrams and reassembled at all. QUIC
 * delivers stream bytes in order, so a frame arrives complete or not at all and
 * there is nothing here to reassemble, time out, or count as loss.
 */
data class VideoStreamFrame(
    val sessionId: UUID,
    val frameId: Long,
    val timestampUs: Long,
    val flags: Int,
    val payload: ByteArray,
) {
    companion object {
        /** [data] is one frame with its 4-byte length prefix already stripped. */
        fun decode(data: ByteArray): VideoStreamFrame {
            if (data.size < BeamLinkProtocol.VIDEO_STREAM_FRAME_HEADER_SIZE) throw ProtocolException.MessageTooShort
            val buffer = ByteBuffer.wrap(data).order(ByteOrder.BIG_ENDIAN)
            val version = buffer.readUInt16()
            if (version != BeamLinkProtocol.PROTOCOL_VERSION) throw ProtocolException.ProtocolVersionMismatch(version)
            val sessionId = UUID(buffer.long, buffer.long)
            val frameId = buffer.long
            val timestampUs = buffer.long
            val flags = buffer.readUInt16()
            if (flags and DatagramFlags.KNOWN_MASK.inv() != 0) throw ProtocolException.UnsupportedFlags(flags)
            val payload = ByteArray(data.size - BeamLinkProtocol.VIDEO_STREAM_FRAME_HEADER_SIZE)
            buffer.get(payload)
            return VideoStreamFrame(
                sessionId = sessionId,
                frameId = frameId,
                timestampUs = timestampUs,
                flags = flags,
                payload = payload,
            )
        }
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is VideoStreamFrame) return false
        return sessionId == other.sessionId && frameId == other.frameId &&
            timestampUs == other.timestampUs && flags == other.flags && payload.contentEquals(other.payload)
    }

    override fun hashCode(): Int {
        var result = sessionId.hashCode()
        result = 31 * result + frameId.hashCode()
        result = 31 * result + timestampUs.hashCode()
        result = 31 * result + flags
        result = 31 * result + payload.contentHashCode()
        return result
    }
}

/**
 * One entry in a remote directory listing.
 */
data class FileEntry(
    val name: String,
    val isDirectory: Boolean,
    val sizeBytes: Long,
    val modifiedAtUs: Long?,
    val isReadable: Boolean,
    val isTruncated: Boolean = false,
)

/**
 * A chunk of a file transfer carried on a dedicated QUIC stream.
 *
 * Same rationale as VideoStreamFrame: a stream delivers bytes in order, so the
 * chunk carries a 32-bit length and no reassembly fields. The header carries
 * transfer correlation and offset/total fields instead of video frame timing.
 *
 * Layout, big-endian: length(4) version(2) transferId(16) offset(8)
 * totalLength(8) flags(2) = 40 bytes, then the payload. The 4-byte length
 * prefix is consumed by the stream reader before [decode].
 */
data class FileChunk(
    val transferId: UUID,
    val offset: Long,
    val totalLength: Long,
    val flags: Int,
    val payload: ByteArray,
) {
    fun encode(): ByteArray {
        require(payload.size <= BeamLinkProtocol.MAX_FILE_CHUNK_PAYLOAD_BYTES) { "file chunk payload exceeds max" }
        val buffer = ByteBuffer.allocate(BeamLinkProtocol.FILE_CHUNK_HEADER_SIZE + payload.size).order(ByteOrder.BIG_ENDIAN)
        buffer.putInt(BeamLinkProtocol.FILE_CHUNK_HEADER_SIZE - 4 + payload.size)
        buffer.putShort(BeamLinkProtocol.PROTOCOL_VERSION.toShort())
        buffer.putLong(transferId.mostSignificantBits)
        buffer.putLong(transferId.leastSignificantBits)
        buffer.putLong(offset)
        buffer.putLong(totalLength)
        buffer.putShort(flags.toShort())
        buffer.put(payload)
        return buffer.array()
    }

    companion object {
        /** [data] is one chunk with its 4-byte length prefix already stripped
         *  by the stream framer (mirrors VideoStreamFrame.decode). */
        fun decode(data: ByteArray): FileChunk {
            if (data.size < BeamLinkProtocol.FILE_CHUNK_HEADER_SIZE - 4) throw ProtocolException.MessageTooShort
            val buffer = ByteBuffer.wrap(data).order(ByteOrder.BIG_ENDIAN)
            val version = buffer.readUInt16()
            if (version != BeamLinkProtocol.PROTOCOL_VERSION) throw ProtocolException.ProtocolVersionMismatch(version)
            val transferId = UUID(buffer.long, buffer.long)
            val offset = buffer.long
            val totalLength = buffer.long
            val flags = buffer.readUInt16()
            if (flags and FileChunkFlags.KNOWN_MASK.inv() != 0) throw ProtocolException.UnsupportedFlags(flags)
            val payload = ByteArray(data.size - (BeamLinkProtocol.FILE_CHUNK_HEADER_SIZE - 4))
            buffer.get(payload)
            return FileChunk(transferId, offset, totalLength, flags, payload)
        }
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is FileChunk) return false
        return transferId == other.transferId && offset == other.offset &&
            totalLength == other.totalLength && flags == other.flags && payload.contentEquals(other.payload)
    }

    override fun hashCode(): Int {
        var result = transferId.hashCode()
        result = 31 * result + offset.hashCode()
        result = 31 * result + totalLength.hashCode()
        result = 31 * result + flags
        result = 31 * result + payload.contentHashCode()
        return result
    }
}

data class VideoDatagram(
    val header: DatagramHeader,
    val payload: ByteArray,
) {
    init {
        header.validate(payload.size)
    }

    fun encode(): ByteArray = header.encode() + payload

    companion object {
        fun create(
            sessionId: UUID,
            streamId: Int = BeamLinkProtocol.VIDEO_STREAM_ID,
            frameId: Long,
            chunkIndex: Int,
            chunkCount: Int,
            timestampUs: Long,
            flags: Int,
            payload: ByteArray,
        ): VideoDatagram {
            validateUInt16(payload.size)
            val header = DatagramHeader(
                sessionId = sessionId,
                streamId = streamId,
                frameId = frameId,
                chunkIndex = chunkIndex,
                chunkCount = chunkCount,
                timestampUs = timestampUs,
                flags = flags,
                payloadLength = payload.size,
            )
            return VideoDatagram(header, payload)
        }

        fun decode(data: ByteArray): VideoDatagram {
            if (data.size < BeamLinkProtocol.DATAGRAM_HEADER_SIZE) throw ProtocolException.MessageTooShort
            val payloadByteCount = data.size - BeamLinkProtocol.DATAGRAM_HEADER_SIZE
            val header = DatagramHeader.decode(data, payloadByteCount)
            val payload = data.copyOfRange(BeamLinkProtocol.DATAGRAM_HEADER_SIZE, data.size)
            return VideoDatagram(header, payload)
        }
    }
}

data class AudioDatagramHeader(
    val protocolVersion: Int = BeamLinkProtocol.PROTOCOL_VERSION,
    val streamId: Int = BeamLinkProtocol.AUDIO_STREAM_ID,
    val packetId: Long,
    val timestampUs: Long,
) {
    init {
        validate()
    }

    fun encode(): ByteArray {
        val buffer = ByteBuffer.allocate(BeamLinkProtocol.AUDIO_DATAGRAM_HEADER_SIZE).order(ByteOrder.BIG_ENDIAN)
        buffer.putShort(protocolVersion.toShort())
        buffer.putShort(streamId.toShort())
        buffer.putLong(packetId)
        buffer.putLong(timestampUs)
        return buffer.array()
    }

    fun validate() {
        if (protocolVersion != BeamLinkProtocol.PROTOCOL_VERSION) throw ProtocolException.ProtocolVersionMismatch(protocolVersion)
        if (streamId != BeamLinkProtocol.AUDIO_STREAM_ID) throw ProtocolException.InvalidControlMessage
        validateUInt16(protocolVersion)
        validateUInt16(streamId)
    }

    companion object {
        fun decode(data: ByteArray): AudioDatagramHeader {
            if (data.size < BeamLinkProtocol.AUDIO_DATAGRAM_HEADER_SIZE) throw ProtocolException.MessageTooShort
            val buffer = ByteBuffer.wrap(data).order(ByteOrder.BIG_ENDIAN)
            return AudioDatagramHeader(
                protocolVersion = buffer.readUInt16(),
                streamId = buffer.readUInt16(),
                packetId = buffer.long,
                timestampUs = buffer.long,
            )
        }
    }
}

data class AudioDatagram(
    val header: AudioDatagramHeader,
    val payload: ByteArray,
) {
    init {
        if (payload.isEmpty() || encodeSize(payload) > BeamLinkProtocol.MAX_AUDIO_DATAGRAM_SIZE) {
            throw ProtocolException.PayloadLengthMismatch(
                BeamLinkProtocol.MAX_AUDIO_DATAGRAM_SIZE,
                encodeSize(payload),
            )
        }
    }

    fun encode(): ByteArray = header.encode() + payload

    companion object {
        fun create(packetId: Long, timestampUs: Long, payload: ByteArray): AudioDatagram = AudioDatagram(
            header = AudioDatagramHeader(packetId = packetId, timestampUs = timestampUs),
            payload = payload,
        )

        fun decode(data: ByteArray): AudioDatagram {
            val header = AudioDatagramHeader.decode(data)
            return AudioDatagram(
                header = header,
                payload = data.copyOfRange(BeamLinkProtocol.AUDIO_DATAGRAM_HEADER_SIZE, data.size),
            )
        }

        fun isAudioDatagram(data: ByteArray): Boolean {
            if (data.size <= BeamLinkProtocol.AUDIO_DATAGRAM_HEADER_SIZE || data.size > BeamLinkProtocol.MAX_AUDIO_DATAGRAM_SIZE) return false
            val buffer = ByteBuffer.wrap(data).order(ByteOrder.BIG_ENDIAN)
            return buffer.readUInt16() == BeamLinkProtocol.PROTOCOL_VERSION &&
                buffer.readUInt16() == BeamLinkProtocol.AUDIO_STREAM_ID
        }

        private fun encodeSize(payload: ByteArray): Int = BeamLinkProtocol.AUDIO_DATAGRAM_HEADER_SIZE + payload.size
    }
}

data class AssembledFrame(
    val sessionId: UUID,
    val streamId: Int,
    val frameId: Long,
    val timestampUs: Long,
    val flags: Int,
    val payload: ByteArray,
)

data class DroppedFrame(
    val frameId: Long,
    val code: ErrorCode,
)

class FrameReassembler {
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
    private val completeQueue = ArrayDeque<AssembledFrame>()

    var droppedIncompleteCount: Long = 0
        private set

    val completeFrames: List<AssembledFrame>
        get() = completeQueue.toList()

    val inflightFrameCount: Int
        get() = pendingFrames.size

    fun accept(data: ByteArray, arrivalTimestampUs: Long): List<AssembledFrame> = accept(VideoDatagram.decode(data), arrivalTimestampUs)

    fun accept(datagram: VideoDatagram, arrivalTimestampUs: Long): List<AssembledFrame> {
        val header = datagram.header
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

        evictOldestInflightIfNeeded()

        if (frame.chunks.size != frame.chunkCount || !pendingFrames.containsKey(frame.frameId)) return emptyList()

        val payload = ByteArrayOutputStream()
        for (index in 0 until frame.chunkCount) {
            payload.write(frame.chunks[index] ?: return emptyList())
        }
        val assembled = AssembledFrame(
            sessionId = frame.sessionId,
            streamId = frame.streamId,
            frameId = frame.frameId,
            timestampUs = frame.timestampUs,
            flags = frame.flags,
            payload = payload.toByteArray(),
        )
        pendingFrames.remove(frame.frameId)
        appendComplete(assembled)
        return listOf(assembled)
    }

    fun dropExpired(nowUs: Long): List<DroppedFrame> {
        val expiredIds = pendingFrames.values
            .filter { nowUs >= it.firstArrivalUs && nowUs - it.firstArrivalUs >= BeamLinkProtocol.INCOMPLETE_FRAME_TIMEOUT_US }
            .map { it.frameId }
        return expiredIds.mapNotNull(::dropIncomplete)
    }

    private fun evictOldestInflightIfNeeded() {
        while (pendingFrames.size > BeamLinkProtocol.MAX_INFLIGHT_FRAMES) {
            dropIncomplete(pendingFrames.keys.first())
        }
    }

    private fun dropIncomplete(frameId: Long): DroppedFrame? {
        pendingFrames.remove(frameId) ?: return null
        droppedIncompleteCount += 1
        return DroppedFrame(frameId, ErrorCode.INCOMPLETE_FRAME_DROPPED)
    }

    private fun appendComplete(frame: AssembledFrame) {
        completeQueue.addLast(frame)
        while (completeQueue.size > BeamLinkProtocol.MAX_COMPLETE_FRAMES) {
            completeQueue.removeFirst()
        }
    }
}

enum class ControlMessageType(val wireValue: String) {
    HELLO("HELLO"),
    PAIRING_REQUEST("PAIRING_REQUEST"),
    PAIRING_RESPONSE("PAIRING_RESPONSE"),
    PAIRING_REJECT("PAIRING_REJECT"),
    /** Phone→Mac, first message after connecting to a paired Mac: the token the
     * Mac issued in PAIRING_RESPONSE. Without it the Mac serves nothing. */
    DEVICE_AUTH("DEVICE_AUTH"),
    VIDEO_CONFIG("VIDEO_CONFIG"),
    AUDIO_CONFIG("AUDIO_CONFIG"),
    START_VIDEO("START_VIDEO"),
    STOP_VIDEO("STOP_VIDEO"),
    REQUEST_KEYFRAME("REQUEST_KEYFRAME"),
    /** Phone→Mac: every video frame up to `frameId` has left the receive path
     * (queued into the decoder or dropped on purpose). Cumulative. Sent only after
     * the Mac's VIDEO_CONFIG carried `frame_ack: true`: an older Mac fails to decode
     * an unknown type and throws away its control receive buffer. */
    FRAME_ACK("FRAME_ACK"),
    TELEMETRY_REPORT("TELEMETRY_REPORT"),
    PING("PING"),
    PONG("PONG"),
    INPUT_EVENT("INPUT_EVENT"),
    TEXT_FOCUS_CHANGED("TEXT_FOCUS_CHANGED"),
    CLIPBOARD_GET("CLIPBOARD_GET"),
    CLIPBOARD_SET("CLIPBOARD_SET"),
    CLIPBOARD_VALUE("CLIPBOARD_VALUE"),
    CLIPBOARD_ERROR("CLIPBOARD_ERROR"),
    MONITOR_LIST("MONITOR_LIST"),
    MONITOR_SELECT("MONITOR_SELECT"),
    MONITOR_SELECTED("MONITOR_SELECTED"),
    MONITOR_ERROR("MONITOR_ERROR"),
    HOST_WAKE("HOST_WAKE"),
    ERROR("ERROR"),
    DISCONNECT("DISCONNECT"),
    FILE_LIST_REQUEST("FILE_LIST_REQUEST"),
    FILE_LIST_RESPONSE("FILE_LIST_RESPONSE"),
    FILE_LIST_ERROR("FILE_LIST_ERROR"),
    FILE_DOWNLOAD_REQUEST("FILE_DOWNLOAD_REQUEST"),
    FILE_DOWNLOAD_BEGIN("FILE_DOWNLOAD_BEGIN"),
    FILE_UPLOAD_REQUEST("FILE_UPLOAD_REQUEST"),
    FILE_UPLOAD_BEGIN("FILE_UPLOAD_BEGIN"),
    FILE_TRANSFER_COMPLETE("FILE_TRANSFER_COMPLETE"),
    FILE_TRANSFER_ERROR("FILE_TRANSFER_ERROR"),
    FILE_OPERATION_REQUEST("FILE_OPERATION_REQUEST"),
    FILE_OPERATION_RESULT("FILE_OPERATION_RESULT"),
    TERMINAL_REQUEST("TERMINAL_REQUEST"),
    TERMINAL_RESPONSE("TERMINAL_RESPONSE"),
    TERMINAL_EVENT("TERMINAL_EVENT"),
    TERMINAL_STREAM_START("TERMINAL_STREAM_START"),
    TERMINAL_STREAM_STOP("TERMINAL_STREAM_STOP");

    companion object {
        fun fromWireValue(value: String): ControlMessageType = entries.firstOrNull { it.wireValue == value }
            ?: throw ProtocolException.InvalidControlMessage
    }
}

/** What a FILE_OPERATION_REQUEST asks the host to do. */
enum class FileOperation(val wireValue: String) {
    RENAME("RENAME"),
    DELETE("DELETE"),
    COPY("COPY"),
    MOVE("MOVE"),
    CREATE_DIRECTORY("CREATE_DIRECTORY"),
    CREATE_FILE("CREATE_FILE"),
    WRITE_FILE("WRITE_FILE");

    companion object {
        fun fromWireValue(value: String): FileOperation = entries.firstOrNull { it.wireValue == value }
            ?: throw ProtocolException.InvalidControlMessage
    }
}

enum class InputEventType(val wireValue: String) {
    MOUSE_MOVE("mouse_move"),
    MOUSE_DOWN("mouse_down"),
    MOUSE_UP("mouse_up"),
    MOUSE_SCROLL("mouse_scroll"),
    MOUSE_JOG("mouse_jog"),
    KEY_DOWN("key_down"),
    KEY_UP("key_up"),
    TEXT_INPUT("text_input");

    companion object {
        fun fromWireValue(value: String): InputEventType = entries.firstOrNull { it.wireValue == value }
            ?: throw ProtocolException.InvalidControlMessage
    }
}

data class MonitorInfo(
    val id: String,
    val name: String,
    val width: Int,
    val height: Int,
    val x: Int,
    val y: Int,
    val scale: Double,
    val primary: Boolean,
    val selected: Boolean
)

data class ControlMessage(
    val type: ControlMessageType,
    val protocolVersion: Int = BeamLinkProtocol.PROTOCOL_VERSION,
    val sessionId: UUID? = null,
    val timestampUs: Long? = null,
    val clientName: String? = null,
    val supportsDatagram: Boolean? = null,
    val requestedVideoStreamId: Int? = null,
    val videoStreamId: Int? = null,
    val defaultWidth: Int? = null,
    val defaultHeight: Int? = null,
    val defaultFps: Int? = null,
    val targetBitrateBps: Long? = null,
    val sampleRate: Long? = null,
    val channelCount: Int? = null,
    /** Sent with VIDEO_CONFIG: whether this client wants host audio at all.
     * Absent means the host keeps its previous behaviour. */
    val audioEnabled: Boolean? = null,
    /** Sent with VIDEO_CONFIG: whether this client wants the private session —
     * the host works on virtual displays with its real monitors blacked out.
     * Absent means the host keeps its own Display Mode setting. */
    val privacyEnabled: Boolean? = null,
    /** Sent with DISCONNECT: whether this client wants the host to lock its
     * screen when the session ends on purpose. Absent means the host keeps
     * its default behaviour (lock). */
    val lockScreen: Boolean? = null,
    val sleepDisplay: Boolean? = null,
    val streamId: Int? = null,
    val reason: String? = null,
    val lastCompleteFrameId: Long? = null,
    val completeQueueDepth: Int? = null,
    val inflightFrameCount: Int? = null,
    val droppedIncompleteCount: Long? = null,
    val renderedFrameCount: Long? = null,
    val decoderReady: Boolean? = null,
    val rttMs: Long? = null,
    val jitterMs: Long? = null,
    val packetLossPercent: Double? = null,
    val decodeTimeMs: Double? = null,
    val renderTimeMs: Double? = null,
    val decodeLatencyMs: Long? = null,
    val renderLatencyMs: Long? = null,
    val renderedFps: Double? = null,
    val receivedFps: Double? = null,
    val code: ErrorCode? = null,
    val message: String? = null,
    val fatal: Boolean? = null,
    val frameId: Long? = null,
    val sequence: Long? = null,
    val eventType: InputEventType? = null,
    val x: Double? = null,
    val y: Double? = null,
    val button: Int? = null,
    val clickCount: Int? = null,
    val keyCode: Int? = null,
    val modifierFlags: Int? = null,
    val scrollDeltaX: Double? = null,
    val scrollDeltaY: Double? = null,
    val text: String? = null,
    val deviceName: String? = null,
    val deviceId: UUID? = null,
    val publicKeyFingerprint: String? = null,
    val accepted: Boolean? = null,
    val textFocused: Boolean? = null,
    val codec: String? = null,
    val requestId: UUID? = null,
    val clipboardText: String? = null,
    val clipboardByteCount: Int? = null,
    val errorMessage: String? = null,
    val monitorId: String? = null,
    val monitorName: String? = null,
    val monitorWidth: Int? = null,
    val monitorHeight: Int? = null,
    val monitorX: Int? = null,
    val monitorY: Int? = null,
    val monitorScale: Double? = null,
    val monitorPrimary: Boolean? = null,
    val monitorSelected: Boolean? = null,
    val monitors: List<MonitorInfo>? = null,
    val directoryPath: String? = null,
    val fileEntries: List<FileEntry>? = null,
    val filePath: String? = null,
    val fileName: String? = null,
    val totalBytes: Long? = null,
    val bytesTransferred: Long? = null,
    val direction: String? = null,
    val transferStatus: String? = null,
    val transferCode: String? = null,
    val fileOperation: FileOperation? = null,
    val sourcePaths: List<String>? = null,
    val destinationPath: String? = null,
    val newName: String? = null,
    val resultPaths: List<String>? = null,
    /** Terminal id scopes an existing FILE_DOWNLOAD_REQUEST to the live pane cwd.
     * It is separate from terminalPayload because file bytes still use the
     * established 0x02 transfer stream. */
    val terminalId: String? = null,
    /** Terminal Workspace (v3): runtime control JSON verbatim (request /
     * response / event bodies). Frame bytes never ride control messages. */
    val terminalPayload: String? = null,
    /** Per-device secret: received in PAIRING_RESPONSE, sent in DEVICE_AUTH. */
    val authToken: String? = null,
    /** Phone → Mac PAIRING_REQUEST: the single-use secret read from the Mac's pairing QR. A match
     * pairs without the approval prompt. Absent for manual entry and older QR codes. */
    val pairingSecret: String? = null,
    /** Sent with VIDEO_CONFIG (both ways) and START_VIDEO (phone→Mac): the sender
     * speaks FRAME_ACK flow control. Absent means it does not. */
    val frameAck: Boolean? = null,
    /** Mac → phone VIDEO_CONFIG and PAIRING_RESPONSE: hardware addresses
     * (`aa:bb:cc:dd:ee:ff`) a Wake-on-LAN packet can wake. Absent when unknown. */
    val wakeMac: List<String>? = null,
    /** Phone → Mac VIDEO_CONFIG: size the Mac's virtual screen to this phone
     * (`fit_width`×`fit_height`: requested size, current orientation). Old Macs ignore it. */
    val fitDisplay: Boolean? = null,
    val fitWidth: Int? = null,
    val fitHeight: Int? = null,
) {
    companion object {
        const val ALL_MONITORS_ID = "ALL"
        private const val MAX_CLIPBOARD_TEXT_BYTES = 64 * 1024
        /** Text viewer/editor writes stay on the control stream. */
        const val MAX_INLINE_FILE_TEXT_BYTES = 128 * 1024
        /** Upper bound on paths in a single file operation. */
        const val MAX_FILE_OPERATION_PATHS = 1_000
    }

    init {
        validate()
    }

    fun validate() {
        if (protocolVersion != BeamLinkProtocol.PROTOCOL_VERSION) throw ProtocolException.ProtocolVersionMismatch(protocolVersion)

        when (type) {
            ControlMessageType.INPUT_EVENT -> {
                if (sessionId == null || timestampUs == null || eventType == null) throw ProtocolException.InvalidControlMessage
                when (eventType) {
                    InputEventType.MOUSE_MOVE -> validateNormalizedCoordinates()
                    InputEventType.MOUSE_DOWN,
                    InputEventType.MOUSE_UP -> {
                        validateNormalizedCoordinates()
                        if (button == null || button !in 0..2) throw ProtocolException.InvalidControlMessage
                        if (clickCount != null && clickCount !in 1..2) throw ProtocolException.InvalidControlMessage
                    }
                    InputEventType.MOUSE_SCROLL -> {
                        validateNormalizedCoordinates()
                        if (scrollDeltaX == null || scrollDeltaY == null) throw ProtocolException.InvalidControlMessage
                    }
                    InputEventType.MOUSE_JOG -> {
                        if (scrollDeltaX == null || scrollDeltaY == null) throw ProtocolException.InvalidControlMessage
                    }
                    InputEventType.KEY_DOWN,
                    InputEventType.KEY_UP -> {
                        if (keyCode == null || modifierFlags == null) throw ProtocolException.InvalidControlMessage
                    }
                    InputEventType.TEXT_INPUT -> {
                        if (text.isNullOrEmpty()) throw ProtocolException.InvalidControlMessage
                    }
                }
            }
            ControlMessageType.TEXT_FOCUS_CHANGED -> {
                if (sessionId == null || textFocused == null) throw ProtocolException.InvalidControlMessage
            }
            ControlMessageType.PAIRING_REQUEST -> {
                if (deviceName.isNullOrEmpty() || deviceId == null || publicKeyFingerprint.isNullOrEmpty()) {
                    throw ProtocolException.InvalidControlMessage
                }
            }
            ControlMessageType.PAIRING_RESPONSE -> {
                if (deviceName.isNullOrEmpty() || message.isNullOrEmpty()) {
                    throw ProtocolException.InvalidControlMessage
                }
            }
            ControlMessageType.PAIRING_REJECT -> {
                if (reason.isNullOrEmpty()) {
                    throw ProtocolException.InvalidControlMessage
                }
            }
            ControlMessageType.DEVICE_AUTH -> {
                if (authToken.isNullOrEmpty() || authToken.length > 256) {
                    throw ProtocolException.InvalidControlMessage
                }
            }
            ControlMessageType.VIDEO_CONFIG -> {
                if (defaultWidth == null || defaultWidth <= 0 ||
                    defaultHeight == null || defaultHeight <= 0 ||
                    defaultFps == null || defaultFps <= 0 ||
                    targetBitrateBps == null || targetBitrateBps <= 0) {
                    throw ProtocolException.InvalidControlMessage
                }
            }
            ControlMessageType.AUDIO_CONFIG -> {
                if (streamId != BeamLinkProtocol.AUDIO_STREAM_ID ||
                    sampleRate == null || sampleRate <= 0 ||
                    channelCount == null || channelCount <= 0 ||
                    codec.isNullOrEmpty()) {
                    throw ProtocolException.InvalidControlMessage
                }
            }
            ControlMessageType.CLIPBOARD_GET -> {
                if (requestId == null) throw ProtocolException.InvalidControlMessage
            }
            ControlMessageType.CLIPBOARD_SET,
            ControlMessageType.CLIPBOARD_VALUE -> {
                val text = clipboardText
                val byteCount = clipboardByteCount
                if (requestId == null || text == null || byteCount == null || byteCount < 0) {
                    throw ProtocolException.InvalidControlMessage
                }
                val actualByteCount = text.toByteArray(Charsets.UTF_8).size
                if (byteCount != actualByteCount || byteCount > MAX_CLIPBOARD_TEXT_BYTES) {
                    throw ProtocolException.InvalidControlMessage
                }
            }
            ControlMessageType.CLIPBOARD_ERROR -> {
                if (requestId == null || errorMessage.isNullOrEmpty()) throw ProtocolException.InvalidControlMessage
            }
            ControlMessageType.MONITOR_LIST -> {
                val list = monitors
                if (!list.isNullOrEmpty()) {
                    for (monitor in list) {
                        if (monitor.id.isEmpty() || monitor.name.isEmpty() ||
                            monitor.width <= 0 || monitor.height <= 0 || monitor.scale <= 0.0) {
                            throw ProtocolException.InvalidControlMessage
                        }
                    }
                } else {
                    if (monitorId.isNullOrEmpty() || monitorName.isNullOrEmpty() ||
                        monitorWidth == null || monitorWidth <= 0 ||
                        monitorHeight == null || monitorHeight <= 0 ||
                        monitorX == null || monitorY == null ||
                        monitorScale == null || monitorScale <= 0.0 ||
                        monitorPrimary == null || monitorSelected == null) {
                        throw ProtocolException.InvalidControlMessage
                    }
                }
            }
            ControlMessageType.MONITOR_SELECT,
            ControlMessageType.MONITOR_SELECTED -> {
                if (monitorId.isNullOrEmpty()) throw ProtocolException.InvalidControlMessage
            }
            ControlMessageType.MONITOR_ERROR -> {
                if (monitorId.isNullOrEmpty() || errorMessage.isNullOrEmpty()) throw ProtocolException.InvalidControlMessage
            }
            ControlMessageType.FILE_LIST_REQUEST -> {
                if (requestId == null || directoryPath.isNullOrEmpty()) throw ProtocolException.InvalidControlMessage
            }
            ControlMessageType.FILE_LIST_RESPONSE -> {
                if (requestId == null || fileEntries == null) throw ProtocolException.InvalidControlMessage
                for (entry in fileEntries) {
                    if (entry.name.isEmpty()) throw ProtocolException.InvalidControlMessage
                }
            }
            ControlMessageType.FILE_LIST_ERROR -> {
                if (requestId == null || errorMessage.isNullOrEmpty()) throw ProtocolException.InvalidControlMessage
            }
            ControlMessageType.FILE_DOWNLOAD_REQUEST -> {
                if (requestId == null || filePath.isNullOrEmpty()) throw ProtocolException.InvalidControlMessage
            }
            ControlMessageType.FILE_DOWNLOAD_BEGIN,
            ControlMessageType.FILE_UPLOAD_BEGIN -> {
                if (requestId == null || totalBytes == null) throw ProtocolException.InvalidControlMessage
            }
            ControlMessageType.FILE_UPLOAD_REQUEST -> {
                if (requestId == null || directoryPath.isNullOrEmpty() ||
                    fileName.isNullOrEmpty() || totalBytes == null) {
                    throw ProtocolException.InvalidControlMessage
                }
            }
            ControlMessageType.FILE_TRANSFER_COMPLETE -> {
                if (requestId == null || transferStatus.isNullOrEmpty()) throw ProtocolException.InvalidControlMessage
            }
            ControlMessageType.FILE_TRANSFER_ERROR -> {
                if (requestId == null || errorMessage.isNullOrEmpty()) throw ProtocolException.InvalidControlMessage
            }
            ControlMessageType.FILE_OPERATION_REQUEST -> {
                if (requestId == null || fileOperation == null) throw ProtocolException.InvalidControlMessage
                if ((sourcePaths?.size ?: 0) > MAX_FILE_OPERATION_PATHS) throw ProtocolException.InvalidControlMessage
                when (fileOperation) {
                    FileOperation.RENAME -> {
                        if (sourcePaths?.size != 1 || sourcePaths[0].isEmpty() || newName.isNullOrEmpty()) {
                            throw ProtocolException.InvalidControlMessage
                        }
                    }
                    FileOperation.DELETE -> {
                        if (sourcePaths.isNullOrEmpty() || sourcePaths.any { it.isEmpty() }) {
                            throw ProtocolException.InvalidControlMessage
                        }
                    }
                    FileOperation.COPY, FileOperation.MOVE -> {
                        if (sourcePaths.isNullOrEmpty() || sourcePaths.any { it.isEmpty() } ||
                            destinationPath.isNullOrEmpty()
                        ) {
                            throw ProtocolException.InvalidControlMessage
                        }
                    }
                    FileOperation.CREATE_DIRECTORY,
                    FileOperation.CREATE_FILE -> {
                        if (destinationPath.isNullOrEmpty() || newName.isNullOrEmpty()) {
                            throw ProtocolException.InvalidControlMessage
                        }
                    }
                    FileOperation.WRITE_FILE -> {
                        if (sourcePaths?.size != 1 || sourcePaths[0].isEmpty() || text == null ||
                            text.toByteArray(StandardCharsets.UTF_8).size > MAX_INLINE_FILE_TEXT_BYTES
                        ) {
                            throw ProtocolException.InvalidControlMessage
                        }
                    }
                }
            }
            ControlMessageType.FILE_OPERATION_RESULT -> {
                if (requestId == null || transferStatus.isNullOrEmpty()) throw ProtocolException.InvalidControlMessage
            }
            ControlMessageType.TERMINAL_REQUEST,
            ControlMessageType.TERMINAL_RESPONSE -> {
                if (requestId == null || terminalPayload.isNullOrEmpty() ||
                    terminalPayload.toByteArray(StandardCharsets.UTF_8).size >
                    BeamLinkProtocol.TERMINAL_CONTROL_MAX_PAYLOAD_BYTES
                ) throw ProtocolException.InvalidControlMessage
            }
            ControlMessageType.TERMINAL_EVENT -> {
                if (terminalPayload.isNullOrEmpty() ||
                    terminalPayload.toByteArray(StandardCharsets.UTF_8).size >
                    BeamLinkProtocol.TERMINAL_CONTROL_MAX_PAYLOAD_BYTES
                ) throw ProtocolException.InvalidControlMessage
            }
            ControlMessageType.TERMINAL_STREAM_START,
            ControlMessageType.TERMINAL_STREAM_STOP -> {
                // No payload required; lifecycle signalling only.
            }
            ControlMessageType.FRAME_ACK -> {
                if (frameId == null) throw ProtocolException.InvalidControlMessage
            }
            else -> {}
        }
    }

    private fun validateNormalizedCoordinates() {
        if (x == null || y == null || x !in 0.0..1.0 || y !in 0.0..1.0) throw ProtocolException.InvalidControlMessage
    }

}

object ControlCodec {
    fun encode(message: ControlMessage): ByteArray {
        message.validate()
        val payload = message.toJson().toByteArray(StandardCharsets.UTF_8)
        val buffer = ByteBuffer.allocate(4 + payload.size).order(ByteOrder.BIG_ENDIAN)
        buffer.putInt(payload.size)
        buffer.put(payload)
        return buffer.array()
    }

    fun decode(data: ByteArray): ControlMessage {
        if (data.size < 4) throw ProtocolException.MessageTooShort
        val buffer = ByteBuffer.wrap(data).order(ByteOrder.BIG_ENDIAN)
        val expectedLength = buffer.int.toLong() and 0xffffffffL
        val payload = data.copyOfRange(4, data.size)
        if (payload.size.toLong() != expectedLength) throw ProtocolException.ControlPayloadLengthMismatch(expectedLength, payload.size)
        return payload.toString(StandardCharsets.UTF_8).parseControlMessage().also { it.validate() }
    }
}

private fun ControlMessage.toJson(): String {
    val fields = linkedMapOf<String, Any?>()
    fields["type"] = type.wireValue
    fields["protocol_version"] = protocolVersion
    fields["session_id"] = sessionId?.toString()
    fields["timestamp_us"] = timestampUs
    fields["client_name"] = clientName
    fields["supports_datagram"] = supportsDatagram
    fields["requested_video_stream_id"] = requestedVideoStreamId
    fields["video_stream_id"] = videoStreamId
    fields["default_width"] = defaultWidth
    fields["default_height"] = defaultHeight
    fields["default_fps"] = defaultFps
    fields["target_bitrate_bps"] = targetBitrateBps
    fields["sample_rate"] = sampleRate
    fields["channels"] = channelCount
    fields["audio_enabled"] = audioEnabled
    fields["privacy_enabled"] = privacyEnabled
    fields["lock_screen"] = lockScreen
    fields["sleep_display"] = sleepDisplay
    fields["stream_id"] = streamId
    fields["reason"] = reason
    fields["last_complete_frame_id"] = lastCompleteFrameId
    fields["complete_queue_depth"] = completeQueueDepth
    fields["inflight_frame_count"] = inflightFrameCount
    fields["dropped_incomplete_count"] = droppedIncompleteCount
    fields["rendered_frame_count"] = renderedFrameCount
    fields["decoder_ready"] = decoderReady
    fields["rtt_ms"] = rttMs
    fields["jitter_ms"] = jitterMs
    fields["packet_loss_percent"] = packetLossPercent
    fields["decode_time_ms"] = decodeTimeMs
    fields["render_time_ms"] = renderTimeMs
    fields["decode_latency_ms"] = decodeLatencyMs
    fields["render_latency_ms"] = renderLatencyMs
    fields["rendered_fps"] = renderedFps
    fields["received_fps"] = receivedFps
    fields["code"] = code?.wireValue
    fields["message"] = message
    fields["fatal"] = fatal
    fields["frame_id"] = frameId
    fields["sequence"] = sequence
    fields["event_type"] = eventType?.wireValue
    fields["x"] = x
    fields["y"] = y
    fields["button"] = button
    fields["click_count"] = clickCount
    fields["key_code"] = keyCode
    fields["modifier_flags"] = modifierFlags
    fields["scroll_delta_x"] = scrollDeltaX
    fields["scroll_delta_y"] = scrollDeltaY
    fields["text"] = text
    fields["device_name"] = deviceName
    fields["device_id"] = deviceId?.toString()
    fields["public_key_fingerprint"] = publicKeyFingerprint
    fields["accepted"] = accepted
    fields["text_focused"] = textFocused
    fields["codec"] = codec
    fields["request_id"] = requestId?.toString()
    fields["clipboard_text"] = clipboardText
    fields["clipboard_byte_count"] = clipboardByteCount
    fields["error_message"] = errorMessage
    fields["monitor_id"] = monitorId
    fields["monitor_name"] = monitorName
    fields["monitor_width"] = monitorWidth
    fields["monitor_height"] = monitorHeight
    fields["monitor_x"] = monitorX
    fields["monitor_y"] = monitorY
    fields["monitor_scale"] = monitorScale
    fields["monitor_primary"] = monitorPrimary
    fields["monitor_selected"] = monitorSelected
    monitors?.let { fields["monitors"] = it }
    fields["directory_path"] = directoryPath
    fileEntries?.let { fields["file_entries"] = it }
    fields["file_path"] = filePath
    fields["file_name"] = fileName
    fields["total_bytes"] = totalBytes
    fields["bytes_transferred"] = bytesTransferred
    fields["direction"] = direction
    fields["transfer_status"] = transferStatus
    fields["transfer_code"] = transferCode
    fields["file_operation"] = fileOperation?.wireValue
    sourcePaths?.let { fields["source_paths"] = it }
    fields["destination_path"] = destinationPath
    fields["new_name"] = newName
    resultPaths?.let { fields["result_paths"] = it }
    fields["terminal_id"] = terminalId
    fields["terminal_payload"] = terminalPayload
    fields["auth_token"] = authToken
    fields["pairing_secret"] = pairingSecret
    fields["frame_ack"] = frameAck
    wakeMac?.let { fields["wake_mac"] = it }
    fields["fit_display"] = fitDisplay
    fields["fit_width"] = fitWidth
    fields["fit_height"] = fitHeight
    return fields.filterValues { it != null }
        .entries
        .sortedBy { it.key }
        .joinToString(prefix = "{", postfix = "}") { (key, value) -> "\"$key\":${value.toJsonValue()}" }
}

private fun Any?.toJsonValue(): String = when (this) {
    null -> "null"
    is String -> "\"${jsonEscape(this)}\""
    is Boolean -> toString()
    is Number -> toString()
    is List<*> -> this.joinToString(prefix = "[", postfix = "]") { it.toJsonValue() }
    is MonitorInfo -> "{\"id\":\"${jsonEscape(id)}\",\"name\":\"${jsonEscape(name)}\",\"width\":$width,\"height\":$height,\"x\":$x,\"y\":$y,\"scale\":$scale,\"primary\":$primary,\"selected\":$selected}"
    is FileEntry -> {
        val modified = modifiedAtUs?.toString() ?: "null"
        "{\"name\":\"${jsonEscape(name)}\",\"is_directory\":$isDirectory,\"size_bytes\":$sizeBytes,\"modified_at_us\":$modified,\"is_readable\":$isReadable}"
    }
    else -> "\"${jsonEscape(toString())}\""
}

private fun jsonEscape(value: String): String = buildString {
    value.forEach { char ->
        when (char) {
            '\\' -> append("\\\\")
            '"' -> append("\\\"")
            '\n' -> append("\\n")
            '\r' -> append("\\r")
            '\t' -> append("\\t")
            else -> append(char)
        }
    }
}

private fun String.parseControlMessage(): ControlMessage {
    val fields = parseFlatJsonObject(this)
    return ControlMessage(
        type = ControlMessageType.fromWireValue(fields.requireString("type")),
        protocolVersion = fields.requireLong("protocol_version").toInt(),
        sessionId = fields.stringOrNull("session_id")?.let(UUID::fromString),
        timestampUs = fields.longOrNull("timestamp_us"),
        clientName = fields.stringOrNull("client_name"),
        supportsDatagram = fields.booleanOrNull("supports_datagram"),
        requestedVideoStreamId = fields.longOrNull("requested_video_stream_id")?.toInt(),
        videoStreamId = fields.longOrNull("video_stream_id")?.toInt(),
        defaultWidth = fields.longOrNull("default_width")?.toInt(),
        defaultHeight = fields.longOrNull("default_height")?.toInt(),
        defaultFps = fields.longOrNull("default_fps")?.toInt(),
        targetBitrateBps = fields.longOrNull("target_bitrate_bps"),
        sampleRate = fields.longOrNull("sample_rate"),
        channelCount = fields.longOrNull("channels")?.toInt(),
        audioEnabled = fields.booleanOrNull("audio_enabled"),
        privacyEnabled = fields.booleanOrNull("privacy_enabled"),
        lockScreen = fields.booleanOrNull("lock_screen"),
        sleepDisplay = fields.booleanOrNull("sleep_display"),
        streamId = fields.longOrNull("stream_id")?.toInt(),
        reason = fields.stringOrNull("reason"),
        lastCompleteFrameId = fields.longOrNull("last_complete_frame_id"),
        completeQueueDepth = fields.longOrNull("complete_queue_depth")?.toInt(),
        inflightFrameCount = fields.longOrNull("inflight_frame_count")?.toInt(),
        droppedIncompleteCount = fields.longOrNull("dropped_incomplete_count"),
        renderedFrameCount = fields.longOrNull("rendered_frame_count"),
        decoderReady = fields.booleanOrNull("decoder_ready"),
        rttMs = fields.longOrNull("rtt_ms"),
        jitterMs = fields.longOrNull("jitter_ms"),
        packetLossPercent = fields.doubleOrNull("packet_loss_percent"),
        decodeTimeMs = fields.doubleOrNull("decode_time_ms"),
        renderTimeMs = fields.doubleOrNull("render_time_ms"),
        decodeLatencyMs = fields.longOrNull("decode_latency_ms"),
        renderLatencyMs = fields.longOrNull("render_latency_ms"),
        renderedFps = fields.doubleOrNull("rendered_fps"),
        receivedFps = fields.doubleOrNull("received_fps"),
        code = fields.stringOrNull("code")?.let(ErrorCode::fromWireValue),
        message = fields.stringOrNull("message"),
        fatal = fields.booleanOrNull("fatal"),
        frameId = fields.longOrNull("frame_id"),
        sequence = fields.longOrNull("sequence"),
        eventType = fields.stringOrNull("event_type")?.let(InputEventType::fromWireValue),
        x = fields.doubleOrNull("x"),
        y = fields.doubleOrNull("y"),
        button = fields.longOrNull("button")?.toInt(),
        clickCount = fields.longOrNull("click_count")?.toInt(),
        keyCode = fields.longOrNull("key_code")?.toInt(),
        modifierFlags = fields.longOrNull("modifier_flags")?.toInt(),
        scrollDeltaX = fields.doubleOrNull("scroll_delta_x"),
        scrollDeltaY = fields.doubleOrNull("scroll_delta_y"),
        text = fields.stringOrNull("text"),
        deviceName = fields.stringOrNull("device_name"),
        deviceId = fields.stringOrNull("device_id")?.let(UUID::fromString),
        publicKeyFingerprint = fields.stringOrNull("public_key_fingerprint"),
        accepted = fields.booleanOrNull("accepted"),
        textFocused = fields.booleanOrNull("text_focused"),
        codec = fields.stringOrNull("codec"),
        requestId = fields.stringOrNull("request_id")?.let(UUID::fromString),
        clipboardText = fields.stringOrNull("clipboard_text"),
        clipboardByteCount = fields.longOrNull("clipboard_byte_count")?.toInt(),
        errorMessage = fields.stringOrNull("error_message"),
        monitorId = fields.stringOrNull("monitor_id"),
        monitorName = fields.stringOrNull("monitor_name"),
        monitorWidth = fields.longOrNull("monitor_width")?.toInt(),
        monitorHeight = fields.longOrNull("monitor_height")?.toInt(),
        monitorX = fields.longOrNull("monitor_x")?.toInt(),
        monitorY = fields.longOrNull("monitor_y")?.toInt(),
        monitorScale = fields.doubleOrNull("monitor_scale"),
        monitorPrimary = fields.booleanOrNull("monitor_primary"),
        monitorSelected = fields.booleanOrNull("monitor_selected"),
        monitors = fields.monitorInfoListOrNull("monitors"),
        directoryPath = fields.stringOrNull("directory_path"),
        fileEntries = fields.fileEntryListOrNull("file_entries"),
        filePath = fields.stringOrNull("file_path"),
        fileName = fields.stringOrNull("file_name"),
        totalBytes = fields.longOrNull("total_bytes"),
        bytesTransferred = fields.longOrNull("bytes_transferred"),
        direction = fields.stringOrNull("direction"),
        transferStatus = fields.stringOrNull("transfer_status"),
        transferCode = fields.stringOrNull("transfer_code"),
        fileOperation = fields.stringOrNull("file_operation")?.let(FileOperation::fromWireValue),
        sourcePaths = fields.stringListOrNull("source_paths"),
        destinationPath = fields.stringOrNull("destination_path"),
        newName = fields.stringOrNull("new_name"),
        resultPaths = fields.stringListOrNull("result_paths"),
        terminalId = fields.stringOrNull("terminal_id"),
        terminalPayload = fields.stringOrNull("terminal_payload"),
        authToken = fields.stringOrNull("auth_token"),
        pairingSecret = fields.stringOrNull("pairing_secret"),
        frameAck = fields.booleanOrNull("frame_ack"),
        wakeMac = fields.stringListOrNull("wake_mac"),
        fitDisplay = fields.booleanOrNull("fit_display"),
        fitWidth = fields.longOrNull("fit_width")?.toInt(),
        fitHeight = fields.longOrNull("fit_height")?.toInt(),
    )
}

/** Parses a JSON array of strings, mirroring how monitors and entries decode. */
private fun Map<String, String>.stringListOrNull(key: String): List<String>? {
    val raw = get(key) ?: return null
    val trimmed = raw.trim()
    if (!trimmed.startsWith('[') || !trimmed.endsWith(']')) return null
    val body = trimmed.substring(1, trimmed.length - 1).trim()
    if (body.isEmpty()) return emptyList()
    val result = mutableListOf<String>()
    var index = 0
    while (index < body.length) {
        while (index < body.length && body[index].isWhitespace()) index++
        if (index >= body.length || body[index] != '"') return null
        val builder = StringBuilder()
        index++
        var escaped = false
        while (index < body.length) {
            val char = body[index]
            if (escaped) {
                builder.append(
                    when (char) {
                        'n' -> '\n'
                        'r' -> '\r'
                        't' -> '\t'
                        else -> char
                    }
                )
                escaped = false
            } else when (char) {
                '\\' -> escaped = true
                '"' -> break
                else -> builder.append(char)
            }
            index++
        }
        if (index >= body.length) return null
        result.add(builder.toString())
        index++
        while (index < body.length && body[index].isWhitespace()) index++
        if (index < body.length) {
            if (body[index] != ',') return null
            index++
        }
    }
    return result
}

private fun Map<String, String>.fileEntryListOrNull(key: String): List<FileEntry>? {
    val raw = get(key) ?: return null
    val trimmed = raw.trim()
    if (!trimmed.startsWith('[') || !trimmed.endsWith(']')) return null
    val body = trimmed.substring(1, trimmed.length - 1).trim()
    if (body.isEmpty()) return emptyList()
    val result = mutableListOf<FileEntry>()
    var index = 0
    while (index < body.length) {
        while (index < body.length && body[index].isWhitespace()) index++
        if (index >= body.length || body[index] != '{') return null
        val objectEnd = body.findMatchingBrace(index)
        if (objectEnd == -1) return null
        val objectBody = body.substring(index + 1, objectEnd)
        val objFields = parseFlatJsonObject("{$objectBody}")
        result.add(
            FileEntry(
                name = objFields.requireString("name"),
                isDirectory = objFields.booleanOrNull("is_directory") ?: false,
                sizeBytes = objFields.longOrNull("size_bytes") ?: 0L,
                modifiedAtUs = objFields.longOrNull("modified_at_us"),
                isReadable = objFields.booleanOrNull("is_readable") ?: true,
                isTruncated = objFields.booleanOrNull("is_truncated") ?: false,
            )
        )
        index = objectEnd + 1
        while (index < body.length && body[index].isWhitespace()) index++
        if (index < body.length) {
            if (body[index] != ',') return null
            index++
        }
    }
    return result
}

private fun Map<String, String>.monitorInfoListOrNull(key: String): List<MonitorInfo>? {
    val raw = get(key) ?: return null
    val trimmed = raw.trim()
    if (!trimmed.startsWith('[') || !trimmed.endsWith(']')) return null
    val body = trimmed.substring(1, trimmed.length - 1).trim()
    if (body.isEmpty()) return emptyList()
    val result = mutableListOf<MonitorInfo>()
    var index = 0
    while (index < body.length) {
        while (index < body.length && body[index].isWhitespace()) index++
        if (index >= body.length || body[index] != '{') return null
        val objectEnd = body.findMatchingBrace(index)
        if (objectEnd == -1) return null
        val objectBody = body.substring(index + 1, objectEnd)
        val objFields = parseFlatJsonObject("{$objectBody}")
        result.add(
            MonitorInfo(
                id = objFields.requireString("id"),
                name = objFields.requireString("name"),
                width = objFields.requireLong("width").toInt(),
                height = objFields.requireLong("height").toInt(),
                x = objFields.requireLong("x").toInt(),
                y = objFields.requireLong("y").toInt(),
                scale = objFields.doubleOrNull("scale") ?: 1.0,
                primary = objFields.booleanOrNull("primary") ?: false,
                selected = objFields.booleanOrNull("selected") ?: false
            )
        )
        index = objectEnd + 1
        while (index < body.length && body[index].isWhitespace()) index++
        if (index < body.length) {
            if (body[index] != ',') return null
            index++
        }
    }
    return result
}

private fun String.findMatchingBrace(start: Int): Int {
    var depth = 0
    var inString = false
    var escaped = false
    for (index in start until length) {
        val char = this[index]
        if (inString) {
            if (escaped) {
                escaped = false
            } else if (char == '\\') {
                escaped = true
            } else if (char == '"') {
                inString = false
            }
        } else {
            when (char) {
                '"' -> inString = true
                '{' -> depth++
                '}' -> {
                    depth--
                    if (depth == 0) return index
                }
            }
        }
    }
    return -1
}

private fun String.findMatchingBracket(start: Int): Int {
    var depth = 0
    var inString = false
    var escaped = false
    for (index in start until length) {
        val char = this[index]
        if (inString) {
            if (escaped) {
                escaped = false
            } else if (char == '\\') {
                escaped = true
            } else if (char == '"') {
                inString = false
            }
        } else {
            when (char) {
                '"' -> inString = true
                '[' -> depth++
                ']' -> {
                    depth--
                    if (depth == 0) return index
                }
            }
        }
    }
    return -1
}

private fun parseFlatJsonObject(json: String): Map<String, String> {
    val trimmed = json.trim()
    if (!trimmed.startsWith("{") || !trimmed.endsWith("}")) throw ProtocolException.InvalidControlMessage
    val body = trimmed.substring(1, trimmed.length - 1).trim()
    if (body.isEmpty()) return emptyMap()
    val fields = linkedMapOf<String, String>()
    var index = 0
    while (index < body.length) {
        while (index < body.length && body[index].isWhitespace()) index++
        if (index >= body.length || body[index] != '"') throw ProtocolException.InvalidControlMessage
        val keyEnd = body.findStringEnd(index + 1)
        val key = body.substring(index + 1, keyEnd).unescapeJson()
        index = keyEnd + 1
        while (index < body.length && body[index].isWhitespace()) index++
        if (index >= body.length || body[index] != ':') throw ProtocolException.InvalidControlMessage
        index++
        while (index < body.length && body[index].isWhitespace()) index++
        val value: String
        if (index < body.length && body[index] == '"') {
            val valueEnd = body.findStringEnd(index + 1)
            value = body.substring(index, valueEnd + 1)
            index = valueEnd + 1
        } else if (index < body.length && body[index] == '{') {
            val valueEnd = body.findMatchingBrace(index)
            if (valueEnd == -1) throw ProtocolException.InvalidControlMessage
            value = body.substring(index, valueEnd + 1)
            index = valueEnd + 1
        } else if (index < body.length && body[index] == '[') {
            val valueEnd = body.findMatchingBracket(index)
            if (valueEnd == -1) throw ProtocolException.InvalidControlMessage
            value = body.substring(index, valueEnd + 1)
            index = valueEnd + 1
        } else {
            val valueEnd = body.indexOf(',', index).let { if (it == -1) body.length else it }
            value = body.substring(index, valueEnd).trim()
            index = valueEnd
        }
        fields[key] = value
        while (index < body.length && body[index].isWhitespace()) index++
        if (index < body.length) {
            if (body[index] != ',') throw ProtocolException.InvalidControlMessage
            index++
        }
    }
    return fields
}

private fun String.findStringEnd(start: Int): Int {
    var escaped = false
    for (index in start until length) {
        val char = this[index]
        if (escaped) {
            escaped = false
        } else if (char == '\\') {
            escaped = true
        } else if (char == '"') {
            return index
        }
    }
    throw ProtocolException.InvalidControlMessage
}

private fun String.unescapeJson(): String {
    val raw = if (startsWith('"') && endsWith('"')) substring(1, length - 1) else this
    val builder = StringBuilder()
    var index = 0
    while (index < raw.length) {
        val char = raw[index]
        if (char == '\\' && index + 1 < raw.length) {
            builder.append(
                when (raw[index + 1]) {
                    '\\' -> '\\'
                    '"' -> '"'
                    'n' -> '\n'
                    'r' -> '\r'
                    't' -> '\t'
                    else -> raw[index + 1]
                }
            )
            index += 2
        } else {
            builder.append(char)
            index++
        }
    }
    return builder.toString()
}

private fun Map<String, String>.requireString(key: String): String = stringOrNull(key) ?: throw ProtocolException.InvalidControlMessage
private fun Map<String, String>.stringOrNull(key: String): String? = get(key)?.takeIf { it != "null" }?.unescapeJson()
private fun Map<String, String>.requireLong(key: String): Long = longOrNull(key) ?: throw ProtocolException.InvalidControlMessage
private fun Map<String, String>.longOrNull(key: String): Long? = get(key)?.takeIf { it != "null" }?.toLong()
private fun Map<String, String>.doubleOrNull(key: String): Double? = get(key)?.takeIf { it != "null" }?.toDouble()
private fun Map<String, String>.booleanOrNull(key: String): Boolean? = get(key)?.takeIf { it != "null" }?.toBooleanStrict()

private fun ByteBuffer.readUInt16(): Int = short.toInt() and 0xffff

private fun validateUInt16(value: Int) {
    if (value !in 0..0xffff) throw IllegalArgumentException("value out of UInt16 range: $value")
}
