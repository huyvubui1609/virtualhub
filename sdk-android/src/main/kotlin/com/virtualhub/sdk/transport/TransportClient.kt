package com.virtualhub.sdk.transport

import com.virtualhub.sdk.api.ConnectionState
import kotlinx.coroutines.flow.StateFlow
import java.io.Closeable

/**
 * Common abstraction for low-latency hardware transports (NIO TCP Socket & RFC 6455 WebSocket).
 */
interface TransportClient : Closeable {

    /** Current connection lifecycle state */
    val connectionState: StateFlow<ConnectionState>

    /** Establishes connection to the remote printer peripheral */
    suspend fun connect()

    /** Transmits a contiguous byte packet atomically */
    suspend fun send(bytes: ByteArray)

    /**
     * Sends an out-of-band DLE EOT status request and awaits the 1-byte reply within [timeoutMs].
     */
    suspend fun queryStatusByte(typeCode: Byte, timeoutMs: Long = 1_000L): Byte?

    /** Closes connection and releases socket resources */
    override fun close()
}
