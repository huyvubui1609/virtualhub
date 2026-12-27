package com.virtualhub.sdk.api

import com.virtualhub.core.ast.*

/**
 * Fluent builder DSL for composing POS thermal receipts.
 */
interface ReceiptBuilder {
    /** Builds the complete ESC/POS byte stream. */
    fun build(): ByteArray

    /** Initializes printer hardware, resets buffers and attributes (`ESC @`). */
    fun initialize(): ReceiptBuilder

    /** Sets line alignment: LEFT, CENTER, or RIGHT (`ESC a n`). */
    fun align(alignment: Alignment): ReceiptBuilder

    /** Appends formatted inline text styled with [TextStyle]. */
    fun text(text: String, style: TextStyle = TextStyle.DEFAULT): ReceiptBuilder

    /** Appends formatted line of text followed by a Line Feed (`LF`). */
    fun textLine(line: String = "", style: TextStyle = TextStyle.DEFAULT): ReceiptBuilder

    /** Feeds [lines] paper lines (`ESC d n`). */
    fun feed(lines: Int = 1): ReceiptBuilder

    /** Feeds [dots] vertical dots (`ESC J n`). */
    fun feedDots(dots: Int): ReceiptBuilder

    /** Sets custom line pitch in dots (`ESC 3 n`), or resets to default if null (`ESC 2`). */
    fun lineSpacing(dots: Int? = null): ReceiptBuilder

    /** Prints a horizontal separator rule of repeated [char] up to [length] characters. */
    fun horizontalRule(char: Char = '-', length: Int? = null): ReceiptBuilder

    /** Prints a balanced two-column line (e.g. "Item Name" left-aligned, "Price" right-aligned). */
    fun twoColumnRow(
        left: String,
        right: String,
        leftStyle: TextStyle = TextStyle.DEFAULT,
        rightStyle: TextStyle = TextStyle.DEFAULT
    ): ReceiptBuilder

    /**
     * Prints a 1-bit monochrome raster image using `GS v 0`.
     * @param bitmap Android [android.graphics.Bitmap], `IntArray` of ARGB pixels, or `ByteArray` raw 1-bit dots.
     * @param threshold Luminance cut-off (0..255) for black pixel conversion.
     * @param mode Scale multiplier: [RasterMode.NORMAL], [RasterMode.DOUBLE_WIDTH], etc.
     */
    fun image(
        bitmap: Any,
        threshold: Int = 128,
        mode: RasterMode = RasterMode.NORMAL
    ): ReceiptBuilder

    /**
     * Prints a 1D barcode using standard `GS k`.
     */
    fun barcode(
        data: String,
        type: BarcodeType = BarcodeType.CODE128,
        heightDots: Int = 64,
        moduleWidth: Int = 2,
        hriPosition: HriPosition = HriPosition.BELOW
    ): ReceiptBuilder

    /**
     * Prints a 2D QR Code Model 2 using compound `GS ( k` commands.
     */
    fun qrCode(
        data: String,
        moduleSize: Int = 4,
        ecc: QrErrorCorrection = QrErrorCorrection.LEVEL_M
    ): ReceiptBuilder

    /**
     * Sends cash drawer solenoid pulse (`ESC p`).
     */
    fun openCashDrawer(
        pin: DrawerPin = DrawerPin.PIN_2,
        pulseOnMs: Int = 100,
        pulseOffMs: Int = 500
    ): ReceiptBuilder

    /**
     * Cuts the paper roll (`GS V`).
     */
    fun cut(
        partial: Boolean = false,
        feedBeforeCutDots: Int = 24
    ): ReceiptBuilder
}
