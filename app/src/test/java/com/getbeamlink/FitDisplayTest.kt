package com.getbeamlink

import com.getbeamlink.protocol.ControlCodec
import com.getbeamlink.protocol.ControlMessage
import com.getbeamlink.protocol.ControlMessageType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FitDisplayTest {
    @Test
    fun requestSizeScalesHighDensityPhonesToTwiceDensityAndStaysEven() {
        // Galaxy S25 급(1080×2340, 밀도 2.625) → 약 823×1783 → 짝수.
        assertEquals(822 to 1782, fitRequestSize(1080, 2340, 2.625f))
        assertEquals(1782 to 822, fitRequestSize(2340, 1080, 2.625f))
        // 밀도 2 이하는 화소 그대로(짝수만 맞춤).
        assertEquals(800 to 1280, fitRequestSize(800, 1281, 1.5f))
        assertNull(fitRequestSize(0, 2340, 2.625f))
        assertNull(fitRequestSize(500, 300, 3f))
    }

    @Test
    fun requestPrefersViewportMeasuredInCurrentOrientation() {
        val portrait = 1 // Configuration.ORIENTATION_PORTRAIT
        val landscape = 2 // Configuration.ORIENTATION_LANDSCAPE
        val screen = 822 to 1782
        // 툴바를 뺀 영상 영역(1080×2100, 밀도 2.625) → 822×1600.
        val viewport = FitViewportRequest(fitRequestSize(1080, 2100, 2.625f)!!, portrait)
        assertEquals(822 to 1600, viewport.size)
        assertEquals(822 to 1600, fitRequestPixels(viewport, portrait, screen))
        // 회전 직후 아직 다시 재지 않았으면 화면 전체 기준으로 대신한다.
        assertEquals(screen, fitRequestPixels(viewport, landscape, screen))
        // 아직 영역을 못 쟀으면 화면 전체 기준.
        assertEquals(screen, fitRequestPixels(null, portrait, screen))
        assertNull(fitRequestPixels(null, portrait, null))
    }

    @Test
    fun viewportLocksOnlyWhenFitIsOnAndAspectMatches() {
        // 요청 822×1600 을 받은 Mac 화면 → 1080×2100 영역과 비율이 반올림 오차 안에서 같다.
        assertTrue(fitViewportLocked(true, 822f, 1600f, 1080f, 2100f))
        // Mac 긴 변 상한으로 비율을 지키며 줄인 경우도 고정.
        assertTrue(fitViewportLocked(true, 411f, 800f, 1080f, 2100f))
        // 맞춤을 끄면 언제나 예전 동작(줌 가능).
        assertFalse(fitViewportLocked(false, 822f, 1600f, 1080f, 2100f))
        // 화면 전체 비율(822×1782)은 영역과 어긋나 고정하지 않는다.
        assertFalse(fitViewportLocked(true, 822f, 1782f, 1080f, 2100f))
        // 일반 16:9 모니터·아직 모니터 정보가 없을 때·영역이 0 일 때.
        assertFalse(fitViewportLocked(true, 1920f, 1080f, 1080f, 2100f))
        assertFalse(fitViewportLocked(true, null, null, 1080f, 2100f))
        assertFalse(fitViewportLocked(true, 822f, 1600f, 0f, 2100f))
    }

    /** 1080×2100 영역에서 이 원격 화면의 최소 배율. */
    private fun minZoom(fit: Boolean, remoteWidth: Float, remoteHeight: Float): Float {
        val base = ViewportMapper.transform(1080f, 2100f, remoteWidth, remoteHeight, 1f, 0f, 0f)
        return minViewportZoom(fit, 1080f, 2100f, base.baseWidth, base.baseHeight)
    }

    @Test
    fun minimumZoomCoversTheWholeViewportWhenFitIsOn() {
        // 영역보다 길쭉한 화면(고정이 풀리는 경우)·16:9·비율이 거의 같은 화면 모두 여백 없이 덮는다.
        listOf(822f to 1782f, 1920f to 1080f, 822f to 1600f).forEach { (width, height) ->
            val zoom = minZoom(true, width, height)
            // 끝까지 밀어 둔 이동도 이 배율에서는 영상 안으로 맞춰진다.
            val shown = ViewportMapper.transform(1080f, 2100f, width, height, zoom, -99_999f, -99_999f)
            assertTrue("$width x $height", shown.renderedWidth >= 1080f - 0.5f && shown.renderedHeight >= 2100f - 0.5f)
            assertTrue("$width x $height", shown.panX + shown.renderedWidth >= 1080f - 0.5f)
            assertTrue("$width x $height", shown.panY + shown.renderedHeight >= 2100f - 0.5f)
            // 덮는 배율 중 가장 작은 값이다: 한 축은 딱 맞는다.
            assertEquals(0f, minOf(shown.renderedWidth - 1080f, shown.renderedHeight - 2100f), 0.5f)
        }
        // 비율이 같으면 1배.
        assertEquals(1f, minZoom(true, 540f, 1050f), 0.001f)
    }

    @Test
    fun minimumZoomFillsOnlyTheHeightWhenFitIsOff() {
        // 길쭉한 화면은 예전처럼 높이만 채운다(폭은 남는다).
        assertEquals(1f, minZoom(false, 822f, 1782f), 0.001f)
        assertEquals(2100f / (1080f * 1080f / 1920f), minZoom(false, 1920f, 1080f), 0.001f)
        // 아직 영역을 못 쟀으면 1배.
        assertEquals(1f, minViewportZoom(true, 0f, 0f, 0f, 0f), 0f)
    }

    @Test
    fun fitFieldsRoundTripAndStayOffTheWireWhenUnset() {
        val base = ControlMessage(
            type = ControlMessageType.VIDEO_CONFIG,
            defaultWidth = 1280,
            defaultHeight = 720,
            defaultFps = 60,
            targetBitrateBps = 2_000_000L,
        )
        val fit = base.copy(fitDisplay = true, fitWidth = 822, fitHeight = 1782)
        val decoded = ControlCodec.decode(ControlCodec.encode(fit))
        assertEquals(true, decoded.fitDisplay)
        assertEquals(822, decoded.fitWidth)
        assertEquals(1782, decoded.fitHeight)
        val plain = String(ControlCodec.encode(base), Charsets.UTF_8)
        assertFalse(plain.contains("fit_"))
    }
}
