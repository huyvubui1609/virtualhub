package com.virtualhub.studio.mdns

import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface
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
                val hostAddress = selectBestPhysicalAddress()
                val instance = JmDNS.create(hostAddress)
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
                // If local network lacks multicast route, gracefully continue without crashing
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

    companion object {
        /**
         * Selects the best physical LAN IPv4 interface, filtering out loopback, inactive,
         * and virtual interfaces (WSL, Hyper-V, Docker, VMware, VirtualBox).
         */
        fun selectBestPhysicalAddress(): InetAddress {
            val candidates = mutableListOf<Pair<InetAddress, Int>>()

            try {
                val interfaces = NetworkInterface.getNetworkInterfaces()
                if (interfaces != null) {
                    for (iface in interfaces) {
                        if (!iface.isUp || iface.isLoopback || iface.isPointToPoint) continue

                        val name = (iface.name ?: "").lowercase()
                        val displayName = (iface.displayName ?: "").lowercase()

                        // Skip virtual/container/hypervisor adapters
                        val isVirtual = name.contains("veth") ||
                                name.contains("docker") ||
                                name.contains("wsl") ||
                                name.contains("vmnet") ||
                                name.contains("vbox") ||
                                displayName.contains("virtual") ||
                                displayName.contains("hyper-v") ||
                                displayName.contains("wsl") ||
                                displayName.contains("vethernet") ||
                                displayName.contains("vmware") ||
                                displayName.contains("virtualbox")

                        if (isVirtual) continue

                        for (addr in iface.inetAddresses) {
                            if (addr is Inet4Address && !addr.isLoopbackAddress && !addr.isLinkLocalAddress) {
                                val ip = addr.hostAddress ?: continue
                                val priority = when {
                                    ip.startsWith("192.168.") -> 100
                                    ip.startsWith("10.") -> 90
                                    isPrivate172(ip) -> 80
                                    addr.isSiteLocalAddress -> 60
                                    else -> 50
                                }
                                candidates.add(addr to priority)
                            }
                        }
                    }
                }
            } catch (ignored: Throwable) {}

            candidates.sortByDescending { it.second }
            return candidates.firstOrNull()?.first ?: runCatching { InetAddress.getLocalHost() }.getOrDefault(InetAddress.getLoopbackAddress())
        }

        private fun isPrivate172(ip: String): Boolean {
            val parts = ip.split(".")
            if (parts.size >= 2 && parts[0] == "172") {
                val second = parts[1].toIntOrNull() ?: 0
                return second in 16..31
            }
            return false
        }
    }
}
