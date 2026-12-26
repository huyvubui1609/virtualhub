package com.virtualhub.core

import com.virtualhub.core.render.ROLL_58MM_WIDTH_DOTS
import com.virtualhub.core.render.renderReceipt
import kotlin.test.*

class ReceiptRendererTest {

    @Test
    fun testEmptyInputReturnsError() {
        val result = renderReceipt(ByteArray(0))
        assertTrue(result.isError)
        assertNotNull(result.errorMessage)
        assertEquals(0, result.packedBits.size)
        assertEquals(0, result.lineCount)
    }

    @Test
    fun testOversizedInputReturnsError() {
        val result = renderReceipt(ByteArray(1_048_577))
        assertTrue(result.isError)
        assertNotNull(result.errorMessage)
    }

    @Test
    fun testOversizedRasterHeaderReturnsParseError() {
        // GS v 0 m=0, width=0xFFFF bytes, height=0xFFFF dots
        val bad = byteArrayOf(
            0x1D, 0x76, 0x30, 0x00,
            0xFF.toByte(), 0xFF.toByte(),
            0xFF.toByte(), 0xFF.toByte()
        )
        val result = renderReceipt(bad)
        assertTrue(result.isError)
        assertNotNull(result.errorMessage)
        assertTrue(result.errorMessage!!.contains("limit"))
    }

    @Test
    fun testRenderTextBarcodeQrAndCutProducesPackedBits() {
        val url = "https://virtualhub.dev/pay"
        val urlBytes = url.encodeToByteArray()
        val storeLen = urlBytes.size + 3
        val bytes = byteArrayOf(
            0x1B, 0x40,                   // ESC @
            0x1B, 0x61, 0x01,             // Center
            0x1B, 0x45, 0x01              // Bold
        ) + "CAFE\n".encodeToByteArray() + byteArrayOf(
            0x1B, 0x45, 0x00,             // Bold off
            0x1B, 0x61, 0x00              // Left
        ) + "Total: $10.00\n".encodeToByteArray() + byteArrayOf(
            0x10, 0x04, 0x01,             // DLE EOT 1
            0x1D, 0x68, 48,               // Barcode height 48
            0x1D, 0x77, 2,                // Barcode width 2
            0x1D, 0x48, 2,                // HRI below
            0x1D, 0x6B, 73, 6             // Code128 len 6
        ) + "123456".encodeToByteArray() + byteArrayOf(
            0x1D, 0x28, 0x6B, 0x04, 0x00, 0x31, 0x41, 0x32, 0x00,
            0x1D, 0x28, 0x6B, 0x03, 0x00, 0x31, 0x43, 0x03,
            0x1D, 0x28, 0x6B, (storeLen and 0xFF).toByte(), ((storeLen shr 8) and 0xFF).toByte(), 0x31, 0x50, 0x30
        ) + urlBytes + byteArrayOf(
            0x1D, 0x28, 0x6B, 0x03, 0x00, 0x31, 0x51, 0x30,
            0x1D, 0x56, 0x00              // Cut
        )

        val result = renderReceipt(bytes, ROLL_58MM_WIDTH_DOTS)
        assertFalse(result.isError)
        assertNull(result.errorMessage)
        assertEquals(ROLL_58MM_WIDTH_DOTS, result.width)
        assertTrue(result.height > 100)
        assertEquals(result.bytesPerRow * result.height, result.packedBits.size)
        assertEquals(2, result.lineCount)
        assertEquals(1, result.telemetryCount)
        assertTrue(result.packedBits.any { it != 0.toByte() }, "Rendered bitmap must contain dark pixels")
        assertTrue(result.statusText.contains("2 lines"))
        assertTrue(result.statusText.contains("1 cut"))
        assertTrue(result.statusText.contains("1 telemetry"))
    }
}
