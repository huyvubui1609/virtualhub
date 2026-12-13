package com.virtualhub.studio.server

import com.virtualhub.core.ast.CutPaperNode
import com.virtualhub.core.ast.LineFeedNode
import com.virtualhub.studio.canvas.PaperWidth
import kotlin.test.*

class StudioEngineTest {

    @Test
    fun testStudioEngineLifecycleAndActions() {
        // Use custom test ports to avoid collisions
        val engine = StudioEngine(
            tcpPort = 19102,
            wsPort = 19103,
            isHeadless = true
        )

        try {
            engine.start()

            // 1. Initial State
            assertEquals(0L, engine.totalBytesCount)
            assertFalse(engine.hardwareState.coverOpen)
            assertFalse(engine.hardwareState.paperOut)
            assertFalse(engine.drawerController.isOpen)
            assertEquals(PaperWidth.WIDTH_80MM, engine.rollModel.paperWidth)

            // 2. Hardware Fault Injector
            engine.setCoverOpen(true)
            assertTrue(engine.hardwareState.coverOpen)
            assertTrue(engine.hardwareState.errorCondition)

            engine.setPaperOut(true)
            assertTrue(engine.hardwareState.paperOut)

            engine.setPaperNearEnd(true)
            assertTrue(engine.hardwareState.paperNearEnd)

            engine.setOffline(true)
            assertTrue(engine.hardwareState.offline)

            // Restore
            engine.setCoverOpen(false)
            engine.setPaperOut(false)
            engine.setPaperNearEnd(false)
            engine.setOffline(false)
            assertFalse(engine.hardwareState.coverOpen)
            assertFalse(engine.hardwareState.paperOut)

            // 3. Cash Drawer Solenoid Simulation
            engine.kickDrawer()
            assertTrue(engine.drawerController.isOpen)
            assertTrue(engine.hardwareState.drawerOpen)

            engine.drawerController.close()
            assertFalse(engine.drawerController.isOpen)
            assertFalse(engine.hardwareState.drawerOpen)

            // 4. Peripheral manual actions
            engine.feedPaper(2)
            assertEquals(1, engine.rollModel.tickets.size)

            engine.cutPaper(partial = false)
            assertEquals(2, engine.rollModel.tickets.size)
            assertTrue(engine.rollModel.tickets[0].isSevered)

            // 5. Paper width toggle
            engine.togglePaperWidth()
            assertEquals(PaperWidth.WIDTH_58MM, engine.rollModel.paperWidth)
            engine.togglePaperWidth()
            assertEquals(PaperWidth.WIDTH_80MM, engine.rollModel.paperWidth)

            // 6. Clear roll
            engine.clearRoll()
            assertEquals(1, engine.rollModel.tickets.size)

            // 7. Clear Hex logs
            engine.clearHexLogs()
            assertEquals(0, engine.hexLogs.size)
        } finally {
            engine.close()
        }
    }
}
