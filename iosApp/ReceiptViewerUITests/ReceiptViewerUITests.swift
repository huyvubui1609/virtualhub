import XCTest

final class ReceiptViewerUITests: XCTestCase {

    override func setUpWithError() throws {
        continueAfterFailure = false
    }

    func testOpenSampleShowsRenderedReceiptImage() {
        let app = XCUIApplication()
        app.launch()

        let sampleButton = app.buttons["sampleRow_sample_receipt_58mm"]
        XCTAssertTrue(sampleButton.waitForExistence(timeout: 10), "Sample list row should appear")

        let listScreenshot = XCTAttachment(screenshot: XCUIScreen.main.screenshot())
        listScreenshot.name = "receipt-list"
        listScreenshot.lifetime = .keepAlways
        add(listScreenshot)

        sampleButton.tap()

        let receiptImage = app.images["receiptImage"]
        XCTAssertTrue(receiptImage.waitForExistence(timeout: 10), "Rendered receipt image should appear")
        XCTAssertTrue(receiptImage.label.hasPrefix("Rendered receipt, "), "VoiceOver label must report line count")

        let statusText = app.staticTexts["receiptStatusText"]
        XCTAssertTrue(statusText.exists, "Parsed status text should appear")

        let receiptScreenshot = XCTAttachment(screenshot: XCUIScreen.main.screenshot())
        receiptScreenshot.name = "rendered-receipt"
        receiptScreenshot.lifetime = .keepAlways
        add(receiptScreenshot)
    }
}
