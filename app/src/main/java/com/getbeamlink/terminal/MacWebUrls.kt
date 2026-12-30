package com.getbeamlink.terminal

import android.content.Context
import android.util.Log
import com.getbeamlink.storage.DeviceStorage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.json.JSONObject

/*
 * Mac 웹 접속 주소 받아 두기
 *
 * 변경 전 정책 - (새 기능) 웹 접속 주소는 Mac 설정 화면에서만 볼 수 있었다.
 * 변경 후 정책 - Mac 에 연결될 때마다(attach) `host.capabilities` 를 한 번 불러 `webUrls` 를 그 Mac 의 기기
 *   기록에 저장한다. 키가 없으면(옛 Mac) 저장된 값을 그대로 두고, 빈 배열이면(웹 접속 꺼짐) 지운다.
 *   실패는 연결에 영향을 주지 않고 로그만 남긴다.
 * 변경 이유 - 기기 관리에서 Mac 마다 웹 접속 주소를 보고 복사하게(2026-12-15).
 * 영향 범위 - 연결 직후 백그라운드 요청 하나. 이 명령을 모르는 옛 Mac 은 거절하고 폰은 그대로 넘어간다.
 */
object MacWebUrls {
    private const val TAG = "BeamLinkWebUrls"
    private const val COMMAND_TIMEOUT_MS = 10_000L
    private const val MAX_URLS = 8

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _changes = MutableStateFlow(0L)

    /** Goes up whenever a saved Mac's web addresses changed — device screens reload on it. */
    val changes: StateFlow<Long> = _changes.asStateFlow()

    /** Fire-and-forget after a Mac connection attaches. */
    fun refresh(context: Context, repository: TerminalRepository, macFingerprint: String) {
        val storage = DeviceStorage(context.applicationContext)
        scope.launch {
            runCatching {
                val data = repository.command("host.capabilities", JSONObject(), COMMAND_TIMEOUT_MS)
                val urls = parse(data) ?: return@runCatching
                if (storage.setWebUrls(macFingerprint, urls)) _changes.value += 1
            }.onFailure { error -> Log.d(TAG, "web addresses skipped: ${error.javaClass.simpleName}: ${error.message}") }
        }
    }

    /** `webUrls` from a `host.capabilities` reply: null when the Mac did not send the key, else the
     *  http(s) addresses without spaces (at most 8). */
    fun parse(data: JSONObject): List<String>? {
        val array = data.optJSONArray("webUrls") ?: return null
        return (0 until array.length())
            .mapNotNull { array.opt(it) as? String }
            .filter { url ->
                (url.startsWith("http://") || url.startsWith("https://")) && url.none { it.isWhitespace() || it.isISOControl() }
            }
            .take(MAX_URLS)
    }
}
