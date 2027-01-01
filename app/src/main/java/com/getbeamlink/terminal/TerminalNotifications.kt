package com.getbeamlink.terminal

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.core.content.ContextCompat
import com.getbeamlink.AppText
import com.getbeamlink.MainActivity
import com.getbeamlink.R
import com.getbeamlink.push.PushPayload

/**
 * Local notifications for agent attention (guide §35).
 *
 * 정책: 앱이 백그라운드일 때 coding agent의 상태가
 * working → blocked(입력 필요) 또는 working → idle/done(작업 종료)로
 * 바뀔 때만 알린다. terminal 출력마다 notify하지 않는다 — notification
 * spam은 알림 무시를 낳는다.
 * 영향 범위: POST_NOTIFICATIONS 거부 시 조용히 no-op (crash 금지).
 */
class TerminalNotifications(private val context: Context) {

    companion object {
        const val CHANNEL_ATTENTION = "beamlink_agent_attention"
        const val CHANNEL_DONE = "beamlink_agent_done"
        /** One notification per session: the tag tells them apart. */
        const val NOTIFICATION_ID = 1
        const val TEST_TAG = "push:test"

        fun tag(terminalId: String, macFingerprint: String?): String =
            "agent:${macFingerprint ?: "-"}:$terminalId"

        /** When the Mac raised the alert (epoch ms); absent on alerts the app raised itself. */
        private const val EXTRA_AT = "com.getbeamlink.alert_at"

        /** Whether [tag] is this session's alert, however the fingerprint was written (case, separators). */
        internal fun isTagOf(tag: String?, terminalId: String, macFingerprint: String): Boolean {
            val end = ":$terminalId"
            if (tag == null || !tag.startsWith("agent:") || !tag.endsWith(end)) return false
            val named = tag.removePrefix("agent:").removeSuffix(end)
            return PushPayload.fingerprintId(named) == PushPayload.fingerprintId(macFingerprint)
        }

        /** The same title from the same Mac replaces the earlier one instead of piling up. */
        fun customTag(title: String, macFingerprint: String): String =
            "custom:$macFingerprint:${title.hashCode()}"
    }

    private val manager: NotificationManager?
        get() = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager

    /** Read per use: alerts can be posted without an Activity, and the app language can change. */
    private val texts: Context get() = AppText.localized(context)

    /** Creates the channels, or renames them (same id) after the app language changed. */
    fun ensureChannels() {
        val manager = manager ?: return
        val texts = texts
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_ATTENTION, texts.getString(R.string.agent_channel_attention), NotificationManager.IMPORTANCE_HIGH)
                .apply { description = texts.getString(R.string.agent_channel_attention_description) }
        )
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_DONE, texts.getString(R.string.agent_channel_done), NotificationManager.IMPORTANCE_DEFAULT)
                .apply { description = texts.getString(R.string.agent_channel_done_description) }
        )
    }

    /*
     * 알림 탭으로 세션 열기
     *
     * 변경 전 정책 - 탭 intent에 세션 id만 실었고(NEW_TASK|CLEAR_TOP), 알림 id를 매번
     *   무작위로 골라 같은 세션 알림이 계속 쌓였다. 앱이 떠 있을 때 누르면 그 탭을 받을
     *   곳이 없었다.
     * 변경 후 정책 - Mac 인증서 fingerprint도 함께 싣고, SINGLE_TOP을 더해 떠 있는
     *   화면이 onNewIntent로 받는다. 알림은 (Mac, 세션)마다 tag 하나로 교체되고, 탭
     *   PendingIntent도 같은 tag로 구분해 다른 세션 알림의 extra를 덮지 않는다.
     * 변경 이유 - 알림을 누르면 그 Mac에 다시 붙어 해당 세션까지 바로 열려야 한다.
     * 영향 범위 - 에이전트 상태 알림의 모양(교체)과 탭 동작. 채널·문구·조건은 그대로다.
     */
    fun onAgentTransition(info: TerminalInfo, status: AgentStatus, macFingerprint: String? = null) {
        // The session on screen needs no alert (SessionViewing).
        if (SessionViewing.isViewing(info.id, macFingerprint)) {
            AgentPopups.noteSeen(info.id, macFingerprint, status)
            return
        }
        show(info.id, info.agent, info.displayName, status, macFingerprint)
    }

    /*
     * 이미 본 일과 답한 일의 알림
     *
     * 변경 전 정책 - 보고 있는 세션에서 생긴 일은 알리지 않기만 했다. 바로 나가면 몇 초 늦게 온 그 일의 푸시가 새
     *   알림으로 떴다. 답을 해서 에이전트가 다시 일해도 Mac 이 보내는 지우기 푸시가 와야 알림이 사라졌다.
     * 변경 후 정책 - 보면서 지나간 일은 본 것으로 적어 두어 그 푸시를 버린다([AgentPopups.noteSeen]). 연결에서 에이전트가
     *   다시 일하기 시작한 것을 보면 그 세션의 알림을 바로 지우고 알림함에서는 읽은 것으로 한다. Mac 의 지우기와 같은
     *   기준이다.
     * 변경 이유 - 확인하거나 답한 알림이 알림함의 숫자에 남지 않게 한다.
     * 영향 범위 - 에이전트의 입력 필요·작업 종료. 연결이 없을 때는 전처럼 Mac 의 지우기 푸시로 지운다.
     */
    fun onWorkingAgain(terminalId: String, macFingerprint: String) {
        cancel(terminalId, macFingerprint)
        AgentPopups.forget(terminalId, macFingerprint)
    }

    /*
     * 세션 알림 지우기
     *
     * 변경 전 정책 - 앱이 알림을 지우는 일이 없었다. 누르거나 직접 지울 때까지 남았다.
     * 변경 후 정책 - (Mac, 세션)의 알림을 지운다. 떠 있는 알림의 tag 를 지문 표기(대소문자·구분자)를
     *   무시하고 견준다. [upTo] 가 있으면 그 시각보다 나중에 생긴 알림은 남긴다(시각을 모르는 알림은
     *   지운다). 지운 알림의 묶음에 남은 알림이 없으면 묶음 요약도 지운다.
     * 변경 이유 - 이미 확인한 세션의 알림이 알림창에 남지 않게 한다.
     * 영향 범위 - 에이전트 상태 알림만. 시험 알림·프로그램 알림은 건드리지 않는다.
     */
    fun cancel(terminalId: String, macFingerprint: String, upTo: Long? = null) {
        AgentPopups.dismiss(terminalId, macFingerprint, upTo)
        AlertInbox.markSeen(context, terminalId, macFingerprint, upTo)
        val manager = manager ?: return
        val active = manager.activeNotifications.orEmpty().toList()
        val gone = active.filter { shown ->
            val at = shown.notification.extras.getLong(EXTRA_AT, 0L)
            isTagOf(shown.tag, terminalId, macFingerprint) && (upTo == null || at <= upTo)
        }
        gone.forEach { manager.cancel(it.tag, it.id) }
        val left = active - gone.toSet()
        gone.map { it.groupKey }.distinct().forEach { group ->
            val (summaries, children) = left.filter { it.groupKey == group }
                .partition { it.notification.flags and Notification.FLAG_GROUP_SUMMARY != 0 }
            if (children.isEmpty()) summaries.forEach { manager.cancel(it.tag, it.id) }
        }
    }

    /*
     * 앱을 보고 있을 때의 알림
     *
     * 변경 전 정책 - 앱을 보고 있어도 시스템 알림을 띄웠다. 작업 종료는 알림창에만 쌓여 보고 있으면 알기 어려웠다.
     * 변경 후 정책 - 앱이 앞에 있으면 시스템 알림 없이 앱 안 팝업만 띄운다([AgentPopups]). 앱이 뒤에 있거나 화면이 꺼져
     *   있으면 예전처럼 시스템 알림이다.
     * 변경 이유 - 앱을 보는 동안 시스템 알림과 앱이 겹치지 않고, 누르면 그 세션으로 바로 가야 한다.
     * 영향 범위 - 에이전트의 입력 필요·작업 종료. 팝업은 알림 권한이 없어도 뜬다. 시험 알림과 Mac 의 프로그램이 띄운
     *   알림은 그대로 시스템 알림이다.
     */
    /** Posts (or replaces) the alert for one session; push alerts land here too. [at]: when the Mac raised it. */
    fun show(
        terminalId: String,
        agent: String?,
        displayName: String,
        status: AgentStatus,
        macFingerprint: String?,
        at: Long? = null,
    ) {
        val body = bodyFor(status) ?: return
        // Kept whether or not it can be posted: the list needs no permission.
        AlertInbox.add(context, terminalId, macFingerprint, agentName(agent), displayName, status, at)
        if (AgentPopups.appInFront) {
            AgentPopups.show(terminalId, macFingerprint, agentName(agent), displayName, status, at)
            return
        }
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        val title = "${agentName(agent)} · $displayName"
        val channelId = channelFor(status)
        val tag = tag(terminalId, macFingerprint)
        val tapIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(MainActivity.EXTRA_TERMINAL_ID, terminalId)
            if (macFingerprint != null) putExtra(MainActivity.EXTRA_MAC_FINGERPRINT, macFingerprint)
        }
        val pendingIntent = PendingIntent.getActivity(
            context, tag.hashCode(), tapIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val notification: Notification = androidx.core.app.NotificationCompat.Builder(context, channelId)
            .setSmallIcon(android.R.drawable.stat_notify_chat)
            .setContentTitle(title)
            .setContentText(body)
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .apply { if (at != null) addExtras(Bundle().apply { putLong(EXTRA_AT, at) }) }
            .build()
        manager?.notify(tag, NOTIFICATION_ID, notification)
    }

    /** The same alert for this session is already up, or was shown inside the app (within [withinMs]). */
    fun isShowing(terminalId: String, macFingerprint: String?, status: AgentStatus, withinMs: Long): Boolean {
        if (AgentPopups.wasShown(terminalId, macFingerprint, status, withinMs)) return true
        val tag = tag(terminalId, macFingerprint)
        if (bodyFor(status) == null) return false
        // The channel tells the state apart; the text depends on the language it was posted in.
        val channelId = channelFor(status)
        val now = System.currentTimeMillis()
        return manager?.activeNotifications.orEmpty().any { shown ->
            // `when` is when we built it (never overridden), the same on every Android version.
            shown.tag == tag &&
                now - shown.notification.`when` < withinMs &&
                shown.notification.channelId == channelId
        }
    }

    /** The Mac's test alert: no session to open, the app's home is enough. */
    fun showTest() {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        val open = PendingIntent.getActivity(
            context,
            TEST_TAG.hashCode(),
            Intent(context, MainActivity::class.java).apply { flags = Intent.FLAG_ACTIVITY_NEW_TASK },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val notification = androidx.core.app.NotificationCompat.Builder(context, CHANNEL_DONE)
            .setSmallIcon(android.R.drawable.stat_notify_chat)
            .setContentTitle("BeamLink")
            .setContentText(texts.getString(R.string.agent_alert_test))
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        manager?.notify(TEST_TAG, NOTIFICATION_ID, notification)
    }

    /** A notification a program on the Mac asked for: its own words, no session to open. */
    fun showCustom(title: String, body: String?, macFingerprint: String) {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        val tag = customTag(title, macFingerprint)
        val open = PendingIntent.getActivity(
            context,
            tag.hashCode(),
            Intent(context, MainActivity::class.java).apply { flags = Intent.FLAG_ACTIVITY_NEW_TASK },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val notification = androidx.core.app.NotificationCompat.Builder(context, CHANNEL_DONE)
            .setSmallIcon(android.R.drawable.stat_notify_chat)
            .setContentTitle(title)
            .apply { if (body != null) setContentText(body) }
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        manager?.notify(tag, NOTIFICATION_ID, notification)
    }

    private fun bodyFor(status: AgentStatus): String? = when (status) {
        AgentStatus.BLOCKED -> texts.getString(R.string.agent_status_blocked)
        AgentStatus.IDLE, AgentStatus.DONE -> texts.getString(R.string.agent_alert_finished)
        else -> null
    }

    private fun channelFor(status: AgentStatus): String =
        if (status == AgentStatus.BLOCKED) CHANNEL_ATTENTION else CHANNEL_DONE

    private fun agentName(agent: String?): String =
        agent?.replaceFirstChar { it.uppercase() } ?: texts.getString(R.string.terminal)
}
