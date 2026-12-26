import XCTest
@testable import ReceiptViewer

final class ReceiptViewerTests: XCTestCase {

    func testBundledSamplesRenderWithoutError() throws {
        let samples = SampleReceipt.availableSamples()
        XCTAssertEqual(samples.count, 3, "Expected all 3 bundled ESC/POS fixtures")

        for sample in samples {
            let data = try sample.loadData().get()
            let rendered = ReceiptRendererBridge.render(data: data, widthDots: sample.widthDots)
            XCTAssertFalse(rendered.isError, "Unexpected error for \(sample.id): \(rendered.errorMessage ?? "")")
            XCTAssertNotNil(rendered.image, "Expected rendered image for \(sample.id)")
            XCTAssertEqual(rendered.width, sample.widthDots)
            XCTAssertGreaterThan(rendered.height, 80)
            XCTAssertGreaterThan(rendered.lineCount, 0)
            XCTAssertTrue(rendered.accessibilityLabel.hasPrefix("Rendered receipt, "))
        }
    }

    func testEmptyInputReturnsErrorState() {
        let rendered = ReceiptRendererBridge.render(data: Data())
        XCTAssertTrue(rendered.isError)
        XCTAssertNil(rendered.image)
        XCTAssertNotNil(rendered.errorMessage)
    }

    func testOversizedRasterHeaderReturnsErrorWithoutCrash() {
        let badBytes = Data([0x1D, 0x76, 0x30, 0x00, 0xFF, 0xFF, 0xFF, 0xFF])
        let rendered = ReceiptRendererBridge.render(data: badBytes)
        XCTAssertTrue(rendered.isError)
        XCTAssertNil(rendered.image)
        XCTAssertNotNil(rendered.errorMessage)
    }
}
