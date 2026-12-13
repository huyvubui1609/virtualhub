package com.virtualhub.core.telemetry

/**
 * Status types requested via DLE EOT n (0x10 0x04 n).
 */
enum class StatusQueryType(val code: Int) {
    PRINTER_STATUS(1),
    OFFLINE_STATUS(2),
    ERROR_STATUS(3),
    PAPER_SENSOR_STATUS(4);

    companion object {
        fun fromCode(code: Int): StatusQueryType? = entries.firstOrNull { it.code == code }
    }
}

/**
 * Live hardware state model of the virtual or physical thermal printer.
 */
data class HardwareState(
    val drawerOpen: Boolean = false,
    val offline: Boolean = false,
    val coverOpen: Boolean = false,
    val paperFeedPressed: Boolean = false,
    val paperOut: Boolean = false,
    val errorCondition: Boolean = false,
    val mechanicalError: Boolean = false,
    val cutterError: Boolean = false,
    val unrecoverableError: Boolean = false,
    val autoRecoverableError: Boolean = false,
    val paperNearEnd: Boolean = false
) {
    companion object {
        val DEFAULT_READY = HardwareState()
    }
}

/**
 * Generates the standardized 8-bit status byte for DLE EOT responses.
 */
object StatusTelemetry {

    /**
     * Fixed bits in standard ESC/POS status bytes:
     * Bit 0: 0
     * Bit 1: 1
     * Bit 4: 1
     * Bit 7: 0
     */
    private const val BASE_STATUS_BYTE = 0x12 // 00010010b

    fun generateStatusByte(type: StatusQueryType, state: HardwareState): Byte {
        var b = BASE_STATUS_BYTE

        when (type) {
            StatusQueryType.PRINTER_STATUS -> {
                if (state.drawerOpen) b = b or (1 shl 2)
                if (state.offline) b = b or (1 shl 3)
            }
            StatusQueryType.OFFLINE_STATUS -> {
                if (state.coverOpen) b = b or (1 shl 2)
                if (state.paperFeedPressed) b = b or (1 shl 3)
                if (state.paperOut) b = b or (1 shl 5)
                if (state.errorCondition) b = b or (1 shl 6)
            }
            StatusQueryType.ERROR_STATUS -> {
                if (state.mechanicalError) b = b or (1 shl 2)
                if (state.cutterError) b = b or (1 shl 3)
                if (state.unrecoverableError) b = b or (1 shl 5)
                if (state.autoRecoverableError) b = b or (1 shl 6)
            }
            StatusQueryType.PAPER_SENSOR_STATUS -> {
                if (state.paperNearEnd) {
                    b = b or (1 shl 2) or (1 shl 3)
                }
                if (state.paperOut) {
                    b = b or (1 shl 5) or (1 shl 6)
                }
            }
        }

        return b.toByte()
    }
}

/**
 * Out-of-band telemetry callback invoked immediately when DLE EOT is parsed.
 */
fun interface TelemetryCallback {
    fun onTelemetryRequested(type: StatusQueryType, responseByte: Byte)
}
