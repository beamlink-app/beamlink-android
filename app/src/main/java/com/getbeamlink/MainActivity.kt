package com.getbeamlink

import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.app.Activity
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.Log
import android.view.HapticFeedbackConstants
import android.view.KeyEvent
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material.icons.filled.NetworkCheck
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.filled.SettingsBrightness
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.CallToAction
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DesktopWindows
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.Power
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.key
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.core.os.LocaleListCompat
import com.getbeamlink.discovery.HostDiscovery
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.window.Popup
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.zIndex
import com.getbeamlink.performance.PerformanceMetrics
import com.getbeamlink.performance.PerformanceMetricsCollector
import com.getbeamlink.model.PairedDevice
import com.getbeamlink.net.WakeOnLan
import com.getbeamlink.audio.AudioCodec
import com.getbeamlink.billing.Sponsor
import com.getbeamlink.billing.rememberSponsorPrice
import com.getbeamlink.audio.AudioConfig
import com.getbeamlink.protocol.ControlMessage
import com.getbeamlink.protocol.ControlMessageType
import com.getbeamlink.protocol.FileEntry
import com.getbeamlink.protocol.FileOperation
import com.getbeamlink.protocol.MonitorInfo
import com.getbeamlink.FileTextDocument
import com.getbeamlink.FileTextViewerScreen
import com.getbeamlink.push.PushPayload
import com.getbeamlink.push.PushRegistration
import com.getbeamlink.push.PushStore
import com.getbeamlink.terminal.AgentPopups
import com.getbeamlink.terminal.MachineOffer
import com.getbeamlink.terminal.MacWebUrls
import com.getbeamlink.terminal.SessionOpenRequest
import com.getbeamlink.terminal.SessionOpenRequests
import com.getbeamlink.terminal.MacLinks
import com.getbeamlink.terminal.ShowMacRequest
import com.getbeamlink.terminal.TerminalHub
import com.getbeamlink.terminal.TerminalRepository
import com.getbeamlink.terminal.TerminalWorkspaceScreen
import com.getbeamlink.ui.AgentPopupHost
import com.getbeamlink.ui.ConnectionStrip
import com.getbeamlink.ui.CustomToolbarKey
import com.getbeamlink.ui.DeviceListScreen
import com.getbeamlink.ui.ManualEntryCard
import com.getbeamlink.ui.MacRequest
import com.getbeamlink.ui.WorkspaceRequest
import com.getbeamlink.ui.workspaceMacs
import com.getbeamlink.ui.currentMacFingerprint
import com.getbeamlink.storage.AppSettings
import com.getbeamlink.storage.AppSettingsStorage
import com.getbeamlink.storage.CUSTOM_FPS_DEFAULT
import com.getbeamlink.storage.DeviceStorage
import com.getbeamlink.transport.ManualEndpoint
import com.getbeamlink.transport.MsQuicClient
import com.getbeamlink.transport.TransportState
import com.getbeamlink.video.DecoderProfile
import com.getbeamlink.video.DisplayRefresh
import com.getbeamlink.video.MediaCodecCapabilities
import com.getbeamlink.video.VideoCodec
import com.getbeamlink.video.VideoLinkMonitor
import com.getbeamlink.video.VideoLinkStage
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.security.MessageDigest
import java.util.Locale
import java.util.UUID
import com.getbeamlink.ui.LiquidItem
import com.getbeamlink.ui.LiquidJogDirection
import com.getbeamlink.ui.LiquidJogPad
import com.getbeamlink.ui.LiquidSlot
import com.getbeamlink.ui.LiquidToolbar
import com.getbeamlink.ui.ScreenToolbarCatalog
import com.getbeamlink.ui.ToolbarCapsule
import com.getbeamlink.ui.customKeyLabel
import com.getbeamlink.ui.liquidGlassPalette
import com.getbeamlink.ui.liquidJogDirection
import com.getbeamlink.ui.liquidLabel
import com.getbeamlink.ui.screenKeyStrokeForChar
import com.getbeamlink.ui.screenKeyStrokeForSpecial
import com.getbeamlink.ui.toolbarLayoutRows
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

class MainActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_TERMINAL_ID = "beamlink.terminal.id"
        const val EXTRA_MAC_FINGERPRINT = "beamlink.mac.fingerprint"
    }

    /** 회전 등으로 화면 크기가 바뀌면 맞춤 가상 화면 요청 크기를 갱신한다(Compose 가 다시 그리기 전에). */
    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        phoneScreenPixels = measureScreenPixels(this)
        phoneScreenOrientation = newConfig.orientation
        super.onConfigurationChanged(newConfig)
    }

    /*
     * 화면 뒤에서 그림 메모리 돌려주기
     *
     * 변경 전 정책 - 앱이 화면 뒤로 가도 터미널 그림의 Bitmap 을 계속 들고 있었다.
     * 변경 후 정책 - 화면이 가려지면(TRIM_MEMORY_UI_HIDDEN 이상) 모든 터미널의 푼 그림을 버린다. 돌아와 다시
     *   그릴 때 받아 둔 원본에서 다시 푼다.
     * 변경 이유 - 보이지 않는 Bitmap 은 기기 전체의 메모리를 줄이고, 스토어의 백그라운드 메모리 기준에도 잡힌다.
     * 영향 범위 - 그림이 있는 터미널을 열어 둔 채 앱을 떠났을 때. 글자 화면과 연결은 그대로다.
     */
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= TRIM_MEMORY_UI_HIDDEN) TerminalHub.repositories().forEach { it.releaseDecodedImages() }
    }

    // The other Macs stay connected only while the app is on screen (MacLinks).
    override fun onStart() {
        super.onStart()
        TerminalHub.links?.onAppShown()
    }

    override fun onStop() {
        TerminalHub.links?.onAppHidden()
        super.onStop()
    }

    // Resumed is "someone is looking": agent alerts stay inside the app from here to onPause (AgentPopups).
    override fun onResume() {
        super.onResume()
        AgentPopups.appInFront = true
    }

    override fun onPause() {
        AgentPopups.appInFront = false
        super.onPause()
    }

    /** The name of the Mac with [fingerprint] when it is not the one this phone is attached to. */
    private fun otherMacName(fingerprint: String?): String? {
        if (fingerprint == null) return null
        val id = PushPayload.fingerprintId(fingerprint)
        if (TerminalHub.repository.state.value.hostFingerprint?.let(PushPayload::fingerprintId) == id) return null
        return DeviceStorage(this).getDevices().firstOrNull { PushPayload.fingerprintId(it.fingerprint) == id }
            ?.let { it.alias ?: it.deviceName }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        phoneScreenPixels = measureScreenPixels(this)
        phoneScreenOrientation = resources.configuration.orientation
        AppText.init(this)
        TerminalHub.init(this)
        // A recreated activity (or a relaunch from Recents) carries the old tap.
        // Without a tap, a fresh start reopens the session the user left (LastTerminalStore).
        if (savedInstanceState == null && !takeSessionOpenRequest(intent)) restoreLastTerminal()
        // A new screen holds no connection (see connectionState in BeamLinkApp), also when the
        // process outlived the previous one: dial again.
        ConnectionGuard.startupReconnectDone.set(false)
        applySavedLanguage()
        enableEdgeToEdge()
        // 하드웨어 볼륨 키가 미디어 재생(AudioTrack) 볼륨을 조절하도록 설정한다.
        // RemoteSurfaceView가 출력하는 오디오는 STREAM_MUSIC에 묶여 있어, 이 설정이
        // 있어야 볼륨 키가 호스트로 전송되지 않고 클라이언트 출력 볼륨을 바꾼다.
        volumeControlStream = AudioManager.STREAM_MUSIC
        // 패널의 최대 주사율 모드를 창에 요청한다. Compose 애니메이션은 디스플레이
        // 주사율을 그대로 따라가는데, 제조사 전력 정책(예: 삼성 '적응형')이 서드파티
        // 앱에는 60Hz만 내주는 경우가 있어 스크롤·전환이 60fps에 묶인다. 지원 모드
        // 중 최대 주사율을 동적으로 고르므로 60Hz 전용 기기에는 영향이 없다.
        @Suppress("DEPRECATION")
        runCatching {
            val bestMode = windowManager.defaultDisplay.supportedModes.maxByOrNull { it.refreshRate }
            if (bestMode != null) {
                window.attributes = window.attributes.apply { preferredDisplayModeId = bestMode.modeId }
            }
        }
        val debugAutoconnectEndpoint = debugAutoconnectEndpoint()
        setContent {
            BeamLinkTheme {
                /*
                 * 변경 전 정책 - 상태바·내비게이션 바 영역(safeDrawing 패딩 바깥)은 항상 앱 창
                 *   배경색이었다.
                 * 변경 후 정책 - 터미널 세션 화면이 떠 있는 동안에는 그 터미널 테마의 배경색을
                 *   깔고, 밝은 테마면 시스템 바 아이콘을 어둡게 바꾼다. 화면을 나가면 원래대로.
                 * 변경 이유 - 터미널 테마가 헤더·푸터까지 화면 전체에 반영돼야 한다.
                 * 영향 범위 - 터미널 세션 화면이 보일 때의 시스템 바 영역 색과 아이콘 밝기만.
                 */
                val lightBars = com.getbeamlink.terminal.TerminalChrome.lightSystemBars
                val rootView = LocalView.current
                DisposableEffect(lightBars) {
                    if (lightBars == null) return@DisposableEffect onDispose {}
                    val controller = androidx.core.view.WindowCompat.getInsetsController(window, rootView)
                    val previousStatus = controller.isAppearanceLightStatusBars
                    val previousNavigation = controller.isAppearanceLightNavigationBars
                    controller.isAppearanceLightStatusBars = lightBars
                    controller.isAppearanceLightNavigationBars = lightBars
                    onDispose {
                        controller.isAppearanceLightStatusBars = previousStatus
                        controller.isAppearanceLightNavigationBars = previousNavigation
                    }
                }
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(com.getbeamlink.terminal.TerminalChrome.backdrop ?: Color.Transparent)
                        .windowInsetsPadding(WindowInsets.safeDrawing)
                ) {
                    BeamLinkApp(
                        debugAutoconnectEndpoint = debugAutoconnectEndpoint,
                    )
                    AgentPopupHost(
                        // The same route as a tapped system notification.
                        onOpen = { SessionOpenRequests.post(it.terminalId, it.macFingerprint) },
                        otherMacName = { popup -> otherMacName(popup.macFingerprint) },
                        modifier = Modifier.align(Alignment.TopCenter),
                    )
                }
            }
        }
    }

    /*
     * 알림 탭 받기
     *
     * 변경 전 정책 - 세션 id를 onCreate에서만 읽어 BeamLinkApp에 상수로 넘겼다. 앱이 떠
     *   있을 때 누른 알림은 받을 곳이 없었고, 그 상수는 소비되지 않아 허브에서 나갔다
     *   들어오면 옛 세션이 다시 열렸다.
     * 변경 후 정책 - 처음 실행(onCreate)과 떠 있는 화면(onNewIntent) 모두 탭을
     *   SessionOpenRequests에 한 번만 올리고 intent에서 지운다. 연결과 세션 열기는 그
     *   요청을 처리한 뒤 비운다.
     * 변경 이유 - 알림을 누르면 앱 상태와 관계없이 해당 세션까지 열려야 한다.
     * 영향 범위 - 에이전트 알림 탭. 런처 실행과 디버그 자동 연결 extra는 그대로다.
     */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        takeSessionOpenRequest(intent)
    }

    /** Posts a notification tap carried by [intent]; true when there was one. */
    private fun takeSessionOpenRequest(intent: Intent?): Boolean {
        intent ?: return false
        if (intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) return false
        SessionOpenRequests.post(
            terminalId = intent.getStringExtra(EXTRA_TERMINAL_ID),
            macFingerprint = intent.getStringExtra(EXTRA_MAC_FINGERPRINT),
        ) ?: return false
        intent.removeExtra(EXTRA_TERMINAL_ID)
        intent.removeExtra(EXTRA_MAC_FINGERPRINT)
        return true
    }

    /**
     * Fresh start without a tap: reopen the session the user left, through the
     * notification-tap path (connect to that Mac → workspace → session), quietly.
     * A hub without a session is reopened by the start-up reconnect instead.
     */
    private fun restoreLastTerminal() {
        val last = com.getbeamlink.terminal.LastTerminalStore.load(this) ?: return
        val terminalId = last.terminalId ?: return
        SessionOpenRequests.post(terminalId, last.macFingerprint, silent = true)
    }

    /** 저장된 앱 언어(SYSTEM/KOREAN/ENGLISH)를 AppCompatDelegate에 적용한다. */
    private fun applySavedLanguage() {
        val stored = getSharedPreferences("beamlink_app_settings", MODE_PRIVATE)
            .getString("language", null) ?: return
        val locale = when (stored) {
            "KOREAN" -> Locale.KOREAN
            "ENGLISH" -> Locale.ENGLISH
            else -> return // SYSTEM — 시스템 언어를 따른다
        }
        AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(locale.language))
    }

    private fun debugAutoconnectEndpoint(): DebugAutoconnectEndpoint? {
        if (!BuildConfig.DEBUG) return null
        val extras = intent?.extras ?: return null
        val host = extras.getString(EXTRA_DEBUG_AUTOCONNECT_HOST)?.trim().orEmpty()
        val fingerprint = extras.getString(EXTRA_DEBUG_AUTOCONNECT_FINGERPRINT)?.trim().orEmpty()
        val port = extras.getInt(EXTRA_DEBUG_AUTOCONNECT_PORT, DEFAULT_PORT.toInt())
        if (host.isBlank() || fingerprint.isBlank() || port !in 1..65_535) return null
        val viewportState = if (
            extras.containsKey(EXTRA_DEBUG_VIEWPORT_ZOOM) ||
            extras.containsKey(EXTRA_DEBUG_VIEWPORT_PAN_X) ||
            extras.containsKey(EXTRA_DEBUG_VIEWPORT_PAN_Y) ||
            extras.containsKey(EXTRA_DEBUG_VIEWPORT_POINTER_X) ||
            extras.containsKey(EXTRA_DEBUG_VIEWPORT_POINTER_Y)
        ) {
            DebugViewportState(
                zoom = extras.getFloat(EXTRA_DEBUG_VIEWPORT_ZOOM, 1f),
                panXFraction = extras.getFloat(EXTRA_DEBUG_VIEWPORT_PAN_X, 0f),
                panYFraction = extras.getFloat(EXTRA_DEBUG_VIEWPORT_PAN_Y, 0f),
                pointerXFraction = extras.getFloat(EXTRA_DEBUG_VIEWPORT_POINTER_X, 0.5f),
                pointerYFraction = extras.getFloat(EXTRA_DEBUG_VIEWPORT_POINTER_Y, 0.5f),
            )
        } else {
            null
        }
        return DebugAutoconnectEndpoint(
            host = host,
            port = port,
            fingerprint = fingerprint,
            viewportState = viewportState,
        )
    }
}

data class DebugAutoconnectEndpoint(
    val host: String,
    val port: Int,
    val fingerprint: String,
    val viewportState: DebugViewportState? = null,
)

data class DebugViewportState(
    val zoom: Float,
    val panXFraction: Float,
    val panYFraction: Float,
    val pointerXFraction: Float,
    val pointerYFraction: Float,
)


private val LightColorScheme = lightColorScheme(
    primary = Color(0xFF2563EB),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFDBEAFE),
    onPrimaryContainer = Color(0xFF1E40AF),
    secondary = Color(0xFF6366F1),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE0E7FF),
    onSecondaryContainer = Color(0xFF3730A3),
    background = Color(0xFFF8FAFC),
    onBackground = Color(0xFF0F172A),
    surface = Color.White,
    onSurface = Color(0xFF1E293B),
    surfaceVariant = Color(0xFFF1F5F9),
    onSurfaceVariant = Color(0xFF475569),
    outline = Color(0xFFE2E8F0),
    outlineVariant = Color(0xFFCBD5E1),
    error = Color(0xFFEF4444),
    onError = Color.White,
    errorContainer = Color(0xFFFEE2E2),
    onErrorContainer = Color(0xFF991B1B),
)

private val DarkColorScheme = darkColorScheme(
    primary = Color(0xFF3B82F6),
    onPrimary = Color.White,
    primaryContainer = Color(0xFF1E3A8A),
    onPrimaryContainer = Color(0xFFBFDBFE),
    secondary = Color(0xFF818CF8),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFF312E81),
    onSecondaryContainer = Color(0xFFC7D2FE),
    background = Color(0xFF0F172A),
    onBackground = Color(0xFFF8FAFC),
    surface = Color(0xFF1E293B),
    onSurface = Color(0xFFF1F5F9),
    surfaceVariant = Color(0xFF334155),
    onSurfaceVariant = Color(0xFF94A3B8),
    outline = Color(0xFF475569),
    outlineVariant = Color(0xFF64748B),
    error = Color(0xFFF87171),
    onError = Color(0xFF1E293B),
    errorContainer = Color(0xFF7F1D1D),
    onErrorContainer = Color(0xFFFCA5A5),
)

@Composable
fun BeamLinkTheme(
    darkTheme: Boolean = androidx.compose.foundation.isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme
    MaterialTheme(
        colorScheme = colorScheme,
        content = content
    )
}

/**
 * File-explorer UI state, hoisted to BeamLinkApp so it survives Settings/Diagnostics
 * route changes. If it lived in MainContent's remember, a control handler installed
 * at connect time would capture a stale state after the route swap, and the listing
 * loader would never clear (the "infinite spinner after visiting Settings" bug).
 */
data class FileExplorerUiState(
    val visible: Boolean = false,
    val currentDir: String? = null,
    val history: List<String> = emptyList(),
    val entries: List<FileEntry> = emptyList(),
    val loading: Boolean = false,
    val error: String? = null,
    val pendingRequestId: UUID? = null,
    /** In-flight downloads, newest last; each renders its own progress row. */
    val downloads: List<DownloadProgress> = emptyList(),
    /** Set by transfer callbacks to ask the composition for a fresh listing. */
    val refreshRequested: Boolean = false,
    /** Names selected in the current directory; empty means normal browsing. */
    val selected: Set<String> = emptySet(),
    /** Paths cut or copied, waiting to be pasted somewhere. */
    val clipboard: FileClipboard? = null,
    /** Operation in flight, so the UI can show it is working. */
    val operationPending: Boolean = false,
)

/** Files staged by cut or copy, pasted into whatever directory comes next. */
data class FileClipboard(
    val paths: List<String>,
    val isCut: Boolean,
)

/** In-memory destination for a text preview download. ByteArrayOutputStream.close is
 * a no-op, so MsQuicClient may own and close it like a normal download stream. */
private data class PendingFilePreview(
    val path: String,
    val entry: FileEntry,
    val bytes: ByteArrayOutputStream,
)


/** One in-flight transfer shown in the explorer's progress list. */
data class DownloadProgress(
    val transferId: UUID,
    val name: String,
    val received: Long,
    val total: Long,
    /** Upload rows read "업로드 중" and cancel through the upload path. */
    val isUpload: Boolean = false,
    /** Throughput over the last sample, in bytes per second. */
    val bytesPerSecond: Long = 0,
    private val lastSampleAtMs: Long = 0,
    private val lastSampleBytes: Long = 0,
) {
    /** Folds in a new byte count, deriving speed from the time since the last one. */
    fun withProgress(newBytes: Long, newTotal: Long, nowMs: Long): DownloadProgress {
        val elapsed = nowMs - lastSampleAtMs
        // Sample about once a second: shorter windows make the number jitter.
        if (lastSampleAtMs == 0L || elapsed < 1_000) {
            val seeded = if (lastSampleAtMs == 0L) {
                copy(lastSampleAtMs = nowMs, lastSampleBytes = newBytes)
            } else this
            return seeded.copy(received = newBytes, total = newTotal)
        }
        val speed = ((newBytes - lastSampleBytes) * 1_000L / elapsed).coerceAtLeast(0L)
        return copy(
            received = newBytes,
            total = newTotal,
            bytesPerSecond = speed,
            lastSampleAtMs = nowMs,
            lastSampleBytes = newBytes,
        )
    }
}

/** 등록이 끝난(승인 토큰을 받은) Mac 이 하나라도 있는가. QR 만 찍고 끝내지 않은 기록은 세지 않는다. */
internal fun hasPairedMac(devices: List<PairedDevice>): Boolean = devices.any { it.authToken != null }

@Composable
fun BeamLinkApp(
    debugAutoconnectEndpoint: DebugAutoconnectEndpoint? = null,
) {
    val terminalRepository = remember { TerminalHub.repository }
    // A notification tap waiting to open its session (MainActivity posts it).
    val sessionOpenRequest by SessionOpenRequests.pending.collectAsState()
    // Terminal transport attach/restore state; drive WON-220/218 decision of
    // whether the terminal overlay (vs home/device list) is shown on the
    // TERMINALS route.
    val terminalHubState by terminalRepository.state.collectAsState()
    // One download owner survives route changes and is shared by the global
    // explorer and terminal-rooted Files sheets.
    val fileDownloadCoordinator = remember { SharedFileDownloadCoordinator() }
    /** Terminal Workspace back is an explicit locked disconnect, handled by
     * MainContent where the connection lifecycle owner lives. */
    var terminalDisconnectRequested by remember { mutableStateOf(false) }
    /*
     * 변경 전 정책 - 허브의 "Mac에 연결하는 중…" / 기기 연결 버튼이 background
     * connect를 유발하는 경로만 존재했다.
     * 변경 후 정책 - 허브를 당겨서 새로고침하면 이 flag가 올라가고, connection
     * lifecycle owner인 MainContent가 소비해 마지막 연결 정보를 터미널 전용으로
     * 다시 연결한다(WON-218).
     * 변경 이유 - 끊긴 터미널 화면에서 사용자가 명시적으로 재연결을 시도할 entry
     * 가 필요하다. 단, 안내 화면 없이 목록에서 손동작으로만 동작해야 한다.
     * 영향 범위 - 터미널 허브 pull-to-refresh의 재연결 경로만.
     */
    var terminalReconnectRequested by remember { mutableStateOf(false) }
    // 경로 구분 (지적 반영):
    //  - 화면연결 상태에서 터미널 진입: 비디오 세션이 살아있음. 터미널 진입 시
    //    STOP_VIDEO, 나가면 START 재개 — 기존 동작 유지.
    //  - 터미널 직접 진입(홈 버튼/허브 목록): 연결 자체를 terminal-only로 한다.
    //    connectToEndpoint가 VIDEO_CONFIG/START_VIDEO를 아예 보내지 않고,
    //    CONNECTED 상태에서도 화면제어 대신 터미널 랜딩 카드를 보여준다.
    /*
     * 다시 만들어진 화면의 연결 방식
     *
     * 변경 전 정책 - 화면이 다시 만들어지면(글씨 크기·다크 모드·언어 변경) 터미널 전용이라는 표시를 잃었다. 그때 재연결
     *   중이면 화면 연결로 보고, 영상이 없는 Mac 화면이 워크스페이스를 덮었다.
     * 변경 후 정책 - 표시를 저장해 둔다. 다시 만들어져도 터미널로 쓰던 연결은 터미널로 남는다.
     * 변경 이유 - 워크스페이스를 쓰는 중에 열지 않은 Mac 화면이 나오면 안 된다.
     * 영향 범위 - 화면이 다시 만들어진 직후. 연결 상태는 그대로 처음부터 시작하고, 새 연결은 늘 자기 방식을 다시 정한다.
     */
    var terminalOnlySession by rememberSaveable { mutableStateOf(false) }
    var showSplash by remember { mutableStateOf(true) }
    /*
     * 앱 복원 뒤 연결 상태
     *
     * 변경 전 정책 - 연결 상태·오류·승인 대기를 rememberSaveable 로 저장했다. 앱이 오래 백그라운드에 있다
     *   프로세스가 정리되면 client 는 null 인데 상태만 CONNECTED 로 돌아왔다. 워크스페이스는 바로 떴지만
     *   시작 자동 재연결(IDLE 일 때만)과 복귀 복구(client 가 있을 때만)가 모두 건너뛰어, 당겨서 새로고침을
     *   해야 연결되고 프로젝트가 보였다.
     * 변경 후 정책 - 연결에 딸린 상태는 client 와 같은 수명(remember)으로 둔다. 다시 만들어진 화면은 IDLE 에서
     *   시작하고, 시작 자동 재연결이 마지막 Mac 에 다시 붙인다(onCreate 가 그 가드를 푼다).
     * 변경 이유 - 없는 연결을 연결됨으로 보고 아무도 다시 걸지 않는 상태를 없앤다.
     * 영향 범위 - 프로세스 정리·Activity 재생성 뒤의 첫 상태만. 마지막 연결 주소와 화면 경로는 그대로 저장한다.
     */
    var connectionState by remember { mutableStateOf(ConnectionState.IDLE) }
    var connectionError by remember { mutableStateOf<String?>(null) }
    // 페어링 승인 대기 중(맥의 Approve 알럿이 열려 있는 상태) — 연결 중 화면의
    // 안내 문구로 쓴다. 승인이 끝나기 전에 기기가 등록된 것처럼 보이지 않게
    // 하기 위한 상태 표시의 일부다.
    var awaitingPairingApproval by remember { mutableStateOf(false) }
    var client by remember { mutableStateOf<MsQuicClient?>(null) }
    var inputSessionId by remember { mutableStateOf<UUID?>(null) }
    var showQRScanner by rememberSaveable { mutableStateOf(false) }
    var pendingQRPayload by remember { mutableStateOf<QRPayload?>(null) }
    var showDeviceList by rememberSaveable { mutableStateOf(false) }
    /** 워크스페이스 상단 막대의 기기 단추로 여는 기기 변경 시트. */
    var showDeviceSwitcher by remember { mutableStateOf(false) }
    /** 얇은 연결 줄에서 누른 것. 연결을 맡은 MainContent 가 처리하고 비운다. */
    var workspaceRequest by remember { mutableStateOf<MacRequest?>(null) }
    /** 기기 변경에서 고른 Mac. 워크스페이스가 그 섹션으로 가고 비운다. */
    var showMac by remember { mutableStateOf<ShowMacRequest?>(null) }
    /** 화면 연결 중에 워크스페이스를 열어 Mac 화면을 덮어 둔 상태. 뒤로 가면 Mac 화면으로 돌아간다. */
    var terminalOverScreen by remember { mutableStateOf(false) }
    var selectedConnectionHost by rememberSaveable { mutableStateOf<String?>(null) }
    var lastConnectedHost by rememberSaveable { mutableStateOf("") }
    var lastConnectedPort by rememberSaveable { mutableStateOf(0) }
    var lastConnectedFingerprint by rememberSaveable { mutableStateOf("") }
    var lastBackPressedAt by remember { mutableStateOf(0L) }
    var clusterDragX by rememberSaveable { mutableStateOf(0f) }
    var clusterDragY by rememberSaveable { mutableStateOf(0f) }
    var viewportZoomScale by rememberSaveable { mutableStateOf(1f) }
    var viewportPanX by rememberSaveable { mutableStateOf(0f) }
    var viewportPanY by rememberSaveable { mutableStateOf(0f) }
    var viewportInitialized by rememberSaveable { mutableStateOf(false) }
    // remember (not rememberSaveable): RemoteMonitorInfo is not Parcelable, and
    // a SAF picker stop triggers onSaveInstanceState, which crashed serializing
    // this list. Monitors are re-sent on HELLO, so recreate loss is harmless.
    var remoteMonitors by remember { mutableStateOf<List<RemoteMonitorInfo>>(emptyList()) }
    var selectedMonitorId by rememberSaveable { mutableStateOf<String?>(null) }
    var fileExplorerState by remember { mutableStateOf(FileExplorerUiState()) }
    val context = LocalContext.current
    val deviceStorage = remember { DeviceStorage(context) }
    val settingsStorage = remember { AppSettingsStorage(context) }
    var devices by remember { mutableStateOf(deviceStorage.getDevices()) }
    /*
     * 앱의 첫 화면
     *
     * 변경 전 정책 - 항상 기기 화면(MAIN)에서 시작했다. 워크스페이스를 보다 나간 경우에만 자동 재연결이
     *   워크스페이스로 넘겨 줬다.
     * 변경 후 정책 - 등록이 끝난 Mac(승인 토큰 있음)이 있으면 워크스페이스에서 시작한다. 없으면 기기 화면이다.
     * 변경 이유 - 가장 많이 쓰는 화면이 터미널 워크스페이스라, 앱을 열면 바로 보여야 한다.
     * 영향 범위 - 저장 상태 없이 새로 열 때의 첫 화면. 디버그 자동 연결(화면 연결 시험용)은 기기 화면에서 시작한다.
     */
    val hasPairedMac = hasPairedMac(devices)
    var currentRoute by rememberSaveable {
        mutableStateOf(if (hasPairedMac && debugAutoconnectEndpoint == null) AppRoute.TERMINALS.name else AppRoute.MAIN.name)
    }
    /*
     * 설정·진단에서 돌아갈 화면
     *
     * 변경 전 정책 - 설정과 진단은 기기 화면에서만 열려, 뒤로 가면 늘 기기 화면으로 갔다.
     * 변경 후 정책 - 연 화면을 기억했다가 그리로 돌아간다(워크스페이스 → 설정 → 진단도 거꾸로 하나씩).
     * 변경 이유 - 워크스페이스에서 바로 설정을 열고, 진단은 설정 안에서 열린다.
     * 영향 범위 - 설정·진단·오픈소스 화면의 뒤로 가기와 시스템 뒤로 가기.
     */
    var settingsFrom by rememberSaveable { mutableStateOf(AppRoute.MAIN.name) }
    var diagnosticsFrom by rememberSaveable { mutableStateOf(AppRoute.MAIN.name) }

    fun openSettings() {
        // A second tap during the slide must not make settings its own way back.
        if (currentRoute == AppRoute.SETTINGS.name) return
        settingsFrom = currentRoute
        currentRoute = AppRoute.SETTINGS.name
    }

    fun openDiagnostics() {
        if (currentRoute == AppRoute.DIAGNOSTICS.name) return
        diagnosticsFrom = currentRoute
        currentRoute = AppRoute.DIAGNOSTICS.name
    }

    fun goBack() {
        currentRoute = when (currentRoute) {
            AppRoute.OPEN_SOURCE.name, AppRoute.SCREEN_SETTINGS.name, AppRoute.TERMINAL_TOOLBAR.name -> AppRoute.SETTINGS.name
            AppRoute.DIAGNOSTICS.name -> diagnosticsFrom
            AppRoute.SETTINGS.name -> settingsFrom
            else -> AppRoute.MAIN.name
        }
    }
    var appSettings by remember { mutableStateOf(settingsStorage.getSettings()) }
    val hevcSupported = remember(appSettings.performanceMode, appSettings.customResolution, appSettings.customFps) {
        MediaCodecCapabilities.isDecoderSupported(appSettings.decoderProfile(VideoCodec.HEVC))
    }
    val highRefreshDisplay = remember {
        DisplayRefresh.supportsHighRefresh(DisplayRefresh.maxRefreshRate(context))
    }

    /** 커스텀 해상도·코덱에서 120fps 를 그대로 보여 줄 수 있는가(120Hz 화면 + 디코더). */
    fun fps120Supported(settings: AppSettings): Boolean =
        highRefreshDisplay && MediaCodecCapabilities.isDecoderSupported(
            settings.preferredCodec,
            settings.customResolution.width,
            settings.customResolution.height,
            DisplayRefresh.HIGH_REFRESH_FPS,
        )
    val fps120Supported = remember(appSettings.customResolution, appSettings.preferredCodec) {
        fps120Supported(appSettings)
    }

    fun saveSettings(next: AppSettings) {
        val codecChecked = if (next.preferredCodec == VideoCodec.HEVC && !MediaCodecCapabilities.isDecoderSupported(next.decoderProfile)) {
            next.copy(preferredCodec = VideoCodec.AVC)
        } else {
            next
        }
        // 해상도·코덱을 바꿔 120fps 를 못 내게 되면 60 으로 돌린다.
        val normalized = if (codecChecked.customFps > 60 && !fps120Supported(codecChecked)) {
            codecChecked.copy(customFps = CUSTOM_FPS_DEFAULT)
        } else {
            codecChecked
        }
        settingsStorage.saveSettings(normalized)
        appSettings = normalized
    }

    // Apps targeting SDK 37 lose implicit local network access, so every LAN
    // socket fails with EPERM until this is granted. Ask once at startup
    // rather than letting the first connection attempt surface it as a
    // generic connect failure.
    val localNetworkPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (!granted) {
            Log.w(
                "BeamLinkClient",
                "Local network permission denied; connections to a Mac on the LAN will be blocked",
            )
        }
    }
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= LOCAL_NETWORK_PERMISSION_SDK &&
            ContextCompat.checkSelfPermission(context, ACCESS_LOCAL_NETWORK_PERMISSION) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            localNetworkPermissionLauncher.launch(ACCESS_LOCAL_NETWORK_PERMISSION)
        }
    }

    fun refreshDevices() {
        devices = deviceStorage.getDevices()
    }

    // 연결된 Mac 이 웹 접속 주소를 새로 알리면(MacWebUrls) 기기 목록을 다시 읽는다.
    val webUrlChanges by MacWebUrls.changes.collectAsState()
    LaunchedEffect(webUrlChanges) {
        if (webUrlChanges > 0) refreshDevices()
    }

    /*
     * 에이전트 알림 권한
     *
     * 변경 전 정책 - POST_NOTIFICATIONS를 Manifest에만 선언하고 요청하지 않았다. Android 13+
     *   에서는 사용자가 설정에서 직접 켜지 않는 한 에이전트 알림이 하나도 뜨지 않았다.
     * 변경 후 정책 - 터미널 워크스페이스에 처음 들어갈 때 한 번 묻는다. 거절하면 설정에서
     *   켜는 방법을 알려 주고, 다시 묻지 않는다.
     * 변경 이유 - 알림이 기능하려면 권한이 먼저다. 앱 시작이 아니라 알림이 의미 있는
     *   순간에 물어야 허용률이 높고 덜 성가시다.
     * 영향 범위 - Android 13 이상, 아직 권한이 없는 설치에서 첫 터미널 진입 1회.
     *
     * 권한 허용 직후 푸시 등록
     *
     * 변경 전 정책 - 푸시 등록은 Mac 연결(attach)과 FCM 토큰 갱신 때만 했다. 첫 터미널 진입은
     *   연결 뒤라, 그 연결의 등록은 권한이 없어 "보내지 마"(push.unregister)로 끝났고, 여기서
     *   허용해도 다음 연결까지 앱이 꺼진 동안의 푸시가 오지 않았다.
     * 변경 후 정책 - 허용하면 지금 붙어 있는 Mac에 바로 등록한다(Muxy 앱처럼 권한 결과를 기다려
     *   등록). 연결이 없으면 다음 연결 때 등록된다.
     * 변경 이유 - 설치 후 첫 세션에서 허용하고 앱을 나가면 알림이 오지 않던 구멍.
     * 영향 범위 - 권한 대화상자에서 허용한 순간 1회. 시스템 설정에서 나중에 켠 경우는 다음 연결 때.
     *
     * 묻는 시점
     *
     * 변경 전 정책 - 워크스페이스 화면으로 가는 순간 물었다.
     * 변경 후 정책 - 워크스페이스에서 Mac 에 실제로 붙은 뒤에 묻는다.
     * 변경 이유 - 워크스페이스가 첫 화면이 되어, 그대로 두면 앱을 켜자마자 묻고 로컬 네트워크 권한 요청과 겹친다.
     * 영향 범위 - 아직 묻지 않은 설치에서 묻는 시점만. 한 번만 묻는 규칙은 그대로다.
     */
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) TerminalHub.repositories().forEach { PushRegistration.registerAttached(context, it) }
        else Toast.makeText(context, R.string.notification_permission_off, Toast.LENGTH_LONG).show()
    }
    LaunchedEffect(Unit) { Sponsor.get(context).finishAtStart() }
    // A Mac was registered, removed or moved.
    LaunchedEffect(devices) { TerminalHub.links?.sync() }
    // Derived: the hub state changes often, this only when the link comes or goes.
    val workspaceAttached by remember { androidx.compose.runtime.derivedStateOf { terminalHubState.attached } }
    LaunchedEffect(currentRoute, workspaceAttached) {
        if (currentRoute == AppRoute.TERMINALS.name &&
            workspaceAttached &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, android.Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED &&
            !settingsStorage.notificationPermissionAsked()
        ) {
            settingsStorage.markNotificationPermissionAsked()
            notificationPermissionLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    // A tap is handled where the connection lives (MainContent on MAIN or
    // TERMINALS): leave any other page for it.
    /*
     * 누른 알림을 기다리는 시간
     *
     * 변경 전 정책 - 그 Mac 에 이미 연결을 걸고 있을 때 누른 알림은 연결이 끝내 안 돼도 남았다. 한참 뒤에 연결되면 다른
     *   일을 하던 중에 그 세션이 열렸고, 그사이 화면이 다시 만들어지면(글씨 크기·다크 모드·언어 변경) 설정을 보다가도
     *   워크스페이스로 옮겨졌다.
     * 변경 후 정책 - 누르고 [OTHER_MAC_WAIT_MS] 안에 그 Mac 에 붙지 못하면 알리고 요청을 버린다. 워크스페이스로 가는 것은
     *   요청마다 한 번이다.
     * 변경 이유 - 누른 지 오래된 알림이 보던 화면을 바꾸면 안 된다.
     * 영향 범위 - 알림·앱 안 팝업·알림함에서 연 세션과 앱을 켤 때의 마지막 세션 복원(이때는 안내가 없다). 붙은 뒤의 처리는
     *   그대로다.
     */
    LaunchedEffect(sessionOpenRequest) {
        val request = sessionOpenRequest ?: return@LaunchedEffect
        if (SessionOpenRequests.claimRoute(request)) {
            // These open over the workspace: they must not cover the session that was tapped.
            showDeviceList = false
            showDeviceSwitcher = false
            showQRScanner = false
            currentRoute = if (hasPairedMac) AppRoute.TERMINALS.name else AppRoute.MAIN.name
        }
        delay(SessionOpenRequests.timeLeft(request, OTHER_MAC_WAIT_MS))
        // Connected: the workspace is reading that Mac's list and finishes the request.
        if (TerminalHub.repositories().any { it.state.value.attached && request.isFor(it.state.value.hostFingerprint) }) return@LaunchedEffect
        if (SessionOpenRequests.finish(request) && !request.silent) {
            Toast.makeText(context, R.string.session_open_unreachable, Toast.LENGTH_LONG).show()
        }
    }

    LaunchedEffect(debugAutoconnectEndpoint) {
        if (debugAutoconnectEndpoint == null) return@LaunchedEffect
        showSplash = false
        if (!appSettings.onboardingComplete) {
            saveSettings(appSettings.copy(onboardingComplete = true))
        }
    }

    /** 첫 화면에서 뒤로 가기: 한 번은 안내만 하고, 이어서 한 번 더 누르면 [leave]. */
    fun leaveOnSecondBack(leave: () -> Unit) {
        val now = System.currentTimeMillis()
        if (now - lastBackPressedAt <= BACK_EXIT_INTERVAL_MS) {
            leave()
        } else {
            lastBackPressedAt = now
            Toast.makeText(context, "Press back again to exit", Toast.LENGTH_SHORT).show()
        }
    }

    /** 워크스페이스를 나가 기기 화면으로: 연결을 끊는다(이유는 아래 TERMINALS 의 onBack 주석). */
    fun leaveWorkspace() {
        terminalOnlySession = true
        terminalDisconnectRequested = true
        // Leaving drops a tap that has not opened yet.
        SessionOpenRequests.clear()
        // Left on purpose: forget the open session, the next start opens the workspace list.
        com.getbeamlink.terminal.LastTerminalStore.clear(context)
        currentRoute = AppRoute.MAIN.name
    }

    // Not during the splash: the workspace may be the first route, and back must not swap it for MAIN.
    BackHandler(enabled = currentRoute != AppRoute.MAIN.name && !showSplash) { goBack() }

    BackHandler(enabled = currentRoute == AppRoute.MAIN.name && !showSplash && appSettings.onboardingComplete) {
        leaveOnSecondBack { (context as? Activity)?.finish() }
    }

    /*
     * 기기 화면은 등록한 Mac 이 없을 때만
     *
     * 변경 전 정책 - 화면 연결은 기기 화면이 맡아, 끝나면 등록한 Mac 이 있어도 기기 화면에 남았다.
     * 변경 후 정책 - 등록이 끝난 Mac 이 있고 기기 화면에서 시작한 화면 연결(첫 등록 직후)이 끝났으면 워크스페이스로
     *   옮긴다. 연결이 없으면 마지막 Mac 에 터미널로 다시 붙는다.
     * 변경 이유 - 등록한 Mac 이 있으면 돌아올 곳은 워크스페이스다.
     * 영향 범위 - 등록이 끝난 뒤의 기기 화면. 등록한 Mac 이 없을 때와 디버그 자동 연결은 그대로다.
     */
    LaunchedEffect(currentRoute, hasPairedMac, connectionState, terminalOnlySession) {
        val screenLink = !terminalOnlySession &&
            (connectionState == ConnectionState.CONNECTED || connectionState == ConnectionState.CONNECTING)
        if (currentRoute != AppRoute.MAIN.name || !hasPairedMac || screenLink || debugAutoconnectEndpoint != null) return@LaunchedEffect
        if (connectionState == ConnectionState.IDLE && lastConnectedHost.isNotEmpty() && sessionOpenRequest == null) {
            terminalReconnectRequested = true
        }
        currentRoute = AppRoute.TERMINALS.name
    }

    LaunchedEffect(Unit) {
        // Hold the splash just long enough to cover the first frame and the
        // permission/settings load, not a fixed beat the user waits on.
        delay(600)
        showSplash = false
    }

    LaunchedEffect(connectionState) {
        if (connectionState == ConnectionState.IDLE) {
            remoteMonitors = emptyList()
            selectedMonitorId = null
        }
    }

    @Composable
    fun MainContentLayer(backgroundForTerminal: Boolean = false) {
        MainContent(
            connectionState = connectionState,
            connectionError = connectionError,
            awaitingPairingApproval = awaitingPairingApproval,
            client = client,
            downloadCoordinator = fileDownloadCoordinator,
            inputSessionId = inputSessionId,
            showQRScanner = showQRScanner,
            pendingQRPayload = pendingQRPayload,
            showDeviceList = showDeviceList,
            devices = devices,
            deviceStorage = deviceStorage,
            appSettings = appSettings,
            onStateChange = { connectionState = it },
            onErrorChange = { connectionError = it },
            onAwaitingPairingApprovalChange = { awaitingPairingApproval = it },
            onClientChange = { client = it },
            onSessionIdChange = { inputSessionId = it },
            onShowQRScannerChange = { showQRScanner = it },
            onPendingQRPayloadChange = { pendingQRPayload = it },
            onShowDeviceListChange = { showDeviceList = it },
            onRefreshDevices = { refreshDevices() },
            selectedConnectionHost = selectedConnectionHost,
            onSelectedConnectionHostChange = { selectedConnectionHost = it },
            onAliasChange = { device, alias ->
                deviceStorage.setAlias(device, alias)
                refreshDevices()
            },
            onOpenSettings = { openSettings() },
            onOpenDiagnostics = { openDiagnostics() },
            onOpenTerminalWorkspace = {
                // From a live screen connection the workspace covers it instead of ending it.
                terminalOverScreen = connectionState == ConnectionState.CONNECTED && !terminalOnlySession
                currentRoute = AppRoute.TERMINALS.name
            },
            terminalOverScreen = terminalOverScreen,
            onTerminalOverScreenChange = { terminalOverScreen = it },
            showDeviceSwitcher = showDeviceSwitcher,
            onShowDeviceSwitcherChange = { showDeviceSwitcher = it },
            workspaceRequest = workspaceRequest,
            onWorkspaceRequestHandled = { workspaceRequest = null },
            onShowMac = { showMac = ShowMacRequest(it) },
            onLeaveWorkspace = { leaveWorkspace() },
            sessionOpenRequest = sessionOpenRequest,
            terminalDisconnectRequested = terminalDisconnectRequested,
            onTerminalDisconnectHandled = { terminalDisconnectRequested = false },
            terminalReconnectRequested = terminalReconnectRequested,
            onTerminalReconnectHandled = { terminalReconnectRequested = false },
            terminalOnlySession = terminalOnlySession,
            onTerminalOnlySessionChange = { terminalOnlySession = it },
            clusterDragX = clusterDragX,
            onClusterDragXChange = { clusterDragX = it },
            clusterDragY = clusterDragY,
            onClusterDragYChange = { clusterDragY = it },
            viewportZoomScale = viewportZoomScale,
            onViewportZoomScaleChange = { viewportZoomScale = it },
            viewportPanX = viewportPanX,
            onViewportPanXChange = { viewportPanX = it },
            viewportPanY = viewportPanY,
            onViewportPanYChange = { viewportPanY = it },
            viewportInitialized = viewportInitialized,
            onViewportInitializedChange = { viewportInitialized = it },
            lastConnectedHost = lastConnectedHost,
            lastConnectedPort = lastConnectedPort,
            lastConnectedFingerprint = lastConnectedFingerprint,
            onLastConnectionSaved = { h, p, f ->
                lastConnectedHost = h
                lastConnectedPort = p
                lastConnectedFingerprint = f
            },
            monitors = remoteMonitors,
            selectedMonitorId = selectedMonitorId,
            onMonitorsChange = { remoteMonitors = it },
            onSelectedMonitorIdChange = { selectedMonitorId = it },
            fileExplorerState = fileExplorerState,
            updateFileExplorerState = { f -> fileExplorerState = f(fileExplorerState) },
            debugAutoconnectEndpoint = debugAutoconnectEndpoint,
            backgroundForTerminal = backgroundForTerminal,
        )
    }

    AnimatedContent(
        targetState = showSplash,
        transitionSpec = {
            fadeIn(animationSpec = tween(300)) togetherWith fadeOut(animationSpec = tween(300))
        },
        label = "splash_transition"
    ) { isShowingSplash ->
        if (isShowingSplash) {
            SplashScreenContent()
        } else if (!appSettings.onboardingComplete) {
            OnboardingScreen(onFinish = { saveSettings(appSettings.copy(onboardingComplete = true)) })
        } else {
            // 라우트 전환은 방향 인식 슬라이드로 통일한다(navTransitionSpec).
            // 터미널 워크스페이스(TERMINALS)도 같은 슬라이드로 들어간다 —
            // TerminalView는 일반 View라 이동 합성이 부담이 아니고, 라이브
            // 비디오 계층은 이 라우트 안에 있지 않다(화면연결은 MAIN에 남는다).
            AnimatedContent(
                targetState = currentRoute,
                transitionSpec = { navTransitionSpec(initialState, targetState) },
                label = "route_transition",
            ) { route ->
                when (route) {
                    AppRoute.SETTINGS.name -> SettingsScreen(
                        settings = appSettings,
                        devices = devices,
                        onSettingsChange = { saveSettings(it) },
                        onToggleTrusted = { device, trusted ->
                            deviceStorage.setTrusted(device, trusted)
                            refreshDevices()
                        },
                        onBack = { goBack() },
                        onOpenScreenSettings = { currentRoute = AppRoute.SCREEN_SETTINGS.name },
                        onOpenTerminalToolbar = { currentRoute = AppRoute.TERMINAL_TOOLBAR.name },
                        onOpenOpenSource = { currentRoute = AppRoute.OPEN_SOURCE.name },
                        onOpenDiagnostics = { openDiagnostics() },
                        sponsorPrice = rememberSponsorPrice(),
                        onSponsor = { (context as? Activity)?.let { Sponsor.get(context).launch(it) } },
                    )
                    AppRoute.SCREEN_SETTINGS.name -> ScreenSettingsScreen(
                        settings = appSettings,
                        hevcSupported = hevcSupported,
                        fps120Supported = fps120Supported,
                        onSettingsChange = { saveSettings(it) },
                        onBack = { goBack() },
                    )
                    AppRoute.TERMINAL_TOOLBAR.name -> TerminalToolbarSettingsScreen(
                        settings = appSettings,
                        onSettingsChange = { saveSettings(it) },
                        onBack = { goBack() },
                    )
                    AppRoute.DIAGNOSTICS.name -> DiagnosticsScreen(
                        client = client,
                        settings = appSettings,
                        hevcSupported = hevcSupported,
                        onBack = { goBack() },
                    )
                    AppRoute.OPEN_SOURCE.name -> OpenSourceLicensesScreen(
                        onBack = { goBack() },
                    )
                    AppRoute.DEVICES.name -> {
                        LaunchedEffect(Unit) {
                            showDeviceList = true
                            currentRoute = AppRoute.MAIN.name
                        }
                    }
                    AppRoute.TERMINALS.name -> {
                        /*
                         * 변경 전 정책 - Terminal route는 연결 여부와 무관하게 항상 터미널
                         * overlay를 띄우고, attach 되지 않았으면 "세션을 보려면 Mac에
                         * 연결하세요" 안내 + 기기 연결 버튼을 보여줬다(WON-220).
                         * 변경 후 정책 - 연결 시도가 전혀 없는 상태(IDLE)에서는 홈(기기
                         * 목록)을 보여준다. 그 외(attach됨 / 연결 중 / 끊김·ERROR)는
                         * 허브에 남아 목록을 그리고, 당겨서 새로고침으로 기기 재연결을
                         * 시도할 수 있게 한다(WON-218). "연결하는 중…" 류의 안내 화면은
                         * 만들지 않는다.
                         * 변경 이유 - 제품 결정: 안내용 인터스티셜은 제거하고 연결이
                         * 안 되어 있으면 홈으로 보낸다. 동시에 끊긴 화면에서 당겨서
                         * 재연결할 자리는 남겨야 한다.
                         * 영향 범위 - TERMINALS route의 렌더링 전환 조건만. connection
                         * lifecycle, 화면 연결 세션, STOP_VIDEO 정책은 그대로.
                         *
                         * 변경 전 정책(2) - 연결 전(IDLE)이면 등록한 Mac 이 있어도 기기 화면을 보여줬다.
                         * 변경 후 정책(2) - 등록이 끝난 Mac 이 있으면 연결 전에도 워크스페이스를 보여준다.
                         * 변경 이유(2) - 첫 화면이 워크스페이스라, 자동 연결을 걸기 전 잠깐 기기 화면이 비치면 안 된다.
                         * 영향 범위(2) - TERMINALS 에서 IDLE 일 때만. 등록한 Mac 이 없으면 그대로 기기 화면이다.
                         */
                        val showTerminalOverlay = terminalHubState.attached ||
                            connectionState != ConnectionState.IDLE ||
                            hasPairedMac
                        if (showTerminalOverlay) {
                            Box(Modifier.fillMaxSize()) {
                                val claimedMac by remember { TerminalHub.links?.main ?: MutableStateFlow(null) }.collectAsState()
                                val macLinks by remember { TerminalHub.links?.links ?: MutableStateFlow(emptyMap()) }.collectAsState()
                                // The connection knows first which Mac it is for; before the first one, the last used.
                                val mainMac = claimedMac ?: currentMacFingerprint(
                                    devices = devices,
                                    connected = connectionState == ConnectionState.CONNECTED,
                                    attachedFingerprint = terminalHubState.hostFingerprint,
                                    lastConnectedFingerprint = lastConnectedFingerprint,
                                )
                                val mainDevice = devices.firstOrNull { it.fingerprint.equals(mainMac, ignoreCase = true) }
                                val mainHost = client?.endpoint?.host
                                    ?: lastConnectedHost.takeIf { it.isNotEmpty() && lastConnectedFingerprint.equals(mainMac, ignoreCase = true) }
                                    ?: mainDevice?.let { it.tailscaleHost?.takeIf(String::isNotBlank) ?: it.macAddress }
                                    // A Mac being added has no record yet.
                                    ?: selectedConnectionHost
                                    ?: lastConnectedHost.takeIf { it.isNotEmpty() }
                                val mainName = mainDevice?.let { it.alias ?: it.deviceName } ?: mainHost.orEmpty()
                                TerminalWorkspaceScreen(
                                    repository = terminalRepository,
                                    downloadCoordinator = fileDownloadCoordinator,
                                    openRequest = sessionOpenRequest,
                                    isTransportAlive = connectionState == ConnectionState.CONNECTED,
                                    onReconnectDevice = { terminalReconnectRequested = true },
                                    customKeys = appSettings.terminalToolbarCustomKeys,
                                    toolbarRows = appSettings.terminalToolbarRows,
                                    fontSizeSp = appSettings.terminalFontSizeSp,
                                    onFontSizeChange = { size ->
                                        saveSettings(appSettings.copy(terminalFontSizeSp = size))
                                    },
                                    onOpenDevices = { showDeviceSwitcher = true },
                                    onAddDevice = {
                                        pendingQRPayload = null
                                        showQRScanner = true
                                    },
                                    onOpenSettings = { openSettings() },
                                    macs = workspaceMacs(
                                        devices = devices,
                                        mainMac = mainMac,
                                        mainName = mainName,
                                        mainRepository = terminalRepository,
                                        mainStrip = { fold ->
                                            if (mainHost != null) {
                                                ConnectionStrip(
                                                    name = mainName,
                                                    address = "$mainHost:${client?.endpoint?.port ?: mainDevice?.port ?: lastConnectedPort}",
                                                    state = connectionState,
                                                    detail = when {
                                                        connectionState == ConnectionState.ERROR -> connectionError
                                                        connectionState == ConnectionState.CONNECTING && awaitingPairingApproval ->
                                                            stringResource(R.string.pairing_awaiting_approval_hint)
                                                        else -> null
                                                    },
                                                    canWake = !mainDevice?.wakeMacs.isNullOrEmpty(),
                                                    fold = fold,
                                                    onRequest = { workspaceRequest = MacRequest(it) },
                                                )
                                            }
                                        },
                                        links = macLinks,
                                        onRequest = { workspaceRequest = it },
                                    ),
                                    showMac = showMac,
                                    onMacShown = { showMac = null },
                                    onReconnectMac = { TerminalHub.links?.retry(it) },
                                    /*
                                     * 워크스페이스에서 시스템 뒤로 가기
                                     *
                                     * 변경 전 정책 - 연결을 끊고 기기 화면으로 갔다.
                                     * 변경 후 정책 - 두 번 누르면 앱을 뒤로 내린다. 연결을 끊지 않고 화면도 그대로 남겨,
                                     *   돌아오면 이어서 쓴다. 화면 연결 중에 들어온 워크스페이스에서는 Mac 화면으로 돌아간다.
                                     * 변경 이유 - 첫 화면에서 뒤로 가기는 앱을 나가는 동작이고, 연결은 끊기지 않아야 한다.
                                     * 영향 범위 - 목록이 보일 때의 시스템 뒤로 가기.
                                     */
                                    onBack = {
                                        if (terminalOverScreen && connectionState == ConnectionState.CONNECTED && !terminalOnlySession) {
                                            terminalOverScreen = false
                                        } else {
                                            leaveOnSecondBack { (context as? Activity)?.moveTaskToBack(true) }
                                        }
                                    },
                                )
                                /*
                                 * 워크스페이스 위에 뜨는 화면들
                                 *
                                 * 변경 전 정책 - 연결을 맡은 MainContent 를 워크스페이스 밑에 깔았다. 거기 딸린 기기 관리·QR
                                 *   스캔은 워크스페이스에 가려, 연결을 끊고 기기 화면으로 나가야 열 수 있었다.
                                 * 변경 후 정책 - 위에 얹는다. 이때 MainContent 는 기기 화면을 그리지 않고, 기기 변경 시트·기기
                                 *   관리·QR 스캔·Mac 화면만 필요할 때 그린다. 화면 연결을 끝내면 밑의 워크스페이스가 드러난다.
                                 * 변경 이유 - 연결을 유지한 채 워크스페이스에서 기기를 바꾸고 관리하고, 기기 화면을 거치지 않고
                                 *   Mac 화면을 열고 닫아야 한다.
                                 * 영향 범위 - TERMINALS 화면의 겹치는 순서. 연결 수명과 자동 재연결은 그대로 MainContent 가 맡는다.
                                 */
                                MainContentLayer(backgroundForTerminal = true)
                            }
                        } else {
                            MainContentLayer()
                        }
                    }
                    else -> MainContentLayer()
                }
            }
        }
    }
}

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun MainContent(
    connectionState: ConnectionState,
    connectionError: String?,
    awaitingPairingApproval: Boolean = false,
    client: MsQuicClient?,
    downloadCoordinator: SharedFileDownloadCoordinator,
    inputSessionId: UUID?,
    showQRScanner: Boolean,
    pendingQRPayload: QRPayload?,
    showDeviceList: Boolean,
    devices: List<PairedDevice>,
    deviceStorage: DeviceStorage,
    appSettings: AppSettings,
    onStateChange: (ConnectionState) -> Unit,
    onErrorChange: (String?) -> Unit,
    onAwaitingPairingApprovalChange: (Boolean) -> Unit = {},
    onClientChange: (MsQuicClient?) -> Unit,
    onSessionIdChange: (UUID?) -> Unit,
    onShowQRScannerChange: (Boolean) -> Unit,
    onPendingQRPayloadChange: (QRPayload?) -> Unit,
    onShowDeviceListChange: (Boolean) -> Unit,
    onRefreshDevices: () -> Unit,
    selectedConnectionHost: String?,
    onSelectedConnectionHostChange: (String?) -> Unit,
    onAliasChange: (PairedDevice, String?) -> Unit,
    onOpenSettings: () -> Unit,
    onOpenDiagnostics: () -> Unit,
    onOpenTerminalWorkspace: () -> Unit = {},
    showDeviceSwitcher: Boolean = false,
    onShowDeviceSwitcherChange: (Boolean) -> Unit = {},
    workspaceRequest: MacRequest? = null,
    onWorkspaceRequestHandled: () -> Unit = {},
    /** 워크스페이스를 이 Mac(지문)의 섹션으로 옮긴다. */
    onShowMac: (String) -> Unit = {},
    /** 화면 연결은 살아 있고 워크스페이스가 Mac 화면을 덮고 있다. */
    terminalOverScreen: Boolean = false,
    onTerminalOverScreenChange: (Boolean) -> Unit = {},
    /** 연결을 끊고 기기 화면으로. 마지막 Mac 을 지웠을 때 쓴다. */
    onLeaveWorkspace: () -> Unit = {},
    /** A notification tap to connect for; TerminalWorkspaceScreen opens the session. */
    sessionOpenRequest: SessionOpenRequest? = null,
    terminalDisconnectRequested: Boolean = false,
    onTerminalDisconnectHandled: () -> Unit = {},
    terminalReconnectRequested: Boolean = false,
    onTerminalReconnectHandled: () -> Unit = {},
    terminalOnlySession: Boolean = false,
    onTerminalOnlySessionChange: (Boolean) -> Unit = {},

    clusterDragX: Float,
    onClusterDragXChange: (Float) -> Unit,
    clusterDragY: Float,
    onClusterDragYChange: (Float) -> Unit,
    viewportZoomScale: Float,
    onViewportZoomScaleChange: (Float) -> Unit,
    viewportPanX: Float,
    onViewportPanXChange: (Float) -> Unit,
    viewportPanY: Float,
    onViewportPanYChange: (Float) -> Unit,
    viewportInitialized: Boolean,
    onViewportInitializedChange: (Boolean) -> Unit,
    lastConnectedHost: String,
    lastConnectedPort: Int,
    lastConnectedFingerprint: String,
    onLastConnectionSaved: (String, Int, String) -> Unit,
    monitors: List<RemoteMonitorInfo>,
    selectedMonitorId: String?,
    onMonitorsChange: (List<RemoteMonitorInfo>) -> Unit,
    onSelectedMonitorIdChange: (String?) -> Unit,
    fileExplorerState: FileExplorerUiState,
    updateFileExplorerState: ((FileExplorerUiState) -> FileExplorerUiState) -> Unit,
    debugAutoconnectEndpoint: DebugAutoconnectEndpoint?,
    /** True when this composable is retained only as the terminal route's connection owner. */
    backgroundForTerminal: Boolean = false,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val coroutineScope = rememberCoroutineScope()
    // rememberUpdatedState: the lifecycle observer re-registers when client
    // swaps and REPLAYS ON_RESUME — which used to start VIDEO for a
    // terminal-only link (the "back from terminal dumped me into a screen
    // session" bug). The observer must read the CURRENT mode value.
    val latestTerminalOnly = androidx.compose.runtime.rememberUpdatedState(terminalOnlySession)
    val screenHidden = backgroundForTerminal && terminalOverScreen
    val latestScreenHidden by rememberUpdatedState(screenHidden)
    // 홈 기기 카드를 눌러 기기 관리를 열었을 때 그 기기로 스크롤한다(스크롤하면 비운다).
    var focusedDeviceFingerprint by rememberSaveable { mutableStateOf<String?>(null) }
    val isConnected = connectionState == ConnectionState.CONNECTED
    var activeDecoderProfile by remember(appSettings.decoderProfile) { mutableStateOf(appSettings.decoderProfile) }
    var remoteTextInputFocused by remember { mutableStateOf(false) }
    var videoStreamResetNonce by remember { mutableStateOf(0L) }
    var lastRemoteClipboardText by remember { mutableStateOf<String?>(null) }
    var pendingClipboardRequestId by remember { mutableStateOf<UUID?>(null) }
    var readyForMonitorSelect by remember { mutableStateOf(false) }
    val clipboardTimeoutHandler = remember { Handler(Looper.getMainLooper()) }
    val hostDiscovery = remember { HostDiscovery(context) }
    val latestAppSettings by rememberUpdatedState(appSettings)
    val latestInputSessionId by rememberUpdatedState(inputSessionId)
    val latestClient by rememberUpdatedState(client)
    var reconnectJob by remember { mutableStateOf<Job?>(null) }
    val isReconnecting = reconnectJob?.isActive == true
    // 컨트롤 화면은 이제 전면 오버레이라 액션바를 직접 덮는다 — 예전처럼 연결
    // 상태에 맞춰 액션바를 숨기면 연결되는 순간 액션바가 먼저 증발하고 전환이
    // 뒤따라 시작돼 홈이 멈칫 보인다(리포트). 홈의 액션바는 항상 렌더한다.
    val showHomeAppBar = true
    // Bridge from the transport state handler (installed once per client at
    // connect time) to the freshest composition's auto-reconnect closure.
    // Deliberately not Compose state: it is only read from posted runnables,
    // and a MutableState written every composition would recompose forever.
    /*
     * 변경 전 정책 - remember로 composition마다 따로 뒀다. 홈에서 터미널 워크스페이스로 가면
     *   MainContent가 다시 만들어지는데, 연결을 시작할 때 설치한 핸들러는 옛 참조를 붙들고
     *   있었다. 옛 closure의 coroutineScope는 이미 취소돼 재연결이 아무 일 없이 끝났다.
     * 변경 후 정책 - 프로세스 전역 하나를 쓴다. 항상 지금 화면의 closure를 가리킨다.
     * 변경 이유 - 연결이 끊겨도 재연결이 돌지 않고 앱을 나갔다 와야 복구됐다(2026-11-07
     *   에뮬레이터 재현: transport detached 뒤 Connecting 없음).
     * 영향 범위 - 끊김 핸들러와 복귀 복구가 부르는 재연결 함수 참조만. 재연결 동작 자체는 그대로다.
     */
    val autoReconnectRef = ConnectionGuard.autoReconnect
    var refitViewportNonce by remember { mutableIntStateOf(0) }
    // 화면 연결 영상 영역 기준 맞춤 요청 크기. ControlScreen 이 영역 크기를 알려 오면 갱신하고, 바뀌면
    // 설정 재전송 effect 가 VIDEO_CONFIG 를 다시 보낸다. 전역 값(phoneViewportFitRequest)은 연결 직후 첫 전송용.
    var fitViewportRequest by remember { mutableStateOf(phoneViewportFitRequest) }
    val fitDensity = LocalDensity.current.density
    // File-explorer state lives in BeamLinkApp (see FileExplorerUiState) so it
    // survives route changes; only the navigation helpers live here. Routing
    // updates through `updateFileExplorerState` (a transform over the current
    // state) means a control handler captured before a Settings round-trip still
    // writes to the same state the explorer reads.
    val showFileExplorer = fileExplorerState.visible
    val currentRemoteDir = fileExplorerState.currentDir
    val remoteFileEntries = fileExplorerState.entries
    val remoteDirLoading = fileExplorerState.loading
    val remoteDirError = fileExplorerState.error

    fun requestRemoteDir(dir: String, stateTransform: (FileExplorerUiState) -> FileExplorerUiState = { it }) {
        val activeClient = client
        if (activeClient == null || !isConnected) {
            updateFileExplorerState { stateTransform(it).copy(loading = false, error = "Not connected") }
            return
        }
        val requestId = UUID.randomUUID()
        activeClient.expectedListRequestId = requestId
        updateFileExplorerState {
            stateTransform(it).copy(
                currentDir = dir,
                loading = true,
                error = null,
                entries = emptyList(),
                pendingRequestId = requestId,
                // Selection is by name within one directory, so it cannot carry
                // across to another listing.
                selected = emptySet(),
            )
        }
        val sent = activeClient.trySendControlMessage(
            ControlMessage(type = ControlMessageType.FILE_LIST_REQUEST, requestId = requestId, directoryPath = dir)
        )
        if (!sent) {
            activeClient.expectedListRequestId = null
            updateFileExplorerState {
                stateTransform(it).copy(loading = false, error = "Failed to request listing", pendingRequestId = null)
            }
        }
        // The watchdog keyed on pendingRequestId clears the spinner if no reply
        // arrives; nothing else to do here.
    }

    fun navigateRemoteForward(dir: String) {
        // Block navigation to the absolute filesystem root or other system paths
        // that the host will refuse to list.
        if (dir == "/" || dir == "/System" || dir == "/usr" || dir == "/bin" ||
            dir == "/sbin" || dir == "/private" || dir == "/var" || dir == "/etc"
        ) {
            Handler(Looper.getMainLooper()).post {
                Toast.makeText(context, context.getString(R.string.root_path_blocked), Toast.LENGTH_LONG).show()
            }
            return
        }
        requestRemoteDir(dir) { state ->
            val previous = state.currentDir
            if (previous != null && previous != dir) state.copy(history = state.history + previous) else state
        }
    }

    /** Walks back one step in the navigation history. Returns false when there is
     *  nowhere to go back to, so the caller can close the explorer. */
    fun navigateRemoteBack(): Boolean {
        if (fileExplorerState.history.isEmpty()) return false
        val previous = fileExplorerState.history.last()
        requestRemoteDir(previous) { state -> state.copy(history = state.history.dropLast(1)) }
        return true
    }

    // Tracks which operation each in-flight request is, so the result can be
    // reported in the user's terms rather than as a generic success.
    val pendingOperations = remember { mutableMapOf<UUID, FileOperation>() }

    fun requestFileOperation(
        operation: FileOperation,
        sourcePaths: List<String>? = null,
        destinationPath: String? = null,
        newName: String? = null,
        text: String? = null,
    ) {
        val activeClient = client
        if (activeClient == null) {
            Toast.makeText(context, context.getString(R.string.file_not_connected), Toast.LENGTH_SHORT).show()
            return
        }
        val requestId = UUID.randomUUID()
        pendingOperations[requestId] = operation
        updateFileExplorerState { it.copy(operationPending = true) }
        val sent = activeClient.trySendControlMessage(
            ControlMessage(
                type = ControlMessageType.FILE_OPERATION_REQUEST,
                requestId = requestId,
                fileOperation = operation,
                sourcePaths = sourcePaths,
                destinationPath = destinationPath,
                newName = newName,
                text = text,
            )
        )
        if (!sent) {
            pendingOperations.remove(requestId)
            updateFileExplorerState { it.copy(operationPending = false) }
            Toast.makeText(context, context.getString(R.string.file_request_failed), Toast.LENGTH_SHORT).show()
        }
    }

    // Pending download captured before the SAF picker opens, so the launcher
    // callback (which runs with a stale composition closure) still knows which
    // remote file the user tapped and its full path.
    var pendingDownload by remember { mutableStateOf<Pair<FileEntry, String>?>(null) }
    var filePreview by remember { mutableStateOf<FileTextDocument?>(null) }
    var previewLoading by remember { mutableStateOf(false) }
    // Stable across recompositions: the client callback is installed once per
    // connection and must not capture a stale preview state.
    val pendingPreviews = remember { mutableMapOf<UUID, PendingFilePreview>() }

    fun requestFilePreview(entry: FileEntry) {
        val activeClient = client
        val directory = currentRemoteDir
        if (activeClient == null || directory == null) return
        if (entry.sizeBytes > ControlMessage.MAX_INLINE_FILE_TEXT_BYTES) {
            Toast.makeText(context, context.getString(R.string.file_preview_too_large), Toast.LENGTH_LONG).show()
            return
        }
        val path = File(directory, entry.name).path
        val pending = PendingFilePreview(path, entry, ByteArrayOutputStream(entry.sizeBytes.toInt()))
        previewLoading = true
        try {
            downloadCoordinator.start(
                client = activeClient,
                path = path,
                totalBytes = entry.sizeBytes,
                outputStream = pending.bytes,
                onStarted = { transferId -> pendingPreviews[transferId] = pending },
                onProgress = { _, _, _ -> },
                onFinished = { completion ->
                    val preview = pendingPreviews.remove(completion.transferId) ?: return@start
                    previewLoading = false
                    if (!completion.success || completion.cancelled) {
                        Toast.makeText(context, context.getString(R.string.file_preview_failed), Toast.LENGTH_SHORT).show()
                        return@start
                    }
                    val data = preview.bytes.toByteArray()
                    val text = data.takeIf { !it.contains(0) }?.toString(Charsets.UTF_8)
                    if (text == null) {
                        Toast.makeText(context, context.getString(R.string.file_preview_not_text), Toast.LENGTH_LONG).show()
                    } else {
                        filePreview = FileTextDocument(preview.path, text, data.size)
                    }
                },
            )
        } catch (_: Exception) {
            previewLoading = false
            Toast.makeText(context, context.getString(R.string.file_preview_request_failed), Toast.LENGTH_SHORT).show()
        }
    }

    val createDocumentLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri ->
        val pending = pendingDownload
        val activeClient = client
        pendingDownload = null
        if (uri == null || pending == null || activeClient == null) return@rememberLauncherForActivityResult
        val (entry, remotePath) = pending
        val outputStream = runCatching { context.contentResolver.openOutputStream(uri) }.getOrNull()
        if (outputStream == null) {
            Toast.makeText(context, context.getString(R.string.file_save_location_failed), Toast.LENGTH_SHORT).show()
            return@rememberLauncherForActivityResult
        }
        try {
            downloadCoordinator.start(
                client = activeClient,
                path = remotePath,
                totalBytes = entry.sizeBytes,
                outputStream = outputStream,
                onStarted = { transferId ->
                    updateFileExplorerState {
                        it.copy(downloads = it.downloads + DownloadProgress(transferId, entry.name, 0L, entry.sizeBytes))
                    }
                },
                onProgress = { transferId, received, total ->
                    val now = System.currentTimeMillis()
                    updateFileExplorerState { state ->
                        state.copy(
                            downloads = state.downloads.map { row ->
                                if (row.transferId == transferId) row.withProgress(received, total, now) else row
                            },
                        )
                    }
                },
                onFinished = { completion ->
                    var name: String? = null
                    updateFileExplorerState { state ->
                        val row = state.downloads.firstOrNull { it.transferId == completion.transferId }
                            ?: return@updateFileExplorerState state
                        name = row.name
                        state.copy(downloads = state.downloads.filterNot { it.transferId == completion.transferId })
                    }
                    if (!completion.cancelled) {
                        name?.let { fileName ->
                            Toast.makeText(
                                context,
                                context.getString(
                                    if (completion.success) R.string.download_done_named else R.string.download_failed_named,
                                    fileName,
                                ),
                                Toast.LENGTH_SHORT,
                            ).show()
                        }
                    }
                },
            )
        } catch (_: Exception) {
            Toast.makeText(context, context.getString(R.string.download_request_failed), Toast.LENGTH_SHORT).show()
        }
    }

    // Last line of defence for the spinner: whatever the reason a reply never
    // lands — a dropped link, a reply for a superseded request, a bug — the
    // listing stops loading. Keyed on the request so each one gets its own
    // deadline and a fresh request cancels the previous watchdog.
    LaunchedEffect(fileExplorerState.pendingRequestId) {
        val watched = fileExplorerState.pendingRequestId ?: return@LaunchedEffect
        delay(ANDROID_FILE_LIST_TIMEOUT_MS)
        updateFileExplorerState { state ->
            if (state.pendingRequestId != watched) return@updateFileExplorerState state
            state.copy(
                loading = false,
                pendingRequestId = null,
                error = state.error ?: context.getString(R.string.file_list_failed),
            )
        }
    }

    // Runs in the current composition, so it always uses the directory on screen
    // and a request id the response handler will still recognise.
    LaunchedEffect(fileExplorerState.refreshRequested) {
        if (fileExplorerState.refreshRequested) {
            updateFileExplorerState { it.copy(refreshRequested = false) }
            fileExplorerState.currentDir?.let { dir -> requestRemoteDir(dir) }
        }
    }

    // A dropped session invalidates the listing and every in-flight transfer, so
    // close the explorer rather than leaving it up over a dead connection.
    LaunchedEffect(isConnected) {
        if (!isConnected) {
            // The other Macs' connections are still up (MacLinks).
            downloadCoordinator.cancelAllLocally(
                otherMacs = TerminalHub.repositories().drop(1).mapNotNull { it.activeFileTransferClient() }.toSet(),
            )
            if (fileExplorerState.visible) {
                updateFileExplorerState { FileExplorerUiState(currentDir = it.currentDir) }
            } else if (fileExplorerState.loading) {
                // No reply is coming on a dead link; drop the spinner.
                updateFileExplorerState { it.copy(loading = false, pendingRequestId = null) }
            }
        }
    }

    // Upload: pick a local document, then stream it to the directory on screen.
    val openDocumentLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        val activeClient = client
        val targetDir = currentRemoteDir
        if (uri == null || activeClient == null || targetDir == null) return@rememberLauncherForActivityResult

        var name = "upload"
        var size = 0L
        runCatching {
            context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                val nameIndex = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
                val sizeIndex = cursor.getColumnIndex(android.provider.OpenableColumns.SIZE)
                if (cursor.moveToFirst()) {
                    if (nameIndex >= 0) name = cursor.getString(nameIndex) ?: name
                    if (sizeIndex >= 0 && !cursor.isNull(sizeIndex)) size = cursor.getLong(sizeIndex)
                }
            }
        }

        val transferId = UUID.randomUUID()
        val fileName = name
        val totalBytes = size
        updateFileExplorerState {
            it.copy(downloads = it.downloads + DownloadProgress(transferId, fileName, 0L, totalBytes, isUpload = true))
        }
        val sent = activeClient.trySendControlMessage(
            ControlMessage(
                type = ControlMessageType.FILE_UPLOAD_REQUEST,
                requestId = transferId,
                directoryPath = targetDir,
                fileName = fileName,
                totalBytes = totalBytes,
            )
        )
        if (!sent) {
            updateFileExplorerState { it.copy(downloads = it.downloads.filterNot { d -> d.transferId == transferId }) }
            Toast.makeText(context, context.getString(R.string.upload_request_failed), Toast.LENGTH_SHORT).show()
            return@rememberLauncherForActivityResult
        }
        coroutineScope.launch(Dispatchers.IO) {
            val input = runCatching { context.contentResolver.openInputStream(uri) }.getOrNull()
            if (input == null) {
                withContext(Dispatchers.Main) {
                    updateFileExplorerState { it.copy(downloads = it.downloads.filterNot { d -> d.transferId == transferId }) }
                    Toast.makeText(context, context.getString(R.string.file_open_failed), Toast.LENGTH_SHORT).show()
                }
                return@launch
            }
            activeClient.sendFileUpload(transferId, input, totalBytes)
        }
    }

    LaunchedEffect(client) {
        // Downloads are owned per transfer by SharedFileDownloadCoordinator.
        // Keep legacy global callbacks empty so a row cannot be completed twice.
        client?.onDownloadProgress = null
        client?.onDownloadFinished = null
        client?.onUploadProgress = { transferId, sent, total ->
            val now = System.currentTimeMillis()
            updateFileExplorerState { state ->
                state.copy(
                    downloads = state.downloads.map { d ->
                        if (d.transferId == transferId) d.withProgress(sent, total, now) else d
                    }
                )
            }
        }
        // Failures land here immediately; successes only when the host's
        // confirmation never arrived (the client falls back to its send result
        // after a grace period), since a lost reply should not leave the row
        // pinned at 100% forever.
        client?.onUploadFinished = { transferId, success, _, _ ->
            Handler(Looper.getMainLooper()).post {
                // Resolved against the live state, not the snapshot this
                // once-per-client callback closed over.
                var name: String? = null
                var found = false
                updateFileExplorerState { state ->
                    val row = state.downloads.firstOrNull { it.transferId == transferId }
                    if (row == null) return@updateFileExplorerState state
                    name = row.name
                    found = true
                    state.copy(
                        downloads = state.downloads.filterNot { it.transferId == transferId },
                        refreshRequested = if (success) true else state.refreshRequested,
                    )
                }
                if (found) {
                    Toast.makeText(
                        context,
                        name?.let { fileName ->
                            context.getString(
                                if (success) R.string.upload_done_named else R.string.upload_failed_named,
                                fileName,
                            )
                        } ?: context.getString(if (success) R.string.upload_done else R.string.upload_failed),
                        Toast.LENGTH_SHORT,
                    ).show()
                }
            }
        }
    }

    fun resetMonitorState() {
        readyForMonitorSelect = false
        onMonitorsChange(emptyList())
        onSelectedMonitorIdChange(null)
    }

    suspend fun disconnectClientAsync(
        clientToDisconnect: MsQuicClient?,
        targetState: ConnectionState = ConnectionState.IDLE,
        lockScreen: Boolean? = null,
        sleepDisplay: Boolean? = null,
        sendDisconnectMessage: Boolean = true,
    ) {
        val sessionIdToStop = inputSessionId
        pendingClipboardRequestId = null
        // 현재 연결에 대한 정리일 때만 UI/전역 상태를 지운다. 오래된 연결의
        // 정리(재시도 루프·eviction)가 새 연결 게시 이후에 끝났는데 상태를
        // 지우면, 새 sender가 날아가고 입력이 전부 드랍된다(기기 로그로 확인).
        val isCurrent = clientToDisconnect == null || ConnectionGuard.currentClient === clientToDisconnect
        if (isCurrent) {
            resetMonitorState()
            onClientChange(null)
            ConnectionGuard.currentClient = null
            onSessionIdChange(null)
            onStateChange(targetState)
            onErrorChange(null)
        }
        withContext(Dispatchers.IO) {
            // An explicit dialog choice must win even if the DISCONNECT message
            // itself is lost to the shutdown race: push it as VIDEO_CONFIG first
            // so the host's stored fallback preference is updated before we ever
            // disconnect, not just the DISCONNECT message that might not arrive.
            if (lockScreen != null || sleepDisplay != null) {
                // VIDEO_CONFIG's validate() requires the video fields to be
                // present regardless of what else the message carries, so this
                // override must resend them too or the send throws and is
                // silently dropped by the runCatching below.
                runCatching {
                    clientToDisconnect?.sendControlMessage(
                        ControlMessage(
                            type = ControlMessageType.VIDEO_CONFIG,
                            sessionId = sessionIdToStop,
                            defaultWidth = appSettings.videoWidth,
                            defaultHeight = appSettings.videoHeight,
                            defaultFps = appSettings.videoFps,
                            targetBitrateBps = appSettings.videoBitrateBps,
                            codec = appSettings.preferredCodec.toWireValue(),
                            lockScreen = lockScreen,
                            sleepDisplay = sleepDisplay,
                        )
                    )
                }.onFailure { error ->
                    Log.w("BeamLinkClient", "Lock preference override before disconnect failed", error)
                }
                // sendControlMessage returning only means the write was handed to
                // the QUIC stream, not that the host has read it yet. Without a
                // pause here, the immediate disconnect() below tears the
                // connection down before this message reliably lands, and the
                // host's peer_shutdown fallback runs on stale (or no) preference.
                delay(150)
            }
            runCatching {
                clientToDisconnect?.sendControlMessage(
                    ControlMessage(
                        type = ControlMessageType.STOP_VIDEO,
                        sessionId = sessionIdToStop,
                    )
                )
            }.onFailure { error ->
                Log.d("BeamLinkClient", "STOP_VIDEO before disconnect skipped", error)
            }
            // Honour the user's "연결 종료 시 잠금" preference: the host reads this
            // from the DISCONNECT message disconnect() sends next. An explicit
            // dialog choice (lockScreen/sleepDisplay args) overrides the setting.
            clientToDisconnect?.lockScreen = lockScreen ?: appSettings.lockHostOnDisconnect
            clientToDisconnect?.sleepDisplay = sleepDisplay ?: appSettings.turnOffDisplayOnDisconnect
            // 연결 전환 정리(sendDisconnectMessage=false)에서는 DISCONNECT 메시지를
            // 보내지 않는다. 죽어가는 연결에 실린 DISCONNECT가 호스트 큐에 남았다가
            // 새 연결 채택 뒤 소비되면, 호스트가 receiveControl에서 현재 연결을
            // 해제해 버린다(전환 직후 끊김·대기의 원인). 링크만 조용히 닫는다 —
            // 호스트는 transport_shutdown으로 보고 락/절전도 하지 않는다.
            clientToDisconnect?.disconnect(sendMessage = sendDisconnectMessage)
            clientToDisconnect?.awaitDisconnect()
            /*
             * 변경 전 정책 - 정리 시작 때 계산한 isCurrent가 true면 끊김을 기다린 뒤 무조건
             *   detach했다. 기다리는 사이 새 연결이 attach했으면 새 sender가 사라졌다.
             * 변경 후 정책 - 저장소가 아직 이 client에 붙어 있을 때만 detach한다. 끊을
             *   client가 없으면(null) 현재 연결이 없을 때만 detach한다.
             * 변경 이유 - 연결은 살아 있는데 폰만 끊긴 상태가 되어, 허브 목록이 비고 입력이
             *   "reconnecting"으로 버려지며 당겨서 새로고침(재연결)해야 복구됐다.
             * 영향 범위 - 옛 연결 정리 끝의 detach 판단만. 새 연결이 없을 때의 detach, UI
             *   상태 정리, 자동 재연결은 그대로다.
             */
            if (clientToDisconnect != null) {
                TerminalHub.repository.detachIfAttachedTo(clientToDisconnect)
            } else if (ConnectionGuard.currentClient == null) {
                TerminalHub.repository.detach()
            }
        }
    }

    fun disconnectClient(clientToDisconnect: MsQuicClient?, lockScreen: Boolean? = null, sleepDisplay: Boolean? = null) {
        coroutineScope.launch {
            disconnectClientAsync(clientToDisconnect, lockScreen = lockScreen, sleepDisplay = sleepDisplay)
        }
    }

    // Terminal-only has no display contract: back tears down just the link.
    // Explicit false values override any global lock/sleep preference even when
    // the DISCONNECT control frame loses the shutdown race.
    LaunchedEffect(terminalDisconnectRequested) {
        if (!terminalDisconnectRequested) return@LaunchedEffect
        disconnectClient(client, lockScreen = false, sleepDisplay = false)
        onTerminalDisconnectHandled()
    }

    // When the "연결 종료 시 잠금" preference is off, disconnecting asks instead
    // of locking outright: keep the host screen on, or lock and blank it. The
    // chosen value overrides the setting for this disconnect only.
    var pendingDisconnectClient by remember { mutableStateOf<MsQuicClient?>(null) }

    /*
     * 화면 연결 끝내기
     *
     * 변경 전 정책 - 연결을 끊고 기기 화면에 남았다. 워크스페이스를 쓰려면 다시 연결해야 했다.
     * 변경 후 정책 - 등록이 끝난 Mac 이 있으면 화면 연결을 끊은 뒤 같은 Mac 에 터미널로 다시 붙는다. 잠금·화면 끄기
     *   선택이 먼저 전해지도록 앞 연결이 다 끊긴 다음에 건다. 그사이 다른 연결이 시작됐으면 걸지 않는다. 첫
     *   시도가 실패하면 자동 재연결이 이어받는다.
     * 변경 이유 - 화면 연결은 워크스페이스에서 잠깐 다녀오는 일이라, 끝나면 터미널이 이어져야 한다.
     * 영향 범위 - 사용자가 끝낸 화면 연결과 Mac 앞에서 누가 조작해 끝난 화면 연결. 등록한 Mac 이 없으면 예전과 같다.
     */
    fun endScreenLink(target: MsQuicClient?, lockScreen: Boolean? = null, sleepDisplay: Boolean? = null) {
        val endpoint = target?.endpoint
        if (endpoint == null || debugAutoconnectEndpoint != null || deviceStorage.getMostRecentPairedDevice() == null) {
            disconnectClient(target, lockScreen = lockScreen, sleepDisplay = sleepDisplay)
            return
        }
        // The mode flips first: it is what takes the Mac screen down.
        onTerminalOnlySessionChange(true)
        ConnectionGuard.dialScope.launch {
            disconnectClientAsync(target, targetState = ConnectionState.CONNECTING, lockScreen = lockScreen, sleepDisplay = sleepDisplay)
            withContext(Dispatchers.Main) {
                val replaced = ConnectionGuard.connecting.get() || ConnectionGuard.currentClient != null ||
                    ConnectionGuard.pendingUserConnect.get() != null
                if (replaced) return@withContext
                ConnectionGuard.userConnect.get()?.invoke(
                    ConnectionGuard.PendingConnect(
                        endpoint.host,
                        endpoint.port,
                        endpoint.certificateFingerprint,
                        pairingPayload = null,
                        terminalOnly = true,
                    ) { connected ->
                        if (!connected && ConnectionGuard.pendingUserConnect.get() == null) {
                            Handler(Looper.getMainLooper()).post { autoReconnectRef.get()?.invoke(true) }
                        }
                    },
                )
            }
        }
    }

    fun requestDisconnect(target: MsQuicClient?) {
        // 터미널 전용 세션은 화면이 없으므로 잠금/절전을 묻지 않고 조용히 끊는다.
        // (터미널 종료 후 앱을 끌 때 화면연결용 잠금 팝업이 뜨던 문제)
        if (latestTerminalOnly.value) {
            coroutineScope.launch {
                disconnectClientAsync(target, lockScreen = false, sleepDisplay = false)
            }
            return
        }
        if (target == null && backgroundForTerminal && lastConnectedHost.isNotEmpty()) {
            // Leaving the Mac screen while it is being reconnected: go on as a terminal link.
            ConnectionGuard.userConnect.get()?.invoke(
                ConnectionGuard.PendingConnect(
                    lastConnectedHost,
                    lastConnectedPort,
                    lastConnectedFingerprint,
                    pairingPayload = null,
                    terminalOnly = true,
                    onResult = null,
                ),
            )
            return
        }
        if (appSettings.lockHostOnDisconnect) {
            endScreenLink(target)
        } else {
            pendingDisconnectClient = target
        }
    }

    // Push the audio and privacy preferences to the host as soon as either is
    // toggled. The host only acts on what it was asked for, so without this a
    // switch would not take effect until the next connection. VIDEO_CONFIG
    // carries both flags and does not restart the stream, so resending is cheap.
    /*
     * 변경 전 정책 - 맞춤 가상 화면을 켜 두었으면 화면 방향(가로·세로)이 바뀔 때만 다시 보냈다.
     * 변경 후 정책 - 실제로 보낼 맞춤 요청 크기(fitRequestPixels: 영상 영역 기준, 없으면 화면 전체)가
     *   바뀔 때 다시 보낸다 — 회전뿐 아니라 툴바 줄 수·멀티 윈도우로 영상 영역이 바뀌어도 따라간다.
     *   맞춤을 켠 경우엔 [FIT_RESEND_DEBOUNCE_MS] 기다렸다 보내, 회전 직후 측정이 몇 번 이어져도 마지막
     *   값 한 번만 나간다(키가 또 바뀌면 이 effect 가 취소되고 새로 시작).
     * 변경 이유 - 화면 전체 크기로 만든 가상 화면이 영상 영역을 꽉 채우지 못했다(2026-12-16).
     * 영향 범위 - 이 설정 재전송 effect. 맞춤을 끈 경우 키는 null 로 고정이고 기다림도 없어 예전과 같다.
     *   새 메시지는 없다(같은 VIDEO_CONFIG).
     */
    val fitRequestKey = if (appSettings.fitDisplayEnabled) {
        fitRequestPixels(fitViewportRequest, LocalConfiguration.current.orientation, phoneScreenPixels)
    } else {
        null
    }
    LaunchedEffect(appSettings.audioEnabled, appSettings.privacyModeEnabled, appSettings.fitDisplayEnabled, fitRequestKey, appSettings.lockHostOnDisconnect, appSettings.turnOffDisplayOnDisconnect, client, connectionState) {
        val activeClient = client ?: return@LaunchedEffect
        if (connectionState != ConnectionState.CONNECTED) return@LaunchedEffect
        if (appSettings.fitDisplayEnabled) delay(FIT_RESEND_DEBOUNCE_MS)
        withContext(Dispatchers.IO) {
            // Settings push doubles as a config re-send: keep the handshake
            // but never (re)start the stream on a terminal-only link.
            sendVideoConfiguration(
                activeClient,
                latestAppSettings,
                latestInputSessionId,
                startVideo = !terminalOnlySession && !latestScreenHidden,
            )
        }
    }

    /*
     * 워크스페이스가 Mac 화면을 덮은 동안의 영상
     *
     * 변경 전 정책 - 워크스페이스로 화면을 옮길 때 영상을 멈추고, 돌아오면 화면이 새로 만들어지며 다시 켜졌다.
     * 변경 후 정책 - 같은 화면 안에서 덮으면 멈추고, 걷으면 받던 상태를 비우고 다시 켠다.
     * 변경 이유 - Mac 화면이 워크스페이스 위에 떠서, 화면이 새로 만들어지지 않는다.
     * 영향 범위 - 화면 연결 중에 워크스페이스를 열고 닫을 때. 터미널 전용 연결은 영상을 켜지 않으므로 해당 없다.
     */
    var videoPausedByWorkspace by remember { mutableStateOf(false) }
    LaunchedEffect(screenHidden, client, connectionState) {
        val activeClient = client ?: return@LaunchedEffect
        if (connectionState != ConnectionState.CONNECTED || terminalOnlySession) return@LaunchedEffect
        if (screenHidden) {
            videoPausedByWorkspace = true
            withContext(Dispatchers.IO) {
                runCatching {
                    activeClient.sendControlMessage(
                        ControlMessage(type = ControlMessageType.STOP_VIDEO, sessionId = latestInputSessionId)
                    )
                }.onFailure { error -> Log.d("BeamLinkClient", "STOP_VIDEO under the workspace failed", error) }
            }
        } else if (videoPausedByWorkspace) {
            videoPausedByWorkspace = false
            activeClient.resetVideoStreamState()
            videoStreamResetNonce += 1
            withContext(Dispatchers.IO) {
                sendVideoConfiguration(activeClient, latestAppSettings, latestInputSessionId)
            }
        }
    }

    /*
     * 변경 전 정책 - 이 effect는 client·connectionState가 바뀔 때마다 observer를 다시
     *   등록했고, addObserver가 현재 상태(RESUMED)까지의 이벤트를 새 observer에 그대로
     *   재생해서 "포그라운드 복귀" 복구 분기가 상태 변화마다 돌았다. 연결 시작(CONNECTING)
     *   순간마다 scheduleAutoReconnect(force=true)가 걸려, 진행 중이던 연결이 끝나면 1초
     *   뒤 그 연결을 끊고 한 번 더 dial했다(Mac 로그의 "Phone verified" 1초 간격 쌍).
     *   QR 페어링은 Mac 승인을 기다리는 내내 CONNECTING이라, 승인 직후 페어링 연결이
     *   이 재연결에 밀려났다(새 폰은 lastConnectedHost가 없어 대기 중 ERROR로 바뀌었다).
     * 변경 후 정책 - 등록 시 재생되는 ON_RESUME은 무시하고, 실제로 앱이 다시 포그라운드에
     *   올라온 ON_RESUME에서만 복구 분기를 돈다.
     * 변경 이유 - "새 폰에서 QR 페어링 후 승인해도 바로 연결이 안 됨" 결함.
     * 영향 범위 - ON_RESUME 복구(영상 재설정·zombie 재연결·ERROR/CONNECTING 재시작)가
     *   상태 변화로는 더 이상 안 돈다. 실제 백그라운드 복귀 시 복구, ON_PAUSE의 STOP_VIDEO,
     *   자동 재연결 횟수 소진 뒤 ERROR에서 멈추는 동작(수동 재연결 안내)은 그대로다.
     */
    DisposableEffect(lifecycleOwner, client, connectionState) {
        val activeClient = client
        var replayingCurrentState = true
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE -> {
                    if (connectionState == ConnectionState.CONNECTED && activeClient != null && latestInputSessionId != null && !latestTerminalOnly.value) {
                        coroutineScope.launch(Dispatchers.IO) {
                            runCatching {
                                activeClient.sendControlMessage(
                                    ControlMessage(
                                        type = ControlMessageType.STOP_VIDEO,
                                        sessionId = latestInputSessionId,
                                    )
                                )
                            }.onFailure { error ->
                                Log.d("BeamLinkClient", "STOP_VIDEO on ON_PAUSE failed", error)
                            }
                        }
                    }
                }
                /*
                 * 다른 앱으로 갈 때 화면 연결 유지
                 *
                 * 변경 전 정책 - 앱이 화면을 떠나도 아무것도 하지 않았다. Android 17은 5초 뒤
                 *   BeamLink의 네트워크를 막아, 연결이 16초 뒤 끊기고 돌아와서 다시 걸어야 했다.
                 * 변경 후 정책 - 화면(영상) 연결이 살아 있으면 떠날 때(ON_STOP) ScreenKeepAliveService를
                 *   띄우고, 돌아오면(ON_START) 내린다. 터미널 전용 연결은 유지하지 않는다(사용자
                 *   결정). 화면 회전 같은 구성 변경은 떠나는 게 아니라 건너뛴다.
                 * 변경 이유 - 화면 연결은 돌아오자마자 이어 보여야 하고, 터미널은 돌아올 때 다시 붙어도
                 *   된다는 제품 결정(2026-11-09).
                 * 영향 범위 - 화면 연결 중 앱 전환·화면 꺼짐 때의 연결 수명만. ON_PAUSE의 STOP_VIDEO와
                 *   ON_RESUME 복구, 터미널 전용 연결은 그대로다.
                 */
                Lifecycle.Event.ON_STOP -> {
                    val screenLinkConnected = connectionState == ConnectionState.CONNECTED &&
                        activeClient != null && !latestTerminalOnly.value
                    val changingConfigurations = (context as? Activity)?.isChangingConfigurations == true
                    if (activeClient != null && ScreenKeepAliveService.shouldKeepAlive(screenLinkConnected, changingConfigurations)) {
                        ScreenKeepAliveService.start(context, activeClient)
                    }
                }
                Lifecycle.Event.ON_START -> ScreenKeepAliveService.stop(context)
                Lifecycle.Event.ON_RESUME -> {
                    if (replayingCurrentState) return@LifecycleEventObserver
                    // Covered by the workspace, a screen link is used like a terminal link: no video to resume.
                    val watchingScreen = !latestTerminalOnly.value && !latestScreenHidden
                    if (connectionState == ConnectionState.CONNECTED && activeClient != null && watchingScreen) {
                        activeClient.resetVideoStreamState()
                        videoStreamResetNonce += 1
                        coroutineScope.launch(Dispatchers.IO) {
                            val sent = sendVideoConfiguration(activeClient, latestAppSettings, latestInputSessionId)
                            // The UI's connectionState can still read CONNECTED after
                            // the transport has actually died (idle timeout, OS network
                            // teardown while backgrounded). Without this, a failed send
                            // here left the screen stuck on "waiting for host" forever —
                            // no datagrams ever arrive to move VideoLinkMonitor forward.
                            if (!sent) {
                                withContext(Dispatchers.Main) {
                                    // UI는 CONNECTED지만 실제 send가 실패한 zombie 링크:
                                    // currentClient 가드를 우회해 force로 재-dial한다.
                                    autoReconnectRef.get()?.invoke(true)
                                }
                            }
                        }
                    } else if ((connectionState == ConnectionState.ERROR || connectionState == ConnectionState.CONNECTING) &&
                        reconnectJob?.isActive != true && ConnectionGuard.reconnectJob.get()?.isActive != true
                    ) {
                        /*
                         * 백그라운드에서 끊긴 뒤 복귀했을 때 재시작이 다시 걸리지 않는
                         * 구멍을 막는다.
                         * 변경 전 정책 - ON_RESUME 복구는 CONNECTED일 때(영상 재개 경로)
                         * 만 있었다. 홈으로 내려갔다 오는 동안 연결이 죽고 ① 재시도
                         * 5회가 소진돼 ERROR가 됐거나 ② CONNECTING인데 재시작 job이
                         * 죽어 있으면, 화면으로 돌아와도 아무 재시작도 걸리지 않아
                         * "연결중/오류만 떠 있는" 상태가 유지됐다.
                         * 변경 후 정책 - ERROR 또는 살아있는 재시작 job 없는
                         * CONNECTING으로 복귀하면 scheduleAutoReconnect를 다시
                         * 호출한다. job 활성 가드가 이중 실행을 막고, 마지막 연결
                         * 정보로 terminal-only 여부도 보존된다.
                         * 영향 범위 - 포그라운드 복귀 시점의 재시작 트리거만. 시도
                         * 횟수·백오프·수동 재연결 경로는 그대로다.
                         */
                        autoReconnectRef.get()?.invoke(true)
                    } else if (connectionState == ConnectionState.CONNECTED && activeClient != null) {
                        /*
                         * 터미널 전용 연결의 zombie 링크 감지(영상 경로의 실패-send
                         * 감지에 대응). 홈으로 내려가 있는 동안 QUIC가 idle timeout/
                         * 네트워크 teardown로 죽어도 프로세스가 얼어 있으면 state
                         * handler가 늦거나 아예 안 돌아, UI는 CONNECTED + repository는
                         * attached인 채 아무 복구도 일어나지 않는다(세션 화면이 입력
                         * 없는 정지 화면으로 남는다). 복귀 시점에 가벼운 terminal.list
                         * probe로 링크를 확인하고, 답이 없으면 force 재-dial한다.
                         * 변경 전 정책 - 터미널 전용 CONNECTED 링크는 ON_RESUME에서
                         * 아무 검사도 하지 않았다. 좀비 여부는 사용자가 키를 입력해
                         * 30초 TIMEOUT→onInputRejected→재연결을 기다려야 드러났다.
                         * 변경 후 정책 - 살아있는 호스트는 terminal.list에 1초 안에
                         * 답한다(라이브 기준, refreshTerminals 주석). 5초 안에 응답이
                         * 없으면(SEND_FAILED/TIMEOUT) 좀비로 판정해 강제 재연결한다.
                         * 오탐으로 살아있는 연결을 끊어도 transportEpoch 재attach로
                         * 세션은 자동 복구되므로, 복귀 시점 1회 probe는 안전하다.
                         * 영향 범위 - 터미널 전용 연결의 ON_RESUME probe만. 영상 경로,
                         * ERROR/CONNECTING 재시작, 사용자 입력 기반 복구는 그대로다.
                         *
                         * 변경 전 정책(2) - terminal.list가 5초 안에 답하지 않으면 끊었다. 이 답은
                         *   Mac의 터미널 런타임을 거치므로, 복귀하며 보낸 resync를 런타임이 붙들고
                         *   있으면(첫 화면 대기 3초) 살아 있는 연결도 끊겼다. 끊고 다시 붙으면
                         *   컨트롤러가 바뀌어 다음 입력이 CONTROLLER_STALE로 거절됐다. 위의
                         *   "오탐이어도 안전하다"는 전제가 틀렸다.
                         * 변경 후 정책(2) - 링크가 살았는지는 Host가 직접 답하는 핑으로 본다. 복귀
                         *   직전 3초 안에 퐁이 왔거나, 복귀 뒤 4초 안에 새 퐁이 오면 살아 있다.
                         *   둘 다 아닐 때만 종전처럼 terminal.list로 묻고, 그것도 실패하면 다시 건다.
                         * 변경 이유(2) - 사용자 보고: 채팅 입력까지는 되는데 엔터를 치면 끊긴다.
                         *   2026-11-09 06:54 S25 로그: 복귀 5초 뒤 probe 실패로 강제 재연결, 그 뒤
                         *   입력 거절.
                         * 영향 범위(2) - 이 probe가 연결을 끊는 조건만. 정말 죽은 링크는 퐁이 없으니
                         *   최대 4초 늦게, 종전과 같은 방법으로 다시 건다.
                         */
                        coroutineScope.launch(Dispatchers.IO) {
                            val repository = TerminalHub.repository
                            if (!repository.state.value.attached) return@launch
                            val resumedAt = SystemClock.elapsedRealtime()
                            // Pings go out every second; the network may only come back at resume.
                            var alive = resumedAt - activeClient.lastPongAtMs < 3_000L
                            while (!alive && SystemClock.elapsedRealtime() - resumedAt < 4_000L) {
                                delay(250)
                                alive = activeClient.lastPongAtMs >= resumedAt
                            }
                            if (!alive) {
                                alive = runCatching {
                                    repository.command("terminal.list", timeoutMs = 5_000)
                                }.isSuccess
                            }
                            Log.i(
                                "BeamLinkTerminal",
                                "resume probe: ${if (alive) "link alive" else "link dead, redialing"} " +
                                    "(last pong ${resumedAt - activeClient.lastPongAtMs} ms before resume)",
                            )
                            if (!alive) {
                                withContext(Dispatchers.Main) {
                                    autoReconnectRef.get()?.invoke(true)
                                }
                            }
                        }
                    }
                }
                else -> {}
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        // addObserver는 현재 상태까지의 이벤트를 동기로 재생하고 돌아온다.
        replayingCurrentState = false
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    fun connectToEndpoint(
        host: String,
        port: Int,
        fingerprint: String,
        pairingPayload: QRPayload?,
        terminalOnly: Boolean = false,
        userInitiated: Boolean = false,
        onResult: ((Boolean) -> Unit)? = null,
    ) {
        /*
         * 사용자 연결이 진행 중인 자동 연결에 밀려 버려지던 문제 (사용자 보고 2026-12-07 "Mac 2대: 터미널이 다른
         *   머신으로 뜨거나 안 붙음, 화면 연결이 가끔 안 됨")
         *
         * 변경 전 정책 - 다른 dial 이 진행 중이면 이 호출을 버렸다. 그 판정이 상태를 CONNECTING 으로 바꾼 뒤에
         *   있어 화면이 꼬였고, 시작 자동 재연결(마지막 Mac)이 돌던 중 다른 Mac 을 누르면 그 요청은 사라지고
         *   이전 Mac 이 붙었다.
         * 변경 후 정책 - 판정을 맨 앞으로 옮겨 버리는 경우 상태를 건드리지 않는다. 사용자가 누른 연결
         *   (userInitiated)은 버리지 않고 자동 재연결 루프를 멈춘 뒤, 진행 중인 dial 이 끝나면 바로 실행한다
         *   (대기는 최신 요청 하나). 자동 경로는 지금처럼 포기한다.
         * 변경 이유 - 동시 dial 금지(쌍둥이 연결 폭풍 방지)는 지키면서 사용자가 고른 Mac 이 이기게 한다.
         * 영향 범위 - 화면·터미널·QR·직접 입력 연결 버튼. 자동 재연결·알림 경로는 그대로.
         */
        if (!ConnectionGuard.connecting.compareAndSet(false, true)) {
            if (!userInitiated) {
                Log.w("BeamLinkClient", "connectToEndpoint skipped: another connect is in flight")
                onResult?.invoke(false)
                return
            }
            reconnectJob?.cancel()
            ConnectionGuard.reconnectJob.get()?.cancel()
            val request = ConnectionGuard.PendingConnect(host, port, fingerprint, pairingPayload, terminalOnly, onResult)
            ConnectionGuard.pendingUserConnect.getAndSet(request)?.onResult?.invoke(false)
            Log.i("BeamLinkClient", "connectToEndpoint queued: another connect is in flight, target=$host")
            // 기다리는 동안에도 허브에는 이 Mac 의 것만 보이게 한다.
            TerminalHub.claimMain(fingerprint)
            onTerminalOnlySessionChange(terminalOnly && pairingPayload == null)
            onStateChange(ConnectionState.CONNECTING)
            onErrorChange(null)
            // 그사이 dial 이 끝나 게이트가 풀렸으면 아무도 대기열을 비우지 않는다.
            if (!ConnectionGuard.connecting.get()) ConnectionGuard.drainPendingUserConnect()
            return
        }
        /*
         * 자동 재연결 사이에 사용자가 건 연결
         *
         * 변경 전 정책 - 다른 dial 이 도는 순간에만 자동 재연결을 멈췄다. 재시도 사이의 쉬는 시간에 누르면 자동
         *   재연결이 살아남아, 방금 붙은 사용자의 연결을 끊고 다시 걸 수 있었다.
         * 변경 후 정책 - 사용자가 건 연결은 언제나 자동 재연결을 멈추고 시작한다.
         * 변경 이유 - 워크스페이스가 스스로 다시 붙는 동안에도 화면 연결이나 다른 Mac 을 고를 수 있다.
         * 영향 범위 - 사용자가 시작한 연결의 시작 시점만.
         */
        if (userInitiated) {
            reconnectJob?.cancel()
            ConnectionGuard.reconnectJob.get()?.cancel()
        }
        // 다른 Mac 으로 가는 연결이면 주 연결의 목록을 그 Mac 의 것으로 바꾼다. 그 Mac 의 보조 연결은 여기서 물러나고,
        // 이전 Mac 은 그 연결이 닫힌 뒤 보조 연결로 돌아온다(TerminalHub.claimMain).
        ConnectionGuard.dialingMac = fingerprint
        TerminalHub.claimMain(fingerprint)
        // The connect path owns the mode: every normal 연결 resets to the
        // video-session flow; terminal entries pass terminalOnly=true.
        onTerminalOnlySessionChange(terminalOnly && pairingPayload == null)
        /*
         변경 전 정책 - 저장된 Mac에는 아무 증명 없이 다시 연결했다(Mac도 확인하지 않았다).
         변경 후 정책 - 페어링 때 받은 토큰이 있으면 연결 직후 DEVICE_AUTH로 보낸다. 토큰이
         없으면(토큰 도입 전 페어링, 토큰을 모르는 예전 Mac) 예전처럼 그냥 연결한다. 새 Mac은
         토큰 없는 연결을 "pairing_required"로 끊고, 폰은 QR 재스캔을 안내한다.
         변경 이유 - Mac의 신뢰 기기 차단·철회가 실제로 연결을 막게 하면서, 아직 업데이트하지
         않은 다른 Mac으로의 연결은 깨지 않기 위해서다.
         영향 범위 - 저장된 Mac으로의 모든 연결(화면·터미널·자동 재연결). QR 페어링 경로는
         승인 응답에서 토큰을 받는다.
        */
        val authToken = if (pairingPayload == null) deviceStorage.authTokenFor(fingerprint) else null
        /*
         * 페어링 승인 대기 안내 — 토큰이 없는 연결(수동 입력 첫 연결·QR 재스캔)은
         * 반드시 맥의 Approve 알럿을 거친다. 그동안 연결 중 화면에 "맥 승인 대기
         * 중" 안내를 보여 사용자가 맥을 보게 한다. 승인 완료·거절·실패 어느
         * 경로로 끝나든 해제한다(아래 각 종료 지점).
         */
        /*
         * 변경 전 정책 - QR 페어링과 토큰 없는 연결은 모두 "맥 승인 대기 중" 안내를 띄웠다.
         * 변경 후 정책 - 1회용 비밀이 있는 QR(알럿 없이 승인)과 페어링을 요청하지 않는 자동 연결은 띄우지 않는다.
         * 변경 이유 - 승인 알럿이 뜨지 않는 연결에서 Mac 을 보라고 안내하지 않게.
         * 영향 범위 - 연결 중 안내 문구만.
         */
        val expectsPairingApproval = if (pairingPayload != null) {
            pairingPayload.pairingSecret == null
        } else {
            authToken == null && userInitiated
        }
        onAwaitingPairingApprovalChange(expectsPairingApproval)
        onStateChange(ConnectionState.CONNECTING)
        onErrorChange(null)
        onSessionIdChange(null)

        val mainHandler = Handler(Looper.getMainLooper())
        val candidates = connectionCandidates(host, pairingPayload)
        var lastError: Exception? = null
        // 살아있는 기존 연결을 메인 스레드에서 고정 — launch 안에서 teardown에 쓴다.
        val previousClient = client
        // 동시 dial 금지 게이트는 함수 맨 앞에서 잡았다(위 블록 주석).

        fun saveConnectionRecord(
            deviceName: String,
            address: String,
            tailscaleHost: String? = null,
            savedPort: Int = port,
        ) {
            deviceStorage.saveDevice(
                PairedDevice(
                    deviceName = deviceName,
                    macAddress = address,
                    fingerprint = fingerprint,
                    lastConnectedAt = System.currentTimeMillis(),
                    isTrusted = false,
                    tailscaleHost = tailscaleHost,
                    port = savedPort,
                )
            )
            mainHandler.post { onRefreshDevices() }
        }

        /*
         * dial 범위 ("화면 연결을 한 번 해야 터미널 연결이 제대로 된다")
         *
         * 변경 전 정책 - dial 을 MainContent 의 rememberCoroutineScope 에서 돌렸다. 터미널 버튼은 연결을 걸자마자
         *   터미널 화면으로 넘어가고, 그때 MainContent 가 다른 자리에서 새로 만들어져 진행 중인 dial 이 취소됐다
         *   (S25 로그: 고른 Mac 으로의 Connecting 이 한 번도 없음).
         * 변경 후 정책 - dial 은 프로세스 범위(ConnectionGuard.dialScope)에서 돈다. 화면 경로가 바뀌어도 끝까지
         *   가고, 결과는 지금처럼 메인 스레드로 알린다.
         * 변경 이유 - 사용자가 고른 Mac 으로의 연결이 화면 전환 때문에 사라지면 안 된다.
         * 영향 범위 - 모든 connectToEndpoint 호출의 dial 수명. 연결 순서·가드·결과 전달은 그대로.
         */
        ConnectionGuard.dialScope.launch {
        try {
        /*
         * 변경 전 정책 - 기존 클라이언트를 끊지 않은 채 새 클라이언트를 바로
         * 연결했다. 터미널 전용 연결이 살아있는 상태(뒤로가기 외 경로: 설정·진단
         * 왕복, 허브 스위처, 주소 표기 불일치로 재사용 판정이 안 된 경우)에서
         * 화면 연결을 하면, 호스트는 단일 클라이언트 설계라 연결을 교체하고
         * 기존 연결의 종료 이벤트가 새 연결의 CONNECTED 공개와 메인 큐에서
         * 경합해 detach·자동 재연결이 꼬였다. 호스트 쪽 HELLO reset 태스크가
         * START_VIDEO 뒤에 실행되면 캡처까지 멈췄다 — "연결 전환 시 불안정".
         * 변경 후 정책 - 새 연결 시도 전에 기존 클라이언트를 먼저 정리한다.
         * 명시적 종료로 표시(userInitiatedDisconnect)돼 늦은 종료 이벤트가
         * 재연결을 유발하지 않고, 전환은 락/절전을 유발하지 않는다. 자동
         * 재연결 경로는 이미 자체 teardown을 하므로 여기선 no-op다. 정리 시에는
         * DISCONNECT 메시지를 보내지 않는다(sendDisconnectMessage=false) —
         * 죽어가는 연결에 실린 DISCONNECT가 호스트 큐에 남았다가 새 연결
         * 채택 뒤 소비되면 현재 연결이 해제된다(전환 직후 끊김·대기).
         * 영향 범위 - 진입 시 살아있는 연결이 있을 때만. 최초 연결·페어링·
         * 재시도 경로는 변화 없다.
         */
        if (previousClient != null) {
            disconnectClientAsync(
                previousClient,
                targetState = ConnectionState.CONNECTING,
                lockScreen = false,
                sleepDisplay = false,
                sendDisconnectMessage = false,
            )
        }
        // Direct candidates first. If every one fails and we know the host's
        // fingerprint, mDNS gives one more round with its current address —
        // this is what makes a Mac whose IP changed reachable without
        // re-pairing.
        var attemptCandidates = candidates
        var rediscoveryAttempted = false
        var pairingRejected = false
        while (true) {
        for (candidate in attemptCandidates) {
            val candidatePort = candidate.portOverride ?: port
            val nextClient = MsQuicClient()
            nextClient.terminalOnly = terminalOnly && pairingPayload == null
            // QR 페어링(payload 있음)과 수동 입력 토큰 없는 첫 연결(아래
            // connect 루프의 PAIRING_REQUEST 경로) 모두 PAIRING_RESPONSE를
            // 기다린다. 예전 값 `pairingPayload == null`은 수동 경로의 응답을
            // 무시해 승인이 와도 latch가 영영 풀리지 않았다.
            val pairingCompleted = AtomicBoolean(false)
            val pairingLatch = CountDownLatch(1)
            val pairingResult = AtomicReference<PairingAttemptResult?>()
            /*
             * 변경 전 정책 - unexpected QUIC shutdown 뒤 old TerminalRepository sender를
             * 그대로 둔 채 auto reconnect만 예약했다. 그 사이 refresh/resize/context가
             * 이미 닫힌 control stream에 보내져 SEND_FAILED를 terminal hub에 표시했다.
             * 변경 후 정책 - 현재 published client의 drop을 먼저 repository.detach로
             * epoch 무효화한 뒤 reconnect한다. 새 client attach 전에는 terminal command를
             * 보낼 sender가 없다.
             * 변경 이유 - 대용량 transfer 또는 Host restart 직후 stale transport 오류가
             * controller/terminal list UI 오류로 번지는 것을 차단하기 위해서다.
             * 영향 범위 - unexpected disconnect/reconnect만. explicit disconnect와
             * normal connected command path, terminal persistence는 유지된다.
             */
            nextClient.setStateHandler { transportState ->
                // Unexpected mid-session drop (host sleep, Wi-Fi loss, idle
                // timeout): surface it and start auto-reconnect. Intentional
                // disconnects set userInitiatedDisconnect first, and failures
                // during connect never publish this client as active.
                if (transportState != TransportState.DISCONNECTED && transportState != TransportState.FAILED) {
                    return@setStateHandler
                }
                if (nextClient.userInitiatedDisconnect) return@setStateHandler
                mainHandler.post {
                    // 전역 소유 판정: 이 client가 아직 프로세스의 '현재 연결'일 때만
                    // detach·재시작한다. 화면 전환으로 파괴된 composition의 핸들러가
                    // 좀비 연결의 늦은 종료 이벤트를 받아 살아있는 연결을 끊고 재연결
                    // 폭풍을 일으킨 일을 막는다(로그: 47초간 6개 연결 생성 확인).
                    if (ConnectionGuard.currentClient === nextClient) {
                        ConnectionGuard.currentClient = null
                        TerminalHub.repository.detach()
                        if (reconnectJob?.isActive != true && ConnectionGuard.reconnectJob.get()?.isActive != true) {
                            /*
                             * 변경 전 정책 - force=false로 불렀다. 이 시점의 화면 상태는 아직
                             *   CONNECTED라 scheduleAutoReconnect의 가드에 걸려 재연결이 돌지 않았다.
                             * 변경 후 정책 - force=true. 방금 현재 연결이 죽은 것을 확인했으므로
                             *   "정말 dead일 때"에 해당한다.
                             * 변경 이유 - 연결이 끊긴 채 앱을 나갔다 와야만 복구됐다.
                             * 영향 범위 - 현재 연결이 예기치 않게 끊긴 경우만. 오래된 연결의 늦은
                             *   종료와 사용자가 끊은 연결은 위 조건에서 걸러진다.
                             */
                            autoReconnectRef.get()?.invoke(true)
                        }
                    }
                }
            }
            // Terminal workspace: route frames off the 0x03 stream and bind
            // the command sender. Detach happens on disconnect; engines keep
            // their parsed screens across reconnects (guide §37).
            nextClient.setTerminalFrameHandler { frame -> TerminalHub.repository.onTerminalFrame(frame) }
            // NOTE: repository.attach deliberately happens on connect SUCCESS
            // below, not here. Attaching at creation marked the hub connected
            // while the connect was still in flight; sendControlMessage then
            // threw checkConnected and commands hung until the 30s timeout —
            // the endless spinner on first entry.
            nextClient.onProtocolHandshakeTimeout = {
                // Reached when the host never answers our opening frames —
                // the observable symptom of a stale (pre-v3) Mac host.
                onErrorChange(context.getString(R.string.connect_host_no_response))
                onStateChange(ConnectionState.ERROR)
                disconnectClient(nextClient)
            }
            nextClient.setControlMessageHandler { message ->
                if (message.type == ControlMessageType.TERMINAL_RESPONSE ||
                    message.type == ControlMessageType.TERMINAL_EVENT
                ) {
                    TerminalHub.repository.onControlMessage(message)
                    return@setControlMessageHandler
                }
                when (message.type) {
                    ControlMessageType.HELLO -> {
                        if (message.sessionId != null) {
                            mainHandler.post {
                                onSessionIdChange(message.sessionId)
                                readyForMonitorSelect = false
                            }
                            // The host sends HELLO the moment a link is up and
                            // the HELLO -> VIDEO_CONFIG exchange is what keeps
                            // the connection alive (idle timeout otherwise:
                            // a skipped handshake meant terminal-only links
                            // died at 30s with 'transport_shutdown'). Always
                            // answer it; only START_VIDEO is gated. Reads the
                            // client's own flag — the connect is async and
                            // composition snapshots of the mode can be stale.
                            sendVideoConfiguration(
                                nextClient,
                                appSettings,
                                message.sessionId,
                                startVideo = !nextClient.terminalOnly,
                            )
                        }
                    }
                    ControlMessageType.PAIRING_RESPONSE -> {
                        if (pairingCompleted.compareAndSet(false, true)) {
                            pairingResult.set(
                                if (message.accepted == false) {
                                    PairingAttemptResult.Rejected(message.message ?: "Pairing rejected")
                                } else {
                                    PairingAttemptResult.Accepted(message.deviceName ?: pairingPayload?.name ?: "BeamLink Host", message.authToken)
                                }
                            )
                            pairingLatch.countDown()
                        }
                    }
                    ControlMessageType.PAIRING_REJECT -> {
                        if (pairingCompleted.compareAndSet(false, true)) {
                            pairingResult.set(PairingAttemptResult.Rejected(message.reason ?: "Pairing rejected"))
                            pairingLatch.countDown()
                        }
                    }
                    ControlMessageType.DISCONNECT -> {
                        // The Mac ended the session on purpose — most often
                        // because someone touched its keyboard or mouse while
                        // the screen was hidden. Reconnecting would fight the
                        // person sitting at it, so this marks the drop as
                        // intentional to keep auto-reconnect out of it, then
                        // leaves the control screen with an explanation.
                        nextClient.markHostInitiatedDisconnect()
                        val notice = context.getString(
                            when (message.reason) {
                                "host_local_input" -> R.string.host_ended_local_input
                                "pairing_required" -> R.string.host_ended_pairing_required
                                "device_revoked" -> R.string.host_ended_device_revoked
                                "device_blocked" -> R.string.host_ended_device_blocked
                                else -> R.string.host_ended
                            }
                        )
                        // The Mac no longer accepts this phone's token: forget it
                        // so the next connect asks for a fresh pairing.
                        if (message.reason == "pairing_required" || message.reason == "device_revoked") {
                            deviceStorage.clearAuthToken(fingerprint)
                        }
                        mainHandler.post {
                            Toast.makeText(context, notice, Toast.LENGTH_LONG).show()
                            // Someone took the Mac back: its screen is theirs, the terminal goes on.
                            if (message.reason == "host_local_input" && !nextClient.terminalOnly) {
                                endScreenLink(nextClient)
                            } else {
                                disconnectClient(nextClient)
                            }
                        }
                    }
                    ControlMessageType.AUDIO_CONFIG -> {
                        if (message.sessionId != null) {
                            mainHandler.post { onSessionIdChange(message.sessionId) }
                        }
                        // Ignore the format unless the user opted in; building
                        // the pipeline means creating a MediaCodec and an
                        // AudioTrack for audio that would never be played.
                        if (!latestAppSettings.audioEnabled) return@setControlMessageHandler
                        nextClient.configureAudio(
                            AudioConfig(
                                sampleRate = message.sampleRate?.toInt() ?: 48_000,
                                channels = message.channelCount ?: 2,
                                bitrateBps = message.targetBitrateBps ?: 128_000,
                                codec = AudioCodec.fromWireValue(message.codec),
                            )
                        )
                    }
                    ControlMessageType.VIDEO_CONFIG -> {
                        if (message.sessionId != null) {
                            mainHandler.post { onSessionIdChange(message.sessionId) }
                        }
                        // 잠든 Mac 깨우기용 주소(새 Mac 만 보낸다)를 이 Mac 기록에 남긴다.
                        message.wakeMac?.let { deviceStorage.setWakeMacs(fingerprint, it) }
                        val codec = videoCodecFromWireValue(message.codec) ?: appSettings.preferredCodec
                        val nextProfile = DecoderProfile(
                            width = message.defaultWidth ?: appSettings.videoWidth,
                            height = message.defaultHeight ?: appSettings.videoHeight,
                            fps = message.defaultFps ?: appSettings.videoFps,
                            codec = codec,
                        )
                        mainHandler.post {
                            val profileChanged = activeDecoderProfile != nextProfile
                            activeDecoderProfile = nextProfile
                            if (profileChanged) {
                                nextClient.resetVideoStreamState()
                                videoStreamResetNonce += 1
                            }
                        }
                        Log.d("BeamLinkVideo", "Video config received: ${nextProfile.label}")
                    }
                    ControlMessageType.TEXT_FOCUS_CHANGED -> {
                        mainHandler.post { remoteTextInputFocused = message.textFocused == true }
                    }
                    ControlMessageType.CLIPBOARD_VALUE -> {
                        val text = message.clipboardText ?: ""
                        val requestId = message.requestId
                        mainHandler.post {
                            val wasRequested = requestId != null && requestId == pendingClipboardRequestId
                            pendingClipboardRequestId = null
                            val clipboardResult = syncAndroidClipboardText(context, text)
                            lastRemoteClipboardText = clipboardResult.fallbackText
                            if (!clipboardResult.primaryClipVerified) {
                                Log.w("BeamLinkClient", "Remote clipboard primary clip read-back failed; scheduling retry")
                                retryAndroidClipboardSync(mainHandler, context, text) { retriedText ->
                                    lastRemoteClipboardText = retriedText
                                }
                            }
                            if (wasRequested) {
                                Toast.makeText(
                                    context,
                                    if (clipboardResult.primaryClipVerified) "Clipboard fetched" else "Clipboard fetched (retrying)",
                                    Toast.LENGTH_SHORT,
                                ).show()
                            }
                        }
                    }
                    ControlMessageType.CLIPBOARD_ERROR -> {
                        val requestId = message.requestId
                        mainHandler.post {
                            if (requestId != null && requestId == pendingClipboardRequestId) {
                                pendingClipboardRequestId = null
                            }
                            Toast.makeText(context, message.errorMessage ?: "Clipboard failed", Toast.LENGTH_SHORT).show()
                        }
                    }
                    ControlMessageType.MONITOR_LIST -> {
                        val snapshot = message.monitors?.map { it.toRemoteMonitorInfo() }?.filterNotNull()
                        if (!snapshot.isNullOrEmpty()) {
                            mainHandler.post {
                                readyForMonitorSelect = true
                                onMonitorsChange(snapshot)
                                // Default is always the primary monitor. Reusing
                                // the previous session's pick is opt-in via
                                // rememberLastMonitor, not the fallback behaviour.
                                val primaryPick = snapshot.firstOrNull { it.selected }?.id
                                    ?: snapshot.firstOrNull { it.primary }?.id
                                    ?: snapshot.firstOrNull { it.id != ControlMessage.ALL_MONITORS_ID }?.id
                                val rememberedStillPresent = selectedMonitorId != null &&
                                    snapshot.any { it.id == selectedMonitorId }
                                if (!(latestAppSettings.rememberLastMonitor && rememberedStillPresent)) {
                                    onSelectedMonitorIdChange(primaryPick)
                                }
                            }
                        } else {
                            if (message.monitorId == ControlMessage.ALL_MONITORS_ID) return@setControlMessageHandler
                            message.toRemoteMonitorInfo()?.let { monitor ->
                                mainHandler.post {
                                    val currentMonitors = monitors
                                    val updated = (currentMonitors.filterNot { it.id == monitor.id } + monitor)
                                        .sortedBy { it.name }
                                    onMonitorsChange(updated)
                                    if (monitor.selected || selectedMonitorId == null) {
                                        onSelectedMonitorIdChange(monitor.id)
                                    }
                                }
                            }
                        }
                    }
                    ControlMessageType.MONITOR_SELECTED -> {
                        message.monitorId?.let { monitorId ->
                            mainHandler.post {
                                nextClient.resetVideoStreamState()
                                videoStreamResetNonce += 1
                                onSelectedMonitorIdChange(monitorId)
                                val currentMonitors = monitors
                                val updated = currentMonitors.map { it.copy(selected = it.id == monitorId) }
                                onMonitorsChange(updated)
                            }
                        }
                    }
                    ControlMessageType.MONITOR_ERROR -> {
                        mainHandler.post {
                            Toast.makeText(context, message.errorMessage ?: "Monitor switch failed", Toast.LENGTH_SHORT).show()
                        }
                    }
                    ControlMessageType.FILE_LIST_RESPONSE -> {
                        val responseId = message.requestId
                        mainHandler.post {
                            nextClient.expectedListRequestId = null
                            // Match against the live pending id. Comparing to a
                            // @Volatile field on the client raced with the
                            // request that set it, so a valid reply could be
                            // dropped and the listing spun forever.
                            updateFileExplorerState { state ->
                                if (responseId != null && state.pendingRequestId != null &&
                                    responseId != state.pendingRequestId
                                ) {
                                    return@updateFileExplorerState state
                                }
                                state.copy(
                                    pendingRequestId = null,
                                    loading = false,
                                    error = null,
                                    currentDir = message.directoryPath ?: state.currentDir,
                                    entries = message.fileEntries ?: emptyList(),
                                )
                            }
                        }
                    }
                    ControlMessageType.FILE_LIST_ERROR -> {
                        val responseId = message.requestId
                        mainHandler.post {
                            nextClient.expectedListRequestId = null
                            updateFileExplorerState { state ->
                                if (responseId != null && state.pendingRequestId != null &&
                                    responseId != state.pendingRequestId
                                ) {
                                    return@updateFileExplorerState state
                                }
                                state.copy(
                                    loading = false,
                                    error = message.errorMessage ?: "Listing failed",
                                    pendingRequestId = null,
                                )
                            }
                            val errMsg = message.errorMessage ?: "Listing failed"
                            if (errMsg.contains("blocked for protected system path", ignoreCase = true)) {
                                Toast.makeText(context, context.getString(R.string.root_path_blocked), Toast.LENGTH_LONG).show()
                            } else {
                                Toast.makeText(context, context.getString(R.string.list_folder_failed, errMsg), Toast.LENGTH_LONG).show()
                            }
                        }
                    }
                    ControlMessageType.FILE_DOWNLOAD_BEGIN -> {
                        // Informational; chunks drive progress and the client owns
                        // the destination stream opened when the request was sent.
                    }
                    ControlMessageType.FILE_TRANSFER_COMPLETE -> {
                        // Downloads resolve on their END_OF_FILE chunk; uploads
                        // resolve here, because only the host knows whether the
                        // bytes actually landed on disk.
                        val doneId = message.requestId
                        // Stops the client's fallback timer from firing a second toast.
                        doneId?.let { nextClient.noteUploadConfirmed(it) }
                        mainHandler.post {
                            // Read the row inside the update: this handler is
                            // installed once per client, so `fileExplorerState`
                            // captured here is a stale snapshot and the row was
                            // never found — the progress bar stayed up and no
                            // toast appeared.
                            var uploadName: String? = null
                            updateFileExplorerState { state ->
                                val row = doneId?.let { id ->
                                    state.downloads.firstOrNull { it.transferId == id }
                                }
                                if (row == null || !row.isUpload) return@updateFileExplorerState state
                                uploadName = row.name
                                state.copy(
                                    downloads = state.downloads.filterNot { it.transferId == doneId },
                                    refreshRequested = true,
                                )
                            }
                            uploadName?.let { name ->
                                Toast.makeText(context, context.getString(R.string.upload_done_named, name), Toast.LENGTH_SHORT).show()
                            }
                        }
                    }
                    ControlMessageType.FILE_OPERATION_RESULT -> {
                        val opId = message.requestId
                        val succeeded = message.transferStatus == "ok"
                        val reason = message.errorMessage
                        val count = message.resultPaths?.size ?: 0
                        mainHandler.post {
                            val operation = opId?.let { pendingOperations.remove(it) }
                            updateFileExplorerState { state ->
                                state.copy(
                                    operationPending = false,
                                    // A successful operation changes what is on
                                    // disk, so the listing has to be re-read.
                                    refreshRequested = if (succeeded) true else state.refreshRequested,
                                    selected = if (succeeded) emptySet() else state.selected,
                                    // Both paste kinds consume the clipboard.
                                    // Leaving it after a copy kept the bar up
                                    // and let the same paste run again.
                                    clipboard = if (succeeded && (operation == FileOperation.MOVE || operation == FileOperation.COPY)) {
                                        null
                                    } else {
                                        state.clipboard
                                    },
                                )
                            }
                            val label = context.getString(
                                when (operation) {
                                    FileOperation.RENAME -> R.string.rename
                                    FileOperation.DELETE -> R.string.delete
                                    FileOperation.COPY -> R.string.copy
                                    FileOperation.MOVE -> R.string.move
                                    FileOperation.CREATE_DIRECTORY -> R.string.file_op_create_folder
                                    FileOperation.CREATE_FILE -> R.string.file_op_create_file
                                    FileOperation.WRITE_FILE -> R.string.file_op_save_file
                                    null -> R.string.file_op_generic
                                }
                            )
                            val text = if (succeeded) {
                                if (count > 1) context.resources.getQuantityString(R.plurals.file_op_done_count, count, label, count)
                                else context.getString(R.string.file_op_done, label)
                            } else {
                                reason?.let { context.getString(R.string.file_op_failed_reason, label, it) }
                                    ?: context.getString(R.string.file_op_failed, label)
                            }
                            Toast.makeText(context, text, Toast.LENGTH_SHORT).show()
                        }
                    }
                    ControlMessageType.FILE_TRANSFER_ERROR -> {
                        val failedId = message.requestId
                        mainHandler.post {
                            if (failedId != null) {
                                nextClient.cancelDownload(failedId)
                                // Stops the sender loop if this was an upload.
                                nextClient.cancelUpload(failedId)
                                updateFileExplorerState { state ->
                                    state.copy(downloads = state.downloads.filterNot { it.transferId == failedId })
                                }
                            }
                            Toast.makeText(context, message.errorMessage ?: context.getString(R.string.transfer_error), Toast.LENGTH_SHORT).show()
                        }
                    }
                    ControlMessageType.ERROR -> {
                        mainHandler.post {
                            onErrorChange(message.message ?: message.reason ?: "Remote error")
                            if (message.fatal == true) {
                                onClientChange(null)
                                onSessionIdChange(null)
                                onStateChange(ConnectionState.ERROR)
                                coroutineScope.launch(Dispatchers.IO) { nextClient.disconnect() }
                            }
                        }
                    }
                    else -> Unit
                }
            }

            try {
                Log.d("BeamLinkClient", "Connecting to ${candidate.host}:$candidatePort (${candidate.label})")
                nextClient.connect(ManualEndpoint(candidate.host, candidatePort, fingerprint))
            } catch (error: Exception) {
                lastError = error
                runCatching { nextClient.disconnect() }
                Log.w("BeamLinkClient", "Connection failed for ${candidate.host}:$candidatePort (${candidate.label})", error)
                continue
            }

            if (pairingPayload == null) {
                // The link can die between connect() returning and these first
                // sends, and sendControlMessage throws when it does. Unguarded
                // that escaped the connect coroutine and killed the process,
                // which is why an unstable reconnect sometimes read as a crash.
                // Only report CONNECTED once the opening messages are out.
                /*
                 * 변경 전 정책 - runCatching.isSuccess만 성공 판정했다.
                 * sendVideoConfiguration은 전송 실패를 잡아 false를 반환하므로,
                 * terminal-only(HOST_WAKE 생략)에서는 초기 VIDEO_CONFIG 전송이
                 * 실패해도 opened=true로 CONNECTED/attach까지 진행할 수 있었다.
                 * 변경 후 정책 - Boolean 결과를 opened에 반영한다. false면 기존
                 * 실패/다음 후보 경로로 진행한다.
                 * 영향 범위 - 초기 handshake 성공 판정만. 정상 전송 순서, 재시도
                 * 정책, 화면 모드의 HOST_WAKE 실패 처리는 그대로다.
                 */
                val opened = runCatching {
                    // Prove which paired phone this is before anything else;
                    // the Mac holds every other message until it checks this.
                    if (authToken != null) {
                        nextClient.sendControlMessage(
                            ControlMessage(type = ControlMessageType.DEVICE_AUTH, authToken = authToken)
                        )
                    } else if (!userInitiated) {
                        /*
                         * 자동 연결은 페어링을 요청하지 않는다
                         *
                         * 변경 전 정책 - 토큰이 없으면 자동 재연결·화면 복귀 복구·터미널 새로고침 같은 사용자가
                         *   시작하지 않은 연결도 PAIRING_REQUEST를 보냈다. 승인을 요구하는 Mac에는 재연결마다
                         *   승인 알럿이 떴고, 연결은 승인될 때까지 막혔다가 실패했다.
                         * 변경 후 정책 - 사용자가 시작한 연결(기기 누르기·수동 입력·깨우기·QR)만 페어링을
                         *   요청한다. 그 밖의 연결은 요청 없이 "다시 등록 필요"로 끝내고 다른 주소·mDNS도
                         *   돌지 않는다.
                         * 변경 이유 - 사용자가 아무것도 하지 않았는데 Mac에 알럿이 뜨지 않게.
                         * 영향 범위 - 토큰 없는 저장 기기(토큰 도입 전 기록·Mac이 등록을 지운 기기)의 자동
                         *   연결만. 기기를 누르면 지금처럼 페어링 요청이 간다.
                         */
                        pairingRejected = true
                        throw IllegalStateException(context.getString(R.string.connect_register_again))
                    } else {
                        /*
                         * 변경 전 정책 - 토큰이 없으면(수동 입력 첫 연결) 아무 인증
                         *   메시지도 보내지 않고 핸드셰이크로 넘어갔다. 페어링 승인을
                         *   요구하는 Mac(--require-pairing-approval)은 인증 전 메시지를
                         *   10초간 붙잡다가 pairing_required로 끊어, 폰에는 "이 맥에
                         *   등록되지 않은 기기"만 남았다(2026-10-31 실기기 로그 확인).
                         * 변경 후 정책 - 토큰이 없으면 DEVICE_AUTH 대신
                         *   PAIRING_REQUEST를 보내고 승인(토큰 수령)을 기다린 뒤
                         *   핸드셰이크를 계속한다. 승인되면 이 기기 레코드에 토큰을
                         *   저장해 다음 연결부터는 DEVICE_AUTH로 즉시 인증된다.
                         *   거절·시간 초과면 이 후보는 실패 처리한다. 토큰 절차가
                         *   없는 구형 Mac도 페어링 요청을 자동 승인하므로 그대로
                         *   동작한다.
                         * 영향 범위 - 저장된 토큰 없이 거는 연결 시도만. 토큰이 있는
                         *   재접속과 QR 스캔 페어링 경로는 불변.
                         */
                        nextClient.sendControlMessage(createPairingRequest(context))
                        /*
                         * 수동 경로의 거절·저장
                         *
                         * 변경 전 정책 - Mac의 거절과 응답 없음을 구분하지 않고 둘 다 다음 주소 후보·mDNS
                         *   재탐색으로 넘어가 같은 Mac에 페어링을 다시 요청했다. 승인되면 실제로 붙은 후보
                         *   주소(mDNS 주소일 수 있다)로 기록을 덮어썼다.
                         * 변경 후 정책 - 거절이면 그 사유로 바로 끝내고 남은 후보·mDNS를 건너뛴다. 응답이
                         *   없을 때만 다음 후보로 넘어간다. 승인되면 연결 기록과 같은 주소 규칙(mDNS로 찾은
                         *   주소만 바꾼다)으로 기존 기록을 갱신한다(별칭·Tailscale 주소·깨우기 주소는 병합으로 남는다).
                         * 변경 이유 - 거절했는데 다른 주소로 승인 창이 또 뜨고, 다시 등록하면 기록이 바뀌던 결함.
                         * 영향 범위 - 토큰 없이 사용자가 시작한 연결만. QR 경로는 이미 같은 규칙이다.
                         */
                        when (val result = awaitPairingResult(pairingLatch, pairingResult, PAIRING_TIMEOUT_MS)) {
                            is PairingAttemptResult.Accepted -> {
                                val pairedAddress = if (candidate.portOverride != null) candidate.host else host
                                deviceStorage.saveDevice(
                                    PairedDevice(
                                        deviceName = result.deviceName,
                                        macAddress = pairedAddress,
                                        fingerprint = fingerprint,
                                        lastConnectedAt = System.currentTimeMillis(),
                                        isTrusted = false,
                                        port = candidatePort,
                                        authToken = result.authToken,
                                    )
                                )
                            }
                            is PairingAttemptResult.Rejected -> {
                                pairingRejected = true
                                runCatching { nextClient.disconnect() }
                                Log.w("BeamLinkClient", "Pairing rejected by the Mac at ${candidate.host}:$candidatePort (${candidate.label}): ${result.reason}")
                                throw IllegalStateException(result.reason)
                            }
                            is PairingAttemptResult.TimedOut -> {
                                runCatching { nextClient.disconnect() }
                                throw IllegalStateException(context.getString(R.string.connect_approval_timeout))
                            }
                        }
                    }
                    // The handshake (HELLO -> VIDEO_CONFIG exchange) runs for
                    // EVERY connect: it is also the keepalive. Only START_VIDEO
                    // (and HOST_WAKE, which exists to wake a dark display for
                    // watching) are skipped on terminal-only links.
                    sendVideoConfiguration(
                        nextClient,
                        appSettings,
                        sessionId = null,
                        startVideo = !terminalOnly,
                    ).also { configured -> check(configured) { "VIDEO_CONFIG send failed" } }
                    if (!terminalOnly) {
                        nextClient.sendControlMessage(ControlMessage(type = ControlMessageType.HOST_WAKE))
                    }
                }.onFailure { error ->
                    lastError = Exception(error.message ?: context.getString(R.string.connect_init_failed), error)
                    Log.w("BeamLinkClient", "Post-connect handshake failed for ${candidate.host}:$candidatePort", error)
                }.isSuccess
                if (!opened) {
                    runCatching { nextClient.disconnect() }
                    // The Mac said no (or this connect may not ask): every other address is the same Mac.
                    if (pairingRejected) break
                    continue
                }
                // A rediscovered host replaces the stale stored address so the
                // next connect goes straight there.
                // Only the reconnect path arms the watchdog: first pairing
                // legitimately waits on the Mac approval dialog (unbounded).
                nextClient.startProtocolHandshakeWatchdog()
                val savedAddress = if (candidate.portOverride != null) candidate.host else host
                saveConnectionRecord(savedAddress, savedAddress, savedPort = candidatePort)
                // 마지막 성공 연결이 이긴다: 직전에 성공해 공개된 연결(경합으로
                // 남은 쌍둥이)이 있으면 먼저 조용히 닫는다(detach가 뒤따르므로
                // attach보다 앞서야 한다). 안 그러면 client가 죽은 쌍둥이를
                // 가리켜 명령이 전부 죽은 연결로 나간다("터미널 연결 안됨").
                ConnectionGuard.currentClient?.takeIf { it !== nextClient }?.let { stale ->
                    ConnectionGuard.currentClient = null
                    disconnectClientAsync(
                        stale,
                        targetState = ConnectionState.CONNECTING,
                        lockScreen = false,
                        sleepDisplay = false,
                        sendDisconnectMessage = false,
                    )
                }
                TerminalHub.repository.attach(
                    sender = TerminalRepository.CommandSender { message ->
                        // No runCatching here: a failed send must surface as an
                        // immediate command error, never a silent hang.
                        nextClient.sendControlMessage(message)
                    },
                    client = nextClient,
                    hostFingerprint = fingerprint,
                )
                ConnectionGuard.currentClient = nextClient
                // 새 연결이 채택되면 오래된 종료 확인 팝업은 치운다: 팝업이 열린
                // 사이 재연결이 성공하면, 답변이 새 연결을 끊지도 유령 팝업이
                // 남지도 않아야 한다.
                pendingDisconnectClient = null
                mainHandler.post {
                    onLastConnectionSaved(candidate.host, candidatePort, fingerprint)
                    onClientChange(nextClient)
                    onStateChange(ConnectionState.CONNECTED)
                }
                onAwaitingPairingApprovalChange(false)
                Log.d("BeamLinkClient", "Connected to ${candidate.host}:$candidatePort (${candidate.label})")
                onResult?.invoke(true)
                return@launch
            } else {
                val requestSent = runCatching {
                    // 화면 QR 의 1회용 비밀을 돌려준다 — 맞으면 Mac 이 알럿 없이 승인한다.
                    nextClient.sendControlMessage(createPairingRequest(context, pairingPayload.pairingSecret))
                }.onFailure { error ->
                    lastError = Exception(error.message ?: context.getString(R.string.connect_pairing_send_failed), error)
                    Log.w("BeamLinkClient", "Pairing request send failed for ${candidate.host}:$candidatePort", error)
                }.isSuccess
                if (!requestSent) {
                    runCatching { nextClient.disconnect() }
                    continue
                }
                when (val result = awaitPairingResult(pairingLatch, pairingResult, PAIRING_TIMEOUT_MS)) {
                    is PairingAttemptResult.Accepted -> {
                        val device = PairedDevice(
                            deviceName = result.deviceName,
                            macAddress = pairingPayload.host,
                            fingerprint = pairingPayload.fingerprint,
                            lastConnectedAt = System.currentTimeMillis(),
                            isTrusted = false,
                            tailscaleHost = pairingPayload.tailscaleHost,
                            port = pairingPayload.port,
                            authToken = result.authToken,
                        )
                        deviceStorage.saveDevice(device)
                        /*
                         * 변경 전 정책 - 승인 경로는 client/CONNECTED만 publish하고
                         * 반환했다. TerminalHub.repository.attach는 non-pairing
                         * 성공 경로에만 있어, 최초 페어링 직후 터미널 진입 시
                         * sender가 없어 `terminal transport not attached`가
                         * 발생할 수 있었다(별도 재접속으로만 복구).
                         * 변경 후 정책 - publish 전에 non-pairing 경로와 동일한
                         * terminal binding을 수행한다. 인증(페어링 승인)이 끝난
                         * 뒤에만 붙는다는 조건은 원래대로 유지한다.
                         * 영향 범위 - 최초 페어링 성공 경로의 터미널 사용 가능
                         * 여부만. 승인/거절 절차, 화면 시작 정책, 일반 재접속
                         * binding, 중복 attach 방지(epoch)는 그대로다.
                         */
                        TerminalHub.repository.attach(
                            sender = TerminalRepository.CommandSender { message ->
                                nextClient.sendControlMessage(message)
                            },
                            client = nextClient,
                            hostFingerprint = fingerprint,
                        )
                        /*
                         * 변경 전 정책 - 페어링 연결은 ConnectionGuard.currentClient로
                         *   등록되지 않았다. state handler는 currentClient일 때만 끊김을
                         *   처리하므로, 막 페어링한 연결이 끊기면 자동 재연결이 안 걸렸다.
                         * 변경 후 정책 - 일반 연결 경로와 같이 현재 연결로 등록한다.
                         * 영향 범위 - 최초 페어링 직후 연결의 끊김 복구만.
                         */
                        ConnectionGuard.currentClient = nextClient
                        mainHandler.post {
                            onLastConnectionSaved(pairingPayload.host, pairingPayload.port, fingerprint)
                            onRefreshDevices()
                            onClientChange(nextClient)
                            onStateChange(ConnectionState.CONNECTED)
                            onErrorChange(null)
                        }
                        onAwaitingPairingApprovalChange(false)
                        runCatching {
                            sendVideoConfiguration(nextClient, appSettings, sessionId = null)
                            nextClient.sendControlMessage(ControlMessage(type = ControlMessageType.HOST_WAKE))
                        }.onFailure { error ->
                            Log.w("BeamLinkClient", "Post-pairing handshake failed", error)
                        }
                        Log.d("BeamLinkClient", "Pairing accepted by ${result.deviceName}")
                        onResult?.invoke(true)
                        return@launch
                    }
                    /*
                     * 변경 전 정책 - Mac이 거절해도(사용자 거절·차단·PIN 불일치·승인
                     *   대기 만료) 응답 없음과 똑같이 다음 주소 후보로 넘어가 페어링을
                     *   다시 요청했다. 같은 Mac이라 승인 창이 한 번 더 뜨거나 같은
                     *   거절을 또 받았다.
                     * 변경 후 정책 - Mac이 답한 거절이면 남은 후보와 mDNS 재탐색을
                     *   건너뛰고 그 거절 사유로 바로 끝낸다. 응답이 없을 때(TimedOut)만
                     *   다음 후보로 넘어간다.
                     * 변경 이유 - 거절했는데 다른 주소로 승인 창이 또 뜨는 결함.
                     * 영향 범위 - QR 페어링 연결만. 저장된 Mac 연결·자동 재연결의 후보
                     *   순회와 mDNS 재탐색은 그대로다.
                     */
                    is PairingAttemptResult.Rejected -> {
                        lastError = Exception(result.reason)
                        runCatching { nextClient.disconnect() }
                        mainHandler.post { onSessionIdChange(null) }
                        Log.w("BeamLinkClient", "Pairing rejected by the Mac at ${candidate.host}:$candidatePort (${candidate.label}): ${result.reason}")
                        pairingRejected = true
                        break
                    }
                    is PairingAttemptResult.TimedOut -> {
                        lastError = Exception(result.reason)
                        runCatching { nextClient.disconnect() }
                        mainHandler.post { onSessionIdChange(null) }
                        Log.w("BeamLinkClient", "Pairing failed for ${candidate.host}:$candidatePort (${candidate.label}): ${result.reason}")
                        continue
                    }
                }
            }
        }

        // The Mac answered no: every other address leads to the same Mac.
        if (pairingRejected) break
        // Every direct address failed. Ask mDNS where this fingerprint lives
        // now; a Mac that only changed IP is reachable again from here.
        if (rediscoveryAttempted) break
        rediscoveryAttempted = true
        val alreadyTried = attemptCandidates.map { it.host.lowercase() }.toSet()
        val rediscovered = hostDiscovery.findByFingerprint(fingerprint)
        if (rediscovered == null || rediscovered.host.lowercase() in alreadyTried) {
            if (rediscovered != null) {
                Log.d("BeamLinkClient", "mDNS returned an address that already failed: ${rediscovered.host}")
            }
            break
        }
        Log.i("BeamLinkClient", "Retrying with mDNS-rediscovered address ${rediscovered.host}:${rediscovered.port}")
        attemptCandidates = listOf(
            EndpointCandidate(rediscovered.host, "mdns", portOverride = rediscovered.port)
        )
        }

        mainHandler.post {
            onClientChange(null)
            onSessionIdChange(null)
            onStateChange(ConnectionState.ERROR)
            onErrorChange(lastError?.message ?: context.getString(R.string.connect_failed))
            onAwaitingPairingApprovalChange(false)
        }
        lastError?.let { Log.e("BeamLinkClient", "All connection attempts failed", it) }
        onResult?.invoke(false)
        } finally {
            ConnectionGuard.dialingMac = null
            // 성공/실패/취소 어떤 경로로 끝나도 dial 게이트는 반드시 반납한다.
            ConnectionGuard.connecting.set(false)
            // 기다리던 사용자 연결(다른 Mac 일 수 있다)을 이어서 건다.
            ConnectionGuard.drainPendingUserConnect()
        }
        }
    }

    /*
     * 변경 전 정책 - 터미널 화면에는 사용자가 손으로 일으킬 수 있는 기기 재연결 경로가
     * 없었다. 허브의 "Mac에 연결하세요" 기기 버튼뿐이었고, 그 화면은 WON-220으로
     * 제거됐다.
     * 변경 후 정책 - 허브를 당겨서 새로고침하면 terminalReconnectRequested가 올라오고,
     * connection lifecycle owner인 MainContent가 그 flag를 소비해 마지막 연결
     * 정보(host/port/fingerprint)로 터미널 전용 재연결을 시도한다. 마지막 연결
     * 정보가 없으면 에러만 남기고 홈에서 직접 연결하도록 둔다.
     * 변경 이유 - WON-218(땡겨서 새로고침하면 기기 재연결 시도). 안내 화면 없이
     * 목록 손동작만으로 재연결 entry를 제공하기 위함.
     * 영향 범위 - 터미널 허브 pull-to-refresh의 재연결 경로만. 자동 재연결
     * (scheduleAutoReconnect)과 화면 연결 세션, 홈의 연결 버튼은 그대로다.
     */
    LaunchedEffect(terminalReconnectRequested) {
        if (!terminalReconnectRequested) return@LaunchedEffect
        onTerminalReconnectHandled()
        if (lastConnectedHost.isEmpty()) {
            onStateChange(ConnectionState.ERROR)
            onErrorChange(context.getString(R.string.connect_no_last_mac))
            return@LaunchedEffect
        }
        // 이미 연결 시도가 진행 중이면 겹치게 두지 않는다. 새 QUIC 세션이 동시에
        // 뜨면 Host 쪽에서 이전 컨트롤러를 release_all로 밀어내려 화면이 한 번 꼬인다
        // (openTerminalWorkspace의 재진입 정책과 같은 이유).
        if (connectionState == ConnectionState.CONNECTING || reconnectJob?.isActive == true) {
            return@LaunchedEffect
        }
        connectToEndpoint(
            lastConnectedHost,
            lastConnectedPort,
            lastConnectedFingerprint,
            pairingPayload = null,
            terminalOnly = true,
        )
    }

    fun scheduleAutoReconnect(force: Boolean = false) {
        // 전역 가드: 파괴된 composition의 핸들러도 이 함수를 호출할 수 있으므로
        // 로컬 reconnectJob만으로는 이중 재시작을 막지 못한다(연결 폭풍 참고).
        if (reconnectJob?.isActive == true || ConnectionGuard.reconnectJob.get()?.isActive == true) return
        /*
         * 터미널 종료의 peer_shutdown이 scheduleAutoReconnect를 예약한 뒤 사용자가
         * 터미널을 다시 눌러 새 연결이 이미 붙은 상태면, 예약된 재연결이 그 새
         * 연결을 teardown하고 또 dial → 컨트롤러가 release_all로 wiped되어 입력만
         * 죽는 double-connection 폭풍이 났다. 자동 트리거는 '정말 dead일 때만'.
         * force=true는 복구 경로가 명시적으로 요청할 때만(온resume zombie 링크:
         * UI는 CONNECTED지만 실제 sendControl은 실패) 이 가드를绕过해 재-dial한다.
         */
        if (!force && (ConnectionGuard.currentClient != null || connectionState == ConnectionState.CONNECTED)) return
        if (lastConnectedHost.isEmpty()) {
            onClientChange(null)
            onSessionIdChange(null)
            onStateChange(ConnectionState.ERROR)
            onErrorChange(context.getString(R.string.connect_lost))
            return
        }
        val droppedClient = client
        // Reconnect must preserve terminal-only mode; defaulting this call to
        // screen mode restarts video/display lifecycle after a Host restart.
        val reconnectTerminalOnly = droppedClient?.terminalOnly ?: latestTerminalOnly.value
        onStateChange(ConnectionState.CONNECTING)
        val selfRef = java.util.concurrent.atomic.AtomicReference<kotlinx.coroutines.Job?>(null)
        val job = coroutineScope.launch {
            try {
                // 자동 재연결의 정리는 DISCONNECT를 보내지 않는다. droppedClient에
                // 실린 DISCONNECT를 호스트가 늦게 소비하면 현재 연결(방금 성공한 새
                // 연결)을 해제해 버린다 — "연결됨 직후 2.7초 뒤 ERROR"의 원인.
                disconnectClientAsync(
                    droppedClient,
                    targetState = ConnectionState.CONNECTING,
                    sendDisconnectMessage = false,
                )
                var delayMs = AUTO_RECONNECT_INITIAL_DELAY_MS
                repeat(AUTO_RECONNECT_MAX_ATTEMPTS) { attempt ->
                    /*
                     * 변경 전 정책 - 앱이 백그라운드여도 바로 다시 걸었다. Android 17은 화면을 떠난
                     *   앱의 네트워크를 막으므로 이 시도는 매번 10초 시간 초과로 실패했고, 그 사이
                     *   돌아오면 ON_RESUME은 진행 중인 재연결을 건드리지 않아 헛시도와 대기(1→8초)가
                     *   끝날 때까지 기다려야 했다.
                     * 변경 후 정책 - 터미널 전용 재연결은 앱이 화면에 다시 올라올 때까지 시도를 미루고,
                     *   올라오는 즉시 건다. 시도 횟수도 그동안 쓰지 않는다. 화면 연결은 백그라운드에서도
                     *   ScreenKeepAliveService가 네트워크를 지키므로 종전처럼 바로 건다.
                     * 변경 이유 - 사용자 보고: 전보다 나아졌지만 끊겼다가 다시 붙을 때 시간이 걸린다
                     *   (2026-11-09 08:44 S25: 백그라운드에서 10초 시간 초과 반복).
                     * 영향 범위 - 터미널 전용 자동 재연결의 시점만. 시도 횟수·대기 간격·화면 연결은 그대로다.
                     */
                    if (reconnectTerminalOnly) {
                        lifecycleOwner.lifecycle.currentStateFlow.first { it.isAtLeast(Lifecycle.State.STARTED) }
                    }
                    /*
                     * 변경 전 정책 - Mac 이 이 폰의 등록을 지워 토큰을 잊은 뒤에도 5번을 다 시도했고, 시도마다
                     *   페어링을 요청해 Mac 에 승인 알럿이 떴다.
                     * 변경 후 정책 - 이 Mac 의 토큰이 없으면 자동 재연결을 멈추고 다시 등록하라고 안내한다.
                     * 변경 이유 - 자동 경로는 페어링을 요청하지 않으므로 남은 시도는 같은 실패만 되풀이한다.
                     * 영향 범위 - 토큰 없는 Mac 의 자동 재연결 루프만.
                     */
                    if (deviceStorage.authTokenFor(lastConnectedFingerprint) == null) {
                        onClientChange(null)
                        onSessionIdChange(null)
                        onStateChange(ConnectionState.ERROR)
                        onErrorChange(context.getString(R.string.connect_register_again))
                        return@launch
                    }
                    onErrorChange(
                        context.getString(R.string.connect_lost_retrying, attempt + 1, AUTO_RECONNECT_MAX_ATTEMPTS)
                    )
                    val attemptResult = CompletableDeferred<Boolean>()
                    connectToEndpoint(
                        lastConnectedHost,
                        lastConnectedPort,
                        lastConnectedFingerprint,
                        pairingPayload = null,
                        terminalOnly = reconnectTerminalOnly,
                    ) { connected -> attemptResult.complete(connected) }
                    if (attemptResult.await()) {
                        return@launch
                    }
                    onStateChange(ConnectionState.CONNECTING)
                    delay(delayMs)
                    delayMs = (delayMs * 2).coerceAtMost(AUTO_RECONNECT_MAX_DELAY_MS)
                }
                onStateChange(ConnectionState.ERROR)
                onErrorChange(context.getString(R.string.connect_retry_failed))
            } finally {
                reconnectJob = null
                ConnectionGuard.reconnectJob.compareAndSet(selfRef.get(), null)
            }
        }
        selfRef.set(job)
        reconnectJob = job
        ConnectionGuard.reconnectJob.set(job)
    }
    autoReconnectRef.set { force -> scheduleAutoReconnect(force) }
    ConnectionGuard.userConnect.set { request ->
        onSelectedConnectionHostChange(request.host)
        connectToEndpoint(
            request.host,
            request.port,
            request.fingerprint,
            request.pairingPayload,
            terminalOnly = request.terminalOnly,
            userInitiated = true,
            onResult = request.onResult,
        )
    }

    /*
     * 워크스페이스 복원 중 첫 연결 실패
     *
     * 변경 전 정책 - 앱 시작 때 마지막 Mac 에 한 번만 걸었다. 그 한 번이 실패하면(복귀 직후 네트워크·Tailscale 이
     *   아직 안 붙음) 워크스페이스가 빈 채로 남아 당겨서 새로고침해야 했다.
     * 변경 후 정책 - 워크스페이스로 돌아가는 연결이 실패하면 기존 자동 재연결(횟수·간격 동일)로 이어서 시도한다.
     *   그사이 워크스페이스에서 나갔거나 사용자가 다른 Mac 을 골랐으면 시도하지 않는다.
     * 변경 이유 - 워크스페이스를 자동으로 열었으면 연결도 자동으로 끝까지 시도해야 한다.
     * 영향 범위 - 앱 시작 때 워크스페이스·세션 복원 연결의 실패만. 홈으로 시작하는 조용한 재연결은 그대로 한 번.
     */
    fun retryWorkspaceRestore(fingerprint: String) {
        // Checked before the dial gate opens: a queued user connect is still in the queue here.
        if (ConnectionGuard.pendingUserConnect.get() != null) return
        Handler(Looper.getMainLooper()).post {
            if (com.getbeamlink.terminal.LastTerminalStore.wasInWorkspace(context, fingerprint)) {
                autoReconnectRef.get()?.invoke(true)
            }
        }
    }

    LaunchedEffect(debugAutoconnectEndpoint) {
        val endpoint = debugAutoconnectEndpoint ?: return@LaunchedEffect
        onSelectedConnectionHostChange(endpoint.host)
        connectToEndpoint(endpoint.host, endpoint.port, endpoint.fingerprint, pairingPayload = null)
    }

    /*
     * 시작 시 마지막 연결 자동 재연결 (muxy 모바일 방식)
     *
     * 변경 전 정책 - 앱을 새로 열면 항상 홈에서 기기를 골라 직접 연결해야
     *   했다. 터미널 작업 연속성이 앱 종료와 함께 끊겼다.
     * 변경 후 정책 - 마지막으로 연결한 기기(승인 토큰 보유)가 있으면 앱 시작
     *   시 터미널 전용 연결로 조용히 자동 재연결한다. 화면 스트림·사운드 없이
     *   워크스페이스만 즉시 쓸 수 있게 한다. 실패(맥 꺼짐·네트워크)해도 조용히
     *   홈에 머문다. 알림 탭 세션 진입 요청·디버그 자동연결이 있으면 양보한다.
     * 변경 이유 - "나중에 앱 다시 열어도 작업 연속성 유지" 요구.
     * 영향 범위 - 시작 시 1회, 터미널 전용 연결만. 사용자가 직접 시작한
     *   연결·재연결 정책, 화면 연결 흐름은 불변.
     */
    //
    // 변경 전 정책(2026-12-07 수정) - LaunchedEffect(Unit) 이라 MainContent 가 화면 경로마다 새로 만들어질 때마다
    //   다시 돌았다. 다른 Mac 으로 가려고 터미널을 누르면 이 재연결이 가장 최근(이전) Mac 으로 다시 붙었다.
    // 변경 후 정책 - 프로세스당 한 번만 돈다(ConnectionGuard.startupReconnectDone).
    /*
     * 첫 화면이 워크스페이스일 때의 자동 재연결
     *
     * 변경 전 정책 - 프로세스당 한 번만 걸어, 앱을 닫았다가 프로세스가 남은 채 다시 열면 걸지 않았다. 가장 최근
     *   기록에 토큰이 없으면(QR 만 찍고 등록을 끝내지 않음) 걸지 않았고, 워크스페이스를 보다 나간 경우에만 첫 실패
     *   뒤 이어서 시도했다.
     * 변경 후 정책 - 화면(Activity)이 새로 만들어질 때마다 한 번 건다. 등록이 끝난 Mac 중 가장 최근 것에 걸고,
     *   워크스페이스에서 시작했으면 첫 연결이 실패해도 이어서 시도한다. 복원하거나 알림으로 열 Mac 이 지워졌을 때도
     *   워크스페이스에 있고 연결 전이면 이 경로로 남은 Mac 에 붙는다.
     * 변경 이유 - 첫 화면이 워크스페이스라, 걸지 않으면 빈 목록에 머문다.
     * 영향 범위 - 앱을 열 때의 터미널 전용 자동 연결. 기기 화면에서 누르는 연결과 화면 연결은 그대로다.
     */
    fun reconnectLastMac() {
        if (connectionState != ConnectionState.IDLE) return
        val last = deviceStorage.getMostRecentPairedDevice() ?: return
        // Starting in the workspace counts as being in it, so a failed first try keeps retrying.
        if (backgroundForTerminal && !com.getbeamlink.terminal.LastTerminalStore.wasInWorkspace(context, last.fingerprint)) {
            com.getbeamlink.terminal.LastTerminalStore.save(context, last.fingerprint, null)
        }
        val host = last.tailscaleHost?.takeIf { it.isNotBlank() } ?: last.macAddress
        Log.d("BeamLinkClient", "Auto-reconnecting to last session $host:${last.port}")
        // The automatic retry and pull-to-refresh dial this address, also when this first try fails.
        onLastConnectionSaved(host, last.port, last.fingerprint)
        connectToEndpoint(host, last.port, last.fingerprint, pairingPayload = null, terminalOnly = true) { connected ->
            if (!connected) retryWorkspaceRestore(last.fingerprint)
        }
        // The user left the app inside this Mac's workspace hub: go back there
        // (a left session is restored by MainActivity through SessionOpenRequests).
        if (com.getbeamlink.terminal.LastTerminalStore.wasInWorkspace(context, last.fingerprint)) {
            onOpenTerminalWorkspace()
        }
    }
    LaunchedEffect(Unit) {
        if (!ConnectionGuard.startupReconnectDone.compareAndSet(false, true)) return@LaunchedEffect
        if (debugAutoconnectEndpoint != null) return@LaunchedEffect
        if (sessionOpenRequest != null) return@LaunchedEffect
        reconnectLastMac()
    }

    /*
     * 설정을 보고 돌아온 워크스페이스의 재연결
     *
     * 변경 전 정책 - 설정·진단을 보는 동안에는 연결을 맡은 이 화면이 없다. 그사이 연결이 끊기면 자동 재연결이
     *   이미 사라진 화면의 scope 에서 시작돼 바로 취소되고, 상태만 연결 중으로 남았다. 당겨서 새로고침도 연결
     *   중이면 건너뛰어 앱을 나갔다 와야 복구됐다.
     * 변경 후 정책 - 워크스페이스로 들어왔을 때 끊긴 상태인데 아무도 걸고 있지 않으면 자동 재연결을 다시 시작한다.
     *   나가는 화면의 재연결은 전환이 끝나야 취소되므로 그 뒤에 본다.
     * 변경 이유 - 워크스페이스에서 설정을 바로 열게 되어 이 경로가 흔해졌다.
     * 영향 범위 - 워크스페이스에 들어온 직후 한 번. 연결이 살아 있거나 거는 중이면 아무것도 하지 않는다.
     */
    val latestConnectionState by rememberUpdatedState(connectionState)
    LaunchedEffect(Unit) {
        if (!backgroundForTerminal) return@LaunchedEffect
        delay(WORKSPACE_ENTER_SETTLE_MS)
        val dialing = ConnectionGuard.connecting.get() ||
            ConnectionGuard.pendingUserConnect.get() != null ||
            ConnectionGuard.reconnectJob.get()?.isActive == true
        val down = latestConnectionState == ConnectionState.CONNECTING || latestConnectionState == ConnectionState.ERROR
        if (down && !dialing) autoReconnectRef.get()?.invoke(true)
    }

    // Over the workspace the Mac screen is up only for a screen link that nothing covers.
    val screenShowing = (isConnected || isReconnecting) && !terminalOnlySession && !screenHidden
    val linkBusy = !backgroundForTerminal && (isConnected || connectionState == ConnectionState.CONNECTING)
    BackHandler(enabled = showDeviceList || linkBusy || (backgroundForTerminal && screenShowing)) {
        if (showDeviceList) onShowDeviceListChange(false) else requestDisconnect(client)
    }

    // Opens the workspace for [device]. When we already hold a live link to
    // that host it just routes; reconnecting would be a real teardown.
    //
    // 변경 전 정책 - 홈의 터미널 버튼을 눌렀을 때 이미 연결돼 있어도
    // connectToEndpoint를 매번 호출했다.
    // 변경 후 정책 - 같은 호스트에 CONNECTED 상태면 연결 없이 라우팅만 한다.
    // 다른 호스트면 그대로 신규 연결.
    // 이유 - 새 QUIC 연결은 Host 쪽에서 "터미널 채널을 넘겨받은 세션"으로 취급돼
    // 이전 컨트롤러를 release_all로 내보낸다. 재진입마다 자기 컨트롤러를 자기가
    // 죽이는 셈이라 화면이 한 번 꼬인다.
    // 영향 범위 - 터미널 전용 세션의 재진입 경로. 첫 연결/다른 Mac 전환은 동작 불변.
    //
    // 변경 전 정책(2026-12-07 수정) - 같은 Mac 판정을 호스트 문자열로만 했다. Tailscale 주소와 LAN 주소가
    //   섞이면 다른 Mac 으로 보거나 그 반대가 됐다.
    // 변경 후 정책 - 터미널 저장소가 붙어 있는 Mac 의 지문으로 판정한다(지문을 아직 모르면 호스트 비교).
    //   다른 Mac 이면 사용자 연결로 건다 — 진행 중인 자동 연결에 밀려 버려지지 않는다.
    //
    // 변경 전 정책 - 고른 Mac 에 붙지 못하면 워크스페이스는 아무 말 없이 비었고, 당겨서 새로고침하면 이전 Mac 에
    //   다시 붙었다.
    // 변경 후 정책 - 고른 순간부터 다시 걸 주소를 그 Mac 으로 바꾸고, 붙지 못하면 알린다.
    // 이유 - 워크스페이스에서 바로 Mac 을 바꾸게 되어, 실패한 뒤에도 고른 Mac 을 다시 시도해야 한다.
    // 영향 범위 - 사용자가 고른 워크스페이스 연결의 실패 안내와 다음 재시도 주소.
    fun openTerminalWorkspace(device: PairedDevice, host: String) {
        val hub = TerminalHub.repository.state.value
        val attachedMac = hub.hostFingerprint
        val alreadyHere = isConnected && if (attachedMac != null) {
            hub.attached && attachedMac.equals(device.fingerprint, ignoreCase = true)
        } else {
            client?.endpoint?.host == host
        }
        if (!alreadyHere) {
            onLastConnectionSaved(host, device.port, device.fingerprint)
            connectToEndpoint(host, device.port, device.fingerprint, pairingPayload = null, terminalOnly = true, userInitiated = true) { connected ->
                // Replaced by a newer choice: that one reports for itself.
                if (connected || ConnectionGuard.pendingUserConnect.get() != null) return@connectToEndpoint
                Handler(Looper.getMainLooper()).post {
                    Toast.makeText(context, R.string.connect_failed, Toast.LENGTH_LONG).show()
                }
            }
        }
        onOpenTerminalWorkspace()
    }

    /*
     * 워크스페이스에서 거는 화면 연결과 등록
     *
     * 변경 전 정책 - 기기 화면으로 옮긴 뒤 거기서 진행과 결과를 보여 줬다. 옮기면서 이 화면이 새로 만들어져, 연결을
     *   건 쪽이 받은 상태(모니터 선택 준비 등)가 새 화면에 이어지지 않았다.
     * 변경 후 정책 - 워크스페이스에 머문 채 건다. 진행과 실패는 얇은 연결 줄이 보이고, 붙으면 Mac 화면이 위로 뜬다.
     *   실패하면 터미널 방식으로 돌려, 다시 붙을 때 Mac 화면이 갑자기 뜨지 않게 한다. 등록에 실패하면 다시 걸
     *   Mac 도 쓰던 Mac 으로 되돌린다.
     * 변경 이유 - 화면 연결을 누르면 예전 기기 화면이 나왔다가 연결됐다.
     * 영향 범위 - 워크스페이스의 재생 단추, 기기 변경 시트·기기 관리의 화면 연결, QR·직접 입력 등록. 등록한 Mac 이
     *   없어 기기 화면에서 거는 연결은 그대로다.
     */
    fun connectScreen(
        host: String,
        port: Int,
        fingerprint: String,
        pairingPayload: QRPayload? = null,
        registering: Boolean = false,
    ) {
        onTerminalOverScreenChange(false)
        val hub = TerminalHub.repository.state.value
        val sameMac = hub.attached && hub.hostFingerprint.equals(fingerprint, ignoreCase = true)
        // Already on this Mac's screen, under the workspace: uncovering it is enough.
        if (!registering && isConnected && !terminalOnlySession && sameMac) return
        onSelectedConnectionHostChange(host)
        val previous = Triple(lastConnectedHost, lastConnectedPort, lastConnectedFingerprint)
        if (backgroundForTerminal) onLastConnectionSaved(host, port, fingerprint)
        connectToEndpoint(host, port, fingerprint, pairingPayload = pairingPayload, userInitiated = true) { connected ->
            // Replaced by a newer choice: that one owns the mode and the address now.
            if (connected || !backgroundForTerminal || ConnectionGuard.pendingUserConnect.get() != null) return@connectToEndpoint
            Handler(Looper.getMainLooper()).post {
                onTerminalOnlySessionChange(true)
                if (registering) onLastConnectionSaved(previous.first, previous.second, previous.third)
            }
        }
    }

    /** 잠든 Mac 에 깨우기 신호를 보내고, 깨어날 시간을 둔 뒤 [reconnect]. */
    fun wakeMac(device: PairedDevice, reconnect: () -> Unit) {
        coroutineScope.launch {
            val sent = withContext(Dispatchers.IO) {
                runCatching { WakeOnLan.send(device.wakeMacs.orEmpty(), device.macAddress) }.getOrDefault(false)
            }
            Toast.makeText(
                context,
                context.getString(if (sent) R.string.wake_mac_sent else R.string.wake_mac_failed),
                Toast.LENGTH_SHORT,
            ).show()
            if (!sent) return@launch
            delay(WAKE_RECONNECT_DELAY_MS)
            reconnect()
        }
    }

    fun homeOf(device: PairedDevice) = device.tailscaleHost?.takeIf { it.isNotBlank() } ?: device.macAddress

    /** 주 연결이 아닌 [device] 에 지금 다시 연결한다. 다시 등록해야 하는 Mac 은 주 연결이 걸어 등록을 요청한다. */
    fun reconnectOther(device: PairedDevice) {
        val link = TerminalHub.links?.links?.value?.get(device.fingerprint.uppercase())
        if (link == null || link.phase.value == MacLinks.Phase.REFUSED) {
            onSelectedConnectionHostChange(homeOf(device))
            openTerminalWorkspace(device, homeOf(device))
        } else {
            TerminalHub.links?.retry(device.fingerprint)
        }
    }

    /*
     * 기기 변경에서 Mac 을 골랐을 때
     *
     * 변경 전 정책 - 주 연결을 그 Mac 으로 바꾸고 워크스페이스를 그 Mac 의 목록으로 갈아 끼웠다.
     * 변경 후 정책 - 워크스페이스를 그 Mac 의 섹션으로 옮긴다. 이미 연결돼 있으므로 주 연결은 그대로다. 끊겨 있으면 다시
     *   연결해 본다.
     * 변경 이유 - 모든 Mac 이 한 목록에 있어, 바꾸는 대신 찾아가면 된다.
     * 영향 범위 - 기기 변경 시트의 행과 기기 관리의 터미널 단추. 화면 연결 단추는 전처럼 주 연결이 그 Mac 으로 간다.
     */
    fun goToMac(device: PairedDevice) {
        onShowMac(device.fingerprint)
        val main = TerminalHub.links?.main?.value
        if (main == null || main.equals(device.fingerprint, ignoreCase = true)) {
            // Only routes there when it is connected.
            openTerminalWorkspace(device, homeOf(device))
            return
        }
        val phase = TerminalHub.links?.links?.value?.get(device.fingerprint.uppercase())?.phase?.value
        if (phase == null || phase == MacLinks.Phase.UNREACHABLE || phase == MacLinks.Phase.REFUSED) reconnectOther(device)
        onOpenTerminalWorkspace()
    }

    // 섹션 제목(ConnectionStrip)에서 누른 것.
    LaunchedEffect(workspaceRequest) {
        val pressed = workspaceRequest ?: return@LaunchedEffect
        onWorkspaceRequestHandled()
        val request = pressed.kind
        val other = pressed.mac?.let { mac -> devices.firstOrNull { it.fingerprint.equals(mac, ignoreCase = true) } }
        if (other != null && request != WorkspaceRequest.SWITCH) {
            when (request) {
                WorkspaceRequest.SCREEN -> {
                    // The address this Mac answers at now, which may not be the first one saved.
                    val link = TerminalHub.links?.links?.value?.get(other.fingerprint.uppercase())
                    val at = link?.repository?.activeFileTransferClient()?.endpoint
                    connectScreen(at?.host ?: homeOf(other), at?.port ?: other.port, other.fingerprint)
                }
                WorkspaceRequest.RECONNECT -> reconnectOther(other)
                WorkspaceRequest.WAKE -> wakeMac(other) { reconnectOther(other) }
                else -> {
                    focusedDeviceFingerprint = other.fingerprint
                    onShowDeviceListChange(true)
                }
            }
            return@LaunchedEffect
        }
        if (request == WorkspaceRequest.SWITCH) {
            onShowDeviceSwitcherChange(true)
            return@LaunchedEffect
        }
        val fingerprint = currentMacFingerprint(
            devices = devices,
            connected = isConnected,
            attachedFingerprint = TerminalHub.repository.state.value.hostFingerprint,
            lastConnectedFingerprint = lastConnectedFingerprint,
        )
        // The section pressed is the main connection's; a Mac whose registration failed falls back to the one before.
        val claimed = TerminalHub.links?.main?.value
        val device = devices.firstOrNull { it.fingerprint.equals(claimed, ignoreCase = true) }
            ?: devices.firstOrNull { it.fingerprint.equals(fingerprint, ignoreCase = true) }
        if (device == null) {
            // No record to act on (it was being added by hand): manage what there is.
            onShowDeviceListChange(true)
            return@LaunchedEffect
        }
        val host = client?.endpoint?.host
            ?: lastConnectedHost.takeIf { it.isNotEmpty() && lastConnectedFingerprint.equals(device.fingerprint, ignoreCase = true) }
            ?: device.tailscaleHost?.takeIf { it.isNotBlank() }
            ?: device.macAddress
        when (request) {
            WorkspaceRequest.SCREEN -> connectScreen(host, client?.endpoint?.port ?: device.port, device.fingerprint)
            WorkspaceRequest.RECONNECT -> openTerminalWorkspace(device, host)
            WorkspaceRequest.WAKE -> wakeMac(device) { openTerminalWorkspace(device, host) }
            WorkspaceRequest.MANAGE -> {
                focusedDeviceFingerprint = device.fingerprint
                onShowDeviceListChange(true)
            }
            WorkspaceRequest.SWITCH -> Unit // Opened above: it needs no record.
        }
    }

    /*
     * 알림 탭 → 그 Mac에 연결
     *
     * 변경 전 정책 - 알림 탭은 터미널 화면으로 이동만 했다. 연결이 없으면 홈이 보였고, 다른
     *   Mac에 붙어 있으면 그 Mac에서 같은 id의 세션을 찾았다.
     * 변경 후 정책 - 알림을 보낸 Mac(fingerprint)에 이미 붙어 있으면 터미널로 가기만 한다.
     *   아니면 저장된 기기 정보로 그 Mac에 터미널 전용 연결을 걸고 터미널로 간다. 연결이
     *   이미 진행 중이면 겹쳐 걸지 않고 그 결과를 기다린다. 페어링이 지워진 Mac이거나 연결에
     *   실패하면 알리고 요청을 버린다. 세션 선택은 TerminalWorkspaceScreen이 한다.
     * 변경 이유 - 알림을 누르면 앱 상태와 관계없이 해당 세션까지 바로 열려야 한다.
     * 영향 범위 - 알림 탭 처리만. fingerprint 없는 예전 알림은 지금(또는 마지막) Mac에서 연다.
     *
     * 변경 전 정책(2) - 주 연결이 다른 Mac에 붙어 있으면 알림의 Mac으로 바꿨다.
     * 변경 후 정책(2) - 주 연결은 그대로 두고 알림의 Mac에 있는 보조 연결로 연다. 그 연결이 끊겨 있으면 다시 걸고,
     *   끝내 붙지 못하면 알리고 요청을 버린다. 주 연결이 아직 아무 데도 없을 때는 전처럼 그 Mac에 건다.
     * 변경 이유(2) - 모든 Mac에 이미 연결돼 있어 바꿀 필요가 없고, 보던 Mac 화면도 끊기지 않는다.
     * 영향 범위(2) - 주 연결이 아닌 Mac의 알림과 앱 안 팝업.
     */
    LaunchedEffect(sessionOpenRequest) {
        val request = sessionOpenRequest ?: return@LaunchedEffect
        // MainContent can be composed twice around a route change: dial once.
        if (!SessionOpenRequests.claimConnect(request)) return@LaunchedEffect
        val hub = TerminalHub.repository.state.value
        if (isConnected && hub.attached && request.isFor(hub.hostFingerprint)) {
            onOpenTerminalWorkspace()
            return@LaunchedEffect
        }
        val dialing = connectionState == ConnectionState.CONNECTING ||
            ConnectionGuard.connecting.get() ||
            reconnectJob?.isActive == true ||
            ConnectionGuard.reconnectJob.get()?.isActive == true
        val link = request.macFingerprint?.let { TerminalHub.links?.links?.value?.get(it.uppercase()) }
        if (link != null && (isConnected || dialing)) {
            onOpenTerminalWorkspace()
            TerminalHub.links?.retry(link.fingerprint)
            val settled = withTimeoutOrNull(OTHER_MAC_WAIT_MS) {
                link.phase.first { it != MacLinks.Phase.CONNECTING && it != MacLinks.Phase.CLOSED }
            }
            // Connected: the workspace opens the session once that Mac's list is in, and finishes the request.
            if (settled != MacLinks.Phase.CONNECTED) {
                if (SessionOpenRequests.finish(request) && !request.silent) {
                    Toast.makeText(context, R.string.session_open_unreachable, Toast.LENGTH_LONG).show()
                }
            }
            return@LaunchedEffect
        }
        val device = request.macFingerprint
            ?.let { fingerprint -> deviceStorage.getAllDevices().firstOrNull { it.fingerprint.equals(fingerprint, ignoreCase = true) } }
            ?: if (request.macFingerprint == null) deviceStorage.getMostRecentDevice() else null
        if (device == null) {
            SessionOpenRequests.finish(request)
            if (request.silent) {
                // The restored Mac was removed: forget it and stay home.
                com.getbeamlink.terminal.LastTerminalStore.clear(context)
            } else {
                Toast.makeText(context, R.string.session_open_mac_unknown, Toast.LENGTH_LONG).show()
            }
            // The start-up reconnect stood aside for this request: do not leave the workspace unconnected.
            if (backgroundForTerminal) reconnectLastMac()
            return@LaunchedEffect
        }
        if (!dialing) {
            val host = device.tailscaleHost ?: device.macAddress
            onSelectedConnectionHostChange(host)
            if (request.silent) onLastConnectionSaved(host, device.port, device.fingerprint)
            connectToEndpoint(host, device.port, device.fingerprint, pairingPayload = null, terminalOnly = true) { connected ->
                if (connected) return@connectToEndpoint
                if (request.silent) retryWorkspaceRestore(device.fingerprint)
                Handler(Looper.getMainLooper()).post {
                    // A restore stays quiet like the start-up reconnect; the hub keeps retrying.
                    if (SessionOpenRequests.finish(request) && !request.silent) {
                        Toast.makeText(context, R.string.session_open_unreachable, Toast.LENGTH_LONG).show()
                    }
                }
            }
        }
        onOpenTerminalWorkspace()
    }

    pendingQRPayload?.let { payload ->
        QRPairingConfirmationDialog(
            payload = payload,
            onConnect = { host ->
                onPendingQRPayloadChange(null)
                onSelectedConnectionHostChange(host)
                /*
                 * 변경 전 정책 - 연결 전에 토큰 없는 기기 기록부터 저장했다. 승인이 실패해도 그 기록이
                 *   남아, 이후 자동 재연결이 토큰 없이 페어링을 요청하는 원인이 됐다.
                 * 변경 후 정책 - 저장하지 않고 바로 연결한다. 기록은 Mac 이 승인해 토큰을 준 뒤 연결
                 *   경로가 저장한다(수동 입력과 같은 규칙).
                 * 변경 이유 - 승인되지 않은 Mac 이 등록된 것처럼 남지 않게.
                 * 영향 범위 - QR 확인 단추. 승인 뒤 저장 내용(주소·Tailscale·포트·토큰)은 그대로.
                 */
                // Over the workspace its connection strip shows how pairing goes.
                if (backgroundForTerminal) onShowDeviceListChange(false)
                connectScreen(host, payload.port, payload.fingerprint, pairingPayload = payload, registering = true)
            },
            onDismiss = { onPendingQRPayloadChange(null) },
        )
    }

    if (showDeviceSwitcher) {
        DeviceSwitcherSheet(
            devices = devices,
            connectedHost = client?.endpoint?.host?.takeIf { isConnected },
            connectedMacs = TerminalHub.links?.links?.collectAsState()?.value.orEmpty()
                .filter { (mac, link) -> key(mac) { link.phase.collectAsState().value } == MacLinks.Phase.CONNECTED }
                .keys,
            onSwitch = { device ->
                onShowDeviceSwitcherChange(false)
                goToMac(device)
            },
            onConnectDevice = { device, host ->
                onShowDeviceSwitcherChange(false)
                connectScreen(host, device.port, device.fingerprint)
            },
            onManageDevice = { device ->
                onShowDeviceSwitcherChange(false)
                focusedDeviceFingerprint = device.fingerprint
                onShowDeviceListChange(true)
            },
            onAddDevice = {
                onShowDeviceSwitcherChange(false)
                onPendingQRPayloadChange(null)
                onShowQRScannerChange(true)
            },
            onDismiss = { onShowDeviceSwitcherChange(false) },
        )
    }

    // 기기 목록은 홈 위로 push 되는 페이지 — push/pop 스펙으로
    // 밑 홈 화면이 1/4 패럴랙스로 밀려난다. 연결 종료 다이얼로그 등
    // 모달은 이 블록 밖 최상위에 그대로 둔다.
    AnimatedContent(
        targetState = showDeviceList,
        transitionSpec = { if (targetState) NavigationTransitions.push() else NavigationTransitions.pop() },
        label = "device_list_transition",
    ) { showingList ->
        if (showingList) {
            val context = LocalContext.current
            val hubForOffer by TerminalHub.repository.state.collectAsState()
            DeviceListScreen(
                devices = devices,
                focusFingerprint = focusedDeviceFingerprint,
                onFocusConsumed = { focusedDeviceFingerprint = null },
                connectedHost = client?.endpoint?.host?.takeIf { isConnected },
                // 화면이든 터미널 전용이든 터미널 요청 경로가 붙어 있으면 보낼 수 있다.
                connectedFingerprint = hubForOffer.hostFingerprint?.takeIf { isConnected && hubForOffer.attached },
                onSendMachines = { target, machines ->
                    coroutineScope.launch {
                        val result = MachineOffer.send(TerminalHub.repository, machines, target.fingerprint)
                        Toast.makeText(context, MachineOffer.describe(context, result), Toast.LENGTH_LONG).show()
                    }
                },
                onBack = { onShowDeviceListChange(false) },
                onAddDevice = {
                    onShowQRScannerChange(true)
                },
                onDownloadMac = { openMacDownloadPage(context) },
                onConnectDevice = { device, host ->
                    onShowDeviceListChange(false)
                    connectScreen(host, device.port, device.fingerprint)
                },
                manualEntry = {
                    ManualEntryCard(
                        initialPort = DEFAULT_PORT,
                        connecting = connectionState == ConnectionState.CONNECTING,
                        // 기기 화면의 직접 입력과 같다: 저장하지 않고 연결해 페어링 승인을 요청한다.
                        onSaveManualDevice = { host, port, fingerprint ->
                            onShowDeviceListChange(false)
                            connectScreen(host, port, fingerprint, registering = true)
                        },
                    )
                },
                onOpenTerminal = { device ->
                    // Terminal-only path: no video bootstrap, the workspace is the
                    // session rather than a screen view.
                    onShowDeviceListChange(false)
                    goToMac(device)
                },
                onAliasChange = onAliasChange,
                onEndpointChange = { device, host, tailscaleHost, port ->
                    deviceStorage.setEndpoint(device, host, tailscaleHost, port).also { saved ->
                        if (saved) onRefreshDevices()
                    }
                },
                /*
                 * 쓰고 있는 Mac 삭제
                 *
                 * 변경 전 정책 - 기기 관리는 연결이 없을 때만 열려, 지워도 기록만 없앴다.
                 * 변경 후 정책 - 워크스페이스에서 쓰던 Mac 을 지우면 등록이 끝난 다른 Mac 으로 바꾼다. 남은 Mac 이 없으면
                 *   연결을 끊고 기기 화면으로 간다. 쓰지 않는 Mac 은 예전처럼 기록만 없앤다.
                 * 변경 이유 - 연결된 채로 기기 관리를 열 수 있어, 지운 Mac 에 계속 붙어 있으면 안 된다.
                 * 영향 범위 - 워크스페이스에서 연 기기 관리의 삭제. 기기 화면에서 연 경우는 그대로다.
                 */
                onRemoveDevice = { device: PairedDevice ->
                    val current = TerminalHub.repository.state.value.hostFingerprint ?: lastConnectedFingerprint
                    deviceStorage.removeDevice(device)
                    // The last record of that Mac is gone: so are its push key (PushReceiver), its recent sessions and its alerts.
                    if (deviceStorage.getDevices().none { it.fingerprint.equals(device.fingerprint, ignoreCase = true) }) {
                        PushStore(context).forgetKey(device.fingerprint)
                        com.getbeamlink.terminal.RecentTerminalStore.forget(context, device.fingerprint)
                        com.getbeamlink.terminal.AlertInbox.forget(context, device.fingerprint)
                    }
                    onRefreshDevices()
                    val next = deviceStorage.getMostRecentPairedDevice()
                    if (backgroundForTerminal && next == null) {
                        ConnectionGuard.reconnectJob.get()?.cancel()
                        onShowDeviceListChange(false)
                        onLeaveWorkspace()
                    } else if (backgroundForTerminal && next != null && current.equals(device.fingerprint, ignoreCase = true)) {
                        com.getbeamlink.terminal.LastTerminalStore.clear(context)
                        val host = next.tailscaleHost?.takeIf { it.isNotBlank() } ?: next.macAddress
                        onSelectedConnectionHostChange(host)
                        openTerminalWorkspace(next, host)
                    }
                }
            )
        } else if (backgroundForTerminal) {
            // Over the workspace there is no device screen to draw; an empty layer lets touches through.
            Spacer(Modifier.fillMaxSize())
        } else if (debugAutoconnectEndpoint == null && hasPairedMac(devices)) {
            // Right after the first pairing: the Mac screen covers this, then the workspace takes over.
            // The device screen must not show through while one slides away and the other comes in.
            Spacer(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background))
        } else {
        Scaffold(
            modifier = Modifier
                .fillMaxSize(),
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            topBar = {
                if (showHomeAppBar) {
                    TopAppBar(
                        title = { BeamLinkAppBarTitle() },
                        actions = {
                            IconButton(onClick = { onShowDeviceListChange(true) }) {
                                Icon(
                                    imageVector = Icons.Default.Devices,
                                    contentDescription = "Devices",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            TextButton(onClick = onOpenDiagnostics) {
                                Text(stringResource(R.string.diag))
                            }
                            IconButton(onClick = onOpenSettings) {
                                Icon(
                                    imageVector = Icons.Default.Settings,
                                    contentDescription = stringResource(id = R.string.settings_button),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        },
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = MaterialTheme.colorScheme.surface,
                            titleContentColor = MaterialTheme.colorScheme.onSurface,
                            actionIconContentColor = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    )
                }
            },
            containerColor = MaterialTheme.colorScheme.background
        ) { paddingValues ->
            ConnectionScreen(
                connectionState = connectionState,
                connectionError = connectionError,
                awaitingPairingApproval = awaitingPairingApproval,
                devices = devices,
                connectedHost = client?.endpoint?.host?.takeIf { isConnected },
                terminalOnlySession = terminalOnlySession,
                // 변경 전 정책 - 직접 입력 폼이 최근 기기의 호스트·지문·포트로
                //   미리 채워졌다. 새 기기를 추가할 때 지문 칸에 이전 기기 값이
                //   남은 채 저장되면 saveDevice의 중복 판정이 기존 기기를 지우고
                //   병합해 버렸다.
                // 변경 후 정책 - 수동 추가는 무조건 수동 입력이다. 폼은 항상
                //   비어 있고 포트만 앱 기본값(8484)에서 시작한다.
                // 이유 - 사용자 보고: 수동 기기 추가가 저장되지 않는다는 체감.
                // 영향 범위 - 홈 직접 입력 폼 초기값만. 저장된 기기 연결은 기기
                //   목록 경로를 쓰므로 변하지 않는다.
                initialHost = "",
                initialFingerprint = "",
                initialPort = DEFAULT_PORT,
                onConnect = { host, port, fingerprint ->
                    connectToEndpoint(host, port, fingerprint, pairingPayload = null, userInitiated = true)
                },
                onConnectDevice = { device, host ->
                    onSelectedConnectionHostChange(host)
                    connectToEndpoint(host, device.port, device.fingerprint, pairingPayload = null, userInitiated = true)
                },
                /*
                 * 잠든 Mac 깨우기 (화면 깨우기의 확장)
                 *
                 * 변경 전 정책 - "깨우기"는 연결된 Mac 의 꺼진 화면만 켰다(HOST_WAKE). 잠든 Mac 에는 연결 자체가
                 *   안 돼 오류 카드만 보였다.
                 * 변경 후 정책 - 방금 연결에 실패한 Mac 이 깨우기 주소(`wake_mac`)를 알려 준 적이 있으면 오류 카드에
                 *   "Mac 깨우기"를 띄운다. 누르면 같은 네트워크에 매직 패킷을 보내고, Mac 이 깨어날 시간을 둔 뒤
                 *   같은 주소로 다시 연결한다. 연결되면 기존 HOST_WAKE 가 화면까지 켠다.
                 * 변경 이유 - 잠든 Mac 에 폰으로 붙을 수 있게(사용자 요청 2026-12-14, 같은 네트워크 직접만).
                 * 영향 범위 - 홈 오류 카드. Tailscale 너머로는 브로드캐스트가 닿지 않는다.
                 */
                wakeTarget = devices.firstOrNull { device ->
                    !device.wakeMacs.isNullOrEmpty() &&
                        (device.macAddress == selectedConnectionHost || device.tailscaleHost == selectedConnectionHost)
                },
                onWakeDevice = { device ->
                    val host = selectedConnectionHost ?: device.macAddress
                    wakeMac(device) {
                        connectToEndpoint(host, device.port, device.fingerprint, pairingPayload = null, userInitiated = true)
                    }
                },
                onOpenTerminal = { device ->
                    val host = device.tailscaleHost?.takeIf { it.isNotBlank() } ?: device.macAddress
                    onSelectedConnectionHostChange(host)
                    openTerminalWorkspace(device, host)
                },
                onSaveManualDevice = { host, port, fingerprint ->
                    /*
                     * 변경 전 정책 - 수동 입력은 즉시 기기로 저장했다. Mac 승인과
                     *   무관하게 목록에 남아 승인되지 않은 기기도 '등록된' 것처럼
                     *   보였고, 나중에 연결해서야 승인이 필요하다는 걸 알았다.
                     * 변경 후 정책 - 저장 대신 바로 연결해 페어링 승인을 요청한다.
                     *   맥이 승인해 토큰을 발급하면 그때 connect 경로가 기기를
                     *   저장한다(PAIRING_REQUEST Accepted 처리). 거절·시간 초과면
                     *   저장 없이 오류 안내만 남는다. 진행 중 안내는 연결 중 진행
                     *   바 아래 "맥 승인 대기 중" 문구가 담당한다.
                     * 변경 이유 - "승인이 안 되면 기기 등록도 안 되어야 하고 승인을
                     *   안내해야 한다"는 요구(2026-10-31).
                     * 영향 범위 - 수동 입력 저장 버튼 경로만. QR 스캔·저장된 기기
                     *   재연결은 그대로다.
                     */
                    connectToEndpoint(host, port, fingerprint, pairingPayload = null, userInitiated = true)
                },
                onScanQRCode = {
                    onErrorChange(null)
                    onPendingQRPayloadChange(null)
                    onShowQRScannerChange(true)
                },
                onDownloadMac = { openMacDownloadPage(context) },
                onOpenDevice = { device ->
                    focusedDeviceFingerprint = device.fingerprint
                    onShowDeviceListChange(true)
                },
                modifier = Modifier.padding(paddingValues)
            )
        }
        }
    }
    // 화면연결(컨트롤)은 홈을 통째로 덮는 전면 오버레이다. 예전처럼 홈을
    // AnimatedContent 안에서 교체하면 연결되는 순간의 액션바 숨김·연결 중
    // 카드 접힘이 슬라이드 중인 홈 레이아웃을 흔들어 아래로 쏠리는 글리치가
    // 났다. 오버레이로 띄우면 홈은 어떤 상태 변화에도 정지해 있고 컨트롤
    // 화면만 push/pop으로 드나든다. 안정 상태 크기는 같다(연결 중 액션바가
    // 이미 숨겨져 전면이므로). 터미널 전용 세션은 이 레이어가 아예 안 뜬다.
    // Reconnecting keeps the remote view up. Routing on CONNECTED alone
    // dropped the user back to the device list the moment the state went
    // to CONNECTING, then animated the control screen back in — a full
    // round trip through the home screen just to re-establish a link the
    // user never left. A reconnect is only ever started from an existing
    // session, so this cannot show the control screen on a first connect.
    //
    // 터미널 전용 세션은 이 레이어가 화면을 바꾸지 않는다(connected여도
    // 홈 유지). isConnected만 key로 쓰면 터미널 진입 슬라이드 중 이
    // 전환이 홈→홈으로 세로 재진입 애니메이션을 재생해 홈이 아래로
    // 내려가는 듯한 글리치가 났다 — 제어 화면으로 바뀌는 경우에만 킨다.
    // 화면연결 진입/종료도 터미널과 같은 push/pop 수평 슬라이드로
    // 통일한다(예전 아래 1/4 올라옴+페이드 제거).
    AnimatedContent(
        targetState = screenShowing,
        transitionSpec = {
            if (targetState) NavigationTransitions.push() else NavigationTransitions.pop()
        },
        label = "screen_transition"
    ) { showing ->
        // A terminal-only link has no picture to draw, so home stays on the
        // paired-device screen while the control channel runs in the
        // background — that is also where you re-enter the workspace from.
        //
        // 변경 전 정책 - 연결 직후 "Mac 연결됨 (터미널 모드)" 안내 카드를 홈
        // 대신 띄웠고, 워크스페이스에서 백버튼을 누르면 그 카드에 갇혔다.
        // 변경 후 정책 - 터미널 전용 세션은 홈(페어링된 기기)을 보여주고,
        // 카드 화면은 삭제했다. 재진입은 기기 행의 터미널 버튼.
        // 이유 - 카드는 새 정보를 주지 않으면서 목적지까지 한 단계를 더 탄다.
        // "백하면 홈"이라는 체계를 터미널도 따르게 하는 게 제품 결정.
        // 영향 범위 - connected && terminalOnlySession일 때의 홈 렌더링과
        // 백버튼 체감뿐. 화면 연결(비디오) 세션의 흐름은 그대로다.
        if (showing) {
            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val density = LocalDensity.current
                val containerWidthPx = with(density) { maxWidth.toPx() }
                val containerHeightPx = with(density) { maxHeight.toPx() }
                // The floating toolbar sits over the bottom of this box, so
                // the cluster's drag range should stop above it instead of
                // letting the cluster land underneath where it's unreachable.
                var controlBarHeightPx by remember { mutableStateOf(0) }
                val clusterMaxYPx = (containerHeightPx - controlBarHeightPx.toFloat()).coerceAtLeast(0f)
                ControlScreen(
                    client = client,
                    inputSessionId = inputSessionId,
                    onInputSessionIdDiscovered = { onSessionIdChange(it) },
                    connectionState = connectionState,
                    appSettings = appSettings,
                    decoderProfile = activeDecoderProfile,
        remoteTextInputFocused = remoteTextInputFocused,
        monitors = monitors,
        selectedMonitorId = selectedMonitorId,
        videoStreamResetNonce = videoStreamResetNonce,
        debugViewportState = debugAutoconnectEndpoint?.viewportState,
        onMonitorSelected = { monitor ->
            if (readyForMonitorSelect) {
                client?.trySendControlMessage(ControlMessage(type = ControlMessageType.MONITOR_SELECT, monitorId = monitor.id))
            }
        },
        onRemoteClipboardRequested = { requestId ->
            val activeClient = client
            pendingClipboardRequestId = requestId
            requestId?.let { pendingRequestId ->
                if (activeClient == null) {
                    pendingClipboardRequestId = null
                    Toast.makeText(context, "Clipboard fetch unavailable", Toast.LENGTH_SHORT).show()
                    return@let
                }
                clipboardTimeoutHandler.postDelayed({
                    if (pendingClipboardRequestId == pendingRequestId) {
                        pendingClipboardRequestId = null
                        Toast.makeText(context, "Clipboard fetch timed out", Toast.LENGTH_SHORT).show()
                    }
                }, ANDROID_CLIPBOARD_FETCH_TIMEOUT_MS)
                runCatching {
                    Log.i("BeamLinkClipboard", "Requesting remote clipboard request_id=$pendingRequestId")
                    activeClient.sendControlMessage(ControlMessage(type = ControlMessageType.CLIPBOARD_GET, requestId = pendingRequestId))
                }.onFailure { error ->
                    pendingClipboardRequestId = null
                    Log.w("BeamLinkClipboard", "Remote clipboard request failed", error)
                    Toast.makeText(context, "Clipboard fetch failed", Toast.LENGTH_SHORT).show()
                }
            }
        },
        onDisconnect = {
            requestDisconnect(client)
        },
        viewportZoomScale = viewportZoomScale,
        onViewportZoomScaleChange = onViewportZoomScaleChange,
        viewportPanX = viewportPanX,
        onViewportPanXChange = onViewportPanXChange,
        viewportPanY = viewportPanY,
        onViewportPanYChange = onViewportPanYChange,
                    viewportInitialized = viewportInitialized,
                    onViewportInitializedChange = onViewportInitializedChange,
                    refitViewportNonce = refitViewportNonce,
                    onControlBarHeightChange = { controlBarHeightPx = it },
                    onViewportPixelsChange = { width, height, orientation ->
                        val request = fitRequestSize(width, height, fitDensity)?.let { FitViewportRequest(it, orientation) }
                        if (request != null && request != fitViewportRequest) {
                            phoneViewportFitRequest = request
                            fitViewportRequest = request
                        }
                    },
                    modifier = Modifier.fillMaxSize()
                )
                ControlScreenActionCluster(
                    containerWidthPx = containerWidthPx,
                    containerHeightPx = clusterMaxYPx,
                    clusterDragX = clusterDragX,
                    clusterDragY = clusterDragY,
                    onClusterDragXChange = onClusterDragXChange,
                    onClusterDragYChange = onClusterDragYChange,
                    onReconnect = {
                        if (!isReconnecting && lastConnectedHost.isNotEmpty()) {
                            onStateChange(ConnectionState.CONNECTING)
                            reconnectJob = coroutineScope.launch {
                                try {
                                    disconnectClientAsync(client, targetState = ConnectionState.CONNECTING)
                                    connectToEndpoint(lastConnectedHost, lastConnectedPort, lastConnectedFingerprint, pairingPayload = null)
                                } finally {
                                    reconnectJob = null
                                }
                            }
                        }
                    },
                    onRefitViewport = { refitViewportNonce += 1 },
                    onOpenDiagnostics = onOpenDiagnostics,
                    onOpenSettings = onOpenSettings,
                    onWake = {
                        client?.trySendControlMessage(ControlMessage(type = ControlMessageType.HOST_WAKE))
                    },
                    onDisconnect = { requestDisconnect(client) },
                    onOpenFiles = {
                        // Always open at home. Resuming wherever the last
                        // session ended is disorienting — you tap the folder
                        // icon and land somewhere deep with no idea how you
                        // got there.
                        // 원격 텍스트 포커스 때문에 소프트키보드가 떠 있으면
                        // 탐색기 진입 시 화면을 가리므로 탐색기로 넘어가기
                        // 전에 먼저 내린다(remoteTextInputFocused 효과가
                        // RemoteSurfaceView.hideKeyboard를 호출한다).
                        remoteTextInputFocused = false
                        requestRemoteDir("~") { it.copy(history = emptyList()) }
                        updateFileExplorerState { it.copy(visible = true) }
                    },
                    onOpenTerminal = onOpenTerminalWorkspace,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .zIndex(2f)
                )
                // 탐색기는 라이브 세션 위에 얹히는 전면 시트 — 아래에서
                // 올라오고 닫힐 때 내려간다. 뷰어는 그 안에서 한 단계 더
                // 깊은 페이지라 좌우 슬라이드로 구분한다.
                AnimatedVisibility(
                    visible = showFileExplorer,
                    enter = NavigationTransitions.modalEnter,
                    exit = NavigationTransitions.modalExit,
                ) {
                    AnimatedContent(
                        targetState = filePreview,
                        transitionSpec = {
                            if (targetState != null) NavigationTransitions.push() else NavigationTransitions.pop()
                        },
                        label = "file_preview_transition",
                    ) { preview ->
                        if (preview != null) {
                            FileTextViewerScreen(
                                document = preview,
                                onBack = { filePreview = null },
                                onSave = { updated ->
                                    requestFileOperation(
                                        FileOperation.WRITE_FILE,
                                        sourcePaths = listOf(preview.path),
                                        text = updated,
                                    )
                                    filePreview = preview.copy(content = updated, byteCount = updated.toByteArray().size)
                                },
                                onDownload = {
                                    val entry = FileEntry(
                                        name = File(preview.path).name,
                                        isDirectory = false,
                                        sizeBytes = preview.byteCount.toLong(),
                                        modifiedAtUs = null,
                                        isReadable = true,
                                    )
                                    pendingDownload = entry to preview.path
                                    createDocumentLauncher.launch(entry.name)
                                },
                            )
                        } else FileExplorerScreen(
                            currentDir = currentRemoteDir ?: appSettings.lastVisitedDir ?: "~",
                            entries = remoteFileEntries,
                            loading = remoteDirLoading || previewLoading,
                            error = remoteDirError,
                            downloads = fileExplorerState.downloads,
                            onNavigate = { dir -> navigateRemoteForward(dir) },
                            onOpenFile = { entry -> requestFilePreview(entry) },
                            onDownloadFile = { entry ->
                                pendingDownload = entry to File(currentRemoteDir ?: "~", entry.name).path
                                createDocumentLauncher.launch(entry.name)
                            },
                            onUploadFile = { openDocumentLauncher.launch(arrayOf("*/*")) },
                            onPathCopied = {
                                Toast.makeText(context, context.getString(R.string.path_copied), Toast.LENGTH_SHORT).show()
                            },
                            onRefresh = { currentRemoteDir?.let { dir -> requestRemoteDir(dir) } },
                            selected = fileExplorerState.selected,
                            onSelectionChange = { names ->
                                updateFileExplorerState { it.copy(selected = names) }
                            },
                            clipboard = fileExplorerState.clipboard,
                            operationPending = fileExplorerState.operationPending,
                            onCut = { paths ->
                                updateFileExplorerState {
                                    it.copy(clipboard = FileClipboard(paths, isCut = true), selected = emptySet())
                                }
                            },
                            onCopy = { paths ->
                                updateFileExplorerState {
                                    it.copy(clipboard = FileClipboard(paths, isCut = false), selected = emptySet())
                                }
                            },
                            onPaste = {
                                val staged = fileExplorerState.clipboard
                                val target = currentRemoteDir
                                if (staged != null && target != null) {
                                    requestFileOperation(
                                        if (staged.isCut) FileOperation.MOVE else FileOperation.COPY,
                                        sourcePaths = staged.paths,
                                        destinationPath = target,
                                    )
                                }
                            },
                            onDelete = { paths ->
                                requestFileOperation(FileOperation.DELETE, sourcePaths = paths)
                            },
                            onRename = { path, newName ->
                                requestFileOperation(
                                    FileOperation.RENAME,
                                    sourcePaths = listOf(path),
                                    newName = newName,
                                )
                            },
                            onCreateFolder = { name ->
                                currentRemoteDir?.let { dir ->
                                    requestFileOperation(
                                        FileOperation.CREATE_DIRECTORY,
                                        destinationPath = dir,
                                        newName = name,
                                    )
                                }
                            },
                            onCreateFile = { name ->
                                currentRemoteDir?.let { dir ->
                                    requestFileOperation(
                                        FileOperation.CREATE_FILE,
                                        destinationPath = dir,
                                        newName = name,
                                    )
                                }
                            },
                            onCancelDownload = { transferId ->
                                val row = fileExplorerState.downloads.firstOrNull { it.transferId == transferId }
                                if (row?.isUpload == true) {
                                    client?.cancelUpload(transferId)
                                } else {
                                    downloadCoordinator.cancel(transferId)
                                }
                                // Drop the row and confirm here. The sender only
                                // notices the cancel flag on its next pass, and
                                // by the time it reports back the row is gone —
                                // so acknowledging there never showed anything.
                                updateFileExplorerState { state ->
                                    state.copy(downloads = state.downloads.filterNot { it.transferId == transferId })
                                }
                                val canceled = row?.name?.let { context.getString(R.string.transfer_canceled_named, it) }
                                    ?: context.getString(R.string.transfer_canceled)
                                Toast.makeText(context, canceled, Toast.LENGTH_SHORT).show()
                            },
                            onBack = {
                                if (!navigateRemoteBack()) {
                                    updateFileExplorerState { it.copy(visible = false) }
                                }
                            },
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
            }
        }
    }

    // 카메라 프리뷰는 모달 — 풀높이 슬라이드업/다운.
    // 형제 레이어는 선언 순서대로 쌓인다. 예전엔 이 블록이 홈·기기 목록·화면연결보다
    // 먼저 선언돼 스캐너가 그 밑에 깔렸다(카메라는 돌고 QR도 읽히는데 화면엔 안 보임).
    // 모달이라 그 레이어들 뒤에 선언해 맨 위에 그린다.
    AnimatedVisibility(
        visible = showQRScanner,
        enter = NavigationTransitions.modalEnter,
        exit = NavigationTransitions.modalExit,
    ) {
        val context = LocalContext.current
        QRScannerScreen(
            onQRScanned = { payload ->
                onPendingQRPayloadChange(payload)
                deviceStorage.saveDevice(
                    PairedDevice(
                        deviceName = payload.name,
                        macAddress = payload.host,
                        fingerprint = payload.fingerprint,
                        lastConnectedAt = System.currentTimeMillis(),
                        isTrusted = false,
                        tailscaleHost = payload.tailscaleHost,
                        port = payload.port,
                    )
                )
                onRefreshDevices()
                onShowQRScannerChange(false)
            },
            onCancel = { onShowQRScannerChange(false) },
            onNeedHostHelp = { openMacDownloadPage(context) }
        )
    }

    // The dialog is rendered here, not inside the video branch: a terminal-only
    // session has no viewport to draw, and while the ask-dialog was unreachable
    // the back button could never leave home.
    //
    // 변경 전 정책 - "연결 종료" 확인 다이얼로그가 `connected &&
    //   !terminalOnlySession` 브랜치 안에 있었다 → 터미널 전용 세션의 홈에서
    //   백버튼은 pendingDisconnectClient만 세팅하고 아무 UI도 못 보여줬고,
    //   isConnected가 계속 true라 뒤로 종료 자체가 불가능했다.
    // 변경 후 정책 - 다이얼로그를 MainContent 최상위로 올렸다(모달은 분기와
    //   무관하게 어디서든 떠야 한다).
    // 이유 - 사용자 보고: 홈에서 백버튼 연속 종료 동작이 죽어 있었다.
    // 영향 범위 - 연결 종료 확인 플로우 전체(화면 연결/터미널 전용 공통).
    //   동작 순서: 백 → 다이얼로그 → 선택 → 연결 해제 → 백 한 번 더 → 앱 종료.
    // When the lock preference is off, disconnecting asks what to
    // do with the host screen instead of locking outright.
    if (pendingDisconnectClient != null) {
        val disconnectTarget = pendingDisconnectClient
        AlertDialog(
            onDismissRequest = { pendingDisconnectClient = null },
            title = { Text(stringResource(R.string.disconnect_dialog_title)) },
            text = { Text(stringResource(R.string.lock_screen_ask)) },
            // confirmButton renders on the right, emphasized — put the
            // more consequential choice (lock + blank the screen) there
            // so it isn't the easy-to-miss secondary button.
            confirmButton = {
                TextButton(onClick = {
                    endScreenLink(disconnectTarget, lockScreen = true, sleepDisplay = true)
                    pendingDisconnectClient = null
                }) {
                    Text(stringResource(R.string.disconnect_lock_and_screen_off))
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    endScreenLink(disconnectTarget, lockScreen = false, sleepDisplay = false)
                    pendingDisconnectClient = null
                }) {
                    Text(stringResource(R.string.screen_off_keep))
                }
            },
        )
    }
}

@Composable
fun ConnectionScreen(
    connectionState: ConnectionState,
    connectionError: String?,
    /** 페어링 승인 대기 중 — 맥의 Approve 알럿이 열려 있다. 진행 바 아래 안내. */
    awaitingPairingApproval: Boolean = false,
    devices: List<PairedDevice>,
    /** 연결된 세션의 호스트(연결됨일 때만 non-null). 기기 행 아이콘 테두리용. */
    connectedHost: String? = null,
    /** 터미널 전용 세션의 상태는 워크스페이스가 자체 UI로 안내한다. */
    terminalOnlySession: Boolean = false,
    initialHost: String,
    initialFingerprint: String,
    initialPort: String,
    onConnect: (host: String, port: Int, fingerprint: String) -> Unit,
    onConnectDevice: (PairedDevice, String) -> Unit,
    onSaveManualDevice: (host: String, port: Int, fingerprint: String) -> Unit,
    onScanQRCode: () -> Unit,
    onDownloadMac: () -> Unit,
    onOpenTerminal: (PairedDevice) -> Unit = {},
    /** 연결에 실패한 Mac(깨우기 주소가 있을 때만). 오류 카드에 "Mac 깨우기"를 띄운다. */
    wakeTarget: PairedDevice? = null,
    onWakeDevice: (PairedDevice) -> Unit = {},
    /** 홈 기기 행을 눌렀다 — 기기 관리에서 그 기기를 연다. */
    onOpenDevice: (PairedDevice) -> Unit = {},
    modifier: Modifier = Modifier
) {
    Box(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // 연결 상태 안내는 기기 아이콘의 초록 테두리가 담당한다(연결된 기기만
            // 표시). 상단 카드는 사용자가 홈에서 직접 시작한 연결의 진행(연결 중)이나
            // 실패(오류 메시지)일 때만 뜬다. 터미널 전용 세션의 상태는 홈에서 아예
            // 내보내지 않는다 — 진입/퇴장 슬라이드 중인 홈이 카드 삽입으로 레이아웃
            // 밀리며 떨리는 원인이었고, 재연결 안내는 워크스페이스가 자체 배너로 한다.
            val showStatusCard = !terminalOnlySession && connectionState == ConnectionState.ERROR
            // 오류 카드(원인 메시지)만 expandVertically로 펼쳐진다. 연결 중은 카드를
            // 쓰지 않는다 — 펼침이 아무리 부드러워도 목록이 아래로 내려가면 연결
            // 동작이 '내려가는 모션'으로 읽힌다는 사용자 피드백(진행 바는 아래 Box).
            AnimatedVisibility(
                visible = showStatusCard,
                enter = expandVertically(tween(300)) + fadeIn(tween(300)),
                exit = shrinkVertically(tween(250)) + fadeOut(tween(200)),
            ) {
                Column {
                    StatusIndicator(
                        connectionState = connectionState,
                        connectionError = connectionError,
                        onWake = wakeTarget?.let { target -> { onWakeDevice(target) } },
                    )

                    Spacer(modifier = Modifier.height(24.dp))
                }
            }

            HomeRegisteredDeviceList(
                devices = devices,
                connectedHost = connectedHost,
                onConnectDevice = onConnectDevice,
                onOpenTerminal = onOpenTerminal,
                onOpenDevice = onOpenDevice,
                onScanQRCode = onScanQRCode,
                onDownloadMac = onDownloadMac,
            )

            Spacer(modifier = Modifier.height(14.dp))

            ManualEntryCard(
                initialHost = initialHost,
                initialPort = initialPort,
                initialFingerprint = initialFingerprint,
                connecting = connectionState == ConnectionState.CONNECTING,
                onSaveManualDevice = onSaveManualDevice,
            )

            Spacer(modifier = Modifier.height(24.dp))

            Text(
                text = "v${BuildConfig.VERSION_NAME}",
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Spacer(modifier = Modifier.height(8.dp))
        }

        // 연결 중 진행 바 — 레이아웃을 전혀 밀지 않고 화면 최상단에만 얹는다.
        // 페어링 승인 대기 중이면 그 아래 안내를 함께 얹는다: 사용자가 맥을
        // 봐야 승인이 끝나는데 승인 없이는 기기 등록도 완료되지 않는다.
        if (!terminalOnlySession && connectionState == ConnectionState.CONNECTING) {
            Column(
                modifier = Modifier.align(Alignment.TopCenter),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                if (awaitingPairingApproval) {
                    Text(
                        text = stringResource(R.string.pairing_awaiting_approval_hint),
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun HomeRegisteredDeviceList(
    devices: List<PairedDevice>,
    connectedHost: String?,
    onConnectDevice: (PairedDevice, String) -> Unit,
    onOpenTerminal: (PairedDevice) -> Unit,
    onScanQRCode: () -> Unit,
    onDownloadMac: () -> Unit,
    onOpenDevice: (PairedDevice) -> Unit = {},
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column {
                Text(
                    text = stringResource(R.string.registered_devices),
                    fontSize = 17.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                Text(
                    text = stringResource(R.string.saved, devices.size),
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            OutlinedButton(
                onClick = onScanQRCode,
                shape = RoundedCornerShape(12.dp),
            ) {
                Icon(
                    imageVector = Icons.Default.QrCodeScanner,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(stringResource(R.string.scan_qr))
            }
        }

        HomeMacInstallBanner(
            onDownloadMac = onDownloadMac,
        )

        if (devices.isEmpty()) {
            Text(
                text = stringResource(R.string.no_registered_devices),
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(12.dp))
                    .padding(14.dp),
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            devices.forEach { device ->
                HomeDeviceRow(
                    device = device,
                    connectedHost = connectedHost,
                    onConnectDevice = onConnectDevice,
                    onOpenTerminal = onOpenTerminal,
                    onOpen = { onOpenDevice(device) },
                )
            }
        }
    }
}

@Composable
private fun HomeMacInstallBanner(onDownloadMac: () -> Unit) {
    // Previously this card swapped surface->surfaceVariant(0.5 alpha) and
    // dropped elevation the moment the first device was registered to
    // de-emphasize the download hint. The sudden recolor read as a render
    // bug (user report); keep one stable style.
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface,
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.Default.Download,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(22.dp),
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = stringResource(R.string.home_install_banner),
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = stringResource(R.string.home_install_banner_desc),
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            TextButton(onClick = onDownloadMac) {
                Text(stringResource(R.string.download), fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun HomeDeviceRow(
    device: PairedDevice,
    connectedHost: String?,
    onConnectDevice: (PairedDevice, String) -> Unit,
    onOpenTerminal: (PairedDevice) -> Unit,
    /** 행(단추 밖)을 눌렀다 — 기기 화면은 기기 관리에서 이 기기를 열고, 기기 변경 시트는 이 Mac 으로 바꾼다. */
    onOpen: () -> Unit = {},
    onLongPress: (() -> Unit)? = null,
    /** 기기 변경 시트의 행: 행 자체가 워크스페이스를 열어 터미널 단추를 빼고, 화면 연결은 재생 아이콘으로 보인다. */
    inSwitcher: Boolean = false,
) {
    var connectMenuExpanded by remember { mutableStateOf(false) }
    val tailscaleHost = device.tailscaleHost?.takeIf { it.isNotBlank() && !it.equals(device.macAddress, ignoreCase = true) }
    // 연결됨 표시는 이 행의 아이콘 테두리가 담당한다 — 상태 카드가 사라진 만큼
    // 연결된 기기가 홈에서 한눈에 보여야 한다.
    val connected = connectedHost != null && (
        connectedHost.equals(device.tailscaleHost, ignoreCase = true) ||
            connectedHost.equals(device.macAddress, ignoreCase = true)
        )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surface)
            .combinedClickable(onClick = onOpen, onLongClick = onLongPress)
            .padding(horizontal = 12.dp, vertical = if (inSwitcher) 6.dp else 12.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = Icons.Default.Devices,
            contentDescription = if (connected) stringResource(R.string.status_connected) else null,
            tint = MaterialTheme.colorScheme.primary,
            // 패딩은 항상 동일하게 — 테두리 on/off로 행 높이가 변하면 전환 중인
            // 홈 리스트가 떨린다. 테두리는 36dp 원 안쪽에 그려진다.
            modifier = Modifier
                .size(36.dp)
                .border(
                    width = if (connected) 1.5.dp else 0.dp,
                    color = if (connected) DeviceConnectedGreen else Color.Transparent,
                    shape = CircleShape,
                )
                .background(MaterialTheme.colorScheme.primaryContainer, CircleShape)
                .padding(8.dp),
        )
        // Without its own line height every line here would be as tall as body text (24sp).
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = device.alias ?: device.deviceName,
                fontSize = 15.sp,
                lineHeight = 20.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
            )
            Text(
                text = "${device.macAddress}:${device.port}",
                fontSize = 12.sp,
                lineHeight = 16.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
            Text(
                text = "Fingerprint ${device.fingerprint.takeLast(8)}",
                fontSize = 11.sp,
                lineHeight = 16.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
        }
        if (!inSwitcher) {
            IconButton(onClick = { onOpenTerminal(device) }) {
                Icon(
                    imageVector = Icons.Default.Terminal,
                    contentDescription = "Terminal Workspace",
                    tint = MaterialTheme.colorScheme.primary,
                )
            }
        }
        Box {
            Button(
                onClick = {
                    if (tailscaleHost == null) {
                        onConnectDevice(device, device.macAddress)
                    } else {
                        connectMenuExpanded = true
                    }
                },
                modifier = if (inSwitcher) Modifier.size(width = 48.dp, height = 44.dp) else Modifier,
                shape = RoundedCornerShape(12.dp),
                contentPadding = if (inSwitcher) PaddingValues(0.dp) else ButtonDefaults.ContentPadding,
            ) {
                if (inSwitcher) {
                    Icon(Icons.Default.PlayArrow, contentDescription = stringResource(R.string.connect_screen))
                } else {
                    Text(stringResource(R.string.connect_button))
                }
            }
            DropdownMenu(
                expanded = connectMenuExpanded,
                onDismissRequest = { connectMenuExpanded = false },
            ) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.host_label)) },
                    onClick = {
                        connectMenuExpanded = false
                        onConnectDevice(device, device.macAddress)
                    },
                )
                tailscaleHost?.let { host ->
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.tailscale)) },
                        onClick = {
                            connectMenuExpanded = false
                            onConnectDevice(device, host)
                        },
                    )
                }
            }
        }
    }
}

/**
 * 워크스페이스에서 여는 기기 변경 시트. 행을 누르면 그 Mac 의 섹션으로 가고, 재생 단추는 화면 연결,
 * 길게 누르면 기기 관리를 연다. 맨 아래에 기기 추가(QR 스캔)가 있다.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DeviceSwitcherSheet(
    devices: List<PairedDevice>,
    connectedHost: String?,
    /** Upper-case fingerprints of the Macs connected besides the main one (MacLinks). */
    connectedMacs: Set<String> = emptySet(),
    onSwitch: (PairedDevice) -> Unit,
    onConnectDevice: (PairedDevice, String) -> Unit,
    onManageDevice: (PairedDevice) -> Unit,
    onAddDevice: () -> Unit,
    onDismiss: () -> Unit,
) {
    // Opening half way would hide the add button below the fold.
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        DeviceSwitcherContent(
            devices = devices,
            connectedHost = connectedHost,
            connectedMacs = connectedMacs,
            onSwitch = onSwitch,
            onConnectDevice = onConnectDevice,
            onManageDevice = onManageDevice,
            onAddDevice = onAddDevice,
        )
    }
}

@Composable
internal fun DeviceSwitcherContent(
    devices: List<PairedDevice>,
    connectedHost: String?,
    connectedMacs: Set<String> = emptySet(),
    onSwitch: (PairedDevice) -> Unit,
    onConnectDevice: (PairedDevice, String) -> Unit,
    onManageDevice: (PairedDevice) -> Unit,
    onAddDevice: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            text = stringResource(R.string.device_switch_title),
            fontSize = 17.sp,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
        )
        // The list scrolls on its own so that adding a device stays in reach.
        Column(
            modifier = Modifier
                .heightIn(max = 380.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            devices.forEach { device ->
                HomeDeviceRow(
                    device = device,
                    connectedHost = if (device.fingerprint.uppercase() in connectedMacs) device.macAddress else connectedHost,
                    onConnectDevice = onConnectDevice,
                    onOpenTerminal = onSwitch,
                    onOpen = { onSwitch(device) },
                    onLongPress = { onManageDevice(device) },
                    inSwitcher = true,
                )
            }
        }
        AddDeviceButton(onAddDevice)
    }
}

/** 기기 추가(QR 스캔). 기기 변경 시트의 맨 아래와 워크스페이스의 마지막 Mac 섹션 밑에 둔다. */
@Composable
internal fun AddDeviceButton(onClick: () -> Unit, modifier: Modifier = Modifier) {
    OutlinedButton(
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
    ) {
        Icon(imageVector = Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(modifier = Modifier.width(6.dp))
        Text(stringResource(R.string.add_device))
    }
}

/** 앱 로고와 이름. 기기 화면과 워크스페이스의 상단 막대가 같이 쓴다. */
@Composable
internal fun BeamLinkAppBarTitle() {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(
            painter = painterResource(id = R.mipmap.ic_launcher_foreground),
            contentDescription = null,
            modifier = Modifier.size(28.dp),
            tint = Color.Unspecified,
        )
        Text(
            text = stringResource(id = R.string.app_title),
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
        )
    }
}

/** Landing view for terminal-only connections: connected, no video session. */
@Composable
fun QRPairingConfirmationDialog(
    payload: QRPayload,
    onConnect: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = Icons.Default.QrCodeScanner,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
            )
        },
        title = { Text(stringResource(R.string.device_saved_format, payload.name)) },
        text = {
            Text(
                text = buildString {
                    append("Choose where to connect. You can also connect later from paired devices.\n\n")
                    payload.tailscaleHost?.let { append("Tailscale: $it:${payload.port}\n") }
                    append("Host: ${payload.host}:${payload.port}\nFingerprint: ${payload.fingerprint}")
                },
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        },
        confirmButton = {
            Button(onClick = { onConnect(payload.tailscaleHost ?: payload.host) }) {
                Text(if (payload.tailscaleHost != null) "Connect Tailscale" else "Connect")
            }
        },
        dismissButton = {
            Row {
                if (payload.tailscaleHost != null) {
                    TextButton(onClick = { onConnect(payload.host) }) {
                        Text(stringResource(R.string.connect_host))
                    }
                }
                TextButton(onClick = onDismiss) {
                    Text(stringResource(R.string.later))
                }
            }
        }
    )
}

/** 연결됨 상태의 초록 — 홈 상태 카드와 기기 아이콘 테두리가 공유한다. */
val DeviceConnectedGreen = Color(0xFF10B981)

@Composable
fun StatusIndicator(
    connectionState: ConnectionState,
    connectionError: String?,
    modifier: Modifier = Modifier,
    /** 연결에 실패한 Mac 이 깨우기 주소를 갖고 있으면 "Mac 깨우기" 버튼을 보인다. */
    onWake: (() -> Unit)? = null,
) {
    val iconPainter = painterResource(id = R.mipmap.ic_launcher_foreground)
    val (label, color) = when (connectionState) {
        ConnectionState.IDLE -> Pair(stringResource(id = R.string.status_disconnected), Color(0xFF94A3B8))
        ConnectionState.CONNECTING -> Pair(stringResource(id = R.string.status_connecting), MaterialTheme.colorScheme.primary)
        ConnectionState.CONNECTED -> Pair(stringResource(id = R.string.status_connected), DeviceConnectedGreen)
        ConnectionState.ERROR -> Pair(stringResource(id = R.string.status_error), MaterialTheme.colorScheme.error)
    }

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(
            containerColor = color.copy(alpha = 0.1f)
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                painter = iconPainter,
                contentDescription = null,
                tint = Color.Unspecified,
                modifier = Modifier.size(24.dp)
            )

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = label,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    color = color
                )

                AnimatedVisibility(visible = connectionError != null) {
                    Text(
                        text = connectionError ?: "",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }
                if (onWake != null && connectionState == ConnectionState.ERROR) {
                    TextButton(
                        onClick = onWake,
                        contentPadding = PaddingValues(horizontal = 0.dp, vertical = 4.dp),
                    ) {
                        Text(stringResource(R.string.wake_mac_action), fontSize = 13.sp)
                    }
                    Text(
                        text = stringResource(R.string.wake_mac_hint),
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            if (connectionState == ConnectionState.CONNECTING) {
                val infiniteTransition = rememberInfiniteTransition(label = "status_pulse")
                val alpha by infiniteTransition.animateFloat(
                    initialValue = 0.3f,
                    targetValue = 1f,
                    animationSpec = infiniteRepeatable(
                        animation = tween(800),
                        repeatMode = RepeatMode.Reverse
                    ),
                    label = "status_alpha"
                )

                CircularProgressIndicator(
                    color = color,
                    strokeWidth = 2.dp,
                    modifier = Modifier
                        .size(20.dp)
                        .alpha(alpha)
                )
            }
        }
    }
}

@Composable
private fun ControlScreenActionCluster(
    containerWidthPx: Float,
    containerHeightPx: Float,
    clusterDragX: Float,
    clusterDragY: Float,
    onClusterDragXChange: (Float) -> Unit,
    onClusterDragYChange: (Float) -> Unit,
    onReconnect: () -> Unit,
    onRefitViewport: () -> Unit,
    onWake: () -> Unit,
    onOpenDiagnostics: () -> Unit,
    onOpenSettings: () -> Unit,
    onDisconnect: () -> Unit,
    onOpenFiles: () -> Unit,
    onOpenTerminal: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var localX by rememberSaveable { mutableStateOf(clusterDragX) }
    var localY by rememberSaveable { mutableStateOf(clusterDragY) }
    val dragEndX = rememberUpdatedState(clusterDragX)
    val dragEndY = rememberUpdatedState(clusterDragY)
    // Measured rather than assumed: the cluster's own size changes with its
    // content (icon count, density), so the clamp range has to track it.
    var clusterWidthPx by remember { mutableStateOf(0f) }
    var clusterHeightPx by remember { mutableStateOf(0f) }

    fun maxX() = (containerWidthPx - clusterWidthPx).coerceAtLeast(0f)
    fun maxY() = (containerHeightPx - clusterHeightPx).coerceAtLeast(0f)

    LaunchedEffect(clusterDragX) { localX = clusterDragX.coerceIn(0f, maxX()) }
    LaunchedEffect(clusterDragY) { localY = clusterDragY.coerceIn(0f, maxY()) }
    // The container can resize (rotation, window resize) after a position was
    // saved, so re-clamp against the current bounds whenever they change too.
    LaunchedEffect(containerWidthPx, containerHeightPx, clusterWidthPx, clusterHeightPx) {
        val clampedX = localX.coerceIn(0f, maxX())
        val clampedY = localY.coerceIn(0f, maxY())
        if (clampedX != localX || clampedY != localY) {
            localX = clampedX
            localY = clampedY
            onClusterDragXChange(clampedX)
            onClusterDragYChange(clampedY)
        }
    }

    Surface(
        modifier = modifier
            .onSizeChanged { size ->
                clusterWidthPx = size.width.toFloat()
                clusterHeightPx = size.height.toFloat()
            }
            .offset { IntOffset(localX.roundToInt(), localY.roundToInt()) }
            .pointerInput(Unit) {
                detectDragGestures(
                    onDragStart = {
                        localX = dragEndX.value
                        localY = dragEndY.value
                    },
                    onDragEnd = {
                        onClusterDragXChange(localX)
                        onClusterDragYChange(localY)
                    },
                    onDragCancel = {
                        onClusterDragXChange(localX)
                        onClusterDragYChange(localY)
                    },
                    onDrag = { change, dragAmount ->
                        change.consume()
                        localX = (localX + dragAmount.x).coerceIn(0f, maxX())
                        localY = (localY + dragAmount.y).coerceIn(0f, maxY())
                    }
                )
            },
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.82f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        shadowElevation = 4.dp,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ClusterIconButton(
                imageVector = Icons.Default.Sync,
                label = stringResource(R.string.reconnect),
                onClick = onReconnect,
            )
            ClusterIconButton(
                imageVector = Icons.Default.AspectRatio,
                label = stringResource(R.string.fit_screen),
                onClick = onRefitViewport,
            )
            ClusterIconButton(
                // What this actually does is turn the Mac's display back on,
                // so show a monitor waking up. A power glyph read as "shut
                // down" and a sun read as a brightness slider.
                imageVector = Icons.Default.SettingsBrightness,
                label = stringResource(R.string.wake_mac_screen),
                onClick = onWake,
            )
            ClusterIconButton(
                imageVector = Icons.Default.Folder,
                label = stringResource(R.string.files),
                onClick = onOpenFiles,
            )
            ClusterIconButton(
                // Terminal workspace is reachable mid-session so screen
                // control and terminal use the same paired connection;
                // entering it stops video streaming (terminal-only use).
                imageVector = Icons.Default.Terminal,
                label = stringResource(R.string.terminal),
                onClick = onOpenTerminal,
            )
            ClusterIconButton(
                // The diagnostics screen is about link quality — RTT, loss,
                // bitrate — so a signal meter says more than a bar chart.
                imageVector = Icons.Default.NetworkCheck,
                label = stringResource(R.string.diagnostics),
                onClick = onOpenDiagnostics,
            )
            ClusterIconButton(
                imageVector = Icons.Default.Settings,
                label = stringResource(R.string.settings_button),
                onClick = onOpenSettings,
            )
            ClusterIconButton(
                imageVector = Icons.Default.Close,
                label = stringResource(R.string.disconnect_button),
                tint = MaterialTheme.colorScheme.error,
                onClick = onDisconnect,
            )
        }
    }
}

/**
 * An action-cluster button whose name appears on a long press. The cluster is
 * all icons with no room for labels, and several of them are destructive enough
 * that guessing is expensive.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ClusterIconButton(
    imageVector: ImageVector,
    label: String,
    onClick: () -> Unit,
    tint: Color = MaterialTheme.colorScheme.onSurfaceVariant,
) {
    var tooltipVisible by remember { mutableStateOf(false) }
    val hapticView = LocalView.current

    LaunchedEffect(tooltipVisible) {
        if (tooltipVisible) {
            delay(1600)
            tooltipVisible = false
        }
    }

    Box {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .combinedClickable(
                    onClick = onClick,
                    onLongClick = {
                        tooltipVisible = true
                        hapticView.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                    },
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = imageVector,
                contentDescription = label,
                tint = tint,
            )
        }

        if (tooltipVisible) {
            Popup(
                alignment = Alignment.BottomCenter,
                offset = IntOffset(0, with(LocalDensity.current) { 46.dp.roundToPx() }),
                onDismissRequest = { tooltipVisible = false },
            ) {
                Box(
                    modifier = Modifier
                        .liquidGlassSurface(10.dp)
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                ) {
                    Text(
                        text = label,
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        }
    }
}

@Composable
fun ControlScreen(
    client: MsQuicClient?,
    inputSessionId: UUID?,
    onInputSessionIdDiscovered: (UUID) -> Unit,
    connectionState: ConnectionState,
    appSettings: AppSettings,
    decoderProfile: DecoderProfile,
    remoteTextInputFocused: Boolean,
    monitors: List<RemoteMonitorInfo>,
    selectedMonitorId: String?,
    videoStreamResetNonce: Long,
    debugViewportState: DebugViewportState? = null,
    onMonitorSelected: (RemoteMonitorInfo) -> Unit,
    onRemoteClipboardRequested: (UUID?) -> Unit,
    onDisconnect: () -> Unit,
    viewportZoomScale: Float = 1f,
    onViewportZoomScaleChange: (Float) -> Unit = {},
    viewportPanX: Float = 0f,
    onViewportPanXChange: (Float) -> Unit = {},
    viewportPanY: Float = 0f,
    onViewportPanYChange: (Float) -> Unit = {},
    viewportInitialized: Boolean = false,
    onViewportInitializedChange: (Boolean) -> Unit = {},
    refitViewportNonce: Int = 0,
    onControlBarHeightChange: (Int) -> Unit = {},
    /** 영상이 그려지는 영역의 화소 크기(반올림)와 그때의 화면 방향. 반올림 값이 바뀔 때만 부른다. */
    onViewportPixelsChange: (width: Int, height: Int, orientation: Int) -> Unit = { _, _, _ -> },
    modifier: Modifier = Modifier
) {
    val activeInputSessionId = inputSessionId
    var remoteSurfaceView by remember { mutableStateOf<RemoteSurfaceView?>(null) }
    var panOffset by remember(decoderProfile) { mutableStateOf(Offset(viewportPanX, viewportPanY)) }
    var zoomScale by remember(decoderProfile) { mutableStateOf(viewportZoomScale) }
    var pointerPosition by remember { mutableStateOf(Offset(0.5f, 0.5f)) }
    var virtualPointerViewportPoint by remember { mutableStateOf<Offset?>(null) }
    var hostDragPressed by remember { mutableStateOf(false) }
    // Actual on-screen height of the floating toolbar, so the horizontal fader
    // can sit just above whatever the bar currently is.
    var controlBarHeightPx by remember { mutableStateOf(0) }
    val viewportPointerActions = remember { ViewportPointerActions() }
    var debugViewportApplied by remember(debugViewportState, decoderProfile) { mutableStateOf(false) }
    val density = LocalDensity.current
    val touchSlop = LocalViewConfiguration.current.touchSlop
    val viewportContext = LocalContext.current
    val viewportView = LocalView.current

    LaunchedEffect(panOffset, zoomScale) {
        onViewportPanXChange(panOffset.x)
        onViewportPanYChange(panOffset.y)
        onViewportZoomScaleChange(zoomScale)
    }
    val doubleTapTimeoutMs = ViewConfiguration.getDoubleTapTimeout().toLong()
    val doubleTapSlopPx = remember(viewportContext) { ViewConfiguration.get(viewportContext).scaledDoubleTapSlop.toFloat() }
    var lastVirtualLeftClickUpMs by remember { mutableStateOf(-1L) }
    var lastVirtualLeftClickViewportPoint by remember { mutableStateOf<Offset?>(null) }
    var showPerformanceOverlay by remember { mutableStateOf(appSettings.latencyOverlayEnabled) }
    var performanceMetrics by remember { mutableStateOf<PerformanceMetrics?>(null) }
    val videoLinkMonitor = remember { VideoLinkMonitor() }
    var videoLinkStage by remember { mutableStateOf(VideoLinkStage.WAITING_FOR_HOST) }
    fun setHostDragPressed(pressed: Boolean) {
        if (hostDragPressed == pressed) return
        hostDragPressed = pressed
        if (pressed) {
            remoteSurfaceView?.beginPointerDrag()
        } else {
            remoteSurfaceView?.endPointerDrag()
        }
    }

    DisposableEffect(remoteSurfaceView) {
        val dragSurfaceView = remoteSurfaceView
        onDispose {
            if (hostDragPressed) dragSurfaceView?.endPointerDrag()
        }
    }

    LaunchedEffect(connectionState, inputSessionId, remoteSurfaceView, hostDragPressed) {
        if (hostDragPressed && (connectionState != ConnectionState.CONNECTED || inputSessionId == null || remoteSurfaceView == null)) {
            setHostDragPressed(false)
        }
    }

    LaunchedEffect(connectionState, client, inputSessionId) {
        Log.i(
            "BeamLinkVideo",
            "ControlScreen visible state=$connectionState client=${client != null} session=${inputSessionId != null}"
        )
    }

    // Keyed on the client too: a reconnect now keeps this screen mounted, so
    // the surface would otherwise carry the previous session's decoder state
    // and queued frames into the new one.
    LaunchedEffect(videoStreamResetNonce, remoteSurfaceView, client) {
        val surface = remoteSurfaceView ?: return@LaunchedEffect
        if (videoStreamResetNonce > 0 || client != null) surface.resetVideoStreamState()
    }

    LaunchedEffect(connectionState, client) {
        if (connectionState != ConnectionState.CONNECTED || client == null) {
            performanceMetrics = null
            videoLinkStage = VideoLinkStage.WAITING_FOR_HOST
            return@LaunchedEffect
        }
        while (isActive) {
            performanceMetrics = client.metricsCollector().snapshot()
            // A black screen means nothing on its own; pair the transport's
            // datagram counter with frames that actually reached the surface
            // so the user can tell "still starting" from "not working".
            videoLinkStage = videoLinkMonitor.update(
                receivedDatagrams = client.diagnosticsSnapshot().receivedVideoDatagrams,
                // Decoded, not rendered: the placeholder path paints black and
                // would otherwise report a working picture.
                renderedFrames = remoteSurfaceView?.decodedFrameCount ?: 0L,
                nowMs = SystemClock.elapsedRealtime(),
            )
            delay(500)
        }
    }

    LaunchedEffect(videoStreamResetNonce) {
        videoLinkMonitor.reset()
        videoLinkStage = VideoLinkStage.WAITING_FOR_HOST
    }

    // 재접속이 이 화면을 유지하므로, client 교체 시점에 모니터 기록을 비운다.
    // 이전 세션의 카운터 이력(firstDatagramMs/everRendered)이 남으면 새 세션의
    // 첫 표시가 "영상이 끊김" 같은 오분류로 나올 수 있다.
    LaunchedEffect(client) {
        videoLinkMonitor.reset()
        videoLinkStage = VideoLinkStage.WAITING_FOR_HOST
    }

    Box(
        modifier = modifier.fillMaxSize()
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
                .clipToBounds()
                // 하단 ControlBar 오버레이가 원격 화면 하단을 가리지 않도록 렌더링
                // 영역을 툴바 높이만큼 위로 제한한다. controlBarHeightPx는 onSizeChanged로
                // 측정되며, 첫 프레임은 0이었다가 recomposition으로 즉시 보정된다.
                .padding(bottom = with(density) { controlBarHeightPx.toDp() })
        ) {
            val viewportWidthPx = with(density) { maxWidth.toPx() }
            val viewportHeightPx = with(density) { maxHeight.toPx() }
            // Invariant: surface aspect MUST equal the host display aspect, not the
            // fixed decoderProfile preset. The host maps pointer coords via the real
            // display frame, so surface fraction == host display fraction only when
            // aspects match; otherwise normalized touch diverges (worse at edges).
            val activeMonitor = monitors.firstOrNull { it.id == selectedMonitorId }
                ?: monitors.firstOrNull { it.primary }
                ?: monitors.firstOrNull()
            // 맞춤 가상 화면 요청은 이 영역 크기로 한다(fitRequestPixels). 측정 오차로 매 배치마다 부르지 않게 반올림 값이 키.
            val viewportWidthRounded = viewportWidthPx.roundToInt()
            val viewportHeightRounded = viewportHeightPx.roundToInt()
            val viewportOrientation = LocalConfiguration.current.orientation
            LaunchedEffect(viewportWidthRounded, viewportHeightRounded, viewportOrientation) {
                if (viewportWidthRounded > 0 && viewportHeightRounded > 0) {
                    onViewportPixelsChange(viewportWidthRounded, viewportHeightRounded, viewportOrientation)
                }
            }
            // 뷰포트 고정(fitViewportLocked): Mac 이 폰 영상 영역 비율로 만든 화면을 보내는 중이면 영역을 꽉
            // 채우고 줌·이동을 막는다. 배치·좌표 변환에 쓰는 원격 크기를 영역 크기로 두면 비율 오차(≤1%)만큼
            // 늘려 그려 띠가 없고, 정규화 좌표(0..1)는 그대로 Mac 화면 비율 위치라 입력이 어긋나지 않는다.
            val fitLocked = fitViewportLocked(
                fitEnabled = appSettings.fitDisplayEnabled,
                remoteWidth = activeMonitor?.width?.toFloat(),
                remoteHeight = activeMonitor?.height?.toFloat(),
                viewportWidth = viewportWidthPx,
                viewportHeight = viewportHeightPx,
            )
            val hostDisplayWidthPx = (if (fitLocked) viewportWidthPx else activeMonitor?.width?.toFloat() ?: decoderProfile.width.toFloat())
                .coerceAtLeast(1f)
            val hostDisplayHeightPx = (if (fitLocked) viewportHeightPx else activeMonitor?.height?.toFloat() ?: decoderProfile.height.toFloat())
                .coerceAtLeast(1f)
            val baseSurfaceScale = minOf(
                viewportWidthPx / hostDisplayWidthPx,
                viewportHeightPx / hostDisplayHeightPx,
            )
            val baseSurfaceWidthPx = hostDisplayWidthPx * baseSurfaceScale
            val baseSurfaceHeightPx = hostDisplayHeightPx * baseSurfaceScale
            val minZoom = minViewportZoom(
                fitEnabled = appSettings.fitDisplayEnabled,
                viewportWidth = viewportWidthPx,
                viewportHeight = viewportHeightPx,
                baseWidth = baseSurfaceWidthPx,
                baseHeight = baseSurfaceHeightPx,
            )
            val surfaceWidthPx = baseSurfaceWidthPx * zoomScale
            val surfaceHeightPx = baseSurfaceHeightPx * zoomScale
            val pointerSurfaceScale = baseSurfaceScale * zoomScale

            /*
             * 변경 전 정책 - 맞춤 가상 화면을 켜도 줌·이동 상태가 그대로 남고 핀치 줌이 열려 있었다.
             * 변경 후 정책 - 뷰포트 고정이 되는 순간 줌 1배·이동 0 으로 되돌린다(아래 applyViewportZoom·
             *   applyViewportPan 은 고정 중 아무것도 하지 않는다). 고정이 풀리면 1배에서 예전 동작으로 돌아간다.
             * 변경 이유 - 폰에 맞춘 가상 화면은 1배가 꽉 찬 상태다(2026-12-16).
             * 영향 범위 - 맞춤을 켰고 비율이 맞을 때의 ControlScreen 줌 상태만. 맞춤을 끄면 바뀌지 않는다.
             */
            LaunchedEffect(fitLocked) {
                if (fitLocked && (zoomScale != 1f || panOffset != Offset.Zero)) {
                    zoomScale = 1f
                    panOffset = Offset.Zero
                }
            }

            LaunchedEffect(connectionState) {
                // Re-fit on every connect boundary. viewportInitialized
                // persists across a session (rememberSaveable) so the first
                // fit is recorded, but it must be cleared when the link drops
                // or a reconnect starts — otherwise the next CONNECTED skips
                // the fit and inherits the previous session's zoom/pan, which
                // leaves bars around the host frame on a different display.
                if (connectionState == ConnectionState.CONNECTED && !viewportInitialized) {
                    zoomScale = minZoom
                    panOffset = Offset(0f, 0f)
                    onViewportZoomScaleChange(zoomScale)
                    onViewportPanXChange(0f)
                    onViewportPanYChange(0f)
                    onViewportInitializedChange(true)
                } else if (connectionState != ConnectionState.CONNECTED && viewportInitialized) {
                    onViewportInitializedChange(false)
                }
            }

            LaunchedEffect(refitViewportNonce) {
                if (refitViewportNonce > 0) {
                    zoomScale = minZoom
                    panOffset = Offset(0f, 0f)
                    onViewportZoomScaleChange(zoomScale)
                    onViewportPanXChange(0f)
                    onViewportPanYChange(0f)
                }
            }
            fun mapperTransform(offset: Offset = panOffset, scale: Float = zoomScale): ViewportTransform =
                ViewportMapper.transform(
                    viewportWidth = viewportWidthPx,
                    viewportHeight = viewportHeightPx,
                    remoteWidth = hostDisplayWidthPx,
                    remoteHeight = hostDisplayHeightPx,
                    zoom = scale,
                    panX = offset.x,
                    panY = offset.y,
                )
            val currentViewportTransform = mapperTransform()
            val surfaceOffset = Offset(currentViewportTransform.panX, currentViewportTransform.panY)
            fun clampedSurfaceOffset(next: Offset, scale: Float = zoomScale): Offset {
                val renderedWidth = baseSurfaceWidthPx * scale
                val renderedHeight = baseSurfaceHeightPx * scale
                val minPanX = (viewportWidthPx - renderedWidth).coerceAtMost(0f)
                val minPanY = (viewportHeightPx - renderedHeight).coerceAtMost(0f)
                val next = Offset(
                    x = next.x.coerceIn(minPanX, 0f),
                    y = next.y.coerceIn(minPanY, 0f),
                )
                val transform = mapperTransform(next, scale)
                return Offset(transform.panX, transform.panY)
            }
            fun visibleRemoteLeft(offset: Offset = panOffset): Float = maxOf(0f, mapperTransform(offset).panX)
            fun visibleRemoteTop(offset: Offset = panOffset): Float = maxOf(0f, mapperTransform(offset).panY)
            fun visibleRemoteRight(offset: Offset = panOffset): Float {
                val transform = mapperTransform(offset)
                return minOf(viewportWidthPx, transform.panX + transform.renderedWidth).coerceAtLeast(visibleRemoteLeft(offset))
            }
            fun visibleRemoteBottom(offset: Offset = panOffset): Float {
                val transform = mapperTransform(offset)
                return minOf(viewportHeightPx, transform.panY + transform.renderedHeight).coerceAtLeast(visibleRemoteTop(offset))
            }
            fun clampToVisibleRemote(point: Offset, offset: Offset = panOffset): Offset {
                val left = visibleRemoteLeft(offset)
                val top = visibleRemoteTop(offset)
                val right = visibleRemoteRight(offset)
                val bottom = visibleRemoteBottom(offset)
                if (right <= left || bottom <= top) return Offset(viewportWidthPx / 2f, viewportHeightPx / 2f)
                return Offset(
                    x = point.x.coerceIn(left, right),
                    y = point.y.coerceIn(top, bottom),
                )
            }
            fun currentVirtualPointerViewportPoint(): Offset {
                val point = virtualPointerViewportPoint ?: Offset(viewportWidthPx / 2f, viewportHeightPx / 2f)
                return clampToVisibleRemote(point)
            }

            fun stablePointerAnchor(offset: Offset = panOffset): Offset {
                val point = currentVirtualPointerViewportPoint()
                if (point.x in 0f..viewportWidthPx && point.y in 0f..viewportHeightPx) return point
                return Offset(viewportWidthPx / 2f, viewportHeightPx / 2f)
            }

            fun syncVirtualPointerToViewport(
                anchor: Offset,
                offset: Offset,
                renderedWidth: Float = surfaceWidthPx,
                renderedHeight: Float = surfaceHeightPx,
            ) {
                val transform = mapperTransform(offset)
                val point = ViewportMapper.clampViewportPointToRenderedSurface(transform, anchor.x, anchor.y)
                val pointOffset = Offset(point.x, point.y)
                virtualPointerViewportPoint = pointOffset
                val mapped = ViewportMapper.viewportToNormalized(transform, point.x, point.y)
                val normalized = Offset(mapped.x, mapped.y)
                pointerPosition = normalized
                remoteSurfaceView?.setVirtualPointerPosition(normalized.x.toDouble(), normalized.y.toDouble())
            }

            /*
             * 변경 전 정책 - 최소 배율에서는 이동을 받지 않았다.
             * 변경 후 정책 - 맞춤을 켠 경우(고정 중은 제외) 최소 배율에서도 이동을 받는다. 범위는 영상 안으로 제한된다.
             * 변경 이유 - 영역을 완전히 덮는 최소 배율에서는 한쪽 축이 영역 밖으로 넘쳐, 막으면 가려진 곳을 볼 수 없다.
             * 영향 범위 - 맞춤을 켰고 화면 비율이 영역과 다를 때의 이동만. 맞춤을 끄면 바뀌지 않는다.
             */
            fun applyViewportPan(delta: Offset, offset: Offset = panOffset): Offset {
                if (fitLocked || (!appSettings.fitDisplayEnabled && zoomScale <= minZoom)) return offset
                val anchor = stablePointerAnchor(offset)
                val nextState = ViewportMapper.applyPan(
                    state = ViewportMapper.state(mapperTransform(offset), anchor.x, anchor.y),
                    dx = delta.x,
                    dy = delta.y,
                )
                val next = Offset(nextState.transform.panX, nextState.transform.panY)
                panOffset = next
                syncVirtualPointerToViewport(Offset(nextState.pointer.x, nextState.pointer.y), next)
                Log.i(
                    "BeamLinkViewport",
                    "viewport_pan delta_x=${delta.x} delta_y=${delta.y} pan_x=${next.x} pan_y=${next.y} zoom=$zoomScale",
                )
                return next
            }
            fun applyViewportZoom(zoom: Float, focus: Offset = Offset(viewportWidthPx / 2f, viewportHeightPx / 2f)): Offset {
                // 뷰포트 고정(맞춤 가상 화면이 영역에 꽉 참) 중엔 핀치 줌을 받지 않는다. 맞춤을 끄면 예전 그대로.
                if (fitLocked) return panOffset
                if (zoomScale <= minZoom && zoom <= 1f) return panOffset
                val pointerAnchor = stablePointerAnchor()
                val nextState = ViewportMapper.applyZoom(
                    state = ViewportMapper.state(mapperTransform(), pointerAnchor.x, pointerAnchor.y),
                    focusX = focus.x,
                    focusY = focus.y,
                    zoomDelta = zoom,
                )
                zoomScale = nextState.transform.zoom.coerceAtLeast(minZoom)
                panOffset = Offset(nextState.transform.panX, nextState.transform.panY)
                syncVirtualPointerToViewport(Offset(nextState.pointer.x, nextState.pointer.y), panOffset)
                return panOffset
            }
            fun viewportTransform(offset: Offset = panOffset): RemoteSurfaceViewport {
                val transform = mapperTransform(offset)
                return RemoteSurfaceViewport(
                    offsetX = transform.panX,
                    offsetY = transform.panY,
                    renderedWidth = transform.renderedWidth,
                    renderedHeight = transform.renderedHeight,
                )
            }
            fun moveVirtualPointerViewportBy(delta: Offset) {
                val cursor = currentVirtualPointerViewportPoint()
                val nextState = ViewportMapper.movePointerBy(
                    state = ViewportMapper.state(mapperTransform(), cursor.x, cursor.y),
                    dx = delta.x,
                    dy = delta.y,
                )
                panOffset = Offset(nextState.transform.panX, nextState.transform.panY)
                zoomScale = nextState.transform.zoom.coerceAtLeast(minZoom)
                syncVirtualPointerToViewport(Offset(nextState.pointer.x, nextState.pointer.y), panOffset)
                val normalized = ViewportMapper.viewportToNormalized(nextState.transform, nextState.pointer.x, nextState.pointer.y)
                Log.i(
                    "BeamLinkViewport",
                    "pointer_move viewport_x=${nextState.pointer.x} viewport_y=${nextState.pointer.y} normalized_x=${normalized.x} normalized_y=${normalized.y} pan_x=${panOffset.x} pan_y=${panOffset.y} zoom=$zoomScale",
                )
                remoteSurfaceView?.dragPointerToNormalized(normalized.x.toDouble(), normalized.y.toDouble())
            }
            fun nextVirtualPointerLeftClickCount(cursor: Offset): Int {
                val nowMs = SystemClock.uptimeMillis()
                val previous = lastVirtualLeftClickViewportPoint
                val clickCount = if (
                    previous != null &&
                    lastVirtualLeftClickUpMs >= 0L &&
                    nowMs - lastVirtualLeftClickUpMs <= doubleTapTimeoutMs &&
                    hypot(cursor.x - previous.x, cursor.y - previous.y) <= doubleTapSlopPx
                ) {
                    2
                } else {
                    1
                }
                lastVirtualLeftClickUpMs = nowMs
                lastVirtualLeftClickViewportPoint = cursor
                return clickCount
            }
            fun clickVirtualPointer(button: Int) {
                val surface = remoteSurfaceView ?: return
                val cursor = currentVirtualPointerViewportPoint()
                val transform = mapperTransform()
                val normalized = ViewportMapper.viewportToNormalized(transform, cursor.x, cursor.y)
                val clickCount = if (button == LEFT_BUTTON) nextVirtualPointerLeftClickCount(cursor) else 1
                Log.i(
                    "BeamLinkViewport",
                    "pointer_click source=jog button=$button click_count=$clickCount viewport_x=${cursor.x} viewport_y=${cursor.y} normalized_x=${normalized.x} normalized_y=${normalized.y} zoom=$zoomScale pan_x=${panOffset.x} pan_y=${panOffset.y}",
                )
                if (button == LEFT_BUTTON) {
                    surface.leftClickAtNormalized(normalized.x.toDouble(), normalized.y.toDouble(), clickCount = clickCount)
                } else {
                    surface.rightClickAtNormalized(normalized.x.toDouble(), normalized.y.toDouble())
                }
                syncVirtualPointerToViewport(cursor, panOffset)
            }
            SideEffect {
                viewportPointerActions.onJog = { delta ->
                    moveVirtualPointerViewportBy(delta)
                }
                viewportPointerActions.onLeftClick = { clickVirtualPointer(LEFT_BUTTON) }
                viewportPointerActions.onRightClick = { clickVirtualPointer(RIGHT_BUTTON) }
            }
            val latestPanOffset by rememberUpdatedState(surfaceOffset)
            val latestApplyViewportPan by rememberUpdatedState<(Offset, Offset) -> Offset>({ delta, offset ->
                applyViewportPan(delta, offset)
            })
            val latestApplyViewportZoom by rememberUpdatedState<(Float, Offset) -> Offset>({ zoom, focus ->
                applyViewportZoom(zoom, focus)
            })
            val latestOnViewportJog by rememberUpdatedState<(Offset) -> Unit>({ delta ->
                viewportPointerActions.onJog(delta)
            })
            val latestOnViewportLeftClick by rememberUpdatedState<() -> Unit>({
                viewportPointerActions.onLeftClick()
            })
            val latestOnViewportRightClick by rememberUpdatedState<() -> Unit>({
                viewportPointerActions.onRightClick()
            })
            val latestOnViewportLongPressHaptic by rememberUpdatedState<() -> Unit>({
                performLongPressVibration(viewportContext, viewportView)
            })
            AndroidView(
                factory = { context ->
                    Log.i("BeamLinkVideo", "RemoteSurfaceView factory creating viewer")
                    RemoteSurfaceView(context).apply {
                        remoteSurfaceView = this
                        onPointerPositionChanged = { x, y -> pointerPosition = Offset(x.toFloat(), y.toFloat()) }
                        bindControlClient(client, activeInputSessionId)
                        configureDecoder(decoderProfile, appSettings.latencyOverlayEnabled)
        setPointerViewportScale(pointerSurfaceScale)
        layoutParams = ViewGroup.LayoutParams(baseSurfaceWidthPx.toInt(), baseSurfaceHeightPx.toInt())
        setRenderedSurfaceSize(baseSurfaceWidthPx, baseSurfaceHeightPx)
        setRemoteDisplaySize(hostDisplayWidthPx, hostDisplayHeightPx)
        setViewerGestureHandlingEnabled(false)
                        Log.i("BeamLinkVideo", "RemoteSurfaceView factory binding video handler")
                        client?.setVideoDatagramHandler { datagram ->
                            if (activeInputSessionId != datagram.header.sessionId) {
                                post { onInputSessionIdDiscovered(datagram.header.sessionId) }
                            }
                        }
                        client?.setVideoFrameHandler { frame -> acceptVideoFrame(frame) }
                        setMetricsCollector(client?.metricsCollector())
                        requestFocus()
                    }
                },
                update = { view ->
                    Log.i("BeamLinkVideo", "RemoteSurfaceView update binding video handler client=${client != null}")
                    remoteSurfaceView = view
                    view.onPointerPositionChanged = { x, y -> pointerPosition = Offset(x.toFloat(), y.toFloat()) }
                    view.bindControlClient(client, activeInputSessionId)
                    view.configureDecoder(decoderProfile, appSettings.latencyOverlayEnabled)
                    view.setPointerViewportScale(pointerSurfaceScale)
                    view.layoutParams = ViewGroup.LayoutParams(baseSurfaceWidthPx.toInt(), baseSurfaceHeightPx.toInt())
                    view.requestLayout()
                    view.setRenderedSurfaceSize(baseSurfaceWidthPx, baseSurfaceHeightPx)
                    view.setRemoteDisplaySize(hostDisplayWidthPx, hostDisplayHeightPx)
                    view.setViewerGestureHandlingEnabled(false)
                    client?.setVideoDatagramHandler { datagram ->
                        if (activeInputSessionId != datagram.header.sessionId) {
                            view.post { onInputSessionIdDiscovered(datagram.header.sessionId) }
                        }
                    }
                    client?.setVideoFrameHandler { frame -> view.acceptVideoFrame(frame) }
                    view.setMetricsCollector(client?.metricsCollector())
                    view.requestFocus()
                },
                modifier = Modifier
                    .requiredSize(
                        width = with(density) { baseSurfaceWidthPx.coerceAtLeast(1f).toDp() },
                        height = with(density) { baseSurfaceHeightPx.coerceAtLeast(1f).toDp() },
                    )
                    .graphicsLayer {
                        scaleX = zoomScale.coerceAtLeast(MIN_VIEWPORT_RENDER_ZOOM)
                        scaleY = zoomScale.coerceAtLeast(MIN_VIEWPORT_RENDER_ZOOM)
                        translationX = surfaceOffset.x
                        translationY = surfaceOffset.y
                        transformOrigin = TransformOrigin(0f, 0f)
                    }
            )

            Canvas(
                modifier = Modifier
                    .requiredSize(
                        width = with(density) { baseSurfaceWidthPx.coerceAtLeast(1f).toDp() },
                        height = with(density) { baseSurfaceHeightPx.coerceAtLeast(1f).toDp() },
                    )
                    .graphicsLayer {
                        scaleX = zoomScale.coerceAtLeast(MIN_VIEWPORT_RENDER_ZOOM)
                        scaleY = zoomScale.coerceAtLeast(MIN_VIEWPORT_RENDER_ZOOM)
                        translationX = surfaceOffset.x
                        translationY = surfaceOffset.y
                        transformOrigin = TransformOrigin(0f, 0f)
                    }
            ) {
                val cursor = currentVirtualPointerViewportPoint()
                val localCursor = Offset(
                    x = (cursor.x - surfaceOffset.x) / zoomScale.coerceAtLeast(0.1f),
                    y = (cursor.y - surfaceOffset.y) / zoomScale.coerceAtLeast(0.1f),
                )
                val pointerScale = appSettings.pointerSize
                if (localCursor.x in 0f..size.width && localCursor.y in 0f..size.height) {
                    drawCircle(Color.Black, radius = 4f * pointerScale, center = localCursor)
                    drawCircle(Color.White.copy(alpha = 0.92f), radius = 3f * pointerScale, center = localCursor)
                    drawCircle(Color(0xFF2563EB), radius = 1.5f * pointerScale, center = localCursor)
                }
            }

            VideoLinkStatusOverlay(
                stage = videoLinkStage,
                modifier = Modifier.align(Alignment.Center),
            )

            if (showPerformanceOverlay && performanceMetrics != null) {
                PerformanceOverlay(
                    metrics = performanceMetrics,
                    enabledItems = appSettings.performanceOverlayItems,
                    connectionState = when (connectionState) {
                        ConnectionState.CONNECTED -> OverlayConnectionState.CONNECTED
                        ConnectionState.CONNECTING -> OverlayConnectionState.CONNECTING
                        ConnectionState.ERROR -> OverlayConnectionState.ERROR
                        else -> OverlayConnectionState.DISCONNECTED
                    },
                    performanceMode = appSettings.performanceMode,
                    performanceLabel = appSettings.performanceLabel,
                    decoderProfile = appSettings.decoderProfile,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(8.dp)
                        .zIndex(1f)
                )
            }

            Box(
                modifier = Modifier.matchParentSize()
                    .pointerInput(remoteSurfaceView) {
                        val hapticScope = CoroutineScope(currentCoroutineContext())
                        awaitEachGesture {
                            if (remoteSurfaceView == null) return@awaitEachGesture
                            val down = awaitFirstDown(requireUnconsumed = false)
                            val downViewportPosition = down.position
                            var activePan = latestPanOffset
                            var singleLast = downViewportPosition
                            var singleMaxMove = 0f
                            var singleDragged = false
                            var multiTouched = false
                            var lastCentroid: Offset? = null
                            var lastDistance = 0f
                            var lastEventTime = down.uptimeMillis
                            var longPressCandidate = true
                            var longPressHapticSent = false
                            val longPressHapticJob = hapticScope.launch {
                                delay(450)
                                if (longPressCandidate) {
                                    longPressHapticSent = true
                                    latestOnViewportLongPressHaptic()
                                }
                            }

                            while (true) {
                                val event = awaitPointerEvent()
                                lastEventTime = event.changes.maxOf { it.uptimeMillis }
                                val pressed = event.changes.filter { it.pressed }

                                if (pressed.size >= 2) {
                                    multiTouched = true
                                    longPressCandidate = false
                                    longPressHapticJob.cancel()
                                    val first = pressed[0].position
                                    val second = pressed[1].position
                                    val centroid = Offset((first.x + second.x) / 2f, (first.y + second.y) / 2f)
                                    val distance = hypot(first.x - second.x, first.y - second.y)
                                    val previousCentroid = lastCentroid

                                    if (previousCentroid != null) {
                                        val delta = centroid - previousCentroid
                                        activePan = latestApplyViewportPan(delta * VIEWPORT_PAN_DRAG_DAMPING, activePan)
                                        val zooming = lastDistance > 1f && abs(distance - lastDistance) > PINCH_DISTANCE_EPSILON_PX
                                        if (zooming) {
                                            activePan = latestApplyViewportZoom(
                                                (distance / lastDistance).coerceIn(MIN_PINCH_ZOOM_STEP, MAX_PINCH_ZOOM_STEP),
                                                centroid,
                                            )
                                        }
                                    }

                                    lastCentroid = centroid
                                    lastDistance = distance
                                    event.changes.forEach { it.consume() }
                                } else if (pressed.size == 1 && !multiTouched) {
                                    val position = pressed[0].position
                                    val delta = position - singleLast
                                    singleMaxMove = maxOf(
                                        singleMaxMove,
                                        hypot(position.x - downViewportPosition.x, position.y - downViewportPosition.y),
                                    )
                                    if (singleMaxMove > touchSlop) {
                                        singleDragged = true
                                        longPressCandidate = false
                                        longPressHapticJob.cancel()
                                        latestOnViewportJog(delta)
                                        pressed[0].consume()
                                    }
                                    singleLast = position
                                }

                                if (pressed.isEmpty()) {
                                    longPressCandidate = false
                                    longPressHapticJob.cancel()
                                    if (!multiTouched && !singleDragged) {
                                        if (lastEventTime - down.uptimeMillis >= 450L) {
                                            if (!longPressHapticSent) latestOnViewportLongPressHaptic()
                                            latestOnViewportRightClick()
                                        } else {
                                            latestOnViewportLeftClick()
                                        }
                                    }
                                    break
                                }
                            }
                        }
                    }
            )

            /*
             * 변경 전 정책 - 원격 화면 크기나 최소 배율이 바뀌어도 배율은 그대로 두고, 이동만 배율·영역이 바뀔 때 맞췄다.
             * 변경 후 정책 - 맞춤을 켠 경우 원격 화면 크기나 최소 배율이 바뀌면 배율을 새 하한까지 올리고 이동도 다시 맞춘다.
             * 변경 이유 - 고정이 풀리는 순간 1배로 남아 영역 한쪽에 검은 여백이 생겼다.
             * 영향 범위 - 맞춤을 켠 경우만. 맞춤을 끄면 바뀌지 않는다.
             */
            LaunchedEffect(appSettings.fitDisplayEnabled, minZoom, baseSurfaceWidthPx, baseSurfaceHeightPx) {
                if (appSettings.fitDisplayEnabled) {
                    zoomScale = zoomScale.coerceAtLeast(minZoom)
                    panOffset = clampedSurfaceOffset(panOffset)
                }
            }

            LaunchedEffect(decoderProfile, zoomScale, viewportWidthPx, viewportHeightPx) {
                panOffset = clampedSurfaceOffset(panOffset)
            }

            LaunchedEffect(remoteSurfaceView, pointerSurfaceScale) {
                remoteSurfaceView?.setPointerViewportScale(pointerSurfaceScale)
            }

            LaunchedEffect(
                debugViewportState,
                remoteSurfaceView,
                viewportWidthPx,
                viewportHeightPx,
                baseSurfaceWidthPx,
                baseSurfaceHeightPx,
            ) {
                val state = debugViewportState ?: return@LaunchedEffect
                val surface = remoteSurfaceView ?: return@LaunchedEffect
                if (debugViewportApplied || viewportWidthPx <= 0f || viewportHeightPx <= 0f) return@LaunchedEffect
                val nextScale = state.zoom.coerceAtLeast(0.5f)
                val renderedWidth = baseSurfaceWidthPx * nextScale
                val renderedHeight = baseSurfaceHeightPx * nextScale
                val minPanX = (viewportWidthPx - renderedWidth).coerceAtMost(0f)
                val minPanY = (viewportHeightPx - renderedHeight).coerceAtMost(0f)
                val nextPan = clampedSurfaceOffset(
                    Offset(
                        x = minPanX * state.panXFraction.coerceIn(0f, 1f),
                        y = minPanY * state.panYFraction.coerceIn(0f, 1f),
                    ),
                    scale = nextScale,
                )
                val visibleLeft = maxOf(0f, nextPan.x)
                val visibleTop = maxOf(0f, nextPan.y)
                val visibleRight = minOf(viewportWidthPx, nextPan.x + renderedWidth).coerceAtLeast(visibleLeft)
                val visibleBottom = minOf(viewportHeightPx, nextPan.y + renderedHeight).coerceAtLeast(visibleTop)
                val pointer = Offset(
                    x = visibleLeft + (visibleRight - visibleLeft) * state.pointerXFraction.coerceIn(0f, 1f),
                    y = visibleTop + (visibleBottom - visibleTop) * state.pointerYFraction.coerceIn(0f, 1f),
                )
                val normalized = Offset(
                    x = ((pointer.x - nextPan.x) / renderedWidth.coerceAtLeast(1f)).coerceIn(0f, 1f),
                    y = ((pointer.y - nextPan.y) / renderedHeight.coerceAtLeast(1f)).coerceIn(0f, 1f),
                )
                zoomScale = nextScale.coerceAtLeast(minZoom)
                panOffset = nextPan
                virtualPointerViewportPoint = pointer
                pointerPosition = normalized
                surface.setVirtualPointerPosition(normalized.x.toDouble(), normalized.y.toDouble())
                debugViewportApplied = true
                Log.i(
                    "BeamLinkViewport",
                    "debug_viewport_applied zoom=$nextScale pan_x=${nextPan.x} pan_y=${nextPan.y} pointer_x=${pointer.x} pointer_y=${pointer.y} normalized_x=${normalized.x} normalized_y=${normalized.y}",
                )
            }

            LaunchedEffect(remoteTextInputFocused, remoteSurfaceView) {
                val surface = remoteSurfaceView ?: return@LaunchedEffect
                if (remoteTextInputFocused) {
                    surface.openKeyboard()
                } else {
                    surface.hideKeyboard()
                }
            }
        }

        ControlBar(
            remoteSurfaceView = remoteSurfaceView,
            hostDragPressed = hostDragPressed,
            onHostDragPressedChange = { pressed -> setHostDragPressed(pressed) },
            monitors = monitors,
            selectedMonitorId = selectedMonitorId,
            onMonitorSelected = { monitor -> onMonitorSelected(monitor) },
            onRemoteClipboardRequested = onRemoteClipboardRequested,
            customKeys = appSettings.screenToolbarCustomKeys,
            toolbarRows = appSettings.screenToolbarRows,
            // 화면 위에 얹힌다 — 유리 셸은 뒤에 영상이 있어야 유리다.
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .imePadding()
                .onSizeChanged {
                    controlBarHeightPx = it.height
                    onControlBarHeightChange(it.height)
                }
        )

        // Outside the video layer so the SurfaceView cannot swallow its touch
        // events. Same place the action cluster sits; that is why it works there.
        ScrollSliderOverlay(
            remoteSurfaceView = remoteSurfaceView,
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(end = 8.dp),
        )
        // Measured rather than hard-coded: the bar grows with the modifier row
        // and again with the function-key strip, and a fixed offset per state
        // would need updating every time a row is added.
        val horizontalFaderLift by animateDpAsState(
            targetValue = with(density) { controlBarHeightPx.toDp() } + 8.dp,
            label = "fader_lift",
        )
        ScrollSliderOverlayHorizontal(
            remoteSurfaceView = remoteSurfaceView,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = horizontalFaderLift),
        )
    }
}

/**
 * Explains a black viewport. Nothing is drawn once frames are flowing; the
 * remaining stages say whether the session is still starting up or the video
 * path has actually failed, and where it failed.
 */
@Composable
private fun VideoLinkStatusOverlay(
    stage: VideoLinkStage,
    modifier: Modifier = Modifier,
) {
    if (stage == VideoLinkStage.LIVE) return

    val waiting = stage == VideoLinkStage.WAITING_FOR_HOST || stage == VideoLinkStage.WAITING_FOR_FIRST_FRAME
    val title = when (stage) {
        VideoLinkStage.WAITING_FOR_HOST -> stringResource(R.string.video_waiting_host_title)
        VideoLinkStage.WAITING_FOR_FIRST_FRAME -> stringResource(R.string.video_waiting_frame_title)
        VideoLinkStage.DECODE_STALLED -> stringResource(R.string.video_decode_stalled_title)
        VideoLinkStage.RECEIVE_STALLED -> stringResource(R.string.video_receive_stalled_title)
        VideoLinkStage.LIVE -> return
    }
    val detail = when (stage) {
        VideoLinkStage.WAITING_FOR_HOST -> stringResource(R.string.video_waiting_host_detail)
        VideoLinkStage.WAITING_FOR_FIRST_FRAME -> stringResource(R.string.video_waiting_frame_detail)
        VideoLinkStage.DECODE_STALLED -> stringResource(R.string.video_decode_stalled_detail)
        VideoLinkStage.RECEIVE_STALLED -> stringResource(R.string.video_receive_stalled_detail)
        VideoLinkStage.LIVE -> return
    }

    // Deliberately a plain Box, not a Card: Material's Surface installs a
    // pointerInput that swallows touches, and this sits centred over the
    // viewport. As a Card it ate every tap aimed at the middle of the remote
    // screen — and it is only visible while video is struggling, which is
    // exactly when the user is tapping to check whether the session is alive.
    Box(
        modifier = modifier
            .padding(24.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.88f)),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 24.dp, vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (waiting) {
                CircularProgressIndicator(
                    modifier = Modifier.size(28.dp),
                    strokeWidth = 3.dp,
                    color = MaterialTheme.colorScheme.primary,
                )
            } else {
                Icon(
                    imageVector = Icons.Default.WarningAmber,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(28.dp),
                )
            }
            Text(
                text = title,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
            )
            Text(
                text = detail,
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
fun ConnectionInfoOverlay(
    connectionState: ConnectionState,
    appSettings: AppSettings,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier,
        shape = RoundedCornerShape(8.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.6f)
        )
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(
                        when (connectionState) {
                            ConnectionState.CONNECTED -> MaterialTheme.colorScheme.primary
                            ConnectionState.CONNECTING -> MaterialTheme.colorScheme.secondary
                            ConnectionState.ERROR -> MaterialTheme.colorScheme.error
                            else -> MaterialTheme.colorScheme.outlineVariant
                        }
                    )
            )

            Column {
                Text(
                    text = when (connectionState) {
                        ConnectionState.CONNECTED -> stringResource(R.string.status_connected)
                        ConnectionState.CONNECTING -> stringResource(R.string.status_connecting)
                        ConnectionState.ERROR -> stringResource(R.string.status_error)
                        else -> stringResource(R.string.status_disconnected)
                    },
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontWeight = FontWeight.Medium
                )
                Text(
                    text = "${appSettings.performanceLabel} · ${appSettings.decoderProfile.label}",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/**
 * 화면연결 하단 바 — 터미널과 같은 공용 [LiquidToolbar]를 glass 팔레트로 렌더한다.
 *
 * 변경 전 정책 - 자체 floating slab 안에 조그 패드(탭=좌클릭/롱프레스=우클릭), 아이콘
 *   버튼 4개, `DropdownMenu` 모니터 선택, `HostDragButton`, ⇄ 좌우 스왑, ▴/▾ 2단 전개
 *   (`ModifierChip`·`Fn` Popup·Caps·Esc·Tab)를 직접 그렸다.
 * 변경 후 정책 - [LiquidToolbar](행 단위 세로 스와이프 + 균등 고정폭 캡 + 페이지 내
 *   좌우 스크롤)에 [liquidGlassPalette]를 주입한다. 조그는 방향 키 전용이고 클릭은
 *   화면 탭/롱프레스가 전담한다(`viewportPointerActions`). 모니터 선택은
 *   `ModalBottomSheet`, 수식은 캡 개별 탭=one-shot / 롱프레스=sticky. 어떤 캡을
 *   어느 행에 둘지는 설정의 행 배치(WON-221, `toolbarRows`)가 정한다.
 * 이유 - 두 화면의 조작계를 한 구현으로 합치되, 화면연결은 뒤에 원격 화면이 보여야
 *   하므로 색만 따로 주입했다. 캡이 균등 고정폭 + 수평 스크롤이라 F키 12개를 한 행에
 *   담을 수 있게 됐고, 2단 전개·Fn Popup·⇄ 스왑은 불필요해졌다.
 * 영향 범위 - 화면연결 하단 바의 모든 입력 경로. wire(`MONITOR_SELECT`, `CLIPBOARD_*`,
 *   키코드)와 뷰포트 좌표 변환은 불변. 스크롤 모드(`hostScrollPressed`)와 jog 좌우
 *   스왑(`jogDragSwapped`)은 이 교체에서 폐기했다.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ControlBar(
    remoteSurfaceView: RemoteSurfaceView?,
    hostDragPressed: Boolean,
    onHostDragPressedChange: (Boolean) -> Unit,
    monitors: List<RemoteMonitorInfo>,
    selectedMonitorId: String?,
    onMonitorSelected: (RemoteMonitorInfo) -> Unit,
    onRemoteClipboardRequested: (UUID?) -> Unit,
    customKeys: List<CustomToolbarKey>,
    toolbarRows: List<List<String>>?,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var pendingModifierMask by remember { mutableStateOf(0) }
    var lockedModifierMask by remember { mutableStateOf(0) }
    var monitorSheetOpen by remember { mutableStateOf(false) }
    val activeModifierMask = pendingModifierMask or lockedModifierMask

    DisposableEffect(remoteSurfaceView) {
        val modifierSurfaceView = remoteSurfaceView
        // 물리 키보드로 수식을 쳤으면 one-shot은 정리된다.
        modifierSurfaceView?.onExternalModifierKeyUsed = { pendingModifierMask = 0 }
        onDispose {
            modifierSurfaceView?.onExternalModifierKeyUsed = null
        }
    }
    SideEffect {
        remoteSurfaceView?.setExternalModifierFlags(pendingModifierMask, lockedModifierMask)
    }
    fun toggleModifier(mask: Int) {
        when {
            lockedModifierMask and mask != 0 -> lockedModifierMask = lockedModifierMask and mask.inv()
            pendingModifierMask and mask != 0 -> pendingModifierMask = pendingModifierMask and mask.inv()
            else -> pendingModifierMask = pendingModifierMask or mask
        }
    }
    fun lockModifier(mask: Int) {
        lockedModifierMask = lockedModifierMask or mask
        pendingModifierMask = pendingModifierMask and mask.inv()
    }

    /*
     * 캡에 박는 콜백은 전부 최신 상태로 읽는다.
     * 변경 전 정책 - 구 `HostDragButton`이 `rememberUpdatedState`로 pressed를
     *   latest화하고 있었다(안 그러면 토글이 한 번에 굳었다).
     * 변경 후 정책 - 같은 규칙을 슬롯 전체에 적용해 surface·드래그·수식 mask를
     *   latest로만 참조한다.
     * 이유 - pager가 페이지를 재활용하고 recomposition이 늦어지면, 슬롯에 저장된
     *   람다가 예전 `remoteSurfaceView`/값을 물고 있어 명령이 새 세션으로 안 간다.
     * 영향 범위 - 화면연결 바의 모든 캡 동작. 특히 재연결 후 첫 터치.
     */
    val liquidPalette = liquidGlassPalette()
    val latestSurface by rememberUpdatedState(remoteSurfaceView)
    val latestDragOn by rememberUpdatedState(hostDragPressed)
    val latestActiveModifierMask by rememberUpdatedState(activeModifierMask)
    val latestAction by rememberUpdatedState<(String) -> Unit> { id ->
        when (id) {
            "screen.keyboard" -> latestSurface?.openKeyboard()
            "screen.monitor" -> monitorSheetOpen = true
            "screen.drag" -> onHostDragPressedChange(!latestDragOn)
            "screen.paste_to_mac" -> {
                clipboardTextForRemotePaste(context)?.let { text ->
                    latestSurface?.sendClipboardText(text)
                }
                latestSurface?.pasteFromRemoteClipboard()
                pendingModifierMask = 0
            }
            "screen.dock" -> {
                latestSurface?.toggleRemoteDockHiding()
                pendingModifierMask = 0
            }
        }
    }
    LiquidToolbar(
        slots = screenLiquidSlots(
            rows = toolbarLayoutRows(
                catalog = ScreenToolbarCatalog.All,
                customIds = customKeys.mapTo(mutableSetOf()) { it.id },
                storedRows = toolbarRows,
            ),
            customKeysById = customKeys.associateBy { it.id },
            activeModifierMask = activeModifierMask,
            dragOn = latestDragOn,
            onModifierTap = { mask -> toggleModifier(mask) },
            onModifierLock = { mask -> lockModifier(mask) },
            onAction = { id -> latestAction(id) },
            onPressStroke = { stroke ->
                latestSurface?.pressSpecialKey(stroke.keyCode, latestActiveModifierMask or stroke.shiftMask)
                pendingModifierMask = 0
            },
            onPressCustomKey = { key ->
                val mods = latestActiveModifierMask or key.modifiers
                // 특수키는 keycode 표가 전부 갖고 있고, 문자는 US 배치 표로 푼다.
                // 표에 없는 문자(한글 등)는 TEXT_INPUT으로 폴백한다 — 수식 플래그는
                // 호스트가 텍스트 주입에 적용하지 않아 이 경로엔 얹지 않는다.
                val stroke = key.special?.let { screenKeyStrokeForSpecial(it) }
                    ?: key.char?.firstOrNull()?.let { screenKeyStrokeForChar(it) }
                when {
                    stroke != null -> latestSurface?.pressSpecialKey(
                        stroke.keyCode,
                        mods or if (stroke.shift) MODIFIER_SHIFT else 0,
                    )
                    key.char != null -> latestSurface?.sendText(key.char!!)
                }
                if (stroke != null || key.char != null) pendingModifierMask = 0
            },
        ),
        palette = liquidPalette,
        modifier = modifier,
        jog = {
            LiquidJogPad(
                palette = liquidPalette,
                onDirection = { direction ->
                    latestSurface?.pressSpecialKey(screenDpadKeyCode(direction))
                },
            )
        },
    )
    if (monitorSheetOpen) {
        ScreenMonitorSheet(
            monitors = monitors,
            selectedMonitorId = selectedMonitorId,
            onDismiss = { monitorSheetOpen = false },
            onSelect = { monitor ->
                monitorSheetOpen = false
                onMonitorSelected(monitor)
            },
        )
    }
}

/**
 * A vertical scroll fader overlaid on the right edge of the screen, shaped like
 * a mixing-desk volume slider: a thin vertical track with a horizontal knob.
 *
 * The knob's position sets the scroll *speed*, not a one-off distance. Pull it
 * partway up and hold: the host keeps scrolling up at a speed proportional to
 * how far you pulled. Let go and the knob springs back to centre and scrolling
 * stops.
 *
 * The catch target is deliberately larger than what is drawn — the knob is a
 * few pixels wide, but the touch zone extends well beyond it so a finger does
 * not have to land on it exactly. Every pointer event in the zone is consumed
 * so it never falls through to the surface underneath and moves the pointer.
 */
@Composable
private fun ScrollSliderOverlay(
    remoteSurfaceView: RemoteSurfaceView?,
    modifier: Modifier = Modifier,
) {
    val latestSurface by rememberUpdatedState(remoteSurfaceView)
    val density = LocalDensity.current
    val hapticContext = LocalContext.current
    // The knob travels along the visible track; the catch zone is larger and
    // transparent so the finger does not have to hit the knob precisely.
    val maxHandleOffset = with(density) { SCROLL_SLIDER_MAX_OFFSET.toPx() }
    var handleOffset by remember { mutableStateOf(0f) }
    var active by remember { mutableStateOf(false) }
    // Which tick the knob last snapped past, so a tick crossing fires one buzz —
    // the notched, ratchet-like feel of a real fader.
    var lastTickIndex by remember { mutableStateOf(0) }

    // Position → continuous velocity. As long as the knob is off-centre, feed
    // a per-tick delta into the same scroll path the jog mode uses. A power
    // curve (abs^2) keeps the centre slow for fine control and accelerates
    // quadratically toward the ends — the knob gets progressively faster the
    // further it is pushed.
    LaunchedEffect(latestSurface) {
        while (isActive) {
            if (handleOffset != 0f) {
                val ratio = (handleOffset / maxHandleOffset).coerceIn(-1f, 1f)
                val curved = scrollSliderCurve(ratio)
                latestSurface?.scrollAtPointerBy(0f, curved * SCROLL_SLIDER_MAX_SPEED_PX_PER_TICK)
            }
            delay(SCROLL_SLIDER_TICK_MS)
        }
    }

    val trackColor = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
    val knobColor = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
    // The centre indicator line on the cap. Blue on the dark idle cap; a light
    // tint on the blue active cap so it still reads. The fixed accent on idle is
    // what makes it a "blue point".
    val indicatorColor = if (active) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.primary

    Box(
        modifier = modifier
            // Large invisible catch zone — easy to grab without looking.
            .width(SCROLL_SLIDER_TOUCH_WIDTH)
            .height(SCROLL_SLIDER_TOUCH_HEIGHT)
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    down.consume()
                    active = true
                    handleOffset = 0f
                    lastTickIndex = 0
                    performTickVibration(hapticContext)
                    latestSurface?.resetPointerScrollAccumulator()
                    try {
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull() ?: break
                            if (!change.pressed) break
                            val delta = change.positionChange()
                            if (delta.y != 0f) {
                                // Less knob travel per finger travel than 1:1, so the
                                // fader has weight: you have to drag deliberately to
                                // push it to the ends, instead of it snapping around.
                                handleOffset = (handleOffset + delta.y * SCROLL_SLIDER_DRAG_GAIN)
                                    .coerceIn(-maxHandleOffset, maxHandleOffset)
                                // A buzz on a finer grid than the visible ticks,
                                // so the notched feel is continuous instead of
                                // sparse — the knob rattles all the way along.
                                val spacing = (2f * maxHandleOffset) / SCROLL_SLIDER_HAPTIC_STEPS.coerceAtLeast(1)
                                val tickIndex = (handleOffset / spacing).roundToInt()
                                if (tickIndex != lastTickIndex) {
                                    lastTickIndex = tickIndex
                                    performTickVibration(hapticContext)
                                }
                            }
                            change.consume()
                        }
                    } finally {
                        active = false
                        handleOffset = 0f
                        lastTickIndex = 0
                        performTickVibration(hapticContext)
                        latestSurface?.resetPointerScrollAccumulator()
                    }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        // Tick marks behind the cap, fanning out from the centre: long and
        // dark at the middle, tapering to short and faint toward each end —
        // the scale beside a broadcast fader.
        Canvas(
            modifier = Modifier
                .align(Alignment.Center)
                .size(width = SCROLL_SLIDER_TICK_WIDTH, height = SCROLL_SLIDER_MAX_OFFSET * 2)
        ) {
            val centreX = size.width / 2f
            val centreY = size.height / 2f
            val halfWidth = size.width / 2f
            val step = size.height / (SCROLL_SLIDER_TICK_COUNT - 1)
            for (i in 0 until SCROLL_SLIDER_TICK_COUNT) {
                val t = (i.toFloat() / (SCROLL_SLIDER_TICK_COUNT - 1) - 0.5f) * 2f // -1..1
                val y = centreY + (i - (SCROLL_SLIDER_TICK_COUNT - 1) / 2f) * step
                // Steeper fade: nearly solid at the centre, fading to almost
                // nothing at the ends.
                val alpha = (1f - 0.85f * abs(t)).coerceIn(0.1f, 1f)
                drawLine(
                    color = trackColor.copy(alpha = alpha),
                    start = Offset(centreX - halfWidth, y),
                    end = Offset(centreX + halfWidth, y),
                    strokeWidth = 2f,
                    cap = StrokeCap.Round,
                )
            }
        }

        // No visible rail — just the fader cap that rides up and down, like a
        // broadcast mixer's slider knob on its own. A blue centre line marks
        // the cap's midpoint.
        Box(
            modifier = Modifier
                .align(Alignment.Center)
                .offset { IntOffset(0, with(density) { handleOffset.toDp().roundToPx() }) }
                .size(width = SCROLL_SLIDER_KNOB_WIDTH, height = SCROLL_SLIDER_KNOB_HEIGHT)
                .clip(RoundedCornerShape(SCROLL_SLIDER_KNOB_HEIGHT.div(2)))
                .background(knobColor)
                .border(1.dp, trackColor.copy(alpha = 0.4f), RoundedCornerShape(SCROLL_SLIDER_KNOB_HEIGHT.div(2))),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .width(SCROLL_SLIDER_KNOB_WIDTH - 10.dp)
                    .height(2.dp)
                    .clip(RoundedCornerShape(1.dp))
                    .background(indicatorColor),
            )
        }
    }
}

/** Wide invisible catch zone so the knob is easy to grab without aiming. */
private val SCROLL_SLIDER_TOUCH_WIDTH = 40.dp
private val SCROLL_SLIDER_TOUCH_HEIGHT = 150.dp
/** How far the knob can travel from centre. */
private val SCROLL_SLIDER_MAX_OFFSET = 64.dp
/** The fader cap — chunkier and rounded, like a mixer knob. */
private val SCROLL_SLIDER_KNOB_WIDTH = 30.dp
private val SCROLL_SLIDER_KNOB_HEIGHT = 16.dp
/** 매직 패킷을 보낸 뒤 Mac 이 잠에서 깨어 네트워크가 붙을 때까지 기다리는 시간. */
private const val WAKE_RECONNECT_DELAY_MS = 8_000L
/** 알림을 누른 Mac 의 보조 연결이 붙기를 기다리는 시간. 주소 하나가 응답하지 않는 데 10초쯤 걸린다. */
private const val OTHER_MAC_WAIT_MS = 25_000L

/** Number of tick marks fanning out from the cap's centre. */
private const val SCROLL_SLIDER_TICK_COUNT = 9
/** How many buzzes span the full travel — denser than the visible ticks, so
 * the haptic feel is continuous rather than gappy. */
private const val SCROLL_SLIDER_HAPTIC_STEPS = 18
/**
 * The frosted-slab treatment shared by the toolbar and every popup that hangs
 * off it: a translucent tinted panel whose top edge catches the light.
 */
@Composable
private fun Modifier.liquidGlassSurface(cornerRadius: Dp): Modifier {
    val glassTint = MaterialTheme.colorScheme.surface
    val onGlass = MaterialTheme.colorScheme.onSurface
    val shape = RoundedCornerShape(cornerRadius)
    return this
        .clip(shape)
        .background(
            Brush.verticalGradient(
                listOf(
                    glassTint.copy(alpha = 0.88f),
                    glassTint.copy(alpha = 0.74f),
                )
            )
        )
        .border(
            width = 1.dp,
            brush = Brush.verticalGradient(
                listOf(
                    onGlass.copy(alpha = 0.22f),
                    onGlass.copy(alpha = 0.06f),
                )
            ),
            shape = shape,
        )
}
/** Width of the tick column — narrower than the cap, like a real fader scale. */
private val SCROLL_SLIDER_TICK_WIDTH = 18.dp

/**
 * Horizontal twin of the vertical scroll fader, laid along the bottom of the
 * screen. Drag left/right to scroll horizontally — same weighted, notched
 * feel, just rotated 90°.
 */
@Composable
private fun ScrollSliderOverlayHorizontal(
    remoteSurfaceView: RemoteSurfaceView?,
    modifier: Modifier = Modifier,
) {
    val latestSurface by rememberUpdatedState(remoteSurfaceView)
    val density = LocalDensity.current
    val hapticContext = LocalContext.current
    val maxHandleOffset = with(density) { SCROLL_SLIDER_MAX_OFFSET.toPx() }
    var handleOffset by remember { mutableStateOf(0f) }
    var active by remember { mutableStateOf(false) }
    var lastTickIndex by remember { mutableStateOf(0) }

    LaunchedEffect(latestSurface) {
        while (isActive) {
            if (handleOffset != 0f) {
                val ratio = (handleOffset / maxHandleOffset).coerceIn(-1f, 1f)
                val curved = scrollSliderCurve(ratio)
                latestSurface?.scrollAtPointerBy(curved * SCROLL_SLIDER_MAX_SPEED_PX_PER_TICK, 0f)
            }
            delay(SCROLL_SLIDER_TICK_MS)
        }
    }

    val trackColor = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
    val knobColor = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
    val indicatorColor = if (active) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.primary

    Box(
        modifier = modifier
            .width(SCROLL_SLIDER_TOUCH_HEIGHT)
            .height(SCROLL_SLIDER_TOUCH_WIDTH)
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    down.consume()
                    active = true
                    handleOffset = 0f
                    lastTickIndex = 0
                    performTickVibration(hapticContext)
                    latestSurface?.resetPointerScrollAccumulator()
                    try {
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull() ?: break
                            if (!change.pressed) break
                            val delta = change.positionChange()
                            if (delta.x != 0f) {
                                handleOffset = (handleOffset + delta.x * SCROLL_SLIDER_DRAG_GAIN)
                                    .coerceIn(-maxHandleOffset, maxHandleOffset)
                                val spacing = (2f * maxHandleOffset) / SCROLL_SLIDER_HAPTIC_STEPS.coerceAtLeast(1)
                                val tickIndex = (handleOffset / spacing).roundToInt()
                                if (tickIndex != lastTickIndex) {
                                    lastTickIndex = tickIndex
                                    performTickVibration(hapticContext)
                                }
                            }
                            change.consume()
                        }
                    } finally {
                        active = false
                        handleOffset = 0f
                        lastTickIndex = 0
                        performTickVibration(hapticContext)
                        latestSurface?.resetPointerScrollAccumulator()
                    }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(
            modifier = Modifier
                .align(Alignment.Center)
                .size(width = SCROLL_SLIDER_MAX_OFFSET * 2, height = SCROLL_SLIDER_TICK_WIDTH)
        ) {
            val centreX = size.width / 2f
            val centreY = size.height / 2f
            val halfHeight = size.height / 2f
            val step = size.width / (SCROLL_SLIDER_TICK_COUNT - 1)
            for (i in 0 until SCROLL_SLIDER_TICK_COUNT) {
                val t = (i.toFloat() / (SCROLL_SLIDER_TICK_COUNT - 1) - 0.5f) * 2f
                val x = centreX + (i - (SCROLL_SLIDER_TICK_COUNT - 1) / 2f) * step
                val alpha = (1f - 0.85f * abs(t)).coerceIn(0.1f, 1f)
                drawLine(
                    color = trackColor.copy(alpha = alpha),
                    start = Offset(x, centreY - halfHeight),
                    end = Offset(x, centreY + halfHeight),
                    strokeWidth = 2f,
                    cap = StrokeCap.Round,
                )
            }
        }

        Box(
            modifier = Modifier
                .align(Alignment.Center)
                .offset { IntOffset(with(density) { handleOffset.toDp().roundToPx() }, 0) }
                .size(width = SCROLL_SLIDER_KNOB_HEIGHT, height = SCROLL_SLIDER_KNOB_WIDTH)
                .clip(RoundedCornerShape(SCROLL_SLIDER_KNOB_HEIGHT.div(2)))
                .background(knobColor)
                .border(1.dp, trackColor.copy(alpha = 0.4f), RoundedCornerShape(SCROLL_SLIDER_KNOB_HEIGHT.div(2))),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .width(2.dp)
                    .height(SCROLL_SLIDER_KNOB_WIDTH - 10.dp)
                    .clip(RoundedCornerShape(1.dp))
                    .background(indicatorColor),
            )
        }
    }
}
/** Knob travel per finger travel — below 1.0 gives the fader a stiff, weighted
 * feel instead of snapping 1:1 to the finger. */
private const val SCROLL_SLIDER_DRAG_GAIN = 0.5f
/* 스크롤 다이얼 최대 속도 정책
 * 변경 전: 165f — 이전 3배 상향에도 최대 편향에서 조금 더 길게 스크롤
 *   하려는 요구가 있었다.
 * 변경 후: 330f — 최대 속도를 2배 추가 상향. 중심부는 power-2 곡선으로 느리게
 *   유지되어 정밀 조작은 그대로이며, 끝으로 갈수록 가속되어 최대 편향에서
 *   이전 대비 2배 빠른 스크롤.
 * 변경 이유: 스크롤 다이얼을 한쪽 끝까지 밀었을 때 장문 페이지를 더 빠르게
 *   탐색하도록 최대 속도를 2배로 추가 상향하기 위함.
 * 영향 범위: 화면 연결 모드의 세로 스크롤(ScrollSliderOverlay)과
 *   가로 스크롤(ScrollSliderOverlayHorizontal)에 공통 적용. */
private const val SCROLL_SLIDER_MAX_SPEED_PX_PER_TICK = 330f

/** 스크롤 다이얼 위치 ratio(-1..1)를 속도 계수(-1..1)로 변환한다.
 * power-2 곡선(abs^2)이라 중심부는 느려 정밀 조작이 가능하고, 다이얼 끝으로
 * 갈수록 2차 가속되어 점점 더 빠르다. */
private fun scrollSliderCurve(ratio: Float): Float =
    kotlin.math.sign(ratio) * (ratio * ratio)
/** How often the velocity loop fires while the knob is held off-centre. */
private const val SCROLL_SLIDER_TICK_MS = 16L

private class ViewportPointerActions {
    var onJog: (Offset) -> Unit = {}
    var onLeftClick: () -> Unit = {}
    var onRightClick: () -> Unit = {}
}

/** 화면연결 공용 바의 캡 id → Android 수식 mask. */
private val ScreenModifierMaskById = mapOf(
    "screen.mod_ctrl" to MODIFIER_CTRL,
    "screen.mod_shift" to MODIFIER_SHIFT,
    "screen.mod_opt" to MODIFIER_ALT,
    "screen.mod_cmd" to MODIFIER_META,
)

/**
 * 화면연결 공용 바의 캡 id → 키 스트로크.
 *
 * `ControlBar`의 기존 목록(Esc/Tab/Caps/F1~F12)과 같은 값에, 소프트 키보드 없이
 * 쳐지는 문자 6개를 더했다(터미널 바와 같은 세트). `_ ~ | :`는 Shift가 붙은
 * 스트로크라 [ScreenKeyStroke.shiftMask]로 보낸다 — Host 쪽에서 shiftMask는
 * `pressSpecialKey`의 modifierFlags와 OR로 결합된다.
 */
private data class ScreenKeyStroke(val keyCode: Int, val shiftMask: Int = 0)

private val ScreenStrokeById = mapOf(
    "screen.esc" to ScreenKeyStroke(KeyEvent.KEYCODE_ESCAPE),
    "screen.tab" to ScreenKeyStroke(KeyEvent.KEYCODE_TAB),
    "screen.caps" to ScreenKeyStroke(KeyEvent.KEYCODE_CAPS_LOCK),
    "screen.space" to ScreenKeyStroke(KeyEvent.KEYCODE_SPACE),
    "screen.char_slash" to ScreenKeyStroke(KeyEvent.KEYCODE_SLASH),
    "screen.char_dash" to ScreenKeyStroke(KeyEvent.KEYCODE_MINUS),
    "screen.char_underscore" to ScreenKeyStroke(KeyEvent.KEYCODE_MINUS, MODIFIER_SHIFT),
    "screen.char_tilde" to ScreenKeyStroke(KeyEvent.KEYCODE_GRAVE, MODIFIER_SHIFT),
    "screen.char_pipe" to ScreenKeyStroke(KeyEvent.KEYCODE_BACKSLASH, MODIFIER_SHIFT),
    "screen.char_colon" to ScreenKeyStroke(KeyEvent.KEYCODE_SEMICOLON, MODIFIER_SHIFT),
    "screen.f1" to ScreenKeyStroke(KeyEvent.KEYCODE_F1),
    "screen.f2" to ScreenKeyStroke(KeyEvent.KEYCODE_F2),
    "screen.f3" to ScreenKeyStroke(KeyEvent.KEYCODE_F3),
    "screen.f4" to ScreenKeyStroke(KeyEvent.KEYCODE_F4),
    "screen.f5" to ScreenKeyStroke(KeyEvent.KEYCODE_F5),
    "screen.f6" to ScreenKeyStroke(KeyEvent.KEYCODE_F6),
    "screen.f7" to ScreenKeyStroke(KeyEvent.KEYCODE_F7),
    "screen.f8" to ScreenKeyStroke(KeyEvent.KEYCODE_F8),
    "screen.f9" to ScreenKeyStroke(KeyEvent.KEYCODE_F9),
    "screen.f10" to ScreenKeyStroke(KeyEvent.KEYCODE_F10),
    "screen.f11" to ScreenKeyStroke(KeyEvent.KEYCODE_F11),
    "screen.f12" to ScreenKeyStroke(KeyEvent.KEYCODE_F12),
)

/** 조그 방향이 누를 DPAD 키. 화면연결에서는 포인터 이동이 아니라 방향 키다. */
private fun screenDpadKeyCode(direction: LiquidJogDirection): Int = when (direction) {
    LiquidJogDirection.UP -> KeyEvent.KEYCODE_DPAD_UP
    LiquidJogDirection.DOWN -> KeyEvent.KEYCODE_DPAD_DOWN
    LiquidJogDirection.LEFT -> KeyEvent.KEYCODE_DPAD_LEFT
    LiquidJogDirection.RIGHT -> KeyEvent.KEYCODE_DPAD_RIGHT
}

private fun screenLiquidIcon(id: String): ImageVector? = when (id) {
    "screen.keyboard" -> Icons.Default.Keyboard
    "screen.monitor" -> Icons.Default.DesktopWindows
    "screen.paste_to_mac" -> Icons.Default.ContentPaste
    "screen.dock" -> Icons.Default.CallToAction
    else -> null
}

/**
 * 저장된 캡 id → [LiquidToolbar] 슬롯.
 *
 * 기존 `ControlBar`가 직접 그리던 캡을 id로 풀어 쓴다. 수식 캡은 탭=one-shot,
 * 롱프레스=sticky로 `ModifierChip`과 같은 규칙을 각 캡에 붙인다(칩과 드롭다운이
 * 없어지니 200ms dismiss 회피 로직도 같이 사라진다).
 *
 * 활성 표시는 수식=[activeModifierMask], 드래그=[dragOn]에서 온다. 둘 다 이 함수의
 * 인자라 값이 바뀌면 슬롯이 다시 만들어지고, 캡에 예전 값이 남지 않는다.
 */
/**
 * 저장된 캡 id 행 배치 → [LiquidToolbar] 슬롯.
 *
 * 기존 `ControlBar`가 직접 그리던 캡을 id로 풀어 쓴다. 수식 캡은 탭=one-shot,
 * 롱프레스=sticky로 `ModifierChip`과 같은 규칙을 각 캡에 붙인다(칩과 드롭다운이
 * 없어지니 200ms dismiss 회피 로직도 같이 사라진다).
 *
 * 활성 표시는 수식=[activeModifierMask], 드래그=[dragOn]에서 온다. 둘 다 이 함수의
 * 인자라 값이 바뀌면 슬롯이 다시 만들어지고, 캡에 예전 값이 남지 않는다.
 *
 * 커스텀 키(WON-221)는 [customKeysById]에 정의가 있고 행 배치에는 그 id로 들어 있다.
 * 카탈로그에 없는 id는 전부 커스텀으로 친다 — 병합([toolbarLayoutRows])이 이미
 * 모르는 id를 걸러낸 상태다.
 */
@Composable
private fun screenLiquidSlots(
    rows: List<List<String>>,
    customKeysById: Map<String, CustomToolbarKey>,
    activeModifierMask: Int,
    dragOn: Boolean,
    onModifierTap: (Int) -> Unit,
    onModifierLock: (Int) -> Unit,
    onAction: (String) -> Unit,
    onPressStroke: (ScreenKeyStroke) -> Unit,
    onPressCustomKey: (CustomToolbarKey) -> Unit,
): List<LiquidSlot> {
    val capsuleById = ScreenToolbarCatalog.All.associateBy { it.id }
    return rows.map { row ->
        LiquidSlot(
            title = stringResource(R.string.screen_toolbar_slot),
            items = row.mapNotNull { id ->
                val custom = customKeysById[id]
                if (custom != null) {
                    return@mapNotNull LiquidItem(
                        id = id,
                        label = customKeyLabel(custom),
                        onClick = { onPressCustomKey(custom) },
                    )
                }
                val capsule = capsuleById[id] ?: return@mapNotNull null
                val mask = ScreenModifierMaskById[capsule.id]
                LiquidItem(
                    id = capsule.id,
                    label = capsule.liquidLabel(),
                    icon = screenLiquidIcon(capsule.id),
                    latched = when {
                        mask != null -> activeModifierMask and mask != 0
                        capsule.id == "screen.drag" -> dragOn
                        else -> false
                    },
                    onClick = {
                        when {
                            mask != null -> onModifierTap(mask)
                            ScreenStrokeById[capsule.id] != null ->
                                ScreenStrokeById.getValue(capsule.id).let(onPressStroke)
                            else -> onAction(capsule.id)
                        }
                    },
                    onLongClick = mask?.let { lockedMask -> { onModifierLock(lockedMask) } },
                )
            },
        )
    }
}

/** 화면연결 공용 바의 모니터 선택 시트.
 *
 * 변경 전 정책 - 툴바 아이콘 아래 `DropdownMenu`로 모니터 목록을 펼쳤다.
 * 변경 후 정책 - 터미널 세션 전환과 같은 `ModalBottomSheet`를 쓴다.
 * 이유 - 공용 바는 플랫 1행(74dp)이라 캡 아래 Popup을 띄우면 셸과 전개 메뉴의
 *   물질이 어긋나고, 세로로 짧은 툴바에서 손이 가장 편한 위치는 아래쪽이다.
 * 영향 범위 - 모니터 전환 입력 경로만. `MONITOR_SELECT`_wire_와 상태는 불변.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ScreenMonitorSheet(
    monitors: List<RemoteMonitorInfo>,
    selectedMonitorId: String?,
    onDismiss: () -> Unit,
    onSelect: (RemoteMonitorInfo) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState()
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        LazyColumn(Modifier.heightIn(max = 380.dp).fillMaxWidth()) {
            items(monitors) { monitor ->
                val active = monitor.id == selectedMonitorId
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onSelect(monitor) }
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            monitor.name,
                            fontSize = 15.sp,
                            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            "${monitor.width}×${monitor.height}" +
                                if (monitor.primary) " · ${stringResource(R.string.capsule_monitor_primary)}" else "",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (active) {
                        Text("✓", fontSize = 16.sp, color = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        }
    }
}

private fun performLongPressVibration(context: Context, view: android.view.View) {
    val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        val manager = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
        manager?.defaultVibrator
    } else {
        @Suppress("DEPRECATION")
        context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
    }

    if (vibrator?.hasVibrator() == true) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            vibrator.vibrate(
                VibrationEffect.createOneShot(
                    LONG_PRESS_VIBRATION_MS,
                    VibrationEffect.DEFAULT_AMPLITUDE,
                )
            )
        } else {
            @Suppress("DEPRECATION")
            vibrator.vibrate(LONG_PRESS_VIBRATION_MS)
        }
        return
    }

    view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS, HapticFeedbackConstants.FLAG_IGNORE_GLOBAL_SETTING)
}

/** Jog tick used by the screen session's jogger; the terminal's jog pad shares
 * it so "hold and drag" feels identical in both surfaces. */
internal fun performJogVibration(context: Context) {
    val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        (context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
    } else {
        @Suppress("DEPRECATION")
        context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
    }
    if (vibrator?.hasVibrator() == true && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        vibrator.vibrate(VibrationEffect.createOneShot(JOG_VIBRATION_MS, 80))
    }
}

/// A sharp, iPhone-Taptic-style tap — predefined click effects are the closest
/// Android gets to that crisp pop, far punchier than a spun-up one-shot buzz.
/// Used by the scroll fader so each tick crossing feels like a real notch.
private fun performTickVibration(context: Context) {
    val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        (context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
    } else {
        @Suppress("DEPRECATION")
        context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
    }
    if (vibrator?.hasVibrator() != true) return
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        vibrator.vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_CLICK))
    } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        vibrator.vibrate(VibrationEffect.createOneShot(15, 255))
    }
}

private const val MODIFIER_SHIFT = 1 shl 0
private const val MODIFIER_CTRL = 1 shl 1
private const val MODIFIER_ALT = 1 shl 2
private const val MODIFIER_META = 1 shl 3
private const val LEFT_BUTTON = 0
private const val RIGHT_BUTTON = 1
private const val JOG_STEP_PX = 6.0
private const val JOG_KNOB_TO_POINTER_DIVISOR = 18f
private const val VIEWPORT_PAN_DRAG_DAMPING = 0.10f
private const val PINCH_DISTANCE_EPSILON_PX = 0.01f
private const val MIN_PINCH_ZOOM_STEP = 0.92f
private const val MAX_PINCH_ZOOM_STEP = 1.08f
private const val MIN_VIEWPORT_RENDER_ZOOM = 0.1f
private const val LONG_PRESS_VIBRATION_MS = 45L
private const val JOG_VIBRATION_MS = 20L
private const val ANDROID_CLIPBOARD_RETRY_DELAY_MS = 120L
private const val ANDROID_CLIPBOARD_FETCH_TIMEOUT_MS = 2_500L
/** Long enough for a large directory over a slow link, short enough that a lost
 *  reply does not leave the explorer spinning indefinitely. */
private const val ANDROID_FILE_LIST_TIMEOUT_MS = 10_000L

/** [portOverride] is set only for candidates that carry their own port, such as
 * an mDNS-rediscovered host whose advertised port may differ from the saved one. */
internal data class EndpointCandidate(
    val host: String,
    val label: String,
    val portOverride: Int? = null,
)

data class RemoteMonitorInfo(
    val id: String,
    val name: String,
    val width: Int,
    val height: Int,
    val x: Int,
    val y: Int,
    val scale: Double,
    val primary: Boolean,
    val selected: Boolean,
)

private sealed class PairingAttemptResult {
    data class Accepted(val deviceName: String, val authToken: String?) : PairingAttemptResult()
    /** The Mac answered no (PAIRING_REJECT, or a PAIRING_RESPONSE with accepted=false). */
    data class Rejected(val reason: String) : PairingAttemptResult()
    /** No answer from this address in time; another address may still reach the Mac. */
    data class TimedOut(val reason: String) : PairingAttemptResult()
}

private fun awaitPairingResult(
    latch: CountDownLatch,
    result: AtomicReference<PairingAttemptResult?>,
    timeoutMs: Long,
): PairingAttemptResult {
    return if (latch.await(timeoutMs, TimeUnit.MILLISECONDS)) {
        result.get() ?: PairingAttemptResult.TimedOut("Pairing response timed out")
    } else {
        PairingAttemptResult.TimedOut("Pairing response timed out")
    }
}

fun readAndroidClipboardText(context: Context): String? {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return null
    return clipboard.primaryClip
        ?.takeIf { it.itemCount > 0 }
        ?.getItemAt(0)
        ?.coerceToText(context)
        ?.toString()
}

private fun retryAndroidClipboardSync(
    handler: Handler,
    context: Context,
    text: String,
    onFallbackText: (String) -> Unit,
) {
    handler.postDelayed({
        val retry = syncAndroidClipboardText(context, text)
        onFallbackText(retry.fallbackText)
        if (!retry.primaryClipVerified) {
            Log.w("BeamLinkClient", "Remote clipboard retry still could not verify Android primary clip")
        }
    }, ANDROID_CLIPBOARD_RETRY_DELAY_MS)
}

private fun ControlMessage.toRemoteMonitorInfo(): RemoteMonitorInfo? {
    return RemoteMonitorInfo(
        id = monitorId ?: return null,
        name = monitorName ?: return null,
        width = monitorWidth ?: return null,
        height = monitorHeight ?: return null,
        x = monitorX ?: return null,
        y = monitorY ?: return null,
        scale = monitorScale ?: return null,
        primary = monitorPrimary ?: return null,
        selected = monitorSelected ?: return null,
    )
}

private fun MonitorInfo.toRemoteMonitorInfo(): RemoteMonitorInfo {
    return RemoteMonitorInfo(
        id = id,
        name = name,
        width = width,
        height = height,
        x = x,
        y = y,
        scale = scale,
        primary = primary,
        selected = selected,
    )
}

internal fun connectionCandidates(host: String, pairingPayload: QRPayload?): List<EndpointCandidate> {
    val rawCandidates = buildList {
        pairingPayload?.let { payload ->
            add(EndpointCandidate(host, "selected"))
            payload.tailscaleHost?.let { add(EndpointCandidate(it, "qr tailscale")) }
            add(EndpointCandidate(payload.host, "qr host"))
        } ?: run {
            add(EndpointCandidate(host, "selected"))
        }
    }

    return rawCandidates
        .flatMap { candidate -> resolveIPv4First(candidate.host).ifEmpty { listOf(candidate) } }
        .distinctBy { it.host.lowercase() }
}

private fun resolveIPv4First(host: String): List<EndpointCandidate> {
    val trimmed = host.trim()
    if (trimmed.isEmpty()) return emptyList()
    if (isIPv4Literal(trimmed)) return listOf(EndpointCandidate(trimmed, "ipv4"))
    if (isIPv6Literal(trimmed)) return listOf(EndpointCandidate(trimmed, "ipv6"))

    val resolved = runCatching { InetAddress.getAllByName(trimmed).toList() }.getOrDefault(emptyList())
    val ipv4 = resolved.filterIsInstance<Inet4Address>().mapNotNull { address ->
        address.hostAddress?.let { EndpointCandidate(it, "resolved ipv4") }
    }
    val ipv6 = resolved.filterIsInstance<Inet6Address>().mapNotNull { address ->
        address.hostAddress?.let { EndpointCandidate(it, "resolved ipv6") }
    }
    return (ipv4 + ipv6 + EndpointCandidate(trimmed, "hostname fallback")).distinctBy { it.host.lowercase() }
}

private fun isIPv4Literal(host: String): Boolean {
    val parts = host.split('.')
    return parts.size == 4 && parts.all { part -> part.toIntOrNull() in 0..255 }
}

private fun isIPv6Literal(host: String): Boolean = ':' in host

private const val DEFAULT_PORT = "8484"
const val EXTRA_DEBUG_AUTOCONNECT_HOST = "com.getbeamlink.DEBUG_AUTOCONNECT_HOST"
const val EXTRA_DEBUG_AUTOCONNECT_PORT = "com.getbeamlink.DEBUG_AUTOCONNECT_PORT"
const val EXTRA_DEBUG_AUTOCONNECT_FINGERPRINT = "com.getbeamlink.DEBUG_AUTOCONNECT_FINGERPRINT"
const val EXTRA_DEBUG_VIEWPORT_ZOOM = "com.getbeamlink.DEBUG_VIEWPORT_ZOOM"
const val EXTRA_DEBUG_VIEWPORT_PAN_X = "com.getbeamlink.DEBUG_VIEWPORT_PAN_X"
const val EXTRA_DEBUG_VIEWPORT_PAN_Y = "com.getbeamlink.DEBUG_VIEWPORT_PAN_Y"
const val EXTRA_DEBUG_VIEWPORT_POINTER_X = "com.getbeamlink.DEBUG_VIEWPORT_POINTER_X"
const val EXTRA_DEBUG_VIEWPORT_POINTER_Y = "com.getbeamlink.DEBUG_VIEWPORT_POINTER_Y"
/*
 * 변경 전 정책 - 폰은 페어링 응답을 15초만 기다렸다. Mac은 승인 창을 30초 띄우므로
 *   15~30초 사이에 승인하면 폰은 이미 포기하고 다음 주소로 새 페어링 요청을 보냈다
 *   (승인해도 연결 안 됨 + 승인 창이 한 번 더 뜸).
 * 변경 후 정책 - Mac 승인 대기(30초)보다 길게 기다린다. 30초가 지나면 Mac이 먼저
 *   "Pairing approval timed out" 거절을 보내므로 보통은 그 응답으로 끝난다.
 * 변경 이유 - 승인 대기 시간 불일치로 늦은 승인이 버려지던 결함.
 * 영향 범위 - QR 페어링 응답 대기만. 응답이 아예 없는 Mac(죽은 주소)에서 다음 후보로
 *   넘어가는 시간이 15초 → 35초로 늘어난다.
 */
private const val PAIRING_TIMEOUT_MS = 35_000L
/** SDK 37 (Android 17) is where local network access stops being implicit. */
private const val LOCAL_NETWORK_PERMISSION_SDK = 37
private const val ACCESS_LOCAL_NETWORK_PERMISSION = "android.permission.ACCESS_LOCAL_NETWORK"
private const val AUTO_RECONNECT_MAX_ATTEMPTS = 5

/**
 * 연결 소유와 재시작의 프로세스 단일 게이트.
 *
 * 변경 전 정책 - 현재 client 판정(latestClient)과 재시작 가드(reconnectJob)가
 * MainContent composition 소유라, 화면 전환으로 파괴된 옛 composition의
 * transport 핸들러가 좀비 연결의 늦은 종료 이벤트를 받으면 자기 가드(항상
 * 비활성인 취소된 job)를 통과해 재연결을 발동했다. 연결 전환 teardown과 겹치면
 * 살아있는 연결을 끊고 다시 dial 하는 폭풍이 반복됐다(기기 로그: 47초간 6개
 * 연결 생성 후 일제히 CONNECTION_TIMEOUT).
 * 변경 후 정책 - 현재 client 참조와 재시작 job을 프로세스 단일 객체로 옮겨
 * 어떤 composition의 핸들러가 호출해도 같은 기준으로 판정한다.
 */
private object ConnectionGuard {
    @Volatile
    var currentClient: MsQuicClient? = null

    val reconnectJob = java.util.concurrent.atomic.AtomicReference<kotlinx.coroutines.Job?>(null)

    /** The current composition's auto-reconnect closure; see MainContent. */
    val autoReconnect = AtomicReference<((Boolean) -> Unit)?>(null)

    /** 동시 dial 금지: 사용자 탭과 재시작 루프가 같은 순간에 connectToEndpoint에
     *  들어오면 두 연결이 모두 성공해 호스트 교체·좀비 폭풍이 시작된다(로그:
     *  100ms 간격 쌍둥이 연결). 한 번에 하나의 dial만 허용한다. */
    val connecting = java.util.concurrent.atomic.AtomicBoolean(false)

    /** 지금 dial 하는 Mac 의 지문. [connecting] 을 쥔 쪽만 바꾼다. */
    @Volatile
    var dialingMac: String? = null

    /** dial 을 도는 범위. 화면 경로가 바뀌어 MainContent 가 다시 만들어져도 취소되지 않는다. */
    val dialScope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.IO)

    /** 앱 시작 자동 재연결은 화면(Activity)당 한 번(MainContent 가 다시 만들어질 때 또 돌지 않게). onCreate 가 푼다. */
    val startupReconnectDone = java.util.concurrent.atomic.AtomicBoolean(false)

    /** 진행 중인 dial 이 끝나면 실행할 사용자 연결 요청 하나(최신 것만). */
    class PendingConnect(
        val host: String,
        val port: Int,
        val fingerprint: String,
        val pairingPayload: QRPayload?,
        val terminalOnly: Boolean,
        val onResult: ((Boolean) -> Unit)?,
    )

    val pendingUserConnect = AtomicReference<PendingConnect?>(null)

    /** 지금 composition 의 connectToEndpoint(대기 요청을 옛 composition 상태로 걸지 않게). */
    val userConnect = AtomicReference<((PendingConnect) -> Unit)?>(null)

    /** 대기 요청이 있으면 메인 스레드에서 한 번만 실행한다. */
    fun drainPendingUserConnect() {
        val request = pendingUserConnect.getAndSet(null) ?: return
        android.os.Handler(android.os.Looper.getMainLooper()).post {
            val connect = userConnect.get()
            if (connect == null) request.onResult?.invoke(false) else connect(request)
        }
    }
}

/** The main connection is on this Mac, or on its way there. */
internal fun mainLinkHolds(fingerprint: String): Boolean =
    ConnectionGuard.dialingMac.equals(fingerprint, ignoreCase = true) ||
        ConnectionGuard.currentClient?.endpoint?.certificateFingerprint.equals(fingerprint, ignoreCase = true)

private const val AUTO_RECONNECT_INITIAL_DELAY_MS = 1_000L
private const val AUTO_RECONNECT_MAX_DELAY_MS = 8_000L
private const val BEAMLINK_PREFS = "beamlink_prefs"
private const val PREF_DEVICE_ID = "device_id"
private const val PREF_CLIENT_FINGERPRINT = "client_public_key_fingerprint"
private const val BACK_EXIT_INTERVAL_MS = 2_000L
/** 화면 전환(350ms)이 끝나 나가는 화면의 재연결이 취소된 뒤. */
private const val WORKSPACE_ENTER_SETTLE_MS = 600L

enum class ConnectionState {
    IDLE,
    CONNECTING,
    CONNECTED,
    ERROR,
}

/**
 * 라우트 전환은 push/pop 스펙(NavigationTransitions). 폼 트리에서
 * 깊이가 깊어지면 push, 얕아지면 pop.
 */
private fun navTransitionSpec(from: String, to: String): ContentTransform =
    if (navDepth(to) > navDepth(from)) NavigationTransitions.push() else NavigationTransitions.pop()

private fun navDepth(route: String): Int = when (route) {
    AppRoute.TERMINALS.name -> 1
    AppRoute.SETTINGS.name -> 2
    AppRoute.DIAGNOSTICS.name, AppRoute.OPEN_SOURCE.name, AppRoute.SCREEN_SETTINGS.name, AppRoute.TERMINAL_TOOLBAR.name -> 3
    else -> 0
}

private enum class AppRoute {
    MAIN,
    SETTINGS,
    DIAGNOSTICS,
    DEVICES,
    TERMINALS,
    OPEN_SOURCE,
    SCREEN_SETTINGS,
    TERMINAL_TOOLBAR,
}

/**
 * 지금 방향에서 요청할 맞춤 가상 화면 크기(가로, 세로). VIDEO_CONFIG `fit_width`·`fit_height` 에 싣는다.
 * Activity 가 만들어질 때와 화면 구성이 바뀔 때(회전) 갱신한다.
 */
@Volatile
internal var phoneScreenPixels: Pair<Int, Int>? = null

/**
 * 맞춤 가상 화면으로 요청할 크기: 폰 화면 전체(시스템 막대 포함) 비율을 지키고, Mac 글자가 폰에서 읽을 만하게
 * 밀도 2배 화면에 해당하는 크기로 줄인다(밀도 2 이하 폰은 화소 그대로). 두 변 짝수.
 */
internal fun measureScreenPixels(activity: android.app.Activity): Pair<Int, Int>? = runCatching {
    val (width, height) = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
        val bounds = activity.windowManager.maximumWindowMetrics.bounds
        bounds.width() to bounds.height()
    } else {
        val metrics = android.util.DisplayMetrics()
        @Suppress("DEPRECATION")
        activity.windowManager.defaultDisplay.getRealMetrics(metrics)
        metrics.widthPixels to metrics.heightPixels
    }
    fitRequestSize(width, height, activity.resources.displayMetrics.density)
}.getOrNull()

/** [measureScreenPixels] 의 계산(순수): 밀도 2 를 넘는 만큼 줄이고 짝수로. 말이 안 되는 값은 null. */
internal fun fitRequestSize(width: Int, height: Int, density: Float): Pair<Int, Int>? {
    if (width <= 0 || height <= 0) return null
    val scale = maxOf(1f, density / 2f)
    val w = (width / scale).toInt() and 1.inv()
    val h = (height / scale).toInt() and 1.inv()
    return (w to h).takeIf { w >= 320 && h >= 320 }
}

/** 화면 연결 영상이 실제로 그려지는 영역에서 계산한 맞춤 요청 크기와, 잰 때의 화면 방향(Configuration.orientation). */
internal data class FitViewportRequest(val size: Pair<Int, Int>, val orientation: Int)

/** 마지막으로 잰 영상 영역 기준 맞춤 요청 크기. ControlScreen 이 배치될 때 갱신한다. */
@Volatile
internal var phoneViewportFitRequest: FitViewportRequest? = null

/** [phoneScreenPixels] 를 잰 때의 화면 방향(Configuration.orientation). */
@Volatile
internal var phoneScreenOrientation: Int = 0

/*
 * 변경 전 정책 - 맞춤 가상 화면 요청 크기는 항상 폰 화면 전체(상태·내비게이션 막대·컷아웃 포함,
 *   maximumWindowMetrics)였다.
 * 변경 후 정책 - 화면 연결 영상이 실제로 그려지는 영역(하단 툴바를 뺀 ControlScreen 뷰포트)을 같은
 *   fitRequestSize 비율로 줄인 크기를 우선 쓴다. 그 값이 아직 없거나 지금과 다른 방향에서 잰 값이면
 *   (회전 직후 다시 배치되기 전) 예전처럼 화면 전체 기준 크기로 대신한다.
 * 변경 이유 - 화면 전체 비율로 만든 가상 화면은 툴바만큼 짧은 영상 영역과 비율이 달라 좌우에 검은
 *   띠가 남고, 꽉 차지 않아 핀치 줌도 그대로 열려 있었다(2026-12-16).
 * 영향 범위 - 맞춤 가상 화면을 켠 경우 VIDEO_CONFIG 의 fit_width·fit_height 값만. 끈 경우·옛 Mac 은 그대로.
 */
internal fun fitRequestPixels(
    viewport: FitViewportRequest?,
    currentOrientation: Int,
    screen: Pair<Int, Int>?,
): Pair<Int, Int>? = viewport?.takeIf { it.orientation == currentOrientation }?.size ?: screen

/*
 * 변경 전 정책 - 맞춤 가상 화면을 켜도 원격 화면은 일반 연결과 같게 영상 영역 안에 비율을 지켜 넣고
 *   (남는 쪽 검은 띠), 핀치 줌·이동이 열려 있었다.
 * 변경 후 정책 - 맞춤을 켰고 지금 받는 Mac 화면 비율이 영상 영역 비율과 [FIT_VIEWPORT_ASPECT_TOLERANCE]
 *   안에서 같으면 "뷰포트 고정": 영상을 영역에 꽉 채우고 줌은 1배로 되돌려 핀치 줌·이동을 막는다.
 *   비율이 다르면(전환 중, 다른 모니터 선택, Mac 이 맞춤을 거절) 예전 동작 그대로.
 * 변경 이유 - 폰에 맞춰 만든 가상 화면이면 확대·이동할 이유가 없고, 반올림 오차로 생기는 1~2px 띠도 없애야 한다.
 * 영향 범위 - ControlScreen 의 배치·좌표 변환·핀치 줌. 맞춤을 끈 경우는 바뀌지 않는다.
 */
internal fun fitViewportLocked(
    fitEnabled: Boolean,
    remoteWidth: Float?,
    remoteHeight: Float?,
    viewportWidth: Float,
    viewportHeight: Float,
): Boolean {
    if (!fitEnabled || remoteWidth == null || remoteHeight == null) return false
    if (remoteWidth <= 0f || remoteHeight <= 0f || viewportWidth <= 0f || viewportHeight <= 0f) return false
    val ratio = (remoteWidth / remoteHeight) / (viewportWidth / viewportHeight)
    return abs(ratio - 1f) <= FIT_VIEWPORT_ASPECT_TOLERANCE
}

/** 요청 크기의 짝수·내림 반올림과 Mac 쪽 긴 변 상한 축소에서 생기는 비율 오차를 넉넉히 덮는 값. */
internal const val FIT_VIEWPORT_ASPECT_TOLERANCE = 0.01f

/*
 * 변경 전 정책 - 최소 배율은 항상 영상 높이가 영역 높이를 채우는 값이었다. 원격 화면이 영역보다 길쭉하면
 *   그 배율에서 폭이 모자랐다.
 * 변경 후 정책 - 맞춤을 켠 경우 가로·세로를 모두 덮는 값(둘 중 큰 배율)을 최소 배율로 쓴다. 맞춤을 끄면
 *   예전처럼 높이만 채운다. 크기를 아직 못 쟀으면(0 이하) 1배.
 * 변경 이유 - 맞춤 잠금이 풀린 순간 두 손가락으로 줄이면 오른쪽에 검은 여백이 생겼다.
 * 영향 범위 - ControlScreen 의 핀치 줌 하한과 연결 초기화·다시 맞추기 배율. 잠금 중에는 1배 그대로다.
 */
internal fun minViewportZoom(
    fitEnabled: Boolean,
    viewportWidth: Float,
    viewportHeight: Float,
    baseWidth: Float,
    baseHeight: Float,
): Float {
    if (viewportWidth <= 0f || viewportHeight <= 0f || baseWidth <= 0f || baseHeight <= 0f) return 1f
    val fillHeight = viewportHeight / baseHeight
    return if (fitEnabled) maxOf(viewportWidth / baseWidth, fillHeight) else fillHeight
}

/** 회전·툴바 측정 등으로 맞춤 크기가 연달아 바뀔 때 마지막 값 한 번만 보내도록 기다리는 시간. */
private const val FIT_RESEND_DEBOUNCE_MS = 300L

internal fun sendVideoConfiguration(client: MsQuicClient, settings: AppSettings, sessionId: UUID?, startVideo: Boolean = true): Boolean {
    return runCatching {
        if (startVideo) {
            val fitRequest = fitRequestPixels(phoneViewportFitRequest, phoneScreenOrientation, phoneScreenPixels)
            client.sendControlMessage(
                ControlMessage(
                    type = ControlMessageType.VIDEO_CONFIG,
                    sessionId = sessionId,
                    defaultWidth = settings.videoWidth,
                    defaultHeight = settings.videoHeight,
                    defaultFps = settings.videoFps,
                    targetBitrateBps = settings.videoBitrateBps,
                    codec = settings.preferredCodec.toWireValue(),
                    // Tells the host whether to capture audio at all. Without it the
                    // host encoded and sent audio to every client regardless.
                    audioEnabled = settings.audioEnabled,
                    // Asks the host to hide the session from its own monitors by
                    // working on virtual displays.
                    privacyEnabled = settings.privacyModeEnabled,
                    // Pushed up front so the host already knows the lock/display
                    // preferences at disconnect time even if the DISCONNECT message
                    // is lost to the shutdown race.
                    lockScreen = settings.lockHostOnDisconnect,
                    sleepDisplay = settings.turnOffDisplayOnDisconnect,
                    // This client acknowledges video frames (FRAME_ACK). Older hosts
                    // ignore the key and keep sending as before.
                    frameAck = true,
                    // 가상 화면을 이 폰에 맞추기(화면 가리기 가상 화면의 확장). 영상이 그려지는 영역 기준,
                    // 아직 못 쟀으면 지금 방향의 화면 화소(fitRequestPixels).
                    // 끈 경우에도 false 를 보내 Mac 이 맞춤을 거두게 한다. 옛 Mac 은 키를 무시한다.
                    fitDisplay = settings.fitDisplayEnabled,
                    fitWidth = fitRequest?.first?.takeIf { settings.fitDisplayEnabled },
                    fitHeight = fitRequest?.second?.takeIf { settings.fitDisplayEnabled },
                )
            )
            Log.d("BeamLinkVideo", "Video config requested: ${settings.videoWidth}x${settings.videoHeight}@${settings.videoFps} ${settings.videoBitrateBps}bps codec=${settings.preferredCodec.toWireValue()}")

            client.sendControlMessage(ControlMessage(type = ControlMessageType.START_VIDEO, sessionId = sessionId, frameAck = true))

            Log.d("BeamLinkVideo", "Start video requested")
        } else {
            /*
             * 변경 전 정책 - 터미널 전용 연결도 FULL VIDEO_CONFIG(코덱·오디오·
             * 프라이버시·잠금/절전 포함)을 보냈다. 호스트가 화면이 없는 터미널
             * 연결에서 privacy shield를 토글하고 잠금/절전 폴백 설정까지 덮어썼다
             * (기기 로그: 터미널 연결에서 beamlink_privacy_mode_requested).
             * 변경 후 정책 - 터미널 전용은 유효성 필수 4필드(해치셰이크/킵어라이브
             * 목적의 config shape)만 보내고, 캡처 전환 토글은 싣지 않는다. 화면
             * 연결(startVideo=true) 경로는 그대로 전체 설정.
             * 영향 범위 - bootstrap의 VIDEO_CONFIG 페이로드만. keepalive·terminal
             * 채널·화면 연결 동작은 변화 없다.
             */
            client.sendControlMessage(
                ControlMessage(
                    type = ControlMessageType.VIDEO_CONFIG,
                    sessionId = sessionId,
                    defaultWidth = settings.videoWidth,
                    defaultHeight = settings.videoHeight,
                    defaultFps = settings.videoFps,
                    targetBitrateBps = settings.videoBitrateBps,
                )
            )
            Log.d("BeamLinkVideo", "Video config WITHOUT start (terminal-only: config shape only, no toggles)")
        }
    }.onFailure { error ->
        Log.w("BeamLinkClient", "Video config request failed", error)
    }.isSuccess
}

private fun videoCodecFromWireValue(value: String?): VideoCodec? = when (value?.lowercase()) {
    "h264", "avc" -> VideoCodec.AVC
    "hevc", "h265" -> VideoCodec.HEVC
    else -> null
}

private fun VideoCodec.toWireValue(): String = when (this) {
    VideoCodec.AVC -> "h264"
    VideoCodec.HEVC -> "hevc"
}

/** `pairingSecret` 은 Mac 화면 QR 에서 읽은 1회용 비밀(QR 경로만). */
private fun createPairingRequest(context: Context, pairingSecret: String? = null): ControlMessage = ControlMessage(
    type = ControlMessageType.PAIRING_REQUEST,
    deviceName = getClientDeviceName(),
    deviceId = getOrCreateDeviceId(context),
    publicKeyFingerprint = getOrCreateClientFingerprint(context),
    pairingSecret = pairingSecret,
)

private fun getClientDeviceName(): String {
    val manufacturer = Build.MANUFACTURER.orEmpty().replaceFirstChar { it.uppercase() }
    val model = Build.MODEL.orEmpty()
    return when {
        manufacturer.isBlank() && model.isBlank() -> "Android Device"
        model.startsWith(manufacturer, ignoreCase = true) -> model
        manufacturer.isBlank() -> model
        model.isBlank() -> manufacturer
        else -> "$manufacturer $model"
    }
}

private fun getOrCreateDeviceId(context: Context): UUID {
    val prefs = context.getSharedPreferences(BEAMLINK_PREFS, Context.MODE_PRIVATE)
    val existing = prefs.getString(PREF_DEVICE_ID, null)
    if (existing != null) {
        runCatching { UUID.fromString(existing) }.getOrNull()?.let { return it }
    }

    val next = UUID.randomUUID()
    prefs.edit().putString(PREF_DEVICE_ID, next.toString()).apply()
    return next
}

private fun getOrCreateClientFingerprint(context: Context): String {
    val prefs = context.getSharedPreferences(BEAMLINK_PREFS, Context.MODE_PRIVATE)
    prefs.getString(PREF_CLIENT_FINGERPRINT, null)?.let { return it }

    val seed = "beamlink:${getOrCreateDeviceId(context)}:${Build.FINGERPRINT.orEmpty()}"
    val fingerprint = MessageDigest.getInstance("SHA-256")
        .digest(seed.toByteArray(Charsets.UTF_8))
        .joinToString(":") { byte -> "%02X".format(byte.toInt() and 0xff) }
    prefs.edit().putString(PREF_CLIENT_FINGERPRINT, fingerprint).apply()
    return fingerprint
}

@Composable
fun SplashScreenContent() {
    val infiniteTransition = rememberInfiniteTransition(label = "splash_pulse")
    val scale by infiniteTransition.animateFloat(
        initialValue = 0.95f,
        targetValue = 1.05f,
        animationSpec = infiniteRepeatable(
            animation = tween(1500),
            repeatMode = RepeatMode.Reverse
        ),
        label = "splash_scale"
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                brush = Brush.verticalGradient(
                    colors = listOf(
                        MaterialTheme.colorScheme.primary,
                        MaterialTheme.colorScheme.secondary
                    )
                )
            ),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Icon(
                imageVector = Icons.Default.Wifi,
                contentDescription = null,
                modifier = Modifier
                    .size(80.dp)
                    .scale(scale)
                    .background(
                        color = Color.White.copy(alpha = 0.2f),
                        shape = CircleShape
                    )
                    .padding(16.dp),
                tint = Color.White
            )

            Text(
                text = "BeamLink",
                fontSize = 36.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White,
                letterSpacing = 1.sp
            )

            Text(
                text = "P2P Remote Control",
                fontSize = 16.sp,
                color = Color.White.copy(alpha = 0.8f),
                letterSpacing = 2.sp
            )

            Spacer(modifier = Modifier.height(32.dp))

            CircularProgressIndicator(
                color = Color.White.copy(alpha = 0.7f),
                strokeWidth = 3.dp,
                modifier = Modifier.size(32.dp)
            )
        }
    }
}

/** 외부 브라우저로 Mac 호스트 다운로드 페이지를 연다. */
private fun openMacDownloadPage(context: android.content.Context) {
    runCatching {
        context.startActivity(
            Intent(Intent.ACTION_VIEW, Uri.parse(BeamLinkLinks.MAC_DOWNLOAD))
        )
    }
}
