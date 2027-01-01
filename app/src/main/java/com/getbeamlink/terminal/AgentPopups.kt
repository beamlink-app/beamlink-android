package com.getbeamlink.terminal

import com.getbeamlink.push.PushPayload
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.atomic.AtomicLong

/**
 * 앱을 보고 있는 동안의 에이전트 알림. 시스템 알림 대신 앱 위쪽에 잠깐 뜨는 팝업([com.getbeamlink.ui.AgentPopupHost])
 * 하나로 보인다. 새 알림은 떠 있던 팝업을 바꾼다.
 *
 * 같은 일이 두 길로 온다: 지금 연결로 온 상태 변화와 Mac 이 보낸 푸시. 먼저 온 쪽만 보인다.
 */
object AgentPopups {
    data class Popup(
        val terminalId: String,
        val macFingerprint: String?,
        val agent: String,
        val name: String,
        val status: AgentStatus,
        /** When the Mac raised it (epoch ms); null for a change seen on this connection. */
        val at: Long?,
        val id: Long,
    )

    private class Shown(val status: AgentStatus, val fromPush: Boolean, val time: Long)

    /** A change seen on this connection right after its own push is the same news. */
    private const val ECHO_MS = 5_000L
    private const val MAX_REMEMBERED = 50

    /** The activity is resumed: someone is looking at the app. */
    @Volatile
    var appInFront = false

    /** The list of past alerts (AlertInbox) is open: a new one shows up there. */
    @Volatile
    var listOpen = false

    private val ids = AtomicLong()
    private val _current = MutableStateFlow<Popup?>(null)
    val current: StateFlow<Popup?> = _current.asStateFlow()

    /** The last popup of each session, also after it was swiped away. Guarded by itself. */
    private val last = LinkedHashMap<String, Shown>()

    private fun key(terminalId: String, macFingerprint: String?) =
        "${PushPayload.fingerprintId(macFingerprint.orEmpty())}:$terminalId"

    fun show(terminalId: String, macFingerprint: String?, agent: String, name: String, status: AgentStatus, at: Long?) {
        val key = key(terminalId, macFingerprint)
        val now = System.currentTimeMillis()
        synchronized(last) {
            val before = last.remove(key)
            val echo = at == null && before != null && before.fromPush && sameNews(before.status, status) && now - before.time < ECHO_MS
            last[key] = if (echo) before!! else Shown(status, fromPush = at != null, time = now)
            if (last.size > MAX_REMEMBERED) last.remove(last.keys.first())
            if (echo) return
        }
        if (listOpen) return
        _current.value = Popup(terminalId, macFingerprint, agent, name, status, at, ids.incrementAndGet())
    }

    /** This state of the session was already shown here within [withinMs], swiped away or not. */
    fun wasShown(terminalId: String, macFingerprint: String?, status: AgentStatus, withinMs: Long): Boolean =
        synchronized(last) {
            last[key(terminalId, macFingerprint)]?.let { sameNews(it.status, status) && System.currentTimeMillis() - it.time < withinMs } == true
        }

    /** A finish is "idle" on a connection while the session is watched, and always "done" in a push. */
    private fun sameNews(a: AgentStatus, b: AgentStatus) = (a == AgentStatus.BLOCKED) == (b == AgentStatus.BLOCKED)

    /** It happened in the session on screen: nothing to show, and the push of it that comes later is no news either. */
    fun noteSeen(terminalId: String, macFingerprint: String?, status: AgentStatus) {
        synchronized(last) {
            val key = key(terminalId, macFingerprint)
            last.remove(key)
            last[key] = Shown(status, fromPush = false, time = System.currentTimeMillis())
            if (last.size > MAX_REMEMBERED) last.remove(last.keys.first())
        }
    }

    /** The agent works again: whatever it says next is news. */
    fun forget(terminalId: String, macFingerprint: String?) {
        synchronized(last) { last.remove(key(terminalId, macFingerprint)) }
    }

    /** Takes down [popup] only, so a newer one that arrived meanwhile stays. */
    fun dismiss(popup: Popup) {
        _current.compareAndSet(popup, null)
    }

    /** The session was opened or seen elsewhere; with [upTo], an alert raised after that time stays. */
    fun dismiss(terminalId: String, macFingerprint: String, upTo: Long? = null) {
        val popup = _current.value ?: return
        if (key(popup.terminalId, popup.macFingerprint) != key(terminalId, macFingerprint)) return
        if (upTo != null && popup.at != null && popup.at > upTo) return
        dismiss(popup)
    }

    internal fun reset() {
        appInFront = false
        listOpen = false
        _current.value = null
        synchronized(last) { last.clear() }
    }
}
