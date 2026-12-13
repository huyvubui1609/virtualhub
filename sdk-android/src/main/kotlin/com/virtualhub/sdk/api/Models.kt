package com.virtualhub.sdk.api

import com.virtualhub.core.ast.*
import com.virtualhub.core.telemetry.HardwareState
import com.virtualhub.core.telemetry.StatusQueryType

// Exported Core AST enums & classes for convenient consumer use
// Core models are directly available via com.virtualhub.core.ast and com.virtualhub.core.telemetry

/**
 * Real-time connection lifecycle states.
 */
sealed class ConnectionState {
    object Disconnected : ConnectionState()
    object Connecting : ConnectionState()
    data class Connected(val host: String, val port: Int) : ConnectionState()
    data class Reconnecting(val attempt: Int, val nextRetryDelayMs: Long) : ConnectionState()
    data class Error(val cause: Throwable) : ConnectionState()
}

/**
 * Result of an atomic print command execution.
 */
sealed class PrintResult {
    data class Success(val bytesSent: Int) : PrintResult()
    data class Failure(val error: Throwable) : PrintResult()
}

/**
 * Instantaneous hardware status snapshot parsed from DLE EOT out-of-band response.
 */
data class HardwareStatus(
    val isOffline: Boolean = false,
    val coverOpen: Boolean = false,
    val paperNearEnd: Boolean = false,
    val paperOut: Boolean = false,
    val drawerOpen: Boolean = false
) {
    companion object {
        fun fromCoreHardwareState(state: HardwareState): HardwareStatus = HardwareStatus(
            isOffline = state.offline,
            coverOpen = state.coverOpen,
            paperNearEnd = state.paperNearEnd,
            paperOut = state.paperOut,
            drawerOpen = state.drawerOpen
        )
    }
}

/**
 * Aggregated live state of the printer peripheral.
 */
data class PrinterStatus(
    val isConnected: Boolean = false,
    val isOnline: Boolean = true,
    val coverOpen: Boolean = false,
    val paperNearEnd: Boolean = false,
    val paperOut: Boolean = false,
    val drawerOpen: Boolean = false
)

/**
 * Transport and reconnection configuration options.
 */
data class ConnectionOptions(
    val connectTimeoutMs: Long = 5_000L,
    val writeTimeoutMs: Long = 10_000L,
    val readTimeoutMs: Long = 5_000L,
    val maxReconnectAttempts: Int = 5,
    val baseReconnectDelayMs: Long = 500L,
    val maxReconnectDelayMs: Long = 15_000L,
    val keepAlive: Boolean = true,
    val tcpNoDelay: Boolean = true
) {
    companion object {
        val DEFAULT = ConnectionOptions()
    }
}
