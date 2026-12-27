package com.virtualhub.sdk.concurrency

import com.virtualhub.sdk.api.PrintResult
import kotlinx.coroutines.CompletableDeferred

/**
 * Encapsulates an atomic print job payload with a completion callback.
 */
data class PrintJob(
    val bytes: ByteArray,
    val completion: CompletableDeferred<PrintResult> = CompletableDeferred()
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is PrintJob) return false
        if (!bytes.contentEquals(other.bytes)) return false
        return completion == other.completion
    }

    override fun hashCode(): Int {
        var result = bytes.contentHashCode()
        result = 31 * result + completion.hashCode()
        return result
    }
}
