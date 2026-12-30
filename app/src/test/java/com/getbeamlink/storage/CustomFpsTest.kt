package com.getbeamlink.storage

import com.getbeamlink.video.DisplayRefresh
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CustomFpsTest {
    @Test
    fun presetsStayAtSixtyWhateverCustomFpsSays() {
        for (mode in listOf(PerformanceMode.FAST, PerformanceMode.BALANCED, PerformanceMode.QUALITY)) {
            val settings = AppSettings(performanceMode = mode, customFps = 120)
            assertEquals(60, settings.videoFps)
            assertEquals(60, settings.decoderProfile.fps)
        }
    }

    @Test
    fun customModeSendsTheChosenFrameRate() {
        val custom = AppSettings(performanceMode = PerformanceMode.CUSTOM, customFps = 120)
        assertEquals(120, custom.videoFps)
        assertEquals(120, custom.decoderProfile.fps)
        assertTrue(custom.performanceLabel.endsWith(" 120fps"))
        val sixty = custom.copy(customFps = 60)
        assertEquals(60, sixty.videoFps)
        assertFalse(sixty.performanceLabel.contains("fps"))
    }

    @Test
    fun unknownStoredFrameRatesFallBackToSixty() {
        assertEquals(60, normalizeCustomFps(90))
        assertEquals(60, normalizeCustomFps(0))
        assertEquals(120, normalizeCustomFps(120))
        assertEquals(60, AppSettings(performanceMode = PerformanceMode.CUSTOM, customFps = 240).videoFps)
    }

    @Test
    fun highRefreshNeedsAboutOneHundredTwentyHertz() {
        assertTrue(DisplayRefresh.supportsHighRefresh(120f))
        assertTrue(DisplayRefresh.supportsHighRefresh(119.88f))
        assertFalse(DisplayRefresh.supportsHighRefresh(90f))
        assertFalse(DisplayRefresh.supportsHighRefresh(60f))
    }
}
