package com.virtualhub.sdk

import com.virtualhub.core.ast.*
import com.virtualhub.core.fsm.BytecodeFsm
import com.virtualhub.core.telemetry.HardwareState
import com.virtualhub.core.telemetry.StatusQueryType
import com.virtualhub.sdk.api.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import java.net.InetSocketAddress
import java.nio.ByteBuffer
import java.nio.channels.ServerSocketChannel
import java.nio.channels.SocketChannel
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.test.*

class LoopbackIntegrationTest {

    @Test
    fun testCompleteLoopbackCycle() = runBlocking {
        val receivedNodes = CopyOnWriteArrayList<PrintNode>()
        val hardwareState = HardwareState(drawerOpen = true, offline = false)
        val isServerRunning = AtomicBoolean(true)

        // Bind server to an ephemeral local port
        val serverChannel = ServerSocketChannel.open()
        serverChannel.bind(InetSocketAddress("127.0.0.1", 0))
        val port = (serverChannel.localAddress as InetSocketAddress).port

        // Server worker thread handling non-blocking / blocking socket I/O
        val serverThread = Thread {
            try {
                val client = serverChannel.accept()
                val fsm = BytecodeFsm(hardwareState = hardwareState)
                fsm.onNode = { node -> receivedNodes.add(node) }
                fsm.onTelemetry = { _, statusByte ->
                    try {
                        client.write(ByteBuffer.wrap(byteArrayOf(statusByte)))
                    } catch (_: Exception) {}
                }

                val buf = ByteBuffer.allocate(1024)
                while (isServerRunning.get()) {
                    buf.clear()
                    val n = client.read(buf)
                    if (n < 0) break
                    buf.flip()
                    val receivedBytes = ByteArray(buf.remaining())
                    buf.get(receivedBytes)
                    fsm.consume(receivedBytes)
                    fsm.flushText()
                }
                client.close()
            } catch (_: Exception) {
            }
        }
        serverThread.start()

        try {
            // 1. Connect via VirtualHubPrinter.tcp()
            val options = ConnectionOptions(connectTimeoutMs = 3000L, readTimeoutMs = 3000L)
            val printer = VirtualHubPrinter.tcp("127.0.0.1", port, options)

            // Wait until Connected
            withTimeout(3000L) {
                printer.connectionState.first { it is ConnectionState.Connected }
            }

            // 2. Query status out-of-band via DLE EOT
            val status = printer.queryStatus(StatusQueryType.PRINTER_STATUS)
            assertTrue(status.drawerOpen, "Status should report drawerOpen = true")
            assertFalse(status.isOffline, "Status should report isOffline = false")

            // 3. Print complete receipt using fluent DSL
            val printResult = printer.print {
                initialize()
                    .align(Alignment.CENTER)
                    .textLine("VIRTUALHUB STORE #42", TextStyle(bold = true))
                    .twoColumnRow("Item A", "$10.00")
                    .twoColumnRow("Tax (8%)", "$0.80")
                    .horizontalRule('-', 32)
                    .twoColumnRow("Total", "$10.80", rightStyle = TextStyle(bold = true))
                    .feed(1)
                    .cut(partial = false, feedBeforeCutDots = 20)
            }

            assertTrue(printResult is PrintResult.Success, "Print job must succeed")
            assertTrue((printResult as PrintResult.Success).bytesSent > 0, "Bytes sent must be > 0")

            // Wait briefly for FSM to process nodes
            Thread.sleep(150)

            // 4. Verify received AST nodes on the server side
            assertTrue(receivedNodes.any { it is ResetPrinterNode }, "Server should receive ResetPrinterNode")
            assertTrue(receivedNodes.any { it is AlignmentNode && it.alignment == Alignment.CENTER }, "Server should receive AlignmentNode")
            assertTrue(receivedNodes.any { it is TextNode && it.text.contains("VIRTUALHUB STORE") }, "Server should receive header text")
            assertTrue(receivedNodes.any { it is TextNode && it.text.contains("Total") }, "Server should receive Total line")
            assertTrue(receivedNodes.any { it is CutPaperNode && it.feedDots == 20 }, "Server should receive CutPaperNode with feedDots=20")

            // 5. Clean disconnect
            printer.close()
            assertEquals(ConnectionState.Disconnected, printer.connectionState.value)

        } finally {
            isServerRunning.set(false)
            serverChannel.close()
            serverThread.interrupt()
        }
    }
}
