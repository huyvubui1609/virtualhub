# AGENTS.md — VirtualHub Platform

> **Operating guidelines, architectural boundaries, and development rules for AI Agents working on `virtualhub`.**  
> Every interaction, architectural proposal, and code modification must strictly adhere to the standards outlined below, [BRD.md](BRD.md), and [SDD.md](SDD.md).

---

## 1. Project Vision & Core Commandments

**VirtualHub** (`VIRTUALHUB-CORE-V1`) is a source-available, cross-platform **Virtual Hardware Peripheral, POS Protocol Mocking Engine & Universal Driver SDK**. It reduces the need for physical thermal printers, cash drawers, and barcode scanners during POS development and testing.

### ⚠️ Strict Architectural Commandments:

1. **Zero-Cloud & 100% Local Network Isolation (NFR-04):**
   - **Never** route print streams, hardware commands, or telemetry frames through external cloud services, third-party analytics, or external brokers.
   - All communications must resolve strictly within the local area network or loopback interface (`127.0.0.1` / LAN) via RAW TCP Socket (port `9100`), WebSocket (RFC 6455, port `9101`), and mDNS Zeroconf (`_escpos._tcp.local`).
2. **Streaming Re-Entrant FSM Bytecode Parser:**
   - The protocol decoder in `:core` **must** consume bytes octet-by-octet using a deterministic Finite State Machine (FSM).
   - **Never** assume complete packets arrive in a single read. The parser must gracefully handle arbitrary TCP MTU segmentation ($1460\text{ bytes}$) and multi-byte lookahead without buffer overflows or dropped frames.
3. **Hardware Specification Fidelity & Little-Endian Rules:**
   - All multi-byte length fields (such as raster image headers in `GS v 0` and 2D QR Code parameters in `GS ( k`) must strictly follow **Little-Endian (LSB first)** arithmetic:
     $$\text{Length} = pL + (pH \times 256)$$
   - Out-of-band commands like Real-time Status Transmission (`DLE EOT n`) must be intercepted and answered in $< 2\text{ms}$, bypassing print render queues.
4. **Zero-Dependency & Lean Driver SDK (`:sdk`) (Android & iOS):**
   - The driver SDK must be built strictly upon pure Kotlin standard library, `kotlinx-coroutines-core`, Android Java NIO (`SocketChannel`), and native iOS POSIX sockets (`PlatformSocket`).
   - Third-party HTTP/network libraries (OkHttp, Retrofit, Netty) are strictly prohibited in `:sdk` to keep the active heap footprint $< 8\text{ MB}$.
5. **Atomic Command Actor & Concurrency Protection:**
   - Prevent interleaved byte corruption on the wire: when multiple background coroutines or threads initiate print jobs concurrently, the SDK must serialize transmission through an atomic command queue (`Channel<PrintJob>` + `Mutex`).
6. **Continuous Skia 2D Rendering & Multimodal Sensory Feedback (`:studio`):**
   - Render continuous thermal receipt rolls in real time using Skia 2D canvas (`CustomPainter`) at steady 60 FPS for both 58mm ($384\text{ dots}$) and 80mm ($576\text{ dots}$) at $203\text{ DPI}$.
   - Accompany paper cut commands (`GS V`) with mechanical cutter audio playback (`cutter_mechanical.wav`) and cash drawer kicks (`ESC p`) with solenoid audio feedback (`solenoid_kick.wav`).
7. **Headless Deterministic CI Verification (`:cli-ci`):**
   - The CLI runner must run in headless CI environments (`$DISPLAY` unset), converting raw ESC/POS byte dumps into pixel-perfect PNG images for automated SSIM regression testing.

---

## 2. Coding Philosophy (Ponytail — Lazy Senior Dev Mode)

Adopt the **Ponytail** engineering ethos: *The best code is the code never written. Solve the entire problem with the minimum amount of new code.*

- **YAGNI (You Aren't Gonna Need It):** Reject over-engineering. Skip unrequested abstractions, factories, and wrapper layers when the language SDK or platform standard library already provides a straightforward solution.
- **Shortest Working Diff:** Aim for the minimal diff that completely satisfies the scope—including updating affected callers, tests, and configurations.
- **No Speculative Code:** Do not write boilerplate, helper functions, or parameters "for the future."
- **Standard Library First:** Platform and standard library primitives beat custom hand-rolled utilities.
- **Explicit Shortcut Tracking:** If an intentional shortcut or interim limitation is taken, always annotate it with:
  `// shortcut: <the limit>, <when to upgrade>`
- **Concise Reporting:** Conclude every response with 1–2 plain sentences stating what was skipped or unverified and any technical risk the user must know.

---

## 3. UI/UX Standards for Virtual Peripheral Studio (`:studio`)
*(The 3-Skill Triumvirate: `/ui-ux-pro-max`, `/hallmark`, `/impeccable`)*

All UI design and implementation across the VirtualHub Studio (Compose Desktop on the JVM; a web build is not implemented) must strictly adhere to the following 3-pillar synergy:

### Pillar 1: Knowledge & Design System Tokens (`/ui-ux-pro-max`)
- **Theme:** Professional Dark Obsidian Hardware Workbench.
  - Background: Deep matte obsidian (`#0D1117`, `#161B22`).
  - Surfaces & Panels: `#21262D`, outline `#30363D`.
  - Thermal Paper Roll: Authentic textured matte paper (`#FDFDFD`) with high-contrast monochrome thermal burn pixels (`#111111`).
  - Hardware Status Accents:
    - Online / Ready: Emerald green (`#2EA043`).
    - Printing / Data Flowing: Electric blue (`#388BFD`).
    - Paper Near-End / Warning: Amber gold (`#D29922`).
    - Paper Out / Cover Open / Error: Crimson red (`#DA3633`).
- **Typography & Ergonomics:**
  - Tabular & Hex Telemetry: `JetBrains Mono` / monospace for raw byte stream logs, packet lengths, and dot coordinates.
  - Interface Labels: Clean System Sans (`Inter` / Segoe UI).
  - Touch & Click Targets: Strictly $\ge 44\times 44\text{px}$ (Desktop) or $\ge 48\times 48\text{dp}$ (Android).
  - Contrast Ratio: Minimum `4.5:1` (WCAG 2.1 AA) across all text labels and controls.

### Pillar 2: Anti-Slop Layout Craftsmanship 0 → 1 (`/hallmark`)
- **Banned AI Tropes:**
  - **NO** generic purple-to-blue gradient cards.
  - **NO** nested cards-inside-cards or nested rounded containers.
  - **NO** decorative emoji icons, faux badges, or middle-dot meta strings.
- **Hardware Workbench Aesthetics:**
  - Split-view dashboard: continuous thermal paper roll view on the center/right with smooth auto-scroll, paired with hardware controls, hex inspector, and fault injector on the left.
  - Realistic paper severance animation: jagged zig-zag cut path with subtle drop-shadow when `GS V` is processed.

### Pillar 3: Direction, Hardening & Quality Gates 1 → N (`/impeccable`)
- **Tuning Verbs:**
  - `bolder`: Primary hardware telemetry (active socket client IP, bytes received, paper status).
  - `quieter`: Secondary metadata (TCP window size, socket buffer watermark).
- **State Hardening (`harden`):**
  - Explicit handling for client disconnections, invalid ESC/POS sequences, empty print jobs, and rapid paper roll width toggles (58mm $\leftrightarrow$ 80mm).
  - Visual error indicators for simulated hardware faults (Cover Open, Paper Out).
- **Quality Gates:**
  - Audit interfaces using Nielsen Heuristics (`critique`) and accessibility/performance checks (`audit`) before marking UI tasks complete.

---

## 4. Cross-Platform Support Matrix & Capability Routing

| Platform / Subsystem | Primary Role | Technologies & Core Capabilities |
| :--- | :--- | :--- |
| **`:core`** | **Protocol Engine** | Kotlin Multiplatform: JVM, Android (via JVM), iOS (arm64 + simulator). Streaming FSM, AST generation, 1-bit monochrome rasterizer, codepage engine. Zero GUI, zero network. Shared across Studio, Android SDK, CLI, and iOS Receipt Viewer. |
| **`:studio` (Desktop)** | **Hardware Emulator** | Compose Desktop (JVM / Skiko; developed on Windows). Non-blocking Java NIO RAW TCP Socket (:9100), WebSocket (:9101), mDNS broadcaster (`_escpos._tcp.local`), mechanical audio synthesizer, cash drawer simulator. |
| **`:sdk`** | **Universal Driver SDK** | Kotlin Multiplatform: Android (API 24+) and iOS (arm64 + simulator via `VirtualHubKit`). Fluent Builder DSL, Channel-based atomic serialization, non-blocking TCP (Java NIO / POSIX Sockets), WebSocket transport, and Zeroconf/Bonjour discovery (`NsdManager` / `NWBrowser`). |
| **`iosApp/`** | **Receipt Viewer** | SwiftUI app (iOS 16+) built from XcodeGen project metadata. Uses the static `VirtualHubCore` framework and runs unit/UI tests on iPhone simulators in CI. |
| **`:cli-ci`** | **Headless Regression Runner** | Standalone Headless Kotlin/JVM CLI executable. Consumes ESC/POS byte dumps from stdin/file, renders offscreen Skiko surface to PNG, executes SSIM pixel diff. |

---

## 5. Architectural Directory Layout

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
├── sdk/                          # Pure Kotlin Multiplatform Driver SDK (Android + iOS)
│   ├── src/main/kotlin/
│   │   └── com/virtualhub/sdk/
│   │       ├── api/              # Public Fluent Builder DSL (VirtualHubPrinter, ReceiptBuilder)
│   │       ├── transport/        # Non-blocking Socket NIO & WebSocket Client Transports
│   │       ├── concurrency/      # Thread-Safe Mutex Lock & Coroutine Flow Channel Actor
│   │       ├── protocol/         # Packet Framing, Byte Buffer Serializer & Endianness
│   │       ├── discovery/        # Android NsdManager Zeroconf mDNS Discovery Service
│   │       └── telemetry/        # Bidirectional Hardware Status Polling (DLE EOT / ASB)
│   └── src/test/kotlin/          # SDK Serialization & Concurrency Stress Tests
├── cli-ci/                       # Headless Command-Line Visual Regression Runner (Kotlin/JVM)
│   ├── src/main/kotlin/          # CLI Entrypoint, Offscreen Skiko Surface & SSIM Diff Engine
│   └── src/test/resources/fixtures/ # Golden ESC/POS Sample Bytes & Reference Snapshots
├── iosApp/                       # SwiftUI iOS Receipt Viewer (iOS 16+, XcodeGen)
│   ├── ReceiptViewer/            # SwiftUI views, models, and bundled ESC/POS fixtures
│   ├── ReceiptViewerTests/       # iOS unit tests
│   └── ReceiptViewerUITests/     # iOS UI tests
├── gradle/libs.versions.toml     # Centralized Gradle Version Catalog (Kotlin 2.x, Compose Multiplatform)
├── build.gradle.kts              # Root Multi-Project Gradle Build Configuration
├── settings.gradle.kts           # Monorepo Subproject Declarations
├── docs/specs/                   # Byte-level Framing Specs, Opcodes & Bitmask Tables
├── .gitattributes                # Line-ending normalization & binary attributes
├── .gitignore                    # Polyglot clean repository ignore configuration
├── AGENTS.md                     # Universal AI Agent operating instructions
├── BRD.md                        # Business Requirements Document
└── SDD.md                        # Solution Design Document
```

---

## 6. Codebase Intelligence & Navigation (CodeGraph & Graphify)

This project leverages both **CodeGraph** (micro/symbol-level code exploration) and **Graphify** (macro/architectural knowledge graphs) for deep codebase reasoning:

### A. CodeGraph (Symbol-Level Navigation)
- **Role:** Fast, precise verbatim source extraction and dynamic call path traversal.
- **When to Use:** Reach for CodeGraph **before** manual `grep`/find when locating symbol definitions, class hierarchies, method callers, and call chains.
- **Command:** `codegraph explore "<symbol name or question>"` (or via `codegraph_explore` MCP tool).
- **Maintenance:** Run `codegraph index` whenever new packages or major features are introduced.

### B. Graphify (Architecture & Relationship Mapping)
- **Role:** High-level project architecture, module clustering, community detection, god-node discovery, and multi-file dependency paths.
- **When to Use:** Use Graphify when assessing overall system architecture, analyzing cross-cutting concerns, explaining distant relationships, or querying project-wide knowledge (especially when `graphify-out/` exists).
- **Key Commands:**
  - `graphify query "<architectural question>"` — BFS traversal for broad architectural context.
  - `graphify path "<SourceModule>" "<TargetModule>"` — Finds shortest dependency path between components.
  - `graphify explain "<Node/Concept>"` — Plain-language architectural summary of a node.
  - `graphify .` (or `/graphify`) — Generates/updates the interactive visual graph report (`GRAPH_REPORT.md` and HTML).

### 🛡️ Phase Lifecycle Discipline:
- **Phase Kickoff:** READ/QUERY ONLY existing index. Do NOT re-index.
- **During Development:** Maintain focus on the shortest working diff.
- **Milestone Gate:** Run `codegraph sync .` and `graphify update .` to lock the architectural snapshot.

---

## 7. Verification & Quality Assurance Workflow

Before signing off on any code change or finishing a task, execute the relevant quality gates:

```powershell
# Compile and execute unit tests across all modules (:core, :studio, :sdk, :cli-ci)
./gradlew test

# Run static analysis and lint checks
./gradlew check
```

- **Zero-Tolerance Quality Gate:** `./gradlew check` and `./gradlew test` must pass with **0 errors and 0 warnings** (`BUILD SUCCESSFUL`).
- **Self-Checking Logic:** Every parser state transition, opcode decoder, and serialization packet must have a dedicated unit test.

### 🌿 Solo Git Workflow (Trunk-Based, Spikes & Milestone Tags)

Since VirtualHub is maintained as a focused solo project, reject complex GitFlow, intermediate `develop` branches, and self-approved Pull Requests:

1. **Trunk-Based on `main`:**
   - Commit directly to `main` **ONLY** after passing the 4-step gate below.
   - Use clear conventional commit messages:
     - `feat(core): implement streaming esc/pos bytecode fsm`
     - `feat(studio): add skia continuous thermal paper roll canvas`
     - `feat(sdk): implement atomic command channel actor`
     - `fix(transport): resolve tcp ring buffer packet fragmentation`
2. **Spike Branches for High-Risk Exploration:**
   - When attempting volatile research (e.g., complex QR rasterization algorithms or experimental TCP socket ring buffer accumulator), branch off:
     ```bash
     git checkout -b spike/<feature-name>
     ```
   - Merge back via squash/fast-forward if successful; discard immediately if dead end.
3. **Milestone Tagging (Semantic Versioning):**
   - Upon completing each architectural Phase or major milestone, create a clean SemVer annotated tag (`v0.1.0`, `v0.2.0`, `v0.3.0`, etc. — **NEVER** append `-phaseN` suffixes):
     ```bash
     # Phase 1: Core Protocol Engine
     git tag -a v0.1.0 -m "Milestone: Phase 1 Core Protocol Engine completed"

     # Phase 2: Virtual Peripheral Studio
     git tag -a v0.2.0 -m "Milestone: Phase 2 Virtual Peripheral Studio completed"

     # Phase 3: Android Peripheral Driver SDK
     git tag -a v0.3.0 -m "Milestone: Phase 3 Android Driver SDK completed"

     # Phase 4: Headless CI Regression Runner
     git tag -a v0.4.0 -m "Milestone: Phase 4 Headless CI Runner completed"

     # Phase 5: iOS Receipt Viewer & Sample POS
     git tag -a v0.5.0 -m "Milestone: Phase 5 iOS Receipt Viewer & Sample POS completed"

     # Phase 6: Kotlin Multiplatform Driver SDK & iOS Printing
     git tag -a v0.6.0 -m "Milestone: Phase 6 Kotlin Multiplatform Driver SDK & iOS Printing completed"
     ```

### 🔒 Mandatory 4-Step Gate (Before any `git commit` or `git push`):

1. **Step 1: Quality Gate:**
   - Static analysis: 0 errors, 0 warnings.
   - Test suites: 100% pass rate.
2. **Step 2: Ponytail Review & Audit (`/ponytail-review` & `/ponytail-audit`):**
   - Verify shortest working diff, check callers/callees, verify `// shortcut:` annotations.
3. **Step 3: Security & Network Ports Gate (`/security-audit`):**
   - Verify ports `9100` (RAW TCP) and `9101` (WebSocket) enforce strict payload size limits ($\le 1\text{ MB}$) to prevent OOM DOS attacks.
   - Check [.gitignore](file:///c:/Users/Vu%20Bui/StudioProjects/virtualhub/.gitignore) and `git status`.
   - **NEVER** stage or commit secrets (`.env*`, `*.pem`, `*.key`, `*.keystore`, `*.jks`, `key.properties`, `local.properties`), private keys, or build caches.
4. **Step 4: Audit Transparency:**
   - Conclude every commit or push turn with a concise confirmation that all 4 checks passed.

---

## 8. Installed Plugins, MCP Tools & Specialized Skills Arsenal

AI Agents working on VirtualHub must proactively leverage the installed toolset:

### A. Kotlin & Gradle Multiplatform Build Tools
- **Static Analysis & Mechanical Fixes:** Use `gradlew check`, `ktlint`, and Android Lint to identify and resolve issues before committing.
- **Multiplatform Testing:** Use `./gradlew test` and `./gradlew :core:allTests` for cross-platform protocol verification.
- **Architecture Best Practices:** Follow clean modular architecture isolating `:core` (pure protocol, zero UI/network), `:sdk` (driver client), and `:studio` (CMP UI & socket server).

### B. Android Device Hub & Tools (`android-cli-plugin`)
- **SDK Verification:** Use `android-cli` and `android-device-hub` to run and inspect Android test apps using `:sdk` against the virtual printer studio, test orientation changes, network switches, and inspect UI logs.

### C. UI/UX Strategy & Layout Craftsmanship (/ui-ux-pro-max, /hallmark, /impeccable)
- **`/ui-ux-pro-max`:** Applied when designing the Dark Obsidian Hardware Workbench, ensuring 60 FPS Skia canvas performance and WCAG AA contrast.
- **`/hallmark`:** Enforces anti-slop industrial hardware aesthetics (no purple-blue gradients, no decorative emoji buttons).
- **`/impeccable`:** Direction, hardening empty/error states, and visual contrast hierarchy (`bolder` on telemetry, `quieter` on metadata).

### D. Security & Network Auditing
- **`/security-audit`:** Applied to audit RAW TCP Socket (9100) and WebSocket (9101) server listeners against buffer overflows, DOS attacks via massive bitmap transfers, and untrusted byte input sanitization.
