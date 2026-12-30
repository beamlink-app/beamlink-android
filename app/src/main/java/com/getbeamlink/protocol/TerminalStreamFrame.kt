package com.getbeamlink.protocol

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.StandardCharsets

/** Kind byte of a terminal-frame record on the 0x03 stream. Mirrors
 * TerminalStreamFrame.swift / the BLT1 frame types. */
enum class TerminalFrameKind(val wireValue: Int) {
    DELTA(0x01),
    SNAPSHOT(0x02),
    HISTORY_CHUNK(0x03);

    companion object {
        fun fromWireValue(value: Int): TerminalFrameKind = entries.firstOrNull { it.wireValue == value }
            ?: throw ProtocolException.InvalidControlMessage
    }
}

/** One record of the host->client terminal-frame stream (protocol v3).
 *
 * Layout (big-endian), matching the macOS `TerminalStreamFrame`:
 *   recordLength(4) version(2) kind(1) terminalIdLen(1) terminalId(n)
 *   seq(8) cols(2) rows(2) payloadLength(4) payload
 */
data class TerminalStreamFrame(
    val terminalId: String,
    val kind: TerminalFrameKind,
    val seq: Long,
    val cols: Int,
    val rows: Int,
    val payload: ByteArray,
) {
    init {
        if (terminalId.toByteArray(StandardCharsets.UTF_8).size !in 1..BeamLinkProtocol.TERMINAL_FRAME_MAX_ID_BYTES) {
            throw ProtocolException.InvalidControlMessage
        }
        if (payload.size > BeamLinkProtocol.TERMINAL_FRAME_MAX_PAYLOAD_BYTES) {
            throw ProtocolException.PayloadLengthMismatch(
                BeamLinkProtocol.TERMINAL_FRAME_MAX_PAYLOAD_BYTES,
                payload.size
            )
        }
    }

    fun encode(): ByteArray {
        val idBytes = terminalId.toByteArray(StandardCharsets.UTF_8)
        val bodyLength = BeamLinkProtocol.TERMINAL_FRAME_HEADER_SIZE + idBytes.size + payload.size
        val buffer = ByteBuffer.allocate(4 + bodyLength).order(ByteOrder.BIG_ENDIAN)
        buffer.putInt(bodyLength)
        buffer.putShort(BeamLinkProtocol.PROTOCOL_VERSION.toShort())
        buffer.put(kind.wireValue.toByte())
        buffer.put(idBytes.size.toByte())
        buffer.put(idBytes)
        buffer.putLong(seq)
        buffer.putShort(cols.toShort())
        buffer.putShort(rows.toShort())
        buffer.putInt(payload.size)
        buffer.put(payload)
        return buffer.array()
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is TerminalStreamFrame) return false
        return terminalId == other.terminalId && kind == other.kind && seq == other.seq &&
            cols == other.cols && rows == other.rows && payload.contentEquals(other.payload)
    }

    override fun hashCode(): Int {
        var result = terminalId.hashCode()
        result = 31 * result + kind.hashCode()
        result = 31 * result + seq.hashCode()
        result = 31 * result + cols
        result = 31 * result + rows
        result = 31 * result + payload.contentHashCode()
        return result
    }

    companion object {
        /** Minimum bytes of a record after the framer strips the 4-byte
         * length prefix: fixed header + at least one id byte. */
        const val MIN_RECORD_BYTES = BeamLinkProtocol.TERMINAL_FRAME_HEADER_SIZE + 1

        /** [data] is one record with its 4-byte length prefix already
         * stripped by the stream framer (mirrors FileChunk.decode). */
        fun decode(data: ByteArray): TerminalStreamFrame {
            if (data.size < MIN_RECORD_BYTES) throw ProtocolException.MessageTooShort
            val buffer = ByteBuffer.wrap(data).order(ByteOrder.BIG_ENDIAN)
            val version = buffer.short.toInt() and 0xFFFF
            if (version != BeamLinkProtocol.PROTOCOL_VERSION) throw ProtocolException.ProtocolVersionMismatch(version)
            val kind = TerminalFrameKind.fromWireValue(buffer.get().toInt() and 0xFF)
            val idLength = buffer.get().toInt() and 0xFF
            if (idLength < 1 || idLength > BeamLinkProtocol.TERMINAL_FRAME_MAX_ID_BYTES) {
                throw ProtocolException.InvalidControlMessage
            }
            if (data.size < BeamLinkProtocol.TERMINAL_FRAME_HEADER_SIZE + idLength) {
                throw ProtocolException.MessageTooShort
            }
            val idBytes = ByteArray(idLength)
            buffer.get(idBytes)
            val terminalId = String(idBytes, StandardCharsets.UTF_8)
            val seq = buffer.long
            val cols = buffer.short.toInt() and 0xFFFF
            val rows = buffer.short.toInt() and 0xFFFF
            val payloadLength = buffer.int.toLong() and 0xFFFF_FFFFL
            if (payloadLength > BeamLinkProtocol.TERMINAL_FRAME_MAX_PAYLOAD_BYTES ||
                payloadLength != (data.size - buffer.position()).toLong()
            ) {
                throw ProtocolException.ControlPayloadLengthMismatch(payloadLength, data.size - buffer.position())
            }
            val payload = ByteArray(payloadLength.toInt())
            buffer.get(payload)
            return TerminalStreamFrame(terminalId, kind, seq, cols, rows, payload)
        }
    }
}
