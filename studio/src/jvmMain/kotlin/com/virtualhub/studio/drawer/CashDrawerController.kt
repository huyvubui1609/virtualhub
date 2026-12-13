package com.virtualhub.studio.drawer

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.virtualhub.studio.audio.AudioPipeline

/**
 * Cash Drawer Solenoid & Sensor Simulation Controller.
 * Simulates electromagnetic kick pulses (ESC p) and microswitch sensor feedback.
 */
class CashDrawerController(
    private val audioPipeline: AudioPipeline? = null,
    private val onStateChanged: ((isOpen: Boolean) -> Unit)? = null
) {
    var isOpen by mutableStateOf(false)
        private set

    fun kick(onTimeMs: Int = 100) {
        if (!isOpen) {
            isOpen = true
            audioPipeline?.playDrawer()
            onStateChanged?.invoke(true)
        }
    }

    fun close() {
        if (isOpen) {
            isOpen = false
            onStateChanged?.invoke(false)
        }
    }

    fun toggle() {
        if (isOpen) close() else kick()
    }
}
