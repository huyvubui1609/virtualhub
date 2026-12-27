package com.virtualhub.sdk

import com.virtualhub.sdk.transport.WebSocketFrameCodec
import com.virtualhub.sdk.transport.WebSocketFrameDecoder
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class WebSocketFrameCodecTest {
    @Test
    fun encodesAndDecodesNormalFrame() {
        val payload = "hello".encodeToByteArray()
        val frame = WebSocketFrameCodec.encodeFrame(payload)

        assertEquals(0x82, frame[0].toInt() and 0xFF)
        assertEquals(0x05, frame[1].toInt() and 0xFF)

        val decoder = WebSocketFrameDecoder()
        decoder.append(frame)
        val decoded = decoder.decodeAvailable()
        assertEquals(1, decoded.size)
        assertEquals(2, decoded[0].opcode)
        assertFalse(decoded[0].masked)
        assertEquals(payload.toList(), decoded[0].payload.toList())
    }

    @Test
    fun encodesPayloadLength126() {
        val payload = ByteArray(126) { it.toByte() }
        val frame = WebSocketFrameCodec.encodeFrame(payload)

        assertEquals(126, frame[1].toInt() and 0x7F)
        assertEquals(0, frame[2].toInt() and 0xFF)
        assertEquals(126, frame[3].toInt() and 0xFF)

        val decoder = WebSocketFrameDecoder()
        decoder.append(frame)
        assertEquals(payload.toList(), decoder.decodeAvailable()[0].payload.toList())
    }

    @Test
    fun encodesPayloadLength127() {
        val payload = ByteArray(65_536) { it.toByte() }
        val frame = WebSocketFrameCodec.encodeFrame(payload)

        assertEquals(127, frame[1].toInt() and 0x7F)
        assertEquals(1, frame[7].toInt() and 0xFF)

        val decoder = WebSocketFrameDecoder()
        decoder.append(frame)
        assertEquals(65_536, decoder.decodeAvailable()[0].payload.size)
    }

    @Test
    fun maskedFrameUnmasksPayloadAndKeepsMaskKey() {
        val payload = "masked".encodeToByteArray()
        val key = byteArrayOf(1, 2, 3, 4)
        val frame = WebSocketFrameCodec.encodeFrame(payload, 0x02, key)

        assertTrue((frame[1].toInt() and 0x80) != 0)
        val decoder = WebSocketFrameDecoder()
        decoder.append(frame)
        val decoded = decoder.decodeAvailable()[0]
        assertTrue(decoded.masked)
        assertEquals(payload.toList(), decoded.payload.toList())
        assertEquals(key.toList(), decoded.maskingKey!!.toList())
    }

    @Test
    fun handlesChunkedAndFragmentedBufferDelivery() {
        val payload = ByteArray(300) { (it and 0xFF).toByte() }
        val frame = WebSocketFrameCodec.encodeFrame(
            payload,
            0x02,
            byteArrayOf(11, 22, 33, 44)
        )
        val decoder = WebSocketFrameDecoder()

        for (byteIndex in frame.indices) {
            decoder.append(byteArrayOf(frame[byteIndex]))
        }
        val decoded = decoder.decodeAvailable()
        assertEquals(1, decoded.size)
        assertEquals(payload.toList(), decoded[0].payload.toList())
    }

    @Test
    fun decodesTwoFramesInOneChunk() {
        val first = WebSocketFrameCodec.encodeFrame("one".encodeToByteArray())
        val second = WebSocketFrameCodec.encodeFrame("two".encodeToByteArray())
        val combined = ByteArray(first.size + second.size)
        first.copyInto(combined)
        second.copyInto(combined, first.size)

        val decoder = WebSocketFrameDecoder()
        decoder.append(combined)
        val decoded = decoder.decodeAvailable()
        assertEquals(2, decoded.size)
        assertEquals("one", decoded[0].payload.decodeToString())
        assertEquals("two", decoded[1].payload.decodeToString())
    }

    @Test
    fun unmaskedAndMaskedFramesRemainDistinct() {
        val payload = "same".encodeToByteArray()
        val unmasked = WebSocketFrameCodec.encodeFrame(payload)
        val masked = WebSocketFrameCodec.encodeFrame(payload, 0x02, byteArrayOf(1, 2, 3, 4))
        assertNotEquals(unmasked.toList(), masked.toList())
    }
}
