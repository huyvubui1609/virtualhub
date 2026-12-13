package com.virtualhub.cli

import com.virtualhub.cli.diff.SsimEngine
import com.virtualhub.cli.render.HeadlessRollRenderer
import com.virtualhub.cli.render.RenderConfig
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.io.File
import javax.imageio.ImageIO
import kotlin.system.exitProcess

const val EXIT_SUCCESS = 0
const val EXIT_REGRESSION_FAILED = 1
const val EXIT_ERROR = 2

fun main(args: Array<String>) {
    val exitCode = runCli(args)
    if (exitCode != EXIT_SUCCESS) {
        exitProcess(exitCode)
    }
}

/**
 * Main CLI execution router. Returns POSIX exit code.
 */
fun runCli(args: Array<String>): Int {
    if (args.isEmpty() || args.contains("--help") || args.contains("-h")) {
        printUsage()
        return if (args.isEmpty()) EXIT_ERROR else EXIT_SUCCESS
    }

    if (args.contains("--version") || args.contains("-v")) {
        println("VirtualHub Headless CLI Visual Regression Runner v0.4.0")
        return EXIT_SUCCESS
    }

    val verbose = args.contains("--verbose") ||
        System.getenv("VIRTUALHUB_DEBUG") in listOf("1", "true", "TRUE") ||
        System.getenv("CI") == "true"

    val command = args[0]
    val cmdArgs = args.drop(1)

    return try {
        when (command) {
            "render" -> handleRender(cmdArgs, verbose)
            "diff" -> handleDiff(cmdArgs, verbose)
            "test" -> handleTest(cmdArgs, verbose)
            else -> {
                System.err.println("❌ Unknown command: '$command'. Expected 'render', 'diff', or 'test'.")
                printUsage()
                EXIT_ERROR
            }
        }
    } catch (e: IllegalArgumentException) {
        System.err.println("❌ Argument error: ${e.message}")
        EXIT_ERROR
    } catch (e: Exception) {
        System.err.println("❌ Fatal execution error: ${e.message}")
        if (verbose) {
            e.printStackTrace()
        }
        EXIT_ERROR
    }
}

private fun handleRender(args: List<String>, verbose: Boolean): Int {
    var inputPath: String? = null
    var outputPath: String? = null
    var widthMm = 80
    var dpi = 203

    var i = 0
    while (i < args.size) {
        when (args[i]) {
            "--input", "-i" -> {
                inputPath = args.getOrNull(i + 1)
                i += 2
            }
            "--output", "-o" -> {
                outputPath = args.getOrNull(i + 1)
                i += 2
            }
            "--width", "-w" -> {
                widthMm = args.getOrNull(i + 1)?.toIntOrNull() ?: 80
                i += 2
            }
            "--dpi" -> {
                dpi = args.getOrNull(i + 1)?.toIntOrNull() ?: 203
                i += 2
            }
            "--verbose" -> i++
            else -> {
                System.err.println("❌ Unknown option for render: ${args[i]}")
                return EXIT_ERROR
            }
        }
    }

    if (outputPath == null) {
        System.err.println("❌ Missing required argument: --output <receipt.png>")
        return EXIT_ERROR
    }

    val bytes = readInputBytes(inputPath)
    if (bytes.isEmpty()) {
        System.err.println("❌ Input byte stream is empty.")
        return EXIT_ERROR
    }

    val config = RenderConfig.forWidth(widthMm, dpi)
    val renderer = HeadlessRollRenderer(verbose = verbose)
    val outFile = File(outputPath)

    renderer.renderToFile(bytes, outFile, config)
    println("✅ Rendered receipt to: ${outFile.absolutePath} (${config.widthMm}mm / ${config.widthDots}px @ ${config.dpi} DPI)")
    return EXIT_SUCCESS
}

private fun handleDiff(args: List<String>, verbose: Boolean): Int {
    var actualPath: String? = null
    var goldenPath: String? = null
    var threshold = 0.99
    var diffOutPath: String? = null

    var i = 0
    while (i < args.size) {
        when (args[i]) {
            "--actual", "-a" -> {
                actualPath = args.getOrNull(i + 1)
                i += 2
            }
            "--golden", "-g" -> {
                goldenPath = args.getOrNull(i + 1)
                i += 2
            }
            "--threshold", "-t" -> {
                threshold = args.getOrNull(i + 1)?.toDoubleOrNull() ?: 0.99
                i += 2
            }
            "--diff-out", "-d" -> {
                diffOutPath = args.getOrNull(i + 1)
                i += 2
            }
            "--verbose" -> i++
            else -> {
                System.err.println("❌ Unknown option for diff: ${args[i]}")
                return EXIT_ERROR
            }
        }
    }

    if (actualPath == null || goldenPath == null) {
        System.err.println("❌ Missing required arguments: --actual and --golden must be provided.")
        return EXIT_ERROR
    }

    val actualFile = File(actualPath)
    val goldenFile = File(goldenPath)

    if (!goldenFile.exists()) {
        System.err.println("❌ Golden file does not exist: ${goldenFile.absolutePath}")
        return EXIT_ERROR
    }

    val goldenImage = ImageIO.read(goldenFile) ?: run {
        System.err.println("❌ Failed to decode golden image: ${goldenFile.absolutePath}")
        return EXIT_ERROR
    }

    val actualImage: BufferedImage = if (actualFile.name.endsWith(".bin") || actualFile.name.endsWith(".escpos")) {
        val bytes = actualFile.readBytes()
        val renderer = HeadlessRollRenderer(verbose = verbose)
        val config = if (goldenImage.width <= 400) RenderConfig.ROLL_58MM else RenderConfig.ROLL_80MM
        renderer.render(bytes, config)
    } else {
        if (!actualFile.exists()) {
            System.err.println("❌ Actual image file does not exist: ${actualFile.absolutePath}")
            return EXIT_ERROR
        }
        ImageIO.read(actualFile) ?: run {
            System.err.println("❌ Failed to decode actual image: ${actualFile.absolutePath}")
            return EXIT_ERROR
        }
    }

    val engine = SsimEngine(verbose = verbose)
    val result = engine.compare(actualImage, goldenImage, threshold)

    println(result.toString())

    if (!result.passed) {
        val outDiff = File(diffOutPath ?: "diff_highlight.png")
        result.saveDiffImage(outDiff)
        System.err.println("❌ VISUAL REGRESSION DETECTED! SSIM score (${String.format("%.4f", result.score)}) below threshold (${String.format("%.4f", threshold)}).")
        System.err.println("📸 Visual diff highlight saved to: ${outDiff.absolutePath}")
        return EXIT_REGRESSION_FAILED
    }

    if (diffOutPath != null) {
        result.saveDiffImage(File(diffOutPath))
    }

    println("✅ Visual regression check passed: SSIM ${String.format("%.4f", result.score)} >= ${String.format("%.4f", threshold)}")
    return EXIT_SUCCESS
}

private fun handleTest(args: List<String>, verbose: Boolean): Int {
    var inputPath: String? = null
    var goldenPath: String? = null
    var threshold = 0.99
    var outputDir = "./build/reports/visualhub-ci"
    var widthMm = 80

    var i = 0
    while (i < args.size) {
        when (args[i]) {
            "--input", "-i" -> {
                inputPath = args.getOrNull(i + 1)
                i += 2
            }
            "--golden", "-g" -> {
                goldenPath = args.getOrNull(i + 1)
                i += 2
            }
            "--threshold", "-t" -> {
                threshold = args.getOrNull(i + 1)?.toDoubleOrNull() ?: 0.99
                i += 2
            }
            "--output-dir", "-o" -> {
                outputDir = args.getOrNull(i + 1) ?: outputDir
                i += 2
            }
            "--width", "-w" -> {
                widthMm = args.getOrNull(i + 1)?.toIntOrNull() ?: 80
                i += 2
            }
            "--verbose" -> i++
            else -> {
                System.err.println("❌ Unknown option for test: ${args[i]}")
                return EXIT_ERROR
            }
        }
    }

    if (goldenPath == null) {
        System.err.println("❌ Missing required argument: --golden <path>")
        return EXIT_ERROR
    }

    val goldenFile = File(goldenPath)
    if (!goldenFile.exists()) {
        System.err.println("❌ Golden file does not exist: ${goldenFile.absolutePath}")
        return EXIT_ERROR
    }

    val goldenImage = ImageIO.read(goldenFile) ?: run {
        System.err.println("❌ Failed to decode golden image: ${goldenFile.absolutePath}")
        return EXIT_ERROR
    }

    // Auto-detect paper width from golden image if not explicitly set
    if (goldenImage.width <= 400 && widthMm == 80) {
        widthMm = 58
    }

    val bytes = readInputBytes(inputPath)
    if (bytes.isEmpty()) {
        System.err.println("❌ Input ESC/POS stream is empty.")
        return EXIT_ERROR
    }

    val outDir = File(outputDir)
    outDir.mkdirs()

    val actualPngFile = File(outDir, "actual.png")
    val goldenCopyFile = File(outDir, "golden.png")
    val diffFile = File(outDir, "diff_highlight.png")

    // Copy golden for easy artifact inspection
    goldenFile.copyTo(goldenCopyFile, overwrite = true)

    val config = RenderConfig.forWidth(widthMm)
    val renderer = HeadlessRollRenderer(verbose = verbose)
    val actualImage = renderer.renderToFile(bytes, actualPngFile, config)

    val engine = SsimEngine(verbose = verbose)
    val result = engine.compare(actualImage, goldenImage, threshold)

    println(result.toString())

    if (!result.passed) {
        result.saveDiffImage(diffFile)
        System.err.println("❌ REGRESSION TEST FAILED!")
        System.err.println("   Actual:   ${actualPngFile.absolutePath}")
        System.err.println("   Golden:   ${goldenCopyFile.absolutePath}")
        System.err.println("   Diff:     ${diffFile.absolutePath}")
        System.err.println("   SSIM:     ${String.format("%.4f", result.score)} < threshold ${String.format("%.4f", threshold)}")
        return EXIT_REGRESSION_FAILED
    }

    println("✅ REGRESSION TEST PASSED! SSIM: ${String.format("%.4f", result.score)} >= ${String.format("%.4f", threshold)}")
    return EXIT_SUCCESS
}

private fun readInputBytes(inputPath: String?): ByteArray {
    return if (inputPath == null || inputPath == "-" || inputPath == "stdin") {
        val buffer = ByteArrayOutputStream()
        val inStream = System.`in`
        val chunk = ByteArray(4096)
        var read: Int
        while (inStream.read(chunk).also { read = it } != -1) {
            buffer.write(chunk, 0, read)
        }
        buffer.toByteArray()
    } else {
        val file = File(inputPath)
        require(file.exists()) { "Input file not found: ${file.absolutePath}" }
        file.readBytes()
    }
}

private fun printUsage() {
    println(
        """
        =============================================================================
        VirtualHub Headless CLI Visual Regression Runner (:cli-ci)
        =============================================================================
        Usage:
          virtualhub-cli <command> [options]

        Commands:
          render   Convert ESC/POS bytecode into high-resolution PNG receipt roll.
                   --input, -i <path|stdin|->    Input byte file or stdin stream
                   --output, -o <receipt.png>    Output PNG file destination
                   [--width, -w 58|80]           Paper width in mm (default: 80)
                   [--dpi 203]                   Target printhead DPI (default: 203)

          diff     Compare two images using structural similarity index measure (SSIM).
                   --actual, -a <actual.png|bin> Actual rendered PNG or ESC/POS bin
                   --golden, -g <golden.png>     Golden reference snapshot PNG
                   [--threshold, -t 0.99]        Minimum SSIM score (default: 0.99)
                   [--diff-out, -d <diff.png>]   Output visual diff highlight PNG

          test     Integrated pipeline: ESC/POS -> Headless Render -> SSIM Golden Diff.
                   --input, -i <input.bin>       Input ESC/POS bytecode file
                   --golden, -g <golden.png>     Golden reference snapshot PNG
                   [--threshold, -t 0.99]        Minimum SSIM score (default: 0.99)
                   [--output-dir, -o <dir>]      Artifacts dir (actual, golden, diff)
                   [--width, -w 58|80]           Paper width in mm (default: auto)

        Global Options:
          --verbose                              Enable verbose diagnostic logging
          --version, -v                          Show version information
          --help, -h                             Display this help message

        Exit Codes:
          0: Success / SSIM passed
          1: Visual Regression Failed (SSIM < threshold)
          2: Argument syntax error or I/O failure
        """.trimIndent()
    )
}
