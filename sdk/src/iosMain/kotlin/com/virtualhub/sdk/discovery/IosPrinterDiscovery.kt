@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.virtualhub.sdk.discovery

import kotlinx.cinterop.*
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.channels.awaitClose
import platform.Foundation.*
import platform.Foundation.NSRunLoop
import platform.Foundation.NSRunLoopCommonModes
import platform.darwin.NSObject
import platform.posix.*

class IosPrinterDiscovery : PrinterDiscovery {
    override fun discoverPrinters(serviceType: String): Flow<DiscoveredPrinter> = callbackFlow {
        val resolvedServices = mutableListOf<NSNetService>()
        val browserDelegate = object : NSObject(), NSNetServiceBrowserDelegateProtocol {
            override fun netServiceBrowser(
                browser: NSNetServiceBrowser,
                didFindService: NSNetService,
                moreComing: Boolean
            ) {
                val serviceDelegate = NetServiceDelegate(this@callbackFlow)
                resolvedServices.add(didFindService)
                didFindService.delegate = serviceDelegate
                didFindService.resolveWithTimeout(5.0)
            }

            override fun netServiceBrowserDidStopSearch(browser: NSNetServiceBrowser) {}

            override fun netServiceBrowser(
                browser: NSNetServiceBrowser,
                didNotSearch: Map<Any?, *>
            ) {
                close(IllegalStateException("Bonjour discovery failed"))
            }
        }

        val browser = NSNetServiceBrowser()
        browser.delegate = browserDelegate
        browser.scheduleInRunLoop(NSRunLoop.mainRunLoop, NSRunLoopCommonModes)
        browser.searchForServicesOfType(serviceType, inDomain = "local.")

        awaitClose {
            browser.stop()
            resolvedServices.forEach { service ->
                service.stop()
                service.delegate = null
            }
            browser.removeFromRunLoop(NSRunLoop.mainRunLoop, NSRunLoopCommonModes)
            browser.delegate = null
        }
    }
}

private class NetServiceDelegate(
    private val producer: kotlinx.coroutines.channels.SendChannel<DiscoveredPrinter>
) : NSObject(), NSNetServiceDelegateProtocol {
    override fun netServiceDidResolveAddress(sender: NSNetService) {
        val host = resolveHost(sender) ?: sender.hostName ?: return
        val txtRecords = readTxtRecords(sender)
        val (paperWidthMm, dpi) = parsePrinterAttributes(txtRecords)

        producer.trySend(
            DiscoveredPrinter(
                serviceName = sender.name,
                host = host,
                port = sender.port.toInt(),
                paperWidthMm = paperWidthMm,
                dpi = dpi,
                attributes = txtRecords
            )
        )
    }

    override fun netService(sender: NSNetService, didNotResolve: Map<Any?, *>) {}

    override fun netServiceDidStop(sender: NSNetService) {}
}

private fun resolveHost(service: NSNetService): String? {
    val addresses = service.addresses ?: return service.hostName?.removeSuffix(".")
    var ipv4: String? = null
    var ipv6: String? = null

    for (rawAddress in addresses) {
        val data = rawAddress as? NSData ?: continue
        val formatted = memScoped {
            val address = data.bytes?.reinterpret<sockaddr>() ?: return@memScoped null
            val buffer = allocArray<ByteVar>(NI_MAXHOST)
            val result = getnameinfo(
                address,
                data.length.toUInt(),
                buffer,
                NI_MAXHOST.toUInt(),
                null,
                0.toUInt(),
                NI_NUMERICHOST
            )
            if (result == 0) buffer.toKString() else null
        } ?: continue

        if (formatted.contains(':')) {
            if (ipv6 == null) ipv6 = formatted
        } else {
            if (ipv4 == null) ipv4 = formatted
        }
    }

    return ipv4 ?: ipv6 ?: service.hostName?.removeSuffix(".")
}

private fun readTxtRecords(service: NSNetService): Map<String, String> {
    val txtData = service.TXTRecordData() ?: return emptyMap()
    val dictionary = NSNetService.dictionaryFromTXTRecordData(txtData)
    val result = mutableMapOf<String, String>()

    val entries = dictionary.entries
    for ((key, value) in entries) {
        val keyString = (key as? String)
            ?: (key as? NSString)?.toString()
            ?: continue
        val data = value as? NSData ?: continue
        val valueBytes = data.bytes?.reinterpret<ByteVar>()
        val valueString = if (valueBytes == null) {
            ""
        } else {
            val length = data.length.toInt()
            valueBytes.readBytes(length).decodeToString()
        }
        result[keyString] = valueString
    }
    return result
}
