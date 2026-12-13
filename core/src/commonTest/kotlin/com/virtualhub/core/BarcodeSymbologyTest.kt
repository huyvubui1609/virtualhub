package com.virtualhub.core

import com.virtualhub.core.ast.BarcodeType
import com.virtualhub.core.ast.QrErrorCorrection
import com.virtualhub.core.barcode.Barcode1DEncoder
import com.virtualhub.core.barcode.QrCodeEncoder
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class BarcodeSymbologyTest {

    @Test
    fun testQrCodeEncoderProducesValidMatrix() {
        val testUrl = "https://virtualhub.dev/pos/01"
        val matrix = QrCodeEncoder.encode(testUrl, QrErrorCorrection.LEVEL_M)

        val size = matrix.size
        assertTrue(size >= 21, "QR Matrix size should be at least 21x21")

        // 1. Verify Finder Patterns (7x7) at (0,0), (0, size-7), (size-7, 0)
        verifyFinderPattern(matrix, 0, 0)
        verifyFinderPattern(matrix, 0, size - 7)
        verifyFinderPattern(matrix, size - 7, 0)

        // 2. Verify Timing Patterns on row 6 and column 6
        for (i in 8 until size - 8) {
            val expected = (i % 2 == 0)
            assertEquals(expected, matrix[6][i], "Timing pattern row 6 mismatch at col $i")
            assertEquals(expected, matrix[i][6], "Timing pattern col 6 mismatch at row $i")
        }

        // 3. Verify Dark Module at row 4*V + 9, col 8
        val version = (size - 21) / 4 + 1
        assertTrue(matrix[4 * version + 9][8], "Dark module must be black")
    }

    private fun verifyFinderPattern(matrix: Array<BooleanArray>, top: Int, left: Int) {
        for (r in 0 until 7) {
            for (c in 0 until 7) {
                val isBorder = (r == 0 || r == 6 || c == 0 || c == 6)
                val isCenter = (r in 2..4 && c in 2..4)
                val expectedBlack = isBorder || isCenter
                assertEquals(
                    expectedBlack,
                    matrix[top + r][left + c],
                    "Finder pattern mismatch at ($r, $c)"
                )
            }
        }
    }

    @Test
    fun testCode128EncoderProducesStandardModules() {
        val barcodeData = "VH-1001"
        val modules = Barcode1DEncoder.encode(BarcodeType.CODE128, barcodeData)

        assertTrue(modules.isNotEmpty())
        // Start quiet zone 10 modules + 11 modules per symbol + 13 modules stop + 10 modules quiet zone
        // For "VH-1001" (7 chars in Subset B):
        // Start (11) + 7 chars (7*11 = 77) + Checksum (11) + Stop (13) = 112 modules + 20 quiet = 132 modules
        assertEquals(132, modules.size)

        // Verify quiet zones: first 10 and last 10 modules are white (false)
        for (i in 0 until 10) {
            assertEquals(false, modules[i], "Start quiet zone must be white at $i")
        }
        for (i in modules.size - 10 until modules.size) {
            assertEquals(false, modules[i], "End quiet zone must be white at $i")
        }
    }

    @Test
    fun testEan13EncoderProducesStandard95ModulesWithGuards() {
        val eanData = "4006381333931"
        val modules = Barcode1DEncoder.encode(BarcodeType.EAN13, eanData)

        // 9 quiet zone + 3 left guard + 42 left + 5 center guard + 42 right + 3 right guard + 9 quiet zone = 113 modules
        assertEquals(113, modules.size)

        // Check left guard "101" starting at index 9
        assertEquals(true, modules[9])
        assertEquals(false, modules[10])
        assertEquals(true, modules[11])

        // Check center guard "01010" starting at index 9 + 3 + 42 = 54
        assertEquals(false, modules[54])
        assertEquals(true, modules[55])
        assertEquals(false, modules[56])
        assertEquals(true, modules[57])
        assertEquals(false, modules[58])

        // Check right guard "101" starting at index 54 + 5 + 42 = 101
        assertEquals(true, modules[101])
        assertEquals(false, modules[102])
        assertEquals(true, modules[103])
    }
}
