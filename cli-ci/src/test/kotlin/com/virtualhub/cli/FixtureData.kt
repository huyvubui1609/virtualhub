package com.virtualhub.cli

import com.virtualhub.cli.render.HeadlessRollRenderer
import com.virtualhub.cli.render.RenderConfig
import java.io.ByteArrayOutputStream
import java.io.File

object FixtureData {

    fun sampleReceipt58mm(): ByteArray {
        val out = ByteArrayOutputStream()
        // ESC @ (Reset)
        out.write(byteArrayOf(0x1B, 0x40))
        // ESC a 1 (Center)
        out.write(byteArrayOf(0x1B, 0x61, 0x01))
        // GS ! 0x11 (Double height + Double width)
        out.write(byteArrayOf(0x1D, 0x21, 0x11))
        out.write("VIRTUAL CAFE\n".toByteArray(Charsets.UTF_8))
        // GS ! 0x00 (Normal)
        out.write(byteArrayOf(0x1D, 0x21, 0x00))
        out.write("Order #1042 - Table 04\n".toByteArray(Charsets.UTF_8))
        out.write("2026-12-14 01:30 PM\n".toByteArray(Charsets.UTF_8))
        // ESC a 0 (Left)
        out.write(byteArrayOf(0x1B, 0x61, 0x00))
        out.write("--------------------------------\n".toByteArray(Charsets.UTF_8))
        out.write("Espresso Single           $2.50\n".toByteArray(Charsets.UTF_8))
        out.write("Cappuccino Grande         $4.50\n".toByteArray(Charsets.UTF_8))
        out.write("Croissant Almond          $3.80\n".toByteArray(Charsets.UTF_8))
        out.write("--------------------------------\n".toByteArray(Charsets.UTF_8))
        // ESC a 2 (Right)
        out.write(byteArrayOf(0x1B, 0x61, 0x02))
        // ESC E 1 (Bold)
        out.write(byteArrayOf(0x1B, 0x45, 0x01))
        out.write("TOTAL:  $10.80\n".toByteArray(Charsets.UTF_8))
        // ESC E 0 (Bold off)
        out.write(byteArrayOf(0x1B, 0x45, 0x00))
        // ESC a 1 (Center)
        out.write(byteArrayOf(0x1B, 0x61, 0x01))
        out.write("\nThank you for your visit!\n".toByteArray(Charsets.UTF_8))
        out.write("WiFi: VirtualHub_5G / pos12345\n\n".toByteArray(Charsets.UTF_8))
        // GS V 0 (Cut)
        out.write(byteArrayOf(0x1D, 0x56, 0x00))
        return out.toByteArray()
    }

    fun sampleBarcode80mm(): ByteArray {
        val out = ByteArrayOutputStream()
        // ESC @ (Reset)
        out.write(byteArrayOf(0x1B, 0x40))
        // ESC a 1 (Center)
        out.write(byteArrayOf(0x1B, 0x61, 0x01))
        // GS ! 0x01 (Double height)
        out.write(byteArrayOf(0x1D, 0x21, 0x01))
        out.write("SUPERMARKET EXPRESS\n".toByteArray(Charsets.UTF_8))
        out.write(byteArrayOf(0x1D, 0x21, 0x00))
        out.write("Lane 02 - Cashier: Alex M.\n".toByteArray(Charsets.UTF_8))
        out.write("------------------------------------------------\n".toByteArray(Charsets.UTF_8))
        out.write(byteArrayOf(0x1B, 0x61, 0x00))
        out.write("Organic Whole Milk 1L            x2       $4.20\n".toByteArray(Charsets.UTF_8))
        out.write("Artisan Sourdough Loaf           x1       $3.50\n".toByteArray(Charsets.UTF_8))
        out.write("Dark Roast Coffee Beans 500g     x1      $12.90\n".toByteArray(Charsets.UTF_8))
        out.write("------------------------------------------------\n".toByteArray(Charsets.UTF_8))
        out.write(byteArrayOf(0x1B, 0x61, 0x02))
        out.write(byteArrayOf(0x1B, 0x45, 0x01))
        out.write("TOTAL AMOUNT:  $20.60\n".toByteArray(Charsets.UTF_8))
        out.write(byteArrayOf(0x1B, 0x45, 0x00))
        out.write(byteArrayOf(0x1B, 0x61, 0x01))
        out.write("\nScan barcode below for returns/loyalty:\n\n".toByteArray(Charsets.UTF_8))
        // GS h 64 (Height 64 dots)
        out.write(byteArrayOf(0x1D, 0x68, 64))
        // GS w 2 (Module width 2 dots)
        out.write(byteArrayOf(0x1D, 0x77, 2))
        // GS H 2 (HRI Below)
        out.write(byteArrayOf(0x1D, 0x48, 2))
        // GS k 73 12 (Code128, length 12)
        val codeData = "893850123456"
        out.write(byteArrayOf(0x1D, 0x6B, 73, codeData.length.toByte()))
        out.write(codeData.toByteArray(Charsets.US_ASCII))
        out.write("\n\n".toByteArray(Charsets.US_ASCII))
        // GS V 0 (Cut)
        out.write(byteArrayOf(0x1D, 0x56, 0x00))
        return out.toByteArray()
    }

    fun sampleQrcode80mm(): ByteArray {
        val out = ByteArrayOutputStream()
        // ESC @ (Reset)
        out.write(byteArrayOf(0x1B, 0x40))
        // ESC a 1 (Center)
        out.write(byteArrayOf(0x1B, 0x61, 0x01))
        out.write(byteArrayOf(0x1D, 0x21, 0x11))
        out.write("VIETQR INSTANT PAYMENT\n".toByteArray(Charsets.UTF_8))
        out.write(byteArrayOf(0x1D, 0x21, 0x00))
        out.write("VirtualHub Payment Gateway Demo\n".toByteArray(Charsets.UTF_8))
        out.write("Invoice: INV-2026-99201\n".toByteArray(Charsets.UTF_8))
        out.write("Amount: 250,000 VND\n".toByteArray(Charsets.UTF_8))
        out.write("------------------------------------------------\n".toByteArray(Charsets.UTF_8))
        out.write("Scan QR with banking app to pay:\n\n".toByteArray(Charsets.UTF_8))
        // QR Code Model 2
        out.write(byteArrayOf(0x1D, 0x28, 0x6B, 0x04, 0x00, 0x31, 0x41, 0x32, 0x00))
        // QR Module size = 5
        out.write(byteArrayOf(0x1D, 0x28, 0x6B, 0x03, 0x00, 0x31, 0x43, 0x05))
        // QR Error correction Level M (49)
        out.write(byteArrayOf(0x1D, 0x28, 0x6B, 0x03, 0x00, 0x31, 0x45, 0x31))
        // QR Store data
        val qrPayload = "https://virtualhub.dev/pay?inv=INV-2026-99201&amt=250000"
        val dataBytes = qrPayload.toByteArray(Charsets.UTF_8)
        val pLen = dataBytes.size + 3
        val pL = (pLen and 0xFF).toByte()
        val pH = ((pLen shr 8) and 0xFF).toByte()
        out.write(byteArrayOf(0x1D, 0x28, 0x6B, pL, pH, 0x31, 0x50, 0x30))
        out.write(dataBytes)
        // QR Print symbol
        out.write(byteArrayOf(0x1D, 0x28, 0x6B, 0x03, 0x00, 0x31, 0x51, 0x30))
        out.write("\n\n".toByteArray(Charsets.UTF_8))
        out.write("Status: PENDING CONFIRMATION\n".toByteArray(Charsets.UTF_8))
        out.write("Thank you for choosing VirtualHub!\n\n".toByteArray(Charsets.UTF_8))
        // GS V 0 (Cut)
        out.write(byteArrayOf(0x1D, 0x56, 0x00))
        return out.toByteArray()
    }

    fun ensureFixturesGenerated(fixturesDir: File) {
        fixturesDir.mkdirs()
        val renderer = HeadlessRollRenderer(verbose = false)

        // 1. 58mm Receipt
        val bin58 = File(fixturesDir, "sample_receipt_58mm.bin")
        val png58 = File(fixturesDir, "sample_receipt_58mm_golden.png")
        val bytes58 = sampleReceipt58mm()
        bin58.writeBytes(bytes58)
        if (!png58.exists()) {
            renderer.renderToFile(bytes58, png58, RenderConfig.ROLL_58MM)
        }

        // 2. 80mm Barcode
        val bin80Bar = File(fixturesDir, "sample_barcode_80mm.bin")
        val png80Bar = File(fixturesDir, "sample_barcode_80mm_golden.png")
        val bytes80Bar = sampleBarcode80mm()
        bin80Bar.writeBytes(bytes80Bar)
        if (!png80Bar.exists()) {
            renderer.renderToFile(bytes80Bar, png80Bar, RenderConfig.ROLL_80MM)
        }

        // 3. 80mm QR
        val bin80Qr = File(fixturesDir, "sample_qrcode_80mm.bin")
        val png80Qr = File(fixturesDir, "sample_qrcode_80mm_golden.png")
        val bytes80Qr = sampleQrcode80mm()
        bin80Qr.writeBytes(bytes80Qr)
        if (!png80Qr.exists()) {
            renderer.renderToFile(bytes80Qr, png80Qr, RenderConfig.ROLL_80MM)
        }
    }
}
