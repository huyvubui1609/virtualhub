package com.virtualhub.sample.pos.data

import java.text.NumberFormat
import java.util.Locale

/**
 * Menu product item in the Coffee Shop POS catalog.
 */
data class ProductItem(
    val id: String,
    val name: String,
    val priceVnd: Long,
    val category: String,
    val description: String = ""
) {
    val formattedPrice: String
        get() = formatVnd(priceVnd)
}

/**
 * An item in the customer's active shopping cart.
 */
data class CartItem(
    val product: ProductItem,
    val quantity: Int
) {
    init {
        require(quantity > 0) { "Cart item quantity must be positive, got $quantity" }
    }

    val itemTotalVnd: Long
        get() = product.priceVnd * quantity

    val formattedItemTotal: String
        get() = formatVnd(itemTotalVnd)
}

/**
 * Immutable shopping cart snapshot with automated subtotal, VAT (8%), and grand total calculations.
 */
data class CartState(
    val items: List<CartItem> = emptyList()
) {
    val itemCount: Int
        get() = items.sumOf { it.quantity }

    val isEmpty: Boolean
        get() = items.isEmpty()

    /** Subtotal before tax */
    val subtotalVnd: Long
        get() = items.sumOf { it.itemTotalVnd }

    /** Value-Added Tax (VAT) rate 8% */
    val vatVnd: Long
        get() = (subtotalVnd * 8L) / 100L

    /** Total amount to be collected */
    val totalVnd: Long
        get() = subtotalVnd + vatVnd

    val formattedSubtotal: String
        get() = formatVnd(subtotalVnd)

    val formattedVat: String
        get() = formatVnd(vatVnd)

    val formattedTotal: String
        get() = formatVnd(totalVnd)
}

/**
 * Currency formatter for Vietnamese Dong (VND).
 */
fun formatVnd(amount: Long): String {
    val formatter = NumberFormat.getCurrencyInstance(Locale("vi", "VN"))
    return formatter.format(amount).replace("₫", "đ").trim()
}

/**
 * Standard default menu catalog for Coffee Shop / Retail POS showcase.
 */
object SampleCatalog {
    val products = listOf(
        ProductItem(
            id = "CF-01",
            name = "Cà phê đen đá",
            priceVnd = 25_000L,
            category = "Cà phê",
            description = "Robusta đậm đà rang mộc, thơm nồng truyền thống"
        ),
        ProductItem(
            id = "CF-02",
            name = "Cà phê sữa đá",
            priceVnd = 29_000L,
            category = "Cà phê",
            description = "Cà phê phối sữa đặc ngọt béo thơm lừng"
        ),
        ProductItem(
            id = "CF-03",
            name = "Bạc xỉu",
            priceVnd = 32_000L,
            category = "Cà phê",
            description = "Nhiều sữa ít cà phê, béo ngậy ngọt dịu"
        ),
        ProductItem(
            id = "TEA-01",
            name = "Trà đào cam sả",
            priceVnd = 38_000L,
            category = "Trà trái cây",
            description = "Trà lài ướp hương sả, cam vàng mọng nước và đào giòn"
        ),
        ProductItem(
            id = "TEA-02",
            name = "Trà sen vàng",
            priceVnd = 35_000L,
            category = "Trà trái cây",
            description = "Trà ô long thanh mát kết hợp hạt sen ninh mềm và củ năng"
        ),
        ProductItem(
            id = "BAKE-01",
            name = "Bánh sừng bò Croissant",
            priceVnd = 35_000L,
            category = "Bánh ngọt",
            description = "Bánh sừng bò bơ Pháp giòn rụm nhiều lớp thơm phức"
        ),
        ProductItem(
            id = "BAKE-02",
            name = "Bánh Mousse Socola",
            priceVnd = 40_000L,
            category = "Bánh ngọt",
            description = "Socola đen 70% mềm mịn, đắng nhẹ ngọt thanh"
        )
    )
}
