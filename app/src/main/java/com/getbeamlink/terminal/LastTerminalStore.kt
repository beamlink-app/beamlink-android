package com.getbeamlink.terminal

import android.content.Context

/*
 * 앱을 다시 열면 작업하던 터미널로 복귀
 *
 * 변경 전 정책 - 열려 있던 세션 id와 화면(TERMINALS)은 rememberSaveable에만 있었다. 앱
 *   프로세스가 정리되거나 런처가 새 화면 인스턴스를 만들면 저장 상태가 없어 항상 홈에서
 *   시작했다. 시작 시 자동 재연결은 연결만 하고 워크스페이스로 가지 않았다.
 * 변경 후 정책 - 워크스페이스에 붙어 있는 동안 그 Mac의 fingerprint와 열린 세션 id(허브면
 *   null)를 폰에 저장한다. 앱이 새로 시작되면 세션이 있으면 알림 탭과 같은 경로
 *   (SessionOpenRequests, silent)로 그 세션을 열고, 허브만 보고 있었으면 자동 재연결 뒤
 *   워크스페이스로 간다. 워크스페이스에서 뒤로 나가면(명시적 연결 종료) 지운다.
 * 변경 이유 - 사용자 보고: 앱을 다시 열면 작업하던 터미널 대신 홈이 뜬다(2026-11-18).
 * 영향 범위 - 저장 상태 없이 새로 시작할 때의 첫 화면만. 알림 탭이 있으면 그쪽이 우선이다.
 */
object LastTerminalStore {
    private const val PREFS = "beamlink_last_terminal"
    private const val KEY_MAC = "mac"
    private const val KEY_TERMINAL = "terminal"

    /** Where the user was: a Mac's workspace hub ([terminalId] null) or one of its sessions. */
    data class Entry(val macFingerprint: String, val terminalId: String?)

    fun load(context: Context): Entry? {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val mac = prefs.getString(KEY_MAC, null)?.takeIf { it.isNotBlank() } ?: return null
        return Entry(mac, prefs.getString(KEY_TERMINAL, null)?.takeIf { it.isNotBlank() })
    }

    fun save(context: Context, macFingerprint: String, terminalId: String?) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY_MAC, macFingerprint)
            .putString(KEY_TERMINAL, terminalId)
            .apply()
    }

    fun clear(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().clear().apply()
    }

    /** True when the user left the app inside [macFingerprint]'s workspace. */
    fun wasInWorkspace(context: Context, macFingerprint: String): Boolean =
        load(context)?.macFingerprint?.equals(macFingerprint, ignoreCase = true) == true
}
