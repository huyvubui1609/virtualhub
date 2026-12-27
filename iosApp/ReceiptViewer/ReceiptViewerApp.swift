import SwiftUI

@main
struct ReceiptViewerApp: App {
    @State private var selectedTab = 0

    var body: some Scene {
        WindowGroup {
            TabView(selection: $selectedTab) {
                ReceiptListView()
                    .tabItem {
                        Label("Viewer", systemImage: "doc.text.image")
                    }
                    .tag(0)
                    .accessibilityIdentifier("tab_viewer")

                PrinterWorkbenchView()
                    .tabItem {
                        Label("Print", systemImage: "printer")
                    }
                    .tag(1)
                    .accessibilityIdentifier("tab_print")
            }
            .tint(WorkbenchColor.accent)
            .preferredColorScheme(.dark)
            .onAppear {
                if ProcessInfo.processInfo.arguments.contains("--tab-print") {
                    selectedTab = 1
                }
            }
        }
    }
}
