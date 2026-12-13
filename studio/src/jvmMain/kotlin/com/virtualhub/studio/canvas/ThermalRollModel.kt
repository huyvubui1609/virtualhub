package com.virtualhub.studio.canvas

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import com.virtualhub.core.ast.*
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
    initialPaperWidth: PaperWidth = PaperWidth.WIDTH_80MM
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
                val matrix = generateQrMatrix(node.data)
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
            }
            is ResetPrinterNode -> {
                reset()
            }
            is DrawerPulseNode -> {
                // Handled in hardware controller & audio pipeline
            }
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
         * Synthesizes 2D QR Code module matrix with authentic finder patterns, timing belts, and data modules.
         */
        fun generateQrMatrix(data: String): Array<BooleanArray> {
            val size = 25 // Standard Version 2 QR matrix (25x25)
            val matrix = Array(size) { BooleanArray(size) { false } }

            // 1. Finder patterns (7x7) at top-left, top-right, bottom-left
            drawFinderPattern(matrix, 0, 0)
            drawFinderPattern(matrix, size - 7, 0)
            drawFinderPattern(matrix, 0, size - 7)

            // 2. Timing patterns connecting top-left to top-right and bottom-left
            for (i in 7 until size - 7) {
                matrix[6][i] = (i % 2 == 0)
                matrix[i][6] = (i % 2 == 0)
            }

            // 3. Modulate payload data pseudo-randomly based on string hash
            val hash = data.hashCode()
            var bit = 0
            for (r in 0 until size) {
                for (c in 0 until size) {
                    if (isReservedQrModule(r, c, size)) continue
                    val pseudoRandomBit = ((hash shr (bit % 31)) and 1) xor ((r + c + bit) % 2)
                    matrix[r][c] = (pseudoRandomBit == 1)
                    bit++
                }
            }

            return matrix
        }

        private fun drawFinderPattern(matrix: Array<BooleanArray>, row: Int, col: Int) {
            for (r in 0 until 7) {
                for (c in 0 until 7) {
                    val isBorder = (r == 0 || r == 6 || c == 0 || c == 6)
                    val isCenter = (r in 2..4 && c in 2..4)
                    matrix[row + r][col + c] = (isBorder || isCenter)
                }
            }
        }

        private fun isReservedQrModule(r: Int, c: Int, size: Int): Boolean {
            // Top-left
            if (r < 8 && c < 8) return true
            // Top-right
            if (r < 8 && c >= size - 8) return true
            // Bottom-left
            if (r >= size - 8 && c < 8) return true
            // Timing lines
            if (r == 6 || c == 6) return true
            return false
        }
    }
}
