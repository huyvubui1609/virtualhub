package com.virtualhub.cli.diff

import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import kotlin.math.abs
import kotlin.math.max

/**
 * Structural Similarity Index Measure (SSIM) Engine.
 * Evaluates visual degradation, layout shifts, font anomalies, and barcode corruptions
 * using mathematically rigorous sliding-window SSIM comparison.
 */
class SsimEngine(
    private val windowSize: Int = 8,
    private val stride: Int = 4,
    private val pixelTolerance: Double = 25.0,
    private val verbose: Boolean = false
) {
    // Dynamic range L = 255 for 8-bit grayscale
    private val k1 = 0.01
    private val k2 = 0.03
    private val c1 = (k1 * 255.0) * (k1 * 255.0) // 6.5025
    private val c2 = (k2 * 255.0) * (k2 * 255.0) // 58.5225

    /**
     * Compares an actual image against a golden reference image.
     */
    fun compare(actual: BufferedImage, golden: BufferedImage, threshold: Double = 0.99): DiffResult {
        val startTime = System.currentTimeMillis()

        val actualW = actual.width
        val actualH = actual.height
        val goldenW = golden.width
        val goldenH = golden.height

        val maxW = max(actualW, goldenW)
        val maxH = max(actualH, goldenH)

        if (verbose) {
            println("[VirtualHub-Diagnostic] SSIM Compare: Actual(${actualW}x${actualH}) vs Golden(${goldenW}x${goldenH}) | MaxCanvas: ${maxW}x$maxH")
        }

        // 1. Convert to grayscale luminance matrix (255.0 = paper white default for padding)
        val actualGray = Array(maxH) { DoubleArray(maxW) { 255.0 } }
        val goldenGray = Array(maxH) { DoubleArray(maxW) { 255.0 } }

        for (y in 0 until actualH) {
            for (x in 0 until actualW) {
                actualGray[y][x] = rgbToLuminance(actual.getRGB(x, y))
            }
        }

        for (y in 0 until goldenH) {
            for (x in 0 until goldenW) {
                goldenGray[y][x] = rgbToLuminance(golden.getRGB(x, y))
            }
        }

        // 2. Generate Visual Diff Highlight Image & count diverged pixels
        val diffImage = BufferedImage(maxW, maxH, BufferedImage.TYPE_INT_RGB)
        var diffPixelCount = 0
        val totalPixels = maxW * maxH

        for (y in 0 until maxH) {
            for (x in 0 until maxW) {
                val lumA = actualGray[y][x]
                val lumG = goldenGray[y][x]
                val diff = abs(lumA - lumG)

                if (diff > pixelTolerance) {
                    diffPixelCount++
                    // Highlight difference in bold red
                    diffImage.setRGB(x, y, 0xFFFF0000.toInt())
                } else {
                    // Faint subdued background of the golden/actual image
                    val base = (lumG * 0.35 + 160.0).toInt().coerceIn(0, 255)
                    val faintRgb = (base shl 16) or (base shl 8) or base
                    diffImage.setRGB(x, y, faintRgb)
                }
            }
        }

        // 3. Sliding Window SSIM Calculation (Content-aware)
        var totalWindowCount = 0
        var totalSsimSum = 0.0
        var contentWindowCount = 0
        var contentSsimSum = 0.0
        var minWindowSsim = 1.0
        var worstWindowX = 0
        var worstWindowY = 0

        val n = (windowSize * windowSize).toDouble()

        var y = 0
        while (y + windowSize <= maxH) {
            var x = 0
            while (x + windowSize <= maxW) {
                var sumX = 0.0
                var sumY = 0.0
                var sumX2 = 0.0
                var sumY2 = 0.0
                var sumXY = 0.0

                for (wy in 0 until windowSize) {
                    val rowA = actualGray[y + wy]
                    val rowG = goldenGray[y + wy]
                    for (wx in 0 until windowSize) {
                        val px = rowA[x + wx]
                        val py = rowG[x + wx]
                        sumX += px
                        sumY += py
                        sumX2 += px * px
                        sumY2 += py * py
                        sumXY += px * py
                    }
                }

                val muX = sumX / n
                val muY = sumY / n
                val varX = max(0.0, (sumX2 / n) - (muX * muX))
                val varY = max(0.0, (sumY2 / n) - (muY * muY))
                val covXY = (sumXY / n) - (muX * muY)

                val num = (2.0 * muX * muY + c1) * (2.0 * covXY + c2)
                val den = (muX * muX + muY * muY + c1) * (varX + varY + c2)
                val winSsim = if (den != 0.0) (num / den).coerceIn(-1.0, 1.0) else 1.0

                totalSsimSum += winSsim
                totalWindowCount++

                // Content window: either window has ink (not pure paper white) or pixels differ
                val isContent = muX < 254.0 || muY < 254.0 || varX > 0.5 || varY > 0.5
                if (isContent) {
                    contentSsimSum += winSsim
                    contentWindowCount++
                }

                if (winSsim < minWindowSsim) {
                    minWindowSsim = winSsim
                    worstWindowX = x
                    worstWindowY = y
                }

                x += stride
            }
            y += stride
        }

        // Dimension mismatch penalty: if dimensions differ, scale score by coverage ratio
        val dimensionRatio = if (maxW > 0 && maxH > 0) {
            val minW = kotlin.math.min(actualW, goldenW)
            val minH = kotlin.math.min(actualH, goldenH)
            (minW.toDouble() * minH.toDouble()) / (maxW.toDouble() * maxH.toDouble())
        } else 1.0

        val rawScore = if (contentWindowCount > 0) {
            contentSsimSum / contentWindowCount
        } else if (totalWindowCount > 0) {
            totalSsimSum / totalWindowCount
        } else 1.0

        val finalScore = (rawScore * dimensionRatio).coerceIn(0.0, 1.0)
        val passed = finalScore >= threshold

        val elapsed = System.currentTimeMillis() - startTime
        if (verbose) {
            println("[VirtualHub-Diagnostic] SSIM Windows Evaluated: Content=$contentWindowCount, Total=$totalWindowCount | Elapsed: ${elapsed}ms")
            println("[VirtualHub-Diagnostic] Overall SSIM: ${String.format("%.4f", finalScore)} | Worst Window SSIM: ${String.format("%.4f", minWindowSsim)} at ($worstWindowX, $worstWindowY)")
            println("[VirtualHub-Diagnostic] Diff Pixels: $diffPixelCount / $totalPixels (${String.format("%.2f%%", (diffPixelCount.toDouble() / totalPixels) * 100.0)})")
        }

        return DiffResult(
            score = finalScore,
            passed = passed,
            threshold = threshold,
            diffPixelCount = diffPixelCount,
            totalPixels = totalPixels,
            actualWidth = actualW,
            actualHeight = actualH,
            goldenWidth = goldenW,
            goldenHeight = goldenH,
            diffImage = diffImage
        )
    }

    /**
     * Compares two image files on disk.
     */
    fun compareFiles(actualFile: File, goldenFile: File, threshold: Double = 0.99): DiffResult {
        require(actualFile.exists()) { "Actual image file does not exist: ${actualFile.absolutePath}" }
        require(goldenFile.exists()) { "Golden image file does not exist: ${goldenFile.absolutePath}" }

        val actual = ImageIO.read(actualFile) ?: throw IllegalArgumentException("Could not read image: ${actualFile.absolutePath}")
        val golden = ImageIO.read(goldenFile) ?: throw IllegalArgumentException("Could not read image: ${goldenFile.absolutePath}")

        return compare(actual, golden, threshold)
    }

    private fun rgbToLuminance(rgb: Int): Double {
        val r = (rgb shr 16) and 0xFF
        val g = (rgb shr 8) and 0xFF
        val b = rgb and 0xFF
        return 0.299 * r + 0.587 * g + 0.114 * b
    }
}
