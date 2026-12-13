package com.virtualhub.core.barcode

import com.virtualhub.core.ast.QrErrorCorrection

/**
 * Lightweight, zero-dependency ISO/IEC 18004 standard QR Code Matrix Encoder in Pure Kotlin.
 * Generates physically accurate, scannable QR Code bit matrices (Versions 1 to 10, Levels L/M/Q/H).
 */
object QrCodeEncoder {

    data class QrMatrix(
        val size: Int,
        val modules: Array<BooleanArray>
    ) {
        operator fun get(row: Int, col: Int): Boolean = modules[row][col]

        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is QrMatrix) return false
            if (size != other.size) return false
            return modules.contentDeepEquals(other.modules)
        }

        override fun hashCode(): Int {
            var result = size
            result = 31 * result + modules.contentDeepHashCode()
            return result
        }
    }

    /**
     * Encodes arbitrary string payload into a standard QR code boolean matrix.
     * True represents black/dark modules; False represents white/light modules.
     */
    fun encode(data: String, ecc: QrErrorCorrection = QrErrorCorrection.LEVEL_M): Array<BooleanArray> {
        val payloadBytes = data.encodeToByteArray()
        val (version, ecInfo) = selectVersion(payloadBytes.size, ecc)
        val size = 21 + 4 * (version - 1)

        val matrix = Array(size) { BooleanArray(size) { false } }
        val reserved = Array(size) { BooleanArray(size) { false } }

        // 1. Placement of Function Patterns
        placeFinderPatterns(matrix, reserved, size)
        placeTimingPatterns(matrix, reserved, size)
        placeAlignmentPatterns(matrix, reserved, version)
        placeDarkModule(matrix, reserved, version)
        reserveFormatInfo(reserved, size)

        // 2. Data Encoding & Reed-Solomon Code Words
        val dataBits = encodeDataBits(payloadBytes, version, ecInfo.totalDataBytes)
        val allCodewords = generateCodewordsWithEc(dataBits, ecInfo)

        // 3. Place Data and Evaluate Optimal Mask
        val unmaskedMatrix = placeDataModules(matrix, reserved, allCodewords, size)

        val bestMask = selectBestMask(unmaskedMatrix, reserved, size)
        val finalMatrix = applyMask(unmaskedMatrix, reserved, bestMask, size)

        // 4. Write Format Information Bits
        writeFormatInformation(finalMatrix, ecc, bestMask, size)

        return finalMatrix
    }

    // --- Version and Capacity Tables (Versions 1 to 10) ---

    private data class BlockInfo(val count: Int, val dataBytesPerBlock: Int)
    private data class VersionEcInfo(
        val totalCodewords: Int,
        val ecCodewordsPerBlock: Int,
        val blocks: List<BlockInfo>
    ) {
        val totalDataBytes: Int
            get() = blocks.sumOf { it.count * it.dataBytesPerBlock }
    }

    private val VERSION_TABLE = mapOf(
        // Version 1 (21x21)
        Pair(1, QrErrorCorrection.LEVEL_L) to VersionEcInfo(26, 7, listOf(BlockInfo(1, 19))),
        Pair(1, QrErrorCorrection.LEVEL_M) to VersionEcInfo(26, 10, listOf(BlockInfo(1, 16))),
        Pair(1, QrErrorCorrection.LEVEL_Q) to VersionEcInfo(26, 13, listOf(BlockInfo(1, 13))),
        Pair(1, QrErrorCorrection.LEVEL_H) to VersionEcInfo(26, 17, listOf(BlockInfo(1, 9))),

        // Version 2 (25x25)
        Pair(2, QrErrorCorrection.LEVEL_L) to VersionEcInfo(44, 10, listOf(BlockInfo(1, 34))),
        Pair(2, QrErrorCorrection.LEVEL_M) to VersionEcInfo(44, 16, listOf(BlockInfo(1, 28))),
        Pair(2, QrErrorCorrection.LEVEL_Q) to VersionEcInfo(44, 22, listOf(BlockInfo(1, 22))),
        Pair(2, QrErrorCorrection.LEVEL_H) to VersionEcInfo(44, 28, listOf(BlockInfo(1, 16))),

        // Version 3 (29x29)
        Pair(3, QrErrorCorrection.LEVEL_L) to VersionEcInfo(70, 15, listOf(BlockInfo(1, 55))),
        Pair(3, QrErrorCorrection.LEVEL_M) to VersionEcInfo(70, 26, listOf(BlockInfo(1, 44))),
        Pair(3, QrErrorCorrection.LEVEL_Q) to VersionEcInfo(70, 18, listOf(BlockInfo(2, 17))),
        Pair(3, QrErrorCorrection.LEVEL_H) to VersionEcInfo(70, 22, listOf(BlockInfo(2, 13))),

        // Version 4 (33x33)
        Pair(4, QrErrorCorrection.LEVEL_L) to VersionEcInfo(100, 20, listOf(BlockInfo(1, 80))),
        Pair(4, QrErrorCorrection.LEVEL_M) to VersionEcInfo(100, 18, listOf(BlockInfo(2, 32))),
        Pair(4, QrErrorCorrection.LEVEL_Q) to VersionEcInfo(100, 26, listOf(BlockInfo(2, 24))),
        Pair(4, QrErrorCorrection.LEVEL_H) to VersionEcInfo(100, 16, listOf(BlockInfo(4, 9))),

        // Version 5 (37x37)
        Pair(5, QrErrorCorrection.LEVEL_L) to VersionEcInfo(134, 26, listOf(BlockInfo(1, 108))),
        Pair(5, QrErrorCorrection.LEVEL_M) to VersionEcInfo(134, 24, listOf(BlockInfo(2, 43))),
        Pair(5, QrErrorCorrection.LEVEL_Q) to VersionEcInfo(134, 18, listOf(BlockInfo(2, 15), BlockInfo(2, 16))),
        Pair(5, QrErrorCorrection.LEVEL_H) to VersionEcInfo(134, 22, listOf(BlockInfo(2, 11), BlockInfo(2, 12))),

        // Version 6 (41x41)
        Pair(6, QrErrorCorrection.LEVEL_L) to VersionEcInfo(172, 18, listOf(BlockInfo(2, 68))),
        Pair(6, QrErrorCorrection.LEVEL_M) to VersionEcInfo(172, 16, listOf(BlockInfo(4, 27))),
        Pair(6, QrErrorCorrection.LEVEL_Q) to VersionEcInfo(172, 24, listOf(BlockInfo(4, 19))),
        Pair(6, QrErrorCorrection.LEVEL_H) to VersionEcInfo(172, 28, listOf(BlockInfo(4, 15))),

        // Version 7 (45x45)
        Pair(7, QrErrorCorrection.LEVEL_L) to VersionEcInfo(196, 20, listOf(BlockInfo(2, 78))),
        Pair(7, QrErrorCorrection.LEVEL_M) to VersionEcInfo(196, 18, listOf(BlockInfo(4, 31))),
        Pair(7, QrErrorCorrection.LEVEL_Q) to VersionEcInfo(196, 18, listOf(BlockInfo(2, 14), BlockInfo(4, 15))),
        Pair(7, QrErrorCorrection.LEVEL_H) to VersionEcInfo(196, 26, listOf(BlockInfo(4, 13), BlockInfo(1, 14))),

        // Version 8 (49x49)
        Pair(8, QrErrorCorrection.LEVEL_L) to VersionEcInfo(242, 24, listOf(BlockInfo(2, 97))),
        Pair(8, QrErrorCorrection.LEVEL_M) to VersionEcInfo(242, 22, listOf(BlockInfo(2, 38), BlockInfo(2, 39))),
        Pair(8, QrErrorCorrection.LEVEL_Q) to VersionEcInfo(242, 22, listOf(BlockInfo(4, 18), BlockInfo(2, 19))),
        Pair(8, QrErrorCorrection.LEVEL_H) to VersionEcInfo(242, 26, listOf(BlockInfo(4, 14), BlockInfo(2, 15))),

        // Version 9 (53x53)
        Pair(9, QrErrorCorrection.LEVEL_L) to VersionEcInfo(292, 30, listOf(BlockInfo(2, 116))),
        Pair(9, QrErrorCorrection.LEVEL_M) to VersionEcInfo(292, 22, listOf(BlockInfo(3, 36), BlockInfo(2, 37))),
        Pair(9, QrErrorCorrection.LEVEL_Q) to VersionEcInfo(292, 20, listOf(BlockInfo(4, 16), BlockInfo(4, 17))),
        Pair(9, QrErrorCorrection.LEVEL_H) to VersionEcInfo(292, 24, listOf(BlockInfo(4, 12), BlockInfo(4, 13))),

        // Version 10 (57x57)
        Pair(10, QrErrorCorrection.LEVEL_L) to VersionEcInfo(346, 18, listOf(BlockInfo(2, 68), BlockInfo(2, 69))),
        Pair(10, QrErrorCorrection.LEVEL_M) to VersionEcInfo(346, 26, listOf(BlockInfo(4, 43), BlockInfo(1, 44))),
        Pair(10, QrErrorCorrection.LEVEL_Q) to VersionEcInfo(346, 24, listOf(BlockInfo(6, 19), BlockInfo(2, 20))),
        Pair(10, QrErrorCorrection.LEVEL_H) to VersionEcInfo(346, 28, listOf(BlockInfo(6, 15), BlockInfo(2, 16)))
    )

    private fun selectVersion(dataLen: Int, ecc: QrErrorCorrection): Pair<Int, VersionEcInfo> {
        for (v in 1..10) {
            val info = VERSION_TABLE[Pair(v, ecc)] ?: continue
            // Byte mode requires 4 bits mode + 8 bits (or 16 for v>=10) count = ~2 bytes header overhead
            val headerBits = 4 + (if (v < 10) 8 else 16)
            val requiredBytes = (headerBits + dataLen * 8 + 7) / 8
            if (requiredBytes <= info.totalDataBytes) {
                return Pair(v, info)
            }
        }
        // Fallback to version 10
        return Pair(10, VERSION_TABLE[Pair(10, ecc)]!!)
    }

    // --- Placement of Patterns ---

    private fun placeFinderPatterns(matrix: Array<BooleanArray>, reserved: Array<BooleanArray>, size: Int) {
        val locations = listOf(0 to 0, size - 7 to 0, 0 to size - 7)
        for ((top, left) in locations) {
            for (r in -1..7) {
                for (c in -1..7) {
                    val row = top + r
                    val col = left + c
                    if (row in 0 until size && col in 0 until size) {
                        reserved[row][col] = true
                        val isBlack = if (r in 0..6 && c in 0..6) {
                            r == 0 || r == 6 || c == 0 || c == 6 || (r in 2..4 && c in 2..4)
                        } else false
                        matrix[row][col] = isBlack
                    }
                }
            }
        }
    }

    private fun placeTimingPatterns(matrix: Array<BooleanArray>, reserved: Array<BooleanArray>, size: Int) {
        for (i in 8 until size - 8) {
            if (!reserved[6][i]) {
                reserved[6][i] = true
                matrix[6][i] = (i % 2 == 0)
            }
            if (!reserved[i][6]) {
                reserved[i][6] = true
                matrix[i][6] = (i % 2 == 0)
            }
        }
    }

    private val ALIGNMENT_PATTERN_COORDS = mapOf(
        1 to intArrayOf(),
        2 to intArrayOf(6, 18),
        3 to intArrayOf(6, 22),
        4 to intArrayOf(6, 26),
        5 to intArrayOf(6, 30),
        6 to intArrayOf(6, 34),
        7 to intArrayOf(6, 22, 38),
        8 to intArrayOf(6, 24, 42),
        9 to intArrayOf(6, 26, 46),
        10 to intArrayOf(6, 28, 50)
    )

    private fun placeAlignmentPatterns(matrix: Array<BooleanArray>, reserved: Array<BooleanArray>, version: Int) {
        val coords = ALIGNMENT_PATTERN_COORDS[version] ?: return
        for (r in coords) {
            for (c in coords) {
                if (reserved[r][c]) continue // Avoid finder pattern areas
                for (dr in -2..2) {
                    for (dc in -2..2) {
                        val row = r + dr
                        val col = c + dc
                        reserved[row][col] = true
                        val isBlack = (dr == -2 || dr == 2 || dc == -2 || dc == 2 || (dr == 0 && dc == 0))
                        matrix[row][col] = isBlack
                    }
                }
            }
        }
    }

    private fun placeDarkModule(matrix: Array<BooleanArray>, reserved: Array<BooleanArray>, version: Int) {
        val row = 4 * version + 9
        val col = 8
        reserved[row][col] = true
        matrix[row][col] = true
    }

    private fun reserveFormatInfo(reserved: Array<BooleanArray>, size: Int) {
        for (i in 0..8) {
            reserved[8][i] = true
            reserved[i][8] = true
        }
        for (i in (size - 8) until size) {
            reserved[8][i] = true
            reserved[i][8] = true
        }
    }

    // --- Bitstream & Codeword Generation ---

    private class BitBuffer {
        val bits = mutableListOf<Boolean>()

        fun appendBits(value: Int, count: Int) {
            for (i in count - 1 downTo 0) {
                bits.add(((value shr i) and 1) == 1)
            }
        }

        fun appendByte(byte: Int) {
            appendBits(byte, 8)
        }

        fun toByteArray(): ByteArray {
            val result = ByteArray((bits.size + 7) / 8)
            for (i in bits.indices) {
                if (bits[i]) {
                    result[i / 8] = (result[i / 8].toInt() or (1 shl (7 - (i % 8)))).toByte()
                }
            }
            return result
        }
    }

    private fun encodeDataBits(payload: ByteArray, version: Int, targetDataBytes: Int): ByteArray {
        val buffer = BitBuffer()
        // 1. Mode indicator: Byte mode = 0100
        buffer.appendBits(4, 4)

        // 2. Character count indicator (8 bits for v1..9, 16 bits for v10+)
        val countBits = if (version < 10) 8 else 16
        buffer.appendBits(payload.size, countBits)

        // 3. Payload
        for (b in payload) {
            buffer.appendByte(b.toInt() and 0xFF)
        }

        // 4. Terminator (up to 4 zeroes)
        val capacityBits = targetDataBytes * 8
        val remaining = capacityBits - buffer.bits.size
        val terminatorCount = minOf(4, remaining)
        buffer.appendBits(0, terminatorCount)

        // 5. Pad to multiple of 8
        while (buffer.bits.size % 8 != 0) {
            buffer.bits.add(false)
        }

        // 6. Alternate pad bytes: 0xEC (11101100) and 0x11 (00010001)
        val padBytes = listOf(0xEC, 0x11)
        var padIdx = 0
        while (buffer.bits.size < capacityBits) {
            buffer.appendByte(padBytes[padIdx % 2])
            padIdx++
        }

        return buffer.toByteArray()
    }

    private fun generateCodewordsWithEc(dataCodewords: ByteArray, ecInfo: VersionEcInfo): ByteArray {
        val blocks = mutableListOf<ByteArray>()
        var offset = 0
        for (blockGroup in ecInfo.blocks) {
            for (i in 0 until blockGroup.count) {
                val blockData = ByteArray(blockGroup.dataBytesPerBlock)
                dataCodewords.copyInto(blockData, 0, offset, offset + blockGroup.dataBytesPerBlock)
                offset += blockGroup.dataBytesPerBlock
                blocks.add(blockData)
            }
        }

        val ecBlocks = blocks.map { block ->
            reedSolomonComputeEc(block, ecInfo.ecCodewordsPerBlock)
        }

        // Interleave data codewords
        val result = mutableListOf<Byte>()
        val maxDataLen = blocks.maxOf { it.size }
        for (i in 0 until maxDataLen) {
            for (block in blocks) {
                if (i < block.size) {
                    result.add(block[i])
                }
            }
        }

        // Interleave error correction codewords
        for (i in 0 until ecInfo.ecCodewordsPerBlock) {
            for (ecBlock in ecBlocks) {
                result.add(ecBlock[i])
            }
        }

        return result.toByteArray()
    }

    // --- Galois Field GF(256) & Reed-Solomon ---

    private val GF_EXP = IntArray(512)
    private val GF_LOG = IntArray(256)

    init {
        var x = 1
        for (i in 0 until 255) {
            GF_EXP[i] = x
            GF_EXP[i + 255] = x
            GF_LOG[x] = i
            x = (x shl 1)
            if (x >= 256) {
                x = x xor 0x11D // primitive polynomial x^8 + x^4 + x^3 + x^2 + 1
            }
        }
        GF_LOG[0] = 0
    }

    private fun gfMultiply(x: Int, y: Int): Int {
        if (x == 0 || y == 0) return 0
        return GF_EXP[GF_LOG[x] + GF_LOG[y]]
    }

    private fun reedSolomonComputeEc(data: ByteArray, ecCount: Int): ByteArray {
        // Generator polynomial g(x) = (x - alpha^0)(x - alpha^1)...(x - alpha^(ecCount-1))
        var generator = intArrayOf(1)
        for (i in 0 until ecCount) {
            val root = GF_EXP[i]
            val nextGen = IntArray(generator.size + 1)
            for (j in generator.indices) {
                nextGen[j] = nextGen[j] xor gfMultiply(generator[j], root)
                nextGen[j + 1] = nextGen[j + 1] xor generator[j]
            }
            generator = nextGen
        }

        val remainder = IntArray(ecCount)
        for (b in data) {
            val factor = (b.toInt() and 0xFF) xor remainder[0]
            for (j in 0 until ecCount - 1) {
                remainder[j] = remainder[j + 1] xor gfMultiply(generator[ecCount - 1 - j], factor)
            }
            remainder[ecCount - 1] = gfMultiply(generator[0], factor)
        }

        val ecBytes = ByteArray(ecCount)
        for (i in 0 until ecCount) {
            ecBytes[i] = remainder[ecCount - 1 - i].toByte()
        }
        return ecBytes
    }

    // --- Placement of Data Modules ---

    private fun placeDataModules(
        matrix: Array<BooleanArray>,
        reserved: Array<BooleanArray>,
        dataBytes: ByteArray,
        size: Int
    ): Array<BooleanArray> {
        val copy = Array(size) { r -> matrix[r].copyOf() }

        var byteIdx = 0
        var bitIdx = 7
        var goingUp = true

        var col = size - 1
        while (col > 0) {
            if (col == 6) col-- // Skip vertical timing line

            val rows = if (goingUp) (size - 1 downTo 0) else (0 until size)
            for (row in rows) {
                for (c in 0..1) {
                    val currCol = col - c
                    if (!reserved[row][currCol]) {
                        val bit = if (byteIdx < dataBytes.size) {
                            ((dataBytes[byteIdx].toInt() shr bitIdx) and 1) == 1
                        } else false

                        copy[row][currCol] = bit

                        bitIdx--
                        if (bitIdx < 0) {
                            bitIdx = 7
                            byteIdx++
                        }
                    }
                }
            }
            goingUp = !goingUp
            col -= 2
        }

        return copy
    }

    // --- Masking & Evaluation (ISO/IEC 18004 8 Masks) ---

    private fun isMasked(mask: Int, r: Int, c: Int): Boolean = when (mask) {
        0 -> (r + c) % 2 == 0
        1 -> r % 2 == 0
        2 -> c % 3 == 0
        3 -> (r + c) % 3 == 0
        4 -> ((r / 2) + (c / 3)) % 2 == 0
        5 -> ((r * c) % 2) + ((r * c) % 3) == 0
        6 -> (((r * c) % 2) + ((r * c) % 3)) % 2 == 0
        7 -> (((r + c) % 2) + ((r * c) % 3)) % 2 == 0
        else -> false
    }

    private fun applyMask(
        matrix: Array<BooleanArray>,
        reserved: Array<BooleanArray>,
        mask: Int,
        size: Int
    ): Array<BooleanArray> {
        val result = Array(size) { r -> matrix[r].copyOf() }
        for (r in 0 until size) {
            for (c in 0 until size) {
                if (!reserved[r][c] && isMasked(mask, r, c)) {
                    result[r][c] = !result[r][c]
                }
            }
        }
        return result
    }

    private fun selectBestMask(
        unmaskedMatrix: Array<BooleanArray>,
        reserved: Array<BooleanArray>,
        size: Int
    ): Int {
        var minPenalty = Int.MAX_VALUE
        var bestMask = 0

        for (mask in 0..7) {
            val masked = applyMask(unmaskedMatrix, reserved, mask, size)
            val penalty = calculatePenalty(masked, size)
            if (penalty < minPenalty) {
                minPenalty = penalty
                bestMask = mask
            }
        }
        return bestMask
    }

    private fun calculatePenalty(matrix: Array<BooleanArray>, size: Int): Int {
        var penalty = 0

        // Rule 1: 5 or more consecutive modules of same color
        for (r in 0 until size) {
            var run = 0
            var lastColor = false
            for (c in 0 until size) {
                val color = matrix[r][c]
                if (c == 0 || color != lastColor) {
                    if (run >= 5) penalty += 3 + (run - 5)
                    run = 1
                    lastColor = color
                } else {
                    run++
                }
            }
            if (run >= 5) penalty += 3 + (run - 5)
        }

        for (c in 0 until size) {
            var run = 0
            var lastColor = false
            for (r in 0 until size) {
                val color = matrix[r][c]
                if (r == 0 || color != lastColor) {
                    if (run >= 5) penalty += 3 + (run - 5)
                    run = 1
                    lastColor = color
                } else {
                    run++
                }
            }
            if (run >= 5) penalty += 3 + (run - 5)
        }

        // Rule 2: 2x2 blocks of same color
        for (r in 0 until size - 1) {
            for (c in 0 until size - 1) {
                val color = matrix[r][c]
                if (matrix[r + 1][c] == color && matrix[r][c + 1] == color && matrix[r + 1][c + 1] == color) {
                    penalty += 3
                }
            }
        }

        // Rule 4: Balance of dark and light modules
        var darkCount = 0
        for (r in 0 until size) {
            for (c in 0 until size) {
                if (matrix[r][c]) darkCount++
            }
        }
        val totalModules = size * size
        val percentage = (darkCount * 100) / totalModules
        val dev = kotlin.math.abs(percentage - 50) / 5
        penalty += dev * 10

        return penalty
    }

    // --- Format Information Encoding (BCH 15,5) ---

    private fun writeFormatInformation(
        matrix: Array<BooleanArray>,
        ecc: QrErrorCorrection,
        mask: Int,
        size: Int
    ) {
        val eccBits = when (ecc) {
            QrErrorCorrection.LEVEL_L -> 0b01
            QrErrorCorrection.LEVEL_M -> 0b00
            QrErrorCorrection.LEVEL_Q -> 0b11
            QrErrorCorrection.LEVEL_H -> 0b10
        }
        val formatData = (eccBits shl 3) or mask
        // BCH(15, 5) generator: 0b10100110111 = 1335
        var rem = formatData shl 10
        for (i in 14 downTo 10) {
            if (((rem shr i) and 1) == 1) {
                rem = rem xor (1335 shl (i - 10))
            }
        }
        val formatCode = ((formatData shl 10) or rem) xor 0x5412 // XOR mask: 101010000010010

        // Place 15 bits
        // Around top-left:
        for (i in 0..5) matrix[8][i] = ((formatCode shr (14 - i)) and 1) == 1
        matrix[8][7] = ((formatCode shr 8) and 1) == 1
        matrix[8][8] = ((formatCode shr 7) and 1) == 1
        matrix[7][8] = ((formatCode shr 6) and 1) == 1
        for (i in 9..14) matrix[14 - i][8] = ((formatCode shr (14 - i)) and 1) == 1

        // Split across bottom-left (bits 0..6, 7 modules) and top-right (bits 7..14, 8 modules):
        for (i in 0..6) matrix[size - 1 - i][8] = ((formatCode shr i) and 1) == 1
        for (j in 0..7) matrix[8][size - 8 + j] = ((formatCode shr (7 + j)) and 1) == 1
    }
}
