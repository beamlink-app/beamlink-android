package com.getbeamlink.terminal

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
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

/** A repository's card has its main row even with one worktree; a plain folder's card has none. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TerminalHubFolderRowsTest {
    @get:Rule
    val compose = createComposeRule()

    private val meta = JSONObject(
        """
        {"version": 1, "projects": [
          {"name": "one-tree", "path": "/p/one", "worktrees": [
            {"path": "/p/one", "name": "기본", "branch": "solo-branch", "isMain": true, "kind": "worktree"}]},
          {"name": "plain-folder", "path": "/p/plain", "worktrees": [
            {"path": "/p/plain", "name": "기본", "branch": null, "isMain": true, "kind": "worktree"}]}
        ]}
        """.trimIndent(),
    )

    private fun connectedRepository(): TerminalRepository {
        val repository = TerminalRepository()
        repository.attach(
            TerminalRepository.CommandSender { message ->
                val body = message.terminalPayload?.let(::JSONObject) ?: return@CommandSender
                val data = when (body.optString("type")) {
                    "terminal.list" -> JSONObject().put("restoring", false).put("terminals", JSONArray())
                    "workspace.meta.get" -> JSONObject().put("meta", meta)
                    else -> JSONObject()
                }
                repository.onControlMessage(
                    ControlMessage(
                        type = ControlMessageType.TERMINAL_RESPONSE,
                        requestId = message.requestId,
                        terminalPayload = JSONObject().put("ok", true).put("data", data).toString(),
                    ),
                )
            },
            hostFingerprint = "AA:BB",
        )
        return repository
    }

    private fun shown(text: String) = compose.onAllNodesWithText(text).fetchSemanticsNodes().size

    @Test
    fun onlyTheRepositoryHasAMainRow() {
        val repository = connectedRepository()
        compose.setContent {
            BeamLinkTheme {
                TerminalWorkspaceScreen(
                    repository = repository,
                    downloadCoordinator = SharedFileDownloadCoordinator(),
                    onBack = {},
                )
            }
        }
        compose.waitUntil(timeoutMillis = 10_000) { shown("one-tree") > 0 && shown("plain-folder") > 0 }

        val app = RuntimeEnvironment.getApplication()
        assertEquals(1, shown(app.getString(R.string.project_default_folder)))
        // Under the project name and in the main row.
        assertEquals(2, shown("solo-branch"))
        // The plain folder keeps its hint; the repository's row says it has no sessions.
        assertEquals(1, shown(app.getString(R.string.project_no_sessions_hint)))
        assertEquals(1, shown(app.getString(R.string.session_none)))
        repository.detach()
    }
}
