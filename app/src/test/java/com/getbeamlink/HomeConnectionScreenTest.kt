package com.getbeamlink

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.getbeamlink.model.PairedDevice
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class HomeConnectionScreenTest {
    @get:Rule
    val compose = createComposeRule()

    private val device = PairedDevice(
        deviceName = "MacBook QA",
        macAddress = "192.168.10.20",
        fingerprint = "AA:BB:CC:DD:EE:FF:00:11",
        lastConnectedAt = 1781790000000,
        isTrusted = true,
        tailscaleHost = "beamlink-qa.tailnet",
        port = 49200,
    )

    @Test
    fun registeredDeviceRendersAndConnectsAfterEndpointChoice() {
        var connected: Triple<PairedDevice, String, Int>? = null

        compose.setContent {
            BeamLinkTheme {
                ConnectionScreen(
                    connectionState = ConnectionState.IDLE,
                    connectionError = null,
                    devices = listOf(device),
                    initialHost = "",
                    initialFingerprint = "",
                    initialPort = "49200",
                    onConnect = { _, _, _ -> },
                    onConnectDevice = { selected, host -> connected = Triple(selected, host, selected.port) },
                    onSaveManualDevice = { _, _, _ -> },
                    onScanQRCode = {},
                    onDownloadMac = {},
                )
            }
        }

        compose.onNodeWithText("Registered Devices").assertIsDisplayed()
        compose.onNodeWithText("MacBook QA").assertIsDisplayed()
        compose.onNodeWithText("192.168.10.20:49200").assertIsDisplayed()
        compose.onAllNodesWithText("Connect")[0].performClick()
        compose.onNodeWithText("Tailscale").assertIsDisplayed()
        compose.onNodeWithText("Tailscale").performClick()

        assertEquals(device, connected?.first)
        assertEquals("beamlink-qa.tailnet", connected?.second)
        assertEquals(49200, connected?.third)
    }

    /*
     * 제품 결정(2026-10-31, a4e261a): 수동 입력 버튼은 "Connect & Register"다. 앱(MainActivity)이
     * onSaveManualDevice에서 연결하고 페어링 승인을 요청한다. 화면은 그 콜백만 부르고, 승인
     * 경로를 건너뛰는 onConnect/onConnectDevice는 직접 부르지 않는다.
     */
    @Test
    fun manualRegisterAndQrActionsUseTheirOwnCallbacks() {
        var saved: Triple<String, Int, String>? = null
        var scanned = false
        var connectedHost: String? = null

        compose.setContent {
            BeamLinkTheme {
                ConnectionScreen(
                    connectionState = ConnectionState.IDLE,
                    connectionError = null,
                    devices = emptyList(),
                    initialHost = "10.0.0.8",
                    initialFingerprint = "AA:BB",
                    initialPort = "49200",
                    onConnect = { host, _, _ -> connectedHost = host },
                    onConnectDevice = { _, host -> connectedHost = host },
                    onSaveManualDevice = { host, port, fingerprint -> saved = Triple(host, port, fingerprint) },
                    onScanQRCode = { scanned = true },
                    onDownloadMac = {},
                )
            }
        }

        // Manual Entry is a collapsible section; the register button only exists
        // after expanding it.
        compose.onNodeWithText("Manual Entry").assertIsDisplayed()
        compose.onNodeWithText("Manual Entry").performClick()
        compose.onNodeWithText("Connect & Register").performScrollTo().performClick()
        compose.onNodeWithText("Scan QR").performScrollTo().performClick()

        assertEquals(Triple("10.0.0.8", 49200, "AA:BB"), saved)
        assertEquals(true, scanned)
        assertNull("Manual register must go through onSaveManualDevice (pairing), not a direct connect", connectedHost)
    }
}
