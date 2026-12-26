package com.virtualhub.core.render

import com.virtualhub.core.ast.*
import com.virtualhub.core.barcode.Barcode1DEncoder
import com.virtualhub.core.barcode.QrCodeEncoder
import com.virtualhub.core.fsm.BytecodeFsm
import com.virtualhub.core.raster.RasterBitImage

const val DEFAULT_ROLL_WIDTH_DOTS = 576
const val ROLL_58MM_WIDTH_DOTS = 384
private const val MAX_INPUT_BYTES = 1_048_576
private const val MAX_CANVAS_HEIGHT_DOTS = 16_384
private const val GLYPH_W = 5
private const val GLYPH_H = 7
private const val BASE_SCALE = 2
private const val CHAR_GAP = 1
private const val BASE_LINE_SPACING = 24
private const val TOP_PADDING = 16
private const val BOTTOM_PADDING = 20

/**
 * Pure-Kotlin 1-bit packed monochrome receipt image produced from ESC/POS bytes.
 * Bit layout matches [RasterBitImage]: MSB-first, 1 = black dot, 0 = white paper,
 * stride = [bytesPerRow] bytes per row.
 */
data class RenderResult(
    val width: Int,
    val height: Int,
    val packedBits: ByteArray,
    val lineCount: Int,
    val nodeCount: Int,
    val telemetryCount: Int,
    val statusText: String,
    val errorMessage: String? = null
) {
    val bytesPerRow: Int get() = (width + 7) shr 3
    val isError: Boolean get() = errorMessage != null

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is RenderResult) return false
        return width == other.width &&
            height == other.height &&
            lineCount == other.lineCount &&
            nodeCount == other.nodeCount &&
            telemetryCount == other.telemetryCount &&
            statusText == other.statusText &&
            errorMessage == other.errorMessage &&
            packedBits.contentEquals(other.packedBits)
    }

    override fun hashCode(): Int {
        var result = width
        result = 31 * result + height
        result = 31 * result + packedBits.contentHashCode()
        result = 31 * result + lineCount
        result = 31 * result + nodeCount
        result = 31 * result + telemetryCount
        result = 31 * result + statusText.hashCode()
        result = 31 * result + (errorMessage?.hashCode() ?: 0)
        return result
    }
}

/**
 * Parses and rasterizes raw ESC/POS bytes into a 1-bit packed monochrome bitmap using 80mm width.
 */
fun renderReceipt(bytes: ByteArray): RenderResult = renderReceipt(bytes, DEFAULT_ROLL_WIDTH_DOTS)

/**
 * Parses and rasterizes raw ESC/POS bytes into a 1-bit packed monochrome bitmap.
 * Never throws for invalid or oversized input; returns [RenderResult.errorMessage] instead.
 */
fun renderReceipt(bytes: ByteArray, widthDots: Int): RenderResult {
    if (bytes.isEmpty()) {
        return RenderResult(
            width = 0,
            height = 0,
            packedBits = ByteArray(0),
            lineCount = 0,
            nodeCount = 0,
            telemetryCount = 0,
            statusText = "Empty input (0 bytes)",
            errorMessage = "No ESC/POS data provided."
        )
    }
    if (bytes.size > MAX_INPUT_BYTES) {
        return RenderResult(
            width = 0,
            height = 0,
            packedBits = ByteArray(0),
            lineCount = 0,
            nodeCount = 0,
            telemetryCount = 0,
            statusText = "Rejected (${bytes.size} bytes)",
            errorMessage = "Input exceeds the 1 MB limit (${bytes.size} bytes)."
        )
    }
    val safeWidth = widthDots.coerceIn(64, 1024)
    val marginDots = if (safeWidth <= ROLL_58MM_WIDTH_DOTS) 16 else 24
    val printableWidth = (safeWidth - marginDots * 2).coerceAtLeast(32)

    var telemetryCount = 0
    val nodes: List<PrintNode> = try {
        val fsm = BytecodeFsm()
        fsm.onTelemetry = { _, _ -> telemetryCount++ }
        fsm.parse(bytes)
    } catch (e: Throwable) {
        return RenderResult(
            width = 0,
            height = 0,
            packedBits = ByteArray(0),
            lineCount = 0,
            nodeCount = 0,
            telemetryCount = telemetryCount,
            statusText = "Parse error after ${bytes.size} bytes",
            errorMessage = e.message ?: "Failed to parse ESC/POS stream."
        )
    }

    val items = buildLayout(nodes, BASE_LINE_SPACING)
    val lineCount = items.count { it is LayoutItem.TextLine }
    val rawHeight = TOP_PADDING + items.sumOf { it.heightDots } + BOTTOM_PADDING
    val truncated = rawHeight > MAX_CANVAS_HEIGHT_DOTS
    val canvasHeight = rawHeight.coerceIn(80, MAX_CANVAS_HEIGHT_DOTS)

    val bitmap = MonoBitmap(safeWidth, canvasHeight)
    var y = TOP_PADDING
    for (item in items) {
        if (y >= canvasHeight) break
        when (item) {
            is LayoutItem.TextLine -> drawTextLine(bitmap, item, y, marginDots, printableWidth, safeWidth)
            is LayoutItem.Spacing -> Unit
            is LayoutItem.Barcode -> drawBarcode(bitmap, item, y, marginDots, printableWidth, safeWidth)
            is LayoutItem.Qr -> drawQr(bitmap, item, y, marginDots, printableWidth, safeWidth)
            is LayoutItem.Raster -> drawRaster(bitmap, item, y, marginDots, printableWidth, safeWidth)
            is LayoutItem.Cut -> drawCutLine(bitmap, y + item.heightDots / 2, marginDots, safeWidth)
        }
        y += item.heightDots
    }

    val cutCount = nodes.count { it is CutPaperNode }
    val drawerCount = nodes.count { it is DrawerPulseNode }
    val statusParts = mutableListOf(
        "${bytes.size} bytes",
        "${nodes.size} nodes",
        "$lineCount lines",
        "${safeWidth}x${canvasHeight} dots"
    )
    if (cutCount > 0) statusParts.add("$cutCount cut")
    if (drawerCount > 0) statusParts.add("$drawerCount drawer")
    if (telemetryCount > 0) statusParts.add("$telemetryCount telemetry")
    if (truncated) statusParts.add("truncated")

    return RenderResult(
        width = safeWidth,
        height = canvasHeight,
        packedBits = bitmap.data,
        lineCount = lineCount,
        nodeCount = nodes.size,
        telemetryCount = telemetryCount,
        statusText = statusParts.joinToString(", ")
    )
}

private data class TextSpan(val text: String, val style: TextStyle)

private sealed class LayoutItem {
    abstract val heightDots: Int

    data class TextLine(
        val spans: List<TextSpan>,
        val alignment: Alignment,
        override val heightDots: Int
    ) : LayoutItem()

    data class Spacing(override val heightDots: Int) : LayoutItem()

    data class Barcode(
        val node: Barcode1DNode,
        val modules: BooleanArray,
        val alignment: Alignment,
        override val heightDots: Int
    ) : LayoutItem()

    data class Qr(
        val node: QrCodeNode,
        val matrix: Array<BooleanArray>,
        val alignment: Alignment,
        override val heightDots: Int
    ) : LayoutItem()

    data class Raster(
        val node: RasterImageNode,
        val alignment: Alignment,
        override val heightDots: Int
    ) : LayoutItem()

    data class Cut(override val heightDots: Int = 24) : LayoutItem()
}

private fun buildLayout(nodes: List<PrintNode>, defaultLineSpacing: Int): List<LayoutItem> {
    val items = mutableListOf<LayoutItem>()
    var alignment = Alignment.LEFT
    var lineSpacing = defaultLineSpacing
    val pending = mutableListOf<TextSpan>()

    fun flush() {
        if (pending.isNotEmpty()) {
            val maxH = pending.maxOf { it.style.size.heightMult }
            val lineH = (lineSpacing * maxH).coerceAtLeast(GLYPH_H * BASE_SCALE + 6)
            items.add(LayoutItem.TextLine(pending.toList(), alignment, lineH))
            pending.clear()
        }
    }

    for (node in nodes) {
        when (node) {
            is TextNode -> {
                val parts = node.text.split('\n')
                for (i in parts.indices) {
                    if (parts[i].isNotEmpty()) pending.add(TextSpan(parts[i], node.style))
                    if (i < parts.size - 1) flush()
                }
            }
            is LineFeedNode -> {
                flush()
                val extra = (node.count - 1).coerceAtLeast(0)
                if (extra > 0) items.add(LayoutItem.Spacing(extra * lineSpacing))
                else if (items.isEmpty() || items.last() !is LayoutItem.TextLine) {
                    items.add(LayoutItem.Spacing(lineSpacing))
                }
            }
            is HorizontalTabNode -> pending.add(TextSpan("    ", TextStyle.DEFAULT))
            is AlignmentNode -> {
                flush()
                alignment = node.alignment
            }
            is LineSpacingNode -> lineSpacing = node.dots.coerceIn(12, 120)
            is Barcode1DNode -> {
                flush()
                val modules = Barcode1DEncoder.encode(node.type, node.data)
                val hriH = if (node.hri != HriPosition.NONE) (GLYPH_H + 8) else 0
                val totalH = node.heightDots.coerceIn(16, 255) + hriH + 12
                items.add(LayoutItem.Barcode(node, modules, alignment, totalH))
            }
            is QrCodeNode -> {
                flush()
                val matrix = QrCodeEncoder.encode(node.data, node.ecc)
                val modSize = node.moduleSize.coerceIn(2, 10)
                items.add(LayoutItem.Qr(node, matrix, alignment, matrix.size * modSize + 16))
            }
            is RasterImageNode -> {
                flush()
                val scaleY = if (node.mode == RasterMode.DOUBLE_HEIGHT || node.mode == RasterMode.QUADRUPLE) 2 else 1
                items.add(LayoutItem.Raster(node, alignment, node.heightDots * scaleY + 8))
            }
            is CutPaperNode -> {
                flush()
                items.add(LayoutItem.Cut())
            }
            is ResetPrinterNode -> {
                flush()
                alignment = Alignment.LEFT
                lineSpacing = defaultLineSpacing
            }
            is DrawerPulseNode -> Unit
        }
    }
    flush()
    return items
}

private fun alignedX(
    alignment: Alignment,
    contentWidth: Int,
    marginDots: Int,
    printableWidth: Int,
    rollWidth: Int
): Int = when (alignment) {
    Alignment.CENTER -> marginDots + ((printableWidth - contentWidth) / 2).coerceAtLeast(0)
    Alignment.RIGHT -> (rollWidth - marginDots - contentWidth).coerceAtLeast(marginDots)
    Alignment.LEFT -> marginDots
}

private fun spanWidth(span: TextSpan): Int {
    val pitch = GLYPH_W * BASE_SCALE * span.style.size.widthMult + CHAR_GAP
    return span.text.length * pitch
}

private fun drawTextLine(
    bitmap: MonoBitmap,
    item: LayoutItem.TextLine,
    startY: Int,
    marginDots: Int,
    printableWidth: Int,
    rollWidth: Int
) {
    val totalW = item.spans.sumOf { spanWidth(it) }
    var x = alignedX(item.alignment, totalW, marginDots, printableWidth, rollWidth)

    for (span in item.spans) {
        val sx = BASE_SCALE * span.style.size.widthMult
        val sy = BASE_SCALE * span.style.size.heightMult
        val glyphH = GLYPH_H * sy
        val glyphY = startY + ((item.heightDots - glyphH) / 2).coerceAtLeast(0)
        val pitch = GLYPH_W * sx + CHAR_GAP

        if (span.style.invert) {
            bitmap.fillRect(x, startY, spanWidth(span), item.heightDots, true)
        }
        val fg = !span.style.invert

        for (ch in span.text) {
            drawGlyph(bitmap, ch, x, glyphY, sx, sy, fg, span.style.bold)
            if (span.style.underline != UnderlineMode.NONE) {
                bitmap.fillRect(x, glyphY + glyphH + 1, pitch, 1, fg)
                if (span.style.underline == UnderlineMode.DOUBLE_DOT) {
                    bitmap.fillRect(x, glyphY + glyphH + 3, pitch, 1, fg)
                }
            }
            x += pitch
        }
    }
}

private fun drawBarcode(
    bitmap: MonoBitmap,
    item: LayoutItem.Barcode,
    startY: Int,
    marginDots: Int,
    printableWidth: Int,
    rollWidth: Int
) {
    val modW = item.node.moduleWidth.coerceIn(1, 6)
    val barW = item.modules.size * modW
    val barH = item.node.heightDots.coerceIn(16, 255)
    val startX = alignedX(item.alignment, barW, marginDots, printableWidth, rollWidth)
    var barY = startY + 4

    if (item.node.hri == HriPosition.ABOVE || item.node.hri == HriPosition.BOTH) {
        drawSmallCenteredText(bitmap, item.node.data, startX, barW, startY + 2)
        barY += GLYPH_H + 4
    }

    for (i in item.modules.indices) {
        if (item.modules[i]) {
            bitmap.fillRect(startX + i * modW, barY, modW, barH, true)
        }
    }

    if (item.node.hri == HriPosition.BELOW || item.node.hri == HriPosition.BOTH) {
        drawSmallCenteredText(bitmap, item.node.data, startX, barW, barY + barH + 3)
    }
}

private fun drawSmallCenteredText(bitmap: MonoBitmap, text: String, boxX: Int, boxW: Int, y: Int) {
    val pitch = GLYPH_W + 1
    val tw = text.length * pitch
    var x = boxX + ((boxW - tw) / 2).coerceAtLeast(0)
    for (ch in text) {
        drawGlyph(bitmap, ch, x, y, 1, 1, true, bold = false)
        x += pitch
    }
}

private fun drawQr(
    bitmap: MonoBitmap,
    item: LayoutItem.Qr,
    startY: Int,
    marginDots: Int,
    printableWidth: Int,
    rollWidth: Int
) {
    val modSize = item.node.moduleSize.coerceIn(2, 10)
    val qrW = item.matrix.size * modSize
    val startX = alignedX(item.alignment, qrW, marginDots, printableWidth, rollWidth)
    val qrY = startY + 8
    for (r in item.matrix.indices) {
        for (c in item.matrix[r].indices) {
            if (item.matrix[r][c]) {
                bitmap.fillRect(startX + c * modSize, qrY + r * modSize, modSize, modSize, true)
            }
        }
    }
}

private fun drawRaster(
    bitmap: MonoBitmap,
    item: LayoutItem.Raster,
    startY: Int,
    marginDots: Int,
    printableWidth: Int,
    rollWidth: Int
) {
    val node = item.node
    val scaleX = if (node.mode == RasterMode.DOUBLE_WIDTH || node.mode == RasterMode.QUADRUPLE) 2 else 1
    val scaleY = if (node.mode == RasterMode.DOUBLE_HEIGHT || node.mode == RasterMode.QUADRUPLE) 2 else 1
    val startX = alignedX(item.alignment, node.widthDots * scaleX, marginDots, printableWidth, rollWidth)
    val widthBytes = (node.widthDots + 7) shr 3
    val imgY = startY + 4

    for (y in 0 until node.heightDots) {
        for (x in 0 until node.widthDots) {
            if (RasterBitImage.isPixelBlack(node.monoPixelBytes, widthBytes, x, y)) {
                bitmap.fillRect(startX + x * scaleX, imgY + y * scaleY, scaleX, scaleY, true)
            }
        }
    }
}

private fun drawCutLine(bitmap: MonoBitmap, y: Int, marginDots: Int, rollWidth: Int) {
    var x = marginDots
    val endX = rollWidth - marginDots
    while (x < endX) {
        bitmap.fillRect(x, y, 8.coerceAtMost(endX - x), 1, true)
        x += 14
    }
}

private fun drawGlyph(
    bitmap: MonoBitmap,
    ch: Char,
    x: Int,
    y: Int,
    scaleX: Int,
    scaleY: Int,
    black: Boolean,
    bold: Boolean
) {
    val rows = glyphRows(ch)
    for (r in 0 until GLYPH_H) {
        val bits = rows[r]
        for (c in 0 until GLYPH_W) {
            if ((bits and (1 shl (4 - c))) != 0) {
                bitmap.fillRect(x + c * scaleX, y + r * scaleY, scaleX, scaleY, black)
                if (bold) {
                    bitmap.fillRect(x + c * scaleX + 1, y + r * scaleY, scaleX, scaleY, black)
                }
            }
        }
    }
}

private class MonoBitmap(val width: Int, val height: Int) {
    private val bytesPerRow = (width + 7) shr 3
    val data = ByteArray(bytesPerRow * height)

    fun setPixel(x: Int, y: Int, black: Boolean) {
        if (x < 0 || x >= width || y < 0 || y >= height) return
        val idx = y * bytesPerRow + (x shr 3)
        val mask = 1 shl (7 - (x and 0x07))
        val cur = data[idx].toInt() and 0xFF
        data[idx] = (if (black) cur or mask else cur and mask.inv()).toByte()
    }

    fun fillRect(x: Int, y: Int, w: Int, h: Int, black: Boolean) {
        for (dy in 0 until h) {
            for (dx in 0 until w) {
                setPixel(x + dx, y + dy, black)
            }
        }
    }
}

// shortcut: built-in 5x7 ASCII bitmap font only; add a Unicode glyph atlas if non-ASCII raster rendering is needed on iOS.
private fun glyphRows(ch: Char): IntArray {
    val code = ch.code
    if (code !in 32..126) return FONT_5X7['?'.code - 32]
    return FONT_5X7[code - 32]
}

private val FONT_5X7: Array<IntArray> = arrayOf(
    intArrayOf(0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00), // space
    intArrayOf(0x04, 0x04, 0x04, 0x04, 0x04, 0x00, 0x04), // !
    intArrayOf(0x0A, 0x0A, 0x0A, 0x00, 0x00, 0x00, 0x00), // "
    intArrayOf(0x0A, 0x0A, 0x1F, 0x0A, 0x1F, 0x0A, 0x0A), // #
    intArrayOf(0x04, 0x0F, 0x14, 0x0E, 0x05, 0x1E, 0x04), // $
    intArrayOf(0x18, 0x19, 0x02, 0x04, 0x08, 0x13, 0x03), // %
    intArrayOf(0x0C, 0x12, 0x14, 0x08, 0x15, 0x12, 0x0D), // &
    intArrayOf(0x06, 0x04, 0x08, 0x00, 0x00, 0x00, 0x00), // '
    intArrayOf(0x02, 0x04, 0x08, 0x08, 0x08, 0x04, 0x02), // (
    intArrayOf(0x08, 0x04, 0x02, 0x02, 0x02, 0x04, 0x08), // )
    intArrayOf(0x00, 0x04, 0x15, 0x0E, 0x15, 0x04, 0x00), // *
    intArrayOf(0x00, 0x04, 0x04, 0x1F, 0x04, 0x04, 0x00), // +
    intArrayOf(0x00, 0x00, 0x00, 0x00, 0x06, 0x04, 0x08), // ,
    intArrayOf(0x00, 0x00, 0x00, 0x1F, 0x00, 0x00, 0x00), // -
    intArrayOf(0x00, 0x00, 0x00, 0x00, 0x00, 0x06, 0x06), // .
    intArrayOf(0x00, 0x01, 0x02, 0x04, 0x08, 0x10, 0x00), // /
    intArrayOf(0x0E, 0x11, 0x13, 0x15, 0x19, 0x11, 0x0E), // 0
    intArrayOf(0x04, 0x0C, 0x04, 0x04, 0x04, 0x04, 0x0E), // 1
    intArrayOf(0x0E, 0x11, 0x01, 0x02, 0x04, 0x08, 0x1F), // 2
    intArrayOf(0x1F, 0x02, 0x04, 0x02, 0x01, 0x11, 0x0E), // 3
    intArrayOf(0x02, 0x06, 0x0A, 0x12, 0x1F, 0x02, 0x02), // 4
    intArrayOf(0x1F, 0x10, 0x1E, 0x01, 0x01, 0x11, 0x0E), // 5
    intArrayOf(0x06, 0x08, 0x10, 0x1E, 0x11, 0x11, 0x0E), // 6
    intArrayOf(0x1F, 0x01, 0x02, 0x04, 0x08, 0x08, 0x08), // 7
    intArrayOf(0x0E, 0x11, 0x11, 0x0E, 0x11, 0x11, 0x0E), // 8
    intArrayOf(0x0E, 0x11, 0x11, 0x0F, 0x01, 0x02, 0x0C), // 9
    intArrayOf(0x00, 0x06, 0x06, 0x00, 0x06, 0x06, 0x00), // :
    intArrayOf(0x00, 0x06, 0x06, 0x00, 0x06, 0x04, 0x08), // ;
    intArrayOf(0x02, 0x04, 0x08, 0x10, 0x08, 0x04, 0x02), // <
    intArrayOf(0x00, 0x00, 0x1F, 0x00, 0x1F, 0x00, 0x00), // =
    intArrayOf(0x08, 0x04, 0x02, 0x01, 0x02, 0x04, 0x08), // >
    intArrayOf(0x0E, 0x11, 0x01, 0x02, 0x04, 0x00, 0x04), // ?
    intArrayOf(0x0E, 0x11, 0x01, 0x0D, 0x15, 0x15, 0x0E), // @
    intArrayOf(0x0E, 0x11, 0x11, 0x1F, 0x11, 0x11, 0x11), // A
    intArrayOf(0x1E, 0x11, 0x11, 0x1E, 0x11, 0x11, 0x1E), // B
    intArrayOf(0x0E, 0x11, 0x10, 0x10, 0x10, 0x11, 0x0E), // C
    intArrayOf(0x1C, 0x12, 0x11, 0x11, 0x11, 0x12, 0x1C), // D
    intArrayOf(0x1F, 0x10, 0x10, 0x1E, 0x10, 0x10, 0x1F), // E
    intArrayOf(0x1F, 0x10, 0x10, 0x1E, 0x10, 0x10, 0x10), // F
    intArrayOf(0x0E, 0x11, 0x10, 0x17, 0x11, 0x11, 0x0F), // G
    intArrayOf(0x11, 0x11, 0x11, 0x1F, 0x11, 0x11, 0x11), // H
    intArrayOf(0x0E, 0x04, 0x04, 0x04, 0x04, 0x04, 0x0E), // I
    intArrayOf(0x07, 0x02, 0x02, 0x02, 0x02, 0x12, 0x0C), // J
    intArrayOf(0x11, 0x12, 0x14, 0x18, 0x14, 0x12, 0x11), // K
    intArrayOf(0x10, 0x10, 0x10, 0x10, 0x10, 0x10, 0x1F), // L
    intArrayOf(0x11, 0x1B, 0x15, 0x15, 0x11, 0x11, 0x11), // M
    intArrayOf(0x11, 0x11, 0x19, 0x15, 0x13, 0x11, 0x11), // N
    intArrayOf(0x0E, 0x11, 0x11, 0x11, 0x11, 0x11, 0x0E), // O
    intArrayOf(0x1E, 0x11, 0x11, 0x1E, 0x10, 0x10, 0x10), // P
    intArrayOf(0x0E, 0x11, 0x11, 0x11, 0x15, 0x12, 0x0D), // Q
    intArrayOf(0x1E, 0x11, 0x11, 0x1E, 0x14, 0x12, 0x11), // R
    intArrayOf(0x0F, 0x10, 0x10, 0x0E, 0x01, 0x01, 0x1E), // S
    intArrayOf(0x1F, 0x04, 0x04, 0x04, 0x04, 0x04, 0x04), // T
    intArrayOf(0x11, 0x11, 0x11, 0x11, 0x11, 0x11, 0x0E), // U
    intArrayOf(0x11, 0x11, 0x11, 0x11, 0x11, 0x0A, 0x04), // V
    intArrayOf(0x11, 0x11, 0x11, 0x15, 0x15, 0x1B, 0x11), // W
    intArrayOf(0x11, 0x11, 0x0A, 0x04, 0x0A, 0x11, 0x11), // X
    intArrayOf(0x11, 0x11, 0x0A, 0x04, 0x04, 0x04, 0x04), // Y
    intArrayOf(0x1F, 0x01, 0x02, 0x04, 0x08, 0x10, 0x1F), // Z
    intArrayOf(0x0E, 0x08, 0x08, 0x08, 0x08, 0x08, 0x0E), // [
    intArrayOf(0x00, 0x10, 0x08, 0x04, 0x02, 0x01, 0x00), // backslash
    intArrayOf(0x0E, 0x02, 0x02, 0x02, 0x02, 0x02, 0x0E), // ]
    intArrayOf(0x04, 0x0A, 0x11, 0x00, 0x00, 0x00, 0x00), // ^
    intArrayOf(0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x1F), // _
    intArrayOf(0x08, 0x04, 0x02, 0x00, 0x00, 0x00, 0x00), // `
    intArrayOf(0x00, 0x00, 0x0E, 0x01, 0x0F, 0x11, 0x0F), // a
    intArrayOf(0x10, 0x10, 0x16, 0x19, 0x11, 0x11, 0x1E), // b
    intArrayOf(0x00, 0x00, 0x0E, 0x10, 0x10, 0x11, 0x0E), // c
    intArrayOf(0x01, 0x01, 0x0D, 0x13, 0x11, 0x11, 0x0F), // d
    intArrayOf(0x00, 0x00, 0x0E, 0x11, 0x1F, 0x10, 0x0E), // e
    intArrayOf(0x06, 0x09, 0x08, 0x1C, 0x08, 0x08, 0x08), // f
    intArrayOf(0x00, 0x0F, 0x11, 0x11, 0x0F, 0x01, 0x0E), // g
    intArrayOf(0x10, 0x10, 0x16, 0x19, 0x11, 0x11, 0x11), // h
    intArrayOf(0x04, 0x00, 0x0C, 0x04, 0x04, 0x04, 0x0E), // i
    intArrayOf(0x02, 0x00, 0x06, 0x02, 0x02, 0x12, 0x0C), // j
    intArrayOf(0x10, 0x10, 0x12, 0x14, 0x18, 0x14, 0x12), // k
    intArrayOf(0x0C, 0x04, 0x04, 0x04, 0x04, 0x04, 0x0E), // l
    intArrayOf(0x00, 0x00, 0x1A, 0x15, 0x15, 0x11, 0x11), // m
    intArrayOf(0x00, 0x00, 0x16, 0x19, 0x11, 0x11, 0x11), // n
    intArrayOf(0x00, 0x00, 0x0E, 0x11, 0x11, 0x11, 0x0E), // o
    intArrayOf(0x00, 0x00, 0x1E, 0x11, 0x1E, 0x10, 0x10), // p
    intArrayOf(0x00, 0x00, 0x0D, 0x13, 0x0F, 0x01, 0x01), // q
    intArrayOf(0x00, 0x00, 0x16, 0x19, 0x10, 0x10, 0x10), // r
    intArrayOf(0x00, 0x00, 0x0E, 0x10, 0x0E, 0x01, 0x1E), // s
    intArrayOf(0x08, 0x08, 0x1C, 0x08, 0x08, 0x09, 0x06), // t
    intArrayOf(0x00, 0x00, 0x11, 0x11, 0x11, 0x13, 0x0D), // u
    intArrayOf(0x00, 0x00, 0x11, 0x11, 0x11, 0x0A, 0x04), // v
    intArrayOf(0x00, 0x00, 0x11, 0x11, 0x15, 0x15, 0x0A), // w
    intArrayOf(0x00, 0x00, 0x11, 0x0A, 0x04, 0x0A, 0x11), // x
    intArrayOf(0x00, 0x00, 0x11, 0x11, 0x0F, 0x01, 0x0E), // y
    intArrayOf(0x00, 0x00, 0x1F, 0x02, 0x04, 0x08, 0x1F), // z
    intArrayOf(0x02, 0x04, 0x04, 0x08, 0x04, 0x04, 0x02), // {
    intArrayOf(0x04, 0x04, 0x04, 0x04, 0x04, 0x04, 0x04), // |
    intArrayOf(0x08, 0x04, 0x04, 0x02, 0x04, 0x04, 0x08), // }
    intArrayOf(0x00, 0x00, 0x08, 0x15, 0x02, 0x00, 0x00)  // ~
)
