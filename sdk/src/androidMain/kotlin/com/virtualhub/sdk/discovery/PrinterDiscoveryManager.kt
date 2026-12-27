package com.virtualhub.sdk.discovery

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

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

/**
 * Android Zeroconf mDNS discovery manager using native [NsdManager].
 * Discovers and resolves `_escpos._tcp` services on the local Wi-Fi / LAN network.
 */
class PrinterDiscoveryManager(
    private val nsdManager: NsdManager
) {
    constructor(context: Context) : this(
        context.getSystemService(Context.NSD_SERVICE) as NsdManager
    )

    /**
     * Initiates asynchronous mDNS discovery for POS printer services.
     */
    fun discoverPrinters(serviceType: String = "_escpos._tcp"): Flow<DiscoveredPrinter> = callbackFlow {
        val discoveryListener = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(regType: String) {}

            override fun onServiceFound(serviceInfo: NsdServiceInfo) {
                if (serviceInfo.serviceType.contains("escpos", ignoreCase = true)) {
                    val resolveListener = object : NsdManager.ResolveListener {
                        override fun onResolveFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {}

                        @Suppress("DEPRECATION")
                        override fun onServiceResolved(resolved: NsdServiceInfo) {
                            val hostAddress = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                                resolved.hostAddresses.firstOrNull()?.hostAddress ?: resolved.host?.hostAddress ?: return
                            } else {
                                resolved.host?.hostAddress ?: return
                            }
                            val port = resolved.port

                            val attrs = mutableMapOf<String, String>()
                            for ((k, v) in resolved.attributes) {
                                attrs[k] = v?.let { String(it, Charsets.UTF_8) } ?: ""
                            }

                            val widthMm = attrs["paper_width"]?.toIntOrNull()
                                ?: attrs["width"]?.toIntOrNull()
                                ?: 80

                            val dpi = attrs["dpi"]?.toIntOrNull() ?: 203

                            val discovered = DiscoveredPrinter(
                                serviceName = resolved.serviceName,
                                host = hostAddress,
                                port = port,
                                paperWidthMm = widthMm,
                                dpi = dpi,
                                attributes = attrs
                            )
                            trySend(discovered)
                        }
                    }

                    try {
                        @Suppress("DEPRECATION")
                        nsdManager.resolveService(serviceInfo, resolveListener)
                    } catch (_: Exception) {}
                }
            }

            override fun onServiceLost(serviceInfo: NsdServiceInfo) {}

            override fun onDiscoveryStopped(serviceType: String) {
                channel.close()
            }

            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
                nsdManager.stopServiceDiscovery(this)
                channel.close(IllegalStateException("mDNS discovery failed to start: error $errorCode"))
            }

            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {
                channel.close()
            }
        }

        try {
            nsdManager.discoverServices(serviceType, NsdManager.PROTOCOL_DNS_SD, discoveryListener)
        } catch (e: Exception) {
            close(e)
        }

        awaitClose {
            try {
                nsdManager.stopServiceDiscovery(discoveryListener)
            } catch (_: Exception) {}
        }
    }
}
