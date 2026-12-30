package com.getbeamlink

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.getbeamlink.performance.PerformanceMetrics
import com.getbeamlink.storage.PerformanceMode
import com.getbeamlink.video.DecoderProfile

enum class OverlayConnectionState {
    DISCONNECTED, CONNECTING, CONNECTED, ERROR
}

@Composable
fun PerformanceOverlay(
    metrics: PerformanceMetrics?,
    enabledItems: Set<String> = emptySet(),
    connectionState: OverlayConnectionState = OverlayConnectionState.DISCONNECTED,
    performanceMode: PerformanceMode = PerformanceMode.FAST,
    /** 표시할 모드 이름 — 커스텀이면 해상도·비트레이트까지([com.getbeamlink.storage.AppSettings.performanceLabel]). */
    performanceLabel: String = performanceMode.label,
    decoderProfile: DecoderProfile = DecoderProfile(),
    modifier: Modifier = Modifier
) {
    if (metrics == null || enabledItems.isEmpty()) return

    var isExpanded by remember { mutableStateOf(true) }

    val items = buildList {
        if ("fps" in enabledItems) add(MetricData("FPS", "${metrics.fps.toInt()}/${metrics.receivedFps.toInt()}"))
        if ("bitrate" in enabledItems) add(MetricData("Bitrate", formatBitrate(metrics.bitrateMbps)))
        if ("ping" in enabledItems) add(MetricData("Ping", formatNullable(metrics.rttMs, "ms")))
        if ("jitter" in enabledItems) add(MetricData("Jitter", formatNullable(metrics.jitterMs, "ms")))
        if ("loss" in enabledItems) add(MetricData("Loss", formatPercent(metrics.packetLossPercent)))
        if ("dropped" in enabledItems) add(MetricData("Dropped", metrics.droppedFrames.toString()))
        if ("decode" in enabledItems) add(MetricData("Decode", formatNullable(metrics.decodeLatencyMs, "ms")))
        if ("render" in enabledItems) add(MetricData("Render", formatNullable(metrics.renderLatencyMs, "ms")))
        if ("resolution" in enabledItems && metrics.resolution.isNotEmpty()) add(MetricData("Res", metrics.resolution))
        if ("codec" in enabledItems && metrics.codec.isNotEmpty()) add(MetricData("Codec", metrics.codec))
    }

    if (items.isEmpty()) return

    Box(
        modifier = modifier
            .padding(8.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(Color.Black.copy(alpha = 0.7f))
            .padding(horizontal = 12.dp, vertical = 8.dp)
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { isExpanded = !isExpanded },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(
                                when (connectionState) {
                                    OverlayConnectionState.CONNECTED -> Color(0xFF10B981)
                                    OverlayConnectionState.CONNECTING -> Color(0xFF3B82F6)
                                    OverlayConnectionState.ERROR -> Color(0xFFEF4444)
                                    else -> Color(0xFF94A3B8)
                                }
                            )
                    )
                    Text(
                        text = when (connectionState) {
                            OverlayConnectionState.CONNECTED -> "Connected"
                            OverlayConnectionState.CONNECTING -> "Connecting..."
                            OverlayConnectionState.ERROR -> "Error"
                            else -> "Disconnected"
                        },
                        fontSize = 12.sp,
                        color = Color.White,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        text = "· $performanceLabel · ${decoderProfile.label}",
                        fontSize = 11.sp,
                        color = Color.White.copy(alpha = 0.8f),
                    )
                }

                Text(
                    text = if (isExpanded) "−" else "+",
                    color = Color.White.copy(alpha = 0.8f),
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold
                )
            }

            if (isExpanded) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(Color.White.copy(alpha = 0.2f))
                )

                items.chunked(2).forEach { rowItems ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        rowItems.forEachIndexed { index, item ->
                            if (index > 0) Spacer(modifier = Modifier.width(12.dp))
                            MetricItem(label = item.label, value = item.value)
                        }
                        if (rowItems.size == 1) Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

private data class MetricData(val label: String, val value: String)

private fun formatBitrate(mbps: Float): String {
    return if (mbps < 0.1f) "0.0 Mbps" else String.format("%.1f Mbps", mbps)
}

private fun formatPercent(percent: Double): String {
    return if (percent < 0) "--" else String.format("%.1f%%", percent)
}

private fun formatNullable(value: Long?, unit: String): String {
    return if (value != null) "$value $unit" else "--"
}

@Composable
private fun MetricItem(label: String, value: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = "$label:",
            color = Color.Gray,
            fontSize = 10.sp,
            fontFamily = FontFamily.Monospace
        )
        Spacer(modifier = Modifier.width(4.dp))
        Text(
            text = value,
            color = Color.White,
            fontSize = 11.sp,
            fontFamily = FontFamily.Monospace
        )
    }
}
