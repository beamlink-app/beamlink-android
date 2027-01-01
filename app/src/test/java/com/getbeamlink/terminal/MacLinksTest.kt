package com.getbeamlink.terminal

import com.getbeamlink.model.PairedDevice
import com.getbeamlink.terminal.MacLinks.End
import com.getbeamlink.terminal.MacLinks.Phase
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList

/** Which Macs get an extra connection, and when one starts, ends and starts again. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MacLinksTest {
    private class Run(val device: PairedDevice, val permit: MacLinks.Permit, val connected: () -> Unit) {
        val end = CompletableDeferred<End>()

        @Volatile
        var over = false

        fun mayAuthenticate() = permit.use {}
    }

    private val runs = CopyOnWriteArrayList<Run>()
    private val heldByMain = ConcurrentHashMap.newKeySet<String>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @Volatile
    private var devices = listOf(mac("AA"), mac("BB"), mac("CC"))

    private val links = MacLinks(
        scope = scope,
        devices = { devices },
        newRepository = { TerminalRepository() },
        awaitReleased = { mac -> while (mac in heldByMain) delay(5) },
        dialer = { device, _, permit, onConnected ->
            val run = Run(device, permit, onConnected)
            runs += run
            try {
                run.end.await()
            } finally {
                run.over = true
            }
        },
        hideGraceMs = 300,
        retryFirstMs = 20,
    )

    private fun mac(fingerprint: String, token: String? = "token-$fingerprint", host: String = "10.0.0.1") = PairedDevice(
        deviceName = fingerprint,
        macAddress = host,
        fingerprint = fingerprint,
        lastConnectedAt = 0,
        isTrusted = false,
        authToken = token,
    )

    @After
    fun tearDown() = scope.cancel()

    private fun eventually(what: String, condition: () -> Boolean) {
        val deadline = System.nanoTime() + 5_000_000_000
        while (!condition()) {
            assertTrue("timed out: $what", System.nanoTime() < deadline)
            Thread.sleep(5)
        }
    }

    private fun running(mac: String) = runs.filter { it.device.fingerprint == mac && !it.over }

    private fun phase(mac: String) = links.links.value[mac]?.phase?.value

    private fun start(main: String = "AA") {
        links.onAppShown()
        links.claimPrimary(main)
    }

    @Test
    fun everyRegisteredMacButTheMainOneIsConnected() {
        devices = devices + mac("DD", token = null)
        links.onAppShown()
        assertTrue("nothing before the main connection chose its Mac", links.links.value.isEmpty())
        links.claimPrimary("aa")
        eventually("both dialed") { running("BB").size == 1 && running("CC").size == 1 }
        assertEquals(setOf("BB", "CC"), links.links.value.keys)
        running("BB").single().connected()
        assertEquals(Phase.CONNECTED, phase("BB"))
        assertEquals(Phase.CONNECTING, phase("CC"))
        links.sync()
        Thread.sleep(50)
        assertEquals("an unchanged list dials nothing again", 2, runs.size)
    }

    @Test
    fun aMacNeverHasBothConnections() {
        start()
        eventually("dialed") { running("BB").size == 1 }
        val extra = running("BB").single()
        assertTrue(extra.mayAuthenticate())
        heldByMain += "AA"

        links.claimPrimary("BB")
        assertFalse("from here only the main connection may authenticate there", extra.mayAuthenticate())
        eventually("extra closed") { extra.over }
        assertEquals(setOf("AA", "CC"), links.links.value.keys)
        Thread.sleep(50)
        assertTrue("the Mac left behind waits until the main connection is gone", running("AA").isEmpty())
        heldByMain -= "AA"
        eventually("then it is connected again") { running("AA").size == 1 }
        assertEquals("the third Mac is left alone", 1, runs.count { it.device.fingerprint == "CC" })
    }

    @Test
    fun aDroppedLinkIsDialedAgainAndARefusedOneIsNot() {
        start()
        eventually("dialed") { running("BB").size == 1 && running("CC").size == 1 }
        running("BB").single().end.complete(End.DROPPED)
        running("CC").single().end.complete(End.REFUSED)
        eventually("dialed again") { runs.count { it.device.fingerprint == "BB" } == 2 }
        eventually("refused") { phase("CC") == Phase.REFUSED }
        links.sync()
        Thread.sleep(60)
        assertEquals(1, runs.count { it.device.fingerprint == "CC" })

        devices = listOf(mac("AA"), mac("BB"), mac("CC", token = "new"))
        links.sync()
        eventually("registered again") { running("CC").size == 1 }
        assertEquals("new", running("CC").single().device.authToken)
    }

    @Test
    fun aMacThatCannotBeReachedSaysSoUntilItConnectsAndRetriesAtOnceWhenAsked() {
        start()
        assertEquals("AA", links.main.value)
        eventually("dialed") { running("BB").size == 1 }
        running("BB").single().connected()
        running("BB").single().end.complete(End.DROPPED)
        eventually("dialed again") { runs.count { it.device.fingerprint == "BB" } == 2 }
        assertEquals("it was there a moment ago", Phase.CONNECTING, phase("BB"))

        running("BB").single().end.complete(End.DROPPED)
        eventually("third try") { runs.count { it.device.fingerprint == "BB" } == 3 }
        assertEquals("trying on its own does not hide that", Phase.UNREACHABLE, phase("BB"))

        links.retry("bb")
        assertEquals(Phase.CONNECTING, phase("BB"))
        eventually("asked for") { runs.count { it.device.fingerprint == "BB" } == 4 && running("BB").size == 1 }
        running("BB").single().connected()
        links.retry("bb")
        Thread.sleep(50)
        assertEquals("a connected Mac is left alone", 4, runs.count { it.device.fingerprint == "BB" })
    }

    @Test
    fun leavingTheAppForAMomentKeepsTheLinksAndLongerClosesThem() {
        start()
        eventually("dialed") { running("BB").size == 1 }
        val repository = links.links.value.getValue("BB").repository
        links.onAppHidden()
        links.onAppShown()
        Thread.sleep(400)
        assertEquals(1, running("BB").size)

        links.onAppHidden()
        eventually("closed") { running("BB").isEmpty() && running("CC").isEmpty() }
        eventually("phase") { phase("BB") == Phase.CLOSED }
        links.onAppShown()
        eventually("back") { running("BB").size == 1 && running("CC").size == 1 }
        assertSame("its last list is still there", repository, links.links.value.getValue("BB").repository)
    }

    @Test
    fun aRemovedMacIsClosedAndAMovedOneIsDialedAtItsNewAddress() {
        start()
        eventually("dialed") { running("BB").size == 1 && running("CC").size == 1 }
        devices = listOf(mac("AA"), mac("BB", host = "10.0.0.9"))
        links.sync()
        eventually("removed") { running("CC").isEmpty() }
        eventually("moved") { running("BB").singleOrNull()?.device?.macAddress == "10.0.0.9" }
        assertEquals(setOf("BB"), links.links.value.keys)
    }
}
