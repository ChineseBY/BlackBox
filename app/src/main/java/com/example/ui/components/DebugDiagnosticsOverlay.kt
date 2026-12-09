package com.example.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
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
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.domain.AppLogHub
import com.example.domain.HardwareCapabilitiesReport
import com.example.domain.LogLevel
import com.example.ui.theme.AmberSecondary
import com.example.ui.theme.CyanContainer
import com.example.ui.theme.CyanPrimary
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.HairlineStrong
import com.example.ui.theme.HealthyGreen
import com.example.ui.theme.HealthyGreenBg
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.RecordingRed
import com.example.ui.theme.SurfaceBase
import com.example.ui.theme.SurfaceElevated
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.WarningOrange
import kotlin.math.roundToInt

/**
 * Draggable bottom-left floating debug ball that opens the System Log & Hardware Capabilities inspector.
 */
@Composable
fun FloatingDebugBall(
    hasErrors: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    var offsetX by remember { mutableFloatStateOf(0f) }
    var offsetY by remember { mutableFloatStateOf(0f) }

    Box(
        modifier = modifier
            .offset { IntOffset(offsetX.roundToInt(), offsetY.roundToInt()) }
            .pointerInput(Unit) {
                detectDragGestures { change, dragAmount ->
                    change.consume()
                    offsetX = (offsetX + dragAmount.x).coerceIn(-20f, 360f)
                    offsetY = (offsetY + dragAmount.y).coerceIn(-500f, 40f)
                }
            }
    ) {
        Surface(
            onClick = onClick,
            shape = CircleShape,
            color = SurfaceElevated.copy(alpha = 0.94f),
            border = BorderStroke(1.5.dp, if (hasErrors) RecordingRed else CyanPrimary.copy(alpha = 0.7f)),
            shadowElevation = 6.dp,
            modifier = Modifier
                .size(52.dp)
                .testTag("fab_debug_console")
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Filled.BugReport,
                    contentDescription = "打开系统日志与硬件调试面板",
                    tint = if (hasErrors) RecordingRed else CyanPrimary,
                    modifier = Modifier.size(24.dp)
                )
                if (hasErrors) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(10.dp)
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(RecordingRed)
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DebugDiagnosticsDialog(
    hardwareReport: HardwareCapabilitiesReport,
    onRefreshHardware: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val logs by AppLogHub.logs.collectAsStateWithLifecycle()
    var activeTab by remember { mutableIntStateOf(0) } // 0 = Hardware Capabilities, 1 = Live Logs
    var tagFilter by remember { mutableStateOf("ALL") }

    val filteredLogs = remember(logs, tagFilter) {
        if (tagFilter == "ALL") logs else logs.filter { it.tag == tagFilter }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .fillMaxHeight(0.86f)
                .testTag("debug_diagnostics_dialog"),
            shape = MaterialTheme.shapes.large,
            color = SurfaceBase,
            border = BorderStroke(1.dp, HairlineStrong)
        ) {
            Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "系统日志与硬件支持 Debug",
                            style = MaterialTheme.typography.titleLarge,
                            color = TextPrimary
                        )
                        Text(
                            text = "${hardwareReport.deviceSummary} · ${hardwareReport.androidVersion}",
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = MonoFontFamily,
                            color = TextSecondary
                        )
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("btn_close_debug_dialog")
                    ) {
                        Icon(Icons.Filled.Close, contentDescription = "关闭调试面板", tint = TextPrimary)
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Tab selector + action buttons
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = activeTab == 0,
                            onClick = { activeTab = 0 },
                            label = { Text("硬件支持范围") },
                            modifier = Modifier.testTag("tab_debug_hardware"),
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = CyanContainer,
                                selectedLabelColor = CyanPrimary
                            )
                        )
                        FilterChip(
                            selected = activeTab == 1,
                            onClick = { activeTab = 1 },
                            label = { Text("系统实时日志 (${logs.size})") },
                            modifier = Modifier.testTag("tab_debug_logs"),
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = CyanContainer,
                                selectedLabelColor = CyanPrimary
                            )
                        )
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (activeTab == 0) {
                            OutlinedButton(
                                onClick = {
                                    onRefreshHardware()
                                    Toast.makeText(context, "已重新探测硬件支持范围", Toast.LENGTH_SHORT).show()
                                },
                                border = BorderStroke(1.dp, HairlineBorder)
                            ) {
                                Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("刷新")
                            }
                            OutlinedButton(
                                onClick = {
                                    copyToClipboard(context, "QuietGuard Hardware Report", hardwareReport.toPlainText())
                                },
                                border = BorderStroke(1.dp, HairlineBorder)
                            ) {
                                Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("复制报告")
                            }
                        } else {
                            OutlinedButton(
                                onClick = {
                                    copyToClipboard(context, "QuietGuard System Logs", AppLogHub.exportText())
                                },
                                border = BorderStroke(1.dp, HairlineBorder)
                            ) {
                                Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("复制")
                            }
                            OutlinedButton(
                                onClick = { AppLogHub.clear() },
                                border = BorderStroke(1.dp, HairlineBorder)
                            ) {
                                Icon(Icons.Filled.DeleteSweep, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("清空")
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))
                HorizontalDivider(color = HairlineBorder)
                Spacer(modifier = Modifier.height(10.dp))

                if (activeTab == 0) {
                    HardwareReportView(
                        report = hardwareReport,
                        modifier = Modifier.weight(1f)
                    )
                } else {
                    Column(modifier = Modifier.weight(1f)) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.padding(bottom = 8.dp)
                        ) {
                            listOf("ALL" to "全部", "CAM" to "视频", "AUD" to "音频", "SVC" to "服务", "QUOTA" to "存储").forEach { (key, label) ->
                                FilterChip(
                                    selected = tagFilter == key,
                                    onClick = { tagFilter = key },
                                    label = { Text(label, style = MaterialTheme.typography.labelSmall) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = CyanContainer,
                                        selectedLabelColor = CyanPrimary
                                    )
                                )
                            }
                        }

                        if (filteredLogs.isEmpty()) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .clip(MaterialTheme.shapes.small)
                                    .background(ObsidianBg),
                                contentAlignment = Alignment.Center
                            ) {
                                Text("暂无系统日志（启动录制或切换设置后会实时记录）", style = MaterialTheme.typography.bodySmall, color = TextMuted)
                            }
                        } else {
                            LazyColumn(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .clip(MaterialTheme.shapes.small)
                                    .background(ObsidianBg)
                                    .padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                items(filteredLogs, key = { it.id }) { entry ->
                                    val levelColor = when (entry.level) {
                                        LogLevel.ERROR -> RecordingRed
                                        LogLevel.WARN -> WarningOrange
                                        LogLevel.INFO -> CyanPrimary
                                        LogLevel.DEBUG -> TextMuted
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.Top
                                    ) {
                                        Text(
                                            text = "${entry.timestamp} [${entry.level.short}/${entry.tag}] ",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontFamily = MonoFontFamily,
                                            color = levelColor
                                        )
                                        Text(
                                            text = entry.message,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontFamily = MonoFontFamily,
                                            color = TextPrimary,
                                            modifier = Modifier.weight(1f)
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HardwareReportView(
    report: HardwareCapabilitiesReport,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("Camera2 摄像头支持范围", style = MaterialTheme.typography.titleMedium, color = CyanPrimary)
        if (report.cameras.isEmpty()) {
            Text(
                text = "未探测到摄像头（请先在监控台授予相机权限后再点「刷新」）。",
                style = MaterialTheme.typography.bodySmall,
                color = WarningOrange
            )
        } else {
            report.cameras.forEach { cam ->
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = ObsidianBg,
                    border = BorderStroke(1.dp, HairlineBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Camera #${cam.cameraId} · ${cam.lensLabel}",
                                style = MaterialTheme.typography.titleSmall,
                                color = TextPrimary
                            )
                            StatusPill(
                                label = "Level: ${cam.hardwareLevel} · ${cam.sensorOrientation}°",
                                dotColor = HealthyGreen,
                                backgroundColor = HealthyGreenBg
                            )
                        }

                        Text(
                            text = "支持的 AE 帧率范围（${cam.fpsRanges.size} 档）：",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextSecondary
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            cam.fpsRanges.forEach { r ->
                                MiniSpecBadge("[${r.lower}–${r.upper} fps]", AmberSecondary)
                            }
                        }

                        Text(
                            text = "支持 MediaRecorder 录像分辨率（共 ${cam.videoSizes.size} 档）：",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextSecondary
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            cam.videoSizes.forEach { s ->
                                MiniSpecBadge("${s.width}×${s.height}", CyanPrimary)
                            }
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(4.dp))
        Text("MediaCodec 硬件/软件编码器支持范围", style = MaterialTheme.typography.titleMedium, color = AmberSecondary)
        report.codecs.forEach { c ->
            Surface(
                shape = MaterialTheme.shapes.small,
                color = ObsidianBg,
                border = BorderStroke(1.dp, HairlineBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "${c.mimeType} · ${c.codecName}",
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = MonoFontFamily,
                            color = TextPrimary,
                            modifier = Modifier.weight(1f)
                        )
                        MiniSpecBadge(
                            text = if (c.isHardwareAccelerated) "硬件加速" else "软件编码",
                            color = if (c.isHardwareAccelerated) HealthyGreen else TextMuted
                        )
                    }
                    Text(
                        text = c.detail,
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = MonoFontFamily,
                        color = TextSecondary
                    )
                }
            }
        }
    }
}

@Composable
private fun MiniSpecBadge(text: String, color: androidx.compose.ui.graphics.Color) {
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = SurfaceElevated,
        border = BorderStroke(1.dp, color.copy(alpha = 0.35f))
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            fontFamily = MonoFontFamily,
            color = color,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        )
    }
}

private fun copyToClipboard(context: Context, label: String, text: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    cm.setPrimaryClip(ClipData.newPlainText(label, text))
    Toast.makeText(context, "已复制到剪贴板", Toast.LENGTH_SHORT).show()
}
