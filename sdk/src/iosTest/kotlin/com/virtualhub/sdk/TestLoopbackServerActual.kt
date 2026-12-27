@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)
@file:Suppress("EXPECT_ACTUAL_CLASSIFIERS_ARE_IN_BETA")

package com.virtualhub.sdk

import com.virtualhub.sdk.transport.SocketException
import kotlinx.cinterop.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext
import platform.posix.*

actual class TestLoopbackServer actual constructor() {
    private var listenFd = -1
    private var clientFd = -1

    actual val port: Int

    init {
        memScoped {
            listenFd = socket(AF_INET, SOCK_STREAM, IPPROTO_TCP)
            if (listenFd < 0) throw IllegalStateException("Could not create loopback server")

            val reusable = alloc<IntVar>()
            reusable.value = 1
            setsockopt(listenFd, SOL_SOCKET, SO_REUSEADDR, reusable.ptr, sizeOf<IntVar>().convert())

            val address = alloc<sockaddr_in>()
            address.sin_len = sizeOf<sockaddr_in>().convert()
            address.sin_family = AF_INET.convert()
            address.sin_port = 0u
            address.sin_addr.s_addr = 0x0100007fu
            val bindResult = bind(
                listenFd,
                address.ptr.reinterpret(),
                sizeOf<sockaddr_in>().convert()
            )
            if (bindResult != 0) throw IllegalStateException("Could not bind loopback server")
            if (listen(listenFd, 1) != 0) throw IllegalStateException("Could not listen")

            val addressLength = alloc<socklen_tVar>()
            addressLength.value = sizeOf<sockaddr_in>().convert()
            if (getsockname(listenFd, address.ptr.reinterpret(), addressLength.ptr) != 0) {
                throw IllegalStateException("Could not read loopback port")
            }
            val rawPort = address.sin_port.toInt()
            port = ((rawPort and 0xFF) shl 8) or ((rawPort shr 8) and 0xFF)
        }
    }

    private suspend fun acceptClient(): Int = withContext(Dispatchers.IO) {
        if (clientFd >= 0) clientFd
        else {
            val accepted = accept(listenFd, null, null)
            if (accepted < 0) throw IllegalStateException("Accept failed")
            clientFd = accepted
            accepted
        }
    }

    @OptIn(ExperimentalForeignApi::class)
    actual suspend fun receiveExact(byteCount: Int): ByteArray = withContext(Dispatchers.IO) {
        val socket = acceptClient()
        val output = ByteArray(byteCount)
        var offset = 0
        while (offset < byteCount) {
            val read = output.usePinned { pinned ->
                recv(socket, pinned.addressOf(offset), (byteCount - offset).toULong(), 0)
            }
            if (read <= 0L) throw SocketException("Peer disconnected")
            offset += read.toInt()
        }
        output
    }

    @OptIn(ExperimentalForeignApi::class)
    actual suspend fun receiveHttpUpgradeRequest(): ByteArray = withContext(Dispatchers.IO) {
        val socket = acceptClient()
        val output = mutableListOf<Byte>()
        var matchState = 0
        while (matchState != 4) {
            val byte = ByteArray(1)
            val read = byte.usePinned { pinned ->
                recv(socket, pinned.addressOf(0), 1u, 0)
            }
            if (read <= 0L) throw SocketException("Peer disconnected")
            val value = byte[0]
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

    @OptIn(ExperimentalForeignApi::class)
    actual suspend fun send(bytes: ByteArray) = withContext(Dispatchers.IO) {
        val socket = acceptClient()
        var offset = 0
        while (offset < bytes.size) {
            val written = bytes.usePinned { pinned ->
                send(socket, pinned.addressOf(offset), (bytes.size - offset).toULong(), 0)
            }
            if (written <= 0L) throw SocketException("Peer disconnected")
            offset += written.toInt()
        }
    }

    @OptIn(ExperimentalForeignApi::class)
    actual suspend fun receiveStatusRequestAndReply(status: Byte): ByteArray =
        withContext(Dispatchers.IO) {
            val socket = acceptClient()
            val request = ByteArray(3)
            var offset = 0
            while (offset < 3) {
                val read = request.usePinned { pinned ->
                    recv(socket, pinned.addressOf(offset), (3 - offset).toULong(), 0)
                }
                if (read <= 0L) throw SocketException("Peer disconnected")
                offset += read.toInt()
            }
            val statusBuf = byteArrayOf(status)
            statusBuf.usePinned { pinned ->
                send(socket, pinned.addressOf(0), 1u, 0)
            }
            request
        }

    actual suspend fun closePeer() = withContext(Dispatchers.IO) {
        if (clientFd >= 0) {
            close(clientFd)
            clientFd = -1
        }
    }

    actual suspend fun close() = withContext(Dispatchers.IO) {
        closePeer()
        if (listenFd >= 0) {
            close(listenFd)
            listenFd = -1
        }
    }
}
