package com.getbeamlink.terminal

import android.content.Context

/**
 * Mac 마다 최근에 연 세션 id(새것부터). 워크스페이스 맨 위의 이어하기 카드가 쓴다.
 *
 * [LastTerminalStore] 는 앱을 다시 열 때 갈 화면이라 목록으로 나오면 세션을 비운다. 여기는 목록에서도 남는다. 세션
 * id 는 Mac 마다 따로라 서로 겹칠 수 있어 Mac 별로 나눠 둔다. 카드가 보이는 수보다 많이 두는 것은 끝난 세션이 있으면
 * 그 전에 쓰던 세션을 보이기 위해서다.
 */
object RecentTerminalStore {
    private const val PREFS = "beamlink_recent_terminals"
    private const val MAX_PER_MAC = 10

    /** Every Mac's sessions in the order they were opened, as "MAC id" lines. Not a fingerprint, so it cannot clash with one. */
    private const val ORDER = "order"
    private const val MAX_ORDER = 40

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun key(macFingerprint: String) = macFingerprint.uppercase()

    fun load(context: Context, macFingerprint: String): List<String> =
        prefs(context).getString(key(macFingerprint), null)?.split('\n')?.filter { it.isNotBlank() }.orEmpty()

    private fun order(context: Context): List<Pair<String, String>> =
        prefs(context).getString(ORDER, null)?.split('\n').orEmpty().mapNotNull { line ->
            line.split(' ', limit = 2).takeIf { it.size == 2 }?.let { (mac, id) -> mac to id }
        }

    private fun saveOrder(context: Context, order: List<Pair<String, String>>) {
        prefs(context).edit().putString(ORDER, order.take(MAX_ORDER).joinToString("\n") { (mac, id) -> "$mac $id" }).apply()
    }

    /**
     * The sessions of [macFingerprints] as (upper-case fingerprint, id), the one opened last first. Those opened
     * before the common order was kept follow, each Mac's in its own order.
     */
    fun loadAll(context: Context, macFingerprints: List<String>): List<Pair<String, String>> {
        val known = macFingerprints.flatMap { mac -> load(context, mac).map { key(mac) to it } }
        return (order(context).filter { it in known } + known).distinct()
    }

    /** [terminalId] was opened just now. Returns that Mac's updated list. */
    fun opened(context: Context, macFingerprint: String, terminalId: String): List<String> {
        val entry = key(macFingerprint) to terminalId
        saveOrder(context, listOf(entry) + (order(context) - entry))
        val before = load(context, macFingerprint)
        if (before.firstOrNull() == terminalId) return before
        val next = (listOf(terminalId) + (before - terminalId)).take(MAX_PER_MAC)
        prefs(context).edit().putString(key(macFingerprint), next.joinToString("\n")).apply()
        return next
    }

    /** The Mac was removed from this phone. */
    fun forget(context: Context, macFingerprint: String) {
        prefs(context).edit().remove(key(macFingerprint)).apply()
        saveOrder(context, order(context).filter { (mac, _) -> mac != key(macFingerprint) })
    }
}
