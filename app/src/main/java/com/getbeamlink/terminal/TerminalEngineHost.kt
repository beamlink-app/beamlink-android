package com.getbeamlink.terminal

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.util.Log
import android.view.HapticFeedbackConstants
import com.getbeamlink.protocol.TerminalFrameKind
import com.termux.terminal.TerminalEmulator
import com.termux.terminal.TerminalSession
import com.termux.terminal.TerminalSessionClient
import com.termux.view.TerminalView

/**
 * Whether the frames a terminal received still add up to the Mac's screen. A delta only
 * says what changed since the frame before it, so one lost frame leaves the screen wrong
 * until a snapshot replaces it. The Mac numbers each terminal's frames in a row.
 */
internal class FrameContinuity {
    private var lastSeq: Long? = null
    private var snapshotNeeded = false

    val needsSnapshot: Boolean
        @Synchronized get() = snapshotNeeded

    /** Records a frame in arrival order. Returns true while the screen needs a snapshot. */
    @Synchronized
    fun note(seq: Long, isSnapshot: Boolean): Boolean {
        val expected = lastSeq?.plus(1)
        lastSeq = seq
        if (isSnapshot) {
            snapshotNeeded = false
        } else if (expected != null && seq != expected) {
            snapshotNeeded = true
        }
        return snapshotNeeded
    }

    /** A frame is known to be lost even though none has arrived to show the gap. */
    @Synchronized
    fun markMissing() {
        snapshotNeeded = true
    }
}

/**
 * One terminal's parsed screen on the client (main-thread confined).
 *
 * The engine keeps its screen across transport drops and app backgrounding,
 * so a re-attach that delivers a full snapshot simply overwrites it — there
 * is no client-owned history to reconcile (guide §14).
 */
class TerminalEngineHost(
    val terminalId: String,
    initialCols: Int,
    initialRows: Int,
    transcriptRows: Int,
    private val writeByteToHost: (ByteArray, Int, Int) -> Unit,
) {
    companion object {
        /** Most rows a snapshot emulator holds, screen included. */
        const val SNAPSHOT_MAX_BUFFER_ROWS = TerminalEmulator.TERMINAL_TRANSCRIPT_ROWS_MAX
    }

    /** Set by the visible session screen while attached. */
    @Volatile
    var view: TerminalView? = null

    private var clipboard: ClipboardManager? = null

    internal val frames = FrameContinuity()

    /** Frame bytes posted to the main thread and not yet parsed. */
    internal val queuedFrameBytes = java.util.concurrent.atomic.AtomicLong(0)

    /** Frames received from the host since engine creation (first-frame UI). */
    @Volatile
    var framesFed: Long = 0
        private set

    val session: TerminalSession = TerminalSession(
        initialCols,
        initialRows,
        10,
        20,
        transcriptRows,
        { data, offset, count -> writeByteToHost(data, offset, count) },
        TerminalEngineClient(this),
    )

    fun feed(bytes: ByteArray, kind: TerminalFrameKind) {
        framesFed += 1
        session.append(bytes, bytes.size)
    }

    fun close() {
        session.finishIfRunning()
        view = null
    }

    /**
     * Drops the decoded pixels of this terminal's pictures while nobody sees them (main
     * thread). The pictures stay; the next draw decodes them again.
     */
    fun releaseDecodedImages() {
        session.emulator?.kittyGraphics?.releaseDecoded()
        view?.invalidate()
    }

    /**
     * A read-only emulator holding a scrollback snapshot (`terminal.history` /
     * `terminal.agent_read` text) for the local history viewer. Nothing it would
     * answer reaches the host; the cursor is hidden so the keyboard lift stays
     * anchored at the bottom.
     *
     * [bufferRows] is how many rows it can hold (screen included); by default just enough
     * for [text], or pass [SNAPSHOT_MAX_BUFFER_ROWS] to leave room for older pages.
     */
    fun buildSnapshotSession(text: String, columns: Int, rows: Int, bufferRows: Int? = null): TerminalSession {
        val lineCount = text.count { it == '\n' } + 1
        val transcriptRows = (bufferRows ?: (lineCount + rows)).coerceIn(
            TerminalEmulator.TERMINAL_TRANSCRIPT_ROWS_MIN,
            TerminalEmulator.TERMINAL_TRANSCRIPT_ROWS_MAX,
        )
        val snapshot = TerminalSession(
            columns,
            rows,
            10,
            20,
            transcriptRows,
            { _, _, _ -> },
            TerminalEngineClient(this),
        )
        // Rows arrive "\n"-separated; a terminal needs CR to return to column 0.
        val normalized = text.trimEnd('\n').replace("\r\n", "\n").replace("\n", "\r\n")
        snapshot.append("\u001b[?25l$normalized")
        return snapshot
    }

    /**
     * Puts [older] (a snapshot of the page just before [snapshot]'s oldest row, built at the same
     * size) on top of [snapshot] without parsing [snapshot] again. Returns how many of [older]'s
     * rows were left out because [snapshot] is full (0 when all fit), or null when its rows cannot
     * simply go on top: [snapshot] is shorter than its screen, so blank rows sit under its text.
     * [older] cannot be used afterwards.
     */
    fun prependSnapshot(snapshot: TerminalSession, older: TerminalSession): Int? {
        val target = snapshot.emulator ?: return null
        val source = older.emulator ?: return null
        if (target.isAlternateBufferActive || source.isAlternateBufferActive) return null
        if (target.mColumns != source.mColumns || target.cursorRow != target.mRows - 1) return null
        // Its text ends on the cursor row; blank screen rows under it are not part of the page.
        val rows = source.screen.activeTranscriptRows + source.cursorRow + 1
        return rows - target.screen.prependRows(source.screen, rows)
    }

    internal fun setClipboard(context: Context) {
        clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
    }

    internal fun copyText(text: String) {
        clipboard?.setPrimaryClip(ClipData.newPlainText("BeamLink terminal", text))
    }
}

/** TerminalSessionClient bridge for the engine (callbacks → view invalidation). */
private class TerminalEngineClient(
    private val host: TerminalEngineHost,
) : TerminalSessionClient {

    override fun onTextChanged(changedSession: TerminalSession) {
        host.view?.invalidate()
    }

    /** Titles arrive host-side through agent.status events; keep one source. */
    override fun onTitleChanged(changedSession: TerminalSession) = Unit

    override fun onSessionFinished(finishedSession: TerminalSession) = Unit

    override fun onCopyTextToClipboard(session: TerminalSession, text: String) {
        host.copyText(text)
    }

    override fun onPasteTextFromClipboard(session: TerminalSession?) {
        Log.d("BeamLinkTerminal", "OSC52 paste request ignored on remote session (security, guide §39)")
    }

    override fun onBell(session: TerminalSession) {
        host.view?.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
    }

    override fun onColorsChanged(session: TerminalSession) {
        host.view?.invalidate()
    }

    override fun onTerminalCursorStateChange(state: Boolean) = Unit

    override fun setTerminalShellPid(session: TerminalSession, pid: Int) = Unit

    override fun getTerminalCursorStyle(): Int =
        TerminalEmulator.TERMINAL_CURSOR_STYLE_BLOCK

    override fun logError(tag: String, message: String) { Log.e(tag, message) }
    override fun logWarn(tag: String, message: String) { Log.w(tag, message) }
    override fun logInfo(tag: String, message: String) { Log.i(tag, message) }
    override fun logDebug(tag: String, message: String) { Log.d(tag, message) }
    override fun logVerbose(tag: String, message: String) { Log.v(tag, message) }
    override fun logStackTraceWithMessage(tag: String, message: String, e: Exception) { Log.e(tag, message, e) }
    override fun logStackTrace(tag: String, e: Exception) { Log.e(tag, "", e) }
}
