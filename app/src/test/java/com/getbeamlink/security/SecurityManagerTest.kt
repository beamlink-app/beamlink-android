package com.getbeamlink.security

import com.getbeamlink.protocol.ErrorCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class SecurityManagerTest {
    @Test
    fun pinVerifierNormalizesSeparatorsAndHexCase() {
        val result = PinVerifier().verifyFingerprint(
            expectedFingerprint = "aa:bb cc-dd",
            actualFingerprint = "AABBCCDD",
        )

        assertEquals("AABBCCDD", result.expectedFingerprint)
        assertEquals("AABBCCDD", result.actualFingerprint)
    }

    @Test
    fun pinMismatchReturnsProtocolErrorCode() {
        val error = assertThrows(PinVerificationException::class.java) {
            SecurityManager(expectedFingerprint = "AA:BB")
                .verifyHostFingerprint(actualFingerprint = "CC:DD")
        }

        assertEquals(ErrorCode.PIN_MISMATCH, error.code)
    }

    @Test
    fun derCertificateBytesArePinnedBySha256Fingerprint() {
        val der = byteArrayOf(0x01, 0x23, 0x45, 0x67)
        val verifier = PinVerifier()
        val expected = verifier.sha256Hex(der)

        val result = SecurityManager(expectedFingerprint = expected)
            .verifyHostCertificateDer(der)

        assertEquals(expected, result.expectedFingerprint)
        assertEquals(expected, result.actualFingerprint)
    }

    @Test
    fun emptyExpectedPinIsRejectedInsteadOfTofu() {
        assertThrows(IllegalArgumentException::class.java) {
            SecurityManager(expectedFingerprint = "")
        }
    }
}
