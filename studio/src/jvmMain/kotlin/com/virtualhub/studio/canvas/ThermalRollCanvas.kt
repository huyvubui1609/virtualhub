package com.virtualhub.studio.canvas

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment as ComposeAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.virtualhub.core.ast.Alignment
import com.virtualhub.core.ast.HriPosition
import com.virtualhub.core.ast.UnderlineMode
import kotlinx.coroutines.launch
import kotlin.math.max

private val PaperBgColor = Color(0xFFFDFDFD)
private val ThermalBurnColor = Color(0xFF111111)
private val ShadowColor = Color(0x33000000)
private val PerforationColor = Color(0xFF6E7681)

/**
 * Continuous 2D Skia Canvas for thermal receipt roll visualization.
 * Supports authentic thermal paper aesthetics, 80mm/58mm modes, and realistic paper severance physics.
 */
@OptIn(ExperimentalTextApi::class)
@Composable
fun ThermalRollCanvas(
    rollModel: ThermalRollModel,
    modifier: Modifier = Modifier
) {
    val scrollState = rememberScrollState()
    val coroutineScope = rememberCoroutineScope()
    val textMeasurer = rememberTextMeasurer()

    // Smooth 60 FPS auto-scroll when new tickets or lines arrive
    val ticketsCount = rollModel.tickets.size
    val totalHeight = rollModel.totalRollHeightDots

    LaunchedEffect(ticketsCount, totalHeight) {
        if (scrollState.maxValue > 0) {
            coroutineScope.launch {
                scrollState.animateScrollTo(
                    scrollState.maxValue,
                    animationSpec = tween(durationMillis = 150)
                )
            }
        }
    }

    val paperWidth = rollModel.paperWidth
    val canvasWidthDp = (paperWidth.paperWidthDots).dp
    val canvasHeightDp = max(totalHeight + 120, 600).dp

    Box(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(scrollState),
        contentAlignment = ComposeAlignment.TopCenter
    ) {
        Canvas(
            modifier = Modifier
                .width(canvasWidthDp)
                .height(canvasHeightDp)
                .padding(vertical = 24.dp)
        ) {
            val paperW = paperWidth.paperWidthDots.toFloat()
            val printableW = paperWidth.printableDots.toFloat()
            val marginL = paperWidth.marginDots.toFloat()
            val marginR = marginL + printableW

            var currentY = 16f

            for (ticketIndex in rollModel.tickets.indices) {
                val ticket = rollModel.tickets[ticketIndex]
                val ticketStartY = currentY
                val ticketH = ticket.elements.sumOf { it.heightDots }.toFloat()

                // Draw paper backing for this ticket
                drawRect(
                    color = PaperBgColor,
                    topLeft = Offset(0f, ticketStartY),
                    size = Size(paperW, ticketH + 16f)
                )

                // Subtle paper border shadow
                drawLine(
                    color = Color(0xFFE1E4E8),
                    start = Offset(0f, ticketStartY),
                    end = Offset(0f, ticketStartY + ticketH + 16f),
                    strokeWidth = 1f
                )
                drawLine(
                    color = Color(0xFFE1E4E8),
                    start = Offset(paperW, ticketStartY),
                    end = Offset(paperW, ticketStartY + ticketH + 16f),
                    strokeWidth = 1f
                )

                var elementY = ticketStartY + 8f

                for (element in ticket.elements) {
                    when (element) {
                        is ReceiptElement.TextLine -> {
                            drawTextLine(
                                textMeasurer = textMeasurer,
                                line = element,
                                startX = marginL,
                                printableWidth = printableW,
                                startY = elementY
                            )
                        }
                        is ReceiptElement.ImageElement -> {
                            drawImageElement(
                                element = element,
                                startX = marginL,
                                printableWidth = printableW,
                                startY = elementY
                            )
                        }
                        is ReceiptElement.BarcodeElement -> {
                            drawBarcodeElement(
                                textMeasurer = textMeasurer,
                                element = element,
                                startX = marginL,
                                printableWidth = printableW,
                                startY = elementY
                            )
                        }
                        is ReceiptElement.QrElement -> {
                            drawQrElement(
                                element = element,
                                startX = marginL,
                                printableWidth = printableW,
                                startY = elementY
                            )
                        }
                        is ReceiptElement.PaperCutElement -> {
                            drawPaperCut(
                                element = element,
                                startX = marginL - 8f,
                                endX = marginR + 8f,
                                cutY = elementY + 4f
                            )
                        }
                        is ReceiptElement.SpacingElement -> {
                            // Empty spacing
                        }
                    }
                    elementY += element.heightDots.toFloat()
                }

                currentY = elementY + if (ticket.isSevered) 28f else 4f
            }
        }
    }
}

@OptIn(ExperimentalTextApi::class)
private fun DrawScope.drawTextLine(
    textMeasurer: TextMeasurer,
    line: ReceiptElement.TextLine,
    startX: Float,
    printableWidth: Float,
    startY: Float
) {
    var accumulatedWidth = 0f

    // Calculate total line width for alignment
    val segmentLayouts = line.segments.map { segment ->
        val fontSize = (12 * segment.style.size.heightMult).sp
        val fontWeight = if (segment.style.bold) FontWeight.Bold else FontWeight.Normal
        val layout = textMeasurer.measure(
            text = AnnotatedString(segment.text),
            style = TextStyle(
                fontFamily = FontFamily.Monospace,
                fontSize = fontSize,
                fontWeight = fontWeight,
                letterSpacing = 0.5.sp
            )
        )
        val scaledWidth = layout.size.width * segment.style.size.widthMult
        segment to (layout to scaledWidth.toFloat())
    }

    val totalLineWidth = segmentLayouts.sumOf { it.second.second.toDouble() }.toFloat()

    val lineStartX = when (line.alignment) {
        Alignment.CENTER -> startX + max(0f, (printableWidth - totalLineWidth) / 2f)
        Alignment.RIGHT -> startX + max(0f, printableWidth - totalLineWidth)
        Alignment.LEFT -> startX
    }

    var currentX = lineStartX

    for ((segment, pair) in segmentLayouts) {
        val (layout, scaledWidth) = pair
        val textHeight = layout.size.height.toFloat()

        if (segment.style.invert) {
            // Inverted background block: white on black
            drawRect(
                color = ThermalBurnColor,
                topLeft = Offset(currentX, startY),
                size = Size(scaledWidth, max(textHeight, line.heightDots.toFloat()))
            )
        }

        scale(
            scaleX = segment.style.size.widthMult.toFloat(),
            scaleY = 1.0f,
            pivot = Offset(currentX, startY)
        ) {
            drawText(
                textLayoutResult = layout,
                color = if (segment.style.invert) PaperBgColor else ThermalBurnColor,
                topLeft = Offset(currentX, startY)
            )
        }

        // Underline handling
        if (segment.style.underline != UnderlineMode.NONE) {
            val strokeW = if (segment.style.underline == UnderlineMode.DOUBLE_DOT) 2.5f else 1.2f
            drawLine(
                color = if (segment.style.invert) PaperBgColor else ThermalBurnColor,
                start = Offset(currentX, startY + textHeight - 1f),
                end = Offset(currentX + scaledWidth, startY + textHeight - 1f),
                strokeWidth = strokeW
            )
        }

        currentX += scaledWidth
    }
}

private fun DrawScope.drawImageElement(
    element: ReceiptElement.ImageElement,
    startX: Float,
    printableWidth: Float,
    startY: Float
) {
    val imgW = element.widthDots.toFloat()
    val imgH = element.heightDots.toFloat()

    val posX = when (element.alignment) {
        Alignment.CENTER -> startX + max(0f, (printableWidth - imgW) / 2f)
        Alignment.RIGHT -> startX + max(0f, printableWidth - imgW)
        Alignment.LEFT -> startX
    }

    drawImage(
        image = element.imageBitmap,
        topLeft = Offset(posX, startY)
    )
}

@OptIn(ExperimentalTextApi::class)
private fun DrawScope.drawBarcodeElement(
    textMeasurer: TextMeasurer,
    element: ReceiptElement.BarcodeElement,
    startX: Float,
    printableWidth: Float,
    startY: Float
) {
    val barcode = element.barcode
    val data = barcode.data
    val barHeight = barcode.heightDots.toFloat()
    val modWidth = barcode.moduleWidth.toFloat().coerceIn(1.5f, 4.0f)

    // Calculate approximate barcode width
    val totalBarcodeWidth = (data.length * 11 + 35) * modWidth
    val posX = when (element.alignment) {
        Alignment.CENTER -> startX + max(0f, (printableWidth - totalBarcodeWidth) / 2f)
        Alignment.RIGHT -> startX + max(0f, printableWidth - totalBarcodeWidth)
        Alignment.LEFT -> startX
    }

    var barX = posX
    // Pseudo-deterministic barcode stripes based on data characters
    for (i in data.indices) {
        val charCode = data[i].code
        for (b in 0 until 6) {
            val isBar = ((charCode shr b) and 1) == 1
            if (isBar) {
                drawRect(
                    color = ThermalBurnColor,
                    topLeft = Offset(barX, startY),
                    size = Size(modWidth * 1.5f, barHeight)
                )
            }
            barX += modWidth * 2f
        }
    }

    // Render HRI (Human Readable Interpretation)
    if (barcode.hri != HriPosition.NONE) {
        val textLayout = textMeasurer.measure(
            text = AnnotatedString(data),
            style = TextStyle(
                fontFamily = FontFamily.Monospace,
                fontSize = 10.sp,
                color = ThermalBurnColor
            )
        )
        val textX = posX + max(0f, (totalBarcodeWidth - textLayout.size.width) / 2f)
        val textY = if (barcode.hri == HriPosition.ABOVE) startY - 14f else startY + barHeight + 2f

        drawText(
            textLayoutResult = textLayout,
            topLeft = Offset(textX, textY)
        )
    }
}

private fun DrawScope.drawQrElement(
    element: ReceiptElement.QrElement,
    startX: Float,
    printableWidth: Float,
    startY: Float
) {
    val matrix = element.matrix
    val moduleSize = element.qr.moduleSize.toFloat().coerceIn(3f, 8f)
    val matrixSize = matrix.size * moduleSize

    val posX = when (element.alignment) {
        Alignment.CENTER -> startX + max(0f, (printableWidth - matrixSize) / 2f)
        Alignment.RIGHT -> startX + max(0f, printableWidth - matrixSize)
        Alignment.LEFT -> startX
    }

    for (r in matrix.indices) {
        for (c in matrix[r].indices) {
            if (matrix[r][c]) {
                drawRect(
                    color = ThermalBurnColor,
                    topLeft = Offset(posX + c * moduleSize, startY + r * moduleSize),
                    size = Size(moduleSize, moduleSize)
                )
            }
        }
    }
}

private fun DrawScope.drawPaperCut(
    element: ReceiptElement.PaperCutElement,
    startX: Float,
    endX: Float,
    cutY: Float
) {
    val toothWidth = 8f
    val toothHeight = 5f
    val centerX = (startX + endX) / 2f
    val bridgeWidth = 18f // 2mm uncut bridge for partial cut

    val path = Path()

    fun drawZigZagSection(fromX: Float, toX: Float) {
        var x = fromX
        var up = false
        path.moveTo(x, cutY)
        while (x < toX) {
            val nextX = (x + toothWidth).coerceAtMost(toX)
            val y = if (up) cutY - toothHeight else cutY + toothHeight
            path.lineTo(nextX, y)
            x = nextX
            up = !up
        }
    }

    if (element.isPartial) {
        // Partial cut: leaves center bridge intact
        drawZigZagSection(startX, centerX - bridgeWidth / 2f)
        drawZigZagSection(centerX + bridgeWidth / 2f, endX)
    } else {
        // Full severance: across full roll
        drawZigZagSection(startX, endX)

        // Drop shadow under severed ticket
        drawLine(
            color = ShadowColor,
            start = Offset(startX, cutY + 6f),
            end = Offset(endX, cutY + 6f),
            strokeWidth = 3f,
            cap = StrokeCap.Round
        )
    }

    drawPath(
        path = path,
        color = PerforationColor,
        style = Stroke(width = 1.5f, cap = StrokeCap.Round)
    )
}
