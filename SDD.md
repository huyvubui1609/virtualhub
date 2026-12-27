# Solution Design Document (SDD) & Technical Specification

## Project: VirtualHub
**Cross-Platform Hardware Peripheral, POS Protocol Mocking Engine & Universal Driver SDK**

---

### Document Control & Metadata
- **Document Identifier:** `VIRTUALHUB-SDD-V1`
- **Document Version:** 1.1.0 (Release v0.6.0)
- **Classification:** Definitive Technical Engineering Blueprint
- **Author:** Principal Embedded & Edge Systems Architect
- **Traceability:** Fully implements [BRD.md](BRD.md) (`VIRTUALHUB-CORE-V1`)
- **Status:** Approved & Implemented (Phases 1–6 Complete)

---

## 1. Architectural Blueprint & Monorepo Topology

### 1.1 Monorepo Module Layout
VirtualHub is structured as a high-cohesion, low-coupling monorepo designed to run across Android, iOS, desktop JVM workstations, and automated cloud runners (GitHub Actions CI). The shared `:core` uses Kotlin Multiplatform targets for JVM, Android (via JVM), iOS arm64, and iOS simulator. A web browser build is not implemented.

```
virtualhub/
├── core/                         # Shared Protocol Engine & AST Parser (Pure Kotlin Multiplatform - KMP)
│   ├── src/commonMain/kotlin/
│   │   └── com/virtualhub/core/
│   │       ├── fsm/              # Streaming Bytecode Finite State Machine
│   │       ├── ast/              # Print Command Abstract Syntax Tree Nodes
│   │       ├── raster/           # Monochrome Bit-Image & 1-bit Pixel Rasterizer
│   │       ├── barcode/          # 1D/2D Barcode (Code128, EAN-13, QR Code Model 2)
│   │       ├── codepage/         # Character Code Page Mappings (PC437, WPC1252, TCVN-3)
│   │       └── telemetry/        # Bi-directional Real-time Status (DLE EOT, ASB)
│   └── src/commonTest/kotlin/    # Cross-platform Protocol Unit Tests
├── studio/                       # Virtual Peripheral Studio (Compose Desktop, JVM)
│   ├── src/jvmMain/kotlin/
│   │   └── com/virtualhub/studio/
│   │       ├── canvas/           # Skiko/Skia 2D Continuous Thermal Roll Painter & Shaders
│   │       ├── audio/            # Low-latency Mechanical Cutter & Solenoid Audio Pipeline
│   │       ├── server/           # Java NIO Non-blocking TCP Server (Port 9100) & WebSocket (RFC 6455)
│   │       ├── mdns/             # Zeroconf mDNS Service Broadcaster (jMDNS) (_escpos._tcp.local)
│   │       ├── drawer/           # Cash Drawer Solenoid & Sensor Simulation Controller
│   │       └── ui/               # Compose Desktop Studio Dashboard (Dark Obsidian Workbench)
│   └── src/jvmMain/resources/audio/ # PCM WAV Audio Samples (cutter_cut.wav, solenoid_kick.wav)
├── sdk/                          # Pure Kotlin Multiplatform Peripheral Driver SDK (Android + iOS)
│   ├── src/main/kotlin/
│   │   └── com/virtualhub/sdk/
│   │       ├── api/              # Public Fluent Builder DSL (VirtualHubPrinter, ReceiptBuilder)
│   │       ├── transport/        # Non-blocking Socket NIO & WebSocket Client Transports
│   │       ├── concurrency/      # Thread-Safe Mutex Lock & Coroutine Flow Channel Actor
│   │       ├── protocol/         # Packet Framing, Byte Buffer Serializer & Endianness
│   │       ├── discovery/        # Android NsdManager Zeroconf mDNS Discovery Service
│   │       └── telemetry/        # Bidirectional Hardware Status Polling (DLE EOT / ASB)
│   └── src/test/kotlin/          # SDK Serialization & Concurrency Stress Tests
├── cli-ci/                       # Headless Command-Line Visual Regression Runner
│   ├── bin/                      # CLI Entrypoint (virtualhub-cli)
│   ├── lib/                      # Headless Skia Rasterizer & SSIM Pixel Diff Engine
│   └── test/fixtures/            # Golden ESC/POS Sample Bytes & Reference Snapshots
├── iosApp/                       # SwiftUI iOS Receipt Viewer (iOS 16+, XcodeGen)
│   ├── ReceiptViewer/            # SwiftUI app and bundled ESC/POS fixtures
│   ├── ReceiptViewerTests/       # iOS unit tests
│   └── ReceiptViewerUITests/     # iOS UI tests
└── docs/specs/                   # Byte-level Framing Specs, Opcodes & Bitmask Tables
```

### 1.2 System-Wide Component & Data Flow Diagram

```mermaid
flowchart TB
    subgraph ClientSpace["Client Layer (Android POS Application)"]
        POSApp["Retail / POS App Logic"]
        subgraph AndroidSDK[":sdk (Pure Kotlin Multiplatform SDK)"]
            FluentDSL["Fluent Builder API (VirtualHubPrinter)"]
            CommandQueue["Thread-Safe Command Actor (Channel + Mutex)"]
            ByteSerializer["Packet Framing & Endianness Serializer"]
            NetTransport["Transport Abstraction (TCP NIO / WebSocket)"]
            DiscoveryClient["mDNS Zeroconf Resolver (_escpos._tcp)"]
        end
        POSApp --> FluentDSL
        FluentDSL --> CommandQueue
        CommandQueue --> ByteSerializer
        ByteSerializer --> NetTransport
        DiscoveryClient -.->|Resolve Studio IP:Port| NetTransport
    end

    subgraph NetworkBoundary["Wire Transport Bus"]
        TCPPort["RAW TCP Socket (Port 9100)"]
        WSPort["WebSocket RFC 6455 (Port 9101)"]
        MDNSBus["mDNS Multicast 224.0.0.251:5353"]
    end

    NetTransport -->|Raw ESC/POS Stream| TCPPort
    NetTransport -->|Binary WS Frames| WSPort
    DiscoveryClient <-->|DNS-SD Queries| MDNSBus

    subgraph StudioEngine[":studio Engine & :core Parser"]
        subgraph Transports["Network Ingestion Layer"]
            TcpServer["Non-blocking TCP Server (Ring Buffer Accumulator)"]
            WsServer["WebSocket Server (Framing Demux)"]
            MdnsDaemon["mDNS Advertiser (_escpos._tcp.local)"]
        end
        
        MdnsDaemon <--> MDNSBus
        TCPPort --> TcpServer
        WSPort --> WsServer

        subgraph CoreParser[":core Bytecode Decoding Engine"]
            StreamFSM["ESC/POS Streaming Finite State Machine (FSM)"]
            ASTBuilder["Abstract Syntax Tree (AST) Builder"]
            TelemetryEngine["Real-time Status Engine (DLE EOT / ASB Handler)"]
        end

        TcpServer -->|Streaming Bytes| StreamFSM
        WsServer -->|Streaming Bytes| StreamFSM
        StreamFSM <-->|Out-of-band Intercept| TelemetryEngine
        TelemetryEngine -.->|Immediate Status Byte| TcpServer
        TelemetryEngine -.->|Immediate Status Byte| WsServer
        StreamFSM --> ASTBuilder

        subgraph VisualAcousticEngine["Peripherals & Simulation Layer"]
            CanvasPainter["Continuous 2D Skia Canvas (58mm/80mm Roll)"]
            AudioSynth["Mechanical Audio Synthesizer (SoundPool/Miniaudio)"]
            DrawerSim["Cash Drawer Solenoid & Sensor Controller"]
        end

        ASTBuilder -->|Render Nodes| CanvasPainter
        ASTBuilder -->|Cut Nodes| AudioSynth
        ASTBuilder -->|Cut Nodes| CanvasPainter
        ASTBuilder -->|Pulse Nodes| DrawerSim
        DrawerSim -->|Drawer State Change| TelemetryEngine
    end

    subgraph HeadlessCI[":cli-ci Automated Regression Runner"]
        StdInStream["Raw Byte Stream (stdin / .bin)"]
        CliFSM["Headless Stream FSM"]
        HeadlessCanvas["Offscreen Skia Surface"]
        DiffEngine["Pixel Diff & SSIM Comparator"]
        GoldenPNG["Golden Reference PNG"]
        CIReport["GitHub Actions JUnit / Visual Report"]

        StdInStream --> CliFSM
        CliFSM --> HeadlessCanvas
        HeadlessCanvas --> DiffEngine
        GoldenPNG --> DiffEngine
        DiffEngine --> CIReport
    end
```

---

## 2. Hardware & Protocol Architecture

### 2.1 ESC/POS Streaming Finite State Machine (FSM)

Physical POS printers receive commands as an un-delimited, continuous octet stream over TCP or serial connections. Packets may arrive fragmented at arbitrary byte boundaries (e.g., in the middle of a 2-byte length header or across bitmap pixel arrays).

The parser MUST be implemented as a deterministic, streaming, re-entrant Finite State Machine (FSM) that consumes bytes octet-by-octet without blocking or dropping input:

```mermaid
stateDiagram-v2
    [*] --> STATE_GROUND: Power On / Reset

    STATE_GROUND --> STATE_ESC: Byte == 0x1B (ESC)
    STATE_GROUND --> STATE_GS: Byte == 0x1D (GS)
    STATE_GROUND --> STATE_FS: Byte == 0x1C (FS)
    STATE_GROUND --> STATE_DLE: Byte == 0x10 (DLE)
    STATE_GROUND --> STATE_TEXT_ACCUMULATE: Byte >= 0x20 || Printable
    STATE_GROUND --> STATE_EXECUTE_CONTROL: Byte in (0x0A [LF], 0x0D [CR], 0x09 [HT], 0x0C [FF])

    STATE_EXECUTE_CONTROL --> STATE_GROUND: Dispatch LineFeed / Advance

    STATE_TEXT_ACCUMULATE --> STATE_GROUND: On LF / Control Byte / Escape

    STATE_ESC --> STATE_ESC_DISPATCH: Read Opcode Byte
    STATE_ESC_DISPATCH --> STATE_GROUND: 0x40 (ESC @ - Reset)
    STATE_ESC_DISPATCH --> STATE_READ_PARAM: 0x61 (ESC a n - Align), 0x45 (ESC E n - Bold), 0x2D (ESC - n - Underline)
    STATE_ESC_DISPATCH --> STATE_ESC_PULSE_PARAM: 0x70 (ESC p m t1 t2 - Drawer Pulse)

    STATE_GS --> STATE_GS_DISPATCH: Read Opcode Byte
    STATE_GS_DISPATCH --> STATE_READ_PARAM: 0x21 (GS ! n - Size), 0x42 (GS B n - Invert)
    STATE_GS_DISPATCH --> STATE_GS_CUT_PARAM: 0x56 (GS V m [n] - Cut Paper)
    STATE_GS_DISPATCH --> STATE_GS_RASTER_HEADER: 0x76 (GS v 0 - Raster Bit Image)
    STATE_GS_DISPATCH --> STATE_GS_BARCODE_HEADER: 0x6B (GS k - Barcode)
    STATE_GS_DISPATCH --> STATE_GS_2D_HEADER: 0x28 (GS ( k - QR / 2D Code)

    STATE_GS_RASTER_HEADER --> STATE_GS_RASTER_PAYLOAD: Read m, xL, xH, yL, yH -> Compute Len
    STATE_GS_RASTER_PAYLOAD --> STATE_GROUND: Accumulated (xL + xH*256)*(yL + yH*256) Bytes

    STATE_GS_BARCODE_HEADER --> STATE_GS_BARCODE_PAYLOAD: Read m [n] -> Read Data
    STATE_GS_BARCODE_PAYLOAD --> STATE_GROUND: Complete Barcode String

    STATE_GS_2D_HEADER --> STATE_GS_2D_PAYLOAD: Read pL, pH, cn, fn -> Store/Execute
    STATE_GS_2D_PAYLOAD --> STATE_GROUND: Complete 2D Function

    STATE_DLE --> STATE_DLE_DISPATCH: Byte == 0x04 (EOT)
    STATE_DLE_DISPATCH --> STATE_GROUND: Read n (1..4) -> Emit Real-time Telemetry
```

#### Detailed State Transition Table
| Current State | Input Byte ($b$) | Target State | Internal Action & Buffer Management |
| :--- | :--- | :--- | :--- |
| `STATE_GROUND` | `0x1B` (`ESC`) | `STATE_ESC` | Flush pending text token to AST. |
| `STATE_GROUND` | `0x1D` (`GS`) | `STATE_GS` | Flush pending text token to AST. |
| `STATE_GROUND` | `0x1C` (`FS`) | `STATE_FS` | Flush pending text token to AST. |
| `STATE_GROUND` | `0x10` (`DLE`) | `STATE_DLE` | Out-of-band intercept; does not flush text buffer. |
| `STATE_GROUND` | `0x0A` (`LF`) | `STATE_GROUND` | Flush pending text; emit `LineFeedNode(lines=1)` to AST. |
| `STATE_GROUND` | `0x0D` (`CR`) | `STATE_GROUND` | Ignored if followed by `LF`; otherwise flushes line. |
| `STATE_GROUND` | `0x09` (`HT`) | `STATE_GROUND` | Emit `HorizontalTabNode` (advance to next tab stop). |
| `STATE_GROUND` | $b \ge 0x20$ | `STATE_GROUND` | Append byte to internal character accumulator buffer. |
| `STATE_ESC` | `0x40` (`@`) | `STATE_GROUND` | Emit `ResetPrinterNode`; reset graphics & font context. |
| `STATE_ESC` | `0x61` (`a`) | `STATE_PARAM_1` | Await 1 byte: Alignment ($0$: Left, $1$: Center, $2$: Right). |
| `STATE_ESC` | `0x45` (`E`) | `STATE_PARAM_1` | Await 1 byte: Bold mode ($n \ \& \ 0x01$). |
| `STATE_ESC` | `0x2D` (`-`) | `STATE_PARAM_1` | Await 1 byte: Underline mode ($0$: Off, $1$: 1-dot, $2$: 2-dot). |
| `STATE_ESC` | `0x4D` (`M`) | `STATE_PARAM_1` | Await 1 byte: Font selection ($0$: Font A, $1$: Font B, $2$: Font C). |
| `STATE_ESC` | `0x32` (`2`) | `STATE_GROUND` | Set line spacing to default: $1/6\text{ inch} = 30\text{ dots}$. |
| `STATE_ESC` | `0x33` (`3`) | `STATE_PARAM_1` | Await 1 byte: Custom line spacing ($n/180\text{ inch}$ or $n/360\text{ inch}$). |
| `STATE_ESC` | `0x74` (`t`) | `STATE_PARAM_1` | Await 1 byte: Active character codepage table index $n$. |
| `STATE_ESC` | `0x70` (`p`) | `STATE_PARAM_DRAWER` | Await 3 bytes: $m$ (pin connector), $t1$ (on-time), $t2$ (off-time). |
| `STATE_GS` | `0x21` (`!`) | `STATE_PARAM_1` | Await 1 byte: Text magnification ($H_{mag} = n \& 0x0F, W_{mag} = (n \gg 4) \& 0x0F$). |
| `STATE_GS` | `0x42` (`B`) | `STATE_PARAM_1` | Await 1 byte: White/Black reverse mode ($0$: Off, $1$: On). |
| `STATE_GS` | `0x56` (`V`) | `STATE_PARAM_CUT` | Read cut mode $m$: if $m \in \{0, 1, 48, 49\}$ cut immediately; if $m \in \{65, 66\}$ read feed byte $n$. |
| `STATE_GS` | `0x76` (`v`) | `STATE_GS_V_0` | Expect byte `0x30` (`'0'`), enter `STATE_RASTER_HEADER`. |
| `STATE_GS` | `0x6B` (`k`) | `STATE_BARCODE_SETUP`| Barcode dispatcher (Function A null-terminated vs Function B length-prefixed). |
| `STATE_GS` | `0x28` (`(`) | `STATE_GS_COMPOUND` | 2D Graphics and Barcode compound commands (`GS ( k`, `GS ( L`). |
| `STATE_DLE` | `0x04` (`EOT`) | `STATE_DLE_EOT` | Await status type $n \in [1, 4]$; handle immediately out-of-band. |

### 2.2 Complete ESC/POS Opcode Command Dictionary

| Command Sequence | Hexadecimal Signature | Parameter Payload & Types | Little-Endian Rules | Semantic Hardware Action |
| :--- | :--- | :--- | :--- | :--- |
| **Initialize Printer** | `1B 40` | None | N/A | Resets hardware registers, line buffers, text attributes to defaults. |
| **Line Feed** | `0A` | None | N/A | Flushes current line buffer to surface, advances paper by line pitch. |
| **Set Alignment** | `1B 61 n` | $n \in \{0,1,2,48,49,50\}$ | N/A | Configures line alignment: Left ($0/48$), Center ($1/49$), Right ($2/50$). |
| **Set Emphasized** | `1B 45 n` | $n \in [0, 255]$ | N/A | Bold styling active if $(n \ \& \ 0x01) == 1$. |
| **Set Underline** | `1B 2D n` | $n \in \{0,1,2,48,49,50\}$ | N/A | $0$: None, $1$: 1-dot thick underline, $2$: 2-dot thick underline. |
| **Set Character Size** | `1D 21 n` | $n \in [0, 255]$ | N/A | Low nibble $(n \ \& \ 0x0F) \in [0..7]$ sets height multiplier ($1\times..8\times$); High nibble $((n \gg 4) \ \& \ 0x0F) \in [0..7]$ sets width multiplier ($1\times..8\times$). |
| **Select Codepage** | `1B 74 n` | $n \in [0, 255]$ | N/A | Selects hardware font lookup table: $0$: PC437, $16$: WPC1252, $19$: PC858, $30$: Vietnamese. |
| **Raster Bit Image** | `1D 76 30 m xL xH yL yH d1..dk` | $m \in [0..3, 48..51]$<br>$xL, xH, yL, yH \in [0..255]$<br>$k = (xL + xH \cdot 256) \cdot (yL + yH \cdot 256)$ | **Little-Endian:**<br>$W_{bytes} = xL + (xH \cdot 256)$<br>$H_{dots} = yL + (yH \cdot 256)$ | Ingests 1-bit packed monochrome bitmap. $1$ = print dot (black), $0$ = blank (white). Line-stride: $W_{bytes}$ bytes per horizontal line. |
| **Cut Paper (Standard)** | `1D 56 m` | $m \in \{0, 1, 48, 49\}$ | N/A | $0/48$: Full paper cut; $1/49$: Partial paper cut leaving a $1\text{mm}$ connecting bridge. |
| **Cut Paper (Feed & Cut)** | `1D 56 m n` | $m \in \{65, 66\}, n \in [0..255]$ | N/A | Advances paper by $n$ dots, then performs full cut ($m=65$) or partial cut ($m=66$). |
| **Pulse Cash Drawer** | `1B 70 m t1 t2` | $m \in \{0, 1\}, t1, t2 \in [0..255]$ | N/A | Sends electric pulse to drawer solenoid pin ($m=0$: Pin 2; $m=1$: Pin 5). ON time = $t1 \times 2\text{ms}$, OFF time = $t2 \times 2\text{ms}$. |
| **1D Barcode (Type B)** | `1D 6B m n d1..dn` | $m \in [65..73], n \in [1..255]$ | N/A | Prints 1D barcode with length $n$: $65$: UPC-A, $67$: EAN-13, $69$: Code 39, $73$: Code 128. |
| **QR Code: Model** | `1D 28 6B 04 00 31 41 n1 n2` | $n1 \in \{49, 50\}, n2=0$ | Little-Endian Length ($04\ 00$) | Selects QR Code Model ($n1=49$: Model 1, $n1=50$: Model 2 [Standard]). |
| **QR Code: Module Size** | `1D 28 6B 03 00 31 43 n` | $n \in [1..16]$ | Little-Endian Length ($03\ 00$) | Sets pixel width/height per QR module dot (default $n=3$ to $6$). |
| **QR Code: Error Correct**| `1D 28 6B 03 00 31 45 n` | $n \in \{48, 49, 50, 51\}$ | Little-Endian Length ($03\ 00$) | Sets ECC level: $48$: Level L ($7\%$), $49$: Level M ($15\%$), $50$: Level Q ($25\%$), $51$: Level H ($30\%$). |
| **QR Code: Store Data** | `1D 28 6B pL pH 31 50 30 d1..dk` | $k = (pL + pH \cdot 256) - 3$ | **Little-Endian:**<br>$\text{Length} = pL + (pH \cdot 256)$ | Loads raw string or URL bytes into the printer's internal 2D working memory. |
| **QR Code: Print Symbol** | `1D 28 6B 03 00 31 51 30` | None | Little-Endian Length ($03\ 00$) | Rasterizes and prints the QR Code currently stored in 2D working memory. |
| **Real-time Status Query** | `10 04 n` | $n \in [1..4]$ | N/A | **Out-of-band immediate response.** Emits exactly 1 status byte back to the client socket without queuing. |

### 2.3 Raster Bit-Image Decoding Engine (`GS v 0` & `GS ( L`)

Thermal print heads are linear arrays of electrically heated resistive elements.
- **58mm Printer Head:** Exactly $384\text{ dots}$ horizontally ($48\text{ mm}$ active print zone at $203\text{ DPI}$, $8\text{ dots/mm}$).
- **80mm Printer Head:** Exactly $576\text{ dots}$ horizontally ($72\text{ mm}$ active print zone at $203\text{ DPI}$, $8\text{ dots/mm}$).

#### Mathematical Byte-to-Pixel Mapping (`GS v 0`)
Command parameters:
$$W_{bytes} = xL + (xH \times 256)$$
$$H_{dots} = yL + (yH \times 256)$$
$$\text{Expected Total Payload } K = W_{bytes} \times H_{dots}\text{ bytes}$$

Each byte $B_{r, c}$ (where $r \in [0, H_{dots}-1]$ is the vertical dot row, and $c \in [0, W_{bytes}-1]$ is the horizontal byte column) encodes 8 horizontal monochrome pixels:

$$\text{Bit } 7 (\text{MSB}): \text{Pixel}(X = c \times 8 + 0, Y = r)$$
$$\text{Bit } 6: \text{Pixel}(X = c \times 8 + 1, Y = r)$$
$$\dots$$
$$\text{Bit } 0 (\text{LSB}): \text{Pixel}(X = c \times 8 + 7, Y = r)$$

$$\text{Pixel Color}(X, Y) = \begin{cases} \text{0xFF000000 (Black/Burned)}, & \text{if } (B_{r, c} \ \& \ (1 \ll (7 - (X \bmod 8)))) \ne 0 \\ \text{0x00000000 (Transparent/White)}, & \text{if } \text{bit is } 0 \end{cases}$$

```
Byte Layout in Memory for 1 Row (W_bytes = 48 bytes -> 384 dots):
[ Byte 0 (Bits 7..0) ][ Byte 1 (Bits 7..0) ] ... [ Byte 47 (Bits 7..0) ]
  Dot 0 ... Dot 7       Dot 8 ... Dot 15          Dot 376 ... Dot 383
```

### 2.4 Transport Layer & Network Protocols

```
┌────────────────────────────────────────────────────────────────────────┐
│                   VIRTUALHUB TRANSPORT ARCHITECTURE                    │
├───────────────────────────────────┬────────────────────────────────────┤
│ POS RAW TCP Socket                │ Listening on 0.0.0.0:9100          │
│ RFC 6455 WebSocket Server         │ Listening on 0.0.0.0:9101/printer  │
│ mDNS Service Discovery            │ Multicast UDP 224.0.0.251:5353     │
└───────────────────────────────────┴────────────────────────────────────┘
```

#### 2.4.1 Non-blocking POS RAW TCP Socket Server (`:9100`)
- **Socket Options:**
  - `SO_REUSEADDR = true`: Immediate bind recovery upon server restart.
  - `TCP_NODELAY = true`: Disables Nagle's algorithm to eliminate $40\text{ms}$ delayed ACK stalls during interactive printing.
  - `SO_RCVBUF = 131072`: $128\text{ KB}$ receive ring buffer to absorb high-speed bitmap bursts without dropping packets.
- **Framing & Packet Reassembly:**
  Because TCP is a stream-oriented protocol without message boundaries, a multi-byte sequence like `GS v 0` with a $20\text{ KB}$ bitmap payload can be broken into several MTU segments ($1460\text{ bytes}$). The server employs a non-blocking `RingBufferAccumulator`:
  - When the FSM enters `STATE_GS_RASTER_PAYLOAD`, it calculates the exact remaining bytes required ($K - \text{received}$).
  - If the socket buffer has fewer bytes than required, the socket selector registers `OP_READ` and suspends parsing without losing state.
  - Subsequent chunk reads append directly to the target raster buffer until $K$ bytes are fully accumulated, at which point the raster node is emitted to the AST.

#### 2.4.2 WebSocket Server (RFC 6455)
- Standardized port `9101` (path `/printer`).
- Direct binary frame (`Opcode 0x02`): Payload contains raw ESC/POS byte arrays. The server unwraps the WebSocket mask, passes the byte payload directly into the shared `StreamFSM`.
- Text frame (`Opcode 0x01`): Encodes JSON-RPC control and configuration commands:
  ```json
  {
    "jsonrpc": "2.0",
    "method": "setHardwareState",
    "params": {
      "paperRollWidth": "80mm",
      "coverOpen": false,
      "paperOut": false
    },
    "id": 101
  }
  ```

#### 2.4.3 Zero-Configuration mDNS Discovery (`_escpos._tcp.local`)
To allow Android devices on the local Wi-Fi subnet to instantly locate the VirtualHub Studio without manual IP entry, the Studio continuously advertises a DNS-SD service:
- **Service Name:** `VirtualHub POS Thermal Printer`
- **Registration Type:** `_escpos._tcp.local.`
- **Target Port:** `9100`
- **DNS TXT Records Dictionary:**
  | Key | Value | Purpose |
  | :--- | :--- | :--- |
  | `txtvers` | `1` | Schema version |
  | `ty` | `VirtualHub POS-80` | Human-readable printer model description |
  | `product` | `(VirtualHub-ESC/POS-Emulator)` | Device signature matching physical Epson/Star printers |
  | `usb_mfg` | `VirtualHub` | Manufacturer name |
  | `usb_mdl` | `VH-80` | Model number |
  | `paper_width`| `80mm` | Configured active paper roll width (`58mm` or `80mm`) |
  | `dpi` | `203` | Thermal print head resolution |
  | `adminurl` | `http://<IP>:9101` | Reserved administration URL; no web UI is implemented |

### 2.5 Bi-directional Real-Time Hardware Telemetry (`DLE EOT`)

When a POS client transmits `0x10 0x04 n` (`DLE EOT n`), the VirtualHub server MUST immediately transmit a single status octet back over the TCP/WS connection, bypassing all pending print queue buffers.

```
Byte Format of Status Response:
┌─────┬─────┬─────┬─────┬─────┬─────┬─────┬─────┐
│Bit 7│Bit 6│Bit 5│Bit 4│Bit 3│Bit 2│Bit 1│Bit 0│
└─────┴─────┴─────┴─────┴─────┴─────┴─────┴─────┘
```

#### Detailed Status Bitmask Definitions

```mermaid
classDiagram
    class RealTimeStatusByte {
        +Boolean bit0_fixed_zero : 0
        +Boolean bit1_fixed_one : 1
        +Boolean bit4_fixed_one : 1
        +Boolean bit7_fixed_zero : 0
    }
    class PrinterStatus_n1 {
        +Boolean drawer_pin3_high : Bit 2
        +Boolean is_offline : Bit 3
    }
    class OfflineStatus_n2 {
        +Boolean cover_is_open : Bit 2
        +Boolean paper_feed_pressed : Bit 3
        +Boolean paper_out_stop : Bit 5
        +Boolean error_condition : Bit 6
    }
    class ErrorStatus_n3 {
        +Boolean mechanical_error : Bit 2
        +Boolean cutter_error : Bit 3
        +Boolean unrecoverable_error : Bit 5
        +Boolean auto_recoverable_error : Bit 6
    }
    class PaperSensorStatus_n4 {
        +Byte paper_near_end : Bits 2..3 (11 = near end)
        +Byte paper_empty : Bits 5..6 (11 = out)
    }
    RealTimeStatusByte <|-- PrinterStatus_n1
    RealTimeStatusByte <|-- OfflineStatus_n2
    RealTimeStatusByte <|-- ErrorStatus_n3
    RealTimeStatusByte <|-- PaperSensorStatus_n4
```

1. **`DLE EOT 1` (Printer Status):**
   - Bit 0: Fixed `0`
   - Bit 1: Fixed `1`
   - Bit 2: Cash drawer kick-out status (`0`: Pin 3 is LOW / Drawer Closed; `1`: Pin 3 is HIGH / Drawer Open).
   - Bit 3: Online/Offline status (`0`: Online; `1`: Offline).
   - Bit 4: Fixed `1`
   - Bit 5: Fixed `0`
   - Bit 6: Fixed `0`
   - Bit 7: Fixed `0`

2. **`DLE EOT 2` (Offline Cause Status):**
   - Bit 2: Cover status (`0`: Cover closed; `1`: Cover open).
   - Bit 3: Paper feed button (`0`: Released; `1`: Depressed).
   - Bit 5: Paper end stop (`0`: Paper present; `1`: Printing stopped due to paper end).
   - Bit 6: Error condition (`0`: No error; `1`: Error active).

3. **`DLE EOT 3` (Error Status):**
   - Bit 2: Mechanical error (`0`: No; `1`: Mechanical failure detected).
   - Bit 3: Autocutter error (`0`: Cutter normal; `1`: Cutter jammed).
   - Bit 5: Unrecoverable error (`0`: No; `1`: Memory/circuit board failure).
   - Bit 6: Auto-recoverable error (`0`: No; `1`: Print head overheated).

4. **`DLE EOT 4` (Continuous Paper Sensor Status):**
   - Bits 2 & 3: Paper near-end sensor (`00`: Roll adequate; `11`: Roll paper near end).
   - Bits 5 & 6: Paper roll sensor (`00`: Paper present; `11`: Paper empty/out).

---

## 3. Subsystem Architecture & Separation of Concerns

```mermaid
graph TD
    subgraph Monorepo
        subgraph CoreSubsystem[":core"]
            FSM["FSM Byte Decoder"]
            AST["Print AST Nodes"]
            Raster["Monochrome Rasterizer"]
            Codepages["Codepage Engine"]
        end

        subgraph StudioSubsystem[":studio"]
            SkiaCanvas["Skia 2D Paper Roll Canvas"]
            AudioPipeline["Mechanical Cutter Sound Pipeline"]
            DrawerSolenoid["Drawer Sensor & Solenoid Simulator"]
            NetServers["TCP 9100 / WebSocket 9101 Server"]
        end

        subgraph AndroidSubsystem[":sdk"]
            ClientDSL["Kotlin Fluent Builder DSL"]
            ChannelActor["Coroutine Mutex & Channel Actor"]
            PacketSerializer["Binary Packet Framing & Serialization"]
            NsdResolver["mDNS Network Discovery"]
        end

        subgraph CliSubsystem[":cli-ci"]
            HeadlessRunner["CLI Headless Executable"]
            PngSnapshot["Offscreen Skia Surface -> PNG"]
            SsimDiff["SSIM & Pixel Mismatch Comparator"]
        end
    end

    CoreSubsystem --> StudioSubsystem
    CoreSubsystem --> CliSubsystem
    AndroidSubsystem -.->|TCP / WebSocket| StudioSubsystem
    CliSubsystem -.->|Regression Verification| CoreSubsystem
```

### 3.1 `:core` Shared Protocol & AST Engine
- **Responsibility:** A pure, zero-GUI, zero-network, portable protocol library containing:
  - Streaming FSM byte decoder.
  - Abstract Syntax Tree (AST) node hierarchy:
    ```kotlin
    sealed class PrintNode
    data class TextNode(val text: String, val style: TextStyle) : PrintNode()
    data class RasterImageNode(val widthDots: Int, val heightDots: Int, val monoPixelBytes: ByteArray) : PrintNode()
    data class Barcode1DNode(val type: BarcodeType, val data: String, val heightDots: Int, val moduleWidth: Int, val hri: HriPosition) : PrintNode()
    data class QRCodeNode(val data: String, val moduleSize: Int, val ecc: QrErrorCorrection) : PrintNode()
    data class CutPaperNode(val isPartial: Boolean, val feedDots: Int) : PrintNode()
    data class DrawerPulseNode(val pin: DrawerPin, val onTimeMs: Int, val offTimeMs: Int) : PrintNode()
    data class LineFeedNode(val lines: Int) : PrintNode()
    ```
  - High-performance bitmap unpacking algorithms with zero runtime heap allocations per scanline.

### 3.2 `:studio` Desktop Peripheral Studio
- **2D Skia Canvas Thermal Paper Simulation:**
  - Emulates an infinite continuous thermal paper roll.
  - Visual paper dimensions:
    - **80mm Mode:** Physical canvas width $576\text{ dots}$ ($72\text{ mm}$ printable) centered in an $80\text{ mm}$ paper view with simulated white matte receipt paper texture.
    - **58mm Mode:** Physical canvas width $384\text{ dots}$ ($48\text{ mm}$ printable).
  - **Dynamic Thermal Burn Shader:** Text and raster lines render with subtle edge bleed and micro-contrast variations mimicking $203\text{ DPI}$ thermal heating pins.
  - **Severance & Cut Simulation:** When a `CutPaperNode` is processed:
    - The canvas splits into two distinct segments.
    - If `isPartial == true`, a small un-severed bridge ($2\text{mm}$) is left in the center; if `false`, the cut is total.
    - The severed receipt segment gently drops with an animated physics slide down the virtual catch tray.
- **Low-Latency Audio Pipeline:**
  - Uses native audio triggers (Java Sound API / Miniaudio backend):
    - `cutter_mechanical.wav`: $120\text{ms}$ crisp mechanical scissor/guillotine action.
    - `solenoid_kick.wav`: $80\text{ms}$ spring-loaded metallic clack upon receiving `ESC p`.
    - `alarm_beep.wav`: Synthesized square-wave acoustic buzzer for error warnings.
- **Cash Drawer Hardware Simulator:**
  - Graphical representation of a point-of-sale cash drawer.
  - Receives `DrawerPulseNode(pin, onTimeMs, offTimeMs)`.
  - Animates the cash drawer sliding forward.
  - Updates the internal hardware latch state: `drawerOpen = true`.
  - Reflects state in `DLE EOT 1` status responses until manually or programmatically pushed closed.

### 3.3 `:sdk` Pure Kotlin Multiplatform Driver SDK
- **Design Philosophy:** Pure, lean Kotlin Multiplatform with zero external runtime dependencies beyond `:core` and `kotlinx-coroutines-core`.
- **Target Platforms:** Android Native (API 24+) and iOS (via static `VirtualHubKit.framework`).
- **Layer 1: Public Fluent Builder DSL:** High-level, ergonomic, type-safe builder syntax for composing multi-line receipts (`ReceiptBuilder`).
- **Layer 2: Thread-Safe Command Actor:** Uses a Kotlin `Channel<PrintCommand>` and `Mutex` ensuring that multiple background threads or coroutines cannot interleave bytes on the wire.
- **Layer 3: Protocol Framing & Byte Serializer:** Encodes strings into specified codepages and formats raster bitmap packets with Little-Endian headers.
- **Layer 4: PlatformSocket Abstraction & Transports:**
  - `PlatformSocket` interface with expect/actual implementations: Java NIO `SocketChannel` on Android/JVM and native POSIX non-blocking sockets (`CFStream` / BSD sockets) on iOS.
  - Shared RFC 6455 WebSocket client transport across Android and iOS.
  - Automatic reconnection with exponential backoff and jitter.
- **Layer 5: Network Discovery:** Android `NsdManager` on Android, Apple `Network.framework` (`NWBrowser`) for Bonjour on iOS.
- **Layer 6: Swift Interoperability (`VirtualHubKit`):** Static framework export of `:core` and `:sdk` with Swift-friendly helper `VirtualHubSdk` for reactive Flow observation and error handling without Kotlin companion/unsigned friction.

### 3.4 `:cli-ci` Headless Visual Regression Runner
- **Command-Line Interface:**
  ```bash
  virtualhub-cli render --input receipt_dump.bin --output receipt.png --width 80mm --dpi 203
  virtualhub-cli diff --actual receipt.png --expected golden_receipt.png --threshold 0.02
  ```
- **Automated CI Workflow in GitHub Actions:**
  1. The POS application runs an end-to-end integration test that emits raw ESC/POS bytes into a mock socket or file.
  2. `virtualhub-cli` consumes the byte dump and renders an offscreen bitmap into `actual.png`.
  3. The diff engine computes the Structural Similarity Index (SSIM) and pixel delta against `golden.png`.
  4. If mismatch exceeds the threshold ($\Delta > 2\%$), the step fails, uploading a diff highlight image showing exactly where text alignment, line feed, or barcode formatting drifted.

---

## 4. Data Contracts & Public API Interface

### 4.1 Kotlin Driver SDK Public API Interface

The public API for `:sdk` MUST strictly adhere to the following contract:

```kotlin
package com.virtualhub.sdk.api

import kotlinx.coroutines.flow.StateFlow
import java.io.Closeable

/**
 * Main entry point for interacting with VirtualHub thermal printers.
 */
interface VirtualHubPrinter : Closeable {

    /** Current real-time connectivity and hardware state. */
    val connectionState: StateFlow<ConnectionState>
    val printerStatus: StateFlow<PrinterStatus>

    /**
     * Executes a print job constructed via the [ReceiptBuilder] DSL.
     * Guaranteed to be atomic and thread-safe.
     */
    suspend fun print(block: ReceiptBuilder.() -> Unit): PrintResult

    /**
     * Query real-time status immediately out-of-band using DLE EOT.
     */
    suspend fun queryStatus(type: StatusQueryType): HardwareStatus

    /**
     * Disconnects the underlying transport and cancels active jobs.
     */
    override fun close()

    companion object {
        /**
         * Connects to a printer via raw TCP socket.
         */
        fun tcp(
            host: String,
            port: Int = 9100,
            options: ConnectionOptions = ConnectionOptions.DEFAULT
        ): VirtualHubPrinter

        /**
         * Connects to a printer via WebSocket (RFC 6455).
         */
        fun webSocket(
            url: String,
            options: ConnectionOptions = ConnectionOptions.DEFAULT
        ): VirtualHubPrinter
    }
}

/**
 * Fluent builder DSL for composing thermal receipts.
 */
interface ReceiptBuilder {
    fun initialize(): ReceiptBuilder
    fun align(alignment: Alignment): ReceiptBuilder
    fun text(text: String, style: TextStyle = TextStyle.DEFAULT): ReceiptBuilder
    fun textLine(line: String = "", style: TextStyle = TextStyle.DEFAULT): ReceiptBuilder
    fun feed(lines: Int = 1): ReceiptBuilder
    fun feedDots(dots: Int): ReceiptBuilder
    fun lineSpacing(dots: Int? = null): ReceiptBuilder
    fun horizontalRule(char: Char = '-', length: Int? = null): ReceiptBuilder
    fun twoColumnRow(left: String, right: String, leftStyle: TextStyle = TextStyle.DEFAULT, rightStyle: TextStyle = TextStyle.DEFAULT): ReceiptBuilder
    
    /**
     * Prints a 1-bit monochrome raster image using GS v 0.
     * @param bitmap Array of ARGB pixels or Android Bitmap.
     * @param threshold Luminance cut-off (0..255) for black pixel conversion.
     */
    fun image(bitmap: Any, threshold: Int = 128, mode: RasterMode = RasterMode.NORMAL): ReceiptBuilder
    
    /**
     * Prints a 1D barcode using GS k.
     */
    fun barcode(
        data: String,
        type: BarcodeType = BarcodeType.CODE128,
        heightDots: Int = 64,
        moduleWidth: Int = 2,
        hriPosition: HriPosition = HriPosition.BELOW
    ): ReceiptBuilder

    /**
     * Prints a QR code using GS ( k compound commands.
     */
    fun qrCode(
        data: String,
        moduleSize: Int = 4,
        ecc: QrErrorCorrection = QrErrorCorrection.LEVEL_M
    ): ReceiptBuilder

    /**
     * Kicks open the cash drawer.
     */
    fun openCashDrawer(pin: DrawerPin = DrawerPin.PIN_2, pulseOnMs: Int = 100, pulseOffMs: Int = 500): ReceiptBuilder

    /**
     * Cuts the paper.
     */
    fun cut(partial: Boolean = false, feedBeforeCutDots: Int = 24): ReceiptBuilder
}

enum class Alignment(val byteValue: Byte) {
    LEFT(0), CENTER(1), RIGHT(2)
}

data class TextStyle(
    val bold: Boolean = false,
    val underline: UnderlineMode = UnderlineMode.NONE,
    val size: TextSize = TextSize.NORMAL,
    val invert: Boolean = false,
    val font: PrinterFont = PrinterFont.FONT_A,
    val codepage: Codepage = Codepage.WPC1252
) {
    companion object {
        val DEFAULT = TextStyle()
        val BOLD_CENTER = TextStyle(bold = true)
        val TITLE_LARGE = TextStyle(bold = true, size = TextSize(widthMult = 2, heightMult = 2))
    }
}

enum class UnderlineMode(val byteValue: Byte) {
    NONE(0), SINGLE_DOT(1), DOUBLE_DOT(2)
}

data class TextSize(val widthMult: Int = 1, val heightMult: Int = 1) {
    init {
        require(widthMult in 1..8) { "Width multiplier must be 1..8" }
        require(heightMult in 1..8) { "Height multiplier must be 1..8" }
    }
    val byteValue: Byte
        get() = (((widthMult - 1) shl 4) or (heightMult - 1)).toByte()

    companion object {
        val NORMAL = TextSize(1, 1)
        val DOUBLE_WIDTH = TextSize(2, 1)
        val DOUBLE_HEIGHT = TextSize(1, 2)
        val DOUBLE = TextSize(2, 2)
    }
}

enum class BarcodeType(val code: Byte) {
    UPC_A(65), UPC_E(66), EAN13(67), EAN8(68),
    CODE39(69), ITF(70), CODABAR(71), CODE93(72), CODE128(73)
}

enum class QrErrorCorrection(val byteValue: Byte) {
    LEVEL_L(48), LEVEL_M(49), LEVEL_Q(50), LEVEL_H(51)
}

enum class DrawerPin(val byteValue: Byte) {
    PIN_2(0), PIN_5(1)
}

sealed class ConnectionState {
    object Disconnected : ConnectionState()
    object Connecting : ConnectionState()
    data class Connected(val host: String, val port: Int) : ConnectionState()
    data class Reconnecting(val attempt: Int, val nextRetryDelayMs: Long) : ConnectionState()
    data class Error(val cause: Throwable) : ConnectionState()
}

sealed class PrintResult {
    data class Success(val bytesSent: Int) : PrintResult()
    data class Failure(val error: Throwable) : PrintResult()
}
```

### 4.2 Packet Framing & Streaming Byte Protocol

All multi-byte lengths in standard ESC/POS comply with **Little-Endian (LSB first)** encoding.

#### Mathematical Framing Definition
$$\text{Length Header: } [pL, pH] \implies \text{Value} = pL + (pH \times 256)$$
$$\text{Inverse Conversion: } pL = \text{Value} \pmod{256}, \quad pH = \lfloor \text{Value} / 256 \rfloor$$

```
ESC/POS Command Framing Structure (Raster Example):
┌──────┬──────┬──────┬──────┬──────┬──────┬──────┬──────┬────────────────────────┐
│ 0x1D │ 0x76 │ 0x30 │  m   │  xL  │  xH  │  yL  │  yH  │ d1 ... dk (Bit-Pixels) │
├──────┼──────┼──────┼──────┼──────┼──────┼──────┼──────┼────────────────────────┘
│ GS   │  v   │  0   │ Mode │ Width (Bytes)│ Height (Dots)│ Payload Data           │
└──────┴──────┴──────┴──────┴──────────────┴──────────────┘
                             └──────────── Little-Endian ┘
```

---

## 5. Concurrency, Thread-Safety, Backpressure & Resilience

### 5.1 Multi-Threaded Coroutine Serialization (Actor Pattern)

A critical hazard in POS environments is **interleaved byte corruption**: if Thread A (printing receipt body) and Thread B (printing an urgent kitchen ticket or drawer kick) write to the raw TCP socket simultaneously, binary packet headers become corrupted, causing the printer to dump gibberish text or crash.

The VirtualHub Android SDK enforces an **Atomic Command Actor** architecture:

```mermaid
sequenceDiagram
    autonumber
    participant CoroutineA as Coroutine A (Checkout Flow)
    participant CoroutineB as Coroutine B (Drawer Kick)
    participant Channel as Buffered Job Channel
    participant Actor as Serialized Dispatcher Loop
    participant Mutex as Socket Lock
    participant Wire as SocketChannel (TCP Wire)

    CoroutineA->>Channel: send(PrintJob A)
    CoroutineB->>Channel: send(PrintJob B)
    
    Note over Channel,Actor: Sequential Queueing (FIFO)
    
    Actor->>Channel: receive() -> PrintJob A
    Actor->>Mutex: withLock
    Actor->>Wire: writeFully(Packet A Bytes)
    Mutex-->>Actor: unlock
    Actor-->>CoroutineA: PrintResult.Success

    Actor->>Channel: receive() -> PrintJob B
    Actor->>Mutex: withLock
    Actor->>Wire: writeFully(Packet B Bytes)
    Mutex-->>Actor: unlock
    Actor-->>CoroutineB: PrintResult.Success
```

- **Implementation Invariant:** Every `print { ... }` block compiles down to a single contiguous `ByteArray` before acquiring the socket write lock.
- **Atomic Channel:** `Channel<PrintJob>(capacity = Channel.BUFFERED)` handles queuing with FIFO semantics.

### 5.2 Socket Backpressure & Flow Control
- **TCP Window Sizing:** During massive continuous bitmap transfers, the server socket may advertise a smaller TCP Receive Window (`RCV_WND`) when the Skia rendering engine is under heavy GPU load.
- **Android SDK Non-blocking Write Loop:**
  ```kotlin
  suspend fun SocketChannel.writeFully(buffer: ByteBuffer) {
      while (buffer.hasRemaining()) {
          val bytesWritten = write(buffer)
          if (bytesWritten == 0) {
              // Socket buffer saturated; yield coroutine to prevent CPU spinning
              kotlinx.coroutines.yield()
          }
      }
  }
  ```

### 5.3 Network Fault Tolerance & Auto-Reconnection

When printing in retail environments over wireless networks, socket disconnects are inevitable. The SDK implements **Exponential Backoff with Full Jitter** according to the formula:

$$T_{\text{wait}} = \text{Random}\left(0, \ \min\left(T_{\max}, \ T_{\text{base}} \times 2^{\text{attempt}}\right)\right)$$

Where:
- $T_{\text{base}} = 500\text{ ms}$
- $T_{\max} = 15,000\text{ ms}$
- $\text{Max Retry Attempts} = 5$

```mermaid
flowchart TD
    Start([Attempt TCP Socket Write]) --> IsConnected{Socket Open?}
    IsConnected -- Yes --> Write[Write Byte Stream]
    Write --> WriteSuccess{Write OK?}
    WriteSuccess -- Yes --> Done([Return PrintResult.Success])
    
    IsConnected -- No --> TriggerReconnect[Trigger Reconnect Sequence]
    WriteSuccess -- No (Broken Pipe) --> CloseOld[Close Dead Socket] --> TriggerReconnect
    
    TriggerReconnect --> CheckAttempts{Attempts < 5?}
    CheckAttempts -- Yes --> ComputeBackoff[Calculate Backoff with Jitter]
    ComputeBackoff --> Delay[Coroutines Delay T_wait]
    Delay --> TryConnect[Socket.connect]
    TryConnect --> ConnectSuccess{Connected?}
    ConnectSuccess -- Yes --> ResendBuffer[Resend Atomic Job Buffer] --> Done
    ConnectSuccess -- No --> IncrementAttempt[Attempts++] --> CheckAttempts
    
    CheckAttempts -- No --> EmitError([Emit ConnectionState.Error & Return Failure])
```

---

## 6. Work Breakdown Structure (WBS) & Implementation Roadmap

The project is structured into **6 sequential, highly focused development phases**. Every task contains rigorous acceptance criteria and Definition of Done (DoD).

```
┌────────────────────────────────────────────────────────────────────────┐
│                        VIRTUALHUB PROJECT ROADMAP                      │
├─────────┬──────────────────────────────────────────────┬───────────────┤
│ Phase 1 │ Core ESC/POS Protocol Engine & Byte Parser   │ Weeks 1 - 2   │
│ Phase 2 │ Virtual Peripheral Studio (Canvas & Audio)   │ Weeks 3 - 4   │
│ Phase 3 │ Android Peripheral Driver SDK & mDNS         │ Weeks 5 - 6   │
│ Phase 4 │ Headless CI CLI & Visual Regression Pipeline │ Weeks 7 - 8   │
│ Phase 5 │ SwiftUI iOS Receipt Viewer & Sample POS      │ Weeks 9 - 10  │
│ Phase 6 │ Kotlin Multiplatform SDK & iOS Printing      │ Weeks 11 - 12 │
└─────────┴──────────────────────────────────────────────┴───────────────┘
```

### Phase 1: Core ESC/POS Protocol Engine & Byte Parser (`:core`)

- [x] **1.1 Core Bytecode FSM State Engine**
  - **Scope:** Implement the streaming re-entrant FSM consuming octet streams.
  - **Inputs:** `Stream<List<int>>` or raw byte arrays.
  - **Outputs:** State transitions and dispatch events.
  - **DoD:** Zero crashes on random/fuzzed byte streams; handles stream chunking across arbitrary byte indices.
- [x] **1.2 Standard Text Formatting AST Nodes**
  - **Scope:** Implement handlers for `ESC @`, `ESC a`, `ESC E`, `ESC -`, `GS !`, `ESC M`, `ESC 2`, `ESC 3`.
  - **Inputs:** Byte sequences for alignment, bold, underline, sizing ($1\times..8\times$), line spacing.
  - **Outputs:** Emits structured `TextNode` and `LineFeedNode` to the AST.
  - **DoD:** $100\%$ unit test coverage validating correct node attribute calculation.
- [x] **1.3 Character Codepage Engine**
  - **Scope:** Implement byte-to-Unicode mapping tables for `ESC t n` (PC437, PC850, WPC1252, Windows-1258 Vietnamese).
  - **Inputs:** Raw 8-bit characters ($0x80..0xFF$).
  - **Outputs:** Correct UTF-16/UTF-8 strings.
  - **DoD:** Verbatim decoding verification for Vietnamese accents and European currency symbols (€).
- [x] **1.4 Raster Bit-Image Decoder (`GS v 0`)**
  - **Scope:** Implement Little-Endian header parsing ($xL, xH, yL, yH$) and 1-bit monochrome pixel array reconstruction.
  - **Inputs:** `1D 76 30 m xL xH yL yH d1..dk`.
  - **Outputs:** `RasterImageNode` holding uncompressed pixel array.
  - **DoD:** Validated against standard test monochrome patterns ($384\times 128$ and $576\times 256$).
- [x] **1.5 Modern 2D QR Code Compound Parser (`GS ( k`)**
  - **Scope:** Implement the 5-stage QR code lifecycle (Model, Module Size, ECC Level, Store Data, Print Symbol).
  - **Inputs:** `1D 28 6B ...` sequences.
  - **Outputs:** `QRCodeNode(data, moduleSize, eccLevel)`.
  - **DoD:** Successfully decodes complex payment URLs (VietQR, EMVCo QR) into renderable data.
- [x] **1.6 1D Barcode Parser (`GS k`)**
  - **Scope:** Implement Function A and Function B decoding for Code128, EAN-13, Code 39.
  - **Inputs:** `1D 6B m ...`.
  - **Outputs:** `Barcode1DNode(type, data, height, width, hri)`.
  - **DoD:** Correctly parses Code128 subset switching (`{A`, `{B`, `{C`).
- [x] **1.7 Cut Paper & Cash Drawer Solenoid Parser**
  - **Scope:** Implement `GS V m [n]` and `ESC p m t1 t2`.
  - **Inputs:** Cut and pulse byte streams.
  - **Outputs:** `CutPaperNode(isPartial, feedDots)` and `DrawerPulseNode(pin, onMs, offMs)`.
  - **DoD:** Correctly branches between immediate cut and feed-and-cut modes.
- [x] **1.8 Out-of-band Telemetry Intercept Engine (`DLE EOT`)**
  - **Scope:** Immediate extraction of `10 04 n` commands from the byte stream, bypassing the AST queue.
  - **Inputs:** Stream containing interleaved `DLE EOT` commands.
  - **Outputs:** Emits instantaneous telemetry query event.
  - **DoD:** Verified telemetry response latency $< 2\text{ms}$ under heavy print load.

---

### Phase 2: Virtual Peripheral Studio (`:studio`)

- [x] **2.1 Non-blocking RAW TCP Socket Server (`0.0.0.0:9100`)**
  - **Scope:** Implement high-throughput socket listener with ring buffer accumulator.
  - **Inputs:** Incoming network socket connections from POS clients.
  - **Outputs:** Clean byte stream pipe to `:core` FSM.
  - **DoD:** Sustains $10\text{ MB/s}$ throughput without memory leaks or buffer overrun.
- [x] **2.2 RFC 6455 WebSocket Server (`0.0.0.0:9101`)**
  - **Scope:** Implement WebSocket endpoint supporting binary and text frames. Browser client integration and a web Studio UI are not implemented.
  - **Inputs:** WS client frames.
  - **Outputs:** Demultiplexed ESC/POS bytes and JSON-RPC control messages.
  - **DoD:** Verified bidirectional communication with Chrome and Edge browsers.
- [x] **2.3 mDNS Zero-Configuration Service Broadcaster**
  - **Scope:** Broadcast `_escpos._tcp.local` on local multicast group with TXT records.
  - **Inputs:** Configured studio settings (model name, 80mm/58mm, port).
  - **Outputs:** Standard DNS-SD discovery responses.
  - **DoD:** Automatically discovered by standard network printer scanning utilities.
- [x] **2.4 Continuous Skia 2D Thermal Receipt Roll Visualizer**
  - **Scope:** Build interactive continuous paper roll widget with Skia / `CustomPainter`.
  - **Inputs:** AST stream from `:core`.
  - **Outputs:** Dynamic, smooth-scrolling receipt canvas ($58\text{mm} / 80\text{mm}$).
  - **DoD:** Steady $60\text{ FPS}$ scrolling performance during rapid print bursts.
- [x] **2.5 Paper Severance & Drop Physics Animation**
  - **Scope:** Render animated visual paper cuts (full vs partial bridge) and drop animation.
  - **Inputs:** `CutPaperNode`.
  - **Outputs:** Visual paper tear/cut effect with drop-shadow detachment.
  - **DoD:** Smooth $60\text{ FPS}$ visual separation matching physical guillotine cut.
- [x] **2.6 Low-Latency Audio Synthesizer Pipeline**
  - **Scope:** Integrate PCM audio player for mechanical cutter and solenoid kick sounds.
  - **Inputs:** Cut and pulse triggers.
  - **Outputs:** Audio output to system default playback device.
  - **DoD:** Playback latency $< 30\text{ms}$ from command reception.
- [x] **2.7 Cash Drawer Interactive Hardware Simulator**
  - **Scope:** Build visual cash drawer panel with solenoid trigger animation and manual sensor toggle.
  - **Inputs:** `DrawerPulseNode` or user UI click.
  - **Outputs:** Visual slide-out animation and updated `DLE EOT 1` status bitmask.
  - **DoD:** Status bit 2 toggles accurately in telemetry queries.
- [x] **2.8 Studio Hardware Control & Inspection Dashboard**
  - **Scope:** Build the desktop UI panel displaying live hex dumps, paper roll width toggle, and error injection switches (Paper Out, Cover Open). Web UI implementation is not planned for the current target.
  - **Inputs:** User control inputs.
  - **Outputs:** Simulated hardware fault states affecting `DLE EOT` responses.
  - **DoD:** Error toggles immediately reflect in connected client queries.

---

### Phase 3: Peripheral Driver SDK (`:sdk`) & Multiplatform Expansion

- [x] **3.1 High-Level Fluent Builder DSL Implementation**
  - **Scope:** Create `ReceiptBuilder` Kotlin DSL with complete formatting methods.
  - **Inputs:** Client code using `.text()`, `.align()`, `.qrCode()`, `.cut()`.
  - **Outputs:** Emits structured internal command list.
  - **DoD:** Clean, idiomatic Kotlin code with full null-safety and method chaining.
- [x] **3.2 Binary Byte Buffer Serializer & Codepage Converter**
  - **Scope:** Compile `ReceiptBuilder` commands into standard ESC/POS `ByteArray`.
  - **Inputs:** Internal command list.
  - **Outputs:** Fully formed ESC/POS byte array with Little-Endian headers.
  - **DoD:** Exact byte-for-byte matching against Epson standard reference vectors.
- [x] **3.3 Atomic Command Actor & Coroutine Concurrency Controller**
  - **Scope:** Implement `Channel<PrintJob>` and `Mutex` write lock to serialize concurrent print jobs.
  - **Inputs:** Simultaneous print invocations from multiple coroutines.
  - **Outputs:** Strictly sequential socket transmission without packet interleaving.
  - **DoD:** Multi-threaded stress test ($100$ parallel coroutines) passes with zero packet corruption.
- [x] **3.4 Non-Blocking TCP Socket Transport (`SocketChannel`)**
  - **Scope:** Implement low-latency TCP client using Java NIO.
  - **Inputs:** Host, port, and outgoing byte buffers.
  - **Outputs:** Low-level network I/O.
  - **DoD:** Zero main-thread stalls (StrictRunner compliant); active memory footprint $< 8\text{ MB}$.
- [x] **3.5 Exponential Backoff Reconnection Engine**
  - **Scope:** Implement auto-reconnection loop with jitter upon network disconnection.
  - **Inputs:** Socket dropouts and broken pipe exceptions.
  - **Outputs:** Automatic connection recovery and buffer retransmission.
  - **DoD:** Successfully recovers from Wi-Fi toggles within backoff budget.
- [x] **3.6 Out-of-Band Hardware Telemetry Client (`DLE EOT`)**
  - **Scope:** Implement `queryStatus(StatusQueryType)` returning parsed `HardwareStatus` objects.
  - **Inputs:** Status request trigger.
  - **Outputs:** Parsed status data classes (coverOpen, paperOut, drawerOpen).
  - **DoD:** Status round-trip completes in $< 15\text{ms}$ over local Wi-Fi.
- [x] **3.7 Android Network Service Discovery (`NsdManager`) Resolver**
  - **Scope:** Auto-discover VirtualHub studios advertising `_escpos._tcp`.
  - **Inputs:** Local network mDNS multicast packets.
  - **Outputs:** Discovered printer list with IP and port.
  - **DoD:** Discovers active Studio instance in $< 1\text{ second}$ on local network.
- [x] **3.8 Sample POS Android Application**
  - **Scope:** Create clean sample app demonstrating receipt printing, drawer control, and live status monitoring.
  - **Inputs:** User UI interactions in sample app.
  - **Outputs:** Real-time printing against VirtualHub Studio.
  - **DoD:** Serves as official reference implementation for external developers.

---

### Phase 4: Headless CI CLI & Visual Regression Pipeline (`:cli-ci`)

- [x] **4.1 Headless CLI Binary Packaging**
  - **Scope:** Build self-contained command-line executable (`virtualhub-cli`) running on Linux/macOS/Windows CI runners.
  - **Inputs:** CLI arguments (`--input`, `--output`, `--width`).
  - **Outputs:** Executable CLI tool.
  - **DoD:** Runs in clean container environment without display server (`$DISPLAY` unset).
- [x] **4.2 Offscreen Skia Surface Rasterizer**
  - **Scope:** Render `:core` AST into high-resolution offscreen Skia surface and export as PNG.
  - **Inputs:** AST stream and paper width configuration.
  - **Outputs:** Pixel-perfect 32-bit RGBA PNG image file.
  - **DoD:** Render execution time $< 50\text{ms}$ for standard 100-line receipt.
- [x] **4.3 Pixel Diff & SSIM Visual Comparison Engine**
  - **Scope:** Implement Structural Similarity Index (SSIM) and pixel delta comparator.
  - **Inputs:** Actual rendered PNG and golden baseline PNG.
  - **Outputs:** Similarity score ($0.0..1.0$) and highlighted visual diff image.
  - **DoD:** Detects single-pixel font shifts, barcode alignment deviations, or margin errors.
- [x] **4.4 GitHub Actions CI Workflow Integration**
  - **Scope:** Create reusable GitHub Actions composite action (`virtualhub-ci-action`).
  - **Inputs:** Test binary outputs and reference golden images in repository.
  - **Outputs:** Test pass/fail exit code and uploaded PR artifact diffs.
  - **DoD:** Seamless execution in GitHub Actions `ubuntu-latest` runner.
- [x] **4.5 Golden Fixture Test Suite**
  - **Scope:** Create library of standardized ESC/POS byte fixtures (retail invoice, kitchen ticket, return receipt, QR bill).
  - **Inputs:** Standardized `.bin` byte dumps.
  - **Outputs:** Baseline golden `.png` files stored in repository.
  - **DoD:** $100\%$ reproducible snapshot renders across all supported OS environments.
- [x] **4.6 Comprehensive Architecture & API Documentation**
  - **Scope:** Complete API references, wire protocol specifications, and integration guides.
  - **Inputs:** Implementation codebases.
  - **Outputs:** Published Markdown documentation in `docs/`.
  - **DoD:** Full documentation coverage with zero broken links or missing parameters.

---

### Phase 5: SwiftUI iOS Receipt Viewer & Sample POS (`iosApp/`, `:sample-pos`)

- [x] **5.1 Multiplatform `:core` Target Expansion (`iosArm64`, `iosSimulatorArm64`)**
  - **Scope:** Configure Kotlin/Native Apple targets in `:core` and export static framework `VirtualHubCore`.
  - **Inputs:** Multiplatform Gradle build.
  - **Outputs:** Static iOS framework linking native bytecode.
  - **DoD:** Compiles cleanly across macOS runner; 12 `commonTest` protocol tests pass on iOS simulator in CI.
- [x] **5.2 SwiftUI Receipt Viewer Application (`iosApp/`)**
  - **Scope:** Build declarative iOS 16+ viewer using XcodeGen (`project.yml`) rendering bundled sample receipts.
  - **Inputs:** Sample ESC/POS binary dumps and external file importer.
  - **Outputs:** Interactive receipt list, telemetry inspector, and 1-bit monochrome Skia raster view.
  - **DoD:** Automated XCTest and XCUITest suite runs on iPhone simulator in GitHub Actions CI.
- [x] **5.3 Android Sample POS Application Polish (`:sample-pos`)**
  - **Scope:** Complete Jetpack Compose showcase demonstrating live retail checkout, dynamic VietQR generation, and fault injection handling.
  - **Inputs:** User touch gestures and simulated peripheral events.
  - **Outputs:** Real-time socket communication against `:studio`.
  - **DoD:** Passes all release lint and UI unit checks.

---

### Phase 6: Kotlin Multiplatform Driver SDK & iOS Printing (`:sdk`, `iosApp/`)

- [x] **6.1 Multiplatform `:sdk` Module Migration**
  - **Scope:** Migrate Android-only `:sdk-android` to pure Kotlin Multiplatform `:sdk` targeting Android (JVM 17) and iOS (arm64 + simulator).
  - **Inputs:** Gradle build scripts and source set reorganization (`commonMain`, `androidMain`, `iosMain`).
  - **Outputs:** Multiplatform SDK library with zero third-party runtime dependencies beyond `:core` and `kotlinx-coroutines-core`.
  - **DoD:** Zero API regression for Android `:sample-pos`; strict memory footprint $< 8\text{ MB}$.
- [x] **6.2 Low-Level `PlatformSocket` Abstraction & Native POSIX Sockets**
  - **Scope:** Implement internal expect/actual socket interface with non-blocking Java NIO on Android and native POSIX sockets (`platform.posix`) with `SO_NOSIGPIPE` on iOS.
  - **Inputs:** Host, port, connection and read/write timeouts.
  - **Outputs:** Unified high-performance socket transport.
  - **DoD:** Concurrent atomic transmission, `DLE EOT` status queries, and timeout resilience verified on both platforms.
- [x] **6.3 Shared RFC 6455 WebSocket Client Transport**
  - **Scope:** Implement RFC 6455 WebSocket client in `commonMain` on top of `PlatformSocket` with binary/text frame codecs and backoff reconnection.
  - **Inputs:** WebSocket endpoints (`ws://host:port/path`).
  - **Outputs:** Demultiplexed stream of ESC/POS bytes and telemetry frames.
  - **DoD:** Verified against Studio WebSocket server on port 9101 on both Android and iOS.
- [x] **6.4 Cross-Platform mDNS / Bonjour Auto-Discovery**
  - **Scope:** Implement common `PrinterDiscovery` interface with Android `NsdManager` and iOS Apple `Network.framework` (`NWBrowser`) resolving `_escpos._tcp`.
  - **Inputs:** Local network Zeroconf broadcasts.
  - **Outputs:** Discovered printer models, IP addresses, and ports emitted as reactive `Flow<DiscoveredPrinter>`.
  - **DoD:** Seamless printer resolution on local Wi-Fi without manual IP configuration.
- [x] **6.5 Unified `VirtualHubKit` Framework Export & Swift Interoperability**
  - **Scope:** Build static framework `VirtualHubKit` exporting `:core` and `:sdk`, with `VirtualHubSdk` helper facade in `iosMain` for Swift Flow collection and error handling.
  - **Inputs:** Native compilation task `:sdk:linkReleaseFrameworkIos*`.
  - **Outputs:** Single unified iOS framework linked into `iosApp/`.
  - **DoD:** Clean Swift consumption without companion object or Kotlin unsigned integer friction.
- [x] **6.6 Interactive Printer Workbench in SwiftUI App**
  - **Scope:** Add dedicated Printer Workbench tab in `iosApp` featuring Bonjour discovery, TCP/WebSocket transport selector, manual IP entry, live status polling, and one-tap sample receipt printing.
  - **Inputs:** User UI actions and network status flows.
  - **Outputs:** Formatted ESC/POS byte jobs sent over local network to VirtualHub Studio.
  - **DoD:** Automated XCUITest in macOS CI verified against local Python stub printer (receives 222-byte ESC/POS stream with `ESC @` and `GS V`).

---

## 7. Security, Fault Tolerance & Performance Budgets

```
┌────────────────────────────────────────────────────────────────────────┐
│                   PERFORMANCE & RESOURCE ALLOCATION                    │
├───────────────────────────────────┬────────────────────────────────────┤
│ Metric                            │ Specification Limit                │
├───────────────────────────────────┼────────────────────────────────────┤
│ FSM Processing Throughput         │ > 50,000 commands / second         │
│ Memory Allocation in :core        │ Zero object allocations in scanline│
│ Android SDK Active Heap Footprint │ < 8 MB under load                  │
│ End-to-end Local Print Latency    │ < 20 ms (Socket -> Canvas Paint)   │
│ CI Snapshot Render Time           │ < 50 ms per receipt image          │
└───────────────────────────────────┴────────────────────────────────────┘
```

1. **Untrusted Byte Stream Sanitization:**
   - The FSM parser handles unexpected or malformed escape sequences gracefully by resetting to `STATE_GROUND` without throwing unhandled exceptions.
   - Dynamic memory allocations for bitmaps (`GS v 0`) enforce a strict maximum ceiling ($W_{\max} = 1024\text{ dots}, H_{\max} = 8192\text{ dots}$) to eliminate Out-Of-Memory (OOM) attack vectors.
2. **Local Network Security Boundary:**
   - The RAW TCP listener binds to local network interfaces. WebSocket Origin header validation is not implemented in the current server; browser-facing Origin enforcement is deferred until a web client is added.
3. **Strict Memory Zeroization:**
   - Memory buffers storing sensitive receipt data (e.g., payment card customer masks, transaction IDs) are explicitly cleared after bitmap rasterization.

### 7.4 Interim Limitations & Technical Shortcuts (`// shortcut:` Ledger)

In accordance with the Ponytail principle of maintaining the shortest working diff while clearly tracking engineering limits, the following intentional shortcuts are recorded in the codebase:

1. **`core/` / `iosApp/` (Native iOS Receipt Viewer Font Renderer):**
   - *Shortcut Annotation:* `// shortcut: built-in 5x7 ASCII bitmap font only; add a Unicode glyph atlas if non-ASCII raster rendering is needed on iOS.`
   - *Current Limitation:* The iOS static renderer uses an internal 5×7 monochrome ASCII bitmap font for previewing receipts on iOS. Non-ASCII characters (e.g., Vietnamese diacritics or Cyrillic) fall back to substitute representations.
   - *When to Upgrade:* When localized non-ASCII receipt previews are required in the iOS Receipt Viewer app.
2. **`:sdk` (`WebSocketTransportClient.kt`):**
   - *Shortcut Annotation:* `// shortcut: Sec-WebSocket-Accept not validated, upgrade when talking to non-VirtualHub servers`
   - *Current Limitation:* The RFC 6455 client verifies the HTTP 101 Switching Protocols status code and handshake headers but does not compute SHA-1 validation on `Sec-WebSocket-Accept`.
   - *When to Upgrade:* When connecting to third-party or untrusted external WebSocket servers that require strict RFC 6455 client key hash verification.

---

## 8. Summary & Architectural Sign-Off

This document serves as the **definitive engineering specification** for the VirtualHub project. Implementation code across `:core`, `:studio`, `:sdk`, and `:cli-ci` must strictly comply with the contracts, state machine definitions, and architectural boundaries defined herein.
