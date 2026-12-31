package com.getbeamlink.terminal

import androidx.activity.OnBackPressedDispatcher
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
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

/** The list is the app's first screen: system back leaves the app, only the arrow leaves the workspace. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class TerminalWorkspaceBackTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun systemBackAndTheArrowAreSeparateOnTheList() {
        var arrow = 0
        var system = 0
        lateinit var dispatcher: OnBackPressedDispatcher
        compose.setContent {
            dispatcher = LocalOnBackPressedDispatcherOwner.current!!.onBackPressedDispatcher
            BeamLinkTheme {
                TerminalWorkspaceScreen(
                    repository = TerminalRepository(),
                    downloadCoordinator = SharedFileDownloadCoordinator(),
                    onBack = { arrow += 1 },
                    onSystemBack = { system += 1 },
                )
            }
        }

        compose.runOnIdle { dispatcher.onBackPressed() }
        compose.waitForIdle()
        assertEquals(0 to 1, arrow to system)

        compose.onNodeWithContentDescription(RuntimeEnvironment.getApplication().getString(R.string.back)).performClick()
        compose.waitForIdle()
        assertEquals(1 to 1, arrow to system)
    }
}
