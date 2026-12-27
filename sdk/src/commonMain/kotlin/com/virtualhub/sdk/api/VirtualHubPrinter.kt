package com.virtualhub.sdk.api

import com.virtualhub.core.telemetry.StatusQueryType
import kotlinx.coroutines.flow.StateFlow

/**
 * Main entry point for interacting with VirtualHub POS thermal printers.
 * Provides thread-safe, atomic printing and real-time status telemetry.
 */
interface VirtualHubPrinter : AutoCloseable {

    /** Current real-time connectivity lifecycle state. */
    val connectionState: StateFlow<ConnectionState>

    /** Aggregated hardware telemetry state. */
    val printerStatus: StateFlow<PrinterStatus>

    /**
     * Executes a print job constructed via the [ReceiptBuilder] DSL.
     * Guaranteed to be atomic and thread-safe.
     */
    suspend fun print(block: ReceiptBuilder.() -> Unit): PrintResult

    /** Executes an already serialized ESC/POS byte stream. */
    suspend fun printBytes(bytes: ByteArray): PrintResult

    /**
     * Query real-time status immediately out-of-band using DLE EOT.
     */
    suspend fun queryStatus(type: StatusQueryType): HardwareStatus

    /**
     * Disconnects the underlying transport and cancels active jobs.
     */
    override fun close()

    companion object {
        /**
         * Connects to a printer via raw TCP socket (port 9100).
         */
        fun tcp(
            host: String,
            port: Int = 9100,
            options: ConnectionOptions = ConnectionOptions.DEFAULT
        ): VirtualHubPrinter = com.virtualhub.sdk.api.VirtualHubPrinterImpl.createTcp(host, port, options)

        /**
         * Connects to a printer via WebSocket (RFC 6455).
         */
        fun webSocket(
            url: String,
            options: ConnectionOptions = ConnectionOptions.DEFAULT
        ): VirtualHubPrinter = com.virtualhub.sdk.api.VirtualHubPrinterImpl.createWebSocket(url, options)
    }
}
