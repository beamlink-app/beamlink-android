package com.getbeamlink.terminal

import androidx.activity.OnBackPressedDispatcher
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.foundation.clickable
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.getbeamlink.BeamLinkTheme
import com.getbeamlink.R
import com.getbeamlink.SharedFileDownloadCoordinator
import com.getbeamlink.protocol.ControlMessage
import com.getbeamlink.protocol.ControlMessageType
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

/** Several Macs in one workspace list: a section each, and what is gathered from all of them on top. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TerminalHubMacSectionsTest {
    @get:Rule
    val compose = createComposeRule()

    private val app get() = RuntimeEnvironment.getApplication()
    private lateinit var dispatcher: OnBackPressedDispatcher
    private var showMac by mutableStateOf<ShowMacRequest?>(null)
    private var addDeviceTaps = 0

    private inner class FakeMac(val id: String, val sessions: Map<String, String>, val waiting: Set<String> = emptySet()) {
        val commands = CopyOnWriteArrayList<JSONObject>()
        val repository = TerminalRepository()

        init {
            repository.attach(
                TerminalRepository.CommandSender { message ->
                    val body = message.terminalPayload?.let(::JSONObject) ?: return@CommandSender
                    commands += body
                    val data = JSONObject()
                    when (body.optString("type")) {
                        "terminal.list" -> data.put("terminals", JSONArray(sessions.map { (id, name) -> row(id, name) }))
                        "terminal.create" -> data.put("terminal", row("new", "new on $id"))
                    }
                    repository.onControlMessage(
                        ControlMessage(
                            type = ControlMessageType.TERMINAL_RESPONSE,
                            requestId = message.requestId,
                            terminalPayload = JSONObject().put("ok", true).put("data", data).toString(),
                        ),
                    )
                },
                hostFingerprint = id,
            )
        }

        private fun row(id: String, name: String) = JSONObject().put("terminalId", id).put("label", name)
            .put("status", if (id in waiting) "blocked" else "idle")

        fun asked(type: String) = commands.count { it.optString("type") == type }
    }

    private val macs = mutableListOf<FakeMac>()

    @After
    fun tearDown() = macs.forEach { it.repository.detach() }

    /** The first of [shown] is on the main connection. */
    private fun show(vararg shown: FakeMac, unreachable: Set<String> = emptySet()) {
        macs += shown
        compose.setContent {
            dispatcher = LocalOnBackPressedDispatcherOwner.current!!.onBackPressedDispatcher
            BeamLinkTheme {
                TerminalWorkspaceScreen(
                    repository = shown.first().repository,
                    downloadCoordinator = SharedFileDownloadCoordinator(),
                    macs = shown.map { mac ->
                        WorkspaceMac(mac.id, "Mac ${mac.id}", mac.repository, showsSessions = mac.id !in unreachable) { fold ->
                            Text("title ${mac.id}", Modifier.clickable { fold!!.onToggle() })
                        }
                    },
                    showMac = showMac,
                    onMacShown = { showMac = null },
                    onAddDevice = { addDeviceTaps++ },
                    onBack = {},
                )
            }
        }
        // The workspace loads the main Mac's list; the extra links load their own.
        compose.runOnIdle { shown.drop(1).forEach { mac -> Thread { kotlinx.coroutines.runBlocking { mac.repository.refreshTerminals() } }.start() } }
        compose.waitUntil(5_000) { shown.all { it.repository.state.value.terminals.size == it.sessions.size } }
        compose.waitForIdle()
    }

    private fun tops(text: String) = compose.onAllNodesWithText(text).fetchSemanticsNodes().map { it.boundsInRoot.top }

    private fun sessionShown() =
        compose.onAllNodesWithContentDescription(app.getString(R.string.subagents)).fetchSemanticsNodes().isNotEmpty()

    private fun back() {
        compose.runOnIdle { dispatcher.onBackPressed() }
        compose.waitUntil(5_000) { !sessionShown() }
    }

    @Test
    fun eachMacHasItsOwnSectionInTheGivenOrder() {
        show(FakeMac("AA", mapOf("w5" to "api")), FakeMac("BB", mapOf("w5" to "web")))
        val order = listOf("title AA", "api", "title BB", "web").map { tops(it).single() }
        assertEquals(order.sorted(), order)
    }

    @Test
    fun aSessionOpensOnItsOwnMacThoughAnotherHasTheSameId() {
        val main = FakeMac("AA", mapOf("w5" to "api"))
        val other = FakeMac("BB", mapOf("w5" to "web"))
        show(main, other)
        compose.onNodeWithText("web").performClick()
        compose.waitUntil(5_000) { sessionShown() && other.asked("terminal.attach") > 0 }
        assertEquals(0, main.asked("terminal.attach"))
        assertEquals(listOf("w5"), RecentTerminalStore.load(app, "BB"))
        assertEquals(emptyList<String>(), RecentTerminalStore.load(app, "AA"))
        assertEquals(LastTerminalStore.Entry("BB", "w5"), LastTerminalStore.load(app))
        back()
    }

    @Test
    fun aMacThatCannotBeReachedShowsItsTitleOnly() {
        RecentTerminalStore.opened(app, "BB", "w6")
        show(
            FakeMac("AA", mapOf("w5" to "api")),
            FakeMac("BB", mapOf("w6" to "web", "w7" to "docs"), waiting = setOf("w7")),
            unreachable = setOf("BB"),
        )
        compose.onNodeWithText("title BB").assertIsDisplayed()
        assertEquals(0, tops("web").size + tops("docs").size)
        assertEquals(1, tops(app.getString(R.string.project_add)).size)
    }

    @Test
    fun theTopGathersEveryMacAndNamesIt() {
        // Four on AA after the one on BB: BB keeps its place on the card anyway.
        RecentTerminalStore.opened(app, "BB", "w5")
        listOf("w1", "w2", "w3", "w4").forEach { RecentTerminalStore.opened(app, "AA", it) }
        show(
            FakeMac("AA", mapOf("w1" to "one", "w2" to "two", "w3" to "three", "w4" to "four")),
            FakeMac("BB", mapOf("w5" to "web", "w6" to "ask"), waiting = setOf("w6")),
        )
        val sections = tops("title AA").single()
        val gathered = listOf("one", "two", "three", "four", "web", "ask").filter { name -> tops(name).any { it < sections } }
        assertEquals(listOf("three", "four", "web", "ask"), gathered)
        assertTrue("newest first", tops("four").min() < tops("three").min() && tops("three").min() < tops("web").min())
        compose.onNodeWithText("${app.getString(R.string.agent_status_blocked)} (1)").assertIsDisplayed()
        assertEquals("its two rows on top say where they are", 2, tops("Mac BB").size)
        assertEquals(2, tops("Mac AA").size)
    }

    @Test
    fun addingADeviceIsBelowTheLastSectionAlsoWhenAllAreFolded() {
        show(FakeMac("AA", mapOf("w5" to "api")), FakeMac("BB", mapOf("w6" to "web")))
        val add = app.getString(R.string.add_device)
        assertTrue(tops("web").single() < tops(add).single())

        compose.onNodeWithText("title AA").performClick()
        compose.onNodeWithText("title BB").performClick()
        compose.waitForIdle()
        assertEquals(0, tops("api").size + tops("web").size)
        assertTrue(tops("title BB").single() < tops(add).single())
        compose.onNodeWithText(add).assertIsDisplayed().performClick()
        assertEquals(1, addDeviceTaps)
    }

    @Test
    fun withOneMacRowsDoNotNameIt() {
        RecentTerminalStore.opened(app, "AA", "w5")
        show(FakeMac("AA", mapOf("w5" to "api")))
        assertEquals(2, tops("api").size)
        assertEquals(0, tops("Mac AA").size)
    }

    @Test
    fun choosingAMacGoesToItsSectionAndAddsThere() {
        val main = FakeMac("AA", (1..30).associate { "w$it" to "a$it" })
        val other = FakeMac("BB", (1..30).associate { "w$it" to "b$it" })
        show(main, other)
        assertEquals("far below", 0, tops("title BB").size)

        compose.runOnIdle { showMac = ShowMacRequest("bb") }
        // Looking at the screen first is what lets it draw.
        compose.waitUntil(5_000) { tops("title BB").isNotEmpty() && showMac == null }
        compose.waitForIdle()
        assertTrue("at the top", tops("title BB").single() < tops("b1").single())
        assertEquals(0, tops("a30").size)

        compose.onNodeWithContentDescription(app.getString(R.string.terminal_new)).performClick()
        compose.waitUntil(5_000) { other.asked("terminal.create") == 1 }
        assertEquals(0, main.asked("terminal.create"))
    }

    @Test
    fun aFoldedSectionKeepsItsTitleAndOpensAgainWhenItsMacIsChosen() {
        RecentTerminalStore.opened(app, "AA", "w5")
        show(FakeMac("AA", mapOf("w5" to "api", "w6" to "docs")), FakeMac("BB", mapOf("w5" to "web")))
        compose.onNodeWithText("title AA").performClick()
        compose.waitForIdle()
        assertEquals("the card on top still has it", 1, tops("api").size)
        assertEquals(0, tops("docs").size)
        assertEquals("the other Mac stays open", 1, tops("web").size)
        assertEquals(setOf("AA|"), HubCollapseStore.load(app))

        compose.runOnIdle { showMac = ShowMacRequest("AA") }
        compose.waitUntil(5_000) { tops("docs").isNotEmpty() && showMac == null }
        assertEquals(emptySet<String>(), HubCollapseStore.load(app))
    }

    @Test
    fun theCommonOrderCoversOlderRecordsAndForgetsARemovedMac() {
        // Saved before the common order was kept.
        app.getSharedPreferences("beamlink_recent_terminals", 0).edit().putString("CC", "w8\nw9").commit()
        RecentTerminalStore.opened(app, "aa", "w1")
        RecentTerminalStore.opened(app, "BB", "w1")
        RecentTerminalStore.opened(app, "AA", "w2")
        assertEquals(
            listOf("AA" to "w2", "BB" to "w1", "AA" to "w1", "CC" to "w8", "CC" to "w9"),
            RecentTerminalStore.loadAll(app, listOf("AA", "BB", "CC")),
        )
        assertEquals(listOf("BB" to "w1"), RecentTerminalStore.loadAll(app, listOf("BB")))
        RecentTerminalStore.forget(app, "aa")
        assertEquals(listOf("BB" to "w1"), RecentTerminalStore.loadAll(app, listOf("AA", "BB")))
    }

    @Test
    fun aNewConnectionStartsFromWhatTheOtherOneKnew() {
        val known = FakeMac("AA", mapOf("w5" to "api")).also { macs += it }
        kotlinx.coroutines.runBlocking { known.repository.refreshTerminals() }
        val fresh = TerminalRepository()
        fresh.seed(known.repository.state.value)
        assertEquals(listOf("w5"), fresh.state.value.terminals.map { it.id })
        assertTrue("not connected by that", !fresh.state.value.attached && fresh.state.value.listedEpoch == -1L)

        val busy = FakeMac("BB", mapOf("w6" to "web")).also { macs += it }
        kotlinx.coroutines.runBlocking { busy.repository.refreshTerminals() }
        busy.repository.seed(known.repository.state.value)
        assertEquals(listOf("w6"), busy.repository.state.value.terminals.map { it.id })
    }
}
