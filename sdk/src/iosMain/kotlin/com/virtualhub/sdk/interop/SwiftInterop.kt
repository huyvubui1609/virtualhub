package com.virtualhub.sdk.interop

import com.virtualhub.sdk.api.PrintResult
import com.virtualhub.sdk.api.ReceiptBuilder
import com.virtualhub.sdk.api.VirtualHubPrinter
import com.virtualhub.sdk.discovery.DiscoveredPrinter
import com.virtualhub.sdk.discovery.PrinterDiscovery
import com.virtualhub.sdk.protocol.ReceiptBuilderImpl
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

class FlowWatchHandle(private val job: Job) {
    val isActive: Boolean
        get() = job.isActive

    fun cancel() {
        job.cancel()
    }
}

fun <T> StateFlow<T>.watch(onEach: (T) -> Unit): FlowWatchHandle {
    val scope = CoroutineScope(Dispatchers.Main)
    val job = scope.launch {
        collect { value -> onEach(value) }
    }
    return FlowWatchHandle(job)
}

fun createReceiptBuilder(paperWidthMm: Int = 80, dpi: Int = 203): ReceiptBuilder =
    ReceiptBuilderImpl(paperWidthMm, dpi)

suspend fun VirtualHubPrinter.printReceipt(builder: ReceiptBuilder): PrintResult =
    printBytes(builder.build())

fun PrinterDiscovery.watch(onEach: (DiscoveredPrinter) -> Unit): FlowWatchHandle {
    val scope = CoroutineScope(Dispatchers.Main)
    val job = scope.launch {
        discoverPrinters().collect { value -> onEach(value) }
    }
    return FlowWatchHandle(job)
}

/**
 * Swift-friendly helper providing direct access to VirtualHub SDK functionality
 * without requiring protocol companion or extension resolution in Swift.
 */
object VirtualHubSdk {
    fun createTcpPrinter(
        host: String,
        port: Int = 9100,
        options: com.virtualhub.sdk.api.ConnectionOptions = com.virtualhub.sdk.api.ConnectionOptions.DEFAULT
    ): VirtualHubPrinter = VirtualHubPrinter.tcp(host, port, options)

    fun createWebSocketPrinter(
        url: String,
        options: com.virtualhub.sdk.api.ConnectionOptions = com.virtualhub.sdk.api.ConnectionOptions.DEFAULT
    ): VirtualHubPrinter = VirtualHubPrinter.webSocket(url, options)

    fun createReceiptBuilder(paperWidthMm: Int = 80, dpi: Int = 203): ReceiptBuilder =
        ReceiptBuilderImpl(paperWidthMm, dpi)

    suspend fun print(printer: VirtualHubPrinter, builder: ReceiptBuilder): PrintResult =
        printer.printBytes(builder.build())

    fun watchConnectionState(
        printer: VirtualHubPrinter,
        onEach: (com.virtualhub.sdk.api.ConnectionState) -> Unit
    ): FlowWatchHandle = printer.connectionState.watch(onEach)

    fun watchPrinterStatus(
        printer: VirtualHubPrinter,
        onEach: (com.virtualhub.sdk.api.PrinterStatus) -> Unit
    ): FlowWatchHandle = printer.printerStatus.watch(onEach)

    fun watchDiscovery(
        discovery: PrinterDiscovery,
        onEach: (DiscoveredPrinter) -> Unit
    ): FlowWatchHandle = discovery.watch(onEach)

    fun isConnected(state: com.virtualhub.sdk.api.ConnectionState): Boolean =
        state is com.virtualhub.sdk.api.ConnectionState.Connected

    fun isConnecting(state: com.virtualhub.sdk.api.ConnectionState): Boolean =
        state is com.virtualhub.sdk.api.ConnectionState.Connecting

    fun isReconnecting(state: com.virtualhub.sdk.api.ConnectionState): Boolean =
        state is com.virtualhub.sdk.api.ConnectionState.Reconnecting

    fun isError(state: com.virtualhub.sdk.api.ConnectionState): Boolean =
        state is com.virtualhub.sdk.api.ConnectionState.Error

    fun isDisconnected(state: com.virtualhub.sdk.api.ConnectionState): Boolean =
        state is com.virtualhub.sdk.api.ConnectionState.Disconnected

    fun getErrorCause(state: com.virtualhub.sdk.api.ConnectionState): Throwable? =
        (state as? com.virtualhub.sdk.api.ConnectionState.Error)?.cause

    fun isSuccess(result: PrintResult): Boolean = result is PrintResult.Success
    fun getBytesSent(result: PrintResult): Int = (result as? PrintResult.Success)?.bytesSent ?: 0
    fun getFailureError(result: PrintResult): Throwable? = (result as? PrintResult.Failure)?.error

    fun getErrorMessage(throwable: Throwable?): String =
        throwable?.message ?: throwable?.toString() ?: "Unknown error"

    fun addHorizontalRule(
        builder: ReceiptBuilder,
        charString: String = "-",
        length: Int = 32
    ): ReceiptBuilder = builder.horizontalRule(charString.firstOrNull() ?: '-', length)
}
