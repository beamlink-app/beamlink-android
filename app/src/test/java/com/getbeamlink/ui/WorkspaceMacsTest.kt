package com.getbeamlink.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.getbeamlink.BeamLinkTheme
import com.getbeamlink.ConnectionState
import com.getbeamlink.R
import com.getbeamlink.model.PairedDevice
import com.getbeamlink.terminal.MacLinks.Phase
import com.getbeamlink.terminal.TerminalRepository
import com.getbeamlink.terminal.WorkspaceMac
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Which sections the workspace gets from the registered Macs, and what their titles offer. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class WorkspaceMacsTest {
    @get:Rule
    val compose = createComposeRule()

    private val app get() = RuntimeEnvironment.getApplication()
    private val repository = TerminalRepository()
    private val requests = mutableListOf<MacRequest>()
    private var macs = emptyList<WorkspaceMac>()

    private fun device(fingerprint: String, token: String? = "t", alias: String? = null) = PairedDevice(
        deviceName = "Mac $fingerprint",
        macAddress = "10.0.0.1",
        fingerprint = fingerprint,
        lastConnectedAt = 0,
        isTrusted = false,
        alias = alias,
        authToken = token,
    )

    private fun show(devices: List<PairedDevice>, mainMac: String?) {
        compose.setContent {
            BeamLinkTheme {
                macs = workspaceMacs(devices, mainMac, "new one", repository, { Text("main title") }, emptyMap()) { requests += it }
                Column { macs.forEach { it.strip(null) } }
            }
        }
        compose.waitForIdle()
    }

    @Test
    fun theMainMacKeepsItsPlaceInTheDeviceList() {
        show(listOf(device("AA"), device("BB", alias = "Studio"), device("CC")), mainMac = "bb")
        assertEquals(listOf("AA", "BB", "CC"), macs.map { it.fingerprint })
        assertEquals(listOf("Mac AA", "Studio", "Mac CC"), macs.map { it.name })
        assertSame(repository, macs[1].repository)
        assertNull("no link yet", macs[0].repository)
        compose.onNodeWithText("main title").assertIsDisplayed()
    }

    @Test
    fun aMacBeingRegisteredComesFirst() {
        show(listOf(device("AA")), mainMac = "ZZ")
        assertEquals(listOf("new one", "Mac AA"), macs.map { it.name })
        assertSame(repository, macs[0].repository)
    }

    @Test
    fun aMacThatMustBeRegisteredAgainSaysSoAndItsButtonIsForThatMac() {
        show(listOf(device("AA"), device("BB", token = null)), mainMac = "AA")
        assertEquals(listOf(true, false), macs.map { it.showsSessions })
        compose.onNodeWithText(app.getString(R.string.connect_register_again)).assertIsDisplayed()
        compose.onNodeWithText(app.getString(R.string.reconnect)).performClick()
        assertEquals(listOf(WorkspaceRequest.RECONNECT to "BB"), requests.map { it.kind to it.mac })
    }

    @Test
    fun theTitleFollowsTheLink() {
        assertEquals(ConnectionState.ERROR, linkState(registered = false, phase = null))
        assertEquals(ConnectionState.CONNECTING, linkState(registered = true, phase = null))
        val expected = mapOf(
            Phase.CONNECTING to ConnectionState.CONNECTING,
            Phase.CONNECTED to ConnectionState.CONNECTED,
            Phase.UNREACHABLE to ConnectionState.ERROR,
            Phase.REFUSED to ConnectionState.ERROR,
            Phase.CLOSED to ConnectionState.CONNECTING,
        )
        assertEquals(expected, Phase.entries.associateWith { linkState(registered = true, phase = it) })
    }
}
