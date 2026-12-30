package com.getbeamlink.model

import com.google.gson.annotations.SerializedName

// 변경 전 정책 - Gson이 리플렉션으로 필드 "이름"을 JSON 키로 사용했다. 스토어
//   빌드의 R8이 필드명을 빌드마다 a/b/c…로 바꾸므로(mapping.txt에서
//   PairedDevice -> xu1, macAddress -> b 확인), 저장 키가 앱 업데이트를 사이에
//   두고 어긋났고 getDevices의 JsonSyntaxException 처리가 기기 목록을 통째로
//   비웠다. 사용자 보고: "수동 기기 추가가 저장되지 않는다"의 원인.
// 변경 후 정책 - 모든 필드를 @SerializedName으로 고정해 JSON 키가 난독화와
//   무관하게 유지된다. 고정 이전 빌드가 저장한 데이터(난독화 키)는 복구가
//   불가하므로 한 번은 기기를 다시 추가해야 한다.
data class PairedDevice(
    @SerializedName("deviceName") val deviceName: String,
    @SerializedName("macAddress") val macAddress: String,
    @SerializedName("fingerprint") val fingerprint: String,
    @SerializedName("lastConnectedAt") val lastConnectedAt: Long,
    @SerializedName("isTrusted") val isTrusted: Boolean,
    @SerializedName("tailscaleHost") val tailscaleHost: String? = null,
    @SerializedName("port") val port: Int = 8484,
    @SerializedName("alias") val alias: String? = null,
    /** Token this Mac issued when it approved the pairing (see DEVICE_AUTH).
     *  Null for pairings made before tokens: those must scan the QR again. */
    @SerializedName("authToken") val authToken: String? = null,
    /** Hardware addresses the Mac sent (`wake_mac`) for waking it from sleep with
     *  Wake-on-LAN. Null until this Mac has been reached once by a build that sends them. */
    @SerializedName("wakeMacs") val wakeMacs: List<String>? = null,
    /** Web access addresses the Mac reported (`host.capabilities` → `webUrls`). Null until a Mac
     *  that reports them is reached; empty when that Mac has web access off. */
    @SerializedName("webUrls") val webUrls: List<String>? = null,
)
