package com.virtualhub.sample.pos

import android.app.Application
import com.virtualhub.core.telemetry.StatusQueryType
import com.virtualhub.sdk.api.ConnectionState
import com.virtualhub.sdk.api.HardwareStatus
import com.virtualhub.sdk.api.PrintResult
import com.virtualhub.sdk.api.PrinterStatus
import com.virtualhub.sdk.api.ReceiptBuilder
import com.virtualhub.sdk.api.VirtualHubPrinter
import com.virtualhub.sdk.protocol.ReceiptBuilderImpl
import com.virtualhub.sample.pos.data.CartItem
import com.virtualhub.sample.pos.data.CartState
import com.virtualhub.sample.pos.data.ProductItem
import com.virtualhub.sample.pos.data.SampleCatalog
import com.virtualhub.sample.pos.receipt.ReceiptGenerator
import com.virtualhub.sample.pos.viewmodel.PosViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class FakePrinter : VirtualHubPrinter {
    val _connectionState = MutableStateFlow<ConnectionState>(ConnectionState.Connected("127.0.0.1", 9100))
    override val connectionState: StateFlow<ConnectionState> = _connectionState

    val _printerStatus = MutableStateFlow(PrinterStatus(isConnected = true, isOnline = true))
    override val printerStatus: StateFlow<PrinterStatus> = _printerStatus

    val printedByteBlocks = mutableListOf<ByteArray>()
    var queriedTypes = mutableListOf<StatusQueryType>()
    var isClosed = false

    override suspend fun print(block: ReceiptBuilder.() -> Unit): PrintResult {
        val builder = ReceiptBuilderImpl()
        builder.block()
        return printBytes(builder.build())
    }

    override suspend fun printBytes(bytes: ByteArray): PrintResult {
        printedByteBlocks.add(bytes)
        return PrintResult.Success(bytes.size)
    }

    override suspend fun queryStatus(type: StatusQueryType): HardwareStatus {
        queriedTypes.add(type)
        return HardwareStatus(
            isOffline = false,
            coverOpen = false,
            paperNearEnd = false,
            paperOut = false,
            drawerOpen = false
        )
    }

    override fun close() {
        isClosed = true
        _connectionState.value = ConnectionState.Disconnected
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class PosViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setup() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `test cart calculations for subtotal, VAT 8 percent and grand total`() {
        val coffee = ProductItem("CF-01", "Cà phê đen đá", 25_000L, "Cà phê")
        val milkCoffee = ProductItem("CF-02", "Cà phê sữa đá", 29_000L, "Cà phê")

        val cart = CartState(
            listOf(
                CartItem(coffee, 2),     // 50,000
                CartItem(milkCoffee, 1)  // 29,000
            )
        )

        assertEquals(3, cart.itemCount)
        assertFalse(cart.isEmpty)
        assertEquals(79_000L, cart.subtotalVnd)
        assertEquals(6_320L, cart.vatVnd) // 79,000 * 0.08 = 6,320
        assertEquals(85_320L, cart.totalVnd)
    }

    @Test
    fun `test ReceiptGenerator produces valid ESC POS byte stream for 58mm and 80mm`() {
        val coffee = ProductItem("CF-01", "Cà phê đen", 25_000L, "Cà phê")
        val cart = CartState(listOf(CartItem(coffee, 1)))

        // 80mm Receipt
        val builder80 = ReceiptBuilderImpl(defaultColumns = 48)
        ReceiptGenerator.buildCoffeeReceipt(builder80, cart, orderCode = "TEST-80", is58mm = false)
        val bytes80 = builder80.toByteArray()
        assertTrue(bytes80.isNotEmpty(), "80mm receipt bytecode should not be empty")

        // 58mm Receipt
        val builder58 = ReceiptBuilderImpl(defaultColumns = 32)
        ReceiptGenerator.buildCoffeeReceipt(builder58, cart, orderCode = "TEST-58", is58mm = true)
        val bytes58 = builder58.toByteArray()
        assertTrue(bytes58.isNotEmpty(), "58mm receipt bytecode should not be empty")

        // Diagnostic receipts
        val diagBuilder = ReceiptBuilderImpl()
        ReceiptGenerator.buildQuickTestReceipt(diagBuilder, is58mm = false)
        val diagBytes = diagBuilder.toByteArray()
        assertTrue(diagBytes.isNotEmpty())

        val solenoidBuilder = ReceiptBuilderImpl()
        ReceiptGenerator.buildSolenoidPulse(solenoidBuilder)
        val solenoidBytes = solenoidBuilder.toByteArray()
        assertTrue(solenoidBytes.isNotEmpty())
    }

    @Test
    fun `test PosViewModel cart mutations and printing lifecycle`() = runTest(testDispatcher) {
        val fakePrinter = FakePrinter()
        val app = Application()

        val viewModel = PosViewModel(
            application = app,
            discoveryManager = null,
            printerFactory = { _, _ -> fakePrinter }
        )

        // Add items
        val p1 = SampleCatalog.products[0]
        val p2 = SampleCatalog.products[1]

        viewModel.addToCart(p1)
        viewModel.addToCart(p2)
        viewModel.addToCart(p1) // p1 quantity becomes 2

        assertEquals(3, viewModel.cartState.value.itemCount)

        // Decrement p1
        viewModel.updateQuantity(p1.id, -1)
        assertEquals(2, viewModel.cartState.value.itemCount)

        // Connect to fake printer
        viewModel.connect("127.0.0.1", 9100)
        advanceUntilIdle()
        assertTrue(viewModel.connectionState.value is ConnectionState.Connected)

        // Print Order
        viewModel.printCurrentOrder()
        advanceUntilIdle()

        assertEquals(1, fakePrinter.printedByteBlocks.size)
        assertTrue(viewModel.cartState.value.isEmpty, "Cart should be cleared after successful print")
        assertNotNull(viewModel.feedbackMessage.value)

        // Quick diagnostics
        viewModel.printQuickDiagnostic(is58mm = true)
        advanceUntilIdle()
        assertEquals(2, fakePrinter.printedByteBlocks.size)

        // Solenoid pulse
        viewModel.pulseSolenoid()
        advanceUntilIdle()
        assertEquals(3, fakePrinter.printedByteBlocks.size)

        // Status query
        viewModel.pollHardwareStatus()
        advanceUntilIdle()
        assertEquals(1, fakePrinter.queriedTypes.size)

        // Disconnect
        viewModel.disconnect()
        assertTrue(fakePrinter.isClosed)
        assertTrue(viewModel.connectionState.value is ConnectionState.Disconnected)
    }
}
