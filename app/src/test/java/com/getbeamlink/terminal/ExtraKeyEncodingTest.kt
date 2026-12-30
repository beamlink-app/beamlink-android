package com.getbeamlink.terminal

import androidx.compose.ui.geometry.Offset
import com.getbeamlink.ui.SpecialKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The key bar is the only place a phone turns a named key into PTY bytes
 * (guide §19), so the plain forms must stay byte-for-byte what they were while
 * the new SHIFT latch follows xterm's modifier param.
 */
class ExtraKeyEncodingTest {

    private fun csi(final: Char) = byteArrayOf(0x1b, '['.code.toByte(), final.code.toByte())

    @Test
    fun unmodifiedKeysAreUnchangedFromTheOldEncoding() {
        assertArrayEquals(csi('A'), extraKeyBytes(ExtraKey.UP, ctrlLatched = false, altLatched = false))
        assertArrayEquals(csi('D'), extraKeyBytes(ExtraKey.LEFT, false, false, false))
        // 무수정 HOME/END는 ^A/^E(줄 처음/끝). CSI H/F는 macOS 기본 zsh가
        // 바인딩하지 않아 커서가 움직이지 않았다(리포트). 수정 래치가
        // 걸린 형태는 여전히 xterm CSI다.
        assertArrayEquals(byteArrayOf(0x01), extraKeyBytes(ExtraKey.HOME, false, false, false))
        assertArrayEquals(byteArrayOf(0x05), extraKeyBytes(ExtraKey.END, false, false, false))
        assertArrayEquals("\u001b[5~".toByteArray(), extraKeyBytes(ExtraKey.PGUP, false, false, false))
        assertArrayEquals("\u001b[6~".toByteArray(), extraKeyBytes(ExtraKey.PGDN, false, false, false))
        assertArrayEquals("\t".toByteArray(), extraKeyBytes(ExtraKey.TAB, false, false, false))
        assertArrayEquals(byteArrayOf(0x1b), extraKeyBytes(ExtraKey.ESC, false, false, false))
    }

    @Test
    fun shiftArrowUsesTheXtermModifierParam() {
        // mod = 1 + shift(1) = 2
        assertArrayEquals("\u001b[1;2A".toByteArray(), extraKeyBytes(ExtraKey.UP, false, false, true))
        assertArrayEquals("\u001b[1;2C".toByteArray(), extraKeyBytes(ExtraKey.RIGHT, false, false, true))
        assertArrayEquals("\u001b[1;2H".toByteArray(), extraKeyBytes(ExtraKey.HOME, false, false, true))
    }

    @Test
    fun modifierParamsStackLikeAPhysicalKeyboard() {
        assertArrayEquals("\u001b[1;5A".toByteArray(), extraKeyBytes(ExtraKey.UP, ctrlLatched = true, altLatched = false, shiftLatched = false))
        assertArrayEquals("\u001b[1;3A".toByteArray(), extraKeyBytes(ExtraKey.UP, false, altLatched = true, shiftLatched = false))
        assertArrayEquals("\u001b[1;6A".toByteArray(), extraKeyBytes(ExtraKey.UP, true, false, true))
        // ctrl(4) + alt(2) + shift(1) + 1 = 8
        assertArrayEquals("\u001b[5;8~".toByteArray(), extraKeyBytes(ExtraKey.PGUP, true, true, true))
    }

    @Test
    fun shiftTabIsBacktab() {
        assertArrayEquals("\u001b[Z".toByteArray(), extraKeyBytes(ExtraKey.TAB, false, false, true))
    }

    @Test
    fun shiftUpperCasesOnlyWhatHasAnUpperCaseForm() {
        // Symbols keep their own glyph: inventing "shift+/" would lie about the
        // keyboard layout of the IME the user is actually holding.
        assertArrayEquals("/".toByteArray(), extraKeyBytes(ExtraKey.SLASH, false, false, true))
        assertArrayEquals("-".toByteArray(), extraKeyBytes(ExtraKey.DASH, false, false, true))
    }

    @Test
    fun latchAndActionKeysNeverEncodeBytes() {
        // CTRL/ALT/SHIFT/CMD are latches; PASTE is handled by the screen (clipboard
        // → terminal.paste), so encoding must stay empty for all of them.
        for (key in listOf(ExtraKey.CTRL, ExtraKey.ALT, ExtraKey.SHIFT, ExtraKey.CMD, ExtraKey.PASTE)) {
            assertTrue("$key must not encode bytes", extraKeyBytes(key, true, true, true).isEmpty())
        }
    }

    @Test
    fun cmdIsALatchAndOptionIsTheAltKeyRelabeled() {
        // ⌘는 PTY 바이트로 표현 불가(extraKeyBytes에 아예 자리가 없다) — 인코딩이
        // 랫치에 의존할 수 없다는 게 이 시그니처 자체가 보증한다. 라벨 규약만 고정:
        // Option은 Mac 키보드의 Alt(Meta)와 같은 키라 OPT로 읽힌다.
        assertEquals("OPT", ExtraKey.ALT.label)
        assertEquals("CMD", ExtraKey.CMD.label)
        assertTrue("CMD must sit on an input-row slot", ToolbarSlots.first().second.contains(ExtraKey.CMD))
    }

    @Test
    fun customKeyPlainFormIsJustUtf8() {
        assertArrayEquals("+".toByteArray(), customKeyBytes('+', ctrl = false, alt = false, shift = false))
        assertArrayEquals("가".toByteArray(Charsets.UTF_8), customKeyBytes('가', false, false, false))
    }

    @Test
    fun customKeyFollowsWithModifiersRules() {
        // ctrl+letter → control code, alt → ESC prefix, shift → uppercase.
        // 라틴 문자에만 적용되고, 한글 등은 shift/ctrl를 무시한다(쓰레기 바이트 방지).
        assertArrayEquals(byteArrayOf(0x03), customKeyBytes('c', ctrl = true, alt = false, shift = false))
        assertArrayEquals(byteArrayOf(0x1b) + "c".toByteArray(), customKeyBytes('c', false, alt = true, false))
        assertArrayEquals("C".toByteArray(), customKeyBytes('c', ctrl = false, alt = false, shift = true))
        assertArrayEquals(byteArrayOf(0x1b, 0x03), customKeyBytes('c', ctrl = true, alt = true, false))
        assertArrayEquals("가".toByteArray(Charsets.UTF_8), customKeyBytes('가', ctrl = true, alt = false, shift = true))
    }

    @Test
    fun customSpecialKeysUseXtermConventions() {
        val none = false
        assertArrayEquals(byteArrayOf(0x0d), customSpecialKeyBytes(SpecialKey.ENTER, false, none, none))
        assertArrayEquals(byteArrayOf(0x7f), customSpecialKeyBytes(SpecialKey.BACKSPACE, false, false, false))
        assertArrayEquals(byteArrayOf(0x1b) + " ".toByteArray(), customSpecialKeyBytes(SpecialKey.SPACE, false, alt = true, shift = false))
        assertArrayEquals("\u001b[3~".toByteArray(), customSpecialKeyBytes(SpecialKey.DELETE, false, false, false))
        assertArrayEquals("\u001b[3;2~".toByteArray(), customSpecialKeyBytes(SpecialKey.DELETE, false, false, shift = true))
        assertArrayEquals(byteArrayOf(0x1b, 'O'.code.toByte(), 'P'.code.toByte()), customSpecialKeyBytes(SpecialKey.F1, false, false, false))
        assertArrayEquals("\u001b[1;3R".toByteArray(), customSpecialKeyBytes(SpecialKey.F3, false, alt = true, false))
        assertArrayEquals("\u001b[15~".toByteArray(), customSpecialKeyBytes(SpecialKey.F5, false, false, false))
        assertArrayEquals("\u001b[15;5~".toByteArray(), customSpecialKeyBytes(SpecialKey.F5, ctrl = true, alt = false, shift = false))
        assertArrayEquals("\u001b[24~".toByteArray(), customSpecialKeyBytes(SpecialKey.F12, false, false, false))
    }

    @Test
    fun customSpecialKeysOverlapTheDefaultCapsByteForByte() {
        // 카탈로그에 이미 있는 특수키는 기존 extraKeyBytes 인코딩을 그대로 쓴다 —
        // 두 경로가 같은 키를 다르게 보내면 안 된다.
        assertArrayEquals(
            extraKeyBytes(ExtraKey.UP, ctrlLatched = true, altLatched = false, shiftLatched = true),
            customSpecialKeyBytes(SpecialKey.UP, ctrl = true, alt = false, shift = true),
        )
        assertArrayEquals(
            extraKeyBytes(ExtraKey.TAB, false, false, shiftLatched = true),
            customSpecialKeyBytes(SpecialKey.TAB, ctrl = false, alt = false, shift = true), // backtab
        )
    }

    // ── jog pad geometry (the bug: the dead zone was judged on the clamped knob)

    @Test
    fun jogDirectionReadsTheRawFingerDragNotTheClampedKnob() {
        // Shipped pad: 58dp at 420dpi ≈ 152px wide. The knob is only *drawn*
        // within ±50px, but the finger keeps travelling inside the pad, and the
        // direction must follow the finger. Judging the clamped knob (the old
        // code) made every direction unreachable at deadZone=68px > travel=50px.
        val side = 58f * 2.625f
        val dead = side * JOG_DEAD_ZONE_RATIO
        val travel = side / 2f - side * JOG_KNOB_RATIO / 2f

        assertTrue(
            "the visual clamp must sit inside the dead zone (that was the bug)",
            travel < dead,
        )
        assertNull(jogDirection(Offset(0f, 0f), dead))
        assertNull("a drag inside the dead zone must not fire", jogDirection(Offset(travel, 0f), dead))
        assertEquals(ExtraKey.RIGHT, jogDirection(Offset(side * 0.5f, 0f), dead))
        assertEquals(ExtraKey.DOWN, jogDirection(Offset(0f, side * 0.5f), dead))
        assertEquals(ExtraKey.LEFT, jogDirection(Offset(-side, 4f), dead))
        assertEquals(ExtraKey.UP, jogDirection(Offset(-4f, -side), dead))
        // Dominant axis wins on diagonals.
        assertEquals(ExtraKey.RIGHT, jogDirection(Offset(90f, 40f), dead))
        assertEquals(ExtraKey.DOWN, jogDirection(Offset(40f, 90f), dead))
    }

    @Test
    fun toolbarSlotsCoverEveryKeyExactlyOnce() {
        // Guards the failure mode a toolbar rewrite actually causes: a key
        // silently vanishing from the UI (or being duplicated). PASTE must be
        // reachable because it replaced the composer's long-input path.
        val laidOut = ToolbarSlots.flatMap { (_, keys) -> keys }
        assertEquals("no duplicate keys across slots", laidOut.size, laidOut.distinct().size)
        assertEquals(
            "every key except the jog pad's four directions is on a slot",
            ExtraKey.values().toSet() - JogPadDirections,
            laidOut.toSet(),
        )
        assertTrue("PASTE must stay reachable", ExtraKey.PASTE in laidOut)
        assertEquals("slots and jog must not overlap", emptySet<ExtraKey>(), laidOut.toSet().intersect(JogPadDirections))
    }
}
