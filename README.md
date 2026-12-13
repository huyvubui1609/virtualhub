# VirtualHub 🖨️
> **Cross-Platform Hardware Peripheral, POS Protocol Mocking Engine & Universal Driver SDK**

[![Protocol](https://img.shields.io/badge/Protocol-ESC%2FPOS%20Standard-blue.svg)](https://reference.epson-biz.com)
[![Transport](https://img.shields.io/badge/Transport-TCP%20%7C%20WebSocket%20%7C%20BLE-orange.svg)](docs/specs/)
[![Platforms](https://img.shields.io/badge/Platforms-Android%20%7C%20Windows%20%7C%20Web-brightgreen.svg)](#)
[![License](https://img.shields.io/badge/License-PolyForm%20Noncommercial%201.0.0-blue.svg)](LICENSE)

---

## 📖 Overview
**VirtualHub** is an open-source, cross-platform hardware emulation suite and driver SDK that democratizes Point-of-Sale (POS) and edge hardware testing:
1. **Virtual Peripheral Studio (`studio/`):** Emulates thermal receipt printers, barcode scanners, and cash drawers on Windows Desktop and Web with visual receipt rendering and paper-cut audio feedback.
2. **Android Peripheral Driver SDK (`sdk-android/`):** A fluent, thread-safe Kotlin client library communicating over RAW TCP socket (port 9100) and WebSockets.
3. **Automated CI Regression CLI (`cli-ci/`):** Headless runner generating pixel-perfect PNG renders of receipt byte streams for continuous integration tests.

Detailed specifications can be found in [BRD.md](BRD.md).

---

## 🏗️ Architecture & Modules
```
virtualhub/
├── core/                         # Shared Protocol Engine & AST Parser (Pure Kotlin Multiplatform)
├── studio/                       # Virtual Peripheral Studio (Compose Multiplatform Desktop & Web)
├── sdk-android/                  # Unified Android Kotlin Peripheral Driver SDK
├── cli-ci/                       # Headless CLI for automated receipt snapshot testing
└── docs/specs/                   # ESC/POS byte specifications & framing contracts
```
