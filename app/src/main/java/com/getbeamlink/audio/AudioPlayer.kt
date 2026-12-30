package com.getbeamlink.audio

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.util.Log
import java.io.Closeable
import kotlin.math.min

class AvSyncClock(
    private val targetDelayUs: Long = 120_000L,
    private val dropThresholdUs: Long = 400_000L,
) {
    private var anchorMediaUs: Long? = null
    private var anchorRealtimeUs: Long? = null

    @Synchronized
    fun waitFor(timestampUs: Long): Boolean {
        val nowUs = nowUs()
        if (anchorMediaUs == null || anchorRealtimeUs == null) {
            anchorMediaUs = timestampUs
            anchorRealtimeUs = nowUs
            return true
        }

        val targetUs = requireNotNull(anchorRealtimeUs) + (timestampUs - requireNotNull(anchorMediaUs)) + targetDelayUs
        val deltaUs = targetUs - nowUs
        if (deltaUs < -dropThresholdUs) {
            // 너무 뒤처졌다 — 패킷을 버리고 이 시점을 새 앵커로 재설정한다.
            // 앵커를 그대로 두면 지연이 누적돼 이후 패킷이 계속 드롭되며 소리가 아예 끊긴다.
            anchorMediaUs = timestampUs
            anchorRealtimeUs = nowUs
            return false
        }
        if (deltaUs > 0) {
            Thread.sleep(min(deltaUs, 20_000L) / 1_000L)
        }
        return true
    }

    @Synchronized
    fun reset() {
        anchorMediaUs = null
        anchorRealtimeUs = null
    }

    private fun nowUs(): Long = System.nanoTime() / 1_000L
}

class AudioPlayer(
    private val config: AudioConfig,
) : Closeable {
    private val channelMask = if (config.channels == 1) AudioFormat.CHANNEL_OUT_MONO else AudioFormat.CHANNEL_OUT_STEREO
    private val minBufferSize = AudioTrack.getMinBufferSize(
        config.sampleRate,
        channelMask,
        AudioFormat.ENCODING_PCM_16BIT,
    ).coerceAtLeast(config.sampleRate * config.channels / 10)
    // 낮은 지연이 우선: 버퍼를 최소 크기의 2배만 잡는다.
    // 예전 *4(약 0.8초 분량)는 AudioTrack에 0.7초 이상 PCM이 고여 연결을 끊어도
    // 한참 소리가 남는 현상을 만들었다.
    private val bufferSizeInBytes = minBufferSize * 2
    private val track = AudioTrack.Builder()
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                .build()
        )
        .setAudioFormat(
            AudioFormat.Builder()
                .setSampleRate(config.sampleRate)
                .setChannelMask(channelMask)
                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .build()
        )
        .setTransferMode(AudioTrack.MODE_STREAM)
        .setBufferSizeInBytes(bufferSizeInBytes)
        .setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
        .build()

    private var started = false

    fun play(packet: DecodedAudioPacket) {
        // AudioTrack 자체 버퍼(수백 ms)가 네트워크 지터를 흡수하고 실시간 재생 타이밍을 잡는다.
        // 위에서 Thread.sleep으로 delivery를 늦추면 버퍼가 비워져 언더런(수만 건)이 나고
        // 소리가 끊기거나 아예 안 난다. PCM이 도착하는 대로 바로 write 한다.
        if (!started) {
            track.play()
            started = true
            Log.i("BeamLinkAudio", "playback started sampleRate=${config.sampleRate} channels=${config.channels} bufferSize=$bufferSizeInBytes")
        }
        var offset = 0
        while (offset < packet.pcm.size) {
            val written = track.write(packet.pcm, offset, packet.pcm.size - offset, AudioTrack.WRITE_BLOCKING)
            if (written <= 0) {
                Log.w("BeamLinkAudio", "AudioTrack.write returned $written")
                return
            }
            offset += written
        }
    }

    override fun close() {
        runCatching { track.pause() }
        runCatching { track.flush() }
        track.release()
    }
}
