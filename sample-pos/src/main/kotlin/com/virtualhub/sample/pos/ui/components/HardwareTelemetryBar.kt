package com.virtualhub.sample.pos.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ElectricBolt
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.Sensors
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ElevatedButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.virtualhub.sdk.api.HardwareStatus
import com.virtualhub.sdk.api.PrinterStatus
import com.virtualhub.sample.pos.ui.theme.AmberCoffee
import com.virtualhub.sample.pos.ui.theme.CrimsonRed
import com.virtualhub.sample.pos.ui.theme.ElectricBlue
import com.virtualhub.sample.pos.ui.theme.EmeraldGreen
import com.virtualhub.sample.pos.ui.theme.ObsidianCard
import com.virtualhub.sample.pos.ui.theme.ObsidianOutline
import com.virtualhub.sample.pos.ui.theme.ObsidianSurface
import com.virtualhub.sample.pos.ui.theme.TextHighContrast
import com.virtualhub.sample.pos.ui.theme.TextMuted

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HardwareTelemetryBar(
    printerStatus: PrinterStatus,
    pollStatus: HardwareStatus?,
    isConnected: Boolean,
    isPrinting: Boolean,
    onPrint58mm: () -> Unit,
    onPrint80mm: () -> Unit,
    onPulseSolenoid: () -> Unit,
    onPollStatus: () -> Unit,
    modifier: Modifier = Modifier
) {
    // Resolve status priorities (live telemetry vs polled status)
    val paperOut = pollStatus?.paperOut ?: printerStatus.paperOut
    val paperNearEnd = pollStatus?.paperNearEnd ?: printerStatus.paperNearEnd
    val coverOpen = pollStatus?.coverOpen ?: printerStatus.coverOpen
    val drawerOpen = pollStatus?.drawerOpen ?: printerStatus.drawerOpen

    Surface(
        color = ObsidianCard,
        shape = RoundedCornerShape(12.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, ObsidianOutline),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp)
        ) {
            // Title & Status Badges
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "HARDWARE TELEMETRY & GIÁM SÁT",
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    color = AmberCoffee
                )

                if (isPrinting) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(ElectricBlue)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "ĐANG TRUYỀN DỮ LIỆU...",
                            style = MaterialTheme.typography.labelSmall,
                            color = ElectricBlue,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Hardware Indicator Badges Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // Paper Status Badge
                StatusPill(
                    label = "Giấy nhiệt",
                    statusText = when {
                        !isConnected -> "Không rõ"
                        paperOut -> "HẾT GIẤY"
                        paperNearEnd -> "Sắp hết"
                        else -> "Sẵn sàng"
                    },
                    statusColor = when {
                        !isConnected -> TextMuted
                        paperOut -> CrimsonRed
                        paperNearEnd -> AmberCoffee
                        else -> EmeraldGreen
                    },
                    modifier = Modifier.weight(1f)
                )

                // Cover Status Badge
                StatusPill(
                    label = "Nắp máy in",
                    statusText = when {
                        !isConnected -> "Không rõ"
                        coverOpen -> "NẮP MỞ"
                        else -> "Đóng"
                    },
                    statusColor = when {
                        !isConnected -> TextMuted
                        coverOpen -> CrimsonRed
                        else -> EmeraldGreen
                    },
                    modifier = Modifier.weight(1f)
                )

                // Cash Drawer Solenoid Badge
                StatusPill(
                    label = "Két tiền",
                    statusText = when {
                        !isConnected -> "Không rõ"
                        drawerOpen -> "Đang Mở"
                        else -> "Đang Đóng"
                    },
                    statusColor = when {
                        !isConnected -> TextMuted
                        drawerOpen -> AmberCoffee
                        else -> EmeraldGreen
                    },
                    modifier = Modifier.weight(1f)
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Quick Diagnostic Actions
            Text(
                text = "Thao tác phần cứng nhanh (Quick Actions):",
                style = MaterialTheme.typography.labelSmall,
                color = TextMuted
            )
            Spacer(modifier = Modifier.height(6.dp))

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                // 58mm Test
                OutlinedButton(
                    onClick = onPrint58mm,
                    enabled = isConnected && !isPrinting,
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                ) {
                    Icon(Icons.Default.Print, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("In 58mm (384 dots)", color = TextHighContrast)
                }

                // 80mm Test
                OutlinedButton(
                    onClick = onPrint80mm,
                    enabled = isConnected && !isPrinting,
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                ) {
                    Icon(Icons.Default.Print, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("In 80mm (576 dots)", color = TextHighContrast)
                }

                // Solenoid Kick
                OutlinedButton(
                    onClick = onPulseSolenoid,
                    enabled = isConnected && !isPrinting,
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                ) {
                    Icon(Icons.Default.ElectricBolt, contentDescription = null, tint = AmberCoffee, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Mở Két (Solenoid)", color = AmberCoffee)
                }

                // DLE EOT Status Query
                OutlinedButton(
                    onClick = onPollStatus,
                    enabled = isConnected && !isPrinting,
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                ) {
                    Icon(Icons.Default.Sensors, contentDescription = null, tint = ElectricBlue, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Kiểm tra DLE EOT", color = ElectricBlue)
                }
            }
        }
    }
}

@Composable
private fun StatusPill(
    label: String,
    statusText: String,
    statusColor: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        color = ObsidianSurface,
        shape = RoundedCornerShape(8.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, ObsidianOutline),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                fontSize = 11.sp,
                color = TextMuted
            )
            Spacer(modifier = Modifier.height(4.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(statusColor)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = statusText,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Bold,
                    color = statusColor
                )
            }
        }
    }
}
