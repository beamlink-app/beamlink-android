package com.getbeamlink.performance

import android.util.Log
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit

class PerformanceLogger(private val logDir: File) {
    private val executor = Executors.newSingleThreadScheduledExecutor()
    private var logTask: ScheduledFuture<*>? = null
    private val dateFormat = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US)
    private var currentLogFile: File? = null
    private var sessionStartTime: Long = 0

    fun startSession(sessionId: String) {
        stopSession()
        
        sessionStartTime = System.currentTimeMillis()
        val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        currentLogFile = File(logDir, "performance_${sessionId}_${timestamp}.csv")
        
        logDir.mkdirs()
        currentLogFile?.writeText("timestamp,elapsed_ms,fps,bitrate_mbps,ping_ms,jitter_ms,loss_percent,dropped_frames,reconnect_count,decode_ms,render_ms,resolution,codec,connection_type\n")
        
        Log.i("BeamLinkPerf", "Performance logging started: ${currentLogFile?.absolutePath}")
    }

    fun logMetrics(metrics: PerformanceMetrics) {
        val file = currentLogFile ?: return
        val elapsed = System.currentTimeMillis() - sessionStartTime
        
        val line = buildString {
            append(dateFormat.format(Date()))
            append(",")
            append(elapsed)
            append(",")
            append(metrics.fps)
            append(",")
            append(metrics.bitrateMbps)
            append(",")
            append(metrics.rttMs ?: "")
            append(",")
            append(metrics.jitterMs ?: "")
            append(",")
            append(metrics.packetLossPercent)
            append(",")
            append(metrics.droppedFrames)
            append(",")
            append(metrics.reconnectCount)
            append(",")
            append(metrics.decodeLatencyMs ?: "")
            append(",")
            append(metrics.renderLatencyMs ?: "")
            append(",")
            append(metrics.resolution)
            append(",")
            append(metrics.codec)
            append(",")
            append(metrics.connectionType)
            append("\n")
        }
        
        executor.execute {
            try {
                file.appendText(line)
            } catch (e: Exception) {
                Log.w("BeamLinkPerf", "Failed to write performance log", e)
            }
        }
    }

    fun startPeriodicLogging(metricsCollector: PerformanceMetricsCollector, intervalMs: Long = 5000) {
        stopPeriodicLogging()
        
        logTask = executor.scheduleAtFixedRate({
            val metrics = metricsCollector.snapshot()
            logMetrics(metrics)
            
            checkAnomalies(metrics)
        }, intervalMs, intervalMs, TimeUnit.MILLISECONDS)
    }

    fun stopPeriodicLogging() {
        logTask?.cancel(false)
        logTask = null
    }

    fun stopSession() {
        stopPeriodicLogging()
        
        val file = currentLogFile
        currentLogFile = null
        
        file?.let {
            val duration = (System.currentTimeMillis() - sessionStartTime) / 1000
            Log.i("BeamLinkPerf", "Performance logging stopped. Duration: ${duration}s, File: ${it.absolutePath}, Size: ${it.length()} bytes")
        }
    }

    private fun checkAnomalies(metrics: PerformanceMetrics) {
        when {
            metrics.fps < 30 && metrics.fps > 0 -> 
                Log.w("BeamLinkPerf", "LOW_FPS: ${metrics.fps} fps (below 30)")
            
            metrics.packetLossPercent > 5.0 -> 
                Log.w("BeamLinkPerf", "HIGH_LOSS: ${metrics.packetLossPercent}% packet loss")
            
            metrics.rttMs != null && metrics.rttMs > 200 -> 
                Log.w("BeamLinkPerf", "HIGH_LATENCY: ${metrics.rttMs}ms RTT")
            
            metrics.droppedFrames > 100 -> 
                Log.w("BeamLinkPerf", "DROPPED_FRAMES: ${metrics.droppedFrames} total")
            
            metrics.reconnectCount > 0 -> 
                Log.w("BeamLinkPerf", "RECONNECT_DETECTED: count=${metrics.reconnectCount}")
        }
    }

    companion object {
        fun getLogFiles(logDir: File): List<File> {
            return logDir.listFiles { file -> 
                file.name.startsWith("performance_") && file.name.endsWith(".csv")
            }?.sortedByDescending { it.lastModified() } ?: emptyList()
        }

        fun analyzeLogFile(file: File): PerformanceSummary {
            val lines = file.readLines().drop(1)
            
            if (lines.isEmpty()) return PerformanceSummary()

            var totalFps = 0.0
            var minFps = Double.MAX_VALUE
            var maxFps = 0.0
            var totalBitrate = 0.0
            var totalLoss = 0.0
            var maxRtt = 0L
            var totalDropped = 0L
            var reconnectCount = 0
            var sampleCount = 0

            lines.forEach { line ->
                val parts = line.split(",")
                if (parts.size >= 14) {
                    val fps = parts[2].toDoubleOrNull() ?: 0.0
                    val bitrate = parts[3].toDoubleOrNull() ?: 0.0
                    val loss = parts[6].toDoubleOrNull() ?: 0.0
                    val rtt = parts[4].toLongOrNull() ?: 0
                    val dropped = parts[7].toLongOrNull() ?: 0
                    val reconnects = parts[8].toIntOrNull() ?: 0

                    totalFps += fps
                    totalBitrate += bitrate
                    totalLoss += loss
                    if (fps < minFps) minFps = fps
                    if (fps > maxFps) maxFps = fps
                    if (rtt > maxRtt) maxRtt = rtt
                    totalDropped = dropped
                    reconnectCount = reconnects
                    sampleCount++
                }
            }

            return PerformanceSummary(
                durationSeconds = lines.size * 5,
                avgFps = if (sampleCount > 0) totalFps / sampleCount else 0.0,
                minFps = if (minFps == Double.MAX_VALUE) 0.0 else minFps,
                maxFps = maxFps,
                avgBitrateMbps = if (sampleCount > 0) totalBitrate / sampleCount else 0.0,
                avgLossPercent = if (sampleCount > 0) totalLoss / sampleCount else 0.0,
                maxRttMs = maxRtt,
                totalDroppedFrames = totalDropped,
                reconnectCount = reconnectCount,
                sampleCount = sampleCount
            )
        }
    }
}

data class PerformanceSummary(
    val durationSeconds: Int = 0,
    val avgFps: Double = 0.0,
    val minFps: Double = 0.0,
    val maxFps: Double = 0.0,
    val avgBitrateMbps: Double = 0.0,
    val avgLossPercent: Double = 0.0,
    val maxRttMs: Long = 0,
    val totalDroppedFrames: Long = 0,
    val reconnectCount: Int = 0,
    val sampleCount: Int = 0
) {
    fun toFormattedString(): String = buildString {
        appendLine("=== Performance Summary ===")
        appendLine("Duration: ${durationSeconds / 3600}h ${(durationSeconds % 3600) / 60}m ${durationSeconds % 60}s")
        appendLine("Samples: $sampleCount")
        appendLine("FPS: avg=${String.format("%.1f", avgFps)}, min=${String.format("%.1f", minFps)}, max=${String.format("%.1f", maxFps)}")
        appendLine("Bitrate: ${String.format("%.1f", avgBitrateMbps)} Mbps (avg)")
        appendLine("Loss: ${String.format("%.2f", avgLossPercent)}% (avg)")
        appendLine("Max RTT: ${maxRttMs}ms")
        appendLine("Dropped frames: $totalDroppedFrames")
        appendLine("Reconnects: $reconnectCount")
        appendLine("========================")
    }
}
