package com.getbeamlink.storage

import android.content.Context
import android.content.SharedPreferences
import com.getbeamlink.ui.CustomToolbarKey
import com.getbeamlink.video.DecoderProfile
import com.getbeamlink.video.VideoCodec
import org.json.JSONArray
import org.json.JSONObject

enum class PerformanceMode(
    val label: String,
    val description: String,
    val width: Int,
    val height: Int,
    val fps: Int,
    val targetBitrateBps: Long,
) {
    // Raising these to 4/8/16 made the host stall: bigger frames mean more
    // datagrams per frame, and the send path abandons a whole frame and forces
    // a keyframe when any one of them fails, which escalates instead of
    // recovering. Back to the values this ran stably on until the send path
    // handles that pressure properly.
    FAST(
        label = "Fast",
        description = "720p60 · lowest latency",
        width = 1280,
        height = 720,
        fps = 60,
        targetBitrateBps = 1_000_000L,
    ),
    BALANCED(
        label = "Balanced",
        description = "720p60 · recommended",
        width = 1280,
        height = 720,
        fps = 60,
        targetBitrateBps = 2_000_000L,
    ),
    QUALITY(
        label = "Quality",
        description = "1080p60 · higher bitrate",
        width = 1920,
        height = 1080,
        fps = 60,
        targetBitrateBps = 4_000_000L,
    ),

    /*
     * 커스텀 모드 ("성능모드에 커스텀을 만들어 해상도와 비트레이트를 고를 수 있게")
     *
     * 변경 전 정책 - 성능 모드는 Fast·Balanced·Quality 세 프리셋뿐이었고 해상도·비트레이트가 고정이었다.
     * 변경 후 정책 - Custom 을 고르면 [AppSettings.customResolution]·[AppSettings.customBitrateMbps] 를 쓴다.
     *   여기 값은 자리표시(실제 송출 값은 [AppSettings.videoWidth] 등이 정한다).
     * 변경 이유 - Mac 은 폰이 보낸 VIDEO_CONFIG 값으로 송출하므로, 화질은 폰에서 정해야 한다.
     * 영향 범위 - 화면 연결 VIDEO_CONFIG·START_VIDEO 의 폭·높이·fps·비트레이트와 디코더 프로파일. 와이어 형식은 그대로.
     */
    CUSTOM(
        label = "Custom",
        description = "custom resolution · bitrate",
        width = 1920,
        height = 1080,
        fps = 60,
        targetBitrateBps = 8_000_000L,
    );

    fun toDecoderProfile(codec: VideoCodec): DecoderProfile = DecoderProfile(
        width = width,
        height = height,
        fps = fps,
        codec = codec,
    )
}

/** 커스텀 성능 모드의 해상도. */
enum class CustomResolution(val label: String, val width: Int, val height: Int) {
    P720("720p", 1280, 720),
    P1080("1080p", 1920, 1080),
    P1440("1440p", 2560, 1440),
}

const val CUSTOM_BITRATE_MIN_MBPS = 1
const val CUSTOM_BITRATE_MAX_MBPS = 20
const val CUSTOM_BITRATE_DEFAULT_MBPS = 8

/** 커스텀 성능 모드에서 고를 수 있는 프레임 수. 120 은 120Hz 화면과 디코더가 될 때만 고를 수 있다. */
val CUSTOM_FPS_CHOICES = listOf(60, 120)
const val CUSTOM_FPS_DEFAULT = 60

/** 저장값을 고를 수 있는 프레임 수로 맞춘다(모르는 값이면 60). */
fun normalizeCustomFps(fps: Int): Int = if (fps in CUSTOM_FPS_CHOICES) fps else CUSTOM_FPS_DEFAULT

/** 사용자가 앱에서 고른 언어. SYSTEM이면 기기 시스템 언어를 따른다. */
enum class AppLanguage(val localeTag: String?) {
    SYSTEM(null),
    KOREAN("ko"),
    ENGLISH("en"),
}

data class AppSettings(
    val performanceMode: PerformanceMode = PerformanceMode.FAST,
    val latencyOverlayEnabled: Boolean = true,
    /** Opt-in: the host only captures and sends audio when this is on. */
    val audioEnabled: Boolean = false,
    /** Opt-in: the host works on virtual displays and blacks out its own
     * monitors, so nobody standing at the Mac sees the remote session. */
    val privacyModeEnabled: Boolean = false,
    /** 가상 화면을 이 폰 화면 크기에 맞춘다(화면 가리기 가상 화면의 확장, 가리기와 따로 켠다). */
    val fitDisplayEnabled: Boolean = false,
    /** Whether the host should lock its screen when this client ends the
     * session on purpose. Sent with the DISCONNECT control message. */
    val lockHostOnDisconnect: Boolean = true,
    val turnOffDisplayOnDisconnect: Boolean = true,
    /** Off by default: every connection starts on the host's primary monitor.
     * When on, the client instead reopens on whichever monitor was selected
     * last time. */
    val rememberLastMonitor: Boolean = false,
    val preferredCodec: VideoCodec = VideoCodec.AVC,
    val onboardingComplete: Boolean = false,
    val performanceOverlayItems: Set<String> = DEFAULT_PERFORMANCE_ITEMS,
    val pointerSize: Float = 1f,
    /** Last directory shown in the file explorer, to reopen there next time. */
    val lastVisitedDir: String? = null,
    /** 앱에서 직접 고른 언어. SYSTEM이면 기기 시스템 언어를 따른다. */
    val language: AppLanguage = AppLanguage.SYSTEM,
    /**
     * 화면연결 하단 툴바의 사용자 정의 키(WON-221). id는 `custom.<uuid>` 규약.
     * 정의는 여기에, 행 배치는 [screenToolbarRows]가 id 순서로 소유한다.
     */
    val screenToolbarCustomKeys: List<CustomToolbarKey> = emptyList(),
    /**
     * 화면연결 툴바 행 배치(행 × 캡 id). null이면 카탈로그 page 배치가 기본.
     * 기본 캡이 이 배열에 없어도 화면에서는 항상 보인다 — 병합은
     * [com.getbeamlink.ui.toolbarLayoutRows]가 하고, 기본 캡은 삭제·제외 불가다.
     */
    val screenToolbarRows: List<List<String>>? = null,
    /** 터미널 하단 키 바의 사용자 정의 키(`custom.<uuid>`). 위와 같은 규칙. */
    val terminalToolbarCustomKeys: List<CustomToolbarKey> = emptyList(),
    /** 터미널 키 바 행 배치. null이면 `ToolbarSlots` 배치가 기본. */
    val terminalToolbarRows: List<List<String>>? = null,
    /** 터미널 글자 크기(sp). 세션 화면에서 핀치로 바꾸고 모든 세션이 공유한다. */
    val terminalFontSizeSp: Int = TERMINAL_FONT_SIZE_DEFAULT_SP,
    /** 커스텀 성능 모드의 해상도. */
    val customResolution: CustomResolution = CustomResolution.P1080,
    /** 커스텀 성능 모드의 비트레이트(Mbps, [CUSTOM_BITRATE_MIN_MBPS]~[CUSTOM_BITRATE_MAX_MBPS]). */
    val customBitrateMbps: Int = CUSTOM_BITRATE_DEFAULT_MBPS,
    /** 커스텀 성능 모드의 프레임 수([CUSTOM_FPS_CHOICES]). */
    val customFps: Int = CUSTOM_FPS_DEFAULT,
) {
    private val custom: Boolean get() = performanceMode == PerformanceMode.CUSTOM

    /** 화면 연결에서 Mac 에 요청하는 실제 값(커스텀이면 고른 해상도·비트레이트·프레임). */
    val videoWidth: Int get() = if (custom) customResolution.width else performanceMode.width
    val videoHeight: Int get() = if (custom) customResolution.height else performanceMode.height

    /*
     * 커스텀 모드 프레임 수
     *
     * 변경 전 정책 - 모든 성능 모드가 60fps 였다(커스텀도 해상도·비트레이트만 골랐다).
     * 변경 후 정책 - 커스텀 모드에서 60 또는 120 을 고른다. 프리셋은 그대로 60.
     * 변경 이유 - 120Hz 화면 폰에서 더 부드럽게 보이게(사용자 요청 2026-12-14). 비트레이트는 사용자가 정한 값 그대로다.
     * 영향 범위 - 커스텀 모드 화면 연결의 VIDEO_CONFIG·START_VIDEO `default_fps` 와 디코더 프로파일. 와이어 형식은 그대로.
     */
    val videoFps: Int get() = if (custom) normalizeCustomFps(customFps) else performanceMode.fps
    val videoBitrateBps: Long
        get() = if (custom) {
            customBitrateMbps.coerceIn(CUSTOM_BITRATE_MIN_MBPS, CUSTOM_BITRATE_MAX_MBPS) * 1_000_000L
        } else {
            performanceMode.targetBitrateBps
        }

    /** 표시용 모드 이름(커스텀이면 해상도·비트레이트까지). */
    val performanceLabel: String
        get() = if (custom) {
            "Custom ${customResolution.label} ${customBitrateMbps}Mbps" +
                if (videoFps != CUSTOM_FPS_DEFAULT) " ${videoFps}fps" else ""
        } else {
            performanceMode.label
        }

    fun decoderProfile(codec: VideoCodec): DecoderProfile =
        DecoderProfile(width = videoWidth, height = videoHeight, fps = videoFps, codec = codec)

    val decoderProfile: DecoderProfile get() = decoderProfile(preferredCodec)
}

const val TERMINAL_FONT_SIZE_DEFAULT_SP = 13
const val TERMINAL_FONT_SIZE_MIN_SP = 8
const val TERMINAL_FONT_SIZE_MAX_SP = 24

val DEFAULT_PERFORMANCE_ITEMS = setOf(
    "fps", "bitrate", "ping", "jitter", "loss", "dropped", "resolution", "codec"
)

val ALL_PERFORMANCE_ITEMS = listOf(
    PerformanceItem("fps", "FPS", "Current frame rate (frames per second)"),
    PerformanceItem("bitrate", "Bitrate", "Network bandwidth usage (Mbps)"),
    PerformanceItem("ping", "Ping", "Round-trip time to host (ms)"),
    PerformanceItem("jitter", "Jitter", "Network latency variation (ms)"),
    PerformanceItem("loss", "Loss", "Packet loss percentage (%)"),
    PerformanceItem("dropped", "Dropped", "Frames dropped due to decode/buffer issues"),
    PerformanceItem("decode", "Decode", "Frame decode latency (ms)"),
    PerformanceItem("render", "Render", "Frame render latency (ms)"),
    PerformanceItem("resolution", "Resolution", "Video resolution"),
    PerformanceItem("codec", "Codec", "Video codec (H.264/HEVC)"),
)

data class PerformanceItem(
    val key: String,
    val label: String,
    val description: String,
)

class AppSettingsStorage(context: Context) {
    private val prefs: SharedPreferences = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    /** Only the app language, for text shown without the settings screen's state (AppText). */
    fun language(): AppLanguage = enumValue(KEY_LANGUAGE, AppLanguage.SYSTEM)

    fun getSettings(): AppSettings = AppSettings(
        performanceMode = enumValue(KEY_PERFORMANCE_MODE, PerformanceMode.FAST),
        latencyOverlayEnabled = prefs.getBoolean(KEY_LATENCY_OVERLAY, true),
        audioEnabled = prefs.getBoolean(KEY_AUDIO_ENABLED, false),
        privacyModeEnabled = prefs.getBoolean(KEY_PRIVACY_MODE_ENABLED, false),
        fitDisplayEnabled = prefs.getBoolean(KEY_FIT_DISPLAY_ENABLED, false),
        lockHostOnDisconnect = prefs.getBoolean(KEY_LOCK_HOST_ON_DISCONNECT, true),
        turnOffDisplayOnDisconnect = prefs.getBoolean(KEY_TURN_OFF_DISPLAY_ON_DISCONNECT, true),
        rememberLastMonitor = prefs.getBoolean(KEY_REMEMBER_LAST_MONITOR, false),
        preferredCodec = enumValue(KEY_PREFERRED_CODEC, VideoCodec.AVC),
        onboardingComplete = prefs.getBoolean(KEY_ONBOARDING_COMPLETE, false),
        performanceOverlayItems = prefs.getStringSet(KEY_PERFORMANCE_ITEMS, null) ?: DEFAULT_PERFORMANCE_ITEMS,
        pointerSize = prefs.getFloat(KEY_POINTER_SIZE, 1f),
        lastVisitedDir = prefs.getString(KEY_LAST_VISITED_DIR, null),
        language = language(),
        screenToolbarCustomKeys = decodeCustomKeys(prefs.getString(KEY_SCREEN_TOOLBAR_CUSTOM_KEYS, null)),
        screenToolbarRows = decodeToolbarRows(prefs.getString(KEY_SCREEN_TOOLBAR_ROWS, null)),
        terminalToolbarCustomKeys = decodeCustomKeys(prefs.getString(KEY_TERMINAL_TOOLBAR_CUSTOM_KEYS, null)),
        terminalToolbarRows = decodeToolbarRows(prefs.getString(KEY_TERMINAL_TOOLBAR_ROWS, null)),
        terminalFontSizeSp = prefs.getInt(KEY_TERMINAL_FONT_SIZE_SP, TERMINAL_FONT_SIZE_DEFAULT_SP)
            .coerceIn(TERMINAL_FONT_SIZE_MIN_SP, TERMINAL_FONT_SIZE_MAX_SP),
        customResolution = enumValue(KEY_CUSTOM_RESOLUTION, CustomResolution.P1080),
        customBitrateMbps = prefs.getInt(KEY_CUSTOM_BITRATE_MBPS, CUSTOM_BITRATE_DEFAULT_MBPS)
            .coerceIn(CUSTOM_BITRATE_MIN_MBPS, CUSTOM_BITRATE_MAX_MBPS),
        customFps = normalizeCustomFps(prefs.getInt(KEY_CUSTOM_FPS, CUSTOM_FPS_DEFAULT)),
    )

    fun saveSettings(settings: AppSettings) {
        prefs.edit()
            .putString(KEY_PERFORMANCE_MODE, settings.performanceMode.name)
            .putBoolean(KEY_LATENCY_OVERLAY, settings.latencyOverlayEnabled)
            .putBoolean(KEY_AUDIO_ENABLED, settings.audioEnabled)
            .putBoolean(KEY_PRIVACY_MODE_ENABLED, settings.privacyModeEnabled)
            .putBoolean(KEY_FIT_DISPLAY_ENABLED, settings.fitDisplayEnabled)
            .putBoolean(KEY_LOCK_HOST_ON_DISCONNECT, settings.lockHostOnDisconnect)
            .putBoolean(KEY_TURN_OFF_DISPLAY_ON_DISCONNECT, settings.turnOffDisplayOnDisconnect)
            .putBoolean(KEY_REMEMBER_LAST_MONITOR, settings.rememberLastMonitor)
            .putString(KEY_PREFERRED_CODEC, settings.preferredCodec.name)
            .putBoolean(KEY_ONBOARDING_COMPLETE, settings.onboardingComplete)
            .putStringSet(KEY_PERFORMANCE_ITEMS, settings.performanceOverlayItems)
            .putFloat(KEY_POINTER_SIZE, settings.pointerSize)
            .putString(KEY_LAST_VISITED_DIR, settings.lastVisitedDir)
            .putString(KEY_LANGUAGE, settings.language.name)
            .putString(KEY_SCREEN_TOOLBAR_CUSTOM_KEYS, encodeCustomKeys(settings.screenToolbarCustomKeys))
            .putString(KEY_SCREEN_TOOLBAR_ROWS, encodeToolbarRows(settings.screenToolbarRows))
            .putString(KEY_TERMINAL_TOOLBAR_CUSTOM_KEYS, encodeCustomKeys(settings.terminalToolbarCustomKeys))
            .putString(KEY_TERMINAL_TOOLBAR_ROWS, encodeToolbarRows(settings.terminalToolbarRows))
            .putInt(KEY_TERMINAL_FONT_SIZE_SP, settings.terminalFontSizeSp)
            .putString(KEY_CUSTOM_RESOLUTION, settings.customResolution.name)
            .putInt(KEY_CUSTOM_BITRATE_MBPS, settings.customBitrateMbps)
            .putInt(KEY_CUSTOM_FPS, normalizeCustomFps(settings.customFps))
            .apply()
    }

    private inline fun <reified T : Enum<T>> enumValue(key: String, fallback: T): T {
        val stored = prefs.getString(key, null) ?: return fallback
        return runCatching { enumValueOf<T>(stored) }.getOrDefault(fallback)
    }

    /** 행 배치 ↔ JSON(`[["a","b"],["c"]]`). 깨진 저장값은 null(카탈로그 기본 배치)로 복귀. */
    private fun encodeToolbarRows(rows: List<List<String>>?): String? {
        if (rows == null) return null
        return JSONArray().apply {
            rows.forEach { row -> put(JSONArray().apply { row.forEach { put(it) } }) }
        }.toString()
    }

    private fun decodeToolbarRows(json: String?): List<List<String>>? {
        if (json == null) return null
        // 저장 시점의 행 수 상한(5)을 넘는 옛 저장값도 그대로 둔다 — 병합 단계가 정리한다.
        return runCatching {
            val array = JSONArray(json)
            List(array.length()) { row ->
                val cells = array.getJSONArray(row)
                List(cells.length()) { cells.getString(it) }
            }
        }.getOrNull()
    }

    /**
     * 커스텀 키 ↔ JSON(`[{"id":"custom.…","ch":"+","mods":3}]`). 특수키는
     * `"sp":"f5"` 필드로 저장하고 ch와 정확히 하나만 있다. 깨진 값은 조용히 버린다.
     */
    private fun encodeCustomKeys(keys: List<CustomToolbarKey>): String =
        JSONArray().apply {
            keys.forEach { key ->
                put(JSONObject().apply {
                    put("id", key.id)
                    key.char?.let { put("ch", it) }
                    key.special?.let { put("sp", it.id) }
                    put("mods", key.modifiers)
                })
            }
        }.toString()

    private fun decodeCustomKeys(json: String?): List<CustomToolbarKey> {
        if (json == null) return emptyList()
        return runCatching {
            val array = JSONArray(json)
            List(array.length()) { index ->
                val item = array.getJSONObject(index)
                val special = item.optString("sp", "").takeIf { it.isNotEmpty() }
                    ?.let { com.getbeamlink.ui.SpecialKey.byId(it) }
                val char = item.optString("ch", "").takeIf { it.isNotEmpty() }
                if (special != null) {
                    CustomToolbarKey.ofSpecial(item.getString("id"), special, item.optInt("mods", 0))
                } else if (char != null) {
                    CustomToolbarKey.ofChar(item.getString("id"), char, item.optInt("mods", 0))
                } else {
                    null
                }
            }.filterNotNull()
        }.getOrDefault(emptyList())
    }

    /** The agent-notification permission is asked once (first terminal visit). */
    fun notificationPermissionAsked(): Boolean = prefs.getBoolean(KEY_NOTIFICATION_PERMISSION_ASKED, false)

    fun markNotificationPermissionAsked() {
        prefs.edit().putBoolean(KEY_NOTIFICATION_PERMISSION_ASKED, true).apply()
    }

    private companion object {
        const val PREFS_NAME = "beamlink_app_settings"
        const val KEY_NOTIFICATION_PERMISSION_ASKED = "notification_permission_asked"
        const val KEY_PERFORMANCE_MODE = "performance_mode"
        const val KEY_LATENCY_OVERLAY = "latency_overlay"
        const val KEY_AUDIO_ENABLED = "audio_enabled"
        const val KEY_PRIVACY_MODE_ENABLED = "privacy_mode_enabled"
        const val KEY_FIT_DISPLAY_ENABLED = "fit_display_enabled"
        const val KEY_LOCK_HOST_ON_DISCONNECT = "lock_host_on_disconnect"
        const val KEY_TURN_OFF_DISPLAY_ON_DISCONNECT = "turn_off_display_on_disconnect"
        const val KEY_REMEMBER_LAST_MONITOR = "remember_last_monitor"
        const val KEY_PREFERRED_CODEC = "preferred_codec"
        const val KEY_ONBOARDING_COMPLETE = "onboarding_complete"
        const val KEY_PERFORMANCE_ITEMS = "performance_overlay_items"
        const val KEY_POINTER_SIZE = "pointer_size"
        const val KEY_LAST_VISITED_DIR = "last_visited_dir"
        const val KEY_LANGUAGE = "language"
        const val KEY_SCREEN_TOOLBAR_CUSTOM_KEYS = "screen_toolbar_custom_keys"
        const val KEY_SCREEN_TOOLBAR_ROWS = "screen_toolbar_rows"
        const val KEY_TERMINAL_TOOLBAR_CUSTOM_KEYS = "terminal_toolbar_custom_keys"
        const val KEY_TERMINAL_TOOLBAR_ROWS = "terminal_toolbar_rows"
        const val KEY_TERMINAL_FONT_SIZE_SP = "terminal_font_size_sp"
        const val KEY_CUSTOM_RESOLUTION = "custom_resolution"
        const val KEY_CUSTOM_BITRATE_MBPS = "custom_bitrate_mbps"
        const val KEY_CUSTOM_FPS = "custom_fps"
    }
}
