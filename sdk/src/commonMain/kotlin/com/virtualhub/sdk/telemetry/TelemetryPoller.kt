package com.virtualhub.sdk.telemetry

import com.virtualhub.core.telemetry.StatusQueryType
import com.virtualhub.sdk.api.HardwareStatus
import com.virtualhub.sdk.api.PrinterStatus
import com.virtualhub.sdk.concurrency.PrintCommandActor
import com.virtualhub.sdk.transport.TransportClient
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Handles out-of-band DLE EOT status polling and parses binary telemetry bits
 * into structured [HardwareStatus] and reactive [PrinterStatus] models.
 */
class TelemetryPoller(
    private val transport: TransportClient,
    private val actor: PrintCommandActor
) {
    private val _hardwareStatus = MutableStateFlow(HardwareStatus())
    val hardwareStatus: StateFlow<HardwareStatus> = _hardwareStatus.asStateFlow()

    private val _printerStatus = MutableStateFlow(PrinterStatus())
    val printerStatus: StateFlow<PrinterStatus> = _printerStatus.asStateFlow()

    suspend fun queryStatus(type: StatusQueryType): HardwareStatus {
        val byteVal = actor.withExclusiveAccess {
            transport.queryStatusByte(type.code.toByte())
        }

        if (byteVal != null) {
            val updated = parseHardwareStatus(type, byteVal, _hardwareStatus.value)
            _hardwareStatus.value = updated
            updatePrinterStatus(updated, isConnected = true)
            return updated
        }

        return _hardwareStatus.value
    }

    fun updateConnectionState(isConnected: Boolean) {
        val curr = _hardwareStatus.value
        _printerStatus.value = _printerStatus.value.copy(
            isConnected = isConnected,
            isOnline = isConnected && !curr.isOffline
        )
    }

    private fun updatePrinterStatus(hw: HardwareStatus, isConnected: Boolean) {
        _printerStatus.value = PrinterStatus(
            isConnected = isConnected,
            isOnline = isConnected && !hw.isOffline,
            coverOpen = hw.coverOpen,
            paperNearEnd = hw.paperNearEnd,
            paperOut = hw.paperOut,
            drawerOpen = hw.drawerOpen
        )
    }

    companion object {
        fun parseHardwareStatus(
            type: StatusQueryType,
            byteVal: Byte,
            current: HardwareStatus = HardwareStatus()
        ): HardwareStatus {
            val b = byteVal.toInt() and 0xFF
            return when (type) {
                StatusQueryType.PRINTER_STATUS -> current.copy(
                    drawerOpen = (b and 0x04) != 0,
                    isOffline = (b and 0x08) != 0
                )
                StatusQueryType.OFFLINE_STATUS -> current.copy(
                    coverOpen = (b and 0x04) != 0,
                    paperOut = (b and 0x20) != 0,
                    isOffline = (b and 0x48) != 0 || current.isOffline
                )
                StatusQueryType.ERROR_STATUS -> current.copy(
                    isOffline = (b and 0x6C) != 0 || current.isOffline
                )
                StatusQueryType.PAPER_SENSOR_STATUS -> current.copy(
                    paperNearEnd = (b and 0x0C) != 0,
                    paperOut = (b and 0x60) != 0
                )
            }
        }
    }
}
