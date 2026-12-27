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

class TcpTransportClient(
    val host: String,
    val port: Int = 9100,
    private val options: ConnectionOptions = ConnectionOptions.DEFAULT,
    private val scope: CoroutineScope
) : TransportClient {

    private val _connectionState = MutableStateFlow<ConnectionState>(ConnectionState.Disconnected)
    override val connectionState: StateFlow<ConnectionState> = _connectionState.asStateFlow()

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

        return try {
            val candidate = PlatformSocket()
            candidate.setNoDelay(options.tcpNoDelay)
            candidate.connect(host, port, options.connectTimeoutMs)
            socket = candidate
            _connectionState.value = ConnectionState.Connected(host, port)
            true
        } catch (error: Throwable) {
            closeSocket()
            _connectionState.value = ConnectionState.Error(error)
            scheduleReconnect(1)
            false
        }
    }

    override suspend fun send(bytes: ByteArray): Unit = withContext(Dispatchers.IO) {
        val current = socket
        if (current == null || !current.isOpen) {
            throw IllegalStateException("TCP Transport not connected")
        }
        try {
            current.write(bytes)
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

            try {
                current.write(byteArrayOf(0x10, 0x04, typeCode))
                val response = ByteArray(1)
                if (current.read(response, timeoutMs) == 1) response[0] else null
            } catch (error: Throwable) {
                closeSocket()
                _connectionState.value = ConnectionState.Error(error)
                scheduleReconnect(1)
                null
            }
        }

    private fun scheduleReconnect(attempt: Int) {
        if (isClosed || attempt > options.maxReconnectAttempts) return

        reconnectJob?.cancel()
        reconnectJob = scope.launch(Dispatchers.IO) {
            val exponent = 1L shl attempt.coerceAtMost(10)
            val maximum = minOf(
                options.maxReconnectDelayMs,
                options.baseReconnectDelayMs * exponent
            )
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
}
