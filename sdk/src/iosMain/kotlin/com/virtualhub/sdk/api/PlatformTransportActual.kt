package com.virtualhub.sdk.api

import com.virtualhub.sdk.transport.WebSocketTransportClient
import com.virtualhub.sdk.transport.TcpTransportClient
import com.virtualhub.sdk.transport.TransportClient
import kotlinx.coroutines.CoroutineScope

actual fun createTcpTransport(
    host: String,
    port: Int,
    options: ConnectionOptions,
    scope: CoroutineScope
): TransportClient =
    TcpTransportClient(host, port, options, scope)

actual fun createWebSocketTransport(
    url: String,
    options: ConnectionOptions,
    scope: CoroutineScope
): TransportClient =
    WebSocketTransportClient(url, options, scope)
