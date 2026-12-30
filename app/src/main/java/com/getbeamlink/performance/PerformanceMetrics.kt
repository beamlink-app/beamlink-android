package com.getbeamlink.performance

import android.os.SystemClock
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicInteger

data class PerformanceMetrics(
    val fps: Float = 0f,
    val receivedFps: Float = 0f,
    val bitrateMbps: Float = 0f,
    val rttMs: Long? = null,
    val jitterMs: Long? = null,
    val packetLossPercent: Double = 0.0,
    val decodeLatencyMs: Long? = null,
    val renderLatencyMs: Long? = null,
    val inputRoundTripMs: Long? = null,
    val droppedFrames: Long = 0,
    val reconnectCount: Int = 0,
    val connectionType: String = "Unknown",
    val resolution: String = "",
    val codec: String = "",
    val timestampMs: Long = System.currentTimeMillis()
)

class PerformanceMetricsCollector {
    private val fpsCalculator = FpsCalculator()
    private val receivedFpsCalculator = FpsCalculator()
    private val bitrateCalculator = BitrateCalculator()
    
    @Volatile
    private var lastRttMs: Long? = null
    
    @Volatile
    private var lastJitterMs: Long? = null

    @Volatile
    private var lastRttSampleAtMs: Long? = null
    
    @Volatile
    private var lastPacketLossPercent: Double = 0.0
    
    private val decodeLatencyNs = AtomicLong(0)
    private val renderLatencyNs = AtomicLong(0)
    private val inputRoundTripNs = AtomicLong(0)
    private val droppedFramesCounter = AtomicLong(0)
    private val reconnectCounter = AtomicInteger(0)
    
    @Volatile
    private var connectionType: String = "Unknown"
    
    @Volatile
    private var resolution: String = ""
    
    @Volatile
    private var codec: String = ""

    fun onFrameRendered() {
        fpsCalculator.onFrame()
    }

    fun onFrameReceived() {
        receivedFpsCalculator.onFrame()
    }

    fun onVideoBytesReceived(bytes: Int) {
        bitrateCalculator.onBytes(bytes)
    }

    fun updateNetworkMetrics(rttMs: Long?, jitterMs: Long?, packetLossPercent: Double) {
        // Timestamp the sample, not the publish. RTT comes from ping/telemetry
        // echoes; when those stop arriving the reporter keeps re-publishing the
        // last measurement every second, so a dead round trip showed up as a
        // rock-steady number rather than as no reading at all.
        if (rttMs != null) {
            lastRttMs = rttMs
            lastRttSampleAtMs = SystemClock.elapsedRealtime()
        }
        if (jitterMs != null) lastJitterMs = jitterMs
        lastPacketLossPercent = packetLossPercent
    }

    private fun freshOrNull(value: Long?): Long? {
        val sampledAt = lastRttSampleAtMs ?: return null
        if (value == null) return null
        return if (SystemClock.elapsedRealtime() - sampledAt <= NETWORK_SAMPLE_TTL_MS) value else null
    }

    fun recordDecodeLatency(latencyNs: Long) {
        decodeLatencyNs.set(latencyNs)
    }

    fun recordRenderLatency(latencyNs: Long) {
        renderLatencyNs.set(latencyNs)
    }

    fun recordInputRoundTrip(latencyNs: Long) {
        inputRoundTripNs.set(latencyNs)
    }

    fun incrementDroppedFrames(count: Long = 1) {
        droppedFramesCounter.addAndGet(count)
    }

    fun incrementReconnectCount() {
        reconnectCounter.incrementAndGet()
    }

    fun setConnectionType(type: String) {
        connectionType = type
    }

    fun setResolution(width: Int, height: Int) {
        resolution = "${width}x${height}"
    }

    fun setCodec(codecName: String) {
        codec = codecName
    }

    fun snapshot(): PerformanceMetrics {
        return PerformanceMetrics(
            fps = fpsCalculator.currentFps(),
            receivedFps = receivedFpsCalculator.currentFps(),
            bitrateMbps = bitrateCalculator.currentMbps(),
            rttMs = freshOrNull(lastRttMs),
            jitterMs = freshOrNull(lastJitterMs),
            packetLossPercent = lastPacketLossPercent,
            decodeLatencyMs = decodeLatencyNs.get().let { if (it > 0) it / 1_000_000L else null },
            renderLatencyMs = renderLatencyNs.get().let { if (it > 0) it / 1_000_000L else null },
            inputRoundTripMs = inputRoundTripNs.get().let { if (it > 0) it / 1_000_000L else null },
            droppedFrames = droppedFramesCounter.get(),
            reconnectCount = reconnectCounter.get(),
            connectionType = connectionType,
            resolution = resolution,
            codec = codec
        )
    }

    fun reset() {
        fpsCalculator.reset()
        receivedFpsCalculator.reset()
        bitrateCalculator.reset()
        lastRttMs = null
        lastJitterMs = null
        lastRttSampleAtMs = null
        lastPacketLossPercent = 0.0
        decodeLatencyNs.set(0)
        renderLatencyNs.set(0)
        inputRoundTripNs.set(0)
        droppedFramesCounter.set(0)
    }

    private companion object {
        /** Older than this and a round-trip reading is reported as unknown. */
        const val NETWORK_SAMPLE_TTL_MS = 5_000L
    }
}

private class FpsCalculator {
    private val windowSize = 60
    private val timestamps = LongArray(windowSize)
    private var index = 0
    private var count = 0

    @Synchronized
    fun onFrame() {
        val now = System.nanoTime()
        timestamps[index] = now
        index = (index + 1) % windowSize
        if (count < windowSize) count++
    }

    @Synchronized
    fun currentFps(): Float {
        if (count < 2) return 0f
        val now = System.nanoTime()
        val oldestIndex = if (count < windowSize) 0 else index
        val oldest = timestamps[oldestIndex]
        val elapsedNs = now - oldest
        if (elapsedNs <= 0) return 0f
        return (count - 1) * 1_000_000_000f / elapsedNs
    }

    @Synchronized
    fun reset() {
        index = 0
        count = 0
        timestamps.fill(0)
    }
}

private class BitrateCalculator {
    private val windowMs = 1000L
    private val bytesQueue = ArrayDeque<Pair<Long, Int>>()
    private var totalBytes = 0L

    @Synchronized
    fun onBytes(bytes: Int) {
        val now = System.currentTimeMillis()
        bytesQueue.addLast(now to bytes)
        totalBytes += bytes
        
        while (bytesQueue.isNotEmpty() && bytesQueue.first().first < now - windowMs) {
            totalBytes -= bytesQueue.removeFirst().second
        }
    }

    @Synchronized
    fun currentMbps(): Float {
        if (bytesQueue.isEmpty()) return 0f
        val elapsedMs = System.currentTimeMillis() - bytesQueue.first().first
        if (elapsedMs <= 0) return 0f
        return (totalBytes * 8f) / (elapsedMs * 1000f)
    }

    @Synchronized
    fun reset() {
        bytesQueue.clear()
        totalBytes = 0
    }
}
