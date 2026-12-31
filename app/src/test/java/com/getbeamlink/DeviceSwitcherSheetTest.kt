package com.getbeamlink

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import com.getbeamlink.model.PairedDevice
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class DeviceSwitcherSheetTest {
    @get:Rule
    val compose = createComposeRule()

    private fun text(id: Int) = RuntimeEnvironment.getApplication().getString(id)

    private val studio = mac("Studio", "10.0.0.1")
    private val mini = mac("Mini", "10.0.0.2", tailscale = "mini.tailnet")

    private fun mac(name: String, address: String, tailscale: String? = null) = PairedDevice(
        deviceName = name,
        macAddress = address,
        fingerprint = "$name:FF",
        lastConnectedAt = 0L,
        isTrusted = false,
        tailscaleHost = tailscale,
        authToken = "token",
    )

    /** Touch does not reach a sheet's own window under Robolectric: the content is pressed without it. */
    @Test
    fun aRowSwitchesPlayConnectsTheScreenAndALongPressManages() {
        val calls = mutableListOf<String>()
        compose.setContent {
            BeamLinkTheme {
                DeviceSwitcherContent(
                    devices = listOf(studio, mini),
                    connectedHost = "10.0.0.1",
                    onSwitch = { calls += "switch ${it.deviceName}" },
                    onConnectDevice = { device, host -> calls += "screen ${device.deviceName} $host" },
                    onManageDevice = { calls += "manage ${it.deviceName}" },
                    onAddDevice = { calls += "add" },
                )
            }
        }

        compose.onNodeWithText("Mini").performClick()
        compose.onNodeWithText("Studio").performTouchInput { longClick() }
        val play = compose.onAllNodesWithContentDescription(text(R.string.connect_screen))
        play[0].performClick()
        // Two addresses: the same choice as on the device screen.
        play[1].performClick()
        compose.onNodeWithText(text(R.string.tailscale)).performClick()
        compose.onNodeWithText(text(R.string.add_device)).performClick()
        compose.waitForIdle()

        assertEquals(
            listOf("switch Mini", "manage Studio", "screen Studio 10.0.0.1", "screen Mini mini.tailnet", "add"),
            calls,
        )
    }

    @Test
    fun theSheetOpensHighEnoughToShowTheAddButton() {
        compose.setContent {
            BeamLinkTheme {
                DeviceSwitcherSheet(
                    devices = listOf(studio, mini),
                    connectedHost = null,
                    onSwitch = {},
                    onConnectDevice = { _, _ -> },
                    onManageDevice = {},
                    onAddDevice = {},
                    onDismiss = {},
                )
            }
        }

        compose.onNodeWithText("Mini").assertIsDisplayed()
        compose.onNodeWithText(text(R.string.add_device)).assertIsDisplayed()
    }
}
