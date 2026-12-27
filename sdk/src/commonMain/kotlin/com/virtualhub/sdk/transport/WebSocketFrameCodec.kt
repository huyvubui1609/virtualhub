package com.virtualhub.sdk.transport

data class WebSocketFrame(
    val fin: Boolean,
    val opcode: Int,
    val masked: Boolean,
    val maskingKey: ByteArray? = null,
    val payload: ByteArray
)

object WebSocketFrameCodec {
    private const val MAX_PAYLOAD_LENGTH = 1_048_576

    fun encodeFrame(
        payload: ByteArray,
        opcode: Int = 0x02,
        maskingKey: ByteArray? = null
    ): ByteArray {
        if (payload.size > MAX_PAYLOAD_LENGTH) {
            throw IllegalArgumentException("WebSocket payload exceeds 1 MB")
        }
        if (maskingKey != null && maskingKey.size != 4) {
            throw IllegalArgumentException("WebSocket masking key must contain 4 bytes")
        }

        val lengthBytes = payloadLengthBytes(payload.size)
        val result = ByteArray(2 + lengthBytes.size + (if (maskingKey == null) 0 else 4) + payload.size)
        result[0] = (0x80 or (opcode and 0x0F)).toByte()
        val maskBit = if (maskingKey != null) 0x80 else 0

        if (payload.size < 126) {
            result[1] = (maskBit or payload.size).toByte()
        } else if (payload.size <= 0xFFFF) {
            result[1] = (maskBit or 126).toByte()
            result[2] = ((payload.size ushr 8) and 0xFF).toByte()
            result[3] = (payload.size and 0xFF).toByte()
        } else {
            result[1] = (maskBit or 127).toByte()
            var offset = 2
            var shift = 56
            repeat(8) {
                result[offset++] = ((payload.size.toLong() shr shift) and 0xFF).toByte()
                shift -= 8
            }
        }

        val maskOffset = 2 + lengthBytes.size
        if (maskingKey != null) {
            maskingKey.copyInto(result, maskOffset)
        }
        val payloadOffset = maskOffset + (if (maskingKey == null) 0 else 4)
        for (i in payload.indices) {
            val masked = if (maskingKey == null) {
                payload[i]
            } else {
                (payload[i].toInt() xor maskingKey[i % 4].toInt()).toByte()
            }
            result[payloadOffset + i] = masked
        }
        return result
    }

    private fun payloadLengthBytes(payloadLength: Int): ByteArray =
        when {
            payloadLength < 126 -> ByteArray(0)
            payloadLength <= 0xFFFF -> ByteArray(2)
            else -> ByteArray(8)
        }
}

class WebSocketFrameDecoder {
    private var buffer = ByteArray(0)

    fun append(chunk: ByteArray) {
        if (chunk.isEmpty()) return
        val combined = ByteArray(buffer.size + chunk.size)
        buffer.copyInto(combined)
        chunk.copyInto(combined, buffer.size)
        buffer = combined
    }

    fun decodeAvailable(): List<WebSocketFrame> {
        val frames = mutableListOf<WebSocketFrame>()
        var offset = 0

        while (buffer.size - offset >= 2) {
            val b0 = buffer[offset].toInt() and 0xFF
            val b1 = buffer[offset + 1].toInt() and 0xFF
            val fin = (b0 and 0x80) != 0
            val opcode = b0 and 0x0F
            val masked = (b1 and 0x80) != 0
            var payloadLength = (b1 and 0x7F).toLong()
            var cursor = offset + 2

            if (payloadLength == 126L) {
                if (buffer.size - cursor < 2) break
                payloadLength =
                    ((buffer[cursor].toInt() and 0xFF).toLong() shl 8) +
                    (buffer[cursor + 1].toInt() and 0xFF).toLong()
                cursor += 2
            } else if (payloadLength == 127L) {
                if (buffer.size - cursor < 8) break
                payloadLength = 0
                repeat(8) {
                    payloadLength = (payloadLength shl 8) or
                        (buffer[cursor].toInt() and 0xFF).toLong()
                    cursor++
                }
                if (payloadLength < 0 || payloadLength > Int.MAX_VALUE.toLong()) {
                    throw IllegalArgumentException("WebSocket payload too large")
                }
            }
            if (payloadLength > 1_048_576L) {
                throw IllegalArgumentException("WebSocket payload exceeds 1 MB")
            }

            var maskKey: ByteArray? = null
            if (masked) {
                if (buffer.size - cursor < 4) break
                maskKey = ByteArray(4)
                for (i in 0 until 4) maskKey[i] = buffer[cursor + i]
                cursor += 4
            }

            val payloadLengthInt = payloadLength.toInt()
            if (buffer.size - cursor < payloadLengthInt) break
            val payload = ByteArray(payloadLengthInt)
            buffer.copyInto(payload, 0, cursor, cursor + payloadLengthInt)
            if (maskKey != null) {
                for (i in payload.indices) {
                    payload[i] =
                        (payload[i].toInt() xor maskKey[i % 4].toInt()).toByte()
                }
            }

            frames.add(WebSocketFrame(fin, opcode, masked, maskKey, payload))
            offset = cursor + payloadLengthInt
        }

        if (offset > 0) {
            val remaining = ByteArray(buffer.size - offset)
            buffer.copyInto(remaining, 0, offset, buffer.size)
            buffer = remaining
        }
        return frames
    }
}
