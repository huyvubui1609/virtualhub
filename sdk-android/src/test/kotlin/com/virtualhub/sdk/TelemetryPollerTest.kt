package com.virtualhub.sdk

import com.virtualhub.core.telemetry.HardwareState
import com.virtualhub.core.telemetry.StatusQueryType
import com.virtualhub.core.telemetry.StatusTelemetry
import com.virtualhub.sdk.api.ConnectionState
import com.virtualhub.sdk.api.HardwareStatus
import com.virtualhub.sdk.concurrency.PrintCommandActor
import com.virtualhub.sdk.telemetry.TelemetryPoller
import com.virtualhub.sdk.transport.TransportClient
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.runBlocking
import kotlin.test.*

class TelemetryPollerTest {

    private class MockStatusTransport(var responseByte: Byte = 0x12) : TransportClient {
        private val _state = MutableStateFlow<ConnectionState>(ConnectionState.Connected("127.0.0.1", 9100))
        override val connectionState: StateFlow<ConnectionState> = _state

        override suspend fun connect() {}
        override suspend fun send(bytes: ByteArray) {}
        override suspend fun queryStatusByte(typeCode: Byte, timeoutMs: Long): Byte? = responseByte
        override fun close() {}
    }

    @Test
    fun testParseHardwareStatusBits() {
        // 1. Printer status: Drawer open (bit 2) and offline (bit 3)
        val state1 = HardwareState(drawerOpen = true, offline = true)
        val byte1 = StatusTelemetry.generateStatusByte(StatusQueryType.PRINTER_STATUS, state1)
        val status1 = TelemetryPoller.parseHardwareStatus(StatusQueryType.PRINTER_STATUS, byte1)
        assertTrue(status1.drawerOpen, "Drawer should be open")
        assertTrue(status1.isOffline, "Should be offline")

        // 2. Offline status: Cover open (bit 2) and paper out (bit 5)
        val state2 = HardwareState(coverOpen = true, paperOut = true)
        val byte2 = StatusTelemetry.generateStatusByte(StatusQueryType.OFFLINE_STATUS, state2)
        val status2 = TelemetryPoller.parseHardwareStatus(StatusQueryType.OFFLINE_STATUS, byte2)
        assertTrue(status2.coverOpen, "Cover should be open")
        assertTrue(status2.paperOut, "Paper should be out")

        // 3. Paper sensor status: Paper near end (bits 2,3) and paper out (bits 5,6)
        val state3 = HardwareState(paperNearEnd = true, paperOut = true)
        val byte3 = StatusTelemetry.generateStatusByte(StatusQueryType.PAPER_SENSOR_STATUS, state3)
        val status3 = TelemetryPoller.parseHardwareStatus(StatusQueryType.PAPER_SENSOR_STATUS, byte3)
        assertTrue(status3.paperNearEnd, "Paper should be near end")
        assertTrue(status3.paperOut, "Paper should be out")
    }

    @Test
    fun testTelemetryPollerQueriesAndUpdatesStateFlow() = runBlocking {
        val mockTransport = MockStatusTransport()
        val actor = PrintCommandActor(mockTransport, this)
        val poller = TelemetryPoller(mockTransport, actor)

        // Set response byte for cover open and paper out
        val state = HardwareState(coverOpen = true, paperOut = true)
        mockTransport.responseByte = StatusTelemetry.generateStatusByte(StatusQueryType.OFFLINE_STATUS, state)

        val result = poller.queryStatus(StatusQueryType.OFFLINE_STATUS)
        assertTrue(result.coverOpen)
        assertTrue(result.paperOut)

        val livePrinterStatus = poller.printerStatus.value
        assertTrue(livePrinterStatus.coverOpen)
        assertTrue(livePrinterStatus.paperOut)

        actor.close()
    }
}
