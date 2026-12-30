package com.getbeamlink.terminal

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import com.getbeamlink.BeamLinkTheme
import com.getbeamlink.SharedFileDownloadCoordinator
import com.getbeamlink.protocol.ControlMessage
import com.getbeamlink.protocol.ControlMessageType
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.util.concurrent.atomic.AtomicInteger

/** The hub must show the Mac's projects on its own, without a pull-to-refresh. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TerminalHubProjectsRetryTest {
    @get:Rule
    val compose = createComposeRule()

    private val metaRequests = AtomicInteger(0)

    /** A Mac whose session list always answers; [metaAnswer] decides each workspace.meta.get (1-based). */
    private fun connectedRepository(metaAnswer: (Int) -> JSONObject): TerminalRepository {
        val repository = TerminalRepository()
        repository.attach(
            TerminalRepository.CommandSender { message ->
                val body = message.terminalPayload?.let(::JSONObject) ?: return@CommandSender
                val answer = when (body.optString("type")) {
                    "terminal.list" -> ok(
                        JSONObject()
                            .put("restoring", false)
                            .put("terminals", JSONArray().put(JSONObject().put("terminalId", "w5").put("label", "api"))),
                    )
                    "workspace.meta.get" -> metaAnswer(metaRequests.incrementAndGet())
                    else -> ok(JSONObject())
                }
                repository.onControlMessage(
                    ControlMessage(
                        type = ControlMessageType.TERMINAL_RESPONSE,
                        requestId = message.requestId,
                        terminalPayload = answer.toString(),
                    ),
                )
            },
            hostFingerprint = "AA:BB",
        )
        return repository
    }

    private fun ok(data: JSONObject) = JSONObject().put("ok", true).put("data", data)

    private fun failed(code: String) =
        JSONObject().put("ok", false).put("error", JSONObject().put("code", code).put("message", "test"))

    private fun projects() = ok(
        JSONObject().put(
            "meta",
            JSONObject().put("version", 1).put(
                "projects",
                JSONArray().put(JSONObject().put("name", "SampleProject").put("path", "/work/sample")),
            ),
        ),
    )

    private fun showHub(repository: TerminalRepository) {
        compose.setContent {
            BeamLinkTheme {
                TerminalWorkspaceScreen(
                    repository = repository,
                    downloadCoordinator = SharedFileDownloadCoordinator(),
                    onBack = {},
                )
            }
        }
    }

    @Test
    fun projectsAppearAfterTheFirstReadFailed() {
        val repository = connectedRepository { count -> if (count == 1) failed("TIMEOUT") else projects() }
        showHub(repository)

        compose.waitUntil(timeoutMillis = 10_000) {
            compose.onAllNodesWithText("SampleProject", substring = true).fetchSemanticsNodes().isNotEmpty()
        }
        assertTrue(metaRequests.get() >= 2)
        repository.detach()
    }

    @Test
    fun aMacWithoutTheCommandIsAskedOnce() {
        val repository = connectedRepository { failed("INVALID_REQUEST") }
        showHub(repository)

        compose.waitUntil(timeoutMillis = 10_000) {
            repository.state.value.let { it.metaEpoch == it.transportEpoch }
        }
        compose.mainClock.advanceTimeBy(10_000)
        compose.waitForIdle()
        assertEquals(1, metaRequests.get())
        repository.detach()
    }
}
