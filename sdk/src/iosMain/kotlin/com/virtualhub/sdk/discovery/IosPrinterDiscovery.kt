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
    val addresses = service.addresses ?: return null
    var ipv4: String? = null
    var ipv6: String? = null

    for (rawAddress in addresses) {
        val data = rawAddress as? NSData ?: continue
        val family = memScoped {
            val address = data.bytes?.reinterpret<ByteVar>() ?: return@memScoped null
            address.reinterpret<sockaddr>().pointed.sa_family.toInt()
        } ?: continue

        val formatted = memScoped {
            val bytes = data.bytes?.reinterpret<ByteVar>() ?: return@memScoped null
            val bufferSize = if (family == AF_INET) INET_ADDRSTRLEN else INET6_ADDRSTRLEN
            val buffer = allocArray<ByteVar>(bufferSize)
            val result = when (family) {
                AF_INET -> {
                    val source = bytes.plus(4)
                    inet_ntop(AF_INET, source, buffer, bufferSize.toUInt())
                }
                AF_INET6 -> {
                    val source = bytes.plus(8)
                    inet_ntop(AF_INET6, source, buffer, bufferSize.toUInt())
                }
                else -> null
            }
            if (result != null) buffer.toKString() else null
        }

        if (family == AF_INET && ipv4 == null) ipv4 = formatted
        if (family == AF_INET6 && ipv6 == null) ipv6 = formatted
    }

    return ipv4 ?: ipv6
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
