package com.virtualhub.sdk.api

import com.virtualhub.core.telemetry.StatusQueryType
import com.virtualhub.sdk.concurrency.PrintCommandActor
import com.virtualhub.sdk.protocol.ReceiptBuilderImpl
import com.virtualhub.sdk.telemetry.TelemetryPoller
import com.virtualhub.sdk.transport.TcpTransportClient
import com.virtualhub.sdk.transport.TransportClient
import com.virtualhub.sdk.transport.WebSocketTransportClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/**
 * Production implementation of [VirtualHubPrinter], orchestrating the fluent DSL builder,
 * atomic command actor queue, low-latency transport, and out-of-band telemetry polling.
 */
class VirtualHubPrinterImpl internal constructor(
    private val transport: TransportClient,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
) : VirtualHubPrinter {

    private val actor = PrintCommandActor(transport, scope)
    private val telemetry = TelemetryPoller(transport, actor)

    override val connectionState: StateFlow<ConnectionState> = transport.connectionState
    override val printerStatus: StateFlow<PrinterStatus> = telemetry.printerStatus

    init {
        // Observe connection state changes to automatically update telemetry
        scope.launch {
            transport.connectionState.collectLatest { state ->
                val isConnected = state is ConnectionState.Connected
                telemetry.updateConnectionState(isConnected)
            }
        }
        // Initiate background connection
        scope.launch {
            try {
                transport.connect()
            } catch (_: Exception) {}
        }
    }

    override suspend fun print(block: ReceiptBuilder.() -> Unit): PrintResult {
        val builder = ReceiptBuilderImpl()
        builder.block()
        val bytes = builder.toByteArray()
        if (bytes.isEmpty()) {
            return PrintResult.Success(0)
        }
        return actor.execute(bytes)
    }

    override suspend fun queryStatus(type: StatusQueryType): HardwareStatus {
        return telemetry.queryStatus(type)
    }

    override fun close() {
        actor.close()
        transport.close()
        scope.cancel()
    }

    companion object {
        fun createTcp(
            host: String,
            port: Int = 9100,
            options: ConnectionOptions = ConnectionOptions.DEFAULT
        ): VirtualHubPrinter {
            val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
            val transport = TcpTransportClient(host, port, options, scope)
            return VirtualHubPrinterImpl(transport, scope)
        }

        fun createWebSocket(
            url: String,
            options: ConnectionOptions = ConnectionOptions.DEFAULT
        ): VirtualHubPrinter {
            val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
            val transport = WebSocketTransportClient(url, options, scope)
            return VirtualHubPrinterImpl(transport, scope)
        }
    }
}
