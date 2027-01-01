package com.getbeamlink.storage

import com.getbeamlink.hasPairedMac
import com.getbeamlink.model.PairedDevice
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** The app opens in the workspace of the last Mac that finished pairing. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class PairedMacStartTest {
    private fun mac(fingerprint: String, lastConnectedAt: Long, token: String?) = PairedDevice(
        deviceName = "Mac",
        macAddress = "192.168.0.10",
        fingerprint = fingerprint,
        lastConnectedAt = lastConnectedAt,
        isTrusted = false,
        authToken = token,
    )

    @Test
    fun withoutAFinishedPairingTheDeviceScreenIsHome() {
        assertFalse(hasPairedMac(emptyList()))
        assertFalse(hasPairedMac(listOf(mac("AA:BB", 1L, null))))
        assertTrue(hasPairedMac(listOf(mac("AA:BB", 1L, null), mac("CC:DD", 0L, "token"))))
    }

    @Test
    fun aReconnectKeepsTheNameTheMacWasPairedWith() {
        val storage = DeviceStorage(RuntimeEnvironment.getApplication())
        storage.saveDevice(mac("AA:BB", 10L, "token").copy(deviceName = "Studio"))
        // A connection record knows only the address and puts it where the name goes.
        fun reconnect(address: String) =
            storage.saveDevice(mac("AA:BB", 20L, null).copy(deviceName = address, macAddress = address))
        reconnect("10.0.0.7")
        assertEquals("Studio", storage.getDevices().single().deviceName)
        assertEquals("10.0.0.7", storage.getDevices().single().macAddress)

        storage.saveDevice(mac("AA:BB", 30L, "token").copy(deviceName = "Studio 2"))
        assertEquals("pairing again brings the Mac's own name", "Studio 2", storage.getDevices().single().deviceName)

        // A name that was only ever an address follows the address.
        storage.removeDevice(storage.getDevices().single())
        reconnect("10.0.0.7")
        reconnect("10.0.0.8")
        assertEquals("10.0.0.8", storage.getDevices().single().deviceName)
    }

    @Test
    fun anUnfinishedScanDoesNotHideTheMacInUse() {
        val storage = DeviceStorage(RuntimeEnvironment.getApplication())
        assertNull(storage.getMostRecentPairedDevice())
        storage.saveDevice(mac("AA:BB", 10L, "token-a"))
        storage.saveDevice(mac("CC:DD", 20L, "token-c"))
        storage.saveDevice(mac("EE:FF", 30L, null))

        assertEquals("EE:FF", storage.getMostRecentDevice()?.fingerprint)
        assertEquals("CC:DD", storage.getMostRecentPairedDevice()?.fingerprint)
    }
}
