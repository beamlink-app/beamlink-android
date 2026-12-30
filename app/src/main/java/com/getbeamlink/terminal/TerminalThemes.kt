package com.getbeamlink.terminal

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.getbeamlink.R
import com.termux.terminal.TerminalColorScheme
import com.termux.terminal.TerminalColors
import com.termux.terminal.TerminalEmulator
import com.termux.terminal.TextStyle
import org.json.JSONObject

/**
 * Terminal color theme for the workspace session screen.
 *
 * 변경 전 정책 - 터미널 배경(#101418)과 글자색·ANSI 16색이 코드에 고정돼 있었다.
 * 변경 후 정책 - 프리셋 테마를 고를 수 있다. 기본값은 모든 터미널에 적용되고, 프로젝트마다
 *   따로 고르면 그 프로젝트의 세션만 그 테마로 그린다. 선택은 폰에만 저장한다.
 * 변경 이유 - 워크스페이스 테마 기능 요청.
 * 영향 범위 - 세션 화면 터미널 영역(배경, 기본 글자/커서색, ANSI 0~15)과 스크롤백 스냅샷.
 *   256색 확장 팔레트, 트루컬러, 하단 키 바 색은 그대로다.
 */
data class TerminalTheme(
    val id: String,
    val name: String,
    val background: Int,
    val foreground: Int,
    val cursor: Int,
    /** ANSI 0–15, or null to keep the stock xterm colors. */
    val ansi: IntArray?,
) {
    val isLight: Boolean
        get() {
            val r = (background shr 16) and 0xFF
            val g = (background shr 8) and 0xFF
            val b = background and 0xFF
            return (r * 299 + g * 587 + b * 114) / 1000 > 140
        }

    override fun equals(other: Any?): Boolean = other is TerminalTheme && other.id == id
    override fun hashCode(): Int = id.hashCode()
}

private fun hex(vararg colors: Long): IntArray = IntArray(colors.size) { colors[it].toInt() }

object TerminalThemes {
    val Default = TerminalTheme(
        id = "beamlink",
        name = "BeamLink",
        background = 0xFF101418.toInt(),
        foreground = 0xFFFFFFFF.toInt(),
        cursor = 0xFFFFFFFF.toInt(),
        ansi = null,
    )

    val All: List<TerminalTheme> = listOf(
        Default,
        TerminalTheme(
            "tokyo_night", "Tokyo Night", 0xFF1A1B26.toInt(), 0xFFC0CAF5.toInt(), 0xFFC0CAF5.toInt(),
            hex(
                0xFF15161E, 0xFFF7768E, 0xFF9ECE6A, 0xFFE0AF68, 0xFF7AA2F7, 0xFFBB9AF7, 0xFF7DCFFF, 0xFFA9B1D6,
                0xFF414868, 0xFFF7768E, 0xFF9ECE6A, 0xFFE0AF68, 0xFF7AA2F7, 0xFFBB9AF7, 0xFF7DCFFF, 0xFFC0CAF5,
            ),
        ),
        TerminalTheme(
            "dracula", "Dracula", 0xFF282A36.toInt(), 0xFFF8F8F2.toInt(), 0xFFF8F8F2.toInt(),
            hex(
                0xFF21222C, 0xFFFF5555, 0xFF50FA7B, 0xFFF1FA8C, 0xFFBD93F9, 0xFFFF79C6, 0xFF8BE9FD, 0xFFF8F8F2,
                0xFF6272A4, 0xFFFF6E6E, 0xFF69FF94, 0xFFFFFFA5, 0xFFD6ACFF, 0xFFFF92DF, 0xFFA4FFFF, 0xFFFFFFFF,
            ),
        ),
        TerminalTheme(
            "nord", "Nord", 0xFF2E3440.toInt(), 0xFFD8DEE9.toInt(), 0xFFD8DEE9.toInt(),
            hex(
                0xFF3B4252, 0xFFBF616A, 0xFFA3BE8C, 0xFFEBCB8B, 0xFF81A1C1, 0xFFB48EAD, 0xFF88C0D0, 0xFFE5E9F0,
                0xFF4C566A, 0xFFBF616A, 0xFFA3BE8C, 0xFFEBCB8B, 0xFF81A1C1, 0xFFB48EAD, 0xFF8FBCBB, 0xFFECEFF4,
            ),
        ),
        TerminalTheme(
            "gruvbox_dark", "Gruvbox Dark", 0xFF282828.toInt(), 0xFFEBDBB2.toInt(), 0xFFEBDBB2.toInt(),
            hex(
                0xFF282828, 0xFFCC241D, 0xFF98971A, 0xFFD79921, 0xFF458588, 0xFFB16286, 0xFF689D6A, 0xFFA89984,
                0xFF928374, 0xFFFB4934, 0xFFB8BB26, 0xFFFABD2F, 0xFF83A598, 0xFFD3869B, 0xFF8EC07C, 0xFFEBDBB2,
            ),
        ),
        TerminalTheme(
            "solarized_dark", "Solarized Dark", 0xFF002B36.toInt(), 0xFF839496.toInt(), 0xFF93A1A1.toInt(),
            hex(
                0xFF073642, 0xFFDC322F, 0xFF859900, 0xFFB58900, 0xFF268BD2, 0xFFD33682, 0xFF2AA198, 0xFFEEE8D5,
                0xFF002B36, 0xFFCB4B16, 0xFF586E75, 0xFF657B83, 0xFF839496, 0xFF6C71C4, 0xFF93A1A1, 0xFFFDF6E3,
            ),
        ),
        TerminalTheme(
            "github_light", "GitHub Light", 0xFFFFFFFF.toInt(), 0xFF24292F.toInt(), 0xFF044289.toInt(),
            hex(
                0xFF24292F, 0xFFCF222E, 0xFF116329, 0xFF4D2D00, 0xFF0969DA, 0xFF8250DF, 0xFF1B7C83, 0xFF6E7781,
                0xFF57606A, 0xFFA40E26, 0xFF1A7F37, 0xFF633C01, 0xFF218BFF, 0xFFA475F9, 0xFF3192AA, 0xFF8C959F,
            ),
        ),
        TerminalTheme(
            "solarized_light", "Solarized Light", 0xFFFDF6E3.toInt(), 0xFF657B83.toInt(), 0xFF586E75.toInt(),
            hex(
                0xFF073642, 0xFFDC322F, 0xFF859900, 0xFFB58900, 0xFF268BD2, 0xFFD33682, 0xFF2AA198, 0xFFEEE8D5,
                0xFF002B36, 0xFFCB4B16, 0xFF586E75, 0xFF657B83, 0xFF839496, 0xFF6C71C4, 0xFF93A1A1, 0xFFFDF6E3,
            ),
        ),
    )

    fun byId(id: String?): TerminalTheme? = All.firstOrNull { it.id == id }

    /** Stock palette (xterm 256 + Termux default fg/bg/cursor) to rebuild a theme on top of. */
    private val stockColors: IntArray = TerminalColorScheme().mDefaultColors.copyOf()

    /**
     * Make [theme] the palette of [emulator]. The vendored emulator reads its
     * defaults from the shared scheme on every color reset, so the shared scheme
     * is rewritten too; only the session on screen is ever drawn, and each one is
     * re-themed when it is shown.
     */
    fun apply(theme: TerminalTheme, emulator: TerminalEmulator?) {
        val target = TerminalColors.COLOR_SCHEME.mDefaultColors
        System.arraycopy(stockColors, 0, target, 0, target.size)
        theme.ansi?.forEachIndexed { index, color -> target[index] = color }
        target[TextStyle.COLOR_INDEX_FOREGROUND] = theme.foreground
        target[TextStyle.COLOR_INDEX_BACKGROUND] = theme.background
        target[TextStyle.COLOR_INDEX_CURSOR] = theme.cursor
        emulator?.mColors?.reset()
    }
}

/**
 * Header/footer colors of the session screen taken from the terminal theme, so the
 * top bar, tabs, find strip, key bar and system bars match the terminal itself.
 */
data class TerminalChromeColors(
    val background: Color,
    /** Bars that sit on the terminal (find strip, tab chips): slightly lifted. */
    val raised: Color,
    val content: Color,
    val muted: Color,
    val tab: Color,
    val selectedTab: Color,
    val isLight: Boolean,
)

fun TerminalTheme.chrome(): TerminalChromeColors {
    val bg = Color(background)
    val fg = Color(foreground)
    return TerminalChromeColors(
        background = bg,
        raised = lerp(bg, fg, 0.07f),
        content = fg,
        muted = fg.copy(alpha = 0.62f),
        tab = fg.copy(alpha = 0.06f),
        selectedTab = fg.copy(alpha = 0.16f),
        isLight = isLight,
    )
}

/**
 * Key bar palette for the theme. The default theme keeps the original key bar
 * exactly; other themes derive every surface from their background/foreground
 * and their blue for the latched (accent) keys.
 */
fun TerminalTheme.toolbarPalette(): com.getbeamlink.ui.LiquidPalette {
    if (this == TerminalThemes.Default) return com.getbeamlink.ui.LiquidTerminalPalette
    val bg = Color(background)
    val fg = Color(foreground)
    val blue = Color(ansi?.getOrNull(12) ?: ansi?.getOrNull(4) ?: 0xFF4DA3FF.toInt())
    val light = isLight
    return com.getbeamlink.ui.LiquidTerminalPalette.copy(
        shell = Brush.verticalGradient(listOf(lerp(bg, fg, 0.08f), lerp(bg, fg, 0.03f))),
        shellBorder = Brush.verticalGradient(listOf(fg.copy(alpha = 0.18f), fg.copy(alpha = 0.05f))),
        keyTop = fg.copy(alpha = 0.15f),
        keyBottom = fg.copy(alpha = 0.05f),
        keyStroke = fg.copy(alpha = 0.12f),
        keyTopHighlight = fg.copy(alpha = 0.17f),
        keyLabel = fg.copy(alpha = 0.9f),
        accentTop = blue,
        accentBottom = lerp(blue, Color.Black, 0.25f),
        accentStroke = blue.copy(alpha = 0.43f),
        accentLabel = bg,
        dotActive = fg.copy(alpha = 0.75f),
        dotIdle = fg.copy(alpha = 0.2f),
        jogShellTop = fg.copy(alpha = 0.16f),
        jogShellBottom = fg.copy(alpha = 0.04f),
        jogStroke = fg.copy(alpha = 0.18f),
        jogWell = Color.Black.copy(alpha = if (light) 0.06f else 0.18f),
        jogWellStroke = fg.copy(alpha = 0.10f),
        jogPipIdle = fg.copy(alpha = 0.30f),
        jogPipActive = blue,
        jogKnobTop = if (light) Color.White else lerp(fg, Color.White, 0.5f),
        jogKnobBottom = lerp(fg, bg, 0.35f),
        jogKnobStroke = fg.copy(alpha = 0.3f),
    )
}

/**
 * What the activity draws behind the system bars while a terminal session is on
 * screen (null = the app's own background), and whether bar icons must be dark.
 */
object TerminalChrome {
    var backdrop by androidx.compose.runtime.mutableStateOf<Color?>(null)
    var lightSystemBars by androidx.compose.runtime.mutableStateOf<Boolean?>(null)
}

/** Theme choice kept on the phone: one default plus per-project overrides (project path). */
object TerminalThemeStore {
    private const val PREFS = "beamlink_terminal_theme"
    private const val KEY_DEFAULT = "default_theme_v1"
    private const val KEY_PROJECTS = "project_themes_v1"

    fun defaultTheme(context: Context): TerminalTheme =
        TerminalThemes.byId(prefs(context).getString(KEY_DEFAULT, null)) ?: TerminalThemes.Default

    fun projectThemeId(context: Context, projectPath: String?): String? {
        if (projectPath == null) return null
        return projectMap(context)[projectPath]?.takeIf { TerminalThemes.byId(it) != null }
    }

    fun themeFor(context: Context, projectPath: String?): TerminalTheme =
        TerminalThemes.byId(projectThemeId(context, projectPath)) ?: defaultTheme(context)

    fun setDefault(context: Context, theme: TerminalTheme) {
        prefs(context).edit().putString(KEY_DEFAULT, theme.id).apply()
    }

    /** null clears the override so the project follows the default again. */
    fun setForProject(context: Context, projectPath: String, theme: TerminalTheme?) {
        val map = projectMap(context).toMutableMap()
        if (theme == null) map.remove(projectPath) else map[projectPath] = theme.id
        val json = JSONObject()
        map.forEach { (path, id) -> json.put(path, id) }
        prefs(context).edit().putString(KEY_PROJECTS, json.toString()).apply()
    }

    private fun projectMap(context: Context): Map<String, String> {
        val text = prefs(context).getString(KEY_PROJECTS, null) ?: return emptyMap()
        return runCatching {
            val json = JSONObject(text)
            json.keys().asSequence().associateWith { json.optString(it) }
        }.getOrDefault(emptyMap())
    }

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}

/** Which theme the picker edits: the default for every session, or one project's override. */
enum class ThemeScope { DEFAULT, PROJECT }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TerminalThemeSheet(
    current: TerminalTheme,
    projectName: String?,
    /** The project override when it exists (null = follows the default). */
    projectThemeId: String?,
    initialScope: ThemeScope,
    onPick: (ThemeScope, TerminalTheme) -> Unit,
    onClearProject: () -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var scope by remember { mutableStateOf(initialScope) }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 24.dp)) {
            Text(stringResource(R.string.terminal_theme), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            if (projectName != null) {
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = scope == ThemeScope.PROJECT,
                        onClick = { scope = ThemeScope.PROJECT },
                        label = { Text(stringResource(R.string.terminal_theme_project_only, projectName)) },
                    )
                    FilterChip(
                        selected = scope == ThemeScope.DEFAULT,
                        onClick = { scope = ThemeScope.DEFAULT },
                        label = { Text(stringResource(R.string.terminal_theme_default_all)) },
                    )
                }
                if (scope == ThemeScope.PROJECT && projectThemeId != null) {
                    Text(
                        stringResource(R.string.terminal_theme_follow_default),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .padding(top = 8.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .clickableCard(onClearProject)
                            .padding(horizontal = 4.dp, vertical = 4.dp),
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            LazyColumn(Modifier.heightIn(max = 460.dp)) {
                items(TerminalThemes.All, key = { it.id }) { theme ->
                    ThemeRow(theme = theme, selected = theme.id == current.id) { onPick(scope, theme) }
                }
            }
        }
    }
}

@Composable
private fun ThemeRow(theme: TerminalTheme, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickableCard(onClick)
            .padding(horizontal = 4.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .width(132.dp)
                .height(44.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(Color(theme.background))
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(8.dp))
                .padding(horizontal = 8.dp, vertical = 4.dp),
        ) {
            Column {
                Text("$ ls -la", color = Color(theme.foreground), fontFamily = FontFamily.Monospace, fontSize = 11.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(3.dp), modifier = Modifier.padding(top = 4.dp)) {
                    val swatches = theme.ansi?.copyOfRange(1, 7)
                        ?: intArrayOf(0xFFCD0000.toInt(), 0xFF00CD00.toInt(), 0xFFCDCD00.toInt(), 0xFF6495ED.toInt(), 0xFFCD00CD.toInt(), 0xFF00CDCD.toInt())
                    swatches.forEach { color ->
                        Box(Modifier.size(9.dp).clip(CircleShape).background(Color(color)))
                    }
                }
            }
        }
        Spacer(Modifier.width(12.dp))
        Text(theme.name, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        if (selected) {
            Icon(Icons.Filled.Check, contentDescription = stringResource(R.string.state_selected), tint = MaterialTheme.colorScheme.primary)
        }
    }
}
