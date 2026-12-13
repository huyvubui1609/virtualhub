package com.virtualhub.cli.render

/**
 * Configuration parameters for offscreen headless receipt roll rendering.
 */
data class RenderConfig(
    val widthMm: Int = 80,
    val dpi: Int = 203,
    val marginDots: Int = 16,
    val defaultLineSpacing: Int = 32,
    val paperColorRgb: Int = 0xFFFFFF,
    val burnColorRgb: Int = 0x111111
) {
    /**
     * Total paper roll width in dots at specified DPI.
     * 58mm -> 384 dots @ 203 DPI
     * 80mm -> 576 dots @ 203 DPI
     */
    val widthDots: Int = when (widthMm) {
        58 -> 384
        else -> 576
    }

    val printableWidthDots: Int = (widthDots - (marginDots * 2)).coerceAtLeast(100)

    companion object {
        val ROLL_58MM = RenderConfig(widthMm = 58)
        val ROLL_80MM = RenderConfig(widthMm = 80)

        fun forWidth(widthMm: Int, dpi: Int = 203): RenderConfig {
            return RenderConfig(widthMm = if (widthMm <= 58) 58 else 80, dpi = dpi)
        }
    }
}
