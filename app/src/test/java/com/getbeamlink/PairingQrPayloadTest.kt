package com.getbeamlink

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** 페어링 QR 의 1회용 비밀: 있으면 읽고, 없으면(옛 Mac) 그대로, 로그 문자열에는 가린다. */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [35])
class PairingQrPayloadTest {
    private val base =
        """"fingerprint":"AB:CD:EF:12:34:56","host":"192.168.0.10","name":"Studio","port":"8484","protocol":"beamlink","version":1"""

    @Test
    fun readsTheSingleUseSecretWhenTheMacSendsIt() {
        val payload = QRPayload.parse("{$base,\"pairing_secret\":\"q-r_secret\"}")
        assertEquals("q-r_secret", payload.pairingSecret)
        assertEquals(8484, payload.port)
    }

    @Test
    fun olderQrCodesHaveNoSecret() {
        assertNull(QRPayload.parse("{$base}").pairingSecret)
        assertNull(
            "blank secrets are ignored",
            QRPayload.parse("{$base,\"pairing_secret\":\"  \"}").pairingSecret,
        )
        assertNull(
            "oversized secrets are dropped (the prompt path)",
            QRPayload.parse("{$base,\"pairing_secret\":\"${"x".repeat(257)}\"}").pairingSecret,
        )
    }

    @Test
    fun theSecretNeverShowsInLogText() {
        val text = QRPayload.parse("{$base,\"pairing_secret\":\"q-r_secret\"}").toString()
        assertFalse(text.contains("q-r_secret"))
        assertTrue(text.contains("pairingSecret=***"))
        assertTrue(text.contains("host=192.168.0.10"))
    }
}
