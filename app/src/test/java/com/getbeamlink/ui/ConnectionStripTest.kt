package com.getbeamlink.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import com.getbeamlink.BeamLinkTheme
import com.getbeamlink.ConnectionState
import com.getbeamlink.R
import com.getbeamlink.model.PairedDevice
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ConnectionStripTest {
    @get:Rule
    val compose = createComposeRule()

    private fun text(id: Int) = RuntimeEnvironment.getApplication().getString(id)

    private var state by mutableStateOf(ConnectionState.CONNECTED)
    private var detail by mutableStateOf<String?>(null)
    private var canWake by mutableStateOf(false)
    private val requests = mutableListOf<WorkspaceRequest>()

    private fun show() = compose.setContent {
        BeamLinkTheme {
            ConnectionStrip("Studio", "10.0.0.1:8484", state, detail, canWake) { requests += it }
        }
    }

    private fun count(label: Int) = compose.onAllNodesWithText(text(label)).fetchSemanticsNodes().size

    @Test
    fun aLiveLinkShowsTheMacAndOpensItsScreen() {
        show()
        compose.onNodeWithText("Studio", substring = true).assertIsDisplayed().performClick()
        compose.onNodeWithText("10.0.0.1:8484", substring = true).assertIsDisplayed()
        compose.onNodeWithContentDescription(text(R.string.connect_screen)).performClick()
        compose.waitForIdle()

        assertEquals(listOf(WorkspaceRequest.SWITCH, WorkspaceRequest.SCREEN), requests)
        assertEquals(0, count(R.string.reconnect))
    }

    @Test
    fun theFoldButtonIsApartFromTheRest() {
        var folded by mutableStateOf(false)
        compose.setContent {
            BeamLinkTheme {
                ConnectionStrip("Studio", "10.0.0.1:8484", state, detail, canWake, SectionFold(folded) { folded = !folded }) { requests += it }
            }
        }
        compose.onNodeWithContentDescription(text(R.string.collapse)).performClick()
        compose.onNodeWithContentDescription(text(R.string.expand)).assertIsDisplayed().performClick()
        compose.onNodeWithContentDescription(text(R.string.collapse)).assertIsDisplayed()
        assertEquals(emptyList<WorkspaceRequest>(), requests)
    }

    @Test
    fun holdingTheMacOpensItsDetailsInAnyState() {
        show()
        ConnectionState.entries.forEach { next ->
            state = next
            compose.waitForIdle()
            compose.onNodeWithText("Studio", substring = true).performTouchInput { longClick() }
        }
        compose.waitForIdle()
        assertEquals(ConnectionState.entries.map { WorkspaceRequest.MANAGE }, requests)
    }

    @Test
    fun whileConnectingThereIsNothingToPress() {
        state = ConnectionState.CONNECTING
        show()
        compose.onNodeWithText(text(R.string.status_connecting), substring = true).assertIsDisplayed()
        assertEquals(0, count(R.string.reconnect))
        assertEquals(0, compose.onAllNodesWithContentDescription(text(R.string.connect_screen)).fetchSemanticsNodes().size)

        // The second tap of a double tap on play lands here.
        compose.onRoot().performTouchInput { click(Offset(width - 10f, 20f)) }
        compose.waitForIdle()
        assertEquals(emptyList<WorkspaceRequest>(), requests)
    }

    @Test
    fun aLostLinkSaysWhyAndReconnects() {
        state = ConnectionState.ERROR
        detail = "The Mac did not answer"
        show()
        compose.onNodeWithText(text(R.string.status_disconnected), substring = true).assertIsDisplayed()
        compose.onNodeWithText("The Mac did not answer").assertIsDisplayed()
        assertEquals(0, count(R.string.wake_mac_action))
        compose.onNodeWithText(text(R.string.reconnect)).performClick()

        canWake = true
        compose.waitForIdle()
        compose.onNodeWithText(text(R.string.wake_mac_action)).performClick()
        compose.waitForIdle()
        assertEquals(listOf(WorkspaceRequest.RECONNECT, WorkspaceRequest.WAKE), requests)
    }

    @Test
    fun theStripFollowsTheAttachedMacThenTheOneBeingDialled() {
        fun mac(fingerprint: String, at: Long, token: String?) =
            PairedDevice("Mac", "10.0.0.1", fingerprint, at, isTrusted = false, authToken = token)
        val devices = listOf(mac("AA", 1L, "t"), mac("BB", 2L, "t"), mac("CC", 3L, null))

        assertEquals("AA", currentMacFingerprint(devices, connected = true, attachedFingerprint = "AA", lastConnectedFingerprint = "BB"))
        // Switching: the old Mac is still known to the terminal, the new one is what is being dialled.
        assertEquals("BB", currentMacFingerprint(devices, connected = false, attachedFingerprint = "AA", lastConnectedFingerprint = "BB"))
        assertEquals("BB", currentMacFingerprint(devices, connected = false, attachedFingerprint = null, lastConnectedFingerprint = ""))
        assertNull(currentMacFingerprint(emptyList(), connected = false, attachedFingerprint = null, lastConnectedFingerprint = ""))
    }
}
