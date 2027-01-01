package com.getbeamlink.terminal

import android.Manifest
import android.content.Context
import android.os.Looper
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import com.getbeamlink.BeamLinkTheme
import com.getbeamlink.R
import com.getbeamlink.protocol.ControlMessage
import com.getbeamlink.protocol.ControlMessageType
import com.getbeamlink.push.PushCrypto
import com.getbeamlink.push.PushReceiver
import com.getbeamlink.push.PushStore
import com.getbeamlink.ui.AlertInboxButton
import com.getbeamlink.ui.AlertInboxContent
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Past agent alerts stay on the phone, however they came. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AlertInboxTest {
    @get:Rule
    val compose = createComposeRule()

    private val context: Context = RuntimeEnvironment.getApplication()
    private val notifications = TerminalNotifications(context)

    @Before
    fun setUp() {
        AgentPopups.reset()
        AlertInbox.reset()
        shadowOf(RuntimeEnvironment.getApplication()).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        notifications.ensureChannels()
    }

    @After
    fun tearDown() {
        AgentPopups.reset()
        AlertInbox.reset()
    }

    private fun entries() = AlertInbox.entries(context).value
    private fun names() = entries().map { it.name }

    private fun changed(id: String, status: AgentStatus, name: String = id) = notifications.onAgentTransition(
        TerminalInfo(id = id, label = "", paneId = "p", command = null, cols = 80, rows = 24, controllerAttached = false, agent = "claude", title = name),
        status,
        "AA:BB",
    )

    private fun push(json: String): Boolean {
        val (ciphertext, nonce) = PushCrypto.seal(PushStore(context).keyFor("AA:BB"), json)
        return PushReceiver.show(context, mapOf("v" to "1", "c" to ciphertext, "n" to nonce))
    }

    private fun pushed(id: String, status: String, at: Long) =
        push("""{"v":1,"mac":"aabb","terminalId":"$id","agent":"claude","name":"$id","status":"$status","at":$at}""")

    private fun add(id: String, now: Long = System.currentTimeMillis(), mac: String = "AA:BB") =
        AlertInbox.add(context, id, mac, "Claude", id, AgentStatus.DONE, null, now)

    @Test
    fun everyAlertIsKeptWhereverItWasShown() {
        AgentPopups.appInFront = true
        changed("popup", AgentStatus.BLOCKED)
        AgentPopups.appInFront = false
        changed("system", AgentStatus.IDLE)
        pushed("push", "blocked", 1_000)
        shadowOf(RuntimeEnvironment.getApplication()).denyPermissions(Manifest.permission.POST_NOTIFICATIONS)
        changed("unseen", AgentStatus.DONE)
        changed("working", AgentStatus.WORKING)
        push("""{"v":1,"kind":"custom","mac":"aabb","title":"build failed"}""")

        assertEquals(listOf("unseen", "push", "system", "popup"), names())
        assertEquals(listOf(AgentStatus.DONE, AgentStatus.BLOCKED, AgentStatus.DONE, AgentStatus.BLOCKED), entries().map { it.status })
        assertTrue(entries().all { it.unread })
    }

    @Test
    fun theSameNewsOverBothWaysIsOneEntry() {
        shadowOf(RuntimeEnvironment.getApplication()).denyPermissions(Manifest.permission.POST_NOTIFICATIONS)
        changed("w5", AgentStatus.DONE)
        pushed("w5", "idle", 1_000)
        assertEquals(listOf("w5"), names())

        pushed("w6", "blocked", 2_000)
        changed("w6", AgentStatus.BLOCKED)
        assertEquals(listOf("w6", "w5"), names())

        changed("w6", AgentStatus.DONE)
        changed("w6", AgentStatus.BLOCKED)
        assertEquals("other news of the session", 4, names().size)
    }

    @Test
    fun theyOutliveTheProcessButNotAWeekOrAHundred() {
        val now = System.currentTimeMillis()
        add("old", now - AlertInbox.KEEP_MS + 60_000)
        add("new", now)
        val saved = entries()
        AlertInbox.reset()
        assertEquals(saved, entries())
        add("later", now + 120_000)
        assertEquals(listOf("later", "new"), names())

        repeat(AlertInbox.MAX_ENTRIES + 5) { add("s$it", now + 130_000) }
        assertEquals(AlertInbox.MAX_ENTRIES, entries().size)
        assertEquals("s104", names().first())
        assertEquals(AlertInbox.MAX_ENTRIES, entries().map { it.id }.distinct().size)
    }

    @Test
    fun aSessionSeenHereOrOnTheMacIsRead() {
        changed("w5", AgentStatus.BLOCKED)
        changed("w6", AgentStatus.BLOCKED)
        SessionViewing.enter(context, "w5", "aabb")
        SessionViewing.leave("w5", "aabb")
        assertEquals(listOf("w6"), entries().filter { it.unread }.map { it.name })

        pushed("w7", "blocked", 1_000)
        pushed("w7", "idle", 3_000)
        push("""{"v":1,"kind":"clear","mac":"aabb","terminalId":"w7","at":2000}""")
        assertEquals("raised after it was seen", listOf(3_000L), entries().filter { it.unread && it.name == "w7" }.map { it.macTime })
    }

    @Test
    fun whatHappenedInTheSessionOnScreenIsNoNewsAfterLeavingIt() {
        AgentPopups.appInFront = true
        SessionViewing.enter(context, "w5", "AA:BB")
        // Watched, the connection calls a finish idle; its push says done.
        changed("w5", AgentStatus.IDLE)
        SessionViewing.leave("w5", "AA:BB")
        assertFalse(pushed("w5", "done", 1_000))
        AgentPopups.appInFront = false
        assertFalse("nor a system alert", pushed("w5", "done", 1_000))
        assertEquals(emptyList<String>(), names())
        assertNull(AgentPopups.current.value)

        assertTrue("it asks: that is news", pushed("w5", "blocked", 2_000))
        assertEquals(listOf("w5"), names())
    }

    @Test
    fun anAgentThatWorksAgainHasItsAnswer() {
        AgentPopups.appInFront = true
        val repository = TerminalRepository(notifications)
        fun says(id: String, status: String) {
            repository.onControlMessage(
                ControlMessage(
                    type = ControlMessageType.TERMINAL_EVENT,
                    terminalPayload = JSONObject().put("type", "agent.status").put("terminalId", id).put("agent", "claude")
                        .put("title", id).put("status", status).toString(),
                ),
            )
            shadowOf(Looper.getMainLooper()).idle()
        }
        repository.attach(
            TerminalRepository.CommandSender { message ->
                val rows = JSONArray(listOf("w5", "w6").map { JSONObject().put("terminalId", it).put("status", "working") })
                repository.onControlMessage(
                    ControlMessage(
                        type = ControlMessageType.TERMINAL_RESPONSE,
                        requestId = message.requestId,
                        terminalPayload = JSONObject().put("ok", true).put("data", JSONObject().put("terminals", rows)).toString(),
                    ),
                )
            },
            hostFingerprint = "AA:BB",
        )
        try {
            kotlinx.coroutines.runBlocking { repository.refreshTerminals() }
            says("w6", "blocked")
            says("w5", "blocked")
            assertEquals(2, entries().count { it.unread })

            says("w5", "working")
            assertEquals(listOf("w6"), entries().filter { it.unread }.map { it.name })
            assertNull("its popup too", AgentPopups.current.value)

            // Only a push this time, as with the app behind: asking again is news though the last time was just now.
            assertTrue(pushed("w5", "blocked", 5_000))
        } finally {
            repository.detach()
        }
    }

    @Test
    fun aRemovedMacTakesItsAlertsAlong() {
        add("w5")
        add("w5", mac = "CC:DD")
        AlertInbox.forget(context, "aa:bb")
        assertEquals(listOf<String?>("CC:DD"), entries().map { it.macFingerprint })
    }

    @Test
    fun onlyThePressedSessionIsReadAndNewOnesJoinTheListWithoutAPopup() {
        val opened = mutableListOf<String>()
        add("first")
        add("second", mac = "CC:DD")
        compose.setContent {
            BeamLinkTheme {
                Column {
                    AlertInboxButton {}
                    AlertInboxContent(macName = { "Mini".takeIf { _ -> it == "CC:DD" } }, onOpen = { opened += it.terminalId })
                }
            }
        }
        compose.waitForIdle()
        compose.onNodeWithText("Mini", substring = true).assertIsDisplayed()
        assertTrue("opening the list reads nothing", entries().all { it.unread })
        compose.onNodeWithContentDescription(context.getString(R.string.alerts) + ", " + context.getString(R.string.alerts_unread, 2)).assertIsDisplayed()

        AgentPopups.appInFront = true
        compose.runOnIdle { changed("third", AgentStatus.BLOCKED) }
        compose.waitForIdle()
        assertNull(AgentPopups.current.value)
        compose.onNodeWithText("third").assertIsDisplayed().performClick()
        assertEquals(listOf("third"), opened)
        assertEquals(listOf("second", "first"), entries().filter { it.unread }.map { it.name })

        compose.onNodeWithText("second").performTouchInput { swipeLeft() }
        compose.waitUntil(5_000) { names() == listOf("third", "first") }
        compose.onNodeWithText(context.getString(R.string.alerts_clear)).performClick()
        compose.onNodeWithText(context.getString(R.string.alerts_none)).assertIsDisplayed()
        assertEquals(0, compose.onAllNodesWithText(context.getString(R.string.alerts_clear)).fetchSemanticsNodes().size)
        assertEquals(emptyList<String>(), names())
    }

    @Test
    fun theButtonCountsWhatIsUnread() {
        compose.setContent { BeamLinkTheme { AlertInboxButton {} } }
        add("w5")
        add("w6")
        compose.waitForIdle()
        compose.onNodeWithText("2", useUnmergedTree = true).assertExists()
        AlertInbox.markSeen(context, "w5", "AA:BB")
        compose.waitForIdle()
        compose.onNodeWithText("1", useUnmergedTree = true).assertExists()
        AlertInbox.markSeen(context, "w6", "AA:BB")
        compose.waitForIdle()
        assertEquals(0, compose.onAllNodesWithText("1", useUnmergedTree = true).fetchSemanticsNodes().size)
    }
}
