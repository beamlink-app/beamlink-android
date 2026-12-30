package com.getbeamlink.transport

import android.util.Log
import java.io.OutputStream
import com.getbeamlink.AppText
import com.getbeamlink.R
import com.getbeamlink.audio.AudioConfig
import com.getbeamlink.audio.AudioDecoder
import com.getbeamlink.audio.AudioPlayer
import com.getbeamlink.protocol.AudioDatagram
import com.getbeamlink.performance.PerformanceMetricsCollector
import com.getbeamlink.diagnostics.TransportDiagnosticsSnapshot
import com.getbeamlink.protocol.ControlCodec
import com.getbeamlink.protocol.ControlMessage
import com.getbeamlink.protocol.ControlMessageType
import com.getbeamlink.protocol.ErrorCode
import com.getbeamlink.protocol.ProtocolException
import com.getbeamlink.protocol.BeamLinkProtocol
import com.getbeamlink.protocol.FileChunk
import com.getbeamlink.protocol.FileChunkFlags
import com.getbeamlink.protocol.VideoDatagram
import com.getbeamlink.protocol.VideoStreamFrame
import com.getbeamlink.video.FrameDropReason
import com.getbeamlink.video.FrameReassembler
import com.getbeamlink.video.VideoFrame
import java.util.UUID
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.read
import kotlin.concurrent.write
import kotlin.math.abs
import kotlin.math.roundToLong

class MsQuicClient : BaseTransport() {
    @Volatile
    private var nativeHandle: Long = 0L

    /*
     * 네이티브 핸들 수명 잠금 ("앱이 resume 될 때 간혹 크래시 후 재시작")
     *
     * 변경 전 정책 - teardown 경로(링크 stall·핸드셰이크 워치독·프로토콜 불일치)는 nativeHandle 을 0 으로
     *   만든 직후 같은 스레드에서 nativeDisconnect(= JNI 쪽 state delete)를 불렀다. 그 직전에 핸들을 읽어 간
     *   다른 스레드(ON_RESUME 의 VIDEO_CONFIG, 디코더의 FRAME_ACK, 업로드)가 delete 된 state 로 들어가
     *   SIGSEGV 로 프로세스가 죽을 수 있었다. 복귀 순간 stall 판정과 ON_RESUME 송신이 겹쳐 잘 터졌다.
     * 변경 후 정책 - 모든 네이티브 호출은 읽기 잠금 안에서 "그 핸들이 아직 현재 핸들일 때만"([ifLive]) 한다.
     *   해제는 쓰기 잠금으로 핸들을 0 으로 만들어([invalidateHandle]) 진행 중인 호출이 끝나기를 기다린 뒤,
     *   잠금 밖에서 delete 한다(msquic 닫기가 콜백 완료를 기다리는 동안 교착되지 않게).
     * 변경 이유 - 네이티브 use-after-free 는 runCatching 으로 잡히지 않아 앱 전체가 종료된다.
     * 영향 범위 - 제어·데이터그램·파일 전송의 네이티브 호출 시점. 끊긴 뒤의 송신은 전처럼 실패로 끝난다.
     */
    private val handleLock = java.util.concurrent.locks.ReentrantReadWriteLock()

    /** [handle] 이 아직 현재 핸들이면 읽기 잠금 안에서 [block], 아니면 [fallback]. */
    private inline fun <T> ifLive(handle: Long, fallback: T, block: () -> T): T =
        handleLock.read { if (handle != 0L && nativeHandle == handle) block() else fallback }

    /** 현재 핸들을 0 으로 바꾸고 이전 값을 돌려준다(진행 중인 네이티브 호출이 끝난 뒤). */
    private fun invalidateHandle(): Long =
        handleLock.write {
            val handle = nativeHandle
            nativeHandle = 0L
            handle
        }
    /**
     * native teardown(disconnect·워치독·프로토콜 실패)이 같은 핸들을 두 번
     * JNI에 넘기지 않게 하는 단발성 게이트. JNI의 nativeDisconnect는 state를
     * delete하므로 두 번 호출되면 double free — CAS로 정확히 한 스레드만
     * 핸들을 가져가게 한다. connect()에서 리셋.
     */
    private val nativeTeardownClaimed = AtomicBoolean(false)
    /** True once ANY control frame has been received on this connection. */
    @Volatile
    private var sawInboundControl = false
    /**
     * Elapsed-realtime ms of the last inbound control frame (pong, telemetry
     * echo, any control message). Seeded on connect so the first stall window
     * starts from a live connection, checked by the telemetry loop.
     */
    @Volatile
    private var lastInboundControlAtMs = 0L
    @Volatile
    private var handshakeWatchdogToken = 0
    /**
     * 정책 - 구 버전 Mac 호스트는 신규 HELLO/VIDEO_CONFIG를 디코딩하지 못해도
     * 아무 응답도 하지 않은 채 침묵한다(구 소스에 mismatch 응대가 없음). 클라이언트
     * 입장에선 "연결 성공 후 먹통"이라 사용자에게 아무 설명이 없었다.
     * 변경 - 재연결 경로에서 연결 후 15초간 inbound control 메시지가 없으면
     * 타임아웃으로 보고 명시적으로 실패 처리 + 다이얼로그 콜백을 띄운다.
     * 이유 - 가이드 §39/§13: 깨진 상태를 모른 채 두지 않는다.
     * 영향 - pairingPayload가 있는 첫 페어링 경로는 제외(사람 승인 대기시간과
     * 충돌 방지). 메인 스레드에서 start() 호출 필요.
     */
    var onProtocolHandshakeTimeout: (() -> Unit)? = null
    private val videoReceiveLock = Any()
    private val frameReassembler = FrameReassembler(retainCompletedFrames = false)
    private var receivedVideoDatagramCount: Long = 0
    private var assembledVideoFrameCount: Long = 0
    private var droppedVideoFrameCount: Long = 0
    private var lastVideoFrameId: Long? = null
    private var lastErrorCode: String? = null
    private var lastErrorMessage: String? = null
    private var telemetryExecutor: ScheduledExecutorService? = null
    private var telemetryTask: ScheduledFuture<*>? = null
    private var pingSequence: Long = 0
    private val pendingPings = LinkedHashMap<Long, Long>()

    /**
     * When the Mac last answered a ping on this connection (SystemClock.elapsedRealtime), 0 before
     * the first answer. The Host answers pings itself, so this says the link is alive even while
     * the Mac's terminal runtime is busy.
     */
    @Volatile
    var lastPongAtMs: Long = 0L
        private set
    private var lastRoundTripMs: Long? = null
    private var lastJitterMs: Long? = null
    private var smoothedJitterMs: Double? = null
    private var recentExpectedChunks: Long = 0
    private var recentLostChunks: Long = 0
    private var lastKeyframeRequestUs: Long = 0
    private val trackedFrames = linkedMapOf<Long, TrackedFrameChunks>()
    private var audioConfig = AudioConfig()
    private var audioDecoder: AudioDecoder? = null
    private var audioPlayer: AudioPlayer? = null
    private var audioConfigured = false
    private var lastAudioPacketId = 0L
    private var audioExecutor = newAudioExecutor()
    private val metricsCollector = PerformanceMetricsCollector()
    @Volatile
    private var onVideoFrame: ((VideoFrame) -> Unit)? = null
    @Volatile
    private var onFileChunk: ((FileChunk) -> Unit)? = null
    /** Terminal Workspace (v3): host->client ANSI frames off the 0x03 stream. */
    @Volatile
    private var onTerminalFrame: ((com.getbeamlink.protocol.TerminalStreamFrame) -> Unit)? = null

    /** In-flight download. The OutputStream is opened by the UI (which owns the
     *  SAF content URI) and handed here; the client owns byte writes + progress. */
    class DownloadCallbacks(
        val onProgress: ((received: Long, total: Long) -> Unit)? = null,
        val onFinished: ((success: Boolean, received: Long, total: Long) -> Unit)? = null,
    )

    private class DownloadState(
        val transferId: UUID,
        val outputStream: OutputStream,
        var totalBytes: Long,
        var received: Long,
        val callbacks: DownloadCallbacks?,
    )
    /** Keyed by transfer id: several downloads can be in flight at once, and
     *  their chunks interleave on the shared file stream. */
    private val activeDownloads = java.util.concurrent.ConcurrentHashMap<UUID, DownloadState>()
    /** (transferId, received, total) — drives each row's progress UI. */
    @Volatile
    var onDownloadProgress: ((UUID, Long, Long) -> Unit)? = null
    /** Fired once when a download finishes (success or failure). Completion is
     *  decided by the END_OF_FILE chunk rather than a separate control message,
     *  so the UI does not depend on FILE_TRANSFER_COMPLETE arriving. */
    @Volatile
    var onDownloadFinished: ((transferId: UUID, success: Boolean, received: Long, total: Long) -> Unit)? = null

    /** True once the app itself asked for the teardown. State handlers use it
     * to tell an intentional disconnect apart from an unexpected drop that
     * should trigger auto-reconnect. */
    @Volatile
    var userInitiatedDisconnect: Boolean = false
        private set

    /** True when this connection was opened for the Terminal Workspace only.
     * The host HELLO handler in the UI layer must not start the video
     * pipeline for such links (guide: terminal-only use of the same session). */
    @Volatile
    var terminalOnly: Boolean = false

    /** Whether the host should lock its screen when this client sends DISCONNECT.
     *  Mirrors the user's "연결 종료 시 잠금" setting; the UI sets it before
     *  connecting and on every settings change so both manual and automatic
     *  disconnects honour it. Default true keeps the existing lock behaviour. */
    @Volatile
    var lockScreen: Boolean = true
    var sleepDisplay: Boolean = true

    /** The request id of the in-flight directory listing, tracked here (not in
     *  UI state) so a stale control handler captured before a route change can
     *  still match the response the UI is waiting on. The client survives route
     *  changes; UI remember does not. */
    @Volatile
    var expectedListRequestId: UUID? = null

    fun metricsCollector(): PerformanceMetricsCollector = metricsCollector

    fun setVideoFrameHandler(handler: ((VideoFrame) -> Unit)?) {
        onVideoFrame = handler
    }

    fun setFileChunkHandler(handler: ((FileChunk) -> Unit)?) {
        onFileChunk = handler
    }

    fun setTerminalFrameHandler(handler: ((com.getbeamlink.protocol.TerminalStreamFrame) -> Unit)?) {
        onTerminalFrame = handler
    }

    fun resetVideoStreamState() = synchronized(videoReceiveLock) {
        frameReassembler.reset()
        receivedVideoDatagramCount = 0
        assembledVideoFrameCount = 0
        droppedVideoFrameCount = 0
        lastVideoFrameId = null
        lastKeyframeRequestUs = 0
        recentExpectedChunks = 0
        recentLostChunks = 0
        trackedFrames.clear()
    }

    /**
     * Applies a new audio format. Called from the control-message handler,
     * which runs on an msquic worker thread.
     *
     * The codec work is handed to the audio thread deliberately. Releasing an
     * AudioDecoder and AudioTrack and building new ones is routinely hundreds
     * of milliseconds, and doing it inline — under the lock the receive path
     * needs — froze the thread that sends acknowledgements at exactly the
     * moment audio started playing on the host. The connection idled out and
     * died right there. The audio thread is the only thread that touches these
     * objects, so it is where they belong.
     */
    fun configureAudio(config: AudioConfig) {
        synchronized(videoReceiveLock) {
            audioConfig = config
            audioConfigured = true
            lastAudioPacketId = 0L
        }
        ensureAudioExecutor()
        val queued = runCatching { audioExecutor.execute { rebuildAudioPipeline(config) } }.isSuccess
        if (!queued) {
            // The rebuild could not be queued; drop the old pipeline so the
            // decode path builds a fresh one from the config just stored,
            // rather than carrying on with the previous format.
            releaseAudioPipeline()
        }
    }

    /** Swaps in a pipeline for [config]; runs on the audio thread. */
    private fun rebuildAudioPipeline(config: AudioConfig) {
        releaseAudioPipeline()
        val decoder = runCatching { AudioDecoder(config, onOutputFormatChanged = ::handleAudioOutputFormatChanged) }
            .onFailure { recordError("AUDIO_DECODER_UNAVAILABLE", it.message ?: "audio decoder unavailable") }
            .getOrNull()
        val player = runCatching { AudioPlayer(config) }
            .onFailure { recordError("AUDIO_PLAYER_UNAVAILABLE", it.message ?: "audio player unavailable") }
            .getOrNull()
        synchronized(videoReceiveLock) {
            audioDecoder = decoder
            audioPlayer = player
        }
    }

    /** Detaches the current pipeline under the lock, then closes it outside. */
    private fun releaseAudioPipeline() {
        val (oldDecoder, oldPlayer) = synchronized(videoReceiveLock) {
            val decoder = audioDecoder
            val player = audioPlayer
            audioDecoder = null
            audioPlayer = null
            decoder to player
        }
        runCatching { oldDecoder?.close() }
        runCatching { oldPlayer?.close() }
    }

    private data class TrackedFrameChunks(
        val chunkCount: Int,
        val receivedChunks: MutableSet<Int> = linkedSetOf(),
    )

    override fun connect(endpoint: ManualEndpoint) {
        this.endpoint = endpoint
        userInitiatedDisconnect = false
        nativeTeardownClaimed.set(false)
        lastPongAtMs = 0L
        // A new connection may reach an older host: FRAME_ACK waits for its VIDEO_CONFIG.
        hostSupportsFrameAck = false
        transition(TransportState.CONNECTING)
        metricsCollector.incrementReconnectCount()
        metricsCollector.setConnectionType(endpoint.connectionType ?: "Direct")

        val libraryError = nativeLibraryError
        if (libraryError != null) {
            transition(TransportState.FAILED)
            recordError("MSQUIC_UNAVAILABLE", libraryError.message ?: "native library unavailable")
            throw IllegalStateException("MSQUIC_UNAVAILABLE: ${libraryError.message}", libraryError)
        }

        val handle = nativeConnect(endpoint.host, endpoint.port, endpoint.certificateFingerprint)
        if (handle == 0L) {
            transition(TransportState.FAILED)
            val reason = runCatching { nativeConnectErrorReason() }.getOrNull().orEmpty()
            val (code, message) = when (reason) {
                "pin_mismatch" -> "PIN_MISMATCH" to
                    AppText.get(R.string.connect_pin_mismatch)
                "invalid_fingerprint" -> "PIN_MISMATCH" to
                    AppText.get(R.string.connect_pin_invalid)
                "timeout" -> "CONNECT_TIMEOUT" to
                    AppText.get(R.string.connect_timeout, "${endpoint.host}:${endpoint.port}")
                "connection_failed" -> "CONNECT_FAILED" to
                    AppText.get(R.string.connect_refused, "${endpoint.host}:${endpoint.port}")
                else -> "MSQUIC_UNAVAILABLE" to
                    if (reason.isNotEmpty()) AppText.get(R.string.connect_failed_reason, reason)
                    else AppText.get(R.string.connect_failed)
            }
            recordError(code, message)
            throw IllegalStateException("$code: $message")
        }
        nativeHandle = handle
        ensureAudioExecutor()
        lastInboundControlAtMs = android.os.SystemClock.elapsedRealtime()
        transition(TransportState.CONNECTED)
        startTelemetryReporter()
    }

    override fun sendControlMessage(message: ControlMessage) {
        checkConnected()
        val handle = nativeHandle
        val payload = ControlCodec.encode(message)
        val result = ifLive(handle, NOT_LIVE) { nativeSendControl(handle, payload) }
        check(result != NOT_LIVE) { "transport is not connected" }
        if (result != 0) recordError("CONTROL_SEND_FAILED", "control stream send failed: $result")
        check(result == 0) { "control stream send failed: $result" }
    }

    /**
     * Best-effort control send for fire-and-forget UI actions. Returns false
     * instead of throwing when the link is already gone.
     *
     * [sendControlMessage] throws, which is right for the connect path but
     * fatal for a button handler: a tap that lands between the link dropping
     * and the UI noticing took the process down with it.
     */
    fun trySendControlMessage(message: ControlMessage): Boolean =
        runCatching { sendControlMessage(message) }
            .onFailure { Log.d("BeamLinkClient", "control send skipped: ${it.message}") }
            .isSuccess

    /** Set from the host's VIDEO_CONFIG `frame_ack`; cleared on every connect. */
    @Volatile
    private var hostSupportsFrameAck = false

    override val frameAckEnabled: Boolean
        get() = hostSupportsFrameAck

    /*
     * 변경 전 정책 - 폰은 받은 영상 프레임을 Mac에 알리지 않았다. Mac은 폰이 얼마나 밀렸는지 모른 채
     *   계속 보냈다.
     * 변경 후 정책 - Mac이 VIDEO_CONFIG에 frame_ack: true를 실었으면, 디코더 스레드가 프레임 하나를
     *   처리할 때마다 그 frame_id로 FRAME_ACK(누적)를 보낸다. 보내기 실패는 제어 스트림이 망가진
     *   경우뿐이라 조용히 넘긴다(재연결하면 Mac의 창도 새로 시작한다).
     * 변경 이유 - Mac이 확인받지 못한 프레임 수로 전송을 조절해, 느린 망에서 화면이 쌓여 뒤처지지
     *   않게 한다(airhand 방식, 2026-11-10). Mac은 ACK를 시간 초과 없이 기다리므로 받은 프레임은
     *   빠짐없이 ACK해야 한다(onNativeVideoStreamFrame·onNativeControlMessage 참고).
     * 영향 범위 - 화면 연결의 제어 스트림에 프레임당 작은 메시지 하나. 지원을 알리지 않은 Mac에는
     *   보내지 않는다(모르는 메시지 종류를 받으면 제어 수신 버퍼를 버리기 때문).
     */
    override fun acknowledgeVideoFrame(sessionId: UUID?, frameId: Long) {
        if (!hostSupportsFrameAck || state != TransportState.CONNECTED) return
        runCatching {
            sendControlMessage(
                ControlMessage(
                    type = ControlMessageType.FRAME_ACK,
                    sessionId = sessionId,
                    frameId = frameId,
                )
            )
        }
    }

    /** Opens a client->host file stream for an upload. The caller must send the
     * channel tag before any chunk so the host classifies the stream. */
    fun openFileStream(): Boolean {
        val handle = nativeHandle
        if (handle == 0L) return false
        val result = ifLive(handle, NOT_LIVE) { nativeOpenFileStream(handle) }
        if (result == NOT_LIVE) return false
        if (result != 0) recordError("FILE_STREAM_OPEN_FAILED", "file stream open failed: $result")
        return result == 0
    }

    fun sendChannelTag(tag: Byte): Boolean {
        val handle = nativeHandle
        if (handle == 0L) return false
        val result = ifLive(handle, NOT_LIVE) { nativeSendChannelTag(handle, tag) }
        if (result == NOT_LIVE) return false
        if (result != 0) recordError("FILE_TAG_SEND_FAILED", "file channel tag send failed: $result")
        return result == 0
    }

    fun sendFileChunk(chunk: FileChunk): Boolean {
        val handle = nativeHandle
        if (handle == 0L) return false
        val encoded = chunk.encode()
        val result = ifLive(handle, NOT_LIVE) { nativeSendFileChunk(handle, encoded) }
        if (result == NOT_LIVE) return false
        if (result != 0) recordError("FILE_CHUNK_SEND_FAILED", "file chunk send failed: $result")
        return result == 0
    }

    /** Begin receiving a download. The caller supplies the destination stream
     *  (opened from a SAF content URI); the client owns writes + progress. */
    fun startFileDownload(
        transferId: UUID,
        outputStream: OutputStream,
        totalBytes: Long,
        callbacks: DownloadCallbacks? = null,
    ) {
        val download = DownloadState(transferId, outputStream, totalBytes, 0L, callbacks)
        activeDownloads[transferId] = download
        notifyDownloadProgress(download)
    }

    /** Aborts one in-flight download locally and closes its destination stream. */
    fun cancelDownload(transferId: UUID) {
        val download = activeDownloads.remove(transferId) ?: return
        runCatching { download.outputStream.close() }
        notifyDownloadFinished(download, success = false)
    }

    /*
     * 변경 전 정책 - cancelDownload가 Android OutputStream만 닫아 Host의
     * streamFileDownload loop는 EOF까지 계속 disk read/QUIC send를 수행했다.
     * 변경 후 정책 - local state를 제거하기 전에 FILE_TRANSFER_ERROR(CANCELLED,
     * direction=download)를 Host에 보내 cooperative cancellation을 요청한다.
     * 변경 이유 - UI cancel은 수신 무시가 아니라 source reader/bytes 전송 중단이어야
     * 하며, 큰 파일이 이후 transfer queue를 막으면 안 된다.
     * 영향 범위 - 사용자가 누른 download cancel만. Host error/disconnect의 local
     * cleanup과 upload cancellation은 기존 경로를 유지한다.
     */
    fun cancelDownloadOnHost(transferId: UUID) {
        if (!activeDownloads.containsKey(transferId)) return
        trySendControlMessage(
            ControlMessage(
                type = ControlMessageType.FILE_TRANSFER_ERROR,
                requestId = transferId,
                direction = "download",
                transferCode = "CANCELLED",
                errorMessage = "cancelled by client",
            ),
        )
        cancelDownload(transferId)
    }

    private fun notifyDownloadProgress(download: DownloadState) {
        onDownloadProgress?.invoke(download.transferId, download.received, download.totalBytes)
        runCatching { download.callbacks?.onProgress?.invoke(download.received, download.totalBytes) }
            .onFailure { recordError("DOWNLOAD_PROGRESS_CALLBACK_FAILED", it.message ?: "download progress callback failed") }
    }

    private fun notifyDownloadFinished(download: DownloadState, success: Boolean) {
        onDownloadFinished?.invoke(download.transferId, success, download.received, download.totalBytes)
        runCatching { download.callbacks?.onFinished?.invoke(success, download.received, download.totalBytes) }
            .onFailure { recordError("DOWNLOAD_FINISH_CALLBACK_FAILED", it.message ?: "download finish callback failed") }
    }

    /** Aborts every in-flight download (connection teardown). */
    fun cancelAllDownloads() {
        val ids = activeDownloads.keys.toList()
        ids.forEach { cancelDownload(it) }
    }

    /** Transfer ids whose upload the user cancelled; the sender loop checks this. */
    private val cancelledUploads = java.util.Collections.newSetFromMap(
        java.util.concurrent.ConcurrentHashMap<UUID, Boolean>()
    )
    /** Uploads whose bytes are sent but which the host has not confirmed yet. */
    private val unconfirmedUploads = java.util.Collections.newSetFromMap(
        java.util.concurrent.ConcurrentHashMap<UUID, Boolean>()
    )

    /** Called when the host confirms an upload, so the fallback does not fire. */
    fun noteUploadConfirmed(transferId: UUID) {
        unconfirmedUploads.remove(transferId)
    }
    /** (transferId, sent, total) — drives each upload row's progress UI. */
    @Volatile
    var onUploadProgress: ((UUID, Long, Long) -> Unit)? = null
    /** Fired once per upload when the send side finishes or fails. The host
     *  confirms the write separately via FILE_TRANSFER_COMPLETE. */
    @Volatile
    var onUploadFinished: ((transferId: UUID, success: Boolean, sent: Long, total: Long) -> Unit)? = null

    fun cancelUpload(transferId: UUID) {
        cancelledUploads.add(transferId)
    }

    /**
     * Streams [input] to the host on the shared file stream.
     *
     * Opens and tags the stream on first use, exactly like the host's download
     * path: reopening per transfer raced with the previous stream's shutdown.
     * Runs on the caller's thread, which must not be the main thread.
     */
    fun sendFileUpload(transferId: UUID, input: java.io.InputStream, totalBytes: Long): Boolean {
        // One upload at a time. All uploads share a single QUIC stream, which is
        // an ordered byte sequence: two transfers interleaving their chunks on it
        // corrupts both, and that is what killed large uploads, slowed them down
        // through contention, and lost their completion replies.
        // Queue rather than block. Uploads share one stream so they must run one
        // at a time, but holding the caller here meant starting a second upload
        // froze the UI thread until the first finished — cancelling and picking
        // another file appeared to do nothing.
        uploadQueue.execute {
            sendFileUploadLocked(transferId, input, totalBytes)
        }
        return true
    }

    private val uploadQueue = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "beamlink-upload").apply { isDaemon = true }
    }

    private fun sendFileUploadLocked(transferId: UUID, input: java.io.InputStream, totalBytes: Long): Boolean {
        val handle = nativeHandle
        if (handle == 0L) return false
        // Cancelled while waiting its turn in the queue.
        if (cancelledUploads.contains(transferId)) {
            cancelledUploads.remove(transferId)
            runCatching { input.close() }
            return false
        }
        synchronized(fileStreamLock) {
            if (!fileStreamOpened) {
                val openResult = ifLive(handle, NOT_LIVE) { nativeOpenFileStream(handle) }
                Log.i("BeamLinkUpload", "openFileStream result=$openResult")
                if (openResult != 0) {
                    recordError("FILE_STREAM_OPEN_FAILED", "cannot open file stream for upload: $openResult")
                    return false
                }
                val tagResult = ifLive(handle, NOT_LIVE) { nativeSendChannelTag(handle, BeamLinkProtocol.FILE_CHANNEL_TAG) }
                Log.i("BeamLinkUpload", "sendChannelTag result=$tagResult")
                if (tagResult != 0) {
                    recordError("FILE_TAG_SEND_FAILED", "cannot tag file stream: $tagResult")
                    return false
                }
                fileStreamOpened = true
            }
        }
        Log.i("BeamLinkUpload", "upload begin id=$transferId total=$totalBytes")
        if (!ifLive(handle, false) { nativeResetFileBytesSent(handle); true }) return false

        // Progress follows what msquic has actually sent, not what has been
        // handed to it: a large file is queued in seconds but takes minutes to
        // go out, so reporting queued bytes filled the bar immediately and then
        // froze it for the rest of the transfer.
        val progressTicker = Executors.newSingleThreadScheduledExecutor { runnable ->
            Thread(runnable, "beamlink-upload-progress").apply { isDaemon = true }
        }
        progressTicker.scheduleAtFixedRate({
            val sent = ifLive(handle, -1L) { nativeFileBytesSent(handle) }
            if (sent < 0L) return@scheduleAtFixedRate
            onUploadProgress?.invoke(transferId, sent.coerceAtMost(totalBytes), totalBytes)
        }, 250, 250, TimeUnit.MILLISECONDS)

        try {
            return streamUploadChunks(transferId, input, totalBytes, handle)
        } finally {
            progressTicker.shutdownNow()
            cancelledUploads.remove(transferId)
        }
    }

    private fun streamUploadChunks(
        transferId: UUID,
        input: java.io.InputStream,
        totalBytes: Long,
        handle: Long,
    ): Boolean {

        val buffer = ByteArray(BeamLinkProtocol.MAX_FILE_CHUNK_PAYLOAD_BYTES)
        var offset = 0L
        try {
            input.use { stream ->
                while (true) {
                    // contains, not remove: several places check this flag, and
                    // consuming it in the first one meant the others carried on
                    // uploading after the user had cancelled.
                    if (cancelledUploads.contains(transferId)) {
                        sendUploadAbort(transferId, offset, totalBytes)
                        onUploadFinished?.invoke(transferId, false, offset, totalBytes)
                        return false
                    }
                    // Fill the buffer completely before sending: InputStream.read
                    // may return fewer bytes than asked for at any point, and a
                    // short read was being treated as the end of the file, which
                    // truncated uploads to the first partial chunk.
                    var filled = 0
                    while (filled < buffer.size) {
                        val n = stream.read(buffer, filled, buffer.size - filled)
                        if (n <= 0) break
                        filled += n
                    }
                    if (filled == 0) break
                    val payload = if (filled == buffer.size) buffer.copyOf() else buffer.copyOf(filled)
                    val chunkOffset = offset
                    offset += filled
                    // Only the read running dry marks the end; a size hint from
                    // the picker can disagree with the actual stream length.
                    val eof = filled < buffer.size || offset >= totalBytes
                    val chunk = FileChunk(
                        transferId = transferId,
                        offset = chunkOffset,
                        totalLength = totalBytes,
                        flags = if (eof) FileChunkFlags.END_OF_FILE else 0,
                        payload = payload,
                    )
                    // Keep the queue msquic is holding bounded. It accepts
                    // everything handed to it and only later tears the
                    // connection down, so without this the reader runs minutes
                    // ahead of the wire and the transfer stalls partway through.
                    // The window is wide enough that a healthy link never waits.
                    var waited = 0
                    // 끊겨서 핸들이 바뀌었으면 0 으로 보고 아래 송신이 실패로 끝나게 한다.
                    while (ifLive(handle, 0) { nativePendingFileSends(handle) } >= MAX_PENDING_FILE_SENDS) {
                        if (cancelledUploads.contains(transferId)) {
                            sendUploadAbort(transferId, offset, totalBytes)
                            onUploadFinished?.invoke(transferId, false, chunkOffset, totalBytes)
                            return false
                        }
                        if (waited >= UPLOAD_STALL_TIMEOUT_MS) {
                            Log.w("BeamLinkUpload", "send queue stuck at offset=$chunkOffset")
                            onUploadFinished?.invoke(transferId, false, chunkOffset, totalBytes)
                            return false
                        }
                        Thread.sleep(SEND_RETRY_DELAY_MS)
                        waited += SEND_RETRY_DELAY_MS.toInt()
                    }

                    var sent = sendFileChunk(chunk)
                    var backoff = 0
                    while (!sent && backoff < UPLOAD_STALL_TIMEOUT_MS) {
                        Thread.sleep(SEND_RETRY_DELAY_MS)
                        backoff += SEND_RETRY_DELAY_MS.toInt()
                        if (cancelledUploads.contains(transferId)) {
                            sendUploadAbort(transferId, offset, totalBytes)
                            onUploadFinished?.invoke(transferId, false, chunkOffset, totalBytes)
                            return false
                        }
                        sent = sendFileChunk(chunk)
                    }
                    if (!sent) {
                        Log.w("BeamLinkUpload", "chunk send failed at offset=$chunkOffset size=$filled")
                        onUploadFinished?.invoke(transferId, false, offset, totalBytes)
                        return false
                    }
                    // Progress comes from the ticker above, which reads what has
                    // actually been sent rather than what has been queued.
                }
            }
            // An empty file never enters the loop; the host still needs an EOF.
            if (totalBytes == 0L) {
                sendFileChunk(
                    FileChunk(transferId, 0L, 0L, FileChunkFlags.END_OF_FILE, ByteArray(0))
                )
            }
            // Sending the last chunk is not proof the file landed — the host
            // still has to write it — so the host's FILE_TRANSFER_COMPLETE is
            // what normally resolves the transfer. But that reply can be lost
            // when the link drops right after the final chunk, which left the
            // row stuck at 100% with no toast, so fall back to the send result
            // after a grace period if no confirmation arrives.
            Log.i("BeamLinkUpload", "upload sent id=$transferId bytes=$offset, awaiting host confirmation")
            val sentBytes = offset
            // Registered only once every byte is out. Marking it at the start
            // left cancelled transfers in the set, and their fallback fired a
            // minute later against whatever upload was running by then.
            unconfirmedUploads.add(transferId)
            // Only the host knows whether the bytes reached disk. If its
            // confirmation never arrives the transfer failed — reporting success
            // on a timer showed "upload complete" for files the host had already
            // deleted, which is worse than saying nothing.
            Thread {
                Thread.sleep(UPLOAD_CONFIRM_GRACE_MS)
                if (unconfirmedUploads.remove(transferId)) {
                    Log.w("BeamLinkUpload", "no host confirmation for $transferId; treating as failed")
                    onUploadFinished?.invoke(transferId, false, sentBytes, totalBytes)
                }
            }.apply { isDaemon = true }.start()
            return true
        } catch (e: Exception) {
            recordError("UPLOAD_READ_FAILED", e.message ?: "")
            sendUploadAbort(transferId, offset, totalBytes)
            onUploadFinished?.invoke(transferId, false, offset, totalBytes)
            return false
        }
    }

    /** Tells the host to discard the partial file. */
    private fun sendUploadAbort(transferId: UUID, offset: Long, totalBytes: Long) {
        runCatching {
            sendFileChunk(FileChunk(transferId, offset, totalBytes, FileChunkFlags.ERROR, ByteArray(0)))
        }
    }

    private val fileStreamLock = Any()
    private var fileStreamOpened = false

    override fun sendVideoDatagram(datagram: VideoDatagram) {
        checkConnected()
        val handle = nativeHandle
        val encoded = datagram.encode()
        val result = ifLive(handle, NOT_LIVE) { nativeSendDatagram(handle, encoded) }
        check(result != NOT_LIVE) { "transport is not connected" }
        if (result != 0) recordError("DATAGRAM_SEND_FAILED", "video datagram send failed: $result")
        check(result == 0) { "video datagram send failed: $result" }
    }

    fun diagnosticsSnapshot(): TransportDiagnosticsSnapshot = synchronized(videoReceiveLock) {
        TransportDiagnosticsSnapshot(
            state = state.name,
            host = endpoint?.host,
            port = endpoint?.port,
            receivedVideoDatagrams = receivedVideoDatagramCount,
            assembledVideoFrames = assembledVideoFrameCount,
            droppedVideoFrames = droppedVideoFrameCount,
            lastVideoFrameId = lastVideoFrameId,
            lastErrorCode = lastErrorCode,
            lastErrorMessage = lastErrorMessage,
        )
    }

    private val disconnectLock = Object()
    private var disconnectThread: Thread? = null

    /** Records that the host asked to end the session, before the teardown is
     * actually run. `disconnect()` sets the same flag, but the host closes the
     * connection moments after sending DISCONNECT — if that lands first, the
     * state handler sees an unexpected drop and starts reconnecting to a Mac
     * whose owner just sat down at it. */
    fun markHostInitiatedDisconnect() {
        userInitiatedDisconnect = true
    }

    override fun disconnect() {
        disconnect(sendMessage = true)
    }

    /** 연결을 닫는다. [sendMessage]=false는 연결 전환 정리용: DISCONNECT 메시지를
     *  보내지 않고 링크만 닫는다. 죽어가는 연결에 실린 DISCONNECT는 호스트 큐에
     *  남았다가 새 연결 채택 뒤 소비돼 현재 연결을 해제시킬 수 있다. */
    fun disconnect(sendMessage: Boolean) {
        userInitiatedDisconnect = true
        // CAS 승자만 네이티브 teardown을 진행한다. 워치독·프로토콜 실패가 먼저
        // 닫았으면 handle을 0으로 만들어 아래 네이티브 경로가 전부 스킵되게
        // 한다 — 같은 핸들로 nativeDisconnect가 두 번 불리면 JNI가 state를
        // delete하므로 double free가 된다.
        // 핸들을 먼저 무효화(쓰기 잠금)해 다른 스레드의 송신이 끝난 뒤에만 아래 teardown 이 진행된다.
        val handle = if (nativeTeardownClaimed.compareAndSet(false, true)) invalidateHandle() else 0L
        // Send DISCONNECT before tearing anything down. Doing it after the
        // teardown raced with the connection collapsing, so the host often saw
        // only a transport shutdown and could not tell an explicit disconnect
        // apart from a dropped link (which is what decides whether it locks).
        if (sendMessage && handle != 0L && nativeLibraryError == null) {
            runCatching {
                val result = nativeSendControl(handle, ControlCodec.encode(ControlMessage(type = ControlMessageType.DISCONNECT, lockScreen = lockScreen, sleepDisplay = sleepDisplay)))
                Log.i("BeamLinkClient", "DISCONNECT send result=$result")
            }.onFailure { error ->
                Log.w("BeamLinkClient", "DISCONNECT send failed", error)
            }
        } else if (!sendMessage) {
            Log.i("BeamLinkClient", "DISCONNECT skipped for quiet switch teardown")
        } else {
            Log.w("BeamLinkClient", "DISCONNECT skipped: handle=$handle libErr=$nativeLibraryError")
        }
        invalidateHandle()
        synchronized(fileStreamLock) { fileStreamOpened = false }
        cancelledUploads.clear()
        stopTelemetryReporter()
        onVideoFrame = null
        onVideoDatagram = null
        metricsCollector.reset()
        // Detach under the lock, close outside it: releasing a MediaCodec and
        // an AudioTrack blocks, and the receive path needs this lock.
        releaseAudioPipeline()
        synchronized(videoReceiveLock) {
            audioConfigured = false
            lastAudioPacketId = 0L
        }
        audioExecutor.shutdownNow()
        endpoint = null
        transition(TransportState.DISCONNECTED)
        if (handle != 0L && nativeLibraryError == null) {
            val thread = Thread({
                runCatching {
                    // DISCONNECT was queued above. ConnectionClose discards
                    // anything still queued, so shut the connection down
                    // gracefully first and give msquic a moment to flush it —
                    // that flush is what tells the host this was intentional.
                    // 400ms so the host reliably reads the lock/display
                    // preferences before the shutdown callback fires there.
                    nativeShutdownGraceful(handle)
                    Thread.sleep(400)
                    nativeDisconnect(handle)
                }.onFailure { error ->
                    Log.w("BeamLinkClient", "Native disconnect failed", error)
                }
                synchronized(disconnectLock) {
                    disconnectThread = null
                    disconnectLock.notifyAll()
                }
            }, "beamlink-disconnect").apply { isDaemon = true }
            synchronized(disconnectLock) {
                disconnectThread = thread
            }
            thread.start()
        }
    }

    fun awaitDisconnect(timeoutMs: Long = 5_000): Boolean {
        val thread = synchronized(disconnectLock) { disconnectThread }
        if (thread == null) return true
        synchronized(disconnectLock) {
            if (disconnectThread == null) return true
            try {
                disconnectLock.wait(timeoutMs)
            } catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
            }
            return disconnectThread == null
        }
    }

    /*
     * 변경 전 정책 - VIDEO_CONFIG의 frame_ack는 이후 프레임부터 ACK를 켤 뿐이었다. 그보다 먼저
     *   도착한 프레임은 ACK 없이 지나갔다.
     * 변경 후 정책 - ACK가 처음 켜지는 VIDEO_CONFIG에서, 이미 받은 마지막 프레임이 있으면 그
     *   frame_id로 누적 ACK를 한 번 보낸다.
     * 변경 이유 - 제어 스트림과 영상 스트림은 따로 도착하므로 손실 재전송이 겹치면 프레임이
     *   VIDEO_CONFIG보다 먼저 올 수 있다. Mac은 ACK를 시간 초과 없이 기다리므로, 그 프레임들이
     *   창을 채우면 더 보낼 프레임이 없어 영상이 멈춘 채 남는다.
     * 영향 범위 - FRAME_ACK를 알린 Mac과의 연결 시작 직후 ACK 한 번. 그 밖의 제어 메시지 처리는
     *   그대로다.
     */
    @Suppress("unused")
    private fun onNativeControlMessage(payload: ByteArray) {
        sawInboundControl = true
        lastInboundControlAtMs = android.os.SystemClock.elapsedRealtime()
        val message = runCatching { ControlCodec.decode(payload) }
            .onFailure { error -> handleControlDecodeFailure(error) }
            .getOrNull() ?: return
        Log.d("BeamLinkControl", "received type=${message.type}")
        if (message.type == ControlMessageType.VIDEO_CONFIG) {
            val wasEnabled = hostSupportsFrameAck
            hostSupportsFrameAck = message.frameAck == true
            if (hostSupportsFrameAck && !wasEnabled) {
                synchronized(videoReceiveLock) { lastVideoFrameId }
                    ?.let { acknowledgeVideoFrame(message.sessionId, it) }
            }
        }
        if (message.type == ControlMessageType.TELEMETRY_REPORT) {
            updateRttFromTelemetryEcho(message)
        }
        if (message.type == ControlMessageType.PONG) {
            handlePong(message)
        }
        if (message.type == ControlMessageType.ERROR) {
            recordError(message.code?.wireValue ?: "REMOTE_ERROR", message.message ?: message.reason ?: "Remote error")
        }
        // This runs on an msquic worker thread. Anything thrown here unwinds
        // into native code rather than into a Kotlin caller, so it takes the
        // process down instead of surfacing as an error.
        runCatching { onControlMessage?.invoke(message) }
            .onFailure { recordError("CONTROL_HANDLER_FAILED", it.message ?: "control message handler failed") }
    }

    /** Arms the no-inbound watchdog. Call from the main thread after a
     *  re-pair connection succeeds; the first received control frame clears
     *  it. A stale v2 host that silently rejects our v3 frames trips it.
     *
     *  변경 전 정책 - 15s. 호스트 재시작 직후 첫 터미널 명령은 런타임
     *  spawn/restore로 30초(running supervisor request 상한)까지 걸릴 수 있고
     *  그 사이 호스트가 보내는 응답이 없으면 워치독이 연결을 잘랐다 — 재시작
     *  직후 터미널 연결이 반드시 죽는 원인이었다.
     *  변경 후 정책 - 45s로 상향해 펜스 최악 시간(30s)보다 길게 한다. 정상
     *  호스트는 어떤 경우든 그 안에 첫 응답을 보낸다. */
    fun startProtocolHandshakeWatchdog() {
        if (nativeHandle == 0L) return
        sawInboundControl = false
        val token = ++handshakeWatchdogToken
        Thread {
            val deadline = System.currentTimeMillis() + 45_000L
            while (System.currentTimeMillis() < deadline) {
                if (handshakeWatchdogToken != token) return@Thread
                if (sawInboundControl || nativeHandle == 0L || userInitiatedDisconnect) return@Thread
                Thread.sleep(250L)
            }
            if (handshakeWatchdogToken != token) return@Thread
            if (sawInboundControl || nativeHandle == 0L || userInitiatedDisconnect) return@Thread
            recordError("PROTOCOL_HANDSHAKE_TIMEOUT", "host sent no response within 45s")
            userInitiatedDisconnect = true
            cancelProtocolHandshakeWatchdog()
            stopTelemetryReporter()
            transition(TransportState.FAILED)
            // invalidate-first + CAS: disconnect()와 동시에 깨어나도 정확히
            // 한 스레드만 핸들을 닫는다.
            if (nativeTeardownClaimed.compareAndSet(false, true)) {
                val handle = invalidateHandle()
                if (handle != 0L) runCatching { nativeDisconnect(handle) }
            }
            android.os.Handler(android.os.Looper.getMainLooper()).post {
                onProtocolHandshakeTimeout?.invoke()
            }
        }.apply { isDaemon = true; name = "BeamLinkHandshakeWatchdog"; start() }
    }

    fun cancelProtocolHandshakeWatchdog() {
        handshakeWatchdogToken++
    }

    /*
     * 링크 stall 감시 — QUIC이 죽는 것보다 먼저 앱이 재연결을 시작하게 한다.
     *
     * 변경 전 정책 - 인바운드(pong·telemetry echo)가 멎어도 앱은 알지 못했고,
     *   msquic이 CONNECTION_IDLE으로 연결을 끊을 때까지(2026-11-16 S25 관측
     *   약 17초) 기다린 뒤에야 state handler의 자동 재연결이 시작됐다.
     * 변경 후 정책 - 매초 도는 telemetry 루프에서 마지막 인바운드 제어 프레임을
     *   검사해 LINK_STALL_TIMEOUT_MS(8초) 동안 인바운드가 없으면 클라이언트가
     *   먼저 연결을 FAILED로 정리한다. 이러면 기존 state handler → force 자동
     *   재연결 체인이 그대로 즉시 발동한다.
     * 변경 이유 - 폰 Wi-Fi 반복 순단(5GHz 불안정)마다 감지 17초 + 재연결 지연으로
     *   터미널이 30~40초씩 멈추는 것이 사용자에게 체감 프리징으로 보고됐다.
     *   pong은 평시 매초 오므로 정상 링크는 8초에 근접하지 않는다.
     * 영향 범위 - CONNECTED 상태의 제어 스트림 인바운드 감시만. 8초 이내 스스로
     *   복구하는 짧은 순단은 지금처럼 그대로 이어지며, 재시도 간격(1→2→4→8초)·
     *   횟수(5회)·수동 재연결 경로는 그대로다. userInitiatedDisconnect는 true로
     *   두지 않는다 — MainActivity의 state handler가 이 FAILED를 받아 자동
     *   재연결을 예약해야 하기 때문이다.
     */
    private fun isLinkStalled(): Boolean {
        val last = lastInboundControlAtMs
        return last != 0L && android.os.SystemClock.elapsedRealtime() - last > LINK_STALL_TIMEOUT_MS
    }

    private fun declareLinkStalled() {
        val silentMs = android.os.SystemClock.elapsedRealtime() - lastInboundControlAtMs
        Log.w("BeamLinkClient", "link stalled: no inbound control for ${silentMs}ms; failing the link for reconnect")
        recordError("LINK_STALLED", AppText.get(R.string.connect_link_stalled, silentMs / 1000))
        cancelProtocolHandshakeWatchdog()
        stopTelemetryReporter()
        transition(TransportState.FAILED)
        // 핸드셰이크 워치독과 같은 invalidate-first + CAS 패턴: 다른 teardown 경로와
        // 동시에 깨어나도 정확히 한 스레드만 핸들을 닫는다.
        if (nativeTeardownClaimed.compareAndSet(false, true)) {
            val handle = invalidateHandle()
            if (handle != 0L) runCatching { nativeDisconnect(handle) }
        }
    }

    private fun handleControlDecodeFailure(error: Throwable) {
        val code = if (error is ProtocolException.ProtocolVersionMismatch) {
            ErrorCode.PROTOCOL_VERSION_MISMATCH
        } else {
            null
        }
        recordError(code?.wireValue ?: "CONTROL_DECODE_FAILED", error.message ?: "invalid control message")
        if (code == ErrorCode.PROTOCOL_VERSION_MISMATCH) {
            failFastProtocolMismatch(error)
        }
    }

    private fun failFastProtocolMismatch(error: Throwable) {
        // CAS로 teardown 단발 보장: 이미 다른 경로(disconnect·워치독)가
        // 닫는 중이면 이쪽은 아무것도 네이티브로 넘기지 않는다.
        if (!nativeTeardownClaimed.compareAndSet(false, true)) return
        // invalidate-first(쓰기 잠금): 다른 스레드가 stale handle을 JNI에 전달하는 UAF 방지
        val handle = invalidateHandle()
        stopTelemetryReporter()
        transition(TransportState.FAILED)
        if (handle == 0L || nativeLibraryError != null) return
        runCatching {
            nativeSendControl(
                handle,
                ControlCodec.encode(
                    ControlMessage(
                        type = ControlMessageType.ERROR,
                        code = ErrorCode.PROTOCOL_VERSION_MISMATCH,
                        message = error.message ?: "protocol version mismatch",
                        fatal = true,
                    )
                )
            )
            nativeDisconnect(handle)
        }.onFailure { failure ->
            Log.w("BeamLinkClient", "Protocol mismatch fail-fast failed", failure)
        }
    }

    /*
     * 변경 전 정책 - 화면 뷰가 영상 핸들러를 걸기 전이거나 핸들러가 예외를 던지면 프레임을 그냥
     *   버렸다.
     * 변경 후 정책 - 그 두 경우 이 자리에서 FRAME_ACK를 보낸다. 핸들러가 받은 프레임은 화면 뷰가
     *   처리한 뒤 ACK한다.
     * 변경 이유 - Mac은 ACK를 시간 초과 없이 기다린다. 뷰가 붙기 전에 온 프레임이 창을 채우면 뷰가
     *   붙어도 Mac이 더 보내지 않아 영상이 시작되지 않는다.
     * 영향 범위 - FRAME_ACK를 알린 Mac과의 화면 연결에서 뷰 없이 받은 프레임만. 디코딩 경로는
     *   그대로다.
     */
    /**
     * A whole frame off the reliable video stream.
     *
     * There is no reassembly, no incomplete-frame timeout and no chunk-loss
     * accounting here: QUIC delivered the bytes in order, so the frame is
     * complete by construction. Everything the datagram path needed to guard
     * against a half-arrived frame is simply absent.
     */
    @Suppress("unused")
    private fun onNativeVideoStreamFrame(payload: ByteArray) {
        metricsCollector.onVideoBytesReceived(payload.size)
        val streamFrame = runCatching { VideoStreamFrame.decode(payload) }
            .onFailure { recordError("VIDEO_STREAM_FRAME_DECODE_FAILED", it.message ?: "invalid video stream frame") }
            .getOrNull() ?: return

        synchronized(videoReceiveLock) {
            receivedVideoDatagramCount += 1
            assembledVideoFrameCount += 1
            lastVideoFrameId = streamFrame.frameId
        }

        val frame = VideoFrame(
            sessionId = streamFrame.sessionId,
            streamId = BeamLinkProtocol.VIDEO_STREAM_ID,
            frameId = streamFrame.frameId,
            timestampUs = streamFrame.timestampUs,
            flags = streamFrame.flags,
            payload = streamFrame.payload,
        )
        val handler = onVideoFrame
        if (handler == null) {
            acknowledgeVideoFrame(frame.sessionId, frame.frameId)
            return
        }
        runCatching { handler.invoke(frame) }
            .onFailure {
                recordError("VIDEO_FRAME_HANDLER_FAILED", it.message ?: "video frame handler failed")
                acknowledgeVideoFrame(frame.sessionId, frame.frameId)
            }
    }

    /** A whole chunk off the reliable file stream. Routed to the active download
     *  when its transferId matches; otherwise offered to the file-chunk handler
     *  (upload receive path, wired in a later phase). */
    @Suppress("unused")
    private fun onNativeFileChunk(payload: ByteArray) {
        val chunk = runCatching { FileChunk.decode(payload) }
            .onFailure { recordError("FILE_CHUNK_DECODE_FAILED", it.message ?: "invalid file chunk") }
            .getOrNull() ?: return
        val download = activeDownloads[chunk.transferId]
        if (download != null) {
            handleDownloadChunk(download, chunk)
        } else {
            runCatching { onFileChunk?.invoke(chunk) }
                .onFailure { recordError("FILE_CHUNK_HANDLER_FAILED", it.message ?: "file chunk handler failed") }
        }
    }

    /** JNI entry for the terminal-frame stream. The leading 0x03 tag is
     * stripped in native; each payload here is one complete TerminalStreamFrame
     * record (post length-prefix), decoded then offered to the handler. */
    @Suppress("unused")
    private fun onNativeTerminalFrame(payload: ByteArray) {
        val frame = runCatching { com.getbeamlink.protocol.TerminalStreamFrame.decode(payload) }
            .onFailure { recordError("TERMINAL_FRAME_DECODE_FAILED", it.message ?: "invalid terminal frame") }
            .getOrNull() ?: return
        runCatching { onTerminalFrame?.invoke(frame) }
            .onFailure { recordError("TERMINAL_FRAME_HANDLER_FAILED", it.message ?: "terminal frame handler failed") }
    }

    private fun handleDownloadChunk(download: DownloadState, chunk: FileChunk) {
        val isError = chunk.flags and FileChunkFlags.ERROR != 0
        try {
            if (!isError && chunk.payload.isNotEmpty()) {
                download.outputStream.write(chunk.payload)
                download.outputStream.flush()
            }
            download.received += chunk.payload.size
            if (chunk.totalLength > download.totalBytes) download.totalBytes = chunk.totalLength
            val eof = chunk.flags and FileChunkFlags.END_OF_FILE != 0
            if (eof || isError) {
                runCatching { download.outputStream.close() }
                activeDownloads.remove(download.transferId)
                val received = download.received
                val total = download.totalBytes
                if (isError) {
                    recordError("DOWNLOAD_CHUNK_ERROR", "host aborted the transfer")
                    notifyDownloadFinished(download, success = false)
                } else {
                    notifyDownloadFinished(download, success = true)
                }
            } else {
                notifyDownloadProgress(download)
            }
        } catch (e: Exception) {
            recordError("DOWNLOAD_WRITE_FAILED", e.message ?: "")
            runCatching { download.outputStream.close() }
            activeDownloads.remove(download.transferId)
            notifyDownloadFinished(download, success = false)
        }
    }

    @Suppress("unused")
    private fun onNativeVideoDatagram(payload: ByteArray) {
        if (HOT_PATH_LOGS) Log.d("BeamLinkVideo", "Received datagram payload: ${payload.size} bytes")
        metricsCollector.onVideoBytesReceived(payload.size)
        if (AudioDatagram.isAudioDatagram(payload)) {
            handleAudioDatagram(payload)
            return
        }

        val datagram = runCatching { VideoDatagram.decode(payload) }
            .onFailure { recordError("VIDEO_DATAGRAM_DECODE_FAILED", it.message ?: "invalid video datagram") }
            .getOrNull() ?: return
        if (HOT_PATH_LOGS) Log.d("BeamLinkVideo", "Decoded datagram frame=${datagram.header.frameId} chunk=${datagram.header.chunkIndex}/${datagram.header.chunkCount}")
        var completedFrames = emptyList<VideoFrame>()
        synchronized(videoReceiveLock) {
            receivedVideoDatagramCount += 1
            // A chunk for a frame already superseded is a late duplicate.
            // Registering it re-armed the expected-chunk counter for a frame
            // that then dropped as STALE_COMPLETE, so its whole chunk count
            // was booked as loss. Ordinary Wi-Fi reordering alone drove the
            // reported loss to tens of percent.
            if (!frameReassembler.isSuperseded(datagram.header.frameId)) {
                recordReceivedChunk(datagram)
            }
            val result = frameReassembler.accept(datagram, System.nanoTime() / 1_000L)
            completedFrames = result.completed
            // Only genuine losses. STALE_COMPLETE and COMPLETE_QUEUE_OVERFLOW
            // are bookkeeping, and feeding them into the loss figure made the
            // host degrade quality and force keyframes against a link that was
            // fine - which is what then congested it for real.
            val lossDrops = result.dropped.filter {
                it.reason == FrameDropReason.INCOMPLETE_TIMEOUT || it.reason == FrameDropReason.INFLIGHT_LIMIT
            }
            assembledVideoFrameCount += result.completed.size.toLong()
            droppedVideoFrameCount += lossDrops.size.toLong()
            metricsCollector.incrementDroppedFrames(lossDrops.size.toLong())
            result.completed.forEach { trackedFrames.remove(it.frameId) }
            lossDrops.forEach { drop -> recordDroppedFrame(drop.frameId) }
            result.completed.lastOrNull()?.let { lastVideoFrameId = it.frameId }
            if (result.completed.isNotEmpty() || lossDrops.isNotEmpty()) {
                logVideoReceiveStats(
                    datagram = datagram,
                    completed = result.completed.size,
                    dropped = lossDrops.size,
                )
            }
            if (lossDrops.isNotEmpty()) {
                requestKeyframeLocked(datagram.header.sessionId)
            }
        }
        runCatching { onVideoDatagram?.invoke(datagram) }
            .onFailure { recordError("VIDEO_DATAGRAM_HANDLER_FAILED", it.message ?: "video datagram handler failed") }
        completedFrames.forEach { frame ->
            if (HOT_PATH_LOGS) Log.d("BeamLinkVideo", "Frame completed frameId=${frame.frameId} payload=${frame.payload.size} bytes")
            runCatching { onVideoFrame?.invoke(frame) }
                .onFailure { recordError("VIDEO_FRAME_HANDLER_FAILED", it.message ?: "video frame handler failed") }
        }
    }

    private fun handleAudioDatagram(payload: ByteArray) {
        try {
            audioExecutor.execute { decodeAndPlayAudioDatagram(payload) }
        } catch (_: RejectedExecutionException) {
            recordError("AUDIO_QUEUE_FULL", "dropping audio packet because playback queue is full")
        }
    }

    private fun decodeAndPlayAudioDatagram(payload: ByteArray) {
        val datagram = runCatching { AudioDatagram.decode(payload) }
            .onFailure { recordError("AUDIO_DATAGRAM_DECODE_FAILED", it.message ?: "invalid audio datagram") }
            .getOrNull() ?: return

        // Only the shared bookkeeping is guarded here.
        //
        // This lock is the same one the msquic worker thread takes for every
        // received frame and every pong. Holding it across a MediaCodec decode
        // meant one slow audio hiccup stalled that thread, which is what sends
        // acknowledgements and timestamps pongs: the round trip jumped by
        // whatever the codec took, and video arrived late behind it. Audio
        // codec work happens on this executor thread alone, so it does not
        // need the lock.
        val decoder = synchronized(videoReceiveLock) {
            if (!audioConfigured) {
                recordError("AUDIO_CONFIG_MISSING", "dropping audio packet before AUDIO_CONFIG")
                return
            }
            // QUIC datagram은 순서를 보장하지 않는다. 최신 packetId 대비 reorder window
            // 안쪽의 과거 프레임까지는 허용해 AAC glitch(물먹은 소리)를 줄이고, 창을 벗어난
            // 아주 오래된 패킷만 버린다.
            if (datagram.header.packetId + AUDIO_REORDER_WINDOW <= lastAudioPacketId) {
                return
            }
            if (datagram.header.packetId > lastAudioPacketId) {
                lastAudioPacketId = datagram.header.packetId
            }
            audioDecoder ?: runCatching { AudioDecoder(audioConfig, onOutputFormatChanged = ::handleAudioOutputFormatChanged) }
                .onFailure { recordError("AUDIO_DECODER_UNAVAILABLE", it.message ?: "audio decoder unavailable") }
                .getOrNull()
                ?.also { audioDecoder = it }
        } ?: return

        val decodedPackets = runCatching { decoder.decode(datagram) }
            .onFailure {
                recordError("AUDIO_DECODE_FAILED", it.message ?: "audio decode failed")
                // codec을 파괴/재생성(close + null)하면 수백 ms 동안 audio executor가 블록되며
                // 그 사이 도착한 datagram이 버려져 프레임 손실이 누적된다. flush로 가볍게 리셋해
                // 다음 프레임에서 ADTS sync word로 즉시 복구시킨다.
                decoder.flush()
            }
            .getOrDefault(emptyList())
        if (decodedPackets.isEmpty()) return

        val player = synchronized(videoReceiveLock) {
            audioPlayer ?: runCatching { AudioPlayer(audioConfig) }
                .onFailure { recordError("AUDIO_PLAYBACK_FAILED", it.message ?: "audio player unavailable") }
                .getOrNull()
                ?.also { audioPlayer = it }
        } ?: return

        decodedPackets.forEach { packet ->
            runCatching { player.play(packet) }
                .onFailure { recordError("AUDIO_PLAYBACK_FAILED", it.message ?: "audio playback failed") }
        }
    }

    /// Raised by the audio decoder, which now runs outside [videoReceiveLock],
    /// so this takes the lock itself rather than assuming the caller holds it.
    private fun handleAudioOutputFormatChanged(nextConfig: AudioConfig) {
        synchronized(videoReceiveLock) {
            if (nextConfig.sampleRate == audioConfig.sampleRate && nextConfig.channels == audioConfig.channels) return
            audioConfig = nextConfig
            audioPlayer?.close()
            audioPlayer = null
        }
    }

    @Synchronized
    private fun ensureAudioExecutor() {
        if (audioExecutor.isShutdown || audioExecutor.isTerminated) {
            audioExecutor = newAudioExecutor()
        }
    }

    private fun logVideoReceiveStats(datagram: VideoDatagram, completed: Int, dropped: Int) {
        // Fires once per completed frame, on the msquic worker thread. Building
        // this JSON and writing it to the log at 30-60/s stalls that thread,
        // which is the thread that also reports datagram send states and drives
        // the control stream — the picture kept flowing while acknowledgements
        // and control messages piled up and burst through seconds later.
        if (!HOT_PATH_LOGS) return
        val header = datagram.header
        Log.i(
            "BeamLinkVideo",
            "{\"event\":\"beamlink_android_video_reassembler\"," +
                "\"datagram_count\":\"$receivedVideoDatagramCount\"," +
                "\"assembled_frame_count\":\"$assembledVideoFrameCount\"," +
                "\"dropped_frame_count\":\"$droppedVideoFrameCount\"," +
                "\"frame_id\":\"${header.frameId}\"," +
                "\"chunk_index\":\"${header.chunkIndex}\"," +
                "\"chunk_count\":\"${header.chunkCount}\"," +
                "\"completed\":\"$completed\"," +
                "\"dropped\":\"$dropped\"}"
        )
    }

    private fun recordReceivedChunk(datagram: VideoDatagram) {
        val header = datagram.header
        val tracked = trackedFrames.getOrPut(header.frameId) {
            recentExpectedChunks += header.chunkCount.toLong()
            TrackedFrameChunks(chunkCount = header.chunkCount)
        }
        tracked.receivedChunks += header.chunkIndex
        while (trackedFrames.size > MAX_TRACKED_FRAMES) {
            trackedFrames.remove(trackedFrames.keys.first())
        }
    }

    private fun recordDroppedFrame(frameId: Long) {
        val tracked = trackedFrames.remove(frameId) ?: return
        val missing = (tracked.chunkCount - tracked.receivedChunks.size).coerceAtLeast(0)
        recentLostChunks += missing.toLong()
    }

    private fun requestKeyframeLocked(sessionId: UUID) {
        val nowUs = System.nanoTime() / 1_000L
        if (nowUs - lastKeyframeRequestUs < KEYFRAME_REQUEST_INTERVAL_US) return
        lastKeyframeRequestUs = nowUs
        runCatching {
            sendControlMessage(ControlMessage(type = ControlMessageType.REQUEST_KEYFRAME, sessionId = sessionId))
        }.onFailure { recordError("KEYFRAME_REQUEST_FAILED", it.message ?: "failed to request keyframe") }
    }

    private fun startTelemetryReporter() {
        stopTelemetryReporter()
        val executor = Executors.newSingleThreadScheduledExecutor { runnable ->
            Thread(runnable, "beamlink-telemetry").apply { isDaemon = true }
        }
        telemetryExecutor = executor
        telemetryTask = executor.scheduleAtFixedRate({ sendTelemetryReport() }, 1, 1, TimeUnit.SECONDS)
        // Deliberately no timer-based expiry sweep. `accept()` already expires
        // stale frames on every datagram, so a sweep only adds behaviour while
        // nothing is arriving — exactly the send gap that a host-side capture
        // restart produces. Expiring there counts the gap as chunk loss even
        // though no packet was lost, which spikes the reported loss past the
        // "severe" threshold and makes the host degrade quality, restart
        // capture, and open another gap.
    }

    private fun stopTelemetryReporter() {
        telemetryTask?.cancel(true)
        telemetryTask = null
        telemetryExecutor?.shutdownNow()
        telemetryExecutor = null
    }

    private fun sendTelemetryReport() {
        if (nativeHandle == 0L || state != TransportState.CONNECTED) return
        if (isLinkStalled()) {
            declareLinkStalled()
            return
        }
        val snapshot = synchronized(videoReceiveLock) {
            val expected = recentExpectedChunks
            val lossPercent = if (expected > 0) {
                (recentLostChunks.toDouble() / expected.toDouble()) * 100.0
            } else {
                -1.0
            }
            recentExpectedChunks = 0
            recentLostChunks = 0
            TelemetrySnapshot(
                lastCompleteFrameId = lastVideoFrameId,
                completeQueueDepth = frameReassembler.completeFrames.size,
                inflightFrameCount = frameReassembler.inflightFrameCount,
                droppedIncompleteCount = droppedVideoFrameCount,
                rttMs = lastRoundTripMs,
                jitterMs = lastJitterMs,
                packetLossPercent = lossPercent,
            )
        }

        val metrics = synchronized(videoReceiveLock) {
            // Loss only. Round-trip figures are published by handlePong, where
            // a measurement actually happens; re-sending the cached pair here
            // every second refreshed its freshness stamp, so a link that had
            // stopped answering pings kept displaying its last reading forever
            // instead of falling back to "unknown".
            metricsCollector.updateNetworkMetrics(
                rttMs = null,
                jitterMs = null,
                packetLossPercent = if (snapshot.packetLossPercent >= 0) snapshot.packetLossPercent else 0.0
            )
            metricsCollector.snapshot()
        }

        Log.d("BeamLinkTelemetry", "report sent rtt=${snapshot.rttMs} jitter=${snapshot.jitterMs} loss=${snapshot.packetLossPercent}")

        runCatching {
            sendControlMessage(
                ControlMessage(
                    type = ControlMessageType.TELEMETRY_REPORT,
                    timestampUs = System.nanoTime() / 1_000L,
                    lastCompleteFrameId = snapshot.lastCompleteFrameId,
                    completeQueueDepth = snapshot.completeQueueDepth,
                    inflightFrameCount = snapshot.inflightFrameCount,
                    droppedIncompleteCount = snapshot.droppedIncompleteCount,
                    rttMs = snapshot.rttMs,
                    jitterMs = snapshot.jitterMs,
                    packetLossPercent = snapshot.packetLossPercent,
                    decodeLatencyMs = metrics.decodeLatencyMs,
                    renderLatencyMs = metrics.renderLatencyMs,
                    renderedFps = metrics.fps.toDouble(),
                    receivedFps = metrics.receivedFps.toDouble(),
                )
            )
            sendPing()
        }.onFailure { recordError("TELEMETRY_SEND_FAILED", it.message ?: "telemetry send failed") }
    }

    private fun updateRttFromTelemetryEcho(message: ControlMessage) {
        val sentUs = message.timestampUs ?: return
        val measuredMs = ((System.nanoTime() / 1_000L) - sentUs).coerceAtLeast(0L) / 1_000L
        Log.d("BeamLinkTelemetry", "echo received sentUs=$sentUs measured=${measuredMs}ms")
        recordRoundTrip(measuredMs)
    }

    /**
     * Records one round-trip measurement and publishes it immediately.
     *
     * The echoed telemetry report and the PING/PONG exchange each produce one
     * every second. They used to be measured into separate fields, and the
     * telemetry one was never read by anything — so when pongs went missing
     * the reading went blank even though the echo was still timing the link
     * fine. Either source alone now keeps the display live.
     *
     * Jitter is smoothed the way RTP does it, J += (|D| - J)/16; the raw gap
     * between two consecutive round trips swings far too hard to read.
     */
    private fun recordRoundTrip(measuredMs: Long) {
        val jitterMs = synchronized(videoReceiveLock) {
            val previous = lastRoundTripMs
            lastRoundTripMs = measuredMs
            if (previous != null) {
                val deviation = abs(measuredMs - previous).toDouble()
                val smoothed = smoothedJitterMs?.let { it + (deviation - it) / 16.0 } ?: deviation
                smoothedJitterMs = smoothed
                lastJitterMs = smoothed.roundToLong()
            }
            lastJitterMs
        }
        metricsCollector.updateNetworkMetrics(
            rttMs = measuredMs,
            jitterMs = jitterMs,
            packetLossPercent = metricsCollector.snapshot().packetLossPercent,
        )
    }

    private fun sendPing() {
        if (nativeHandle == 0L || state != TransportState.CONNECTED) return
        val timestampUs = System.nanoTime() / 1_000L
        val seq = pingSequence++
        synchronized(videoReceiveLock) {
            pendingPings[seq] = timestampUs
            while (pendingPings.size > 8) {
                pendingPings.remove(pendingPings.keys.first())
            }
        }
        runCatching {
            sendControlMessage(
                ControlMessage(
                    type = ControlMessageType.PING,
                    timestampUs = timestampUs,
                    sequence = seq,
                )
            )
            Log.d("BeamLinkPing", "ping sent seq=$seq ts=$timestampUs")
        }.onFailure { recordError("PING_SEND_FAILED", it.message ?: "ping send failed") }
    }

    private fun handlePong(message: ControlMessage) {
        val seq = message.sequence ?: return
        val sentUs = synchronized(videoReceiveLock) { pendingPings.remove(seq) }
        if (sentUs == null) {
            Log.w("BeamLinkPing", "pong received seq=$seq but not found in pendingPings (size=${pendingPings.size})")
            return
        }
        val measuredMs = ((System.nanoTime() / 1_000L) - sentUs).coerceAtLeast(0L) / 1_000L
        lastPongAtMs = android.os.SystemClock.elapsedRealtime()
        recordRoundTrip(measuredMs)
        Log.d("BeamLinkPing", "pong received seq=$seq rtt=${measuredMs}ms")
    }

    private data class TelemetrySnapshot(
        val lastCompleteFrameId: Long?,
        val completeQueueDepth: Int,
        val inflightFrameCount: Int,
        val droppedIncompleteCount: Long,
        val rttMs: Long?,
        val jitterMs: Long?,
        val packetLossPercent: Double,
    )

    private fun checkConnected() {
        check(state == TransportState.CONNECTED && nativeHandle != 0L) { "transport is not connected" }
    }

    private fun recordError(code: String, message: String) = synchronized(videoReceiveLock) {
        lastErrorCode = code
        lastErrorMessage = message
        android.util.Log.w("BeamLinkClient", "recordError $code: $message")
    }

    private external fun nativeConnect(host: String, port: Int, fingerprint: String): Long
    private external fun nativeConnectErrorReason(): String
    private external fun nativeSendControl(handle: Long, payload: ByteArray): Int
    private external fun nativeSendDatagram(handle: Long, payload: ByteArray): Int
    private external fun nativeShutdownGraceful(handle: Long)
    private external fun nativeOpenFileStream(handle: Long): Int
    private external fun nativeSendChannelTag(handle: Long, tag: Byte): Int
    private external fun nativeSendFileChunk(handle: Long, payload: ByteArray): Int
    private external fun nativePendingFileSends(handle: Long): Int
    private external fun nativeFileBytesSent(handle: Long): Long
    private external fun nativeResetFileBytesSent(handle: Long)
    private external fun nativeDisconnect(handle: Long)

    companion object {
        /** [ifLive] 가 핸들이 이미 바뀌어 네이티브를 부르지 않았음을 알리는 값(네이티브 결과 코드와 겹치지 않는다). */
        private const val NOT_LIVE = Int.MIN_VALUE

        /** Per-datagram logs fire thousands of times per second; keep the
         * string interpolation out of release builds. */
        private val HOT_PATH_LOGS = com.getbeamlink.BuildConfig.DEBUG
        private const val MAX_TRACKED_FRAMES = 64
        /** How long to wait before retrying a chunk msquic refused. */
        private const val SEND_RETRY_DELAY_MS = 2L
        /** Chunks msquic may hold before the reader waits — 256 × 256 KiB = 64 MiB.
         *  Far beyond any bandwidth-delay product here, so a healthy link never
         *  blocks on it, while a stalled one cannot queue the whole file. */
        private const val MAX_PENDING_FILE_SENDS = 256
        /** Give up if the send queue has not drained in this long. */
        private const val UPLOAD_STALL_TIMEOUT_MS = 30_000
        /** How long to wait for the host's confirmation before giving up on it.
         *  Generous because the host still has to flush a large file to disk
         *  after the last chunk lands — a 384 MB upload was being marked failed
         *  seconds before its confirmation arrived. */
        private const val UPLOAD_CONFIRM_GRACE_MS = 60_000L
        private const val KEYFRAME_REQUEST_INTERVAL_US = 1_000_000L
        /** A connected link with no inbound control frame (pong / telemetry
         *  echo) for this long is declared dead by the client instead of
         *  waiting for msquic's own CONNECTION_IDLE (~17s observed). Pongs
         *  arrive every second, so healthy links never approach this; gaps
         *  shorter than this that heal on their own keep the connection. */
        private const val LINK_STALL_TIMEOUT_MS = 8_000L
        // 넉넉한 버퍼로 네트워크 지터/버스트를 흡수해 끊김을 줄인다. 디코딩·재생 순서를
        // 보장하려 단일 스레드로 돌리되, 큐가 가득 찬 경우엔 가장 오래된 패킷을 버려
        // 최신 오디오가 우선 재생되도록 한다(실시간 오디오는 지연된 과거보다 현재가 중요).
        // QUIC datagram은 unordered라 같은 세대의 AAC 프레임이 뒤바뀌어 도착할 수 있다.
        // 이 정도 window 안의 과거 프레임은 허용해 순서 꼬임으로 인한 glitch를 줄인다.
        private const val AUDIO_REORDER_WINDOW = 32L
        private const val MAX_AUDIO_QUEUE_SIZE = 128
        private fun newAudioExecutor(): ThreadPoolExecutor = ThreadPoolExecutor(
            1,
            1,
            0L,
            TimeUnit.MILLISECONDS,
            ArrayBlockingQueue(MAX_AUDIO_QUEUE_SIZE),
            { runnable -> Thread(runnable, "beamlink-audio").apply { isDaemon = true } },
            ThreadPoolExecutor.DiscardOldestPolicy(),
        )
        val nativeLibraryError: Throwable? = runCatching { System.loadLibrary("beamlink_msquic") }.exceptionOrNull()
    }
}
