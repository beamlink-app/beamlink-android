package com.getbeamlink.net

import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress

/**
 * 잠든 Mac 깨우기(Wake-on-LAN). Mac 이 VIDEO_CONFIG·PAIRING_RESPONSE 의 `wake_mac` 으로 알려 준 하드웨어 주소로
 * 매직 패킷(0xFF × 6 + 주소 × 16)을 같은 네트워크에 브로드캐스트한다. 다른 네트워크(Tailscale 너머)로는 가지 않는다.
 */
object WakeOnLan {
    const val PORT = 9
    private const val REPEAT = 3

    /** `aa:bb:cc:dd:ee:ff`(또는 `-` 구분) → 6바이트. 형식이 틀리면 null. */
    fun parseMac(text: String): ByteArray? {
        val parts = text.trim().split(':', '-')
        if (parts.size != 6) return null
        val bytes = ByteArray(6)
        for ((index, part) in parts.withIndex()) {
            if (part.length != 2) return null
            bytes[index] = (part.toIntOrNull(16) ?: return null).toByte()
        }
        return bytes
    }

    /** 매직 패킷 102바이트. */
    fun magicPacket(mac: ByteArray): ByteArray {
        require(mac.size == 6) { "MAC address must be 6 bytes" }
        val packet = ByteArray(6 + 16 * 6) { 0xFF.toByte() }
        for (repeat in 0 until 16) {
            mac.copyInto(packet, destinationOffset = 6 + repeat * 6)
        }
        return packet
    }

    /**
     * 패킷을 보낼 브로드캐스트 주소: 전체(255.255.255.255)와, Mac 의 사설 IPv4 를 알면 그 /24 의 끝 주소.
     * 라우터가 전체 브로드캐스트를 막는 경우가 있어 둘 다 보낸다.
     */
    fun broadcastTargets(macIpv4: String?): List<String> {
        val targets = mutableListOf("255.255.255.255")
        val octets = macIpv4?.trim()?.split('.')?.mapNotNull { it.toIntOrNull() }
        if (octets != null && octets.size == 4 && octets.all { it in 0..255 } && isPrivate(octets)) {
            targets += "${octets[0]}.${octets[1]}.${octets[2]}.255"
        }
        return targets.distinct()
    }

    private fun isPrivate(o: List<Int>): Boolean =
        o[0] == 10 || (o[0] == 172 && o[1] in 16..31) || (o[0] == 192 && o[1] == 168)

    /** 주소마다 매직 패킷을 몇 번 보낸다(네트워크 스레드에서 부를 것). 하나라도 보냈으면 true. */
    fun send(macs: List<String>, macIpv4: String?): Boolean {
        val packets = macs.mapNotNull(::parseMac).map(::magicPacket)
        if (packets.isEmpty()) return false
        var sent = false
        DatagramSocket().use { socket ->
            socket.broadcast = true
            repeat(REPEAT) {
                for (target in broadcastTargets(macIpv4)) {
                    val address = runCatching { InetAddress.getByName(target) }.getOrNull() ?: continue
                    for (packet in packets) {
                        runCatching {
                            socket.send(DatagramPacket(packet, packet.size, address, PORT))
                            sent = true
                        }
                    }
                }
            }
        }
        return sent
    }
}
