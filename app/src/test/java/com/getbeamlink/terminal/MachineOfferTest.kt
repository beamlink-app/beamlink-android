package com.getbeamlink.terminal

import com.getbeamlink.model.PairedDevice
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MachineOfferTest {
    private fun device(
        name: String,
        fingerprint: String,
        alias: String? = null,
        tailscaleHost: String? = null,
        port: Int = 8484,
    ) = PairedDevice(
        deviceName = name,
        macAddress = "192.168.0.${fingerprint.length}",
        fingerprint = fingerprint,
        lastConnectedAt = 0,
        isTrusted = true,
        tailscaleHost = tailscaleHost,
        port = port,
        alias = alias,
        authToken = "secret-token-$name",
    )

    private val macA = device("MacA", "AA11")
    private val macB = device("MacB", "bb22", alias = "Studio", tailscaleHost = "mac-b.tail.ts.net", port = 9000)
    private val macC = device("MacC", "cc33")

    private fun machines(payload: JSONObject) = payload.getJSONObject("params").getJSONArray("machines")

    @Test
    fun payloadExcludesTargetMac() {
        val payload = MachineOffer.buildPayload(listOf(macA, macB, macC), "aa11")
        assertEquals("machines.offer", payload.getString("method"))
        val list = machines(payload)
        assertEquals(2, list.length())
        for (i in 0 until list.length()) {
            assertFalse(list.getJSONObject(i).getString("fingerprint").equals("AA11", ignoreCase = true))
        }
    }

    @Test
    fun aliasWinsOverDeviceName() {
        val list = machines(MachineOffer.buildPayload(listOf(macA, macB, macC), "AA11"))
        assertEquals("Studio", list.getJSONObject(0).getString("name"))
        assertEquals("MacC", list.getJSONObject(1).getString("name"))
        assertEquals(macB.macAddress, list.getJSONObject(0).getString("host"))
        assertEquals(9000, list.getJSONObject(0).getInt("port"))
        assertEquals("bb22", list.getJSONObject(0).getString("fingerprint"))
    }

    @Test
    fun tailscaleHostOnlyWhenPresent() {
        val list = machines(MachineOffer.buildPayload(listOf(macA, macB, macC), "AA11"))
        assertEquals("mac-b.tail.ts.net", list.getJSONObject(0).getString("tailscaleHost"))
        assertFalse(list.getJSONObject(1).has("tailscaleHost"))
    }

    @Test
    fun secretsNeverSent() {
        val text = MachineOffer.buildPayload(listOf(macA, macB, macC), "AA11").toString()
        assertFalse(text.contains("authToken"))
        assertFalse(text.contains("secret-token"))
        val keys = machines(JSONObject(text)).getJSONObject(0).keys().asSequence().toSet()
        assertEquals(setOf("name", "host", "port", "fingerprint", "tailscaleHost"), keys)
    }

    @Test
    fun nothingToSendWhenOnlyTarget() {
        assertTrue(MachineOffer.machinesFor(listOf(macA), "AA11").isEmpty())
    }

    @Test
    fun successResponse() {
        val result = MachineOffer.parseResponse(JSONObject("""{"ok":true,"data":{"offered":2}}"""))
        assertEquals(MachineOffer.Result.Offered(2), result)
    }

    @Test
    fun oldRuntimeIsUnsupported() {
        val result = MachineOffer.parseResponse(
            JSONObject("""{"ok":false,"error":{"code":"INVALID_REQUEST","message":"unknown command \"app.call\""}}"""),
        )
        assertEquals(MachineOffer.Result.Unsupported, result)
    }

    @Test
    fun oldAppMethodIsUnsupported() {
        val result = MachineOffer.parseResponse(
            JSONObject("""{"ok":false,"error":{"code":"UNKNOWN_METHOD","message":"unknown app method 'machines.offer'"}}"""),
        )
        assertEquals(MachineOffer.Result.Unsupported, result)
    }

    @Test
    fun otherErrorIsFailure() {
        val result = MachineOffer.parseResponse(
            JSONObject("""{"ok":false,"error":{"code":"TOOL_UNAVAILABLE","message":"app not running"}}"""),
        )
        assertEquals(MachineOffer.Result.Failed("app not running"), result)
    }
}
