package com.virtualhub.studio.ui

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.virtualhub.studio.canvas.PaperWidth
import com.virtualhub.studio.canvas.ThermalRollCanvas
import com.virtualhub.studio.server.StudioEngine
import kotlinx.coroutines.launch

/**
 * Professional Dark Obsidian Hardware Workbench.
 * Split-view dashboard integrating live Skia 2D thermal roll canvas, hardware telemetry,
 * cash drawer simulator, fault injector, and hex stream inspector.
 */
@Composable
fun StudioWorkbench(
    engine: StudioEngine,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(StudioColors.BackgroundDeep)
    ) {
        // Top Global Telemetry Bar
        TelemetryHeader(engine = engine)

        // Split View Body
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
        ) {
            // Left Hardware Workbench Sidebar
            WorkbenchSidebar(
                engine = engine,
                modifier = Modifier
                    .width(480.dp)
                    .fillMaxHeight()
                    .background(StudioColors.BackgroundSurface)
                    .border(width = 1.dp, color = StudioColors.PanelBorder)
            )

            // Right Canvas: Continuous Skia 2D Thermal Roll
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .background(StudioColors.BackgroundDeep)
                    .padding(16.dp)
            ) {
                ThermalRollCanvas(
                    rollModel = engine.rollModel,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
    }
}

@Composable
private fun TelemetryHeader(
    engine: StudioEngine
) {
    val state = engine.hardwareState
    val statusColor = when {
        state.coverOpen || state.paperOut || state.errorCondition -> StudioColors.StatusCrimson
        state.paperNearEnd || state.offline -> StudioColors.StatusAmber
        else -> StudioColors.StatusEmerald
    }

    val statusText = when {
        state.coverOpen -> "COVER OPEN"
        state.paperOut -> "PAPER OUT"
        state.offline -> "OFFLINE"
        state.paperNearEnd -> "PAPER NEAR END"
        else -> "ONLINE // READY"
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(56.dp)
            .background(StudioColors.BackgroundSurface)
            .border(width = 1.dp, color = StudioColors.PanelBorder)
            .padding(horizontal = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        // Brand & Status
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = "VIRTUALHUB",
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
                fontSize = 15.sp,
                color = StudioColors.TextPrimary,
                letterSpacing = 1.5.sp
            )
            Spacer(modifier = Modifier.width(12.dp))
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(4.dp))
                    .background(statusColor.copy(alpha = 0.2f))
                    .border(width = 1.dp, color = statusColor, shape = RoundedCornerShape(4.dp))
                    .padding(horizontal = 10.dp, vertical = 4.dp)
            ) {
                Text(
                    text = statusText,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 11.sp,
                    color = statusColor
                )
            }
        }

        // Live Port & Stream Telemetry
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            TelemetryTag(label = "TCP", value = ":${engine.tcpPort}")
            TelemetryTag(label = "WS", value = ":${engine.wsPort}/printer")
            TelemetryTag(label = "mDNS", value = "_escpos._tcp")
            TelemetryTag(label = "RX", value = "${engine.totalBytesCount} B")
            TelemetryTag(label = "CLIENT", value = engine.activeClientIp)
        }
    }
}

@Composable
private fun TelemetryTag(label: String, value: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = "$label: ",
            fontFamily = FontFamily.Monospace,
            fontSize = 12.sp,
            color = StudioColors.TextMuted
        )
        Text(
            text = value,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Medium,
            fontSize = 12.sp,
            color = StudioColors.TextPrimary
        )
    }
}

@Composable
private fun WorkbenchSidebar(
    engine: StudioEngine,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Section 1: Manual Controls
        PanelCard(title = "PERIPHERAL CONTROLS") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ActionButton(
                    text = "FEED",
                    onClick = { engine.feedPaper(3) },
                    modifier = Modifier.weight(1f)
                )
                ActionButton(
                    text = "CUT",
                    onClick = { engine.cutPaper(partial = false) },
                    modifier = Modifier.weight(1f)
                )
                ActionButton(
                    text = "CLEAR",
                    onClick = { engine.clearRoll() },
                    modifier = Modifier.weight(1f)
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val currentWidth = engine.rollModel.paperWidth
                ActionButton(
                    text = "WIDTH: ${if (currentWidth == PaperWidth.WIDTH_80MM) "80mm" else "58mm"}",
                    onClick = { engine.togglePaperWidth() },
                    modifier = Modifier.weight(1f)
                )

                val isMuted = engine.audioPipeline.isMuted
                ActionButton(
                    text = if (isMuted) "SOUND: MUTED" else "SOUND: PCM ON",
                    onClick = { engine.audioPipeline.isMuted = !isMuted },
                    modifier = Modifier.weight(1f)
                )
            }
        }

        // Section 2: Cash Drawer Solenoid Simulation
        PanelCard(title = "CASH DRAWER SIMULATOR (ESC p)") {
            val isOpen = engine.drawerController.isOpen
            val traySlideOffset by animateDpAsState(
                targetValue = if (isOpen) 28.dp else 0.dp,
                animationSpec = tween(durationMillis = 200)
            )

            Column {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(64.dp)
                        .background(StudioColors.DrawerSlot, shape = RoundedCornerShape(4.dp))
                        .border(1.dp, StudioColors.PanelBorderHighlight, RoundedCornerShape(4.dp))
                        .padding(horizontal = 8.dp, vertical = 6.dp)
                ) {
                    // Sliding Drawer Tray
                    Box(
                        modifier = Modifier
                            .offset(y = traySlideOffset)
                            .fillMaxWidth()
                            .height(48.dp)
                            .background(StudioColors.DrawerTray, shape = RoundedCornerShape(3.dp))
                            .border(1.dp, StudioColors.PanelBorder, RoundedCornerShape(3.dp))
                            .padding(horizontal = 12.dp),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = if (isOpen) "SOLENOID: KICKED (OPEN)" else "SOLENOID: LATCHED (CLOSED)",
                                fontFamily = FontFamily.Monospace,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (isOpen) StudioColors.StatusElectricBlue else StudioColors.TextSecondary
                            )
                            Text(
                                text = if (isOpen) "PIN 2 / BIT 2 = 1" else "PIN 2 / BIT 2 = 0",
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.sp,
                                color = StudioColors.TextMuted
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                ActionButton(
                    text = if (isOpen) "CLOSE CASH DRAWER" else "TRIGGER SOLENOID KICK",
                    onClick = { engine.drawerController.toggle() },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        // Section 3: Hardware Fault Injector
        PanelCard(title = "HARDWARE FAULT INJECTOR") {
            val state = engine.hardwareState

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ToggleChip(
                    text = "COVER OPEN",
                    isActive = state.coverOpen,
                    activeColor = StudioColors.StatusCrimson,
                    onToggle = { engine.setCoverOpen(!state.coverOpen) },
                    modifier = Modifier.weight(1f)
                )
                ToggleChip(
                    text = "PAPER OUT",
                    isActive = state.paperOut,
                    activeColor = StudioColors.StatusCrimson,
                    onToggle = { engine.setPaperOut(!state.paperOut) },
                    modifier = Modifier.weight(1f)
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ToggleChip(
                    text = "PAPER NEAR-END",
                    isActive = state.paperNearEnd,
                    activeColor = StudioColors.StatusAmber,
                    onToggle = { engine.setPaperNearEnd(!state.paperNearEnd) },
                    modifier = Modifier.weight(1f)
                )
                ToggleChip(
                    text = "OFFLINE",
                    isActive = state.offline,
                    activeColor = StudioColors.StatusAmber,
                    onToggle = { engine.setOffline(!state.offline) },
                    modifier = Modifier.weight(1f)
                )
            }
        }

        // Section 4: Live Hex Stream Inspector
        PanelCard(
            title = "HEX STREAM INSPECTOR",
            action = {
                Text(
                    text = "CLEAR",
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                    color = StudioColors.StatusElectricBlue,
                    modifier = Modifier
                        .clickable { engine.clearHexLogs() }
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                )
            },
            modifier = Modifier.weight(1f)
        ) {
            val listState = rememberLazyListState()
            val coroutineScope = rememberCoroutineScope()

            LaunchedEffect(engine.hexLogs.size) {
                if (engine.hexLogs.isNotEmpty()) {
                    coroutineScope.launch {
                        listState.animateScrollToItem(engine.hexLogs.size - 1)
                    }
                }
            }

            if (engine.hexLogs.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(16.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Awaiting byte stream on :9100 / :9101...",
                        fontFamily = FontFamily.Monospace,
                        fontSize = 12.sp,
                        color = StudioColors.TextMuted
                    )
                }
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxSize()
                        .background(StudioColors.BackgroundDeep, shape = RoundedCornerShape(4.dp))
                        .padding(8.dp)
                ) {
                    items(engine.hexLogs) { line ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 1.dp)
                        ) {
                            Text(
                                text = String.format("%06X: ", line.offset),
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.sp,
                                color = StudioColors.HexOffset
                            )
                            Text(
                                text = line.hexString,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.sp,
                                color = StudioColors.HexByte,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = " | ${line.asciiString} |",
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.sp,
                                color = StudioColors.HexAscii
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PanelCard(
    title: String,
    action: (@Composable () -> Unit)? = null,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(StudioColors.PanelSurface, shape = RoundedCornerShape(6.dp))
            .border(width = 1.dp, color = StudioColors.PanelBorder, shape = RoundedCornerShape(6.dp))
            .padding(14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = title,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
                fontSize = 11.sp,
                color = StudioColors.TextSecondary,
                letterSpacing = 1.sp
            )
            action?.invoke()
        }
        Spacer(modifier = Modifier.height(12.dp))
        content()
    }
}

@Composable
private fun ActionButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .height(44.dp) // Strictly >= 44px
            .clip(RoundedCornerShape(4.dp))
            .background(StudioColors.BackgroundSurface)
            .border(1.dp, StudioColors.PanelBorderHighlight, RoundedCornerShape(4.dp))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.SemiBold,
            fontSize = 12.sp,
            color = StudioColors.TextPrimary
        )
    }
}

@Composable
private fun ToggleChip(
    text: String,
    isActive: Boolean,
    activeColor: Color,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier
) {
    val bgColor = if (isActive) activeColor.copy(alpha = 0.2f) else StudioColors.BackgroundSurface
    val borderColor = if (isActive) activeColor else StudioColors.PanelBorder
    val textColor = if (isActive) activeColor else StudioColors.TextSecondary

    Box(
        modifier = modifier
            .height(44.dp) // Strictly >= 44px
            .clip(RoundedCornerShape(4.dp))
            .background(bgColor)
            .border(1.dp, borderColor, RoundedCornerShape(4.dp))
            .clickable(onClick = onToggle),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.SemiBold,
            fontSize = 11.sp,
            color = textColor
        )
    }
}
