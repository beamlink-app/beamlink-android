package com.getbeamlink.discovery

import java.net.InetAddress
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HostDiscoveryTest {
    @Test
    fun buildsHostFromAdvertisedFingerprintAndAddress() {
        val host = discoveredHost(
            attributes = mapOf(
                "fp" to "aa:bb:cc:dd".toByteArray(),
                "name" to "MacBook Pro".toByteArray(),
            ),
        )

        assertEquals("MacBook Pro", host?.name)
        assertEquals("192.168.0.7", host?.host)
        assertEquals(49_200, host?.port)
        assertEquals("AABBCCDD", host?.fingerprint)
    }

    @Test
    fun prefersIPv4WhenTheHostAdvertisesBothFamilies() {
        val host = discoveredHost(
            addresses = listOf(
                InetAddress.getByName("fe80::1"),
                InetAddress.getByName("192.168.0.7"),
            ),
        )

        assertEquals("192.168.0.7", host?.host)
    }

    @Test
    fun fallsBackToTheServiceNameWhenNoNameIsAdvertised() {
        val host = discoveredHost(
            serviceName = "beamlink-host",
            attributes = mapOf("fp" to "AABB".toByteArray()),
        )

        assertEquals("beamlink-host", host?.name)
    }

    @Test
    fun ignoresAdvertisementsWithoutAFingerprint() {
        assertNull(discoveredHost(attributes = mapOf("name" to "MacBook Pro".toByteArray())))
    }

    @Test
    fun ignoresAdvertisementsWithAMalformedFingerprint() {
        assertNull(discoveredHost(attributes = mapOf("fp" to "not-hex".toByteArray())))
    }

    @Test
    fun ignoresAdvertisementsWithoutAnAddress() {
        assertNull(discoveredHost(addresses = emptyList()))
    }

    @Test
    fun ignoresAdvertisementsWithAnUnusablePort() {
        assertNull(discoveredHost(port = 0))
    }

    private fun discoveredHost(
        serviceName: String = "MacBook Pro",
        port: Int = 49_200,
        addresses: List<InetAddress> = listOf(InetAddress.getByName("192.168.0.7")),
        attributes: Map<String, ByteArray?> = mapOf("fp" to "AABBCCDD".toByteArray()),
    ): DiscoveredHost? = HostDiscovery.discoveredHostFrom(
        serviceName = serviceName,
        port = port,
        addresses = addresses,
        attributes = attributes,
    )
}
