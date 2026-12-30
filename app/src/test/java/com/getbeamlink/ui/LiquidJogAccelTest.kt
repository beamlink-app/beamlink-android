package com.getbeamlink.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LiquidJogAccelTest {
    @Test
    fun holdingTheJogSpeedsUpGraduallyAndStopsAtTheCap() {
        val delays = (0 until 12).map { liquidJogRepeatDelay(it) }
        // 처음 3번(첫 전송 포함)은 기존 주기 그대로.
        assertEquals(listOf(160L, 160L), delays.take(2))
        // 그 뒤로는 줄어들기만 한다.
        assertTrue(delays.zipWithNext().all { (a, b) -> b <= a })
        // 너무 빠르지 않게: 60ms 아래로 내려가지 않는다.
        assertEquals(LiquidJogMinRepeatMs, delays.last())
        assertTrue(delays.all { it >= LiquidJogMinRepeatMs })
        assertEquals(LiquidJogMinRepeatMs, liquidJogRepeatDelay(10_000))
    }
}
