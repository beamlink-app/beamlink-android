package com.getbeamlink.terminal

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import com.getbeamlink.SharedFileDownloadCoordinator
import com.getbeamlink.protocol.ControlMessage
import com.getbeamlink.protocol.ControlMessageType
import com.getbeamlink.BeamLinkTheme
import com.getbeamlink.R
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
// The session screen hosts a real TerminalView: it needs real font metrics.
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TerminalWorkspaceOpenRequestTest {
    @get:Rule
    val compose = createComposeRule()

    /** A Mac with sessions w5 ("api") and w6 ("web") that answers every command. */
    private fun connectedRepository(fingerprint: String): TerminalRepository {
        val repository = TerminalRepository()
        repository.attach(
            TerminalRepository.CommandSender { message ->
                val body = message.terminalPayload?.let(::JSONObject) ?: return@CommandSender
                val data = if (body.optString("type") == "terminal.list") {
                    JSONObject().put(
                        "terminals",
                        JSONArray()
                            .put(JSONObject().put("terminalId", "w5").put("label", "api"))
                            .put(JSONObject().put("terminalId", "w6").put("label", "web")),
                    )
                } else {
                    JSONObject()
                }
                repository.onControlMessage(
                    ControlMessage(
                        type = ControlMessageType.TERMINAL_RESPONSE,
                        requestId = message.requestId,
                        terminalPayload = JSONObject().put("ok", true).put("data", data).toString(),
                    ),
                )
            },
            hostFingerprint = fingerprint,
        )
        return repository
    }

    private fun show(repository: TerminalRepository, request: SessionOpenRequest) {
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
    }

    private fun sessionScreenShown(): Boolean =
        compose.onAllNodesWithContentDescription(RuntimeEnvironment.getApplication().getString(R.string.session_switch))
            .fetchSemanticsNodes().isNotEmpty()

    @After
    fun tearDown() {
        SessionOpenRequests.clear()
    }

    @Test
    fun theTappedSessionOpensOnceThisMacListedIt() {
        val repository = connectedRepository("AA:BB")
        val request = SessionOpenRequests.post("w5", "aa:bb")!!
        show(repository, request)

        compose.waitUntil(timeoutMillis = 5_000) { SessionOpenRequests.pending.value == null }
        compose.waitUntil(timeoutMillis = 5_000) { sessionScreenShown() }
        assertEquals(repository.state.value.transportEpoch, repository.state.value.listedEpoch)
        repository.detach()
    }

    @Test
    fun anEndedSessionLeavesTheHubAndDropsTheTap() {
        val repository = connectedRepository("AA:BB")
        val request = SessionOpenRequests.post("w9", "AA:BB")!!
        show(repository, request)

        compose.waitUntil(timeoutMillis = 5_000) { SessionOpenRequests.pending.value == null }
        compose.waitForIdle()
        assertEquals(false, sessionScreenShown())
        repository.detach()
    }

    @Test
    fun aTapFromAnotherMacWaitsForThatMac() {
        val repository = connectedRepository("CC:DD")
        val request = SessionOpenRequests.post("w5", "AA:BB")!!
        show(repository, request)

        compose.waitUntil(timeoutMillis = 5_000) {
            repository.state.value.listedEpoch == repository.state.value.transportEpoch
        }
        compose.waitForIdle()
        // Same id, different Mac: not opened, still waiting for its own Mac.
        assertEquals(false, sessionScreenShown())
        assertEquals(request, SessionOpenRequests.pending.value)
        repository.detach()
        SessionOpenRequests.finish(request)
        assertNull(SessionOpenRequests.pending.value)
    }
}
