package com.virtualhub.sdk.protocol

import com.virtualhub.core.ast.*
import com.virtualhub.sdk.api.*

/**
 * Image container for passing raw ARGB pixel buffers in unit tests or non-Android environments.
 */
data class RawArgbImage(
    val width: Int,
    val height: Int,
    val pixels: IntArray
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is RawArgbImage) return false
        if (width != other.width) return false
        if (height != other.height) return false
        return pixels.contentEquals(other.pixels)
    }

    override fun hashCode(): Int {
        var result = width
        result = 31 * result + height
        result = 31 * result + pixels.contentHashCode()
        return result
    }
}

/**
 * Concrete implementation of the [ReceiptBuilder] fluent DSL.
 */
class ReceiptBuilderImpl(
    defaultColumns: Int = 48
) : ReceiptBuilder {

    private val serializer = PacketSerializer(defaultColumns)

    fun toByteArray(): ByteArray = serializer.toByteArray()

    override fun initialize(): ReceiptBuilder {
        serializer.writeInitialize()
        return this
    }

    override fun align(alignment: Alignment): ReceiptBuilder {
        serializer.writeAlignment(alignment)
        return this
    }

    override fun text(text: String, style: TextStyle): ReceiptBuilder {
        serializer.writeText(text, style)
        return this
    }

    override fun textLine(line: String, style: TextStyle): ReceiptBuilder {
        serializer.writeTextLine(line, style)
        return this
    }

    override fun feed(lines: Int): ReceiptBuilder {
        serializer.writeFeed(lines)
        return this
    }

    override fun feedDots(dots: Int): ReceiptBuilder {
        serializer.writeFeedDots(dots)
        return this
    }

    override fun lineSpacing(dots: Int?): ReceiptBuilder {
        serializer.writeLineSpacing(dots)
        return this
    }

    override fun horizontalRule(char: Char, length: Int?): ReceiptBuilder {
        serializer.writeHorizontalRule(char, length)
        return this
    }

    override fun twoColumnRow(
        left: String,
        right: String,
        leftStyle: TextStyle,
        rightStyle: TextStyle
    ): ReceiptBuilder {
        serializer.writeTwoColumnRow(left, right, leftStyle, rightStyle)
        return this
    }

    override fun image(
        bitmap: Any,
        threshold: Int,
        mode: RasterMode
    ): ReceiptBuilder {
        when (bitmap) {
            is RawArgbImage -> {
                val mono = PacketSerializer.packArgbToMono(bitmap.pixels, bitmap.width, bitmap.height, threshold)
                serializer.writeRasterImage(bitmap.width, bitmap.height, mono, mode)
            }
            else -> {
                // Try Android android.graphics.Bitmap dynamically via reflection to avoid crashing in pure JVM tests
                val clazz = bitmap.javaClass
                if (clazz.name == "android.graphics.Bitmap") {
                    try {
                        val getWidth = clazz.getMethod("getWidth")
                        val getHeight = clazz.getMethod("getHeight")
                        val w = getWidth.invoke(bitmap) as Int
                        val h = getHeight.invoke(bitmap) as Int
                        val pixels = IntArray(w * h)
                        val getPixels = clazz.getMethod(
                            "getPixels",
                            IntArray::class.java,
                            Int::class.javaPrimitiveType,
                            Int::class.javaPrimitiveType,
                            Int::class.javaPrimitiveType,
                            Int::class.javaPrimitiveType,
                            Int::class.javaPrimitiveType,
                            Int::class.javaPrimitiveType
                        )
                        getPixels.invoke(bitmap, pixels, 0, w, 0, 0, w, h)
                        val mono = PacketSerializer.packArgbToMono(pixels, w, h, threshold)
                        serializer.writeRasterImage(w, h, mono, mode)
                    } catch (e: Exception) {
                        throw IllegalArgumentException("Failed to extract pixels from Android Bitmap", e)
                    }
                } else {
                    throw IllegalArgumentException(
                        "Unsupported bitmap type: ${bitmap.javaClass.name}. Expected android.graphics.Bitmap or RawArgbImage."
                    )
                }
            }
        }
        return this
    }

    override fun barcode(
        data: String,
        type: BarcodeType,
        heightDots: Int,
        moduleWidth: Int,
        hriPosition: HriPosition
    ): ReceiptBuilder {
        serializer.writeBarcode(data, type, heightDots, moduleWidth, hriPosition)
        return this
    }

    override fun qrCode(
        data: String,
        moduleSize: Int,
        ecc: QrErrorCorrection
    ): ReceiptBuilder {
        serializer.writeQrCode(data, moduleSize, ecc)
        return this
    }

    override fun openCashDrawer(
        pin: DrawerPin,
        pulseOnMs: Int,
        pulseOffMs: Int
    ): ReceiptBuilder {
        serializer.writeCashDrawer(pin, pulseOnMs, pulseOffMs)
        return this
    }

    override fun cut(
        partial: Boolean,
        feedBeforeCutDots: Int
    ): ReceiptBuilder {
        serializer.writeCut(partial, feedBeforeCutDots)
        return this
    }
}
