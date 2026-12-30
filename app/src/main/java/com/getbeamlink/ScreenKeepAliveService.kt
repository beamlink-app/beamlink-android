package com.getbeamlink

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.getbeamlink.transport.TransportInterface
import com.getbeamlink.transport.TransportState
import java.lang.ref.WeakReference

/**
 * Keeps a Mac screen connection while the user is in another app.
 *
 * 변경 전 정책 - BeamLink에는 포그라운드 서비스가 없어, 앱이 화면을 떠나면 일반 백그라운드 앱이
 *   됐다. Android 17은 그런 앱의 네트워크를 화면을 떠난 지 5초 뒤 막는다(netpolicy
 *   blocked=APP_BACKGROUND, 방화벽 background 규칙). 연결은 16초 뒤 양쪽 무응답으로 끊기고,
 *   돌아오면 다시 연결해야 했다.
 * 변경 후 정책 - 화면(영상) 연결이 살아 있는 채로 앱이 화면을 떠나면 connectedDevice 포그라운드
 *   서비스를 띄운다. 포그라운드 서비스 앱은 백그라운드 차단의 예외(allowed=FOREGROUND)라 연결이
 *   남아, 돌아오면 바로 영상을 다시 받는다. 앱으로 돌아오면 바로 내리고, 최대 [KEEP_ALIVE_MS]
 *   동안만 유지하며, 연결이 [DETACHED_GRACE_MS] 넘게 끊겨 있으면 그 전에 스스로 끝낸다.
 *   터미널 전용 연결에는 쓰지 않는다: 백그라운드에서 끊긴 터미널은 돌아올 때 다시 붙는다.
 * 변경 이유 - 2026-11-08~09 S25(Android 17)에서 다섯 번 모두 앱을 떠난 지 4~5초 뒤 연결이 끊긴
 *   원인이 이 차단이었다. 유지는 화면 연결에만 적용한다(2026-11-09 결정).
 * 영향 범위 - 화면 연결 중 앱을 떠나는 경우만. 그동안 조용한 알림이 하나 뜬다. 터미널 전용 연결,
 *   앱이 화면에 있을 때는 그대로다. 최근 앱 목록에서 앱을 지우면 함께 끝난다(stopWithTask).
 */
class ScreenKeepAliveService : Service() {

    companion object {
        const val CHANNEL_ID = "beamlink_screen_connection"

        /** Separate from the agent alerts, which are tagged under TerminalNotifications.NOTIFICATION_ID. */
        const val NOTIFICATION_ID = 7101

        /** Covers stepping into another app for a while, not keeping the radio up all day. */
        const val KEEP_ALIVE_MS = 10 * 60_000L

        /** A link still down after this long in the background is not coming back by itself. */
        const val DETACHED_GRACE_MS = 60_000L

        internal const val CHECK_INTERVAL_MS = 5_000L

        private const val TAG = "BeamLinkKeepAlive"

        /** The link being kept; weak so a dropped client is never held alive by this. */
        @Volatile
        private var watched: WeakReference<TransportInterface>? = null

        /** Only a live screen connection is kept; a configuration change is not leaving the app. */
        fun shouldKeepAlive(screenLinkConnected: Boolean, changingConfigurations: Boolean): Boolean =
            screenLinkConnected && !changingConfigurations

        /** Called as the activity stops: leaving a visible activity is allowed to start one. */
        fun start(context: Context, link: TransportInterface) {
            watched = WeakReference(link)
            runCatching {
                ContextCompat.startForegroundService(context, Intent(context, ScreenKeepAliveService::class.java))
            }.onFailure { error ->
                // Refused (no exemption): the link is cut as before and reconnects on return.
                Log.w(TAG, "keep-alive start refused: $error")
            }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, ScreenKeepAliveService::class.java))
        }
    }

    /** Read on every check. Replaced in tests. */
    internal var isLinkAlive: () -> Boolean = { watched?.get()?.state == TransportState.CONNECTED }

    private val handler = Handler(Looper.getMainLooper())
    private var startedAt = 0L
    private var downSince: Long? = null

    private val check = object : Runnable {
        override fun run() {
            val now = SystemClock.elapsedRealtime()
            if (now - startedAt >= KEEP_ALIVE_MS) {
                finish("time limit")
                return
            }
            if (isLinkAlive()) {
                downSince = null
            } else {
                val since = downSince ?: now.also { downSince = it }
                if (now - since >= DETACHED_GRACE_MS) {
                    finish("screen link gone")
                    return
                }
            }
            handler.postDelayed(this, CHECK_INTERVAL_MS)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!enterForeground()) {
            stopSelf()
            return START_NOT_STICKY
        }
        startedAt = SystemClock.elapsedRealtime()
        downSince = null
        handler.removeCallbacks(check)
        handler.postDelayed(check, CHECK_INTERVAL_MS)
        Log.i(TAG, "keeping the screen connection while BeamLink is in the background")
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        handler.removeCallbacks(check)
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }

    private fun finish(reason: String) {
        Log.i(TAG, "keep-alive ends: $reason")
        stopSelf()
    }

    private fun enterForeground(): Boolean = try {
        ensureChannel()
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE
        } else {
            0
        }
        ServiceCompat.startForeground(this, NOTIFICATION_ID, buildNotification(), type)
        true
    } catch (error: RuntimeException) {
        // The system refused the type or the start: nothing to keep, and no crash for it.
        Log.w(TAG, "keep-alive could not enter the foreground: $error")
        false
    }

    /** Quiet: it only says the connection is being kept while BeamLink is in the background. */
    private fun ensureChannel() {
        val manager = getSystemService(NotificationManager::class.java) ?: return
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, getString(R.string.screen_keepalive_channel), NotificationManager.IMPORTANCE_LOW)
                .apply { description = getString(R.string.screen_keepalive_channel_description) }
        )
    }

    private fun buildNotification(): Notification {
        val open = PendingIntent.getActivity(
            this,
            NOTIFICATION_ID,
            Intent(this, MainActivity::class.java).apply {
                action = Intent.ACTION_MAIN
                addCategory(Intent.CATEGORY_LAUNCHER)
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val minutes = (KEEP_ALIVE_MS / 60_000L).toInt()
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_notify_sync_noanim)
            .setContentTitle(getString(R.string.screen_keepalive_title))
            .setContentText(resources.getQuantityString(R.plurals.screen_keepalive_text, minutes, minutes))
            .setContentIntent(open)
            .setOngoing(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .build()
    }
}
