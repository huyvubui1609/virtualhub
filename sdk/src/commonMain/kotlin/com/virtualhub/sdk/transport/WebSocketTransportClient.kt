package com.virtualhub.sdk.transport

import com.virtualhub.sdk.api.ConnectionOptions
import com.virtualhub.sdk.api.ConnectionState
import kotlin.concurrent.Volatile
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.random.Random

private data class WebSocketUrl(
    val host: String,
    val port: Int,
    val path: String
)

class WebSocketTransportClient(
    val url: String,
    private val options: ConnectionOptions = ConnectionOptions.DEFAULT,
    private val scope: CoroutineScope
) : TransportClient {
    private val _connectionState = MutableStateFlow<ConnectionState>(ConnectionState.Disconnected)
    override val connectionState: StateFlow<ConnectionState> = _connectionState.asStateFlow()

    private val parsedUrl = parseWsUrl(url)
    private val host: String = parsedUrl.host
    private val port: Int = parsedUrl.port
    private val path: String = parsedUrl.path

    @Volatile
    private var socket: PlatformSocket? = null
    private var reconnectJob: Job? = null
    @Volatile
    private var isClosed = false

    override suspend fun connect() {
        if (isClosed) return
        withContext(Dispatchers.IO) {
            attemptConnect()
        }
    }

    private suspend fun attemptConnect(): Boolean {
        if (isClosed) return false
        _connectionState.value = ConnectionState.Connecting
        closeSocket()

        var candidate: PlatformSocket? = null
        return try {
            candidate = PlatformSocket()
            candidate.setNoDelay(options.tcpNoDelay)
            candidate.connect(host, port, options.connectTimeoutMs)
            performHandshake(candidate)
            socket = candidate
            _connectionState.value = ConnectionState.Connected(host, port)
            true
        } catch (error: Throwable) {
            candidate?.close()
            closeSocket()
            _connectionState.value = ConnectionState.Error(error)
            scheduleReconnect(1)
            false
        }
    }

    private fun performHandshake(socket: PlatformSocket) {
        val nonce = ByteArray(16)
        for (i in nonce.indices) nonce[i] = Random.nextInt(256).toByte()
        val request = buildString {
            append("GET ").append(path).append(" HTTP/1.1\r\n")
            append("Host: ").append(host).append(':').append(port).append("\r\n")
            append("Upgrade: websocket\r\n")
            append("Connection: Upgrade\r\n")
            append("Sec-WebSocket-Key: ").append(encodeBase64(nonce)).append("\r\n")
            append("Sec-WebSocket-Version: 13\r\n")
            append("\r\n")
        }

        socket.write(request.encodeToByteArray())
        val response = readHandshakeResponse(socket)
        if (!response.contains("101 Switching Protocols") && !response.contains("101")) {
            throw SocketException("WebSocket handshake failed: $response")
        }
        // shortcut: Sec-WebSocket-Accept not validated, upgrade when talking to non-VirtualHub servers
    }

    private fun readHandshakeResponse(socket: PlatformSocket): String {
        var responseSize = 0
        val response = ByteArray(8192)
        var matchState = 0

        while (matchState != 4) {
            val byte = ByteArray(1)
            val read = socket.read(byte, options.readTimeoutMs)
            if (read != 1) throw SocketException("Premature EOF during WebSocket handshake")
            if (responseSize >= response.size) {
                throw SocketException("WebSocket handshake response exceeded 8KB")
            }
            val value = byte[0]
            response[responseSize++] = value

            matchState = when {
                (matchState == 0 || matchState == 2) && value == '\r'.code.toByte() -> matchState + 1
                (matchState == 1 || matchState == 3) && value == '\n'.code.toByte() -> matchState + 1
                value == '\r'.code.toByte() -> 1
                else -> 0
            }
        }

        return buildString(responseSize) {
            for (i in 0 until responseSize) {
                append((response[i].toInt() and 0xFF).toChar())
            }
        }
    }

    override suspend fun send(bytes: ByteArray): Unit = withContext(Dispatchers.IO) {
        val current = socket
        if (current == null || !current.isOpen) {
            throw IllegalStateException("WebSocket Transport not connected")
        }
        try {
            val maskingKey = ByteArray(4)
            for (i in maskingKey.indices) maskingKey[i] = Random.nextInt(256).toByte()
            current.write(WebSocketFrameCodec.encodeFrame(bytes, 0x02, maskingKey))
        } catch (error: Throwable) {
            closeSocket()
            _connectionState.value = ConnectionState.Error(error)
            scheduleReconnect(1)
            throw error
        }
    }

    override suspend fun queryStatusByte(typeCode: Byte, timeoutMs: Long): Byte? =
        withContext(Dispatchers.IO) {
            val current = socket ?: return@withContext null
            if (!current.isOpen) return@withContext null

            return@withContext try {
                val maskingKey = ByteArray(4)
                for (i in maskingKey.indices) maskingKey[i] = Random.nextInt(256).toByte()
                val frame = WebSocketFrameCodec.encodeFrame(
                    byteArrayOf(0x10.toByte(), 0x04.toByte(), typeCode),
                    0x02,
                    maskingKey
                )
                current.write(frame)
                val payload = readFramePayload(current, timeoutMs)
                payload?.getOrNull(0)
            } catch (_: Throwable) {
                closeSocket()
                _connectionState.value = ConnectionState.Error(
                    SocketException("WebSocket status query failed")
                )
                scheduleReconnect(1)
                null
            }
        }

    private fun readFramePayload(socket: PlatformSocket, timeoutMs: Long): ByteArray? {
        val decoder = WebSocketFrameDecoder()
        val readBuffer = ByteArray(4096)

        while (true) {
            val read = socket.read(readBuffer, timeoutMs)
            if (read <= 0) return null
            val chunk = ByteArray(read)
            readBuffer.copyInto(chunk, 0, 0, read)
            val frames = try {
                decoder.append(chunk)
                decoder.decodeAvailable()
            } catch (_: IllegalArgumentException) {
                return null
            }

            for (frame in frames) {
                when (frame.opcode) {
                    0x01, 0x02 -> if (frame.payload.isNotEmpty()) return frame.payload
                    0x09 -> {
                        val pongMaskingKey = ByteArray(4)
                        for (i in pongMaskingKey.indices) {
                            pongMaskingKey[i] = Random.nextInt(256).toByte()
                        }
                        val pong = WebSocketFrameCodec.encodeFrame(
                            frame.payload,
                            0x0A,
                            pongMaskingKey
                        )
                        socket.write(pong)
                    }
                    0x08 -> return null
                }
            }
        }
    }

    private fun scheduleReconnect(attempt: Int) {
        if (isClosed || attempt > options.maxReconnectAttempts) return
        reconnectJob?.cancel()
        reconnectJob = scope.launch(Dispatchers.IO) {
            val exponent = 1L shl attempt.coerceAtMost(10)
            val maximum = minOf(options.maxReconnectDelayMs, options.baseReconnectDelayMs * exponent)
            val delayMs = Random.nextLong(0L, maxOf(1L, maximum))
            _connectionState.value = ConnectionState.Reconnecting(attempt, delayMs)
            delay(delayMs)
            if (!isClosed) {
                if (!attemptConnect()) scheduleReconnect(attempt + 1)
            }
        }
    }

    private fun closeSocket() {
        socket?.close()
        socket = null
    }

    override fun close() {
        isClosed = true
        reconnectJob?.cancel()
        reconnectJob = null
        closeSocket()
        _connectionState.value = ConnectionState.Disconnected
    }

    companion object {
        private fun parseWsUrl(rawUrl: String): WebSocketUrl {
            val schemeEnd = rawUrl.indexOf("://")
            if (schemeEnd <= 0) throw IllegalArgumentException("Invalid WebSocket URL")
            val scheme = rawUrl.substring(0, schemeEnd).lowercase()
            if (scheme != "ws" && scheme != "wss") {
                throw IllegalArgumentException("Unsupported WebSocket scheme")
            }

            val remainder = rawUrl.substring(schemeEnd + 3)
            val pathStart = remainder.indexOf('/')
            val authority = if (pathStart >= 0) remainder.substring(0, pathStart) else remainder
            val path = if (pathStart >= 0) remainder.substring(pathStart) else "/"
            val effectiveAuthority = authority.ifEmpty { "127.0.0.1" }

            val colon = effectiveAuthority.lastIndexOf(':')
            val host = if (colon > 0) effectiveAuthority.substring(0, colon) else effectiveAuthority
            val port = if (colon > 0) {
                effectiveAuthority.substring(colon + 1).toIntOrNull() ?: 9101
            } else {
                9101
            }
            return WebSocketUrl(host, port, if (path.isEmpty()) "/" else path)
        }

        private fun encodeBase64(data: ByteArray): String {
            val table = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"
            val result = StringBuilder(((data.size + 2) / 3) * 4)
            var index = 0
            while (index < data.size) {
                val b0 = data[index++].toInt() and 0xFF
                val b1 = if (index < data.size) data[index++].toInt() and 0xFF else -1
                val b2 = if (index < data.size) data[index++].toInt() and 0xFF else -1

                val d0 = b0 ushr 2
                val d1 = ((b0 and 0x03) shl 4) or (if (b1 >= 0) b1 ushr 4 else 0)
                val d2 = if (b1 >= 0) ((b1 and 0x0F) shl 2) or (if (b2 >= 0) b2 ushr 6 else 0) else -1
                val d3 = if (b2 >= 0) b2 and 0x3F else -1

                result.append(table[d0])
                result.append(table[d1])
                result.append(if (d2 >= 0) table[d2] else '=')
                result.append(if (d3 >= 0) table[d3] else '=')
            }
            return result.toString()
        }
    }
}
