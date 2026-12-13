package com.virtualhub.core.raster

import com.virtualhub.core.ast.RasterImageNode
import com.virtualhub.core.ast.RasterMode

/**
 * Utility for parsing and unpacking monochrome 1-bit raster bit-images (GS v 0).
 */
object RasterBitImage {

    /**
     * Compute expected payload length in bytes given Little-Endian headers.
     * W_bytes = xL + (xH * 256)
     * H_dots  = yL + (yH * 256)
     * Total = W_bytes * H_dots
     */
    fun computePayloadLength(xL: Int, xH: Int, yL: Int, yH: Int): Int {
        val widthBytes = (xL and 0xFF) or ((xH and 0xFF) shl 8)
        val heightDots = (yL and 0xFF) or ((yH and 0xFF) shl 8)
        return widthBytes * heightDots
    }

    /**
     * Checks if a pixel at (x, y) is black in a packed 1-bit raster bitmap.
     * Stride is [widthBytes] bytes per horizontal row.
     * Bit 7 (MSB) is the leftmost pixel of each byte.
     */
    fun isPixelBlack(monoBytes: ByteArray, widthBytes: Int, x: Int, y: Int): Boolean {
        val byteCol = x shr 3
        val bitOffset = 7 - (x and 0x07)
        val byteIndex = y * widthBytes + byteCol
        if (byteIndex < 0 || byteIndex >= monoBytes.size) return false
        val byteVal = monoBytes[byteIndex].toInt()
        return (byteVal and (1 shl bitOffset)) != 0
    }

    /**
     * Unpacks 1-bit monochrome pixels into a 32-bit ARGB integer array.
     */
    fun unpackToArgb(
        monoBytes: ByteArray,
        widthDots: Int,
        heightDots: Int,
        blackColor: Int = -0x1000000, // 0xFF000000 (Opaque Black)
        whiteColor: Int = 0x00000000  // Transparent / Paper White
    ): IntArray {
        val widthBytes = (widthDots + 7) shr 3
        val pixels = IntArray(widthDots * heightDots)

        for (y in 0 until heightDots) {
            val rowOffset = y * widthBytes
            val pixelRowOffset = y * widthDots
            for (x in 0 until widthDots) {
                val byteIndex = rowOffset + (x shr 3)
                if (byteIndex < monoBytes.size) {
                    val b = monoBytes[byteIndex].toInt()
                    val bit = (b shr (7 - (x and 0x07))) and 0x01
                    pixels[pixelRowOffset + x] = if (bit == 1) blackColor else whiteColor
                } else {
                    pixels[pixelRowOffset + x] = whiteColor
                }
            }
        }
        return pixels
    }
}
