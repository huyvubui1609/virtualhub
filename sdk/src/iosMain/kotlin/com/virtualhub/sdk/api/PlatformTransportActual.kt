package com.virtualhub.sdk.api

import com.virtualhub.sdk.transport.StubTransportClient
import com.virtualhub.sdk.transport.TransportClient
import kotlinx.coroutines.CoroutineScope

actual fun createTcpTransport(
    host: String,
    port: Int,
    options: ConnectionOptions,
    scope: CoroutineScope
): TransportClient =
    // shortcut: iOS TCP transport is not implemented in Task 1; upgrade to PlatformSocket in Task 2
    StubTransportClient()

actual fun createWebSocketTransport(
    url: String,
    options: ConnectionOptions,
    scope: CoroutineScope
): TransportClient =
    // shortcut: iOS WebSocket transport is not implemented in Task 1; upgrade in Task 3
    StubTransportClient()
