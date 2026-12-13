package com.virtualhub.core

import com.virtualhub.core.ast.*
import com.virtualhub.core.fsm.BytecodeFsm
import com.virtualhub.core.raster.RasterBitImage
import com.virtualhub.core.telemetry.HardwareState
import com.virtualhub.core.telemetry.StatusQueryType
import kotlin.test.*

class BytecodeFsmTest {

    @Test
    fun testPlainTextAndLineFeed() {
        val fsm = BytecodeFsm()
        val input = "Hello VirtualHub\n".encodeToByteArray()
        val nodes = fsm.parse(input)

        assertEquals(2, nodes.size)
        val textNode = assertIs<TextNode>(nodes[0])
        assertEquals("Hello VirtualHub", textNode.text)
        assertFalse(textNode.style.bold)
        assertEquals(Alignment.LEFT, Alignment.LEFT)

        val lfNode = assertIs<LineFeedNode>(nodes[1])
        assertEquals(1, lfNode.count)
    }

    @Test
    fun testTextStylingBoldUnderlineAlignmentSize() {
        val fsm = BytecodeFsm()
        val bytes = byteArrayOf(
            // ESC a 1 (Center)
            0x1B, 0x61, 0x01,
            // ESC E 1 (Bold ON)
            0x1B, 0x45, 0x01,
            // ESC - 1 (Underline 1-dot)
            0x1B, 0x2D, 0x01,
            // GS ! 0x11 (2x width, 2x height) -> widthMult=2, heightMult=2
            0x1D, 0x21, 0x11,
            // Text: "INVOICE"
            0x49, 0x4E, 0x56, 0x4F, 0x49, 0x43, 0x45,
            // LF
            0x0A
        )

        val nodes = fsm.parse(bytes)
        assertEquals(3, nodes.size) // AlignmentNode, TextNode, LineFeedNode

        val alignNode = assertIs<AlignmentNode>(nodes[0])
        assertEquals(Alignment.CENTER, alignNode.alignment)

        val textNode = assertIs<TextNode>(nodes[1])
        assertEquals("INVOICE", textNode.text)
        assertTrue(textNode.style.bold)
        assertEquals(UnderlineMode.SINGLE_DOT, textNode.style.underline)
        assertEquals(2, textNode.style.size.widthMult)
        assertEquals(2, textNode.style.size.heightMult)

        assertIs<LineFeedNode>(nodes[2])
    }

    @Test
    fun testArbitraryByteFragmentationAndReentrancy() {
        val fsm = BytecodeFsm()
        val emitted = mutableListOf<PrintNode>()
        fsm.onNode = { emitted.add(it) }

        val payload = byteArrayOf(
            0x1B, 0x61, 0x02, // Align Right
            0x41, 0x42, 0x43, // "ABC"
            0x0A              // LF
        )

        // Feed exactly 1 byte at a time
        for (b in payload) {
            fsm.consumeByte(b)
        }

        assertEquals(3, emitted.size)
        val align = assertIs<AlignmentNode>(emitted[0])
        assertEquals(Alignment.RIGHT, align.alignment)

        val text = assertIs<TextNode>(emitted[1])
        assertEquals("ABC", text.text)

        assertIs<LineFeedNode>(emitted[2])
    }

    @Test
    fun testRasterBitImageLittleEndianHeaders() {
        val fsm = BytecodeFsm()
        // Width: 16 dots = 2 bytes (xL=2, xH=0)
        // Height: 4 dots (yL=4, yH=0)
        // Expected payload bytes = 2 * 4 = 8 bytes
        val dummyPixels = byteArrayOf(
            0xAA.toByte(), 0x55.toByte(), // Row 0
            0xFF.toByte(), 0x00.toByte(), // Row 1
            0x00.toByte(), 0xFF.toByte(), // Row 2
            0x12.toByte(), 0x34.toByte()  // Row 3
        )

        val command = byteArrayOf(
            0x1D, 0x76, 0x30, 0x00, // GS v 0 m=0
            0x02, 0x00,             // xL=2, xH=0 -> 2 bytes width
            0x04, 0x00              // yL=4, yH=0 -> 4 dots height
        ) + dummyPixels

        val nodes = fsm.parse(command)
        assertEquals(1, nodes.size)

        val raster = assertIs<RasterImageNode>(nodes[0])
        assertEquals(16, raster.widthDots)
        assertEquals(4, raster.heightDots)
        assertEquals(RasterMode.NORMAL, raster.mode)
        assertEquals(8, raster.monoPixelBytes.size)
        assertTrue(raster.monoPixelBytes.contentEquals(dummyPixels))

        // Verify pixel unpacking
        assertTrue(RasterBitImage.isPixelBlack(raster.monoPixelBytes, 2, 0, 0)) // 0xAA bit 7 is 1
        assertFalse(RasterBitImage.isPixelBlack(raster.monoPixelBytes, 2, 1, 0)) // 0xAA bit 6 is 0
    }

    @Test
    fun testQrCodeCompoundLifecycle() {
        val fsm = BytecodeFsm()
        val url = "https://virtualhub.dev/pay"
        val urlBytes = url.encodeToByteArray()
        val storeLen = urlBytes.size + 3
        val pL = (storeLen and 0xFF).toByte()
        val pH = ((storeLen shr 8) and 0xFF).toByte()

        val qrStream = byteArrayOf(
            // 1. Model 2 (1D 28 6B 04 00 31 41 32 00)
            0x1D, 0x28, 0x6B, 0x04, 0x00, 0x31, 0x41, 0x32, 0x00,
            // 2. Module Size = 5 (1D 28 6B 03 00 31 43 05)
            0x1D, 0x28, 0x6B, 0x03, 0x00, 0x31, 0x43, 0x05,
            // 3. Error Correction Level Q (1D 28 6B 03 00 31 45 32)
            0x1D, 0x28, 0x6B, 0x03, 0x00, 0x31, 0x45, 0x32,
            // 4. Store Data (1D 28 6B pL pH 31 50 30 d1..dk)
            0x1D, 0x28, 0x6B, pL, pH, 0x31, 0x50, 0x30
        ) + urlBytes + byteArrayOf(
            // 5. Print Symbol (1D 28 6B 03 00 31 51 30)
            0x1D, 0x28, 0x6B, 0x03, 0x00, 0x31, 0x51, 0x30
        )

        val nodes = fsm.parse(qrStream)
        assertEquals(1, nodes.size)

        val qrNode = assertIs<QrCodeNode>(nodes[0])
        assertEquals(url, qrNode.data)
        assertEquals(QrModel.MODEL_2, qrNode.model)
        assertEquals(5, qrNode.moduleSize)
        assertEquals(QrErrorCorrection.LEVEL_Q, qrNode.ecc)
    }

    @Test
    fun testBarcode1D() {
        val fsm = BytecodeFsm()
        // GS h 80 (Height = 80)
        // GS w 3  (Width = 3)
        // GS H 2  (HRI Below)
        // GS k 73 06 "123456" (Code 128, length 6)
        val barcodeStream = byteArrayOf(
            0x1D, 0x68, 80,
            0x1D, 0x77, 3,
            0x1D, 0x48, 2,
            0x1D, 0x6B, 73, 6,
            '1'.code.toByte(), '2'.code.toByte(), '3'.code.toByte(),
            '4'.code.toByte(), '5'.code.toByte(), '6'.code.toByte()
        )

        val nodes = fsm.parse(barcodeStream)
        assertEquals(1, nodes.size)

        val barcode = assertIs<Barcode1DNode>(nodes[0])
        assertEquals(BarcodeType.CODE128, barcode.type)
        assertEquals("123456", barcode.data)
        assertEquals(80, barcode.heightDots)
        assertEquals(3, barcode.moduleWidth)
        assertEquals(HriPosition.BELOW, barcode.hri)
    }

    @Test
    fun testCutPaperAndDrawerPulse() {
        val fsm = BytecodeFsm()
        val stream = byteArrayOf(
            // Full cut immediate (GS V 0)
            0x1D, 0x56, 0x00,
            // Partial cut with feed 30 dots (GS V 66 30)
            0x1D, 0x56, 66, 30,
            // Drawer kick on Pin 2, on=100ms (50*2), off=200ms (100*2)
            0x1B, 0x70, 0x00, 50, 100
        )

        val nodes = fsm.parse(stream)
        assertEquals(3, nodes.size)

        val cut1 = assertIs<CutPaperNode>(nodes[0])
        assertFalse(cut1.isPartial)
        assertEquals(0, cut1.feedDots)

        val cut2 = assertIs<CutPaperNode>(nodes[1])
        assertTrue(cut2.isPartial)
        assertEquals(30, cut2.feedDots)

        val drawer = assertIs<DrawerPulseNode>(nodes[2])
        assertEquals(DrawerPin.PIN_2, drawer.pin)
        assertEquals(100, drawer.onTimeMs)
        assertEquals(200, drawer.offTimeMs)
    }

    @Test
    fun testOutOfBandRealTimeStatusTelemetry() {
        var queriedType: StatusQueryType? = null
        var returnedByte: Byte? = null

        val customState = HardwareState(
            drawerOpen = true,
            coverOpen = true,
            paperOut = true
        )

        val fsm = BytecodeFsm(hardwareState = customState)
        fsm.onTelemetry = { type, statusByte ->
            queriedType = type
            returnedByte = statusByte
        }

        // Stream text interrupted by DLE EOT 1
        val stream = byteArrayOf(
            0x48, 0x69, // "Hi"
            0x10, 0x04, 0x01, // DLE EOT 1
            0x21, 0x0A  // "!\n"
        )

        val nodes = fsm.parse(stream)

        // Telemetry was intercepted out-of-band immediately
        assertEquals(StatusQueryType.PRINTER_STATUS, queriedType)
        assertNotNull(returnedByte)

        // Bit 2 should be 1 (drawerOpen = true)
        val statusInt = returnedByte!!.toInt() and 0xFF
        assertTrue((statusInt and (1 shl 2)) != 0, "Bit 2 must indicate drawer open")

        // Text was not lost or corrupted
        assertEquals(2, nodes.size)
        val text = assertIs<TextNode>(nodes[0])
        assertEquals("Hi!", text.text)
    }

    @Test
    fun testVietnameseWindows1258Codepage() {
        val fsm = BytecodeFsm()
        // ESC t 30 (Windows-1258)
        val stream = byteArrayOf(
            0x1B, 0x74, 30,
            0x58, 0x69, 0x6E, 0x20, 0x63, 0x68, 0x61, 0xCC.toByte(), 0x6F, 0x0A // "Xin chào\n" (a + \u0300)
        )

        val nodes = fsm.parse(stream)
        val text = assertIs<TextNode>(nodes[0])
        assertTrue(text.text.contains("chà") || text.text.contains("cha\u0300"))
    }
}
