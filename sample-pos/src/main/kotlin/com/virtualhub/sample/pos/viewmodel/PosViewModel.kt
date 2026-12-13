package com.virtualhub.sample.pos.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.virtualhub.core.telemetry.StatusQueryType
import com.virtualhub.sdk.api.ConnectionState
import com.virtualhub.sdk.api.HardwareStatus
import com.virtualhub.sdk.api.PrintResult
import com.virtualhub.sdk.api.PrinterStatus
import com.virtualhub.sdk.api.VirtualHubPrinter
import com.virtualhub.sdk.discovery.DiscoveredPrinter
import com.virtualhub.sdk.discovery.PrinterDiscoveryManager
import com.virtualhub.sample.pos.data.CartItem
import com.virtualhub.sample.pos.data.CartState
import com.virtualhub.sample.pos.data.ProductItem
import com.virtualhub.sample.pos.receipt.ReceiptGenerator
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * Production ViewModel orchestrating Coffee Shop POS business logic,
 * cart state transitions, mDNS printer discovery, and reactive driver SDK telemetry.
 */
class PosViewModel(
    application: Application,
    private val discoveryManager: PrinterDiscoveryManager? = runCatching { PrinterDiscoveryManager(application) }.getOrNull(),
    private val printerFactory: (String, Int) -> VirtualHubPrinter = { host, port ->
        VirtualHubPrinter.tcp(host, port)
    }
) : AndroidViewModel(application) {

    // --- Active Printer & Connectivity ---
    private var activePrinter: VirtualHubPrinter? = null

    private val _connectionState = MutableStateFlow<ConnectionState>(ConnectionState.Disconnected)
    val connectionState: StateFlow<ConnectionState> = _connectionState.asStateFlow()

    private val _printerStatus = MutableStateFlow(PrinterStatus())
    val printerStatus: StateFlow<PrinterStatus> = _printerStatus.asStateFlow()

    private val _targetHost = MutableStateFlow("10.0.2.2")
    val targetHost: StateFlow<String> = _targetHost.asStateFlow()

    private val _targetPort = MutableStateFlow(9100)
    val targetPort: StateFlow<Int> = _targetPort.asStateFlow()

    // --- mDNS Discovery ---
    private val _discoveredPrinters = MutableStateFlow<List<DiscoveredPrinter>>(emptyList())
    val discoveredPrinters: StateFlow<List<DiscoveredPrinter>> = _discoveredPrinters.asStateFlow()

    private val _isDiscovering = MutableStateFlow(false)
    val isDiscovering: StateFlow<Boolean> = _isDiscovering.asStateFlow()

    private var discoveryJob: Job? = null

    // --- POS Shopping Cart State ---
    private val _cartState = MutableStateFlow(CartState())
    val cartState: StateFlow<CartState> = _cartState.asStateFlow()

    // --- Paper Roll Configuration (58mm vs 80mm) ---
    private val _paperWidthMm = MutableStateFlow(80)
    val paperWidthMm: StateFlow<Int> = _paperWidthMm.asStateFlow()

    // --- Execution State & Telemetry Feedback ---
    private val _isPrinting = MutableStateFlow(false)
    val isPrinting: StateFlow<Boolean> = _isPrinting.asStateFlow()

    private val _feedbackMessage = MutableStateFlow<String?>(null)
    val feedbackMessage: StateFlow<String?> = _feedbackMessage.asStateFlow()

    private val _hardwarePollStatus = MutableStateFlow<HardwareStatus?>(null)
    val hardwarePollStatus: StateFlow<HardwareStatus?> = _hardwarePollStatus.asStateFlow()

    private var printerCollectorJob: Job? = null

    init {
        startDiscovery()
    }

    fun setTargetHost(host: String) {
        _targetHost.value = host
    }

    fun setTargetPort(port: Int) {
        _targetPort.value = port
    }

    fun setPaperWidthMm(widthMm: Int) {
        _paperWidthMm.value = if (widthMm == 58) 58 else 80
    }

    fun clearFeedback() {
        _feedbackMessage.value = null
    }

    // --- Connectivity Controls ---

    fun connect(host: String = _targetHost.value, port: Int = _targetPort.value) {
        disconnect()
        _targetHost.value = host
        _targetPort.value = port
        _connectionState.value = ConnectionState.Connecting

        val printer = printerFactory(host, port)
        activePrinter = printer

        printerCollectorJob = viewModelScope.launch {
            launch {
                printer.connectionState.collect { state ->
                    _connectionState.value = state
                }
            }
            launch {
                printer.printerStatus.collect { status ->
                    _printerStatus.value = status
                }
            }
        }
    }

    fun disconnect() {
        printerCollectorJob?.cancel()
        printerCollectorJob = null
        activePrinter?.close()
        activePrinter = null
        _connectionState.value = ConnectionState.Disconnected
        _printerStatus.value = PrinterStatus()
    }

    // --- Zeroconf Discovery Controls ---

    fun startDiscovery() {
        val manager = discoveryManager ?: return
        discoveryJob?.cancel()
        _discoveredPrinters.value = emptyList()
        _isDiscovering.value = true

        discoveryJob = viewModelScope.launch {
            manager.discoverPrinters()
                .catch {
                    _isDiscovering.value = false
                }
                .collect { printer ->
                    val current = _discoveredPrinters.value.toMutableList()
                    val index = current.indexOfFirst { it.host == printer.host && it.port == printer.port }
                    if (index >= 0) {
                        current[index] = printer
                    } else {
                        current.add(printer)
                    }
                    _discoveredPrinters.value = current
                }
        }
    }

    fun stopDiscovery() {
        discoveryJob?.cancel()
        discoveryJob = null
        _isDiscovering.value = false
    }

    fun selectDiscoveredPrinter(printer: DiscoveredPrinter) {
        _targetHost.value = printer.host
        _targetPort.value = printer.port
        _paperWidthMm.value = printer.paperWidthMm
        connect(printer.host, printer.port)
    }

    // --- Cart Mutations ---

    fun addToCart(product: ProductItem) {
        val current = _cartState.value.items.toMutableList()
        val index = current.indexOfFirst { it.product.id == product.id }
        if (index >= 0) {
            val existing = current[index]
            current[index] = existing.copy(quantity = existing.quantity + 1)
        } else {
            current.add(CartItem(product, 1))
        }
        _cartState.value = CartState(current)
    }

    fun updateQuantity(productId: String, delta: Int) {
        val current = _cartState.value.items.toMutableList()
        val index = current.indexOfFirst { it.product.id == productId }
        if (index >= 0) {
            val item = current[index]
            val newQty = item.quantity + delta
            if (newQty <= 0) {
                current.removeAt(index)
            } else {
                current[index] = item.copy(quantity = newQty)
            }
            _cartState.value = CartState(current)
        }
    }

    fun removeFromCart(productId: String) {
        val current = _cartState.value.items.filterNot { it.product.id == productId }
        _cartState.value = CartState(current)
    }

    fun clearCart() {
        _cartState.value = CartState()
    }

    // --- Print & Hardware Execution ---

    fun printCurrentOrder() {
        val cart = _cartState.value
        if (cart.isEmpty) {
            _feedbackMessage.value = "Giỏ hàng đang trống! Vui lòng chọn món trước khi in."
            return
        }

        val printer = activePrinter
        if (printer == null || _connectionState.value !is ConnectionState.Connected) {
            _feedbackMessage.value = "Chưa kết nối máy in! Vui lòng kết nối tới cổng 9100."
            return
        }

        viewModelScope.launch {
            _isPrinting.value = true
            try {
                val is58 = _paperWidthMm.value == 58
                val result = printer.print {
                    ReceiptGenerator.buildCoffeeReceipt(this, cart, is58mm = is58)
                }
                when (result) {
                    is PrintResult.Success -> {
                        _feedbackMessage.value = "In hóa đơn thành công (${result.bytesSent} bytes)!"
                        clearCart()
                    }
                    is PrintResult.Failure -> {
                        _feedbackMessage.value = "In thất bại: ${result.error.localizedMessage ?: "Lỗi kết nối"}"
                    }
                }
            } catch (e: Exception) {
                _feedbackMessage.value = "Lỗi in ấn: ${e.localizedMessage ?: "Ngoại lệ không xác định"}"
            } finally {
                _isPrinting.value = false
            }
        }
    }

    fun printQuickDiagnostic(is58mm: Boolean) {
        val printer = activePrinter
        if (printer == null || _connectionState.value !is ConnectionState.Connected) {
            _feedbackMessage.value = "Chưa kết nối máy in! Vui lòng kết nối trước."
            return
        }

        viewModelScope.launch {
            _isPrinting.value = true
            try {
                val result = printer.print {
                    ReceiptGenerator.buildQuickTestReceipt(this, is58mm)
                }
                when (result) {
                    is PrintResult.Success -> {
                        val widthStr = if (is58mm) "58mm" else "80mm"
                        _feedbackMessage.value = "In test $widthStr thành công (${result.bytesSent} bytes)!"
                    }
                    is PrintResult.Failure -> {
                        _feedbackMessage.value = "In test thất bại: ${result.error.localizedMessage}"
                    }
                }
            } catch (e: Exception) {
                _feedbackMessage.value = "Lỗi in: ${e.localizedMessage}"
            } finally {
                _isPrinting.value = false
            }
        }
    }

    fun pulseSolenoid() {
        val printer = activePrinter
        if (printer == null || _connectionState.value !is ConnectionState.Connected) {
            _feedbackMessage.value = "Chưa kết nối máy in để kích két tiền!"
            return
        }

        viewModelScope.launch {
            try {
                val result = printer.print {
                    ReceiptGenerator.buildSolenoidPulse(this)
                }
                if (result is PrintResult.Success) {
                    _feedbackMessage.value = "Đã kích xung mở két tiền (ESC p)!"
                } else if (result is PrintResult.Failure) {
                    _feedbackMessage.value = "Kích két tiền thất bại: ${result.error.localizedMessage}"
                }
            } catch (e: Exception) {
                _feedbackMessage.value = "Lỗi: ${e.localizedMessage}"
            }
        }
    }

    fun pollHardwareStatus() {
        val printer = activePrinter
        if (printer == null || _connectionState.value !is ConnectionState.Connected) {
            _feedbackMessage.value = "Chưa kết nối máy in để kiểm tra DLE EOT!"
            return
        }

        viewModelScope.launch {
            try {
                val paperStatus = printer.queryStatus(StatusQueryType.PAPER_SENSOR_STATUS)
                _hardwarePollStatus.value = paperStatus
                val paperText = if (paperStatus.paperOut) "HẾT GIẤY" else if (paperStatus.paperNearEnd) "SẮP HẾT GIẤY" else "GIẤY ĐẦY"
                val coverText = if (paperStatus.coverOpen) "NẮP MỞ" else "NẮP ĐÓNG"
                _feedbackMessage.value = "DLE EOT Telemetry: [$paperText] | [$coverText]"
            } catch (e: Exception) {
                _feedbackMessage.value = "Thăm dò DLE EOT thất bại: ${e.localizedMessage}"
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        disconnect()
        stopDiscovery()
    }
}
