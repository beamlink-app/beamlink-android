package com.getbeamlink

import androidx.annotation.StringRes
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.ui.res.stringResource

import android.content.Context
import android.content.Intent
import android.net.Uri
import java.util.UUID
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.Monitor
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material3.Button
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.getbeamlink.diagnostics.TransportDiagnosticsSnapshot
import com.getbeamlink.model.PairedDevice
import com.getbeamlink.storage.ALL_PERFORMANCE_ITEMS
import com.getbeamlink.terminal.TerminalToolbarCatalog
import com.getbeamlink.ui.CustomToolbarKey
import com.getbeamlink.ui.MAX_TOOLBAR_ROWS
import com.getbeamlink.ui.ScreenToolbarCatalog
import com.getbeamlink.ui.SpecialKey
import com.getbeamlink.ui.ToolbarCapsule
import com.getbeamlink.ui.customKeyLabel
import com.getbeamlink.ui.liquidLabel
import com.getbeamlink.ui.toolbarEditorGrid
import com.getbeamlink.ui.toolbarRowsAdding
import com.getbeamlink.ui.toolbarRowsMoving
import com.getbeamlink.ui.toolbarRowsRemoving
import com.getbeamlink.storage.AppLanguage
import com.getbeamlink.storage.AppSettings
import com.getbeamlink.storage.PerformanceMode
import com.getbeamlink.storage.CustomResolution
import com.getbeamlink.storage.CUSTOM_BITRATE_MAX_MBPS
import com.getbeamlink.storage.CUSTOM_BITRATE_MIN_MBPS
import com.getbeamlink.storage.CUSTOM_FPS_CHOICES
import kotlin.math.roundToInt
import com.getbeamlink.transport.MsQuicClient
import com.getbeamlink.video.VideoCodec
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/*
 * 설정의 순서와 묶음
 *
 * 변경 전 정책 - 카드 15장이 한 화면에 이어져 있었다. 언어 다음에 화면 연결의 화질·소리·가리기가 오고, 터미널과 기기는
 *   한참 내려야 나왔다.
 * 변경 후 정책 - 첫 화면은 워크스페이스, Mac, 신뢰하는 기기, 언어, 앱 정보, 법적 고지 순서다. 화면 연결에만 쓰는 항목은
 *   Mac 의 화면 연결 설정([ScreenSettingsScreen]) 안에, 터미널 하단 키 바 편집은 워크스페이스 안
 *   ([TerminalToolbarSettingsScreen])에 둔다. Mac 앱 다운로드는 Mac 에, 공유와 문의는 앱 정보에 묶는다.
 * 변경 이유 - 터미널 워크스페이스를 주로 쓰므로 그쪽 항목이 먼저 보이고, 자주 바꾸지 않는 화질 항목은 모여 있어야 한다.
 * 영향 범위 - 항목의 위치만. 없앤 항목은 없고, 저장된 값과 각 항목의 모양·동작은 그대로다.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    settings: AppSettings,
    devices: List<PairedDevice>,
    onSettingsChange: (AppSettings) -> Unit,
    onToggleTrusted: (PairedDevice, Boolean) -> Unit,
    onBack: () -> Unit,
    onOpenScreenSettings: () -> Unit,
    onOpenTerminalToolbar: () -> Unit,
    onOpenOpenSource: () -> Unit,
    onOpenDiagnostics: () -> Unit,
    /** What sponsoring costs (billing/Sponsor.kt); null while Play does not offer it. */
    sponsorPrice: String? = null,
    onSponsor: () -> Unit = {},
) {
    val context = LocalContext.current
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.settings_title), fontWeight = FontWeight.SemiBold) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Default.ArrowBack, contentDescription = "Back")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface)
            )
        },
        containerColor = MaterialTheme.colorScheme.background,
    ) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(SettingsPagePadding),
            verticalArrangement = Arrangement.spacedBy(SettingsCardGap),
        ) {
            SectionCard(
                title = stringResource(R.string.settings_workspace),
                subtitle = stringResource(R.string.settings_workspace_desc),
            ) {
                SettingsActionRow(
                    label = stringResource(R.string.terminal_toolbar_title),
                    description = stringResource(R.string.settings_terminal_toolbar_desc),
                    onClick = onOpenTerminalToolbar,
                )
            }

            SectionCard(
                title = "Mac",
                subtitle = stringResource(R.string.settings_mac_host_desc),
            ) {
                SettingsActionRow(
                    label = stringResource(R.string.settings_screen),
                    description = stringResource(R.string.settings_screen_desc),
                    onClick = onOpenScreenSettings,
                )
                SettingsActionRow(
                    label = stringResource(R.string.settings_open_download),
                    description = BeamLinkLinks.MAC_DOWNLOAD,
                ) {
                    runCatching {
                        context.startActivity(
                            Intent(Intent.ACTION_VIEW, Uri.parse(BeamLinkLinks.MAC_DOWNLOAD))
                        )
                    }
                }
            }

            SectionCard(
                title = stringResource(R.string.trusted_title),
                subtitle = stringResource(R.string.trusted_subtitle),
            ) {
                if (devices.isEmpty()) {
                    Text(stringResource(R.string.trusted_empty), color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    devices.forEach { device ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(device.deviceName, fontWeight = FontWeight.Medium)
                                Text(
                                    device.macAddress,
                                    fontSize = 12.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Switch(
                                checked = device.isTrusted,
                                onCheckedChange = { onToggleTrusted(device, it) },
                            )
                        }
                    }
                }
            }

            SectionCard(
                title = stringResource(R.string.language_title),
                subtitle = "",
            ) {
                SelectableSettingRow(
                    title = stringResource(R.string.language_system),
                    subtitle = "",
                    selected = settings.language == AppLanguage.SYSTEM,
                    onClick = { applyLanguage(context, AppLanguage.SYSTEM, settings, onSettingsChange) },
                )
                SelectableSettingRow(
                    title = stringResource(R.string.language_korean),
                    subtitle = "",
                    selected = settings.language == AppLanguage.KOREAN,
                    onClick = { applyLanguage(context, AppLanguage.KOREAN, settings, onSettingsChange) },
                )
                SelectableSettingRow(
                    title = stringResource(R.string.language_english),
                    subtitle = "",
                    selected = settings.language == AppLanguage.ENGLISH,
                    onClick = { applyLanguage(context, AppLanguage.ENGLISH, settings, onSettingsChange) },
                )
            }

            SectionCard(
                title = stringResource(R.string.settings_app_info),
                subtitle = stringResource(R.string.settings_installed_version),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(stringResource(R.string.settings_version), color = MaterialTheme.colorScheme.onSurface)
                    Text(
                        text = "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                SettingsActionRow(
                    label = stringResource(R.string.diagnostics),
                    description = stringResource(R.string.diag_connection_stats),
                ) {
                    onOpenDiagnostics()
                }
                val shareTitle = stringResource(R.string.settings_share)
                val shareText = stringResource(R.string.settings_share_text, BeamLinkLinks.HOMEPAGE)
                SettingsActionRow(
                    label = shareTitle,
                    description = stringResource(R.string.settings_share_desc),
                ) {
                    val share = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_TEXT, shareText)
                    }
                    runCatching {
                        context.startActivity(Intent.createChooser(share, shareTitle))
                    }
                }
                SettingsActionRow(
                    label = stringResource(R.string.settings_contact),
                    description = stringResource(R.string.settings_contact_desc) + "\n" + SUPPORT_EMAIL,
                ) {
                    val mail = Intent(Intent.ACTION_SENDTO).apply {
                        data = Uri.parse("mailto:$SUPPORT_EMAIL")
                        putExtra(Intent.EXTRA_SUBJECT, context.getString(R.string.settings_email_subject))
                    }
                    runCatching {
                        context.startActivity(mail)
                    }
                }
            }

            if (sponsorPrice != null) {
                SectionCard(
                    title = stringResource(R.string.sponsor_title),
                    subtitle = stringResource(R.string.sponsor_subtitle),
                ) {
                    SettingsActionRow(
                        label = stringResource(R.string.sponsor_action),
                        description = stringResource(R.string.sponsor_price, sponsorPrice),
                        onClick = onSponsor,
                    )
                }
            }

            SectionCard(
                title = stringResource(R.string.settings_legal),
                subtitle = stringResource(R.string.settings_legal_desc),
            ) {
                SettingsActionRow(
                    label = stringResource(R.string.settings_terms),
                    description = "https://getbeamlink.com",
                ) {
                    runCatching {
                        context.startActivity(
                            Intent(Intent.ACTION_VIEW, Uri.parse("https://getbeamlink.com/terms"))
                        )
                    }
                }
                SettingsActionRow(
                    label = stringResource(R.string.settings_privacy),
                    description = "https://getbeamlink.com",
                ) {
                    runCatching {
                        context.startActivity(
                            Intent(Intent.ACTION_VIEW, Uri.parse("https://getbeamlink.com/privacy"))
                        )
                    }
                }
                SettingsActionRow(
                    label = stringResource(R.string.settings_open_source),
                    description = stringResource(R.string.settings_open_source_desc),
                ) {
                    onOpenOpenSource()
                }
            }
        }
    }
}

/** 설정 › Mac › 화면 연결 설정: Mac 화면을 볼 때만 쓰는 항목들. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScreenSettingsScreen(
    settings: AppSettings,
    hevcSupported: Boolean,
    fps120Supported: Boolean,
    onSettingsChange: (AppSettings) -> Unit,
    onBack: () -> Unit,
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.settings_screen), fontWeight = FontWeight.SemiBold) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Default.ArrowBack, contentDescription = "Back")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface)
            )
        },
        containerColor = MaterialTheme.colorScheme.background,
    ) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(SettingsPagePadding),
            verticalArrangement = Arrangement.spacedBy(SettingsCardGap),
        ) {
            SectionCard(
                title = stringResource(R.string.perf_mode),
                subtitle = stringResource(R.string.perf_mode_desc),
            ) {
                PerformanceMode.entries.forEach { mode ->
                    SelectableSettingRow(
                        title = stringResource(
                            when (mode) {
                                PerformanceMode.FAST -> R.string.perf_mode_fast
                                PerformanceMode.BALANCED -> R.string.perf_mode_balanced
                                PerformanceMode.QUALITY -> R.string.perf_mode_quality
                                PerformanceMode.CUSTOM -> R.string.perf_mode_custom
                            }
                        ),
                        subtitle = stringResource(
                            when (mode) {
                                PerformanceMode.FAST -> R.string.perf_fast_desc
                                PerformanceMode.BALANCED -> R.string.perf_balanced_desc
                                PerformanceMode.QUALITY -> R.string.perf_quality_desc
                                PerformanceMode.CUSTOM -> R.string.perf_custom_desc
                            }
                        ),
                        selected = settings.performanceMode == mode,
                        onClick = { onSettingsChange(settings.copy(performanceMode = mode)) },
                    )
                }
                // 커스텀: 해상도 선택 + 비트레이트 슬라이더(2026-12-07). 다음 화면 연결부터 적용된다.
                if (settings.performanceMode == PerformanceMode.CUSTOM) {
                    Text(
                        text = stringResource(R.string.perf_custom_resolution),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                    CustomResolution.entries.forEach { resolution ->
                        SelectableSettingRow(
                            title = resolution.label,
                            subtitle = "${resolution.width}×${resolution.height}",
                            selected = settings.customResolution == resolution,
                            onClick = { onSettingsChange(settings.copy(customResolution = resolution)) },
                        )
                    }
                    // 프레임: 60 / 120. 120 은 120Hz 화면 + 이 해상도·코덱 디코더가 될 때만 고를 수 있다.
                    Text(
                        text = stringResource(R.string.perf_custom_fps),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                    CUSTOM_FPS_CHOICES.forEach { fps ->
                        val enabled = fps <= 60 || fps120Supported
                        SelectableSettingRow(
                            title = "$fps fps",
                            subtitle = stringResource(
                                when {
                                    fps <= 60 -> R.string.perf_custom_fps_60_desc
                                    enabled -> R.string.perf_custom_fps_120_desc
                                    else -> R.string.perf_custom_fps_120_unsupported
                                }
                            ),
                            selected = settings.videoFps == fps,
                            enabled = enabled,
                            onClick = { onSettingsChange(settings.copy(customFps = fps)) },
                        )
                    }
                    Text(
                        text = stringResource(R.string.perf_custom_bitrate, settings.customBitrateMbps),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                    Slider(
                        value = settings.customBitrateMbps.toFloat(),
                        onValueChange = { value ->
                            val mbps = value.roundToInt()
                                .coerceIn(CUSTOM_BITRATE_MIN_MBPS, CUSTOM_BITRATE_MAX_MBPS)
                            if (mbps != settings.customBitrateMbps) {
                                onSettingsChange(settings.copy(customBitrateMbps = mbps))
                            }
                        },
                        valueRange = CUSTOM_BITRATE_MIN_MBPS.toFloat()..CUSTOM_BITRATE_MAX_MBPS.toFloat(),
                        steps = CUSTOM_BITRATE_MAX_MBPS - CUSTOM_BITRATE_MIN_MBPS - 1,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Text(
                        text = stringResource(R.string.perf_custom_bitrate_hint),
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            SectionCard(
                title = stringResource(R.string.quality_title),
                subtitle = stringResource(R.string.quality_desc),
            ) {
                SelectableSettingRow(
                    title = stringResource(R.string.avc_label),
                    subtitle = stringResource(R.string.codec_compatible_default),
                    selected = settings.preferredCodec == VideoCodec.AVC,
                    onClick = { onSettingsChange(settings.copy(preferredCodec = VideoCodec.AVC)) },
                )
                SelectableSettingRow(
                    title = stringResource(R.string.hevc_label),
                    subtitle = if (hevcSupported) stringResource(R.string.codec_hw_available) else stringResource(R.string.codec_hw_na),
                    selected = settings.preferredCodec == VideoCodec.HEVC,
                    enabled = hevcSupported,
                    onClick = { onSettingsChange(settings.copy(preferredCodec = VideoCodec.HEVC)) },
                )
            }

            SectionCard(
                title = stringResource(R.string.audio_title),
                subtitle = stringResource(R.string.audio_subtitle),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = if (settings.audioEnabled) stringResource(R.string.audio_on) else stringResource(R.string.audio_off),
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Switch(
                        checked = settings.audioEnabled,
                        onCheckedChange = { onSettingsChange(settings.copy(audioEnabled = it)) },
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = stringResource(R.string.audio_off_desc),
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            SectionCard(
                title = stringResource(R.string.privacy_title),
                subtitle = stringResource(R.string.privacy_subtitle),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = if (settings.privacyModeEnabled) stringResource(R.string.privacy_hiding) else stringResource(R.string.privacy_safe),
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Switch(
                        checked = settings.privacyModeEnabled,
                        onCheckedChange = { onSettingsChange(settings.copy(privacyModeEnabled = it)) },
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = stringResource(R.string.privacy_body),
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = stringResource(R.string.privacy_note),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(modifier = Modifier.height(4.dp))
                PrivacyModeNotice(stringResource(R.string.privacy_notice_1))
                PrivacyModeNotice(stringResource(R.string.privacy_notice_2))
                PrivacyModeNotice(stringResource(R.string.privacy_notice_3))
                PrivacyModeNotice(stringResource(R.string.privacy_notice_4))
                PrivacyModeNotice(stringResource(R.string.privacy_notice_5))
                // 같은 가상 화면 기능의 확장: 가상 화면 크기를 이 폰 화면에 맞춘다(가리기와 따로 켤 수 있다).
                Spacer(modifier = Modifier.height(16.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = stringResource(R.string.fit_display_title),
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f),
                    )
                    Switch(
                        checked = settings.fitDisplayEnabled,
                        onCheckedChange = { onSettingsChange(settings.copy(fitDisplayEnabled = it)) },
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = stringResource(R.string.fit_display_body),
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            SectionCard(
                title = stringResource(R.string.lock_title),
                subtitle = stringResource(R.string.lock_subtitle),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = if (settings.lockHostOnDisconnect) stringResource(R.string.lock_on) else stringResource(R.string.lock_off),
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Switch(
                        checked = settings.lockHostOnDisconnect,
                        onCheckedChange = { onSettingsChange(settings.copy(lockHostOnDisconnect = it)) },
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = stringResource(R.string.lock_body),
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            SectionCard(
                title = stringResource(R.string.screen_off_title),
                subtitle = stringResource(R.string.screen_off_subtitle),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = if (settings.turnOffDisplayOnDisconnect) stringResource(R.string.screen_off_on) else stringResource(R.string.screen_off_keep),
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Switch(
                        checked = settings.turnOffDisplayOnDisconnect,
                        onCheckedChange = { onSettingsChange(settings.copy(turnOffDisplayOnDisconnect = it)) },
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = stringResource(R.string.screen_off_body),
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            SectionCard(
                title = stringResource(R.string.monitor_title),
                subtitle = stringResource(R.string.monitor_subtitle),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = if (settings.rememberLastMonitor) stringResource(R.string.monitor_last) else stringResource(R.string.monitor_first),
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Switch(
                        checked = settings.rememberLastMonitor,
                        onCheckedChange = { onSettingsChange(settings.copy(rememberLastMonitor = it)) },
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = stringResource(R.string.monitor_body),
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            SectionCard(
                title = stringResource(R.string.overlay_title),
                subtitle = stringResource(R.string.overlay_subtitle),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = if (settings.latencyOverlayEnabled) stringResource(R.string.overlay_enabled) else stringResource(R.string.overlay_hidden),
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Switch(
                        checked = settings.latencyOverlayEnabled,
                        onCheckedChange = { onSettingsChange(settings.copy(latencyOverlayEnabled = it)) },
                    )
                }
                
                if (settings.latencyOverlayEnabled) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = stringResource(R.string.overlay_display_items),
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    ALL_PERFORMANCE_ITEMS.forEach { item ->
                        val checked = item.key in settings.performanceOverlayItems
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = item.label,
                                    fontSize = 14.sp,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Text(
                                    text = item.description,
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Switch(
                                checked = checked,
                                onCheckedChange = { enabled ->
                                    val newItems = if (enabled) {
                                        settings.performanceOverlayItems + item.key
                                    } else {
                                        settings.performanceOverlayItems - item.key
                                    }
                                    onSettingsChange(settings.copy(performanceOverlayItems = newItems))
                                },
                            )
                        }
                    }
                }
            }

            SectionCard(
                title = stringResource(R.string.screen_toolbar_title),
                subtitle = stringResource(R.string.screen_toolbar_subtitle),
            ) {
                ToolbarLayoutEditor(
                    catalog = ScreenToolbarCatalog.All,
                    customKeys = settings.screenToolbarCustomKeys,
                    rows = settings.screenToolbarRows,
                    onLayoutChange = { keys, rows ->
                        onSettingsChange(settings.copy(screenToolbarCustomKeys = keys, screenToolbarRows = rows))
                    },
                )
            }

            SectionCard(
                title = stringResource(R.string.pointer_title),
                subtitle = stringResource(R.string.pointer_subtitle),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = "${(settings.pointerSize * 100).toInt()}%",
                        fontSize = 14.sp,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Slider(
                        value = settings.pointerSize,
                        onValueChange = { onSettingsChange(settings.copy(pointerSize = it.coerceIn(0.5f, 2f))) },
                        valueRange = 0.5f..2f,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

/** 설정 › 워크스페이스 › 터미널 하단 키 바. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TerminalToolbarSettingsScreen(
    settings: AppSettings,
    onSettingsChange: (AppSettings) -> Unit,
    onBack: () -> Unit,
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.terminal_toolbar_title), fontWeight = FontWeight.SemiBold) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Default.ArrowBack, contentDescription = "Back")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface)
            )
        },
        containerColor = MaterialTheme.colorScheme.background,
    ) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(SettingsPagePadding),
        ) {
            SectionCard(
                title = stringResource(R.string.terminal_toolbar_title),
                subtitle = stringResource(R.string.terminal_toolbar_subtitle),
            ) {
                ToolbarLayoutEditor(
                    catalog = TerminalToolbarCatalog,
                    customKeys = settings.terminalToolbarCustomKeys,
                    rows = settings.terminalToolbarRows,
                    onLayoutChange = { keys, rows ->
                        onSettingsChange(settings.copy(terminalToolbarCustomKeys = keys, terminalToolbarRows = rows))
                    },
                )
            }
        }
    }
}

private const val SUPPORT_EMAIL = BeamLinkLinks.SUPPORT_EMAIL

/** Around the cards of the settings and the pages opened from them. */
private val SettingsPagePadding = PaddingValues(horizontal = 8.dp, vertical = 12.dp)
private val SettingsCardGap = 10.dp

/** A tappable settings row: title, supporting line, and a chevron. */
@Composable
private fun SettingsActionRow(
    label: String,
    description: String,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(label, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.onSurface)
            Text(
                text = description,
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Text("›", fontSize = 20.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DiagnosticsScreen(
    client: MsQuicClient?,
    settings: AppSettings,
    hevcSupported: Boolean,
    onBack: () -> Unit,
) {
    var snapshot by remember(client) { mutableStateOf(client?.diagnosticsSnapshot()) }

    LaunchedEffect(client) {
        while (true) {
            snapshot = client?.diagnosticsSnapshot()
            delay(1_000)
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.diagnostics), fontWeight = FontWeight.SemiBold) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Default.ArrowBack, contentDescription = "Back")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface)
            )
        },
        containerColor = MaterialTheme.colorScheme.background,
    ) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(SettingsPagePadding),
            verticalArrangement = Arrangement.spacedBy(SettingsCardGap),
        ) {
            DiagnosticsHeader(snapshot)
            SectionCard(title = stringResource(R.string.diag_connection_stats), subtitle = stringResource(R.string.diag_updated)) {
                StatRow("State", snapshot?.state ?: "DISCONNECTED")
                StatRow("Endpoint", snapshot?.let { "${it.host ?: "-"}:${it.port ?: "-"}" } ?: "-")
                StatRow("Video datagrams", snapshot?.receivedVideoDatagrams?.toString() ?: "0")
                StatRow("Assembled frames", snapshot?.assembledVideoFrames?.toString() ?: "0")
                StatRow("Dropped frames", snapshot?.droppedVideoFrames?.toString() ?: "0")
                StatRow("Last frame", snapshot?.lastVideoFrameId?.toString() ?: "-")
            }

            SectionCard(title = stringResource(R.string.diag_decoder), subtitle = stringResource(R.string.diag_active_target)) {
                StatRow("Mode", settings.performanceLabel)
                StatRow("Profile", settings.decoderProfile.label)
                StatRow("HEVC support", if (hevcSupported) "available" else "unavailable")
            }

            SectionCard(title = stringResource(R.string.diag_error), subtitle = stringResource(R.string.diag_error_codes)) {
                StatRow("Code", snapshot?.lastErrorCode ?: "-")
                StatRow("Message", snapshot?.lastErrorMessage ?: "-")
            }
        }
    }
}

/** A per-library row inside the Open Source Licenses screen.
 * Tapping a row opens the license text for that library in an external browser. */
@Composable
private fun OssLibraryRow(name: String, license: String, licenseUrl: String) {
    val context = LocalContext.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable {
                runCatching {
                    context.startActivity(
                        Intent(Intent.ACTION_VIEW, Uri.parse(licenseUrl))
                    )
                }
            }
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(name, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.onSurface)
        }
        Text(
            text = license,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text("›", fontSize = 20.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** 오픈소스 라이선스 화면: BeamLink가 사용하는 라이브러리별 고지를 보여준다.
 * 각 라이브러리 이름과 라이선스 유형을 목록으로 표시하고, 행을 탭하면 해당
 * 라이선스 전문을 외부 브라우저에서 연다. 상세 텍스트는 THIRD_PARTY_NOTICES.md 및
 * 별도 배포문서를 참고한다. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OpenSourceLicensesScreen(onBack: () -> Unit) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.open_source_title), fontWeight = FontWeight.SemiBold) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Default.ArrowBack, contentDescription = "Back")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface)
            )
        },
        containerColor = MaterialTheme.colorScheme.background,
    ) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(SettingsPagePadding),
            verticalArrangement = Arrangement.spacedBy(SettingsCardGap),
        ) {
            SectionCard(
                title = stringResource(R.string.open_source_title),
                subtitle = stringResource(R.string.open_source_subtitle),
            ) {
                OssLibraryRow(
                    name = stringResource(R.string.license_androidx),
                    license = stringResource(R.string.license_apache2),
                    licenseUrl = stringResource(R.string.license_url_apache2),
                )
                OssLibraryRow(
                    name = stringResource(R.string.license_gson),
                    license = stringResource(R.string.license_apache2),
                    licenseUrl = stringResource(R.string.license_url_apache2),
                )
                OssLibraryRow(
                    name = stringResource(R.string.license_zxing),
                    license = stringResource(R.string.license_apache2),
                    licenseUrl = stringResource(R.string.license_url_apache2),
                )
                OssLibraryRow(
                    name = stringResource(R.string.license_terminal),
                    license = stringResource(R.string.license_apache2),
                    licenseUrl = stringResource(R.string.license_url_apache2),
                )
                OssLibraryRow(
                    name = stringResource(R.string.license_msquic),
                    license = stringResource(R.string.license_mit),
                    licenseUrl = stringResource(R.string.license_url_mit),
                )
                OssLibraryRow(
                    name = stringResource(R.string.license_d2coding),
                    license = stringResource(R.string.license_ofl),
                    licenseUrl = stringResource(R.string.license_url_ofl),
                )
            }
        }
    }
}

@Composable
fun OnboardingScreen(onFinish: () -> Unit) {
    val context = LocalContext.current
    // BeamLink는 Mac 호스트 + Android 클라이언트로 이뤄진 2-기기 제품.
    // 첫 화면부터 "Mac 설치 → QR 스캔" 순서로 안내해, 호스트 없이 재시작하는
    // 사용자가 QR을 찾지 못하고 이탈하는 것을 막는다.
    val pages = remember {
        listOf(
            OnboardingPage(
                icon = Icons.Default.Monitor,
                titleRes = R.string.onboarding_install_title,
                bodyRes = R.string.onboarding_install_body,
                primaryRes = R.string.onboarding_download,
                secondaryRes = R.string.onboarding_already,
                action = ActionType.OPEN_DOWNLOAD,
            ),
            OnboardingPage(
                icon = Icons.Default.QrCodeScanner,
                titleRes = R.string.onboarding_qr_title,
                bodyRes = R.string.onboarding_qr_body,
                primaryRes = R.string.onboarding_scan_qr,
                secondaryRes = null,
                action = ActionType.NEXT,
            ),
        )
    }
    // 스와이프 가능한 페이저. 버튼 전환과 스와이프가 같은 상태를 공유한다.
    val pagerState = rememberPagerState(pageCount = { pages.size })
    val scope = rememberCoroutineScope()
    val currentPage = pagerState.currentPage

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        HorizontalPager(
            state = pagerState,
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
        ) { index ->
            val page = pages[index]
            Column(
                modifier = Modifier.fillMaxSize(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Icon(
                    imageVector = page.icon,
                    contentDescription = null,
                    modifier = Modifier
                        .size(88.dp)
                        .background(MaterialTheme.colorScheme.primaryContainer, CircleShape)
                        .padding(20.dp),
                    tint = MaterialTheme.colorScheme.primary,
                )
                Spacer(Modifier.height(28.dp))
                Text(
                    text = stringResource(page.titleRes),
                    fontSize = 28.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                Spacer(Modifier.height(12.dp))
                Text(
                    // 문장 단위 개행은 strings.xml의 \n으로 넣는다 —
                    // 문자열이 언어별 리소스니 개행도 리소스가 소유한다.
                    text = stringResource(page.bodyRes),
                    textAlign = TextAlign.Center,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    lineHeight = 22.sp,
                )
            }
        }
        // 인디케이터: 높이는 전부 동일(8dp). 활성만 primary 색에 폭이 늘어나는
        // 필 형태로 구분한다 — 크기가 다른 원 두 개는 오타처럼 보였다(리포트).
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            pages.indices.forEach { index ->
                val active = currentPage == index
                val width by animateDpAsState(if (active) 24.dp else 8.dp, label = "onboardingDot")
                Box(
                    modifier = Modifier
                        .width(width)
                        .height(8.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(
                            if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                        )
                )
            }
        }
        Spacer(Modifier.height(36.dp))
        // 페이지마다 버튼 개수가 달라(0페이지만 보조 버튼) 페이징 때마다 하단
        // 높이가 튀었다. 버튼 영역 높이를 고정하고, 보조 버튼 슬롯은 없는
        // 페이지에서도 자리를 비워 둔다 — 남는 세로 공간은 전부 페이저가 가져
        // 간다(페이지 콘텐츠는 수직·수평 중앙 정렬).
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Button(
                onClick = {
                    when (pages[currentPage].action) {
                        ActionType.OPEN_DOWNLOAD -> openMacDownload(context)
                        ActionType.NEXT -> if (currentPage == pages.lastIndex) {
                            onFinish()
                        } else {
                            scope.launch { pagerState.animateScrollToPage(currentPage + 1) }
                        }
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp),
                shape = RoundedCornerShape(16.dp),
            ) {
                Text(
                    stringResource(pages[currentPage].primaryRes),
                    fontWeight = FontWeight.SemiBold,
                )
            }
            Spacer(Modifier.height(12.dp))
            Box(modifier = Modifier.fillMaxWidth().height(40.dp)) {
                pages[currentPage].secondaryRes?.let { res ->
                    OutlinedButton(
                        onClick = onFinish,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(stringResource(res))
                    }
                }
            }
        }
    }
}

private enum class ActionType { OPEN_DOWNLOAD, NEXT }

private fun applyLanguage(
    context: Context,
    language: AppLanguage,
    current: AppSettings,
    onSettingsChange: (AppSettings) -> Unit,
) {
    onSettingsChange(current.copy(language = language))
    val locales = language.localeTag?.let { LocaleListCompat.forLanguageTags(it) }
        ?: LocaleListCompat.getEmptyLocaleList()
    AppCompatDelegate.setApplicationLocales(locales)
}

private fun openMacDownload(context: android.content.Context) {
    runCatching {
        context.startActivity(
            Intent(Intent.ACTION_VIEW, Uri.parse(BeamLinkLinks.MAC_DOWNLOAD))
        )
    }
}

@Composable
private fun DiagnosticsHeader(snapshot: TransportDiagnosticsSnapshot?) {
    val connected = snapshot?.state == "CONNECTED"
    Card(
        colors = CardDefaults.cardColors(
            containerColor = if (connected) Color(0xFF10B981).copy(alpha = 0.12f) else MaterialTheme.colorScheme.surface,
        ),
        shape = RoundedCornerShape(16.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(
                imageVector = if (connected) Icons.Default.CheckCircle else Icons.Default.Error,
                contentDescription = null,
                tint = if (connected) Color(0xFF10B981) else MaterialTheme.colorScheme.error,
            )
            Column {
                Text(if (connected) "Connected" else "No active connection", fontWeight = FontWeight.SemiBold)
                Text(
                    "Last update: ${snapshot?.updatedAtMs ?: System.currentTimeMillis()}",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** One bulleted caveat in the privacy mode card. */
@Composable
private fun PrivacyModeNotice(text: String) {
    Row(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = "•",
            fontSize = 12.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(modifier = Modifier.size(6.dp))
        Text(
            text = text,
            fontSize = 12.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/**
 * 하단 툴바 레이아웃 편집기(WON-221).
 *
 * 변경 전 정책 - 캡 on/off Switch 목록(`ToolbarCapsuleToggles`)이 순서는 카탈로그
 *   page 순으로만 보여줬다.
 * 변경 후 정책 - 행(최대 5)별 캡을 나열하고, 캡 탭 → 편집 다이얼로그(행 드롭다운,
 *   ◀▶ 좌우 이동, 삭제 — 삭제는 커스텀 키만)를 열고, "키 추가" 다이얼로그로
 *   한 글자 + 수식(⇧⌥⌃⌘) + 행을 골라 커스텀 키를 등록한다. 기본 캡은 항상
 *   남는다(삭제·제외 불가) — 누락분은 병합이 카탈로그 page 행에 되살린다.
 * 이유 - "on/off만 있는 설정을 진짜 커스텀으로"가 이슈 요구. 저장값은 id 순서
 *   배열이라 언어와 무관하고, 기존 on/off 저장값은 새 규칙(전부 상시 표시)에
 *   따라 무시된다.
 * 영향 범위 - 설정 화면의 두 툴바 섹션과 `AppSettings`의 툴바 저장값 4종.
 *   실제 표시·전송은 화면연결 `ControlBar`, 터미널 `LiquidToolbar`가 읽는다.
 */
@Composable
private fun ToolbarLayoutEditor(
    catalog: List<ToolbarCapsule>,
    customKeys: List<CustomToolbarKey>,
    rows: List<List<String>>?,
    onLayoutChange: (List<CustomToolbarKey>, List<List<String>>?) -> Unit,
) {
    val customIds = customKeys.mapTo(mutableSetOf()) { it.id }
    val grid = remember(catalog, customKeys, rows) { toolbarEditorGrid(catalog, customIds, rows) }
    var editingId by remember { mutableStateOf<String?>(null) }
    var showAddDialog by remember { mutableStateOf(false) }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        grid.forEachIndexed { rowIndex, ids ->
            Column {
                Text(
                    text = stringResource(R.string.toolbar_row_n, rowIndex + 1),
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (ids.isEmpty()) {
                    Text(
                        text = stringResource(R.string.toolbar_empty_row),
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                    )
                } else {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(ids.size) { index ->
                            val id = ids[index]
                            ToolbarKeyChip(
                                label = toolbarKeyLabel(catalog, customKeys, id),
                                onClick = { editingId = id },
                            )
                        }
                    }
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { showAddDialog = true }) {
                Text(stringResource(R.string.toolbar_add_key))
            }
            OutlinedButton(onClick = { onLayoutChange(emptyList(), null) }) {
                Text(stringResource(R.string.toolbar_reset))
            }
        }
    }

    editingId?.takeIf { id -> grid.any { id in it } }?.let { id ->
        val rowIndex = grid.indexOfFirst { id in it }
        ToolbarKeyEditDialog(
            label = toolbarKeyLabel(catalog, customKeys, id),
            isCustom = id in customIds,
            rowIndex = rowIndex,
            columnIndex = grid[rowIndex].indexOf(id),
            rowSize = grid[rowIndex].size,
            onMove = { targetRow, targetIndex ->
                onLayoutChange(customKeys, toolbarRowsMoving(grid, id, targetRow, targetIndex))
            },
            onDelete = if (id in customIds) {
                {
                    onLayoutChange(
                        customKeys.filterNot { it.id == id },
                        toolbarRowsRemoving(grid, id),
                    )
                }
            } else {
                null
            },
            onDismiss = { editingId = null },
        )
    }

    if (showAddDialog) {
        ToolbarAddKeyDialog(
            onAdd = { key, row ->
                onLayoutChange(customKeys + key, toolbarRowsAdding(grid, key.id, row))
            },
            onDismiss = { showAddDialog = false },
        )
    }
}

/** 편집기 칩·다이얼로그가 쓰는 캡 표시 라벨. 커스텀은 수식 기호+문자, 기본은 카탈로그 라벨. */
@Composable
private fun toolbarKeyLabel(
    catalog: List<ToolbarCapsule>,
    customKeys: List<CustomToolbarKey>,
    id: String,
): String {
    val custom = customKeys.firstOrNull { it.id == id }
    if (custom != null) return customKeyLabel(custom)
    return catalog.firstOrNull { it.id == id }?.liquidLabel().orEmpty()
}

/** 행 안의 캡 하나. 탭하면 편집 다이얼로그가 열린다. */
@Composable
private fun ToolbarKeyChip(label: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 7.dp),
    ) {
        Text(
            text = label,
            fontSize = 13.sp,
            maxLines = 1,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

/** 행 선택 드롭다운. 추가·편집 다이얼로그가 공유한다. */
@Composable
private fun ToolbarRowSelector(
    selectedRow: Int,
    onSelect: (Int) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    Column {
        Text(
            text = stringResource(R.string.toolbar_row_label),
            fontSize = 13.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Box {
            OutlinedButton(onClick = { expanded = true }) {
                Text(stringResource(R.string.toolbar_row_n, selectedRow + 1))
            }
            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                repeat(MAX_TOOLBAR_ROWS) { row ->
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.toolbar_row_n, row + 1)) },
                        onClick = {
                            expanded = false
                            onSelect(row)
                        },
                    )
                }
            }
        }
    }
}

/** 캡 편집 다이얼로그: 행 이동, 행 내 좌우 이동, 삭제(커스텀 키만). */
@Composable
private fun ToolbarKeyEditDialog(
    label: String,
    isCustom: Boolean,
    rowIndex: Int,
    columnIndex: Int,
    rowSize: Int,
    onMove: (targetRow: Int, targetIndex: Int) -> Unit,
    onDelete: (() -> Unit)?,
    onDismiss: () -> Unit,
) {
    var selectedRow by remember(rowIndex) { mutableStateOf(rowIndex) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.toolbar_edit_key)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = label,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                ToolbarRowSelector(
                    selectedRow = selectedRow,
                    onSelect = { row ->
                        selectedRow = row
                        onMove(row, -1)
                    },
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        enabled = selectedRow == rowIndex && columnIndex > 0,
                        onClick = { onMove(selectedRow, columnIndex - 1) },
                    ) { Text("◀") }
                    OutlinedButton(
                        enabled = selectedRow == rowIndex && columnIndex < rowSize - 1,
                        onClick = { onMove(selectedRow, columnIndex + 1) },
                    ) { Text("▶") }
                }
                if (isCustom) {
                    OutlinedButton(onClick = {
                        onDelete?.invoke()
                        onDismiss()
                    }) { Text(stringResource(R.string.toolbar_delete_key)) }
                } else {
                    Text(
                        text = stringResource(R.string.toolbar_locked),
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.toolbar_done)) }
        },
    )
}

/**
 * "키 추가" 다이얼로그(WON-221 + 후속): 문자/특수키 두 모드.
 * - 문자: 한 글자 입력 + 수식(⇧⌥⌃⌘) + 행
 * - 특수키: 일반 특수키(ESC·⏎·⌫·⌦·방향·HOME·END·PgUp/PgDn·F1–F12) 단독/조합 선택
 * 확인은 모드에 맞는 키가 골라졌을 때만 켜진다.
 */
private enum class ToolbarAddMode { CHAR, SPECIAL }

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ToolbarAddKeyDialog(
    onAdd: (key: CustomToolbarKey, row: Int) -> Unit,
    onDismiss: () -> Unit,
) {
    var mode by remember { mutableStateOf(ToolbarAddMode.CHAR) }
    var text by remember { mutableStateOf("") }
    var special by remember { mutableStateOf<SpecialKey?>(null) }
    var mods by remember { mutableStateOf(0) }
    var row by remember { mutableStateOf(0) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.toolbar_add_key)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(
                        selected = mode == ToolbarAddMode.CHAR,
                        onClick = { mode = ToolbarAddMode.CHAR },
                        label = { Text(stringResource(R.string.toolbar_add_mode_char)) },
                    )
                    FilterChip(
                        selected = mode == ToolbarAddMode.SPECIAL,
                        onClick = { mode = ToolbarAddMode.SPECIAL },
                        label = { Text(stringResource(R.string.toolbar_add_mode_special)) },
                    )
                }
                when (mode) {
                    ToolbarAddMode.CHAR -> {
                        OutlinedTextField(
                            value = text,
                            onValueChange = { value ->
                                // 서러게이트 펌(이모지 1자)까지 허용해 코드포인트 1개로 자른다.
                                text = value.take(2)
                            },
                            label = { Text(stringResource(R.string.toolbar_key_char_label)) },
                            placeholder = { Text(stringResource(R.string.toolbar_key_char_hint)) },
                            singleLine = true,
                        )
                    }
                    ToolbarAddMode.SPECIAL -> {
                        // 칩 28개가 흐르는 피커. 다이얼로그 안에서만 스크롤한다.
                        FlowRow(
                            modifier = Modifier
                                .heightIn(max = 190.dp)
                                .verticalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            SpecialKey.PickerOrder.forEach { candidate ->
                                FilterChip(
                                    selected = special == candidate,
                                    onClick = { special = if (special == candidate) null else candidate },
                                    label = { Text(candidate.label, fontSize = 12.sp) },
                                )
                            }
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ToolbarModifierChip("⇧", CustomToolbarKey.SHIFT, mods) { mods = it }
                    ToolbarModifierChip("⌥", CustomToolbarKey.ALT, mods) { mods = it }
                    ToolbarModifierChip("⌃", CustomToolbarKey.CTRL, mods) { mods = it }
                    ToolbarModifierChip("⌘", CustomToolbarKey.META, mods) { mods = it }
                }
                ToolbarRowSelector(selectedRow = row, onSelect = { row = it })
                Text(
                    text = stringResource(R.string.toolbar_combo_note),
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            val newKey = when (mode) {
                ToolbarAddMode.CHAR ->
                    text.firstOrNull()?.toString()?.takeIf { it.isNotBlank() }?.let { char ->
                        CustomToolbarKey.ofChar(
                            id = CustomToolbarKey.idOf(UUID.randomUUID().toString()),
                            char = char,
                            modifiers = mods,
                        )
                    }
                ToolbarAddMode.SPECIAL ->
                    special?.let {
                        CustomToolbarKey.ofSpecial(
                            id = CustomToolbarKey.idOf(UUID.randomUUID().toString()),
                            special = it,
                            modifiers = mods,
                        )
                    }
            }
            TextButton(
                enabled = newKey != null,
                onClick = {
                    onAdd(newKey!!, row)
                    onDismiss()
                },
            ) { Text(stringResource(R.string.toolbar_add_confirm)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.toolbar_cancel)) }
        },
    )
}

/** 수식 토글 칩 하나. 같은 수식은 중복되지 않는 비트라 다중 선택이 가능하다. */
@Composable
private fun ToolbarModifierChip(
    symbol: String,
    bit: Int,
    mods: Int,
    onModsChange: (Int) -> Unit,
) {
    val selected = mods and bit != 0
    FilterChip(
        selected = selected,
        onClick = { onModsChange(if (selected) mods and bit.inv() else mods or bit) },
        label = { Text(symbol, fontSize = 15.sp) },
    )
}

@Composable
private fun SectionCard(title: String, subtitle: String, content: @Composable ColumnScope.() -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column {
                Text(title, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Text(subtitle, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            content()
        }
    }
}

@Composable
private fun SelectableSettingRow(
    title: String,
    subtitle: String,
    selected: Boolean,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val borderColor = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
    val alpha = if (enabled) 1f else 0.45f
    Card(
        onClick = { if (enabled) onClick() },
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, borderColor, RoundedCornerShape(14.dp)),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f) else MaterialTheme.colorScheme.surface,
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(title, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface.copy(alpha = alpha))
                Text(subtitle, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = alpha))
            }
            if (selected) {
                Icon(Icons.Default.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            }
        }
    }
}

@Composable
private fun StatRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top,
    ) {
        Text(label, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
            value,
            modifier = Modifier.weight(1f),
            textAlign = TextAlign.End,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

private data class OnboardingPage(
    val icon: ImageVector,
    @StringRes val titleRes: Int,
    @StringRes val bodyRes: Int,
    @StringRes val primaryRes: Int,
    @StringRes val secondaryRes: Int?,
    val action: ActionType,
)
