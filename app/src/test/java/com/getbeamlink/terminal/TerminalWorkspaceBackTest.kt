package com.getbeamlink.terminal

import androidx.activity.OnBackPressedDispatcher
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.getbeamlink.BeamLinkTheme
import com.getbeamlink.R
import com.getbeamlink.SharedFileDownloadCoordinator
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** The list is the app's first screen: it has no way back up, only the device and settings buttons. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class TerminalWorkspaceBackTest {
    @get:Rule
    val compose = createComposeRule()

    private fun text(id: Int) = RuntimeEnvironment.getApplication().getString(id)

    @Test
    fun theFirstScreenOpensDevicesAndSettingsAndHasNoArrow() {
        val calls = mutableListOf<String>()
        lateinit var dispatcher: OnBackPressedDispatcher
        compose.setContent {
            dispatcher = LocalOnBackPressedDispatcherOwner.current!!.onBackPressedDispatcher
            BeamLinkTheme {
                TerminalWorkspaceScreen(
                    repository = TerminalRepository(),
                    downloadCoordinator = SharedFileDownloadCoordinator(),
                    onOpenDevices = { calls += "devices" },
                    onOpenSettings = { calls += "settings" },
                    onBack = { calls += "back" },
                )
            }
        }

        compose.onNodeWithText(text(R.string.app_title)).assertIsDisplayed()
        assertEquals(0, compose.onAllNodesWithContentDescription(text(R.string.back)).fetchSemanticsNodes().size)
        compose.onNodeWithContentDescription(text(R.string.device_switch_title)).assertIsDisplayed().performClick()
        compose.onNodeWithContentDescription(text(R.string.terminal_new)).assertIsDisplayed()
        compose.onNodeWithContentDescription(text(R.string.settings_button)).assertIsDisplayed().performClick()
        compose.runOnIdle { dispatcher.onBackPressed() }
        compose.waitForIdle()
        assertEquals(listOf("devices", "settings", "back"), calls)
    }
}
