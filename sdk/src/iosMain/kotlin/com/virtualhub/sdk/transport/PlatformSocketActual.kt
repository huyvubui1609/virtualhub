@file:Suppress("EXPECT_ACTUAL_CLASSIFIERS_ARE_IN_BETA")

package com.virtualhub.sdk.transport

import kotlinx.cinterop.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext
import platform.posix.*
import kotlin.math.max

internal actual class PlatformSocket actual constructor() {
    private var fd: Int = -1
    private var noDelay = true

    @OptIn(ExperimentalForeignApi::class)
    actual suspend fun connect(host: String, port: Int, connectTimeoutMs: Long) =
        withContext(Dispatchers.IO) {
            memScoped {
                val hints = alloc<addrinfo>()
                hints.ai_family = AF_UNSPEC
                hints.ai_socktype = SOCK_STREAM
                hints.ai_protocol = IPPROTO_TCP

                val addresses = alloc<CPointerVar<addrinfo>>()
                val result = getaddrinfo(host, port.toString(), hints.ptr, addresses.ptr)
                if (result != 0) throw SocketException("getaddrinfo failed: $result")

                try {
                    var current = addresses.value
                    var connected = false
                    while (current != null) {
                        val candidate = socket(current.pointed.ai_family, SOCK_STREAM, IPPROTO_TCP)
                        if (candidate >= 0) {
                            val noSigPipe = alloc<IntVar>()
                            noSigPipe.value = 1
                            setsockopt(
                                candidate,
                                SOL_SOCKET,
                                SO_NOSIGPIPE,
                                noSigPipe.ptr,
                                sizeOf<IntVar>().convert()
                            )

                            val tcpNoDelay = alloc<IntVar>()
                            tcpNoDelay.value = if (noDelay) 1 else 0
                            setsockopt(
                                candidate,
                                IPPROTO_TCP,
                                TCP_NODELAY,
                                tcpNoDelay.ptr,
                                sizeOf<IntVar>().convert()
                            )

                            val flags = fcntl(candidate, F_GETFL, 0)
                            fcntl(candidate, F_SETFL, flags or O_NONBLOCK)
                            val connectResult = connect(
                                candidate,
                                current.pointed.ai_addr,
                                current.pointed.ai_addrlen
                            )
                            if (connectResult == 0) {
                                connected = true
                            } else if (errno == EINPROGRESS) {
                                val pollFd = alloc<pollfd>()
                                pollFd.fd = candidate
                                pollFd.events = POLLOUT.convert()
                                pollFd.revents = 0
                                val timeout = max(1L, connectTimeoutMs).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
                                val pollResult = poll(pollFd.ptr, 1.convert(), timeout)
                                if (pollResult > 0) {
                                    val socketError = alloc<IntVar>()
                                    val socketErrorSize = alloc<socklen_tVar>()
                                    socketErrorSize.value = sizeOf<IntVar>().convert()
                                    getsockopt(
                                        candidate,
                                        SOL_SOCKET,
                                        SO_ERROR,
                                        socketError.ptr,
                                        socketErrorSize.ptr
                                    )
                                    connected = socketError.value == 0
                                }
                            }

                            if (connected) {
                                fcntl(candidate, F_SETFL, flags)
                                fd = candidate
                                break
                            }
                            close(candidate)
                        }
                        current = current.pointed.ai_next
                    }
                    if (!connected) throw SocketException("TCP connect timed out or failed")
                } finally {
                    freeaddrinfo(addresses.value)
                }
            }
        }

    @OptIn(ExperimentalForeignApi::class)
    actual fun write(bytes: ByteArray) {
        val current = fd
        if (current < 0) throw SocketException("TCP socket is closed")
        var offset = 0
        while (offset < bytes.size) {
            val written = bytes.usePinned { pinned ->
                send(current, pinned.addressOf(offset), (bytes.size - offset).toULong(), 0)
            }
            if (written < 0) throw SocketException("Peer disconnected")
            if (written == 0L) throw SocketException("TCP socket write returned zero")
            offset += written.toInt()
        }
    }

    @OptIn(ExperimentalForeignApi::class)
    actual fun read(buffer: ByteArray, timeoutMs: Long): Int {
        val current = fd
        if (current < 0) throw SocketException("TCP socket is closed")

        val timeout = max(0L, timeoutMs).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
        val pollResult = memScoped {
            val pollFd = alloc<pollfd>()
            pollFd.fd = current
            pollFd.events = POLLIN.convert()
            pollFd.revents = 0
            poll(pollFd.ptr, 1.convert(), timeout)
        }
        if (pollResult == 0) throw SocketException("TCP read timed out")
        if (pollResult < 0) throw SocketException("TCP poll failed")

        val read = buffer.usePinned { pinned ->
            recv(current, pinned.addressOf(0), buffer.size.toULong(), 0)
        }
        if (read <= 0L) throw SocketException("Peer disconnected")
        return read.toInt()
    }

    @OptIn(ExperimentalForeignApi::class)
    actual fun setNoDelay(noDelay: Boolean) {
        this.noDelay = noDelay
        if (fd >= 0) {
            memScoped {
                val value = alloc<IntVar>()
                value.value = if (noDelay) 1 else 0
                setsockopt(fd, IPPROTO_TCP, TCP_NODELAY, value.ptr, sizeOf<IntVar>().convert())
            }
        }
    }

    actual fun close() {
        if (fd >= 0) {
            close(fd)
            fd = -1
        }
    }

    actual val isOpen: Boolean
        get() = fd >= 0
}
