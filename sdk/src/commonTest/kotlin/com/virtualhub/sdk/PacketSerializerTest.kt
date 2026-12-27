package com.virtualhub.sdk

import com.virtualhub.core.ast.*
import com.virtualhub.core.fsm.BytecodeFsm
import com.virtualhub.sdk.api.*
import com.virtualhub.sdk.protocol.PacketSerializer
import com.virtualhub.sdk.protocol.RawArgbImage
import com.virtualhub.sdk.protocol.ReceiptBuilderImpl
import kotlin.test.*

class PacketSerializerTest {

    @Test
    fun testIso88591MappingAndBuilderByteOutput() {
        val serializer = PacketSerializer(defaultColumns = 32)
        serializer.writeInitialize()
            .writeAlignment(Alignment.CENTER)
            .writeFeed(2)
            .writeCut(feedBeforeCutDots = 24)

        assertContentEquals(
            byteArrayOf(
                0x1B, 0x40,
                0x1B, 0x61, 0x01,
                0x1B, 0x64, 0x02,
                0x1D, 0x56, 0x41, 0x18
            ),
            serializer.toByteArray()
        )

        val barcode = PacketSerializer().writeBarcode("Aÿ€中", BarcodeType.CODE128)
        val output = barcode.toByteArray()
        assertTrue(output.takeLast(4).toByteArray().contentEquals(
            byteArrayOf(0x41, 0xFF.toByte(), 0x3F, 0x3F)
        ))
    }

    @Test
    fun testTextAndFormattingSerialization() {
        val builder = ReceiptBuilderImpl(defaultColumns = 32)
        builder.initialize()
            .align(Alignment.CENTER)
            .text("VIRTUALHUB", TextStyle(bold = true, size = TextSize.DOUBLE))
            .textLine()
            .align(Alignment.LEFT)
            .textLine("Item: Espresso", TextStyle(underline = UnderlineMode.SINGLE_DOT))
            .feed(2)
            .feedDots(16)
            .lineSpacing(40)
            .lineSpacing(null)

        val bytes = builder.toByteArray()
        assertTrue(bytes.isNotEmpty())

        val nodes = mutableListOf<PrintNode>()
        val fsm = BytecodeFsm()
        fsm.onNode = { nodes.add(it) }

        fsm.consume(bytes)
        fsm.flushText()

        assertTrue(nodes.any { it is ResetPrinterNode }, "Should contain ResetPrinterNode")
        assertTrue(nodes.any { it is AlignmentNode && it.alignment == Alignment.CENTER }, "Should contain Align CENTER")
        assertTrue(nodes.any { it is TextNode && it.text.contains("VIRTUALHUB") && it.style.bold }, "Should contain bold VIRTUALHUB")
        assertTrue(nodes.any { it is AlignmentNode && it.alignment == Alignment.LEFT }, "Should contain Align LEFT")
        assertTrue(nodes.any { it is TextNode && it.text.contains("Item: Espresso") && it.style.underline == UnderlineMode.SINGLE_DOT }, "Should contain underlined text")
        assertTrue(nodes.any { it is LineSpacingNode && it.dots == 40 }, "Should contain LineSpacingNode 40")
        assertTrue(nodes.any { it is LineSpacingNode && it.dots == 30 }, "Should contain reset LineSpacingNode 30")
    }

    @Test
    fun testHorizontalRuleAndTwoColumnRow() {
        val builder = ReceiptBuilderImpl(defaultColumns = 32)
        builder.horizontalRule('=', 20)
            .twoColumnRow("Subtotal", "$12.00")

        val bytes = builder.toByteArray()
        val nodes = mutableListOf<PrintNode>()
        val fsm = BytecodeFsm()
        fsm.onNode = { nodes.add(it) }

        fsm.consume(bytes)
        fsm.flushText()

        val textNodes = nodes.filterIsInstance<TextNode>()
        assertTrue(textNodes.any { it.text.contains("=".repeat(20)) }, "Should contain horizontal rule")
        val twoCol = textNodes.find { it.text.contains("Subtotal") }
        assertNotNull(twoCol, "Should contain Subtotal row")
        assertTrue(twoCol.text.contains("$12.00"), "Row should contain right column text")
    }

    @Test
    fun testBarcodeSerialization() {
        val builder = ReceiptBuilderImpl()
        builder.barcode("12345678", BarcodeType.CODE128, heightDots = 80, moduleWidth = 3, hriPosition = HriPosition.BOTH)

        val bytes = builder.toByteArray()
        val nodes = mutableListOf<PrintNode>()
        val fsm = BytecodeFsm()
        fsm.onNode = { nodes.add(it) }

        fsm.consume(bytes)

        val barcode = nodes.filterIsInstance<Barcode1DNode>().firstOrNull()
        assertNotNull(barcode, "Should emit Barcode1DNode")
        assertEquals("12345678", barcode.data)
        assertEquals(BarcodeType.CODE128, barcode.type)
        assertEquals(80, barcode.heightDots)
        assertEquals(3, barcode.moduleWidth)
        assertEquals(HriPosition.BOTH, barcode.hri)
    }

    @Test
    fun testQrCodeCompoundSerialization() {
        val builder = ReceiptBuilderImpl()
        builder.qrCode("https://virtualhub.dev", moduleSize = 5, ecc = QrErrorCorrection.LEVEL_Q)

        val bytes = builder.toByteArray()
        val nodes = mutableListOf<PrintNode>()
        val fsm = BytecodeFsm()
        fsm.onNode = { nodes.add(it) }

        fsm.consume(bytes)

        val qr = nodes.filterIsInstance<QrCodeNode>().firstOrNull()
        assertNotNull(qr, "Should emit QrCodeNode")
        assertEquals("https://virtualhub.dev", qr.data)
        assertEquals(5, qr.moduleSize)
        assertEquals(QrErrorCorrection.LEVEL_Q, qr.ecc)
    }

    @Test
    fun testRasterImageLittleEndianHeaders() {
        val width = 16
        val height = 8
        // 16x8 image = 2 bytes per row * 8 rows = 16 mono bytes
        val pixels = IntArray(width * height) { i ->
            if (i % 2 == 0) -0x1000000 else -0x1 // Alternate black and white
        }
        val rawImage = RawArgbImage(width, height, pixels)

        val builder = ReceiptBuilderImpl()
        builder.image(rawImage, threshold = 128, mode = RasterMode.DOUBLE_WIDTH)

        val bytes = builder.toByteArray()
        val nodes = mutableListOf<PrintNode>()
        val fsm = BytecodeFsm()
        fsm.onNode = { nodes.add(it) }

        fsm.consume(bytes)

        val raster = nodes.filterIsInstance<RasterImageNode>().firstOrNull()
        assertNotNull(raster, "Should emit RasterImageNode")
        assertEquals(16, raster.widthDots)
        assertEquals(8, raster.heightDots)
        assertEquals(RasterMode.DOUBLE_WIDTH, raster.mode)
        assertEquals(16, raster.monoPixelBytes.size)
    }

    @Test
    fun testDrawerPulseAndCutSerialization() {
        val builder = ReceiptBuilderImpl()
        builder.openCashDrawer(DrawerPin.PIN_5, pulseOnMs = 80, pulseOffMs = 240)
            .cut(partial = true, feedBeforeCutDots = 30)

        val bytes = builder.toByteArray()
        val nodes = mutableListOf<PrintNode>()
        val fsm = BytecodeFsm()
        fsm.onNode = { nodes.add(it) }

        fsm.consume(bytes)

        val drawer = nodes.filterIsInstance<DrawerPulseNode>().firstOrNull()
        assertNotNull(drawer, "Should emit DrawerPulseNode")
        assertEquals(DrawerPin.PIN_5, drawer.pin)

        val cut = nodes.filterIsInstance<CutPaperNode>().firstOrNull()
        assertNotNull(cut, "Should emit CutPaperNode")
        assertTrue(cut.isPartial)
        assertEquals(30, cut.feedDots)
    }
}
