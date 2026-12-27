# Business Requirements Document (BRD) & Technical Specification

## Project: VirtualHub
**Cross-Platform Hardware Peripheral, POS Protocol Mocking Engine & Universal Driver SDK**

---

### Document Control & Metadata
- **Project Identifier:** `VIRTUALHUB-CORE-V1`
- **Document Version:** 1.1.0 (Release v0.6.0)
- **Classification:** Public Source-Available Architectural Blueprint & System Specification
- **Target Audience:** Point-of-Sale (POS) Engineers, IoT & Logistics Developers, Mobile Hardware Interop Architects, Automated QA Engineers
- **Scope:** Virtual Peripheral Server (desktop JVM; web build not implemented), Universal Driver SDK (Android & iOS via Kotlin Multiplatform; desktop SDK not implemented), iOS Receipt Viewer & Printer Workbench, Automated CI Visual Regression Runner

---

## 1. Executive Summary & Problem Statement

### 1.1 The Industry & Community Problem
Engineering applications that interface with physical hardware peripherals (Point of Sale, retail kiosks, logistics warehouses, smart health devices) represents one of the most cost-prohibitive and friction-laden domains in modern software development:

1. **Prohibitive Hardware Procurement Costs:** Physical thermal receipt printers (Epson, Star Micronics), dedicated 2D barcode scanners (Zebra, Honeywell), EMV payment terminals, and electronic scales cost between \$300 and \$2,000 per developer station. Students, independent developers, and remote engineering teams are routinely blocked from learning or building hardware-integrated applications.
2. **Broken CI/CD & Automated Testing Pipelines:** Physical peripherals cannot be attached to cloud-hosted CI runners (GitHub Actions, GitLab CI). Consequently, print layout formatting, byte-level packet framing, and hardware connection failure states are almost never covered by automated end-to-end regression tests.
3. **Driver Fragmentation & Proprietary Vendor Lock-In:** Hardware manufacturers provide closed-source, platform-specific SDKs with erratic connection lifecycles, memory leaks, and inconsistent error semantics across Android and Windows.

### 1.2 The VirtualHub Vision
**VirtualHub** is a source-available, cross-platform Virtual Hardware Peripheral & POS Protocol Mocking Harness. It eliminates the need for physical hardware during development and testing by delivering:
- A high-fidelity **Virtual Peripheral Studio** (desktop JVM; web build not implemented) that acts as a real-time hardware emulator, receiving raw bytecode over standard network ports and visualizing thermal receipt rendering, paper cuts, barcode emissions, and cash drawer solenoid kicks.
- A standardized, production-grade **Universal Peripheral Driver SDK** (`:sdk`, Android & iOS via Kotlin Multiplatform) providing deterministic connection lifecycle management, automated reconnection, and byte buffer serialization.
- A **SwiftUI iOS Receipt Viewer & Printer Workbench** that renders bundled and imported ESC/POS dumps and prints live to VirtualHub Studio over Wi-Fi through the shared `VirtualHubKit` Kotlin Multiplatform framework.
- A headless **Automated Visual Regression CLI** for continuous integration environments, converting raw ESC/POS byte streams into pixel-perfect PNG receipts for snapshot testing.

```mermaid
flowchart LR
    subgraph ClientHost["Client Device / App (Android POS)"]
        MobileApp["Android POS / Retail App"]
        DriverSDK["VirtualHub Driver SDK (:client:driver)"]
        MobileApp --> DriverSDK
    end

    subgraph NetworkBus["Local Network / Loopback Transports"]
        TCP["Raw TCP Socket (:9100)"]
        WS["WebSocket (RFC 6455)"]
        BLE["Virtual BLE GATT Service"]
    end

    subgraph ServerHost["VirtualHub Peripheral Studio (Desktop JVM)"]
        ProtocolParser["Bytecode Parser & Framing Engine"]
        
        subgraph EmulatedPeripherals["Emulated Hardware Rack"]
            EscPosEngine["ESC/POS Thermal Printer Emulator"]
            ScannerEngine["Barcode / QR / NFC Scanner Dispatcher"]
            DrawerEngine["Cash Drawer Solenoid & Sensor Simulator"]
            TerminalEngine["EMV Payment Terminal Flow Mock"]
        end

        VirtualDisplay["Skia / HTML5 Canvas Visualizer + Paper Cut Audio"]
    end

    DriverSDK --> TCP
    DriverSDK --> WS
    DriverSDK --> BLE
    
    TCP --> ProtocolParser
    WS --> ProtocolParser
    BLE --> ProtocolParser
    
    ProtocolParser --> EscPosEngine
    ProtocolParser --> ScannerEngine
    ProtocolParser --> DrawerEngine
    ProtocolParser --> TerminalEngine
    
    EscPosEngine --> VirtualDisplay
    DrawerEngine --> VirtualDisplay
```

---

## 2. Target Beneficiaries & Value Proposition

- **For Developers & Students:** Access to an interactive hardware lab. Anyone with an Android phone and a Windows computer can learn binary protocol parsing, socket programming, and hardware-attached software architecture without buying expensive peripherals.
- **For Enterprise POS & Retail Teams:** Fast-tracks developer onboarding and enables 100% automated CI test coverage for receipt layout rendering, multi-language font codepages, and connection fault handling.
- **For Field QA & Automation Engineers:** Empirically verify boundary conditions (paper out, print head overheating, connection drop mid-receipt, corrupted byte packets) at the click of a button.

---

## 3. Technology Stack & Architectural Standards

The system design strictly adheres to global hardware communication standards (**Epson ESC/POS Standard**, **Bluetooth SIG BLE GATT v5.3**, **IETF RFC 6455 WebSockets**) and enterprise architecture guidelines:

| Subsystem | Technology Choice | Architectural Standard & Rationale |
| :--- | :--- | :--- |
| **Peripheral Studio (Desktop)** | Compose Desktop (JVM). Web (Wasm) build not implemented. | Cross-platform GPU-accelerated canvas rendering using Skia/Skiko; high-performance local Java NIO TCP/WebSocket server. |
| **Receipt Rendering Engine** | Custom Skia Canvas & 2D Rasterizer | Pixel-accurate emulation of 58mm (384 dots) and 80mm (576 dots) continuous thermal paper roll formatting. |
| **Universal Driver SDK (`:sdk`)** | Kotlin Multiplatform library (Android & iOS via `VirtualHubKit`); shares the protocol engine with `:core` | Modern coroutines-based structured concurrency; zero external dependencies; clean layered architecture. |
| **iOS Receipt Viewer & Workbench** | SwiftUI; static `VirtualHubKit` framework (`:core` + `:sdk`, iOS arm64 + simulator) | Renders receipt samples and provides live network printing over TCP :9100 and WebSocket :9101 on iOS 16+. |
| **Network & Transport Layer** | Raw Non-Blocking Sockets (Java NIO) | Low-latency TCP listener on standard POS RAW port `9100`; RFC 6455 WebSocket server. |
| **Discovery Protocol** | mDNS / DNS-SD (`_escpos._tcp.local`) | Zero-configuration local network discovery allowing Android apps to auto-discover the VirtualHub studio. |
| **Headless CI Runner** | Kotlin / Skiko CLI (JVM) | Standalone command-line executable that consumes raw byte dumps and outputs deterministic PNG snapshots for GitHub Actions. |

---

## 4. Functional Requirements (FR)

### 4.1 Subsystem 1: Virtual ESC/POS Thermal Printer Server
- **FR-PRT-01: Standard Protocol Parsing:** Must parse standard ESC/POS command sequences, including:
  - Hardware Reset (`ESC @`), Text Alignment (`ESC a n`), Font Weight/Double Strike (`ESC E n`, `ESC G n`), Character Sizing (`GS ! n`).
  - Raster Bit-Image Printing (`GS v 0 m xL xH yL yH d1...dk` and modern `GS ( L` graphics commands).
  - 1D & 2D Barcodes (`GS k m d1...dk` for Code128, EAN13, and QR Code Model 2).
  - Paper Cut Actions (`GS V m` full cut and partial cut).
- **FR-PRT-02: Visual Canvas Emulation:** Must render the incoming print stream into an interactive continuous receipt roll in real time, with smooth scrolling, adjustable thermal print density, and realistic paper severance animations.
- **FR-PRT-03: Acoustic Feedback:** Must trigger an authentic mechanical cutter audio sample upon receiving valid cut command bytes.
- **FR-PRT-04: Hardware Status Backchannel:** Must respond accurately to Real-Time Status Transmission queries (`DLE EOT n`) simulating paper present, paper low, cover open, and offline states.

### 4.2 Subsystem 2: Virtual Scanner & Peripheral Dispatcher
- **FR-SCN-01: Multi-Mode Barcode Injection:** Must allow manual or scripted injection of 1D/2D barcode values into the connected client via:
  - Virtual Keyboard Wedge (simulating keystroke latency).
  - Broadcast Intent (simulating Zebra DataWedge / Honeywell scanner SDKs).
  - Virtual Serial / TCP data packets with configurable STX/ETX framing delimiters.
- **FR-SCN-02: NFC / RFID Emulation:** Must simulate contactless card tap events with customizable UID and NDEF payload data.

### 4.3 Subsystem 3: Cash Drawer & EMV Payment Interop Simulator
- **FR-DRW-01: Cash Drawer Solenoid Simulation:** Must recognize cash drawer pulse commands (`ESC p m t1 t2`) and animate a visual cash drawer opening, emitting status updates over the backchannel.
- **FR-EMV-01: Payment Terminal Flow Mock:** Must provide a configurable state machine mocking contactless card insertion, PIN entry simulation, and transaction approval/decline byte sequences.

### 4.4 Subsystem 4: Universal Peripheral Driver SDK (`:sdk`)
- **FR-SDK-01: Unified Client Interface:** Must expose high-level, fluent APIs:
  ```kotlin
  val client = VirtualHubPrinter.connect("192.168.1.100", port = 9100)
  client.text("RECEIPT HEADER", style = TextStyle.BOLD_CENTER)
  client.qrCode("https://vietqr.me/...")
  client.cutPaper(partial = true)
  ```
- **FR-SDK-02: Resilient Reconnection & Backoff:** Must implement exponential backoff reconnection logic with automated buffer flushing upon network dropouts.
- **FR-SDK-03: Thread-Safe Byte Serialization:** Must guarantee atomic write operations preventing interleaved byte corruption when multiple background coroutines trigger print jobs.

---

## 5. Non-Functional Requirements (NFR)

```
┌────────────────────────────────────────────────────────────────────────┐
│                   VIRTUALHUB - NFR PERFORMANCE BUDGETS                 │
├───────────────────────────────────┬────────────────────────────────────┤
│ Metric                            │ Strict Budget Target               │
├───────────────────────────────────┼────────────────────────────────────┤
│ Local Network Processing Latency  │ < 20 ms from socket read to canvas │
│ Canvas Rendering Performance      │ Steady 60 FPS during print scroll  │
│ SDK Memory Footprint              │ < 8 MB active heap allocation      │
│ Zero Cloud Dependency             │ 100% offline & local network only  │
│ CI Headless Processing Speed      │ < 50 ms per receipt image render   │
│ Client OS Support                 │ Android API 24+, iOS 16+, Windows 10/11; web build not implemented │
└───────────────────────────────────┴────────────────────────────────────┘
```

---

## 6. Detailed System Architecture & Sequence Flow

### 6.1 Transaction & Print Execution Sequence

```mermaid
sequenceDiagram
    autonumber
    participant App as Android Client App
    participant SDK as VirtualHub Driver SDK
    participant Hub as VirtualHub Studio Server (:9100)
    participant Parser as Bytecode Parser
    participant Canvas as Virtual Paper Canvas
    participant Audio as Acoustic Synthesizer

    App->>SDK: printReceipt(receiptData)
    SDK->>SDK: Serialize ESC/POS Bytes & Packets
    SDK->>Hub: TCP Socket Stream (RAW Port 9100)
    Hub->>Parser: Ingest Byte Chunk (NIO Buffer)
    
    loop Stream Decoding
        Parser->>Parser: Parse Command (ESC @, ESC a, GS v 0)
        Parser->>Canvas: Draw Raster Text & QR Bitmaps
    end

    Parser->>Parser: Detect Cut Command (GS V 0)
    Parser->>Audio: Play PaperCut.wav
    Parser->>Canvas: Trigger Visual Paper Severance
    Canvas-->>Hub: Render Frame Complete
    Hub-->>SDK: Status ACK (Paper OK, Ready)
    SDK-->>App: PrintResult.Success
```

---

## 7. Implementation Milestones & Roadmap

- **Milestone 1 (Sprint 1 - Core Parser & TCP Engine):**
  - High-performance non-blocking TCP socket server on port 9100.
  - Core ESC/POS byte decoder: text modes, line feeds, margins, alignments.
  - Unit tests validating byte stream decoding against Epson specifications.
- **Milestone 2 (Sprint 2 - Raster Graphics & Visual Paper Canvas):**
  - Implementation of bit-image graphics commands (`GS v 0` and QR rendering).
  - Skia/Canvas continuous thermal paper roll visualization with smooth auto-scroll.
  - Sound effect synthesizer for paper cut and solenoid kick triggers.
- **Milestone 3 (Sprint 3 - Android Driver SDK & Discovery):**
  - Kotlin Android Driver SDK with fluent builder DSL.
  - mDNS zero-config network discovery (`_escpos._tcp.local`).
  - Resilient TCP socket client with auto-reconnect and state flow emission.
- **Milestone 4 (Sprint 4 - Virtual Barcode & Headless CI CLI):**
  - Barcode injection dispatcher (keyboard wedge and socket stream).
  - Headless CLI tool for automated snapshot testing in GitHub Actions CI.
  - Complete documentation, architectural diagrams, and sample integration app.
- **Milestone 5 (Sprint 5 - SwiftUI iOS Receipt Viewer & Sample POS Showcases):**
  - Standalone SwiftUI app rendering bundled and imported ESC/POS byte streams on iOS 16+.
  - Jetpack Compose Android POS reference showcase application (`:sample-pos`).
- **Milestone 6 (Sprint 6 - Kotlin Multiplatform Driver SDK & iOS Printer Workbench):**
  - Migrated driver SDK from Android-only `:sdk-android` to pure Kotlin Multiplatform `:sdk` (Android API 24+ and iOS arm64 / simulator).
  - Common non-blocking socket transport layer (`PlatformSocket`) with native POSIX sockets on iOS and Java NIO on Android.
  - Shared WebSocket client transport and Apple `Network.framework` Bonjour discovery (`_escpos._tcp`).
  - Exported static framework `VirtualHubKit` with Swift interoperability facade (`VirtualHubSdk`).
  - Interactive Printer Workbench in iOS app with automated CI testing against local stub printer on macOS runner.

---

### Document Approval & Sign-Off
- **Architectural Review:** Approved for implementation following Epson ESC/POS standards and modern cross-platform edge engineering guidelines.
