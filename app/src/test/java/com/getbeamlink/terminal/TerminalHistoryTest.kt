package com.getbeamlink.terminal

import com.termux.view.TerminalHighlights
import com.termux.view.TerminalView
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [35])
class TerminalHistoryTest {

    private fun engine() = TerminalEngineHost("w1", 20, 4, 200) { _, _, _ -> }

    @Test
    fun snapshotKeepsEveryLineAndEndsOnItsLastScreen() {
        val text = (1..10).joinToString("\n") { "line $it" }
        val snapshot = engine().buildSnapshotSession(text, 20, 4)
        val emulator = snapshot.emulator
        // 10 rows, 4 on screen: 6 scrolled into the transcript.
        assertEquals(6, emulator.screen.activeTranscriptRows)
        assertEquals("line 1", emulator.screen.getSelectedText(0, -6, 19, -6).trim())
        assertEquals("line 10", emulator.screen.getSelectedText(0, 3, 19, 3).trim())
        // The cursor is hidden so the keyboard lift stays at the bottom.
        assertFalse(emulator.isCursorEnabled)
    }

    @Test
    fun snapshotKeepsAnsiColors() {
        val snapshot = engine().buildSnapshotSession("\u001b[31mred\u001b[0m\nplain", 20, 4)
        val screen = snapshot.emulator.screen
        val row = screen.allocateFullLineIfNecessary(screen.externalToInternalRow(0))
        val style = row.getStyle(0)
        assertEquals(1, com.termux.terminal.TextStyle.decodeForeColor(style))
    }

    /** Mac-like history rows: some wider than the phone, colored and closed per row, wide cells. */
    private fun historyRows(from: Int, to: Int) = (from..to).joinToString("\n") { n ->
        when (n % 4) {
            0 -> "\u001b[32m$n ok\u001b[0m"
            1 -> "$n " + "wrapped-".repeat(5)
            2 -> "한글 $n"
            else -> "\u001b[1;31m$n err\u001b[0m plain"
        }
    }

    private fun assertSameRows(expected: com.termux.terminal.TerminalBuffer, actual: com.termux.terminal.TerminalBuffer, columns: Int, rows: Int) {
        assertEquals("transcript rows", expected.activeTranscriptRows, actual.activeTranscriptRows)
        for (row in -expected.activeTranscriptRows until rows) {
            assertEquals("text of row $row", expected.getSelectedText(0, row, columns - 1, row), actual.getSelectedText(0, row, columns - 1, row))
            assertEquals("wrap of row $row", expected.getLineWrap(row), actual.getLineWrap(row))
            for (column in 0 until columns) {
                assertEquals("style at $row,$column", expected.getStyleAt(row, column), actual.getStyleAt(row, column))
            }
        }
    }

    @Test
    fun olderPagesOnTopMatchParsingEverythingAtOnce() {
        val engine = engine()
        val max = TerminalEngineHost.SNAPSHOT_MAX_BUFFER_ROWS
        val shown = engine.buildSnapshotSession(historyRows(201, 300), 20, 4, max)
        assertEquals(0, engine.prependSnapshot(shown, engine.buildSnapshotSession(historyRows(101, 200), 20, 4, max)))
        assertEquals(0, engine.prependSnapshot(shown, engine.buildSnapshotSession(historyRows(1, 100), 20, 4, max)))
        val whole = engine.buildSnapshotSession(historyRows(1, 300), 20, 4, max)
        assertSameRows(whole.emulator.screen, shown.emulator.screen, 20, 4)
        assertEquals("1 " + "wrapped-".repeat(5).take(18), shown.emulator.screen.getSelectedText(0, -shown.emulator.screen.activeTranscriptRows, 19, -shown.emulator.screen.activeTranscriptRows))
    }

    @Test
    fun aSnapshotShorterThanItsScreenIsNotPrependedInPlace() {
        val engine = engine()
        val max = TerminalEngineHost.SNAPSHOT_MAX_BUFFER_ROWS
        // Two rows on a four-row screen: blank rows sit under the text.
        val shown = engine.buildSnapshotSession("a\nb", 20, 4, max)
        assertEquals(null, engine.prependSnapshot(shown, engine.buildSnapshotSession("older", 20, 4, max)))
        assertEquals(0, shown.emulator.screen.activeTranscriptRows)
    }

    @Test
    fun aFullSnapshotLeavesTheOldestRowsOut() {
        val engine = engine()
        // 100 rows in all: 90 lines on a 4-row screen leave room for 10 more.
        val shown = engine.buildSnapshotSession((11..100).joinToString("\n") { "line $it" }, 20, 4, 100)
        val older = engine.buildSnapshotSession((1..10).joinToString("\n") { "line $it" }.let { "zero\n$it" }, 20, 4)
        assertEquals(1, engine.prependSnapshot(shown, older))
        val screen = shown.emulator.screen
        assertEquals(96, screen.activeTranscriptRows)
        assertEquals("line 1", screen.getSelectedText(0, -96, 19, -96).trim())
        assertEquals("line 10", screen.getSelectedText(0, -87, 19, -87).trim())
        assertEquals("line 11", screen.getSelectedText(0, -86, 19, -86).trim())
    }

    @Test
    fun findReturnsCellColumnsAcrossTranscriptAndSelectsTheNewest() {
        val text = listOf("alpha beta", "한글 beta", "gamma", "BETA end", "x").joinToString("\n")
        val emulator = engine().buildSnapshotSession(text, 20, 2).emulator
        val found = TerminalHighlights.find(emulator, "beta")
        assertEquals(3, found.size())
        // Oldest first: row -3 is "alpha beta".
        assertEquals(-3, found.rowAt(0))
        assertEquals(6, found.startColumnAt(0))
        assertEquals(10, found.endColumnAt(0))
        // Two wide Hangul cells + space put "beta" at column 5 on the next row.
        assertEquals(-2, found.rowAt(1))
        assertEquals(5, found.startColumnAt(1))
        // Case-insensitive, and the last match is the current one.
        assertEquals(0, found.rowAt(2))
        assertEquals(2, found.current())
        assertEquals(0, found.withCurrent(3).current())
    }

    @Test
    fun findWithoutQueryIsEmpty() {
        val emulator = engine().buildSnapshotSession("abc", 20, 2).emulator
        assertEquals(0, TerminalHighlights.find(emulator, "").size())
        assertEquals(0, TerminalHighlights.find(emulator, "zzz").size())
    }

    @Test
    fun keyboardLiftFollowsTheKeyboardWhileItGrows() {
        // First animation frame: a small overflow anchors at the bottom.
        val first = TerminalView.viewportLift(40, 0, 0, false, false, 0, 0, 600)
        assertEquals(40, first)
        // The keyboard keeps rising: the lift grows with it instead of sticking at 40.
        val second = TerminalView.viewportLift(300, 40, first, true, false, 0, 0, 340)
        assertEquals(300, second)
        // Steady state keeps the lift where it is (no jump for a hidden TUI cursor).
        assertEquals(300, TerminalView.viewportLift(300, 300, second, true, false, 0, 0, 340))
        // Closing shrinks it again, and no overflow means no lift.
        assertEquals(120, TerminalView.viewportLift(120, 300, second, true, false, 0, 0, 520))
        assertEquals(0, TerminalView.viewportLift(0, 120, 120, true, false, 0, 0, 640))
    }

    @Test
    fun keyboardLiftStillFollowsAVisibleCursor() {
        // Cursor near the top of a lifted grid pulls the lift down to show it.
        assertEquals(20, TerminalView.viewportLift(300, 300, 300, true, true, 20, 40, 340))
    }

    @Test
    fun paneModesDecideTheScrollRoute() {
        val shell = TerminalPaneModes.parse(JSONObject("""{"alternateScreen":false,"mouseReporting":false,"wheelRouting":"host_scroll"}"""))
        assertTrue(shell.usesHostScrollback)
        val tui = TerminalPaneModes.parse(JSONObject("""{"alternateScreen":true,"mouseReporting":true,"wheelRouting":"mouse_report"}"""))
        assertFalse(tui.usesHostScrollback)
        assertFalse(TerminalPaneModes.parse(JSONObject()).usesHostScrollback)
    }

    @Test
    fun unknownCommandIsRecognisedAsUnsupported() {
        val old = TerminalRepository.TerminalCommandException("INVALID_REQUEST", "unknown command \"terminal.modes\"")
        assertTrue(old.isUnsupportedTerminalCommand())
        assertFalse(TerminalRepository.TerminalCommandException("NOT_FOUND", "unknown terminal w9").isUnsupportedTerminalCommand())
    }
}
