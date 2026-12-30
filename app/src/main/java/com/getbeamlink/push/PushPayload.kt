package com.getbeamlink.push

import com.getbeamlink.terminal.AgentStatus
import org.json.JSONObject

/**
 * What a Mac seals into an agent alert:
 * `{"v":1,"mac":"<cert fingerprint>","terminalId":"w5","agent":"claude","name":"api","status":"blocked"}`.
 */
data class PushPayload(
    val macFingerprint: String,
    val terminalId: String,
    val agent: String?,
    val name: String,
    val status: AgentStatus,
    /** When the Mac raised it (epoch ms); older Macs do not say. */
    val at: Long? = null,
) {
    /** Take down this session's alert; [at] is when it was seen, on the Mac's clock. */
    data class Clear(val macFingerprint: String, val terminalId: String, val at: Long?)

    /**
     * A notification a program on the Mac asked for (herdr `notification.show`):
     * `{"v":1,"kind":"custom","mac":"…","title":"build failed","body":"cargo test"}`.
     * It names no session.
     */
    data class Custom(val macFingerprint: String, val title: String, val body: String?)

    companion object {
        /** The Mac's "Send Test Alert": `{"v":1,"kind":"test","mac":"…"}`. */
        fun isTest(text: String): Boolean {
            val json = runCatching { JSONObject(text) }.getOrNull() ?: return false
            return json.optInt("v") == 1 && json.optString("kind") == "test"
        }

        fun parseCustom(text: String): Custom? {
            val json = runCatching { JSONObject(text) }.getOrNull() ?: return null
            if (json.optInt("v") != 1 || json.optString("kind") != "custom") return null
            val mac = json.optString("mac").takeIf { it.isNotBlank() } ?: return null
            val title = json.optString("title").takeIf { it.isNotBlank() } ?: return null
            return Custom(mac, title, json.optString("body").takeIf { it.isNotBlank() && it != "null" })
        }

        /** Whether the alert names [macFingerprint], the Mac whose key opened it (case and separators aside). */
        fun isFrom(text: String, macFingerprint: String): Boolean {
            val json = runCatching { JSONObject(text) }.getOrNull() ?: return false
            val named = json.optString("mac").takeIf { it.isNotBlank() } ?: return false
            return fingerprintId(named) == fingerprintId(macFingerprint)
        }

        /** One spelling per fingerprint: case and separators aside. */
        internal fun fingerprintId(text: String): String = text.filter { it.isLetterOrDigit() }.lowercase()

        /** The session was seen elsewhere: `{"v":1,"kind":"clear","mac":"…","terminalId":"w5","at":<ms>}`. */
        fun parseClear(text: String): Clear? {
            val json = runCatching { JSONObject(text) }.getOrNull() ?: return null
            if (json.optInt("v") != 1 || json.optString("kind") != "clear") return null
            val mac = json.optString("mac").takeIf { it.isNotBlank() } ?: return null
            val terminal = json.optString("terminalId").takeIf { it.isNotBlank() && it != "null" } ?: return null
            return Clear(mac, terminal, atOf(json))
        }

        private fun atOf(json: JSONObject): Long? = json.optLong("at").takeIf { it > 0 }

        /*
         * 변경 전 정책 - `kind` 를 보지 않아, 모르는 종류의 메시지도 세션과 상태가 있으면 에이전트 알림으로 읽었다.
         * 변경 후 정책 - 에이전트 알림은 `kind` 없이 온다. `kind` 가 있으면 여기서는 읽지 않는다.
         * 변경 이유 - 나중에 생길 새 종류의 메시지가 엉뚱한 알림으로 뜨지 않게 한다.
         * 영향 범위 - `kind` 가 붙은 푸시만. 지금 Mac 이 보내는 에이전트 알림은 그대로다.
         */
        fun parse(text: String): PushPayload? {
            val json = runCatching { JSONObject(text) }.getOrNull() ?: return null
            if (json.optInt("v") != 1 || !json.isNull("kind")) return null
            val mac = json.optString("mac").takeIf { it.isNotBlank() } ?: return null
            val terminal = json.optString("terminalId").takeIf { it.isNotBlank() } ?: return null
            val status = AgentStatus.fromWire(json.optString("status"))
            if (status != AgentStatus.BLOCKED && status != AgentStatus.IDLE && status != AgentStatus.DONE) return null
            return PushPayload(
                macFingerprint = mac,
                terminalId = terminal,
                agent = json.optString("agent").takeIf { it.isNotBlank() && it != "null" },
                name = json.optString("name").takeIf { it.isNotBlank() } ?: terminal,
                status = status,
                at = atOf(json),
            )
        }
    }
}
