package com.virtualhub.sdk

import com.virtualhub.sdk.api.ConnectionOptions
import com.virtualhub.sdk.api.ConnectionState
import com.virtualhub.sdk.transport.WebSocketTransportClient
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import java.net.InetSocketAddress
import java.nio.ByteBuffer
import java.nio.channels.ServerSocketChannel
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.test.*

class WebSocketTransportTest {

    @Test
    fun testWebSocketHandshakeAndMaskedBinaryFrame() = runBlocking {
        val serverChannel = ServerSocketChannel.open()
        serverChannel.bind(InetSocketAddress("127.0.0.1", 0))
        val port = (serverChannel.localAddress as InetSocketAddress).port
        val isRunning = AtomicBoolean(true)

        val receivedBinaryPayload = java.util.concurrent.atomic.AtomicReference<ByteArray>()

        val serverThread = Thread {
            try {
                val client = serverChannel.accept()
                val buf = ByteBuffer.allocate(4096)

                // Read HTTP Upgrade Handshake
                val readN = client.read(buf)
                if (readN > 0) {
                    buf.flip()
                    val req = ByteArray(buf.remaining())
                    buf.get(req)
                    val reqStr = String(req, Charsets.US_ASCII)

                    assertTrue(reqStr.contains("Upgrade: websocket"))
                    assertTrue(reqStr.contains("Sec-WebSocket-Key"))

                    // Send HTTP 101 Response
                    val response = "HTTP/1.1 101 Switching Protocols\r\n" +
                            "Upgrade: websocket\r\n" +
                            "Connection: Upgrade\r\n" +
                            "Sec-WebSocket-Accept: s3pPLMBiTxaQ9kYGzzhZRbK+xOo=\r\n\r\n"
                    client.write(ByteBuffer.wrap(response.toByteArray(Charsets.US_ASCII)))

                    // Read Masked Binary Frame from Client
                    val frameBuf = ByteBuffer.allocate(1024)
                    val fn = client.read(frameBuf)
                    if (fn >= 6) {
                        frameBuf.flip()
                        val b0 = frameBuf.get().toInt() and 0xFF
                        val b1 = frameBuf.get().toInt() and 0xFF

                        assertEquals(0x82, b0, "Must be FIN=1, Opcode=0x02 (Binary)")
                        assertTrue((b1 and 0x80) != 0, "Client frame MUST be masked")

                        val payloadLen = b1 and 0x7F
                        val maskKey = ByteArray(4)
                        frameBuf.get(maskKey)

                        val payload = ByteArray(payloadLen)
                        frameBuf.get(payload)

                        // Unmask payload
                        for (i in payload.indices) {
                            payload[i] = (payload[i].toInt() xor maskKey[i % 4].toInt()).toByte()
                        }
                        receivedBinaryPayload.set(payload)

                        // Send unmasked response frame back to client (1 byte status = 0x12)
                        val respFrame = byteArrayOf(0x82.toByte(), 0x01.toByte(), 0x12.toByte())
                        client.write(ByteBuffer.wrap(respFrame))
                    }
                }
                while (isRunning.get()) {
                    Thread.sleep(50)
                }
                client.close()
            } catch (_: Exception) {}
        }
        serverThread.start()

        try {
            val options = ConnectionOptions(connectTimeoutMs = 3000L, readTimeoutMs = 3000L)
            val wsClient = WebSocketTransportClient("ws://127.0.0.1:$port/ws", options, this)

            wsClient.connect()
            withTimeout(3000L) {
                wsClient.connectionState.first { it is ConnectionState.Connected }
            }

            // Send binary packet
            val testBytes = "ESC/POS_TEST_PACKET".toByteArray(Charsets.UTF_8)
            wsClient.send(testBytes)

            Thread.sleep(150)
            val received = receivedBinaryPayload.get()
            assertNotNull(received, "Server should receive unmasked binary payload")
            assertEquals("ESC/POS_TEST_PACKET", String(received, Charsets.UTF_8))

            // Query status byte
            val statusByte = wsClient.queryStatusByte(1)
            assertEquals(0x12.toByte(), statusByte)

            wsClient.close()
            assertEquals(ConnectionState.Disconnected, wsClient.connectionState.value)
        } finally {
            isRunning.set(false)
            serverChannel.close()
            serverThread.interrupt()
        }
    }
}
