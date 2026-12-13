package com.virtualhub.sample.pos.ui.pos

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.LocalCafe
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.virtualhub.sdk.api.ConnectionState
import com.virtualhub.sample.pos.data.CartItem
import com.virtualhub.sample.pos.data.CartState
import com.virtualhub.sample.pos.data.ProductItem
import com.virtualhub.sample.pos.data.SampleCatalog
import com.virtualhub.sample.pos.ui.components.ConnectionBanner
import com.virtualhub.sample.pos.ui.components.HardwareTelemetryBar
import com.virtualhub.sample.pos.ui.theme.AmberCoffee
import com.virtualhub.sample.pos.ui.theme.CrimsonRed
import com.virtualhub.sample.pos.ui.theme.ElectricBlue
import com.virtualhub.sample.pos.ui.theme.EmeraldGreen
import com.virtualhub.sample.pos.ui.theme.ObsidianBackground
import com.virtualhub.sample.pos.ui.theme.ObsidianCard
import com.virtualhub.sample.pos.ui.theme.ObsidianOutline
import com.virtualhub.sample.pos.ui.theme.ObsidianSurface
import com.virtualhub.sample.pos.ui.theme.TextDark
import com.virtualhub.sample.pos.ui.theme.TextHighContrast
import com.virtualhub.sample.pos.ui.theme.TextMuted
import com.virtualhub.sample.pos.viewmodel.PosViewModel

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PosScreen(
    viewModel: PosViewModel,
    modifier: Modifier = Modifier
) {
    val connectionState by viewModel.connectionState.collectAsState()
    val printerStatus by viewModel.printerStatus.collectAsState()
    val targetHost by viewModel.targetHost.collectAsState()
    val targetPort by viewModel.targetPort.collectAsState()
    val discoveredPrinters by viewModel.discoveredPrinters.collectAsState()
    val isDiscovering by viewModel.isDiscovering.collectAsState()
    val paperWidthMm by viewModel.paperWidthMm.collectAsState()
    val cartState by viewModel.cartState.collectAsState()
    val isPrinting by viewModel.isPrinting.collectAsState()
    val feedbackMessage by viewModel.feedbackMessage.collectAsState()
    val pollStatus by viewModel.hardwarePollStatus.collectAsState()

    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(feedbackMessage) {
        feedbackMessage?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.clearFeedback()
        }
    }

    var selectedCategory by remember { mutableStateOf("Tất cả") }
    val categories = remember { listOf("Tất cả", "Cà phê", "Trà trái cây", "Bánh ngọt") }

    val filteredProducts = remember(selectedCategory) {
        if (selectedCategory == "Tất cả") {
            SampleCatalog.products
        } else {
            SampleCatalog.products.filter { it.category == selectedCategory }
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        containerColor = ObsidianBackground,
        modifier = modifier.fillMaxSize()
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .padding(innerPadding)
                .fillMaxSize()
                .padding(16.dp)
        ) {
            // App Branding Bar
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 12.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Default.LocalCafe,
                        contentDescription = "POS Icon",
                        tint = AmberCoffee,
                        modifier = Modifier.size(28.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Column {
                        Text(
                            text = "VIRTUALHUB COFFEE POS",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = TextHighContrast
                        )
                        Text(
                            text = "Showcase & End-to-End Hardware Integration (Android API 24+)",
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextMuted,
                            fontSize = 12.sp
                        )
                    }
                }

                Surface(
                    color = ObsidianCard,
                    shape = RoundedCornerShape(8.dp),
                    border = androidx.compose.foundation.BorderStroke(1.dp, ObsidianOutline)
                ) {
                    Text(
                        text = "SDK v0.5.0",
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = FontFamily.Monospace,
                        color = AmberCoffee,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }

            // Connection & mDNS Banner
            ConnectionBanner(
                connectionState = connectionState,
                targetHost = targetHost,
                targetPort = targetPort,
                discoveredPrinters = discoveredPrinters,
                isDiscovering = isDiscovering,
                paperWidthMm = paperWidthMm,
                onHostChange = viewModel::setTargetHost,
                onPortChange = viewModel::setTargetPort,
                onPaperWidthChange = viewModel::setPaperWidthMm,
                onConnect = viewModel::connect,
                onDisconnect = viewModel::disconnect,
                onRefreshDiscovery = viewModel::startDiscovery,
                onSelectDiscovered = viewModel::selectDiscoveredPrinter
            )

            Spacer(modifier = Modifier.height(14.dp))

            // Two-Column Workbench Layout (Left: Catalog, Right: Cart & Hardware Telemetry)
            Row(
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                // --- LEFT COLUMN: Menu & Catalog ---
                Column(
                    modifier = Modifier
                        .weight(1.3f)
                        .fillMaxHeight()
                ) {
                    // Category Filter Chips
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 10.dp)
                    ) {
                        for (cat in categories) {
                            FilterChip(
                                selected = selectedCategory == cat,
                                onClick = { selectedCategory = cat },
                                label = { Text(cat, fontWeight = FontWeight.Medium) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = AmberCoffee,
                                    selectedLabelColor = TextDark,
                                    containerColor = ObsidianCard,
                                    labelColor = TextHighContrast
                                ),
                                modifier = Modifier.defaultMinSize(minHeight = 44.dp)
                            )
                        }
                    }

                    // Product Grid/List
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        items(filteredProducts, key = { it.id }) { product ->
                            ProductCard(
                                product = product,
                                onAddToCart = { viewModel.addToCart(product) }
                            )
                        }
                    }
                }

                // --- RIGHT COLUMN: Active Cart, Summary & Telemetry ---
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                ) {
                    CartPanel(
                        cart = cartState,
                        isConnected = connectionState is ConnectionState.Connected,
                        isPrinting = isPrinting,
                        paperWidthMm = paperWidthMm,
                        onIncrement = { viewModel.updateQuantity(it, 1) },
                        onDecrement = { viewModel.updateQuantity(it, -1) },
                        onRemove = viewModel::removeFromCart,
                        onClearCart = viewModel::clearCart,
                        onPrintOrder = viewModel::printCurrentOrder,
                        modifier = Modifier.weight(1f)
                    )

                    Spacer(modifier = Modifier.height(12.dp))

                    // Hardware Telemetry & Quick Diagnostic Actions
                    HardwareTelemetryBar(
                        printerStatus = printerStatus,
                        pollStatus = pollStatus,
                        isConnected = connectionState is ConnectionState.Connected,
                        isPrinting = isPrinting,
                        onPrint58mm = { viewModel.printQuickDiagnostic(is58mm = true) },
                        onPrint80mm = { viewModel.printQuickDiagnostic(is58mm = false) },
                        onPulseSolenoid = viewModel::pulseSolenoid,
                        onPollStatus = viewModel::pollHardwareStatus
                    )
                }
            }
        }
    }
}

@Composable
private fun ProductCard(
    product: ProductItem,
    onAddToCart: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        color = ObsidianCard,
        shape = RoundedCornerShape(10.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, ObsidianOutline),
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.padding(12.dp)
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = product.name,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = TextHighContrast
                )
                if (product.description.isNotEmpty()) {
                    Text(
                        text = product.description,
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextMuted,
                        fontSize = 12.sp
                    )
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = product.formattedPrice,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = AmberCoffee
                )
            }

            // Add button with touch target >= 48dp
            Button(
                onClick = onAddToCart,
                colors = ButtonDefaults.buttonColors(containerColor = ObsidianSurface),
                border = androidx.compose.foundation.BorderStroke(1.dp, AmberCoffee),
                modifier = Modifier
                    .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
            ) {
                Icon(Icons.Default.Add, contentDescription = "Thêm vào giỏ", tint = AmberCoffee)
                Spacer(modifier = Modifier.width(4.dp))
                Text("Thêm", color = AmberCoffee, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun CartPanel(
    cart: CartState,
    isConnected: Boolean,
    isPrinting: Boolean,
    paperWidthMm: Int,
    onIncrement: (String) -> Unit,
    onDecrement: (String) -> Unit,
    onRemove: (String) -> Unit,
    onClearCart: () -> Unit,
    onPrintOrder: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        color = ObsidianCard,
        shape = RoundedCornerShape(12.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, ObsidianOutline),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .padding(14.dp)
                .fillMaxSize()
        ) {
            // Cart Header
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Default.ShoppingCart,
                        contentDescription = null,
                        tint = AmberCoffee,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Đơn hàng (${cart.itemCount})",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = TextHighContrast
                    )
                }

                if (!cart.isEmpty) {
                    TextButton(onClick = onClearCart) {
                        Text("Xóa hết", color = CrimsonRed, fontSize = 12.sp)
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))
            HorizontalDivider(color = ObsidianOutline, thickness = 1.dp)
            Spacer(modifier = Modifier.height(8.dp))

            // Cart Items or Empty State
            if (cart.isEmpty) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            Icons.Default.ShoppingCart,
                            contentDescription = null,
                            tint = TextMuted,
                            modifier = Modifier.size(40.dp)
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "Giỏ hàng đang trống",
                            style = MaterialTheme.typography.bodyLarge,
                            color = TextMuted
                        )
                        Text(
                            text = "Vui lòng chọn món để tạo order",
                            style = MaterialTheme.typography.bodyMedium,
                            fontSize = 12.sp,
                            color = TextMuted
                        )
                    }
                }
            } else {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                ) {
                    items(cart.items, key = { it.product.id }) { item ->
                        CartItemRow(
                            item = item,
                            onIncrement = { onIncrement(item.product.id) },
                            onDecrement = { onDecrement(item.product.id) },
                            onRemove = { onRemove(item.product.id) }
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))
            HorizontalDivider(color = ObsidianOutline, thickness = 1.dp)
            Spacer(modifier = Modifier.height(8.dp))

            // Totals Breakdown
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Tạm tính:", style = MaterialTheme.typography.bodyMedium, color = TextMuted)
                    Text(cart.formattedSubtotal, style = MaterialTheme.typography.bodyMedium, color = TextHighContrast)
                }
                Row(
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("VAT (8%):", style = MaterialTheme.typography.bodyMedium, color = TextMuted)
                    Text(cart.formattedVat, style = MaterialTheme.typography.bodyMedium, color = TextHighContrast)
                }
                Spacer(modifier = Modifier.height(4.dp))
                Row(
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "TỔNG TIỀN:",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = TextHighContrast
                    )
                    Text(
                        text = cart.formattedTotal,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = AmberCoffee
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Main Checkout & Print Button (Min 48dp height)
            val canPrint = !cart.isEmpty && isConnected && !isPrinting
            Button(
                onClick = onPrintOrder,
                enabled = canPrint,
                colors = ButtonDefaults.buttonColors(
                    containerColor = AmberCoffee,
                    contentColor = TextDark,
                    disabledContainerColor = ObsidianSurface,
                    disabledContentColor = TextMuted
                ),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 52.dp)
            ) {
                if (isPrinting) {
                    CircularProgressIndicator(
                        color = TextDark,
                        modifier = Modifier.size(20.dp),
                        strokeWidth = 2.dp
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("ĐANG IN HÓA ĐƠN...", fontWeight = FontWeight.Bold)
                } else {
                    Icon(Icons.Default.Print, contentDescription = null, modifier = Modifier.size(20.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (!isConnected) "CHƯA NỐI MÁY IN" else "IN BILL & MỞ KÉT ($paperWidthMm mm)",
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp
                    )
                }
            }
        }
    }
}

@Composable
private fun CartItemRow(
    item: CartItem,
    onIncrement: () -> Unit,
    onDecrement: () -> Unit,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        color = ObsidianSurface,
        shape = RoundedCornerShape(8.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, ObsidianOutline),
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.padding(8.dp)
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.product.name,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = TextHighContrast
                )
                Text(
                    text = item.formattedItemTotal,
                    style = MaterialTheme.typography.bodyMedium,
                    color = AmberCoffee
                )
            }

            // Quantity stepper with >= 48dp touch targets
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = onDecrement,
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(
                        Icons.Default.Remove,
                        contentDescription = "Giảm số lượng",
                        tint = TextHighContrast,
                        modifier = Modifier.size(16.dp)
                    )
                }

                Text(
                    text = "${item.quantity}",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = TextHighContrast,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )

                IconButton(
                    onClick = onIncrement,
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(
                        Icons.Default.Add,
                        contentDescription = "Tăng số lượng",
                        tint = TextHighContrast,
                        modifier = Modifier.size(16.dp)
                    )
                }

                IconButton(
                    onClick = onRemove,
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(
                        Icons.Default.Delete,
                        contentDescription = "Xóa món",
                        tint = CrimsonRed,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}
