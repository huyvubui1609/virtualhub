@file:Suppress("EXPECT_ACTUAL_CLASSIFIERS_ARE_IN_BETA")

package com.virtualhub.sdk

expect class TestLoopbackServer() {
    val port: Int
    suspend fun receiveExact(byteCount: Int): ByteArray
    suspend fun receiveStatusRequestAndReply(status: Byte): ByteArray
    suspend fun closePeer()
    suspend fun close()
}
