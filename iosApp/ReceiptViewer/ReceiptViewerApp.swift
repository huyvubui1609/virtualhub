import SwiftUI

@main
struct ReceiptViewerApp: App {
    var body: some Scene {
        WindowGroup {
            ReceiptListView()
                .preferredColorScheme(.dark)
        }
    }
}
