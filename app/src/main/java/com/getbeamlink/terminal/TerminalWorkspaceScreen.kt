@file:OptIn(ExperimentalMaterial3Api::class)

package com.getbeamlink.terminal

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.shape.CircleShape

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.clickable
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.Settings
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.AccountTree
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Source
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.KeyboardHide
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Search
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.LocalTextStyle
import androidx.compose.ui.platform.LocalContext
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver

import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.ui.unit.sp
import com.getbeamlink.protocol.FileEntry
import com.getbeamlink.BeamLinkAppBarTitle
import com.getbeamlink.ui.CustomToolbarKey
import com.getbeamlink.ui.LiquidItem
import com.getbeamlink.ui.SectionFold
import com.getbeamlink.ui.SpecialKey
import com.getbeamlink.ui.liquidJogDirection
import com.getbeamlink.ui.LiquidJogDirection
import com.getbeamlink.ui.LiquidJogPad
import com.getbeamlink.ui.LiquidSlot
import com.getbeamlink.ui.LiquidTerminalPalette
import com.getbeamlink.ui.LiquidToolbar
import com.getbeamlink.ui.ToolbarCapsule
import com.getbeamlink.ui.customKeyLabel
import com.getbeamlink.ui.toolbarLayoutRows
import androidx.compose.ui.viewinterop.AndroidView
import com.getbeamlink.performJogVibration
import com.getbeamlink.SharedFileDownloadCoordinator
import com.getbeamlink.NavigationTransitions
import android.graphics.Typeface
import android.widget.Toast
import androidx.core.content.res.ResourcesCompat
import com.getbeamlink.R
import com.termux.view.TerminalView
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.launch
import org.json.JSONObject

/**
 * Terminal Workspace UI (guide §23–§32).
 *
 * Phone rule: one terminal per screen, no pane grids. Hub sorts agent-first
 * (blocked > working > idle); the session screen is the native TerminalView
 * renderer plus the extra-keys bar (with an analog jog pad for the arrows).
 *
 * Input model (replaces the prompt composer): text always
 * goes to the PTY through the TerminalView's own InputConnection, and the
 * soft keyboard is raised by tapping the terminal. The composer existed to
 * make Korean IME entry safe, but it split input into two paths and cost a
 * row of screen; the IME path is now the only one.
 */

/** Arrow repeat period while the jog knob is held off-centre. The screen
 * session's jogger uses 150 ms; 160 ms is calmer under a thumb that is
 * already moving. */
private const val JOG_REPEAT_MS = 160L
/** How long an empty, not-yet-restored list may stay before a tapped session counts as ended. */
private const val SESSION_RESTORE_GRACE_MS = 8_000L

/** Knob size / dead zone as a ratio of the pad, so the physics scale with the
 * size the layout gives the pad. Below the dead zone nothing is sent, which is
 * what stops a resting thumb from scrolling through history. */
internal const val JOG_KNOB_RATIO = 0.34f
internal const val JOG_DEAD_ZONE_RATIO = 0.45f

private val StatusBlockedColor = Color(0xFFE5534B)
private val StatusWorkingColor = Color(0xFF4DA3FF)
private val StatusIdleColor = Color(0xFF7A8794)

/** 워크스페이스 목록의 한 섹션이 되는 Mac. */
class WorkspaceMac(
    /** Certificate fingerprint; null only when it is not known before the connection attaches. */
    val fingerprint: String?,
    val name: String,
    /** Null while there is no connection to this Mac to ask (not registered to the end). */
    val repository: TerminalRepository?,
    /** False for a Mac that cannot be reached: its last list may be long out of date. */
    val showsSessions: Boolean = true,
    /** 섹션 제목: 이름, 연결 상태, 화면 연결·재연결 단추(ConnectionStrip). */
    val strip: @Composable (SectionFold?) -> Unit = {},
)

/** 기기 변경에서 고른 Mac 의 섹션으로 가 달라는 요청. 같은 Mac 을 또 골라도 새 요청이다. */
class ShowMacRequest(val fingerprint: String)

/** A [WorkspaceMac] with its state as drawn now. */
private class MacHub(val mac: WorkspaceMac, val state: TerminalRepository.HubState) {
    /** Session ids are per Mac: everything kept about a session goes with this. */
    val key: String = (mac.fingerprint ?: state.hostFingerprint).orEmpty().uppercase()

    /** Only for a hub with sessions on screen: those came from it. */
    val repository: TerminalRepository get() = checkNotNull(mac.repository)
}

/** One session and the Mac it runs on. */
private class MacSession(val hub: MacHub, val info: TerminalInfo)

@Composable
private fun collectHubs(macs: List<WorkspaceMac>): List<MacHub> = macs.map { mac ->
    key(mac.fingerprint, mac.repository) {
        MacHub(mac, mac.repository?.state?.collectAsState()?.value ?: remember { TerminalRepository.HubState() })
    }
}.distinctBy { it.key }

/*
 * 머신별 섹션
 *
 * 변경 전 정책 - 목록은 지금 연결한 Mac 한 대의 것이었다. 연결 줄은 상단 막대 밑에 고정돼 있었고, 다른 Mac 의 터미널을
 *   보거나 열려면 기기 변경으로 연결을 바꿔야 했다.
 * 변경 후 정책 - 등록한 Mac 마다 섹션 하나를 기기 목록 순서로 이어 놓는다. 섹션 제목이 그 Mac 의 연결 줄이고, 그 섹션을
 *   내려 보는 동안 위에 붙어 있다. 다른 Mac 의 터미널은 주 연결을 바꾸지 않고 그 Mac 의 보조 연결로 연다([MacLinks]).
 *   이어하기와 입력 필요는 모든 Mac 에서 모아 맨 위에 둔다. 상단 + 는 기기 변경에서 고르거나 마지막에 터미널을 연
 *   Mac 에 만든다. 닿지 않는 Mac 은 제목만 보인다. 제목 왼쪽 단추로 섹션을 접으면 제목만 남고, 프로젝트 접기와 함께
 *   폰에 저장한다. 접은 Mac 도 이어하기와 입력 필요에는 나오고, 기기 변경에서 고르면 펼쳐진다.
 * 변경 이유 - 여러 Mac 의 터미널을 한 화면에서 스크롤로 확인한다.
 * 영향 범위 - 워크스페이스 목록과, 세션 화면이 쓰는 저장소. 프로젝트 카드와 세션 줄의 모양과 동작은 그대로다. 등록한
 *   Mac 이 한 대면 섹션도 하나다.
 */
@Composable
fun TerminalWorkspaceScreen(
    /** The main connection's. */
    repository: TerminalRepository,
    downloadCoordinator: SharedFileDownloadCoordinator,
    /** A notification tap to open once this Mac's list is in (SessionOpenRequests). */
    openRequest: SessionOpenRequest? = null,
    /** transport가 실제로 살아있는지. false면 당겨서 새로고침이 재연결을 시도한다(WON-218). */
    isTransportAlive: Boolean = true,
    /** 허브를 당겨서 새로고침했을 때 기기 재연결을 요청하는 callback(WON-218). */
    onReconnectDevice: () -> Unit = {},
    /** 설정에서 추가한 터미널 커스텀 키(WON-221). 기본값은 없음. */
    customKeys: List<CustomToolbarKey> = emptyList(),
    /** 설정에서 고른 터미널 키 바 행 배치. null이면 카탈로그 기본 배치. */
    toolbarRows: List<List<String>>? = null,
    /** 저장된 터미널 글자 크기(sp). 세션 화면 핀치로 바뀐다. */
    fontSizeSp: Int = com.getbeamlink.storage.TERMINAL_FONT_SIZE_DEFAULT_SP,
    onFontSizeChange: (Int) -> Unit = {},
    /** 목록 상단 막대의 기기 단추(기기 변경). */
    onOpenDevices: () -> Unit = {},
    /** 목록 상단 막대의 설정 단추. */
    onOpenSettings: () -> Unit = {},
    /** 섹션이 될 Mac 들. 비어 있으면 [repository] 하나만 보인다. */
    macs: List<WorkspaceMac> = emptyList(),
    /** 이 Mac 의 섹션으로 간다. 갔으면 [onMacShown]. */
    showMac: ShowMacRequest? = null,
    onMacShown: () -> Unit = {},
    /** 주 연결이 아닌 Mac 에 지금 다시 연결해 본다. */
    onReconnectMac: (fingerprint: String) -> Unit = {},
    /** 목록이 보일 때의 시스템 뒤로 가기. 세션 화면의 뒤로 가기는 목록으로 온다. */
    onBack: () -> Unit,
) {
    val hubs = collectHubs(macs.ifEmpty { listOf(WorkspaceMac(null, "", repository)) })
    val main = hubs.firstOrNull { it.mac.repository === repository } ?: hubs.first()
    /*
     * 변경 전 정책 - 열려 있던 세션 id를 일반 remember로만 들고 있어, 백그라운드에서 앱
     *   프로세스가 정리된 뒤 복원되면 세션 화면 대신 허브로 돌아갔다.
     * 변경 후 정책 - rememberSaveable로 저장해 복원 시 같은 세션 화면을 다시 연다. 화면은
     *   transport가 붙는 즉시 attach하고 새 스냅샷을 받는다.
     * 변경 이유 - 터미널 워크스페이스로 바로 돌아왔을 때 그 화면이 자동으로 새로고침돼야 한다.
     * 영향 범위 - 워크스페이스 화면의 선택 세션 복원만. 목록에 없는 id면 허브가 보인다.
     */
    var selectedId by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<String?>(null) }
    /** The Mac (MacHub.key) [selectedId] is on. */
    var selectedMac by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<String?>(null) }
    /** Chosen in the device switcher, or the one a session was last opened on: the + of the top bar is for it. */
    var currentMac by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<String?>(null) }
    val openSession: (MacHub, String) -> Unit = { hub, id ->
        selectedMac = hub.key
        currentMac = hub.key
        selectedId = id
    }
    // The same id on another Mac is another session: without its Mac nothing is open.
    val selectedHub = if (selectedMac == null) main else hubs.firstOrNull { it.key == selectedMac }
    LaunchedEffect(showMac) {
        val asked = showMac ?: return@LaunchedEffect
        currentMac = asked.fingerprint.uppercase()
        // The list scrolls there once it is on screen.
        selectedId = null
    }
    var showSwitcher by remember { mutableStateOf(false) }
    var closingTab by remember { mutableStateOf<TerminalInfo?>(null) }
    // 허브에서 접어 둔 프로젝트는 폰에만 저장한다(WorkspaceProjects.kt).
    val hubContext = LocalContext.current

    /*
     * 알림 탭으로 세션 열기
     *
     * 변경 전 정책 - 알림의 세션 id를 화면 생성 때 한 번 selectedId 초깃값으로 썼다. 목록에
     *   없으면 아무 안내 없이 허브에 남았고, 그 값이 계속 남아 다시 들어오면 옛 세션이 열렸다.
     * 변경 후 정책 - 알림을 보낸 Mac에 붙고 이번 연결의 목록이 들어오면 그 세션을 연다. 목록에
     *   없으면(런타임 복원이 끝났거나 복원 대기 8초가 지나면) 종료된 세션이라고 알린다. 어느
     *   쪽이든 요청은 한 번 쓰고 비운다.
     * 변경 이유 - 알림을 누르면 해당 세션까지 바로 열려야 한다.
     * 영향 범위 - 알림 탭 처리만. 키보드는 예전처럼 자동으로 올리지 않는다(세션 화면 정책).
     */
    val requestScope = rememberCoroutineScope()
    // One list read per tap and connection: a read that keeps failing must not loop.
    var listReadFor by remember { mutableStateOf<Pair<Long, Long>?>(null) }
    val requestHub = openRequest?.macFingerprint?.let { mac -> hubs.firstOrNull { it.key == mac.uppercase() } } ?: main
    val requestState = requestHub.state
    LaunchedEffect(openRequest, requestState) {
        val request = openRequest ?: return@LaunchedEffect
        when (request.outcome(requestState)) {
            SessionOpenRequest.Outcome.OPEN -> {
                openSession(requestHub, request.terminalId)
                showSwitcher = false
                SessionOpenRequests.finish(request)
            }
            SessionOpenRequest.Outcome.GONE -> {
                SessionOpenRequests.finish(request)
                // An app-start restore of a session that ended meanwhile just stays on the hub.
                if (!request.silent) Toast.makeText(hubContext, R.string.session_open_ended, Toast.LENGTH_LONG).show()
            }
            // Not inside this effect: every hub change restarts it and would cancel the read.
            SessionOpenRequest.Outcome.REFRESH -> {
                val key = request.id to requestState.transportEpoch
                if (!requestState.loading && listReadFor != key) {
                    listReadFor = key
                    requestScope.launch { requestHub.repository.refreshTerminals() }
                }
            }
            SessionOpenRequest.Outcome.SETTLING -> {
                // Restarts whenever the hub changes; fires only if it stays put.
                delay(SESSION_RESTORE_GRACE_MS)
                SessionOpenRequests.finish(request)
                if (!request.silent) Toast.makeText(hubContext, R.string.session_open_ended, Toast.LENGTH_LONG).show()
            }
            SessionOpenRequest.Outcome.WAIT -> Unit
        }
    }

    // Remember where the user is (this Mac + open session, or its hub) so a fresh
    // app start reopens it (LastTerminalStore). Only while attached: a failed
    // reconnect must not overwrite the session it is still trying to restore,
    // and a pending restore/tap must not be replaced by the hub first.
    val savedState = (if (selectedId != null) selectedHub else main)?.state
    LaunchedEffect(selectedId, savedState?.hostFingerprint, savedState?.attached, openRequest) {
        val mac = savedState?.hostFingerprint ?: return@LaunchedEffect
        if (!savedState.attached) return@LaunchedEffect
        if (selectedId == null && openRequest != null) return@LaunchedEffect
        LastTerminalStore.save(hubContext, mac, selectedId)
    }
    var collapsedProjects by remember { mutableStateOf(HubCollapseStore.load(hubContext)) }
    LaunchedEffect(collapsedProjects) { HubCollapseStore.save(hubContext, collapsedProjects) }

    /*
     * 허브 목록 스크롤 위치 유지
     *
     * 변경 전 정책 - LazyColumn이 자체 rememberSaveable 상태(기본 LazyListState)를
     *   썼다. hub→session 전환에서 AnimatedContent가 허브 콘텐츠를 dispose하면서
     *   그 상태가 버려져, 뒤로 돌아오면 목록이 항상 맨 위로 리셋됐다.
     * 변경 후 정책 - LazyListState를 AnimatedContent 밖 상위 스코프에 둬 허브가
     *   화면에서 치워져도 살아 있게 하고, LazyColumn이 그 상태를 쓰게 한다.
     * 변경 이유 - 사용자 요구: 세션을 봤다 뒤로 오면 선택했던 프로젝트 위치로
     *   스크롤이 복원돼야 한다(2026-11-16).
     * 영향 범위 - 허브 목록의 세로 스크롤 위치만. 접기/펼치기·정렬·항목 동작,
     *   세션 화면의 상태는 그대로다.
     */
    val hubListState = rememberLazyListState()

    BackHandler(enabled = selectedId != null) { selectedId = null }
    BackHandler(enabled = selectedId == null) { onBack() }

    val selected = selectedId?.let { id -> selectedHub?.state?.terminals?.firstOrNull { it.id == id } }
    // 모든 Mac 에서 최근에 연 세션(이어하기 카드). 그 Mac 의 목록에 있는 세션을 볼 때만 적는다.
    val macKeys = hubs.map { it.key }.filter { it.isNotEmpty() }
    var recentIds by remember(macKeys) { mutableStateOf(RecentTerminalStore.loadAll(hubContext, macKeys)) }
    LaunchedEffect(selected?.id, selectedHub?.key) {
        val mac = selectedHub?.key?.takeIf { it.isNotEmpty() } ?: return@LaunchedEffect
        RecentTerminalStore.opened(hubContext, mac, selected?.id ?: return@LaunchedEffect)
        recentIds = RecentTerminalStore.loadAll(hubContext, macKeys)
    }
    val selectedState = selectedHub?.state
    val sessionGroup = remember(selectedId, selectedState?.terminals, selectedState?.workspaceMeta) {
        selectedId?.let { id -> selectedState?.let { sessionGroupOf(id, groupByProject(it.terminals, it.workspaceMeta)) } }
    }
    // 허브 ↔ 세션은 워크스페이스 안의 페이지 전환이다. 세션의 TerminalView는
    // 일반 View라 좌우 슬라이드 이동이 안전하다.
    val workspaceView = if (selected != null) "session" else "hub"
    AnimatedContent(
        targetState = workspaceView,
        transitionSpec = {
            // 허브에서 세션으로는 push, 그 역은 pop.
            if (targetState == "session") NavigationTransitions.push() else NavigationTransitions.pop()
        },
        label = "workspace_view_transition",
    ) { view ->
        when (view) {
            "session" -> selected?.let { sel ->
                val onMain = selectedHub === main
                val sessions = selectedHub!!.repository
                // Another connection to this Mac is another repository: start the screen over on it.
                key(sessions) {
                TerminalSessionScreen(
                    repository = sessions,
                    downloadCoordinator = downloadCoordinator,
                    terminal = sel,
                    customKeys = customKeys,
                    toolbarRows = toolbarRows,
                    fontSizeSp = fontSizeSp,
                    onFontSizeChange = onFontSizeChange,
                    onBack = { selectedId = null },
                    onOpenSwitcher = { showSwitcher = true },
                    onReconnectDevice = { if (onMain) onReconnectDevice() else onReconnectMac(selectedHub.key) },
                    tabs = sessionGroup?.terminals.orEmpty(),
                    projectPath = sessionGroup?.projectPath,
                    projectName = sessionGroup?.projectName,
                    onSelectTab = { id -> selectedId = id },
                    onNewTab = {
                        // Same folder as the group (a session outside projects: its own cwd).
                        val cwd = sessionGroup?.folderPath ?: sel.cwd
                        requestScope.launch {
                            runCatching { sessions.createTerminal(cwd, null, null, sel.cols, sel.rows) }
                                .onSuccess { info -> info?.let { selectedId = it.id } }
                                .onFailure { error ->
                                    sessions.markError(
                                        hubContext.getString(R.string.session_tab_open_failed, error.message ?: error.javaClass.simpleName),
                                    )
                                }
                        }
                    },
                    onCloseTab = { info -> closingTab = info },
                )
                }
            }
            else -> {
                TerminalHubScreen(
                    repository = repository,
                    hubs = hubs,
                    main = main,
                    currentMac = currentMac,
                    recents = recentIds.mapNotNull { (mac, id) ->
                        val hub = hubs.firstOrNull { it.key == mac && it.mac.showsSessions }
                        hub?.state?.terminals?.firstOrNull { it.id == id }?.let { MacSession(hub, it) }
                    },
                    showMac = showMac,
                    onMacShown = onMacShown,
                    hubListState = hubListState,
                    collapsedProjects = collapsedProjects,
                    onToggleProject = { mac, path ->
                        val own = collapseKey(mac, path)
                        collapsedProjects = if (isCollapsed(collapsedProjects, mac, path)) collapsedProjects - path - own else collapsedProjects + own
                    },
                    isTransportAlive = isTransportAlive,
                    onReconnectDevice = onReconnectDevice,
                    onReconnectMac = onReconnectMac,
                    onOpen = openSession,
                    onOpenDevices = onOpenDevices,
                    onOpenSettings = onOpenSettings,
                )
            }
        }
    }

    /*
     * 변경 전 정책 - 세션을 닫으려면 허브로 돌아가 행을 길게 눌러야 했다.
     * 변경 후 정책 - 세션 탭의 닫기 버튼으로 바로 닫는다. 실행 중인 명령과 스크롤백이 사라지므로
     *   허브와 같은 확인을 거치고, 닫은 탭이 보던 탭이면 오른쪽(없으면 왼쪽) 이웃 탭으로, 이웃이
     *   없으면 허브로 간다.
     * 변경 이유 - 탭 기반 관리에 탭 닫기 버튼이 필요하다는 요청.
     * 영향 범위 - 세션 화면 탭의 닫기. terminal.close 동작 자체는 허브와 같다.
     */
    closingTab?.let { info ->
        AlertDialog(
            onDismissRequest = { closingTab = null },
            title = { Text(stringResource(R.string.session_end_title)) },
            text = {
                Text(stringResource(R.string.session_end_body, info.displayName))
            },
            confirmButton = {
                Button(
                    onClick = {
                        closingTab = null
                        val tabsNow = sessionGroup?.terminals.orEmpty()
                        val at = tabsNow.indexOfFirst { it.id == info.id }
                        val neighbour = tabsNow.getOrNull(at + 1) ?: tabsNow.getOrNull(at - 1)
                        // Move off the tab first: the list drops it as soon as the close lands,
                        // and the screen must not flash the hub in between.
                        if (selectedId == info.id) selectedId = neighbour?.id
                        val sessions = selectedHub?.mac?.repository ?: return@Button
                        requestScope.launch {
                            runCatching { sessions.closeTerminal(info.id) }
                                .onFailure { error ->
                                    sessions.markError(
                                        hubContext.getString(R.string.session_end_failed, error.message ?: error.javaClass.simpleName),
                                    )
                                }
                        }
                    },
                ) { Text(stringResource(R.string.session_end_confirm)) }
            },
            dismissButton = { TextButton(onClick = { closingTab = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }

    if (showSwitcher && selectedState != null) {
        TerminalSwitcherSheet(
            terminals = selectedState.terminals,
            meta = selectedState.workspaceMeta,
            currentId = selectedId,
            onDismiss = { showSwitcher = false },
            onSelect = { id ->
                selectedId = id
                showSwitcher = false
            },
        )
    }
}

// MARK: - Hub (guide §24, §30, §36)

/** One line of a Mac's section under its title. */
private sealed interface SectionRow {
    /** Unique within its Mac. */
    val key: String

    class Project(val section: ProjectSection) : SectionRow {
        override val key get() = "p-${section.project.path}"
    }

    data object AddProject : SectionRow {
        override val key get() = "add-project"
    }

    class OthersTitle(val count: Int, val only: Boolean) : SectionRow {
        override val key get() = "section-others"
    }

    class Other(val info: TerminalInfo) : SectionRow {
        override val key get() = "o-${info.id}"
    }

    data object Empty : SectionRow {
        override val key get() = "empty"
    }
}

/**
 * 프로젝트 → 워크트리 → 세션(Mac 워크스페이스와 같은 구성, WorkspaceProjects.kt). 섹션 안에서는 상태
 * 우선(blocked > working > idle) 정렬.
 */
private fun sectionRows(hub: MacHub, isMain: Boolean): List<SectionRow> {
    if (hub.mac.repository == null || !hub.mac.showsSessions) return emptyList()
    val grouping = groupByProject(hub.state.terminals, hub.state.workspaceMeta)
    return buildList {
        grouping.projects.forEach { add(SectionRow.Project(it)) }
        // Another Mac has nothing to add to before its first connection.
        if (isMain || hub.state.attached || hub.state.terminals.isNotEmpty()) add(SectionRow.AddProject)
        if (grouping.others.isNotEmpty()) {
            add(SectionRow.OthersTitle(grouping.others.size, only = grouping.projects.isEmpty()))
            grouping.others.forEach { add(SectionRow.Other(it)) }
        }
        if (hub.state.attached && hub.state.terminals.isEmpty() && grouping.projects.isEmpty()) add(SectionRow.Empty)
    }
}

/** Two Macs can hold a project at the same path; each folds on its own. */
private fun collapseKey(mac: String, path: String) = "$mac|$path"

/** A bare path was saved before the list showed several Macs, and still counts. */
private fun isCollapsed(collapsed: Set<String>, mac: String, path: String) =
    path in collapsed || collapseKey(mac, path) in collapsed

/** In place of a project's path: the whole section of a Mac. */
private const val WHOLE_SECTION = ""

/** List items a section has besides its rows: the title, and a gap on each side of the rows. */
private const val SECTION_FRAME_ITEMS = 3

/** The list runs to the screen's edges for the section titles; everything else keeps this distance. */
private val HubGutter = Modifier.padding(horizontal = 4.dp)

/** 이어하기에 보일 세션: 새것부터 [RESUME_COUNT] 개. Mac 마다 마지막에 쓰던 것 하나는 꼭 들어간다. */
private fun pickResume(recents: List<MacSession>): List<MacSession> {
    val latestOfEach = recents.distinctBy { it.hub.key }
    val picked = (latestOfEach + (recents - latestOfEach.toSet())).take(maxOf(RESUME_COUNT, latestOfEach.size))
    return recents.filter { it in picked }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TerminalHubScreen(
    /** The main connection's, like [main]. */
    repository: TerminalRepository,
    hubs: List<MacHub>,
    main: MacHub,
    /** The Mac (MacHub.key) the + of the top bar is for; the main one while null. */
    currentMac: String?,
    /** 모든 Mac 에서 최근에 쓰던 세션(새것부터). 이어하기 카드가 앞의 몇 개를 보인다. */
    recents: List<MacSession>,
    showMac: ShowMacRequest?,
    onMacShown: () -> Unit,
    /** AnimatedContent 밖에서 들어와 세션 왕복에도 유지되는 목록 스크롤 상태. */
    hubListState: LazyListState,
    collapsedProjects: Set<String>,
    onToggleProject: (mac: String, path: String) -> Unit,
    isTransportAlive: Boolean,
    onReconnectDevice: () -> Unit,
    onReconnectMac: (String) -> Unit,
    onOpen: (MacHub, String) -> Unit,
    onOpenDevices: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val state = main.state
    var showCreate by remember { mutableStateOf(false) }
    var rowActionsFor by remember { mutableStateOf<MacSession?>(null) }
    var renamingFor by remember { mutableStateOf<MacSession?>(null) }
    var closingFor by remember { mutableStateOf<MacSession?>(null) }
    // 프로젝트 추가 다이얼로그(workspace.project.add).
    var addProjectTo by remember { mutableStateOf<MacHub?>(null) }
    // 프로젝트 목록 제거 확인(workspace.project.remove, 목록에서만 제거).
    var removeProjectFor by remember { mutableStateOf<Pair<MacHub, WorkspaceProject>?>(null) }
    // Where the top bar's + goes: the Mac chosen last, unless only another one can be reached now.
    val createOn = hubs.firstOrNull { it.key == currentMac && it.state.attached }
        ?: main.takeIf { it.state.attached }
        ?: hubs.firstOrNull { it.state.attached }
        ?: main
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    // ── 당겨서 새로고침 (WON-218) ───────────────────────────────────────────
    // 변경 전 정책 - 허브에는 새로고침 제스처가 없었다. 목록은 attach/ready/restore
    // 가 바뀔 때만 LaunchedEffect로 다시 읽었고, 끊긴 뒤에 사용자가 HAND으로
    // 갱신할 방법이 없었다.
    // 변경 후 정책 - 목록을 당겨서 새로고침한다. transport가 살아있으면 terminal.list
    // 를 다시 읽고, 끊겼다면(attach 해제 또는 CONNECTED 아님) 기기 재연결을
    // 요청한다. 재연결 요청은 MainContent가 lastConnected 정보로 터미널 전용
    // 연결을 다시 건다.
    // 변경 이유 - WON-218(땡겨서 새로고침하면 기기 재연결 시도). 별도 안내 화면이나
    // 기기 연결 버튼 없이, 목록 화면 하나 안에서 갱신과 재연결을 끝낸다.
    // 영향 범위 - 허브 목록의 새로고침/재연결 진입점만. 세션 생성·그룹·attach
    // 이후 목록 정렬은 그대로.
    var pullRefreshing by remember { mutableStateOf(false) }
    val onPullToRefresh: () -> Unit = {
        scope.launch {
            if (pullRefreshing) return@launch
            pullRefreshing = true
            // The other Macs answer on their own; the gesture ends with the main one.
            hubs.filter { it !== main }.forEach { hub ->
                val others = hub.mac.repository ?: return@forEach
                if (hub.state.attached) scope.launch { others.refreshTerminals() } else onReconnectMac(hub.key)
            }
            try {
                val live = repository.state.value.attached && isTransportAlive
                if (live) {
                    repository.refreshTerminals()
                    // list가 도중에 transport loss를 드러내면 같은 손동작에서 재연결까지.
                    if (!repository.state.value.attached) onReconnectDevice()
                } else {
                    onReconnectDevice()
                }
            } finally {
                pullRefreshing = false
            }
        }
    }

    /*
     변경 전 정책 - + 버튼은 프리셋 대화상자(Shell/OpenCode/Claude Code/Codex/
     커스텀 명령)를 항상 띄웠다. shell 하나만 만들려고 해도 대화상자를 거쳐야 했다.
     변경 후 정책 - + 탭은 대화상자 없이 바로 shell 세션을 만들고, 롱프레스는
     기존 프리셋 대화상자를 연다.
     변경 이유 - 사용자가 자주 쓰는 동작(그냥 shell 추가)을 1탭으로 줄이기 위함.
     영향 범위 - 허브 상단 + 버튼. 프리셋/커스텀 생성 경로는 롱프레스로 그대로.
    */
    // cwd: 프로젝트/워크트리 헤더의 + 는 그 폴더, 상단 + 는 홈(null)에서 시작한다.
    val createShellIn: (MacHub, String?) -> Unit = { hub, cwd ->
        scope.launch {
            // 이름은 비워 둔다: 실행 중인 셸 이름(zsh 등)이 기본 이름이 된다.
            runCatching { hub.repository.createTerminal(cwd, null, null, 72, 24) }
                .onSuccess { info -> info?.let { onOpen(hub, it.id) } }
                .onFailure { error ->
                    hub.repository.markError(
                        context.getString(R.string.session_create_failed, error.message ?: error.javaClass.simpleName),
                    )
                }
        }
    }

    /*
     * 변경 전 정책 - 허브 목록은 연결/런타임 이벤트와 당겨서 새로고침으로만 다시 읽었다.
     *   백그라운드에서 다른 기기나 Mac이 세션을 바꿔도 돌아온 허브는 옛 목록이었다.
     * 변경 후 정책 - 허브가 멈췄다(ON_PAUSE) 돌아오면, 연결이 살아 있을 때 목록을 다시 읽는다.
     * 변경 이유 - 터미널 워크스페이스로 바로 복귀하면 자동으로 새로고침돼야 한다.
     * 영향 범위 - 허브 화면 복귀 시 terminal.list 한 번. 끊긴 연결은 기존 재연결 경로가 맡는다.
     */
    val allRepositories by rememberUpdatedState(hubs.mapNotNull { it.mac.repository })
    val hubLifecycle = LocalLifecycleOwner.current
    DisposableEffect(hubLifecycle) {
        var paused = false
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE) paused = true
            if (event == Lifecycle.Event.ON_RESUME && paused) {
                paused = false
                allRepositories.filter { it.state.value.attached }.forEach { scope.launch { it.refreshTerminals() } }
            }
        }
        hubLifecycle.lifecycle.addObserver(observer)
        onDispose { hubLifecycle.lifecycle.removeObserver(observer) }
    }

    // Refresh whenever a connection lands (attached flips mid-composition when
    // a background connect from this screen succeeds) as well as on entry.
    // #1(리포트: 터미널을 열면 연결은 됐는데 목록이 안 보일 때가 있다):
    // 런타임은 첫 터미널 메시지에서 늦게 뜨므로(spawn + restore worker), 진입
    // 직후의 terminal.list는 응답이 느릴 수 있다. list는 8초로 짧게 잡았고
    // (라이브 호스트는 1초 이내) 실패해도 재시도가 없어서 빈 목록만 남았다.
    // → runtime.ready/terminals.restored까지 key로 삼는다. restore 전의 빈 성공은
    //   최종 목록이 아니므로, restored event가 올 때 authoritative list를 다시 읽는다.
    /*
     * 변경 전 정책 - attached/ready/restoreEpoch가 바뀔 때 terminal.list를 최대 3번(0.6s·1.2s
     *   간격)만 읽고, 그 뒤는 runtime.ready/terminals.restored 이벤트에만 기댔다. 이미 떠 있는
     *   Mac 런타임에 앱을 다시 실행해 붙으면 두 이벤트는 다시 오지 않는다. 그래서 첫 2초 안의
     *   list가 실패(takeover fence·runtime ensure 대기로 TIMEOUT, 연결 교체 중 stale)하거나
     *   복원 중인 빈/부분 목록이면 당겨서 새로고침 전까지 그대로 남았다. 한 프레임 안에
     *   detach→attach된 연결 교체는 attached 값이 그대로라 다시 읽지도 않았다.
     * 변경 후 정책 - transportEpoch도 key로 삼아 연결이 바뀔 때마다 다시 시작한다. 이번 연결의
     *   list가 오류 없이 오고 Host가 복원 끝(restoring=false, 옛 런타임은 기존 판정)을 알릴
     *   때까지 간격을 늘려 가며(최대 3s) HUB_LIST_ATTEMPTS번까지 다시 읽는다.
     * 변경 이유 - 앱 재실행 시 허브 목록이 비어 새로고침을 해야 뜨는 일이 잦다는 사용자 보고.
     * 영향 범위 - 허브 진입·연결 직후의 terminal.list 재시도만. 목록이 정상으로 오면 첫 번에
     *   끝나 평소 요청 수는 같다. 이벤트 refresh, 당겨서 새로고침, ON_RESUME refresh는 그대로.
     */
    LaunchedEffect(state.attached, state.transportEpoch, state.ready, state.restoreEpoch) {
        if (!state.attached) return@LaunchedEffect
        /*
         * 재시도 예산 소진 뒤 정지 (재발)
         * 변경 전 정책 - HUB_LIST_ATTEMPTS 번을 다 쓰면 더 읽지 않아, 그 사이 모두 실패하면 당겨서
         *   새로고침 전까지 목록이 비어 있었다.
         * 변경 후 정책 - 예산을 다 쓴 뒤에도 이번 연결의 정상 목록을 받을 때까지 3초
         *   간격으로 계속 읽는다. 허브를 떠나거나 연결이 바뀌면 이 effect 가 취소된다.
         * 영향 범위 - 목록을 끝내 못 받은 경우의 추가 terminal.list 뿐. 정상이면 첫 번에 끝난다.
         *
         * 변경 전 정책(2) - 세션 목록만 오면 멈춰, 프로젝트 정보를 못 받아도 다시 읽지 않았다.
         * 변경 후 정책(2) - 이번 연결의 프로젝트 정보(metaEpoch)까지 받아야 멈춘다.
         * 변경 이유(2) - 프로젝트가 빈 채로 남아 당겨서 새로고침해야 보이던 문제.
         * 영향 범위(2) - 프로젝트 정보를 못 받은 경우의 재시도만.
         */
        repository.loadUntilSettled()
    }

    Scaffold(
        topBar = {
            /*
             * 워크스페이스 상단 막대
             *
             * 변경 전 정책 - 왼쪽 위 화살표(연결을 끊고 기기 화면으로)와 제목, 내 머신 보내기, + 가 있었다.
             * 변경 후 정책 - 기기 화면과 같은 로고에 기기 변경 · + · 설정을 둔다. 화살표는 없다. 내 머신 보내기는
             *   기기 관리의 연결된 Mac 카드에서 한다(이제 연결된 채로 기기 관리를 열 수 있다).
             * 변경 이유 - 워크스페이스가 앱의 첫 화면이라 돌아갈 곳이 없고, 기기와 설정을 여기서 바로 열어야 한다.
             * 영향 범위 - 목록 화면의 상단 막대만. 세션 화면의 막대와 + 의 동작은 그대로다.
             */
            TopAppBar(
                title = { BeamLinkAppBarTitle() },
                actions = {
                    // 액션 버튼이 오른쪽 가장자리에 들 붙지 않게 간격과 끝 패딩을 준다(WON-224 피드백).
                    Row(
                        modifier = Modifier.padding(end = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                    if (state.loading) {
                        // Box centers the indicator inside the action row's
                        // line height; the bare composable aligned top.
                        Box(
                            Modifier.size(32.dp).padding(end = 4.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                            )
                        }
                    }
                    IconButton(onClick = onOpenDevices) {
                        Icon(
                            Icons.Filled.Devices,
                            contentDescription = stringResource(R.string.device_switch_title),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    /*
                     * 변경 전 정책 - 상단 바에 'AI 세션 가져오기'(구름) 버튼이 있었다. 누르면 Mac 이 훑은
                     *   claude·codex·opencode·xal 세션 목록 시트가 열리고, 고른 세션을 이어 여는 터미널을 만들었다.
                     * 변경 후 정책 - 버튼과 시트를 없앴다. 상단 바에는 (있으면) 내 머신 보내기와 + 만 남는다.
                     * 변경 이유 - 사용자 요청(2026-12-14): 에이전트 세션 가져오기 기능은 빼 달라.
                     * 영향 범위 - 허브 상단 바와 가져오기 시트만. Mac 의 terminal.integrations.list 는
                     *   그대로이고 폰은 더 부르지 않는다. 세션 만들기·목록·행 동작은 그대로.
                     */
                    // 탭=바로 shell, 롱프레스=프리셋 대화상자. 기존 SmallFAB
                    // 시각(40dp, 모서리 16dp)을 유지해 동작만 바꾼다.
                    // ── 기능 보류: 롱프레스 프리셋 대화상자는 당분간 닫아둔다.
                    //     다시 열 때 아래 onLongClick 주석을 풀면 된다(showCreate는
                    //     프리셋 대화상자를 띄운다).
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .combinedClickable(
                                onClick = { createShellIn(createOn, null) },
                                // onLongClick = { showCreate = true }, // 보류: 프리셋 생성
                            )
                            .background(
                                color = MaterialTheme.colorScheme.primaryContainer,
                                shape = RoundedCornerShape(16.dp),
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            Icons.Filled.Add,
                            contentDescription = stringResource(R.string.terminal_new),
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                    }
                    IconButton(onClick = onOpenSettings) {
                        Icon(
                            Icons.Filled.Settings,
                            contentDescription = stringResource(R.string.settings_button),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    }
                },
            )
        },
    ) { padding ->
        // 허브 영역 gutter: 좌우·아래 4dp(피드백, 2026-10-31). 위쪽 여백은 목록 안에 둔다: 밖에 두면 올라가는 카드가
        // 상단 막대에 닿기 전에 잘려 그 사이로 어두운 띠가 보인다. 좌우는 줄마다 둔다(HubGutter).
        Column(Modifier.fillMaxSize().padding(padding).padding(bottom = 4.dp)) {
            hubs.forEach { hub ->
                val error = hub.state.lastError ?: return@forEach
                val text = stringResource(R.string.error_detail, error)
                Card(Modifier.fillMaxWidth().then(HubGutter).padding(vertical = 6.dp)) {
                    Text(
                        if (hubs.size > 1) "${hub.mac.name} · $text" else text,
                        Modifier.padding(12.dp),
                        color = StatusBlockedColor,
                        fontSize = 13.sp,
                    )
                }
            }
            val sections = hubs.map { hub ->
                key(hub.key) {
                    val shown = hub.state
                    val folded = isCollapsed(collapsedProjects, hub.key, WHOLE_SECTION)
                    remember(shown.terminals, shown.workspaceMeta, shown.attached, hub.mac.showsSessions, hub.mac.repository, hub === main, folded) {
                        if (folded) emptyList() else sectionRows(hub, isMain = hub === main)
                    }
                }
            }
            val resume = pickResume(recents.filter { it.info.status != AgentStatus.BLOCKED })
            val needsInput = hubs.filter { it.mac.showsSessions }.flatMap { hub ->
                hub.state.terminals.filter { it.status == AgentStatus.BLOCKED }.map { MacSession(hub, it) }
            }
            LaunchedEffect(showMac) {
                val asked = showMac ?: return@LaunchedEffect
                val at = hubs.indexOfFirst { it.key == asked.fingerprint.uppercase() }
                if (at >= 0) {
                    // Going to a folded section is asking to see it.
                    if (isCollapsed(collapsedProjects, hubs[at].key, WHOLE_SECTION)) onToggleProject(hubs[at].key, WHOLE_SECTION)
                    val above = 1 + (if (needsInput.isEmpty()) 0 else 1)
                    val title = above + sections.take(at).sumOf { it.size + SECTION_FRAME_ITEMS }
                    // On its own: a finger on the list ends the scroll, and that must not leave the request open.
                    scope.launch { hubListState.animateScrollToItem(title) }
                }
                onMacShown()
            }
            // 당겨서 목록 갱신 / transport가 죽었으면 기기 재연결(WON-218).
            PullToRefreshBox(
                isRefreshing = state.loading || pullRefreshing,
                onRefresh = onPullToRefresh,
                state = rememberPullToRefreshState(),
                modifier = Modifier.fillMaxSize(),
            ) {
                LazyColumn(
                    state = hubListState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 24.dp),
                ) {
                    /*
                     * 이어하기 카드
                     *
                     * 변경 전 정책 - 목록은 프로젝트부터 시작해, 쓰던 세션으로 돌아가려면 속한 프로젝트에서 찾아야 했다.
                     * 변경 후 정책 - 모든 Mac 에서 최근에 쓰던 세션을 맨 위 카드에 새것부터 한 번 더 보인다([pickResume]).
                     *   Mac 이 여럿이면 줄마다 Mac 이름을 붙인다.
                     *   끝난 세션은 빠지고 그 전에 쓰던 세션이 들어온다. 답을 기다리는 세션은 바로 밑 입력 필요 목록에만 둔다.
                     *   보일 것이 없으면 카드도 없다. 누르기와 길게 누르기는 아래 세션 줄과 같다.
                     * 변경 이유 - 워크스페이스가 첫 화면이라, 하던 일들로 한 번에 돌아갈 수 있어야 한다.
                     * 영향 범위 - 목록 맨 위 한 칸. 프로젝트와 세션의 묶음과 순서는 그대로다.
                     */
                    item(key = "resume") {
                        Column(HubGutter) {
                            // Never empty: the list keeps its place by the first visible item, so a card that
                            // arrives above it later would land out of sight.
                            Spacer(Modifier.height(8.dp))
                            if (resume.isNotEmpty()) ResumeCard(resume, hubs.size > 1, onOpen) { rowActionsFor = it }
                        }
                    }
                    /*
                     * 입력 필요 목록
                     *
                     * 변경 전 정책 - 답을 기다리는 세션은 속한 프로젝트 안에서만 앞쪽에 보였다. 접어 둔 프로젝트나 아래쪽
                     *   프로젝트에 있으면 펼치고 내려야 알 수 있었다.
                     * 변경 후 정책 - 답을 기다리는 세션을 Mac 과 프로젝트에 상관없이 위에 모두 모아 한 번 더 보인다. 최근에
                     *   쓰던 세션이라도 이어하기가 아니라 여기에 둔다. 없으면 제목도 없다.
                     * 변경 이유 - 첫 화면에서 지금 답해야 할 것이 바로 보여야 한다.
                     * 영향 범위 - 이어하기 카드와 프로젝트 사이. 프로젝트 안의 줄과 순서는 그대로다.
                     */
                    if (needsInput.isNotEmpty()) {
                        item(key = "needs-input") {
                            Box(HubGutter) { NeedsInputCard(needsInput, hubs.size > 1, onOpen) { rowActionsFor = it } }
                        }
                    }
                    /*
                     * 변경 전 정책 - 프로젝트마다 헤더 행 + 세션 행이 평평한 목록으로
                     *   이어졌다. 프로젝트 경계가 배경 구분 없이 글자만으로 뭉개졌다.
                     * 변경 후 정책 - 프로젝트 하나가 카드 한 장이다: 헤더·워크트리·
                     *   세션 행이 같은 카드 안에 들어가고 기타 세션은 그대로 목록.
                     * 변경 이유 - 터미널 워크스페이스를 프로젝트별 카드로 표시하라는
                     *   요구. 프로젝트 수가 적어 카드 안은 Column으로 충분하다.
                     * 영향 범위 - 허브 목록 레이아웃만. 정렬·그룹 판정·행 동작 불변.
                     */
                    hubs.forEachIndexed { at, hub ->
                    stickyHeader(key = "mac-${hub.key}") {
                        hub.mac.strip(
                            SectionFold(isCollapsed(collapsedProjects, hub.key, WHOLE_SECTION)) { onToggleProject(hub.key, WHOLE_SECTION) },
                        )
                    }
                    item(key = "top-${hub.key}") { Spacer(Modifier.height(if (sections[at].isEmpty()) 0.dp else 8.dp)) }
                    items(sections[at], key = { "${hub.key}-${it.key}" }) { row ->
                    Box(HubGutter) {
                    when (row) {
                        is SectionRow.Project -> {
                            val path = row.section.project.path
                            ProjectCard(
                                section = row.section,
                                collapsed = isCollapsed(collapsedProjects, hub.key, path),
                                onToggle = { onToggleProject(hub.key, path) },
                                onCreate = { cwd -> createShellIn(hub, cwd) },
                                onSelect = { onOpen(hub, it) },
                                onRowLongPress = { rowActionsFor = MacSession(hub, it) },
                                onProjectLongPress = { removeProjectFor = hub to row.section.project },
                            )
                        }
                        /*
                         * 변경 전 정책 - 프로젝트는 Mac 앱의 폴더 선택기로만 추가했다.
                         * 변경 후 정책 - 폰에서도 프로젝트 경로를 넣어 추가한다
                         *   (workspace.project.add → 런타임 중계 → Mac 등록 →
                         *   meta 재발행으로 목록이 스스로 갱신된다).
                         * 변경 이유 - 워크스페이스(폰)에서 프로젝트를 추가하라는 요구.
                         */
                        SectionRow.AddProject -> TextButton(
                            onClick = { addProjectTo = hub },
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 4.dp),
                        ) {
                            Icon(Icons.Filled.Add, contentDescription = null, tint = StatusIdleColor)
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.project_add), color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        is SectionRow.OthersTitle -> {
                            val title = stringResource(if (row.only) R.string.sessions else R.string.sessions_other)
                            SectionHeader("$title (${row.count})")
                        }
                        is SectionRow.Other -> TerminalRow(row.info, indent = HubOtherRowIndent, onSelect = { onOpen(hub, it) }) {
                            rowActionsFor = MacSession(hub, it)
                        }
                        SectionRow.Empty -> Text(stringResource(R.string.sessions_empty), Modifier.padding(16.dp))
                    }
                    }
                    }
                    item(key = "end-${hub.key}") { Spacer(Modifier.height(8.dp)) }
                    }
                }
            }
        }
    }

    // ── 프로젝트 추가 (workspace.project.add → Mac 등록 → meta 갱신) ──────
    addProjectTo?.let { hub ->
        AddProjectDialog(
            repository = hub.repository,
            terminals = hub.state.terminals,
            onDismiss = { addProjectTo = null },
            onAdd = { path ->
                addProjectTo = null
                scope.launch {
                    runCatching {
                        hub.repository.command("workspace.project.add", JSONObject().put("path", path))
                    }.onFailure { error ->
                        hub.repository.markError(
                            context.getString(R.string.project_add_failed, error.message ?: error.javaClass.simpleName),
                        )
                    }
                    // 성공이면 workspace.meta.updated 이벤트가 목록을 스스로 갱신한다.
                }
            },
        )
    }

    /*
     * ── 프로젝트 목록에서 제거 (workspace.project.remove) ──
     *
     * 변경 전 정책 - 프로젝트 제거는 Mac 사이드바 우클릭 "목록에서 제거"만 가능했다.
     * 변경 후 정책 - 프로젝트 카드 헤더를 길게 누르면 확인 창이 뜨고, 확인하면
     *   workspace.project.remove {path}를 보낸다. Mac이 등록을 해제하고 meta를 다시
     *   올리므로 목록이 스스로 갱신된다. 폴더·세션은 그대로다(목록에서만 제거).
     * 변경 이유 - 터미널 워크스페이스(폰)에서 프로젝트를 제거하라는 요구.
     * 영향 범위 - 허브 프로젝트 카드 롱프레스 경로만. 세션 종료·폴더 삭제는 없다.
     */
    removeProjectFor?.let { (hub, project) ->
        AlertDialog(
            onDismissRequest = { removeProjectFor = null },
            title = { Text(stringResource(R.string.project_remove_title)) },
            text = {
                Text(stringResource(R.string.project_remove_body, project.name))
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        removeProjectFor = null
                        scope.launch {
                            runCatching {
                                hub.repository.command("workspace.project.remove", JSONObject().put("path", project.path))
                            }.onFailure { error ->
                                hub.repository.markError(
                                    context.getString(R.string.project_remove_failed, error.message ?: error.javaClass.simpleName),
                                )
                            }
                            // 성공이면 workspace.meta.updated 이벤트가 목록을 스스로 갱신한다.
                        }
                    },
                ) { Text(stringResource(R.string.project_remove_confirm)) }
            },
            dismissButton = {
                TextButton(onClick = { removeProjectFor = null }) { Text(stringResource(R.string.cancel)) }
            },
        )
    }

    // ── 세션 롱터치 메뉴: 이름 변경 / 종료 (요청 2·6) ──────────────────────
    // Tap still selects. The long press is the only place these live, so the
    // rows keep their single-action look.
    rowActionsFor?.let { session ->
        AlertDialog(
            onDismissRequest = { rowActionsFor = null },
            title = {
                Text(
                    session.info.displayName,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            },
            text = {
                Column {
                    TextButton(
                        onClick = { renamingFor = session; rowActionsFor = null },
                        modifier = Modifier.fillMaxWidth(),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 12.dp),
                    ) { Text(stringResource(R.string.rename), color = MaterialTheme.colorScheme.onSurface) }
                    TextButton(
                        onClick = { closingFor = session; rowActionsFor = null },
                        modifier = Modifier.fillMaxWidth(),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 12.dp),
                    ) { Text(stringResource(R.string.session_end), color = StatusBlockedColor) }
                }
            },
            confirmButton = { TextButton(onClick = { rowActionsFor = null }) { Text(stringResource(R.string.close)) } },
        )
    }

    renamingFor?.let { session ->
        val info = session.info
        var draft by remember(info.id) { mutableStateOf(info.label) }
        val nameFocus = remember(info.id) { FocusRequester() }

        // #3(owner): the sheet used to open unfocused, so a rename was
        // tap-field → wait for IME → type → tap 저장. Focus on open instead.
        // The dialog animates in, so requesting focus synchronously can throw
        // (the node is not placed yet) and that failure would be invisible —
        // hence the short settle delay plus runCatching, and a warning instead
        // of silence if it still misses.
        LaunchedEffect(info.id) {
            delay(80)
            val ok = runCatching { nameFocus.requestFocus() }.isSuccess
            if (!ok) android.util.Log.w("BeamLinkKeys", "rename field focus request failed")
        }

        fun commitRename(raw: String) {
            val target = renamingFor
            val name = raw.trim()
            renamingFor = null
            if (target != null && name.isNotEmpty() && name != target.info.label) {
                scope.launch {
                    runCatching { target.hub.repository.renameTerminal(target.info.id, name) }
                        .onFailure { error ->
                            target.hub.repository.markError(
                                context.getString(R.string.session_rename_failed, error.message ?: error.javaClass.simpleName),
                            )
                        }
                }
            }
        }

        AlertDialog(
            onDismissRequest = { renamingFor = null },
            title = { Text(stringResource(R.string.session_name_title)) },
            text = {
                OutlinedTextField(
                    value = draft,
                    onValueChange = { if (it.length <= 64) draft = it },
                    placeholder = { Text(info.displayName) },
                    singleLine = true,
                    keyboardActions = KeyboardActions(
                        onDone = { commitRename(draft) },
                    ),
                    label = { Text("${draft.length}/64") },
                    modifier = Modifier.focusRequester(nameFocus),
                )
            },
            confirmButton = {
                TextButton(
                    enabled = draft.isNotBlank(),
                    onClick = { commitRename(draft) },
                ) { Text(stringResource(R.string.save)) }
            },
            dismissButton = { TextButton(onClick = { renamingFor = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }

    closingFor?.let { session ->
        AlertDialog(
            onDismissRequest = { closingFor = null },
            title = { Text(stringResource(R.string.session_end_title)) },
            text = {
                Text(stringResource(R.string.session_end_body, session.info.displayName))
            },
            confirmButton = {
                Button(
                    onClick = {
                        val target = closingFor
                        closingFor = null
                        if (target != null) {
                            scope.launch {
                                runCatching { target.hub.repository.closeTerminal(target.info.id) }
                                    .onFailure { error ->
                                        target.hub.repository.markError(
                                            context.getString(R.string.session_end_failed, error.message ?: error.javaClass.simpleName),
                                        )
                                    }
                            }
                        }
                    },
                ) { Text(stringResource(R.string.session_end_confirm)) }
            },
            dismissButton = { TextButton(onClick = { closingFor = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }

    if (showCreate) {
        CreateTerminalDialog(
            onDismiss = { showCreate = false },
            onCreate = { cwd, command, label ->
                showCreate = false
                scope.launch {
                    runCatching { createOn.repository.createTerminal(cwd, command, label, 72, 24) }
                        .onSuccess { info -> info?.let { onOpen(createOn, it.id) } }
                        .onFailure { error ->
                            createOn.repository.markError(
                                context.getString(R.string.session_create_failed, error.message ?: error.javaClass.simpleName),
                            )
                        }
                }
            },
        )
    }
}

@Composable
private fun SectionHeader(title: String) {
    Text(
        title,
        style = MaterialTheme.typography.labelLarge,
        fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(top = 14.dp, bottom = 4.dp),
    )
}

private val ProjectTilePalette = listOf(
    Color(0xFF4DA3FF), Color(0xFFA371F7), Color(0xFFDB61A2), Color(0xFFF0883E),
    Color(0xFF39C5CF), Color(0xFF3FB950), Color(0xFF6E7BFF), Color(0xFFB08800),
)

/** Stable per-project tint, same idea as the Mac sidebar tile. */
private fun projectTint(name: String): Color {
    val sum = name.fold(0) { acc, ch -> (acc * 31 + ch.code) and 0xFFFF }
    return ProjectTilePalette[sum % ProjectTilePalette.size]
}

private val HubCardShape = RoundedCornerShape(14.dp)

@Composable
private fun hubCardColors() = CardDefaults.cardColors(
    containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
)

/** 이어하기 카드가 보이는 최근 세션 수. 더 많으면 프로젝트가 첫 화면 밖으로 밀린다. */
private const val RESUME_COUNT = 3

/** 이어하기 카드: 프로젝트 카드와 같은 모양에 최근 세션 줄들. */
@Composable
private fun ResumeCard(
    sessions: List<MacSession>,
    /** More than one Mac is listed: each row says which one it is on. */
    namesMac: Boolean,
    onOpen: (MacHub, String) -> Unit,
    onLongSelect: (MacSession) -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth().padding(top = 2.dp, bottom = 12.dp),
        shape = HubCardShape,
        colors = hubCardColors(),
    ) {
        Column(Modifier.padding(6.dp)) {
            Text(
                stringResource(R.string.session_continue),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 6.dp, top = 2.dp),
            )
            MacSessionRows(sessions, namesMac, onOpen, onLongSelect)
        }
    }
}

@Composable
private fun MacSessionRows(
    sessions: List<MacSession>,
    namesMac: Boolean,
    onOpen: (MacHub, String) -> Unit,
    onLongSelect: (MacSession) -> Unit,
) {
    sessions.forEach { session ->
        TerminalRow(
            session.info,
            indent = 0.dp,
            onSelect = { onOpen(session.hub, it) },
            macName = session.hub.mac.name.takeIf { namesMac },
        ) { onLongSelect(session) }
    }
}

/** 답을 기다리는 세션 모음: 제목과, 프로젝트 카드와 같은 모양에 세션 줄들. */
@Composable
private fun NeedsInputCard(
    sessions: List<MacSession>,
    namesMac: Boolean,
    onOpen: (MacHub, String) -> Unit,
    onLongSelect: (MacSession) -> Unit,
) {
    Column {
        SectionHeader("${stringResource(R.string.agent_status_blocked)} (${sessions.size})")
        Card(
            // Set apart from the project cards below, which have no title of their own.
            modifier = Modifier.fillMaxWidth().padding(top = 2.dp, bottom = 14.dp),
            shape = HubCardShape,
            colors = hubCardColors(),
        ) {
            Column(Modifier.padding(6.dp)) {
                MacSessionRows(sessions, namesMac, onOpen, onLongSelect)
            }
        }
    }
}

/** 프로젝트 카드: 헤더·워크트리·세션 행을 한 장의 카드로 묶는다(요청 4·5). */
@Composable
private fun ProjectCard(
    section: ProjectSection,
    collapsed: Boolean,
    onToggle: () -> Unit,
    onCreate: (String?) -> Unit,
    onSelect: (String) -> Unit,
    onRowLongPress: (TerminalInfo) -> Unit,
    onProjectLongPress: (WorkspaceProject) -> Unit,
) {
    val project = section.project
    Card(
        modifier = Modifier
            .fillMaxWidth()
            /*
             * 변경 전 정책(2차) - 카드 바깥 좌우 2dp, 접힌 카드 위 간격 4dp.
             * 변경 후 정책(3차) - 바깥 좌우 여백 제거(0dp), 접힌 카드의
             *   카드 밖 위 간격도 2dp로 줄인다.
             * 변경 이유 - 사용자 피드백: 카드 좌우 마진 줄이기 + 접혔을 때
             *   여백이 어색하다(2026-10-31).
             * 영향 범위 - 허브 프로젝트 카드 여백만.
             */
            .padding(
                // 카드 간격은 위 2dp·아래 4dp로 펼침/접힘 무관 통일(사용자 피드백:
                // 펼칠 때 위아래 마진이 생기지 않게, 2026-10-31).
                top = 2.dp,
                bottom = 4.dp,
            ),
        shape = HubCardShape,
        colors = hubCardColors(),
    ) {
        // 카드 내부 좌우 여백: 콘텐츠(헤더·워크트리·세션 행)가 테두리에서
        // 살짝 들어간다. 헤더·행이 각자 갖는 기존 안쪽 여백은 그대로 겹친다.
        Column(
            Modifier.padding(
                start = 6.dp,
                end = 6.dp,
                bottom = if (collapsed) 0.dp else 6.dp,
            ),
        ) {
            ProjectHeader(
                section = section,
                collapsed = collapsed,
                onToggle = onToggle,
                onCreate = { onCreate(section.folders.first().folder.path) },
                onLongPress = { onProjectLongPress(section.project) },
            )
            if (!collapsed) {
                section.folders.forEach { folderSection ->
                    val showsRow = project.showsRow(folderSection.folder)
                    if (showsRow) {
                        FolderHeader(
                            folder = folderSection.folder,
                            count = folderSection.terminals.size,
                            onCreate = { onCreate(folderSection.folder.path) },
                        )
                    }
                    folderSection.terminals.forEach { row ->
                        TerminalRow(
                            row,
                            indent = if (showsRow) HubFolderRowIndent else HubProjectRowIndent,
                            onSelect = onSelect,
                        ) { onRowLongPress(it) }
                    }
                }
                if (section.terminals.isEmpty() && project.folders.none(project::showsRow)) {
                    Text(
                        stringResource(R.string.project_no_sessions_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = StatusIdleColor,
                        modifier = Modifier.padding(start = 20.dp, top = 2.dp, bottom = 6.dp),
                    )
                }
            }
        }
    }
}

/**
 * 프로젝트 추가 다이얼로그: Mac 파일시스템 폴더 탐색 선택(요청: 탐색기에서 폴더
 * 선택) + 직접 경로 입력 폴백.
 *
 * 변경 전 정책(1차) - cwd가 가장 얕은 터미널로 terminal.file.list를 탐색했다.
 *   복원 세션엔 cwd가 없고(terminal.list에도 없음, agent.status도 오지 않음)
 *   살아 있어도 cwd 루트 제한 때문에 홈·형제 프로젝트를 못 봐서 경로 입력으로
 *   폴백되는 일이 있었다(2026-10-31 실기기).
 * 변경 후 정책(2차) - 런타임의 workspace.folder.list로 홈부터 제한 없이
 *   탐색한다. 터미널이 하나도 필요 없고, 루트(홈)는 응답의 root 필드로 받아
 *   위로 이동은 홈에서 멈춘다. 명령 실패(구 런타임) 시 직접 경로 입력 안내.
 */
@Composable
private fun AddProjectDialog(
    repository: TerminalRepository,
    terminals: List<TerminalInfo>,
    onDismiss: () -> Unit,
    onAdd: (String) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var manualMode by remember { mutableStateOf(false) }
    var manualPath by remember { mutableStateOf("") }
    var browseRoot by remember { mutableStateOf<String?>(null) }
    var currentDir by remember { mutableStateOf<String?>(null) }
    var entries by remember { mutableStateOf<List<FileEntry>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }

    fun loadDir(directory: String?) {
        scope.launch {
            loading = true
            error = null
            runCatching {
                val payload = JSONObject().apply { directory?.let { put("path", it) } }
                repository.command("workspace.folder.list", payload)
            }.onSuccess { listing ->
                browseRoot = listing.optString("root").takeIf { it.isNotEmpty() } ?: browseRoot
                currentDir = listing.optString("directory").takeIf { it.isNotEmpty() } ?: directory
                val array = listing.optJSONArray("entries") ?: org.json.JSONArray()
                entries = buildList {
                    for (index in 0 until array.length()) {
                        array.optJSONObject(index)?.let { item ->
                            add(
                                FileEntry(
                                    name = item.optString("name"),
                                    isDirectory = item.optBoolean("isDirectory"),
                                    sizeBytes = 0L,
                                    modifiedAtUs = null,
                                    isReadable = true,
                                ),
                            )
                        }
                    }
                }
            }.onFailure { failure ->
                error = failure.message ?: context.getString(R.string.folder_read_failed)
            }
            loading = false
        }
    }

    // 첫 진입: 경로 없이 호출하면 런타임이 홈부터 나열한다.
    LaunchedEffect(Unit) { loadDir(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(if (manualMode) R.string.project_add_by_path else R.string.project_add)) },
        text = {
            if (manualMode) {
                Column {
                    Text(stringResource(R.string.project_add_path_hint), style = MaterialTheme.typography.bodySmall)
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = manualPath,
                        onValueChange = { manualPath = it },
                        singleLine = true,
                        placeholder = { Text("/Users/you/Projects/my-app", maxLines = 1) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    TextButton(onClick = { manualMode = false }) {
                        Text(stringResource(R.string.project_add_browse), style = MaterialTheme.typography.labelMedium)
                    }
                }
            } else {
                Column(Modifier.heightIn(max = 380.dp)) {
                    // 현재 경로 + 위로(탐색 루트까지만)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            currentDir ?: "…",
                            style = MaterialTheme.typography.bodySmall,
                            fontFamily = FontFamily.Monospace,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        val parent = currentDir?.let { dir ->
                            browseRoot?.takeIf { dir != it }?.let {
                                dir.trimEnd('/').substringBeforeLast('/').ifEmpty { "/" }
                            }
                        }
                        IconButton(onClick = { parent?.let(::loadDir) }, enabled = parent != null) {
                            Icon(
                                Icons.Filled.KeyboardArrowUp,
                                contentDescription = stringResource(R.string.folder_up),
                                tint = if (parent != null) MaterialTheme.colorScheme.onSurface else StatusIdleColor,
                            )
                        }
                    }
                    when {
                        loading -> Box(Modifier.fillMaxWidth().padding(vertical = 24.dp), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(Modifier.size(28.dp))
                        }
                        error != null -> Text(
                            stringResource(R.string.error_detail, error.orEmpty()),
                            color = StatusBlockedColor,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(vertical = 12.dp),
                        )
                        else -> {
                            val folders = entries.filter { it.isDirectory }.sortedBy { it.name.lowercase() }
                            if (folders.isEmpty()) {
                                Text(
                                    stringResource(R.string.folder_no_subfolders),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = StatusIdleColor,
                                    modifier = Modifier.padding(vertical = 12.dp),
                                )
                            } else {
                                LazyColumn(Modifier.weight(1f, fill = false)) {
                                    items(folders, key = { it.name }) { folder ->
                                        Row(
                                            Modifier
                                                .fillMaxWidth()
                                                .clickableCard { loadDir("${currentDir?.trimEnd('/')}/${folder.name}") }
                                                .padding(vertical = 10.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Icon(
                                                Icons.Filled.Folder,
                                                contentDescription = null,
                                                tint = StatusIdleColor,
                                                modifier = Modifier.size(18.dp),
                                            )
                                            Spacer(Modifier.width(8.dp))
                                            Text(folder.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        }
                                    }
                                }
                            }
                        }
                    }
                    TextButton(onClick = { manualMode = true }) {
                        Text(stringResource(R.string.project_add_enter_path), style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        },
        confirmButton = {
            if (manualMode) {
                TextButton(
                    onClick = { onAdd(manualPath.trim()) },
                    enabled = manualPath.trim().startsWith("/"),
                ) { Text(stringResource(R.string.add)) }
            } else {
                TextButton(
                    onClick = { currentDir?.let(onAdd) },
                    enabled = currentDir != null,
                ) { Text(stringResource(R.string.project_add_this_folder)) }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        },
    )
}

/** 프로젝트 헤더: 이니셜 타일, 이름, 기본 체크아웃 브랜치, 상태 점, 세션 수, +, 접기. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ProjectHeader(
    section: ProjectSection,
    collapsed: Boolean,
    onToggle: () -> Unit,
    onCreate: () -> Unit,
    onLongPress: () -> Unit,
) {
    val project = section.project
    val tint = projectTint(project.name)
    val branch = project.folders.firstOrNull { it.isMain }?.branch
    Row(
        modifier = Modifier
            .fillMaxWidth()
            /*
             * 변경 전 정책 - 헤더 위 간격이 펼침 8dp·접힘 2dp로 갈렸다.
             * 변경 후 정책 - 항상 2dp. 펼침/접힘 전환에 카드 안쪽 여백이
             * 변하지 않게 한다(피드백: 펼칠 때 마진 안 생기게).
             */
            .padding(top = 2.dp, bottom = 2.dp)
            .clip(RoundedCornerShape(10.dp))
            // 롱프레스 = 프로젝트 목록에서 제외(workspace.project.remove). 탭은 접기/펼치기.
            .combinedClickable(onClick = onToggle, onLongClick = onLongPress)
            .padding(horizontal = 4.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(28.dp)
                .clip(RoundedCornerShape(7.dp))
                .background(tint.copy(alpha = 0.18f)),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                project.name.take(1).uppercase(),
                color = tint,
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp,
            )
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(
                project.name,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            // 내부 저장소(서브모듈·독립 저장소)는 워크트리가 아니므로 개수에서 뺀다.
            val worktreeCount = project.folders.count { !it.isMain && !it.isInnerRepo }
            val detail = listOfNotNull(
                branch,
                worktreeCount.takeIf { it > 0 }?.let { pluralStringResource(R.plurals.project_worktree_count, it, it) },
            ).joinToString(" · ")
            if (detail.isNotEmpty()) {
                Text(
                    detail,
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = FontFamily.Monospace,
                    color = StatusIdleColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        section.activity?.let { activity ->
            StatusDot(activity)
            Spacer(Modifier.width(8.dp))
        }
        if (section.terminals.isNotEmpty()) {
            Text(
                "${section.terminals.size}",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        IconButton(onClick = onCreate, modifier = Modifier.size(36.dp)) {
            Icon(
                Icons.Filled.Add,
                contentDescription = stringResource(R.string.session_new_in_project, project.name),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
        }
        Icon(
            imageVector = if (collapsed) Icons.Filled.KeyboardArrowRight else Icons.Filled.KeyboardArrowDown,
            contentDescription = stringResource(if (collapsed) R.string.expand else R.string.collapse),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp),
        )
    }
}

/** 프로젝트 안의 폴더(기본 체크아웃 / 워크트리) 소제목. */
@Composable
private fun FolderHeader(folder: WorkspaceFolder, count: Int, onCreate: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, top = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            if (folder.isMain) Icons.Filled.Home
            else if (folder.isInnerRepo) Icons.Filled.Source
            else Icons.Filled.AccountTree,
            contentDescription = null,
            tint = StatusIdleColor,
            modifier = Modifier.size(14.dp),
        )
        Spacer(Modifier.width(6.dp))
        Text(
            if (folder.isMain) stringResource(R.string.project_default_folder) else folder.name,
            style = MaterialTheme.typography.labelLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        val branch = folder.branch?.takeIf { !folder.isMain || it.isNotEmpty() }
        if ((folder.isMain || folder.isInnerRepo) && branch != null) {
            Spacer(Modifier.width(6.dp))
            Text(
                branch,
                style = MaterialTheme.typography.labelSmall,
                fontFamily = FontFamily.Monospace,
                color = StatusIdleColor,
                maxLines = 1,
            )
        }
        Spacer(Modifier.weight(1f))
        if (count == 0) {
            Text(stringResource(R.string.session_none), style = MaterialTheme.typography.labelSmall, color = StatusIdleColor)
        }
        IconButton(onClick = onCreate, modifier = Modifier.size(32.dp)) {
            Icon(
                Icons.Filled.Add,
                contentDescription = stringResource(R.string.session_new_here),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

/** 허브 행 들여쓰기: 그룹 제목보다 얕게 한 단계만(상태 점이 제목 글자 바로 앞에 오도록). */
// 프로젝트/워크트리 그룹 안 세션 행 들여쓰기(좀 줄여라,
// 2026-10-31). 헤더 이니셜 타일(28dp) 안쪽으로 살짝만 들어간다.
private val HubProjectRowIndent = 8.dp
private val HubFolderRowIndent = 18.dp
private val HubOtherRowIndent = 0.dp

/*
 * 변경 전 정책 - 세션 행마다 Material Card를 씌웠고, 그룹(프로젝트/폴더) 안에서도
 *   들여쓰기 없이 화면 폭을 다 썼다. 헤더는 평평한 Row인데 행만 떠 있는 카드라
 *   어느 그룹 소속인지 눈으로 따라가기 어려웠다.
 * 변경 후 정책 - 행을 배경 없는 평평한 Row로 그리고, 소속 그룹 제목의 글자 시작선만큼
 *   들여쓴다(프로젝트 직속 14dp, 폴더 아래 26dp, 기타 세션 0dp). 누름 효과는 둥근
 *   모서리 안에서만 보인다.
 * 변경 이유 - 그룹 안 목록은 들여쓰기로, 전체 목록은 플랫하게 보이게 해 달라는 요청.
 * 영향 범위 - 허브 목록의 세션 행 모양만. 탭/롱프레스 동작, 정렬, 그룹핑은 그대로다.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TerminalRow(
    info: TerminalInfo,
    indent: androidx.compose.ui.unit.Dp,
    onSelect: (String) -> Unit,
    /** Shown before the folder, for a row outside its Mac's section. */
    macName: String? = null,
    onLongSelect: (TerminalInfo) -> Unit,
) {
    Box(
        Modifier
            .fillMaxWidth()
            .padding(start = indent, top = 1.dp, bottom = 1.dp)
            .clip(RoundedCornerShape(10.dp))
            .selectableCard(onClick = { onSelect(info.id) }, onLongClick = { onLongSelect(info) }),
    ) {
        TerminalRowContent(info, macName)
    }
}

/** 세션 줄의 내용: 상태 점, 제목, (자기 Mac 의 섹션 밖이면) Mac 이름, 작업 경로, 실행 중인 프로그램. */
@Composable
private fun TerminalRowContent(info: TerminalInfo, macName: String?) {
    Row(Modifier.padding(horizontal = 6.dp, vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
        StatusDot(info.status)
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(
                info.displayName,
                style = MaterialTheme.typography.titleSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            /*
             변경 전 정책 - 부제를 agent · cwd 마지막 세그먼트 · command로
             구성하고, 우측엔 상태 라벨을 보였다(UNKNOWN은 "shell").
             변경 후 정책 - 부제는 그 세션의 작업 경로(마지막 두 세그먼트,
             예: auto-money/BeamLink)를 보여주고, 우측엔 실제 실행 중인
             프로세스(zsh, vim, node …)를 보여준다. 프로세스를 모르면
             아는 상태 라벨만(UNKNOWN "shell"은 숨긴다).
             변경 이유 - 사용자 요구: 타이틀=실제 타이틀, 하단=작업 경로,
             우측=실행 중 프로세스(2026-10-31).
             영향 범위 - 허브 행 표시만. 전환 시트·알림은 그대로.
            */
            val subtitle = info.cwd?.let { cwd ->
                val parts = cwd.trimEnd('/').split('/')
                parts.takeLast(2).joinToString("/")
            } ?: info.command.orEmpty()
            if (subtitle.isNotBlank() || info.restoredWithoutProcess || macName != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (macName != null) {
                        Text(
                            macName,
                            // A long name leaves room for the folder.
                            modifier = Modifier.weight(1f, fill = false),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (subtitle.isNotBlank() || info.restoredWithoutProcess) {
                            Text(" · ", style = MaterialTheme.typography.bodySmall, color = StatusIdleColor)
                        }
                    }
                    if (info.restoredWithoutProcess) {
                        Text(stringResource(R.string.session_restarted), fontSize = 11.sp, color = StatusWorkingColor, maxLines = 1)
                        if (subtitle.isNotBlank()) {
                            Text(" · ", style = MaterialTheme.typography.bodySmall, color = StatusIdleColor)
                        }
                    }
                    Text(
                        subtitle,
                        modifier = if (macName != null) Modifier.weight(2f, fill = false) else Modifier,
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace,
                        color = StatusIdleColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        Spacer(Modifier.width(8.dp))
        // 우측: 실행 중 프로세스. 모르면 상태 라벨(UNKNOWN "shell"은 숨김).
        val trailing = info.process
            ?: info.status.label().takeIf { info.status != AgentStatus.UNKNOWN }
        if (trailing != null) {
            Text(
                trailing,
                fontSize = 12.sp,
                fontWeight = if (info.status == AgentStatus.BLOCKED) FontWeight.Bold else FontWeight.Normal,
                color = when (info.status) {
                    AgentStatus.BLOCKED -> StatusBlockedColor
                    AgentStatus.WORKING -> StatusWorkingColor
                    else -> StatusIdleColor
                },
            )
        }
    }
}

@Composable
private fun AgentStatus.label(): String = when (this) {
    AgentStatus.WORKING -> stringResource(R.string.agent_status_working)
    AgentStatus.BLOCKED -> stringResource(R.string.agent_status_blocked)
    AgentStatus.IDLE -> stringResource(R.string.agent_status_idle)
    AgentStatus.DONE -> stringResource(R.string.agent_status_done)
    AgentStatus.UNKNOWN -> "shell"
}

@Composable
internal fun StatusDot(status: AgentStatus) {
    val color = when (status) {
        AgentStatus.BLOCKED -> StatusBlockedColor
        AgentStatus.WORKING -> StatusWorkingColor
        AgentStatus.DONE -> Color(0xFF3FB950)
        else -> StatusIdleColor
    }
    /*
     * 변경 전 정책 - 실행 중(WORKING)과 승인 대기(BLOCKED)는 점의 알파만 바꿨다. 10dp 점이라
     *   변화가 작게 보였고, 움직이지 않는 상태도 애니메이션을 계속 돌렸다.
     * 변경 후 정책 - 실행 중은 점이 커지고 밝아지며 바깥으로 빛이 번지는 모양으로 1.1초마다
     *   숨쉰다. 승인 대기는 같은 모양으로 빠르게 뛴다. 나머지는 고정 점이고 애니메이션이 없다.
     * 변경 이유 - 터미널 안에서 작업이 도는지 한눈에 보이게 해 달라는 사용자 요청(2026-11-07).
     * 영향 범위 - 허브 행·프로젝트 머리글·세션 헤더·전환 시트의 상태 점 그리기만. 판정은
     *   런타임 status 그대로다. 점이 차지하는 자리는 10dp로 같다.
     */
    if (status == AgentStatus.WORKING || status == AgentStatus.BLOCKED) {
        val infinite = rememberInfiniteTransition(label = "status_dot")
        val breath by infinite.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(
                    durationMillis = if (status == AgentStatus.BLOCKED) 350 else 1100,
                    easing = FastOutSlowInEasing,
                ),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "status_dot_breath",
        )
        Box(Modifier.size(10.dp), contentAlignment = Alignment.Center) {
            Box(
                Modifier
                    .size(10.dp)
                    .graphicsLayer {
                        val glow = 1f + 0.9f * breath
                        scaleX = glow
                        scaleY = glow
                        alpha = 0.35f * breath
                    }
                    .clip(CircleShape)
                    .background(color),
            )
            Box(
                Modifier
                    .size(10.dp)
                    .graphicsLayer {
                        val core = 0.8f + 0.2f * breath
                        scaleX = core
                        scaleY = core
                        alpha = 0.55f + 0.45f * breath
                    }
                    .clip(CircleShape)
                    .background(color),
            )
        }
    } else {
        Box(
            Modifier
                .size(10.dp)
                .clip(CircleShape)
                .background(color),
        )
    }
}

internal fun Modifier.clickableCard(onClick: () -> Unit): Modifier =
    this.then(Modifier.clickable(onClick = onClick))

/** Cards in the hub double as the row's context menu: tap selects, long-press
 * opens rename/close. */
@OptIn(ExperimentalFoundationApi::class)
private fun Modifier.selectableCard(onClick: () -> Unit, onLongClick: () -> Unit): Modifier =
    this.then(Modifier.combinedClickable(onClick = onClick, onLongClick = onLongClick))

// MARK: - Create dialog (guide §36)

private data class TerminalPreset(val title: String, val command: String?, val shell: Boolean)

@Composable
private fun CreateTerminalDialog(
    onDismiss: () -> Unit,
    onCreate: (cwd: String?, command: String?, label: String?) -> Unit,
) {
    val presets = listOf(
        TerminalPreset("Shell", null, true),
        TerminalPreset("OpenCode", "opencode", false),
        TerminalPreset("Claude Code", "claude", false),
        TerminalPreset("Codex", "codex", false),
    )
    var cwd by remember { mutableStateOf("") }
    var customCommand by remember { mutableStateOf("") }
    var showCustom by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.session_new_title)) },
        text = {
            Column {
                presets.forEach { preset ->
                    TextButton(
                        onClick = {
                            if (preset.shell) {
                                onCreate(cwd.takeIf { it.isNotBlank() }, null, preset.title)
                            } else {
                                onCreate(cwd.takeIf { it.isNotBlank() }, preset.command, preset.title)
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text(preset.title, Modifier.padding(vertical = 6.dp)) }
                }
                HorizontalDivider(Modifier.padding(vertical = 8.dp))
                OutlinedButton(onClick = { showCustom = true }) { Text(stringResource(R.string.session_custom_command)) }
                if (showCustom) {
                    OutlinedTextField(
                        value = customCommand,
                        onValueChange = { customCommand = it },
                        label = { Text(stringResource(R.string.session_command_label)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                    )
                }
                OutlinedTextField(
                    value = cwd,
                    onValueChange = { cwd = it },
                    label = { Text(stringResource(R.string.session_folder_label)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val command = customCommand.takeIf { showCustom && it.isNotBlank() }
                    onCreate(cwd.takeIf { it.isNotBlank() }, command, command?.substringBefore(' '))
                },
                enabled = !showCustom || customCommand.isNotBlank(),
            ) { Text(stringResource(R.string.session_create)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

// MARK: - Session screen (guide §25–§32)

@Composable
private fun TerminalSessionScreen(
    repository: TerminalRepository,
    downloadCoordinator: SharedFileDownloadCoordinator,
    terminal: TerminalInfo,
    customKeys: List<CustomToolbarKey> = emptyList(),
    toolbarRows: List<List<String>>? = null,
    fontSizeSp: Int = com.getbeamlink.storage.TERMINAL_FONT_SIZE_DEFAULT_SP,
    onFontSizeChange: (Int) -> Unit = {},
    onBack: () -> Unit,
    onOpenSwitcher: () -> Unit,
    onReconnectDevice: () -> Unit = {},
    /** Sessions of the same folder/project, shown as tabs (stable creation order). */
    tabs: List<TerminalInfo> = emptyList(),
    /** Project this session belongs to (theme override key), null for "other sessions". */
    projectPath: String? = null,
    projectName: String? = null,
    onSelectTab: (String) -> Unit = {},
    /** New shell in this group's folder, opened as a tab. */
    onNewTab: () -> Unit = {},
    /** Ask to close a tab's session (the parent confirms and picks the next tab). */
    onCloseTab: (TerminalInfo) -> Unit = {},
) {
    val scope = rememberCoroutineScope()
    val transportState by repository.state.collectAsState()
    var attachError by remember { mutableStateOf<String?>(null) }
    var needsTakeover by remember { mutableStateOf(false) }
    var attachedOnce by remember { mutableStateOf(false) }
    var controllerLostReason by remember { mutableStateOf<String?>(null) }
    // No prompt composer: text goes straight to the PTY
    // through TerminalView's InputConnection; the soft keyboard is opened and
    // closed with the toolbar's keyboard button (a tap on the terminal is a click).
    val sessionContext = LocalContext.current
    var theme by remember(projectPath) { mutableStateOf(TerminalThemeStore.themeFor(sessionContext, projectPath)) }
    var showThemeSheet by remember { mutableStateOf(false) }
    val chrome = remember(theme) { theme.chrome() }
    val toolbarPalette = remember(theme) { theme.toolbarPalette() }
    // The status/navigation bar strips around this screen take the terminal background too.
    DisposableEffect(theme) {
        TerminalChrome.backdrop = chrome.background
        TerminalChrome.lightSystemBars = chrome.isLight
        onDispose {
            TerminalChrome.backdrop = null
            TerminalChrome.lightSystemBars = null
        }
    }
    var historyShowing by remember(terminal.id) { mutableStateOf(false) }
    var findOpen by remember(terminal.id) { mutableStateOf(false) }
    var findQuery by remember(terminal.id) { mutableStateOf("") }
    var findHighlights by remember(terminal.id) { mutableStateOf<com.termux.view.TerminalHighlights?>(null) }
    var showMoreMenu by remember { mutableStateOf(false) }
    /*
     * 변경 전 정책 - 글자 크기는 13sp 고정이었다. 핀치 콜백(onScale)은 값을 그대로
     *   돌려주기만 해서 손가락을 벌려도 아무 일도 일어나지 않았다.
     * 변경 후 정책 - 핀치 한 단계마다 1sp씩(8~24sp) 바꾸고 설정에 저장해 모든 세션이
     *   같은 크기로 열린다. 크기가 바뀌면 그리드가 다시 계산돼 Host에도 리사이즈가 간다.
     * 변경 이유 - 폰 화면에서 긴 로그와 TUI를 오가려면 글자 크기 조절이 필수다.
     * 영향 범위 - 터미널 세션 화면의 글자 크기와 그에 따른 PTY 그리드 크기.
     */
    var textSizeSp by remember { mutableStateOf(fontSizeSp.toFloat()) }
    val latestFontSizeChange by rememberUpdatedState(onFontSizeChange)
    var scrolledUpRows by remember { mutableStateOf(0) }
    var sawFirstFrame by remember(terminal.id) { mutableStateOf(false) }
    var activeTool by remember { mutableStateOf<TerminalToolSheet?>(null) }
    // Net lines this phone's drags moved the pane up (up +, down −, never below 0):
    // the bottom button's estimate where the Host cannot tell the position
    // (terminal.scrolledUp == null: a TUI owns it, or an older runtime). See the
    // button below for how it combines with the Host's own value.
    var hostScrolledUpLines by remember(terminal.id) { mutableStateOf(0) }

    val engine = remember(terminal.id) { repository.engineFor(terminal) }

    /*
     * 세션 attach·resume 복귀에 보낼 grid 크기
     *
     * 변경 전 정책 - 세션 attach(진입·재연결)는 목록의 Host 쪽 마지막 크기(terminal.cols/rows)를
     *   보냈고, 회복 attach는 크기를 생략해 Host가 자기 값을 썼다. herdr는 control attach
     *   크기로 pane을 리사이즈하는데, 이미 떠 있는 화면은 grid가 그대로라 보정 resize가 나가지
     *   않았다.
     * 변경 후 정책 - 폰 emulator가 지금 보여 주는 grid를 보낸다. resume 복귀의 resync 전에도
     *   같은 크기로 resize를 먼저 보낸다. Host 허용 범위(HostGridRange) 밖이면 null — 호출부는
     *   기존 값(목록 크기 또는 생략)을 그대로 쓴다.
     * 변경 이유 - 런타임 재시작(복원 세션 80x24)이나 Mac 창 리사이즈 뒤 재연결·복귀하면 xita 같은
     *   전체화면 TUI가 Host 크기로 그려져 입력창이 바닥에 붙지 않았고, 재진입해야 고쳐졌다.
     * 영향 범위 - 이 화면의 control attach 4곳과 ON_RESUME resync. 새로 만든 engine은 emulator가
     *   목록 크기라 첫 진입에 보내는 값이 같고, 재진입은 곧이어 grid 콜백이 보내던 크기를 attach가
     *   먼저 싣는다. 키보드로 줄어든 높이는 holdRows라 PTY 행 수와 같다. main thread
     *   (composition·lifecycle·scope.launch)에서만 읽는다.
     */
    fun visibleGrid(): Pair<Int, Int>? {
        val emulator = engine.session.emulator ?: return null
        val columns = emulator.mColumns
        val rows = emulator.mRows
        return if (columns in HostGridRange && rows in HostGridRange) columns to rows else null
    }
    var resizeJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    var terminalView by remember(terminal.id) { mutableStateOf<TerminalView?>(null) }
    val extraLatch = remember { ExtraKeyLatch() }

    // The toolbar keyboard button raises the soft keyboard (a tap on the
    // terminal surface no longer does: it is a click for TUIs).
    val raiseKeyboard: () -> Unit = {
        val view = terminalView
        if (view != null) {
            // The IME only binds to a focused editor view.
            view.requestFocus()
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
                // The insets controller asks the IME directly — no "is this view
                // still focused when the message is handled" race, which is what
                // made the keyboard feel slow behind showSoftInput + post{}.
                view.windowInsetsController?.show(android.view.WindowInsets.Type.ime())
            } else {
                view.post {
                    val imm = view.context
                        .getSystemService(android.content.Context.INPUT_METHOD_SERVICE)
                        as android.view.inputmethod.InputMethodManager
                    imm.showSoftInput(view, android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT)
                }
            }
        }
    }

    /*
     변경 전 정책 - 세션 진입 시 IME가 자동으로 올라온 상태에서 우측 액션바의
     파일/워크트리/Git 시트를 열면 키보드가 시트 상단을 가렸다.
     변경 후 정책 - 시트를 여는 세 액션이 키보드를 먼저 내리고 시트를 연다.
     변경 이유 - 키보드가 열린 채 다른 화면에 진입하면 새 액션을 방해한다.
     영향 범위 - 세션 화면 우측 액션 3개. 터미널 표면 탭으로 키보드를 다시
     올리는 동작과 하단 키 배드는 그대로다.
    */
    val hideKeyboard: () -> Unit = {
        val view = terminalView
        if (view != null) {
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
                view.windowInsetsController?.hide(android.view.WindowInsets.Type.ime())
            } else {
                val imm = view.context
                    .getSystemService(android.content.Context.INPUT_METHOD_SERVICE)
                    as android.view.inputmethod.InputMethodManager
                imm.hideSoftInputFromWindow(view.windowToken, 0)
            }
        }
    }

    // 키보드가 열린 채 뒤로가기로 세션을 나가면 IME가 그대로 남았다(사용자
    // 리포트 #4). 시스템 뒤로가기도 헤더 뒤로 버튼과 동일하게 먼저 내리고
    // 나간다. 툴 시트·대화상자·스위처가 열려 있으면 그쪽 back 핸들러가
    // 우선하므로 여기는 맨 화면 상태에서만 불린다.
    BackHandler {
        hideKeyboard()
        onBack()
    }
    // 찾기 바와 기록 스냅샷은 뒤로가기로 먼저 닫는다(세션을 나가기 전에).
    BackHandler(enabled = findOpen || historyShowing) {
        if (findOpen) {
            findOpen = false
            findHighlights = null
            terminalView?.setHighlights(null)
        } else {
            terminalView?.exitHistory()
        }
    }

    val history = remember(terminal.id) {
        TerminalHistoryController(
            repository = repository,
            terminalId = terminal.id,
            engine = engine,
            scope = scope,
            view = { terminalView },
            forwardToHost = { up, lines -> terminalView?.mClient?.onScrollGesture(up, lines) },
            onError = { message -> attachError = sessionContext.getString(message) },
        )
    }

    val pager = remember(terminal.id) { SessionPagerState(scope) }
    pager.tabs = tabs
    pager.currentId = terminal.id
    pager.onSelect = onSelectTab

    /** Toolbar keys and pastes go to the live pane, so a history snapshot closes first. */
    val leaveHistory: () -> Unit = { terminalView?.takeIf { it.isShowingHistory() }?.exitHistory() }

    /** Re-run find over whatever the view shows (a snapshot once it is open). */
    val runFind: (String) -> Unit = { query ->
        val view = terminalView
        val found = if (query.isBlank() || view == null) null
            else com.termux.view.TerminalHighlights.find(view.mEmulator, query)
        findHighlights = found
        view?.setHighlights(found?.takeIf { it.size() > 0 })
        found?.takeIf { it.size() > 0 }?.let { view?.scrollHistoryToRow(it.rowAt(it.current())) }
    }
    /** Older rows were prepended: search again but stay on the match the user is at. */
    val refreshFind: () -> Unit = {
        val view = terminalView
        val previous = findHighlights?.takeIf { it.size() > 0 }
        if (findOpen && view != null && findQuery.isNotBlank()) {
            val found = com.termux.view.TerminalHighlights.find(view.mEmulator, findQuery)
            val keep = previous?.let { old ->
                val row = old.rowAt(old.current())
                val column = old.startColumnAt(old.current())
                (0 until found.size()).firstOrNull { found.rowAt(it) == row && found.startColumnAt(it) == column }
            }
            val next = if (keep != null) found.withCurrent(keep) else found
            findHighlights = next
            view.setHighlights(next.takeIf { it.size() > 0 })
            // Only jump when this page produced the first match.
            if (previous == null && next.size() > 0) view.scrollHistoryToRow(next.rowAt(next.current()))
        }
    }
    val stepFind: (Int) -> Unit = { delta ->
        val view = terminalView
        val next = findHighlights?.takeIf { it.size() > 0 }?.let { it.withCurrent(it.current() + delta) }
        if (next != null && view != null) {
            findHighlights = next
            view.setHighlights(next)
            view.scrollHistoryToRow(next.rowAt(next.current()))
        }
    }
    val openFind: () -> Unit = {
        terminalView?.setHoldRowsOnShrink(true)
        terminalView?.setHistoryPinned(true)
        findOpen = true
        hideKeyboard()
        // Find works on the whole scrollback, so it opens the snapshot first and
        // then pages back (up to 20 000 rows), searching again after each page.
        history.openSnapshot(onShown = {
            if (findQuery.isNotBlank()) runFind(findQuery)
            history.loadAllOlder(onExtended = { refreshFind() })
        })
    }

    // PASTE replaces what the composer used to do for long input: the clip
    // goes out as one bracketed paste so the shell/TUI sees it as a paste, not
    // typing. Reading the clip needs a focused window on Android 10+, which is
    // exactly when this bar is on screen.
    val pasteFromClipboard: () -> Unit = {
        val view = terminalView
        if (view != null) {
            val manager = view.context
                .getSystemService(android.content.Context.CLIPBOARD_SERVICE)
                as? android.content.ClipboardManager
            // ClipDescription.coerceToText is not in the public android.jar;
            // ClipData.Item.coerceToText is, and it also handles URI/html clips.
            val text = manager?.primaryClip
                ?.takeIf { it.itemCount > 0 }
                ?.getItemAt(0)
                ?.coerceToText(view.context)
                ?.toString()
            if (text.isNullOrEmpty()) {
                android.widget.Toast.makeText(view.context, sessionContext.getString(R.string.clipboard_empty), android.widget.Toast.LENGTH_SHORT).show()
            } else {
                scope.launch {
                    runCatching { repository.paste(terminal.id, text, trailingEnter = false) }
                        .onFailure { error -> attachError = error.message }
                }
            }
        }
    }

    // ⌘ 랫치는 PTY 바이트로 표현 불가라 전송에 아무것도 더하지 않는다. 대신
    // 조합이 나간 시점에 한 번 알려준다 — 조용히 무시되면 사용자는 누락으로 착각한다.
    val notifyCmdIgnored: (android.content.Context) -> Unit = { context ->
        android.widget.Toast.makeText(
            context,
            sessionContext.getString(R.string.terminal_cmd_unsupported),
            android.widget.Toast.LENGTH_SHORT,
        ).show()
    }

    // item #5: one place encodes a bar/jog key with the current latches.
    val sendExtraKey: (ExtraKey) -> Unit = { key ->
        val view = terminalView
        val bytes = extraKeyBytes(key, extraLatch.control, extraLatch.alt, extraLatch.shift)
        val session = view?.getTermSession()
        if (session != null && bytes.isNotEmpty()) {
            session.write(bytes, 0, bytes.size)
            if (extraLatch.cmd) notifyCmdIgnored(view.context)
        }
    }
    // 커스텀 키(WON-221): 등록된 수식과 랫치를 합쳐 한 글자/특수키를 인코딩한다.
    // 터미널 스트림에는 cmd(META)를 표현할 방법이 없어 무시된다 — 조합이 필요하면
    // 화면연결 쪽을 쓴다.
    val sendCustomKey: (CustomToolbarKey) -> Unit = { key ->
        val view = terminalView
        val session = view?.getTermSession()
        if (session != null) {
            val ctrl = extraLatch.control || key.modifiers and CustomToolbarKey.CTRL != 0
            val alt = extraLatch.alt || key.modifiers and CustomToolbarKey.ALT != 0
            val shift = extraLatch.shift || key.modifiers and CustomToolbarKey.SHIFT != 0
            val bytes = key.special?.let { customSpecialKeyBytes(it, ctrl, alt, shift) }
                ?: key.char?.firstOrNull()?.let { customKeyBytes(it, ctrl, alt, shift) }
                ?: ByteArray(0)
            if (bytes.isNotEmpty()) {
                session.write(bytes, 0, bytes.size)
                if (extraLatch.cmd || key.modifiers and CustomToolbarKey.META != 0) {
                    notifyCmdIgnored(view.context)
                }
            }
        }
    }
    val density = androidx.compose.ui.platform.LocalDensity.current
    val textSizePx = with(density) { textSizeSp.sp.toPx() }.toInt()

    /*
     * 변경 전 정책 - session controller attach effect가 terminal.id만 key로 삼았다.
     * Host 재시작 뒤 repository sender가 새 transport에 붙어도 같은 session 화면은
     * effect를 다시 실행하지 않아 NO_CONTROLLER/transport-not-attached 상태에 남았다.
     * 변경 후 정책 - attach/detach마다 변하는 transportEpoch를 key에 포함하고, sender가
     * 실제로 attached일 때만 frame stream/controller attach를 다시 수행한다.
     * 변경 이유 - Host restart 첫 연결도 앱 재시작과 같은 fresh controller lifecycle을
     * 가져야 한다.
     * 영향 범위 - visible terminal session의 reconnect만. 정상 첫 attach, hub 목록,
     * terminal persistence와 PTY lifecycle은 유지된다.
     */
    LaunchedEffect(terminal.id, transportState.transportEpoch) {
        val expectedEpoch = transportState.transportEpoch
        attachedOnce = false
        if (!transportState.attached) return@LaunchedEffect
        runCatching { repository.startFrameStream() }
        // 세션 진입 attach는 항상 takeover=true.
        // 런타임(herdr) 로그로 확인: 종료 시 terminal.release가 도달하지 않으면
        // 이전 컨트롤러가 남고, takeover 없는 재attach는 런타임이 조용히
        // 무시해(성공 응답만 반환) PTY 출력 라우팅이 옛 브리지에 묶인 채로
        // 입력만 새 세션으로 전달 → 반향 없는 "입력 안됨". takeover=true는
        // 항상 자기 연결의 브리지로 라우팅을 재확보한다.
        // 크기는 폰이 지금 보여 주는 grid(visibleGrid), 범위 밖이면 목록 크기.
        val (attachColumns, attachRows) = visibleGrid() ?: (terminal.cols to terminal.rows)
        runCatching {
            repository.attach(terminal.id, mode = "control", takeover = true, cols = attachColumns, rows = attachRows)
        }.onSuccess {
            if (repository.state.value.attached && repository.state.value.transportEpoch == expectedEpoch) {
                controllerLostReason = null
                attachError = null
            }
            // Frames skipped while this terminal was off screen: the Mac answers a repeat
            // attach from its cache without a new snapshot, so ask for one.
            repository.refreshIfStale(terminal.id)
        }.onFailure { error ->
            // A tab switch cancels this effect on the same connection: not an error to show.
            if (error is kotlinx.coroutines.CancellationException) throw error
            // LaunchedEffect cancellation and an old sender's SEND_FAILED are
            // reconnect state, not a controller error the user can act on.
            if (repository.state.value.attached && repository.state.value.transportEpoch == expectedEpoch) {
                if ((error as? TerminalRepository.TerminalCommandException)?.code == "CONTROLLER_BUSY") {
                    // 이전 attach의 컨트롤러가 아직 살아있는 경우(종료 시 해제
                    // 유실): 대화상자 대신 takeover attach 한 번으로 즉시
                    // 회복한다. 그래도 실패하면 그때 대화상자로 물어본다.
                    scope.launch {
                        val grid = visibleGrid()
                        runCatching { repository.attach(terminal.id, mode = "control", takeover = true, cols = grid?.first, rows = grid?.second) }
                            .onSuccess {
                                controllerLostReason = null
                                attachError = null
                            }
                            .onFailure { needsTakeover = true }
                    }
                } else {
                    attachError = error.message
                }
            }
        }
        attachedOnce = true
    }

    /*
     * 세션 화면을 띄운 채 홈(백그라운드)에 갔다가 돌아왔을 때의 재연결 경로.
     * 변경 전 정책 - 재연결 진입점은 허브의 당겨서 새로고침(WON-218)뿐이었다.
     * 백그라운드에서 연결이 죽고 자동 재시도까지 소진되면, 돌아온 세션 화면은
     * 입력 없는 정지 화면이었고 사용자는 뒤로 나가 쉘을 다시 골라야 했다.
     * 변경 후 정책 - ON_RESUME에서 terminal transport가 떨어져 있으면 기기
     * 재연결을 요청한다. MainContent의 terminalReconnectRequested 가드가 이미
     * 진행 중인 연결/재시도와 겹치는 요청은 무시하므로 이중 dial은 생기지 않는다.
     * 영향 범위 - 세션 화면 복귀 시점의 재연결 트리거만. 허브의 새로고침,
     * 자동 재연결(scheduleAutoReconnect) 정책과 세션 attach lifecycle은 그대로다.
     *
     * 변경 전 정책(2) - 연결이 살아 있으면 복귀해도 아무것도 하지 않아, 백그라운드 동안
     *   놓친 프레임이나 빼앗긴 컨트롤러 때문에 화면이 옛 상태로 멈춰 있을 수 있었다.
     * 변경 후 정책(2) - 화면이 한 번 멈췄다(ON_PAUSE) 돌아온 경우, 연결이 살아 있으면
     *   terminal.resync로 새 전체 화면을 받는다. 기록 스냅샷은 닫고 라이브로 돌아간다.
     * 변경 이유(2) - 터미널 워크스페이스로 바로 복귀하면 자동으로 새로고침돼야 한다.
     * 영향 범위(2) - 복귀 시 resync 한 번. attach(takeover)는 다시 보내지 않아 컨트롤러
     *   경합은 생기지 않는다. 첫 진입(ON_PAUSE 없이 받은 ON_RESUME)은 건너뛴다.
     *
     * 변경 후 정책(3) - resync 전에 폰 grid로 terminal.resize를 먼저 보낸다(visibleGrid 참고).
     *   resync는 Host가 기억한 크기로 bridge를 다시 열어 pane을 그 크기로 맞추므로, 그 값을
     *   먼저 폰 크기로 바꿔 둔다. grid가 범위 밖이면 resize 없이 기존처럼 resync만 한다.
     */
    val latestReconnectDevice by rememberUpdatedState(onReconnectDevice)
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(terminal.id, lifecycleOwner) {
        var pausedSinceEntry = false
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE) pausedSinceEntry = true
            if (event == Lifecycle.Event.ON_RESUME && !repository.state.value.attached) {
                latestReconnectDevice()
            } else if (event == Lifecycle.Event.ON_RESUME && pausedSinceEntry && attachedOnce) {
                pausedSinceEntry = false
                terminalView?.exitHistory()
                scope.launch {
                    visibleGrid()?.let { (columns, rows) ->
                        runCatching { repository.resize(terminal.id, columns, rows) }
                            .onFailure { error -> android.util.Log.w("BeamLinkTerminal", "resume resize failed: $error") }
                    }
                    runCatching { repository.resync(terminal.id) }
                        .onFailure { error -> android.util.Log.w("BeamLinkTerminal", "resume resync failed: $error") }
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // In view = RESUMED and attached to this Mac (SessionViewing). addObserver replays ON_RESUME,
    // so opening the session, returning to it and a new connection each enter exactly once.
    val viewedMac = transportState.hostFingerprint?.takeIf { transportState.attached }
    DisposableEffect(terminal.id, viewedMac, transportState.transportEpoch, lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (viewedMac == null) return@LifecycleEventObserver
            if (event == Lifecycle.Event.ON_RESUME) {
                SessionViewing.enter(sessionContext, terminal.id, viewedMac)
                scope.launch { AgentSeen.send(repository, terminal.id) }
            } else if (event == Lifecycle.Event.ON_PAUSE) {
                SessionViewing.leave(terminal.id, viewedMac)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            if (viewedMac != null) SessionViewing.leave(terminal.id, viewedMac)
        }
    }

    // A refused input is now visible instead of looking like a dead keyboard.
    DisposableEffect(terminal.id) {
        // #6: the real choke point — every chunk that leaves the phone has spent
        // the armed modifiers, whether it came from the soft keyboard or a cap.
        repository.onInputConsumed = { extraLatch.consume() }
        /*
         * 변경 전 정책 - 거절된 입력을 터미널 구분 없이 모아, 회복 뒤 지금 보이는 터미널로
         *   큐 밖에서 재전송했다. 회복이 실패하거나 재연결로 넘어가도 바이트가 남아 다음 거절
         *   때 함께 나갔다.
         * 변경 후 정책 - 입력을 친 터미널별로 모아 그 터미널에만, 입력 큐를 타고 재전송한다.
         *   회복이 실패하거나 재연결하면 버린다. 재연결한 뒤에는 Mac이 이미 받았을 수도 있다.
         * 변경 이유 - A에서 친 승인용 y가 B의 에이전트로 가거나, 한참 지난 입력이 뒤늦게
         *   실행되면 안 된다.
         * 영향 범위 - 입력 거절 회복 경로만. 다른 탭에서 거절된 입력도 그 터미널의 컨트롤을
         *   회복하고, 오류 표시는 보이는 터미널 것만 한다.
         *
         * 변경 전 정책(2) - 거절되는 즉시 "컨트롤러 해제됨"을 띄웠다가 회복되면 지웠다. 문구가 터미널
         *   행 수를 바꿔 resize까지 나갔다.
         * 변경 후 정책(2) - 회복에 실패했을 때만 띄운다.
         * 변경 이유(2) - 자동으로 회복되는 일은 사용자가 알 필요가 없다.
         * 영향 범위(2) - 이 문구의 표시 시점만. 회복과 재전송은 그대로다.
         */
        // 거절로 유실된 입력 바이트. 회복 attach가 끝나면 그대로 재전송한다 —
        // 진입·브리지 재건 창에 타이핑한 특수키(Ctrl+C 등)가 살아난다. 수정
        // 플래그는 큐잉 시점에 이미 바이트에 인코딩돼 있으므로 재전송만으로 충분.
        val pendingReplay = java.util.concurrent.ConcurrentHashMap<String, ByteArray>()
        val recovering = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
        repository.onInputRejected = { rejectedId, code, message, droppedBytes ->
            val visible = rejectedId == terminal.id
            pendingReplay.merge(rejectedId, droppedBytes) { held, more -> held + more }
            if (recovering.add(rejectedId)) {
                scope.launch {
                    if (code in RecoverableInputCodes) {
                        // 컨트롤러 계열(NO_CONTROLLER/CONTROLLER_STALE 등): 같은
                        // 연결에서 takeover attach로 회복한다.
                        val grid = if (visible) visibleGrid() else null
                        runCatching { repository.attach(rejectedId, mode = "control", takeover = true, cols = grid?.first, rows = grid?.second) }
                            .onSuccess {
                                if (visible) controllerLostReason = null
                                pendingReplay.remove(rejectedId)?.let { repository.replayInput(rejectedId, it) }
                            }
                            .onFailure { error ->
                                pendingReplay.remove(rejectedId)
                                if (visible) {
                                    controllerLostReason = "$code: $message"
                                    attachError = error.message
                                }
                            }
                    } else {
                        // 전송 계열(SEND_FAILED, not attached, TIMEOUT 등): 연결
                        // 자체가 반쯤 죽은 상태다. 기존 연결을 끊고 터미널 전용으로
                        // 재연결하는 풀 사이클(수동 "땡겨서 재연결"과 동일 경로)을
                        // 자동으로 돌려 입력 가능 상태까지 복구한다.
                        pendingReplay.clear()
                        controllerLostReason = null
                        onReconnectDevice()
                    }
                    recovering.remove(rejectedId)
                }
            }
        }
        // The visible terminal's control link closed: take it back so its screen keeps
        // moving without waiting for a keystroke to be refused. At most one try per
        // interval, so a link that keeps dying cannot loop.
        var lastControlRecoveryAt = Long.MIN_VALUE / 2
        repository.onControllerLost = { lostId ->
            val now = android.os.SystemClock.elapsedRealtime()
            if (lostId == terminal.id && now - lastControlRecoveryAt >= CONTROL_RECOVERY_INTERVAL_MS && recovering.add(lostId)) {
                lastControlRecoveryAt = now
                scope.launch {
                    val grid = visibleGrid()
                    runCatching { repository.attach(lostId, mode = "control", takeover = true, cols = grid?.first, rows = grid?.second) }
                        .onSuccess {
                            controllerLostReason = null
                            // An input refused while this ran is waiting for the same result.
                            pendingReplay.remove(lostId)?.let { repository.replayInput(lostId, it) }
                        }
                        .onFailure { error ->
                            pendingReplay.remove(lostId)
                            android.util.Log.w("BeamLinkTerminal", "control recovery failed for $lostId: $error")
                        }
                    recovering.remove(lostId)
                }
            }
        }
        onDispose {
            repository.onInputRejected = null
            repository.onInputConsumed = null
            repository.onControllerLost = null
        }
    }

    /*
     * 변경 전 정책 - 연결이 끊긴 순간부터 빨간 안내를 터미널 위 레이아웃에 넣었다. 자동 재연결로
     *   몇 초 만에 낫는 경우에도 깜빡였고, 문구가 행 수를 바꿔 terminal.resize가 나가 TUI가 다시
     *   그려졌다.
     * 변경 후 정책 - 8초 넘게 끊겨 있을 때만, 터미널 위에 겹쳐서 보여 준다. 상단 재연결 버튼은
     *   지금처럼 끊기자마자 보인다.
     * 변경 이유 - 사용자 보고: 연결할 때마다 빨간 오류가 잠깐 떴다 사라진다. 자동 재연결은 약
     *   5초 걸렸다(에뮬레이터+VM 측정).
     * 영향 범위 - 이 안내의 시점과 위치만. 재연결 동작과 터미널 크기 판정은 그대로다.
     */
    var showDisconnectedNotice by remember { mutableStateOf(false) }
    LaunchedEffect(transportState.attached) {
        showDisconnectedNotice = false
        if (!transportState.attached) {
            delay(DISCONNECTED_NOTICE_DELAY_MS)
            showDisconnectedNotice = true
        }
    }

    // Entering a session starts the estimate at the live edge; the Host's value
    // (terminal.scrolledUp) still shows the button for a pane left scrolled up.
    LaunchedEffect(terminal.id) { hostScrolledUpLines = 0 }
    // The Host saw the viewport reach the newest row (scrolled back, typed, the
    // bottom action, or a TUI exiting to the shell): drop the drag estimate too.
    LaunchedEffect(terminal.id, terminal.scrolledUp) {
        if (terminal.scrolledUp == false) hostScrolledUpLines = 0
    }

    // 세션 종료 시 뷰만 떼고 terminal.release는 보내지 않는다.
    // 런타임/호스트 로그로 확인: 뒤로가기→재진입에서 release와 재attach가
    // 컨트롤 스트림에 동시에 올라 순서가 뒤바뀌면, 먼저 도착한 재attach가 만든
    // 새 컨트롤러를 늦게 도착한 release가 죽여 입력이 폐기됐다(첫 진입은
    // 정상, 재진입만 입력 안 됨). 진입 attach는 이미 takeover=true로 옛
    // 컨트롤러를 교체하고, 새 연결은 connectionTookOver의 release_all이
    // 정리하므로 세션 단위 release는 불필요하다. PTY는 guide §37대로 계속
    // 산다(컨트롤러와 무관).
    DisposableEffect(terminal.id) {
        onDispose {
            engine.view = null
            engine.releaseDecodedImages()
        }
    }

    /*
     * 변경 전 정책 - 터미널 테마는 터미널 영역(배경·글자·ANSI)에만 적용됐고, 상단 바·탭·
     *   하단 키 바·시스템 바는 앱 기본 색 그대로였다.
     * 변경 후 정책 - 상단 바, 세션 탭, 찾기 바, 하단 키 바(조그·키보드 버튼 포함), 상태바/
     *   내비게이션 바 영역까지 같은 테마의 배경·글자색에서 뽑은 색으로 그린다.
     * 변경 이유 - 테마를 바꾸면 헤더·푸터까지 화면 전체가 같이 바뀌어야 한다.
     * 영향 범위 - 세션 화면의 색만. 허브·다른 화면과 배치·동작은 그대로다.
     */
    Scaffold(
        containerColor = chrome.background,
        contentColor = chrome.content,
        topBar = {
            TopAppBar(
                colors = androidx.compose.material3.TopAppBarDefaults.topAppBarColors(
                    containerColor = chrome.background,
                    scrolledContainerColor = chrome.background,
                    titleContentColor = chrome.content,
                    navigationIconContentColor = chrome.content,
                    actionIconContentColor = chrome.content,
                ),
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Filled.ExpandMore,
                            contentDescription = stringResource(R.string.session_switch),
                            modifier = Modifier.size(28.dp).clickableCard(onOpenSwitcher),
                        )
                        Spacer(Modifier.width(4.dp))
                        Column {
                            Text(
                                terminal.displayName,
                                style = MaterialTheme.typography.titleSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                StatusDot(terminal.status)
                                Spacer(Modifier.width(4.dp))
                                Text(
                                    listOfNotNull(
                                        stringResource(R.string.session_restarted).takeIf { terminal.restoredWithoutProcess },
                                        terminal.agent?.replaceFirstChar { it.uppercase() },
                                        terminal.status.label(),
                                    ).joinToString(" · "),
                                    fontSize = 11.sp,
                                    color = chrome.muted,
                                )
                            }
                        }
                    }
                },
                navigationIcon = {
                    IconButton(onClick = { hideKeyboard(); onBack() }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.session_list))
                    }
                },
                actions = {
                    /*
                     * 변경 전 정책 - 검색·파일 탐색기·워크트리·Git 아이콘이 상단 바 우측에
                     *   나란히 붙어 있었다.
                     * 변경 후 정책 - 그 4개는 더보기(⋮) 메뉴 액션 아이템으로 옮기고, 상단 바
                     *   우측엔 재연결(transport 끊김 때만)과 더보기만 남는다. 이전 기록·테마와
                     *   같은 자리에 들어가 동작은 그대로다.
                     * 변경 이유 - 터미널 우측 버튼들을 메뉴 액션 아이템으로 옮기라는 요구.
                     * 영향 범위 - 세션 화면 상단 바 배치만. 시트·찾기 동작 자체는 불변.
                     */
                    // transport가 떨어진 세션 화면의 유일한 수동 재연결 진입점.
                    // 이전에는 허브로 뒤로 나가 당겨서 새로고침(WON-218)해야 했다.
                    // MainContent가 lastConnected 정보로 터미널 전용 재연결을 다시 건다.
                    if (!transportState.attached) {
                        IconButton(onClick = onReconnectDevice) {
                            Icon(Icons.Filled.Refresh, contentDescription = stringResource(R.string.reconnect))
                        }
                    }
                    Box {
                        IconButton(onClick = { showMoreMenu = true }) {
                            Icon(Icons.Filled.MoreVert, contentDescription = stringResource(R.string.more_options))
                        }
                        androidx.compose.material3.DropdownMenu(
                            expanded = showMoreMenu,
                            onDismissRequest = { showMoreMenu = false },
                        ) {
                            androidx.compose.material3.DropdownMenuItem(
                                text = { Text(stringResource(R.string.terminal_find)) },
                                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                                onClick = {
                                    showMoreMenu = false
                                    openFind()
                                },
                            )
                            androidx.compose.material3.DropdownMenuItem(
                                text = { Text(stringResource(R.string.file_explorer_title)) },
                                leadingIcon = { Icon(Icons.Filled.FolderOpen, contentDescription = null) },
                                onClick = {
                                    showMoreMenu = false
                                    hideKeyboard()
                                    activeTool = TerminalToolSheet.FILES
                                },
                            )
                            androidx.compose.material3.DropdownMenuItem(
                                text = { Text(stringResource(R.string.worktrees)) },
                                leadingIcon = { Icon(Icons.Filled.AccountTree, contentDescription = null) },
                                onClick = {
                                    showMoreMenu = false
                                    hideKeyboard()
                                    activeTool = TerminalToolSheet.WORKTREES
                                },
                            )
                            androidx.compose.material3.DropdownMenuItem(
                                text = { Text("Git") },
                                leadingIcon = { Icon(Icons.Filled.Source, contentDescription = null) },
                                onClick = {
                                    showMoreMenu = false
                                    hideKeyboard()
                                    activeTool = TerminalToolSheet.GIT
                                },
                            )
                            HorizontalDivider(color = chrome.muted.copy(alpha = 0.3f))
                            androidx.compose.material3.DropdownMenuItem(
                                text = { Text(stringResource(R.string.terminal_history_load)) },
                                leadingIcon = { Icon(Icons.Filled.History, contentDescription = null) },
                                onClick = {
                                    showMoreMenu = false
                                    hideKeyboard()
                                    history.openSnapshot()
                                },
                            )
                            androidx.compose.material3.DropdownMenuItem(
                                text = { Text(stringResource(R.string.terminal_theme)) },
                                leadingIcon = { Icon(Icons.Filled.Palette, contentDescription = null) },
                                onClick = {
                                    showMoreMenu = false
                                    hideKeyboard()
                                    showThemeSheet = true
                                },
                            )
                        }
                    }
                },
            )
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            if (tabs.isNotEmpty()) {
                SessionTabStrip(
                    tabs = tabs,
                    currentId = terminal.id,
                    chrome = chrome,
                    onSelect = { id -> if (id != terminal.id) pager.slideTo(id) },
                    onNew = onNewTab,
                    onClose = onCloseTab,
                )
            }
            attachError?.let {
                Text(stringResource(R.string.terminal_connection_error, it), color = StatusBlockedColor, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 12.dp))
            }
            controllerLostReason?.let {
                Text(stringResource(R.string.terminal_control_lost, it), color = StatusWorkingColor, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 12.dp))
            }
            /*
             * 변경 전 정책 - 찾기 바를 터미널 위에 겹쳐 띄워 첫 몇 줄을 가렸다(PTY 크기를 바꾸지
             *   않으려고 겹쳤다).
             * 변경 후 정책 - 찾기 바를 터미널 위에 쌓아 터미널을 아래로 민다. 그 사이 TerminalView는
             *   행 수를 유지하고(setHoldRowsOnShrink) 내용을 들어 올려 그리므로 Mac PTY 크기는
             *   바뀌지 않고 스냅샷도 닫히지 않는다.
             * 변경 이유 - 찾기 영역이 터미널을 가린다는 피드백.
             * 영향 범위 - 찾기 바가 열려 있는 동안의 배치만. 닫으면 원래 높이로 돌아간다.
             */
            if (findOpen) {
                TerminalFindBar(
                    theme = theme,
                    query = findQuery,
                    onQueryChange = { query ->
                        findQuery = query
                        runFind(query)
                    },
                    matchCount = findHighlights?.size() ?: 0,
                    currentIndex = findHighlights?.current() ?: -1,
                    loading = !historyShowing,
                    onPrevious = { stepFind(-1) },
                    onNext = { stepFind(1) },
                    onClose = {
                        findOpen = false
                        findHighlights = null
                        terminalView?.setHighlights(null)
                    },
                )
            }
            // Hold the grid before the bar's layout pass shrinks the terminal, and keep the
            // snapshot open while find is (scrolling to its bottom must not leave it).
            SideEffect {
                terminalView?.setHoldRowsOnShrink(findOpen)
                terminalView?.setHistoryPinned(findOpen)
            }
            Box(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .background(chrome.background)
                    .clipToBounds()
                    .onSizeChanged { pager.width = it.width.toFloat() },
            ) {
                // Neighbour tabs ride beside the current one while it is dragged or sliding.
                if (pager.active) {
                    pager.left?.let { info ->
                        TerminalPreviewPane(
                            repository, info, theme, chrome, textSizePx,
                            Modifier.fillMaxSize().graphicsLayer { translationX = pager.offset.value - pager.width },
                        )
                    }
                    pager.right?.let { info ->
                        TerminalPreviewPane(
                            repository, info, theme, chrome, textSizePx,
                            Modifier.fillMaxSize().graphicsLayer { translationX = pager.offset.value + pager.width },
                        )
                    }
                }
                key(terminal.id) {
                    AndroidView(
                        factory = { context ->
                            /*
                             * 변경 전 정책 - 터미널 표면을 탭하면(드래그가 아닌 ACTION_UP) 키보드를
                             *   올렸다. TUI에서 버튼·목록을 누르려 해도 키보드가 먼저 올라와 화면을
                             *   가렸고, 탭은 클릭으로 전달되지 않았다.
                             * 변경 후 정책 - 탭은 키보드를 올리지 않는다. 짧은 탭은 셀 좌표로 Mac에
                             *   보내 pane이 마우스를 받을 때만 클릭이 되고(terminal.touch_tap), 키보드는
                             *   하단 툴바의 키보드 버튼으로만 열고 닫는다.
                             * 변경 이유 - TUI 터치 클릭이 동작해야 하고 키보드는 명시적으로 열어야 한다.
                             * 영향 범위 - 세션 화면의 탭 동작과 키보드 표시 방법. 롱프레스 선택, 드래그
                             *   스크롤, 하드웨어 키보드 입력은 그대로다.
                             */
                            TerminalView(context, null).apply {
                                setBackgroundColor(theme.background)
                                // The vendored TerminalView never sets focusability on
                                // itself (termux-app does it from its activity layout),
                                // and a plain View is not focusable in touch mode — so
                                // requestFocus() returned false and the IME refused to
                                // open for the raw input path. Without these two lines
                                // the terminal simply cannot be typed into.
                                isFocusable = true
                                isFocusableInTouchMode = true
                            }
                        },
                        update = { view ->
                            if (terminalView !== view) {
                                terminalView = view
                                engine.view = view
                                engine.setClipboard(view.context)
                                view.setTerminalViewClient(
                                    BeamLinkTerminalViewClient(
                                        repository = repository,
                                        terminalId = terminal.id,
                                        scope = scope,
                                        latch = extraLatch,
                                        onControllerLost = { reason -> controllerLostReason = reason },
                                        history = history,
                                        historyModeListener = { showing ->
                                            historyShowing = showing
                                            if (!showing) {
                                                // Matches were found in the snapshot rows.
                                                findHighlights = null
                                                findOpen = false
                                            }
                                        },
                                        onDrag = { dx -> pager.drag(dx) },
                                        onDragEnd = { dx, velocityX -> pager.release(dx, velocityX) },
                                        onFontStep = { step ->
                                            val next = (textSizeSp.toInt() + step).coerceIn(
                                                com.getbeamlink.storage.TERMINAL_FONT_SIZE_MIN_SP,
                                                com.getbeamlink.storage.TERMINAL_FONT_SIZE_MAX_SP,
                                            )
                                            if (next != textSizeSp.toInt()) {
                                                textSizeSp = next.toFloat()
                                                latestFontSizeChange(next)
                                            }
                                        },
                                        onPasteShortcut = { pasteFromClipboard() },
                                        onScrollApplied = { delta ->
                                            // Net movement: dragging back down cancels what went up.
                                            hostScrolledUpLines = (hostScrolledUpLines + delta).coerceAtLeast(0)
                                        },
                                    ),
                                )
                                TerminalThemes.apply(theme, engine.session.emulator)
                                view.attachSession(engine.session)
                                view.setTextSize(textSizePx)
                                /* 터미널 한글 자간 고정: D2Coding(한글 2셀 monospace)으로 고정. 변경 전 정책 - Typeface.MONOSPACE 기본값(기기별 한글 글리프 폭이 달라 2셀 stretch 시 여백으로 보임). 변경 후 정책 - 번들 D2Coding Regular 고정, setTextSize 뒤 적용(setTypeface가 mRenderer 재생성 시 mTextSize를 읽어 NPE 방지). 영향 범위 - 터미널 화면 렌더링 전체. */
                                runCatching {
                                    ResourcesCompat.getFont(view.context, R.font.d2coding_regular)?.let { view.setTypeface(Typeface.create(it, Typeface.NORMAL)) }
                                }
                                engine.session.setGridChangeListener { columns, rows ->
                                    // Real coalescing (guide §32): every grid
                                    // change cancels the pending send, so a
                                    // keyboard animation's dozens of frames
                                    // collapse into ONE resize with the final
                                    // size, emitted after it settles.
                                    // 칸 픽셀 크기도 함께 알린다(Mac 런타임의 kitty 그림 크기).
                                    engine.session.emulator?.let { emulator ->
                                        repository.cellPixels = emulator.cellWidthPixels to emulator.cellHeightPixels
                                    }
                                    resizeJob?.cancel()
                                    resizeJob = scope.launch {
                                        delay(280)
                                        // 거절(예: 옛 런타임의 20행 하한)을 삼키면 터미널이 이전 크기로 남는 까닭이 안 보인다.
                                        runCatching { repository.resize(terminal.id, columns, rows) }
                                            .onFailure { error -> android.util.Log.w("BeamLinkTerminal", "resize ${columns}x$rows failed: $error") }
                                    }
                                }
                                // 진입 시 키보드 자동 상승 금지(요구): 세션을
                                // 열자마자 IME가 올라오면 화면 대부분이 가려진다.
                                // 키보드는 하단 툴바의 키보드 버튼으로만 올린다.
                            }
                            // 핀치로 바뀐 글자 크기 반영. setTextSize는 현재 서체를
                            // 유지한 채 렌더러만 바꾸고 그리드를 다시 계산한다.
                            if (view.getTextSizePx() != textSizePx) view.setTextSize(textSizePx)
                        },
                        modifier = Modifier.fillMaxSize().graphicsLayer { translationX = pager.offset.value },
                    )
                }
                if (!sawFirstFrame) {
                    // 첫 프레임 전까지 로딩으로 연결 상태를 알린다(WON-224 피드백).
                    Column(
                        modifier = Modifier.align(Alignment.Center),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        CircularProgressIndicator(color = Color(0xFF4DA3FF))
                        Text(
                            stringResource(R.string.status_connecting),
                            color = Color(0xFF8892A0),
                            fontSize = 12.sp,
                            modifier = Modifier.padding(top = 8.dp),
                        )
                    }
                }
                if (showDisconnectedNotice) {
                    Text(
                        stringResource(R.string.terminal_disconnected_notice),
                        color = StatusBlockedColor,
                        fontSize = 12.sp,
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .fillMaxWidth()
                            .background(chrome.background.copy(alpha = 0.9f))
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                    )
                }
                /*
                 * "맨 아래로" 버튼 표시 조건
                 *
                 * 변경 전 정책 - 위로 드래그한 적이 한 번이라도 있으면 버튼을 띄우고, 버튼을
                 *   누르기 전까지 유지했다. 다시 아래로 내려 최신 출력에 와도 남았고, Mac 등
                 *   다른 곳에서 스크롤한 pane이나 위를 본 채 들어온 세션에서는 뜨지 않았다.
                 * 변경 후 정책 - 최신 출력이 아닐 때에만 보인다. Host가 위치를 아는 pane(쉘
                 *   스크롤백)은 agent.status의 scrolledUp을 따르고, false가 오면 드래그
                 *   추정치도 0으로 맞춘다. 위치를 화면 안 프로그램이 쥔 TUI(scrolledUp=null)와
                 *   구버전 런타임은 이 폰 드래그의 순이동량(위 +, 아래 −, 0 하한)으로 판단한다.
                 * 변경 이유 - 사용자 요청(2026-11-03): "최신 출력이 아닐 때에만 보이면 된다".
                 * 영향 범위 - 버튼의 표시만. 누르면 하는 일(terminal.touch_scroll_bottom)과
                 *   로컬 스냅샷용 LIVE pill은 그대로다. TUI에서 앱의 맨 위를 넘겨 계속 올리면
                 *   추정치가 실제보다 커져, 내려온 뒤에도 남을 수 있다(버튼으로 해제).
                 */
                val awayFromLatest = terminal.scrolledUp == true || hostScrolledUpLines > 0
                if (awayFromLatest && !historyShowing) {
                    val goToBottomLabel = stringResource(R.string.terminal_go_to_bottom)
                    val scrolledUpLabel = stringResource(R.string.terminal_scrolled_up)
                    FilledIconButton(
                        onClick = {
                            scope.launch {
                                runCatching {
                                    repository.touchScrollToBottom(terminal.id)
                                }.onSuccess {
                                    hostScrolledUpLines = 0
                                }.onFailure { failure ->
                                    // Keep the affordance visible so a transient link/old Host
                                    // error does not strand the user above the real TUI bottom.
                                    attachError = failure.message ?: sessionContext.getString(R.string.terminal_go_to_bottom_failed)
                                }
                            }
                        },
                        colors = androidx.compose.material3.IconButtonDefaults.filledIconButtonColors(
                            containerColor = Color(0xE624303C),
                            contentColor = Color(0xFFDCE6F0),
                        ),
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(end = 10.dp, bottom = 10.dp)
                            .size(40.dp)
                            .semantics {
                                contentDescription = goToBottomLabel
                                stateDescription = scrolledUpLabel
                            },
                    ) {
                        Text("▼", fontSize = 15.sp)
                    }
                }
                if (scrolledUpRows > 0 || historyShowing) {
                    // A history snapshot is a still copy: the pill brings back the live screen.
                    LivePill(
                        modifier = Modifier.align(Alignment.BottomCenter).padding(10.dp),
                        onClick = { terminalView?.backToBottom() },
                    )
                }
                LaunchedEffect(theme, terminalView) {
                    val view = terminalView ?: return@LaunchedEffect
                    TerminalThemes.apply(theme, engine.session.emulator)
                    // A snapshot being shown takes the new colors too.
                    if (view.isShowingHistory()) view.mEmulator?.mColors?.reset()
                    view.setBackgroundColor(theme.background)
                    view.invalidate()
                }
                LaunchedEffect(terminalView) {
                    while (true) {
                        delay(250)
                        val view = terminalView
                        scrolledUpRows = view?.takeIf { !it.isScrolledToLiveBottom }?.getScrolledUpRows() ?: 0
                        if (engine.framesFed > 0) sawFirstFrame = true
                    }
                }
            }
            LiquidToolbar(
                slots = terminalLiquidSlots(
                    rows = toolbarLayoutRows(
                        catalog = TerminalToolbarCatalog,
                        customIds = customKeys.mapTo(mutableSetOf()) { it.id },
                        storedRows = toolbarRows,
                    ),
                    customKeysById = customKeys.associateBy { it.id },
                    latch = extraLatch,
                    onKey = { key ->
                        leaveHistory()
                        if (key == ExtraKey.PASTE) pasteFromClipboard() else sendExtraKey(key)
                    },
                    onCustomKey = { key ->
                        leaveHistory()
                        sendCustomKey(key)
                        extraLatch.consume()
                    },
                ),
                palette = toolbarPalette,
                jog = {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        TerminalKeyboardToggle(
                            palette = toolbarPalette,
                            onShow = raiseKeyboard,
                            onHide = hideKeyboard,
                        )
                        LiquidJogPad(
                            palette = toolbarPalette,
                            onDirection = { direction ->
                                leaveHistory()
                                sendExtraKey(direction.terminalExtraKey())
                            },
                            // 조그는 한 제스처: SHIFT+드래그가 한 번에 끝나면 안 된다.
                            onGestureBegan = { extraLatch.gestureHeld = true },
                            onGestureEnded = { extraLatch.gestureHeld = false },
                        )
                    }
                },
            )
        }
    }

    // Files/Worktrees/Git 시트는 모달 — 풀높이 세로 슬라이드업, 닫힐 때
    // 슬라이드다운.
    AnimatedContent(
        targetState = activeTool,
        transitionSpec = {
            if (targetState != null) NavigationTransitions.modalShow() else NavigationTransitions.modalDismiss()
        },
        label = "terminal_tool_transition",
    ) { tool ->
        if (tool != null) {
            TerminalToolActivity(
                tool = tool,
                repository = repository,
                downloadCoordinator = downloadCoordinator,
                terminal = terminal,
                onDismiss = { activeTool = null },
            )
        }
    }

    if (needsTakeover) {
        AlertDialog(
            onDismissRequest = { needsTakeover = false; onBack() },
            title = { Text(stringResource(R.string.terminal_takeover_title)) },
            text = { Text(stringResource(R.string.terminal_takeover_body)) },
            confirmButton = {
                Button(onClick = {
                    needsTakeover = false
                    scope.launch {
                        val grid = visibleGrid()
                        runCatching { repository.attach(terminal.id, mode = "control", takeover = true, cols = grid?.first, rows = grid?.second) }
                            .onFailure { attachError = it.message }
                    }
                }) { Text(stringResource(R.string.terminal_takeover_confirm)) }
            },
            dismissButton = { TextButton(onClick = { needsTakeover = false; onBack() }) { Text(stringResource(R.string.cancel)) } },
        )
    }

    if (showThemeSheet) {
        val projectThemeId = TerminalThemeStore.projectThemeId(sessionContext, projectPath)
        TerminalThemeSheet(
            current = theme,
            projectName = projectName,
            projectThemeId = projectThemeId,
            initialScope = if (projectPath != null && projectThemeId != null) ThemeScope.PROJECT else ThemeScope.DEFAULT,
            onPick = { pickedScope, picked ->
                if (pickedScope == ThemeScope.PROJECT && projectPath != null) {
                    TerminalThemeStore.setForProject(sessionContext, projectPath, picked)
                } else {
                    TerminalThemeStore.setDefault(sessionContext, picked)
                }
                theme = TerminalThemeStore.themeFor(sessionContext, projectPath)
            },
            onClearProject = {
                if (projectPath != null) TerminalThemeStore.setForProject(sessionContext, projectPath, null)
                theme = TerminalThemeStore.themeFor(sessionContext, projectPath)
            },
            onDismiss = { showThemeSheet = false },
        )
    }
}

/*
 * 변경 전 정책 - 세션 화면에는 터미널 하나만 보였고, 같은 그룹의 다른 터미널로 가려면
 *   허브로 돌아가거나 전환 시트를 열어야 했다.
 * 변경 후 정책 - 같은 폴더(워크트리)·프로젝트의 세션을 상단 탭으로 보여 준다. 탭을 누르거나
 *   터미널을 좌우로 스와이프하면 이웃 세션으로 바뀐다. 탭 순서는 생성 순이라 상태가 바뀌어도
 *   자리가 그대로다.
 * 변경 이유 - 그룹 안 터미널을 탭 기반으로 관리하고 스와이프로 전환하고 싶다는 요청.
 * 영향 범위 - 세션 화면 상단(세션이 2개 이상일 때만)과 가로 스와이프. 세션 전환은 기존
 *   selectedId 경로라 attach/detach 수명은 그대로다.
 */
@Composable
private fun SessionTabStrip(
    tabs: List<TerminalInfo>,
    currentId: String,
    chrome: TerminalChromeColors,
    onSelect: (String) -> Unit,
    onNew: () -> Unit,
    onClose: (TerminalInfo) -> Unit,
) {
    val scroll = rememberScrollState()
    val density = LocalDensity.current
    val selectedIndex = tabs.indexOfFirst { it.id == currentId }
    // Keep the current tab in view when paging moves past the edge.
    LaunchedEffect(selectedIndex) {
        if (selectedIndex >= 0) {
            val approxTabPx = with(density) { 120.dp.toPx() }
            scroll.animateScrollTo((approxTabPx * selectedIndex - approxTabPx).roundToInt().coerceAtLeast(0))
        }
    }
    Row(
        Modifier.fillMaxWidth().padding(start = 8.dp, end = 4.dp, top = 2.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            Modifier.weight(1f).horizontalScroll(scroll),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            tabs.forEach { info ->
                val selected = info.id == currentId
                val selectedLabel = stringResource(R.string.state_selected)
                val closeLabel = stringResource(R.string.session_tab_close, info.displayName)
                Row(
                    Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (selected) chrome.selectedTab else chrome.tab)
                        .clickableCard { onSelect(info.id) }
                        .padding(start = 10.dp, end = 2.dp)
                        .height(32.dp)
                        .semantics { stateDescription = if (selected) selectedLabel else "" },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    StatusDot(info.status)
                    Spacer(Modifier.width(6.dp))
                    Text(
                        info.displayName,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                        color = if (selected) chrome.content else chrome.muted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.widthIn(max = 132.dp),
                    )
                    // Close: the parent confirms first (it kills the session's processes).
                    Box(
                        Modifier
                            .size(28.dp)
                            .clip(CircleShape)
                            .clickable { onClose(info) }
                            .semantics { contentDescription = closeLabel },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            Icons.Filled.Close,
                            contentDescription = null,
                            tint = chrome.muted,
                            modifier = Modifier.size(14.dp),
                        )
                    }
                }
            }
        }
        IconButton(onClick = onNew, modifier = Modifier.size(36.dp)) {
            Icon(Icons.Filled.Add, contentDescription = stringResource(R.string.session_tab_new), tint = chrome.content, modifier = Modifier.size(20.dp))
        }
    }
}

/*
 * 변경 전 정책 - 탭 전환은 즉시 화면이 바뀌었고, 좌우 스와이프는 손을 뗀 뒤에야 판정해서
 *   중간 과정이 보이지 않았다.
 * 변경 후 정책 - 가로로 끄는 동안 터미널이 손가락을 따라 움직이고 양옆 탭의 마지막 화면이
 *   옆에 붙어 보인다(페이저). 30% 넘게 끌거나 빠르게 튕기면 이웃 탭으로 미끄러지고, 아니면
 *   제자리로 돌아온다. 탭을 눌러 멀리 있는 탭으로 갈 때도 그 탭이 옆에서 미끄러져 들어온다.
 *   양 끝에서는 고무줄처럼 덜 따라온다.
 * 변경 이유 - 탭 전환 시 페이저처럼 양옆 내용이 보이며 부드럽게 전환돼야 한다.
 * 영향 범위 - 세션 화면 터미널 영역의 가로 드래그와 탭 전환 애니메이션. 세션 전환 자체는
 *   기존 selectedId 경로(attach/release 수명 그대로)이고, 미리보기는 그리기만 한다.
 */
private class SessionPagerState(private val scope: kotlinx.coroutines.CoroutineScope) {
    val offset = androidx.compose.animation.core.Animatable(0f)
    var width by androidx.compose.runtime.mutableFloatStateOf(0f)
    /** Neighbour previews are composed only while paging. */
    var active by mutableStateOf(false)
        private set
    /** A tapped tab that is not adjacent slides in from this side (+1 = right). */
    private var incoming by mutableStateOf<Pair<TerminalInfo, Int>?>(null)

    var tabs: List<TerminalInfo> = emptyList()
    var currentId: String = ""
    var onSelect: (String) -> Unit = {}

    private val index get() = tabs.indexOfFirst { it.id == currentId }
    private val previous get() = index.takeIf { it > 0 }?.let { tabs[it - 1] }
    private val next get() = index.takeIf { it >= 0 }?.let { tabs.getOrNull(it + 1) }
    val left: TerminalInfo? get() = incoming?.takeIf { it.second < 0 }?.first ?: previous
    val right: TerminalInfo? get() = incoming?.takeIf { it.second > 0 }?.first ?: next

    fun drag(dx: Float) {
        active = true
        val edge = (dx < 0 && next == null) || (dx > 0 && previous == null)
        scope.launch { offset.snapTo(if (edge) dx * 0.25f else dx) }
    }

    fun release(dx: Float, velocityX: Float) {
        val w = width
        val target = when {
            w <= 0f -> 0
            next != null && (dx < -w * 0.3f || (velocityX < -PAGER_FLING_PX_S && dx < -w * 0.05f)) -> 1
            previous != null && (dx > w * 0.3f || (velocityX > PAGER_FLING_PX_S && dx > w * 0.05f)) -> -1
            else -> 0
        }
        when (target) {
            1 -> commit(next!!, 1)
            -1 -> commit(previous!!, -1)
            else -> scope.launch {
                offset.animateTo(0f, androidx.compose.animation.core.spring(stiffness = androidx.compose.animation.core.Spring.StiffnessMediumLow))
                active = false
            }
        }
    }

    /** Tab tap: slide the tapped session in from its side instead of cutting to it. */
    fun slideTo(id: String) {
        val target = tabs.indexOfFirst { it.id == id }
        if (target < 0 || index < 0 || width <= 0f) {
            onSelect(id)
            return
        }
        val direction = if (target > index) 1 else -1
        incoming = tabs[target] to direction
        active = true
        commit(tabs[target], direction)
    }

    private fun commit(target: TerminalInfo, direction: Int) {
        scope.launch {
            offset.animateTo(
                -direction * width,
                androidx.compose.animation.core.tween(240, easing = androidx.compose.animation.core.FastOutSlowInEasing),
            )
            onSelect(target.id)
        }
    }
}

/** Release speed (px/s) that pages even when the drag was short. */
private const val PAGER_FLING_PX_S = 1200f

/** A neighbour tab's last screen, drawn beside the current terminal while paging. */
@Composable
private fun TerminalPreviewPane(
    repository: TerminalRepository,
    info: TerminalInfo,
    theme: TerminalTheme,
    chrome: TerminalChromeColors,
    textSizePx: Int,
    modifier: Modifier,
) {
    val engine = remember(info.id) { repository.engineFor(info) }
    val context = LocalContext.current
    val typeface = remember {
        runCatching { ResourcesCompat.getFont(context, R.font.d2coding_regular)?.let { Typeface.create(it, Typeface.NORMAL) } }.getOrNull()
    }
    Box(modifier.background(chrome.background)) {
        AndroidView(
            factory = { ctx -> TerminalView(ctx, null).apply { isFocusable = false } },
            update = { view ->
                TerminalThemes.apply(theme, engine.session.emulator)
                view.setBackgroundColor(theme.background)
                view.showPreview(engine.session.emulator, textSizePx, typeface)
            },
            modifier = Modifier.fillMaxSize(),
        )
        if (engine.framesFed == 0L) {
            // Never opened on this phone yet: nothing to show but its name.
            Text(info.displayName, color = chrome.muted, modifier = Modifier.align(Alignment.Center))
        }
    }
}

/*
 * 변경 전 정책 - 터미널 안에서 글자를 찾는 기능이 없었다.
 * 변경 후 정책 - 상단 찾기 버튼이 스크롤백 스냅샷을 열고, 입력한 글자를 대소문자 구분 없이
 *   찾아 모두 표시한다. 위/아래 버튼으로 매치 사이를 오가며 그 줄로 스크롤한다.
 * 변경 이유 - 터미널 워크스페이스 찾기 기능 요청.
 * 영향 범위 - 세션 화면의 찾기 바. 줄바꿈(소프트 랩 포함)을 넘는 매치는 찾지 않는다.
 */
@Composable
private fun TerminalFindBar(
    modifier: Modifier = Modifier,
    theme: TerminalTheme,
    query: String,
    onQueryChange: (String) -> Unit,
    matchCount: Int,
    currentIndex: Int,
    loading: Boolean,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onClose: () -> Unit,
) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        delay(80)
        runCatching { focus.requestFocus() }
    }
    val chrome = theme.chrome()
    val inputLabel = stringResource(R.string.find_input)
    // Compact: one 40dp strip over the first terminal rows (it is overlaid, not stacked).
    Row(
        modifier
            .fillMaxWidth()
            .background(chrome.raised)
            .padding(start = 8.dp, end = 2.dp, top = 4.dp, bottom = 4.dp)
            .height(32.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        androidx.compose.foundation.text.BasicTextField(
            value = query,
            onValueChange = onQueryChange,
            singleLine = true,
            textStyle = LocalTextStyle.current.copy(fontSize = 13.sp, color = chrome.content),
            cursorBrush = androidx.compose.ui.graphics.SolidColor(chrome.content),
            keyboardActions = KeyboardActions(onSearch = { onNext() }, onDone = { onNext() }),
            keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                imeAction = androidx.compose.ui.text.input.ImeAction.Search,
            ),
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .focusRequester(focus)
                .semantics { contentDescription = inputLabel },
            decorationBox = { field ->
                Box(
                    Modifier
                        .fillMaxSize()
                        .clip(RoundedCornerShape(8.dp))
                        .background(chrome.content.copy(alpha = 0.08f))
                        .padding(horizontal = 10.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    if (query.isEmpty()) Text(stringResource(R.string.find), fontSize = 13.sp, color = chrome.muted)
                    field()
                }
            },
        )
        Text(
            when {
                loading -> "…"
                query.isBlank() -> ""
                matchCount == 0 -> "0"
                else -> "${currentIndex + 1}/$matchCount"
            },
            fontSize = 11.sp,
            color = chrome.muted,
            modifier = Modifier.padding(horizontal = 6.dp).widthIn(min = 28.dp),
        )
        val iconModifier = Modifier.size(32.dp)
        IconButton(onClick = onPrevious, enabled = matchCount > 0, modifier = iconModifier) {
            Icon(Icons.Filled.KeyboardArrowUp, contentDescription = stringResource(R.string.find_previous), tint = chrome.content, modifier = Modifier.size(20.dp))
        }
        IconButton(onClick = onNext, enabled = matchCount > 0, modifier = iconModifier) {
            Icon(Icons.Filled.KeyboardArrowDown, contentDescription = stringResource(R.string.find_next), tint = chrome.content, modifier = Modifier.size(20.dp))
        }
        IconButton(onClick = onClose, modifier = iconModifier) {
            Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.find_close), tint = chrome.content, modifier = Modifier.size(18.dp))
        }
    }
}

/** Toolbar button that opens or closes the soft keyboard (a terminal tap no longer does). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TerminalKeyboardToggle(
    palette: com.getbeamlink.ui.LiquidPalette,
    onShow: () -> Unit,
    onHide: () -> Unit,
) {
    val imeVisible = WindowInsets.isImeVisible
    val toggleLabel = stringResource(if (imeVisible) R.string.keyboard_hide else R.string.keyboard_show)
    val shape = RoundedCornerShape(12.dp)
    Box(
        Modifier
            .size(width = 44.dp, height = 44.dp)
            .clip(shape)
            .background(
                Brush.verticalGradient(
                    if (imeVisible) listOf(palette.accentTop, palette.accentBottom)
                    else listOf(palette.keyTop, palette.keyBottom),
                ),
            )
            .border(1.dp, if (imeVisible) palette.accentStroke else palette.keyStroke, shape)
            .clickable { if (imeVisible) onHide() else onShow() }
            .semantics {
                contentDescription = toggleLabel
            },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            if (imeVisible) Icons.Filled.KeyboardHide else Icons.Filled.Keyboard,
            contentDescription = null,
            tint = if (imeVisible) palette.accentLabel else palette.keyLabel,
            modifier = Modifier.size(22.dp),
        )
    }
}

@Composable
private fun LivePill(modifier: Modifier, onClick: () -> Unit) {
    Box(
        modifier
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.9f))
            .clickableCard(onClick)
            .padding(horizontal = 14.dp, vertical = 6.dp),
    ) {
        Text("↓ LIVE", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp)
    }
}

// MARK: - Extra keys (guide §27)

/** Byte encoding for a named key given the current ctrl/alt/shift latch.
 * Mirrors what a physical keyboard would emit (guide §19: encoding lives on the
 * client only for plain keys; app cursor-mode awareness is host-side).
 *
 * 변경 전 정책 - ctrl/alt 랫치만 있었고 방향·home·end·pg*는 항상 무수정 CSI였다.
 * 변경 후 정책 - shift 랫치가 추가돼 수정자가 걸리면 xterm 형식
 * `CSI 1;<mod>…`(PgUp/PgDn은 `CSI <num>;<mod>~`)으로 보내고, TAB+shift는
 * backtab(`ESC[Z`), 문자+shift는 대문자로 변환한다.
 * 이유 - vim/shell/TUI에서 shift+방향(선택·페이지 이동)을 쓰는 흐름이 실사용에서
 * 많다. 소프트키보드만으로는 이 조합을 낼 방법이 없었다.
 * 영향 범위 - 하단 키 배드와 조그 패드가 만드는 모든 바이트. 수정자가 하나도
 * 없을 때의 인코딩은 이전과 바이트 단위로 동일하다(ExtraKeyEncodingTest 고정). */
internal fun extraKeyBytes(
    key: ExtraKey,
    ctrlLatched: Boolean,
    altLatched: Boolean,
    shiftLatched: Boolean = false,
): ByteArray {
    // xterm modifier param: 1 + shift(1) + alt(2) + ctrl(4).
    fun modParam() = 1 + (if (shiftLatched) 1 else 0) + (if (altLatched) 2 else 0) + (if (ctrlLatched) 4 else 0)

    /** `ESC[final`, or `ESC[1;<mod>final` once anything is latched. */
    fun csi(final: Char): ByteArray =
        if (modParam() == 1) byteArrayOf(0x1b, '['.code.toByte(), final.code.toByte())
        else "\u001b[1;${modParam()}$final".toByteArray()

    /** The `ESC[<num>~` family (PgUp/PgDn) with the same modifier rule. */
    fun csiTilde(number: Int): ByteArray =
        if (modParam() == 1) "\u001b[${number}~".toByteArray()
        else "\u001b[${number};${modParam()}~".toByteArray()

    fun withModifiers(raw: ByteArray): ByteArray {
        var bytes = raw
        if (shiftLatched && bytes.size == 1 && bytes[0].toInt().toChar().isLowerCase()) {
            bytes = byteArrayOf(bytes[0].toInt().toChar().uppercaseChar().code.toByte())
        }
        if (ctrlLatched && bytes.size == 1 && bytes[0].toInt().toChar().isLetter()) {
            val letter = bytes[0].toInt().toChar().uppercaseChar()
            bytes = byteArrayOf((letter.code - '@'.code).toByte())
        }
        if (altLatched) bytes = byteArrayOf(0x1b) + bytes
        return bytes
    }

    return when (key) {
        ExtraKey.ESC -> byteArrayOf(0x1b)
        ExtraKey.TAB -> if (shiftLatched && !ctrlLatched && !altLatched) "\u001b[Z".toByteArray()
                        else withModifiers(byteArrayOf('\t'.code.toByte()))
        // 무수정 HOME/END는 ^A/^E로 보낸다. CSI H/F는 macOS 기본 zsh가
        // 바인딩하지 않아 "커서 맨앞/맨뒤 이동"이 동작하지 않았다(사용자 보고
        // #2). ^A/^E는 bash·zsh·readline 계열 전부 줄 처음/끝 위젯이라 실제
        // 입력 커서가 이동한다. 수정 래치가 하나라도 걸리면 TUI용 xterm 형식
        // (CSI 1;<mod>H/F)을 유지한다 — vim/TUI에서의 Home/End 보존.
        ExtraKey.HOME -> if (modParam() == 1) byteArrayOf(0x01) else csi('H')
        ExtraKey.END -> if (modParam() == 1) byteArrayOf(0x05) else csi('F')
        ExtraKey.PGUP -> csiTilde(5)
        ExtraKey.PGDN -> csiTilde(6)
        ExtraKey.LEFT -> csi('D')
        ExtraKey.UP -> csi('A')
        ExtraKey.DOWN -> csi('B')
        ExtraKey.RIGHT -> csi('C')
        ExtraKey.SLASH -> withModifiers("/".toByteArray())
        ExtraKey.DASH -> withModifiers("-".toByteArray())
        ExtraKey.UNDERSCORE -> withModifiers("_".toByteArray())
        ExtraKey.TILDE -> withModifiers("~".toByteArray())
        ExtraKey.PIPE -> withModifiers("|".toByteArray())
        ExtraKey.COLON -> withModifiers(":".toByteArray())
        ExtraKey.CTRL, ExtraKey.ALT, ExtraKey.SHIFT -> ByteArray(0) // latches, not sends
        // ⌘는 PTY 바이트로 표현 불가(호스트 terminal.input은 원시 바이트만 받는다).
        // 랫치로만 존재하고 전송 시점에 소비된다 — 눌린 ⌘는 아무 바이트도 바꾸지 않는다.
        ExtraKey.CMD -> ByteArray(0)
        // PASTE is not a key code: the screen reads the clipboard and sends it
        // through terminal.paste (bracketed), so nothing is encoded here.
        ExtraKey.PASTE -> ByteArray(0)
    }
}

/**
 * 커스텀 키 한 글자 + 수식(WON-221)의 터미널 인코딩. [extraKeyBytes]의
 * `withModifiers` 규칙을 그 문자에 적용한 것뿐이라 바이트 규약이 같다:
 * shift는 라틴 소문자를 대문자로, ctrl은 라틴 문자를 컨트롤 코드로, alt는
 * `ESC` 접두로 표현한다. 그 밖의 문자(한글 등)에 shift/ctrl는 적용되지 않고,
 * cmd(META)는 터미널 스트림으로 표현 불가하다(호출 측에서 무시).
 */
internal fun customKeyBytes(
    char: Char,
    ctrl: Boolean,
    alt: Boolean,
    shift: Boolean,
): ByteArray {
    var bytes: ByteArray = char.toString().toByteArray(Charsets.UTF_8)
    if (shift && char in 'a'..'z') {
        bytes = char.uppercaseChar().toString().toByteArray(Charsets.UTF_8)
    }
    if (ctrl && char.lowercaseChar() in 'a'..'z') {
        bytes = byteArrayOf((char.uppercaseChar().code - '@'.code).toByte())
    }
    if (alt) bytes = byteArrayOf(0x1b) + bytes
    return bytes
}

/** 카탈로그 기본 캡과 겹치는 특수키는 기존 [extraKeyBytes] 인코딩을 그대로 재사용한다. */
internal fun SpecialKey.toExtraKeyOrNull(): ExtraKey? = when (this) {
    SpecialKey.ESC -> ExtraKey.ESC
    SpecialKey.TAB -> ExtraKey.TAB
    SpecialKey.UP -> ExtraKey.UP
    SpecialKey.DOWN -> ExtraKey.DOWN
    SpecialKey.LEFT -> ExtraKey.LEFT
    SpecialKey.RIGHT -> ExtraKey.RIGHT
    SpecialKey.HOME -> ExtraKey.HOME
    SpecialKey.END -> ExtraKey.END
    SpecialKey.PAGE_UP -> ExtraKey.PGUP
    SpecialKey.PAGE_DOWN -> ExtraKey.PGDN
    else -> null
}

/**
 * 커스텀 특수키의 터미널 인코딩 (WON-221 후속).
 *
 * 기본 캡에 있는 특수키(ESC/TAB/방향/HOME/END/PgUp/PgDn)는 [extraKeyBytes]를
 * 재사용해 xterm 수식 파라미터(CSI 1;<mod>…)까지 동일하게 나간다. 그 외는
 * xterm 관례대로: Enter=`CR`, Backspace=`DEL(0x7f)`, Space=`0x20`(alt=ESC 접두),
 * Delete=`CSI 3~`, F1–F4=`ESC O P…`(수식 있으면 `CSI 1;<mod>P`),
 * F5–F12=`CSI <n>~`(수식 있으면 `CSI <n>;<mod>~`). cmd는 표현 불가라 무시.
 */
internal fun customSpecialKeyBytes(
    special: SpecialKey,
    ctrl: Boolean,
    alt: Boolean,
    shift: Boolean,
): ByteArray {
    special.toExtraKeyOrNull()?.let { return extraKeyBytes(it, ctrl, alt, shift) }

    fun modParam() = 1 + (if (shift) 1 else 0) + (if (alt) 2 else 0) + (if (ctrl) 4 else 0)

    fun csiTilde(number: Int): ByteArray =
        if (modParam() == 1) "\u001b[${number}~".toByteArray()
        else "\u001b[${number};${modParam()}~".toByteArray()

    return when (special) {
        SpecialKey.ENTER -> byteArrayOf(0x0d)
        SpecialKey.BACKSPACE -> byteArrayOf(0x7f)
        SpecialKey.SPACE -> withAltPrefix(" ".toByteArray(), alt)
        SpecialKey.DELETE -> csiTilde(3)
        SpecialKey.F1 -> ss3OrCsi('P', modParam())
        SpecialKey.F2 -> ss3OrCsi('Q', modParam())
        SpecialKey.F3 -> ss3OrCsi('R', modParam())
        SpecialKey.F4 -> ss3OrCsi('S', modParam())
        SpecialKey.F5 -> csiTilde(15)
        SpecialKey.F6 -> csiTilde(17)
        SpecialKey.F7 -> csiTilde(18)
        SpecialKey.F8 -> csiTilde(19)
        SpecialKey.F9 -> csiTilde(20)
        SpecialKey.F10 -> csiTilde(21)
        SpecialKey.F11 -> csiTilde(23)
        SpecialKey.F12 -> csiTilde(24)
        else -> ByteArray(0) // 위에서 소진됐지만 when 완전성용
    }
}

private fun withAltPrefix(bytes: ByteArray, alt: Boolean): ByteArray =
    if (alt) byteArrayOf(0x1b) + bytes else bytes

/** F1–F4: 평상시 `ESC O <ch>`, 수식이 걸리면 xterm 형식 `CSI 1;<mod><ch>`. */
private fun ss3OrCsi(ch: Char, modParam: Int): ByteArray =
    if (modParam == 1) byteArrayOf(0x1b, 'O'.code.toByte(), ch.code.toByte())
    else "\u001b[1;${modParam}$ch".toByteArray()

/** Armed modifiers for the key bar.
 *
 * 변경 전 정책 - 랫치는 사용자가 직접 킬 때까지 유지됐다. 그래서 `CTRL`을 켜고
 * 문자를 하나 친 뒤에도 계속 켜 있어 다음 입력이 전부 Ctrl+문자로 나갔다.
 * 변경 후 정책 - 조합이 실제로 나간 시점에 consume()가 세 랫치를 내린다. 호출
 * 지점은 ① 바에서 랫치 외의 키를 보낼 때 ② 터미널에 문자 코드포인트가 쓸려 나갈
 * 때(TerminalViewClient.onCodePoint — 소프트키보드 타이핑 포함). 조그 패드는
 * 제스처가 끝날 때까지 gestureHeld로 유보한다(누르는 동안 반복 전송이라 중간에
 * 풀리면 조합이 깨진다).
 * 이유 - 사용자 요구: "ctrl+x 눌렀으면 ctrl은 해제되어야 한다".
 * 영향 범위 - 바/IME/조그 입력 경로 전부. 여러 번 누르는 조합(예: Ctrl+C 연속)은
 * 매번 CTRL을 다시 눌러야 한다. */
class ExtraKeyLatch {
    var control by mutableStateOf(false)
        internal set
    var alt by mutableStateOf(false)
        internal set
    var shift by mutableStateOf(false)
        internal set
    var cmd by mutableStateOf(false)
        internal set

    /** 롱프레스 홀드(고정): 조합이 나가도 [consume]로 풀리지 않고, 해당 키를
     * 다시 탭해야 풀린다. UI에서 일시 래치(파랑)와 홀드(주황)로 색을 구분한다. */
    var controlHeld by mutableStateOf(false)
        internal set
    var altHeld by mutableStateOf(false)
        internal set
    var shiftHeld by mutableStateOf(false)
        internal set
    var cmdHeld by mutableStateOf(false)
        internal set

    @Volatile
    var gestureHeld: Boolean = false

    /** 탭: 홀드 중이면 홀드를 해제하고, 아니면 일시 래치를 토글한다. 다른
     * 일시 래치는 내린다(기존 배타 규칙). 홀드는 건드리지 않는다 — 홀드 위에
     * 일시 조합을 얹는 용법(Shift 홀드 + Ctrl 일시)을 막지 않는다. */
    fun tapControl() {
        if (controlHeld) {
            controlHeld = false
            control = false
            return
        }
        control = !control
        if (control) {
            alt = false; shift = false; cmd = false
        }
    }

    fun tapAlt() {
        if (altHeld) {
            altHeld = false
            alt = false
            return
        }
        alt = !alt
        if (alt) {
            control = false; shift = false; cmd = false
        }
    }

    fun tapShift() {
        if (shiftHeld) {
            shiftHeld = false
            shift = false
            return
        }
        shift = !shift
        if (shift) {
            control = false; alt = false; cmd = false
        }
    }

    fun tapCmd() {
        if (cmdHeld) {
            cmdHeld = false
            cmd = false
            return
        }
        cmd = !cmd
        if (cmd) {
            control = false; alt = false; shift = false
        }
    }

    /** 롱프레스: 홀드 토글. 켤 때 다른 일시 래치는 내린다. */
    fun holdControl() {
        controlHeld = !controlHeld
        control = controlHeld
        if (controlHeld) {
            alt = false; shift = false; cmd = false
        }
    }

    fun holdAlt() {
        altHeld = !altHeld
        alt = altHeld
        if (altHeld) {
            control = false; shift = false; cmd = false
        }
    }

    fun holdShift() {
        shiftHeld = !shiftHeld
        shift = shiftHeld
        if (shiftHeld) {
            control = false; alt = false; cmd = false
        }
    }

    fun holdCmd() {
        cmdHeld = !cmdHeld
        cmd = cmdHeld
        if (cmdHeld) {
            control = false; alt = false; shift = false
        }
    }

    fun consume() {
        if (gestureHeld) return
        // 일시 래치만 내리고 홀드는 유지한다 — 캡스락처럼 다음 조합에도 적용.
        control = controlHeld
        alt = altHeld
        shift = shiftHeld
        cmd = cmdHeld
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TerminalSwitcherSheet(
    terminals: List<TerminalInfo>,
    meta: WorkspaceMeta,
    currentId: String?,
    onDismiss: () -> Unit,
    onSelect: (String) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState()
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        val grouping = remember(terminals, meta) { groupByProject(terminals, meta) }
        val othersTitle = stringResource(if (grouping.projects.isEmpty()) R.string.sessions else R.string.sessions_other)
        // 프로젝트(워크트리가 여럿이면 "프로젝트 › 워크트리")별 섹션, 기타는 마지막.
        val sections = buildList {
            grouping.projects.forEach { project ->
                val multi = project.folders.size > 1
                project.folders.filter { it.terminals.isNotEmpty() }.forEach { folder ->
                    val title = if (multi && !folder.folder.isMain) {
                        "${project.project.name} › ${folder.folder.name}"
                    } else {
                        project.project.name
                    }
                    add(title to folder.terminals)
                }
            }
            if (grouping.others.isNotEmpty()) {
                add(othersTitle to grouping.others)
            }
        }
        LazyColumn(Modifier.heightIn(max = 380.dp).fillMaxWidth()) {
            sections.forEachIndexed { index, (title, rows) ->
                item(key = "swh-$index") {
                    SwitcherSectionHeader("$title (${rows.size})")
                }
                items(rows, key = { "swt-${it.id}" }) { info ->
                    /*
                     * 변경 전 정책 - 행이 이름 한 줄 + '재시작됨' + 상태 라벨
                     *   (UNKNOWN='shell')뿐이었다. 허브 목록과 표시가 어긋났다.
                     * 변경 후 정책 - 허브 행과 같은 정보: 제목(displayName) 아래
                     *   작업 경로(마지막 두 세그먼트, 모노스페이스), 우측엔 실행
                     *   중 프로세스(모르면 아는 상태 라벨, 'shell' 숨김).
                     * 변경 이유 - 상단 타이틀 bottom sheet도 같은 정보를 보게
                     *   맞춰달라는 사용자 요구(2026-10-31).
                     * 영향 범위 - 전환 시트 행 표시만.
                     */
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickableCard { onSelect(info.id) }
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        StatusDot(info.status)
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                info.displayName,
                                fontWeight = if (info.id == currentId) FontWeight.Bold else FontWeight.Normal,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            val subtitle = info.cwd?.let { cwd ->
                                cwd.trimEnd('/').split('/').takeLast(2).joinToString("/")
                            }.orEmpty()
                            if (subtitle.isNotBlank() || info.restoredWithoutProcess) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    if (info.restoredWithoutProcess) {
                                        Text(stringResource(R.string.session_restarted), fontSize = 10.sp, color = StatusWorkingColor, maxLines = 1)
                                        if (subtitle.isNotBlank()) {
                                            Text(" · ", style = MaterialTheme.typography.bodySmall, color = StatusIdleColor)
                                        }
                                    }
                                    if (subtitle.isNotBlank()) {
                                        Text(
                                            subtitle,
                                            style = MaterialTheme.typography.bodySmall,
                                            fontFamily = FontFamily.Monospace,
                                            color = StatusIdleColor,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                        }
                        Spacer(Modifier.width(8.dp))
                        val trailing = info.process
                            ?: info.status.label().takeIf { info.status != AgentStatus.UNKNOWN }
                        if (trailing != null) {
                            Text(
                                trailing,
                                fontSize = 12.sp,
                                color = if (info.status == AgentStatus.BLOCKED) StatusBlockedColor else StatusIdleColor,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SwitcherSectionHeader(title: String) {
    Text(
        title,
        style = MaterialTheme.typography.labelMedium,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 16.dp, top = 10.dp, bottom = 2.dp),
    )
}

// MARK: - TerminalView client (input side)

/**
 * Adapter between the vendored TerminalView and BeamLink state.
 *
 * - typed bytes → TerminalSession.write → repository terminal.input (raw)
 * - key modifiers for the extra-keys latch come from [ExtraKeyLatch]
 * - back button is mapped to ESC while a raw terminal has focus (guide §27),
 *   because ESC has no soft-keyboard key.
 */
private class BeamLinkTerminalViewClient(
    private val repository: TerminalRepository,
    private val terminalId: String,
    private val scope: kotlinx.coroutines.CoroutineScope,
    private val latch: ExtraKeyLatch,
    private val onControllerLost: (String) -> Unit,
    /** Local scrollback snapshot + TUI tap routing for this session. */
    private val history: TerminalHistoryController? = null,
    private val historyModeListener: (Boolean) -> Unit = {},
    /** Sideways drag in progress (finger travel px) and its release (travel, fling px/s). */
    private val onDrag: (Float) -> Unit = {},
    private val onDragEnd: (Float, Float) -> Unit = { _, _ -> },
    /** Pinch zoom: +1 / -1 font step. */
    private val onFontStep: (Int) -> Unit = {},
    /** Ctrl+Shift+V (or Meta+V) on a hardware keyboard. */
    private val onPasteShortcut: () -> Unit = {},
    /** Reports net scrolled lines (positive = into history) as they are sent. */
    private val onScrollApplied: (Int) -> Unit = {},
) : com.termux.view.TerminalViewClient {

    /** Signed scrollback lines waiting to reach the host (positive = up). */
    private val scrollPending = java.util.concurrent.atomic.AtomicInteger(0)
    private val scrollPumping = java.util.concurrent.atomic.AtomicBoolean(false)

    /** The view multiplies every pinch event into [scale]; one font step is
     * taken each time it crosses a threshold, then the accumulator restarts. */
    override fun onScale(scale: Float): Float {
        val step = when {
            scale >= PINCH_STEP_SCALE -> 1
            scale <= 1f / PINCH_STEP_SCALE -> -1
            else -> return scale
        }
        onFontStep(step)
        return 1f
    }

    override fun isSoftKeyboardShowing(view: android.view.View): Boolean =
        androidx.core.view.ViewCompat.getRootWindowInsets(view)
            ?.isVisible(androidx.core.view.WindowInsetsCompat.Type.ime()) == true

    // A tap is a click (onTerminalTap); the keyboard has its own toolbar button.
    override fun onSingleTapUp(e: android.view.MotionEvent) = Unit

    override fun onLiveTouchDown() {
        history?.onTouchDown()
    }

    override fun onLiveDrag(upPx: Float): Int =
        if (history?.onLiveDrag(upPx) == true) com.termux.view.TerminalViewClient.LIVE_DRAG_CONSUMED
        else com.termux.view.TerminalViewClient.LIVE_DRAG_PASS

    override fun onHistoryModeChanged(showing: Boolean) = historyModeListener(showing)

    override fun onTerminalTap(column: Int, row: Int) {
        history?.tap(column, row)
    }

    override fun onHorizontalDrag(dx: Float) = onDrag(dx)

    override fun onHorizontalDragEnd(dx: Float, velocityX: Float) = onDragEnd(dx, velocityX)

    override fun onHistoryNearTop() {
        history?.loadOlder()
    }

    /*
     * 터미널에서 뒤로 가기
     *
     * 변경 전 정책 - Android 15 이하에서는 터미널을 한 번 누른 뒤의 뒤로 가기를 ESC 로 Mac 에 보냈다. 키보드도 내려가지
     *   않고 목록으로 나갈 수도 없었다.
     * 변경 후 정책 - 보내지 않는다. 키보드가 떠 있으면 키보드를 내리고, 아니면 목록으로 간다.
     * 변경 이유 - 뒤로 가기는 어느 버전에서나 나가는 동작이어야 한다. ESC 는 키 바에 있다.
     * 영향 범위 - Android 15 이하. 그 뒤 버전은 뒤로 가기를 키로 전달하지 않아 원래 이렇게 됐다. 글자 선택과 이전
     *   기록에서 먼저 빠져나오는 것은 그대로다.
     */
    override fun shouldBackButtonBeMappedToEscape(): Boolean = false

    // Samsung keyboards are documented in the vendored TerminalView as failing
    // to reset their internal state under InputType.TYPE_NULL, which is what
    // produced the "한글이 이상한 문자로 들어온다" reports on this device family
    // (the FIFO fix above handles the other half of it). Enforcing char-based
    // input switches the view to VISIBLE_PASSWORD|NO_SUGGESTIONS; the accepted
    // cost is the lossy inputType warning in logcat.
    override fun shouldEnforceCharBasedInput(): Boolean = true

    override fun shouldUseCtrlSpaceWorkaround(): Boolean = false

    override fun isTerminalViewSelected(): Boolean = true

    override fun copyModeChanged(copyMode: Boolean) = Unit

    override fun onKeyDown(keyCode: Int, e: android.view.KeyEvent, session: com.termux.terminal.TerminalSession): Boolean {
        // Ctrl+Shift+V / Meta+V paste from a hardware keyboard the way the
        // PASTE key does (bracketed). Plain Ctrl+V still reaches the program.
        val pasteChord = keyCode == android.view.KeyEvent.KEYCODE_V &&
            ((e.isCtrlPressed && e.isShiftPressed) || e.isMetaPressed)
        if (pasteChord) {
            onPasteShortcut()
            return true
        }
        // Everything else passes through to TerminalView's key handling.
        return false
    }

    override fun onKeyUp(keyCode: Int, e: android.view.KeyEvent): Boolean = false

    // false → vendored TerminalView.onLongPress의 startTextSelectionMode이
    // 이어진다: 선택 핸들 + 복사 ActionMode(길게 눌러 텍스트 복사). 복사는
    // 로컬 transcript에서 읽어 ClipboardManager로만 가므로 Host 왕복이 없다.
    override fun onLongPress(event: android.view.MotionEvent): Boolean = false

    override fun readControlKey(): Boolean = latch.control

    override fun readAltKey(): Boolean = latch.alt

    override fun readShiftKey(): Boolean = latch.shift

    override fun readFnKey(): Boolean = false

    /** #4: the pane we mirror (herdr) keeps its own scrollback and sends us only
     * what is on screen, so a drag that the local transcript cannot satisfy is
     * forwarded to the Host as `terminal.touch_scroll`. Herdr uses the actual
     * pane mode to choose shell history or a TUI Page key. Returning true also stops the
     * view from firing arrow keys into the PTY, which is what used to happen
     * here (garbage at the shell instead of a scroll).
     *
     * 변경 전 정책 - onScroll 이벤트마다 코루틴을 띄워 local mirror가 고른
     *   `terminal.scroll`을 하나씩 보냈다. 길게 드래그하면 30~40 이벤트, 플링은 60fps로 계속 나오는데다
     *   리포지토리가 FIFO라 손을 떼도 대기열이 몇 초 더 처리됐다. 사용자 보고
     *   "쭉 밀면 아래로 계속 스크롤된다"가 그 백로그 그 자체다.
     * 변경 후 정책 - 부호 있는 누적기에 라인을 합산하고 **in-flight는 항상 1개**.
     *   요청 도중 도착한 이벤트는 숫자만 더하고, 끝나면 누적분을 한 번에
     *   `terminal.touch_scroll`로 보낸다. Host가 실제 pane mode를 판별한다.
     *   요청 상한(20줄)을 넘으면 나머지는 누적기에 남겨 다음 요청에서 처리한다.
     *   라운드트립 사이에 60ms를 둬 Host 프레임이 따라올 시간을 준다.
     * 이유 - 원격 스크롤백은 이벤트가 아니라 요청 단위로 의미가 있다. 백로그를
     *   1로 묶어야 손과 화면이 같은 속도로 움직인다.
     * 영향 범위 - terminal.touch_scroll 호출량이 이벤트당 1에서 초당 최대 ~16회로 수렴.
     *   짧은 스와이프는 즉시 전송이라 체감 지연이 오히려 줄고, 플링도 폭주하지
     *   않는다. 상향/하향이 같은 드래그 안에서 섞이면 서로 상쇄되어 손끝을 따른다.
     */
    override fun onScrollGesture(up: Boolean, lines: Int): Boolean {
        // Do not infer the live edge from Android line estimates: in an
        // alternate TUI a PageUp/PageDown is not a line-precise HostScroll, and
        // suppressing a downward gesture can strand the user above the real end.
        // Owner wanted it a touch faster: one dragged line is worth
        // SCROLL_LINE_GAIN host lines.
        val gained = (lines * SCROLL_LINE_GAIN).coerceAtLeast(if (lines > 0) 1 else 0)
        scrollPending.addAndGet(if (up) gained else -gained)
        pumpScroll()
        return true
    }

    /** Drain [scrollPending] as merged requests while at most one is in flight. */
    private fun pumpScroll() {
        if (!scrollPumping.compareAndSet(false, true)) return
        scope.launch {
            try {
                while (true) {
                    val outstanding = scrollPending.get()
                    if (outstanding == 0) break
                    val sign = if (outstanding > 0) 1 else -1
                    // Take one page off and put the rest back: draining with
                    // getAndSet(0) would discard everything past the per-request
                    // cap on a long drag.
                    val magnitude = minOf(abs(outstanding), MAX_SCROLL_LINES_PER_REQUEST)
                    scrollPending.addAndGet(-sign * magnitude)
                    // Tell the screen how far the pane should now be scrolled so
                    // it can offer the "맨 아래로" control (see below).
                    onScrollApplied(sign * magnitude)
                    runCatching {
                        repository.touchScroll(terminalId, if (sign > 0) "up" else "down", magnitude)
                    }.onFailure { error ->
                        android.util.Log.w("BeamLinkScroll", "host scroll failed: $error")
                    }
                    delay(SCROLL_PUMP_DELAY_MS)
                }
            } finally {
                scrollPumping.set(false)
                // The drag can end between the last drain and the flag reset;
                // sweep that tail instead of stranding it.
                if (scrollPending.get() != 0) pumpScroll()
            }
        }
    }

    override fun onCodePoint(codePoint: Int, ctrlDown: Boolean, session: com.termux.terminal.TerminalSession): Boolean {
        // Returning false lets TerminalView encode the code point itself
        // (writeCodePoint), which keeps IME/combining behaviour intact.
        // #6: this is where an armed latch is actually spent (including text
        // typed on the soft keyboard), so it is released right here.
        latch.consume()
        return false
    }

    override fun onEmulatorSet() = Unit

    override fun logError(tag: String, message: String) { android.util.Log.e(tag, message) }
    override fun logWarn(tag: String, message: String) { android.util.Log.w(tag, message) }
    override fun logInfo(tag: String, message: String) { android.util.Log.i(tag, message) }
    override fun logDebug(tag: String, message: String) { android.util.Log.d(tag, message) }
    override fun logVerbose(tag: String, message: String) { android.util.Log.v(tag, message) }
    override fun logStackTraceWithMessage(tag: String, message: String, e: Exception) { android.util.Log.e(tag, message, e) }
    override fun logStackTrace(tag: String, e: Exception) { android.util.Log.e(tag, "", e) }
}

// MARK: - Extra keys bar (guide §27)

internal enum class ExtraKey(val label: String) {
    ESC("ESC"), TAB("TAB"), CTRL("CTRL"),
    // Option = Mac 키보드의 Alt와 같은 키다(terminal에서는 Meta = ESC 접두로 인코딩).
    // 라벨만 OPT로 읽히게 바꿨고 id(term.alt)·인코딩은 불변.
    ALT("OPT"), SHIFT("SHIFT"),
    // ⌘는 PTY 바이트 스트림으로 표현할 수 없다 — 랫치로만 존재하고, 전송 시점에
    // 소비되며 화면에서 ⌘가 빠졌음을 알려준다(TerminalSessionScreen 토스트).
    CMD("CMD"),
    PASTE("PASTE"),
    LEFT("←"), UP("↑"), DOWN("↓"), RIGHT("→"),
    SLASH("/"), DASH("-"), UNDERSCORE("_"), TILDE("~"), PIPE("|"), COLON(":"),
    HOME("HOME"), END("END"), PGUP("PGUP"), PGDN("PGDN"),
}

/** Host answers that mean "this connection no longer owns the terminal", which
 * a takeover attach fixes. Anything else is a real error worth leaving on screen. */
/*
 * forwarded scroll의 요청 단위와 간격.
 *
 * 변경 전 정책 - 한 요청에 최대 30라인, 사이에 35ms(초당 약 850라인을 30줄 덩어리로
 *   몰아넣음). 호스트가 뷰포트에 그리는 건 요청당 한 번이라, 화면이 30줄씩 튀었다.
 * 변경 후 정책 - 한 요청에 **2라인**, 사이에 **16ms**(≈60fps).
 * 이유 - owner 요구: 스크롤이 손끝을 따라오며 부드럽게. `terminal.touch_scroll`을
 *   작게 자주 보내면 shell scrollback은 프레임마다 2줄씩 움직인다. in-flight는
 *   여전히 1개이고 누적은 `scrollPending`가 합산하므로 손을 떼면 즉시 멈춘다.
 *   `SCROLL_LINE_GAIN`은 1:1로 맞춰 화면이 손가락보다 선행해 "미끄러지는" 느낌을
 *   없앤다(드래그 1줄 = 호스트 1줄).
 * 영향 범위 - `terminal.touch_scroll`의 라인수·빈도·게인만. host 측 pane mode
 *   판별(shell=HostScroll / TUI=라인 스텝)은 그대로라 alternate TUI에도 같은
 *   2줄 단위가 적용된다.
 */
private const val MAX_SCROLL_LINES_PER_REQUEST = 2

/** Cumulative pinch factor that counts as one font-size step. */
private const val PINCH_STEP_SCALE = 1.12f

/** Gap between forwarded scroll requests. One request is in flight at a time;
 * this is only the floor, so a slow link coalesces harder instead of queueing. */
private const val SCROLL_PUMP_DELAY_MS = 16L
/** Dragged line → scrolled host line. 1:1 keeps the pane glued to the finger. */
private const val SCROLL_LINE_GAIN = 1

private val RecoverableInputCodes = setOf("CONTROLLER_STALE", "NO_CONTROLLER", "NO_BRIDGE", "RUNTIME_NOT_RUNNING")

private const val CONTROL_RECOVERY_INTERVAL_MS = 3_000L

/** Longer than an automatic reconnect takes (about 5s measured). */
private const val DISCONNECTED_NOTICE_DELAY_MS = 8_000L

/** Grid sizes the Mac runtime accepts for attach/resize (`grid_dim` in the runtime overlay):
 * outside it the request is refused, so the session keeps sending the old values instead. */
private val HostGridRange = 20..1000

/**
 * Bottom toolbar: **one row of keys per slot**, cycled by a vertical swipe
 * that wraps around forever, drawn flat and full-bleed (owner corrections:
 * not two rows, no outer margin, no rounded card).
 *
 * 변경 전 정책 - 8키 × 2행 슬롯에 둥근 카드를 화면 가장자리에서 띄워 배치했다.
 * 변경 후 정책 - 슬롯당 1행(캡은 균등 고정폭이라 행 안에서 좌우 스크롤, 개수 상한
 *   없음), 세로 스와이프는 무한 회전, 바는 좌우/하단
 * 여백 없이 플랫. 키 캡 디자인은 유지.
 * 이유 - 행이 늘면 터미널이 그만큼 좁아진다. 슬롯은 많이 만들어도 되니 1행 × N
 * 페이지로 순환시키는 편이 화면을 덜 먹고 조작도 단순하다.
 * 영향 범위 - 하단 바 레이아웃 전체(높이 74dp). 조그 패드는 바 안에서 세로 중앙
 * 이라 바닥에 붙지 않는다. 키 인코딩·랫치는 불변.
 */
internal val ToolbarSlots: List<Pair<String, List<ExtraKey>>> = listOf(
    "input" to listOf(
        ExtraKey.ESC, ExtraKey.TAB, ExtraKey.PASTE,
        ExtraKey.CTRL, ExtraKey.ALT, ExtraKey.SHIFT, ExtraKey.CMD,
    ),
    "navigation" to listOf(
        ExtraKey.HOME, ExtraKey.END, ExtraKey.PGUP, ExtraKey.PGDN, ExtraKey.COLON, ExtraKey.PIPE,
    ),
    "symbols" to listOf(
        ExtraKey.SLASH, ExtraKey.DASH, ExtraKey.UNDERSCORE, ExtraKey.TILDE,
    ),
)

/**
 * 터미널 하단 바 캡 카탈로그. `ToolbarSlots`의 순서·페이지 배정을 그대로
 * id로 옮긴 것이라, 여기서 목록을 고치지 않는 한 표시 결과는 기존과 같다.
 *
 * `PASTE`는 essential — `ExtraKeyEncodingTest.toolbarSlotsCoverEveryKeyExactlyOnce`
 * 가 "PASTE must stay reachable"을 단정하므로 설정에서 꺼지게 두면 그 가드와
 * 모순된다. id는 `term.<ExtraKey.name 소문자>` 규칙이라 ExtraKey rename 시
 * 저장값이 함께 마이그레이션돼야 한다.
 */
internal val TerminalToolbarCatalog: List<ToolbarCapsule> = buildList {
    ToolbarSlots.forEachIndexed { slotIndex, (_, keys) ->
        keys.forEach { key ->
            add(
                ToolbarCapsule(
                    id = "term." + key.name.lowercase(),
                    label = key.label,
                    essential = key == ExtraKey.PASTE,
                    page = slotIndex,
                ),
            )
        }
    }
}

private fun ToolbarCapsule.terminalExtraKeyOrNull(): ExtraKey? {
    val name = id.removePrefix("term.").uppercase()
    return ExtraKey.values().firstOrNull { it.name == name }
}

internal fun LiquidJogDirection.terminalExtraKey(): ExtraKey = when (this) {
    LiquidJogDirection.UP -> ExtraKey.UP
    LiquidJogDirection.DOWN -> ExtraKey.DOWN
    LiquidJogDirection.LEFT -> ExtraKey.LEFT
    LiquidJogDirection.RIGHT -> ExtraKey.RIGHT
}

/**
 * 저장된 id 집합 → [LiquidToolbar]가 그릴 슬롯. 캡이 켜진 상태는 랫치에서 읽는다.
 * (수식 랫치는 `ExtraKeyLatch`의 snapshot 상태라 읽는 순간 이 호출부가 관찰된다.)
 */
@Composable
internal fun terminalLiquidSlots(
    rows: List<List<String>>,
    customKeysById: Map<String, CustomToolbarKey>,
    latch: ExtraKeyLatch,
    onKey: (ExtraKey) -> Unit,
    onCustomKey: (CustomToolbarKey) -> Unit,
): List<LiquidSlot> {
    val capsuleById = TerminalToolbarCatalog.associateBy { it.id }
    return rows.map { row ->
        LiquidSlot(
            title = stringResource(R.string.terminal_toolbar_slot),
            items = row.mapNotNull { id ->
                val custom = customKeysById[id]
                if (custom != null) {
                    return@mapNotNull LiquidItem(
                        id = id,
                        label = customKeyLabel(custom),
                        onClick = { onCustomKey(custom) },
                    )
                }
                val capsule = capsuleById[id] ?: return@mapNotNull null
                capsule.terminalExtraKeyOrNull()?.let { key ->
                    val isLatchKey = key in setOf(ExtraKey.CTRL, ExtraKey.ALT, ExtraKey.SHIFT, ExtraKey.CMD)
                    LiquidItem(
                        id = capsule.id,
                        label = capsule.label ?: key.label,
                        latched = when (key) {
                            ExtraKey.CTRL -> latch.control && !latch.controlHeld
                            ExtraKey.ALT -> latch.alt && !latch.altHeld
                            ExtraKey.SHIFT -> latch.shift && !latch.shiftHeld
                            ExtraKey.CMD -> latch.cmd && !latch.cmdHeld
                            else -> false
                        },
                        // 롱프레스 홀드는 일시 래치와 색을 구분해 보여준다.
                        held = when (key) {
                            ExtraKey.CTRL -> latch.controlHeld
                            ExtraKey.ALT -> latch.altHeld
                            ExtraKey.SHIFT -> latch.shiftHeld
                            ExtraKey.CMD -> latch.cmdHeld
                            else -> false
                        },
                        onClick = {
                            when (key) {
                                ExtraKey.CTRL -> latch.tapControl()
                                ExtraKey.ALT -> latch.tapAlt()
                                ExtraKey.SHIFT -> latch.tapShift()
                                ExtraKey.CMD -> latch.tapCmd()
                                else -> {
                                    onKey(key)
                                    latch.consume()
                                }
                            }
                        },
                        // 수정키만 롱프레스 홀드를 가진다 — 나머지 키는 롱프레스
                        // 의미가 없고(반복은 조그 패드 소관) 홀드 상태가 될 수도
                        // 없다.
                        onLongClick = if (isLatchKey) ({
                            when (key) {
                                ExtraKey.CTRL -> latch.holdControl()
                                ExtraKey.ALT -> latch.holdAlt()
                                ExtraKey.SHIFT -> latch.holdShift()
                                else -> latch.holdCmd()
                            }
                        }) else null,
                    )
                }
            },
        )
    }
}

/** The four directions the jog pad owns; they are deliberately not on a key
 * slot, and the toolbar test asserts the two sets cover ExtraKey exactly. */
internal val JogPadDirections = setOf(ExtraKey.LEFT, ExtraKey.UP, ExtraKey.DOWN, ExtraKey.RIGHT)

/**
 * 공용 `liquidJogDirection`의 `ExtraKey` 매핑.
 *
 * 변경 전 정책 - 데드존(raw 변위 기준) 판정을 이 파일이 직접 구현했다.
 * 변경 후 정책 - 판정은 공용 [liquidJogDirection]이 소유하고, 여기서는 방향 → `ExtraKey`
 *   변환만 남긴다.
 * 이유 - 화면연결 조그와 판정 코드가 두 개로 갈리면 한쪽만 고치는 사고가 다시 생긴다
 *   (과거 "클램프된 값과 데드존을 비교해 패드가 죽어 있던" 원인이 바로 그 복제였다).
 * 영향 범위 - 터미널 조그 인코딩. 값·임계식은 공용과 동일.
 */
internal fun jogDirection(raw: Offset, deadZonePx: Float): ExtraKey? =
    when (liquidJogDirection(raw, deadZonePx)) {
        LiquidJogDirection.UP -> ExtraKey.UP
        LiquidJogDirection.DOWN -> ExtraKey.DOWN
        LiquidJogDirection.LEFT -> ExtraKey.LEFT
        LiquidJogDirection.RIGHT -> ExtraKey.RIGHT
        null -> null
    }

// MARK: - Prompt composer
// Removed: the terminal surface itself is the input surface
// (a tap raises the soft keyboard), so there is no second text path to keep in sync.
