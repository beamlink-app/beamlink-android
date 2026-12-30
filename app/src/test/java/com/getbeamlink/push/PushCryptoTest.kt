package com.getbeamlink.push

import com.getbeamlink.terminal.AgentStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.Base64

class PushCryptoTest {
    private val plain = """{"v":1,"mac":"AA:BB:CC","terminalId":"w5","agent":"claude","name":"api","status":"blocked"}"""

    @Test
    fun opensWhatAMacSealedWithCryptoKit() {
        // AES.GCM.seal(plain, key 00…1f, nonce a0…ab, aad "beamlink.push.v1") on macOS:
        // ciphertext ‖ tag and nonce, base64 — the exact shape the Mac will send.
        val key = ByteArray(32) { it.toByte() }
        val ciphertext = "nToKD3/6Lp0PBOTxPViBn0ruGyrR9GBAvnpD9BLCG2C+PyPdlQAkCH2wJqluH+2NZSFkKw6xbxokfCd8yhHo1ZaGpw5AzMbM1pGLefu7v5j3KcnIqqLyH4pXQyVCL1Y8pVIOtVNH3NOhvRw="
        val nonce = "oKGio6Slpqeoqaqr"
        assertEquals(plain, PushCrypto.open(listOf(key), ciphertext, nonce))
    }

    @Test
    fun theRightKeyAmongSeveralOpensItAndNothingElseDoes() {
        val macA = PushCrypto.newKey()
        val macB = PushCrypto.newKey()
        val (ciphertext, nonce) = PushCrypto.seal(macB, plain)
        assertEquals(plain, PushCrypto.open(listOf(macA, macB), ciphertext, nonce))
        assertNull(PushCrypto.open(listOf(macA), ciphertext, nonce))
        assertNull(PushCrypto.open(emptyList(), ciphertext, nonce))
    }

    @Test
    fun alteredOrMalformedDataIsRefused() {
        val key = PushCrypto.newKey()
        val (ciphertext, nonce) = PushCrypto.seal(key, plain)
        val bytes = Base64.getDecoder().decode(ciphertext).also { it[3] = (it[3].toInt() xor 1).toByte() }
        assertNull(PushCrypto.open(listOf(key), Base64.getEncoder().encodeToString(bytes), nonce))
        assertNull(PushCrypto.open(listOf(key), "not base64!", nonce))
        assertNull(PushCrypto.open(listOf(key), ciphertext, "AAAA"))
    }

    @Test
    fun payloadNeedsVersionMacSessionAndAnAlertStatus() {
        val payload = PushPayload.parse(plain)!!
        assertEquals("AA:BB:CC", payload.macFingerprint)
        assertEquals("w5", payload.terminalId)
        assertEquals("claude", payload.agent)
        assertEquals("api", payload.name)
        assertEquals(AgentStatus.BLOCKED, payload.status)

        assertNull(PushPayload.parse(plain.replace("\"v\":1", "\"v\":2")))
        assertNull(PushPayload.parse(plain.replace("\"mac\":\"AA:BB:CC\",", "")))
        assertNull(PushPayload.parse(plain.replace("blocked", "working")))
        assertNull(PushPayload.parse("nope"))
        assertEquals("w5", PushPayload.parse(plain.replace("\"name\":\"api\",", ""))?.name)
    }
}
