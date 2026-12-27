package com.virtualhub.sdk.discovery

import kotlinx.coroutines.flow.Flow

/**
 * Metadata of a thermal printer discovered over local network via mDNS Zeroconf.
 */
data class DiscoveredPrinter(
    val serviceName: String,
    val host: String,
    val port: Int,
    val paperWidthMm: Int = 80,
    val dpi: Int = 203,
    val attributes: Map<String, String> = emptyMap()
)

interface PrinterDiscovery {
    fun discoverPrinters(serviceType: String = "_escpos._tcp"): Flow<DiscoveredPrinter>
}

fun parsePrinterAttributes(attrs: Map<String, String>): Pair<Int, Int> {
    val paperWidthMm = attrs["paper_width"]?.toIntOrNull()
        ?: attrs["width"]?.toIntOrNull()
        ?: 80
    val dpi = attrs["dpi"]?.toIntOrNull() ?: 203
    return Pair(paperWidthMm, dpi)
}
