package com.getbeamlink.terminal

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Typeface
import com.termux.view.TerminalRenderer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.util.Base64

/**
 * 폰 터미널 kitty 그림 그리기: Mac 런타임이 보내는 배치 형식 그대로 넣고 실제로
 * 그려 화소를 본다. 가상 배치(유니코드 자리표시)는 런타임이 행마다 한 조각으로 풀어 보낸다.
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class KittyGraphicsRenderTest {

    private val engine = TerminalEngineHost("w1", 20, 6, 200) { _, _, _ -> }
    private val renderer = TerminalRenderer(20, Typeface.MONOSPACE)
    private val cellWidth get() = renderer.fontWidth
    private val cellHeight get() = renderer.fontLineSpacing

    /** 단색 RGBA 그림 전송(id 1). */
    private fun transmit(width: Int, height: Int): String {
        val pixels = ByteArray(width * height * 4) { if (it % 4 == 1) 200.toByte() else if (it % 4 == 3) 255.toByte() else 0 }
        return "\u001b_Ga=t,f=32,t=d,i=1,s=$width,v=$height,q=2;${Base64.getEncoder().encodeToString(pixels)}\u001b\\"
    }

    private fun render(): Bitmap {
        val bitmap = Bitmap.createBitmap((cellWidth * 20).toInt(), cellHeight * 7, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.BLACK)
        renderer.render(engine.session.emulator, canvas, 0, -1, -1, -1, -1)
        return bitmap
    }

    /** 그림 색(초록만 높음) — 흰 커서·글자는 세지 않는다. */
    private fun isPicture(pixel: Int) = Color.green(pixel) > 150 && Color.red(pixel) < 80 && Color.blue(pixel) < 80

    /** 그림 화소가 차지한 영역 (왼, 위, 오른쪽 끝, 아래 끝)과 그 안의 빈 줄 수. */
    private fun greenBox(bitmap: Bitmap): Pair<List<Int>, Int> {
        var left = Int.MAX_VALUE; var top = Int.MAX_VALUE; var right = -1; var bottom = -1
        for (y in 0 until bitmap.height) for (x in 0 until bitmap.width) {
            if (isPicture(bitmap.getPixel(x, y))) {
                left = minOf(left, x); top = minOf(top, y); right = maxOf(right, x); bottom = maxOf(bottom, y)
            }
        }
        if (right < 0) return listOf(-1, -1, -1, -1) to 0
        val emptyRows = (top..bottom).count { y -> !isPicture(bitmap.getPixel((left + right) / 2, y)) }
        return listOf(left, top, right, bottom) to emptyRows
    }

    @Test
    fun rowSlicesOfAVirtualPlacementJoinWithoutAGap() {
        // 80×40 그림, 4칸 × 2행 — 런타임이 보낸 두 조각(e2e: c=4,r=1,j=4000,k=1000).
        engine.session.append(
            transmit(80, 40) +
                "\u001b7\u001b_Ga=d,d=a,q=2\u001b\\" +
                "\u001b[1;1H\u001b_Ga=p,i=1,x=0,y=0,w=80,h=20,c=4,r=1,j=4000,k=1000,z=0,C=1,q=2\u001b\\" +
                "\u001b[2;1H\u001b_Ga=p,i=1,x=0,y=20,w=80,h=20,c=4,r=1,j=4000,k=1000,z=0,C=1,q=2\u001b\\" +
                "\u001b8",
        )
        val (box, emptyRows) = greenBox(render())
        assertEquals("no blank band between the slices", 0, emptyRows)
        assertEquals((4 * cellWidth).toInt(), box[2] - box[0] + 1)
        assertEquals(2 * cellHeight, box[3] - box[1] + 1)
    }

    @Test
    fun aPlacementIsDrawnAtTheRuntimeDisplaySize() {
        // 120×60 px 를 칸 10×20 런타임에서: 12 칸 × 3 행(c·r 와 같고 j·k 도 같은 크기).
        engine.session.append(
            transmit(120, 60) +
                "\u001b7\u001b[2;3H\u001b_Ga=p,i=1,x=0,y=0,w=120,h=60,c=12,r=3,j=12000,k=3000,z=0,C=1,q=2\u001b\\\u001b8",
        )
        val (box, _) = greenBox(render())
        assertEquals((2 * cellWidth).toInt(), box[0])
        assertEquals((12 * cellWidth).toInt(), box[2] - box[0] + 1)
        assertEquals(3 * cellHeight, box[3] - box[1] + 1)
    }

    @Test
    fun withoutPlacementsNothingIsDrawn() {
        engine.session.append(transmit(8, 8))
        val (box, _) = greenBox(render())
        assertTrue(box[2] < 0)
    }
}
