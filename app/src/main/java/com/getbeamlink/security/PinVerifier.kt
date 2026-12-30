package com.getbeamlink.security

import com.getbeamlink.protocol.ErrorCode
import java.security.MessageDigest
import java.security.cert.X509Certificate

class PinVerificationException(
    val code: ErrorCode,
    message: String,
) : SecurityException(message)

data class PinVerificationResult(
    val expectedFingerprint: String,
    val actualFingerprint: String,
)

class PinVerifier(
    private val digestFactory: () -> MessageDigest = { MessageDigest.getInstance("SHA-256") },
) {
    fun verifyCertificate(expectedFingerprint: String, certificate: X509Certificate): PinVerificationResult =
        verifyDerCertificate(expectedFingerprint, certificate.encoded)

    fun verifyDerCertificate(expectedFingerprint: String, derCertificateBytes: ByteArray): PinVerificationResult =
        verifyFingerprint(expectedFingerprint, sha256Hex(derCertificateBytes))

    fun verifyFingerprint(expectedFingerprint: String, actualFingerprint: String): PinVerificationResult {
        val expected = FingerprintNormalizer.normalize(expectedFingerprint)
        val actual = FingerprintNormalizer.normalize(actualFingerprint)
        if (expected != actual) {
            throw PinVerificationException(
                ErrorCode.PIN_MISMATCH,
                "certificate fingerprint pin mismatch",
            )
        }
        return PinVerificationResult(expectedFingerprint = expected, actualFingerprint = actual)
    }

    fun sha256Hex(bytes: ByteArray): String = digestFactory()
        .digest(bytes)
        .joinToString(separator = "") { byte -> "%02X".format(byte.toInt() and 0xff) }
}

object FingerprintNormalizer {
    fun normalize(fingerprint: String): String {
        val normalized = fingerprint
            .trim()
            .filterNot { it == ':' || it == '-' || it.isWhitespace() }
            .uppercase()
        require(normalized.isNotEmpty()) { "fingerprint must not be empty" }
        require(normalized.length % 2 == 0) { "fingerprint must contain full hex bytes" }
        require(normalized.all { it in '0'..'9' || it in 'A'..'F' }) { "fingerprint must be hex" }
        return normalized
    }
}
