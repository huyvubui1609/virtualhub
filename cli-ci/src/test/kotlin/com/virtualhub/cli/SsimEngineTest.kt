package com.virtualhub.cli

import com.virtualhub.cli.diff.SsimEngine
import com.virtualhub.cli.render.HeadlessRollRenderer
import com.virtualhub.cli.render.RenderConfig
import java.awt.Color
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.test.*

class SsimEngineTest {

    private val engine = SsimEngine(verbose = true)
    private val renderer = HeadlessRollRenderer()
    private val tempDir = File("build/tmp/test-ssim").apply { mkdirs() }

    @Test
    fun testIdenticalImagesYieldPerfectScore() {
        val bytes = FixtureData.sampleReceipt58mm()
        val imgA = renderer.render(bytes, RenderConfig.ROLL_58MM)
        val imgB = renderer.render(bytes, RenderConfig.ROLL_58MM)

        val result = engine.compare(imgA, imgB, threshold = 0.999)
        assertTrue(result.passed, "Identical images must pass SSIM threshold")
        assertEquals(1.0, result.score, 0.001, "Identical images must yield SSIM == 1.0")
        assertEquals(0, result.diffPixelCount, "Identical images must have 0 diff pixels")
    }

    @Test
    fun testTextLineMismatchDropsScoreBelowThreshold() {
        val bytesA = FixtureData.sampleReceipt58mm()
        // Replace a full line of text with completely different content
        val textA = String(bytesA, Charsets.ISO_8859_1)
        val textB = textA.replace("Espresso Single           $2.50", "Deluxe Double Caramel Frappe $9.99")
        val bytesB = textB.toByteArray(Charsets.ISO_8859_1)

        val imgA = renderer.render(bytesA, RenderConfig.ROLL_58MM)
        val imgB = renderer.render(bytesB, RenderConfig.ROLL_58MM)

        val result = engine.compare(imgA, imgB, threshold = 0.99)
        assertFalse(result.passed, "Altered text line must fail strict 0.99 threshold")
        assertTrue(
            result.score < 0.95,
            "Altered line of text must drop content SSIM below 0.95, got ${result.score}"
        )
        assertTrue(result.diffPixelCount > 0, "Diff pixels must be detected for changed line")

        val diffOut = File(tempDir, "text_line_diff.png")
        result.saveDiffImage(diffOut)
        assertTrue(diffOut.exists() && diffOut.length() > 0)
    }

    @Test
    fun testQrCodeMismatchDropsScoreBelowNinety() {
        val bytesA = FixtureData.sampleQrcode80mm()
        // Mutate QR code by changing the stored data completely
        val textA = String(bytesA, Charsets.ISO_8859_1)
        val textB = textA.replace("INV-2026-99201", "DIFFERENT-TXN-ID-9999999999999")
        val bytesB = textB.toByteArray(Charsets.ISO_8859_1)

        val imgA = renderer.render(bytesA, RenderConfig.ROLL_80MM)
        val imgB = renderer.render(bytesB, RenderConfig.ROLL_80MM)

        val result = engine.compare(imgA, imgB, threshold = 0.90)
        assertFalse(result.passed, "QR code mismatch must fail 0.90 threshold")
        assertTrue(
            result.score < 0.90,
            "Altered QR code matrix must drop SSIM below 0.90, got ${result.score}"
        )
    }

    @Test
    fun testDiffHighlightImageVisuals() {
        val imgA = BufferedImage(100, 100, BufferedImage.TYPE_INT_RGB)
        val imgB = BufferedImage(100, 100, BufferedImage.TYPE_INT_RGB)

        val gA = imgA.createGraphics()
        gA.color = Color.WHITE
        gA.fillRect(0, 0, 100, 100)
        gA.dispose()

        val gB = imgB.createGraphics()
        gB.color = Color.WHITE
        gB.fillRect(0, 0, 100, 100)
        gB.color = Color.BLACK
        gB.fillRect(20, 20, 30, 30) // Black square on image B
        gB.dispose()

        val result = engine.compare(imgA, imgB, threshold = 0.99)
        assertFalse(result.passed)

        // Verify diff image has red pixels at (25, 25)
        val diffRgb = result.diffImage.getRGB(25, 25)
        val red = (diffRgb shr 16) and 0xFF
        val green = (diffRgb shr 8) and 0xFF
        val blue = diffRgb and 0xFF
        assertEquals(255, red)
        assertEquals(0, green)
        assertEquals(0, blue)
    }

    @Test
    fun testDimensionMismatchHandling() {
        val imgSmall = BufferedImage(100, 100, BufferedImage.TYPE_INT_RGB)
        val imgLarge = BufferedImage(100, 200, BufferedImage.TYPE_INT_RGB)

        // Must handle differing canvas heights without throwing IndexOutOfBoundsException
        val result = engine.compare(imgSmall, imgLarge, threshold = 0.99)
        assertFalse(result.passed)
        assertTrue(result.score <= 0.6)
    }
}
