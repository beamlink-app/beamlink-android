package com.getbeamlink.terminal

import com.termux.terminal.KittyGraphics
import com.termux.terminal.TerminalEmulator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.util.Base64
import java.util.zip.Deflater

/** 폰 터미널 kitty 그림: Mac 런타임이 폰 프레임에 싣는 형식 그대로 넣어 본다. */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [35])
class KittyGraphicsTest {

    private val engine = TerminalEngineHost("w1", 20, 6, 200) { _, _, _ -> }
    private val emulator: TerminalEmulator get() = engine.session.emulator
    private val graphics: KittyGraphics get() = emulator.kittyGraphics

    private fun feed(text: String) = engine.session.append(text)

    private fun zlib(bytes: ByteArray): ByteArray {
        val deflater = Deflater()
        deflater.setInput(bytes)
        deflater.finish()
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(1024)
        while (!deflater.finished()) out.write(buffer, 0, deflater.deflate(buffer))
        deflater.end()
        return out.toByteArray()
    }

    private fun b64(bytes: ByteArray) = Base64.getEncoder().encodeToString(bytes)

    /** 2×1 RGBA: 빨강, 반투명 파랑. */
    private val rgba = byteArrayOf(255.toByte(), 0, 0, 255.toByte(), 0, 0, 255.toByte(), 128.toByte())

    private fun transmit(id: Int = 1) =
        "\u001b_Ga=t,f=32,o=z,t=d,i=$id,s=2,v=1,q=2;${b64(zlib(rgba))}\u001b\\"

    private fun placeAt(row: Int, col: Int, id: Int = 1) =
        "\u001b7\u001b_Ga=d,d=a,q=2\u001b\\\u001b[${row + 1};${col + 1}H" +
            "\u001b_Ga=p,i=$id,x=0,y=0,w=2,h=1,c=4,r=2,z=0,C=1,q=2\u001b\\\u001b8"

    @Test
    fun aRuntimeUpdatePlacesTheImageWithoutMovingTheCursor() {
        feed("hello")
        feed("\u001b_Ga=d,d=A,q=2\u001b\\" + transmit() + placeAt(2, 3))
        val image = graphics.getImage(1)
        assertNotNull(image)
        assertEquals(2, image!!.width)
        assertEquals(1, image.height)
        val placement = graphics.placements.single()
        assertEquals(listOf(1, 2, 3, 4, 2), listOf(placement.imageId, placement.row, placement.column, placement.columns, placement.rows))
        assertEquals(listOf(0, 0, 2, 1), listOf(placement.sourceX, placement.sourceY, placement.sourceWidth, placement.sourceHeight))
        // ESC 7/8 로 커서가 그대로, 글자도 그대로.
        assertEquals(0, emulator.cursorRow)
        assertEquals(5, emulator.cursorCol)
        assertEquals("hello", emulator.screen.getSelectedText(0, 0, 19, 0).trim())
        feed(" world")
        assertEquals("hello world", emulator.screen.getSelectedText(0, 0, 19, 0).trim())
    }

    @Test
    fun theDecodedPixelsBecomeABitmap() {
        feed(transmit() + placeAt(0, 0))
        val bitmap = graphics.getImage(1)!!.bitmap()
        assertNotNull(bitmap)
        assertEquals(2, bitmap!!.width)
        assertEquals(1, bitmap.height)
    }

    @Test
    fun chunksArriveAcrossFramesAndEvenMidCommand() {
        // 3×2 RGB, 압축 없이 — base64 를 4글자 단위 두 청크로.
        val rgb = ByteArray(3 * 2 * 3) { (it * 13).toByte() }
        val encoded = b64(rgb)
        val first = encoded.substring(0, 12)
        val rest = encoded.substring(12)
        val stream = "\u001b_Ga=t,f=24,t=d,i=9,s=3,v=2,q=2,m=1;$first\u001b\\" +
            "\u001b_Gm=0;$rest\u001b\\" + placeAt(1, 1, id = 9)
        // 프레임 경계가 명령 한가운데에 와도 이어진다.
        stream.chunked(7).forEach { feed(it) }
        assertEquals(3, graphics.getImage(9)!!.width)
        assertEquals(9, graphics.placements.single().imageId)
    }

    @Test
    fun aTransferSurvivesPlacementsAndOtherDeletesInBetween() {
        // 큰 그림(9)을 나눠 받는 사이에 화면이 움직여 다른 그림(1·2)을 다시 놓고 지운다.
        val rgb = ByteArray(3 * 2 * 3) { (it * 13).toByte() }
        val encoded = b64(rgb)
        feed(transmit(1) + transmit(2))
        feed("\u001b_Ga=t,f=24,t=d,i=9,s=3,v=2,q=2,m=1;${encoded.substring(0, 8)}\u001b\\" + placeAt(1, 0, 1))
        feed("\u001b_Ga=d,d=I,i=2,q=2\u001b\\" + "\u001b_Gm=1;${encoded.substring(8, 16)}\u001b\\" + placeAt(0, 0, 1))
        feed("\u001b_Gm=0;${encoded.substring(16)}\u001b\\" + placeAt(2, 1, id = 9))
        assertEquals(3, graphics.getImage(9)!!.width)
        assertEquals(9, graphics.placements.single().imageId)
        assertNull(graphics.getImage(2))
    }

    @Test
    fun deletingTheImageBeingReceivedStopsItsTransfer() {
        feed("\u001b_Ga=t,f=24,t=d,i=9,s=1,v=1,q=2,m=1;AAAA\u001b\\")
        feed("\u001b_Ga=d,d=I,i=9,q=2\u001b\\\u001b_Gm=0;\u001b\\")
        assertNull(graphics.getImage(9))
    }

    @Test
    fun deletesFollowTheRuntime() {
        feed(transmit(1) + transmit(2) + placeAt(0, 0, 1) + "\u001b_Ga=p,i=2,c=1,r=1,C=1,q=2\u001b\\")
        assertEquals(2, graphics.placements.size)
        // d=I: 그 그림과 배치.
        feed("\u001b_Ga=d,d=I,i=2,q=2\u001b\\")
        assertNull(graphics.getImage(2))
        assertEquals(1, graphics.placements.size)
        // d=a: 배치만, 그림은 남는다.
        feed("\u001b_Ga=d,d=a,q=2\u001b\\")
        assertTrue(graphics.isEmpty)
        assertNotNull(graphics.getImage(1))
        // d=A: 전부.
        feed(placeAt(0, 0, 1) + "\u001b_Ga=d,d=A,q=2\u001b\\")
        assertTrue(graphics.isEmpty)
        assertNull(graphics.getImage(1))
    }

    @Test
    fun resetDropsImages() {
        feed(transmit() + placeAt(0, 0))
        feed("\u001bc")
        assertTrue(graphics.isEmpty)
        assertNull(graphics.getImage(1))
    }

    @Test
    fun otherApcAndBrokenCommandsLeaveTheScreenAlone() {
        feed("\u001b_something else\u001b\\ok")
        feed("\u001b_Ga=t,f=32,i=3,s=2,v=1;!!!not base64\u001b\\ still")
        // 상한을 넘는 명령은 버리고 뒤의 글자는 그대로 찍힌다.
        feed("\u001b_Ga=t,f=100,i=4;" + "A".repeat(KittyGraphics.MAX_COMMAND_LENGTH + 10) + "\u001b\\!")
        assertNull(graphics.getImage(3))
        assertNull(graphics.getImage(4))
        assertEquals("ok still!", emulator.screen.getSelectedText(0, 0, 19, 0).trim())
    }

    @Test
    fun theRuntimeDisplaySizeIsKept() {
        feed(transmit() + "\u001b_Ga=p,i=1,x=0,y=20,w=80,h=20,c=4,r=1,j=4000,k=1000,z=0,C=1,q=2\u001b\\")
        val placement = graphics.placements.single()
        assertEquals(listOf(4000, 1000), listOf(placement.widthMilli, placement.heightMilli))
        assertEquals(20, placement.sourceY)
    }

    @Test
    fun aPlacementOfAnUnknownImageIsIgnored() {
        feed(placeAt(0, 0, id = 42))
        assertTrue(graphics.isEmpty)
    }
}
