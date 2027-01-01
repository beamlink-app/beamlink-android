package com.getbeamlink.terminal

import androidx.activity.OnBackPressedDispatcher
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.getbeamlink.BeamLinkTheme
import com.getbeamlink.R
import com.getbeamlink.SharedFileDownloadCoordinator
import com.getbeamlink.protocol.ControlMessage
import com.getbeamlink.protocol.ControlMessageType
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The top of the workspace list: the session last used on this Mac, then the ones waiting for an answer. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
// The session screen hosts a real TerminalView: it needs real font metrics.
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TerminalHubResumeCardTest {
    @get:Rule
    val compose = createComposeRule()

    private val app get() = RuntimeEnvironment.getApplication()
    private val label get() = app.getString(R.string.session_continue)
    private lateinit var dispatcher: OnBackPressedDispatcher

    /** A Mac with [sessions] (id to name), the [waiting] ones stopped for an answer. */
    private fun show(mac: String, sessions: Map<String, String>, waiting: Set<String> = emptySet()): TerminalRepository {
        val repository = TerminalRepository()
        repository.attach(
            TerminalRepository.CommandSender { message ->
                val body = message.terminalPayload?.let(::JSONObject) ?: return@CommandSender
                val data = JSONObject()
                if (body.optString("type") == "terminal.list") {
                    data.put(
                        "terminals",
                        JSONArray(
                            sessions.map { (id, name) ->
                                JSONObject().put("terminalId", id).put("label", name)
                                    .put("status", if (id in waiting) "blocked" else "idle")
                            },
                        ),
                    )
                }
                repository.onControlMessage(
                    ControlMessage(
                        type = ControlMessageType.TERMINAL_RESPONSE,
                        requestId = message.requestId,
                        terminalPayload = JSONObject().put("ok", true).put("data", data).toString(),
                    ),
                )
            },
            hostFingerprint = mac,
        )
        compose.setContent {
            dispatcher = LocalOnBackPressedDispatcherOwner.current!!.onBackPressedDispatcher
            BeamLinkTheme {
                TerminalWorkspaceScreen(
                    repository = repository,
                    downloadCoordinator = SharedFileDownloadCoordinator(),
                    onBack = {},
                )
            }
        }
        compose.waitUntil(5_000) { repository.state.value.terminals.size == sessions.size }
        compose.waitForIdle()
        return repository
    }

    private fun cardCount() = compose.onAllNodesWithText(label).fetchSemanticsNodes().size

    private fun sessionShown() =
        compose.onAllNodesWithContentDescription(app.getString(R.string.session_switch)).fetchSemanticsNodes().isNotEmpty()

    /** Names on the card from top to bottom: the rows between its label and the next title. */
    private fun onCard(vararg names: String): List<String> {
        val from = compose.onNodeWithText(label).fetchSemanticsNode().boundsInRoot.bottom
        val to = compose.onAllNodesWithText(app.getString(R.string.project_add)).fetchSemanticsNodes().first().boundsInRoot.top
        return names.flatMap { name ->
            compose.onAllNodesWithText(name).fetchSemanticsNodes().map { it.boundsInRoot.top }.filter { it in from..to }.map { it to name }
        }.sortedBy { it.first }.map { it.second }
    }

    @Test
    fun theCardShowsTheLastThreeSessionsNewestFirstAndOpensThem() {
        listOf("w5", "w6", "w7", "w8").forEach { RecentTerminalStore.opened(app, "AA:BB", it) }
        val repository = show("aa:bb", mapOf("w5" to "api", "w6" to "web", "w7" to "docs", "w8" to "db"))

        assertEquals(listOf("db", "docs", "web"), onCard("api", "web", "docs", "db"))
        compose.onAllNodesWithText("docs")[0].performClick()
        compose.waitUntil(5_000) { sessionShown() }
        assertEquals("w7", RecentTerminalStore.load(app, "AA:BB").first())
        repository.detach()
    }

    @Test
    fun openingAnotherSessionPutsItFirst() {
        RecentTerminalStore.opened(app, "AA:BB", "w6")
        val repository = show("AA:BB", mapOf("w5" to "api", "w6" to "web"))

        compose.onNode(hasText("api")).performClick()
        compose.waitUntil(5_000) { sessionShown() }
        compose.runOnIdle { dispatcher.onBackPressed() }
        compose.waitUntil(5_000) { !sessionShown() }
        assertEquals(listOf("api", "web"), onCard("api", "web"))
        assertEquals(listOf("w5", "w6"), RecentTerminalStore.load(app, "AA:BB"))
        repository.detach()
    }

    @Test
    fun anEndedSessionGivesWayToTheOneBefore() {
        listOf("w5", "w9").forEach { RecentTerminalStore.opened(app, "AA:BB", it) }
        val repository = show("AA:BB", mapOf("w5" to "api", "w6" to "web"))
        assertEquals(listOf("api"), onCard("api", "web"))
        repository.detach()
    }

    @Test
    fun thereIsNoCardBeforeTheFirstSessionOrForAnotherMac() {
        // Session ids are per Mac: the same id elsewhere is a different session.
        RecentTerminalStore.opened(app, "CC:DD", "w5")
        val repository = show("AA:BB", mapOf("w5" to "api", "w6" to "web"))
        assertEquals(0, cardCount())
        repository.detach()
    }

    private fun waitingTitle(count: Int) = "${app.getString(R.string.agent_status_blocked)} ($count)"

    private fun count(text: String) = compose.onAllNodesWithText(text).fetchSemanticsNodes().size

    @Test
    fun sessionsWaitingForAnAnswerAreGatheredOnTop() {
        listOf("w5", "w6").forEach { RecentTerminalStore.opened(app, "AA:BB", it) }
        val repository = show("AA:BB", mapOf("w5" to "api", "w6" to "web", "w7" to "docs"), waiting = setOf("w5", "w7"))

        // "api" was used lately, but it waits for an answer: it is listed with the others that do, not above them.
        compose.onNodeWithText(waitingTitle(2)).assertIsDisplayed()
        assertEquals(listOf("web", "api", "docs"), onCard("api", "web", "docs"))
        assertEquals("once on top, once in its place", listOf(2, 2, 2), listOf("api", "web", "docs").map(::count))
        compose.onAllNodesWithText("docs")[0].performClick()
        compose.waitUntil(5_000) { sessionShown() }
        assertEquals("w7", RecentTerminalStore.load(app, "AA:BB").first())
        repository.detach()
    }

    @Test
    fun eachPartIsThereOnlyWhenItHasSomething() {
        RecentTerminalStore.opened(app, "AA:BB", "w5")
        val waiting = show("AA:BB", mapOf("w5" to "api", "w6" to "web"), waiting = setOf("w5"))
        assertEquals(0, cardCount())
        assertEquals(1, count(waitingTitle(1)))
        waiting.detach()
    }

    @Test
    fun withNothingWaitingThereIsNoTitleForIt() {
        RecentTerminalStore.opened(app, "AA:BB", "w5")
        val repository = show("AA:BB", mapOf("w5" to "api", "w6" to "web"))
        assertEquals(1, cardCount())
        assertEquals(0, count(waitingTitle(0)) + count(waitingTitle(1)))
        repository.detach()
    }

    @Test
    fun theStoreKeepsTheLatestFirstAndForgetsARemovedMac() {
        (1..12).forEach { RecentTerminalStore.opened(app, "AA:BB", "w$it") }
        RecentTerminalStore.opened(app, "aa:bb", "w5")
        assertEquals(
            listOf("w5", "w12", "w11", "w10", "w9", "w8", "w7", "w6", "w4", "w3"),
            RecentTerminalStore.load(app, "AA:BB"),
        )
        RecentTerminalStore.opened(app, "CC:DD", "w1")
        RecentTerminalStore.forget(app, "aa:bb")
        assertEquals(emptyList<String>(), RecentTerminalStore.load(app, "AA:BB"))
        assertEquals(listOf("w1"), RecentTerminalStore.load(app, "CC:DD"))
    }
}
