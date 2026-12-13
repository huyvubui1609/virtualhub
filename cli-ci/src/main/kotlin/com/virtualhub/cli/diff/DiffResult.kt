package com.virtualhub.cli.diff

import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO

/**
 * Result data holder for structural similarity (SSIM) visual comparison.
 */
data class DiffResult(
    val score: Double,
    val passed: Boolean,
    val threshold: Double,
    val diffPixelCount: Int,
    val totalPixels: Int,
    val actualWidth: Int,
    val actualHeight: Int,
    val goldenWidth: Int,
    val goldenHeight: Int,
    val diffImage: BufferedImage
) {
    /**
     * Percentage of pixels that diverged beyond tolerance.
     */
    val diffRatio: Double
        get() = if (totalPixels > 0) diffPixelCount.toDouble() / totalPixels else 0.0

    /**
     * Saves the visual diff highlight image to disk.
     */
    fun saveDiffImage(file: File) {
        file.parentFile?.mkdirs()
        ImageIO.write(diffImage, "PNG", file)
    }

    override fun toString(): String {
        val status = if (passed) "PASSED" else "FAILED"
        val scoreFmt = String.format("%.4f", score)
        val threshFmt = String.format("%.4f", threshold)
        val diffRatioFmt = String.format("%.2f%%", diffRatio * 100.0)
        return "[$status] SSIM: $scoreFmt (threshold: $threshFmt) | Diff Pixels: $diffPixelCount/$totalPixels ($diffRatioFmt) | Dimensions: Actual(${actualWidth}x$actualHeight) vs Golden(${goldenWidth}x$goldenHeight)"
    }
}
