package com.virtualhub.sdk.transport

import com.virtualhub.sdk.api.ConnectionOptions
import com.virtualhub.sdk.api.ConnectionState
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.IOException
import java.net.InetSocketAddress
import java.net.StandardSocketOptions
import java.nio.ByteBuffer
import java.nio.channels.ClosedChannelException
import java.nio.channels.SocketChannel
import kotlin.random.Random

/**
 * High-performance, zero-dependency TCP socket transport using Java NIO [SocketChannel].
 * Supports non-blocking operations, TCP_NODELAY, and exponential backoff with full jitter.
 */
class TcpTransportClient(
    val host: String,
    val port: Int = 9100,
    private val options: ConnectionOptions = ConnectionOptions.DEFAULT,
    private val scope: CoroutineScope
) : TransportClient {

    private val _connectionState = MutableStateFlow<ConnectionState>(ConnectionState.Disconnected)
    override val connectionState: StateFlow<ConnectionState> = _connectionState.asStateFlow()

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

            val address = InetSocketAddress(host, port)
            socket.connect(address, options.connectTimeoutMs.toInt())

            channel = ch
            _connectionState.value = ConnectionState.Connected(host, port)
        } catch (e: Exception) {
            closeSocket()
            _connectionState.value = ConnectionState.Error(e)
            scheduleReconnect(1)
        }
    }

    override suspend fun send(bytes: ByteArray): Unit = withContext(Dispatchers.IO) {
        val ch = channel ?: throw IOException("TCP Transport not connected")
        if (!ch.isOpen || !ch.isConnected) {
            throw ClosedChannelException()
        }

        val buffer = ByteBuffer.wrap(bytes)
        while (buffer.hasRemaining()) {
            val written = ch.write(buffer)
            if (written < 0) {
                throw IOException("End of stream reached while writing to TCP socket")
            }
        }
    }

    override suspend fun queryStatusByte(typeCode: Byte, timeoutMs: Long): Byte? = withContext(Dispatchers.IO) {
        val ch = channel ?: return@withContext null
        if (!ch.isOpen || !ch.isConnected) return@withContext null

        try {
            // Write DLE EOT n (0x10, 0x04, typeCode)
            val req = ByteBuffer.wrap(byteArrayOf(0x10, 0x04, typeCode))
            while (req.hasRemaining()) {
                ch.write(req)
            }

            // Read 1 response byte
            val resp = ByteBuffer.allocate(1)
            val oldTimeout = ch.socket().soTimeout
            try {
                ch.socket().soTimeout = timeoutMs.toInt()
                val read = ch.read(resp)
                if (read > 0) {
                    resp.flip()
                    return@withContext resp.get()
                }
            } finally {
                ch.socket().soTimeout = oldTimeout
            }
        } catch (_: Exception) {
            // Timeout or error reading status byte
        }
        null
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
}
