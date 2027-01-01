package com.getbeamlink.terminal

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.atomic.AtomicLong

/**
 * A notification tap: open [terminalId] on the Mac whose certificate is
 * [macFingerprint]. Notifications posted before the fingerprint was added
 * carry none; those open on whichever Mac is (or was last) connected.
 */
data class SessionOpenRequest(
    val terminalId: String,
    val macFingerprint: String?,
    val id: Long,
    /** App-start restore of the last session ([LastTerminalStore]): no toast
     *  when the session ended or the Mac is gone/unreachable. */
    val silent: Boolean = false,
) {
    enum class Outcome {
        /** The session is in this Mac's list: show it. */
        OPEN,
        /** This Mac's settled list does not have it: it ended. */
        GONE,
        /** Not connected to that Mac (yet). */
        WAIT,
        /** Connected to it, but no list was read on this connection: read one. */
        REFRESH,
        /** Listed, but the runtime may still be restoring sessions. */
        SETTLING,
    }

    fun isFor(fingerprint: String?): Boolean =
        macFingerprint == null || macFingerprint.equals(fingerprint, ignoreCase = true)

    /** What the terminal workspace should do with this request given the hub state. */
    fun outcome(state: TerminalRepository.HubState): Outcome {
        if (!state.attached || !isFor(state.hostFingerprint)) return Outcome.WAIT
        // Only a list read on this connection speaks for this Mac: the one kept
        // from an earlier connection may hold sessions that ended meanwhile.
        if (state.listedEpoch != state.transportEpoch) return Outcome.REFRESH
        if (state.terminals.any { it.id == terminalId }) return Outcome.OPEN
        /*
         * 변경 전 정책 - 복원 이벤트가 왔거나 목록이 비어 있지 않으면 없는 세션을 종료로 봤다.
         *   Host가 아직 복원 중(restoring=true)인 부분 목록에서도 종료라고 알렸다.
         * 변경 후 정책 - 허브와 같은 [TerminalRepository.HubState.restoreSettled]로 판정한다.
         *   restoring을 보내지 않는 옛 런타임은 기존 판정 그대로다.
         * 변경 이유 - 앱 재실행 직후 복원 중인 세션을 알림 탭이 "종료됨"으로 처리하지 않게 한다.
         * 영향 범위 - 알림 탭의 GONE/SETTLING 판정만. OPEN/REFRESH/WAIT은 그대로.
         */
        return if (state.restoreSettled) Outcome.GONE else Outcome.SETTLING
    }

    companion object {
        fun from(terminalId: String?, macFingerprint: String?, id: Long, silent: Boolean = false): SessionOpenRequest? {
            val terminal = terminalId?.trim().orEmpty()
            if (terminal.isEmpty()) return null
            return SessionOpenRequest(terminal, macFingerprint?.trim()?.takeIf { it.isNotEmpty() }, id, silent)
        }
    }
}

/**
 * The tap waiting to be opened. The activity posts it (cold start or
 * onNewIntent); the connection owner dials that Mac once; the terminal
 * workspace opens the session and finishes it.
 */
object SessionOpenRequests {
    private val ids = AtomicLong()
    private val connectClaimed = AtomicLong(0)
    private val routeClaimed = AtomicLong(0)

    /** Id of the newest request and when it was posted (nanoTime). */
    @Volatile
    private var posted = 0L to 0L
    private val _pending = MutableStateFlow<SessionOpenRequest?>(null)
    val pending: StateFlow<SessionOpenRequest?> = _pending.asStateFlow()

    fun post(terminalId: String?, macFingerprint: String?, silent: Boolean = false): SessionOpenRequest? {
        val request = SessionOpenRequest.from(terminalId, macFingerprint, ids.incrementAndGet(), silent) ?: return null
        posted = request.id to System.nanoTime()
        _pending.value = request
        return request
    }

    /** True for the first caller per request: the connection is set up once. */
    fun claimConnect(request: SessionOpenRequest): Boolean =
        connectClaimed.getAndSet(request.id) != request.id

    /** True for the first caller per request: a screen made anew must not go to the workspace again. */
    fun claimRoute(request: SessionOpenRequest): Boolean =
        routeClaimed.getAndSet(request.id) != request.id

    /** What is left of [waitMs] since [request] was posted, also when the screen was made anew in between. */
    fun timeLeft(request: SessionOpenRequest, waitMs: Long): Long {
        val (id, at) = posted
        if (id != request.id) return 0
        return (waitMs - (System.nanoTime() - at) / 1_000_000).coerceIn(0, waitMs)
    }

    /** Clears [request] only, so a newer tap that arrived meanwhile survives. False when it was already done with. */
    fun finish(request: SessionOpenRequest): Boolean = _pending.compareAndSet(request, null)

    fun clear() {
        _pending.value = null
    }
}
