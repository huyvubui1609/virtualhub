import SwiftUI
import UniformTypeIdentifiers

enum WorkbenchColor {
    static let background = Color(red: 13 / 255, green: 17 / 255, blue: 23 / 255)   // #0D1117
    static let surface = Color(red: 22 / 255, green: 27 / 255, blue: 34 / 255)      // #161B22
    static let border = Color(red: 48 / 255, green: 54 / 255, blue: 61 / 255)       // #30363D
    static let paper = Color(red: 253 / 255, green: 253 / 255, blue: 253 / 255)     // #FDFDFD
    static let online = Color(red: 46 / 255, green: 160 / 255, blue: 67 / 255)      // #2EA043
    static let accent = Color(red: 56 / 255, green: 139 / 255, blue: 253 / 255)     // #388BFD
    static let error = Color(red: 218 / 255, green: 54 / 255, blue: 51 / 255)       // #DA3633
    static let textPrimary = Color(red: 230 / 255, green: 237 / 255, blue: 243 / 255)
    static let textSecondary = Color(red: 139 / 255, green: 148 / 255, blue: 158 / 255)
}

struct ReceiptSelection: Identifiable, Hashable {
    let id = UUID()
    let title: String
    let widthDots: Int
    let data: Data?
    let loadError: String?
}

struct ReceiptListView: View {
    private let samples: [SampleReceipt] = SampleReceipt.availableSamples()
    @State private var path: [ReceiptSelection] = []
    @State private var showFileImporter = false
    @State private var importError: String?
    @State private var didApplyLaunchSample = false

    var body: some View {
        NavigationStack(path: $path) {
            Group {
                if samples.isEmpty {
                    emptyStateView
                } else {
                    sampleListView
                }
            }
            .background(WorkbenchColor.background)
            .navigationTitle("Receipt Viewer")
            .toolbar {
                ToolbarItem(placement: .primaryAction) {
                    Button {
                        showFileImporter = true
                    } label: {
                        Label("Open file", systemImage: "folder")
                    }
                    .frame(minWidth: 44, minHeight: 44)
                    .accessibilityIdentifier("openFileButton")
                }
            }
            .navigationDestination(for: ReceiptSelection.self) { selection in
                ReceiptDetailView(selection: selection)
            }
            .fileImporter(
                isPresented: $showFileImporter,
                allowedContentTypes: [.data],
                allowsMultipleSelection: false
            ) { result in
                handleFileImport(result)
            }
            .alert("Unable to open file", isPresented: Binding(
                get: { importError != nil },
                set: { if !$0 { importError = nil } }
            )) {
                Button("OK", role: .cancel) { importError = nil }
            } message: {
                Text(importError ?? "")
            }
            .onAppear {
                applyLaunchArgumentIfNeeded()
            }
        }
        .tint(WorkbenchColor.accent)
    }

    private var emptyStateView: some View {
        VStack(spacing: 12) {
            Image(systemName: "doc.text")
                .font(.largeTitle)
                .foregroundStyle(WorkbenchColor.textSecondary)
                .accessibilityHidden(true)
            Text("No sample receipts bundled")
                .font(.headline)
                .foregroundStyle(WorkbenchColor.textPrimary)
            Text("Use Open file to load an ESC/POS .bin dump.")
                .font(.subheadline)
                .foregroundStyle(WorkbenchColor.textSecondary)
                .multilineTextAlignment(.center)
        }
        .padding(24)
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        .background(WorkbenchColor.background)
    }

    private var sampleListView: some View {
        List {
            Section {
                ForEach(samples) { sample in
                    Button {
                        openSample(sample)
                    } label: {
                        HStack(spacing: 12) {
                            VStack(alignment: .leading, spacing: 4) {
                                Text(sample.title)
                                    .font(.headline)
                                    .foregroundStyle(WorkbenchColor.textPrimary)
                                Text(sample.subtitle)
                                    .font(.subheadline)
                                    .foregroundStyle(WorkbenchColor.textSecondary)
                            }
                            Spacer(minLength: 8)
                            Text(sample.widthLabel)
                                .font(.caption.monospaced())
                                .foregroundStyle(WorkbenchColor.online)
                                .padding(.horizontal, 8)
                                .padding(.vertical, 4)
                                .overlay(
                                    RoundedRectangle(cornerRadius: 4)
                                        .stroke(WorkbenchColor.border, lineWidth: 1)
                                )
                            Image(systemName: "chevron.right")
                                .font(.caption)
                                .foregroundStyle(WorkbenchColor.textSecondary)
                                .accessibilityHidden(true)
                        }
                        .frame(minHeight: 44)
                        .contentShape(Rectangle())
                    }
                    .buttonStyle(.plain)
                    .listRowBackground(WorkbenchColor.surface)
                    .accessibilityIdentifier("sampleRow_\(sample.id)")
                }
            } header: {
                Text("Bundled ESC/POS Samples")
                    .foregroundStyle(WorkbenchColor.textSecondary)
            } footer: {
                Text("Processed locally by the shared VirtualHubCore Kotlin Multiplatform engine. No network connection required.")
                    .foregroundStyle(WorkbenchColor.textSecondary)
            }
        }
        .listStyle(.insetGrouped)
        .scrollContentBackground(.hidden)
        .background(WorkbenchColor.background)
    }

    private func openSample(_ sample: SampleReceipt) {
        switch sample.loadData() {
        case .success(let data):
            path.append(
                ReceiptSelection(
                    title: sample.title,
                    widthDots: sample.widthDots,
                    data: data,
                    loadError: nil
                )
            )
        case .failure(let error):
            path.append(
                ReceiptSelection(
                    title: sample.title,
                    widthDots: sample.widthDots,
                    data: nil,
                    loadError: error.localizedDescription
                )
            )
        }
    }

    private func handleFileImport(_ result: Result<[URL], Error>) {
        switch result {
        case .failure(let error):
            importError = error.localizedDescription
        case .success(let urls):
            guard let url = urls.first else { return }
            let didStart = url.startAccessingSecurityScopedResource()
            defer {
                if didStart { url.stopAccessingSecurityScopedResource() }
            }
            do {
                let data = try Data(contentsOf: url)
                let name = url.deletingPathExtension().lastPathComponent
                let widthDots = name.contains("58mm") ? 384 : ReceiptRendererBridge.defaultWidthDots
                path.append(
                    ReceiptSelection(
                        title: url.lastPathComponent,
                        widthDots: widthDots,
                        data: data,
                        loadError: nil
                    )
                )
            } catch {
                importError = error.localizedDescription
            }
        }
    }

    private func applyLaunchArgumentIfNeeded() {
        guard !didApplyLaunchSample else { return }
        didApplyLaunchSample = true
        let args = ProcessInfo.processInfo.arguments
        if let idx = args.firstIndex(of: "--sample"), idx + 1 < args.count {
            let targetId = args[idx + 1]
            if let match = samples.first(where: { $0.id == targetId }) {
                openSample(match)
            }
        }
    }
}

struct ReceiptDetailView: View {
    let selection: ReceiptSelection
    @State private var rendered: RenderedReceipt?

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 16) {
                if let loadError = selection.loadError {
                    errorBanner(title: "Could not load file", message: loadError)
                } else if let rendered {
                    statusBar(rendered)
                    if let errorMessage = rendered.errorMessage {
                        errorBanner(title: "Parse error", message: errorMessage)
                    } else if let image = rendered.image {
                        receiptCanvas(image: image, rendered: rendered)
                    }
                } else {
                    ProgressView("Rendering receipt...")
                        .frame(maxWidth: .infinity, minHeight: 160)
                        .foregroundStyle(WorkbenchColor.textSecondary)
                }
            }
            .padding(16)
        }
        .background(WorkbenchColor.background)
        .navigationTitle(selection.title)
        .navigationBarTitleDisplayMode(.inline)
        .task(id: selection.id) {
            guard selection.loadError == nil, let data = selection.data else { return }
            rendered = ReceiptRendererBridge.render(data: data, widthDots: selection.widthDots)
        }
    }

    private func statusBar(_ result: RenderedReceipt) -> some View {
        VStack(alignment: .leading, spacing: 4) {
            Text(result.isError ? "ERROR" : "PARSED")
                .font(.caption.monospaced().weight(.semibold))
                .foregroundStyle(result.isError ? WorkbenchColor.error : WorkbenchColor.online)
            Text(result.statusText)
                .font(.footnote.monospaced())
                .foregroundStyle(WorkbenchColor.textPrimary)
                .fixedSize(horizontal: false, vertical: true)
                .accessibilityIdentifier("receiptStatusText")
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(12)
        .background(WorkbenchColor.surface)
        .overlay(
            RoundedRectangle(cornerRadius: 6)
                .stroke(WorkbenchColor.border, lineWidth: 1)
        )
    }

    private func errorBanner(title: String, message: String) -> some View {
        VStack(alignment: .leading, spacing: 6) {
            Label(title, systemImage: "exclamationmark.triangle")
                .font(.headline)
                .foregroundStyle(WorkbenchColor.error)
            Text(message)
                .font(.body)
                .foregroundStyle(WorkbenchColor.textPrimary)
                .fixedSize(horizontal: false, vertical: true)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(14)
        .background(WorkbenchColor.surface)
        .overlay(
            RoundedRectangle(cornerRadius: 6)
                .stroke(WorkbenchColor.error, lineWidth: 1)
        )
        .accessibilityIdentifier("receiptErrorBanner")
    }

    private func receiptCanvas(image: UIImage, rendered: RenderedReceipt) -> some View {
        Image(uiImage: image)
            .interpolation(.none)
            .resizable()
            .aspectRatio(contentMode: .fit)
            .frame(maxWidth: .infinity)
            .padding(.vertical, 8)
            .background(WorkbenchColor.paper)
            .overlay(
                RoundedRectangle(cornerRadius: 2)
                    .stroke(WorkbenchColor.border, lineWidth: 1)
            )
            .accessibilityElement(children: .ignore)
            .accessibilityLabel(rendered.accessibilityLabel)
            .accessibilityAddTraits(.isImage)
            .accessibilityIdentifier("receiptImage")
    }
}
