package com.getbeamlink

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.getbeamlink.model.PairedDevice
import com.getbeamlink.storage.AppSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** The workspace comes first; what only the Mac's screen uses has a page of its own. Nothing got lost on the way. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class SettingsScreensTest {
    @get:Rule
    val compose = createComposeRule()

    private var settings by mutableStateOf(AppSettings())
    private val calls = mutableListOf<String>()

    private val screenOnly = listOf(
        R.string.perf_mode, R.string.quality_title, R.string.audio_title, R.string.privacy_title, R.string.lock_title,
        R.string.screen_off_title, R.string.monitor_title, R.string.overlay_title, R.string.screen_toolbar_title,
        R.string.pointer_title,
    )

    private fun text(id: Int) = RuntimeEnvironment.getApplication().getString(id)

    private fun tops(text: String) = compose.onAllNodesWithText(text).fetchSemanticsNodes().map { it.positionInRoot.y }

    private fun show(screen: @Composable () -> Unit) = compose.setContent { BeamLinkTheme { screen() } }

    @Test
    fun theFirstPageStartsWithTheWorkspaceAndLeadsToTheRest() {
        val mac = PairedDevice(
            deviceName = "Studio", macAddress = "10.0.0.1", fingerprint = "AA", lastConnectedAt = 0L, isTrusted = false, authToken = "token",
        )
        show {
            SettingsScreen(
                settings = settings,
                devices = listOf(mac),
                onSettingsChange = { settings = it },
                onToggleTrusted = { device, on -> calls += "trust ${device.deviceName} $on" },
                onBack = { calls += "back" },
                onOpenScreenSettings = { calls += "screen" },
                onOpenTerminalToolbar = { calls += "toolbar" },
                onOpenOpenSource = { calls += "licenses" },
                onOpenDiagnostics = { calls += "diagnostics" },
            )
        }
        val order = listOf(
            text(R.string.settings_workspace), "Mac", text(R.string.trusted_title), text(R.string.language_title),
            text(R.string.settings_app_info), text(R.string.settings_legal),
        ).map { tops(it).single() }
        assertEquals(order.sorted(), order)
        assertEquals("nothing to buy while Play does not offer it", 0, tops(text(R.string.sponsor_action)).size)
        assertEquals("on the page of their own", emptyList<String>(), screenOnly.map(::text).filter { tops(it).isNotEmpty() })
        listOf(R.string.settings_open_download, R.string.settings_share, R.string.settings_contact, R.string.settings_terms, R.string.settings_privacy)
            .forEach { compose.onNodeWithText(text(it)).assertExists() }
        compose.onNodeWithText(BeamLinkLinks.SUPPORT_EMAIL, substring = true).assertExists()

        listOf(R.string.terminal_toolbar_title, R.string.settings_screen, R.string.diagnostics, R.string.settings_open_source)
            .forEach { compose.onNodeWithText(text(it)).performScrollTo().performClick() }
        compose.onNode(isToggleable()).performScrollTo().performClick()
        assertEquals(listOf("toolbar", "screen", "diagnostics", "licenses", "trust Studio true"), calls)
    }

    @Test
    fun sponsoringShowsPlaysPriceAndStartsThePayment() {
        show {
            SettingsScreen(
                settings, devices = emptyList(), onSettingsChange = {}, onToggleTrusted = { _, _ -> }, onBack = {},
                onOpenScreenSettings = {}, onOpenTerminalToolbar = {}, onOpenOpenSource = {}, onOpenDiagnostics = {},
                sponsorPrice = "₩4,900", onSponsor = { calls += "sponsor" },
            )
        }
        compose.onNodeWithText("₩4,900", substring = true).performScrollTo().performClick()
        assertEquals(listOf("sponsor"), calls)
    }

    @Test
    fun theScreenPageHasEverythingTheScreenUses() {
        show {
            ScreenSettingsScreen(settings, hevcSupported = true, fps120Supported = true, onSettingsChange = { settings = it }, onBack = {})
        }
        assertEquals(emptyList<String>(), screenOnly.map(::text).filter { tops(it).isEmpty() })
        // The first switch is the Mac's sound.
        val sound = compose.onAllNodes(isToggleable())[0]
        sound.performScrollTo().performClick()
        sound.assertIsOn()
        assertTrue(settings.audioEnabled)
    }

    @Test
    fun theTerminalKeysHaveTheirOwnPage() {
        show { TerminalToolbarSettingsScreen(settings, onSettingsChange = { settings = it }, onBack = {}) }
        compose.onNodeWithText(text(R.string.terminal_toolbar_subtitle)).assertExists()
    }
}
