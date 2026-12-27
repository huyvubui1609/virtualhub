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

    func testPrintSampleToLocalStubPrinter() {
        let app = XCUIApplication()
        app.launchArguments = ["--tab-print"]
        app.launch()

        let printTab = app.tabBars.buttons["Print"].exists ? app.tabBars.buttons["Print"] :
                       app.buttons["tab_print"].exists ? app.buttons["tab_print"] :
                       app.buttons["Print"].exists ? app.buttons["Print"] :
                       app.tabBars.buttons.element(boundBy: 1)
        if printTab.waitForExistence(timeout: 5) {
            printTab.tap()
        }

        let hostField = app.textFields["manualHostField"]
        XCTAssertTrue(hostField.waitForExistence(timeout: 10), "Host field should appear")
        hostField.tap()
        hostField.clearAndEnterText("127.0.0.1")

        let portField = app.textFields["manualPortField"]
        XCTAssertTrue(portField.waitForExistence(timeout: 10), "Port field should appear")
        portField.tap()
        portField.clearAndEnterText("9100")

        app.buttons["connectButton"].tap()
        let connected = app.staticTexts["connectionStatusText"]
        XCTAssertTrue(connected.waitForExistence(timeout: 10), "Connection status should appear")
        let connectedExpectation = XCTWaiter.wait(
            for: [expectation(for: NSPredicate(format: "label == 'Connected'"), evaluatedWith: connected)],
            timeout: 10
        )
        XCTAssertEqual(connectedExpectation, .completed, "Printer should connect")

        app.buttons["printSampleButton"].tap()
        let statusMessage = app.staticTexts["printStatusMessage"]
        XCTAssertTrue(statusMessage.waitForExistence(timeout: 10), "Print status should appear")
        XCTAssertTrue(statusMessage.label.contains("Print successful"), "Print should succeed")

        let screenshot = XCTAttachment(screenshot: XCUIScreen.main.screenshot())
        screenshot.name = "print-workbench"
        screenshot.lifetime = .keepAlways
        add(screenshot)
    }
}

private extension XCUIElement {
    func clearAndEnterText(_ text: String) {
        guard let stringValue = value as? String else {
            typeText(text)
            return
        }
        if stringValue == text {
            return
        }
        if !stringValue.isEmpty {
            tap(withNumberOfTaps: 3, numberOfTouches: 1)
        }
        typeText(text)
    }
}
