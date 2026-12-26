import Foundation
import UIKit
import VirtualHubCore

struct SampleReceipt: Identifiable, Hashable {
    let id: String
    let title: String
    let subtitle: String
    let resourceName: String
    let widthDots: Int

    var widthLabel: String {
        widthDots <= 384 ? "58mm" : "80mm"
    }

    static let bundled: [SampleReceipt] = [
        SampleReceipt(
            id: "sample_receipt_58mm",
            title: "Cafe Receipt",
            subtitle: "Text styling, alignment, totals, cut",
            resourceName: "sample_receipt_58mm",
            widthDots: 384
        ),
        SampleReceipt(
            id: "sample_barcode_80mm",
            title: "Supermarket Barcode",
            subtitle: "Code128 barcode with HRI label",
            resourceName: "sample_barcode_80mm",
            widthDots: 576
        ),
        SampleReceipt(
            id: "sample_qrcode_80mm",
            title: "VietQR Payment",
            subtitle: "QR Code Model 2 payment slip",
            resourceName: "sample_qrcode_80mm",
            widthDots: 576
        )
    ]

    static func availableSamples(in bundle: Bundle = .main) -> [SampleReceipt] {
        bundled.filter { bundle.url(forResource: $0.resourceName, withExtension: "bin") != nil }
    }

    func loadData(in bundle: Bundle = .main) -> Result<Data, Error> {
        guard let url = bundle.url(forResource: resourceName, withExtension: "bin") else {
            return .failure(ReceiptLoadError.missingFixture(resourceName))
        }
        do {
            return .success(try Data(contentsOf: url))
        } catch {
            return .failure(error)
        }
    }
}

enum ReceiptLoadError: LocalizedError {
    case missingFixture(String)

    var errorDescription: String? {
        switch self {
        case .missingFixture(let name):
            return "Bundled fixture \"\(name).bin\" was not found."
        }
    }
}

struct RenderedReceipt {
    let image: UIImage?
    let width: Int
    let height: Int
    let lineCount: Int
    let statusText: String
    let errorMessage: String?

    var isError: Bool { errorMessage != nil }

    var accessibilityLabel: String {
        "Rendered receipt, \(lineCount) lines"
    }
}

enum ReceiptRendererBridge {
    static let defaultWidthDots = 576

    static func render(data: Data, widthDots: Int = defaultWidthDots) -> RenderedReceipt {
        let kotlinBytes = toKotlinByteArray(data)
        let result = ReceiptRendererKt.renderReceipt(bytes: kotlinBytes, widthDots: Int32(widthDots))

        if let error = result.errorMessage {
            return RenderedReceipt(
                image: nil,
                width: Int(result.width),
                height: Int(result.height),
                lineCount: Int(result.lineCount),
                statusText: result.statusText,
                errorMessage: error
            )
        }

        let image = makeImage(
            packedBits: toSwiftBytes(result.packedBits),
            width: Int(result.width),
            height: Int(result.height)
        )

        return RenderedReceipt(
            image: image,
            width: Int(result.width),
            height: Int(result.height),
            lineCount: Int(result.lineCount),
            statusText: result.statusText,
            errorMessage: image == nil ? "Failed to construct bitmap image from raster data." : nil
        )
    }

    private static func toKotlinByteArray(_ data: Data) -> KotlinByteArray {
        let array = KotlinByteArray(size: Int32(data.count))
        for (index, byte) in data.enumerated() {
            array.set(index: Int32(index), value: Int8(bitPattern: byte))
        }
        return array
    }

    private static func toSwiftBytes(_ array: KotlinByteArray) -> [UInt8] {
        let count = Int(array.size)
        var bytes = [UInt8](repeating: 0, count: count)
        for index in 0..<count {
            bytes[index] = UInt8(bitPattern: array.get(index: Int32(index)))
        }
        return bytes
    }

    private static func makeImage(packedBits: [UInt8], width: Int, height: Int) -> UIImage? {
        guard width > 0, height > 0 else { return nil }
        let bytesPerRow = (width + 7) >> 3
        guard packedBits.count >= bytesPerRow * height else { return nil }

        // Expand 1-bit MSB-first raster into 8-bit grayscale matching VirtualHub paper/burn tones.
        var gray = [UInt8](repeating: 0xFD, count: width * height)
        for y in 0..<height {
            let srcRow = y * bytesPerRow
            let dstRow = y * width
            for x in 0..<width {
                let byte = packedBits[srcRow + (x >> 3)]
                let bit = (byte >> (7 - (x & 7))) & 1
                if bit == 1 {
                    gray[dstRow + x] = 0x11
                }
            }
        }

        let data = Data(gray)
        guard let provider = CGDataProvider(data: data as CFData),
              let cgImage = CGImage(
                  width: width,
                  height: height,
                  bitsPerComponent: 8,
                  bitsPerPixel: 8,
                  bytesPerRow: width,
                  space: CGColorSpaceCreateDeviceGray(),
                  bitmapInfo: CGBitmapInfo(rawValue: CGImageAlphaInfo.none.rawValue),
                  provider: provider,
                  decode: nil,
                  shouldInterpolate: false,
                  intent: .defaultIntent
              ) else {
            return nil
        }

        return UIImage(cgImage: cgImage)
    }
}
