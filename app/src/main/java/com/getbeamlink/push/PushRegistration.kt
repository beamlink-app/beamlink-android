package com.getbeamlink.push

import android.content.Context
import android.util.Log
import androidx.core.app.NotificationManagerCompat
import com.getbeamlink.terminal.TerminalRepository
import com.google.firebase.messaging.FirebaseMessaging
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.Base64
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/*
 * 푸시 등록
 *
 * 변경 전 정책 - (새 기능) 에이전트 알림은 앱이 Mac에 연결돼 살아 있을 때만 왔다.
 * 변경 후 정책 - Mac에 연결될 때마다(attach) FCM 토큰을 중계 서버(getbeamlink.com/push)에
 *   맡겨 handle을 받고(토큰이 그대로면 저장해 둔 handle을 쓴다), 그 handle과 이 Mac 전용
 *   암호화 키를 "push.register"로 Mac에 맡긴다. 알림이 꺼져 있으면 "push.unregister"로 Mac이
 *   보내지 않게 한다. 실패는 연결에 영향을 주지 않고 로그만 남긴다.
 * 변경 이유 - 앱이 꺼져 있어도 "입력 필요 / 작업 종료" 알림을 받게 하기 위한 1단계(등록).
 * 영향 범위 - 연결 직후 백그라운드 요청 하나씩. 구버전 Mac은 이 명령을 모르는 명령으로 거절하고
 *   폰은 그대로 넘어간다. FCM 토큰은 중계 서버로만 가고 Mac에는 handle만 간다.
 */
object PushRegistration {
    private const val TAG = "BeamLinkPush"
    private const val RELAY_REGISTER_URL = "https://getbeamlink.com/push/v1/register"
    private const val COMMAND_TIMEOUT_MS = 10_000L

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** Fire-and-forget after a Mac connection attaches. */
    fun register(context: Context, repository: TerminalRepository, macFingerprint: String) {
        val app = context.applicationContext
        scope.launch {
            runCatching {
                registerNow(
                    store = PushStore(app),
                    repository = repository,
                    macFingerprint = macFingerprint,
                    notificationsEnabled = NotificationManagerCompat.from(app).areNotificationsEnabled(),
                    currentToken = ::fcmToken,
                    relayRegister = ::relayRegister,
                    setAutoInit = ::setFirebaseAutoInit,
                )
            }.onFailure { error -> Log.w(TAG, "push registration skipped: ${error.javaClass.simpleName}: ${error.message}") }
        }
    }

    /** Registers with the Mac the phone is attached to right now, if any; false when there is none. */
    fun registerAttached(context: Context, repository: TerminalRepository): Boolean {
        val hub = repository.state.value
        val mac = hub.hostFingerprint?.takeIf { hub.attached } ?: return false
        register(context, repository, mac)
        return true
    }

    /** One registration; the token source and the relay are passed in so tests can stand in for Google. */
    suspend fun registerNow(
        store: PushStore,
        repository: TerminalRepository,
        macFingerprint: String,
        notificationsEnabled: Boolean,
        currentToken: suspend () -> String,
        relayRegister: suspend (String) -> String,
        setAutoInit: (Boolean) -> Unit = {},
    ) {
        /*
         * 변경 전 정책 - Firebase가 앱을 켤 때마다 스스로 시작해, 알림을 허용하지 않아도 이 설치의 ID를
         *   Google에 등록했다.
         * 변경 후 정책 - 스스로 시작하지 않는다(Manifest). Mac에 연결할 때 알림이 켜져 있으면 자동 시작을
         *   켜고, 꺼져 있으면 끈다.
         * 변경 이유 - 알림을 쓰지 않는 사람의 정보는 Google에 보내지 않는다.
         * 영향 범위 - 알림을 허용하지 않은 폰. 허용한 폰은 토큰이 바뀌면 전처럼 onNewToken을 받는다.
         */
        setAutoInit(notificationsEnabled)
        if (!notificationsEnabled) {
            repository.command("push.unregister", JSONObject(), COMMAND_TIMEOUT_MS)
            return
        }
        /*
         * 변경 전 정책 - 릴레이에서 받은 handle을 FCM 토큰별로 캐시해 재사용했다.
         *   폰 앱 초기화·릴레이 데이터 유실 등으로 캐시된 handle이 죽어도 매 연결
         *   마다 죽은 handle을 Mac에 다시 등록해 알림이 영영 안 왔다(2026-11-01
         *   실제 발생 — 릴레이가 410 Gone으로 응답, 앱 재설치 후 재등록 실패).
         * 변경 후 정책 - 연결(앱 실행 포함, 자동 재연결 attach)마다 릴레이에서
         *   새 handle을 받아 등록한다(자가 치유). 릴레이 접근 실패 시에만 캐시된
         *   handle로 폴백하고, 둘 다 없으면 이번 등록을 건너뛴다(다음 attach에
         *   재시도).
         * 변경 이유 - "푸시 토큰 등록은 이런 일 없도록 앱 실행 시 확인하게 해라"
         *   는 사용자 요구(2026-11-01).
         * 영향 범위 - push 등록 절차만. 알림 표시·해제·payload 암호화는 불변.
         */
        val token = currentToken()
        val handle = runCatching { relayRegister(token) }
            .getOrNull()
            ?.also { store.saveHandle(token, it) }
            ?: store.handleFor(token)
            ?: throw IllegalStateException("push handle unavailable (relay failed, no cache)")
        val key = Base64.getEncoder().encodeToString(store.keyFor(macFingerprint))
        repository.command(
            "push.register",
            JSONObject().put("handle", handle).put("key", key),
            COMMAND_TIMEOUT_MS,
        )
    }

    /** A build without google-services.json has no Firebase; the Mac still has to hear the rest. */
    private fun setFirebaseAutoInit(enabled: Boolean) {
        runCatching { FirebaseMessaging.getInstance().isAutoInitEnabled = enabled }
    }

    private suspend fun fcmToken(): String = suspendCancellableCoroutine { continuation ->
        FirebaseMessaging.getInstance().token.addOnCompleteListener { task ->
            val token = task.result.takeIf { task.isSuccessful }
            if (token != null) continuation.resume(token)
            else continuation.resumeWithException(task.exception ?: IllegalStateException("no FCM token"))
        }
    }

    private suspend fun relayRegister(token: String): String = withContext(Dispatchers.IO) {
        val body = JSONObject().put("token", token).toString().toByteArray()
        val connection = URL(RELAY_REGISTER_URL).openConnection() as HttpURLConnection
        try {
            connection.requestMethod = "POST"
            connection.connectTimeout = 10_000
            connection.readTimeout = 10_000
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", "application/json")
            connection.setFixedLengthStreamingMode(body.size)
            connection.outputStream.use { it.write(body) }
            val status = connection.responseCode
            if (status != 200) throw IllegalStateException("relay answered $status")
            val reply = connection.inputStream.bufferedReader().use { it.readText() }
            JSONObject(reply).optString("handle").takeIf { it.isNotEmpty() }
                ?: throw IllegalStateException("relay gave no handle")
        } finally {
            connection.disconnect()
        }
    }
}
