package com.virtualhub.sdk.concurrency

import com.virtualhub.sdk.api.PrintResult
import com.virtualhub.sdk.transport.TransportClient
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Concurrency actor that serializes print requests through a [Channel] and Coroutine [Mutex],
 * completely eliminating interleaved packet corruption on the socket wire.
 */
class PrintCommandActor(
    private val transport: TransportClient,
    private val scope: CoroutineScope
) {
    private val queue = Channel<PrintJob>(Channel.UNLIMITED)
    private val transmissionMutex = Mutex()
    private val workerJob: Job

    init {
        workerJob = scope.launch(Dispatchers.Default) {
            for (printJob in queue) {
                try {
                    transmissionMutex.withLock {
                        transport.send(printJob.bytes)
                    }
                    printJob.completion.complete(PrintResult.Success(printJob.bytes.size))
                } catch (e: Throwable) {
                    printJob.completion.complete(PrintResult.Failure(e))
                }
            }
        }
    }

    /**
     * Submits a print job into the queue and awaits its atomic transmission.
     */
    suspend fun execute(bytes: ByteArray): PrintResult {
        if (workerJob.isCancelled || !workerJob.isActive) {
            return PrintResult.Failure(IllegalStateException("Print actor is closed"))
        }
        val job = PrintJob(bytes)
        queue.send(job)
        return job.completion.await()
    }

    /**
     * Executes out-of-band status query under the transmission mutex to avoid
     * corrupting active print frames.
     */
    suspend fun <T> withExclusiveAccess(block: suspend () -> T): T {
        return transmissionMutex.withLock {
            block()
        }
    }

    fun close() {
        queue.close()
        workerJob.cancel()
    }
}
