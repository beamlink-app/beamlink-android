package com.getbeamlink.audio

import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.util.Log
import com.getbeamlink.protocol.AudioDatagram
import java.io.Closeable
import java.nio.ByteBuffer

enum class AudioCodec(val wireValue: String, val mimeType: String) {
    AAC("aac", MediaFormat.MIMETYPE_AUDIO_AAC),
    OPUS("opus", MediaFormat.MIMETYPE_AUDIO_OPUS);

    companion object {
        fun fromWireValue(value: String?): AudioCodec = entries.firstOrNull { it.wireValue == value } ?: AAC
    }
}

data class AudioConfig(
    val sampleRate: Int = 48_000,
    val channels: Int = 2,
    val bitrateBps: Long = 128_000,
    val codec: AudioCodec = AudioCodec.AAC,
)

data class DecodedAudioPacket(
    val packetId: Long,
    val timestampUs: Long,
    val pcm: ByteArray,
)

class AudioDecoder(
    private val config: AudioConfig,
    private val onOutputFormatChanged: (AudioConfig) -> Unit = {},
    private val codec: MediaCodec = MediaCodec.createDecoderByType(config.codec.mimeType),
) : Closeable {
    init {
        val format = MediaFormat.createAudioFormat(config.codec.mimeType, config.sampleRate, config.channels).apply {
            if (config.codec == AudioCodec.AAC) {
                setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
                setByteBuffer("csd-0", aacLcAudioSpecificConfig(config.sampleRate, config.channels))
            }
            setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, MAX_INPUT_SIZE)
        }
        codec.configure(format, null, null, 0)
        codec.start()
        Log.i(TAG, "decoder started codec=${config.codec} sampleRate=${config.sampleRate} channels=${config.channels}")
    }

    fun decode(datagram: AudioDatagram): List<DecodedAudioPacket> {
        require(datagram.payload.size <= MAX_INPUT_SIZE) {
            "audio packet ${datagram.header.packetId} exceeds decoder input limit: ${datagram.payload.size}/$MAX_INPUT_SIZE"
        }
        val inputIndex = codec.dequeueInputBuffer(INPUT_TIMEOUT_US)
        if (inputIndex >= 0) {
            val inputBuffer = requireNotNull(codec.getInputBuffer(inputIndex))
            inputBuffer.clear()
            if (datagram.payload.size > inputBuffer.capacity()) {
                Log.w(TAG, "payload ${datagram.payload.size} exceeds input capacity ${inputBuffer.capacity()} pkt=${datagram.header.packetId}")
                return emptyList()
            }
            inputBuffer.put(datagram.payload)
            codec.queueInputBuffer(inputIndex, 0, datagram.payload.size, datagram.header.timestampUs, 0)
        } else if (HOT_PATH_LOGS) {
            Log.w(TAG, "no input buffer available pkt=${datagram.header.packetId}")
        }

        val decoded = mutableListOf<DecodedAudioPacket>()
        val bufferInfo = MediaCodec.BufferInfo()
        repeat(MAX_OUTPUT_DRAIN_ATTEMPTS) {
            when (val outputIndex = codec.dequeueOutputBuffer(bufferInfo, OUTPUT_TIMEOUT_US)) {
                MediaCodec.INFO_TRY_AGAIN_LATER -> return@repeat
                MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                    val next = codec.outputFormat.toAudioConfig(config)
                    Log.i(TAG, "output format changed -> sampleRate=${next.sampleRate} channels=${next.channels}")
                    onOutputFormatChanged(next)
                }
                else -> if (outputIndex >= 0) {
                    val outputBuffer = requireNotNull(codec.getOutputBuffer(outputIndex))
                    val pcm = ByteArray(bufferInfo.size)
                    outputBuffer.position(bufferInfo.offset)
                    outputBuffer.limit(bufferInfo.offset + bufferInfo.size)
                    outputBuffer.get(pcm)
                    codec.releaseOutputBuffer(outputIndex, false)
                    if (pcm.isNotEmpty()) {
                        decoded += DecodedAudioPacket(
                            packetId = datagram.header.packetId,
                            timestampUs = bufferInfo.presentationTimeUs,
                            pcm = pcm,
                        )
                    }
                }
            }
        }
        // non-blocking drain에서는 output이 파이프라인을 1~2프레임 늦게 통과하므로, input을 넣자마자
        // output이 없는 경우가 흔하다(다음 패킷 처리 때 회수됨). 따라서 빈 출력 자체는 HOT_PATH 진단 로그로만
        // 다루고, 치명적인 디코드 실패는 MsQuicClient 쪽 onFailure → recordError가 잡는다.
        if (HOT_PATH_LOGS) {
            if (decoded.isEmpty()) {
                Log.d(TAG, "decode produced no output pkt=${datagram.header.packetId} payload=${datagram.payload.size}")
            } else {
                Log.d(TAG, "decode pkt=${datagram.header.packetId} payload=${datagram.payload.size} -> ${decoded.size} frame(s)")
            }
        }
        return decoded
    }

    /// 디코딩 오류 후 호출한다. codec을 파괴/재생성하지 않고 flush만 수행해 빠르게 복구한다.
    fun flush() {
        runCatching { codec.flush() }
        Log.i(TAG, "decoder flushed")
    }

    override fun close() {
        runCatching { codec.stop() }
        codec.release()
    }

    private companion object {
        const val TAG = "BeamLinkAudio"
        const val HOT_PATH_LOGS = false // 오디오 경로 안정화 완료. 필요 시 true로 켜서 진단한다.
        const val INPUT_TIMEOUT_US = 5_000L
        const val OUTPUT_TIMEOUT_US = 0L // non-blocking drain — 블로킹 대기가 audioExecutor 밀림→큐 적체→DiscardOldest 손실(절반 프레임 누락)을 유발한다.
        const val MAX_OUTPUT_DRAIN_ATTEMPTS = 16
        const val MAX_INPUT_SIZE = 16 * 1024

        fun aacLcAudioSpecificConfig(sampleRate: Int, channels: Int): ByteBuffer {
            val frequencyIndex = when (sampleRate) {
                96_000 -> 0
                88_200 -> 1
                64_000 -> 2
                48_000 -> 3
                44_100 -> 4
                32_000 -> 5
                24_000 -> 6
                22_050 -> 7
                16_000 -> 8
                12_000 -> 9
                11_025 -> 10
                8_000 -> 11
                7_350 -> 12
                else -> 3
            }
            val channelConfig = channels.coerceIn(1, 2)
            val audioObjectType = 2
            val first = (audioObjectType shl 3) or (frequencyIndex shr 1)
            val second = ((frequencyIndex and 1) shl 7) or (channelConfig shl 3)
            return ByteBuffer.wrap(byteArrayOf(first.toByte(), second.toByte()))
        }
    }
}

private fun MediaFormat.toAudioConfig(fallback: AudioConfig): AudioConfig = fallback.copy(
    sampleRate = if (containsKey(MediaFormat.KEY_SAMPLE_RATE)) getInteger(MediaFormat.KEY_SAMPLE_RATE) else fallback.sampleRate,
    channels = if (containsKey(MediaFormat.KEY_CHANNEL_COUNT)) getInteger(MediaFormat.KEY_CHANNEL_COUNT) else fallback.channels,
)
