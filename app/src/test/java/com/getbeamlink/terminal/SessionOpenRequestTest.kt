package com.getbeamlink.terminal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.After
import org.junit.Test

class SessionOpenRequestTest {
    private val mac = "AB:CD:EF"

    private fun terminal(id: String) = TerminalInfo(
        id = id,
        label = "",
        paneId = "p-$id",
        command = null,
        cols = 80,
        rows = 24,
        controllerAttached = false,
    )

    private fun hub(
        attached: Boolean = true,
        fingerprint: String? = mac,
        terminals: List<String> = emptyList(),
        transportEpoch: Long = 3,
        listedEpoch: Long = 3,
        restoreEpoch: Long = 0,
        listRestoring: Boolean? = null,
    ) = TerminalRepository.HubState(
        attached = attached,
        hostFingerprint = fingerprint,
        terminals = terminals.map(::terminal),
        transportEpoch = transportEpoch,
        listedEpoch = listedEpoch,
        restoreEpoch = restoreEpoch,
        listRestoring = listRestoring,
    )

    @After
    fun tearDown() {
        SessionOpenRequests.clear()
    }

    @Test
    fun aTapNeedsASessionIdAndKeepsTheMacOnlyWhenGiven() {
        assertNull(SessionOpenRequest.from(null, mac, 1))
        assertNull(SessionOpenRequest.from("  ", mac, 1))
        assertEquals(SessionOpenRequest("w5", mac, 1), SessionOpenRequest.from(" w5 ", " $mac ", 1))
        assertNull(SessionOpenRequest.from("w5", "", 1)?.macFingerprint)
    }

    @Test
    fun anAppStartRestoreIsSilentAndATapIsNot() {
        // A notification tap still announces an ended session; a restore does not.
        assertFalse(SessionOpenRequests.post("w5", mac)!!.silent)
        val restore = SessionOpenRequests.post("w7", mac, silent = true)!!
        assertTrue(restore.silent)
        assertEquals(restore, SessionOpenRequests.pending.value)
        // The outcome rules are the same for both: only the toast differs.
        assertEquals(SessionOpenRequest.Outcome.OPEN, restore.outcome(hub(terminals = listOf("w7"))))
    }

    @Test
    fun aTapMovesTheScreenOnceAndIsGivenUpOnce() {
        val first = SessionOpenRequests.post("w5", mac)!!
        assertTrue(SessionOpenRequests.claimRoute(first))
        assertFalse("the screen was made anew", SessionOpenRequests.claimRoute(first))
        assertTrue(SessionOpenRequests.timeLeft(first, 25_000) in 1..25_000)
        Thread.sleep(30)
        assertEquals(0, SessionOpenRequests.timeLeft(first, 20))

        val second = SessionOpenRequests.post("w5", mac)!!
        assertTrue(SessionOpenRequests.claimRoute(second))
        assertEquals("replaced", 0, SessionOpenRequests.timeLeft(first, 25_000))
        assertFalse(SessionOpenRequests.finish(first))
        assertEquals(second, SessionOpenRequests.pending.value)
        assertTrue(SessionOpenRequests.finish(second))
        assertFalse(SessionOpenRequests.finish(second))
    }

    @Test
    fun opensOnlyOnTheMacThatSentItOnceThisConnectionListedIt() {
        val request = SessionOpenRequest("w5", mac, 1)
        assertEquals(SessionOpenRequest.Outcome.WAIT, request.outcome(hub(attached = false, terminals = listOf("w5"))))
        // Same session id on another Mac is not this session.
        assertEquals(SessionOpenRequest.Outcome.WAIT, request.outcome(hub(fingerprint = "11:22", terminals = listOf("w5"))))
        // A list kept from an earlier connection may be stale: read a fresh one first.
        assertEquals(SessionOpenRequest.Outcome.REFRESH, request.outcome(hub(terminals = listOf("w5"), listedEpoch = 1)))
        assertEquals(SessionOpenRequest.Outcome.OPEN, request.outcome(hub(fingerprint = "ab:cd:ef", terminals = listOf("w5"))))
    }

    @Test
    fun aMissingSessionEndedOnlyOnceTheListIsSettled() {
        val request = SessionOpenRequest("w9", mac, 1)
        assertEquals(SessionOpenRequest.Outcome.GONE, request.outcome(hub(terminals = listOf("w5"))))
        assertEquals(SessionOpenRequest.Outcome.GONE, request.outcome(hub(restoreEpoch = 1)))
        // Empty and not restored yet: the runtime may still be bringing sessions back.
        assertEquals(SessionOpenRequest.Outcome.SETTLING, request.outcome(hub()))
        // The Host says it is still restoring: a partial list is not final either.
        assertEquals(SessionOpenRequest.Outcome.SETTLING, request.outcome(hub(terminals = listOf("w5"), listRestoring = true)))
        // The Host says restore is done: an empty list is final.
        assertEquals(SessionOpenRequest.Outcome.GONE, request.outcome(hub(listRestoring = false)))
    }

    @Test
    fun anOlderTapWithoutAMacOpensOnTheConnectedOne() {
        val request = SessionOpenRequest("w5", null, 1)
        assertTrue(request.isFor("anything"))
        assertEquals(SessionOpenRequest.Outcome.OPEN, request.outcome(hub(fingerprint = null, terminals = listOf("w5"))))
    }

    @Test
    fun theConnectionIsSetUpOncePerTapAndOnlyThatTapIsCleared() {
        val first = SessionOpenRequests.post("w5", mac)!!
        assertTrue(SessionOpenRequests.claimConnect(first))
        assertFalse(SessionOpenRequests.claimConnect(first))

        val second = SessionOpenRequests.post("w6", mac)!!
        assertEquals(second, SessionOpenRequests.pending.value)
        assertTrue(SessionOpenRequests.claimConnect(second))
        // Finishing the older tap must not drop the newer one.
        SessionOpenRequests.finish(first)
        assertEquals(second, SessionOpenRequests.pending.value)
        SessionOpenRequests.finish(second)
        assertNull(SessionOpenRequests.pending.value)
        assertNull(SessionOpenRequests.post("", mac))
    }
}
