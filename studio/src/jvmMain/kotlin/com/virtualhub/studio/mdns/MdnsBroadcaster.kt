package com.virtualhub.studio.mdns

import java.net.InetAddress
import java.util.concurrent.atomic.AtomicBoolean
import javax.jmdns.JmDNS
import javax.jmdns.ServiceInfo

/**
 * mDNS Zeroconf Service Broadcaster for POS printer discovery (`_escpos._tcp.local`).
 * Advertises VirtualHub on the local network so mobile/desktop POS clients can auto-discover it without manual IP setup.
 */
class MdnsBroadcaster(
    val servicePort: Int = 9100,
    val serviceType: String = "_escpos._tcp.local.",
    val serviceName: String = "VirtualHub POS-80"
) : AutoCloseable {

    private val isRunning = AtomicBoolean(false)
    private var jmdns: JmDNS? = null
    private var serviceInfo: ServiceInfo? = null

    fun start() {
        if (isRunning.getAndSet(true)) return

        Thread({
            try {
                val localHost = InetAddress.getLocalHost()
                val instance = JmDNS.create(localHost)
                this.jmdns = instance

                val txtRecord = HashMap<String, String>().apply {
                    put("ty", "VirtualHub POS-80")
                    put("paper_width", "80mm")
                    put("dpi", "203")
                }

                val info = ServiceInfo.create(
                    serviceType,
                    serviceName,
                    servicePort,
                    0,
                    0,
                    txtRecord
                )
                this.serviceInfo = info
                instance.registerService(info)
            } catch (ignored: Throwable) {
                // If local loopback lacks multicast route, gracefully continue without crashing
            }
        }, "VirtualHub-mDNS-Broadcaster").apply {
            isDaemon = true
            start()
        }
    }

    override fun close() {
        if (!isRunning.getAndSet(false)) return
        try {
            serviceInfo?.let { jmdns?.unregisterService(it) }
            jmdns?.close()
        } catch (ignored: Throwable) {}
        serviceInfo = null
        jmdns = null
    }
}
