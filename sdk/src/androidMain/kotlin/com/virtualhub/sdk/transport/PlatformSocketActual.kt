@file:Suppress("EXPECT_ACTUAL_CLASSIFIERS_ARE_IN_BETA")

package com.virtualhub.sdk.transport

import java.io.IOException
import java.net.InetSocketAddress
import java.nio.ByteBuffer
import java.nio.channels.SocketChannel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal actual class PlatformSocket actual constructor() {
    private var channel: SocketChannel? = null
    private var noDelay = true

    actual suspend fun connect(host: String, port: Int, connectTimeoutMs: Long) =
        withContext(Dispatchers.IO) {
            val candidate = SocketChannel.open()
            candidate.configureBlocking(true)
            candidate.socket().tcpNoDelay = noDelay
            candidate.socket().keepAlive = true
            candidate.socket().connect(
                InetSocketAddress(host, port),
                connectTimeoutMs.coerceIn(1L, Int.MAX_VALUE.toLong()).toInt()
            )
            channel = candidate
        }

    actual fun write(bytes: ByteArray) {
        val current = channel ?: throw IOException("TCP socket is closed")
        val buffer = ByteBuffer.wrap(bytes)
        while (buffer.hasRemaining()) {
            val written = current.write(buffer)
            if (written < 0) throw IOException("End of stream reached while writing")
        }
    }

    actual fun read(buffer: ByteArray, timeoutMs: Long): Int {
        val current = channel ?: throw IOException("TCP socket is closed")
        val socket = current.socket()
        val previous = socket.soTimeout
        socket.soTimeout = timeoutMs.coerceIn(0L, Int.MAX_VALUE.toLong()).toInt()
        return try {
            val byteBuffer = ByteBuffer.wrap(buffer)
            val read = current.read(byteBuffer)
            if (read < 0) throw IOException("Peer disconnected")
            read
        } finally {
            socket.soTimeout = previous
        }
    }

    actual fun setNoDelay(noDelay: Boolean) {
        this.noDelay = noDelay
        channel?.socket()?.tcpNoDelay = noDelay
    }

    actual fun close() {
        try {
            channel?.close()
        } catch (_: Throwable) {
        } finally {
            channel = null
        }
    }

    actual val isOpen: Boolean
        get() = channel?.let { it.isOpen && it.isConnected } == true
}
