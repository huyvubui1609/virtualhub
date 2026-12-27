package com.virtualhub.sdk

import com.virtualhub.sdk.api.ConnectionOptions
import com.virtualhub.sdk.api.ConnectionState
import com.virtualhub.sdk.transport.WebSocketFrameCodec
import com.virtualhub.sdk.transport.WebSocketTransportClient
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class WebSocketTransportSharedTest {
    @Test
    fun handshakeSendAndStatusLoopback() = runBlocking {
        val server = TestLoopbackServer()
        val handshake = async {
            val request = server.receiveHttpUpgradeRequest()
            server.send(
                ("HTTP/1.1 101 Switching Protocols\r\n" +
                    "Upgrade: websocket\r\n" +
                    "Connection: Upgrade\r\n" +
                    "Sec-WebSocket-Accept: ignored\r\n\r\n").encodeToByteArray()
            )
            request
        }
        val transport = WebSocketTransportClient(
            "ws://127.0.0.1:${server.port}/ws",
            ConnectionOptions(connectTimeoutMs = 1_000L, readTimeoutMs = 1_000L, maxReconnectAttempts = 0),
            this
        )

        try {
            transport.connect()
            val request = handshake.await()
            val requestText = request.decodeToString()
            assertTrue(requestText.contains("GET /ws HTTP/1.1"))
            assertTrue(requestText.contains("Upgrade: websocket"))
            assertTrue(requestText.contains("Sec-WebSocket-Key"))

            withTimeout(1_000L) {
                transport.connectionState.first { it is ConnectionState.Connected }
            }

            val payload = "ESC/POS_TEST".encodeToByteArray()
            transport.send(payload)
            val frameBytes = server.receiveExact(2 + 4 + payload.size)
            assertEquals(0x82, frameBytes[0].toInt() and 0xFF)
            assertTrue((frameBytes[1].toInt() and 0x80) != 0)

            val maskedPayload = ByteArray(payload.size)
            val maskKey = frameBytes.copyOfRange(2, 6)
            frameBytes.copyInto(maskedPayload, 0, 6, 6 + payload.size)
            val unmasked = ByteArray(payload.size) { index ->
                (maskedPayload[index].toInt() xor maskKey[index % 4].toInt()).toByte()
            }
            assertEquals(payload.toList(), unmasked.toList())

            val reply = async {
                val requestBytes = server.receiveExact(9)
                val maskKey = requestBytes.copyOfRange(2, 6)
                val unmasked = ByteArray(3) { index ->
                    (requestBytes[6 + index].toInt() xor maskKey[index % 4].toInt()).toByte()
                }
                assertEquals(byteArrayOf(0x10, 0x04, 0x01).toList(), unmasked.toList())
                server.send(WebSocketFrameCodec.encodeFrame(byteArrayOf(0x12)))
                requestBytes
            }
            val status = transport.queryStatusByte(0x01, 1_000L)
            reply.await()
            assertNotNull(status)
            assertEquals(0x12.toByte(), status)
        } finally {
            transport.close()
            server.close()
        }
    }
}
