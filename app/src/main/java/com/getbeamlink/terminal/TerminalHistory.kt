package com.getbeamlink.terminal

import android.os.SystemClock
import android.util.Log
import com.getbeamlink.R
import com.termux.view.TerminalView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import org.json.JSONObject

/** `terminal.modes` reply: how the pane on the Mac currently takes input. */
data class TerminalPaneModes(
    val alternateScreen: Boolean,
    val mouseReporting: Boolean,
    /** "host_scroll" | "mouse_report" | "alternate_scroll" | "none". */
    val wheelRouting: String,
) {
    /** A touch scroll on the Mac would move herdr's own scrollback (shell, inline agent CLI). */
    val usesHostScrollback: Boolean get() = wheelRouting == "host_scroll" && !alternateScreen

    companion object {
        fun parse(data: JSONObject) = TerminalPaneModes(
            alternateScreen = data.optBoolean("alternateScreen", false),
            mouseReporting = data.optBoolean("mouseReporting", false),
            wheelRouting = data.optString("wheelRouting", "none"),
        )
    }
}

/** A host error that only means "this Mac does not know the command yet". */
internal fun Throwable.isUnsupportedTerminalCommand(): Boolean {
    val error = this as? TerminalRepository.TerminalCommandException ?: return false
    return error.code == "INVALID_REQUEST" && error.message.orEmpty().contains("unknown command")
}

/**
 * Local scrollback viewer for one session screen.
 *
 * 변경 전 정책 - 위로 끄는 모든 드래그를 `terminal.touch_scroll`(요청당 2줄)로 Mac에
 *   보내고 돌아온 화면을 다시 그렸다. 폰에는 화면 밖 줄이 없어 스크롤이 줄 단위로 끊겼고,
 *   선택·찾기는 보이는 화면에 갇혔으며, 대체 화면 TUI의 지난 내용은 가져올 방법이 없었다.
 * 변경 후 정책 - 손가락이 닿으면 pane 모드(`terminal.modes`)를 미리 읽는다. Host 스크롤백을
 *   쓰는 pane(셸, 인라인 에이전트 CLI)이면 위로 끄는 순간 `terminal.history`(ANSI)를 받아
 *   TerminalView의 스냅샷으로 띄우고, 그 뒤 스크롤은 폰에서 픽셀 단위로 처리한다. 대체 화면·
 *   마우스 TUI이거나 모드를 모르는 Mac이면 종전처럼 Host 스크롤로 보낸다. 찾기/기록 버튼은
 *   모드와 상관없이 스냅샷을 연다(대체 화면 에이전트는 `terminal.agent_read`, 그 밖은 화면).
 * 변경 이유 - 부드러운 스크롤, 화면 밖까지 늘어나는 선택, 찾기, 에이전트 CLI 기록 가져오기를
 *   한 기반으로 해결하기 위해서다.
 * 영향 범위 - 세션 화면의 위쪽 드래그, 찾기, 기록 버튼. 아래쪽 드래그·TUI 스크롤·키 입력
 *   경로와 Host 스크롤 요청 형식은 그대로다.
 */
internal class TerminalHistoryController(
    private val repository: TerminalRepository,
    private val terminalId: String,
    private val engine: TerminalEngineHost,
    private val scope: CoroutineScope,
    private val view: () -> TerminalView?,
    /** Drags decided for the Mac after the fact: (up, lines) into the host scroll pump. */
    private val forwardToHost: (Boolean, Int) -> Unit,
    /** Gets the string resource id of the message to show. */
    private val onError: (Int) -> Unit,
) {
    private enum class Route { UNKNOWN, HISTORY, HOST }

    @Volatile private var modes: TerminalPaneModes? = null
    @Volatile private var modesAt = 0L
    @Volatile private var modesSupported = true
    private var modesJob: Job? = null
    private var fetchJob: Job? = null
    /** Route locked for the current gesture once known. */
    private var gestureRoute: Route? = null
    /** Upward pixels dragged while the route or the snapshot is not ready yet. */
    private var pendingUpPx = 0f

    /** Latest modes, refreshed on every touch-down (null until the first answer). */
    val lastModes: TerminalPaneModes? get() = modes

    fun onTouchDown() {
        gestureRoute = null
        pendingUpPx = 0f
        touchDownAt = SystemClock.elapsedRealtime()
        refreshModes()
    }

    private var touchDownAt = 0L

    /** True when the drag was taken (snapshot path or still deciding). */
    fun onLiveDrag(upPx: Float): Boolean {
        val route = gestureRoute ?: currentRoute()
        return when (route) {
            Route.HOST -> {
                gestureRoute = Route.HOST
                false
            }
            Route.HISTORY -> {
                gestureRoute = Route.HISTORY
                pendingUpPx = (pendingUpPx + upPx).coerceAtLeast(0f)
                if (pendingUpPx > 0f) openSnapshot(forDrag = true)
                true
            }
            Route.UNKNOWN -> {
                pendingUpPx += upPx
                if (SystemClock.elapsedRealtime() - touchDownAt > ROUTE_DECISION_WAIT_MS) {
                    // The Mac is slow to say; keep the finger responsive the old way.
                    gestureRoute = Route.HOST
                    flushPendingToHost()
                    false
                } else {
                    true
                }
            }
        }
    }

    private fun currentRoute(): Route {
        if (!modesSupported) return Route.HOST
        val known = modes ?: return Route.UNKNOWN
        // A stale answer still decides; the touch-down refresh will correct the next gesture.
        return if (known.usesHostScrollback) Route.HISTORY else Route.HOST
    }

    private fun refreshModes() {
        if (!modesSupported || modesJob?.isActive == true) return
        if (SystemClock.elapsedRealtime() - modesAt < MODES_FRESH_MS && modes != null) return
        modesJob = scope.launch {
            runCatching { repository.modes(terminalId) }
                .onSuccess {
                    modes = it
                    modesAt = SystemClock.elapsedRealtime()
                }
                .onFailure { error ->
                    if (error.isUnsupportedTerminalCommand()) modesSupported = false
                    else Log.w(TAG, "terminal.modes failed: $error")
                }
            settlePendingGesture()
        }
    }

    /** The modes answer arrived mid-gesture: apply what the finger already did. */
    private fun settlePendingGesture() {
        if (gestureRoute != null) return
        when (currentRoute()) {
            Route.HISTORY -> {
                gestureRoute = Route.HISTORY
                if (pendingUpPx > 0f) openSnapshot(forDrag = true) else pendingUpPx = 0f
            }
            Route.HOST, Route.UNKNOWN -> {
                gestureRoute = Route.HOST
                flushPendingToHost()
            }
        }
    }

    private fun flushPendingToHost() {
        val lineSpacing = view()?.let { it.mRenderer?.fontLineSpacing } ?: 0
        val lines = if (lineSpacing > 0) (pendingUpPx / lineSpacing).toInt() else 0
        pendingUpPx = 0f
        if (lines != 0) forwardToHost(lines > 0, kotlin.math.abs(lines))
    }

    /** One fetched page: oldest row first. `pageable` = the Mac pages further back. */
    private data class Page(
        val text: String,
        val lineCount: Int,
        val totalLines: Long?,
        val hasMore: Boolean,
        val pageable: Boolean,
    )

    /**
     * Text behind the snapshot on screen while it is shorter than its screen, where pages are
     * joined as text instead. Empty once a page went on top of its rows: they then live only there.
     */
    private var snapshotText = ""
    private var snapshotColumns = 0
    private var snapshotRows = 0
    private var loadedLines = 0
    private var anchorTotal: Long? = null
    private var hasOlder = false
    private var olderJob: Job? = null

    /**
     * Fetch and show a snapshot. A drag only opens it for host-scrollback panes;
     * the find/history buttons open it for any pane.
     */
    fun openSnapshot(forDrag: Boolean = false, onShown: (() -> Unit)? = null) {
        val target = view() ?: return
        if (target.isShowingHistory()) {
            onShown?.invoke()
            return
        }
        if (fetchJob?.isActive == true) return
        val emulator = target.mEmulator ?: return
        val columns = emulator.mColumns
        val rows = emulator.mRows
        fetchJob = scope.launch {
            val known = modes
            val page = runCatching { fetchFirstPage(useAgentRead = !forDrag && known?.alternateScreen == true) }
                .getOrElse { error ->
                    Log.w(TAG, "snapshot fetch failed: $error")
                    null
                }
            val current = view()
            if (page == null || current == null) {
                if (forDrag) {
                    gestureRoute = Route.HOST
                    flushPendingToHost()
                } else {
                    onError(R.string.terminal_history_failed)
                }
                return@launch
            }
            if (current.isShowingHistory()) return@launch
            olderJob?.cancel()
            snapshotText = page.text
            snapshotColumns = columns
            snapshotRows = rows
            loadedLines = page.lineCount
            anchorTotal = page.totalLines
            hasOlder = page.pageable && page.hasMore
            val snapshot = engine.buildSnapshotSession(
                page.text, columns, rows,
                bufferRows = if (hasOlder) TerminalEngineHost.SNAPSHOT_MAX_BUFFER_ROWS else null,
            )
            current.showHistory(snapshot, if (forDrag) pendingUpPx else 0f)
            pendingUpPx = 0f
            onShown?.invoke()
        }
    }

    /** Called when the snapshot is scrolled near its oldest row: prepend the next older page. */
    fun loadOlder() {
        if (!hasOlder || olderJob?.isActive == true) return
        olderJob = scope.launch { loadOlderPage() }
    }

    /**
     * Page back until [maxLines] rows are loaded or the scrollback ends (find needs
     * the whole history, not just what was scrolled through). [onExtended] runs after
     * every page so the caller can search again.
     */
    fun loadAllOlder(maxLines: Int = FIND_MAX_LINES, onExtended: () -> Unit) {
        olderJob?.cancel()
        olderJob = scope.launch {
            while (hasOlder && loadedLines < maxLines) {
                if (!loadOlderPage()) break
                onExtended()
            }
        }
    }

    /**
     * Returns false when nothing was added (no snapshot, error, or the top was reached).
     *
     * 변경 전 정책 - 이전 페이지가 올 때마다 지금까지 받은 텍스트 전체 앞에 붙이고 스냅샷 에뮬레이터를
     *   새로 만들어, 쌓인 기록 전체를 메인 스레드에서 처음부터 다시 파싱했다. 페이지가 늘수록 한 번의
     *   파싱이 길어져 위로 스크롤하는 동안 화면이 멈칫했다(JVM 측정, 50열에 45k줄 20페이지: 누적 394ms,
     *   마지막 페이지 38ms). 버퍼는 텍스트 줄 수만큼만 잡아서, 폰 폭에서 줄이 접히면 가장 오래된 행이
     *   조용히 밀려났다.
     * 변경 후 정책 - 새 페이지만 같은 크기의 에뮬레이터로 파싱해 그 행들을 보이는 스냅샷 맨 위에 붙인다.
     *   스냅샷은 처음부터 최대 행 수로 잡는다. 스냅샷이 화면보다 짧아 텍스트 아래에 빈 행이 있을 때만
     *   예전처럼 텍스트를 이어 다시 만든다. 스냅샷이 가득 차 행이 다 들어가지 않으면 더 이전 페이지는
     *   받지 않는다(같은 측정: 누적 36ms, 페이지당 2ms).
     * 변경 이유 - 사용자 보고: 스크롤백이 길어질수록 반응이 느려진다(남은 지연 후보 ①).
     * 영향 범위 - 기록 스냅샷의 이전 페이지 불러오기(위로 스크롤, 찾기의 전체 페이징)만. 첫 페이지,
     *   라이브 화면, Host 요청 형식은 그대로다. Mac은 행마다 스타일을 닫아 보내므로 페이지를 따로
     *   파싱해도 행 내용과 스타일은 전체를 한 번에 파싱한 것과 같다.
     */
    private suspend fun loadOlderPage(): Boolean {
        val current = view()?.takeIf { it.isShowingHistory() } ?: return false
        if (!hasOlder || loadedLines >= MAX_SNAPSHOT_LINES) return false
        val read = runCatching {
            repository.history(
                terminalId, PAGE_LINES, "ansi", "recent", SNAPSHOT_MAX_BYTES, SNAPSHOT_TIMEOUT_MS,
                offset = loadedLines, anchorTotal = anchorTotal,
            )
        }.getOrElse { error ->
            Log.w(TAG, "older page failed: $error")
            return false
        }
        val page = read.toPage()
        hasOlder = page.pageable && page.hasMore
        if (page.lineCount <= 0 || page.text.isEmpty()) return false
        // The view may have left the snapshot while the page was on the way.
        if (view() !== current || !current.isShowingHistory()) return false
        val shown = current.historySession ?: return false
        val older = engine.buildSnapshotSession(
            page.text, snapshotColumns, snapshotRows, TerminalEngineHost.SNAPSHOT_MAX_BUFFER_ROWS,
        )
        val leftOut = engine.prependSnapshot(shown, older)
        if (leftOut != null) {
            snapshotText = ""
            // A full snapshot cannot take older rows; asking for them would only drop them.
            if (leftOut > 0) hasOlder = false
            current.replaceHistory(shown)
        } else {
            snapshotText = page.text.trimEnd('\n') + "\n" + snapshotText
            val rebuilt = engine.buildSnapshotSession(
                snapshotText, snapshotColumns, snapshotRows, TerminalEngineHost.SNAPSHOT_MAX_BUFFER_ROWS,
            )
            current.replaceHistory(rebuilt)
        }
        loadedLines += page.lineCount
        return true
    }

    private suspend fun fetchFirstPage(useAgentRead: Boolean): Page {
        if (useAgentRead) {
            // Deep transcript of a recognized agent in a full-screen TUI; falls back to its screen.
            val agent = runCatching {
                repository.agentRead(terminalId, AGENT_LINES, "ansi", SNAPSHOT_MAX_BYTES, SNAPSHOT_TIMEOUT_MS)
            }.getOrNull()
            val agentText = agent?.optJSONObject("read")?.optString("text").orEmpty()
                .ifEmpty { agent?.optString("text").orEmpty() }
            if (agentText.isNotBlank()) return Page(agentText, agentText.lineCount(), null, false, false)
            val visible = repository.history(terminalId, AGENT_LINES, "ansi", "visible", SNAPSHOT_MAX_BYTES, SNAPSHOT_TIMEOUT_MS)
                .optString("text")
            return Page(visible, visible.lineCount(), null, false, false)
        }
        return try {
            // offset = 0 selects the Mac's paging read (no 1000-row cap, reports
            // totalLines/hasMore); an older Mac ignores it and answers the newest rows.
            repository.history(
                terminalId, HISTORY_LINES, "ansi", "recent", SNAPSHOT_MAX_BYTES, SNAPSHOT_TIMEOUT_MS,
                offset = 0,
            ).toPage()
        } catch (error: TerminalRepository.TerminalCommandException) {
            // A Mac without maxBytes trimming drops oversized replies (TIMEOUT) or
            // refuses them; ask for a size that always fits instead.
            if (error.code != "TIMEOUT" && error.code != "RESPONSE_TOO_LARGE") throw error
            val text = repository.history(terminalId, FALLBACK_LINES, "text", "recent", SNAPSHOT_MAX_BYTES, SNAPSHOT_TIMEOUT_MS)
                .optString("text")
            Page(text, text.lineCount(), null, false, false)
        }
    }

    /** `read` of terminal.history; a Mac without paging has no `totalLines`/`hasMore`. */
    private fun JSONObject.toPage(): Page {
        val text = optString("text")
        val pageable = has("totalLines") && has("hasMore")
        return Page(
            text = text,
            lineCount = if (has("lineCount")) optInt("lineCount") else text.lineCount(),
            totalLines = if (has("totalLines")) optLong("totalLines") else null,
            hasMore = optBoolean("hasMore", false),
            pageable = pageable,
        )
    }

    private fun String.lineCount(): Int = if (isEmpty()) 0 else trimEnd('\n').count { it == '\n' } + 1

    /** Send a tap to the Mac; it becomes a click only where the pane reports the mouse. */
    fun tap(column: Int, row: Int) {
        if (!tapSupported) return
        scope.launch {
            runCatching { repository.touchTap(terminalId, column, row) }
                .onFailure { error ->
                    if (error.isUnsupportedTerminalCommand()) tapSupported = false
                    else Log.w(TAG, "terminal.touch_tap failed: $error")
                }
        }
    }

    @Volatile private var tapSupported = true

    private companion object {
        const val TAG = "BeamLinkHistory"
        const val MODES_FRESH_MS = 1_500L
        /** How long a first drag waits for `terminal.modes` before using the host route. */
        const val ROUTE_DECISION_WAIT_MS = 350L
        /** Rows asked for; the host trims the oldest ones to [SNAPSHOT_MAX_BYTES]. */
        const val HISTORY_LINES = 5_000
        const val AGENT_LINES = 2_000
        const val FALLBACK_LINES = 800
        /** Rows per older page; the host trims each page to [SNAPSHOT_MAX_BYTES]. */
        const val PAGE_LINES = 5_000
        /** Find pages back this far before searching gives up on older rows. */
        const val FIND_MAX_LINES = 20_000
        /** The snapshot emulator holds at most 50 000 rows (screen included). */
        const val MAX_SNAPSHOT_LINES = 48_000
        /** Under the 256 KiB terminal control cap with room for the JSON envelope. */
        const val SNAPSHOT_MAX_BYTES = 200_000
        const val SNAPSHOT_TIMEOUT_MS = 8_000L
    }
}
