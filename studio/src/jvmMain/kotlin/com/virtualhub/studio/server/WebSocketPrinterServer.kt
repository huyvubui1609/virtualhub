package com.virtualhub.studio.server

import com.virtualhub.core.fsm.BytecodeFsm
import com.virtualhub.core.telemetry.HardwareState
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.InetSocketAddress
import java.net.StandardSocketOptions
import java.nio.ByteBuffer
import java.nio.channels.SelectionKey
import java.nio.channels.Selector
import java.nio.channels.ServerSocketChannel
import java.nio.channels.SocketChannel
import java.security.MessageDigest
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/**
 * High-performance, zero-cloud RFC 6455 WebSocket Server (Port 9101, path `/printer`).
 * Ingests binary ESC/POS frames (opcode 0x02) into [BytecodeFsm] and processes Text JSON-RPC (opcode 0x01).
 */
class WebSocketPrinterServer(
    val port: Int = 9101,
    val host: String = "0.0.0.0",
    private val onBytesReceived: ((bytes: ByteArray, clientAddress: String) -> Unit)? = null,
    private val onTextCommand: ((command: String, client: SocketChannel) -> String?)? = null,
    private val fsmFactory: (clientChannel: SocketChannel) -> BytecodeFsm
) : AutoCloseable {

    companion object {
        const val MAX_PAYLOAD_BYTES = 1024 * 1024 // 1 MB DOS limit
        const val WEBSOCKET_MAGIC = "258EAFA5-E914-47DA-95CA-C5AB0DC85B11"
        const val RCV_BUFFER_SIZE = 128 * 1024
    }

    private class ClientSession(
        val channel: SocketChannel,
        val fsm: BytecodeFsm
    ) {
        var isHandshakeComplete = false
        val accumulatedBuffer = ByteArrayOutputStream()
    }

    private val isRunning = AtomicBoolean(false)
    private var selector: Selector? = null
    private var serverChannel: ServerSocketChannel? = null
    private var serverThread: Thread? = null

    val totalBytesReceived = AtomicLong(0L)
    private val sessions = ConcurrentHashMap<SocketChannel, ClientSession>()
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
        }, "VirtualHub-WebSocketServer-9101").apply {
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

            val session = ClientSession(client, fsmFactory(client))
            sessions[client] = session

            lastClientAddress = client.remoteAddress?.toString() ?: "Unknown"
            client.register(selector, SelectionKey.OP_READ)
        } catch (e: IOException) {
            client.close()
        }
    }

    private fun handleRead(key: SelectionKey, buffer: ByteBuffer) {
        val client = key.channel() as SocketChannel
        val session = sessions[client] ?: return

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
            buffer.flip()
            val chunk = ByteArray(bytesRead)
            buffer.get(chunk)

            if (!session.isHandshakeComplete) {
                session.accumulatedBuffer.write(chunk)
                if (session.accumulatedBuffer.size() > 8192) {
                    // Header too large
                    closeClient(client, key)
                    return
                }
                val rawHeaders = session.accumulatedBuffer.toString(Charsets.UTF_8.name())
                if (rawHeaders.contains("\r\n\r\n")) {
                    processHandshake(client, session, rawHeaders)
                }
            } else {
                session.accumulatedBuffer.write(chunk)
                if (session.accumulatedBuffer.size() > MAX_PAYLOAD_BYTES) {
                    // Enforce 1MB limit to protect against OOM DOS
                    closeClient(client, key)
                    return
                }
                processFrames(client, session)
            }
        }
    }

    private fun processHandshake(client: SocketChannel, session: ClientSession, requestText: String) {
        val lines = requestText.split("\r\n")
        var webSocketKey: String? = null

        for (line in lines) {
            val lower = line.lowercase()
            if (lower.startsWith("sec-websocket-key:")) {
                webSocketKey = line.substringAfter(":").trim()
                break
            }
        }

        if (webSocketKey == null) {
            val badRequest = "HTTP/1.1 400 Bad Request\r\n\r\n"
            client.write(ByteBuffer.wrap(badRequest.toByteArray()))
            client.close()
            sessions.remove(client)
            return
        }

        val digest = MessageDigest.getInstance("SHA-1")
        val hash = digest.digest((webSocketKey + WEBSOCKET_MAGIC).toByteArray(Charsets.UTF_8))
        val accept = Base64.getEncoder().encodeToString(hash)

        val response = "HTTP/1.1 101 Switching Protocols\r\n" +
            "Upgrade: websocket\r\n" +
            "Connection: Upgrade\r\n" +
            "Sec-WebSocket-Accept: $accept\r\n\r\n"

        client.write(ByteBuffer.wrap(response.toByteArray(Charsets.UTF_8)))
        session.isHandshakeComplete = true
        session.accumulatedBuffer.reset()
    }

    private fun processFrames(client: SocketChannel, session: ClientSession) {
        val raw = session.accumulatedBuffer.toByteArray()
        var offset = 0

        while (offset + 2 <= raw.size) {
            val b0 = raw[offset].toInt() and 0xFF
            val b1 = raw[offset + 1].toInt() and 0xFF

            val fin = (b0 and 0x80) != 0
            val opcode = b0 and 0x0F
            val isMasked = (b1 and 0x80) != 0
            var payloadLen = (b1 and 0x7F).toLong()

            var headerLen = 2
            if (payloadLen == 126L) {
                if (offset + 4 > raw.size) break
                val l0 = raw[offset + 2].toInt() and 0xFF
                val l1 = raw[offset + 3].toInt() and 0xFF
                payloadLen = ((l0 shl 8) or l1).toLong()
                headerLen = 4
            } else if (payloadLen == 127L) {
                if (offset + 10 > raw.size) break
                var l = 0L
                for (k in 0 until 8) {
                    l = (l shl 8) or (raw[offset + 2 + k].toInt() and 0xFF).toLong()
                }
                payloadLen = l
                headerLen = 10
            }

            if (payloadLen > MAX_PAYLOAD_BYTES) {
                client.close()
                sessions.remove(client)
                return
            }

            val maskLen = if (isMasked) 4 else 0
            val totalFrameLen = headerLen + maskLen + payloadLen.toInt()

            if (offset + totalFrameLen > raw.size) {
                // Incomplete frame, wait for more data
                break
            }

            val maskKey = if (isMasked) {
                byteArrayOf(
                    raw[offset + headerLen],
                    raw[offset + headerLen + 1],
                    raw[offset + headerLen + 2],
                    raw[offset + headerLen + 3]
                )
            } else null

            val payloadStart = offset + headerLen + maskLen
            val payload = ByteArray(payloadLen.toInt())
            for (i in 0 until payloadLen.toInt()) {
                val byteVal = raw[payloadStart + i]
                payload[i] = if (isMasked && maskKey != null) {
                    (byteVal.toInt() xor maskKey[i % 4].toInt()).toByte()
                } else {
                    byteVal
                }
            }

            handleFrame(client, session, opcode, payload)
            offset += totalFrameLen
        }

        // Keep remaining partial bytes in buffer
        session.accumulatedBuffer.reset()
        if (offset < raw.size) {
            session.accumulatedBuffer.write(raw, offset, raw.size - offset)
        }
    }

    private fun handleFrame(client: SocketChannel, session: ClientSession, opcode: Int, payload: ByteArray) {
        when (opcode) {
            0x01 -> { // Text frame (JSON-RPC)
                val text = payload.toString(Charsets.UTF_8)
                val responseJson = onTextCommand?.invoke(text, client)
                if (responseJson != null) {
                    sendText(client, responseJson)
                }
            }
            0x02 -> { // Binary frame (ESC/POS stream)
                totalBytesReceived.addAndGet(payload.size.toLong())
                val address = client.remoteAddress?.toString() ?: "Unknown"
                lastClientAddress = address
                onBytesReceived?.invoke(payload, address)
                session.fsm.consume(payload, 0, payload.size)
            }
            0x08 -> { // Close frame
                sendFrame(client, 0x08, byteArrayOf())
                client.close()
                sessions.remove(client)
            }
            0x09 -> { // Ping -> Pong
                sendFrame(client, 0x0A, payload)
            }
        }
    }

    fun sendText(client: SocketChannel, text: String) {
        val payload = text.toByteArray(Charsets.UTF_8)
        sendFrame(client, 0x01, payload)
    }

    fun sendBinary(client: SocketChannel, data: ByteArray) {
        sendFrame(client, 0x02, data)
    }

    private fun sendFrame(client: SocketChannel, opcode: Int, payload: ByteArray) {
        try {
            val out = ByteArrayOutputStream()
            out.write(0x80 or (opcode and 0x0F))
            if (payload.size <= 125) {
                out.write(payload.size)
            } else if (payload.size <= 65535) {
                out.write(126)
                out.write((payload.size shr 8) and 0xFF)
                out.write(payload.size and 0xFF)
            } else {
                out.write(127)
                for (i in 7 downTo 0) {
                    out.write(((payload.size.toLong() shr (i * 8)) and 0xFF).toInt())
                }
            }
            out.write(payload)
            client.write(ByteBuffer.wrap(out.toByteArray()))
        } catch (ignored: Exception) {}
    }

    private fun closeClient(client: SocketChannel, key: SelectionKey?) {
        try {
            key?.cancel()
            sessions.remove(client)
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
        for ((client, _) in sessions) {
            try { client.close() } catch (ignored: Exception) {}
        }
        sessions.clear()
        serverThread?.join(500)
    }
}
