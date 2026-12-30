package com.getbeamlink.storage

import com.getbeamlink.model.PairedDevice
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Mac 의 정체는 인증서 지문이다: 같은 사설 주소를 쓰는 다른 Mac 의 기록을 합치지 않는다. */
class SameMacTest {
    private fun mac(address: String, fingerprint: String) = PairedDevice(
        deviceName = "Mac",
        macAddress = address,
        fingerprint = fingerprint,
        lastConnectedAt = 0L,
        isTrusted = false,
    )

    @Test
    fun differentFingerprintsAreDifferentMacsEvenAtTheSameAddress() {
        assertFalse(isSameMac(mac("192.168.0.10", "AA:BB"), mac("192.168.0.10", "CC:DD")))
    }

    @Test
    fun theSameFingerprintIsTheSameMacWhereverItMoved() {
        assertTrue(isSameMac(mac("192.168.0.10", "aa:bb"), mac("10.0.0.7", "AA:BB")))
    }

    @Test
    fun recordsWithoutAFingerprintFallBackToTheAddress() {
        assertTrue(isSameMac(mac("192.168.0.10", ""), mac("192.168.0.10", "AA:BB")))
        assertFalse(isSameMac(mac("192.168.0.11", ""), mac("192.168.0.10", "AA:BB")))
    }
}
