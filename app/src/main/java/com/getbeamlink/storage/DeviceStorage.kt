package com.getbeamlink.storage

import android.content.Context
import com.getbeamlink.model.PairedDevice
import com.google.gson.Gson
import com.google.gson.JsonSyntaxException
import com.google.gson.reflect.TypeToken

class DeviceStorage(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val gson = Gson()
    private val deviceListType = object : TypeToken<List<PairedDevice>>() {}.type

    fun getDevices(): List<PairedDevice> {
        val rawDevices = try {
            prefs.getString(KEY_PAIRED_DEVICES, null)
        } catch (_: ClassCastException) {
            null
        } ?: return emptyList()

        return try {
            gson.fromJson<List<PairedDevice>>(rawDevices, deviceListType).orEmpty()
        } catch (_: JsonSyntaxException) {
            emptyList()
        }
    }

    fun getAllDevices(): List<PairedDevice> = getDevices().sortedByDescending { it.lastConnectedAt }

    fun getMostRecentDevice(): PairedDevice? = getAllDevices().firstOrNull()

    /** The Mac used last among those that approved this phone. A scanned QR whose pairing never finished has no token. */
    fun getMostRecentPairedDevice(): PairedDevice? = getAllDevices().firstOrNull { it.authToken != null }

    fun saveDevice(device: PairedDevice): Unit = synchronized(LOCK) {
        val existingDevice = getDevices().firstOrNull { saved -> isSameMac(saved, device) }
        /*
         * 다시 연결할 때의 기기 이름
         *
         * 변경 전 정책 - 연결 기록에는 이름이 없어 주소를 이름 자리에 넣어 저장했고, 페어링 때 받은 Mac 이름이 첫
         *   재연결에서 주소로 덮였다. 별칭을 정한 기기만 이름이 보였다.
         * 변경 후 정책 - 새 기록의 이름이 주소일 뿐이면 알던 이름을 지킨다. 알던 이름도 주소였으면 새 주소를 쓴다.
         * 변경 이유 - 워크스페이스의 얇은 연결 줄이 기기 이름을 보여 준다.
         * 영향 범위 - 별칭 없는 기기의 저장된 이름. 이미 주소로 덮인 기록은 다시 등록하거나 별칭을 정하면 바뀐다.
         */
        val knownName = existingDevice?.let { saved ->
            saved.deviceName.takeUnless { it == saved.macAddress || it == saved.tailscaleHost }
        }
        val nextDevice = if (existingDevice != null) {
            device.copy(
                deviceName = device.deviceName.takeUnless { it == device.macAddress } ?: knownName ?: device.deviceName,
                isTrusted = existingDevice.isTrusted || device.isTrusted,
                tailscaleHost = device.tailscaleHost ?: existingDevice.tailscaleHost,
                port = device.port,
                alias = existingDevice.alias ?: device.alias,
                // A plain reconnect record carries no token; keep the issued one.
                authToken = device.authToken ?: existingDevice.authToken,
                // 연결 기록에는 깨우기 주소가 없다 — 받아 둔 값을 지킨다.
                wakeMacs = device.wakeMacs ?: existingDevice.wakeMacs,
                // 웹 접속 주소도 연결 기록에는 없다 — 받아 둔 값을 지킨다.
                webUrls = device.webUrls ?: existingDevice.webUrls,
            )
        } else {
            device
        }
        /*
         * 기기 목록 순서 ("Mac 을 하나 더 추가했더니 앱 실행마다 순서가 바뀐다")
         *
         * 변경 전 정책 - 같은 기기를 다시 저장하면 지우고 맨 뒤에 붙였다. 연결할 때마다 기록을 다시 저장하므로
         *   마지막에 연결한 Mac 이 매번 맨 아래로 가 순서가 실행마다 뒤집혔다.
         * 변경 후 정책 - 이미 있는 기기는 제자리에서 바꾸고, 새 기기만 맨 뒤에 붙인다. 같은 Mac 의 중복
         *   기록(지문·주소 일치)은 첫 자리 하나로 합친다.
         * 변경 이유 - 홈 목록은 저장 순서대로 그리므로 저장 순서가 곧 화면 순서다.
         * 영향 범위 - 저장 순서만. 최근 연결 판정(getAllDevices·getMostRecentDevice)은 lastConnectedAt 그대로.
         */
        fun sameMac(saved: PairedDevice) = isSameMac(saved, device)
        val current = getDevices()
        val at = current.indexOfFirst(::sameMac)
        val nextDevices = if (at < 0) {
            current + nextDevice
        } else {
            current.filterIndexed { index, saved -> index == at || !sameMac(saved) }
                .map { saved -> if (sameMac(saved)) nextDevice else saved }
        }
        saveDevices(nextDevices)
    }

    /** Token for the Mac whose certificate fingerprint this is. */
    fun authTokenFor(fingerprint: String): String? =
        getDevices().firstOrNull { it.fingerprint.equals(fingerprint, ignoreCase = true) }?.authToken

    /** Mac 이 알려 준 깨우기 주소를 그 Mac 의 기록에 저장한다(바뀐 때만 쓴다). 기록이 없으면 아무것도 안 한다. */
    fun setWakeMacs(fingerprint: String, wakeMacs: List<String>): Unit = synchronized(LOCK) {
        if (wakeMacs.isEmpty()) return
        val devices = getDevices()
        if (devices.none { it.fingerprint.equals(fingerprint, ignoreCase = true) && it.wakeMacs != wakeMacs }) return
        saveDevices(
            devices.map { saved ->
                if (saved.fingerprint.equals(fingerprint, ignoreCase = true)) saved.copy(wakeMacs = wakeMacs) else saved
            }
        )
    }

    /*
     * Mac 웹 접속 주소 저장
     *
     * 변경 전 정책 - 기기 기록에 웹 접속 주소가 없었다(Mac 설정 화면에서만 볼 수 있었다).
     * 변경 후 정책 - Mac 이 `host.capabilities` 로 알려 준 주소를 그 Mac 의 기록에 저장한다. 빈 목록도 저장한다
     *   (웹 접속을 끈 Mac 은 지난 주소를 지운다). 값이 같으면 쓰지 않는다.
     * 변경 이유 - 기기 관리에서 Mac 마다 웹 접속 주소를 보고 복사하게(2026-12-15).
     * 영향 범위 - 지문이 같은 기록의 webUrls 하나. 바뀌었으면 true(화면 갱신용).
     */
    fun setWebUrls(fingerprint: String, webUrls: List<String>): Boolean = synchronized(LOCK) {
        val devices = getDevices()
        if (devices.none { it.fingerprint.equals(fingerprint, ignoreCase = true) && it.webUrls != webUrls }) return false
        saveDevices(
            devices.map { saved ->
                if (saved.fingerprint.equals(fingerprint, ignoreCase = true)) saved.copy(webUrls = webUrls) else saved
            }
        )
        return true
    }

    /** The Mac revoked this phone (or never knew it): forget the token so the
     *  next connect asks for a fresh pairing instead of retrying forever. */
    fun clearAuthToken(fingerprint: String): Unit = synchronized(LOCK) {
        val nextDevices = getDevices().map { saved ->
            if (saved.fingerprint.equals(fingerprint, ignoreCase = true)) saved.copy(authToken = null) else saved
        }
        saveDevices(nextDevices)
    }

    fun removeDevice(device: PairedDevice): Unit = synchronized(LOCK) {
        val nextDevices = getDevices().filterNot { saved ->
            saved.fingerprint.equals(device.fingerprint, ignoreCase = true) &&
                saved.macAddress.equals(device.macAddress, ignoreCase = true)
        }
        saveDevices(nextDevices)
    }

    fun setTrusted(device: PairedDevice, isTrusted: Boolean): Unit = synchronized(LOCK) {
        val nextDevices = getDevices().map { saved ->
            if (
                saved.fingerprint.equals(device.fingerprint, ignoreCase = true) &&
                saved.macAddress.equals(device.macAddress, ignoreCase = true)
            ) {
                saved.copy(isTrusted = isTrusted)
            } else {
                saved
            }
        }
        saveDevices(nextDevices)
    }

    fun setAlias(device: PairedDevice, alias: String?): Unit = synchronized(LOCK) {
        val normalized = alias?.trim().orEmpty().takeIf { it.isNotEmpty() }
        val nextDevices = getDevices().map { saved ->
            if (
                saved.fingerprint.equals(device.fingerprint, ignoreCase = true) &&
                saved.macAddress.equals(device.macAddress, ignoreCase = true)
            ) {
                saved.copy(alias = normalized)
            } else {
                saved
            }
        }
        saveDevices(nextDevices)
    }

    /*
     * 저장된 Mac 의 주소·포트 수정 (2026-12-07)
     *
     * 변경 전 정책 - 주소·Tailscale 주소·포트는 페어링 때 받은 값 그대로였고, 바꾸려면 지우고 다시 페어링해야 했다.
     * 변경 후 정책 - 지문이 같은 기록의 주소·Tailscale 주소(빈 값이면 지움)·포트를 그 자리에서 바꾼다.
     *   지문·토큰·별명·목록 위치는 그대로라 다시 페어링할 필요가 없다.
     * 변경 이유 - Mac 의 IP·포트가 바뀌어도 기기 기록을 살려 두기 위해서다.
     * 영향 범위 - 그 Mac 으로 가는 다음 연결부터의 주소·포트. 빈 주소·범위 밖 포트는 저장하지 않는다.
     */
    fun setEndpoint(device: PairedDevice, host: String, tailscaleHost: String?, port: Int): Boolean = synchronized(LOCK) {
        val trimmedHost = host.trim()
        if (trimmedHost.isEmpty() || port !in 1..65_535) return false
        val trimmedTailscale = tailscaleHost?.trim()?.takeIf { it.isNotEmpty() }
        val nextDevices = getDevices().map { saved ->
            if (saved.fingerprint.equals(device.fingerprint, ignoreCase = true)) {
                saved.copy(macAddress = trimmedHost, tailscaleHost = trimmedTailscale, port = port)
            } else {
                saved
            }
        }
        saveDevices(nextDevices)
        return true
    }

    private fun saveDevices(devices: List<PairedDevice>) {
        prefs.edit()
            .putString(KEY_PAIRED_DEVICES, gson.toJson(devices))
            .apply()
    }

    private companion object {
        const val PREFS_NAME = "beamlink_prefs"
        const val KEY_PAIRED_DEVICES = "paired_devices"

        /** Every change rewrites the whole list, and several Macs answer at once: one change at a time, in the whole app. */
        val LOCK = Any()
    }
}

/*
 * 같은 Mac 판정
 *
 * 변경 전 정책 - 지문이 같거나 **주소가 같으면** 같은 Mac 으로 보고 기록을 합쳤다. 서로 다른 Mac 이 다른 네트워크에서
 *   같은 사설 주소(예: 집과 사무실의 192.168.0.10)를 쓰면, 한 Mac 을 저장할 때 다른 Mac 의 기록(토큰·별칭·Tailscale
 *   주소)을 덮어썼다.
 * 변경 후 정책 - Mac 의 정체는 인증서 지문이다. 둘 다 지문이 있으면 지문만 비교한다. 지문이 빈 옛 기록일 때만 주소로
 *   비교한다.
 * 변경 이유 - 승인·연결 기록 저장이 다른 Mac 의 기록을 지우지 않게.
 * 영향 범위 - saveDevice 의 병합·중복 정리. 지문이 같은 기록끼리는 지금과 같다.
 */
internal fun isSameMac(saved: PairedDevice, device: PairedDevice): Boolean {
    val savedFingerprint: String? = saved.fingerprint
    val newFingerprint: String? = device.fingerprint
    if (!savedFingerprint.isNullOrBlank() && !newFingerprint.isNullOrBlank()) {
        return savedFingerprint.equals(newFingerprint, ignoreCase = true)
    }
    return saved.macAddress.equals(device.macAddress, ignoreCase = true)
}
