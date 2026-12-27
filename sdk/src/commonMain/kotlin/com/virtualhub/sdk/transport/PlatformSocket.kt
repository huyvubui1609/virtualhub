@file:Suppress("EXPECT_ACTUAL_CLASSIFIERS_ARE_IN_BETA")

package com.virtualhub.sdk.transport

open class SocketException(message: String, cause: Throwable? = null) : Exception(message, cause)

internal expect class PlatformSocket() {
    suspend fun connect(host: String, port: Int, connectTimeoutMs: Long)
    fun write(bytes: ByteArray)
    fun read(buffer: ByteArray, timeoutMs: Long): Int
    fun setNoDelay(noDelay: Boolean)
    fun close()
    val isOpen: Boolean
}
