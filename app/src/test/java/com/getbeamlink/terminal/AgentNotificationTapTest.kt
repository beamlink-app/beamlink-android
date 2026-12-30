package com.getbeamlink.terminal

import android.Manifest
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.os.Looper
import org.robolectric.RuntimeEnvironment
import com.getbeamlink.MainActivity
import com.getbeamlink.protocol.ControlMessage
import com.getbeamlink.protocol.ControlMessageType
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [35])
class AgentNotificationTapTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private val manager = context.getSystemService(NotificationManager::class.java)
    private val notifications = TerminalNotifications(context)

    private fun terminal(id: String) = TerminalInfo(
        id = id,
        label = "api",
        paneId = "p-$id",
        command = null,
        cols = 80,
        rows = 24,
        controllerAttached = false,
        agent = "claude",
    )

    @Before
    fun setUp() {
        shadowOf(RuntimeEnvironment.getApplication()).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        notifications.ensureChannels()
    }

    @Test
    fun oneNotificationPerSessionAndMacThatReplacesItself() {
        notifications.onAgentTransition(terminal("w5"), AgentStatus.BLOCKED, "AA:BB")
        notifications.onAgentTransition(terminal("w5"), AgentStatus.DONE, "AA:BB")
        assertEquals(1, shadowOf(manager).allNotifications.size)

        // Same id on another Mac is another session.
        notifications.onAgentTransition(terminal("w5"), AgentStatus.BLOCKED, "CC:DD")
        notifications.onAgentTransition(terminal("w6"), AgentStatus.BLOCKED, "AA:BB")
        assertEquals(3, shadowOf(manager).allNotifications.size)
    }

    @Test
    fun aTapNamesTheMacAndSessionAndReachesARunningApp() {
        notifications.onAgentTransition(terminal("w5"), AgentStatus.BLOCKED, "AA:BB")
        notifications.onAgentTransition(terminal("w6"), AgentStatus.BLOCKED, "AA:BB")

        val w5 = shadowOf(manager).getNotification(TerminalNotifications.tag("w5", "AA:BB"), TerminalNotifications.NOTIFICATION_ID)
        val w6 = shadowOf(manager).getNotification(TerminalNotifications.tag("w6", "AA:BB"), TerminalNotifications.NOTIFICATION_ID)
        val tap = shadowOf(w5.contentIntent).savedIntent
        assertEquals("w5", tap.getStringExtra(MainActivity.EXTRA_TERMINAL_ID))
        assertEquals("AA:BB", tap.getStringExtra(MainActivity.EXTRA_MAC_FINGERPRINT))
        // SINGLE_TOP: a running activity gets onNewIntent instead of being recreated.
        assertTrue(tap.flags and Intent.FLAG_ACTIVITY_SINGLE_TOP != 0)
        assertTrue(tap.flags and Intent.FLAG_ACTIVITY_CLEAR_TOP != 0)
        // Each session keeps its own tap target (FLAG_UPDATE_CURRENT must not merge them).
        assertNotEquals(shadowOf(w5.contentIntent).requestCode, shadowOf(w6.contentIntent).requestCode)
        assertEquals("w6", shadowOf(w6.contentIntent).savedIntent.getStringExtra(MainActivity.EXTRA_TERMINAL_ID))
    }

    @Test
    fun theRepositoryRemembersWhichMacAndWhetherThisConnectionListed() = runBlocking {
        val repository = TerminalRepository()
        repository.attach(
            TerminalRepository.CommandSender { message ->
                val body = message.terminalPayload?.let(::JSONObject) ?: return@CommandSender
                val data = if (body.optString("type") == "terminal.list") {
                    JSONObject().put("terminals", JSONArray().put(JSONObject().put("terminalId", "w5")))
                } else {
                    JSONObject()
                }
                repository.onControlMessage(
                    ControlMessage(
                        type = ControlMessageType.TERMINAL_RESPONSE,
                        requestId = message.requestId,
                        terminalPayload = JSONObject().put("ok", true).put("data", data).toString(),
                    ),
                )
            },
            hostFingerprint = "AA:BB",
        )
        val attached = repository.state.value
        assertEquals("AA:BB", attached.hostFingerprint)
        assertNotEquals(attached.transportEpoch, attached.listedEpoch)

        val refresh = async(start = CoroutineStart.UNDISPATCHED) { repository.refreshTerminals() }
        val deadline = System.currentTimeMillis() + 5_000
        while (!refresh.isCompleted && System.currentTimeMillis() < deadline) {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(10)
        }
        refresh.await()
        val listed = repository.state.value
        assertEquals(listed.transportEpoch, listed.listedEpoch)
        assertEquals(SessionOpenRequest.Outcome.OPEN, SessionOpenRequest("w5", "aa:bb", 1).outcome(listed))

        // A new connection needs its own list before a tap trusts it.
        repository.detach()
        repository.attach(TerminalRepository.CommandSender { }, hostFingerprint = "AA:BB")
        assertEquals(SessionOpenRequest.Outcome.REFRESH, SessionOpenRequest("w5", "AA:BB", 2).outcome(repository.state.value))
        repository.detach()
    }
}
