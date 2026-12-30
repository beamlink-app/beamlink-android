package com.getbeamlink.ui

import android.view.KeyEvent

/**
 * 하단 툴바 사용자 정의 키 (WON-221).
 *
 * 변경 전 정책 - 툴바 캡은 `ToolbarCapsule` 카탈로그에 박힌 것만 가능했고 설정은
 *   id on/off만 고를 수 있었다.
 * 변경 후 정책 - 사용자가 키보드 입력 한 글자와 수식(shift/ctrl/alt/cmd) 조합으로
 *   캡을 추가한다. 캡 배치(몇 행의 몇 번째)는 `List<List<String>>`(행 × 캡 id 순서)로
 *   저장하고, 기본 캡은 카탈로그에서 사라지지 않는 한 항상 표시된다(삭제·제외 불가).
 * 이유 - "on/off만 가능한 툴바를 진짜 커스텀으로"가 이슈 요구다. 기본 캡은 기능의
 *   마지막 접근 경로인 것들이 있어(모니터 전환, 드래그, PASTE) 제외를 막고, 새 행
 *   배치는 카탈로그 page 값과 독립적으로 움직일 수 있게 별도 저장값으로 뒀다.
 * 영향 범위 - `AppSettings`의 저장값 4종(화면연결·터미널 각 커스텀 키/행 배치),
 *   `SettingsScreen` 레이아웃 편집기, 화면연결 `ControlBar`, 터미널 `LiquidToolbar`.
 *   [modifiers] 비트는 wire `modifierFlags` 규약(SHIFT=1, CTRL=2, ALT=4, META=8)과
 *   같아서 화면연결 전송에서 그대로 OR해 쓴다.
 */
data class CustomToolbarKey(
    /** 저장값 식별자. `custom.<uuid>` — 카탈로그 id(`screen.*`, `term.*`)와 절대 겹치지 않게. */
    val id: String,
    /** 문자 키(코드포인트 1개, 한글 등 비 ASCII 포함). [special]과 정확히 하나만 설정. */
    val char: String? = null,
    /** 특수 키(WON-221 후속). [char]와 정확히 하나만 설정. */
    val special: SpecialKey? = null,
    /** [CustomToolbarKey] 상수 비트 OR. */
    val modifiers: Int = 0,
) {
    init {
        require((char == null) != (special == null)) {
            "custom toolbar key must carry exactly one of char/special"
        }
    }

    companion object {
        /** wire `modifierFlags`와 같은 규약. `RemoteSurfaceView.pressSpecialKey` 참고. */
        const val SHIFT = 1
        const val CTRL = 2
        const val ALT = 4
        const val META = 8

        fun idOf(uuid: String): String = "custom.$uuid"

        fun ofChar(id: String, char: String, modifiers: Int = 0) =
            CustomToolbarKey(id = id, char = char, modifiers = modifiers)

        fun ofSpecial(id: String, special: SpecialKey, modifiers: Int = 0) =
            CustomToolbarKey(id = id, special = special, modifiers = modifiers)
    }
}

/**
 * 커스텀 키로 단독 추가할 수 있는 일반적인 특수키 (WON-221 후속).
 *
 * 변경 전 정책 - 커스텀 키는 한 글자 문자만 가능했다. ESC·Enter·F키 같은 특수키는
 *   카탈로그 기본 캡에 있는 것 외에는 추가할 수 없었다.
 * 변경 후 정책 - 맥 키보드의 일반 특수키 28종을 [SpecialKey]로 정의해 단독 버튼으로
 *   추가한다. INSERT는 맥 키보드에 없어(호스트에 대응 키가 없다) 제외했다.
 * 이유 - "키 추가할 때 특수키 단독 추가" 요구. [id]는 저장값이라 함부로 바꾸지
 *   않는다. 화면연결은 Android keycode로, 터미널은 xterm 바이트로 각각 인코딩된다.
 */
enum class SpecialKey(val id: String, val label: String) {
    ESC("esc", "ESC"),
    TAB("tab", "TAB"),
    ENTER("enter", "⏎"),
    BACKSPACE("backspace", "⌫"),
    DELETE("delete", "⌦"),
    SPACE("space", "SPC"),
    LEFT("left", "←"),
    UP("up", "↑"),
    DOWN("down", "↓"),
    RIGHT("right", "→"),
    HOME("home", "HOME"),
    END("end", "END"),
    PAGE_UP("pgup", "PGUP"),
    PAGE_DOWN("pgdn", "PGDN"),
    F1("f1", "F1"), F2("f2", "F2"), F3("f3", "F3"), F4("f4", "F4"),
    F5("f5", "F5"), F6("f6", "F6"), F7("f7", "F7"), F8("f8", "F8"),
    F9("f9", "F9"), F10("f10", "F10"), F11("f11", "F11"), F12("f12", "F12"),
    ;

    companion object {
        fun byId(id: String): SpecialKey? = entries.firstOrNull { it.id == id }

        /** 추가 다이얼로그의 특수키 칩 순서(카테고리 묶음). */
        val PickerOrder: List<SpecialKey> = entries.toList()
    }
}

/** 툴바가 가질 수 있는 최대 행 수. 이슈 요구: 최대 5행, 행은 드롭다운으로 고른다. */
const val MAX_TOOLBAR_ROWS = 5

/**
 * 캡에 그릴 라벨: 수식 기호(⌃⌥⇧⌘)를 Mac 관례 순서로 붙이고 입력 키를 이어 붙인다.
 * 이슈 요구: "버튼 표시에는 {각 modifier key 아이콘} + {입력키}".
 */
fun customKeyLabel(key: CustomToolbarKey): String = buildString {
    if (key.modifiers and CustomToolbarKey.CTRL != 0) append("⌃")
    if (key.modifiers and CustomToolbarKey.ALT != 0) append("⌥")
    if (key.modifiers and CustomToolbarKey.SHIFT != 0) append("⇧")
    if (key.modifiers and CustomToolbarKey.META != 0) append("⌘")
    append(key.special?.label ?: key.char.orEmpty())
}

/**
 * 저장된 행 배치 + 카탈로그 기본 캡을 합쳐 실제로 그릴 행 목록(id 순서)을 만든다.
 *
 * 변경 전 정책 - `toolbarPagesOf(toolbarCapsulesOf(catalog, enabledIds))`가 카탈로그
 *   `page` 값대로만 행을 나눴다.
 * 변경 후 정책 - 저장된 행 배치가 있으면 그 순서를 따르고, 없으면 카탈로그 page 배치가
 *   기본값이다. 저장 배치에 없는 기본 캡은 카탈로그 page 행(클램프) 끝에 되살린다 —
 *   기본 캡은 삭제·제외 불가이기 때문. 모르는 id(삭제된 커스텀 키 등)는 버리고,
 *   빈 행은 렌더링 dots가 헛돌지 않게 떨어뜨린다. 행 수는 [maxRows]를 넘으면 넘친
 *   분을 마지막 행에 합쳐 키가 사라지지 않게 한다.
 * 이유 - 설정 편집기와 두 화면의 렌더링이 같은 병합 규칙을 공유해야 행 번호(드롭다운
 *   1~5)와 실제 표시가 어긋나지 않는다.
 * 영향 범위 - `SettingsScreen` 레이아웃 편집기, 화면연결·터미널 `LiquidToolbar` 슬롯.
 *   편집기는 저장 배치(빈 행 포함)를 보여주고 이 함수는 렌더링용으로 빈 행을 떨어뜨린다.
 */
fun toolbarLayoutRows(
    catalog: List<ToolbarCapsule>,
    customIds: Set<String>,
    storedRows: List<List<String>>?,
    maxRows: Int = MAX_TOOLBAR_ROWS,
): List<List<String>> =
    mergeToolbarRows(catalog, customIds, storedRows, maxRows).map { it.toList() }.filter { it.isNotEmpty() }

/**
 * 편집기용 병합. 규칙은 [toolbarLayoutRows]와 같지만 빈 행을 떨어뜨리지 않는다 —
 * 편집기의 행 번호(드롭다운 1~5)가 저장 배치와 어긋나면 안 되기 때문.
 */
fun toolbarEditorGrid(
    catalog: List<ToolbarCapsule>,
    customIds: Set<String>,
    storedRows: List<List<String>>?,
    maxRows: Int = MAX_TOOLBAR_ROWS,
): List<List<String>> = mergeToolbarRows(catalog, customIds, storedRows, maxRows).map { it.toList() }

private fun mergeToolbarRows(
    catalog: List<ToolbarCapsule>,
    customIds: Set<String>,
    storedRows: List<List<String>>?,
    maxRows: Int,
): MutableList<MutableList<String>> {
    val knownIds = catalog.mapTo(mutableSetOf()) { it.id } + customIds
    val rows = storedRows
        ?.map { row -> row.filterTo(mutableListOf()) { it in knownIds } }
        ?.toMutableList()
        ?: catalog.groupBy { it.page }.toSortedMap().values
            .map { page -> page.mapTo(mutableListOf()) { it.id } }
            .toMutableList()
    if (rows.isEmpty()) rows.add(mutableListOf())
    // 행 상한 초과분은 마지막 행에 합친다(삭제 불가 원칙 — 키를 버리지 않는다).
    while (rows.size > maxRows) {
        val overflow = rows.removeAt(rows.lastIndex)
        rows[rows.lastIndex].addAll(overflow)
    }
    // 저장 배치에 없는 기본 캡을 카탈로그 page 행에 되살린다.
    val placed = rows.flatten().toSet()
    catalog.filter { it.id !in placed }
        .groupBy { it.page }
        .toSortedMap()
        .forEach { (page, capsules) ->
            val rowIndex = page.coerceAtMost(rows.lastIndex)
            rows[rowIndex].addAll(capsules.map { it.id })
        }
    return rows
}

/**
 * 행 배치 편집기가 쓰는 순수 연산 3종. 전부 복사본을 돌려준다(저장값 불변 유지).
 *
 * [toolbarRowsMoving]의 [targetIndex]가 -1이면 대상 행 끝에 붙인다. 같은 행 안의
 * 좌우 이동은 "제거 후 삽입" 순서라 원래 index 기준으로 계산해도 안전하다.
 * 마지막 행이 빌 때까지 이어 붙은 빈 행은 정리한다(가운데 빈 행은 편집 중 상태로
 * 남긴다 — 렌더링은 [toolbarLayoutRows]가 떨어뜨린다).
 */

/** [rowIndex]행 끝에 [id]를 추가한다. 부족한 행은 빈 행으로 채운다. */
fun toolbarRowsAdding(rows: List<List<String>>, id: String, rowIndex: Int): List<List<String>> =
    rows.map { it.toMutableList() }.toMutableList().apply {
        growTo(rowIndex)
        this[rowIndex].add(id)
    }.trimTrailingEmptyRows()

/** [id]를 [targetRow]행의 [targetIndex] 위치(-1이면 끝)로 옮긴다. */
fun toolbarRowsMoving(
    rows: List<List<String>>,
    id: String,
    targetRow: Int,
    targetIndex: Int,
): List<List<String>> =
    rows.map { it.toMutableList() }.toMutableList().apply {
        forEach { row -> row.remove(id) }
        growTo(targetRow.coerceIn(0, MAX_TOOLBAR_ROWS - 1))
        val index = if (targetIndex < 0) this[targetRow].size else targetIndex.coerceAtMost(this[targetRow].size)
        this[targetRow].add(index, id)
    }.trimTrailingEmptyRows()

/** [id]를 배치에서 제거한다. 커스텀 키 정의 삭제와 함께 쓴다. */
fun toolbarRowsRemoving(rows: List<List<String>>, id: String): List<List<String>> =
    rows.map { row -> row.filterNot { it == id } }.trimTrailingEmptyRows()

private fun MutableList<MutableList<String>>.growTo(rowIndex: Int) {
    while (size <= rowIndex) add(mutableListOf())
}

private fun List<List<String>>.trimTrailingEmptyRows(): List<List<String>> {
    val rows = toMutableList()
    while (rows.size > 1 && rows.last().isEmpty()) rows.removeAt(rows.lastIndex)
    return rows
}

/**
 * 화면연결 커스텀 키의 문자 → (Android 기본 키코드, shift 필요) 매핑.
 *
 * 변경 전 정책 - 화면연결 문자 캡(/, -, ~ 등)은 `ScreenStrokeById`의 하드코딩 6종뿐이었다.
 * 변경 후 정책 - 사용자가 등록한 한 글자를 US 배치 기준 표로 푼다. 대문자와 시프트
 *   문장부호(!, @, | …)는 기본 키 + SHIFT 플래그로 표현한다.
 * 이유 - Mac 호스트는 (가상키코드 + CGEventFlags)로만 수식 조합을 낼 수 있다
 *   (`injectText`는 플래그를 지운다). 표에 없는 문자(한글 등)는 null — 호출 측이
 *   TEXT_INPUT으로 폴백해 문자 자체는 전달된다(수식은 이 경우 생략된다).
 * 영향 범위 - 화면연결 커스텀 키 전송. 기존 `ScreenStrokeById` 캡은 불변.
 */
data class CharKeyStroke(val keyCode: Int, val shift: Boolean)

fun screenKeyStrokeForChar(ch: Char): CharKeyStroke? {
    val lower = ch.lowercaseChar()
    if (lower in 'a'..'z') {
        return CharKeyStroke(KeyEvent.KEYCODE_A + (lower - 'a'), ch != lower)
    }
    if (ch in '0'..'9') return CharKeyStroke(KeyEvent.KEYCODE_0 + (ch - '0'), shift = false)
    val mapped = charStrokes[ch] ?: return null
    return CharKeyStroke(mapped.keyCode, mapped.shift)
}

/**
 * 특수키 → 화면연결 Android keycode. 표에 없는 키는 null이 아니라 정의 자체가
 * 없다 — [SpecialKey]는 맥 호스트 키코드 테이블이 전부 커버하는 키만 담는다
 * (INSERT는 맥 키보드에 없어 제외). 수식은 keycode+flags 조합이라 그대로 통한다.
 */
fun screenKeyStrokeForSpecial(special: SpecialKey): CharKeyStroke = when (special) {
    SpecialKey.ESC -> CharKeyStroke(KeyEvent.KEYCODE_ESCAPE, false)
    SpecialKey.TAB -> CharKeyStroke(KeyEvent.KEYCODE_TAB, false)
    SpecialKey.ENTER -> CharKeyStroke(KeyEvent.KEYCODE_ENTER, false)
    SpecialKey.BACKSPACE -> CharKeyStroke(KeyEvent.KEYCODE_DEL, false)
    SpecialKey.DELETE -> CharKeyStroke(KeyEvent.KEYCODE_FORWARD_DEL, false)
    SpecialKey.SPACE -> CharKeyStroke(KeyEvent.KEYCODE_SPACE, false)
    SpecialKey.LEFT -> CharKeyStroke(KeyEvent.KEYCODE_DPAD_LEFT, false)
    SpecialKey.UP -> CharKeyStroke(KeyEvent.KEYCODE_DPAD_UP, false)
    SpecialKey.DOWN -> CharKeyStroke(KeyEvent.KEYCODE_DPAD_DOWN, false)
    SpecialKey.RIGHT -> CharKeyStroke(KeyEvent.KEYCODE_DPAD_RIGHT, false)
    SpecialKey.HOME -> CharKeyStroke(KeyEvent.KEYCODE_MOVE_HOME, false)
    SpecialKey.END -> CharKeyStroke(KeyEvent.KEYCODE_MOVE_END, false)
    SpecialKey.PAGE_UP -> CharKeyStroke(KeyEvent.KEYCODE_PAGE_UP, false)
    SpecialKey.PAGE_DOWN -> CharKeyStroke(KeyEvent.KEYCODE_PAGE_DOWN, false)
    SpecialKey.F1 -> CharKeyStroke(KeyEvent.KEYCODE_F1, false)
    SpecialKey.F2 -> CharKeyStroke(KeyEvent.KEYCODE_F2, false)
    SpecialKey.F3 -> CharKeyStroke(KeyEvent.KEYCODE_F3, false)
    SpecialKey.F4 -> CharKeyStroke(KeyEvent.KEYCODE_F4, false)
    SpecialKey.F5 -> CharKeyStroke(KeyEvent.KEYCODE_F5, false)
    SpecialKey.F6 -> CharKeyStroke(KeyEvent.KEYCODE_F6, false)
    SpecialKey.F7 -> CharKeyStroke(KeyEvent.KEYCODE_F7, false)
    SpecialKey.F8 -> CharKeyStroke(KeyEvent.KEYCODE_F8, false)
    SpecialKey.F9 -> CharKeyStroke(KeyEvent.KEYCODE_F9, false)
    SpecialKey.F10 -> CharKeyStroke(KeyEvent.KEYCODE_F10, false)
    SpecialKey.F11 -> CharKeyStroke(KeyEvent.KEYCODE_F11, false)
    SpecialKey.F12 -> CharKeyStroke(KeyEvent.KEYCODE_F12, false)
}

private val charStrokes: Map<Char, CharKeyStroke> = buildMap {
    fun key(ch: Char, keyCode: Int, shift: Boolean = false) { put(ch, CharKeyStroke(keyCode, shift)) }
    key(' ', KeyEvent.KEYCODE_SPACE)
    key('`', KeyEvent.KEYCODE_GRAVE); key('~', KeyEvent.KEYCODE_GRAVE, true)
    key('-', KeyEvent.KEYCODE_MINUS); key('_', KeyEvent.KEYCODE_MINUS, true)
    key('=', KeyEvent.KEYCODE_EQUALS); key('+', KeyEvent.KEYCODE_EQUALS, true)
    key('[', KeyEvent.KEYCODE_LEFT_BRACKET); key('{', KeyEvent.KEYCODE_LEFT_BRACKET, true)
    key(']', KeyEvent.KEYCODE_RIGHT_BRACKET); key('}', KeyEvent.KEYCODE_RIGHT_BRACKET, true)
    key('\\', KeyEvent.KEYCODE_BACKSLASH); key('|', KeyEvent.KEYCODE_BACKSLASH, true)
    key(';', KeyEvent.KEYCODE_SEMICOLON); key(':', KeyEvent.KEYCODE_SEMICOLON, true)
    key('\'', KeyEvent.KEYCODE_APOSTROPHE); key('"', KeyEvent.KEYCODE_APOSTROPHE, true)
    key(',', KeyEvent.KEYCODE_COMMA); key('<', KeyEvent.KEYCODE_COMMA, true)
    key('.', KeyEvent.KEYCODE_PERIOD); key('>', KeyEvent.KEYCODE_PERIOD, true)
    key('/', KeyEvent.KEYCODE_SLASH); key('?', KeyEvent.KEYCODE_SLASH, true)
    key('!', KeyEvent.KEYCODE_1, true)
    key('@', KeyEvent.KEYCODE_2, true)
    key('#', KeyEvent.KEYCODE_3, true)
    key('$', KeyEvent.KEYCODE_4, true)
    key('%', KeyEvent.KEYCODE_5, true)
    key('^', KeyEvent.KEYCODE_6, true)
    key('&', KeyEvent.KEYCODE_7, true)
    key('*', KeyEvent.KEYCODE_8, true)
    key('(', KeyEvent.KEYCODE_9, true)
    key(')', KeyEvent.KEYCODE_0, true)
}
