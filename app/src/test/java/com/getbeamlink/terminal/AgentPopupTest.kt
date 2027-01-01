package com.getbeamlink.terminal

import android.Manifest
import android.app.NotificationManager
import android.content.Context
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import com.getbeamlink.BeamLinkTheme
import com.getbeamlink.R
import com.getbeamlink.push.PushCrypto
import com.getbeamlink.push.PushReceiver
import com.getbeamlink.push.PushStore
import com.getbeamlink.ui.AgentPopupHost
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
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

/** While the app is on screen an agent alert is a popup inside it, never a system notification. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AgentPopupTest {
    @get:Rule
    val compose = createComposeRule()

    private val context: Context = RuntimeEnvironment.getApplication()
    private val manager = context.getSystemService(NotificationManager::class.java)
    private val notifications = TerminalNotifications(context)
    private val opened = mutableListOf<String>()

    @Before
    fun setUp() {
        AgentPopups.reset()
        shadowOf(RuntimeEnvironment.getApplication()).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        notifications.ensureChannels()
        AgentPopups.appInFront = true
    }

    @After
    fun tearDown() = AgentPopups.reset()

    private fun terminal(id: String, name: String = "api") = TerminalInfo(
        id = id, label = name, paneId = "p-$id", command = null, cols = 80, rows = 24, controllerAttached = false, agent = "claude",
    )

    private fun changed(id: String, status: AgentStatus, name: String = "api") =
        notifications.onAgentTransition(terminal(id, name), status, "AA:BB")

    private fun push(json: String): Boolean {
        val (ciphertext, nonce) = PushCrypto.seal(PushStore(context).keyFor("AA:BB"), json)
        return PushReceiver.show(context, mapOf("v" to "1", "c" to ciphertext, "n" to nonce))
    }

    private fun pushed(id: String, status: String, at: Long) =
        push("""{"v":1,"mac":"aabb","terminalId":"$id","agent":"claude","name":"api","status":"$status","at":$at}""")

    private fun systemAlerts() = shadowOf(manager).allNotifications.size

    private fun show() = compose.setContent {
        BeamLinkTheme { AgentPopupHost(onOpen = { opened += it.terminalId }, otherMacName = { "Mini".takeIf { _ -> it.macFingerprint == "CC:DD" } }) }
    }

    private fun gone(name: String) {
        compose.waitUntil(5_000) { AgentPopups.current.value == null }
        compose.waitForIdle()
        assertEquals(0, compose.onAllNodesWithText(name).fetchSemanticsNodes().size)
    }

    @Test
    fun onScreenItIsAPopupAndInTheBackgroundASystemAlert() {
        changed("w5", AgentStatus.BLOCKED)
        assertEquals("w5", AgentPopups.current.value?.terminalId)
        assertEquals(0, systemAlerts())

        AgentPopups.appInFront = false
        changed("w6", AgentStatus.DONE)
        assertEquals(1, systemAlerts())
        assertEquals("the popup is not the one from the background", "w5", AgentPopups.current.value?.terminalId)
    }

    @Test
    fun aPopupNeedsNoNotificationPermissionAndOnlyNewsMakesOne() {
        shadowOf(RuntimeEnvironment.getApplication()).denyPermissions(Manifest.permission.POST_NOTIFICATIONS)
        changed("w5", AgentStatus.WORKING)
        assertNull(AgentPopups.current.value)
        changed("w5", AgentStatus.DONE)
        assertNotNull(AgentPopups.current.value)

        // The session being looked at needs none.
        AgentPopups.reset()
        AgentPopups.appInFront = true
        SessionViewing.enter(context, "w5", "AA:BB")
        try {
            changed("w5", AgentStatus.BLOCKED)
            assertNull(AgentPopups.current.value)
        } finally {
            SessionViewing.leave("w5", "AA:BB")
        }
    }

    @Test
    fun theSameNewsOverBothWaysShowsOnce() {
        // Seen on the connection, then the push of it: also when it was swiped away or the app left meanwhile.
        changed("w5", AgentStatus.BLOCKED)
        AgentPopups.dismiss(AgentPopups.current.value!!)
        assertFalse(pushed("w5", "blocked", at = 100))
        AgentPopups.appInFront = false
        assertFalse(pushed("w5", "blocked", at = 100))
        assertEquals(0, systemAlerts())
        assertNull(AgentPopups.current.value)

        // The push first, then the connection.
        AgentPopups.appInFront = true
        assertTrue(pushed("w6", "done", at = 100))
        AgentPopups.dismiss(AgentPopups.current.value!!)
        changed("w6", AgentStatus.DONE)
        assertNull(AgentPopups.current.value)

        // Asking again right after an answer is news.
        changed("w5", AgentStatus.BLOCKED)
        assertEquals("w5", AgentPopups.current.value?.terminalId)
    }

    @Test
    fun openingTheSessionOrSeeingItOnTheMacTakesItDown() {
        changed("w5", AgentStatus.BLOCKED)
        notifications.cancel("w6", "AA:BB")
        assertNotNull(AgentPopups.current.value)
        SessionViewing.enter(context, "w5", "aabb")
        SessionViewing.leave("w5", "aabb")
        assertNull(AgentPopups.current.value)

        assertTrue(pushed("w7", "blocked", at = 300))
        push("""{"v":1,"kind":"clear","mac":"AA:BB","terminalId":"w7","at":200}""")
        assertNotNull("raised after that", AgentPopups.current.value)
        push("""{"v":1,"kind":"clear","mac":"AA:BB","terminalId":"w7","at":301}""")
        assertNull(AgentPopups.current.value)
    }

    @Test
    fun theMacsTestAlertStaysASystemAlert() {
        push("""{"v":1,"kind":"test","mac":"AA:BB"}""")
        push("""{"v":1,"kind":"custom","mac":"AA:BB","title":"build failed"}""")
        assertEquals(2, systemAlerts())
        assertNull(AgentPopups.current.value)
    }

    @Test
    fun pressingItOpensTheSession() {
        show()
        changed("w5", AgentStatus.BLOCKED)
        compose.waitForIdle()
        compose.onNode(hasText("api") and hasText(context.getString(R.string.agent_status_blocked) + " · Claude"))
            .assertIsDisplayed().performClick()
        gone("api")
        assertEquals(listOf("w5"), opened)
    }

    @Test
    fun anAlertFromAnotherMacNamesIt() {
        show()
        notifications.onAgentTransition(terminal("w5"), AgentStatus.DONE, "CC:DD")
        compose.onNodeWithText(context.getString(R.string.agent_alert_finished) + " · Claude · Mini").assertIsDisplayed()
    }

    @Test
    fun swipingSidewaysOrUpOnlyTakesItDown() {
        show()
        changed("w5", AgentStatus.BLOCKED)
        compose.onNodeWithText("api").performTouchInput { swipeLeft() }
        gone("api")
        changed("w6", AgentStatus.DONE, name = "web")
        compose.onNodeWithText("web").performTouchInput { swipeUp(startY = bottom, endY = top - 60.dp.toPx()) }
        gone("web")
        assertEquals(emptyList<String>(), opened)
    }

    @Test
    fun aSmallNudgeBringsItBackAndANewAlertTakesItsPlace() {
        show()
        changed("w5", AgentStatus.BLOCKED)
        compose.onNodeWithText("api").performTouchInput { swipe(center, center + Offset(24.dp.toPx(), 0f), 200) }
        compose.waitForIdle()
        compose.onNodeWithText("api").assertIsDisplayed()

        changed("w6", AgentStatus.DONE, name = "web")
        compose.waitForIdle()
        compose.onNodeWithText("web").assertIsDisplayed()
        assertEquals(0, compose.onAllNodesWithText("api").fetchSemanticsNodes().size)
        assertEquals(emptyList<String>(), opened)
    }

    @Test
    fun leftAloneItGoesAway() {
        compose.mainClock.autoAdvance = false
        show()
        compose.mainClock.advanceTimeBy(100)
        changed("w5", AgentStatus.DONE)
        compose.mainClock.advanceTimeBy(4_000)
        compose.onNodeWithText("api").assertIsDisplayed()
        compose.mainClock.advanceTimeBy(4_000)
        assertNull(AgentPopups.current.value)
        assertEquals(0, compose.onAllNodesWithText("api").fetchSemanticsNodes().size)
    }
}
