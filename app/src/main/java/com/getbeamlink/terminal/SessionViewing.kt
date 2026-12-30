package com.getbeamlink.terminal

import android.content.Context
import android.util.Log
import com.getbeamlink.push.PushPayload
import kotlinx.coroutines.CancellationException
import org.json.JSONObject

/*
 * 보고 있는 세션의 알림 정리
 *
 * 변경 전 정책 - 세션 화면을 열어도 그 세션의 알림은 사용자가 지우거나 누를 때까지 남았고, 보고 있는
 *   세션의 상태 변화도 알림으로 떴다. Mac 은 폰에서 세션을 봤는지 몰랐다.
 * 변경 후 정책 - 세션 화면이 앞에 보이고(RESUMED) 그 Mac 에 연결돼 있는 동안을 "보는 중"으로 기록한다.
 *   보는 중이 되는 순간 그 세션의 알림을 지우고 Mac 에 `agent.seen` 을 한 번 보낸다. 보는 중인 세션의
 *   새 알림은 띄우지 않는다. 앱이 뒤로 가거나 연결이 끊기면 보는 중이 아니다.
 * 변경 이유 - 이미 확인한 세션의 알림이 폰과 Mac 에 남지 않게 한다.
 * 영향 범위 - 에이전트 상태 알림만. 시험 알림·프로그램 알림, 다른 세션·다른 Mac 의 알림은 그대로다.
 */
object SessionViewing {
    private data class Key(val mac: String, val terminalId: String)

    @Volatile
    private var viewing: Key? = null

    private fun key(terminalId: String, macFingerprint: String) =
        Key(PushPayload.fingerprintId(macFingerprint), terminalId)

    /** The session came into view: from here its alerts stay down, and the ones already up go away. */
    fun enter(context: Context, terminalId: String, macFingerprint: String) {
        viewing = key(terminalId, macFingerprint)
        TerminalNotifications(context.applicationContext).cancel(terminalId, macFingerprint)
    }

    /** Ends the view of this session only, so a session opened meanwhile stays in view. */
    fun leave(terminalId: String, macFingerprint: String) {
        if (viewing == key(terminalId, macFingerprint)) viewing = null
    }

    fun isViewing(terminalId: String, macFingerprint: String?): Boolean =
        macFingerprint != null && viewing == key(terminalId, macFingerprint)
}

/** 폰에서 세션을 봤다고 지금 연결된 Mac 에 알린다(`app.call` / `agent.seen`). */
object AgentSeen {
    const val METHOD = "agent.seen"
    private const val TAG = "BeamLinkTerminal"
    private const val TIMEOUT_MS = 10_000L

    /** `{"method":"agent.seen","params":{"terminalId":"w5"}}` */
    fun buildPayload(terminalId: String): JSONObject = JSONObject()
        .put("method", METHOD)
        .put("params", JSONObject().put("terminalId", terminalId))

    /** Best effort: an older Mac refuses it (UNKNOWN_METHOD / INVALID_REQUEST) and nothing is shown. */
    suspend fun send(repository: TerminalRepository, terminalId: String) {
        try {
            repository.command(MachineOffer.REQUEST_TYPE, buildPayload(terminalId), TIMEOUT_MS)
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            Log.d(TAG, "agent.seen skipped: ${error.message}")
        }
    }
}
