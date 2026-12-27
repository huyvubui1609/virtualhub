package com.virtualhub.sdk.transport

import com.virtualhub.sdk.api.ConnectionState
import kotlinx.coroutines.flow.StateFlow

interface TransportClient : AutoCloseable {
    val connectionState: StateFlow<ConnectionState>
    suspend fun connect()
    suspend fun send(bytes: ByteArray)
    suspend fun queryStatusByte(typeCode: Byte, timeoutMs: Long = 1_000L): Byte?
    override fun close()
}
