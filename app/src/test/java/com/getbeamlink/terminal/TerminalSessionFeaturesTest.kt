package com.getbeamlink.terminal

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import com.getbeamlink.BeamLinkTheme
import com.getbeamlink.R
import com.getbeamlink.SharedFileDownloadCoordinator
import com.getbeamlink.protocol.ControlMessage
import com.getbeamlink.protocol.ControlMessageType
import com.termux.view.TerminalView
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.util.concurrent.CopyOnWriteArrayList

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
// The session screen hosts a real TerminalView: it needs real font metrics.
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TerminalSessionFeaturesTest {
    @get:Rule
    val compose = createComposeRule()

    private fun text(id: Int, vararg args: Any): String = RuntimeEnvironment.getApplication().getString(id, *args)

    private val requests = CopyOnWriteArrayList<JSONObject>()

    /** The Mac's sessions (id to label); create/close change it like the runtime would. */
    private val listed = java.util.Collections.synchronizedList(mutableListOf("w12" to "web", "w5" to "api", "w7" to "db"))

    /** What `terminal.modes` answers; a shell by default. */
    @Volatile private var paneModes: JSONObject = JSONObject()
        .put("alternateScreen", false)
        .put("mouseReporting", false)
        .put("wheelRouting", "host_scroll")

    /** The fake Mac's wire, kept so a test can reconnect the same repository (new transport). */
    private lateinit var sender: TerminalRepository.CommandSender

    /** A Mac with three sessions (no projects, so they share the "other sessions" tabs). */
    private fun connectedRepository(): TerminalRepository {
        val repository = TerminalRepository()
        sender = TerminalRepository.CommandSender { message ->
                val body = message.terminalPayload?.let(::JSONObject) ?: return@CommandSender
                requests += body
                val data = when (body.optString("type")) {
                    "terminal.list" -> JSONObject().put(
                        "terminals",
                        JSONArray().also { array ->
                            synchronized(listed) { listed.toList() }.forEach { (id, label) ->
                                array.put(JSONObject().put("terminalId", id).put("label", label))
                            }
                        },
                    )
                    "terminal.create" -> {
                        listed += "w20" to "fresh"
                        JSONObject().put("terminal", JSONObject().put("terminalId", "w20").put("label", "fresh"))
                    }
                    "terminal.close" -> {
                        listed.removeAll { it.first == body.optString("terminalId") }
                        JSONObject()
                    }
                    "terminal.modes" -> paneModes
                    "terminal.history" -> if (pagedTotal > 0) pagedHistory(body) else JSONObject().put(
                        "read",
                        JSONObject().put(
                            "text",
                            (1..60).joinToString("\n") { if (it == 7) "needle in history $it" else "line $it" },
                        ).put("truncated", false),
                    )
                    "terminal.touch_tap" -> JSONObject().put("delivered", true)
                    else -> JSONObject()
                }
                repository.onControlMessage(
                    ControlMessage(
                        type = ControlMessageType.TERMINAL_RESPONSE,
                        requestId = message.requestId,
                        terminalPayload = JSONObject().put("ok", true).put("data", data).toString(),
                    ),
                )
            }
        repository.attach(sender, hostFingerprint = "AA:BB")
        return repository
    }

    /** The live session's emulator grid as the phone shows it, checked to be a size worth testing. */
    private fun phoneGrid(view: TerminalView): Pair<Int, Int> {
        var grid = 0 to 0
        compose.runOnUiThread { grid = view.mEmulator.mColumns to view.mEmulator.mRows }
        // The list carries no size, so the Host's last size here is the parser default 80x24.
        assertTrue("grid $grid must differ from the listed 80x24", grid != (80 to 24))
        assertTrue("grid $grid must be a size the Host accepts", grid.first in 20..1000 && grid.second in 20..1000)
        return grid
    }

    // A phone-sized portrait screen: the default one gives fewer rows than the Host accepts.
    @Test
    @Config(qualifiers = "w411dp-h891dp")
    fun aReconnectAttachCarriesThePhonesGridNotTheHostsLastSize() {
        val repository = connectedRepository()
        showSession(repository, "w5")
        compose.waitUntil(timeoutMillis = 5_000) { sent("terminal.attach").any { it.optString("terminalId") == "w5" } }
        compose.waitForIdle()
        val grid = phoneGrid(findTerminalView())
        val attachesBefore = sent("terminal.attach").size

        // The Host restarted under a session that stays on screen: a fresh transport, the same view
        // (its grid does not change, so no grid callback follows the attach).
        repository.detach()
        repository.attach(sender, hostFingerprint = "AA:BB")
        compose.waitUntil(timeoutMillis = 5_000) { sent("terminal.attach").size > attachesBefore }

        val reattach = sent("terminal.attach").last()
        assertEquals("w5", reattach.optString("terminalId"))
        assertEquals(grid.first, reattach.optInt("cols"))
        assertEquals(grid.second, reattach.optInt("rows"))
        repository.detach()
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp")
    fun returningToTheSessionResizesToThePhonesGridBeforeTheResync() {
        val repository = connectedRepository()
        showSession(repository, "w5")
        compose.waitUntil(timeoutMillis = 5_000) { sent("terminal.attach").any { it.optString("terminalId") == "w5" } }
        // Let the first layout's debounced grid resize go out, so it is not mistaken for the resume one.
        compose.waitUntil(timeoutMillis = 5_000) { sent("terminal.resize").isNotEmpty() }
        compose.waitForIdle()
        val grid = phoneGrid(findTerminalView())
        val mark = requests.size

        val scenario = ((compose as androidx.compose.ui.test.junit4.AndroidComposeTestRule<*, *>).activityRule
            as androidx.test.ext.junit.rules.ActivityScenarioRule<*>).scenario
        scenario.moveToState(androidx.lifecycle.Lifecycle.State.STARTED) // ON_PAUSE
        scenario.moveToState(androidx.lifecycle.Lifecycle.State.RESUMED) // ON_RESUME
        compose.waitUntil(timeoutMillis = 5_000) { sent("terminal.resync").isNotEmpty() }

        val sinceResume = requests.drop(mark)
        val resyncAt = sinceResume.indexOfFirst { it.optString("type") == "terminal.resync" }
        val resize = sinceResume.take(resyncAt).lastOrNull { it.optString("type") == "terminal.resize" }
        assertTrue("a resize must precede the resume resync: ${sinceResume.map { it.optString("type") }}", resize != null)
        assertEquals("w5", resize!!.optString("terminalId"))
        assertEquals(grid.first, resize.optInt("cols"))
        assertEquals(grid.second, resize.optInt("rows"))
        repository.detach()
    }

    /** When > 0 the fake Mac pages `terminal.history` over this many numbered rows, 1000 per reply. */
    @Volatile private var pagedTotal = 0

    private fun pagedHistory(body: JSONObject): JSONObject {
        // Like the Mac: without offset/anchorTotal it is the capped herdr read (no paging keys).
        if (!body.has("offset") && !body.has("anchorTotal")) {
            val rows = (pagedTotal - 999..pagedTotal).map { "row $it" }
            return JSONObject().put("read", JSONObject().put("text", rows.joinToString("\n")).put("lineCount", rows.size))
        }
        val offset = body.optInt("offset", 0)
        val end = (pagedTotal - offset).coerceAtLeast(0)
        val start = (end - minOf(body.optInt("lines", 1000), 1000)).coerceAtLeast(0)
        val rows = (start + 1..end).map { if (it == 42) "needle-$it" else "row $it" }
        return JSONObject().put(
            "read",
            JSONObject()
                .put("text", rows.joinToString("\n"))
                .put("lineCount", rows.size)
                .put("totalLines", pagedTotal)
                .put("offset", offset)
                .put("hasMore", start > 0)
                .put("truncated", false),
        )
    }

    private fun showSession(repository: TerminalRepository, id: String) {
        val request = SessionOpenRequests.post(id, "AA:BB")!!
        compose.setContent {
            BeamLinkTheme {
                TerminalWorkspaceScreen(
                    repository = repository,
                    downloadCoordinator = SharedFileDownloadCoordinator(),
                    openRequest = request,
                    onBack = {},
                )
            }
        }
        compose.waitUntil(timeoutMillis = 5_000) { sessionTitleShown() }
    }

    private fun sessionTitleShown(): Boolean =
        compose.onAllNodesWithContentDescription(text(R.string.session_switch)).fetchSemanticsNodes().isNotEmpty()

    private fun sent(type: String) = requests.filter { it.optString("type") == type }

    @After
    fun tearDown() {
        SessionOpenRequests.clear()
    }

    @Test
    fun groupSessionsAreTabsInCreationOrderAndATabSwitches() {
        val repository = connectedRepository()
        showSession(repository, "w5")

        // All three sessions of the group are tabs; tapping one opens it.
        compose.onAllNodesWithText("db").fetchSemanticsNodes().let { assertTrue(it.isNotEmpty()) }
        compose.onNodeWithText("web").performClick()
        compose.waitUntil(timeoutMillis = 5_000) {
            sent("terminal.attach").any { it.optString("terminalId") == "w12" }
        }
        repository.detach()
    }

    @Test
    fun theKeyboardHasAToolbarButtonInsteadOfATap() {
        val repository = connectedRepository()
        showSession(repository, "w5")
        compose.onNodeWithContentDescription(text(R.string.keyboard_show)).assertIsDisplayed()
        repository.detach()
    }

    @Test
    fun findOpensTheScrollbackSnapshotAndCountsMatches() {
        val repository = connectedRepository()
        showSession(repository, "w5")

        // 찾기는 더보기 메뉴 액션 아이템으로 이동했다(우측 아이콘 정리).
        compose.onNodeWithContentDescription(text(R.string.more_options)).performClick()
        compose.onNodeWithText(text(R.string.terminal_find)).performClick()
        compose.waitUntil(timeoutMillis = 5_000) { sent("terminal.history").isNotEmpty() }
        val history = sent("terminal.history").first()
        assertEquals("ansi", history.optString("format"))
        assertEquals(200_000, history.optInt("maxBytes"))
        // The snapshot is shown: the LIVE pill offers the way back.
        compose.waitUntil(timeoutMillis = 5_000) {
            compose.onAllNodesWithText("↓ LIVE").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithContentDescription(text(R.string.find_input)).performTextInput("needle")
        compose.waitUntil(timeoutMillis = 5_000) {
            compose.onAllNodesWithText("1/1").fetchSemanticsNodes().isNotEmpty()
        }
        repository.detach()
    }

    @Test
    fun aTapIsSentToTheMacAsACellNotAKeyboard() {
        val repository = connectedRepository()
        showSession(repository, "w5")
        compose.waitForIdle()
        val view = findTerminalView()
        compose.runOnUiThread {
            val down = android.os.SystemClock.uptimeMillis()
            val x = view.width / 2f
            val y = view.height / 3f
            view.dispatchTouchEvent(android.view.MotionEvent.obtain(down, down, android.view.MotionEvent.ACTION_DOWN, x, y, 0))
            view.dispatchTouchEvent(android.view.MotionEvent.obtain(down, down + 40, android.view.MotionEvent.ACTION_UP, x, y, 0))
        }
        compose.waitUntil(timeoutMillis = 5_000) { sent("terminal.touch_tap").isNotEmpty() }
        val tap = sent("terminal.touch_tap").first()
        assertEquals("w5", tap.optString("terminalId"))
        assertTrue(tap.optInt("col") >= 0 && tap.optInt("row") >= 0)
        repository.detach()
    }

    /** One finger from (x, fromY) to (toX, toY) in small steps, like a real drag. */
    private fun drag(view: TerminalView, fromX: Float, fromY: Float, toX: Float, toY: Float, stepMs: Long = 16) {
        compose.runOnUiThread {
            val down = android.os.SystemClock.uptimeMillis()
            view.dispatchTouchEvent(android.view.MotionEvent.obtain(down, down, android.view.MotionEvent.ACTION_DOWN, fromX, fromY, 0))
            val steps = 12
            for (i in 1..steps) {
                val x = fromX + (toX - fromX) * i / steps
                val y = fromY + (toY - fromY) * i / steps
                view.dispatchTouchEvent(android.view.MotionEvent.obtain(down, down + stepMs * i, android.view.MotionEvent.ACTION_MOVE, x, y, 0))
            }
            view.dispatchTouchEvent(android.view.MotionEvent.obtain(down, down + stepMs * (steps + 1), android.view.MotionEvent.ACTION_UP, toX, toY, 0))
        }
    }

    @Test
    fun draggingAShellTowardOlderLinesOpensTheLocalSnapshot() {
        val repository = connectedRepository()
        showSession(repository, "w5")
        compose.waitForIdle()
        val view = findTerminalView()
        // Let the touch-down prefetch the modes first, as a real finger would.
        compose.runOnUiThread {
            val now = android.os.SystemClock.uptimeMillis()
            view.dispatchTouchEvent(android.view.MotionEvent.obtain(now, now, android.view.MotionEvent.ACTION_DOWN, 10f, 10f, 0))
            view.dispatchTouchEvent(android.view.MotionEvent.obtain(now, now + 5, android.view.MotionEvent.ACTION_CANCEL, 10f, 10f, 0))
        }
        compose.waitUntil(timeoutMillis = 5_000) { sent("terminal.modes").isNotEmpty() }
        compose.waitForIdle()
        drag(view, view.width / 2f, view.height * 0.2f, view.width / 2f, view.height * 0.8f)
        compose.waitUntil(timeoutMillis = 5_000) {
            compose.onAllNodesWithText("↓ LIVE").fetchSemanticsNodes().isNotEmpty()
        }
        assertTrue(sent("terminal.history").isNotEmpty())
        assertTrue("a snapshot scroll must stay on the phone", sent("terminal.touch_scroll").isEmpty())
        compose.runOnUiThread { assertTrue(view.isShowingHistory() && view.historyScrollPx > 0f) }
        repository.detach()
    }

    @Test
    fun draggingAFullScreenTuiStillScrollsOnTheMac() {
        paneModes = JSONObject().put("alternateScreen", true).put("mouseReporting", true).put("wheelRouting", "mouse_report")
        val repository = connectedRepository()
        showSession(repository, "w5")
        compose.waitForIdle()
        val view = findTerminalView()
        compose.runOnUiThread {
            val now = android.os.SystemClock.uptimeMillis()
            view.dispatchTouchEvent(android.view.MotionEvent.obtain(now, now, android.view.MotionEvent.ACTION_DOWN, 10f, 10f, 0))
            view.dispatchTouchEvent(android.view.MotionEvent.obtain(now, now + 5, android.view.MotionEvent.ACTION_CANCEL, 10f, 10f, 0))
        }
        compose.waitUntil(timeoutMillis = 5_000) { sent("terminal.modes").isNotEmpty() }
        compose.waitForIdle()
        drag(view, view.width / 2f, view.height * 0.2f, view.width / 2f, view.height * 0.8f)
        compose.waitUntil(timeoutMillis = 5_000) { sent("terminal.touch_scroll").isNotEmpty() }
        assertTrue(sent("terminal.history").isEmpty())
        compose.runOnUiThread { assertTrue(!view.isShowingHistory()) }
        repository.detach()
    }

    private fun bottomButtonShown(): Boolean =
        compose.onAllNodesWithContentDescription(text(R.string.terminal_go_to_bottom)).fetchSemanticsNodes().isNotEmpty()

    /** A runtime agent.status event for w5, as the Mac pushes it. */
    private fun pushStatus(repository: TerminalRepository, scrolledUp: Any) {
        repository.onControlMessage(
            ControlMessage(
                type = ControlMessageType.TERMINAL_EVENT,
                terminalPayload = JSONObject()
                    .put("type", "agent.status")
                    .put("terminalId", "w5")
                    .put("scrolledUp", scrolledUp)
                    .toString(),
            ),
        )
    }

    /** A full-screen TUI open in w5: drags go to the Mac as touch scroll. */
    private fun tuiSession(): Pair<TerminalRepository, TerminalView> {
        paneModes = JSONObject().put("alternateScreen", true).put("mouseReporting", true).put("wheelRouting", "mouse_report")
        val repository = connectedRepository()
        showSession(repository, "w5")
        compose.waitForIdle()
        val view = findTerminalView()
        compose.runOnUiThread {
            val now = android.os.SystemClock.uptimeMillis()
            view.dispatchTouchEvent(android.view.MotionEvent.obtain(now, now, android.view.MotionEvent.ACTION_DOWN, 10f, 10f, 0))
            view.dispatchTouchEvent(android.view.MotionEvent.obtain(now, now + 5, android.view.MotionEvent.ACTION_CANCEL, 10f, 10f, 0))
        }
        compose.waitUntil(timeoutMillis = 5_000) { sent("terminal.modes").isNotEmpty() }
        compose.waitForIdle()
        return repository to view
    }

    @Test
    fun theBottomButtonShowsOnlyWhileTheTuiIsAwayFromTheLatestOutput() {
        val (repository, view) = tuiSession()
        assertTrue("at the latest output there is no button", !bottomButtonShown())

        // Finger down = toward older output.
        drag(view, view.width / 2f, view.height * 0.2f, view.width / 2f, view.height * 0.6f)
        compose.waitUntil(timeoutMillis = 5_000) { bottomButtonShown() }

        // Back down past where it started: the TUI is at its newest output again.
        val downsBefore = sent("terminal.touch_scroll").count { it.optString("direction") == "down" }
        drag(view, view.width / 2f, view.height * 0.8f, view.width / 2f, view.height * 0.1f)
        compose.waitUntil(timeoutMillis = 5_000) {
            sent("terminal.touch_scroll").count { it.optString("direction") == "down" } > downsBefore
        }
        compose.waitUntil(timeoutMillis = 5_000) { !bottomButtonShown() }
        repository.detach()
    }

    @Test
    fun theHostsViewportStateShowsAndClearsTheBottomButton() {
        val repository = connectedRepository()
        showSession(repository, "w5")
        compose.waitForIdle()
        assertTrue(!bottomButtonShown())

        // Scrolled up elsewhere (no drag on this phone): the Host says so.
        pushStatus(repository, true)
        compose.waitUntil(timeoutMillis = 5_000) { bottomButtonShown() }
        // Back at the newest row.
        pushStatus(repository, false)
        compose.waitUntil(timeoutMillis = 5_000) { !bottomButtonShown() }
        repository.detach()
    }

    @Test
    fun theHostReachingTheBottomClearsADragEstimate() {
        val (repository, view) = tuiSession()
        drag(view, view.width / 2f, view.height * 0.2f, view.width / 2f, view.height * 0.6f)
        compose.waitUntil(timeoutMillis = 5_000) { bottomButtonShown() }
        // The TUI quit to the shell and the Host reports the viewport at its newest row.
        pushStatus(repository, false)
        compose.waitUntil(timeoutMillis = 5_000) { !bottomButtonShown() }
        repository.detach()
    }

    @Test
    fun aSidewaysSwipeOpensTheNextTab() {
        val repository = connectedRepository()
        showSession(repository, "w5")
        compose.waitForIdle()
        val view = findTerminalView()
        // Right to left = next tab: w5 -> w7 (creation order w5, w7, w12).
        drag(view, view.width * 0.85f, view.height / 2f, view.width * 0.1f, view.height / 2f + 4f, stepMs = 8)
        compose.waitUntil(timeoutMillis = 5_000) {
            sent("terminal.attach").any { it.optString("terminalId") == "w7" }
        }
        assertTrue("a swipe must not scroll", sent("terminal.touch_scroll").isEmpty() && sent("terminal.history").isEmpty())
        repository.detach()
    }

    @Test
    fun aPickedThemeBecomesTheDefaultAndRecolorsTheTerminal() {
        val repository = connectedRepository()
        showSession(repository, "w5")
        compose.onNodeWithContentDescription(text(R.string.more_options)).performClick()
        compose.onNodeWithText(text(R.string.terminal_theme)).performClick()
        compose.onNodeWithText("Dracula").performClick()
        compose.waitForIdle()
        val context = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        assertEquals("dracula", TerminalThemeStore.defaultTheme(context).id)
        val view = findTerminalView()
        compose.runOnUiThread {
            val palette = view.mEmulator.mColors.mCurrentColors
            assertEquals(0xFF282A36.toInt(), palette[com.termux.terminal.TextStyle.COLOR_INDEX_BACKGROUND])
            assertEquals(0xFFFF5555.toInt(), palette[1])
        }
        // The header/footer and system bar strip follow the theme too.
        assertEquals(androidx.compose.ui.graphics.Color(0xFF282A36), TerminalChrome.backdrop)
        TerminalThemeStore.setDefault(context, TerminalThemes.Default)
        repository.detach()
    }

    @Test
    fun findPagesBackThroughTheWholeScrollback() {
        pagedTotal = 3_000
        val repository = connectedRepository()
        showSession(repository, "w5")
        // 찾기는 더보기 메뉴 액션 아이템으로 이동했다(우측 아이콘 정리).
        compose.onNodeWithContentDescription(text(R.string.more_options)).performClick()
        compose.onNodeWithText(text(R.string.terminal_find)).performClick()
        compose.onNodeWithContentDescription(text(R.string.find_input)).performTextInput("needle")
        // Row 42 is only in the third page from the bottom.
        compose.waitUntil(timeoutMillis = 8_000) {
            compose.onAllNodesWithText("1/1").fetchSemanticsNodes().isNotEmpty()
        }
        val pages = sent("terminal.history")
        assertEquals(listOf(0, 1000, 2000), pages.map { it.optInt("offset", 0) })
        assertTrue(pages.drop(1).all { it.optLong("anchorTotal") == 3_000L })
        val view = findTerminalView()
        compose.runOnUiThread { assertEquals(3_000 - view.mEmulator.mRows, view.historyRows) }
        repository.detach()
    }

    @Test
    fun scrollingNearTheOldestRowLoadsTheNextPage() {
        pagedTotal = 3_000
        val repository = connectedRepository()
        showSession(repository, "w5")
        compose.onNodeWithContentDescription(text(R.string.more_options)).performClick()
        compose.onNodeWithText(text(R.string.terminal_history_load)).performClick()
        compose.waitUntil(timeoutMillis = 5_000) {
            compose.onAllNodesWithText("↓ LIVE").fetchSemanticsNodes().isNotEmpty()
        }
        val view = findTerminalView()
        compose.runOnUiThread { view.scrollHistoryToRow(-view.historyRows) }
        compose.waitUntil(timeoutMillis = 5_000) { sent("terminal.history").size >= 2 }
        assertEquals(1000, sent("terminal.history")[1].optInt("offset"))
        repository.detach()
    }

    @Test
    fun theNewTabButtonOpensAShellAsTheNextTab() {
        val repository = connectedRepository()
        showSession(repository, "w5")
        compose.onNodeWithContentDescription(text(R.string.session_tab_new)).performClick()
        // The reply is posted to the main looper from a click-launched coroutine; pump it
        // explicitly (Robolectric's paused looper is not drained by waitUntil alone here).
        repeat(30) {
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            compose.mainClock.advanceTimeBy(50)
        }
        compose.waitUntil(timeoutMillis = 5_000) {
            sent("terminal.attach").any { it.optString("terminalId") == "w20" }
        }
        compose.onAllNodesWithText("fresh").fetchSemanticsNodes().let { assertTrue(it.isNotEmpty()) }
        repository.detach()
    }

    @Test
    fun closingTheCurrentTabConfirmsThenMovesToItsNeighbour() {
        val repository = connectedRepository()
        showSession(repository, "w5")
        compose.onNodeWithContentDescription(text(R.string.session_tab_close, "api")).performClick()
        compose.onNodeWithText(text(R.string.session_end_confirm)).performClick()
        compose.waitUntil(timeoutMillis = 5_000) {
            sent("terminal.close").any { it.optString("terminalId") == "w5" } &&
                sent("terminal.attach").any { it.optString("terminalId") == "w7" }
        }
        // Still in a session (the neighbour), not back on the hub.
        assertTrue(sessionTitleShown())
        repository.detach()
    }

    @Test
    fun aSidewaysDragShowsTheNeighbourBesideTheTerminal() {
        val repository = connectedRepository()
        showSession(repository, "w5")
        compose.waitForIdle()
        val view = findTerminalView()
        compose.runOnUiThread {
            val down = android.os.SystemClock.uptimeMillis()
            val y = view.height / 2f
            view.dispatchTouchEvent(android.view.MotionEvent.obtain(down, down, android.view.MotionEvent.ACTION_DOWN, view.width * 0.8f, y, 0))
            for (i in 1..8) {
                val x = view.width * (0.8f - 0.05f * i)
                view.dispatchTouchEvent(android.view.MotionEvent.obtain(down, down + 16L * i, android.view.MotionEvent.ACTION_MOVE, x, y, 0))
            }
        }
        compose.waitForIdle()
        // Finger still down: the next tab's preview is laid out beside the current terminal.
        compose.runOnUiThread {
            val root = (compose as androidx.compose.ui.test.junit4.AndroidComposeTestRule<*, *>).activity.window.decorView
            assertEquals(2, countViews(root))
        }
        compose.runOnUiThread {
            val now = android.os.SystemClock.uptimeMillis()
            view.dispatchTouchEvent(android.view.MotionEvent.obtain(now, now, android.view.MotionEvent.ACTION_CANCEL, 0f, 0f, 0))
        }
        repository.detach()
    }

    @Test
    fun aKeyboardOverTheSnapshotDoesNotPushTheReadRowsAway() {
        val repository = connectedRepository()
        showSession(repository, "w5")
        // 찾기는 더보기 메뉴 액션 아이템으로 이동했다(우측 아이콘 정리).
        compose.onNodeWithContentDescription(text(R.string.more_options)).performClick()
        compose.onNodeWithText(text(R.string.terminal_find)).performClick()
        compose.waitUntil(timeoutMillis = 5_000) {
            compose.onAllNodesWithText("↓ LIVE").fetchSemanticsNodes().isNotEmpty()
        }
        val view = findTerminalView()
        compose.runOnUiThread {
            val bitmap = android.graphics.Bitmap.createBitmap(view.width, view.height, android.graphics.Bitmap.Config.ARGB_8888)
            view.draw(android.graphics.Canvas(bitmap))
            // Find pushes the terminal down: the snapshot opens with the screen's first row at the top.
            assertEquals(0f, view.getPointY(0).toFloat(), 1.5f)
            view.scrollHistoryToRow(-10)
            view.draw(android.graphics.Canvas(bitmap))
            val before = view.getPointY(-10)
            // The keyboard slides in over ~20 frames, taking a third of the view.
            val full = view.height
            val shorter = full - full / 3
            for (step in 1..20) {
                val h = full - (full - shorter) * step / 20
                view.measure(
                    android.view.View.MeasureSpec.makeMeasureSpec(view.width, android.view.View.MeasureSpec.EXACTLY),
                    android.view.View.MeasureSpec.makeMeasureSpec(h, android.view.View.MeasureSpec.EXACTLY),
                )
                view.layout(view.left, view.top, view.right, view.top + h)
                view.draw(android.graphics.Canvas(bitmap))
                assertEquals("row -10 moved at frame $step", before.toFloat(), view.getPointY(-10).toFloat(), 1.5f)
            }
            assertTrue("still the snapshot", view.isShowingHistory())
            // The rows hidden under the keyboard are still reachable by scrolling down.
            val lastRow = view.mEmulator.mRows - 1
            view.scrollHistoryToRow(lastRow)
            view.draw(android.graphics.Canvas(bitmap))
            assertTrue("newest row reachable above the keyboard", view.getPointY(lastRow) <= shorter + 1)
            // Centring a match uses the visible (shorter) height.
            view.scrollHistoryToRow(-20)
            view.draw(android.graphics.Canvas(bitmap))
            val centre = view.getPointY(-20)
            assertTrue("match centred in the visible part: $centre of $shorter", kotlin.math.abs(centre - shorter / 2) < view.mRenderer.fontLineSpacing * 1.5f)
        }
        repository.detach()
    }

    @Test
    fun whileFindIsOpenTheLiveScreenStaysTopAnchoredAndThePtyKeepsItsSize() {
        val repository = connectedRepository()
        showSession(repository, "w5")
        compose.waitForIdle()
        val view = findTerminalView()
        val resizesBefore = sent("terminal.resize").size
        compose.runOnUiThread {
            val bitmap = android.graphics.Bitmap.createBitmap(view.width, view.height, android.graphics.Bitmap.Config.ARGB_8888)
            // What find sets before its bar and keyboard shrink the view (snapshot not here yet).
            view.setHoldRowsOnShrink(true)
            val rows = view.mEmulator.mRows
            val full = view.height
            for (step in 1..20) {
                val h = full - (full / 2) * step / 20
                view.measure(
                    android.view.View.MeasureSpec.makeMeasureSpec(view.width, android.view.View.MeasureSpec.EXACTLY),
                    android.view.View.MeasureSpec.makeMeasureSpec(h, android.view.View.MeasureSpec.EXACTLY),
                )
                view.layout(view.left, view.top, view.right, view.top + h)
                view.draw(android.graphics.Canvas(bitmap))
                assertEquals("first row left the top at frame $step", 0f, view.getPointY(0).toFloat(), 1.5f)
            }
            assertEquals("grid kept its rows", rows, view.mEmulator.mRows)
        }
        compose.mainClock.advanceTimeBy(600)
        assertEquals("no PTY resize while find shortens the view", resizesBefore, sent("terminal.resize").size)
        repository.detach()
    }

    /** Android 15 and older hand back to the focused view as a key. */
    @Test
    fun backFromAFocusedTerminalIsNotTypedIntoIt() {
        val repository = connectedRepository()
        showSession(repository, "w5")
        compose.waitForIdle()
        val view = findTerminalView()
        val typed = sent("terminal.input").size
        compose.runOnUiThread {
            view.requestFocus()
            listOf(android.view.KeyEvent.ACTION_DOWN, android.view.KeyEvent.ACTION_UP).forEach { action ->
                val key = android.view.KeyEvent(action, android.view.KeyEvent.KEYCODE_BACK)
                assertEquals("before the keyboard sees it", false, view.onKeyPreIme(key.keyCode, key))
                val taken = if (action == android.view.KeyEvent.ACTION_DOWN) view.onKeyDown(key.keyCode, key) else view.onKeyUp(key.keyCode, key)
                assertEquals("left for the app to leave the session", false, taken)
            }
        }
        compose.mainClock.advanceTimeBy(300)
        assertEquals(typed, sent("terminal.input").size)
        repository.detach()
    }

    private fun countViews(view: android.view.View): Int {
        var count = if (view is TerminalView) 1 else 0
        if (view is android.view.ViewGroup) for (i in 0 until view.childCount) count += countViews(view.getChildAt(i))
        return count
    }

    private fun findTerminalView(): TerminalView {
        var found: TerminalView? = null
        compose.runOnUiThread {
            // The compose rule owns its own activity; walk its window.
            val root = (compose as androidx.compose.ui.test.junit4.AndroidComposeTestRule<*, *>).activity.window.decorView
            found = findIn(root)
        }
        return found ?: error("TerminalView not in the window")
    }

    private fun findIn(view: android.view.View): TerminalView? {
        if (view is TerminalView) return view
        if (view is android.view.ViewGroup) {
            for (i in 0 until view.childCount) findIn(view.getChildAt(i))?.let { return it }
        }
        return null
    }
}
