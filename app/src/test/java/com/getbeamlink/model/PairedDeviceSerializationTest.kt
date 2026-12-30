package com.getbeamlink.model

import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

// 사용자 보고 회귀: 스토어 빌드(R8)가 PairedDevice 필드명을 빌드마다 난독화하는
// 동안 Gson이 그 이름을 JSON 키로 써서, 앱 업데이트를 사이에 둔 저장 데이터가
// 깨지고 기기 목록이 통째로 사라졌다. @SerializedName 고정을 키 안정성으로
// 검증한다 — 저장 JSON은 난독화와 무관하게 항상 이 이름들이어야 한다.
class PairedDeviceSerializationTest {
    private val gson = Gson()

    @Test
    fun `json keys are the fixed annotation names`() {
        val json = gson.toJson(
            PairedDevice(
                deviceName = "Mac mini",
                macAddress = "192.168.1.10",
                fingerprint = "AB12CD34",
                lastConnectedAt = 1234L,
                isTrusted = false,
                tailscaleHost = "mac.tail1234.ts.net",
                port = 8484,
                alias = "내 맥",
            )
        )
        for (key in listOf(
            "\"deviceName\"", "\"macAddress\"", "\"fingerprint\"", "\"lastConnectedAt\"",
            "\"isTrusted\"", "\"tailscaleHost\"", "\"port\"", "\"alias\"",
        )) {
            assertTrue("missing stable key $key in: $json", json.contains(key))
        }
    }

    @Test
    fun `roundtrip preserves every field`() {
        val device = PairedDevice(
            deviceName = "Mac mini",
            macAddress = "192.168.1.10",
            fingerprint = "AB12CD34",
            lastConnectedAt = 1234L,
            isTrusted = true,
            tailscaleHost = "mac.tail1234.ts.net",
            port = 9000,
            alias = "내 맥",
        )
        val type = object : TypeToken<List<PairedDevice>>() {}.type
        val restored = gson.fromJson<List<PairedDevice>>(gson.toJson(listOf(device)), type)
        assertEquals(listOf(device), restored)
    }

    // 웹 접속 주소: 고정 키로 저장되고, 이 키가 없던 옛 기록은 null(아직 모름)로 읽힌다.
    @Test
    fun `web urls keep a fixed key and old records read as unknown`() {
        val device = PairedDevice(
            deviceName = "Mac mini",
            macAddress = "192.168.1.10",
            fingerprint = "AB12CD34",
            lastConnectedAt = 1234L,
            isTrusted = true,
            webUrls = listOf("http://100.64.0.10:8485"),
        )
        val json = gson.toJson(device)
        assertTrue(json, json.contains("\"webUrls\""))
        assertEquals(device, gson.fromJson(json, PairedDevice::class.java))

        val old = """{"deviceName":"Mac mini","macAddress":"192.168.1.10","fingerprint":"AB12CD34","lastConnectedAt":1,"isTrusted":true}"""
        assertEquals(null, gson.fromJson(old, PairedDevice::class.java).webUrls)
    }
}
