package com.getbeamlink.security

import java.security.cert.X509Certificate

class SecurityManager(
    private val expectedFingerprint: String,
    private val pinVerifier: PinVerifier = PinVerifier(),
) {
    init {
        FingerprintNormalizer.normalize(expectedFingerprint)
    }

    fun verifyHostCertificate(certificate: X509Certificate): PinVerificationResult =
        pinVerifier.verifyCertificate(expectedFingerprint, certificate)

    fun verifyHostCertificateDer(derCertificateBytes: ByteArray): PinVerificationResult =
        pinVerifier.verifyDerCertificate(expectedFingerprint, derCertificateBytes)

    fun verifyHostFingerprint(actualFingerprint: String): PinVerificationResult =
        pinVerifier.verifyFingerprint(expectedFingerprint, actualFingerprint)
}
