package com.virtualhub.core.fsm

import com.virtualhub.core.ast.*
import com.virtualhub.core.barcode.QrCodeState
import com.virtualhub.core.codepage.CodePageEngine
import com.virtualhub.core.raster.RasterBitImage
import com.virtualhub.core.telemetry.HardwareState
import com.virtualhub.core.telemetry.StatusQueryType
import com.virtualhub.core.telemetry.StatusTelemetry
import com.virtualhub.core.telemetry.TelemetryCallback

/**
 * Deterministic, streaming, re-entrant Finite State Machine (FSM) byte decoder for ESC/POS.
 * Consumes bytes octet-by-octet, handling arbitrary TCP packet fragmentation without losing state.
 */
class BytecodeFsm(
    var hardwareState: HardwareState = HardwareState.DEFAULT_READY,
    var onNode: ((PrintNode) -> Unit)? = null,
    var onTelemetry: ((StatusQueryType, Byte) -> Unit)? = null
) {
    companion object {
        const val MAX_RASTER_PAYLOAD_BYTES: Long = 1_048_576L
    }

    // Internal FSM States
    private enum class State {
        GROUND,
        ESC,
        ESC_A, // Align
        ESC_E, // Bold
        ESC_DASH, // Underline
        ESC_M, // Font
        ESC_3, // Custom line spacing
        ESC_T, // Codepage
        ESC_P_M, // Drawer pin
        ESC_P_T1, // Drawer on-time
        ESC_P_T2, // Drawer off-time
        ESC_D, // Feed n lines
        ESC_J, // Feed n dots

        GS,
        GS_EXCLAMATION, // Size
        GS_B, // Invert
        GS_V, // Cut mode
        GS_V_FEED, // Cut feed n dots
        GS_H_BARCODE_HEIGHT,
        GS_W_BARCODE_WIDTH,
        GS_HRI_POSITION,

        GS_K_M, // Barcode type m
        GS_K_LEN_B, // Barcode length n (Format B)
        GS_K_DATA_B, // Barcode payload bytes (Format B)
        GS_K_DATA_A, // Barcode payload null-terminated (Format A)

        GS_V_EXPECT_ZERO, // GS v 0
        GS_V_RASTER_M,
        GS_V_RASTER_XL,
        GS_V_RASTER_XH,
        GS_V_RASTER_YL,
        GS_V_RASTER_YH,
        GS_V_RASTER_PAYLOAD,

        GS_COMPOUND_L_PAREN, // GS (
        GS_2D_PL,
        GS_2D_PH,
        GS_2D_PAYLOAD,

        DLE,
        DLE_EOT
    }

    private var state = State.GROUND

    // Text accumulator buffer
    private val textBytes = ArrayList<Byte>(256)

    // Active text styling context
    private var activeTextStyle = TextStyle.DEFAULT
    private var activeAlignment = Alignment.LEFT
    private var activeLineSpacing = 30 // Default 30 dots (1/6 inch)

    // Barcode attributes
    private var activeBarcodeHeight = 64
    private var activeBarcodeWidth = 2
    private var activeHriPosition = HriPosition.BELOW
    private var barcodeType = BarcodeType.CODE128
    private var barcodeExpectedLen = 0
    private val barcodeDataBytes = ArrayList<Byte>()

    // Drawer pulse parameters
    private var drawerPin = DrawerPin.PIN_2
    private var drawerT1 = 0

    // Cut paper parameters
    private var cutPartial = false

    // Raster bit-image parameters
    private var rasterMode = RasterMode.NORMAL
    private var rasterXL = 0
    private var rasterXH = 0
    private var rasterYL = 0
    private var rasterYH = 0
    private var rasterWidthBytes = 0
    private var rasterHeightDots = 0
    private var rasterPayloadExpected = 0
    private var rasterPayloadIndex = 0
    private var rasterPayloadBuffer: ByteArray? = null

    // 2D compound parameters (GS ( k)
    private var compoundPL = 0
    private var compoundPH = 0
    private var compoundExpectedLen = 0
    private var compoundIndex = 0
    private var compoundBuffer: ByteArray? = null
    private val qrCodeState = QrCodeState()

    /**
     * Parses a complete byte array synchronously and returns all emitted AST nodes.
     */
    fun parse(bytes: ByteArray): List<PrintNode> {
        val result = mutableListOf<PrintNode>()
        val prevListener = onNode
        onNode = { result.add(it) }
        try {
            consume(bytes, 0, bytes.size)
            flushText()
        } finally {
            onNode = prevListener
        }
        return result
    }

    /**
     * Feeds an incoming byte chunk into the streaming FSM.
     */
    fun consume(bytes: ByteArray, offset: Int = 0, length: Int = bytes.size) {
        val end = offset + length
        for (i in offset until end) {
            consumeByte(bytes[i])
        }
    }

    /**
     * Processes a single octet according to the current state.
     */
    fun consumeByte(b: Byte) {
        val u = b.toInt() and 0xFF

        // Out-of-band DLE intercept check
        if (state == State.GROUND && u == 0x10) {
            state = State.DLE
            return
        }

        when (state) {
            State.GROUND -> handleGround(b, u)

            State.DLE -> {
                if (u == 0x04) { // EOT
                    state = State.DLE_EOT
                } else {
                    // Not DLE EOT, return to ground and process byte
                    state = State.GROUND
                    consumeByte(b)
                }
            }

            State.DLE_EOT -> {
                val queryType = StatusQueryType.fromCode(u)
                if (queryType != null) {
                    val statusByte = StatusTelemetry.generateStatusByte(queryType, hardwareState)
                    onTelemetry?.invoke(queryType, statusByte)
                }
                state = State.GROUND
            }

            State.ESC -> handleEsc(u)
            State.ESC_A -> {
                val align = Alignment.fromByte(b)
                activeAlignment = align
                emit(AlignmentNode(align))
                state = State.GROUND
            }
            State.ESC_E -> {
                val bold = (u and 0x01) != 0
                activeTextStyle = activeTextStyle.copy(bold = bold)
                state = State.GROUND
            }
            State.ESC_DASH -> {
                val underline = UnderlineMode.fromByte(b)
                activeTextStyle = activeTextStyle.copy(underline = underline)
                state = State.GROUND
            }
            State.ESC_M -> {
                val font = PrinterFont.fromByte(b)
                activeTextStyle = activeTextStyle.copy(font = font)
                state = State.GROUND
            }
            State.ESC_3 -> {
                activeLineSpacing = u
                emit(LineSpacingNode(u))
                state = State.GROUND
            }
            State.ESC_T -> {
                val codepage = Codepage.fromId(u)
                activeTextStyle = activeTextStyle.copy(codepage = codepage)
                state = State.GROUND
            }
            State.ESC_P_M -> {
                drawerPin = DrawerPin.fromCode(u)
                state = State.ESC_P_T1
            }
            State.ESC_P_T1 -> {
                drawerT1 = u
                state = State.ESC_P_T2
            }
            State.ESC_P_T2 -> {
                val onMs = drawerT1 * 2
                val offMs = u * 2
                emit(DrawerPulseNode(drawerPin, onMs, offMs))
                state = State.GROUND
            }
            State.ESC_D -> {
                emit(LineFeedNode(count = u.coerceAtLeast(1)))
                state = State.GROUND
            }
            State.ESC_J -> {
                emit(LineFeedNode(count = 1))
                state = State.GROUND
            }

            State.GS -> handleGs(u)
            State.GS_EXCLAMATION -> {
                val size = TextSize.fromByte(b)
                activeTextStyle = activeTextStyle.copy(size = size)
                state = State.GROUND
            }
            State.GS_B -> {
                val invert = (u and 0x01) != 0
                activeTextStyle = activeTextStyle.copy(invert = invert)
                state = State.GROUND
            }
            State.GS_V -> {
                when (u) {
                    0, 48 -> {
                        emit(CutPaperNode(isPartial = false, feedDots = 0))
                        state = State.GROUND
                    }
                    1, 49 -> {
                        emit(CutPaperNode(isPartial = true, feedDots = 0))
                        state = State.GROUND
                    }
                    65 -> {
                        cutPartial = false
                        state = State.GS_V_FEED
                    }
                    66 -> {
                        cutPartial = true
                        state = State.GS_V_FEED
                    }
                    else -> {
                        emit(CutPaperNode(isPartial = false, feedDots = 0))
                        state = State.GROUND
                    }
                }
            }
            State.GS_V_FEED -> {
                emit(CutPaperNode(isPartial = cutPartial, feedDots = u))
                state = State.GROUND
            }
            State.GS_H_BARCODE_HEIGHT -> {
                activeBarcodeHeight = u.coerceIn(1, 255)
                state = State.GROUND
            }
            State.GS_W_BARCODE_WIDTH -> {
                activeBarcodeWidth = u.coerceIn(1, 6)
                state = State.GROUND
            }
            State.GS_HRI_POSITION -> {
                activeHriPosition = HriPosition.fromByte(b)
                state = State.GROUND
            }

            // Barcode GS k
            State.GS_K_M -> {
                barcodeType = BarcodeType.fromCode(u)
                barcodeDataBytes.clear()
                if (u >= 65) {
                    // Function B: length follows
                    state = State.GS_K_LEN_B
                } else {
                    // Function A: null-terminated
                    state = State.GS_K_DATA_A
                }
            }
            State.GS_K_LEN_B -> {
                barcodeExpectedLen = u
                state = State.GS_K_DATA_B
            }
            State.GS_K_DATA_B -> {
                barcodeDataBytes.add(b)
                if (barcodeDataBytes.size >= barcodeExpectedLen) {
                    val dataStr = barcodeDataBytes.map { (it.toInt() and 0xFF).toChar() }.joinToString("")
                    emit(Barcode1DNode(barcodeType, dataStr, activeBarcodeHeight, activeBarcodeWidth, activeHriPosition))
                    state = State.GROUND
                }
            }
            State.GS_K_DATA_A -> {
                if (u == 0x00) {
                    val dataStr = barcodeDataBytes.map { (it.toInt() and 0xFF).toChar() }.joinToString("")
                    emit(Barcode1DNode(barcodeType, dataStr, activeBarcodeHeight, activeBarcodeWidth, activeHriPosition))
                    state = State.GROUND
                } else {
                    barcodeDataBytes.add(b)
                }
            }

            // Raster Bit-Image GS v 0
            State.GS_V_EXPECT_ZERO -> {
                if (u == 0x30 || u == 0) { // '0' or 0
                    state = State.GS_V_RASTER_M
                } else {
                    state = State.GROUND
                }
            }
            State.GS_V_RASTER_M -> {
                rasterMode = RasterMode.fromByte(b)
                state = State.GS_V_RASTER_XL
            }
            State.GS_V_RASTER_XL -> {
                rasterXL = u
                state = State.GS_V_RASTER_XH
            }
            State.GS_V_RASTER_XH -> {
                rasterXH = u
                state = State.GS_V_RASTER_YL
            }
            State.GS_V_RASTER_YL -> {
                rasterYL = u
                state = State.GS_V_RASTER_YH
            }
            State.GS_V_RASTER_YH -> {
                rasterYH = u
                rasterWidthBytes = (rasterXL and 0xFF) or ((rasterXH and 0xFF) shl 8)
                rasterHeightDots = (rasterYL and 0xFF) or ((rasterYH and 0xFF) shl 8)
                val expectedLong = rasterWidthBytes.toLong() * rasterHeightDots.toLong()
                if (expectedLong > MAX_RASTER_PAYLOAD_BYTES) {
                    state = State.GROUND
                    throw IllegalArgumentException(
                        "Raster payload size $expectedLong bytes exceeds limit of $MAX_RASTER_PAYLOAD_BYTES bytes"
                    )
                }
                rasterPayloadExpected = expectedLong.toInt()
                rasterPayloadIndex = 0

                if (rasterPayloadExpected > 0) {
                    rasterPayloadBuffer = ByteArray(rasterPayloadExpected)
                    state = State.GS_V_RASTER_PAYLOAD
                } else {
                    state = State.GROUND
                }
            }
            State.GS_V_RASTER_PAYLOAD -> {
                val buf = rasterPayloadBuffer
                if (buf != null) {
                    buf[rasterPayloadIndex++] = b
                    if (rasterPayloadIndex >= rasterPayloadExpected) {
                        emit(
                            RasterImageNode(
                                widthDots = rasterWidthBytes * 8,
                                heightDots = rasterHeightDots,
                                mode = rasterMode,
                                monoPixelBytes = buf
                            )
                        )
                        rasterPayloadBuffer = null
                        state = State.GROUND
                    }
                } else {
                    state = State.GROUND
                }
            }

            // Compound GS ( k (2D / QR Code)
            State.GS_COMPOUND_L_PAREN -> {
                if (u == 0x6B) { // 'k'
                    state = State.GS_2D_PL
                } else {
                    state = State.GROUND
                }
            }
            State.GS_2D_PL -> {
                compoundPL = u
                state = State.GS_2D_PH
            }
            State.GS_2D_PH -> {
                compoundPH = u
                compoundExpectedLen = (compoundPL and 0xFF) or ((compoundPH and 0xFF) shl 8)
                compoundIndex = 0
                if (compoundExpectedLen > 0) {
                    compoundBuffer = ByteArray(compoundExpectedLen)
                    state = State.GS_2D_PAYLOAD
                } else {
                    state = State.GROUND
                }
            }
            State.GS_2D_PAYLOAD -> {
                val buf = compoundBuffer
                if (buf != null) {
                    buf[compoundIndex++] = b
                    if (compoundIndex >= compoundExpectedLen) {
                        processQrCompoundBuffer(buf)
                        compoundBuffer = null
                        state = State.GROUND
                    }
                } else {
                    state = State.GROUND
                }
            }
        }
    }

    private fun handleGround(b: Byte, u: Int) {
        when (u) {
            0x1B -> { // ESC
                flushText()
                state = State.ESC
            }
            0x1D -> { // GS
                flushText()
                state = State.GS
            }
            0x0A -> { // LF
                flushText()
                emit(LineFeedNode(1))
            }
            0x0D -> { // CR
                flushText()
                // Do not emit extra line feed if LF will follow; just flush
            }
            0x09 -> { // HT
                flushText()
                emit(HorizontalTabNode(1))
            }
            else -> {
                textBytes.add(b)
            }
        }
    }

    private fun handleEsc(u: Int) {
        when (u) {
            0x40 -> { // ESC @ - Reset
                resetContext()
                emit(ResetPrinterNode())
                state = State.GROUND
            }
            0x61 -> state = State.ESC_A // ESC a n (Align)
            0x45 -> state = State.ESC_E // ESC E n (Bold)
            0x2D -> state = State.ESC_DASH // ESC - n (Underline)
            0x4D -> state = State.ESC_M // ESC M n (Font)
            0x32 -> { // ESC 2 (Default line spacing = 30 dots)
                activeLineSpacing = 30
                emit(LineSpacingNode(30))
                state = State.GROUND
            }
            0x33 -> state = State.ESC_3 // ESC 3 n (Line spacing)
            0x74 -> state = State.ESC_T // ESC t n (Codepage)
            0x70 -> state = State.ESC_P_M // ESC p m t1 t2 (Drawer pulse)
            0x64 -> state = State.ESC_D // ESC d n (Feed n lines)
            0x4A -> state = State.ESC_J // ESC J n (Feed n dots)
            else -> state = State.GROUND
        }
    }

    private fun handleGs(u: Int) {
        when (u) {
            0x21 -> state = State.GS_EXCLAMATION // GS ! n (Character size)
            0x42 -> state = State.GS_B // GS B n (Invert)
            0x56 -> state = State.GS_V // GS V m (Cut)
            0x68 -> state = State.GS_H_BARCODE_HEIGHT // GS h n (Barcode height)
            0x77 -> state = State.GS_W_BARCODE_WIDTH // GS w n (Barcode width)
            0x48 -> state = State.GS_HRI_POSITION // GS H n (HRI position)
            0x6B -> state = State.GS_K_M // GS k m (Barcode)
            0x76 -> state = State.GS_V_EXPECT_ZERO // GS v 0 (Raster image)
            0x28 -> state = State.GS_COMPOUND_L_PAREN // GS ( k (2D / QR Code)
            else -> state = State.GROUND
        }
    }

    private fun processQrCompoundBuffer(buf: ByteArray) {
        if (buf.size < 2) return
        val cn = buf[0].toInt() and 0xFF
        val fn = buf[1].toInt() and 0xFF

        if (cn == 0x31) { // '1' - QR Code
            when (fn) {
                0x41 -> { // Function 165: Select Model
                    if (buf.size >= 3) {
                        val n1 = buf[2].toInt() and 0xFF
                        qrCodeState.model = if (n1 == 49) QrModel.MODEL_1 else QrModel.MODEL_2
                    }
                }
                0x43 -> { // Function 167: Set Module Size
                    if (buf.size >= 3) {
                        val n = buf[2].toInt() and 0xFF
                        qrCodeState.moduleSize = n.coerceIn(1, 16)
                    }
                }
                0x45 -> { // Function 169: Set Error Correction Level
                    if (buf.size >= 3) {
                        val n = buf[2].toInt() and 0xFF
                        qrCodeState.ecc = QrErrorCorrection.fromCode(n)
                    }
                }
                0x50 -> { // Function 180: Store Data in 2D Memory
                    // Payload format: [cn, fn, m, d1..dk] where m = 0x30
                    if (buf.size > 3) {
                        val dataBytes = buf.copyOfRange(3, buf.size)
                        qrCodeState.storedData = CodePageEngine.decode(dataBytes, 0, dataBytes.size, activeTextStyle.codepage)
                    }
                }
                0x51 -> { // Function 181: Print Symbol
                    emit(qrCodeState.buildNode())
                }
            }
        }
    }

    /**
     * Flushes accumulated text bytes using the active codepage into a TextNode.
     */
    fun flushText() {
        if (textBytes.isNotEmpty()) {
            val bytes = textBytes.toByteArray()
            textBytes.clear()
            val text = CodePageEngine.decode(bytes, 0, bytes.size, activeTextStyle.codepage)
            emit(TextNode(text, activeTextStyle))
        }
    }

    private fun resetContext() {
        textBytes.clear()
        activeTextStyle = TextStyle.DEFAULT
        activeAlignment = Alignment.LEFT
        activeLineSpacing = 30
        activeBarcodeHeight = 64
        activeBarcodeWidth = 2
        activeHriPosition = HriPosition.BELOW
        qrCodeState.reset()
    }

    private fun emit(node: PrintNode) {
        onNode?.invoke(node)
    }
}
