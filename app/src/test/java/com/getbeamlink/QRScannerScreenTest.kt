package com.getbeamlink

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

class QRScannerScreenTest {
    @Test
    fun qrReaderUsesHarderInvertedAndAllRotationDecodeCandidates() {
        val source = File("src/main/java/com/getbeamlink/QRScannerScreen.kt").readText()

        assertTrue(
            "QR scan must enable TRY_HARDER for dense Mac-generated pairing QR codes",
            source.contains("DecodeHintType.TRY_HARDER to true"),
        )
        assertTrue(
            "QR scan must try inverted frames because camera exposure or display theme can invert luminance",
            source.contains("DecodeHintType.ALSO_INVERTED to true"),
        )
        assertTrue(
            "QR scan must handle both sensor rotation directions on Samsung foldables",
            source.contains("rotateCounterClockwise().centerSquareSource()"),
        )
        assertTrue(
            "QR scan must handle upside-down camera frames",
            source.contains("rotateHalfTurn().centerSquareSource()"),
        )
    }

    @Test
    fun qrScannerPreviewAndAnalyzerUseCenteredGuideRegion() {
        val source = File("src/main/java/com/getbeamlink/QRScannerScreen.kt").readText()

        assertTrue(
            "Camera preview must avoid fill-crop transforms that shift the visible scan region above the guide",
            source.contains("scaleType = PreviewView.ScaleType.FIT_CENTER"),
        )
        assertTrue(
            "Analyzer must decode the centered guide region instead of a whole-frame area above the guide",
            source.contains("decode(frame.centerSquareSource())"),
        )
        assertTrue(source.contains("decode(frame.rotateClockwise().centerSquareSource())"))
        assertTrue(source.contains("decode(frame.rotateCounterClockwise().centerSquareSource())"))
        assertTrue(source.contains("decode(frame.rotateHalfTurn().centerSquareSource())"))
        assertTrue(
            "Centered decode crop must be derived from the luminance frame center",
            source.contains("fun centerSquareSource(): PlanarYUVLuminanceSource"),
        )
    }
}
