package com.virtualhub.studio.canvas

import com.virtualhub.core.ast.*
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ThermalRollModelTest {

    @Test
    fun testRollIngestsNodesAndHandlesCuts() {
        val model = ThermalRollModel(PaperWidth.WIDTH_80MM)

        // 1. Initial ticket
        assertEquals(1, model.tickets.size)

        // 2. Add text and line feeds
        model.addNode(TextNode("Item A: 10.00\nItem B: 20.00\n"))
        model.addNode(AlignmentNode(Alignment.CENTER))
        model.addNode(TextNode("TOTAL: 30.00\n", TextStyle(bold = true)))

        // 3. Add Barcode
        model.addNode(Barcode1DNode(BarcodeType.CODE128, "VH-998877", heightDots = 50))

        // 4. Add QR Code
        model.addNode(QrCodeNode("https://virtualhub.dev", moduleSize = 4))

        // 5. Add Cut
        model.addNode(CutPaperNode(isPartial = true, feedDots = 10))

        // Cut should finalize current ticket as partial cut and start a new ticket
        assertEquals(2, model.tickets.size)
        val firstTicket = model.tickets[0]
        assertTrue(firstTicket.isSevered)
        assertTrue(firstTicket.isPartialCut)
        assertEquals(10, firstTicket.cutFeedDots)
        assertTrue(firstTicket.elements.size >= 4)

        // Verify height calculation
        assertTrue(model.totalRollHeightDots > 100)

        // 6. Test reset
        model.reset()
        assertEquals(1, model.tickets.size)
        assertEquals(0, model.tickets[0].elements.size)
    }

    @Test
    fun testPaperWidthDimensions() {
        assertEquals(576, PaperWidth.WIDTH_80MM.printableDots)
        assertEquals(640, PaperWidth.WIDTH_80MM.paperWidthDots)
        assertEquals(32, PaperWidth.WIDTH_80MM.marginDots)

        assertEquals(384, PaperWidth.WIDTH_58MM.printableDots)
        assertEquals(440, PaperWidth.WIDTH_58MM.paperWidthDots)
        assertEquals(28, PaperWidth.WIDTH_58MM.marginDots)
    }

    @Test
    fun testRasterImageConversion() {
        // 16x8 pixels (2 bytes per row * 8 rows = 16 bytes)
        val monoBytes = ByteArray(16) { 0xFF.toByte() }
        val raster = RasterImageNode(
            widthDots = 16,
            heightDots = 8,
            mode = RasterMode.NORMAL,
            monoPixelBytes = monoBytes
        )
        val bitmap = ThermalRollModel.convertRasterToImageBitmap(raster)
        assertEquals(16, bitmap.width)
        assertEquals(8, bitmap.height)
    }
}
