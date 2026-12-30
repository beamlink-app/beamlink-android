package com.getbeamlink.transport

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The resume probe must not cut a live link because the Mac's terminal runtime is slow to answer:
 * that redial is what turned a busy runtime into CONTROLLER_STALE on the next Enter (2026-11-09).
 */
class ResumeLinkProbeContractTest {
    @Test
    fun theHostsPongIsTrackedPerConnection() {
        val source = File("src/main/java/com/getbeamlink/transport/MsQuicClient.kt").readText()
        val pong = source.substringAfter("private fun handlePong").substringBefore("private data class TelemetrySnapshot")
        assertTrue("stamped when the Mac answers", pong.contains("lastPongAtMs = android.os.SystemClock.elapsedRealtime()"))
        val connect = source.substringAfter("override fun connect(endpoint: ManualEndpoint)").substringBefore("transition(TransportState.CONNECTING)")
        assertTrue("a new connection starts without an answer", connect.contains("lastPongAtMs = 0L"))
    }

    @Test
    fun theResumeProbeTrustsAFreshPongBeforeAskingTheRuntime() {
        val source = File("src/main/java/com/getbeamlink/MainActivity.kt").readText()
        val probe = source.substringAfter("변경 후 정책(2) - 링크가 살았는지는 Host가 직접 답하는 핑으로 본다")
            .substringBefore("else -> {}")
        val pongCheck = probe.indexOf("activeClient.lastPongAtMs")
        val runtimeCheck = probe.indexOf("repository.command(\"terminal.list\"")
        val redial = probe.indexOf("autoReconnectRef.get()?.invoke(true)")
        assertTrue("pong is checked", pongCheck >= 0)
        assertTrue("the runtime is asked only after the pong", runtimeCheck > pongCheck)
        assertTrue("redial stays the last resort", redial > runtimeCheck)
        assertTrue("the runtime is asked only when no pong came", probe.contains("if (!alive) {\n                                alive = runCatching"))
    }

    @Test
    fun aTerminalRedialWaitsForTheScreenInsteadOfFailingInTheBackground() {
        // Android 17 blocks a backgrounded app's network: dialing then only times out, and the
        // owner coming back waited for those attempts (2026-11-09 08:44).
        val source = File("src/main/java/com/getbeamlink/MainActivity.kt").readText()
        val loop = source.substringAfter("fun scheduleAutoReconnect(force: Boolean = false)")
            .substringAfter("repeat(AUTO_RECONNECT_MAX_ATTEMPTS) { attempt ->")
            .substringBefore("delay(delayMs)")
        val wait = loop.indexOf("currentStateFlow.first { it.isAtLeast(Lifecycle.State.STARTED) }")
        val dial = loop.indexOf("connectToEndpoint(")
        assertTrue("waits for the screen", wait >= 0)
        assertTrue("before every dial", dial > wait)
        assertTrue("only for terminal-only links", loop.contains("if (reconnectTerminalOnly) {"))
    }
}
