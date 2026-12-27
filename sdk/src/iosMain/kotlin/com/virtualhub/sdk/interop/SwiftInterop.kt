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
