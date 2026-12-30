package com.getbeamlink.ui

import android.view.KeyEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * WON-221 커스텀 툴바 키의 순수 로직: 라벨 조합, 행 배치 병합/편집, 화면연결
 * 문자→키코드 표.
 */
class ToolbarCustomKeysTest {

    private val catalog = listOf(
        ToolbarCapsule("screen.monitor", label = "모니터", essential = true, page = 0),
        ToolbarCapsule("screen.drag", label = "드래그", essential = true, page = 0),
        ToolbarCapsule("screen.keyboard", label = "키보드", page = 1),
        ToolbarCapsule("screen.f1", label = "F1", page = 3),
    )

    @Test
    fun labelPutsModifiersInMacOrderBeforeTheKey() {
        val key = CustomToolbarKey(
            "custom.1",
            char = "c",
            modifiers = CustomToolbarKey.CTRL or CustomToolbarKey.ALT or CustomToolbarKey.META,
        )
        assertEquals("⌃⌥⌘c", customKeyLabel(key))
        assertEquals("⇧A", customKeyLabel(CustomToolbarKey("custom.2", char = "A", modifiers = CustomToolbarKey.SHIFT)))
        assertEquals("+", customKeyLabel(CustomToolbarKey("custom.3", char = "+")))
    }

    @Test
    fun specialKeysCarryIdLabelAndExactlyOneOfCharOrSpecial() {
        assertEquals("⇧F5", customKeyLabel(CustomToolbarKey.ofSpecial("custom.9", SpecialKey.F5, CustomToolbarKey.SHIFT)))
        assertEquals("⏎", customKeyLabel(CustomToolbarKey.ofSpecial("custom.10", SpecialKey.ENTER)))
        assertEquals("f5", SpecialKey.F5.id)
        assertEquals("pgup", SpecialKey.PAGE_UP.id)
        assertEquals(SpecialKey.PAGE_UP, SpecialKey.byId("pgup"))
        try {
            CustomToolbarKey.ofChar("custom.x", "a").copy(special = SpecialKey.ESC)
            org.junit.Assert.fail("char와 special이 동시에 있으면 안 된다")
        } catch (_: IllegalArgumentException) {
        }
    }

    @Test
    fun screenSpecialKeyTableMapsEveryKeyToACodeTheHostKnows() {
        assertEquals(KeyEvent.KEYCODE_F5, screenKeyStrokeForSpecial(SpecialKey.F5).keyCode)
        assertEquals(KeyEvent.KEYCODE_ENTER, screenKeyStrokeForSpecial(SpecialKey.ENTER).keyCode)
        assertEquals(KeyEvent.KEYCODE_DEL, screenKeyStrokeForSpecial(SpecialKey.BACKSPACE).keyCode)
        assertEquals(KeyEvent.KEYCODE_FORWARD_DEL, screenKeyStrokeForSpecial(SpecialKey.DELETE).keyCode)
        assertEquals(KeyEvent.KEYCODE_DPAD_LEFT, screenKeyStrokeForSpecial(SpecialKey.LEFT).keyCode)
        assertEquals(KeyEvent.KEYCODE_MOVE_END, screenKeyStrokeForSpecial(SpecialKey.END).keyCode)
        assertEquals(KeyEvent.KEYCODE_PAGE_UP, screenKeyStrokeForSpecial(SpecialKey.PAGE_UP).keyCode)
        // 특수키에 시프트 조합은 문자 시프트(대문자화)와 무관하다.
        assertEquals(false, screenKeyStrokeForSpecial(SpecialKey.F1).shift)
    }

    @Test
    fun layoutWithoutStoredRowsFallsBackToCatalogPages() {
        val rows = toolbarLayoutRows(catalog, emptySet(), null)
        assertEquals(listOf(listOf("screen.monitor", "screen.drag"), listOf("screen.keyboard"), listOf("screen.f1")), rows)
    }

    @Test
    fun spaceEndsTheCmdRowAndDockJoinsTheControlRow() {
        val rows = toolbarLayoutRows(ScreenToolbarCatalog.All, emptySet(), null)
        assertEquals("screen.space", rows.first { "screen.mod_cmd" in it }.last())
        assertTrue("screen.dock" in rows.first { "screen.keyboard" in it })

        // 예전 버전에서 저장한 배치에도 새 캡이 원래 행으로 들어온다.
        val savedBeforeNewCaps = ScreenToolbarCatalog.All
            .filter { it.id != "screen.space" && it.id != "screen.dock" }
            .groupBy { it.page }.toSortedMap().values
            .map { page -> page.map { it.id } }
        val merged = toolbarLayoutRows(ScreenToolbarCatalog.All, emptySet(), savedBeforeNewCaps)
        assertEquals("screen.space", merged.first { "screen.mod_cmd" in it }.last())
        assertTrue("screen.dock" in merged.first { "screen.keyboard" in it })
    }

    @Test
    fun missingDefaultCapsComeBackOnTheirCatalogPageRow() {
        // 기본 캡은 삭제·제외 불가: 저장 배치에서 일부러 빠뜨려도 병합이 되살린다.
        val rows = toolbarLayoutRows(catalog, emptySet(), listOf(listOf("screen.f1"), emptyList()))
        val all = rows.flatten()
        assertTrue(catalog.all { capsule -> capsule.id in all })
        // page 0 기본 캡은 1행 끝에, page 1(키보드)은 클램프 없이 2행에 붙는다.
        assertEquals(listOf("screen.f1", "screen.monitor", "screen.drag"), rows.first())
        assertEquals(listOf("screen.keyboard"), rows[1])
    }

    @Test
    fun missingDefaultCapsClampOntoTheLastStoredRow() {
        // 저장 행이 1개뿐이면 그 행 끝에 전부 붙는다 — 키가 사라지지 않는 게 우선.
        val rows = toolbarLayoutRows(catalog, emptySet(), listOf(listOf("screen.f1")))
        assertEquals(listOf("screen.f1", "screen.monitor", "screen.drag", "screen.keyboard"), rows.single())
    }

    @Test
    fun unknownIdsAreDroppedAndEmptyRowsCollapse() {
        // custom.gone는 더 이상 정의가 없는 커스텀 키라 customIds에 없다 → 버려진다.
        val rows = toolbarLayoutRows(
            catalog,
            customIds = emptySet(),
            storedRows = listOf(listOf("custom.gone", "screen.keyboard"), emptyList(), listOf("screen.drag", "screen.monitor")),
        )
        assertEquals(
            listOf(
                listOf("screen.keyboard"),
                listOf("screen.drag", "screen.monitor", "screen.f1"), // page 3 보충은 마지막 행으로
            ),
            rows,
        )
    }

    @Test
    fun moreThanMaxRowsMergeIntoTheLastRowWithoutLosingKeys() {
        val customIds = (1..7).mapTo(mutableSetOf()) { "k$it" }
        val stored = (1..7).map { row -> listOf("k$row") }
        val rows = toolbarLayoutRows(catalog, customIds, stored)
        assertEquals(MAX_TOOLBAR_ROWS, rows.size)
        assertEquals("저장 키 7개와 기본 캡 4개가 모두 살아 있어야 한다", 11, rows.flatten().size)
        assertTrue("overflow rows survive", rows.last().containsAll(listOf("k5", "k6", "k7")))
    }

    @Test
    fun addMovesAndRemoveKeepKeysIntact() {
        var rows = toolbarRowsAdding(listOf(listOf("a")), "z", rowIndex = 2)
        assertEquals(listOf(listOf("a"), emptyList(), listOf("z")), rows)

        rows = toolbarRowsMoving(rows, "z", targetRow = 0, targetIndex = -1)
        assertEquals(listOf(listOf("a", "z")), rows)

        // 같은 행 좌우 이동은 "제거 후 삽입": a(원래 index 0)를 index 1로 → z 뒤로.
        rows = toolbarRowsMoving(rows, "a", targetRow = 0, targetIndex = 1)
        assertEquals(listOf(listOf("z", "a")), rows)

        rows = toolbarRowsRemoving(rows, "a")
        assertEquals(listOf(listOf("z")), rows)
    }

    @Test
    fun movingTheOnlyKeyOfARowTrimsTheTrailingEmptyRow() {
        val rows = toolbarRowsMoving(listOf(listOf("a"), listOf("b")), "b", targetRow = 0, targetIndex = -1)
        assertEquals(listOf(listOf("a", "b")), rows)
    }

    @Test
    fun screenCharTableCoversLettersDigitsAndShiftedSymbols() {
        assertEquals(KeyEvent.KEYCODE_A, screenKeyStrokeForChar('a')?.keyCode)
        assertEquals(false, screenKeyStrokeForChar('a')?.shift)
        assertEquals(KeyEvent.KEYCODE_A, screenKeyStrokeForChar('A')?.keyCode)
        assertEquals(true, screenKeyStrokeForChar('A')?.shift)
        assertEquals(KeyEvent.KEYCODE_5, screenKeyStrokeForChar('5')?.keyCode)
        assertEquals(KeyEvent.KEYCODE_4, screenKeyStrokeForChar('$')?.keyCode)
        assertEquals(true, screenKeyStrokeForChar('$')?.shift)
        assertEquals(KeyEvent.KEYCODE_SLASH, screenKeyStrokeForChar('?')?.keyCode)
        assertEquals(KeyEvent.KEYCODE_GRAVE, screenKeyStrokeForChar('~')?.keyCode)
        assertEquals(KeyEvent.KEYCODE_SPACE, screenKeyStrokeForChar(' ')?.keyCode)
        assertNull("non-US-layout characters fall back to text input", screenKeyStrokeForChar('가'))
    }

    @Test
    fun defaultScreenStrokesStillResolveThroughTheTable() {
        // 기존 문자 캡(/, -, _, ~, |, :)과 같은 키코드 규약인지 고정.
        assertEquals(KeyEvent.KEYCODE_SLASH, screenKeyStrokeForChar('/')?.keyCode)
        assertEquals(KeyEvent.KEYCODE_MINUS, screenKeyStrokeForChar('-')?.keyCode)
        assertEquals(KeyEvent.KEYCODE_MINUS, screenKeyStrokeForChar('_')?.keyCode)
        assertEquals(KeyEvent.KEYCODE_BACKSLASH, screenKeyStrokeForChar('|')?.keyCode)
        assertEquals(KeyEvent.KEYCODE_SEMICOLON, screenKeyStrokeForChar(':')?.keyCode)
    }
}
