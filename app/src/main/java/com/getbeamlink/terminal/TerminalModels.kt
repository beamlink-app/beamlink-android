package com.getbeamlink.terminal

import com.getbeamlink.AppText
import com.getbeamlink.R
import org.json.JSONObject

/** Agent/runtime status of one host terminal (mirrors the runtime's
 * agent.status event + terminal.list info). */
enum class AgentStatus {
    WORKING,
    BLOCKED,
    IDLE,
    DONE,
    UNKNOWN;

    companion object {
        fun fromWire(value: String?): AgentStatus = when (value) {
            "working" -> WORKING
            "blocked" -> BLOCKED
            "idle" -> IDLE
            "done" -> DONE
            else -> UNKNOWN
        }
    }
}

/** Session-switcher ordering (guide §30): blocked first, then working. */
fun agentStatusRank(status: AgentStatus): Int = when (status) {
    AgentStatus.BLOCKED -> 0
    AgentStatus.WORKING -> 1
    AgentStatus.IDLE -> 2
    AgentStatus.DONE -> 3
    AgentStatus.UNKNOWN -> 4
}

data class TerminalInfo(
    val id: String,
    val label: String,
    val paneId: String,
    val command: String?,
    val cols: Int,
    val rows: Int,
    val controllerAttached: Boolean,
    val status: AgentStatus = AgentStatus.UNKNOWN,
    val agent: String? = null,
    val title: String? = null,
    val cwd: String? = null,
    /** 런타임 재시작 스냅샷에서 "살아 있는 프로세스 없이" 돌아온 세션 —
     *  공식 에이전트 resume도, 재실행할 저장 명령도 없었던 빈 쉘.
     *  허브/세션 화면이 "재시작됨" 배지로 알린다(작업이 멈춰 보인던 사용자 보고). */
    val restoredWithoutProcess: Boolean = false,
    /** 셸의 포그라운드 프로그램(zsh, vim, ssh …) — agent.status 폴링 값. */
    val process: String? = null,
    /** Host가 스크롤 위치를 쥔 pane(쉘 스크롤백)의 viewport가 최신 출력보다 위인지 —
     *  agent.status 폴링 값. null이면 모름: 화면 안 프로그램(TUI)이 위치를 쥐었거나 이 값을
     *  보내지 않는 구버전 런타임이다. 세션 화면의 "맨 아래로" 버튼이 쓴다. */
    val scrolledUp: Boolean? = null,
) {
    /*
     변경 전 정책 - 사용자가 붙인 이름 > 에이전트(Claude Code …) > 실행 중인 프로그램
     (zsh, vim, ssh …) > 셸 제목 > "셸" 순으로 보여준다. Mac 워크스페이스 탭과 같은 규칙.
     변경 이유 - 새 탭 기본 이름은 실행 중인 셸/프로그램 이름이어야 한다는 요구.
     변경 후 정책(2차) - 터미널이 OSC 0/2로 스스로 보고하는 실제 타이틀(vim이나
     에이전트가 붙인 제목)을 최우선으로 보여준다. 앱/프로젝트가 붙인 label은
     타이틀이 비어 있을 때만 따른다: 사용자가 붙인 이름 > 에이전트 > 실행 중인
     프로그램 > "셸" 순.
     변경 이유(2차) - "터미널 리스트의 타이틀을 실제 터미널 타이틀로 보여줘라.
     지금은 그냥 앱에서 설정한 타이틀이 보인다"는 사용자 요구(2026-10-31).
     영향 범위 - 허브 행·세션 화면 제목·전환 시트·알림 제목 표시만.
     런타임도 label/title을 분리해 내려보낸다(agent.status).
    */
    val displayName: String
        get() = title?.takeIf { it.isNotBlank() }
            ?: label.takeIf { it.isNotBlank() && it != id }
            ?: agent?.let(::agentTitle)
            ?: cwd?.takeIf { it.isNotBlank() }?.substringAfterLast('/')
            ?: process?.takeIf { it.isNotBlank() }
            ?: AppText.get(R.string.terminal_shell)
}

/** Product names for the agents the runtime detects. */
fun agentTitle(agent: String): String = when (agent.lowercase()) {
    "claude" -> "Claude Code"
    "codex" -> "Codex"
    "opencode" -> "OpenCode"
    "xal" -> "Xal"
    else -> agent.replaceFirstChar { it.uppercase() }
}

/** One decoded TERMINAL_EVENT / response JSON body, typed where the app cares. */
data class TerminalEvent(val type: String, val json: JSONObject)

object TerminalWire {
    /**
     * `terminal.list`의 `restoring`: 런타임이 재시작 뒤 세션을 아직 되살리는 중이면 true.
     * 이 값을 보내지 않는 옛 런타임이면 null.
     */
    fun listRestoring(data: JSONObject): Boolean? =
        if (data.has("restoring") && !data.isNull("restoring")) data.optBoolean("restoring") else null

    /** Parse a `terminal.list` response `data` envelope into info rows. */
    fun parseTerminals(data: JSONObject): List<TerminalInfo> {
        val array = data.optJSONArray("terminals") ?: return emptyList()
        return buildList {
            for (index in 0 until array.length()) {
                val item = array.optJSONObject(index) ?: continue
                add(
                    TerminalInfo(
                        id = item.optString("terminalId"),
                        // 빈 이름은 그대로 둔다: 표시는 displayName이 실행 중 프로그램으로 채운다.
                        label = item.optString("label").takeIf { it != "null" }.orEmpty(),
                        paneId = item.optString("paneId"),
                        command = item.optString("command").takeIf { it.isNotEmpty() && it != "null" },
                        cols = item.optInt("cols", 80),
                        rows = item.optInt("rows", 24),
                        controllerAttached = item.optBoolean("controllerAttached"),
                        restoredWithoutProcess = item.optBoolean("restoredWithoutProcess"),
                        // 런타임이 리스트에 합쳐 주는 agent.status 마지막 값(부팅
                        // 직후 1회 이벤트를 늦게 붙은 폰도 받게 하려는 것).
                        title = item.optString("title").takeIf { it.isNotEmpty() && it != "null" },
                        cwd = item.optString("cwd").takeIf { it.isNotEmpty() && it != "null" },
                        agent = item.optString("agent").takeIf { it.isNotEmpty() && it != "null" },
                        process = item.optString("process").takeIf { it.isNotEmpty() && it != "null" },
                        status = AgentStatus.fromWire(item.optString("status").takeIf { it.isNotEmpty() && it != "null" }),
                        scrolledUp = scrolledUp(item),
                    )
                )
            }
        }
    }

    /** `scrolledUp` of a list row or agent.status event: null when absent or JSON null (unknown). */
    fun scrolledUp(json: JSONObject): Boolean? =
        if (json.isNull("scrolledUp")) null else json.optBoolean("scrolledUp")

    fun parseTerminal(json: JSONObject): TerminalInfo? {
        val terminal = json.optJSONObject("terminal") ?: return null
        return parseTerminals(JSONObject().put("terminals", org.json.JSONArray().put(terminal)))
            .firstOrNull()
    }

    /** ok/error envelope inspection for TERMINAL_RESPONSE payloads. */
    fun isOk(payload: JSONObject): Boolean = payload.optBoolean("ok", false)

    fun errorMessage(payload: JSONObject): String =
        payload.optJSONObject("error")?.optString("message")?.ifEmpty { null }
            ?: payload.optJSONObject("error")?.optString("code")
            ?: "unknown error"

    fun errorCode(payload: JSONObject): String =
        payload.optJSONObject("error")?.optString("code") ?: "UNKNOWN"
}
