package com.virtualhub.core.barcode

import com.virtualhub.core.ast.BarcodeType

/**
 * Pure Kotlin 1D Barcode symbology encoder.
 * Supports standard Code128 (Subset B/C, Modulo 103 Checksum) and EAN-13 (Guard bars, Parity table, Modulo 10 Checksum).
 * Outputs authentic, physically scannable 1-bit module sequences.
 */
object Barcode1DEncoder {

    /**
     * Encodes string data into an array of boolean modules (true = black bar, false = white space).
     */
    fun encode(type: BarcodeType, data: String): BooleanArray = when (type) {
        BarcodeType.CODE128 -> encodeCode128(data)
        BarcodeType.EAN13 -> encodeEan13(data)
        else -> encodeCode128(data) // Fallback default
    }

    // =========================================================================
    // CODE128 SYMBOLOGY (ISO/IEC 15417)
    // =========================================================================

    // Standard 107 Code128 Bar/Space Patterns (Patterns 0..106)
    // Each string represents 6 widths: bar, space, bar, space, bar, space (total 11 modules, except stop = 13 modules)
    private val CODE128_PATTERNS = arrayOf(
        "212222", "222122", "222221", "121223", "121322", "131222", "122213", "122312", "132212", "221213", // 0-9
        "221312", "231212", "112232", "122132", "122231", "113222", "123122", "123221", "223211", "221132", // 10-19
        "221231", "213212", "223112", "312131", "311222", "321122", "321221", "312212", "322112", "322211", // 20-29
        "212123", "212321", "232121", "111323", "131123", "131321", "112313", "132113", "132311", "211313", // 30-39
        "231113", "231311", "112133", "112331", "132131", "113123", "113321", "133121", "313121", "211331", // 40-49
        "231131", "213113", "213311", "213131", "311123", "311321", "331121", "312113", "312311", "332111", // 50-59
        "314111", "221411", "431111", "111224", "111422", "121124", "121421", "141122", "141221", "112214", // 60-69
        "112412", "122114", "122411", "142112", "142211", "241211", "221114", "413111", "241112", "134111", // 70-79
        "111242", "121142", "121241", "114212", "124112", "124211", "411212", "421112", "421211", "212141", // 80-89
        "214121", "412121", "111143", "111341", "131141", "114113", "114311", "411113", "411311", "113141", // 90-99
        "114131", "311141", "411131", "211412", "211214", "211232", "2331112" // 100-106 (103=StartA, 104=StartB, 105=StartC, 106=Stop)
    )

    private fun encodeCode128(data: String): BooleanArray {
        if (data.isEmpty()) return BooleanArray(0)

        // Determine if all numeric and even length -> Subset C (code 105), otherwise Subset B (code 104)
        val isAllDigits = data.all { it in '0'..'9' }
        val useSubsetC = isAllDigits && (data.length >= 2) && (data.length % 2 == 0)

        val codeValues = mutableListOf<Int>()
        val startCode = if (useSubsetC) 105 else 104
        codeValues.add(startCode)

        if (useSubsetC) {
            for (i in 0 until data.length step 2) {
                val pair = data.substring(i, i + 2).toInt()
                codeValues.add(pair)
            }
        } else {
            for (ch in data) {
                val code = ch.code - 32
                codeValues.add(code.coerceIn(0, 95))
            }
        }

        // Modulo 103 Checksum: (StartCode + Sum(i * Code_i)) % 103
        var checksumSum = codeValues[0]
        for (i in 1 until codeValues.size) {
            checksumSum += i * codeValues[i]
        }
        val checksum = checksumSum % 103
        codeValues.add(checksum)
        codeValues.add(106) // Stop code

        // Convert patterns to boolean modules
        val modules = mutableListOf<Boolean>()
        // 10 modules quiet zone at start
        repeat(10) { modules.add(false) }

        for (code in codeValues) {
            val patternStr = CODE128_PATTERNS[code]
            var isBar = true
            for (wChar in patternStr) {
                val width = wChar.digitToInt()
                repeat(width) { modules.add(isBar) }
                isBar = !isBar
            }
        }

        // 10 modules quiet zone at end
        repeat(10) { modules.add(false) }

        return modules.toBooleanArray()
    }

    // =========================================================================
    // EAN-13 SYMBOLOGY (ISO/IEC 15420)
    // =========================================================================

    private val EAN_L_CODES = arrayOf(
        "0001101", "0011001", "0010011", "0111101", "0100011",
        "0110001", "0101111", "0111011", "0110111", "0001011"
    )

    private val EAN_G_CODES = arrayOf(
        "0100111", "0110011", "0011011", "0100001", "0011101",
        "0111001", "0000101", "0010001", "0001001", "0010111"
    )

    private val EAN_R_CODES = arrayOf(
        "1110010", "1100110", "1101100", "1000010", "1011100",
        "1001110", "1010000", "1000100", "1001000", "1110100"
    )

    // Parity pattern for left 6 digits based on 1st digit: 'L' or 'G'
    private val EAN_PARITY = arrayOf(
        "LLLLLL", "LLGLGG", "LLGGLG", "LLGGGL", "LGLLGG",
        "LGGLLG", "LGGGLL", "LGLGLG", "LGLGGL", "LGGLGL"
    )

    private fun encodeEan13(rawDigits: String): BooleanArray {
        // Pad or trim to 12 or 13 digits
        val digitsOnly = rawDigits.filter { it in '0'..'9' }
        val base12 = when {
            digitsOnly.length >= 12 -> digitsOnly.substring(0, 12)
            else -> digitsOnly.padStart(12, '0')
        }

        // Compute checksum digit (13th)
        var sum = 0
        for (i in 0 until 12) {
            val d = base12[i].digitToInt()
            sum += if (i % 2 == 0) d else d * 3
        }
        val checkDigit = (10 - (sum % 10)) % 10
        val full13 = base12 + checkDigit

        val firstDigit = full13[0].digitToInt()
        val parityPattern = EAN_PARITY[firstDigit]

        val bitStr = StringBuilder()
        // Quiet zone (9 modules)
        bitStr.append("000000000")
        // Left Guard: 101
        bitStr.append("101")

        // 6 Left digits
        for (i in 1..6) {
            val d = full13[i].digitToInt()
            val codeType = parityPattern[i - 1]
            val pat = if (codeType == 'L') EAN_L_CODES[d] else EAN_G_CODES[d]
            bitStr.append(pat)
        }

        // Center Guard: 01010
        bitStr.append("01010")

        // 6 Right digits
        for (i in 7..12) {
            val d = full13[i].digitToInt()
            bitStr.append(EAN_R_CODES[d])
        }

        // Right Guard: 101
        bitStr.append("101")
        // Quiet zone (9 modules)
        bitStr.append("000000000")

        val result = BooleanArray(bitStr.length)
        for (i in bitStr.indices) {
            result[i] = (bitStr[i] == '1')
        }
        return result
    }
}
