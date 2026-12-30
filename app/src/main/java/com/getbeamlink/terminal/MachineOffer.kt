package com.getbeamlink.terminal

import com.getbeamlink.R
import com.getbeamlink.model.PairedDevice
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject

/**
 * 폰에 등록된 Mac 목록을 지금 연결된 Mac 에 보낸다(`app.call` / `machines.offer`).
 * Mac 은 확인 창을 띄우고, 실제로 원격 머신에 넣을지는 Mac 사용자가 정한다.
 *
 * 변경 전 정책 - 폰의 기기 목록은 폰 안에만 있었고, Mac 워크스페이스에 다른 Mac 을
 *   원격 머신으로 넣으려면 Mac 에서 주소·지문을 직접 입력해야 했다.
 * 변경 후 정책 - 연결된 Mac 에 다른 기기들의 이름·주소·포트·인증서 지문(·Tailscale 주소)만
 *   보낸다. 보내는 대상 Mac 자신은 빼고, authToken 등 비밀은 절대 싣지 않는다.
 * 변경 이유 - 원격 머신 계획 8단계: 폰에 등록된 Mac 들을 Mac 워크스페이스로 가져온다.
 * 영향 범위 - 기기 목록 화면의 '내 머신 목록 보내기'에서만 호출된다. 저장된 기기 데이터와
 *   기존 터미널 요청은 바뀌지 않는다. 키는 문자열로 직접 써서 R8 난독화와 무관하다.
 */
object MachineOffer {
    const val REQUEST_TYPE = "app.call"
    const val METHOD = "machines.offer"
    private const val TIMEOUT_MS = 30_000L

    /** 보낼 기기: 대상 Mac(지문이 같은 항목)은 빼고, 같은 지문은 한 번만. */
    fun machinesFor(devices: List<PairedDevice>, targetFingerprint: String): List<PairedDevice> =
        devices
            .filterNot { it.fingerprint.equals(targetFingerprint, ignoreCase = true) }
            .distinctBy { it.fingerprint.lowercase() }

    fun displayName(device: PairedDevice): String = device.alias?.takeIf { it.isNotBlank() } ?: device.deviceName

    /** `{"method":"machines.offer","params":{"machines":[…]}}` — `type`·`id` 는 [TerminalRepository.request] 가 붙인다. */
    fun buildPayload(devices: List<PairedDevice>, targetFingerprint: String): JSONObject {
        val machines = JSONArray()
        machinesFor(devices, targetFingerprint).forEach { device ->
            val item = JSONObject()
                .put("name", displayName(device))
                .put("host", device.macAddress)
                .put("port", device.port)
                .put("fingerprint", device.fingerprint)
            device.tailscaleHost?.takeIf { it.isNotBlank() }?.let { item.put("tailscaleHost", it) }
            machines.put(item)
        }
        return JSONObject()
            .put("method", METHOD)
            .put("params", JSONObject().put("machines", machines))
    }

    sealed interface Result {
        /** Mac 이 확인 창을 띄웠다. */
        data class Offered(val count: Int) : Result
        /** `app.call` 을 모르는 옛 Mac. */
        data object Unsupported : Result
        data class Failed(val message: String) : Result
    }

    /**
     * 옛 Mac 의 거절 두 가지: `app.call` 을 모르는 런타임은 `INVALID_REQUEST`("unknown command …"),
     * `app.call` 은 있지만 이 method 를 모르는 앱은 `UNKNOWN_METHOD`.
     */
    fun parseResponse(response: JSONObject): Result {
        if (TerminalWire.isOk(response)) {
            return Result.Offered(response.optJSONObject("data")?.optInt("offered", 0) ?: 0)
        }
        val code = TerminalWire.errorCode(response)
        val message = TerminalWire.errorMessage(response)
        val unsupported = code == "UNKNOWN_METHOD" ||
            (code == "INVALID_REQUEST" && message.contains("unknown command", ignoreCase = true))
        return if (unsupported) Result.Unsupported else Result.Failed(message)
    }

    /** 보낸 결과를 사용자에게 보일 한 줄로(기기 목록·터미널 허브 공용). */
    fun describe(context: android.content.Context, result: Result): String = when (result) {
        is Result.Offered -> context.resources.getQuantityString(R.plurals.machines_offer_sent, result.count, result.count)
        Result.Unsupported -> context.getString(R.string.machines_offer_unsupported)
        is Result.Failed -> context.getString(R.string.machines_offer_failed, result.message)
    }

    suspend fun send(repository: TerminalRepository, devices: List<PairedDevice>, targetFingerprint: String): Result {
        val response = try {
            withTimeoutOrNull(TIMEOUT_MS) { repository.request(REQUEST_TYPE, buildPayload(devices, targetFingerprint)) }
                ?: return Result.Failed("timeout")
        } catch (error: IllegalStateException) {
            // 터미널 경로가 붙지 않은 연결("terminal transport not attached").
            return Result.Failed(error.message ?: "not connected")
        }
        return parseResponse(response)
    }
}
