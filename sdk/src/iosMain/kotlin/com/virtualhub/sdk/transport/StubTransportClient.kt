package com.virtualhub.sdk.transport

import com.virtualhub.sdk.api.ConnectionState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class StubTransportClient : TransportClient {
    private val _connectionState = MutableStateFlow<ConnectionState>(
        ConnectionState.Error(UnsupportedOperationException("iOS transport is not implemented"))
    )
    override val connectionState: StateFlow<ConnectionState> = _connectionState.asStateFlow()

    override suspend fun connect() {
        // shortcut: iOS socket operations are not implemented; implement in Tasks 2 and 3
    }

    override suspend fun send(bytes: ByteArray) {
        throw UnsupportedOperationException("iOS transport is not implemented")
    }

    override suspend fun queryStatusByte(typeCode: Byte, timeoutMs: Long): Byte? = null

    override fun close() {}
}
