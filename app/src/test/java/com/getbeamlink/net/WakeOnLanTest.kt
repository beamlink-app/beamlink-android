package com.getbeamlink.net

import com.getbeamlink.model.PairedDevice
import com.getbeamlink.protocol.ControlCodec
import com.getbeamlink.protocol.ControlMessage
import com.getbeamlink.protocol.ControlMessageType
import com.google.gson.Gson
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class WakeOnLanTest {
    @Test
    fun parsesColonAndDashAddressesAndRejectsTheRest() {
        assertArrayEquals(
            byteArrayOf(0xaa.toByte(), 0xbb.toByte(), 0xcc.toByte(), 0x01, 0x02, 0x0f),
            WakeOnLan.parseMac("aa:bb:cc:01:02:0f"),
        )
        assertArrayEquals(WakeOnLan.parseMac("AA-BB-CC-01-02-0F"), WakeOnLan.parseMac("aa:bb:cc:01:02:0f"))
        assertNull(WakeOnLan.parseMac("aa:bb:cc:01:02"))
        assertNull(WakeOnLan.parseMac("aa:bb:cc:01:02:zz"))
        assertNull(WakeOnLan.parseMac("aabbcc01020f"))
    }

    @Test
    fun magicPacketIsSixFfThenSixteenCopies() {
        val mac = byteArrayOf(1, 2, 3, 4, 5, 6)
        val packet = WakeOnLan.magicPacket(mac)
        assertEquals(102, packet.size)
        for (i in 0 until 6) assertEquals(0xFF.toByte(), packet[i])
        for (copy in 0 until 16) {
            assertArrayEquals(mac, packet.copyOfRange(6 + copy * 6, 12 + copy * 6))
        }
    }

    @Test
    fun broadcastsToAllAndToThePrivateSubnet() {
        assertEquals(listOf("255.255.255.255", "192.168.0.255"), WakeOnLan.broadcastTargets("192.168.0.10"))
        assertEquals(listOf("255.255.255.255", "10.1.2.255"), WakeOnLan.broadcastTargets("10.1.2.3"))
        // Tailscale·공인 주소·모르는 값은 전체 브로드캐스트만.
        assertEquals(listOf("255.255.255.255"), WakeOnLan.broadcastTargets("100.64.0.2"))
        assertEquals(listOf("255.255.255.255"), WakeOnLan.broadcastTargets("8.8.8.8"))
        assertEquals(listOf("255.255.255.255"), WakeOnLan.broadcastTargets(null))
        assertEquals(listOf("255.255.255.255"), WakeOnLan.broadcastTargets("my-mac.local"))
    }

    @Test
    fun wakeMacRoundTripsThroughTheWireAndOldRecordsStillLoad() {
        val base = ControlMessage(
            type = ControlMessageType.VIDEO_CONFIG,
            defaultWidth = 1280,
            defaultHeight = 720,
            defaultFps = 60,
            targetBitrateBps = 2_000_000L,
        )
        val message = base.copy(wakeMac = listOf("aa:bb:cc:01:02:0f"))
        val decoded = ControlCodec.decode(ControlCodec.encode(message))
        assertEquals(listOf("aa:bb:cc:01:02:0f"), decoded.wakeMac)
        val oldBytes = ControlCodec.encode(base)
        assertFalse(String(oldBytes, Charsets.UTF_8).contains("wake_mac"))
        assertNull(ControlCodec.decode(oldBytes).wakeMac)

        val legacy = """{"deviceName":"Mac","macAddress":"192.168.0.10","fingerprint":"AA","lastConnectedAt":1,"isTrusted":true}"""
        assertNull(Gson().fromJson(legacy, PairedDevice::class.java).wakeMacs)
    }
}
