package com.virtualhub.cli

import com.virtualhub.cli.render.HeadlessRollRenderer
import com.virtualhub.cli.render.RenderConfig
import java.io.File
import kotlin.test.*

class CliRunnerE2ETest {

    private val tempDir = File("build/tmp/test-cli-e2e").apply { mkdirs() }
    private val fixturesDir = File("src/test/resources/fixtures")

    @BeforeTest
    fun setUp() {
        FixtureData.ensureFixturesGenerated(fixturesDir)
    }

    @Test
    fun testCliHelpAndVersion() {
        val codeVersion = runCli(arrayOf("--version"))
        assertEquals(EXIT_SUCCESS, codeVersion)

        val codeHelp = runCli(arrayOf("--help"))
        assertEquals(EXIT_SUCCESS, codeHelp)

        val codeEmpty = runCli(arrayOf())
        assertEquals(EXIT_ERROR, codeEmpty)

        val codeUnknown = runCli(arrayOf("invalid_command"))
        assertEquals(EXIT_ERROR, codeUnknown)
    }

    @Test
    fun testCliRenderCommand() {
        val binFile = File(fixturesDir, "sample_receipt_58mm.bin")
        val outFile = File(tempDir, "e2e_render_58mm.png")

        val exitCode = runCli(
            arrayOf(
                "render",
                "--input", binFile.absolutePath,
                "--output", outFile.absolutePath,
                "--width", "58"
            )
        )

        assertEquals(EXIT_SUCCESS, exitCode)
        assertTrue(outFile.exists() && outFile.length() > 0)
    }

    @Test
    fun testCliDiffCommandWithImages() {
        val binFile = File(fixturesDir, "sample_barcode_80mm.bin")
        val actualPng = File(tempDir, "e2e_barcode_actual.png")
        val goldenPng = File(fixturesDir, "sample_barcode_80mm_golden.png")

        // Render actual image
        HeadlessRollRenderer().renderToFile(binFile.readBytes(), actualPng, RenderConfig.ROLL_80MM)

        val exitCode = runCli(
            arrayOf(
                "diff",
                "--actual", actualPng.absolutePath,
                "--golden", goldenPng.absolutePath,
                "--threshold", "0.98"
            )
        )

        assertEquals(EXIT_SUCCESS, exitCode)
    }

    @Test
    fun testCliTestPipelineSuccess() {
        val binFile = File(fixturesDir, "sample_qrcode_80mm.bin")
        val goldenPng = File(fixturesDir, "sample_qrcode_80mm_golden.png")
        val runOutputDir = File(tempDir, "pipeline_success_out")

        val exitCode = runCli(
            arrayOf(
                "test",
                "--input", binFile.absolutePath,
                "--golden", goldenPng.absolutePath,
                "--threshold", "0.98",
                "--output-dir", runOutputDir.absolutePath,
                "--width", "80"
            )
        )

        assertEquals(EXIT_SUCCESS, exitCode)
        assertTrue(File(runOutputDir, "actual.png").exists())
        assertTrue(File(runOutputDir, "golden.png").exists())
    }

    @Test
    fun testCliTestPipelineRegressionFailureProducesArtifacts() {
        val binFile = File(fixturesDir, "sample_receipt_58mm.bin")
        // Modify bytes to cause visual regression
        val corruptedBytes = binFile.readBytes().copyOf()
        // Overwrite some bytes in the middle with 'X'
        for (i in 50..120) {
            if (i < corruptedBytes.size) corruptedBytes[i] = 'X'.code.toByte()
        }
        val corruptedBin = File(tempDir, "corrupted_receipt.bin")
        corruptedBin.writeBytes(corruptedBytes)

        val goldenPng = File(fixturesDir, "sample_receipt_58mm_golden.png")
        val runOutputDir = File(tempDir, "pipeline_fail_out")

        val exitCode = runCli(
            arrayOf(
                "test",
                "--input", corruptedBin.absolutePath,
                "--golden", goldenPng.absolutePath,
                "--threshold", "0.98",
                "--output-dir", runOutputDir.absolutePath,
                "--width", "58"
            )
        )

        assertEquals(EXIT_REGRESSION_FAILED, exitCode)
        assertTrue(File(runOutputDir, "actual.png").exists(), "actual.png must be emitted on failure")
        assertTrue(File(runOutputDir, "golden.png").exists(), "golden.png must be emitted on failure")
        assertTrue(File(runOutputDir, "diff_highlight.png").exists(), "diff_highlight.png must be emitted on failure")
    }

    @Test
    fun testCliErrorOnMissingFiles() {
        val exitCode = runCli(
            arrayOf(
                "test",
                "--input", "non_existent_file.bin",
                "--golden", "non_existent_golden.png"
            )
        )
        assertEquals(EXIT_ERROR, exitCode)
    }
}
