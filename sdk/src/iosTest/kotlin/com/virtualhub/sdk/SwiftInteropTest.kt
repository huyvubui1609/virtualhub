package com.virtualhub.sdk

import com.virtualhub.sdk.interop.createReceiptBuilder
import com.virtualhub.sdk.interop.watch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class SwiftInteropTest {
    @Test
    fun createReceiptBuilderProducesBytes() {
        val builder = createReceiptBuilder(paperWidthMm = 80, dpi = 203)
        builder.initialize().textLine("Test")
        val bytes = builder.build()

        assertTrue(bytes.isNotEmpty())
        assertNotNull(bytes)
    }

    @Test
    fun flowWatchHandleCanBeCancelled() {
        val state = MutableStateFlow(0)
        val handle = state.watch {}

        handle.cancel()

        assertFalse(handle.isActive)
    }

    @Test
    fun createReceiptBuilderSupports58mm() {
        val builder = createReceiptBuilder(paperWidthMm = 58, dpi = 203)
        builder.initialize().cut(partial = true)

        assertTrue(builder.build().isNotEmpty())
    }
}
