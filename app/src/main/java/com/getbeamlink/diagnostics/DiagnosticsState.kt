package com.getbeamlink.diagnostics

data class TransportDiagnosticsSnapshot(
    val state: String,
    val host: String?,
    val port: Int?,
    val receivedVideoDatagrams: Long,
    val assembledVideoFrames: Long,
    val droppedVideoFrames: Long,
    val lastVideoFrameId: Long?,
    val lastErrorCode: String?,
    val lastErrorMessage: String?,
    val updatedAtMs: Long = System.currentTimeMillis(),
)
