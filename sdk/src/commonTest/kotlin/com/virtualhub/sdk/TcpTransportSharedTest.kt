package com.virtualhub.sdk

import com.virtualhub.sdk.api.ConnectionOptions
import com.virtualhub.sdk.api.ConnectionState
import com.virtualhub.sdk.api.PrintResult
import com.virtualhub.sdk.concurrency.PrintCommandActor
import com.virtualhub.sdk.transport.TcpTransportClient
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class TcpTransportSharedTest {

    @Test
    fun sendsBytesToLoopbackServer(): Unit = runBlocking {
        val server = TestLoopbackServer()
        val receive = async { server.receiveExact(16) }
        val transport = TcpTransportClient(
            "127.0.0.1",
            server.port,
            ConnectionOptions(connectTimeoutMs = 1_000L, readTimeoutMs = 1_000L, maxReconnectAttempts = 0),
            this
        )
        try {
            transport.connect()
            withTimeout(1_000L) {
                transport.connectionState.first { it is ConnectionState.Connected }
            }
            transport.send("0123456789ABCDEF".encodeToByteArray())
            assertEquals("0123456789ABCDEF", receive.await().decodeToString())
        } finally {
            transport.close()
            server.close()
        }
    }

    @Test
    fun concurrentJobsRemainUninterleaved(): Unit = runBlocking {
        val server = TestLoopbackServer()
        val payloads = (1..20).map { id ->
            "START_$id|receipt-$id|END_$id\n".encodeToByteArray()
        }
        val expectedSize = payloads.sumOf { it.size }
        val receive = async { server.receiveExact(expectedSize) }
        val transport = TcpTransportClient(
            "127.0.0.1",
            server.port,
            ConnectionOptions(connectTimeoutMs = 1_000L, readTimeoutMs = 1_000L, maxReconnectAttempts = 0),
            this
        )
        val actor = PrintCommandActor(transport, this)
        try {
            transport.connect()
            withTimeout(1_000L) {
                transport.connectionState.first { it is ConnectionState.Connected }
            }
            val results = payloads.map { payload ->
                async { actor.execute(payload) }
            }.awaitAll()
            results.forEach { assertIs<PrintResult.Success>(it) }

            val stream = receive.await().decodeToString()
            for (id in 1..20) {
                assertTrue(stream.contains("START_$id|"))
                assertTrue(stream.contains("|END_$id\n"))
            }
            assertEquals(20, Regex("START_").findAll(stream).count())
            assertEquals(20, Regex("END_").findAll(stream).count())
        } finally {
            actor.close()
            transport.close()
            server.close()
        }
    }

    @Test
    fun dleEotStatusReplyIsReceived(): Unit = runBlocking {
        val server = TestLoopbackServer()
        val reply = async { server.receiveStatusRequestAndReply(0x12) }
        val transport = TcpTransportClient(
            "127.0.0.1",
            server.port,
            ConnectionOptions(connectTimeoutMs = 1_000L, readTimeoutMs = 1_000L, maxReconnectAttempts = 0),
            this
        )
        try {
            transport.connect()
            withTimeout(1_000L) {
                transport.connectionState.first { it is ConnectionState.Connected }
            }
            val status = transport.queryStatusByte(0x01, 1_000L)
            val request = reply.await()
            assertEquals(byteArrayOf(0x10, 0x04, 0x01).toList(), request.toList())
            assertEquals(0x12.toByte(), status)
        } finally {
            transport.close()
            server.close()
        }
    }

    @Test
    fun connectTimeoutSurfacesError(): Unit = runBlocking {
        val server = TestLoopbackServer()
        val closedPort = server.port
        server.close()
        val transport = TcpTransportClient(
            "127.0.0.1",
            closedPort,
            ConnectionOptions(connectTimeoutMs = 100L, readTimeoutMs = 100L, maxReconnectAttempts = 0),
            this
        )
        transport.connect()
        withTimeout(1_000L) {
            transport.connectionState.first { it is ConnectionState.Error }
        }
        transport.close()
    }

    @Test
    fun peerDisconnectSurfacesPrintFailure(): Unit = runBlocking {
        val server = TestLoopbackServer()
        val receive = async { server.receiveExact(8) }
        val transport = TcpTransportClient(
            "127.0.0.1",
            server.port,
            ConnectionOptions(connectTimeoutMs = 1_000L, readTimeoutMs = 1_000L, maxReconnectAttempts = 0),
            this
        )
        val actor = PrintCommandActor(transport, this)
        try {
            transport.connect()
            withTimeout(1_000L) {
                transport.connectionState.first { it is ConnectionState.Connected }
            }
            val first = actor.execute("ABCDEFGH".encodeToByteArray())
            assertIs<PrintResult.Success>(first)
            receive.await()
            server.closePeer()

            val status = transport.queryStatusByte(0x01, 250L)
            assertEquals(null, status)
            assertTrue(transport.connectionState.value is ConnectionState.Error)
        } finally {
            actor.close()
            transport.close()
            server.close()
        }
    }
}
