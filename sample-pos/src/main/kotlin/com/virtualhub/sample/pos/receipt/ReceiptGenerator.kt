package com.virtualhub.sample.pos.receipt

import com.virtualhub.core.ast.Alignment
import com.virtualhub.core.ast.DrawerPin
import com.virtualhub.core.ast.QrErrorCorrection
import com.virtualhub.core.ast.TextSize
import com.virtualhub.core.ast.TextStyle
import com.virtualhub.sdk.api.ReceiptBuilder
import com.virtualhub.sample.pos.data.CartState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Generates production-grade ESC/POS thermal receipt bytecode streams
 * using the fluent [ReceiptBuilder] DSL from `:sdk-android`.
 */
object ReceiptGenerator {

    /**
     * Composes a complete Coffee POS sales receipt with item details, tax calculations,
     * VietQR payment code, paper cut, and cash drawer kick-out.
     */
    fun buildCoffeeReceipt(
        builder: ReceiptBuilder,
        cart: CartState,
        orderCode: String = generateOrderCode(),
        cashier: String = "Thu ngân #01",
        is58mm: Boolean = false
    ) {
        val dateFormat = SimpleDateFormat("dd/MM/yyyy HH:mm:ss", Locale.getDefault())
        val currentTime = dateFormat.format(Date())
        val titleSize = if (is58mm) TextSize.DOUBLE_WIDTH else TextSize.DOUBLE
        val totalSize = TextSize.DOUBLE_WIDTH

        builder.apply {
            // 1. Hardware Initialization
            initialize()

            // 2. Receipt Header
            align(Alignment.CENTER)
            textLine("VIRTUALHUB COFFEE ROASTERY", TextStyle(bold = true, size = titleSize))
            textLine("123 Tech Park, Innovation Way - Tel: 0901.234.567")
            textLine("Wifi: VirtualHub_Coffee | Pass: 88888888")
            horizontalRule('-')

            // 3. Order Metadata
            align(Alignment.LEFT)
            textLine("PHIẾU THANH TOÁN (RECEIPT)", TextStyle(bold = true))
            twoColumnRow("Mã đơn:", "#$orderCode")
            twoColumnRow("Thời gian:", currentTime)
            twoColumnRow("Thu ngân:", cashier)
            horizontalRule('-')

            // 4. Item Details (Two-Column Alignment)
            for (item in cart.items) {
                val itemLabel = "${item.product.name} x${item.quantity}"
                val priceLabel = item.formattedItemTotal
                twoColumnRow(left = itemLabel, right = priceLabel)
            }

            // 5. Financial Summary & Totals
            horizontalRule('=')
            twoColumnRow("Tạm tính:", cart.formattedSubtotal)
            twoColumnRow("Thuế VAT (8%):", cart.formattedVat)
            feed(1)
            twoColumnRow(
                left = "TỔNG TIỀN:",
                right = cart.formattedTotal,
                leftStyle = TextStyle(bold = true, size = totalSize),
                rightStyle = TextStyle(bold = true, size = totalSize)
            )
            horizontalRule('=')

            // 6. Dynamic VietQR & Footer
            feed(1)
            align(Alignment.CENTER)
            textLine("Quét mã VietQR để thanh toán:")
            val qrPayload = "https://vietqr.me/pay/970422/VIRTUALHUB/${cart.totalVnd}/ORDER-$orderCode"
            qrCode(
                data = qrPayload,
                moduleSize = if (is58mm) 3 else 4,
                ecc = QrErrorCorrection.LEVEL_M
            )
            feed(1)
            textLine("Cảm ơn quý khách & Hẹn gặp lại!", TextStyle(bold = true))
            textLine("Hotline phản ánh dịch vụ: 1900.6789")

            // 7. Mechanical Hardware Commands
            feed(3)
            cut(partial = true)
            openCashDrawer(pin = DrawerPin.PIN_2, pulseOnMs = 100, pulseOffMs = 500)
        }
    }

    /**
     * Composes a quick hardware diagnostic test receipt.
     */
    fun buildQuickTestReceipt(
        builder: ReceiptBuilder,
        is58mm: Boolean
    ) {
        val widthLabel = if (is58mm) "58mm (384 dots)" else "80mm (576 dots)"
        val titleSize = if (is58mm) TextSize.DOUBLE_WIDTH else TextSize.DOUBLE
        val dateFormat = SimpleDateFormat("dd/MM/yyyy HH:mm:ss", Locale.getDefault())

        builder.apply {
            initialize()
            align(Alignment.CENTER)
            textLine("VIRTUALHUB HARDWARE TEST", TextStyle(bold = true, size = titleSize))
            textLine("Mode: $widthLabel")
            textLine("Time: ${dateFormat.format(Date())}")
            horizontalRule('-')

            align(Alignment.LEFT)
            textLine("Kiểm tra tính năng Driver SDK:")
            textLine(" [x] Font chữ chuẩn & in đậm (Bold)")
            textLine(" [x] Căn lề trái, giữa, phải (Alignment)")
            textLine(" [x] In hai cột cân đối (Two-Column)")
            twoColumnRow("Item Sample A x1", "25.000 đ")
            twoColumnRow("Item Sample B x2", "58.000 đ")
            horizontalRule('-')

            align(Alignment.CENTER)
            textLine("Mã QR Kiểm Tra / Test QR:")
            qrCode("https://github.com/huyvubui1609/virtualhub", moduleSize = if (is58mm) 3 else 4)
            feed(1)
            textLine("Hardware Self-Check OK!")

            feed(3)
            cut(partial = true)
        }
    }

    /**
     * Composes a solitary cash drawer solenoid kick-out command (`ESC p`).
     */
    fun buildSolenoidPulse(builder: ReceiptBuilder, pin: DrawerPin = DrawerPin.PIN_2) {
        builder.apply {
            openCashDrawer(pin = pin, pulseOnMs = 100, pulseOffMs = 400)
        }
    }

    private fun generateOrderCode(): String {
        val rand = (1000..9999).random()
        return "VH-$rand"
    }
}
