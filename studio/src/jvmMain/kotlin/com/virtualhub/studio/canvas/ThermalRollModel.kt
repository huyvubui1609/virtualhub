package com.virtualhub.studio.canvas

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import com.virtualhub.core.ast.*
import com.virtualhub.core.barcode.QrCodeEncoder
import java.util.concurrent.CopyOnWriteArrayList

enum class PaperWidth(val printableDots: Int, val paperWidthDots: Int, val label: String) {
    WIDTH_80MM(576, 640, "80mm (576 dots @ 203 DPI)"),
    WIDTH_58MM(384, 440, "58mm (384 dots @ 203 DPI)");

    val marginDots: Int get() = (paperWidthDots - printableDots) / 2
}

/**
 * Immutable visual element on the thermal receipt roll.
 */
sealed class ReceiptElement {
    abstract val heightDots: Int

    data class TextLine(
        val segments: List<TextSegment>,
        val alignment: Alignment = Alignment.LEFT,
        override val heightDots: Int = 28
    ) : ReceiptElement()

    data class ImageElement(
        val imageBitmap: ImageBitmap,
        val widthDots: Int,
        override val heightDots: Int,
        val alignment: Alignment = Alignment.LEFT
    ) : ReceiptElement()

    data class BarcodeElement(
        val barcode: Barcode1DNode,
        val alignment: Alignment = Alignment.CENTER,
        override val heightDots: Int
    ) : ReceiptElement()

    data class QrElement(
        val qr: QrCodeNode,
        val matrix: Array<BooleanArray>,
        val alignment: Alignment = Alignment.CENTER,
        override val heightDots: Int
    ) : ReceiptElement()

    data class PaperCutElement(
        val isPartial: Boolean,
        val feedDots: Int,
        override val heightDots: Int = 24
    ) : ReceiptElement()

    data class SpacingElement(
        override val heightDots: Int
    ) : ReceiptElement()
}

data class TextSegment(
    val text: String,
    val style: TextStyle = TextStyle.DEFAULT
)

/**
 * Represents a discrete printed receipt (or receipt segment separated by paper cuts).
 */
class ReceiptTicket(
    val id: Long = System.currentTimeMillis()
) {
    val elements = CopyOnWriteArrayList<ReceiptElement>()
    var isSevered: Boolean = false
    var isPartialCut: Boolean = false
    var cutFeedDots: Int = 0

    val totalHeightDots: Int
        get() = elements.sumOf { it.heightDots } + if (isSevered) 30 else 0
}

/**
 * State container for the continuous Skia 2D thermal paper roll.
 */
class ThermalRollModel(
    initialPaperWidth: PaperWidth = PaperWidth.WIDTH_80MM,
    val maxTickets: Int = 100
) {
    var paperWidth: PaperWidth = initialPaperWidth
    val tickets = CopyOnWriteArrayList<ReceiptTicket>()

    private var currentTicket = ReceiptTicket()
    private val pendingTextSegments = mutableListOf<TextSegment>()
    private var currentAlignment = Alignment.LEFT
    private var currentLineSpacing = 28 // dots

    init {
        tickets.add(currentTicket)
    }

    @Synchronized
    fun reset() {
        tickets.clear()
        pendingTextSegments.clear()
        currentTicket = ReceiptTicket()
        tickets.add(currentTicket)
        currentAlignment = Alignment.LEFT
        currentLineSpacing = 28
    }

    @Synchronized
    fun addNode(node: PrintNode) {
        when (node) {
            is TextNode -> {
                handleText(node)
            }
            is LineFeedNode -> {
                flushLine()
                val extraLines = (node.count - 1).coerceAtLeast(0)
                if (extraLines > 0) {
                    currentTicket.elements.add(ReceiptElement.SpacingElement(extraLines * currentLineSpacing))
                }
            }
            is AlignmentNode -> {
                if (pendingTextSegments.isNotEmpty()) {
                    flushLine()
                }
                currentAlignment = node.alignment
            }
            is LineSpacingNode -> {
                currentLineSpacing = node.dots.coerceIn(8, 120)
            }
            is HorizontalTabNode -> {
                pendingTextSegments.add(TextSegment("    "))
            }
            is RasterImageNode -> {
                flushLine()
                val bitmap = convertRasterToImageBitmap(node)
                currentTicket.elements.add(
                    ReceiptElement.ImageElement(
                        imageBitmap = bitmap,
                        widthDots = node.widthDots * if (node.mode == RasterMode.DOUBLE_WIDTH || node.mode == RasterMode.QUADRUPLE) 2 else 1,
                        heightDots = node.heightDots * if (node.mode == RasterMode.DOUBLE_HEIGHT || node.mode == RasterMode.QUADRUPLE) 2 else 1,
                        alignment = currentAlignment
                    )
                )
            }
            is Barcode1DNode -> {
                flushLine()
                val totalH = node.heightDots + if (node.hri != HriPosition.NONE) 20 else 4
                currentTicket.elements.add(
                    ReceiptElement.BarcodeElement(
                        barcode = node,
                        alignment = currentAlignment,
                        heightDots = totalH
                    )
                )
            }
            is QrCodeNode -> {
                flushLine()
                val matrix = generateQrMatrix(node.data, node.ecc)
                val qrSizeDots = matrix.size * node.moduleSize.coerceIn(2, 10)
                currentTicket.elements.add(
                    ReceiptElement.QrElement(
                        qr = node,
                        matrix = matrix,
                        alignment = currentAlignment,
                        heightDots = qrSizeDots + 16
                    )
                )
            }
            is CutPaperNode -> {
                flushLine()
                currentTicket.isSevered = true
                currentTicket.isPartialCut = node.isPartial
                currentTicket.cutFeedDots = node.feedDots
                currentTicket.elements.add(
                    ReceiptElement.PaperCutElement(
                        isPartial = node.isPartial,
                        feedDots = node.feedDots
                    )
                )

                // Start next ticket
                val next = ReceiptTicket()
                tickets.add(next)
                currentTicket = next
                evictOldTicketsIfNeeded()
            }
            is ResetPrinterNode -> {
                reset()
            }
            is DrawerPulseNode -> {
                // Handled in hardware controller & audio pipeline
            }
        }
    }

    private fun evictOldTicketsIfNeeded() {
        while (tickets.size > maxTickets && tickets.size > 1) {
            tickets.removeAt(0)
        }
    }

    private fun handleText(node: TextNode) {
        val lines = node.text.split("\n")
        for (i in lines.indices) {
            val part = lines[i]
            if (part.isNotEmpty()) {
                pendingTextSegments.add(TextSegment(part, node.style))
            }
            if (i < lines.size - 1) {
                flushLine()
            }
        }
    }

    private fun flushLine() {
        if (pendingTextSegments.isEmpty()) {
            currentTicket.elements.add(ReceiptElement.SpacingElement(currentLineSpacing))
            return
        }
        val maxHMult = pendingTextSegments.maxOfOrNull { it.style.size.heightMult } ?: 1
        val lineH = (currentLineSpacing * maxHMult).coerceAtLeast(24)

        currentTicket.elements.add(
            ReceiptElement.TextLine(
                segments = ArrayList(pendingTextSegments),
                alignment = currentAlignment,
                heightDots = lineH
            )
        )
        pendingTextSegments.clear()
    }

    val totalRollHeightDots: Int
        get() = tickets.sumOf { it.totalHeightDots }

    companion object {
        fun convertRasterToImageBitmap(node: RasterImageNode): ImageBitmap {
            val width = node.widthDots
            val height = node.heightDots
            val bufferedImage = java.awt.image.BufferedImage(width, height, java.awt.image.BufferedImage.TYPE_INT_ARGB)

            val bytes = node.monoPixelBytes
            val rowBytes = (width + 7) / 8

            for (y in 0 until height) {
                for (x in 0 until width) {
                    val byteOffset = y * rowBytes + (x / 8)
                    val bitOffset = 7 - (x % 8)
                    val isBlack = if (byteOffset < bytes.size) {
                        ((bytes[byteOffset].toInt() shr bitOffset) and 1) == 1
                    } else false

                    // Thermal burn pixel: #111111 if black, transparent if white
                    val color = if (isBlack) 0xFF111111.toInt() else 0x00000000
                    bufferedImage.setRGB(x, y, color)
                }
            }
            return bufferedImage.toComposeImageBitmap()
        }

        /**
         * Synthesizes 2D QR Code module matrix using ISO/IEC 18004 pure Kotlin encoder.
         */
        fun generateQrMatrix(
            data: String,
            ecc: QrErrorCorrection = QrErrorCorrection.LEVEL_M
        ): Array<BooleanArray> {
            return QrCodeEncoder.encode(data, ecc)
        }
    }
}
