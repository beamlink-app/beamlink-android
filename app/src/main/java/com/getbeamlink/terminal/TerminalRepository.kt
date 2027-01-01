package com.getbeamlink.terminal

import android.os.Handler
import android.os.Looper
import com.getbeamlink.protocol.ControlMessage
import com.getbeamlink.protocol.ControlMessageType
import com.getbeamlink.protocol.TerminalFrameKind
import com.getbeamlink.protocol.TerminalStreamFrame
import com.getbeamlink.transport.MsQuicClient
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import kotlin.coroutines.resume

/**
 * Client-side mirror of the Mac terminal runtime.
 *
 * - commands: `TERMINAL_REQUEST` correlated by requestID → suspend results
 * - events/responses: routed from the control message stream
 * - frames: `TerminalStreamFrame`s from the 0x03 stream feed per-terminal
 *   `TerminalSession` engines on the main thread (guide §14: the Host owns
 *   canonical state; this is a renderer).
 *
 * The transport binding lives as long as a session: [attach] on connect,
 * [detach] on disconnect. Detaching does not kill anything host-side
 * (guide §37) — engines keep their parsed screens across re-attach.
 */
class TerminalRepository(
    private val notifications: TerminalNotifications? = null,
) {
    companion object {
        private const val REQUEST_TIMEOUT_MS = 30_000L
        const val DEFAULT_TRANSCRIPT_ROWS = 8_000

        /** Tries per lost-frame report; a later frame starts another round. */
        private const val SNAPSHOT_ATTEMPTS = 3
        private const val SNAPSHOT_RETRY_MS = 1_000L
        private const val SNAPSHOT_TIMEOUT_MS = 8_000L
        private const val STREAM_RECOVERY_INTERVAL_MS = 5_000L

        /** Parse backlog above which deltas are skipped in favour of a fresh snapshot. */
        private const val MAX_QUEUED_FRAME_BYTES = 4L * 1024 * 1024

        /** Largest batch of queued keystrokes sent as one terminal.input. */
        private const val MAX_INPUT_BATCH_BYTES = 16 * 1024

        /** List retry gaps until the list is final: 0.6s, 1.2s, … then every 3s. */
        private const val LIST_RETRY_STEP_MS = 600L
        private const val LIST_RETRY_MAX_MS = 3_000L
    }

    /** Wire side, decoupled for testability. */
    fun interface CommandSender {
        fun send(message: ControlMessage)
    }

    data class HubState(
        val attached: Boolean = false,
        val ready: Boolean = false,
        val runtimeInfo: JSONObject? = null,
        val terminals: List<TerminalInfo> = emptyList(),
        val selectedTerminalId: String? = null,
        val lastError: String? = null,
        val loading: Boolean = false,
        /** Changes on every attach/detach so visible sessions reattach only to a live transport. */
        val transportEpoch: Long = 0,
        /** Advances once the Host runtime background restore has settled, even when it restored zero sessions. */
        val restoreEpoch: Long = 0,
        /** Projects / worktrees / session folders published by the Mac workspace. */
        val workspaceMeta: WorkspaceMeta = WorkspaceMeta.EMPTY,
        /** Certificate fingerprint of the Mac behind the current (or last) transport. */
        val hostFingerprint: String? = null,
        /** [transportEpoch] of the last successful terminal.list: equal means [terminals] is this connection's. */
        val listedEpoch: Long = -1,
        /** `restoring` of the last terminal.list on this connection; null when the runtime does not send it. */
        val listRestoring: Boolean? = null,
        /** [transportEpoch] whose [workspaceMeta] answer arrived: equal means the projects are this connection's. */
        val metaEpoch: Long = -1,
        /** Subagents by terminal id, as of the last answer. */
        val subagents: Map<String, List<Subagent>> = emptyMap(),
        /** False once this connection's Mac app said it does not know the question ([refreshSubagents]). */
        val tellsSubagents: Boolean = true,
    ) {
        /**
         * The list holds every session the Mac will bring back: the Host said it is not
         * restoring anymore. An older runtime without the flag falls back to the restore
         * event or a non-empty list.
         */
        val restoreSettled: Boolean
            get() = when (listRestoring) {
                true -> false
                false -> true
                null -> restoreEpoch > 0 || terminals.isNotEmpty()
            }
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val pending = ConcurrentHashMap<UUID, kotlinx.coroutines.CancellableContinuation<JSONObject>>()
    /** Engines survive transport drops; keyed by host terminal id. */
    private val engines = ConcurrentHashMap<String, TerminalEngineHost>()

    /**
     * PTY input goes out **in typing order**, one request at a time.
     *
     * 변경 전 정책 - `writeByteToHost`가 바이트 블록마다 `scope.launch { ... }`를
     * 띄웠다. 각 코루틴은 자기 `terminal.input`을 혼자 기다리니, 연속 입력(한글
     * 조합 버스트, 빠른 타이핑)에서 Host 직렬 큐에 도착하는 순서가 스케줄링에
     * 맡겨졌다 → PTY에 도달하는 문자 순서가 뒤섞였다. "한글이 이상한 문자로
     * 간헐적으로 들어간다"가 이 증상이다.
     * 변경 후 정책 - 무제한 채널에 작업을 넣고 단일 컨슈머가 순서대로 실행한다.
     * 채널 자체가 FIFO 보장이라 락/경합보다 명세가 명확하다.
     * 이유 - 입력 순서 보장은 터미널의 최소 요건이다. 한 번에 하나만 in-flight.
     * 영향 범위 - terminal.input 전체(소프트키보드, 키 슬롯, 조그 패드). 지연은
     * 라운드트립 직렬화분만 늘고 순서는 확정된다. 응답 대기 실패는
     * sendInputBytes가 계속 보고(onInputRejected) 삼키지 않는다.
     *
     * 변경 전 정책(2) - 글자 하나가 요청 하나였다. 키보드가 단어를 한 번에 넘겨도 글자마다
     *   왕복을 기다렸으니, 왕복 80ms 링크에서 40자 메시지의 엔터는 3초 넘게 늦게 도착했다.
     * 변경 후 정책(2) - 앞 요청을 기다리는 동안 쌓인 같은 터미널·같은 연결의 입력을 한 요청으로
     *   묶어 보낸다(최대 16 KiB). 첫 글자는 기다리지 않고 바로 나간다.
     * 변경 이유(2) - 사용자 보고: 엔터를 치면 연결이 멈춘 것 같고 갱신이 느리다.
     * 영향 범위(2) - 입력의 요청 개수만. 순서와 바이트는 그대로고, 거절되면 묶음 전체를 그
     *   터미널로 다시 보낸다.
     */
    private class PendingInput(val terminalId: String, val bytes: ByteArray, val epoch: Long)

    private val inputQueue = Channel<PendingInput>(Channel.UNLIMITED)

    private val _state = MutableStateFlow(HubState())
    val state: StateFlow<HubState> = _state.asStateFlow()
    /** Invalidates queued input when a Host restart replaces the QUIC transport. */
    private val transportEpoch = AtomicLong(0)

    @Volatile
    private var sender: CommandSender? = null
    /** The authenticated transport already owns the 0x02 FILE_* stream. */
    @Volatile
    private var fileTransferClient: MsQuicClient? = null

    /**
     * Reports an input the host refused.
     *
     * 변경 전 정책 - 터미널 화면의 모든 PTY 입력은 fire-and-forget 코루틴 안에서
     * `runCatching { ... }`으로 끝나서, host가 거절해도(예: 새 Host의
     * CONTROLLER_STALE 게이트) 키가 그냥 죽었다. 로그도 UI도 없었다.
     * 변경 후 정책 - 거절 사유를 로그에 남기고 이 콜백으로 알린다. 화면은 그걸
     * "컨트롤러 해제됨"으로 보여주고 한 번 takeover 재attach를 시도한다.
     * 이유 - 조용히 실패하는 입력은 디버그가 불가능한 버그와 같다. 에러는 드러낸다.
     * 영향 범위 - terminal.input 경로 전체(소프트키보드 타이핑, 키 배드, 조그
     * 패드). 성공 경로 성능 변화 없음(실패 시에만 동작).
     *
     * [droppedBytes]는 거절로 유실된 원본 바이트다. 수정키(Ctrl/Alt/Shift)는
     * 큐잉 시점에 이미 인코딩돼 있으므로, 회복 attach가 끝난 뒤 이 바이트를
     * 그대로 재전송하면 진입·재건 창에 타이핑한 특수키도 살아난다.
     *
     * 변경 전 정책(2) - 콜백에 터미널 id가 없어 화면이 자기 터미널로 재전송했다.
     * 변경 후 정책(2) - [terminalId]는 그 입력을 친 터미널이다. 재전송은 이 터미널로만 한다.
     * 변경 이유(2) - A에서 친 직후 B 탭으로 넘어가면 A의 승인용 `y`가 B의 에이전트로 갈 수
     * 있었다.
     * 영향 범위(2) - 입력 거절 회복 경로만. 정상 입력은 그대로다.
     */
    @Volatile
    var onInputRejected: ((terminalId: String, code: String, message: String, droppedBytes: ByteArray) -> Unit)? = null

    /** Notified for every chunk that actually leaves the device — the place
     * where an armed CTRL/ALT/SHIFT has been spent. */
    @Volatile
    var onInputConsumed: (() -> Unit)? = null

    /** A terminal's control link closed on the Mac, and not because another client took it. */
    @Volatile
    var onControllerLost: ((terminalId: String) -> Unit)? = null

    /** Terminals with a snapshot request running; one at a time per terminal. */
    private val snapshotRequests = ConcurrentHashMap.newKeySet<String>()
    private var lastStreamRecoveryAt = Long.MIN_VALUE / 2

    init {
        scope.launch {
            var carried: PendingInput? = null
            while (true) {
                val first = carried ?: inputQueue.receiveCatching().getOrNull() ?: break
                carried = null
                val batch = java.io.ByteArrayOutputStream(first.bytes.size).apply { write(first.bytes) }
                while (batch.size() < MAX_INPUT_BATCH_BYTES) {
                    val next = inputQueue.tryReceive().getOrNull() ?: break
                    if (next.terminalId != first.terminalId || next.epoch != first.epoch) {
                        carried = next
                        break
                    }
                    batch.write(next.bytes)
                }
                runCatching { sendInputBytes(first.terminalId, batch.toByteArray(), first.epoch) }
            }
        }
    }

    /*
     * 변경 전 정책 - reconnect마다 Android가 비동기 terminal.release_all을 따로
     * 보냈다. Host도 같은 정리를 수행하므로 attach 뒤 늦게 도착한 release_all이
     * 새 controller를 다시 해제할 수 있었고, 기존 input queue도 죽은 sender를 향했다.
     * 변경 후 정책 - controller ghost 정리는 Host connection generation만 담당한다.
     * Android는 attach/detach마다 epoch를 바꿔 visible session의 attach를 재실행하고
     * 이전 transport에서 남은 input을 조용히 폐기한다.
     * 변경 이유 - Host 재시작 뒤 첫 연결에서 `terminal transport not attached`와
     * `NO_CONTROLLER`가 섞이는 transport/controller ordering race를 제거하기 위해서다.
     * 영향 범위 - reconnect/Host restart의 terminal binding과 queued input만. 정상
     * 연결의 command wire format, PTY ordering, file transfer는 변경되지 않는다.
     *
     * 알림 탭으로 세션 열기
     * 변경 전 정책 - 어느 Mac에 붙었는지 기록하지 않아, 알림도 세션 id만 실었다.
     * 변경 후 정책 - attach 때 Mac 인증서 fingerprint를 [HubState.hostFingerprint]에 둔다.
     * 알림은 이 값을 실어 탭하면 그 Mac으로 다시 연결하고, 화면은 이 값이 맞을 때만 세션을 연다.
     * 변경 이유 - Mac을 여러 대 페어링하면 세션 id(w5 등)만으로는 어느 Mac의 세션인지 모른다.
     * 영향 범위 - 알림과 알림 탭 처리만. fingerprint 없이 attach하면(테스트 등) null이다.
     */
    fun attach(sender: CommandSender, client: MsQuicClient? = null, hostFingerprint: String? = null) {
        this.sender = sender
        fileTransferClient = client
        val epoch = transportEpoch.incrementAndGet()
        // 옛 연결에 걸려 있던 요청은 여기서 끝낸다 — 그 늦은 응답(복원 중 빈 목록 등)이 새 연결의 상태를 덮지 않게.
        val stale = JSONObject()
            .put("ok", false)
            .put("error", JSONObject().put("code", "DISCONNECTED").put("message", "connection replaced"))
        pending.values.forEach { continuation -> runCatching { continuation.resume(stale) } }
        pending.clear()
        /*
         * 다른 Mac 으로 바뀐 연결 ("터미널이 다른 머신 것이 뜬다")
         *
         * 변경 전 정책 - attach 는 hostFingerprint 만 바꾸고 terminals·엔진을 그대로 두었다. Mac 을 바꾸면
         *   새 목록이 오기 전까지 이전 Mac 의 세션이 보였고, 같은 세션 id(w5 등)는 이전 Mac 의 제목·경로·
         *   화면 엔진을 물려받았다.
         * 변경 후 정책 - 이전과 다른 Mac 이 붙으면 세션 목록·프로젝트 정보·엔진을 비우고 새 목록을 기다린다.
         *   같은 Mac 재연결은 지금처럼 유지한다(복귀 시 화면이 비지 않게).
         * 변경 이유 - 세션 id 는 Mac 마다 따로 매기므로 다른 Mac 의 상태와 섞이면 안 된다.
         * 영향 범위 - Mac 전환 attach 만. fingerprint 를 모르는 attach(시험 등)는 그대로.
         */
        val previousHost = _state.value.hostFingerprint
        val otherMac = hostFingerprint != null && previousHost != null &&
            !previousHost.equals(hostFingerprint, ignoreCase = true)
        if (otherMac) {
            engines.values.forEach { engine -> runCatching { engine.close() } }
            engines.clear()
            android.util.Log.i("BeamLinkTerminal", "attach to another Mac: cleared sessions")
        }
        _state.update {
            it.copy(
                terminals = if (otherMac) emptyList() else it.terminals,
                workspaceMeta = if (otherMac) WorkspaceMeta.EMPTY else it.workspaceMeta,
                selectedTerminalId = if (otherMac) null else it.selectedTerminalId,
                listedEpoch = if (otherMac) -1 else it.listedEpoch,
                subagents = if (otherMac) emptyMap() else it.subagents,
                // The app may have been updated since the last connection.
                tellsSubagents = true,
                attached = true,
                ready = false,
                // Whatever failed on the last connection is not this connection's error.
                lastError = null,
                transportEpoch = epoch,
                restoreEpoch = 0,
                listRestoring = null,
                hostFingerprint = hostFingerprint,
            )
        }
        android.util.Log.i("BeamLinkTerminal", "transport attached epoch=$epoch")
        if (hostFingerprint != null) onAttached?.invoke(hostFingerprint)
    }

    /** The app's screen is hidden: drop every terminal's decoded pictures (main thread). */
    fun releaseDecodedImages() {
        engines.values.forEach { it.releaseDecodedImages() }
    }

    /** Called with the Mac's fingerprint each time a transport attaches (push registration). */
    @Volatile
    var onAttached: ((hostFingerprint: String) -> Unit)? = null

    /*
     * 다른 Mac 으로 연결을 시작할 때 미리 비우기 (사용자 보고 2026-12-07 "터미널 연결 후 다른 머신에 들어가도
     *   이전 연결의 터미널 리스트가 보인다")
     *
     * 변경 전 정책 - 목록은 새 Mac 연결이 성공해 attach 될 때만 비웠다. 허브는 연결을 기다리지 않고 바로
     *   열리므로 연결 중(그리고 실패하면 계속) 이전 Mac 의 목록이 보였고, 이전 연결이 붙어 있어 그 Mac 의
     *   이벤트가 목록을 다시 채우기도 했다.
     * 변경 후 정책 - [hostFingerprint] 가 지금 Mac 과 다르면 연결을 시작하는 순간 이전 연결을 터미널에서 떼고
     *   목록·프로젝트 정보·엔진을 비운 뒤 대상 Mac 을 기록한다. 같은 Mac 이면 아무것도 하지 않는다.
     * 변경 이유 - 허브에는 지금 고른 Mac 의 세션만 보여야 한다.
     * 영향 범위 - 다른 Mac 으로 가는 연결 시작 시점의 허브 상태만. 같은 Mac 재연결·명령 형식은 그대로.
     */
    fun prepareFor(hostFingerprint: String) {
        val current = _state.value.hostFingerprint
        if (current == null || current.equals(hostFingerprint, ignoreCase = true)) return
        sender = null
        fileTransferClient = null
        val epoch = transportEpoch.incrementAndGet()
        val error = JSONObject()
            .put("ok", false)
            .put("error", JSONObject().put("code", "DISCONNECTED").put("message", "switched to another Mac"))
        pending.values.forEach { continuation -> runCatching { continuation.resume(error) } }
        pending.clear()
        engines.values.forEach { engine -> runCatching { engine.close() } }
        engines.clear()
        _state.update {
            it.copy(
                attached = false,
                ready = false,
                terminals = emptyList(),
                workspaceMeta = WorkspaceMeta.EMPTY,
                subagents = emptyMap(),
                selectedTerminalId = null,
                listedEpoch = -1,
                lastError = null,
                loading = false,
                transportEpoch = epoch,
                restoreEpoch = 0,
                listRestoring = null,
                hostFingerprint = hostFingerprint,
            )
        }
        android.util.Log.i("BeamLinkTerminal", "switching to another Mac: cleared sessions epoch=$epoch")
    }

    /**
     * Starts from what another connection to the same Mac last knew, so its sessions do not vanish while this one
     * connects. Only for a repository that has nothing of its own; the next list replaces it.
     */
    fun seed(known: HubState) {
        val mac = known.hostFingerprint ?: return
        _state.update {
            val empty = !it.attached && it.terminals.isEmpty()
            val sameMac = it.hostFingerprint == null || it.hostFingerprint.equals(mac, ignoreCase = true)
            if (!empty || !sameMac) return@update it
            it.copy(hostFingerprint = mac, terminals = known.terminals, workspaceMeta = known.workspaceMeta, subagents = known.subagents)
        }
    }

    fun detach() {
        sender = null
        fileTransferClient = null
        val epoch = transportEpoch.incrementAndGet()
        val error = JSONObject()
            .put("ok", false)
            .put("error", JSONObject().put("code", "DISCONNECTED").put("message", "connection closed"))
        pending.values.forEach { continuation -> runCatching { continuation.resume(error) } }
        pending.clear()
        _state.update { it.copy(attached = false, ready = false, transportEpoch = epoch, restoreEpoch = 0, listRestoring = null) }
        android.util.Log.i("BeamLinkTerminal", "transport detached epoch=$epoch")
    }

    /**
     * Detaches only while [client] still owns the transport. An old connection's
     * teardown can finish after a newer one attached; that one must keep its sender.
     */
    fun detachIfAttachedTo(client: MsQuicClient) {
        if (fileTransferClient === client) {
            detach()
        } else {
            android.util.Log.i("BeamLinkTerminal", "kept the newer transport after an old connection closed")
        }
    }

    // MARK: - inbound routing (called from the transport thread)

    /*
     * 변경 전 정책 - 응답을 메인 스레드에 post해서 이어 줬다. 메인 스레드가 프레임을 파싱하거나
     *   화면을 그리는 동안 응답이 그 뒤에 줄을 섰고, 입력 큐는 응답을 받아야 다음 입력을 보내니
     *   출력이 많을수록 타이핑이 밀렸다.
     * 변경 후 정책 - 받은 스레드에서 바로 이어 준다. 기다리던 코루틴은 자기 dispatcher에서
     *   다시 실행되므로, 메인에서 기다리던 쪽은 그대로 메인에서 실행된다.
     * 변경 이유 - 입력 응답이 화면 갱신량에 묶이지 않게 한다.
     * 영향 범위 - TERMINAL_RESPONSE와 연결 종료 시의 응답 전달만. 이벤트는 지금처럼 메인에서
     *   처리한다. 응답이 앞선 프레임보다 먼저 처리될 수 있지만 그 순서에 기대는 곳은 없다.
     */
    fun onControlMessage(message: ControlMessage) {
        when (message.type) {
            ControlMessageType.TERMINAL_RESPONSE -> {
                val requestId = message.requestId ?: return
                val payload = message.terminalPayload ?: return
                val json = runCatching { JSONObject(payload) }.getOrNull() ?: return
                pending.remove(requestId)?.let { continuation -> runCatching { continuation.resume(json) } }
            }
            ControlMessageType.TERMINAL_EVENT -> {
                val payload = message.terminalPayload ?: return
                val json = runCatching { JSONObject(payload) }.getOrNull() ?: return
                mainHandler.post { applyEvent(json) }
            }
            else -> Unit
        }
    }

    /*
     * 변경 전 정책 - 프레임의 seq와 kind를 보지 않고 받은 대로 화면에 넣었다. 중간 프레임을 잃으면
     *   화면이 깨진 채 남았고, 파싱이 밀려도 메인 스레드 큐가 한없이 늘었다.
     * 변경 후 정책 - seq가 이어지지 않으면 terminal.resync로 snapshot을 받는다. 파싱 대기가 4 MiB를
     *   넘으면 delta를 건너뛰고 같은 방법으로 복구한다. snapshot은 건너뛰지 않는다.
     * 변경 이유 - Mac은 혼잡하거나 스트림을 다시 열 때 프레임을 버린다. 버린 사실을 알 수 있는
     *   쪽이 폰이고, 복구 수단은 snapshot뿐이다.
     * 영향 범위 - 프레임 수신 경로 전체. 프레임이 이어지는 평상시에는 숫자 비교만 늘어난다.
     */
    fun onTerminalFrame(frame: TerminalStreamFrame) {
        val engine = engines[frame.terminalId] ?: return
        val isSnapshot = frame.kind == TerminalFrameKind.SNAPSHOT
        /*
         * 변경 전 정책 - 한 번 연 터미널의 엔진은 화면을 떠나도 남아, 그 터미널의 프레임을 계속
         *   메인 스레드에서 파싱했다. 연 터미널이 늘수록 보고 있는 화면의 갱신과 입력 응답이 밀렸다.
         * 변경 후 정책 - 화면에 붙지 않은 엔진은 delta를 파싱하지 않고 놓쳤다고만 표시한다. 다시
         *   들어가면 attach 뒤에 새 화면을 받는다(refreshIfStale).
         * 변경 이유 - 사용자 보고: 오래 쓸수록 갱신이 느려진다.
         * 영향 범위 - 보이지 않는 터미널의 delta만. snapshot은 파싱하고, 탭 넘김 미리보기는
         *   마지막으로 받은 화면을 보여 준다.
         */
        if (!isSnapshot && engine.view == null) {
            engine.frames.markMissing()
            return
        }
        if (!isSnapshot && engine.queuedFrameBytes.get() > MAX_QUEUED_FRAME_BYTES) {
            engine.frames.markMissing()
            requestSnapshot(frame.terminalId)
            return
        }
        if (engine.frames.note(frame.seq, isSnapshot)) requestSnapshot(frame.terminalId)
        val size = frame.payload.size.toLong()
        engine.queuedFrameBytes.addAndGet(size)
        mainHandler.post {
            engine.queuedFrameBytes.addAndGet(-size)
            engine.feed(frame.payload, frame.kind)
            engine.view?.invalidate()
        }
    }

    /** Called once a terminal's screen is showing again: fetch a fresh screen if frames were skipped. */
    fun refreshIfStale(terminalId: String) {
        if (engines[terminalId]?.frames?.needsSnapshot == true) requestSnapshot(terminalId)
    }

    /**
     * Asks for a full screen until one arrives, a few times at most. A round that gives up
     * leaves the terminal marked, so its next frame starts another one.
     */
    private fun requestSnapshot(terminalId: String) {
        if (!snapshotRequests.add(terminalId)) return
        android.util.Log.i("BeamLinkTerminal", "frames lost for $terminalId, requesting a snapshot")
        scope.launch {
            try {
                repeat(SNAPSHOT_ATTEMPTS) {
                    if (engines[terminalId]?.frames?.needsSnapshot != true || sender == null) return@launch
                    runCatching {
                        command("terminal.resync", JSONObject().put("terminalId", terminalId), SNAPSHOT_TIMEOUT_MS)
                    }.onFailure { error ->
                        if (error is CancellationException) throw error
                        android.util.Log.w("BeamLinkTerminal", "snapshot request failed for $terminalId: $error")
                    }
                    delay(SNAPSHOT_RETRY_MS)
                }
            } finally {
                snapshotRequests.remove(terminalId)
            }
        }
    }

    /**
     * The Mac could not open or reopen the frame stream, so frames may have stopped with
     * nothing arriving to show a gap. Asks for the stream again and for the visible screen.
     * Runs on the main thread (applyEvent).
     */
    private fun recoverFrameStream() {
        val now = android.os.SystemClock.elapsedRealtime()
        if (now - lastStreamRecoveryAt < STREAM_RECOVERY_INTERVAL_MS) return
        lastStreamRecoveryAt = now
        scope.launch {
            startFrameStream()
            engines.values.filter { it.view != null }.forEach { engine ->
                engine.frames.markMissing()
                requestSnapshot(engine.terminalId)
            }
        }
    }

    /*
     * 변경 전 정책 - Hub가 frame stream을 열기 전에는 Host가 runtime event를 drop했고,
     * Android도 runtime.ready 이후 background restore 완료를 목록 refresh와 연결하지
     * 않았다. cold start의 첫 terminal.list가 빈 성공이면 그대로 고정됐다.
     * 변경 후 정책 - runtime.ready와 terminals.restored를 control lifecycle event로
     * 받아 각각 refresh를 요청하고, restoreEpoch를 올려 Hub가 authoritative empty
     * list와 restore-in-progress empty list를 구분한다.
     * 변경 이유 - terminal list/context는 ANSI frame rendering과 독립이며 Host runtime
     * lazy spawn/restore가 끝난 뒤에만 최종 상태를 읽을 수 있다.
     * 영향 범위 - cold start/reconnect terminal Hub refresh만. frame parsing, PTY
     * input, normal terminal command response와 session persistence는 유지된다.
     */
    private fun applyEvent(json: JSONObject) {
        when (json.optString("type")) {
            "runtime.ready" -> {
                _state.update { it.copy(ready = true) }
                refreshQuietly()
            }
            "terminals.restored" -> {
                _state.update { it.copy(restoreEpoch = it.restoreEpoch + 1) }
                refreshQuietly()
            }
            "runtime.exited" -> {
                _state.update { it.copy(ready = false, lastError = "terminal runtime exited") }
            }
            "agent.status" -> applyAgentStatus(json)
            // 다른 기기(Mac 워크스페이스 등)가 만들거나 이름을 바꾼 세션, 다시 쓰기
            // 시작해 "재시작됨" 플래그가 꺼진 세션: 목록을 바로 다시 읽는다.
            "terminal.created", "terminal.updated" -> refreshQuietly()
            // Mac 워크스페이스의 프로젝트·워크트리·세션 소속이 바뀜(WorkspaceProjects.kt).
            "workspace.meta.updated" -> {
                val meta = WorkspaceMetaWire.parse(json.optJSONObject("meta"))
                _state.update { it.copy(workspaceMeta = meta, metaEpoch = it.transportEpoch) }
            }
            "terminal.closed" -> {
                val id = json.optString("terminalId")
                engines.remove(id)?.close()
                refreshQuietly()
            }
            /*
             * 변경 전 정책 - bridge.closed를 무시했다. control link가 닫히면 다음 입력이 거절될
             *   때까지 프레임 없이 화면이 멈춰 있었다.
             * 변경 후 정책 - control link가 닫히면 화면에 알려 다시 attach하게 한다. 다른 클라이언트가
             *   가져간 경우("taken over")는 빼앗아 오지 않는다.
             * 변경 이유 - 입력 없이 지켜보기만 하는 화면도 스스로 복구되어야 한다.
             * 영향 범위 - control link의 bridge.closed만. observe link는 그대로 무시한다.
             */
            "bridge.closed" -> {
                val takenOver = json.optString("reason").contains("taken over", ignoreCase = true)
                if (json.optString("link") == "control" && !takenOver) {
                    onControllerLost?.invoke(json.optString("terminalId"))
                }
            }
            // Frames were dropped: ask the host for a fresh snapshot (guide §13.2).
            "frame.overflow" -> {
                val id = json.optString("terminalId")
                engines[id]?.let { engine ->
                    engine.frames.markMissing()
                    // A terminal off screen gets its fresh screen when it is opened again.
                    if (engine.view != null) requestSnapshot(id)
                }
            }
            "terminal.bridge.error" -> recoverFrameStream()
        }
    }

    private fun applyAgentStatus(json: JSONObject) {
        val id = json.optString("terminalId")
        var previous: AgentStatus? = null
        var agentName: String? = json.optString("agent").takeIf { it.isNotEmpty() && it != "null" }
        val status = AgentStatus.fromWire(json.optString("status"))
        val terminals = _state.value.terminals.toMutableList()
        val index = terminals.indexOfFirst { it.id == id }
        if (index >= 0) {
            previous = terminals[index].status
            agentName = agentName ?: terminals[index].agent
            terminals[index] = terminals[index].copy(
                status = status,
                agent = agentName,
                // label(앱/사용자 이름)과 title(터미널 OSC 제목)을 분리해 받아
                // displayName이 실제 타이틀을 우선 보여줄 수 있게 한다.
                label = json.optString("label").takeIf { it.isNotEmpty() && it != "null" } ?: terminals[index].label,
                // Present (even JSON null = the user named this session) is the live value.
                title = if (json.has("title")) {
                    json.optString("title").takeIf { it.isNotEmpty() && it != "null" }
                } else {
                    terminals[index].title
                },
                cwd = json.optString("cwd").takeIf { it.isNotEmpty() && it != "null" } ?: terminals[index].cwd,
                process = json.optString("process").takeIf { it.isNotEmpty() && it != "null" } ?: terminals[index].process,
                // Present (even JSON null = program-owned scroll) is the live value;
                // absent means an older runtime that never sends it.
                scrolledUp = if (json.has("scrolledUp")) TerminalWire.scrolledUp(json) else terminals[index].scrolledUp,
            )
            // 이 세션 한 줄만 바꾼다 — 스냅샷 전체를 다시 쓰면 그사이 도착한 목록 갱신을 지운다.
            val updated = terminals[index]
            _state.update { st -> st.copy(terminals = st.terminals.map { if (it.id == id) updated else it }) }
        }
        // Notifications (guide §35): working -> blocked, working -> idle/done.
        if (previous == AgentStatus.WORKING && (status == AgentStatus.BLOCKED || status == AgentStatus.IDLE || status == AgentStatus.DONE)) {
            val info = terminals.getOrNull(index.coerceAtLeast(0))
            if (info != null) notifications?.onAgentTransition(info, status, _state.value.hostFingerprint)
        }
        // Answered, here or anywhere else: what it said before is done with.
        if (status == AgentStatus.WORKING && (previous == AgentStatus.BLOCKED || previous == AgentStatus.IDLE || previous == AgentStatus.DONE)) {
            _state.value.hostFingerprint?.let { notifications?.onWorkingAgain(id, it) }
        }
    }

    // MARK: - engines

    /** Create-or-get the parsed-screen engine for a terminal (survives drops). */
    fun engineFor(terminal: TerminalInfo): TerminalEngineHost =
        engines.getOrPut(terminal.id) {
            TerminalEngineHost(
                terminalId = terminal.id,
                initialCols = terminal.cols,
                initialRows = terminal.rows,
                transcriptRows = DEFAULT_TRANSCRIPT_ROWS,
                writeByteToHost = { bytes, offset, count ->
                    // Snapshot now: termux hands us a buffer it may reuse for the
                    // next code point, and the queue runs the copy later — without
                    // this copy a burst (Korean composition!) would send whatever
                    // the buffer held at drain time.
                    val snapshot = bytes.copyOfRange(offset, offset + count)
                    // Queue, never launch: the queue is the ordering guarantee.
                    // Bind this work to the current transport so a Host restart
                    // cannot drain old input into a fresh controller session.
                    val epoch = transportEpoch.get()
                    inputQueue.trySend(PendingInput(terminal.id, snapshot, epoch))
                    // #6: whatever left the phone spent the armed modifiers, so
                    // CTRL+X really means one Ctrl+X. The jog pad holds them until
                    // the gesture ends (ExtraKeyLatch.gestureHeld).
                    onInputConsumed?.invoke()
                    Unit
                },
            )
        }

    fun dropEngine(terminalId: String) {
        engines.remove(terminalId)?.close()
    }

    // MARK: - commands

    suspend fun request(type: String, payload: JSONObject): JSONObject {
        val sender = this.sender ?: throw IllegalStateException("terminal transport not attached")
        val requestId = UUID.randomUUID()
        val body = JSONObject(payload.toString()).apply {
            put("id", requestId.toString())
            put("type", type)
        }
        val message = ControlMessage(
            type = ControlMessageType.TERMINAL_REQUEST,
            requestId = requestId,
            terminalPayload = body.toString(),
        )
        return suspendCancellableCoroutine { continuation ->
            pending[requestId] = continuation
            // A timed-out or cancelled caller must not leave its entry behind.
            continuation.invokeOnCancellation { pending.remove(requestId) }
            runCatching { sender.send(message) }
                .onFailure {
                    pending.remove(requestId)
                    continuation.resume(JSONObject().put("ok", false).put(
                        "error", JSONObject().put("code", "SEND_FAILED").put("message", it.message ?: "transport error")
                    ))
                }
        }
    }

    /** Suspend request with timeout + ok/data unwrapping. Throws on error envelope. */
    class TerminalCommandException(val code: String, message: String) : Exception(message)

    suspend fun command(type: String, payload: JSONObject = JSONObject(), timeoutMs: Long = REQUEST_TIMEOUT_MS): JSONObject {
        val response = withTimeoutOrNull(timeoutMs) { request(type, payload) }
            ?: throw TerminalCommandException("TIMEOUT", "terminal command '$type' timed out")
        if (!TerminalWire.isOk(response)) {
            throw TerminalCommandException(TerminalWire.errorCode(response), TerminalWire.errorMessage(response))
        }
        return response.optJSONObject("data") ?: JSONObject()
    }

    private suspend fun sendInputBytes(terminalId: String, bytes: ByteArray, expectedEpoch: Long) {
        if (expectedEpoch != transportEpoch.get() || sender == null) {
            android.util.Log.d("BeamLinkTerminal", "dropping input for $terminalId while terminal transport is reconnecting")
            return
        }
        val encoded = java.util.Base64.getEncoder().encodeToString(bytes)
        try {
            command(
                "terminal.input",
                JSONObject()
                    .put("terminalId", terminalId)
                    .put("bytesB64", encoded),
            )
        } catch (error: TerminalCommandException) {
            if (expectedEpoch != transportEpoch.get() || sender == null) {
                android.util.Log.d("BeamLinkTerminal", "dropping stale rejected input for $terminalId")
                return
            }
            android.util.Log.w("BeamLinkTerminal", "input rejected for $terminalId: ${error.code} ${error.message}")
            onInputRejected?.invoke(terminalId, error.code, error.message ?: "", bytes)
        } catch (error: Exception) {
            if (expectedEpoch != transportEpoch.get() || sender == null) {
                android.util.Log.d("BeamLinkTerminal", "dropping stale failed input for $terminalId")
                return
            }
            android.util.Log.w("BeamLinkTerminal", "input failed for $terminalId: $error")
            onInputRejected?.invoke(terminalId, error.javaClass.simpleName, error.message ?: "", bytes)
        }
    }

    /**
     * 회복(재attach) 후 유실 입력을 재전송한다. 브리지 재건 창에 도착한
     * 특수키(Ctrl+C 등)를 살리는 유일한 경로라서 — 유실된 채로 두면 수정
     * 래치만 소모돼 "특수키만 죽는" 증상이 됐다. 전송이 이미 오래됐으면
     * 조용히 버린다([sendInputBytes]의 스테일 정책과 동일).
     *
     * 일반 입력과 같은 큐를 타므로, 회복 뒤에 친 입력을 앞지르거나 뒤섞이지 않는다.
     */
    fun replayInput(terminalId: String, bytes: ByteArray) {
        if (bytes.isEmpty()) return
        val epoch = transportEpoch.get()
        inputQueue.trySend(PendingInput(terminalId, bytes, epoch))
    }

    /** Surface a UI-side failure (create/attach) in the hub's error card. */
    fun markError(message: String) {
        _state.update { it.copy(lastError = message) }
    }

    /*
     * 변경 전 정책 - terminal.list가 old sender에서 SEND_FAILED로 끝나도 hub state에
     * 그대로 lastError를 기록했다. reconnect가 새 sender를 붙이는 짧은 사이에도
     * terminal 목록 상단에 transport error가 남았다.
     * 변경 후 정책 - refresh 시작 epoch와 현재 epoch/sender를 비교해 stale failure는
     * loading만 해제하고 UI error로 승격하지 않는다.
     * 변경 이유 - transport 교체는 사용자 command 실패가 아니라 reconnect lifecycle이며,
     * 새 attach의 list refresh가 정상 상태를 곧 다시 채운다.
     * 영향 범위 - reconnect 중 terminal.list 실패만. 실제 live Host의 list/runtime
     * error, retry policy, terminal data merge는 유지된다.
     */
    /*
     * 변경 전 정책 - list 응답의 `restoring`을 버렸고, 호출한 코루틴이 취소돼도
     *   `catch (Exception)`이 CancellationException을 삼켜 "TRANSPORT: ..." 오류로 기록했다.
     * 변경 후 정책 - `restoring`을 [HubState.listRestoring]에 남겨 허브가 복원 중인
     *   빈/부분 목록을 최종으로 보지 않게 한다. 취소는 loading만 풀고 그대로 다시 던진다.
     * 변경 이유 - 앱 재실행 시 허브 자동 refresh가 복원 중 목록이나 effect 재시작에
     *   걸려 일찍 멈추고, 목록이 당겨서 새로고침 전까지 비어 있었다.
     * 영향 범위 - terminal.list 결과 기록과 취소 처리만. 실제 command/transport 오류의
     *   lastError 기록, stale transport 판정, 목록 병합은 그대로다.
     */
    suspend fun refreshTerminals() {
        val expectedEpoch = transportEpoch.get()
        val startedAt = System.nanoTime()
        fun elapsedMs() = (System.nanoTime() - startedAt) / 1_000_000
        _state.update { it.copy(loading = true) }
        try {
            // Short timeout: a list against a live host answers in <1s; the
            // long 30s budget is for create/attach (runtime boot included).
            val data = command("terminal.list", timeoutMs = 8_000)
            /*
             * 허브 목록 빈 화면 재발 ("앱 다시 열면 목록이 비어 새로고침해야 보임")
             *
             * 변경 전 정책 - 성공 응답은 세대를 보지 않고 반영했고, 상태는 값을 읽어 복사한 뒤 다시 대입하는
             *   방식(읽고-쓰기 분리)이었다. 동시에 도는 목록 갱신·이벤트 처리 중 하나가 옛 스냅샷(빈 목록)을
             *   다시 써서 받은 목록을 지울 수 있었다.
             * 변경 후 정책 - 연결이 바뀐 뒤 도착한 응답은 버린다. 반영은 `_state.update` 안에서 최신 목록을
             *   기준으로 병합한다(저장소 전체가 원자적 갱신).
             * 변경 이유 - 콜드 스타트 직후 runtime.ready·terminals.restored·허브 재시도가 거의 동시에 목록을
             *   읽어 덮어쓰기 경쟁이 실제로 생기는 구간이다.
             * 영향 범위 - 허브 목록 상태 반영 순서만. 명령·와이어·병합 우선순위는 그대로.
             */
            if (expectedEpoch != transportEpoch.get()) {
                android.util.Log.i("BeamLinkTerminal", "list ignored: stale epoch=$expectedEpoch")
                _state.update { it.copy(loading = false) }
                return
            }
            val fresh = TerminalWire.parseTerminals(data)
            val restoring = TerminalWire.listRestoring(data)
            var mergedCount = 0
            _state.update { current ->
            val merged = fresh.map { info ->
                current.terminals.firstOrNull { it.id == info.id }?.let { previous ->
                    /*
                     * 변경 전 정책 - list 값을 무시하고 이전 상태(status/agent/
                     *   title/cwd/process)를 통째로 덮어썼다. 상태 이벤트를 못
                     *   받은 세션은 영영 '셸'로 남았다(부팅 직후 1회 이벤트를
                     *   늦게 붙은 폰은 못 받음).
                     * 변경 후 정책 - list가 실어 온 값을 우선하고, 비어 있을 때만
                     *   이전 값을 유지한다. 런타임이 list에 agent.status 마지막
                     *   값을 합쳐 주므로 첫 pull부터 실제 타이틀·경로가 온다.
                     * 영향 범위 - list 병합 우선순위만. 이벤트 갱신은 그대로.
                     */
                    info.copy(
                        status = if (info.status != AgentStatus.UNKNOWN) info.status else previous.status,
                        agent = info.agent ?: previous.agent,
                        title = info.title ?: previous.title,
                        cwd = info.cwd ?: previous.cwd,
                        process = info.process ?: previous.process,
                        // scrolledUp is not merged: the runtime lists it only when it
                        // knows (true/false), so a missing value means unknown now.
                    )
                } ?: info
            }
            mergedCount = merged.size
            current.copy(
                terminals = merged,
                loading = false,
                lastError = null,
                listedEpoch = expectedEpoch,
                listRestoring = restoring,
            )
            }
            android.util.Log.i(
                "BeamLinkTerminal",
                "list ok n=$mergedCount restoring=$restoring epoch=$expectedEpoch ${elapsedMs()}ms",
            )
            refreshWorkspaceMeta(expectedEpoch)
        } catch (error: TerminalCommandException) {
            val staleTransport = expectedEpoch != transportEpoch.get() || sender == null
            android.util.Log.w(
                "BeamLinkTerminal",
                "list failed ${error.code} stale=$staleTransport epoch=$expectedEpoch ${elapsedMs()}ms: ${error.message}",
            )
            _state.update {
                if (staleTransport) it.copy(loading = false) else it.copy(loading = false, lastError = "${error.code}: ${error.message}")
            }
        } catch (error: CancellationException) {
            // The caller left (screen gone, effect restarted): not a transport failure.
            _state.update { it.copy(loading = false) }
            throw error
        } catch (error: Exception) {
            val staleTransport = expectedEpoch != transportEpoch.get() || sender == null
            _state.update {
                if (staleTransport) {
                    it.copy(loading = false)
                } else {
                    it.copy(loading = false, lastError = "TRANSPORT: ${error.message ?: "terminal request failed"}")
                }
            }
        }
    }

    /*
     * 프로젝트 정보 읽기 (workspace.meta.get)
     *
     * 변경 전 정책 - 실패(시간 초과·연결 교체)를 로그 없이 버렸다. 세션 목록은 이미 성공으로 남아 허브가 다시
     *   읽지 않았고, 당겨서 새로고침 전까지 프로젝트가 비어 있었다. 응답이 어느 연결의 것인지도 보지 않았다.
     * 변경 후 정책 - 이번 연결의 답을 받으면 [HubState.metaEpoch] 에 표시하고, 실패하면 로그를 남기고 표시하지
     *   않아 허브가 다시 읽는다. 명령을 모르는 옛 런타임(INVALID_REQUEST)은 받은 것으로 보고 평평한 목록을
     *   유지한다. 연결이 바뀐 뒤 온 답은 버리고, 취소는 그대로 던진다.
     * 변경 이유 - 세션 목록만 오고 프로젝트가 빠진 화면이 스스로 복구되게.
     * 영향 범위 - 허브의 프로젝트 정보 재시도만. 명령 형식과 정상일 때의 요청 수는 그대로.
     */
    private suspend fun refreshWorkspaceMeta(expectedEpoch: Long) {
        try {
            val data = command("workspace.meta.get", timeoutMs = 5_000)
            val meta = WorkspaceMetaWire.parse(data.optJSONObject("meta"))
            _state.update {
                if (it.transportEpoch == expectedEpoch) it.copy(workspaceMeta = meta, metaEpoch = expectedEpoch) else it
            }
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            val code = (error as? TerminalCommandException)?.code
            android.util.Log.w("BeamLinkTerminal", "workspace meta failed epoch=$expectedEpoch: ${code ?: error.javaClass.simpleName} ${error.message}")
            if (code == "INVALID_REQUEST") {
                _state.update { if (it.transportEpoch == expectedEpoch) it.copy(metaEpoch = expectedEpoch) else it }
            }
        }
    }

    /** Asks the Mac app which subagents its sessions have. Does nothing while no session could have any. */
    suspend fun refreshSubagents() {
        val before = state.value
        if (!before.attached || !before.tellsSubagents) return
        if (before.terminals.none { it.mayHaveSubagents }) {
            if (before.subagents.isNotEmpty()) _state.update { it.copy(subagents = emptyMap()) }
            return
        }
        try {
            val found = SubagentWire.parse(command(MachineOffer.REQUEST_TYPE, SubagentWire.request(), timeoutMs = 8_000))
            _state.update { if (it.transportEpoch == before.transportEpoch) it.copy(subagents = found) else it }
        } catch (error: TerminalCommandException) {
            // An older app; a host without the app; a host before app.call. Anything else may pass: ask again later.
            if (error.code in setOf("UNKNOWN_METHOD", "TOOL_UNAVAILABLE", "INVALID_REQUEST")) {
                _state.update { if (it.transportEpoch == before.transportEpoch) it.copy(tellsSubagents = false, subagents = emptyMap()) else it }
            }
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            android.util.Log.d("BeamLinkTerminal", "subagents skipped: ${error.message}")
        }
    }

    /** Reads the list until this connection's sessions and projects are all here, then returns. Also returns on a detach. */
    suspend fun loadUntilSettled() {
        var attempt = 0
        while (true) {
            attempt += 1
            refreshTerminals()
            val latest = state.value
            if (!latest.attached) break
            val listedThisConnection = latest.listedEpoch == latest.transportEpoch
            val projectsThisConnection = latest.metaEpoch == latest.transportEpoch
            if (latest.lastError == null && listedThisConnection && projectsThisConnection && latest.restoreSettled) break
            delay((LIST_RETRY_STEP_MS * attempt).coerceAtMost(LIST_RETRY_MAX_MS))
        }
    }

    /** This Mac's sessions are not needed anymore. Nothing may use the repository afterwards. */
    fun close() {
        detach()
        scope.cancel()
        // Engines belong to the main thread.
        mainHandler.post {
            engines.values.forEach { engine -> runCatching { engine.close() } }
            engines.clear()
        }
    }

    private fun refreshQuietly() {
        scope.launch { runCatching { refreshTerminals() } }
    }

    suspend fun createTerminal(cwd: String?, command: String?, label: String?, cols: Int, rows: Int): TerminalInfo? {
        val payload = JSONObject()
            .put("cols", cols)
            .put("rows", rows)
        cwd?.let { payload.put("cwd", it) }
        command?.let { payload.put("command", it) }
        label?.let { payload.put("label", it) }
        val data = this.command("terminal.create", payload)
        val info = TerminalWire.parseTerminal(data)
        if (info != null) {
            _state.update { st -> st.copy(terminals = st.terminals.filterNot { it.id == info.id } + info) }
        }
        refreshQuietly()
        return info
    }

    /**
     * 터미널 화면의 칸 픽셀 크기(너비, 높이). 화면이 grid 를 정할 때 바꾼다. attach·resize 가 함께 실어 Mac
     * 런타임이 kitty 그림 크기(PTY 픽셀 크기)를 폰 칸에 맞춘다. 모르면 null.
     */
    @Volatile
    var cellPixels: Pair<Int, Int>? = null

    private fun JSONObject.putCellPixels(): JSONObject {
        cellPixels?.takeIf { (w, h) -> w in 1..1000 && h in 1..1000 }?.let { (w, h) ->
            put("cellWidthPx", w)
            put("cellHeightPx", h)
        }
        return this
    }

    /*
     * 터미널 그림 지원 알림
     *
     * 변경 전 정책 - attach 는 크기·모드만 보냈고, Mac 런타임은 폰 프레임에 그림을 싣지 않았다.
     * 변경 후 정책 - attach 에 kittyGraphics=true 와 (알면) 칸 픽셀 크기를 싣는다. 새 런타임은 그 링크 프레임에
     *   kitty 그림 명령을 붙이고, 옛 런타임은 모르는 필드를 무시해 지금처럼 글자만 보낸다.
     * 변경 이유 - 폰 터미널에서도 그림을 보이게(2026-12-08).
     * 영향 범위 - 모든 attach. resync·release 는 런타임이 옛 링크의 지원 여부를 이어받는다.
     */
    suspend fun attach(terminalId: String, mode: String = "control", takeover: Boolean = false, cols: Int? = null, rows: Int? = null): JSONObject {
        val payload = JSONObject()
            .put("terminalId", terminalId)
            .put("mode", mode)
            .put("takeover", takeover)
            .put("kittyGraphics", true)
            .putCellPixels()
        cols?.let { payload.put("cols", it) }
        rows?.let { payload.put("rows", it) }
        return command("terminal.attach", payload)
    }

    suspend fun paste(terminalId: String, text: String, trailingEnter: Boolean) {
        command(
            "terminal.paste",
            JSONObject()
                .put("terminalId", terminalId)
                .put("text", text)
                .put("bracketed", true)
                .put("trailingEnter", trailingEnter),
        )
    }

    suspend fun resize(terminalId: String, cols: Int, rows: Int) {
        command(
            "terminal.resize",
            JSONObject().put("terminalId", terminalId).put("cols", cols).put("rows", rows).putCellPixels(),
        )
    }

    suspend fun scroll(terminalId: String, direction: String, lines: Int) {
        command(
            "terminal.scroll",
            JSONObject().put("terminalId", terminalId).put("direction", direction).put("lines", lines),
        )
    }

    /*
     * 변경 전 정책 - Android TerminalView가 rendered mirror의 alternate/mouse mode를
     * 보고 scrollback 또는 raw Page key를 직접 선택했다.
     * 변경 후 정책 - phone touch intent만 terminal.touch_scroll로 Host에 보내고,
     * Herdr가 live pane state에서 shell HostScroll 또는 TUI Page key를 결정한다.
     * 변경 이유 - TerminalAnsi mirror는 DECSET/SGR input mode를 항상 보존하지 않는다.
     * 영향 범위 - touch scroll command만. keyboard input, physical mouse와 explicit
     * terminal.scroll API는 변경되지 않는다.
     */
    suspend fun touchScroll(terminalId: String, direction: String, lines: Int) {
        command(
            "terminal.touch_scroll",
            JSONObject().put("terminalId", terminalId).put("direction", direction).put("lines", lines),
        )
    }

    /*
     * 변경 전 정책 - floating bottom button이 terminal.scroll down(500)을 직접
     * 보냈다. alternate TUI에서는 HostScroll down이 TUI PageDown과 다르므로 실제
     * 대화의 끝까지 이동하지 못했다.
     * 변경 후 정책 - terminal.touch_scroll_bottom을 보내 Host가 shell history와
     * TUI PageDown을 각각 안전한 방식으로 bottom까지 반복 처리한다.
     * 변경 이유 - Android mirror에는 alternate 위치/끝을 읽는 authoritative getter가
     * 없어서 일반 scroll down으로 두 종류의 pane을 동시에 처리할 수 없다.
     * 영향 범위 - Terminal Workspace floating bottom button만. drag scroll, explicit
     * terminal.scroll, physical mouse와 keyboard navigation은 유지된다.
     */
    suspend fun touchScrollToBottom(terminalId: String) {
        command("terminal.touch_scroll_bottom", JSONObject().put("terminalId", terminalId))
    }

    suspend fun release(terminalId: String) {
        command("terminal.release", JSONObject().put("terminalId", terminalId))
    }

    // releaseInBackground는 제거: 세션 퇴장 시 terminal.release를 background
    // dispatch로 보내던 방식은, 재진입의 terminal.attach와 컨트롤 스트림에서
    // 순서가 뒤바뀌어 재attach가 만든 새 컨트롤러를 release가 죽이는 경합을
    // 만들었다(첫 진입 정상/재진입 입력 불가). 이제 퇴장 시 release를 보내지
    // 않고, 진입은 takeover=true로 옛 컨트롤러를 교체하며, 새 연결은
    // release_all이 정리한다.

    suspend fun closeTerminal(terminalId: String) {
        command("terminal.close", JSONObject().put("terminalId", terminalId))
        engines.remove(terminalId)?.close()
        _state.update { st -> st.copy(terminals = st.terminals.filterNot { it.id == terminalId }) }
    }

    /**
     * Rename a terminal's user-facing label.
     *
     * 변경 전 정책 - label은 terminal.create 시점에만 정해져 이후에 바꿀 방법이
     * 없었다. 세션이 쌓이면 "w1/w2" 기본 라벨로 구별이 불가능했다.
     * 변경 후 정책 - host의 terminal.rename(herdr workspace.rename)을 호출하고,
     * 응답을 기다리는 동안 UI가 끊기지 않도록 로컬 상태 label을 즉시 반영한다.
     * herdr가 custom_name을 세션 스냅숏에 저장하므로 Mac 재시작 후 restore
     * 에서도 이름이 유지된다(smoke-terminal-restore.py가 그걸 검증한다).
     * 이유 - 세션 목록/제목/알림이 전부 label을 표시하기 때문이다.
     * 영향 범위 - Hub 목록, 세션 화면 제목, blocked 알림 문구. 길이 상한은
     * host의 MAX_LABEL_CHARS(64자)와 맞춘다. 빈 값/공백만 있으면 요청하지 않는다.
     */
    suspend fun renameTerminal(terminalId: String, label: String): TerminalInfo? {
        val trimmed = label.trim().take(64)
        if (trimmed.isEmpty()) return null
        val data = command("terminal.rename", JSONObject().put("terminalId", terminalId).put("label", trimmed))
        _state.update { st ->
            st.copy(
                terminals = st.terminals.map {
                    // The name replaces a program title at once; the Mac stops reporting it too.
                    if (it.id == terminalId) it.copy(label = trimmed, title = null) else it
                },
            )
        }
        return TerminalWire.parseTerminal(data)
    }

    suspend fun resync(terminalId: String) {
        command("terminal.resync", JSONObject().put("terminalId", terminalId))
    }

    /**
     * Terminal Host Tools run on the Mac Host but use the existing terminal
     * logical channel. The Host asks the runtime for PaneGet.cwd on every call
     * and constrains every path to it — Android never supplies a trusted root.
     */
    suspend fun terminalContext(terminalId: String): TerminalFileContext =
        TerminalToolWire.fileContext(
            terminalId,
            command("terminal.context", JSONObject().put("terminalId", terminalId)),
        )

    suspend fun terminalFileList(terminalId: String, path: String): TerminalFileListing =
        TerminalToolWire.fileListing(
            command(
                "terminal.file.list",
                JSONObject().put("terminalId", terminalId).put("path", path),
            ),
        )

    suspend fun terminalFileRead(terminalId: String, path: String): TerminalTextFile =
        TerminalToolWire.textFile(
            command(
                "terminal.file.read",
                JSONObject().put("terminalId", terminalId).put("path", path),
            ),
        )

    /**
     * Returns the live QUIC client only. SharedFileDownloadCoordinator owns the
     * complete FILE download lifecycle so terminal code must not rebuild its own
     * start/cancel/callback path around this transport.
     */
    fun activeFileTransferClient(): MsQuicClient? = fileTransferClient

    suspend fun terminalFileWrite(terminalId: String, path: String, content: String, createOnly: Boolean = false): TerminalTextFile =
        TerminalToolWire.textFile(
            command(
                if (createOnly) "terminal.file.create" else "terminal.file.write",
                JSONObject()
                    .put("terminalId", terminalId)
                    .put("path", path)
                    .put("contentB64", java.util.Base64.getEncoder().encodeToString(content.toByteArray(Charsets.UTF_8))),
            ),
        )

    suspend fun terminalFileOperation(
        terminalId: String,
        operation: String,
        paths: List<String> = emptyList(),
        destination: String? = null,
        newName: String? = null,
        path: String? = null,
    ): List<String> {
        val payload = JSONObject()
            .put("terminalId", terminalId)
            .put("operation", operation)
        if (paths.isNotEmpty()) payload.put("paths", org.json.JSONArray(paths))
        destination?.let { payload.put("destination", it) }
        newName?.let { payload.put("newName", it) }
        path?.let { payload.put("path", it) }
        val data = command("terminal.file.operation", payload)
        val result = data.optJSONArray("paths") ?: org.json.JSONArray()
        return buildList { for (index in 0 until result.length()) result.optString(index).takeIf { it.isNotBlank() }?.let(::add) }
    }

    /** Without a [directory] the Mac keeps the file outside the project (an older app refuses: INVALID_REQUEST). */
    suspend fun terminalUploadBegin(terminalId: String, directory: String?, name: String, totalBytes: Long): String =
        command(
            "terminal.file.upload.begin",
            JSONObject()
                .put("terminalId", terminalId)
                .put("uploadID", UUID.randomUUID().toString())
                // A null value leaves the key out.
                .put("directory", directory)
                .put("name", name)
                .put("totalBytes", totalBytes),
        ).optString("uploadID").ifBlank { throw IllegalStateException("upload id is missing") }

    suspend fun terminalUploadChunk(terminalId: String, uploadId: String, bytes: ByteArray) {
        command(
            "terminal.file.upload.chunk",
            JSONObject()
                .put("terminalId", terminalId)
                .put("uploadID", uploadId)
                .put("contentB64", java.util.Base64.getEncoder().encodeToString(bytes)),
        )
    }

    /** Returns where the file is on the Mac. */
    suspend fun terminalUploadFinish(terminalId: String, uploadId: String): String =
        command(
            "terminal.file.upload.finish",
            JSONObject().put("terminalId", terminalId).put("uploadID", uploadId),
        ).optString("path")

    suspend fun terminalUploadAbort(terminalId: String, uploadId: String) {
        runCatching {
            command(
                "terminal.file.upload.abort",
                JSONObject().put("terminalId", terminalId).put("uploadID", uploadId),
            )
        }
    }

    suspend fun terminalGitStatus(terminalId: String): TerminalGitStatus =
        TerminalToolWire.gitStatus(command("terminal.git.status", JSONObject().put("terminalId", terminalId)))

    suspend fun terminalWorktrees(terminalId: String): TerminalWorktreeList =
        TerminalToolWire.worktrees(command("terminal.git.worktrees", JSONObject().put("terminalId", terminalId)))

    /*
     * Git 이력 도구(2026-10-31): 저장소 목록(submodule 포함)·커밋 로그·diff.
     * repo는 터미널 root 기준 상대경로("" = 루트 저장소). Host가 root 하위로
     * 검증한다.
     */
    suspend fun terminalGitRepos(terminalId: String): TerminalGitRepoList =
        TerminalToolWire.gitRepos(command("terminal.git.repos", JSONObject().put("terminalId", terminalId)))

    suspend fun terminalGitLog(terminalId: String, repo: String, skip: Int = 0, limit: Int = 50): TerminalGitLogPage =
        TerminalToolWire.gitLog(
            command(
                "terminal.git.log",
                JSONObject().put("terminalId", terminalId).put("repo", repo).put("skip", skip).put("limit", limit),
            ),
        )

    suspend fun terminalGitDiff(terminalId: String, repo: String, commit: String?): TerminalGitDiff =
        TerminalToolWire.gitDiff(
            command(
                "terminal.git.diff",
                JSONObject().put("terminalId", terminalId).put("repo", repo).put("commit", commit ?: ""),
            ),
        )


    /**
     * Mode A paging (guide §16). Returns {text, revision, truncated}.
     *
     * `maxBytes` asks the host to drop the oldest lines so the reply stays under
     * the 256 KiB terminal control cap (an oversized reply never arrives).
     */
    suspend fun history(
        terminalId: String,
        lines: Int,
        format: String = "text",
        source: String = "recent",
        maxBytes: Int? = null,
        timeoutMs: Long = REQUEST_TIMEOUT_MS,
        /** Rows to skip from the bottom (older pages); null = newest rows. */
        offset: Int? = null,
        /** The first page's `totalLines`, so live output does not shift later pages. */
        anchorTotal: Long? = null,
    ): JSONObject {
        val payload = JSONObject()
            .put("terminalId", terminalId)
            .put("source", source)
            .put("lines", lines)
            .put("format", format)
        maxBytes?.let { payload.put("maxBytes", it) }
        offset?.let { payload.put("offset", it) }
        anchorTotal?.let { payload.put("anchorTotal", it) }
        val data = command("terminal.history", payload, timeoutMs)
        return data.optJSONObject("read") ?: JSONObject()
    }

    /** Mode B deep transcript for recognized agents (guide §17). */
    suspend fun agentRead(
        terminalId: String,
        lines: Int,
        format: String = "text",
        maxBytes: Int? = null,
        timeoutMs: Long = REQUEST_TIMEOUT_MS,
    ): JSONObject {
        val payload = JSONObject()
            .put("terminalId", terminalId)
            .put("lines", lines)
            .put("format", format)
        maxBytes?.let { payload.put("maxBytes", it) }
        return command("terminal.agent_read", payload, timeoutMs)
    }

    /** The pane's live input modes as the host sees them (`terminal.modes`). */
    suspend fun modes(terminalId: String): TerminalPaneModes =
        TerminalPaneModes.parse(
            command("terminal.modes", JSONObject().put("terminalId", terminalId), timeoutMs = 4_000),
        )

    /** A touch tap at a 0-based cell; the host clicks only when the pane reports the mouse. */
    suspend fun touchTap(terminalId: String, column: Int, row: Int): Boolean =
        command(
            "terminal.touch_tap",
            JSONObject().put("terminalId", terminalId).put("col", column).put("row", row),
            timeoutMs = 4_000,
        ).optBoolean("delivered", false)

    suspend fun startFrameStream() {
        val sender = this.sender ?: return
        runCatching {
            sender.send(ControlMessage(type = ControlMessageType.TERMINAL_STREAM_START))
        }
    }

    suspend fun stopFrameStream() {
        val sender = this.sender ?: return
        runCatching {
            sender.send(ControlMessage(type = ControlMessageType.TERMINAL_STREAM_STOP))
        }
    }
}
