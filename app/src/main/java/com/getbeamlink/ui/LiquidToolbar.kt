package com.getbeamlink.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.getbeamlink.R
import com.getbeamlink.performJogVibration
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * 화면연결과 터미널 연결이 함께 쓰는 하단 툴바 레이어.
 *
 * 변경 전 정책 - 하단 툴바가 두 개였다. 터미널은 `ExtraKeysBar`(플랫 1행, 세로
 *   스와이프 슬롯, 다크 hex 고정, `weight(1f)` 균등 + 잉여 spacer로 슬롯당 6칸),
 *   화면연결은 `ControlBar`(둥근 floating slab, MaterialTheme glass tint, main
 *   row + 2단 `AnimatedVisibility` + `Fn` Popup + `DropdownMenu`)로 구조·색·조작이
 *   전부 달랐고 조그 패드도 각각 별도 구현이었다.
 * 변경 후 정책 - 구조는 터미널 기준(플랫 1행, 세로 스와이프 슬롯, 우측 dots만)으로
 *   통일하고 색은 주입받은 [LiquidPalette]에서만 읽는다. 화면연결은 glass tint
 *   (MaterialTheme 연동), 터미널은 기존 다크 hex 고정. 캡은 [LiquidKeyMinWidth]
 *   모든 캡이 [LiquidKeyWidth]로 균등한 고정폭 + 페이지 내 수평 스크롤이라 슬롯당
 *   개수 상한이 없다(긴 라벨은 생략부호로 잘린다). 조그 패드는 방향 4종만 내보낸다(탭/롱프레스 클릭 없음).
 * 이유 - 한쪽 스타일을 다른 쪽에 복사하면 이미 두 번 접힌 영역(터미널 바는 owner
 *   요청으로 "플랫·1행·무한회전"으로 교정된 이력이 있다)이 다시 갈라진다. 색만
 *   파라미터로 분리하면 구조는 하나로 두고 두 화면의 취향을 지킬 수 있다.
 * 영향 범위 - 화면연결 `ControlBar`, 터미널 `ExtraKeysBar` 양쪽의 시각/조작계.
 *   키 인코딩·프로토콜·뷰포트 좌표 변환은 불변이고 이 파일은 렌더링과 제스처
 *   판정만 소유한다. 구 구현은 교체 확정 전까지 그대로 남아 공존한다.
 */

/*
 * 행 높이는 조그 패드가 결정한다.
 *
 * 변경 전 정책 - 바 높이(74dp)와 패드 크기(62dp)를 별개 상수로 박아뒀다.
 * 변경 후 정책 - 패드 크기 하나로 줄여 [LiquidToolbarHeight]는 `패드 + 상하 여백×2`로
 *   계산한다.
 * 이유 - 셸 높이 74dp는 사실상 62dp 패드가 밀어낸 값이라, 패드를 줄여도 높이는
 *   같이 줄지 않았다(owner: 패드를 줄이면 툴바 높이도 줄었으면). 화면연결은 이 바가
 *   원격 화면을 가리므로 74dp → 64dp만으로도 세로 10dp가 돌아온다.
 * 영향 범위 - 화면연결·터미널 **새** 공용 바 전부. 셸 안에서 캡은 [LiquidKeyHeight]로
 *   세로 중앙에 떠서, 셸이 줄어도 캡이 무한정 얇아지진 않는다.
 *   구 `ControlBar` 슬래브(58dp)와 터미널 `ExtraKeysBar`(74dp)는 자체 상수라 불변.
 *   패드 안 데드존(0.45×)·노브(0.34×)는 비율이라 함께 축소돼 조작 난이도는 그대로다.
 */
val LiquidJogPadSize = 52.dp

/** 셸과 패드 사이 상하 여백. */
private val LiquidToolbarVerticalPadding = 6.dp

/**
 * 셸 바깥에서 안쪽으로 받는 좌우 여백. 캡이 둥근 모서리(반지름 26dp)에 물리지
 * 않게 벌리는 용도다. 12dp는 화면연결 구 `ControlBar` 슬래브가 쓰던 안쪽 좌우
 * 패딩과 같은 값이라, 둥글게 띄운 셸 안에서 캡 시작 위치도 같이 맞는다.
 */
private val LiquidToolbarHorizontalPadding = 12.dp

/** 바 높이 = 조그 패드 + 상하 여백. */
val LiquidToolbarHeight = LiquidJogPadSize + LiquidToolbarVerticalPadding * 2

/**
 * 셸 모서리 반지름과, 바를 화면 가장자리에서 띄우는 간격.
 *
 * 변경 전 정책 - 공용 바는 터미널 규격대로 모서리 각지고 좌우/하단 여백 없는
 *   플랫 풀블리드였다(`border(..., RoundedCornerShape(0.dp))`).
 * 변경 후 정책 - 화면연결 구 floating slab과 같은 26dp 라운드 + 상하 8dp 마진으로
 *   띄운다(owner 지시: "그럼 기존과 같은 UI 나온다").
 * 이유 - 플랫이면 뒤에 원격 화면이 안 보이는 불투명 셸과 구분할 이유가 없다. 띄우고
 *   둥글게 두면 glass tint와 함께 원래 floating slab의 인상(영화가 뒤로 비치는데
 *   조작계만 떠 있는 느낌)을 유지할 수 있다.
 * 영향 범위 - 화면연결·터미널 **새** 공용 바 둘 다. 터미널은 Column 형제라 아래
 *   8dp가 내비게이션바 쪽 여백으로 쓰인다. 셸 점유 높이는 64dp → 80dp(마진 16)로
 *   늘지만, 캡이 52→38dp로 줄어 전체 시각 부피는 오히려 줄었다.
 */
val LiquidToolbarCornerRadius = 26.dp
private val LiquidToolbarMargin = 8.dp

/**
 * 캡 높이. 셸을 꽉 채우지(`fillMaxHeight`) 않고 이 값으로 묶은 뒤 세로 중앙에
 * 띄운다(owner: 캡 높이를 줄여). 38dp는 화면연결 구 `ControlBar`가 쓰던
 * `TOOLBAR_CONTROL_HEIGHT`와 같은 값이라 두 바를 나란히 봐도 눈높이가 안 갈린다.
 * 라벨은 11sp + 세로 padding 7dp(≈30dp), 아이콘은 19dp라 이 안에서 빠진다.
 * 조그 패드(52dp)는 캡보다 크게 남는다 — 방향 입력은 면적이 필요하다.
 */
val LiquidKeyHeight = 38.dp

/**
 * 모든 캡의 폭. 라벨마다 늘어나면(이전의 `widthIn(min=…)`) 행이 들쭉날쭉해지고
 * 스크롤 위치도 예측 못 한다(owner 요청: 균등 너비). 이 폭을 넘는 라벨은
 * 생략부호로 잘린다 — 그래서 화면연결은 아이콘 캡, 터미널은 5자 이내 라벨을 쓴다.
 */
val LiquidKeyWidth = 56.dp

/** 방향이 유지되는 동안 같은 방향을 반복 전송하는 처음 주기. */
val LiquidJogRepeatMs = 160L

/** 가속 전에 처음 주기로 보내는 횟수(첫 전송 포함, 약 0.5초). */
const val LiquidJogAccelAfterRepeats = 3

/** 가속 단계마다 주기에 곱하는 값. */
const val LiquidJogAccelFactor = 0.85f

/** 가속 상한 — 이보다 짧게 반복하지 않는다(초당 약 16회). */
const val LiquidJogMinRepeatMs = 60L

/** [sent] 번째(0부터) 전송 뒤 쉴 시간: 160·160·136·115·98·83·70·60·60… ms. */
fun liquidJogRepeatDelay(sent: Int, baseMs: Long = LiquidJogRepeatMs): Long {
    val steps = (sent - (LiquidJogAccelAfterRepeats - 2)).coerceIn(0, 32)
    val scaled = baseMs * Math.pow(LiquidJogAccelFactor.toDouble(), steps.toDouble())
    return scaled.toLong().coerceIn(minOf(LiquidJogMinRepeatMs, baseMs), baseMs)
}

/** 노브 이동 한계 = (반지름 - 노브 반지름)에 대한 비율. */
val LiquidJogKnobRatio = 0.34f

/** 패드 한 변 기준 이 비율 안쪽 변위는 방향으로 보지 않는다. */
val LiquidJogDeadZoneRatio = 0.45f

/** 조그 패드가 내보내는 방향. 터미널 `ExtraKey`도 Android `KEYCODE_*`도 모른다. */
enum class LiquidJogDirection(val label: String) {
    UP("↑"), DOWN("↓"), LEFT("←"), RIGHT("→"),
}

/**
 * 손끝 원본 변위(raw) 기준 방향 판정.
 *
 * 변경 전 정책 - 화면연결 `JoggerPad`에는 데드존이 없어 패드 중앙의 미세 떨림이
 *   그대로 DPAD 키로 나갔고, 터미널만 raw 기준 판정을 쓰고 있었다.
 * 변경 후 정책 - 양쪽 모두 raw 변위 기준으로 판정한다.
 * 이유 - 노브 이동 한계(travel ≈ 0.33×패드)가 데드존(0.45×패드)보다 작으면
 *   클램프된 값으로는 어떤 방향도 데드존을 벗어날 수 없다(패드가 죽어 보였다).
 * 영향 범위 - 두 화면 조그 패드 전부. 방향이 무슨 키가 될지는 호출 측이 결정한다.
 */
fun liquidJogDirection(raw: Offset, deadZonePx: Float): LiquidJogDirection? {
    if (abs(raw.x) < deadZonePx && abs(raw.y) < deadZonePx) return null
    return if (abs(raw.x) > abs(raw.y)) {
        if (raw.x > 0f) LiquidJogDirection.RIGHT else LiquidJogDirection.LEFT
    } else {
        if (raw.y > 0f) LiquidJogDirection.DOWN else LiquidJogDirection.UP
    }
}

/**
 * 툴바 전체의 색. 구조(플랫 1행 + 고정폭 캡 + dots)는 공용이 소유하고 색은
 * 호출 측이 골라 넣는다 — hex가 이 파일로 새면 두 화면 중 하나는 망가진다.
 */
@Immutable
data class LiquidPalette(
    val shell: Brush,
    val shellBorder: Brush,
    val keyTop: Color,
    val keyBottom: Color,
    val keyStroke: Color,
    val keyTopHighlight: Color,
    val keyLabel: Color,
    val accentTop: Color,
    val accentBottom: Color,
    val accentStroke: Color,
    val accentLabel: Color,
    // 홀드(롱프레스 고정) 상태 색. 일시 래치(accent)와 색으로 구분된다.
    val heldTop: Color = Color(0xFFFFC963),
    val heldBottom: Color = Color(0xFFD4872C),
    val heldStroke: Color = Color(0x8CFFE2B0),
    val heldLabel: Color = Color(0xFF241300),
    val dotActive: Color,
    val dotIdle: Color,
    val jogShellTop: Color,
    val jogShellBottom: Color,
    val jogStroke: Color,
    val jogWell: Color,
    val jogWellStroke: Color,
    val jogPipIdle: Color,
    val jogPipActive: Color,
    val jogKnobTop: Color,
    val jogKnobBottom: Color,
    val jogKnobStroke: Color,
)

/** 터미널: 기존 `ExtraKeysBar`의 hex 팔레트를 그대로 옮긴다. 다크 테마 고정. */
val LiquidTerminalPalette: LiquidPalette = LiquidPalette(
    shell = Brush.verticalGradient(listOf(Color(0xF2242E39), Color(0xF0161D25), Color(0xEE0D115))),
    shellBorder = Brush.verticalGradient(listOf(Color(0x2EFFFFFF), Color(0x0DFFFFFF))),
    keyTop = Color(0x26FFFFFF),
    keyBottom = Color(0x0CFFFFFF),
    keyStroke = Color(0x1FFFFFFF),
    keyTopHighlight = Color(0x2BFFFFFF),
    keyLabel = Color(0xFFC9D4DF),
    accentTop = Color(0xFF63B4FF),
    accentBottom = Color(0xFF2C79D4),
    accentStroke = Color(0x6ECFEBFF),
    accentLabel = Color(0xFF06121F),
    dotActive = Color(0xFFB8C2CC),
    dotIdle = Color(0x33B8C2CC),
    jogShellTop = Color(0x2AFFFFFF),
    jogShellBottom = Color(0x0AFFFFFF),
    jogStroke = Color(0x2EFFFFFF),
    jogWell = Color(0x2E000000),
    jogWellStroke = Color(0x1AFFFFFF),
    jogPipIdle = Color(0x4DB8C2CC),
    jogPipActive = Color(0xFF4DA3FF),
    jogKnobTop = Color(0xFFEFF4F9),
    jogKnobBottom = Color(0xFF9FB0C0),
    jogKnobStroke = Color(0x4DFFFFFF),
)

/**
 * 화면연결: liquid glass의 색과 투명도(MaterialTheme 연동).
 *
 * `liquidGlassSurface`가 쓰던 surface 0.88→0.74 셸과 onSurface 기반 캡 tint를
 * 터미널 구조 위에 얹은 값이다. 뒤에 원격 화면이 비치는 이유를 잃지 않도록
 * 셸을 불투명으로 바꾸지 않는다.
 */
@Composable
fun liquidGlassPalette(colorScheme: ColorScheme = MaterialTheme.colorScheme): LiquidPalette {
    val surface = colorScheme.surface
    val onSurface = colorScheme.onSurface
    val primary = colorScheme.primary
    return remember(surface, onSurface, primary, colorScheme.onPrimary, colorScheme.onSurfaceVariant) {
        LiquidPalette(
            shell = Brush.verticalGradient(listOf(surface.copy(alpha = 0.88f), surface.copy(alpha = 0.74f))),
            shellBorder = Brush.verticalGradient(listOf(onSurface.copy(alpha = 0.22f), onSurface.copy(alpha = 0.06f))),
            keyTop = onSurface.copy(alpha = 0.14f),
            keyBottom = onSurface.copy(alpha = 0.05f),
            keyStroke = onSurface.copy(alpha = 0.12f),
            keyTopHighlight = onSurface.copy(alpha = 0.17f),
            keyLabel = onSurface,
            accentTop = primary.copy(alpha = 0.85f),
            accentBottom = primary.copy(alpha = 0.7f),
            accentStroke = primary,
            accentLabel = colorScheme.onPrimary,
            dotActive = colorScheme.onSurfaceVariant,
            dotIdle = onSurface.copy(alpha = 0.22f),
            jogShellTop = onSurface.copy(alpha = 0.12f),
            jogShellBottom = onSurface.copy(alpha = 0.04f),
            jogStroke = onSurface.copy(alpha = 0.15f),
            // well은 두 테마에서 모두 '파인 홈'으로 읽혀야 해서 고정 블랙 알파.
            jogWell = Color(0x2E000000),
            jogWellStroke = onSurface.copy(alpha = 0.10f),
            jogPipIdle = onSurface.copy(alpha = 0.30f),
            jogPipActive = primary,
            jogKnobTop = onSurface.copy(alpha = 0.95f),
            jogKnobBottom = onSurface.copy(alpha = 0.62f),
            jogKnobStroke = onSurface.copy(alpha = 0.30f),
        )
    }
}

/**
 * 툴바 캡 하나. 화면은 [id]로만 무엇이 실행될지 알고, 이 레이어는 그걸 모른다.
 * 설정에서 숨김/순서 저장의 대상이 라벨이 아니라 id이기 때문이다.
 */
@Immutable
data class LiquidItem(
    val id: String,
    val label: String,
    val icon: ImageVector? = null,
    val latched: Boolean = false,
    /** 홀드(롱프레스 고정) 상태. [latched](일시 래치)와 색으로 구분된다. */
    val held: Boolean = false,
    val onClick: () -> Unit,
    val onLongClick: (() -> Unit)? = null,
)

/**
 * 캡 라벨 해석. `@StringRes`를 주는 캡(드래그·모니터·클립보드 등 한/영이 갈리는
 * 것)은 여기서 리소스를 읽는다 — 저장소에 라벨이 아니라 id만 넣는 설계의 뒷부분.
 */
@ReadOnlyComposable
@Composable
fun ToolbarCapsule.liquidLabel(): String = labelRes?.let { stringResource(it) } ?: label.orEmpty()

/** 세로 스와이프 한 장. [title]은 그리지 않고 접근성 라벨로만 쓴다. */
@Immutable
data class LiquidSlot(val title: String, val items: List<LiquidItem>)

/**
 * 플랫 1행 하단 바. 좌측은 슬롯당 캡 한 행(넘치면 페이지 안에서 좌우 스크롤),
 * 우측에 조그 패드와 현재 슬롯 dots만 둔다 — 슬롯 제목 텍스트는 없다(owner 결정).
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun LiquidToolbar(
    slots: List<LiquidSlot>,
    palette: LiquidPalette,
    modifier: Modifier = Modifier,
    jog: @Composable () -> Unit,
) {
    require(slots.isNotEmpty()) { "LiquidToolbar needs at least one slot" }
    /*
     * Wrap-around를 유지하면서 **첫 진입은 항상 0행**이어야 한다.
     * 변경 전 정책 - 시작 페이지를 Int.MAX_VALUE/2로 잡았다.
     * 변경 후 정책 - 그 값 아래로 slots.size의 배수까지 내린 페이지에서 시작한다.
     * 이유 - MAX_VALUE/2는 행 개수로 나누어떨어지지 않는다. 화면연결(4행)은
     *   mod 4 = 3이라 앱이 **F1~F12가 가득 찬 가장 긴 행**에서 열렸고, 터미널(3행)은
     *   mod 3 = 0이라 우연히 첫 행이 맞았다. 행이 늘어나는 순간 진입 행이 꼬인다.
     * 영향 범위 - 두 화면 하단 바의 초기 표시 행. 좌우 스크롤과는 무관하다.
     */
    val firstPage = remember(slots.size) { Int.MAX_VALUE / 2 / slots.size * slots.size }
    val pager = rememberPagerState(initialPage = firstPage, pageCount = { Int.MAX_VALUE })
    val slotIndex = pager.currentPage.mod(slots.size)
    val shellShape = RoundedCornerShape(LiquidToolbarCornerRadius)
    Row(
        modifier
            .fillMaxWidth()
            .padding(vertical = LiquidToolbarMargin)
            .height(LiquidToolbarHeight)
            .clip(shellShape)
            .background(palette.shell, shellShape)
            .border(1.dp, palette.shellBorder, shellShape)
            .padding(
                horizontal = LiquidToolbarHorizontalPadding,
                vertical = LiquidToolbarVerticalPadding,
            ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        VerticalPager(
            state = pager,
            modifier = Modifier.weight(1f).fillMaxHeight(),
            pageSpacing = 6.dp,
        ) { page ->
            val items = slots[Math.floorMod(page, slots.size)].items
            Row(
                Modifier
                    .fillMaxHeight()
                    // 폭을 viewport 이상으로 박는다. content 폭으로 재면 캡이 몇
                    // 안 되는 행(화면연결 제어행 4개)이 페이지 가운데로 밀려 보인다
                    // (owner: 버튼은 가운데가 아니라 왼쪽 정렬). 여백은 항상 우측에 남는다.
                    .fillMaxWidth()
                    // 무한 pager는 페이지를 재활용하므로 state를 page로 키운다.
                    // 안 하면 한 페이지에서 스크롤한 위치가 다음 페이지로 이어진다.
                    .horizontalScroll(remember(page) { ScrollState(0) }),
                horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.Start),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                items.forEach { item ->
                    LiquidKey(item = item, palette = palette)
                }
            }
        }
        Box(Modifier.fillMaxHeight(), contentAlignment = Alignment.Center) {
            jog()
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            slots.indices.forEach { index ->
                Box(
                    Modifier
                        .padding(vertical = 1.dp)
                        .size(4.dp)
                        .clip(CircleShape)
                        .background(if (index == slotIndex) palette.dotActive else palette.dotIdle),
                )
            }
        }
    }
}

/** 글래스 킷캡. 라벨이 [LiquidKeyMinWidth]보다 넓으면 캡이 같이 늘어난다. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun LiquidKey(
    item: LiquidItem,
    palette: LiquidPalette,
    modifier: Modifier = Modifier,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.955f else 1f, label = "keySqueeze")
    Box(
        modifier
            .width(LiquidKeyWidth)
            .height(LiquidKeyHeight)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clip(RoundedCornerShape(12.dp))
            .background(
                when {
                    item.held -> Brush.verticalGradient(listOf(palette.heldTop, palette.heldBottom))
                    item.latched -> Brush.verticalGradient(listOf(palette.accentTop, palette.accentBottom))
                    else -> Brush.verticalGradient(listOf(palette.keyTop, palette.keyBottom))
                },
            )
            .border(
                1.dp,
                when {
                    item.held -> palette.heldStroke
                    item.latched -> palette.accentStroke
                    else -> palette.keyStroke
                },
                RoundedCornerShape(12.dp),
            )
            .combinedClickable(
                interactionSource = interaction,
                indication = null,
                onClick = item.onClick,
                onLongClick = item.onLongClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        // 상단 1px 하이라이트: 캡이 평면 카드가 아니라 볼록한 킷캡으로 읽히는 포인트.
        Box(Modifier.align(Alignment.TopCenter).fillMaxWidth().height(1.dp).background(palette.keyTopHighlight))
        val icon = item.icon
        val keyColor = when {
            item.held -> palette.heldLabel
            item.latched -> palette.accentLabel
            else -> palette.keyLabel
        }
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = item.label,
                modifier = Modifier.size(19.dp),
                tint = keyColor,
            )
        } else {
            Text(
                item.label,
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 7.dp),
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                fontWeight = if (item.latched || item.held) FontWeight.SemiBold else FontWeight.Medium,
                color = keyColor,
            )
        }
    }
}

/**
 * 아날로그 방향 패드. 화면연결에서는 DPAD 키로, 터미널에서는 방향 escape로
 * 매핑된다 — 이 레이어는 그 차이를 모른다.
 *
 * [onGestureBegan]/[onGestureEnded]는 조그 중 수식 랫치를 유지해야 하는 쪽(터미널)이
 * 쓴다. 한 제스처 안에서 SHIFT+드래그가 한 번만 나가면 안 되기 때문.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun LiquidJogPad(
    palette: LiquidPalette,
    onDirection: (LiquidJogDirection) -> Unit,
    modifier: Modifier = Modifier,
    padSize: Dp = LiquidJogPadSize,
    repeatMs: Long = LiquidJogRepeatMs,
    accessibilityLabel: String = stringResource(R.string.jog_pad_label),
    onGestureBegan: () -> Unit = {},
    onGestureEnded: () -> Unit = {},
) {
    var knob by remember { mutableStateOf(Offset.Zero) }
    var direction by remember { mutableStateOf<LiquidJogDirection?>(null) }
    val latestOnDirection by rememberUpdatedState(onDirection)
    val jogContext = LocalContext.current
    val neutralLabel = stringResource(R.string.jog_pad_neutral)
    val touchSlop = LocalViewConfiguration.current.touchSlop

    /*
     * 조그 가속 ("계속 밀고 있으면 가속되게, 너무 빠르지는 않게")
     *
     * 변경 전 정책 - 방향이 유지되는 동안 160ms 고정 주기로 반복했다.
     * 변경 후 정책 - 처음 3번은 160ms, 그 뒤 한 번마다 주기를 15% 줄여 60ms 에서 멈춘다
     *   ([liquidJogRepeatDelay]). 방향이 바뀌거나 손을 떼면 처음 주기로 돌아간다.
     * 변경 이유 - 긴 이동(긴 줄의 커서, 멀리 있는 항목)이 고정 주기로는 느렸다.
     * 영향 범위 - 화면 연결·터미널 툴바의 조그 패드 반복 간격만. 첫 전송·방향 판정·진동은 그대로.
     */
    LaunchedEffect(direction) {
        val held = direction ?: return@LaunchedEffect
        var sent = 0
        while (true) {
            latestOnDirection(held)
            performJogVibration(jogContext)
            delay(liquidJogRepeatDelay(sent, repeatMs))
            sent += 1
        }
    }

    Box(
        Modifier
            .then(modifier)
            .size(padSize)
            .semantics {
                contentDescription = accessibilityLabel
                stateDescription = direction?.label ?: neutralLabel
            }
            .clip(CircleShape)
            .background(Brush.verticalGradient(listOf(palette.jogShellTop, palette.jogShellBottom)))
            .border(1.dp, palette.jogStroke, CircleShape)
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val origin = down.position
                    var dragging = false
                    knob = Offset.Zero
                    direction = null
                    onGestureBegan()
                    // size는 PointerInputScope의 픽셀 치수(패드 실제 크기).
                    val side = minOf(size.width, size.height).toFloat()
                    val radius = side / 2f
                    val knobSizePx = side * LiquidJogKnobRatio
                    val travel = (radius - knobSizePx / 2f).coerceAtLeast(1f)
                    val deadZone = side * LiquidJogDeadZoneRatio
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.pressed }
                        if (change == null) {
                            knob = Offset.Zero
                            direction = null
                            onGestureEnded()
                            break
                        }
                        val offset = change.position - origin
                        if (dragging || hypot(offset.x, offset.y) > touchSlop * 0.5f) {
                            dragging = true
                            val distance = hypot(offset.x, offset.y)
                            knob = if (distance > travel) offset * (travel / distance) else offset
                            direction = liquidJogDirection(offset, deadZone)
                            change.consume()
                        }
                    }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        // 안쪽 well: 평평한 원판이 아니라 노브가 올라타는 그릇으로 읽히게.
        Box(
            Modifier
                .size(padSize * 0.68f)
                .clip(CircleShape)
                .background(palette.jogWell)
                .border(1.dp, palette.jogWellStroke, CircleShape),
        )
        LiquidPip(Modifier.align(Alignment.TopCenter), direction == LiquidJogDirection.UP, palette)
        LiquidPip(Modifier.align(Alignment.BottomCenter), direction == LiquidJogDirection.DOWN, palette)
        LiquidPip(Modifier.align(Alignment.CenterStart), direction == LiquidJogDirection.LEFT, palette)
        LiquidPip(Modifier.align(Alignment.CenterEnd), direction == LiquidJogDirection.RIGHT, palette)
        Box(
            Modifier
                .size(padSize * LiquidJogKnobRatio)
                .offset { IntOffset(knob.x.roundToInt(), knob.y.roundToInt()) }
                .graphicsLayer { alpha = if (direction == null) 0.78f else 1f }
                .clip(CircleShape)
                .background(Brush.verticalGradient(listOf(palette.jogKnobTop, palette.jogKnobBottom)))
                .border(1.dp, palette.jogKnobStroke, CircleShape),
        )
    }
}

@Composable
private fun LiquidPip(modifier: Modifier, active: Boolean, palette: LiquidPalette) {
    Box(
        modifier
            .padding(5.dp)
            .size(4.dp)
            .clip(CircleShape)
            .background(if (active) palette.jogPipActive else palette.jogPipIdle),
    )
}
