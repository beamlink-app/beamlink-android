package com.getbeamlink

import android.Manifest
import android.app.Notification
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import java.io.File
import java.time.Duration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ScreenKeepAliveServiceTest {

    private fun started(alive: () -> Boolean): ScreenKeepAliveService {
        val controller = Robolectric.buildService(ScreenKeepAliveService::class.java)
        val service = controller.create().get()
        service.isLinkAlive = alive
        controller.startCommand(0, 1)
        return service
    }

    private fun idle(ms: Long) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))

    @Test
    fun onlyALiveScreenConnectionIsKeptAndARotationIsNotLeaving() {
        assertTrue(ScreenKeepAliveService.shouldKeepAlive(screenLinkConnected = true, changingConfigurations = false))
        assertFalse(ScreenKeepAliveService.shouldKeepAlive(screenLinkConnected = false, changingConfigurations = false))
        assertFalse(ScreenKeepAliveService.shouldKeepAlive(screenLinkConnected = true, changingConfigurations = true))
    }

    @Test
    fun aTerminalOnlyConnectionIsNeverKept() {
        // Only a screen connection is kept in the background.
        val source = File("src/main/java/com/getbeamlink/MainActivity.kt").readText()
        val onStop = source.substringAfter("Lifecycle.Event.ON_STOP -> {").substringBefore("Lifecycle.Event.ON_START ->")
        assertTrue(onStop.contains("!latestTerminalOnly.value"))
        assertTrue(onStop.contains("ScreenKeepAliveService.start(context, activeClient)"))
        assertFalse("no other place starts it", source.substringAfter("Lifecycle.Event.ON_START ->").contains("ScreenKeepAliveService.start("))
    }

    @Test
    fun theManifestLetsItRunAsAConnectedDevice() {
        // Without these, startForeground throws on Android 14+ and the connection is cut again.
        val context = ApplicationProvider.getApplicationContext<Context>()
        val requested = context.packageManager
            .getPackageInfo(context.packageName, PackageManager.GET_PERMISSIONS)
            .requestedPermissions.orEmpty().toSet()
        assertTrue(Manifest.permission.FOREGROUND_SERVICE in requested)
        assertTrue(Manifest.permission.FOREGROUND_SERVICE_CONNECTED_DEVICE in requested)
        assertTrue("the connectedDevice prerequisite", Manifest.permission.CHANGE_NETWORK_STATE in requested)
        val info = context.packageManager.getServiceInfo(ComponentName(context, ScreenKeepAliveService::class.java), 0)
        assertFalse(info.exported)
        assertEquals(ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE, info.foregroundServiceType)
    }

    @Test
    fun itRunsInTheForegroundWithAQuietOngoingNotification() {
        val service = started { true }
        val shadow = shadowOf(service)
        assertEquals(ScreenKeepAliveService.NOTIFICATION_ID, shadow.lastForegroundNotificationId)
        val notification = shadow.lastForegroundNotification
        assertEquals(ScreenKeepAliveService.CHANNEL_ID, notification.channelId)
        assertTrue("ongoing", notification.flags and Notification.FLAG_ONGOING_EVENT != 0)
        val text = notification.extras.getCharSequence(Notification.EXTRA_TEXT).toString()
        assertTrue("says when it ends: $text", text.contains("10 minutes"))
        val channel = service.getSystemService(NotificationManager::class.java)
            .getNotificationChannel(ScreenKeepAliveService.CHANNEL_ID)
        assertEquals(NotificationManager.IMPORTANCE_LOW, channel.importance)
        assertFalse(shadow.isStoppedBySelf)
    }

    @Test
    fun itEndsByItselfAfterTheTimeLimitEvenWhileConnected() {
        val service = started { true }
        idle(ScreenKeepAliveService.KEEP_ALIVE_MS - 10_000)
        assertFalse("still within the limit", shadowOf(service).isStoppedBySelf)
        idle(15_000)
        assertTrue(shadowOf(service).isStoppedBySelf)
    }

    @Test
    fun aBriefDropIsRiddenOutButAConnectionThatStaysDownEndsIt() {
        var alive = true
        val service = started { alive }
        alive = false
        idle(30_000)
        alive = true
        idle(10_000)
        assertFalse("a drop that came back keeps it", shadowOf(service).isStoppedBySelf)
        alive = false
        idle(ScreenKeepAliveService.DETACHED_GRACE_MS - 10_000)
        assertFalse("not down long enough yet", shadowOf(service).isStoppedBySelf)
        idle(2 * ScreenKeepAliveService.CHECK_INTERVAL_MS + 10_000)
        assertTrue(shadowOf(service).isStoppedBySelf)
    }
}
