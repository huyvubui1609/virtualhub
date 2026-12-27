package com.virtualhub.sdk.protocol

import com.virtualhub.core.ast.*
import com.virtualhub.core.codepage.CodePageEngine

/**
 * High-performance binary serializer that compiles ESC/POS commands
 * into standard-compliant byte arrays with Little-Endian headers.
 */
class PacketSerializer(
    private val defaultColumns: Int = 48
) {
    private val buffer = GrowableByteBuffer(1024)

    // Track active styling to omit redundant ESC/POS codes
    private var activeAlignment: Alignment = Alignment.LEFT
    private var activeBold: Boolean = false
    private var activeUnderline: UnderlineMode = UnderlineMode.NONE
    private var activeSize: TextSize = TextSize.NORMAL
    private var activeInvert: Boolean = false
    private var activeFont: PrinterFont = PrinterFont.FONT_A
    private var activeCodepage: Codepage = Codepage.WPC1252

    fun toByteArray(): ByteArray = buffer.toByteArray()

    fun reset(): PacketSerializer {
        buffer.reset()
        activeAlignment = Alignment.LEFT
        activeBold = false
        activeUnderline = UnderlineMode.NONE
        activeSize = TextSize.NORMAL
        activeInvert = false
        activeFont = PrinterFont.FONT_A
        activeCodepage = Codepage.WPC1252
        return this
    }

    /** ESC @ - Initialize hardware */
    fun writeInitialize(): PacketSerializer {
        buffer.write(byteArrayOf(0x1B, 0x40))
        activeAlignment = Alignment.LEFT
        activeBold = false
        activeUnderline = UnderlineMode.NONE
        activeSize = TextSize.NORMAL
        activeInvert = false
        activeFont = PrinterFont.FONT_A
        activeCodepage = Codepage.WPC1252
        return this
    }

    /** ESC a n - Alignment (0: Left, 1: Center, 2: Right) */
    fun writeAlignment(alignment: Alignment): PacketSerializer {
        if (activeAlignment != alignment) {
            buffer.write(byteArrayOf(0x1B, 0x61, alignment.byteValue))
            activeAlignment = alignment
        }
        return this
    }

    /**
     * Applies styling flags only when they differ from the active state.
     */
    fun applyTextStyle(style: TextStyle): PacketSerializer {
        if (activeFont != style.font) {
            buffer.write(byteArrayOf(0x1B, 0x4D, style.font.byteValue))
            activeFont = style.font
        }
        if (activeCodepage != style.codepage) {
            buffer.write(byteArrayOf(0x1B, 0x74, style.codepage.id.toByte()))
            activeCodepage = style.codepage
        }
        if (activeBold != style.bold) {
            buffer.write(byteArrayOf(0x1B, 0x45, if (style.bold) 1 else 0))
            activeBold = style.bold
        }
        if (activeUnderline != style.underline) {
            buffer.write(byteArrayOf(0x1B, 0x2D, style.underline.byteValue))
            activeUnderline = style.underline
        }
        if (activeSize != style.size) {
            buffer.write(byteArrayOf(0x1D, 0x21, style.size.byteValue))
            activeSize = style.size
        }
        if (activeInvert != style.invert) {
            buffer.write(byteArrayOf(0x1D, 0x42, if (style.invert) 1 else 0))
            activeInvert = style.invert
        }
        return this
    }

    /** Emits inline text encoded according to the style's codepage */
    fun writeText(text: String, style: TextStyle = TextStyle.DEFAULT): PacketSerializer {
        applyTextStyle(style)
        if (text.isNotEmpty()) {
            val encoded = CodePageEngine.encode(text, style.codepage)
            buffer.write(encoded)
        }
        return this
    }

    /** Emits text followed by Line Feed (LF 0x0A) */
    fun writeTextLine(line: String = "", style: TextStyle = TextStyle.DEFAULT): PacketSerializer {
        writeText(line, style)
        buffer.write(0x0A)
        return this
    }

    /** ESC d n - Feed n lines */
    fun writeFeed(lines: Int = 1): PacketSerializer {
        if (lines > 0) {
            buffer.write(byteArrayOf(0x1B, 0x64, lines.coerceIn(1, 255).toByte()))
        }
        return this
    }

    /** ESC J n - Feed n vertical dots */
    fun writeFeedDots(dots: Int): PacketSerializer {
        if (dots > 0) {
            buffer.write(byteArrayOf(0x1B, 0x4A, dots.coerceIn(1, 255).toByte()))
        }
        return this
    }

    /** ESC 2 / ESC 3 n - Line spacing in dots */
    fun writeLineSpacing(dots: Int? = null): PacketSerializer {
        if (dots == null) {
            buffer.write(byteArrayOf(0x1B, 0x32))
        } else {
            buffer.write(byteArrayOf(0x1B, 0x33, dots.coerceIn(0, 255).toByte()))
        }
        return this
    }

    /** Repeated character horizontal rule */
    fun writeHorizontalRule(char: Char = '-', length: Int? = null): PacketSerializer {
        val count = length ?: defaultColumns
        val rule = char.toString().repeat(maxOf(1, count))
        writeTextLine(rule)
        return this
    }

    /** Balanced two-column row with left and right styles */
    fun writeTwoColumnRow(
        left: String,
        right: String,
        leftStyle: TextStyle = TextStyle.DEFAULT,
        rightStyle: TextStyle = TextStyle.DEFAULT,
        totalColumns: Int = defaultColumns
    ): PacketSerializer {
        val spacesNeeded = maxOf(1, totalColumns - left.length - right.length)
        writeText(left, leftStyle)
        writeText(" ".repeat(spacesNeeded), TextStyle.DEFAULT)
        writeText(right, rightStyle)
        buffer.write(0x0A)
        return this
    }

    /**
     * GS v 0 - Monochrome 1-bit raster bit image with Little-Endian headers.
     * Header format: GS v 0 m xL xH yL yH
     * where xL + (xH * 256) = width in bytes ((widthDots + 7) / 8)
     * and   yL + (yH * 256) = height in dots
     */
    fun writeRasterImage(
        widthDots: Int,
        heightDots: Int,
        monoBytes: ByteArray,
        mode: RasterMode = RasterMode.NORMAL
    ): PacketSerializer {
        val widthBytes = (widthDots + 7) / 8
        require(widthBytes > 0 && heightDots > 0) { "Image dimensions must be positive" }
        require(monoBytes.size >= widthBytes * heightDots) {
            "Mono byte buffer too small: expected ${widthBytes * heightDots}, got ${monoBytes.size}"
        }

        val xL = (widthBytes and 0xFF).toByte()
        val xH = ((widthBytes shr 8) and 0xFF).toByte()
        val yL = (heightDots and 0xFF).toByte()
        val yH = ((heightDots shr 8) and 0xFF).toByte()

        buffer.write(byteArrayOf(0x1D, 0x76, 0x30, mode.byteValue, xL, xH, yL, yH))
        buffer.write(monoBytes, 0, widthBytes * heightDots)
        return this
    }

    /**
     * GS k - 1D Barcode with height (GS h), width (GS w), and HRI position (GS H)
     */
    fun writeBarcode(
        data: String,
        type: BarcodeType = BarcodeType.CODE128,
        heightDots: Int = 64,
        moduleWidth: Int = 2,
        hriPosition: HriPosition = HriPosition.BELOW
    ): PacketSerializer {
        // Set height: GS h n
        buffer.write(byteArrayOf(0x1D, 0x68, heightDots.coerceIn(1, 255).toByte()))
        // Set width: GS w n
        buffer.write(byteArrayOf(0x1D, 0x77, moduleWidth.coerceIn(1, 6).toByte()))
        // Set HRI position: GS H n
        buffer.write(byteArrayOf(0x1D, 0x48, hriPosition.byteValue))

        // Barcode payload (Function B)
        val dataBytes = encodeIso88591(data)
        val len = dataBytes.size.coerceIn(0, 255).toByte()
        buffer.write(byteArrayOf(0x1D, 0x6B, type.code.toByte(), len))
        buffer.write(dataBytes)
        return this
    }

    /**
     * GS ( k - 2D QR Code Model 2 compound sequence
     */
    fun writeQrCode(
        data: String,
        moduleSize: Int = 4,
        ecc: QrErrorCorrection = QrErrorCorrection.LEVEL_M
    ): PacketSerializer {
        // 1. Select Model: Model 2
        buffer.write(byteArrayOf(0x1D, 0x28, 0x6B, 0x04, 0x00, 0x31, 0x41, 0x32, 0x00))

        // 2. Set Module Size: 1..16 dots
        buffer.write(byteArrayOf(0x1D, 0x28, 0x6B, 0x03, 0x00, 0x31, 0x43, moduleSize.coerceIn(1, 16).toByte()))

        // 3. Set Error Correction Level
        buffer.write(byteArrayOf(0x1D, 0x28, 0x6B, 0x03, 0x00, 0x31, 0x45, ecc.code.toByte()))

        // 4. Store Data in Memory: GS ( k pL pH 49 80 48 <data>
        val dataBytes = data.encodeToByteArray()
        val storeLen = dataBytes.size + 3
        val pL = (storeLen and 0xFF).toByte()
        val pH = ((storeLen shr 8) and 0xFF).toByte()
        buffer.write(byteArrayOf(0x1D, 0x28, 0x6B, pL, pH, 0x31, 0x50, 0x30))
        buffer.write(dataBytes)

        // 5. Print Symbol: GS ( k 3 0 49 81 48
        buffer.write(byteArrayOf(0x1D, 0x28, 0x6B, 0x03, 0x00, 0x31, 0x51, 0x30))
        return this
    }

    /**
     * ESC p m t1 t2 - Cash drawer solenoid pulse
     */
    fun writeCashDrawer(
        pin: DrawerPin = DrawerPin.PIN_2,
        pulseOnMs: Int = 100,
        pulseOffMs: Int = 500
    ): PacketSerializer {
        val t1 = (pulseOnMs / 2).coerceIn(1, 255).toByte()
        val t2 = (pulseOffMs / 2).coerceIn(1, 255).toByte()
        buffer.write(byteArrayOf(0x1B, 0x70, pin.code.toByte(), t1, t2))
        return this
    }

    /**
     * GS V - Cut paper roll
     */
    fun writeCut(
        partial: Boolean = false,
        feedBeforeCutDots: Int = 24
    ): PacketSerializer {
        if (feedBeforeCutDots > 0) {
            // Function B: GS V m n (m = 65 for full, 66 for partial; n = feed dots)
            val m = if (partial) 66.toByte() else 65.toByte()
            buffer.write(byteArrayOf(0x1D, 0x56, m, feedBeforeCutDots.coerceIn(0, 255).toByte()))
        } else {
            // Function A: GS V m (m = 0 for full, 1 for partial)
            val m = if (partial) 1.toByte() else 0.toByte()
            buffer.write(byteArrayOf(0x1D, 0x56, m))
        }
        return this
    }

    /**
     * Helper to convert 32-bit ARGB pixels into packed 1-bit monochrome bytes.
     */
    companion object {
        private fun encodeIso88591(text: String): ByteArray =
            ByteArray(text.length) { index ->
                val char = text[index]
                if (char.code <= 0xFF) char.code.toByte() else 0x3F
            }

        fun packArgbToMono(
            pixels: IntArray,
            width: Int,
            height: Int,
            threshold: Int = 128
        ): ByteArray {
            val widthBytes = (width + 7) / 8
            val monoBytes = ByteArray(widthBytes * height)

            for (y in 0 until height) {
                var byteIdx = y * widthBytes
                var currentByte = 0
                var bitCount = 0

                for (x in 0 until width) {
                    val pixel = pixels[y * width + x]
                    val a = (pixel shr 24) and 0xFF
                    val r = (pixel shr 16) and 0xFF
                    val g = (pixel shr 8) and 0xFF
                    val b = pixel and 0xFF
                    // Luminance calculation: standard BT.601
                    val lum = (0.299 * r + 0.587 * g + 0.114 * b).toInt()
                    val isBlack = a > 128 && lum < threshold

                    if (isBlack) {
                        currentByte = currentByte or (1 shl (7 - bitCount))
                    }
                    bitCount++

                    if (bitCount == 8) {
                        monoBytes[byteIdx++] = currentByte.toByte()
                        currentByte = 0
                        bitCount = 0
                    }
                }

                if (bitCount > 0) {
                    monoBytes[byteIdx] = currentByte.toByte()
                }
            }

            return monoBytes
        }
    }
}

private class GrowableByteBuffer(initialCapacity: Int) {
    private var bytes = ByteArray(initialCapacity)
    private var size = 0

    fun reset() {
        size = 0
    }

    fun write(value: Int) {
        ensureCapacity(1)
        bytes[size++] = value.toByte()
    }

    fun write(values: ByteArray) {
        write(values, 0, values.size)
    }

    fun write(values: ByteArray, offset: Int, length: Int) {
        ensureCapacity(length)
        values.copyInto(bytes, size, offset, offset + length)
        size += length
    }

    fun toByteArray(): ByteArray = bytes.copyOf(size)

    private fun ensureCapacity(additional: Int) {
        val required = size + additional
        if (required <= bytes.size) return
        var capacity = bytes.size.coerceAtLeast(1)
        while (capacity < required) capacity *= 2
        bytes = bytes.copyOf(capacity)
    }
}
