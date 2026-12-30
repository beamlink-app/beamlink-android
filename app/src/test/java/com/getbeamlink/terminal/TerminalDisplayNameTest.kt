package com.getbeamlink.terminal

import com.getbeamlink.AppText
import com.getbeamlink.R
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class TerminalDisplayNameTest {
    private val context = RuntimeEnvironment.getApplication()

    @Before
    fun setUp() = AppText.init(context)

    private fun info(label: String = "", agent: String? = null, process: String? = null, title: String? = null) =
        TerminalInfo(id = "w5", label = label, paneId = "w5:p1", command = null, cols = 80, rows = 24,
            controllerAttached = false, agent = agent, title = title, process = process)

    @Test
    fun userLabelWins() = assertEquals("fedora", info(label = "fedora", agent = "claude", process = "ssh").displayName)

    @Test
    fun agentBeforeProgram() = assertEquals("Claude Code", info(agent = "claude", process = "node").displayName)

    // 제품 결정(2026-10-31): 터미널이 OSC 0/2로 보고한 실제 타이틀이 최우선이다.
    @Test
    fun terminalTitleWins() = assertEquals("~/x", info(label = "fedora", agent = "claude", process = "zsh", title = "~/x").displayName)

    @Test
    fun runningProgramIsTheDefault() = assertEquals("zsh", info(process = "zsh").displayName)

    @Test
    fun idIsNeverShown() {
        assertEquals(context.getString(R.string.terminal_shell), info(label = "w5").displayName)
        assertEquals(context.getString(R.string.terminal_shell), info().displayName)
    }

    @Test
    @Config(qualifiers = "ko")
    fun theFallbackNameFollowsTheLanguage() {
        assertEquals("셸", info(label = "w5").displayName)
        RuntimeEnvironment.setQualifiers("+en")
        assertEquals("Shell", info(label = "w5").displayName)
    }
}
