package com.getbeamlink.terminal

import android.Manifest
import android.app.NotificationManager
import android.content.Context
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.core.app.NotificationCompat
import androidx.lifecycle.Lifecycle
import androidx.test.ext.junit.rules.ActivityScenarioRule
import com.getbeamlink.BeamLinkTheme
import com.getbeamlink.SharedFileDownloadCoordinator
import com.getbeamlink.protocol.ControlMessage
import com.getbeamlink.protocol.ControlMessageType
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.util.concurrent.CopyOnWriteArrayList

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
// The session screen hosts a real TerminalView: it needs real font metrics.
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SessionViewingTest {
    @get:Rule
    val compose = createComposeRule()

    private val context: Context = RuntimeEnvironment.getApplication()
    private val manager = context.getSystemService(NotificationManager::class.java)
    private val notifications = TerminalNotifications(context)
    private val requests = CopyOnWriteArrayList<JSONObject>()
    private lateinit var sender: TerminalRepository.CommandSender

    @Before
    fun setUp() {
        shadowOf(RuntimeEnvironment.getApplication()).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        notifications.ensureChannels()
    }

    @After
    fun tearDown() {
        SessionOpenRequests.clear()
    }

    private fun alert(terminalId: String, mac: String) =
        notifications.show(terminalId, "claude", "api", AgentStatus.BLOCKED, mac)

    private fun shownTags() = manager.activeNotifications.map { it.tag }.toSet()

    /** An older Mac: it lists w5 and refuses every `app.call`. */
    private fun connectedRepository(): TerminalRepository {
        val repository = TerminalRepository(notifications)
        sender = TerminalRepository.CommandSender { message ->
            val body = message.terminalPayload?.let(::JSONObject) ?: return@CommandSender
            requests += body
            val reply = when (body.optString("type")) {
                "app.call" -> JSONObject().put("ok", false)
                    .put("error", JSONObject().put("code", "UNKNOWN_METHOD").put("message", "unknown app method"))
                "terminal.list" -> JSONObject().put("ok", true).put(
                    "data",
                    JSONObject().put(
                        "terminals",
                        JSONArray().put(JSONObject().put("terminalId", "w5").put("label", "api")),
                    ),
                )
                else -> JSONObject().put("ok", true).put("data", JSONObject())
            }
            repository.onControlMessage(
                ControlMessage(
                    type = ControlMessageType.TERMINAL_RESPONSE,
                    requestId = message.requestId,
                    terminalPayload = reply.toString(),
                ),
            )
        }
        repository.attach(sender, hostFingerprint = "AA:BB")
        return repository
    }

    private fun seen() = requests.filter { it.optString("method") == AgentSeen.METHOD }

    @Test
    fun cancelMatchesTheFingerprintHoweverItIsWritten() {
        alert("w5", "AA:BB")
        alert("w5", "aabb")
        alert("w15", "AA:BB")
        alert("w5", "CC:DD")
        notifications.showCustom("build failed", null, "AA:BB")

        notifications.cancel("w5", "aA-bB")
        assertEquals(
            setOf("agent:AA:BB:w15", "agent:CC:DD:w5", TerminalNotifications.customTag("build failed", "AA:BB")),
            shownTags(),
        )
    }

    @Test
    fun theGroupSummaryGoesWithItsLastAlert() {
        fun post(tag: String, summary: Boolean) = manager.notify(
            tag,
            TerminalNotifications.NOTIFICATION_ID,
            NotificationCompat.Builder(context, TerminalNotifications.CHANNEL_DONE)
                .setSmallIcon(android.R.drawable.stat_notify_chat)
                .setGroup("agents")
                .setGroupSummary(summary)
                .build(),
        )
        post("summary", true)
        post(TerminalNotifications.tag("w5", "AA:BB"), false)
        post(TerminalNotifications.tag("w6", "AA:BB"), false)

        notifications.cancel("w5", "AA:BB")
        assertEquals(setOf("summary", "agent:AA:BB:w6"), shownTags())
        notifications.cancel("w6", "AA:BB")
        assertEquals(emptySet<String>(), shownTags())
    }

    @Test
    fun openingAndReturningToASessionClearsItsAlertAndTellsTheMacOnce() {
        alert("w5", "aabb")
        alert("w6", "AA:BB")
        val repository = connectedRepository()
        val request = SessionOpenRequests.post("w5", "AA:BB")!!
        compose.setContent {
            BeamLinkTheme {
                TerminalWorkspaceScreen(
                    repository = repository,
                    downloadCoordinator = SharedFileDownloadCoordinator(),
                    openRequest = request,
                    onBack = {},
                )
            }
        }
        compose.waitUntil(timeoutMillis = 5_000) { seen().isNotEmpty() }
        compose.waitForIdle()
        assertEquals(setOf("agent:AA:BB:w6"), shownTags())
        assertEquals(1, seen().size)
        assertEquals("app.call", seen()[0].getString("type"))
        assertEquals("w5", seen()[0].getJSONObject("params").getString("terminalId"))
        // The old Mac's refusal is not an error to show.
        assertEquals(null, repository.state.value.lastError)

        // In view: its own state change raises no alert.
        val info = repository.state.value.terminals.first { it.id == "w5" }
        notifications.onAgentTransition(info, AgentStatus.DONE, "AA:BB")
        assertEquals(setOf("agent:AA:BB:w6"), shownTags())

        // In the background it does; coming back clears it and tells the Mac once more.
        val scenario = ((compose as AndroidComposeTestRule<*, *>).activityRule as ActivityScenarioRule<*>).scenario
        scenario.moveToState(Lifecycle.State.STARTED)
        assertFalse(SessionViewing.isViewing("w5", "AA:BB"))
        notifications.onAgentTransition(info, AgentStatus.DONE, "AA:BB")
        assertTrue("agent:AA:BB:w5" in shownTags())
        scenario.moveToState(Lifecycle.State.RESUMED)
        compose.waitUntil(timeoutMillis = 5_000) { seen().size == 2 }
        compose.waitForIdle()
        assertEquals(setOf("agent:AA:BB:w6"), shownTags())
        assertEquals(2, seen().size)

        // Without a connection the session is not in view.
        repository.detach()
        compose.waitForIdle()
        assertFalse(SessionViewing.isViewing("w5", "AA:BB"))
    }
}
