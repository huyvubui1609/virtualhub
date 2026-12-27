package com.virtualhub.sdk

import com.virtualhub.sdk.discovery.DiscoveredPrinter
import com.virtualhub.sdk.discovery.parsePrinterAttributes
import kotlin.test.Test
import kotlin.test.assertEquals

class PrinterDiscoveryTest {
    @Test
    fun parses58MmAndDpi() {
        val result = parsePrinterAttributes(mapOf("paper_width" to "58", "dpi" to "300"))
        assertEquals(58, result.first)
        assertEquals(300, result.second)
    }

    @Test
    fun parses80MmAndCustomAttributes() {
        val result = parsePrinterAttributes(
            mapOf("width" to "80", "dpi" to "203", "model" to "VH-1")
        )
        assertEquals(80, result.first)
        assertEquals(203, result.second)
    }

    @Test
    fun fallsBackToDefaults() {
        val result = parsePrinterAttributes(mapOf("paper_width" to "wide", "dpi" to ""))
        assertEquals(80, result.first)
        assertEquals(203, result.second)
    }

    @Test
    fun discoveredPrinterEqualityAndDefaults() {
        val first = DiscoveredPrinter("Printer", "192.168.1.10", 9100)
        val second = DiscoveredPrinter(
            serviceName = "Printer",
            host = "192.168.1.10",
            port = 9100,
            paperWidthMm = 80,
            dpi = 203,
            attributes = emptyMap()
        )

        assertEquals(second, first)
        assertEquals(80, first.paperWidthMm)
        assertEquals(203, first.dpi)
        assertEquals(emptyMap(), first.attributes)
    }
}
