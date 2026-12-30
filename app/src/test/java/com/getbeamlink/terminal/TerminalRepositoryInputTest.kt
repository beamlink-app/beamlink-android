package com.getbeamlink.terminal

import com.getbeamlink.protocol.ControlMessage
import com.getbeamlink.protocol.ControlMessageType
import com.getbeamlink.protocol.TerminalFrameKind
import com.getbeamlink.protocol.TerminalStreamFrame
import com.getbeamlink.transport.MsQuicClient
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import android.os.Looper
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [35])
class TerminalRepositoryInputTest {
    @Test
    fun touchScrollDelegatesModeSelectionToTheHost() = runBlocking {
        val repository = TerminalRepository()
        val sent = CountDownLatch(1)
        var payload: JSONObject? = null

        repository.attach(
            TerminalRepository.CommandSender { message ->
                val body = message.terminalPayload?.let(::JSONObject) ?: return@CommandSender
                if (body.optString("type") != "terminal.touch_scroll") return@CommandSender
                payload = body
                repository.onControlMessage(
                    ControlMessage(
                        type = ControlMessageType.TERMINAL_RESPONSE,
                        requestId = message.requestId,
                        terminalPayload = "{\"ok\":true,\"data\":{\"routing\":\"runtime\"}}",
                    ),
                )
                sent.countDown()
            },
        )

        val request = async(start = CoroutineStart.UNDISPATCHED) { repository.touchScroll("w-page", "up", 6) }

        assertTrue("terminal.touch_scroll was never sent", sent.await(3, TimeUnit.SECONDS))
        shadowOf(Looper.getMainLooper()).idle()
        request.await()
        assertEquals("terminal.touch_scroll", payload?.optString("type"))
        assertEquals("w-page", payload?.optString("terminalId"))
        assertEquals("up", payload?.optString("direction"))
        assertEquals(6, payload?.optInt("lines"))
        repository.detach()
    }

    @Test
    fun touchScrollBottomUsesTheHostAdaptiveCommand() = runBlocking {
        val repository = TerminalRepository()
        val sent = CountDownLatch(1)
        var payload: JSONObject? = null

        repository.attach(
            TerminalRepository.CommandSender { message ->
                val body = message.terminalPayload?.let(::JSONObject) ?: return@CommandSender
                if (body.optString("type") != "terminal.touch_scroll_bottom") return@CommandSender
                payload = body
                repository.onControlMessage(
                    ControlMessage(
                        type = ControlMessageType.TERMINAL_RESPONSE,
                        requestId = message.requestId,
                        terminalPayload = "{\"ok\":true,\"data\":{\"target\":\"bottom\"}}",
                    ),
                )
                sent.countDown()
            },
        )

        val request = async(start = CoroutineStart.UNDISPATCHED) { repository.touchScrollToBottom("w-page") }

        assertTrue("terminal.touch_scroll_bottom was never sent", sent.await(3, TimeUnit.SECONDS))
        shadowOf(Looper.getMainLooper()).idle()
        request.await()
        assertEquals("terminal.touch_scroll_bottom", payload?.optString("type"))
        assertEquals("w-page", payload?.optString("terminalId"))
        repository.detach()
    }

    @Test
    fun runtimeReadyAndRestoreEventsAdvanceHubReadinessBeforeFrameStreaming() {
        val repository = TerminalRepository()
        val listRequests = CountDownLatch(1)
        repository.attach(TerminalRepository.CommandSender { message ->
            val body = message.terminalPayload?.let(::JSONObject) ?: return@CommandSender
            if (body.optString("type") == "terminal.list") {
                repository.onControlMessage(
                    ControlMessage(
                        type = ControlMessageType.TERMINAL_RESPONSE,
                        requestId = message.requestId,
                        terminalPayload = "{\"ok\":true,\"data\":{\"terminals\":[]}}",
                    ),
                )
                listRequests.countDown()
            }
        })

        repository.onControlMessage(
            ControlMessage(type = ControlMessageType.TERMINAL_EVENT, terminalPayload = "{\"type\":\"runtime.ready\"}"),
        )
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue(repository.state.value.ready)

        val beforeRestore = repository.state.value.restoreEpoch
        repository.onControlMessage(
            ControlMessage(type = ControlMessageType.TERMINAL_EVENT, terminalPayload = "{\"type\":\"terminals.restored\",\"count\":0}"),
        )
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(beforeRestore + 1, repository.state.value.restoreEpoch)
        assertTrue("restore event must request an authoritative terminal.list", listRequests.await(3, TimeUnit.SECONDS))
        repository.detach()
    }

    @Test
    fun reconnectEpochDropsStaleInputWithoutClientSideReleaseAll() {
        val repository = TerminalRepository()
        var sent = 0
        repository.attach(TerminalRepository.CommandSender { sent += 1 })
        val firstEpoch = repository.state.value.transportEpoch
        assertTrue(repository.state.value.attached)
        assertEquals(0, sent)

        repository.detach()
        val detachedEpoch = repository.state.value.transportEpoch
        assertTrue(detachedEpoch > firstEpoch)
        assertTrue(!repository.state.value.attached)

        repository.attach(TerminalRepository.CommandSender { sent += 1 })
        assertTrue(repository.state.value.transportEpoch > detachedEpoch)
        assertEquals(
            "Host owns ghost-controller release; Android attach must not race a new controller with release_all",
            0,
            sent,
        )
        repository.detach()
    }

    /*
     * 연결은 살아 있는데 폰만 끊긴 상태의 회귀 테스트: 옛 연결의 정리가 새 연결 attach 뒤에
     * 끝나도 새 sender가 살아 있어야 한다. 사라지면 허브 목록이 비고 입력이 버려진다.
     */
    @Test
    fun aRejectedInputNamesItsTerminalAndIsReplayedOnlyThere() {
        val repository = TerminalRepository()
        val inputs = java.util.concurrent.LinkedBlockingQueue<String>()
        var rejectFirst = true
        repository.attach(
            TerminalRepository.CommandSender { message ->
                val body = message.terminalPayload?.let(::JSONObject) ?: return@CommandSender
                if (body.optString("type") != "terminal.input") return@CommandSender
                val reject = rejectFirst
                rejectFirst = false
                inputs.add(body.optString("terminalId"))
                repository.onControlMessage(
                    ControlMessage(
                        type = ControlMessageType.TERMINAL_RESPONSE,
                        requestId = message.requestId,
                        terminalPayload = if (reject) {
                            "{\"ok\":false,\"error\":{\"code\":\"NO_CONTROLLER\",\"message\":\"gone\"}}"
                        } else {
                            "{\"ok\":true,\"data\":{\"delivered\":true}}"
                        },
                    ),
                )
            },
        )
        val rejected = java.util.concurrent.LinkedBlockingQueue<Pair<String, ByteArray>>()
        repository.onInputRejected = { terminalId, _, _, bytes -> rejected.add(terminalId to bytes) }

        repository.replayInput("w-a", "y\r".toByteArray())
        assertEquals("w-a", inputs.poll(3, TimeUnit.SECONDS))
        var report: Pair<String, ByteArray>? = null
        val deadline = System.currentTimeMillis() + 3_000
        while (report == null && System.currentTimeMillis() < deadline) {
            shadowOf(Looper.getMainLooper()).idle()
            report = rejected.poll(20, TimeUnit.MILLISECONDS)
        }
        assertEquals("the report must name the terminal the input was typed in", "w-a", report?.first)
        assertEquals("y\r", report?.second?.toString(Charsets.UTF_8))

        repository.replayInput(report!!.first, report.second)
        assertEquals("the replay must go back to that terminal", "w-a", inputs.poll(3, TimeUnit.SECONDS))
    }

    /** Keystrokes typed while the previous one is on the way go out together, in order. */
    @Test
    fun keystrokesQueuedBehindARequestGoOutAsOneInOrder() {
        val repository = TerminalRepository()
        val sent = java.util.concurrent.LinkedBlockingQueue<String>()
        val firstSent = CountDownLatch(1)
        val release = CountDownLatch(1)
        repository.attach(TerminalRepository.CommandSender { message ->
            val body = message.terminalPayload?.let(::JSONObject) ?: return@CommandSender
            if (body.optString("type") != "terminal.input") return@CommandSender
            val text = String(java.util.Base64.getDecoder().decode(body.optString("bytesB64")))
            sent.add(text)
            val answer = {
                repository.onControlMessage(
                    ControlMessage(
                        type = ControlMessageType.TERMINAL_RESPONSE,
                        requestId = message.requestId,
                        terminalPayload = "{\"ok\":true,\"data\":{\"delivered\":true}}",
                    ),
                )
            }
            if (sent.size == 1) {
                firstSent.countDown()
                // Hold the first answer until the rest has been typed.
                Thread { release.await(3, TimeUnit.SECONDS); answer() }.start()
            } else {
                answer()
            }
        })
        repository.replayInput("w-type", "h".toByteArray())
        assertTrue(firstSent.await(3, TimeUnit.SECONDS))
        "ello\r".forEach { repository.replayInput("w-type", it.toString().toByteArray()) }
        release.countDown()

        assertEquals("h", sent.poll(3, TimeUnit.SECONDS))
        assertEquals("what was typed behind it goes out as one request", "ello\r", sent.poll(3, TimeUnit.SECONDS))
        assertNull(sent.poll(300, TimeUnit.MILLISECONDS))
        repository.detach()
    }

    /** A reply must not wait for the main thread, which may be busy drawing frames. */
    @Test
    fun aReplyReachesItsCallerWhileTheMainThreadIsBusy() = runBlocking {
        val repository = TerminalRepository()
        repository.attach(TerminalRepository.CommandSender { message ->
            Thread {
                repository.onControlMessage(
                    ControlMessage(
                        type = ControlMessageType.TERMINAL_RESPONSE,
                        requestId = message.requestId,
                        terminalPayload = "{\"ok\":true,\"data\":{\"routing\":\"runtime\"}}",
                    ),
                )
            }.start()
        })
        // The main looper is never idled here: before the fix the reply sat in its queue.
        val reply = kotlinx.coroutines.withTimeoutOrNull(3_000) {
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                repository.command("terminal.touch_scroll", JSONObject().put("terminalId", "w"), 2_000)
            }
        }
        assertEquals("runtime", reply?.optString("routing"))
        repository.detach()
    }

    /** A terminal off screen does not spend main-thread time on its deltas; opening it asks for a fresh screen. */
    @Test
    fun anOffScreenTerminalSkipsDeltasAndRefreshesWhenShown() {
        val repository = TerminalRepository()
        val resyncs = java.util.concurrent.LinkedBlockingQueue<String>()
        repository.attach(TerminalRepository.CommandSender { message ->
            val body = message.terminalPayload?.let(::JSONObject) ?: return@CommandSender
            if (body.optString("type") == "terminal.resync") resyncs.add(body.optString("terminalId"))
            repository.onControlMessage(
                ControlMessage(
                    type = ControlMessageType.TERMINAL_RESPONSE,
                    requestId = message.requestId,
                    terminalPayload = "{\"ok\":true,\"data\":{}}",
                ),
            )
        })
        val engine = repository.engineFor(
            TerminalInfo(id = "w-off", label = "", paneId = "p", command = null, cols = 80, rows = 24, controllerAttached = true),
        )
        fun frame(seq: Long, kind: TerminalFrameKind, text: String) = TerminalStreamFrame(
            terminalId = "w-off", kind = kind, seq = seq, cols = 80, rows = 24, payload = text.toByteArray(),
        )
        repository.onTerminalFrame(frame(1, TerminalFrameKind.DELTA, "skipped"))
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals("a delta off screen is not parsed", 0L, engine.framesFed)
        assertNull("nothing is fetched while it stays off screen", resyncs.poll(200, TimeUnit.MILLISECONDS))

        repository.refreshIfStale("w-off")
        assertEquals("opening it asks for a fresh screen", "w-off", resyncs.poll(3, TimeUnit.SECONDS))
        repository.detach()
    }

    @Test
    fun framesThatStopAddingUpNeedASnapshotUntilOneArrives() {
        val frames = FrameContinuity()

        assertFalse("the first frame sets the baseline", frames.note(5, isSnapshot = false))
        assertFalse(frames.note(6, isSnapshot = false))
        assertTrue("a skipped number means a lost delta", frames.note(8, isSnapshot = false))
        assertTrue("later frames in a row do not repair the screen", frames.note(9, isSnapshot = false))
        assertFalse("a snapshot replaces the whole screen", frames.note(10, isSnapshot = true))
        assertFalse(frames.note(11, isSnapshot = false))

        assertTrue("a restarted runtime counts from the start again", frames.note(1, isSnapshot = false))
        assertFalse(frames.note(2, isSnapshot = true))

        frames.markMissing()
        assertTrue("a loss reported by the Mac counts without a gap", frames.needsSnapshot)
    }

    @Test
    fun aLostFrameAsksForOneSnapshotAndStopsOnceItArrives() {
        val repository = TerminalRepository()
        val resyncs = java.util.concurrent.LinkedBlockingQueue<String>()
        repository.attach(TerminalRepository.CommandSender { message ->
            val body = message.terminalPayload?.let(::JSONObject) ?: return@CommandSender
            if (body.optString("type") == "terminal.resync") resyncs.add(body.optString("terminalId"))
            repository.onControlMessage(
                ControlMessage(
                    type = ControlMessageType.TERMINAL_RESPONSE,
                    requestId = message.requestId,
                    terminalPayload = "{\"ok\":true,\"data\":{}}",
                ),
            )
        })
        val engine = repository.engineFor(
            TerminalInfo(id = "w-gap", label = "", paneId = "p", command = null, cols = 80, rows = 24, controllerAttached = true),
        )
        // On screen: an off-screen terminal does not track its deltas at all.
        engine.view = com.termux.view.TerminalView(org.robolectric.RuntimeEnvironment.getApplication(), null)
        fun frame(seq: Long, kind: TerminalFrameKind) = TerminalStreamFrame(
            terminalId = "w-gap", kind = kind, seq = seq, cols = 80, rows = 24, payload = ByteArray(1) { 0x20 },
        )

        repository.onTerminalFrame(frame(1, TerminalFrameKind.SNAPSHOT))
        repository.onTerminalFrame(frame(2, TerminalFrameKind.DELTA))
        assertNull("frames in a row ask for nothing", resyncs.poll(150, TimeUnit.MILLISECONDS))

        repository.onTerminalFrame(frame(5, TerminalFrameKind.DELTA))
        repository.onTerminalFrame(frame(6, TerminalFrameKind.DELTA))
        assertEquals("w-gap", resyncs.poll(3, TimeUnit.SECONDS))
        assertNull("frames during a request must not start another", resyncs.poll(300, TimeUnit.MILLISECONDS))

        repository.onTerminalFrame(frame(7, TerminalFrameKind.SNAPSHOT))
        assertNull("the snapshot ends the retries", resyncs.poll(1_500, TimeUnit.MILLISECONDS))
        repository.detach()
    }

    @Test
    fun aClosedControlLinkReportsLossUnlessAnotherClientTookIt() {
        val repository = TerminalRepository()
        val lost = mutableListOf<String>()
        repository.onControllerLost = { lost += it }
        fun closed(link: String, reason: String) {
            repository.onControlMessage(
                ControlMessage(
                    type = ControlMessageType.TERMINAL_EVENT,
                    terminalPayload = JSONObject()
                        .put("type", "bridge.closed")
                        .put("terminalId", "w-$link")
                        .put("link", link)
                        .put("reason", reason)
                        .toString(),
                ),
            )
            shadowOf(Looper.getMainLooper()).idle()
        }

        closed("observe", "connection closed")
        closed("control", "terminal attach taken over")
        assertTrue("neither of these is ours to take back: $lost", lost.isEmpty())

        closed("control", "connection closed")
        assertEquals(listOf("w-control"), lost)
    }

    @Test
    fun aNewConnectionStartsWithoutTheLastConnectionsError() {
        val repository = TerminalRepository()
        repository.attach(TerminalRepository.CommandSender { })
        repository.markError("terminal runtime exited")
        repository.detach()
        assertEquals("terminal runtime exited", repository.state.value.lastError)

        repository.attach(TerminalRepository.CommandSender { })
        assertNull(repository.state.value.lastError)
        repository.detach()
    }

    @Test
    fun aNameTheUserGaveHidesTheProgramTitleAtOnce() = runBlocking {
        val repository = TerminalRepository()
        repository.attach(TerminalRepository.CommandSender { message ->
            val body = message.terminalPayload?.let(::JSONObject) ?: return@CommandSender
            val data = if (body.optString("type") == "terminal.list") {
                "{\"terminals\":[{\"terminalId\":\"w-t\",\"label\":\"\",\"title\":\"vim notes\",\"cols\":80,\"rows\":24}]}"
            } else {
                "{}"
            }
            repository.onControlMessage(
                ControlMessage(
                    type = ControlMessageType.TERMINAL_RESPONSE,
                    requestId = message.requestId,
                    terminalPayload = "{\"ok\":true,\"data\":$data}",
                ),
            )
        })
        readListOnce(repository)
        assertEquals("vim notes", repository.state.value.terminals.single().displayName)

        val rename = async(start = CoroutineStart.UNDISPATCHED) { repository.renameTerminal("w-t", "내 세션") }
        var spins = 0
        while (!rename.isCompleted && spins++ < 200) {
            shadowOf(Looper.getMainLooper()).idle()
            yield()
        }
        rename.await()
        assertEquals("내 세션", repository.state.value.terminals.single().displayName)

        // The Mac's next status says the same: title null is the live value, not "unknown".
        repository.onControlMessage(
            ControlMessage(
                type = ControlMessageType.TERMINAL_EVENT,
                terminalPayload = "{\"type\":\"agent.status\",\"terminalId\":\"w-t\",\"status\":\"unknown\",\"label\":\"내 세션\",\"title\":null}",
            ),
        )
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals("내 세션", repository.state.value.terminals.single().displayName)
        repository.detach()
    }

    @Test
    fun anOldConnectionClosingLateKeepsTheNewerTransport() {
        val repository = TerminalRepository()
        val oldClient = MsQuicClient()
        val newClient = MsQuicClient()

        repository.attach(TerminalRepository.CommandSender { }, client = oldClient)
        repository.attach(TerminalRepository.CommandSender { }, client = newClient)
        val epoch = repository.state.value.transportEpoch

        repository.detachIfAttachedTo(oldClient)
        assertTrue("the newer transport must stay attached", repository.state.value.attached)
        assertEquals(epoch, repository.state.value.transportEpoch)
        assertEquals(newClient, repository.activeFileTransferClient())

        repository.detachIfAttachedTo(newClient)
        assertFalse("its own connection closing still detaches", repository.state.value.attached)
    }

    @Test
    fun aCancelledListReadIsNotReportedAsATransportError() = runBlocking {
        val repository = TerminalRepository()
        // Never answers: the read stays in flight until the hub effect restarts.
        repository.attach(TerminalRepository.CommandSender { })
        val read = launch(start = CoroutineStart.UNDISPATCHED) { repository.refreshTerminals() }
        assertTrue(repository.state.value.loading)

        read.cancelAndJoin()

        assertFalse(repository.state.value.loading)
        assertNull("a restarted refresh is not a transport failure", repository.state.value.lastError)
        repository.detach()
    }

    @Test
    fun theHostRestoringFlagDecidesWhetherTheHubListIsFinal() = runBlocking {
        val repository = TerminalRepository()
        var restoring = true
        repository.attach(TerminalRepository.CommandSender { message ->
            val body = message.terminalPayload?.let(::JSONObject) ?: return@CommandSender
            val data = if (body.optString("type") == "terminal.list") {
                "{\"terminals\":[],\"restoring\":$restoring}"
            } else {
                "{}"
            }
            repository.onControlMessage(
                ControlMessage(
                    type = ControlMessageType.TERMINAL_RESPONSE,
                    requestId = message.requestId,
                    terminalPayload = "{\"ok\":true,\"data\":$data}",
                ),
            )
        })

        readListOnce(repository)
        assertEquals(true, repository.state.value.listRestoring)
        assertFalse("a list read while the Host restores is not final", repository.state.value.restoreSettled)

        restoring = false
        readListOnce(repository)
        assertEquals(false, repository.state.value.listRestoring)
        assertTrue("an empty list after restore is final", repository.state.value.restoreSettled)
        assertNull(repository.state.value.lastError)
        repository.detach()
    }

    /** Responses land on the main looper; keep it moving until the list (and meta) read ends. */
    private suspend fun readListOnce(repository: TerminalRepository) = coroutineScope {
        val read = async(start = CoroutineStart.UNDISPATCHED) { repository.refreshTerminals() }
        var spins = 0
        while (!read.isCompleted && spins++ < 200) {
            shadowOf(Looper.getMainLooper()).idle()
            yield()
        }
        read.await()
    }
}
