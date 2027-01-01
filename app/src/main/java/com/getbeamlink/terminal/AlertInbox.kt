package com.getbeamlink.terminal

import android.content.Context
import com.getbeamlink.push.PushPayload
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

/*
 * 지난 에이전트 알림
 *
 * 변경 전 정책 - 알림은 어디에도 남지 않았다. 앱 안 팝업을 놓치거나 시스템 알림을 지우면 무슨 일이 있었는지 알 수
 *   없었다.
 * 변경 후 정책 - 에이전트의 입력 필요·작업 종료를 띄울 때마다 폰에 적어 둔다. 앱이 꺼져 있을 때 온 푸시도, 알림 권한이
 *   없을 때도 적는다. 최근 100개, 7일까지 둔다. 그 세션을 폰이나 Mac 에서 보거나 알림함을 열면 읽은 것이 된다. 폰에서
 *   Mac 을 지우면 그 Mac 의 것도 지운다.
 * 변경 이유 - 워크스페이스에서 지난 알림을 모아 보고 그 세션으로 바로 가야 한다.
 * 영향 범위 - 워크스페이스 상단의 알림 단추와 시트. 알림을 띄우는 조건과 모양은 그대로다. 시험 알림과 Mac 의 프로그램이
 *   띄운 알림은 세션이 없어 적지 않는다.
 */
object AlertInbox {
    data class Entry(
        val id: Long,
        val terminalId: String,
        val macFingerprint: String?,
        val agent: String,
        val name: String,
        /** BLOCKED or DONE. */
        val status: AgentStatus,
        /** When it reached this phone (epoch ms). */
        val time: Long,
        /** When the Mac raised it, on the Mac's clock; null for a change seen on a connection. */
        val macTime: Long?,
        val unread: Boolean,
    )

    const val MAX_ENTRIES = 100
    const val KEEP_MS = 7L * 24 * 60 * 60 * 1000

    /** The same news comes as a push and over the connection: a push may lag, the connection hardly does. */
    private const val PUSH_ECHO_MS = 60_000L
    private const val CONNECTION_ECHO_MS = 5_000L

    private const val PREFS = "beamlink_alert_inbox"
    private const val KEY_ENTRIES = "entries"

    private val _entries = MutableStateFlow<List<Entry>>(emptyList())
    private var loaded = false

    /** Newest first. */
    fun entries(context: Context): StateFlow<List<Entry>> {
        // Also drops what got too old while nothing new came.
        change(context) { it }
        return _entries.asStateFlow()
    }

    fun add(
        context: Context,
        terminalId: String,
        macFingerprint: String?,
        agent: String,
        name: String,
        status: AgentStatus,
        macTime: Long?,
        now: Long = System.currentTimeMillis(),
    ) = change(context, now) { before ->
        val kept = if (status == AgentStatus.BLOCKED) AgentStatus.BLOCKED else AgentStatus.DONE
        val last = before.firstOrNull { it.isOf(terminalId, macFingerprint) }
        val echo = last != null && last.status == kept && (last.macTime == null) != (macTime == null) &&
            now - last.time < (if (macTime != null) PUSH_ECHO_MS else CONNECTION_ECHO_MS)
        if (echo) return@change before
        val id = (before.maxOfOrNull { it.id } ?: 0L) + 1
        listOf(Entry(id, terminalId, macFingerprint, agent, name, kept, now, macTime, unread = true)) + before
    }

    /** The session was seen; with [upTo] (the Mac's clock), what the Mac raised after that is still news. */
    fun markSeen(context: Context, terminalId: String, macFingerprint: String, upTo: Long? = null) = change(context) { before ->
        before.map {
            val later = upTo != null && it.macTime != null && it.macTime > upTo
            if (it.unread && it.isOf(terminalId, macFingerprint) && !later) it.copy(unread = false) else it
        }
    }

    fun markAllRead(context: Context) = change(context) { before -> before.map { if (it.unread) it.copy(unread = false) else it } }

    fun remove(context: Context, id: Long) = change(context) { before -> before.filter { it.id != id } }

    fun clear(context: Context) = change(context) { emptyList() }

    /** The Mac was removed from this phone. */
    fun forget(context: Context, macFingerprint: String) = change(context) { before ->
        before.filter { idOf(it.macFingerprint) != idOf(macFingerprint) }
    }

    private fun Entry.isOf(terminalId: String, macFingerprint: String?) =
        this.terminalId == terminalId && idOf(this.macFingerprint) == idOf(macFingerprint)

    private fun idOf(macFingerprint: String?) = PushPayload.fingerprintId(macFingerprint.orEmpty())

    /** Pushes arrive on their own thread, the rest on the main one. */
    @Synchronized
    private fun change(context: Context, now: Long = System.currentTimeMillis(), edit: (List<Entry>) -> List<Entry>) {
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (!loaded) {
            _entries.value = read(prefs.getString(KEY_ENTRIES, null))
            loaded = true
        }
        val before = _entries.value
        val after = edit(before.filter { now - it.time < KEEP_MS }).take(MAX_ENTRIES)
        if (after == before) return
        _entries.value = after
        prefs.edit().putString(KEY_ENTRIES, write(after)).apply()
    }

    private fun write(entries: List<Entry>): String = JSONArray(
        entries.map {
            JSONObject()
                .put("id", it.id)
                .put("terminal", it.terminalId)
                .put("mac", it.macFingerprint)
                .put("agent", it.agent)
                .put("name", it.name)
                .put("blocked", it.status == AgentStatus.BLOCKED)
                .put("time", it.time)
                .put("macTime", it.macTime)
                .put("unread", it.unread)
        },
    ).toString()

    private fun read(text: String?): List<Entry> = runCatching {
        val array = JSONArray(text ?: return emptyList())
        (0 until array.length()).map { array.getJSONObject(it) }.map {
            Entry(
                id = it.getLong("id"),
                terminalId = it.getString("terminal"),
                macFingerprint = if (it.has("mac")) it.getString("mac") else null,
                agent = it.getString("agent"),
                name = it.getString("name"),
                status = if (it.getBoolean("blocked")) AgentStatus.BLOCKED else AgentStatus.DONE,
                time = it.getLong("time"),
                macTime = if (it.has("macTime")) it.getLong("macTime") else null,
                unread = it.getBoolean("unread"),
            )
        }
    }.getOrElse { emptyList() }

    /** As after the process died: the next use reads what was saved. */
    @Synchronized
    internal fun reset() {
        loaded = false
        _entries.value = emptyList()
    }
}
