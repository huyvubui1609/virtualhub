import SwiftUI
import VirtualHubKit

@MainActor
final class PrinterWorkbenchModel: ObservableObject {
    @Published var host = "127.0.0.1"
    @Published var port = "9100"
    @Published var useWebSocket = false
    @Published var connectionText = "Disconnected"
    @Published var hardwareText = "Paper: ready | Cover: closed | Drawer: closed"
    @Published var message: String?
    @Published var messageIsError = false
    @Published var printers: [DiscoveredPrinter] = []
    @Published var discoveryStatus = "Searching for printers..."

    private var printer: VirtualHubPrinter?
    private var connectionWatch: FlowWatchHandle?
    private var statusWatch: FlowWatchHandle?
    private var discoveryWatch: FlowWatchHandle?

    func startDiscovery() {
        printers.removeAll()
        discoveryStatus = "Searching for printers..."
        let discovery = IosPrinterDiscovery()
        discoveryWatch = VirtualHubSdk.shared.watchDiscovery(discovery: discovery) { [weak self] printer in
            guard let self else { return }
            if !self.printers.contains(where: { $0.host == printer.host && $0.port == printer.port }) {
                self.printers.append(printer)
                self.discoveryStatus = "\(self.printers.count) printer(s) found"
            }
        }

        Task { @MainActor [weak self] in
            try? await Task.sleep(nanoseconds: 4_000_000_000)
            guard let self, self.printers.isEmpty else { return }
            self.discoveryStatus = "No printers found. Check Studio, Wi-Fi, and Local Network permission."
        }
    }

    func selectTransport() {
        port = useWebSocket ? "9101" : "9100"
    }

    func connect() {
        guard !host.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty else {
            setMessage("Host is empty.", error: true)
            return
        }
        guard let portNumber = Int(port), (1...65535).contains(portNumber) else {
            setMessage("Port must be between 1 and 65535.", error: true)
            return
        }

        disconnect()
        setMessage("Connecting...", error: false)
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
        if useWebSocket {
            printer = VirtualHubSdk.shared.createWebSocketPrinter(
                url: "ws://\(host):\(portNumber)/",
                options: options
            )
        } else {
            printer = VirtualHubSdk.shared.createTcpPrinter(
                host: host,
                port: Int32(portNumber),
                options: options
            )
        }
        observePrinter()
    }

    func disconnect() {
        connectionWatch?.cancel()
        statusWatch?.cancel()
        printer?.close()
        printer = nil
        connectionText = "Disconnected"
    }

    func printSample() {
        guard let printer else {
            setMessage("Connect to a printer before printing.", error: true)
            return
        }
        setMessage("Printing sample...", error: false)
        let builder = VirtualHubSdk.shared.createReceiptBuilder(paperWidthMm: 80, dpi: 203)
        _ = builder.initialize()
        _ = builder.align(alignment: Alignment.center)
        let style = TextStyle.companion.DEFAULT
        _ = builder.textLine(line: "VIRTUAL CAFE", style: style)
        _ = builder.textLine(line: "----------------", style: style)
        _ = builder.twoColumnRow(left: "Espresso", right: "$3.50", leftStyle: style, rightStyle: style)
        _ = builder.twoColumnRow(left: "Croissant", right: "$4.25", leftStyle: style, rightStyle: style)
        _ = VirtualHubSdk.shared.addHorizontalRule(builder: builder, charString: "-", length: 32)
        _ = builder.twoColumnRow(left: "TOTAL", right: "$7.75", leftStyle: style, rightStyle: style)
        _ = builder.feed(lines: 2)
        _ = builder.cut(partial: false, feedBeforeCutDots: 24)

        Task { @MainActor [weak self] in
            guard let self else { return }
            do {
                let result = try await VirtualHubSdk.shared.print(printer: printer, builder: builder)
                if VirtualHubSdk.shared.isSuccess(result: result) {
                    let bytes = VirtualHubSdk.shared.getBytesSent(result: result)
                    self.setMessage("Print successful: \(bytes) bytes.", error: false)
                } else if let failure = VirtualHubSdk.shared.getFailureError(result: result) {
                    self.setMessage("Print failed: \(VirtualHubSdk.shared.getErrorMessage(throwable: failure))", error: true)
                }
            } catch {
                self.setMessage("Print failed: disconnected or unreachable.", error: true)
            }
        }
    }

    func queryStatus() {
        guard let printer else {
            setMessage("Connect to a printer before querying status.", error: true)
            return
        }
        Task { @MainActor [weak self] in
            guard let self else { return }
            do {
                let status = try await printer.queryStatus(type: StatusQueryType.printerStatus)
                self.hardwareText = "Paper: \(status.paperOut ? "out" : status.paperNearEnd ? "low" : "ready") | Cover: \(status.coverOpen ? "open" : "closed") | Drawer: \(status.drawerOpen ? "open" : "closed")"
                self.setMessage("Status updated.", error: false)
            } catch {
                self.setMessage("Status query failed: disconnected or unreachable.", error: true)
            }
        }
    }

    func stop() {
        discoveryWatch?.cancel()
        disconnect()
    }

    private func observePrinter() {
        guard let printer else { return }
        connectionWatch = VirtualHubSdk.shared.watchConnectionState(printer: printer) { [weak self] state in
            guard let self else { return }
            if VirtualHubSdk.shared.isConnected(state: state) {
                self.connectionText = "Connected"
                self.setMessage("Connected to printer.", error: false)
            } else if VirtualHubSdk.shared.isConnecting(state: state) {
                self.connectionText = "Connecting"
            } else if VirtualHubSdk.shared.isReconnecting(state: state) {
                self.connectionText = "Reconnecting"
            } else if let error = VirtualHubSdk.shared.getErrorCause(state: state) {
                self.connectionText = "Connection error"
                self.setMessage("Unable to reach host. \(VirtualHubSdk.shared.getErrorMessage(throwable: error))", error: true)
            } else {
                self.connectionText = "Disconnected"
            }
        }
        statusWatch = VirtualHubSdk.shared.watchPrinterStatus(printer: printer) { [weak self] status in
            guard let self else { return }
            self.hardwareText = "Paper: \(status.paperOut ? "out" : status.paperNearEnd ? "low" : "ready") | Cover: \(status.coverOpen ? "open" : "closed") | Drawer: \(status.drawerOpen ? "open" : "closed")"
        }
    }

    private func setMessage(_ text: String, error: Bool) {
        message = text
        messageIsError = error
    }
}

struct PrinterWorkbenchView: View {
    @StateObject private var model = PrinterWorkbenchModel()

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 16) {
                    discoverySection
                    transportSection
                    statusSection
                    actionsSection
                    if let message = model.message {
                        messageView(message)
                    }
                }
                .padding(16)
            }
            .background(WorkbenchColor.background)
            .navigationTitle("Print")
            .onAppear {
                model.startDiscovery()
                if ProcessInfo.processInfo.arguments.contains("--tab-print"),
                   let hostIndex = ProcessInfo.processInfo.arguments.firstIndex(of: "--host"),
                   hostIndex + 1 < ProcessInfo.processInfo.arguments.count {
                    model.host = ProcessInfo.processInfo.arguments[hostIndex + 1]
                    if let portIndex = ProcessInfo.processInfo.arguments.firstIndex(of: "--port"),
                       portIndex + 1 < ProcessInfo.processInfo.arguments.count {
                        model.port = ProcessInfo.processInfo.arguments[portIndex + 1]
                    }
                    model.connect()
                }
            }
            .onDisappear { model.stop() }
        }
        .tint(WorkbenchColor.accent)
    }

    private var discoverySection: some View {
        VStack(alignment: .leading, spacing: 8) {
            Text("DISCOVERY")
                .font(.caption.weight(.semibold))
                .foregroundStyle(WorkbenchColor.textSecondary)
            if model.printers.isEmpty {
                Text(model.discoveryStatus)
                    .font(.subheadline)
                    .foregroundStyle(WorkbenchColor.textPrimary)
            } else {
                ForEach(model.printers, id: \.serviceName) { printer in
                    Button {
                        model.host = printer.host
                        model.port = String(printer.port)
                    } label: {
                        HStack {
                            VStack(alignment: .leading) {
                                Text(printer.serviceName).foregroundStyle(WorkbenchColor.textPrimary)
                                Text("\(printer.host):\(printer.port)")
                                    .font(.caption.monospaced())
                                    .foregroundStyle(WorkbenchColor.textSecondary)
                            }
                            Spacer()
                        }
                        .frame(minHeight: 44)
                        .contentShape(Rectangle())
                    }
                    .buttonStyle(.plain)
                }
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
    }

    private var transportSection: some View {
        VStack(alignment: .leading, spacing: 10) {
            Text("CONNECTION")
                .font(.caption.weight(.semibold))
                .foregroundStyle(WorkbenchColor.textSecondary)
            Picker("Transport", selection: $model.useWebSocket) {
                Text("TCP").tag(false)
                Text("WebSocket").tag(true)
            }
            .pickerStyle(.segmented)
            .onChange(of: model.useWebSocket) { _ in model.selectTransport() }

            TextField("Host", text: $model.host)
                .textFieldStyle(.roundedBorder)
                .keyboardType(.numbersAndPunctuation)
                .textInputAutocapitalization(.never)
                .autocorrectionDisabled()
                .frame(minHeight: 44)
                .accessibilityIdentifier("manualHostField")

            TextField("Port", text: $model.port)
                .textFieldStyle(.roundedBorder)
                .keyboardType(.numberPad)
                .frame(minHeight: 44)
                .accessibilityIdentifier("manualPortField")

            Button(model.connectionText == "Connected" || model.connectionText == "Connecting" ? "Disconnect" : "Connect") {
                if model.connectionText == "Connected" || model.connectionText == "Connecting" {
                    model.disconnect()
                } else {
                    model.connect()
                }
            }
            .frame(maxWidth: .infinity, minHeight: 44)
            .buttonStyle(.borderedProminent)
            .accessibilityIdentifier("connectButton")
        }
    }

    private var statusSection: some View {
        VStack(alignment: .leading, spacing: 8) {
            Text("LIVE STATUS")
                .font(.caption.weight(.semibold))
                .foregroundStyle(WorkbenchColor.textSecondary)
            Text(model.connectionText)
                .font(.headline.monospaced())
                .foregroundStyle(model.connectionText == "Connected" ? WorkbenchColor.online :
                                 model.connectionText.contains("error") ? WorkbenchColor.error :
                                 WorkbenchColor.accent)
                .accessibilityIdentifier("connectionStatusText")
            Text(model.hardwareText)
                .font(.footnote.monospaced())
                .foregroundStyle(WorkbenchColor.textPrimary)
                .accessibilityIdentifier("hardwareStatusText")
        }
        .frame(maxWidth: .infinity, alignment: .leading)
    }

    private var actionsSection: some View {
        VStack(spacing: 10) {
            Button("Print Sample") { model.printSample() }
                .frame(maxWidth: .infinity, minHeight: 44)
                .buttonStyle(.bordered)
                .accessibilityIdentifier("printSampleButton")

            Button("Query Status") { model.queryStatus() }
                .frame(maxWidth: .infinity, minHeight: 44)
                .buttonStyle(.bordered)
                .accessibilityIdentifier("queryStatusButton")
        }
    }

    private func messageView(_ message: String) -> some View {
        Text(message)
            .font(.subheadline)
            .foregroundStyle(model.messageIsError ? WorkbenchColor.error : WorkbenchColor.online)
            .frame(maxWidth: .infinity, alignment: .leading)
            .accessibilityIdentifier("printStatusMessage")
    }
}
