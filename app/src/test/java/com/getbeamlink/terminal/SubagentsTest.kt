package com.getbeamlink.terminal

import androidx.compose.ui.test.assertIsDisplayed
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
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SubagentsTest {
    @get:Rule
    val compose = createComposeRule()

    private val app get() = RuntimeEnvironment.getApplication()
    private val repository = TerminalRepository()
    private val asked = AtomicInteger()

    /** Error code the Mac app answers the question with. */
    @Volatile
    private var refusal: String? = null

    @Volatile
    private var agent = "claude"

    private val answer = """{"subagents":[
        {"terminalId":"w5","id":"a","description":"Find callers","kind":"explore","state":"working"},
        {"terminalId":"w5","id":"b","description":"","kind":"","state":"done"},
        {"terminalId":"w6","id":"c","description":"Write tests","kind":"general","state":"waiting"},
        {"terminalId":"","id":"d"},{"terminalId":"w6"}]}"""

    private fun attach() = repository.attach(
        TerminalRepository.CommandSender { message ->
            val body = message.terminalPayload?.let(::JSONObject) ?: return@CommandSender
            val question = body.optString("type") == "app.call" && body.optString("method") == "agent.subagents"
            if (question) asked.incrementAndGet()
            val code = refusal.takeIf { question }
            val reply = if (code != null) {
                JSONObject().put("ok", false).put("error", JSONObject().put("code", code).put("message", "no"))
            } else {
                val data = when {
                    question -> JSONObject(answer)
                    body.optString("type") == "terminal.list" -> JSONObject().put(
                        "terminals",
                        JSONArray().put(JSONObject().put("terminalId", "w5").put("label", "api").put("agent", agent).put("status", "idle")),
                    )
                    else -> JSONObject()
                }
                JSONObject().put("ok", true).put("data", data)
            }
            repository.onControlMessage(
                ControlMessage(
                    type = ControlMessageType.TERMINAL_RESPONSE,
                    requestId = message.requestId,
                    terminalPayload = reply.toString(),
                ),
            )
        },
        hostFingerprint = "AA",
    )

    /** Off the main thread, as in the app. */
    private fun run(block: suspend () -> Unit) {
        val thread = Thread { runBlocking { block() } }
        thread.start()
        compose.waitUntil(5_000) { !thread.isAlive }
    }

    @After
    fun tearDown() = repository.detach()

    @Test
    fun theAnswerIsReadByTerminal() {
        val read = SubagentWire.parse(JSONObject(answer))
        assertEquals(setOf("w5", "w6"), read.keys)
        assertEquals(Subagent("a", "Find callers", "explore", AgentStatus.WORKING), read.getValue("w5").first())
        assertEquals(listOf(AgentStatus.WORKING, AgentStatus.DONE), read.getValue("w5").map { it.status })
        assertEquals(listOf(AgentStatus.IDLE), read.getValue("w6").map { it.status })
        assertTrue(SubagentWire.parse(JSONObject()).isEmpty())
    }

    @Test
    fun anOlderMacAppIsAskedOncePerConnection() {
        refusal = "UNKNOWN_METHOD"
        attach()
        run { repository.refreshTerminals() }
        repeat(2) { run { repository.refreshSubagents() } }
        assertEquals(1, asked.get())
        assertFalse(repository.state.value.tellsSubagents)

        refusal = null
        attach()
        run { repository.refreshSubagents() }
        assertEquals(2, repository.state.value.subagents.getValue("w5").size)
    }

    @Test
    fun aPassingFailureKeepsTheListAndIsAskedAgain() {
        attach()
        run { repository.refreshTerminals() }
        run { repository.refreshSubagents() }
        refusal = "API_TIMEOUT"
        run { repository.refreshSubagents() }
        assertEquals(2, repository.state.value.subagents.getValue("w5").size)
        assertTrue(repository.state.value.tellsSubagents)
    }

    @Test
    fun withoutAnAgentThatHasThemNothingIsAsked() {
        agent = "codex"
        attach()
        run { repository.refreshTerminals() }
        run { repository.refreshSubagents() }
        assertEquals(0, asked.get())
    }

    @Test
    fun theListUnfoldsThemUnderTheirSessionAndOneOpensIt() {
        attach()
        compose.setContent {
            BeamLinkTheme {
                TerminalWorkspaceScreen(repository = repository, downloadCoordinator = SharedFileDownloadCoordinator(), onBack = {})
            }
        }
        run { repository.refreshTerminals() }
        run { repository.refreshSubagents() }
        compose.waitForIdle()
        assertEquals("folded at first", 0, compose.onAllNodesWithText("Find callers").fetchSemanticsNodes().size)

        compose.onNodeWithText(app.getString(R.string.subagents_count, 2), substring = true).performClick()
        compose.onNodeWithText("Find callers").assertIsDisplayed().performClick()
        compose.waitUntil(5_000) {
            compose.onAllNodesWithContentDescription(app.getString(R.string.subagents)).fetchSemanticsNodes().isNotEmpty()
        }
    }

    @Test
    fun theSheetListsThem() {
        compose.setContent {
            BeamLinkTheme { SubagentsSheetContent(SubagentWire.parse(JSONObject(answer)).getValue("w5"), supported = true) }
        }
        compose.onNodeWithText("Find callers").assertIsDisplayed()
        compose.onNodeWithText("explore").assertIsDisplayed()
        compose.onNodeWithText("b").assertIsDisplayed()
    }

    @Test
    fun anEmptySheetSaysWhenTheMacNeedsAnUpdate() {
        compose.setContent { BeamLinkTheme { SubagentsSheetContent(emptyList(), supported = false) } }
        compose.onNodeWithText(app.getString(R.string.subagents_update_mac)).assertIsDisplayed()
    }
}
