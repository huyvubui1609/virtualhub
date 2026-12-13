package com.virtualhub.sample.pos.ui.components

import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.virtualhub.sdk.api.ConnectionState
import com.virtualhub.sdk.discovery.DiscoveredPrinter
import com.virtualhub.sample.pos.ui.theme.AmberCoffee
import com.virtualhub.sample.pos.ui.theme.CrimsonRed
import com.virtualhub.sample.pos.ui.theme.EmeraldGreen
import com.virtualhub.sample.pos.ui.theme.ObsidianCard
import com.virtualhub.sample.pos.ui.theme.ObsidianOutline
import com.virtualhub.sample.pos.ui.theme.ObsidianSurface
import com.virtualhub.sample.pos.ui.theme.TextHighContrast
import com.virtualhub.sample.pos.ui.theme.TextMuted

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ConnectionBanner(
    connectionState: ConnectionState,
    targetHost: String,
    targetPort: Int,
    discoveredPrinters: List<DiscoveredPrinter>,
    isDiscovering: Boolean,
    paperWidthMm: Int,
    onHostChange: (String) -> Unit,
    onPortChange: (Int) -> Unit,
    onPaperWidthChange: (Int) -> Unit,
    onConnect: (String, Int) -> Unit,
    onDisconnect: () -> Unit,
    onRefreshDiscovery: () -> Unit,
    onSelectDiscovered: (DiscoveredPrinter) -> Unit,
    modifier: Modifier = Modifier
) {
    var isExpanded by remember { mutableStateOf(false) }

    val isConnected = connectionState is ConnectionState.Connected
    val isConnecting = connectionState is ConnectionState.Connecting || connectionState is ConnectionState.Reconnecting

    val (badgeColor, statusTitle, statusSubtitle) = when (connectionState) {
        is ConnectionState.Connected -> Triple(
            EmeraldGreen,
            "Đã kết nối máy in ảo",
            "${connectionState.host}:${connectionState.port}"
        )
        is ConnectionState.Connecting -> Triple(
            AmberCoffee,
            "Đang kết nối...",
            "$targetHost:$targetPort"
        )
        is ConnectionState.Reconnecting -> Triple(
            AmberCoffee,
            "Đang thử kết nối lại (lần ${connectionState.attempt})...",
            "$targetHost:$targetPort"
        )
        is ConnectionState.Error -> Triple(
            CrimsonRed,
            "Lỗi kết nối",
            connectionState.cause.localizedMessage ?: "Connection Refused"
        )
        is ConnectionState.Disconnected -> Triple(
            TextMuted,
            "Chưa kết nối máy in",
            "Mặc định gợi ý: $targetHost:$targetPort"
        )
    }

    Surface(
        color = ObsidianCard,
        shape = RoundedCornerShape(12.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, ObsidianOutline),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp)
        ) {
            // Main Telemetry Header Row
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    // Status Beacon
                    Box(
                        modifier = Modifier
                            .size(14.dp)
                            .clip(CircleShape)
                            .background(badgeColor)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Column {
                        Text(
                            text = statusTitle,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = TextHighContrast
                        )
                        Text(
                            text = statusSubtitle,
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = FontFamily.Monospace,
                            color = TextMuted
                        )
                    }
                }

                // Connect / Disconnect Action Button (Min 48dp touch target)
                if (isConnected) {
                    OutlinedButton(
                        onClick = onDisconnect,
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = CrimsonRed),
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                    ) {
                        Icon(Icons.Default.Close, contentDescription = "Ngắt kết nối", modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Ngắt kết nối", fontWeight = FontWeight.SemiBold)
                    }
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OutlinedButton(
                            onClick = { isExpanded = !isExpanded },
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                        ) {
                            Text(if (isExpanded) "Thu gọn" else "Cấu hình IP", color = TextHighContrast)
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Button(
                            onClick = { onConnect(targetHost, targetPort) },
                            enabled = !isConnecting,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = EmeraldGreen,
                                contentColor = Color.White
                            ),
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                        ) {
                            if (isConnecting) {
                                CircularProgressIndicator(
                                    color = Color.White,
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Đang nối...")
                            } else {
                                Icon(Icons.Default.CheckCircle, contentDescription = "Kết nối", modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Kết nối", fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }

            // Paper Roll Width Selector
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "Khổ giấy nhiệt:",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextMuted
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    FilterChip(
                        selected = paperWidthMm == 80,
                        onClick = { onPaperWidthChange(80) },
                        label = { Text("80mm (576 dots)", fontWeight = FontWeight.SemiBold) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = AmberCoffee,
                            selectedLabelColor = Color.Black
                        ),
                        modifier = Modifier.defaultMinSize(minHeight = 44.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    FilterChip(
                        selected = paperWidthMm == 58,
                        onClick = { onPaperWidthChange(58) },
                        label = { Text("58mm (384 dots)", fontWeight = FontWeight.SemiBold) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = AmberCoffee,
                            selectedLabelColor = Color.Black
                        ),
                        modifier = Modifier.defaultMinSize(minHeight = 44.dp)
                    )
                }

                if (!isConnected) {
                    IconButton(
                        onClick = onRefreshDiscovery,
                        modifier = Modifier.size(48.dp)
                    ) {
                        if (isDiscovering) {
                            CircularProgressIndicator(
                                color = AmberCoffee,
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.dp
                            )
                        } else {
                            Icon(
                                Icons.Default.Refresh,
                                contentDescription = "Tìm kiếm mDNS",
                                tint = AmberCoffee
                            )
                        }
                    }
                }
            }

            // Expandable Manual Host/Port Input & Discovered Printers
            AnimatedVisibility(visible = isExpanded && !isConnected) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 12.dp)
                ) {
                    Text(
                        text = "Nhập IP & Cổng thủ công (Manual Connection):",
                        style = MaterialTheme.typography.labelSmall,
                        color = AmberCoffee
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedTextField(
                            value = targetHost,
                            onValueChange = onHostChange,
                            label = { Text("Host IP (e.g. 10.0.2.2 / 127.0.0.1)") },
                            singleLine = true,
                            modifier = Modifier.weight(2f),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = AmberCoffee,
                                unfocusedBorderColor = ObsidianOutline,
                                focusedTextColor = TextHighContrast,
                                unfocusedTextColor = TextHighContrast
                            )
                        )
                        OutlinedTextField(
                            value = targetPort.toString(),
                            onValueChange = { onPortChange(it.toIntOrNull() ?: 9100) },
                            label = { Text("Port (9100)") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.weight(1f),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = AmberCoffee,
                                unfocusedBorderColor = ObsidianOutline,
                                focusedTextColor = TextHighContrast,
                                unfocusedTextColor = TextHighContrast
                            )
                        )
                    }

                    // mDNS Discovered Printers List
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = "Máy in phát hiện qua mDNS Zeroconf (${discoveredPrinters.size}):",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextMuted
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    if (discoveredPrinters.isEmpty()) {
                        Text(
                            text = if (isDiscovering) "Đang tìm kiếm _escpos._tcp trên mạng..." else "Không thấy máy in nào. Bạn có thể nhấn icon reload hoặc nhập IP thủ công.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextMuted,
                            fontSize = 12.sp
                        )
                    } else {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            for (printer in discoveredPrinters) {
                                Surface(
                                    color = ObsidianSurface,
                                    shape = RoundedCornerShape(8.dp),
                                    border = androidx.compose.foundation.BorderStroke(1.dp, AmberCoffee),
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable { onSelectDiscovered(printer) }
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                                    ) {
                                        Icon(
                                            Icons.Default.Print,
                                            contentDescription = null,
                                            tint = AmberCoffee,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = "${printer.serviceName} (${printer.host}:${printer.port})",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = TextHighContrast,
                                            fontWeight = FontWeight.Medium
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
