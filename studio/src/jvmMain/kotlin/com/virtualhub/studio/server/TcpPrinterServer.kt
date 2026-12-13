package com.virtualhub.studio.server

import com.virtualhub.core.fsm.BytecodeFsm
import com.virtualhub.core.telemetry.HardwareState
import java.io.IOException
import java.net.InetSocketAddress
import java.net.StandardSocketOptions
import java.nio.ByteBuffer
import java.nio.channels.SelectionKey
import java.nio.channels.Selector
import java.nio.channels.ServerSocketChannel
import java.nio.channels.SocketChannel
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/**
 * Non-blocking Java NIO RAW TCP Socket Server for ESC/POS printing (Port 9100).
 * Implements ultra-fast octet ingestion directly into [BytecodeFsm] and sub-2ms DLE EOT status replies.
 */
class TcpPrinterServer(
    val port: Int = 9100,
    val host: String = "0.0.0.0",
    private val onBytesReceived: ((bytes: ByteArray, clientAddress: String) -> Unit)? = null,
    private val fsmFactory: (clientChannel: SocketChannel) -> BytecodeFsm
) : AutoCloseable {

    companion object {
        const val MAX_PAYLOAD_BYTES = 1024 * 1024 // 1 MB DOS limit
        const val RCV_BUFFER_SIZE = 128 * 1024 // 128 KB
    }

    private val isRunning = AtomicBoolean(false)
    private var selector: Selector? = null
    private var serverChannel: ServerSocketChannel? = null
    private var serverThread: Thread? = null

    val totalBytesReceived = AtomicLong(0L)
    val activeConnections = ConcurrentHashMap<SocketChannel, BytecodeFsm>()
    var lastClientAddress: String = "None"
        private set

    fun start() {
        if (isRunning.getAndSet(true)) return

        val sel = Selector.open()
        val ssc = ServerSocketChannel.open()
        ssc.configureBlocking(false)
        ssc.setOption(StandardSocketOptions.SO_REUSEADDR, true)
        ssc.bind(InetSocketAddress(host, port))
        ssc.register(sel, SelectionKey.OP_ACCEPT)

        this.selector = sel
        this.serverChannel = ssc

        serverThread = Thread({
            val readBuffer = ByteBuffer.allocateDirect(RCV_BUFFER_SIZE)
            while (isRunning.get()) {
                try {
                    val count = sel.select(250)
                    if (!isRunning.get()) break
                    if (count == 0) continue

                    val keys = sel.selectedKeys().iterator()
                    while (keys.hasNext()) {
                        val key = keys.next()
                        keys.remove()

                        if (!key.isValid) continue

                        when {
                            key.isAcceptable -> handleAccept(key, sel)
                            key.isReadable -> handleRead(key, readBuffer)
                        }
                    }
                } catch (e: Exception) {
                    if (!isRunning.get()) break
                }
            }
        }, "VirtualHub-TcpServer-9100").apply {
            isDaemon = true
            start()
        }
    }

    private fun handleAccept(key: SelectionKey, selector: Selector) {
        val ssc = key.channel() as ServerSocketChannel
        val client = ssc.accept() ?: return
        try {
            client.configureBlocking(false)
            client.setOption(StandardSocketOptions.TCP_NODELAY, true)
            client.setOption(StandardSocketOptions.SO_RCVBUF, RCV_BUFFER_SIZE)

            val fsm = fsmFactory(client)
            activeConnections[client] = fsm

            lastClientAddress = client.remoteAddress?.toString() ?: "Unknown"
            client.register(selector, SelectionKey.OP_READ)
        } catch (e: IOException) {
            client.close()
        }
    }

    private fun handleRead(key: SelectionKey, buffer: ByteBuffer) {
        val client = key.channel() as SocketChannel
        val fsm = activeConnections[client] ?: return

        buffer.clear()
        val bytesRead: Int
        try {
            bytesRead = client.read(buffer)
        } catch (e: IOException) {
            closeClient(client, key)
            return
        }

        if (bytesRead == -1) {
            closeClient(client, key)
            return
        }

        if (bytesRead > 0) {
            // Guard against massive payloads per frame exceeding MAX_PAYLOAD_BYTES
            if (bytesRead > MAX_PAYLOAD_BYTES) {
                closeClient(client, key)
                return
            }

            buffer.flip()
            val data = ByteArray(bytesRead)
            buffer.get(data)

            totalBytesReceived.addAndGet(bytesRead.toLong())
            val address = client.remoteAddress?.toString() ?: "Unknown"
            lastClientAddress = address

            onBytesReceived?.invoke(data, address)

            // Direct streaming consumption into FSM
            fsm.consume(data, 0, data.size)
        }
    }

    private fun closeClient(client: SocketChannel, key: SelectionKey?) {
        try {
            key?.cancel()
            activeConnections.remove(client)
            client.close()
        } catch (ignored: Exception) {}
    }

    override fun close() {
        isRunning.set(false)
        try {
            selector?.wakeup()
            selector?.close()
        } catch (ignored: Exception) {}
        try {
            serverChannel?.close()
        } catch (ignored: Exception) {}
        for ((client, _) in activeConnections) {
            try { client.close() } catch (ignored: Exception) {}
        }
        activeConnections.clear()
        serverThread?.join(500)
    }
}
