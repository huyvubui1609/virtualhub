package com.virtualhub.studio.server

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.virtualhub.core.ast.*
import com.virtualhub.core.fsm.BytecodeFsm
import com.virtualhub.core.telemetry.HardwareState
import com.virtualhub.studio.audio.AudioPipeline
import com.virtualhub.studio.canvas.PaperWidth
import com.virtualhub.studio.canvas.ThermalRollModel
import com.virtualhub.studio.drawer.CashDrawerController
import com.virtualhub.studio.mdns.MdnsBroadcaster
import java.nio.ByteBuffer
import java.nio.channels.SocketChannel

data class HexLogLine(
    val offset: Long,
    val hexString: String,
    val asciiString: String
)

/**
 * Central orchestrator for the VirtualHub Peripheral Studio.
 * Bridges network servers, hardware state, audio synthesis, and the Skia visual roll canvas.
 */
class StudioEngine(
    val tcpPort: Int = 9100,
    val wsPort: Int = 9101,
    val isHeadless: Boolean = false
) : AutoCloseable {

    val audioPipeline = AudioPipeline()
    val rollModel = ThermalRollModel(PaperWidth.WIDTH_80MM)

    var hardwareState by mutableStateOf(HardwareState.DEFAULT_READY)
        private set

    val drawerController = CashDrawerController(audioPipeline) { isOpen ->
        updateHardwareState { copy(drawerOpen = isOpen) }
    }

    var totalBytesCount by mutableStateOf(0L)
        private set
    var activeClientIp by mutableStateOf("Ready (Listening)")
        private set

    val hexLogs = mutableStateListOf<HexLogLine>()
    private var hexOffsetCounter = 0L

    val tcpServer: TcpPrinterServer
    val wsServer: WebSocketPrinterServer
    val mdnsBroadcaster: MdnsBroadcaster

    init {
        tcpServer = TcpPrinterServer(
            port = tcpPort,
            onBytesReceived = { bytes, clientAddress ->
                onIncomingBytes(bytes, clientAddress)
            },
            fsmFactory = { channel -> createFsm(channel) }
        )

        wsServer = WebSocketPrinterServer(
            port = wsPort,
            onBytesReceived = { bytes, clientAddress ->
                onIncomingBytes(bytes, clientAddress)
            },
            onTextCommand = { command, _ -> handleJsonRpcCommand(command) },
            fsmFactory = { channel -> createFsm(channel) }
        )

        mdnsBroadcaster = MdnsBroadcaster(servicePort = tcpPort)
    }

    fun start() {
        tcpServer.start()
        wsServer.start()
        mdnsBroadcaster.start()
    }

    private fun createFsm(clientChannel: SocketChannel): BytecodeFsm {
        val fsm = BytecodeFsm(hardwareState = hardwareState)
        fsm.onNode = { node ->
            handlePrintNode(node)
        }
        fsm.onTelemetry = { _, statusByte ->
            try {
                // Out-of-band telemetry write: response in < 2ms
                clientChannel.write(ByteBuffer.wrap(byteArrayOf(statusByte)))
            } catch (ignored: Exception) {}
        }
        return fsm
    }

    @Synchronized
    private fun onIncomingBytes(bytes: ByteArray, clientAddress: String) {
        totalBytesCount += bytes.size
        activeClientIp = clientAddress

        // Format and append to Hex Log (limit to recent 400 entries)
        var i = 0
        while (i < bytes.size) {
            val chunkSize = minOf(16, bytes.size - i)
            val chunk = bytes.copyOfRange(i, i + chunkSize)

            val hexPart = StringBuilder()
            val asciiPart = StringBuilder()

            for (b in chunk) {
                hexPart.append(String.format("%02X ", b))
                val c = (b.toInt() and 0xFF).toChar()
                if (c in ' '..'~') {
                    asciiPart.append(c)
                } else {
                    asciiPart.append('.')
                }
            }

            // Pad hex part if less than 16 bytes
            while (hexPart.length < 48) {
                hexPart.append("   ")
            }

            if (hexLogs.size > 400) {
                hexLogs.removeAt(0)
            }
            hexLogs.add(
                HexLogLine(
                    offset = hexOffsetCounter,
                    hexString = hexPart.toString().trimEnd(),
                    asciiString = asciiPart.toString()
                )
            )

            hexOffsetCounter += chunkSize
            i += chunkSize
        }
    }

    private fun handlePrintNode(node: PrintNode) {
        when (node) {
            is CutPaperNode -> {
                audioPipeline.playCutter()
                rollModel.addNode(node)
            }
            is DrawerPulseNode -> {
                drawerController.kick(node.onTimeMs)
            }
            is ResetPrinterNode -> {
                rollModel.reset()
            }
            else -> {
                rollModel.addNode(node)
            }
        }
    }

    private fun handleJsonRpcCommand(command: String): String {
        return when {
            command.contains("get_status") -> {
                """{"jsonrpc":"2.0","result":{"online":${!hardwareState.offline},"coverOpen":${hardwareState.coverOpen},"paperOut":${hardwareState.paperOut},"drawerOpen":${hardwareState.drawerOpen}}}"""
            }
            command.contains("cover_open") -> {
                setCoverOpen(true)
                """{"jsonrpc":"2.0","result":"ok"}"""
            }
            command.contains("cover_close") -> {
                setCoverOpen(false)
                """{"jsonrpc":"2.0","result":"ok"}"""
            }
            command.contains("paper_out") -> {
                setPaperOut(true)
                """{"jsonrpc":"2.0","result":"ok"}"""
            }
            command.contains("paper_load") -> {
                setPaperOut(false)
                """{"jsonrpc":"2.0","result":"ok"}"""
            }
            command.contains("reset") -> {
                rollModel.reset()
                """{"jsonrpc":"2.0","result":"reset_ok"}"""
            }
            else -> """{"jsonrpc":"2.0","result":"acknowledged"}"""
        }
    }

    // --- Hardware Fault Injector Methods ---

    fun setCoverOpen(open: Boolean) {
        updateHardwareState { copy(coverOpen = open, errorCondition = open) }
        if (open) audioPipeline.playAlarm()
    }

    fun setPaperOut(out: Boolean) {
        updateHardwareState { copy(paperOut = out, errorCondition = out) }
        if (out) audioPipeline.playAlarm()
    }

    fun setPaperNearEnd(nearEnd: Boolean) {
        updateHardwareState { copy(paperNearEnd = nearEnd) }
    }

    fun setOffline(offline: Boolean) {
        updateHardwareState { copy(offline = offline) }
    }

    fun feedPaper(lines: Int = 3) {
        rollModel.addNode(LineFeedNode(lines))
    }

    fun cutPaper(partial: Boolean = false) {
        audioPipeline.playCutter()
        rollModel.addNode(CutPaperNode(isPartial = partial, feedDots = 0))
    }

    fun kickDrawer() {
        drawerController.kick()
    }

    fun clearRoll() {
        rollModel.reset()
    }

    fun clearHexLogs() {
        hexLogs.clear()
        hexOffsetCounter = 0L
    }

    fun togglePaperWidth() {
        val newWidth = if (rollModel.paperWidth == PaperWidth.WIDTH_80MM) {
            PaperWidth.WIDTH_58MM
        } else {
            PaperWidth.WIDTH_80MM
        }
        rollModel.paperWidth = newWidth
    }

    private fun updateHardwareState(updater: HardwareState.() -> HardwareState) {
        val newState = updater(hardwareState)
        hardwareState = newState
        // Propagate updated state to all active client FSMs
        for ((_, fsm) in tcpServer.activeConnections) {
            fsm.hardwareState = newState
        }
    }

    override fun close() {
        tcpServer.close()
        wsServer.close()
        mdnsBroadcaster.close()
        audioPipeline.close()
    }
}
