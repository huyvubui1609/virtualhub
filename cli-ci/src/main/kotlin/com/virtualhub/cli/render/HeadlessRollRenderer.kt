package com.virtualhub.cli.render

import com.virtualhub.core.ast.*
import com.virtualhub.core.barcode.Barcode1DEncoder
import com.virtualhub.core.barcode.QrCodeEncoder
import com.virtualhub.core.fsm.BytecodeFsm
import com.virtualhub.core.raster.RasterBitImage
import java.awt.*
import java.awt.geom.AffineTransform
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO

/**
 * Headless offscreen renderer that transforms raw ESC/POS byte streams into 203 DPI PNG receipt rolls.
 * Built strictly on Java AWT BufferedImage and pure software rendering for headless CI environments.
 */
class HeadlessRollRenderer(
    private val verbose: Boolean = false
) {
    companion object {
        private val regularFont: Font by lazy {
            loadBundledFont("/fonts/JetBrainsMono-Regular.ttf") ?: Font(Font.MONOSPACED, Font.PLAIN, 18)
        }
        private val boldFont: Font by lazy {
            loadBundledFont("/fonts/JetBrainsMono-Bold.ttf") ?: Font(Font.MONOSPACED, Font.BOLD, 18)
        }

        private fun loadBundledFont(resourcePath: String): Font? {
            return try {
                HeadlessRollRenderer::class.java.getResourceAsStream(resourcePath)?.use { stream ->
                    Font.createFont(Font.TRUETYPE_FONT, stream)
                }
            } catch (e: Exception) {
                null
            }
        }
    }

    init {
        // Enforce headless graphics mode and software rendering
        System.setProperty("java.awt.headless", "true")
        System.setProperty("org.jetbrains.skiko.renderApi", "SOFTWARE")
    }

    data class TextSegment(
        val text: String,
        val style: TextStyle
    )

    sealed class RenderItem {
        abstract val heightDots: Int

        data class TextLine(
            val segments: List<TextSegment>,
            val alignment: Alignment,
            override val heightDots: Int
        ) : RenderItem()

        data class Spacing(
            override val heightDots: Int
        ) : RenderItem()

        data class Barcode(
            val node: Barcode1DNode,
            val modules: BooleanArray,
            val alignment: Alignment,
            override val heightDots: Int
        ) : RenderItem()

        data class Qr(
            val node: QrCodeNode,
            val matrix: Array<BooleanArray>,
            val alignment: Alignment,
            override val heightDots: Int
        ) : RenderItem()

        data class Raster(
            val node: RasterImageNode,
            val alignment: Alignment,
            override val heightDots: Int
        ) : RenderItem()

        data class PaperCut(
            val isPartial: Boolean,
            val feedDots: Int,
            override val heightDots: Int = 32
        ) : RenderItem()
    }

    /**
     * Renders ESC/POS byte array to a high-resolution BufferedImage.
     */
    fun render(bytes: ByteArray, config: RenderConfig = RenderConfig.ROLL_80MM): BufferedImage {
        val startTime = System.currentTimeMillis()

        if (verbose) {
            val osName = System.getProperty("os.name") ?: "Unknown OS"
            val displayEnv = System.getenv("DISPLAY") ?: "UNSET (Headless)"
            val isHeadless = GraphicsEnvironment.isHeadless()
            println("[VirtualHub-Diagnostic] OS: $osName | DISPLAY: $displayEnv | AWT Headless: $isHeadless")
            println("[VirtualHub-Diagnostic] Monospace Font: ${regularFont.family} (${regularFont.fontName}) | Bold: ${boldFont.fontName}")
            println("[VirtualHub-Diagnostic] Byte Stream Size: ${bytes.size} bytes | Roll Target: ${config.widthMm}mm (${config.widthDots} dots)")
        }

        // 1. Parse byte stream into AST using core streaming FSM
        val astStartTime = System.currentTimeMillis()
        val fsm = BytecodeFsm()
        val nodes = fsm.parse(bytes)
        val astTime = System.currentTimeMillis() - astStartTime

        if (verbose) {
            println("[VirtualHub-Diagnostic] AST Parsing Completed in ${astTime}ms. Total AST Nodes: ${nodes.size}")
        }

        // 2. Build render item list
        val items = mutableListOf<RenderItem>()
        var activeAlignment = Alignment.LEFT
        var activeLineSpacing = config.defaultLineSpacing
        val pendingSegments = mutableListOf<TextSegment>()

        fun flushPendingText() {
            if (pendingSegments.isNotEmpty()) {
                val maxHMult = pendingSegments.maxOfOrNull { it.style.size.heightMult } ?: 1
                val lineH = (activeLineSpacing * maxHMult).coerceAtLeast(24)
                items.add(RenderItem.TextLine(ArrayList(pendingSegments), activeAlignment, lineH))
                pendingSegments.clear()
            }
        }

        for (node in nodes) {
            when (node) {
                is TextNode -> {
                    val lines = node.text.split("\n")
                    for (i in lines.indices) {
                        val part = lines[i]
                        if (part.isNotEmpty()) {
                            pendingSegments.add(TextSegment(part, node.style))
                        }
                        if (i < lines.size - 1) {
                            flushPendingText()
                        }
                    }
                }
                is LineFeedNode -> {
                    flushPendingText()
                    val extra = (node.count - 1).coerceAtLeast(0)
                    if (extra > 0) {
                        items.add(RenderItem.Spacing(extra * activeLineSpacing))
                    }
                }
                is HorizontalTabNode -> {
                    pendingSegments.add(TextSegment("    ", TextStyle.DEFAULT))
                }
                is AlignmentNode -> {
                    flushPendingText()
                    activeAlignment = node.alignment
                }
                is LineSpacingNode -> {
                    activeLineSpacing = node.dots.coerceIn(8, 120)
                }
                is Barcode1DNode -> {
                    flushPendingText()
                    val modules = Barcode1DEncoder.encode(node.type, node.data)
                    val hriH = if (node.hri != HriPosition.NONE) 20 else 0
                    val totalH = node.heightDots + hriH + 8
                    items.add(RenderItem.Barcode(node, modules, activeAlignment, totalH))
                }
                is QrCodeNode -> {
                    flushPendingText()
                    val matrix = QrCodeEncoder.encode(node.data, node.ecc)
                    val qrSize = matrix.size * node.moduleSize.coerceIn(2, 12)
                    val totalH = qrSize + 16
                    items.add(RenderItem.Qr(node, matrix, activeAlignment, totalH))
                }
                is RasterImageNode -> {
                    flushPendingText()
                    val scaleY = if (node.mode == RasterMode.DOUBLE_HEIGHT || node.mode == RasterMode.QUADRUPLE) 2 else 1
                    val totalH = (node.heightDots * scaleY) + 8
                    items.add(RenderItem.Raster(node, activeAlignment, totalH))
                }
                is CutPaperNode -> {
                    flushPendingText()
                    items.add(RenderItem.PaperCut(node.isPartial, node.feedDots))
                }
                is ResetPrinterNode -> {
                    flushPendingText()
                    activeAlignment = Alignment.LEFT
                    activeLineSpacing = config.defaultLineSpacing
                }
                is DrawerPulseNode -> {
                    // Drawer pulse has no visual representation on paper
                }
            }
        }
        flushPendingText()

        // 3. Compute canvas bounds
        val topPadding = 16
        val bottomPadding = 24
        val contentHeight = items.sumOf { it.heightDots }
        val totalCanvasHeight = (topPadding + contentHeight + bottomPadding).coerceAtLeast(120)

        if (verbose) {
            println("[VirtualHub-Diagnostic] Canvas Layout: Width=${config.widthDots}px, Height=${totalCanvasHeight}px, Items=${items.size}")
        }

        // 4. Create offscreen image surface
        val image = BufferedImage(config.widthDots, totalCanvasHeight, BufferedImage.TYPE_INT_RGB)
        val g2d = image.createGraphics()

        try {
            // Background fill (Authentic paper roll white)
            g2d.color = Color(config.paperColorRgb)
            g2d.fillRect(0, 0, config.widthDots, totalCanvasHeight)

            // High-fidelity rendering hints
            g2d.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON)
            g2d.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY)
            g2d.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON)

            var currentY = topPadding
            val marginL = config.marginDots
            val printableW = config.printableWidthDots

            for (item in items) {
                when (item) {
                    is RenderItem.TextLine -> {
                        drawTextLine(g2d, item, currentY, config)
                    }
                    is RenderItem.Spacing -> {
                        // Just advance currentY
                    }
                    is RenderItem.Barcode -> {
                        drawBarcode(g2d, item, currentY, config)
                    }
                    is RenderItem.Qr -> {
                        drawQrCode(g2d, item, currentY, config)
                    }
                    is RenderItem.Raster -> {
                        drawRaster(g2d, item, currentY, config)
                    }
                    is RenderItem.PaperCut -> {
                        drawPaperCut(g2d, item, currentY, config)
                    }
                }
                currentY += item.heightDots
            }
        } finally {
            g2d.dispose()
        }

        val totalTime = System.currentTimeMillis() - startTime
        if (verbose) {
            println("[VirtualHub-Diagnostic] Render Completed Successfully in ${totalTime}ms")
        }

        return image
    }

    /**
     * Renders ESC/POS byte array directly to a target PNG file.
     */
    fun renderToFile(bytes: ByteArray, outputFile: File, config: RenderConfig = RenderConfig.ROLL_80MM): BufferedImage {
        val image = render(bytes, config)
        outputFile.parentFile?.mkdirs()
        ImageIO.write(image, "PNG", outputFile)
        if (verbose) {
            println("[VirtualHub-Diagnostic] Saved Rendered PNG: ${outputFile.absolutePath} (${outputFile.length()} bytes)")
        }
        return image
    }

    private fun drawTextLine(g2d: Graphics2D, item: RenderItem.TextLine, startY: Int, config: RenderConfig) {
        val baseFontSize = 18f
        val burnColor = Color(config.burnColorRgb)
        val paperColor = Color(config.paperColorRgb)

        // Compute total line width for alignment calculations
        var totalLineWidth = 0
        val segmentMetrics = mutableListOf<SegmentRenderInfo>()

        for (seg in item.segments) {
            val fontSize = baseFontSize * seg.style.size.heightMult
            val baseFont = if (seg.style.bold) boldFont else regularFont
            var font = baseFont.deriveFont(fontSize)
            if (seg.style.size.widthMult > 1) {
                val at = AffineTransform.getScaleInstance(seg.style.size.widthMult.toDouble(), 1.0)
                font = font.deriveFont(at)
            }
            val metrics = g2d.getFontMetrics(font)
            val segWidth = metrics.stringWidth(seg.text)
            segmentMetrics.add(SegmentRenderInfo(seg, font, metrics, segWidth))
            totalLineWidth += segWidth
        }

        // Determine starting X based on alignment
        var currentX = when (item.alignment) {
            Alignment.CENTER -> config.marginDots + ((config.printableWidthDots - totalLineWidth) / 2).coerceAtLeast(0)
            Alignment.RIGHT -> (config.widthDots - config.marginDots - totalLineWidth).coerceAtLeast(config.marginDots)
            else -> config.marginDots
        }

        val baselineY = startY + (item.heightDots * 0.72f).toInt()

        for (info in segmentMetrics) {
            val seg = info.segment
            g2d.font = info.font

            if (seg.style.invert) {
                // Inverted background: Black block, white text
                g2d.color = burnColor
                g2d.fillRect(currentX, startY, info.width, item.heightDots)
                g2d.color = paperColor
            } else {
                g2d.color = burnColor
            }

            g2d.drawString(seg.text, currentX, baselineY)

            // Draw Underline if active
            if (seg.style.underline != UnderlineMode.NONE) {
                val thickness = if (seg.style.underline == UnderlineMode.DOUBLE_DOT) 2 else 1
                val oldStroke = g2d.stroke
                g2d.stroke = BasicStroke(thickness.toFloat())
                g2d.drawLine(currentX, baselineY + 3, currentX + info.width, baselineY + 3)
                if (seg.style.underline == UnderlineMode.DOUBLE_DOT) {
                    g2d.drawLine(currentX, baselineY + 6, currentX + info.width, baselineY + 6)
                }
                g2d.stroke = oldStroke
            }

            currentX += info.width
        }
    }

    private data class SegmentRenderInfo(
        val segment: TextSegment,
        val font: Font,
        val metrics: FontMetrics,
        val width: Int
    )

    private fun drawBarcode(g2d: Graphics2D, item: RenderItem.Barcode, startY: Int, config: RenderConfig) {
        val modules = item.modules
        val modW = item.node.moduleWidth.coerceIn(1, 6)
        val barcodeW = modules.size * modW
        val barcodeH = item.node.heightDots.coerceIn(16, 255)

        val startX = when (item.alignment) {
            Alignment.CENTER -> config.marginDots + ((config.printableWidthDots - barcodeW) / 2).coerceAtLeast(0)
            Alignment.RIGHT -> (config.widthDots - config.marginDots - barcodeW).coerceAtLeast(config.marginDots)
            else -> config.marginDots
        }

        val burnColor = Color(config.burnColorRgb)
        g2d.color = burnColor

        var barY = startY + 4
        if (item.node.hri == HriPosition.ABOVE || item.node.hri == HriPosition.BOTH) {
            // Draw HRI above
            val hriFont = regularFont.deriveFont(12f)
            g2d.font = hriFont
            val hriMetrics = g2d.getFontMetrics(hriFont)
            val hriW = hriMetrics.stringWidth(item.node.data)
            val hriX = startX + ((barcodeW - hriW) / 2).coerceAtLeast(0)
            g2d.drawString(item.node.data, hriX, startY + 12)
            barY += 16
        }

        // Draw 1D Bars
        for (i in modules.indices) {
            if (modules[i]) {
                g2d.fillRect(startX + (i * modW), barY, modW, barcodeH)
            }
        }

        if (item.node.hri == HriPosition.BELOW || item.node.hri == HriPosition.BOTH) {
            // Draw HRI below
            val hriFont = regularFont.deriveFont(12f)
            g2d.font = hriFont
            val hriMetrics = g2d.getFontMetrics(hriFont)
            val hriW = hriMetrics.stringWidth(item.node.data)
            val hriX = startX + ((barcodeW - hriW) / 2).coerceAtLeast(0)
            g2d.drawString(item.node.data, hriX, barY + barcodeH + 14)
        }
    }

    private fun drawQrCode(g2d: Graphics2D, item: RenderItem.Qr, startY: Int, config: RenderConfig) {
        val matrix = item.matrix
        val modSize = item.node.moduleSize.coerceIn(2, 12)
        val qrSize = matrix.size * modSize

        val startX = when (item.alignment) {
            Alignment.CENTER -> config.marginDots + ((config.printableWidthDots - qrSize) / 2).coerceAtLeast(0)
            Alignment.RIGHT -> (config.widthDots - config.marginDots - qrSize).coerceAtLeast(config.marginDots)
            else -> config.marginDots
        }

        val burnColor = Color(config.burnColorRgb)
        g2d.color = burnColor

        val qrY = startY + 8
        for (y in matrix.indices) {
            for (x in matrix[y].indices) {
                if (matrix[y][x]) {
                    g2d.fillRect(startX + (x * modSize), qrY + (y * modSize), modSize, modSize)
                }
            }
        }
    }

    private fun drawRaster(g2d: Graphics2D, item: RenderItem.Raster, startY: Int, config: RenderConfig) {
        val node = item.node
        val scaleX = if (node.mode == RasterMode.DOUBLE_WIDTH || node.mode == RasterMode.QUADRUPLE) 2 else 1
        val scaleY = if (node.mode == RasterMode.DOUBLE_HEIGHT || node.mode == RasterMode.QUADRUPLE) 2 else 1

        val drawW = node.widthDots * scaleX
        val drawH = node.heightDots * scaleY

        val startX = when (item.alignment) {
            Alignment.CENTER -> config.marginDots + ((config.printableWidthDots - drawW) / 2).coerceAtLeast(0)
            Alignment.RIGHT -> (config.widthDots - config.marginDots - drawW).coerceAtLeast(config.marginDots)
            else -> config.marginDots
        }

        val widthBytes = (node.widthDots + 7) shr 3
        val burnColor = Color(config.burnColorRgb)
        g2d.color = burnColor

        val imgY = startY + 4
        for (y in 0 until node.heightDots) {
            for (x in 0 until node.widthDots) {
                if (RasterBitImage.isPixelBlack(node.monoPixelBytes, widthBytes, x, y)) {
                    g2d.fillRect(startX + (x * scaleX), imgY + (y * scaleY), scaleX, scaleY)
                }
            }
        }
    }

    private fun drawPaperCut(g2d: Graphics2D, item: RenderItem.PaperCut, startY: Int, config: RenderConfig) {
        val cutY = startY + (item.heightDots / 2)
        val oldStroke = g2d.stroke
        g2d.color = Color(0x6E, 0x76, 0x81) // Perforation gray

        // Dashed perforation line
        val dash = floatArrayOf(8f, 6f)
        g2d.stroke = BasicStroke(1.5f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER, 10f, dash, 0f)
        g2d.drawLine(config.marginDots, cutY, config.widthDots - config.marginDots, cutY)

        // Text indicator
        val cutText = if (item.isPartial) "- - - [ PARTIAL CUT ] - - -" else "- - - - - [ CUT ] - - - - -"
        val font = Font(Font.MONOSPACED, Font.ITALIC, 11)
        g2d.font = font
        val fm = g2d.getFontMetrics(font)
        val tw = fm.stringWidth(cutText)
        val tx = (config.widthDots - tw) / 2

        // Small white box behind text
        g2d.color = Color(config.paperColorRgb)
        g2d.fillRect(tx - 4, cutY - 6, tw + 8, 14)

        g2d.color = Color(0x57, 0x60, 0x6A)
        g2d.drawString(cutText, tx, cutY + 4)

        g2d.stroke = oldStroke
    }
}
