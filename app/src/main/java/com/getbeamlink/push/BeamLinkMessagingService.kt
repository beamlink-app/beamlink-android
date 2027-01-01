package com.getbeamlink.push

import android.content.Context
import com.getbeamlink.terminal.SessionViewing
import com.getbeamlink.terminal.TerminalHub
import com.getbeamlink.terminal.TerminalNotifications
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage

/**
 * Agent alerts that arrive while the app is closed. The data is sealed by the
 * Mac; it is opened here and shown exactly like the in-app alert, so a tap
 * takes the same route (that Mac, that session).
 */
class BeamLinkMessagingService : FirebaseMessagingService() {
    override fun onMessageReceived(message: RemoteMessage) {
        PushReceiver.show(this, message.data)
    }

    override fun onNewToken(token: String) {
        PushStore(this).forgetHandle()
        // The Macs we are on now learn the new handle at once; others on their next connection.
        TerminalHub.repositories().forEach { PushRegistration.registerAttached(this, it) }
    }
}

/*
 * 푸시 알림 보여 주기
 *
 * 변경 전 정책 - Mac의 "테스트 알림"(kind=test)은 세션 없이 "알림이 이 폰으로 와요"로 띄우고,
 *   에이전트 알림은 앱이 연결 중일 때 직접 띄운 알림과 같은 세션·같은 내용이 1분 안에 다시 오면
 *   건너뛰었다. 세션이 없는 그 밖의 알림은 버렸다.
 * 변경 후 정책 - 위는 그대로이고, Mac의 프로그램이 띄운 알림(kind=custom, herdr
 *   notification.show)은 보낸 제목·본문 그대로 띄운다. 세션이 없으니 누르면 앱이 열린다.
 * 변경 이유 - Mac이 herdr의 알림을 폰 푸시로 보내게 되면서(2026-11-11), 스크립트가 띄운
 *   알림도 폰에서 보이게.
 * 영향 범위 - 푸시로 온 알림만. 앱이 직접 띄우는 알림은 그대로다.
 */
object PushReceiver {
    private const val DUPLICATE_WINDOW_MS = 60_000L

    /*
     * 푸시를 보낸 Mac 확인
     *
     * 변경 전 정책 - 저장된 모든 Mac 키로 차례로 열어 보고, 열리면 내용의 "mac"이 누구든 그대로
     *   믿고 띄웠다(탭하면 그 "mac"으로 연결). 폰에서 지운 Mac의 키도 남아 있어 그 Mac의 알림이
     *   계속 떴다.
     * 변경 후 정책 - 연 키가 만들어진 Mac과 내용의 "mac"이 같을 때만 띄운다(대소문자·구분자 무시).
     *   폰에서 Mac을 지우면 그 Mac 키도 지워져(MainActivity 기기 삭제) 그 Mac의 알림은 열리지 않는다.
     * 변경 이유 - 페어링된 Mac A가 Mac B인 척 알림을 보내 탭을 B로 보내는 것을 막고, 지운 Mac에서
     *   알림이 오지 않게(Muxy 푸시처럼 키와 보낸 컴퓨터를 묶는다).
     * 영향 범위 - 푸시로 온 알림만. Mac 형식·중계는 그대로다. 지운 Mac이 계속 보내는 푸시는 버려진다.
     */
    /** Opens and shows one alert; false when nothing was shown (not ours, a clear, outdated, in view, already up). */
    fun show(context: Context, data: Map<String, String>): Boolean {
        val ciphertext = data["c"] ?: return false
        val nonce = data["n"] ?: return false
        val (sealer, plain) = PushCrypto.open(PushStore(context).keysByMac(), ciphertext, nonce) ?: return false
        // Each Mac speaks only for itself: its key opens only alerts that name it.
        if (!PushPayload.isFrom(plain, sealer)) return false
        val notifications = TerminalNotifications(context.applicationContext)
        /*
         * 확인한 세션의 알림 정리
         *
         * 변경 전 정책 - 푸시는 알림을 띄우기만 했다. 다른 곳에서 확인한 세션의 알림이 폰에 남았고, 늦게
         *   도착한 옛 알림도 그대로 떴다.
         * 변경 후 정책 - kind=clear 는 알림 없이 그 세션의 알림을 지우고 확인 시각(at)을 저장한다. 알림의
         *   at 이 그 세션의 마지막 확인 시각보다 오래됐으면 버린다(at 이 없으면 예전처럼 띄운다). 지금 보고
         *   있는 세션의 알림도 띄우지 않는다.
         * 변경 이유 - 푸시는 순서대로 오지 않으므로, 지운 알림이 뒤늦게 다시 뜨지 않게 시각으로 가린다.
         * 영향 범위 - 세션이 있는 에이전트 알림만. 시험 알림·프로그램 알림과 보낸 Mac 확인은 그대로다.
         */
        PushPayload.parseClear(plain)?.let { clear ->
            clear.at?.let { PushStore(context).saveCleared(clear.macFingerprint, clear.terminalId, it) }
            notifications.cancel(clear.terminalId, clear.macFingerprint, upTo = clear.at)
            return false
        }
        notifications.ensureChannels()
        if (PushPayload.isTest(plain)) {
            notifications.showTest()
            return true
        }
        PushPayload.parseCustom(plain)?.let { custom ->
            notifications.showCustom(custom.title, custom.body, custom.macFingerprint)
            return true
        }
        val payload = PushPayload.parse(plain) ?: return false
        if (SessionViewing.isViewing(payload.terminalId, payload.macFingerprint)) return false
        val clearedAt = PushStore(context).clearedAt(payload.macFingerprint, payload.terminalId)
        if (payload.at != null && clearedAt != null && payload.at < clearedAt) return false
        if (notifications.isShowing(payload.terminalId, payload.macFingerprint, payload.status, DUPLICATE_WINDOW_MS)) {
            return false
        }
        notifications.show(
            terminalId = payload.terminalId,
            agent = payload.agent,
            displayName = payload.name,
            status = payload.status,
            macFingerprint = payload.macFingerprint,
            at = payload.at,
        )
        return true
    }
}
