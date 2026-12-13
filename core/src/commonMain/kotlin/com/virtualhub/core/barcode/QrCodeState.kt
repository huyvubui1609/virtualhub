package com.virtualhub.core.barcode

import com.virtualhub.core.ast.QrCodeNode
import com.virtualhub.core.ast.QrErrorCorrection
import com.virtualhub.core.ast.QrModel

/**
 * Manages the internal 2D QR Code memory state for compound GS ( k sequences.
 */
class QrCodeState {
    var model: QrModel = QrModel.MODEL_2
    var moduleSize: Int = 4
    var ecc: QrErrorCorrection = QrErrorCorrection.LEVEL_M
    var storedData: String = ""

    fun reset() {
        model = QrModel.MODEL_2
        moduleSize = 4
        ecc = QrErrorCorrection.LEVEL_M
        storedData = ""
    }

    fun buildNode(): QrCodeNode {
        return QrCodeNode(
            data = storedData,
            model = model,
            moduleSize = moduleSize,
            ecc = ecc
        )
    }
}
