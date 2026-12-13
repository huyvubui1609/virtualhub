package com.virtualhub.core.ast

/**
 * Root sealed class representing an immutable AST command node emitted by the ESC/POS decoder.
 */
sealed class PrintNode

/**
 * Printable text segment styled with [TextStyle].
 */
data class TextNode(
    val text: String,
    val style: TextStyle = TextStyle.DEFAULT
) : PrintNode()

/**
 * Line feed command (`LF`, `CR`, `ESC d n`).
 */
data class LineFeedNode(
    val count: Int = 1
) : PrintNode()

/**
 * Horizontal tab command (`HT` - `0x09`).
 */
data class HorizontalTabNode(
    val count: Int = 1
) : PrintNode()

/**
 * Printer hardware reset and register initialization (`ESC @`).
 */
data class ResetPrinterNode(
    val timestampMs: Long = 0L
) : PrintNode()

/**
 * Line alignment configuration (`ESC a n`).
 */
data class AlignmentNode(
    val alignment: Alignment
) : PrintNode()

/**
 * Custom line pitch/spacing in dots (`ESC 2`, `ESC 3 n`).
 */
data class LineSpacingNode(
    val dots: Int
) : PrintNode()

/**
 * 1-bit packed monochrome raster image (`GS v 0`).
 * Width is in dots, height is in dots.
 * Data is packed 1-bit per pixel, row by row (MSB first, black=1, white=0).
 */
data class RasterImageNode(
    val widthDots: Int,
    val heightDots: Int,
    val mode: RasterMode,
    val monoPixelBytes: ByteArray
) : PrintNode() {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is RasterImageNode) return false
        if (widthDots != other.widthDots) return false
        if (heightDots != other.heightDots) return false
        if (mode != other.mode) return false
        return monoPixelBytes.contentEquals(other.monoPixelBytes)
    }

    override fun hashCode(): Int {
        var result = widthDots
        result = 31 * result + heightDots
        result = 31 * result + mode.hashCode()
        result = 31 * result + monoPixelBytes.contentHashCode()
        return result
    }
}

/**
 * 1D barcode (`GS k`).
 */
data class Barcode1DNode(
    val type: BarcodeType,
    val data: String,
    val heightDots: Int = 64,
    val moduleWidth: Int = 2,
    val hri: HriPosition = HriPosition.BELOW
) : PrintNode()

/**
 * 2D QR Code Model 2 (`GS ( k`).
 */
data class QrCodeNode(
    val data: String,
    val model: QrModel = QrModel.MODEL_2,
    val moduleSize: Int = 4,
    val ecc: QrErrorCorrection = QrErrorCorrection.LEVEL_M
) : PrintNode()

/**
 * Paper severance command (`GS V`).
 */
data class CutPaperNode(
    val isPartial: Boolean,
    val feedDots: Int = 0
) : PrintNode()

/**
 * Cash drawer solenoid kick-out pulse (`ESC p`).
 */
data class DrawerPulseNode(
    val pin: DrawerPin,
    val onTimeMs: Int,
    val offTimeMs: Int
) : PrintNode()

// --- Supporting Attributes & Enums ---

enum class Alignment(val byteValue: Byte) {
    LEFT(0),
    CENTER(1),
    RIGHT(2);

    companion object {
        fun fromByte(value: Byte): Alignment = when (value.toInt()) {
            1, 49 -> CENTER
            2, 50 -> RIGHT
            else -> LEFT
        }
    }
}

enum class UnderlineMode(val byteValue: Byte) {
    NONE(0),
    SINGLE_DOT(1),
    DOUBLE_DOT(2);

    companion object {
        fun fromByte(value: Byte): UnderlineMode = when (value.toInt()) {
            1, 49 -> SINGLE_DOT
            2, 50 -> DOUBLE_DOT
            else -> NONE
        }
    }
}

data class TextSize(val widthMult: Int = 1, val heightMult: Int = 1) {
    init {
        require(widthMult in 1..8) { "Width multiplier must be 1..8, got $widthMult" }
        require(heightMult in 1..8) { "Height multiplier must be 1..8, got $heightMult" }
    }

    val byteValue: Byte
        get() = (((widthMult - 1) shl 4) or (heightMult - 1)).toByte()

    companion object {
        val NORMAL = TextSize(1, 1)
        val DOUBLE_WIDTH = TextSize(2, 1)
        val DOUBLE_HEIGHT = TextSize(1, 2)
        val DOUBLE = TextSize(2, 2)

        fun fromByte(n: Byte): TextSize {
            val raw = n.toInt() and 0xFF
            val h = (raw and 0x0F) + 1
            val w = ((raw shr 4) and 0x0F) + 1
            return TextSize(widthMult = w.coerceIn(1, 8), heightMult = h.coerceIn(1, 8))
        }
    }
}

enum class PrinterFont(val byteValue: Byte) {
    FONT_A(0),
    FONT_B(1),
    FONT_C(2);

    companion object {
        fun fromByte(value: Byte): PrinterFont = when (value.toInt()) {
            1, 49 -> FONT_B
            2, 50 -> FONT_C
            else -> FONT_A
        }
    }
}

enum class Codepage(val id: Int, val label: String) {
    PC437(0, "USA, Standard Europe"),
    KATAKANA(1, "Katakana"),
    PC850(2, "Multilingual Latin I"),
    PC860(3, "Portuguese"),
    PC863(4, "Canadian-French"),
    PC865(5, "Nordic"),
    WPC1252(16, "Windows Latin-1"),
    PC866(17, "Cyrillic #2"),
    PC852(18, "Latin 2"),
    PC858(19, "Euro"),
    WINDOWS_1258(30, "Windows Vietnamese"),
    TCVN3(255, "TCVN-3 Vietnamese Legacy");

    companion object {
        fun fromId(id: Int): Codepage = entries.firstOrNull { it.id == id } ?: PC437
    }
}

data class TextStyle(
    val bold: Boolean = false,
    val underline: UnderlineMode = UnderlineMode.NONE,
    val size: TextSize = TextSize.NORMAL,
    val invert: Boolean = false,
    val font: PrinterFont = PrinterFont.FONT_A,
    val codepage: Codepage = Codepage.WPC1252
) {
    companion object {
        val DEFAULT = TextStyle()
    }
}

enum class RasterMode(val byteValue: Byte) {
    NORMAL(0),
    DOUBLE_WIDTH(1),
    DOUBLE_HEIGHT(2),
    QUADRUPLE(3);

    companion object {
        fun fromByte(value: Byte): RasterMode = when (value.toInt() and 0x03) {
            1 -> DOUBLE_WIDTH
            2 -> DOUBLE_HEIGHT
            3 -> QUADRUPLE
            else -> NORMAL
        }
    }
}

enum class BarcodeType(val code: Int) {
    UPC_A(65),
    UPC_E(66),
    EAN13(67),
    EAN8(68),
    CODE39(69),
    ITF(70),
    CODABAR(71),
    CODE93(72),
    CODE128(73);

    companion object {
        fun fromCode(code: Int): BarcodeType = when (code) {
            0, 65 -> UPC_A
            1, 66 -> UPC_E
            2, 67 -> EAN13
            3, 68 -> EAN8
            4, 69 -> CODE39
            5, 70 -> ITF
            6, 71 -> CODABAR
            7, 72 -> CODE93
            8, 73 -> CODE128
            else -> CODE128
        }
    }
}

enum class HriPosition(val byteValue: Byte) {
    NONE(0),
    ABOVE(1),
    BELOW(2),
    BOTH(3);

    companion object {
        fun fromByte(value: Byte): HriPosition = when (value.toInt()) {
            1, 49 -> ABOVE
            2, 50 -> BELOW
            3, 51 -> BOTH
            else -> NONE
        }
    }
}

enum class QrModel(val code: Int) {
    MODEL_1(49),
    MODEL_2(50),
    MICRO(51)
}

enum class QrErrorCorrection(val code: Int) {
    LEVEL_L(48), // 7%
    LEVEL_M(49), // 15%
    LEVEL_Q(50), // 25%
    LEVEL_H(51); // 30%

    companion object {
        fun fromCode(code: Int): QrErrorCorrection = when (code) {
            48 -> LEVEL_L
            49 -> LEVEL_M
            50 -> LEVEL_Q
            51 -> LEVEL_H
            else -> LEVEL_M
        }
    }
}

enum class DrawerPin(val code: Int) {
    PIN_2(0),
    PIN_5(1);

    companion object {
        fun fromCode(code: Int): DrawerPin = if (code == 1 || code == 49) PIN_5 else PIN_2
    }
}
