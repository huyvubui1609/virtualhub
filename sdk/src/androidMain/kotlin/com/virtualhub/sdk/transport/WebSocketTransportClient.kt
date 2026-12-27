package com.virtualhub.sdk.transport

import com.virtualhub.sdk.api.ConnectionOptions
import com.virtualhub.sdk.api.ConnectionState
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.InetSocketAddress
import java.net.URI
import java.nio.ByteBuffer
import java.nio.channels.ClosedChannelException
import java.nio.channels.SocketChannel
import kotlin.random.Random

/**
 * Pure Kotlin, zero-dependency RFC 6455 WebSocket client transport over Java NIO [SocketChannel].
 * Implements standard client-side masking, binary framing (opcode 0x02), and jittered exponential backoff.
 */
class WebSocketTransportClient(
    val url: String,
    private val options: ConnectionOptions = ConnectionOptions.DEFAULT,
    private val scope: CoroutineScope
) : TransportClient {

    private val _connectionState = MutableStateFlow<ConnectionState>(ConnectionState.Disconnected)
    override val connectionState: StateFlow<ConnectionState> = _connectionState.asStateFlow()

    private val uri: URI = parseWsUri(url)
    private val host: String = uri.host ?: "127.0.0.1"
    private val port: Int = if (uri.port > 0) uri.port else 9101
    private val path: String = if (uri.rawPath.isNullOrEmpty()) "/" else uri.rawPath

    @Volatile
    private var channel: SocketChannel? = null
    private var reconnectJob: Job? = null
    @Volatile
    private var isClosed = false

    override suspend fun connect() {
        if (isClosed) return
        withContext(Dispatchers.IO) {
            attemptConnect()
        }
    }

    private fun attemptConnect() {
        try {
            _connectionState.value = ConnectionState.Connecting
            closeSocket()

            val ch = SocketChannel.open()
            ch.configureBlocking(true)
            val socket = ch.socket()
            socket.tcpNoDelay = options.tcpNoDelay
            socket.keepAlive = options.keepAlive
            socket.soTimeout = options.readTimeoutMs.toInt()

            socket.connect(InetSocketAddress(host, port), options.connectTimeoutMs.toInt())

            // Perform RFC 6455 Handshake
            performHandshake(ch)

            channel = ch
            _connectionState.value = ConnectionState.Connected(host, port)
        } catch (e: Exception) {
            closeSocket()
            _connectionState.value = ConnectionState.Error(e)
            scheduleReconnect(1)
        }
    }

    private fun performHandshake(ch: SocketChannel) {
        val nonce = ByteArray(16).also { Random.nextBytes(it) }
        val secKey = encodeBase64(nonce)

        val request = buildString {
            append("GET $path HTTP/1.1\r\n")
            append("Host: $host:$port\r\n")
            append("Upgrade: websocket\r\n")
            append("Connection: Upgrade\r\n")
            append("Sec-WebSocket-Key: $secKey\r\n")
            append("Sec-WebSocket-Version: 13\r\n")
            append("\r\n")
        }

        val reqBuffer = ByteBuffer.wrap(request.toByteArray(Charsets.US_ASCII))
        while (reqBuffer.hasRemaining()) {
            ch.write(reqBuffer)
        }

        // Read HTTP 101 Switching Protocols response headers
        val response = readUntilHeaderEnd(ch)
        if (!response.contains("101 Switching Protocols") && !response.contains("101")) {
            throw IOException("WebSocket handshake failed: $response")
        }
    }

    private fun readUntilHeaderEnd(ch: SocketChannel): String {
        val buffer = ByteArrayOutputStream()
        val readBuf = ByteBuffer.allocate(1)
        var matchState = 0 // Matches \r\n\r\n

        while (true) {
            readBuf.clear()
            val n = ch.read(readBuf)
            if (n < 0) throw IOException("Premature EOF during WebSocket handshake")
            if (n == 0) continue

            readBuf.flip()
            val b = readBuf.get()
            buffer.write(b.toInt())

            matchState = when {
                (matchState == 0 || matchState == 2) && b == '\r'.code.toByte() -> matchState + 1
                (matchState == 1 || matchState == 3) && b == '\n'.code.toByte() -> matchState + 1
                else -> if (b == '\r'.code.toByte()) 1 else 0
            }

            if (matchState == 4) break
            if (buffer.size() > 8192) throw IOException("WebSocket handshake response exceeded 8KB")
        }

        return buffer.toString(Charsets.US_ASCII.name())
    }

    override suspend fun send(bytes: ByteArray): Unit = withContext(Dispatchers.IO) {
        val ch = channel ?: throw IOException("WebSocket Transport not connected")
        if (!ch.isOpen || !ch.isConnected) throw ClosedChannelException()

        // RFC 6455 Binary Frame: FIN=1, Opcode=0x02, MASK=1
        val frameHeader = buildMaskedFrameHeader(bytes.size)
        val maskingKey = ByteArray(4).also { Random.nextBytes(it) }
        val maskedPayload = ByteArray(bytes.size) { i ->
            (bytes[i].toInt() xor maskingKey[i % 4].toInt()).toByte()
        }

        val totalSize = frameHeader.size + maskingKey.size + maskedPayload.size
        val packet = ByteBuffer.allocate(totalSize)
        packet.put(frameHeader)
        packet.put(maskingKey)
        packet.put(maskedPayload)
        packet.flip()

        while (packet.hasRemaining()) {
            val written = ch.write(packet)
            if (written < 0) throw IOException("Socket closed during WebSocket frame send")
        }
    }

    private fun buildMaskedFrameHeader(payloadLength: Int): ByteArray {
        val b0 = 0x82.toByte() // FIN (0x80) | BINARY (0x02)
        return when {
            payloadLength < 126 -> {
                byteArrayOf(b0, (0x80 or payloadLength).toByte())
            }
            payloadLength <= 0xFFFF -> {
                byteArrayOf(
                    b0,
                    (0x80 or 126).toByte(),
                    ((payloadLength shr 8) and 0xFF).toByte(),
                    (payloadLength and 0xFF).toByte()
                )
            }
            else -> {
                val len = payloadLength.toLong()
                byteArrayOf(
                    b0,
                    (0x80 or 127).toByte(),
                    ((len shr 56) and 0xFF).toByte(),
                    ((len shr 48) and 0xFF).toByte(),
                    ((len shr 40) and 0xFF).toByte(),
                    ((len shr 32) and 0xFF).toByte(),
                    ((len shr 24) and 0xFF).toByte(),
                    ((len shr 16) and 0xFF).toByte(),
                    ((len shr 8) and 0xFF).toByte(),
                    (len and 0xFF).toByte()
                )
            }
        }
    }

    override suspend fun queryStatusByte(typeCode: Byte, timeoutMs: Long): Byte? = withContext(Dispatchers.IO) {
        val ch = channel ?: return@withContext null
        if (!ch.isOpen || !ch.isConnected) return@withContext null

        try {
            // Send DLE EOT frame
            send(byteArrayOf(0x10, 0x04, typeCode))

            // Read response frame from server
            val oldTimeout = ch.socket().soTimeout
            try {
                ch.socket().soTimeout = timeoutMs.toInt()
                val payload = readFramePayload(ch)
                if (payload != null && payload.isNotEmpty()) {
                    return@withContext payload[0]
                }
            } finally {
                ch.socket().soTimeout = oldTimeout
            }
        } catch (_: Exception) {}
        null
    }

    private fun readFramePayload(ch: SocketChannel): ByteArray? {
        val header = ByteBuffer.allocate(2)
        while (header.hasRemaining()) {
            val r = ch.read(header)
            if (r < 0) return null
        }
        header.flip()
        val b0 = header.get().toInt() and 0xFF
        val b1 = header.get().toInt() and 0xFF

        val opcode = b0 and 0x0F
        val isMasked = (b1 and 0x80) != 0
        var payloadLen = (b1 and 0x7F).toLong()

        if (payloadLen == 126L) {
            val ext = ByteBuffer.allocate(2)
            while (ext.hasRemaining()) if (ch.read(ext) < 0) return null
            ext.flip()
            payloadLen = (ext.short.toInt() and 0xFFFF).toLong()
        } else if (payloadLen == 127L) {
            val ext = ByteBuffer.allocate(8)
            while (ext.hasRemaining()) if (ch.read(ext) < 0) return null
            ext.flip()
            payloadLen = ext.long
        }

        val maskKey = if (isMasked) {
            val m = ByteBuffer.allocate(4)
            while (m.hasRemaining()) if (ch.read(m) < 0) return null
            m.array()
        } else null

        val data = ByteBuffer.allocate(payloadLen.toInt().coerceAtMost(65536))
        while (data.hasRemaining()) {
            val r = ch.read(data)
            if (r < 0) return null
        }
        data.flip()
        val raw = data.array()

        if (maskKey != null) {
            for (i in raw.indices) {
                raw[i] = (raw[i].toInt() xor maskKey[i % 4].toInt()).toByte()
            }
        }
        return raw
    }

    private fun scheduleReconnect(attempt: Int) {
        if (isClosed || attempt > options.maxReconnectAttempts) return

        reconnectJob?.cancel()
        reconnectJob = scope.launch(Dispatchers.IO) {
            val maxExp = 1L shl attempt.coerceAtMost(10)
            val maxDelay = minOf(options.maxReconnectDelayMs, options.baseReconnectDelayMs * maxExp)
            val jitterDelay = Random.nextLong(0, maxOf(1L, maxDelay))

            _connectionState.value = ConnectionState.Reconnecting(attempt, jitterDelay)
            delay(jitterDelay)

            if (!isClosed) {
                try {
                    attemptConnect()
                } catch (_: Exception) {
                    scheduleReconnect(attempt + 1)
                }
            }
        }
    }

    private fun closeSocket() {
        try {
            channel?.close()
        } catch (_: Exception) {}
        channel = null
    }

    override fun close() {
        isClosed = true
        reconnectJob?.cancel()
        closeSocket()
        _connectionState.value = ConnectionState.Disconnected
    }

    companion object {
        private fun parseWsUri(rawUrl: String): URI {
            val normalized = when {
                rawUrl.startsWith("ws://") || rawUrl.startsWith("wss://") ->
                    "http://" + rawUrl.substringAfter("://")
                else -> "http://$rawUrl"
            }
            return URI(normalized)
        }

        private fun encodeBase64(data: ByteArray): String {
            val table = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"
            val sb = StringBuilder((data.size + 2) / 3 * 4)
            var i = 0
            while (i < data.size) {
                val b0 = data[i++].toInt() and 0xFF
                val b1 = if (i < data.size) data[i++].toInt() and 0xFF else -1
                val b2 = if (i < data.size) data[i++].toInt() and 0xFF else -1

                val d0 = b0 ushr 2
                val d1 = ((b0 and 0x03) shl 4) or (if (b1 != -1) b1 ushr 4 else 0)
                val d2 = if (b1 != -1) ((b1 and 0x0F) shl 2) or (if (b2 != -1) b2 ushr 6 else 0) else -1
                val d3 = if (b2 != -1) b2 and 0x3F else -1

                sb.append(table[d0])
                sb.append(table[d1])
                sb.append(if (d2 != -1) table[d2] else '=')
                sb.append(if (d3 != -1) table[d3] else '=')
            }
            return sb.toString()
        }
    }
}
