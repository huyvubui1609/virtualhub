package com.virtualhub.sdk.api

import com.virtualhub.sdk.transport.TransportClient
import kotlinx.coroutines.CoroutineScope

expect fun createTcpTransport(
    host: String,
    port: Int,
    options: ConnectionOptions,
    scope: CoroutineScope
): TransportClient

expect fun createWebSocketTransport(
    url: String,
    options: ConnectionOptions,
    scope: CoroutineScope
): TransportClient
