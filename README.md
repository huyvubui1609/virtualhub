# VirtualHub 🖨️⚡
> **Open-Source, Cross-Platform Virtual Hardware Peripheral, POS Protocol Mocking Engine & Universal Driver SDK**

[![CI Gate](https://github.com/huyvubui1609/virtualhub/actions/workflows/ci.yml/badge.svg)](https://github.com/huyvubui1609/virtualhub/actions/workflows/ci.yml)
[![Release](https://img.shields.io/badge/Release-v0.5.0-blue.svg?logo=github)](https://github.com/huyvubui1609/virtualhub/releases)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.0.21-7F52FF.svg?logo=kotlin&logoColor=white)](https://kotlinlang.org)
[![Compose Multiplatform](https://img.shields.io/badge/Compose_Multiplatform-1.7.0-4285F4.svg?logo=jetpackcompose&logoColor=white)](https://www.jetbrains.com/compose-multiplatform/)
[![Android API](https://img.shields.io/badge/Android-API%2024%2B-34A853.svg?logo=android&logoColor=white)](https://developer.android.com)
[![Protocol](https://img.shields.io/badge/Protocol-Epson%20ESC%2FPOS%20Standard-informational.svg)](docs/specs/)
[![Isolation](https://img.shields.io/badge/Isolation-100%25%20Local%20LAN%20%2F%20Zero--Cloud-success.svg)](BRD.md)
[![License](https://img.shields.io/badge/License-PolyForm%20Noncommercial%201.0.0-blue.svg)](LICENSE)

---

## 📖 Executive Summary & Problem Statement

Engineering software for physical hardware peripherals—such as Point of Sale (POS) terminals, thermal receipt printers, barcode scanners, and cash drawers—is one of the most cost-prohibitive and friction-laden domains in modern software engineering:

1. **Prohibitive Procurement Costs:** Commercial thermal printers (Epson TM-T88, Star Micronics), optical barcode scanners (Honeywell, Zebra), and electronic cash drawers cost between **\$300 and \$2,000 per workstation**. Students, independent developers, and remote engineering teams are routinely blocked from building or testing hardware-integrated applications.
2. **The Cloud CI/CD Impasse:** Physical hardware cannot be plugged into cloud runners (GitHub Actions, GitLab CI). Consequently, receipt layout formatting, byte-level packet framing, and hardware connection failure states are almost never covered by automated end-to-end regression testing.
3. **Driver Fragmentation & Interleaved Wire Corruption:** Traditional vendor SDKs are proprietary, closed-source, and leak memory. Furthermore, concurrent asynchronous printing from multiple threads or coroutines frequently causes interleaved byte corruption on the wire.

### The VirtualHub Solution
**VirtualHub** (`VIRTUALHUB-CORE-V1`) eliminates the requirement for physical hardware across development and testing lifecycles by delivering:
- **Virtual Peripheral Studio (`:studio`):** A high-fidelity desktop and web emulator (Compose Multiplatform & Skia) featuring a continuous 2D thermal paper roll canvas (58mm/80mm at 203 DPI), non-blocking Java NIO TCP (`:9100`), WebSocket (`:9101`), Zeroconf mDNS discovery, and synchronized mechanical audio playback (paper cutter and cash drawer solenoid).
- **Universal Android Driver SDK (`:sdk-android`):** A zero-dependency, pure Kotlin driver library (Android API 24+) with a fluent `ReceiptBuilder` DSL, Channel-based atomic command serialization, non-blocking Java NIO socket transport, and mDNS auto-discovery.
- **Headless Visual Regression CLI (`:cli-ci`):** A standalone headless command-line runner that decodes raw ESC/POS byte dumps, renders offscreen Skia receipt images, and enforces automated **Structural Similarity Index Measure (SSIM)** pixel gates in cloud CI/CD pipelines.
- **Sample POS Showcase App (`:sample-pos`):** A production-grade Jetpack Compose Android POS application demonstrating real-world retail workflows, dynamic VietQR generation, itemized carts, and live hardware fault monitoring.

---

## ⚖️ Value Proposition: Traditional Hardware vs. VirtualHub

| Evaluation Metric | Traditional POS Hardware Development | VirtualHub Emulation & Driver Engine |
| :--- | :--- | :--- |
| **Capital Expenditure (CapEx)** | \$300 – \$2,000 per developer station | **\$0 (100% Local Software Emulation)** |
| **Cloud CI/CD Automated Testing** | ❌ Impossible (Requires physical paper & manual inspection) | **✅ Automated SSIM Snapshot Regression Gate (`:cli-ci`)** |
| **Fault Injection (Paper Out, Cover Open)** | ❌ Manual (physically opening printer lid, paper jams) | **✅ 1-Click UI & Telemetry Fault Simulation (`DLE EOT`)** |
| **Networking & Connectivity** | Proprietary serial/USB adapters or closed SDKs | **✅ Standard RAW TCP (`:9100`), WebSocket (`:9101`), mDNS** |
| **Driver Concurrency Safety** | ❌ Prone to interleaved byte corruption across threads | **✅ Coroutine Channel Actor + Mutex Atomic Queue** |
| **Developer Feedback Loop** | High friction (waste paper rolls, mechanical wear) | **✅ Instant 60 FPS Skia 2D roll + Mechanical Audio** |
| **Cloud Privacy & Security** | Data often routed through proprietary vendor clouds | **✅ Strict Zero-Cloud & 100% Local Network Isolation** |

---

## 🏗️ Architecture & Monorepo Topology

VirtualHub is designed as a high-cohesion, low-coupling monorepo strictly isolating protocol parsing, UI presentation, network transport, and automated verification:

```mermaid
flowchart TB
    subgraph ClientSpace["Client Layer (Android POS Application)"]
        POSApp["Retail / POS App Logic (:sample-pos)"]
        subgraph AndroidSDK[":sdk-android (Pure Kotlin SDK)"]
            FluentDSL["Fluent Builder API (ReceiptBuilder)"]
            CommandQueue["Thread-Safe Command Actor (Channel + Mutex)"]
            ByteSerializer["Packet Framing & Endianness Serializer"]
            NetTransport["Transport Abstraction (TCP NIO / WebSocket)"]
            DiscoveryClient["mDNS Zeroconf Resolver (_escpos._tcp)"]
        end
        POSApp --> FluentDSL
        FluentDSL --> CommandQueue
        CommandQueue --> ByteSerializer
        ByteSerializer --> NetTransport
        DiscoveryClient -.->|Auto-Resolve IP & Port| NetTransport
    end

    subgraph NetworkBoundary["Local Wire Transport Bus (Zero-Cloud / LAN)"]
        TCPPort["RAW TCP Socket (Port 9100)"]
        WSPort["WebSocket RFC 6455 (Port 9101)"]
        MDNSBus["mDNS Multicast 224.0.0.251:5353 (_escpos._tcp.local)"]
    end

    NetTransport -->|Raw ESC/POS Stream| TCPPort
    NetTransport -->|Binary WS Frames| WSPort
    DiscoveryClient <-->|DNS-SD Queries| MDNSBus

    subgraph StudioEngine[":studio Hardware Workbench & :core Engine"]
        subgraph Ingestion["Network Ingestion Layer"]
            TcpServer["Non-blocking TCP Server (Ring Buffer)"]
            WsServer["WebSocket Server (Framing Demux)"]
            MdnsDaemon["mDNS Broadcaster (jMDNS)"]
        end
        
        MdnsDaemon <--> MDNSBus
        TCPPort --> TcpServer
        WSPort --> WsServer

        subgraph CoreParser[":core Bytecode Decoding Engine"]
            StreamFSM["ESC/POS Streaming Finite State Machine (FSM)"]
            ASTBuilder["Abstract Syntax Tree (AST) Nodes"]
            TelemetryEngine["Real-time Telemetry (DLE EOT Out-of-Band)"]
        end

        TcpServer -->|Byte Streams| StreamFSM
        WsServer -->|Byte Streams| StreamFSM
        StreamFSM <-->|Intercept < 2ms| TelemetryEngine
        TelemetryEngine -.->|Immediate Status Byte| TcpServer
        TelemetryEngine -.->|Immediate Status Byte| WsServer
        StreamFSM --> ASTBuilder

        subgraph VisualAcousticEngine["Peripherals & Simulation Layer"]
            CanvasPainter["Continuous 2D Skia Canvas (58mm / 80mm Roll)"]
            AudioSynth["Mechanical Audio Synthesizer (Cutter & Solenoid)"]
            DrawerSim["Cash Drawer Solenoid & Sensor Simulation"]
        end

        ASTBuilder --> CanvasPainter
        ASTBuilder --> AudioSynth
        ASTBuilder --> DrawerSim
    end

    subgraph CIRunner[":cli-ci Headless Regression Runner"]
        HeadlessSkia["Headless Skiko Surface Renderer"]
        SsimEngine["Structural Similarity (SSIM) Diff Engine"]
        GoldenFixtures["Golden Reference Snapshots (.png)"]
        
        HeadlessSkia --> SsimEngine
        GoldenFixtures --> SsimEngine
    end

    TCPPort -.->|Byte Stream Dump| HeadlessSkia
```

### Module Roles & Boundaries

| Module | Target Platform | Primary Architectural Responsibility |
| :--- | :--- | :--- |
| **`:core`** | **Pure Kotlin Multiplatform** (`commonMain`) | Protocol parsing engine. Contains the deterministic octet-by-octet streaming Finite State Machine (`BytecodeFsm`), AST node generation, 1-bit monochrome rasterizer, 1D/2D barcode encoders (Code128, EAN-13, QR Code Model 2), and out-of-band telemetry (`DLE EOT`). Zero GUI, zero network. |
| **`:studio`** | **Compose Multiplatform** (Windows & Web) | Real-time hardware emulation workbench. Runs a non-blocking Java NIO TCP Server (`9100`), RFC 6455 WebSocket Server (`9101`), jMDNS Zeroconf service broadcaster (`_escpos._tcp.local`), Skiko 2D continuous thermal roll canvas at 60 FPS, and low-latency mechanical audio pipeline (`cutter_mechanical.wav`, `solenoid_kick.wav`). |
| **`:sdk-android`** | **Android Native** (API 24+) | Zero-dependency, pure Kotlin peripheral driver client. Provides a fluent `ReceiptBuilder` DSL, Coroutine Channel Actor with Mutex locking to eliminate interleaved byte corruption, Java NIO socket transport with automatic reconnection, and Android `NsdManager` mDNS discovery. |
| **`:cli-ci`** | **Headless JVM Executable** | Standalone command-line visual regression runner. Consumes raw ESC/POS byte streams from stdin or disk, renders offscreen Skiko surfaces to PNG, and executes SSIM pixel diffs to guard against UI regressions in CI. |
| **`:sample-pos`** | **Android Mobile / Tablet** (API 24+) | Showcase Coffee Roastery Point-of-Sale app built with Jetpack Compose, showcasing mDNS auto-discovery, itemized cart management, dynamic VietQR generation, and live hardware telemetry monitoring. |

---

## ⚡ 3-Minute Quickstart Guide

Experience full Point-of-Sale hardware emulation on your desktop without configuring external dependencies.

### Step 1: Clone the Repository
```bash
git clone https://github.com/huyvubui1609/virtualhub.git
cd virtualhub
```

### Step 2: Launch Virtual Peripheral Studio
Launch the Compose Multiplatform Desktop workbench on Windows:
```powershell
./gradlew :studio:run
```
*The Studio will launch in Dark Obsidian Hardware Workbench mode, listening on RAW TCP port `9100`, WebSocket port `9101`, and advertising `VirtualHub POS-80` via mDNS Zeroconf.*

### Step 3: Blast Sample ESC/POS Bytes into Port 9100
Open a new terminal session and transmit raw ESC/POS commands directly into the virtual printer:

#### Option A: Windows PowerShell (Pure .NET Socket)
```powershell
$client = New-Object System.Net.Sockets.TcpClient("127.0.0.1", 9100)
$stream = $client.GetStream()

# ESC @ (Initialize) + ESC a 1 (Center) + ESC E 1 (Bold) + Text + LF + GS V 65 0 (Cut)
$bytes = [byte[]](0x1B, 0x40, 0x1B, 0x61, 0x01, 0x1B, 0x45, 0x01) + 
         [System.Text.Encoding]::UTF8.GetBytes("HELLO VIRTUALHUB!`n") + 
         [byte[]](0x1B, 0x45, 0x00, 0x1D, 0x56, 0x41, 0x18)

$stream.Write($bytes, 0, $bytes.Length)
$stream.Flush()
$client.Close()
```

#### Option B: Linux / macOS Terminal (Netcat)
```bash
printf '\x1B@\x1Ba\x01\x1BE\x01HELLO VIRTUALHUB!\x1BE\x00\n\x1DVA\x18' | nc 127.0.0.1 9100
```

**What you will experience:**
1. The receipt roll on the Skia canvas updates immediately at 60 FPS.
2. The mechanical paper cutter audio (`cutter_mechanical.wav`) fires synchronously.
3. The Hex Inspector displays the incoming byte offsets, hex dump, and ASCII representation in real time.

---

## 📱 Developer Guide: Android Peripheral Driver SDK (`:sdk-android`)

The VirtualHub Android SDK delivers a production-grade, thread-safe, coroutine-native driver for thermal receipt printers.

### Gradle Dependency
Add `:sdk-android` to your Android application module:
```kotlin
// build.gradle.kts
dependencies {
    implementation(project(":sdk-android"))
    // Or via published artifact:
    // implementation("com.virtualhub:sdk-android:0.5.0")
}
```

### Complete POS Production Receipt Example
The following production snippet demonstrates zero-config mDNS discovery, reactive connection management, building a rich Vietnamese coffee shop receipt with VietQR, paper cut, and cash drawer actuation:

```kotlin
package com.example.pos

import android.content.Context
import com.virtualhub.core.ast.*
import com.virtualhub.core.telemetry.StatusQueryType
import com.virtualhub.sdk.api.*
import com.virtualhub.sdk.discovery.PrinterDiscoveryManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class PosReceiptController(private val context: Context) {

    private val discoveryManager = PrinterDiscoveryManager(context)
    private val scope = CoroutineScope(Dispatchers.IO)

    fun printCheckoutReceipt() = scope.launch {
        // 1. Auto-discover printer on local Wi-Fi via mDNS Zeroconf
        println("🔍 Scanning for local ESC/POS printers...")
        val printerInfo = discoveryManager.discoverPrinters().first()
        println("✅ Discovered: ${printerInfo.serviceName} at ${printerInfo.host}:${printerInfo.port}")

        // 2. Establish high-performance TCP connection (Port 9100)
        val printer = VirtualHubPrinter.tcp(
            host = printerInfo.host,
            port = printerInfo.port,
            options = ConnectionOptions(
                connectTimeoutMs = 3000L,
                tcpNoDelay = true,
                keepAlive = true
            )
        )

        // 3. Monitor real-time telemetry (Out-of-band DLE EOT)
        val hardwareStatus = printer.queryStatus(StatusQueryType.PRINTER_STATUS)
        if (hardwareStatus.isOffline || hardwareStatus.coverOpen) {
            System.err.println("❌ Cannot print: Printer is offline or cover is open!")
            printer.close()
            return@launch
        }

        // 4. Compose and print rich receipt using the fluent builder DSL
        val result = printer.print {
            // Hardware reset & buffer clear
            initialize()

            // Header Section
            align(Alignment.CENTER)
            textLine("VIRTUALHUB COFFEE ROASTERY", TextStyle(bold = true, size = TextSize.DOUBLE))
            textLine("123 Tech Park, Innovation Way - Tel: 0901.234.567")
            textLine("Wifi: VirtualHub_Coffee | Pass: 88888888")
            horizontalRule('-')

            // Order Metadata
            align(Alignment.LEFT)
            textLine("PHIẾU THANH TOÁN (RECEIPT)", TextStyle(bold = true))
            twoColumnRow("Mã đơn:", "#VH-8821")
            twoColumnRow("Thời gian:", "14/12/2026 09:30:15")
            twoColumnRow("Thu ngân:", "Thu ngân #01")
            horizontalRule('-')

            // Line Items
            twoColumnRow("Cà Phê Muối x2", "70.000 đ")
            twoColumnRow("Bạc Xỉu Đá x1", "32.000 đ")
            twoColumnRow("Croissant Trứng Muối x1", "45.000 đ")

            // Financial Summary
            horizontalRule('=')
            twoColumnRow("Tạm tính:", "147.000 đ")
            twoColumnRow("Thuế VAT (8%):", "11.760 đ")
            feed(1)
            twoColumnRow(
                left = "TỔNG TIỀN:",
                right = "158.760 đ",
                leftStyle = TextStyle(bold = true, size = TextSize.DOUBLE_WIDTH),
                rightStyle = TextStyle(bold = true, size = TextSize.DOUBLE_WIDTH)
            )
            horizontalRule('=')

            // Dynamic VietQR Payment Code
            feed(1)
            align(Alignment.CENTER)
            textLine("Quét mã VietQR để thanh toán:")
            qrCode(
                data = "https://vietqr.me/pay/970422/VIRTUALHUB/158760/ORDER-8821",
                moduleSize = 4,
                ecc = QrErrorCorrection.LEVEL_M
            )
            feed(1)
            textLine("Cảm ơn quý khách & Hẹn gặp lại!", TextStyle(bold = true))

            // Mechanical Actuation: Feed, Cut Paper & Kick Cash Drawer
            feed(3)
            cut(partial = true, feedBeforeCutDots = 24)
            openCashDrawer(pin = DrawerPin.PIN_2, pulseOnMs = 100, pulseOffMs = 500)
        }

        when (result) {
            is PrintResult.Success -> println("🎉 Receipt printed successfully (${result.bytesSent} bytes transmitted)!")
            is PrintResult.Failure -> System.err.println("❌ Print failed: ${result.error.message}")
        }

        printer.close()
    }
}
```

---

## 🤖 Headless CI & Visual Regression Guide (`:cli-ci`)

`virtualhub-cli` enables 100% deterministic visual regression testing of receipt printing in headless CI environments (Linux `$DISPLAY` unset or Windows Server).

### CLI Command Reference

The runner provides three primary subcommands: `render`, `diff`, and `test`.

```bash
# 1. Render raw ESC/POS byte dump into high-resolution PNG image
virtualhub-cli render \
  --input receipt_dump.bin \
  --output rendered_receipt.png \
  --width 80 \
  --dpi 203

# 2. Compare actual PNG against golden reference with SSIM threshold
virtualhub-cli diff \
  --actual rendered_receipt.png \
  --golden golden_receipt.png \
  --threshold 0.95 \
  --diff-out diff_highlight.png

# 3. Integrated single-command CI pipeline (Render -> SSIM Diff -> Artifacts)
virtualhub-cli test \
  --input receipt_dump.bin \
  --golden golden_receipt.png \
  --threshold 0.95 \
  --output-dir build/reports/visualhub-ci
```

### Exit Codes
- `0`: Success / SSIM index strictly meets or exceeds threshold ($\ge 0.95$).
- `1`: Visual Regression Detected (SSIM score below threshold; visual diff highlight PNG generated).
- `2`: Command syntax error or I/O failure.

---

### 📦 GitHub Actions CI Workflow Template

External POS, kiosk, and logistics teams can embed `virtualhub-cli` into their pull request workflows to prevent receipt layout breakages from reaching production:

```yaml
name: POS Receipt Visual Regression Gate

on:
  pull_request:
    branches: [main, develop]
  push:
    branches: [main]

jobs:
  receipt-visual-regression:
    name: Verify Receipt Layout Snapshots
    runs-on: ubuntu-latest

    env:
      JAVA_TOOL_OPTIONS: "-Djava.awt.headless=true -Dorg.jetbrains.skiko.renderApi=SOFTWARE"

    steps:
      - name: Checkout Repository
        uses: actions/checkout@v4

      - name: Set up Java 17
        uses: actions/setup-java@v4
        with:
          distribution: "temurin"
          java-version: "17"
          cache: "gradle"

      - name: Install Linux Headless Graphics & System Fonts
        run: |
          sudo apt-get update -qq
          sudo apt-get install -y --no-install-recommends \
            libgl1 libglx-mesa0 xvfb fontconfig fonts-dejavu-core

      - name: Build VirtualHub Headless CLI Distribution
        run: ./gradlew :cli-ci:installDist

      - name: Execute Receipt Visual Regression Gate
        run: |
          REPORT_DIR="build/reports/visualhub-ci"
          mkdir -p "$REPORT_DIR"
          CLI="./cli-ci/build/install/virtualhub-cli/bin/virtualhub-cli"
          chmod +x "$CLI"

          echo "🚀 Testing Coffee POS 58mm Receipt..."
          $CLI test \
            --input "cli-ci/src/test/resources/fixtures/sample_receipt_58mm.bin" \
            --golden "cli-ci/src/test/resources/fixtures/sample_receipt_58mm_golden.png" \
            --threshold 0.95 \
            --output-dir "$REPORT_DIR/receipt_58mm"

          echo "🚀 Testing VietQR 80mm Receipt..."
          $CLI test \
            --input "cli-ci/src/test/resources/fixtures/sample_qrcode_80mm.bin" \
            --golden "cli-ci/src/test/resources/fixtures/sample_qrcode_80mm_golden.png" \
            --threshold 0.95 \
            --output-dir "$REPORT_DIR/qrcode_80mm"

          echo "✅ All POS layout snapshots verified with SSIM >= 0.95!"

      - name: Upload Visual Diff Artifacts on Failure
        if: failure()
        uses: actions/upload-artifact@v4
        with:
          name: visual-regression-failures
          path: build/reports/visualhub-ci/
          retention-days: 14
```

---

## 📋 ESC/POS Command Support Matrix

VirtualHub's streaming Finite State Machine (`:core`) strictly implements standard ESC/POS opcodes with Little-Endian multi-byte length evaluation ($L = pL + pH \times 256$):

| Opcode (Hex) | ASCII / Command | Description & Parameters | Core AST Node | Studio / Skia Support |
| :--- | :--- | :--- | :--- | :---: |
| `0x1B 0x40` | `ESC @` | Initialize printer; reset registers and buffer context | `ResetPrinterNode` | ✅ Verified |
| `0x0A` | `LF` | Line feed; prints buffer and feeds paper 1 line | `LineFeedNode(1)` | ✅ Verified |
| `0x0D` | `CR` | Carriage return; flushes text buffer | *(Internal Flush)* | ✅ Verified |
| `0x09` | `HT` | Horizontal tab | `HorizontalTabNode` | ✅ Verified |
| `0x1B 0x64 n` | `ESC d n` | Print and feed $n$ lines ($1 \le n \le 255$) | `LineFeedNode(n)` | ✅ Verified |
| `0x1B 0x4A n` | `ESC J n` | Print and feed paper by $n$ dots ($0 \le n \le 255$) | `LineFeedNode(1)` | ✅ Verified |
| `0x1B 0x61 n` | `ESC a n` | Alignment: `0`=Left, `1`=Center, `2`=Right | `AlignmentNode` | ✅ Verified |
| `0x1B 0x45 n` | `ESC E n` | Bold mode: `0`=Off, `1`=On | `TextStyle(bold)` | ✅ Verified |
| `0x1B 0x2D n` | `ESC - n` | Underline: `0`=None, `1`=Single-dot, `2`=Double-dot | `TextStyle(underline)` | ✅ Verified |
| `0x1B 0x4D n` | `ESC M n` | Select character font: `0`=Font A, `1`=Font B, `2`=Font C | `TextStyle(font)` | ✅ Verified |
| `0x1D 0x21 n` | `GS ! n` | Character size: Width ($1\times..8\times$), Height ($1\times..8\times$) | `TextStyle(size)` | ✅ Verified |
| `0x1D 0x42 n` | `GS B n` | Invert black/white reverse printing mode: `0`=Off, `1`=On | `TextStyle(invert)` | ✅ Verified |
| `0x1B 0x32` | `ESC 2` | Select default line spacing ($30\text{ dots} \approx 1/6\text{ inch}$) | `LineSpacingNode(30)` | ✅ Verified |
| `0x1B 0x33 n` | `ESC 3 n` | Set custom line spacing to $n$ vertical dots | `LineSpacingNode(n)` | ✅ Verified |
| `0x1B 0x74 n` | `ESC t n` | Select codepage (PC437, WPC1252, Windows-1258, TCVN-3) | `TextStyle(codepage)` | ✅ Verified |
| `0x1D 0x68 n` | `GS h n` | Set 1D barcode height in dots ($1 \le n \le 255$) | `Barcode1DNode` | ✅ Verified |
| `0x1D 0x77 n` | `GS w n` | Set 1D barcode module width ($1 \le n \le 6$) | `Barcode1DNode` | ✅ Verified |
| `0x1D 0x48 n` | `GS H n` | Set HRI text position: `0`=None, `1`=Above, `2`=Below, `3`=Both | `Barcode1DNode` | ✅ Verified |
| `0x1D 0x6B m ...` | `GS k` | 1D Barcode (UPC-A, UPC-E, EAN13, EAN8, Code39, Code128) | `Barcode1DNode` | ✅ Verified |
| `0x1D 0x28 0x6B ...`| `GS ( k` | 2D QR Code Model 2 (Fn 165, 167, 169, 180, 181; ECC L/M/Q/H) | `QrCodeNode` | ✅ Verified |
| `0x1D 0x76 0x30 ...`| `GS v 0` | 1-bit packed monochrome raster image ($xL, xH, yL, yH$) | `RasterImageNode` | ✅ Verified |
| `0x1D 0x56 m [n]` | `GS V` | Paper cut: Full cut, partial cut, feed $n$ dots then cut | `CutPaperNode` | ✅ Audio + Visual |
| `0x1B 0x70 m t1 t2` | `ESC p` | Cash drawer solenoid pulse: Pin 2/5, On=$t1\times 2$ms, Off=$t2\times 2$ms | `DrawerPulseNode` | ✅ Audio + Solenoid |
| `0x10 0x04 n` | `DLE EOT n` | Real-time status transmission out-of-band ($< 2\text{ms}$) | `StatusTelemetry` | ✅ Verified |

---

## 🛠️ Contributing, Local Testing & Verification

We welcome contributions from POS engineers, mobile architects, and QA specialists worldwide.

### Monorepo Build & Test Verification
Before submitting code, ensure that all test suites and static analysis gates pass with zero warnings and zero errors:

```powershell
# Run comprehensive unit and integration tests across all 4 modules
./gradlew test

# Run static analysis and lint checks
./gradlew check

# Execute full automated pre-commit & security gate
powershell -ExecutionPolicy Bypass -File .\tool\pre_commit_check.ps1
```

### Git Commit Style (Conventional Commits)
All commits follow the [Conventional Commits](https://www.conventionalcommits.org/) specification:
- `feat(scope): add support for barcode Code93 symbology`
- `fix(studio): resolve skia paper cut drop-shadow clipping`
- `docs(sdk-android): clarify mDNS connection timeout options`
- `refactor(core): optimize fsm text buffer byte allocation`

### Semantic Versioning Milestone Tags
VirtualHub releases follow strict [SemVer 2.0.0](https://semver.org/):
- `v0.1.0`: Core Protocol Engine & Bytecode FSM
- `v0.2.0`: Compose Multiplatform Virtual Peripheral Studio
- `v0.3.0`: Pure Kotlin Android Driver SDK & Channel Actor
- `v0.4.0`: Headless CI Regression Runner & SSIM Engine
- `v0.5.0`: Jetpack Compose Sample POS Application & Visual Design System

---

## 📄 License

This project is licensed under the **PolyForm Noncommercial License 1.0.0** — see the [LICENSE](LICENSE) file for details. Commercial licensing inquiries can be directed to the repository maintainers.

---

<p align="center">
  <b>Built with ❤️ by POS & Mobile Engineers for the Global Open-Source Community.</b><br>
  <sub>Zero-Cloud · 100% Local Isolation · Skia 2D Accelerated · Deterministic CI Verification</sub>
</p>
