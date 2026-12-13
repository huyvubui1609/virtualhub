package com.virtualhub.studio.server

import com.virtualhub.core.ast.CutPaperNode
import com.virtualhub.core.ast.PrintNode
import com.virtualhub.core.ast.TextNode
import com.virtualhub.core.fsm.BytecodeFsm
import com.virtualhub.core.telemetry.HardwareState
import java.io.InputStream
import java.io.OutputStream
import java.net.Socket
import java.nio.ByteBuffer
import java.nio.channels.SocketChannel
import java.security.MessageDigest
import java.util.Base64
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.test.*

class ServerTest {

    @Test
    fun testTcpServerReceivesBytesAndAnswersDleEot() {
        val receivedNodes = CopyOnWriteArrayList<PrintNode>()
        val hardwareState = HardwareState(drawerOpen = true, coverOpen = false)

        val server = TcpPrinterServer(
            port = 0, // Dynamic port
            fsmFactory = { channel ->
                val fsm = BytecodeFsm(hardwareState = hardwareState)
                fsm.onNode = { node -> receivedNodes.add(node) }
                fsm.onTelemetry = { _, statusByte ->
                    try {
                        channel.write(ByteBuffer.wrap(byteArrayOf(statusByte)))
                    } catch (ignored: Exception) {}
                }
                fsm
            }
        )

        // Find available port
        val testPort = 19100
        val s = TcpPrinterServer(
            port = testPort,
            fsmFactory = { channel ->
                val fsm = BytecodeFsm(hardwareState = hardwareState)
                fsm.onNode = { node -> receivedNodes.add(node) }
                fsm.onTelemetry = { _, statusByte ->
                    try {
                        channel.write(ByteBuffer.wrap(byteArrayOf(statusByte)))
                    } catch (ignored: Exception) {}
                }
                fsm
            }
        )
        s.start()

        try {
            Thread.sleep(100)
            val client = Socket("127.0.0.1", testPort)
            val out = client.getOutputStream()
            val inp = client.getInputStream()

            // 1. Send DLE EOT 1 (0x10 0x04 0x01)
            val startTime = System.nanoTime()
            out.write(byteArrayOf(0x10, 0x04, 0x01))
            out.flush()

            val statusByte = inp.read()
            val latencyMs = (System.nanoTime() - startTime) / 1_000_000.0

            assertTrue(statusByte != -1, "Should receive status byte")
            // drawerOpen should set bit 2 (0x04) in base status 0x12 -> 0x16
            assertEquals(0x16, statusByte)
            println("DLE EOT response latency: $latencyMs ms")

            // 2. Send Print Text and Cut: "Hello VirtualHub\n" + GS V 0
            val printStream = "Hello VirtualHub\n".toByteArray(Charsets.US_ASCII) + byteArrayOf(0x1D, 0x56, 0x00)
            out.write(printStream)
            out.flush()

            Thread.sleep(150)
            client.close()

            assertTrue(receivedNodes.any { it is TextNode && it.text.contains("Hello VirtualHub") }, "Must emit TextNode")
            assertTrue(receivedNodes.any { it is CutPaperNode }, "Must emit CutPaperNode")
        } finally {
            s.close()
        }
    }

    @Test
    fun testWebSocketServerHandshakeAndFrames() {
        val testPort = 19101
        val receivedNodes = CopyOnWriteArrayList<PrintNode>()

        val wsServer = WebSocketPrinterServer(
            port = testPort,
            onTextCommand = { cmd, _ ->
                if (cmd.contains("get_status")) """{"status":"ready"}""" else null
            },
            fsmFactory = {
                val fsm = BytecodeFsm()
                fsm.onNode = { receivedNodes.add(it) }
                fsm
            }
        )
        wsServer.start()

        try {
            Thread.sleep(100)
            val client = Socket("127.0.0.1", testPort)
            val out = client.getOutputStream()
            val inp = client.getInputStream()

            // 1. Handshake
            val key = "dGhlIHNhbXBsZSBub25jZQ=="
            val handshakeReq = "GET /printer HTTP/1.1\r\n" +
                "Host: localhost:$testPort\r\n" +
                "Upgrade: websocket\r\n" +
                "Connection: Upgrade\r\n" +
                "Sec-WebSocket-Key: $key\r\n" +
                "Sec-WebSocket-Version: 13\r\n\r\n"

            out.write(handshakeReq.toByteArray(Charsets.UTF_8))
            out.flush()

            val responseBuf = ByteArray(1024)
            val readLen = inp.read(responseBuf)
            val handshakeResp = String(responseBuf, 0, readLen, Charsets.UTF_8)

            assertTrue(handshakeResp.contains("101 Switching Protocols"))
            assertTrue(handshakeResp.contains("Sec-WebSocket-Accept:"))

            // 2. Send Binary Frame (Opcode 0x02) with Mask: "Receipt\n"
            val textBytes = "Receipt\n".toByteArray(Charsets.US_ASCII)
            val mask = byteArrayOf(0x12, 0x34, 0x56, 0x78)
            val maskedPayload = ByteArray(textBytes.size) { i ->
                (textBytes[i].toInt() xor mask[i % 4].toInt()).toByte()
            }

            val frameHeader = byteArrayOf(
                (0x80 or 0x02).toByte(), // FIN + Binary opcode
                (0x80 or textBytes.size).toByte() // MASK=1 + len
            )
            out.write(frameHeader)
            out.write(mask)
            out.write(maskedPayload)
            out.flush()

            Thread.sleep(150)
            client.close()

            assertTrue(receivedNodes.any { it is TextNode && it.text.contains("Receipt") })
        } finally {
            wsServer.close()
        }
    }
}
