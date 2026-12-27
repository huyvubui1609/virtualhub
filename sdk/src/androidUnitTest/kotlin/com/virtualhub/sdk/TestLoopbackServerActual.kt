@file:Suppress("EXPECT_ACTUAL_CLASSIFIERS_ARE_IN_BETA")

package com.virtualhub.sdk

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.InetSocketAddress
import java.nio.ByteBuffer
import java.nio.channels.ServerSocketChannel
import java.nio.channels.SocketChannel

actual class TestLoopbackServer actual constructor() {
    private val server: ServerSocketChannel = ServerSocketChannel.open().apply {
        bind(InetSocketAddress("127.0.0.1", 0))
    }
    private var client: SocketChannel? = null

    actual val port: Int = (server.localAddress as InetSocketAddress).port

    actual suspend fun receiveExact(byteCount: Int): ByteArray = withContext(Dispatchers.IO) {
        val socket = client ?: server.accept().also { client = it }
        val output = ByteArray(byteCount)
        var offset = 0
        while (offset < byteCount) {
            val buffer = ByteBuffer.wrap(output, offset, byteCount - offset)
            val read = socket.read(buffer)
            if (read < 0) throw java.io.IOException("Peer disconnected")
            offset += read
        }
        output
    }

    actual suspend fun receiveHttpUpgradeRequest(): ByteArray = withContext(Dispatchers.IO) {
        val socket = client ?: server.accept().also { client = it }
        val output = mutableListOf<Byte>()
        val readBuffer = ByteBuffer.allocate(1)
        var matchState = 0
        while (matchState != 4) {
            readBuffer.clear()
            val read = socket.read(readBuffer)
            if (read < 0) throw java.io.IOException("Peer disconnected")
            if (read == 0) continue
            readBuffer.flip()
            val value = readBuffer.get()
            output.add(value)
            matchState = when {
                (matchState == 0 || matchState == 2) && value == '\r'.code.toByte() -> matchState + 1
                (matchState == 1 || matchState == 3) && value == '\n'.code.toByte() -> matchState + 1
                value == '\r'.code.toByte() -> 1
                else -> 0
            }
        }
        output.toByteArray()
    }

    actual suspend fun send(bytes: ByteArray) = withContext(Dispatchers.IO) {
        val socket = client ?: server.accept().also { client = it }
        val buffer = ByteBuffer.wrap(bytes)
        while (buffer.hasRemaining()) socket.write(buffer)
    }

    actual suspend fun receiveStatusRequestAndReply(status: Byte): ByteArray =
        withContext(Dispatchers.IO) {
            val socket = client ?: server.accept().also { client = it }
            val request = ByteArray(3)
            var offset = 0
            while (offset < 3) {
                val buffer = ByteBuffer.wrap(request, offset, 3 - offset)
                val read = socket.read(buffer)
                if (read < 0) throw java.io.IOException("Peer disconnected")
                offset += read
            }
            socket.write(ByteBuffer.wrap(byteArrayOf(status)))
            request
        }

    actual suspend fun closePeer() = withContext(Dispatchers.IO) {
        client?.close()
        client = null
    }

    actual suspend fun close() = withContext(Dispatchers.IO) {
        client?.close()
        client = null
        server.close()
    }
}
