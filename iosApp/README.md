# iOS Receipt Viewer & Printer Workbench

The iOS app displays bundled ESC/POS samples, locally imported `.bin` files, and provides an interactive **Printer Workbench** tab to discover, connect, and print directly to VirtualHub Studio (or physical thermal printers) over local Wi-Fi via RAW TCP (:9100) and WebSocket (:9101).

It uses the shared `VirtualHubKit` Kotlin Multiplatform framework (exporting `:core` and `:sdk`), then shows parsed receipt statuses, rendered receipt images, live connection state, and hardware telemetry (paper, cover, drawer).

The app requires iOS 16 or later.

## Tabs & Features

1. **Viewer Tab:** Browse bundled 58mm/80mm receipt samples, import external `.bin` dumps, view parsed AST telemetry, and examine 1-bit thermal roll renderings.
2. **Print Tab (Printer Workbench):**
   - **Bonjour / mDNS Auto-Discovery:** Automatically discovers local `_escpos._tcp` printer services announced by VirtualHub Studio on LAN.
   - **Dual Transport Support:** Switch between RAW TCP Socket (`port 9100`) and WebSocket (`port 9101`).
   - **Live Hardware Telemetry:** Real-time bidirectional connection state (`Connected`, `Connecting`, `Reconnecting`, `Error`) and printer status (`Paper: ready/low/out`, `Cover: closed/open`, `Drawer: closed/open`).
   - **One-Tap Sample Printing:** Sends a multi-line formatted sample receipt with alignment, columns, rules, and cuts.
   - **Status Query:** Interrogates real-time printer status on demand.

## Local Network & Bonjour Permissions

To discover and connect to printers on the local network, `project.yml` configures the following `Info.plist` keys:

- `NSLocalNetworkUsageDescription`: Explains why the app accesses local LAN printers.
- `NSBonjourServices`: Declares `_escpos._tcp` for Bonjour discovery via Apple `Network.framework` (`NWBrowser`).

When prompted on first launch, grant **Local Network** access to enable printer discovery and socket connections.

## Testing with VirtualHub Studio on Local Wi-Fi

### 1. Host Machine (VirtualHub Studio)
1. Run VirtualHub Studio on your desktop (e.g. `./gradlew :studio:run`).
2. Verify Studio displays status **ONLINE** listening on ports `9100` (TCP) and `9101` (WebSocket).
3. Ensure Windows Firewall allows inbound connections on ports `9100` and `9101`:
   ```powershell
   New-NetFirewallRule -DisplayName "VirtualHub POS Ports" -Direction Inbound -LocalPort 9100,9101 -Protocol TCP -Action Allow
   ```
4. Confirm your desktop and iOS device are connected to the same Wi-Fi network / subnet.

### 2. Sideloading onto a Real iPhone (Recommended)
Sideloadly installs the IPA on your iPhone using a free Apple ID:
1. Download `ReceiptViewer-adhoc.ipa` or `ReceiptViewer-unsigned.ipa` from the green GitHub Actions CI workflow run.
2. Connect your iPhone via USB, open Sideloadly, select the IPA, enter your Apple ID, and click **Start**.
3. On your iPhone:
   - Go to **Settings > General > VPN & Device Management** and trust your Developer certificate.
   - Go to **Settings > Privacy & Security > Developer Mode** and toggle it **On** (device reboots).
4. Launch **ReceiptViewer**, grant **Local Network** permission, navigate to the **Print** tab:
   - Studio should appear under **DISCOVERY** (`VirtualHub-Studio._escpos._tcp`).
   - Tap it to auto-populate host/port, tap **Connect**, then tap **Print Sample**.
   - Watch the receipt print in real-time on the VirtualHub Studio thermal roll with mechanical cutter audio feedback!

### 3. Note on BrowserStack App Live vs Local LAN
BrowserStack App Live runs on remote cloud devices in remote data centers. Because VirtualHub operates on 100% zero-cloud local LAN isolation (ports 9100/9101 and mDNS multicast `224.0.0.251:5353`):
- Cloud devices cannot discover or route to your local Wi-Fi mDNS broadcasts (`_escpos._tcp.local`).
- BrowserStack App Live has a 30-minute free trial limit on GitHub Student accounts.
- Sideloadly on your own iPhone on the same Wi-Fi network is completely free, unlimited, and natively supports Bonjour discovery and LAN socket printing.

## Build in CI

The `ios-app` GitHub Actions job builds the `VirtualHubCore` static framework with Gradle, generates the Xcode project with XcodeGen from `project.yml`, and runs unit and UI tests on an iPhone simulator. The app is built and archived without signing.

1. Open the VirtualHub repository Actions page.
2. Select a green workflow run.
3. Download the `ReceiptViewer-unsigned.ipa` or `ReceiptViewer-adhoc.ipa` artifact. An adhoc IPA is signed for ad-hoc distribution and does not require a certificate from CI.

Both IPA variants are also available as artifacts with 14-day retention. The unsigned archive is not a launchable App Store package.

## Run on a real iPhone

### BrowserStack App Live

Upload `ReceiptViewer-adhoc.ipa` if available, or `ReceiptViewer-unsigned.ipa`, through the App Live dashboard.

The upload API also accepts the IPA:

```sh
curl -u "$BROWSERSTACK_USERNAME:$BROWSERSTACK_ACCESS_KEY" \
  -X POST https://api-cloud.browserstack.com/app-live/upload \
  -F file=@ReceiptViewer-adhoc.ipa
```

Then select an iPhone in App Live. The CI IPA from build `03dbdd1` was checked manually this way: it launched on a real iPhone in App Live and rendered a sample receipt.

### Sideloadly

Sideloadly can install the IPA on your own iPhone with a free Apple ID. iOS may require Developer Mode to be enabled on the device. Apps installed with a free Apple ID normally expire after 7 days and must be re-sideloaded.

TestFlight and App Store distribution require the paid Apple Developer Program and are outside this repository's scope.
