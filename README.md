# VirtualHub
> **Cross-Platform Virtual Hardware Peripheral, POS Protocol Mocking Engine & Universal Driver SDK**

[![CI Gate](https://github.com/huyvubui1609/virtualhub/actions/workflows/ci.yml/badge.svg)](https://github.com/huyvubui1609/virtualhub/actions/workflows/ci.yml)
[![Release](https://img.shields.io/badge/Release-v0.6.0-blue.svg?logo=github)](https://github.com/huyvubui1609/virtualhub/releases)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.0.21-7F52FF.svg?logo=kotlin&logoColor=white)](https://kotlinlang.org)
[![Compose Desktop](https://img.shields.io/badge/Compose_Desktop-1.7.0-4285F4.svg?logo=jetpackcompose&logoColor=white)](https://www.jetbrains.com/compose-multiplatform/)
[![Android API](https://img.shields.io/badge/Android-API%2024%2B-34A853.svg?logo=android&logoColor=white)](https://developer.android.com)
[![Protocol](https://img.shields.io/badge/Protocol-Epson%20ESC%2FPOS%20Standard-informational.svg)](docs/specs/)
[![Isolation](https://img.shields.io/badge/Isolation-Local%20LAN-success.svg)](BRD.md)
[![License](https://img.shields.io/badge/License-PolyForm%20Noncommercial%201.0.0-blue.svg)](LICENSE)

---

## Overview

Engineering software for physical POS peripherals such as thermal receipt printers, barcode scanners, and cash drawers can require access to expensive hardware:

1. **Hardware cost:** Commercial thermal printers, barcode scanners, and cash drawers may be unavailable to developers who need to test hardware-integrated applications.
2. **Cloud CI/CD:** Physical hardware cannot be connected directly to most cloud runners, so receipt formatting and hardware failure states need a software emulator for automated testing.
3. **Driver Fragmentation & Interleaved Wire Corruption:** Traditional vendor SDKs are proprietary, closed-source, and leak memory. Furthermore, concurrent asynchronous printing from multiple threads or coroutines frequently causes interleaved byte corruption on the wire.

### VirtualHub Features
**VirtualHub** (`VIRTUALHUB-CORE-V1`) provides software peripherals for development and testing:
- **Virtual Peripheral Studio (`:studio`):** A Compose Desktop (JVM) emulator with a 2D thermal paper roll canvas (58mm/80mm at 203 DPI), Java NIO TCP (`:9100`), WebSocket (`:9101`), Zeroconf mDNS discovery, and mechanical audio playback. The web build is not implemented.
- **Universal Driver SDK (`:sdk`):** A zero-dependency, pure Kotlin Multiplatform driver library targeting Android (API 24+) and iOS (via `VirtualHubKit` static framework) with a fluent `ReceiptBuilder` DSL, Channel-based atomic command serialization, non-blocking socket transport (Java NIO on Android, native POSIX sockets on iOS), WebSocket transport, and Zeroconf/Bonjour auto-discovery.
- **iOS Receipt Viewer (`iosApp/`):** A SwiftUI app that renders bundled ESC/POS samples and local `.bin` files through the shared Kotlin Multiplatform `:core` engine.
- **Headless Visual Regression CLI (`:cli-ci`):** A standalone headless command-line runner that decodes raw ESC/POS byte dumps, renders offscreen Skia receipt images, and enforces automated **Structural Similarity Index Measure (SSIM)** pixel gates in cloud CI/CD pipelines.
- **Sample POS Showcase App (`:sample-pos`):** A Jetpack Compose Android POS application demonstrating retail workflows, dynamic VietQR generation, itemized carts, and live hardware fault monitoring ([Download sample APK](https://github.com/huyvubui1609/virtualhub/releases/download/v0.6.0/virtualhub-sample-pos-v0.6.0.apk)).

---

## Platforms

| Platform | Implementation | Verification |
| :--- | :--- | :--- |
| Desktop JVM | Compose Desktop `:studio` | Local builds and CI |
| Android | `:sdk` and Jetpack Compose `:sample-pos` | Android JVM builds and CI |
| iOS | SwiftUI Receipt Viewer & Printer Workbench in `iosApp/` with shared `:core` and `:sdk` (`VirtualHubKit`) | Unit and UI tests on iPhone simulator in CI with local stub printer; manual verification on real iPhone via Sideloadly |

The shared `:core` targets Kotlin/JVM and iOS (arm64 and simulator). Android uses the JVM target.

<table>
  <tr>
    <td align="center"><img src="docs/ios/receipt-list.png" alt="iOS Receipt Viewer sample list" width="220"><br><sub>Sample list</sub></td>
    <td width="16"></td>
    <td align="center"><img src="docs/ios/rendered-receipt-58mm.png" alt="iOS Receipt Viewer rendered 58 mm receipt" width="220"><br><sub>Rendered 58 mm receipt</sub></td>
    <td width="16"></td>
    <td align="center"><img src="docs/ios/print-workbench.png" alt="iOS Printer Workbench live printing" width="220"><br><sub>Printer Workbench</sub></td>
  </tr>
</table>

See [iosApp/README.md](iosApp/README.md) for the build and installation workflow.

### Rendered Receipts

The `:cli-ci` renderer produced these images from the sample ESC/POS byte dumps. CI uses them as golden references for the SSIM check.

| 58 mm text receipt | 80 mm Code128 barcode | 80 mm VietQR (QR Model 2) |
| :---: | :---: | :---: |
| <img src="cli-ci/src/test/resources/fixtures/sample_receipt_58mm_golden.png" alt="Rendered 58 mm cafe receipt" width="240"> | <img src="cli-ci/src/test/resources/fixtures/sample_barcode_80mm_golden.png" alt="Rendered 80 mm supermarket receipt with Code128 barcode" width="280"> | <img src="cli-ci/src/test/resources/fixtures/sample_qrcode_80mm_golden.png" alt="Rendered 80 mm VietQR payment slip with QR code" width="280"> |

---

## Traditional Hardware and VirtualHub

| Evaluation Metric | Traditional POS Hardware Development | VirtualHub Emulation & Driver Engine |
| :--- | :--- | :--- |
| **Equipment Cost** | Physical printer and peripheral purchases | Software emulation |
| **Cloud CI/CD Automated Testing** | Requires physical paper and manual inspection | Automated SSIM snapshot regression (`:cli-ci`) |
| **Fault Injection (Paper Out, Cover Open)** | Physically opening the printer lid or creating jams | UI and telemetry fault simulation (`DLE EOT`) |
| **Networking & Connectivity** | Proprietary serial/USB adapters or closed SDKs | RAW TCP (`:9100`), WebSocket (`:9101`), mDNS |
| **Driver Concurrency Safety** | Interleaved bytes are possible across threads | Coroutine Channel Actor + Mutex atomic queue |
| **Developer Feedback** | Waste from paper rolls and mechanical wear | Skia 2D roll and mechanical audio |
| **Network Privacy** | Vendor software may use external services | Runs on the local network; no cloud services are used for emulation |

---

## Architecture and Monorepo Layout

VirtualHub is designed as a high-cohesion, low-coupling monorepo strictly isolating protocol parsing, UI presentation, network transport, and automated verification:

```mermaid
flowchart TB
    subgraph ClientSpace["Client Layer (Android POS Application)"]
        POSApp["Retail / POS App Logic (:sample-pos)"]
        subgraph AndroidSDK[":sdk (Pure Kotlin Multiplatform SDK)"]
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

    subgraph NetworkBoundary["Local Wire Transport Bus (LAN)"]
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
| **`:core`** | **Kotlin Multiplatform:** JVM, Android (via JVM), iOS (arm64 + simulator) | Protocol parsing engine. Contains the deterministic octet-by-octet streaming Finite State Machine (`BytecodeFsm`), AST node generation, 1-bit monochrome rasterizer, 1D/2D barcode encoders (Code128, EAN-13, QR Code Model 2), and out-of-band telemetry (`DLE EOT`). Zero GUI, zero network. |
| **`:studio`** | **Compose Desktop** (JVM) | Real-time hardware emulation workbench. Runs a non-blocking Java NIO TCP Server (`9100`), RFC 6455 WebSocket Server (`9101`), jMDNS Zeroconf service broadcaster (`_escpos._tcp.local`), Skiko 2D continuous thermal roll canvas at 60 FPS, and low-latency mechanical audio pipeline (`cutter_mechanical.wav`, `solenoid_kick.wav`). A web build is not implemented. |
| **`:sdk`** | **Kotlin Multiplatform:** Android Native (API 24+) & iOS (`VirtualHubKit`) | Zero-dependency peripheral driver client. Provides a fluent `ReceiptBuilder` DSL, Coroutine Channel Actor with Mutex locking to eliminate interleaved byte corruption, non-blocking socket transport (Java NIO on Android, native POSIX sockets on iOS), WebSocket transport, and mDNS / Bonjour discovery (`NsdManager` / `NWBrowser`). |
| **`iosApp/`** | **SwiftUI** (iOS 16+) | Receipt Viewer app that converts ESC/POS fixtures and imported files into a rendered receipt using the shared `:core` engine. |
| **`:cli-ci`** | **Headless JVM Executable** | Standalone command-line visual regression runner. Consumes raw ESC/POS byte streams from stdin or disk, renders offscreen Skiko surfaces to PNG, and executes SSIM pixel diffs to guard against UI regressions in CI. |
| **`:sample-pos`** | **Android Mobile / Tablet** (API 24+) | Showcase Coffee Roastery Point-of-Sale app built with Jetpack Compose, showcasing mDNS auto-discovery, itemized cart management, dynamic VietQR generation, and live hardware telemetry monitoring. |

---

## Quickstart

Experience full Point-of-Sale hardware emulation on your desktop without configuring external dependencies.

### Step 1: Clone the Repository
```bash
git clone https://github.com/huyvubui1609/virtualhub.git
cd virtualhub
```

### Step 2: Launch Virtual Peripheral Studio
Launch the Compose Desktop workbench on Windows:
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

## Universal Peripheral Driver SDK (`:sdk`) (Android & iOS)

The VirtualHub Android SDK provides a coroutine-based driver for thermal receipt printers.

### Gradle Dependency
Add `:sdk` to your Android application module:
```kotlin
// build.gradle.kts
dependencies {
    implementation(project(":sdk"))
    // Or via published artifact:
    // implementation("com.virtualhub:sdk:0.6.0")
}
```

### Complete POS Receipt Example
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
        println("Scanning for local ESC/POS printers...")
        val printerInfo = discoveryManager.discoverPrinters().first()
        println("Discovered: ${printerInfo.serviceName} at ${printerInfo.host}:${printerInfo.port}")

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
            System.err.println("Cannot print: Printer is offline or cover is open!")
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
            is PrintResult.Success -> println("Receipt printed successfully (${result.bytesSent} bytes transmitted)!")
            is PrintResult.Failure -> System.err.println("Print failed: ${result.error.message}")
        }

        printer.close()
    }
}
```

### Swift iOS Example (`VirtualHubKit`)
On iOS, the SDK is packaged as `VirtualHubKit.framework` (exporting `:core` and `:sdk`). The `VirtualHubSdk` helper provides clean, idiomatic Swift interop without companion object or unsigned type friction:

```swift
import SwiftUI
import VirtualHubKit

// 1. Configure client connection options
let options = ConnectionOptions(
    connectTimeoutMs: 5_000,
    writeTimeoutMs: 10_000,
    readTimeoutMs: 5_000,
    maxReconnectAttempts: 5,
    baseReconnectDelayMs: 500,
    maxReconnectDelayMs: 15_000,
    keepAlive: true,
    tcpNoDelay: true
)

// 2. Instantiate TCP or WebSocket printer
let printer = VirtualHubSdk.shared.createTcpPrinter(
    host: "192.168.1.50",
    port: 9100,
    options: options
)

// 3. Observe connection lifecycle & hardware telemetry via reactive flows
let connectionWatch = VirtualHubSdk.shared.watchConnectionState(printer: printer) { state in
    if VirtualHubSdk.shared.isConnected(state: state) {
        print("Printer is ONLINE!")
    }
}
let statusWatch = VirtualHubSdk.shared.watchPrinterStatus(printer: printer) { status in
    print("Paper out: \(status.paperOut) | Cover open: \(status.coverOpen)")
}

// 4. Construct receipt using fluent DSL & transmit atomically
let builder = VirtualHubSdk.shared.createReceiptBuilder(paperWidthMm: 80, dpi: 203)
_ = builder.initialize()
_ = builder.align(alignment: Alignment.center)
_ = builder.textLine(line: "VIRTUAL CAFE", style: TextStyle.companion.DEFAULT)
_ = builder.textLine(line: "----------------", style: TextStyle.companion.DEFAULT)
_ = builder.twoColumnRow(left: "Espresso", right: "$3.50", leftStyle: TextStyle.companion.DEFAULT, rightStyle: TextStyle.companion.DEFAULT)
_ = builder.twoColumnRow(left: "Croissant", right: "$4.25", leftStyle: TextStyle.companion.DEFAULT, rightStyle: TextStyle.companion.DEFAULT)
_ = VirtualHubSdk.shared.addHorizontalRule(builder: builder, charString: "-", length: 32)
_ = builder.twoColumnRow(left: "TOTAL", right: "$7.75", leftStyle: TextStyle.companion.DEFAULT, rightStyle: TextStyle.companion.DEFAULT)
_ = builder.feed(lines: 2)
_ = builder.cut(partial: false, feedBeforeCutDots: 24)

Task {
    let result = try await VirtualHubSdk.shared.print(printer: printer, builder: builder)
    if VirtualHubSdk.shared.isSuccess(result: result) {
        let bytes = VirtualHubSdk.shared.getBytesSent(result: result)
        print("Print successful: \(bytes) bytes transmitted!")
    }
}
```

---

## Headless CI and Visual Regression (`:cli-ci`)

`virtualhub-cli` supports visual regression testing of receipt printing in headless CI environments (Linux `$DISPLAY` unset or Windows Server).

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

### GitHub Actions CI Workflow Template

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

          echo "Testing Coffee POS 58mm Receipt..."
          $CLI test \
            --input "cli-ci/src/test/resources/fixtures/sample_receipt_58mm.bin" \
            --golden "cli-ci/src/test/resources/fixtures/sample_receipt_58mm_golden.png" \
            --threshold 0.95 \
            --output-dir "$REPORT_DIR/receipt_58mm"

          echo "Testing VietQR 80mm Receipt..."
          $CLI test \
            --input "cli-ci/src/test/resources/fixtures/sample_qrcode_80mm.bin" \
            --golden "cli-ci/src/test/resources/fixtures/sample_qrcode_80mm_golden.png" \
            --threshold 0.95 \
            --output-dir "$REPORT_DIR/qrcode_80mm"

          echo "POS layout snapshots checked with SSIM >= 0.95!"

      - name: Upload Visual Diff Artifacts on Failure
        if: failure()
        uses: actions/upload-artifact@v4
        with:
          name: visual-regression-failures
          path: build/reports/visualhub-ci/
          retention-days: 14
```

---

## ESC/POS Command Support Matrix

VirtualHub's streaming Finite State Machine (`:core`) strictly implements standard ESC/POS opcodes with Little-Endian multi-byte length evaluation ($L = pL + pH \times 256$):

| Opcode (Hex) | ASCII / Command | Description & Parameters | Core AST Node | Studio / Skia Support |
| :--- | :--- | :--- | :--- | :---: |
| `0x1B 0x40` | `ESC @` | Initialize printer; reset registers and buffer context | `ResetPrinterNode` | Supported |
| `0x0A` | `LF` | Line feed; prints buffer and feeds paper 1 line | `LineFeedNode(1)` | Supported |
| `0x0D` | `CR` | Carriage return; flushes text buffer | *(Internal Flush)* | Supported |
| `0x09` | `HT` | Horizontal tab | `HorizontalTabNode` | Supported |
| `0x1B 0x64 n` | `ESC d n` | Print and feed $n$ lines ($1 \le n \le 255$) | `LineFeedNode(n)` | Supported |
| `0x1B 0x4A n` | `ESC J n` | Print and feed paper by $n$ dots ($0 \le n \le 255$) | `LineFeedNode(1)` | Supported |
| `0x1B 0x61 n` | `ESC a n` | Alignment: `0`=Left, `1`=Center, `2`=Right | `AlignmentNode` | Supported |
| `0x1B 0x45 n` | `ESC E n` | Bold mode: `0`=Off, `1`=On | `TextStyle(bold)` | Supported |
| `0x1B 0x2D n` | `ESC - n` | Underline: `0`=None, `1`=Single-dot, `2`=Double-dot | `TextStyle(underline)` | Supported |
| `0x1B 0x4D n` | `ESC M n` | Select character font: `0`=Font A, `1`=Font B, `2`=Font C | `TextStyle(font)` | Supported |
| `0x1D 0x21 n` | `GS ! n` | Character size: Width ($1\times..8\times$), Height ($1\times..8\times$) | `TextStyle(size)` | Supported |
| `0x1D 0x42 n` | `GS B n` | Invert black/white reverse printing mode: `0`=Off, `1`=On | `TextStyle(invert)` | Supported |
| `0x1B 0x32` | `ESC 2` | Select default line spacing ($30\text{ dots} \approx 1/6\text{ inch}$) | `LineSpacingNode(30)` | Supported |
| `0x1B 0x33 n` | `ESC 3 n` | Set custom line spacing to $n$ vertical dots | `LineSpacingNode(n)` | Supported |
| `0x1B 0x74 n` | `ESC t n` | Select codepage (PC437, WPC1252, Windows-1258, TCVN-3) | `TextStyle(codepage)` | Supported |
| `0x1D 0x68 n` | `GS h n` | Set 1D barcode height in dots ($1 \le n \le 255$) | `Barcode1DNode` | Supported |
| `0x1D 0x77 n` | `GS w n` | Set 1D barcode module width ($1 \le n \le 6$) | `Barcode1DNode` | Supported |
| `0x1D 0x48 n` | `GS H n` | Set HRI text position: `0`=None, `1`=Above, `2`=Below, `3`=Both | `Barcode1DNode` | Supported |
| `0x1D 0x6B m ...` | `GS k` | 1D Barcode (UPC-A, UPC-E, EAN13, EAN8, Code39, Code128) | `Barcode1DNode` | Supported |
| `0x1D 0x28 0x6B ...`| `GS ( k` | 2D QR Code Model 2 (Fn 165, 167, 169, 180, 181; ECC L/M/Q/H) | `QrCodeNode` | Supported |
| `0x1D 0x76 0x30 ...`| `GS v 0` | 1-bit packed monochrome raster image ($xL, xH, yL, yH$) | `RasterImageNode` | Supported |
| `0x1D 0x56 m [n]` | `GS V` | Paper cut: Full cut, partial cut, feed $n$ dots then cut | `CutPaperNode` | Audio and visual |
| `0x1B 0x70 m t1 t2` | `ESC p` | Cash drawer solenoid pulse: Pin 2/5, On=$t1\times 2$ms, Off=$t2\times 2$ms | `DrawerPulseNode` | Audio and solenoid |
| `0x10 0x04 n` | `DLE EOT n` | Real-time status transmission out-of-band ($< 2\text{ms}$) | `StatusTelemetry` | Supported |

---

## Contributing and Local Testing

Contributions from POS, Android, and QA developers are welcome.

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
- `docs(sdk): clarify mDNS connection timeout options`
- `refactor(core): optimize fsm text buffer byte allocation`

### Semantic Versioning Milestone Tags
VirtualHub releases follow strict [SemVer 2.0.0](https://semver.org/):
- `v0.1.0`: Core Protocol Engine & Bytecode FSM
- `v0.2.0`: Compose Desktop Virtual Peripheral Studio
- `v0.3.0`: Pure Kotlin Android Driver SDK & Channel Actor
- `v0.4.0`: Headless CI Regression Runner & SSIM Engine
- `v0.5.0`: Jetpack Compose Sample POS Application & Visual Design System
- `v0.6.0`: Kotlin Multiplatform Driver SDK (Android + iOS), VirtualHubKit Framework & iOS Printing Support

---

## License

This project is licensed under the **PolyForm Noncommercial License 1.0.0** — see the [LICENSE](LICENSE) file for details. Commercial licensing inquiries can be directed to the repository maintainers.

---

<p align="center">
  <sub>Local LAN emulation · Skia 2D rendering · Automated visual verification</sub>
</p>
