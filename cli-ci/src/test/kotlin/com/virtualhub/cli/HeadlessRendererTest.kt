package com.virtualhub.cli

import com.virtualhub.cli.render.HeadlessRollRenderer
import com.virtualhub.cli.render.RenderConfig
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.test.*

class HeadlessRendererTest {

    private val renderer = HeadlessRollRenderer(verbose = true)
    private val tempDir = File("build/tmp/test-renderer").apply { mkdirs() }

    @Test
    fun testHeadlessEnvironmentProperties() {
        assertEquals("true", System.getProperty("java.awt.headless"))
        assertEquals("SOFTWARE", System.getProperty("org.jetbrains.skiko.renderApi"))
    }

    @Test
    fun testBundledFontLoaded() {
        val stream = HeadlessRollRenderer::class.java.getResourceAsStream("/fonts/JetBrainsMono-Regular.ttf")
        assertNotNull(stream, "Bundled JetBrainsMono font must be present on classpath")
        stream.close()
    }

    @Test
    fun testRenderReceipt58mm() {
        val bytes = FixtureData.sampleReceipt58mm()
        val image = renderer.render(bytes, RenderConfig.ROLL_58MM)

        assertNotNull(image)
        assertEquals(384, image.width, "58mm roll must have exactly 384 dots width")
        assertTrue(image.height >= 200, "Receipt height must accommodate content")

        val outFile = File(tempDir, "test_receipt_58mm.png")
        renderer.renderToFile(bytes, outFile, RenderConfig.ROLL_58MM)
        assertTrue(outFile.exists() && outFile.length() > 0)
    }

    @Test
    fun testRenderBarcode80mm() {
        val bytes = FixtureData.sampleBarcode80mm()
        val image = renderer.render(bytes, RenderConfig.ROLL_80MM)

        assertNotNull(image)
        assertEquals(576, image.width, "80mm roll must have exactly 576 dots width")
        assertTrue(image.height >= 200)

        val outFile = File(tempDir, "test_barcode_80mm.png")
        renderer.renderToFile(bytes, outFile, RenderConfig.ROLL_80MM)
        assertTrue(outFile.exists() && outFile.length() > 0)
    }

    @Test
    fun testRenderQrcode80mm() {
        val bytes = FixtureData.sampleQrcode80mm()
        val image = renderer.render(bytes, RenderConfig.ROLL_80MM)

        assertNotNull(image)
        assertEquals(576, image.width, "80mm roll must have exactly 576 dots width")
        assertTrue(image.height >= 250)

        val outFile = File(tempDir, "test_qrcode_80mm.png")
        renderer.renderToFile(bytes, outFile, RenderConfig.ROLL_80MM)
        assertTrue(outFile.exists() && outFile.length() > 0)
    }

    @Test
    fun testRenderRasterBitImage() {
        val out = ByteArrayOutputStream()
        out.write(byteArrayOf(0x1B, 0x40)) // ESC @
        // GS v 0 0 2 0 16 0 (2 bytes width = 16 dots, 16 dots height = 32 bytes)
        out.write(byteArrayOf(0x1D, 0x76, 0x30, 0x00, 0x02, 0x00, 0x10, 0x00))
        // Checkerboard 16x16 pattern
        val pattern = ByteArray(32) { i -> if (i % 2 == 0) 0xAA.toByte() else 0x55.toByte() }
        out.write(pattern)
        out.write(byteArrayOf(0x0A, 0x1D, 0x56, 0x00))

        val image = renderer.render(out.toByteArray(), RenderConfig.ROLL_80MM)
        assertNotNull(image)
        assertEquals(576, image.width)
    }
}
