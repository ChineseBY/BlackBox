package com.example.ui.screens

import android.Manifest
import android.content.Intent
import android.graphics.Matrix
import android.graphics.SurfaceTexture
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.view.Surface
import android.view.TextureView
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Flip
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RotateRight
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.SettingsApplications
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.R
import com.example.data.model.ScheduleWindow
import com.example.service.MonitoringRuntimeHub
import com.example.service.TrackRunState
import com.example.ui.components.ConsoleCard
import com.example.ui.components.DualStorageBar
import com.example.ui.components.MetricCell
import com.example.ui.components.StatusPill
import com.example.ui.components.formatBytes
import com.example.ui.theme.AmberContainer
import com.example.ui.theme.AmberSecondary
import com.example.ui.theme.CyanContainer
import com.example.ui.theme.CyanOnPrimary
import com.example.ui.theme.CyanPrimary
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.HealthyGreen
import com.example.ui.theme.HealthyGreenBg
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.RecordingRed
import com.example.ui.theme.RecordingRedBg
import com.example.ui.theme.SurfaceElevated
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.WarningOrange
import com.example.ui.theme.WarningOrangeBg
import com.example.ui.viewmodel.MonitorUiState
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun ConsoleScreen(
    uiState: MonitorUiState,
    onStartMonitoring: () -> Unit,
    onStopMonitoring: () -> Unit,
    onForceRollover: () -> Unit,
    onToggleLocalPreview: () -> Unit,
    onRotatePreview: () -> Unit,
    onToggleMirrorPreview: () -> Unit,
    onEnterBlackStandby: () -> Unit,
    onPermissionsUpdated: () -> Unit,
    onOpenSettingsTab: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var liveClock by remember { mutableStateOf(formatLiveClock()) }
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }

    LaunchedEffect(Unit) {
        while (true) {
            nowMs = System.currentTimeMillis()
            liveClock = formatLiveClock()
            delay(1_000)
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        onPermissionsUpdated()
    }

    val requestCorePermissions = {
        val perms = buildList {
            add(Manifest.permission.CAMERA)
            add(Manifest.permission.RECORD_AUDIO)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                add(Manifest.permission.POST_NOTIFICATIONS)
            }
        }.toTypedArray()
        permissionLauncher.launch(perms)
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 20.dp, vertical = 16.dp)
    ) {
        val isWide = maxWidth >= 720.dp
        val rt = uiState.runtime

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Top Header Bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = stringResource(R.string.console_title),
                            style = MaterialTheme.typography.headlineSmall,
                            color = TextPrimary
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        StatusPill(
                            label = if (rt.isServiceRunning) "REC · $liveClock" else liveClock,
                            dotColor = if (rt.isServiceRunning) RecordingRed else CyanPrimary,
                            backgroundColor = if (rt.isServiceRunning) RecordingRedBg else SurfaceElevated
                        )
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    val uptimeText = if (rt.isServiceRunning && rt.startedAtMs > 0L) {
                        "后台值守已运行 ${formatDurationCompact(nowMs - rt.startedAtMs)} · 本轮已落盘 ${rt.completedSegmentsSinceStart} 段"
                    } else {
                        stringResource(R.string.console_subtitle_idle)
                    }
                    Text(
                        text = uptimeText,
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = {
                            if (rt.isServiceRunning) {
                                onStopMonitoring()
                            } else if (!uiState.telemetry.allCorePermissionsGranted) {
                                requestCorePermissions()
                            } else {
                                onStartMonitoring()
                            }
                        },
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("btn_toggle_monitoring"),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (rt.isServiceRunning) RecordingRed else CyanPrimary,
                            contentColor = if (rt.isServiceRunning) TextPrimary else CyanOnPrimary
                        )
                    ) {
                        Icon(
                            imageVector = if (rt.isServiceRunning) Icons.Filled.Stop else Icons.Filled.PlayArrow,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (rt.isServiceRunning)
                                stringResource(R.string.console_stop_monitoring)
                            else
                                stringResource(R.string.console_start_monitoring)
                        )
                    }

                    FilledTonalButton(
                        onClick = onEnterBlackStandby,
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("btn_enter_black_standby"),
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = SurfaceElevated,
                            contentColor = TextPrimary
                        )
                    ) {
                        Icon(
                            imageVector = Icons.Filled.DarkMode,
                            contentDescription = stringResource(R.string.console_black_standby),
                            tint = CyanPrimary,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.console_black_standby))
                    }
                }
            }

            // Permission Banner if any core permission missing
            if (!uiState.telemetry.allCorePermissionsGranted) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.medium,
                    color = WarningOrangeBg,
                    border = BorderStroke(1.dp, WarningOrange.copy(alpha = 0.5f))
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.WarningAmber,
                                contentDescription = null,
                                tint = WarningOrange
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column {
                                Text(
                                    text = stringResource(R.string.console_permissions_banner),
                                    style = MaterialTheme.typography.titleSmall,
                                    color = TextPrimary
                                )
                                val missing = buildList {
                                    if (!uiState.telemetry.cameraGranted) add("相机")
                                    if (!uiState.telemetry.audioGranted) add("麦克风")
                                    if (!uiState.telemetry.notificationsGranted) add("前台通知")
                                }.joinToString(" / ")
                                Text(
                                    text = "尚缺权限：$missing",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextSecondary
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Button(
                            onClick = requestCorePermissions,
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("btn_grant_permissions"),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = CyanPrimary,
                                contentColor = CyanOnPrimary
                            )
                        ) {
                            Text(stringResource(R.string.console_grant_permissions))
                        }
                    }
                }
            }

            if (isWide) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Column(
                        modifier = Modifier.weight(1.35f),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        ViewportStageCard(
                            uiState = uiState,
                            nowMs = nowMs,
                            onToggleLocalPreview = onToggleLocalPreview,
                            onRotatePreview = onRotatePreview,
                            onToggleMirrorPreview = onToggleMirrorPreview,
                            onForceRollover = onForceRollover,
                            onOpenSettingsTab = onOpenSettingsTab
                        )
                        TodayScheduleStripCard(uiState = uiState)
                    }
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        StorageQuotaCard(
                            uiState = uiState,
                            onOpenAllFilesAccess = { openAllFilesAccessSettings(context) }
                        )
                        TelemetryHealthCard(uiState = uiState)
                        ColorOsKeepAliveCard(
                            ignoringBatteryOpt = uiState.telemetry.ignoringBatteryOptimizations,
                            onOpenBatteryOpt = { openBatteryOptimizationSettings(context) },
                            onOpenAppInfo = { openAppInfoSettings(context) }
                        )
                    }
                }
            } else {
                ViewportStageCard(
                    uiState = uiState,
                    nowMs = nowMs,
                    onToggleLocalPreview = onToggleLocalPreview,
                    onRotatePreview = onRotatePreview,
                    onToggleMirrorPreview = onToggleMirrorPreview,
                    onForceRollover = onForceRollover,
                    onOpenSettingsTab = onOpenSettingsTab
                )
                TodayScheduleStripCard(uiState = uiState)
                StorageQuotaCard(
                    uiState = uiState,
                    onOpenAllFilesAccess = { openAllFilesAccessSettings(context) }
                )
                TelemetryHealthCard(uiState = uiState)
                ColorOsKeepAliveCard(
                    ignoringBatteryOpt = uiState.telemetry.ignoringBatteryOptimizations,
                    onOpenBatteryOpt = { openBatteryOptimizationSettings(context) },
                    onOpenAppInfo = { openAppInfoSettings(context) }
                )
            }
            Spacer(modifier = Modifier.height(64.dp))
        }
    }
}

@Composable
private fun ViewportStageCard(
    uiState: MonitorUiState,
    nowMs: Long,
    onToggleLocalPreview: () -> Unit,
    onRotatePreview: () -> Unit,
    onToggleMirrorPreview: () -> Unit,
    onForceRollover: () -> Unit,
    onOpenSettingsTab: () -> Unit
) {
    val cfg = uiState.config
    val rt = uiState.runtime
    val showLiveCameraSurface = rt.isServiceRunning &&
        cfg.localPreviewEnabled &&
        rt.videoState == TrackRunState.RECORDING

    val bufferW = if (rt.activeVideoWidth > 0) rt.activeVideoWidth else cfg.videoWidth
    val bufferH = if (rt.activeVideoHeight > 0) rt.activeVideoHeight else cfg.videoHeight
    val rotationDeg = cfg.currentLensRotationDeg
    val mirrored = cfg.currentLensMirrored
    val previewSurfaceHolder = remember { mutableStateOf<Surface?>(null) }

    DisposableEffect(showLiveCameraSurface) {
        onDispose {
            MonitoringRuntimeHub.attachPreviewSurface(null)
            previewSurfaceHolder.value?.let { runCatching { it.release() } }
            previewSurfaceHolder.value = null
        }
    }

    ConsoleCard(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val vidDot = when {
                    !rt.isServiceRunning -> if (uiState.isVideoInScheduleNow) CyanPrimary else TextMuted
                    rt.videoState == TrackRunState.RECORDING -> RecordingRed
                    rt.videoState == TrackRunState.ERROR -> WarningOrange
                    else -> TextMuted
                }
                val vidLabel = if (rt.isServiceRunning) {
                    val segAge = rt.videoSegmentStartMs?.let { " ${formatDurationCompact(nowMs - it)}" } ?: ""
                    "视频:${rt.videoState.label}$segAge"
                } else {
                    if (cfg.videoEnabled) "视频:待启动" else "视频:已关"
                }
                StatusPill(
                    label = vidLabel,
                    dotColor = vidDot,
                    backgroundColor = if (rt.videoState == TrackRunState.RECORDING) CyanContainer else SurfaceElevated
                )

                val audDot = when {
                    !rt.isServiceRunning -> if (uiState.isAudioInScheduleNow) AmberSecondary else TextMuted
                    rt.audioState == TrackRunState.RECORDING -> AmberSecondary
                    rt.audioState == TrackRunState.ERROR -> WarningOrange
                    else -> TextMuted
                }
                val audLabel = if (rt.isServiceRunning) {
                    val segAge = rt.audioSegmentStartMs?.let { " ${formatDurationCompact(nowMs - it)}" } ?: ""
                    "音频:${rt.audioState.label}$segAge"
                } else {
                    if (cfg.audioEnabled) "音频:待启动" else "音频:已关"
                }
                StatusPill(
                    label = audLabel,
                    dotColor = audDot,
                    backgroundColor = if (rt.audioState == TrackRunState.RECORDING) AmberContainer else SurfaceElevated
                )
            }

            OutlinedButton(
                onClick = onToggleLocalPreview,
                modifier = Modifier
                    .height(48.dp)
                    .testTag("toggle_local_preview"),
                border = BorderStroke(1.dp, HairlineBorder)
            ) {
                Icon(
                    imageVector = if (cfg.localPreviewEnabled) Icons.Filled.Visibility else Icons.Filled.VisibilityOff,
                    contentDescription = null,
                    tint = if (cfg.localPreviewEnabled) CyanPrimary else TextSecondary,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = if (cfg.localPreviewEnabled)
                        stringResource(R.string.console_preview_toggle_off)
                    else
                        stringResource(R.string.console_preview_toggle_on),
                    style = MaterialTheme.typography.labelLarge
                )
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(260.dp)
                .clip(MaterialTheme.shapes.small)
                .background(
                    Brush.radialGradient(
                        colors = listOf(Color(0xFF13202B), ObsidianBg)
                    )
                )
        ) {
            if (showLiveCameraSurface) {
                AndroidView(
                    factory = { ctx ->
                        TextureView(ctx).apply {
                            isOpaque = false
                            surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                                override fun onSurfaceTextureAvailable(st: SurfaceTexture, w: Int, h: Int) {
                                    st.setDefaultBufferSize(bufferW, bufferH)
                                    configurePreviewTransform(this@apply, w, h, bufferW, bufferH, rotationDeg, mirrored)
                                    val surf = Surface(st)
                                    previewSurfaceHolder.value?.let { runCatching { it.release() } }
                                    previewSurfaceHolder.value = surf
                                    MonitoringRuntimeHub.attachPreviewSurface(surf)
                                }

                                override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, w: Int, h: Int) {
                                    st.setDefaultBufferSize(bufferW, bufferH)
                                    configurePreviewTransform(this@apply, w, h, bufferW, bufferH, rotationDeg, mirrored)
                                }

                                override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean {
                                    MonitoringRuntimeHub.attachPreviewSurface(null)
                                    previewSurfaceHolder.value?.let { runCatching { it.release() } }
                                    previewSurfaceHolder.value = null
                                    return true
                                }

                                override fun onSurfaceTextureUpdated(st: SurfaceTexture) = Unit
                            }
                        }
                    },
                    update = { tv ->
                        if (tv.isAvailable && tv.width > 0 && tv.height > 0) {
                            tv.surfaceTexture?.setDefaultBufferSize(bufferW, bufferH)
                            configurePreviewTransform(tv, tv.width, tv.height, bufferW, bufferH, rotationDeg, mirrored)
                        }
                    },
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val step = 36.dp.toPx()
                    val gridColor = Color(0xFF1E2D3D).copy(alpha = 0.45f)
                    var x = step
                    while (x < size.width) {
                        drawLine(gridColor, Offset(x, 0f), Offset(x, size.height), strokeWidth = 1f)
                        x += step
                    }
                    var y = step
                    while (y < size.height) {
                        drawLine(gridColor, Offset(0f, y), Offset(size.width, y), strokeWidth = 1f)
                        y += step
                    }
                    val corner = 18.dp.toPx()
                    val pad = 14.dp.toPx()
                    val bracketColor = CyanPrimary.copy(alpha = 0.55f)
                    drawLine(bracketColor, Offset(pad, pad), Offset(pad + corner, pad), 2.5f)
                    drawLine(bracketColor, Offset(pad, pad), Offset(pad, pad + corner), 2.5f)
                    drawLine(bracketColor, Offset(size.width - pad, pad), Offset(size.width - pad - corner, pad), 2.5f)
                    drawLine(bracketColor, Offset(size.width - pad, pad), Offset(size.width - pad, pad + corner), 2.5f)
                    drawLine(bracketColor, Offset(pad, size.height - pad), Offset(pad + corner, size.height - pad), 2.5f)
                    drawLine(bracketColor, Offset(pad, size.height - pad), Offset(pad, size.height - pad - corner), 2.5f)
                    drawLine(bracketColor, Offset(size.width - pad, size.height - pad), Offset(size.width - pad - corner, size.height - pad), 2.5f)
                    drawLine(bracketColor, Offset(size.width - pad, size.height - pad), Offset(size.width - pad, size.height - pad - corner), 2.5f)
                }

                Column(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(horizontal = 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(
                        imageVector = if (rt.isServiceRunning) Icons.Filled.Security else Icons.Filled.Videocam,
                        contentDescription = null,
                        tint = if (rt.isServiceRunning) CyanPrimary else TextSecondary,
                        modifier = Modifier.size(36.dp)
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = when {
                            !rt.isServiceRunning -> "双轨低功耗录制引擎已就绪"
                            rt.videoState == TrackRunState.SCHEDULE_SLEEPING -> "视频时段休眠中（摄像头已断电）"
                            rt.videoState == TrackRunState.RECORDING -> "低功耗息屏/无画面硬件直录中"
                            rt.videoError != null -> "视频通道提示：${rt.videoError}"
                            else -> "后台值守运行中"
                        },
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = when {
                            !rt.isServiceRunning -> "点击右上角「开始后台值守」启动前台服务；息屏后将继续按自定义时段自动分片录制。"
                            rt.audioError != null -> "音频通道提示：${rt.audioError}"
                            else -> "关闭本地预览可减少 GPU 与屏幕功耗；如需核对取景角度，可点击右上角临时打开本地预览。"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                }
            }

            // Top-right manual Rotate & Mirror controls (remembered independently for Front & Back lenses)
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = ObsidianBg.copy(alpha = 0.78f),
                border = BorderStroke(1.dp, HairlineBorder),
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(10.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                    modifier = Modifier.padding(horizontal = 6.dp)
                ) {
                    Text(
                        text = "${if (cfg.cameraLens == com.example.data.model.CameraLens.FRONT) "前置" else "后置"} ${rotationDeg}°" +
                            if (mirrored) "·镜像" else "",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextSecondary,
                        modifier = Modifier.padding(start = 4.dp, end = 2.dp)
                    )
                    IconButton(
                        onClick = onRotatePreview,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("btn_preview_rotate")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.RotateRight,
                            contentDescription = "旋转画面 90 度",
                            tint = if (rotationDeg != 0) CyanPrimary else TextPrimary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    IconButton(
                        onClick = onToggleMirrorPreview,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("btn_preview_mirror")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Flip,
                            contentDescription = "水平镜像翻转画面",
                            tint = if (mirrored) CyanPrimary else TextPrimary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }

            Row(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .background(ObsidianBg.copy(alpha = 0.76f))
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "VID ${bufferW}×${bufferH} · ${cfg.videoFps}fps · ${cfg.videoBitrateKbps}kbps · ${cfg.videoCodec.label}",
                    style = MaterialTheme.typography.labelSmall,
                    color = CyanPrimary
                )
                Text(
                    text = "AUD ${cfg.audioBitrateKbps}kbps · ${cfg.audioSampleRateHz / 1000}kHz AAC",
                    style = MaterialTheme.typography.labelSmall,
                    color = AmberSecondary
                )
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            MetricCell(
                label = "视频预估留存",
                value = if (cfg.videoEnabled) String.format(Locale.US, "%.1f 天", uiState.estimate.estimatedVideoDays) else "已停用",
                accentColor = if (uiState.estimate.meetsVideoTarget) CyanPrimary else WarningOrange,
                subtext = "目标 ≥ ${cfg.targetVideoRetentionDays} 天",
                modifier = Modifier.weight(1f)
            )
            MetricCell(
                label = "音频预估留存",
                value = if (cfg.audioEnabled) String.format(Locale.US, "%.1f 天", uiState.estimate.estimatedAudioDays) else "已停用",
                accentColor = AmberSecondary,
                subtext = "日耗 ${String.format(Locale.US, "%.2f GB", uiState.estimate.audioGbPerDay)}",
                modifier = Modifier.weight(1f)
            )
            if (rt.isServiceRunning) {
                FilledTonalButton(
                    onClick = onForceRollover,
                    modifier = Modifier
                        .height(64.dp)
                        .testTag("btn_force_rollover"),
                    shape = MaterialTheme.shapes.small,
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = CyanContainer,
                        contentColor = CyanPrimary
                    )
                ) {
                    Icon(Icons.Filled.ContentCut, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("立即落盘\n切片入库", style = MaterialTheme.typography.labelSmall)
                }
            } else {
                FilledTonalButton(
                    onClick = onOpenSettingsTab,
                    modifier = Modifier
                        .height(64.dp)
                        .testTag("btn_quick_tune_settings"),
                    shape = MaterialTheme.shapes.small,
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = SurfaceElevated,
                        contentColor = TextPrimary
                    )
                ) {
                    Text("调节参数\n与时段", style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}

@Composable
private fun TodayScheduleStripCard(uiState: MonitorUiState) {
    val nowMinute = uiState.telemetry.currentMinuteOfDay
    ConsoleCard(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Outlined.Schedule,
                    contentDescription = null,
                    tint = CyanPrimary,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "今日 24 小时双轨计划分布",
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary
                )
            }
            Text(
                text = "当前 ${ScheduleWindow.formatMinute(nowMinute)}",
                style = MaterialTheme.typography.labelSmall,
                color = TextSecondary
            )
        }

        Spacer(modifier = Modifier.height(12.dp))

        ScheduleTrackRow(
            label = "视频",
            windows = if (uiState.config.videoEnabled) uiState.config.videoSchedules else emptyList(),
            barColor = CyanPrimary,
            nowMinute = nowMinute
        )
        Spacer(modifier = Modifier.height(8.dp))
        ScheduleTrackRow(
            label = "音频",
            windows = if (uiState.config.audioEnabled) uiState.config.audioSchedules else emptyList(),
            barColor = AmberSecondary,
            nowMinute = nowMinute
        )

        Spacer(modifier = Modifier.height(6.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 42.dp),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            listOf("00:00", "06:00", "12:00", "18:00", "24:00").forEach { tick ->
                Text(text = tick, style = MaterialTheme.typography.labelSmall, color = TextMuted)
            }
        }
    }
}

@Composable
private fun ScheduleTrackRow(
    label: String,
    windows: List<ScheduleWindow>,
    barColor: Color,
    nowMinute: Int
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = barColor,
            modifier = Modifier.width(42.dp)
        )
        Canvas(
            modifier = Modifier
                .weight(1f)
                .height(18.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(SurfaceElevated)
        ) {
            val totalMinutes = 1440f
            for (w in windows) {
                if (!w.enabled) continue
                if (w.isFullDay()) {
                    drawRect(color = barColor.copy(alpha = 0.78f), size = size)
                } else if (w.startMinute < w.endMinute) {
                    val left = (w.startMinute / totalMinutes) * size.width
                    val width = ((w.endMinute - w.startMinute) / totalMinutes) * size.width
                    drawRect(
                        color = barColor.copy(alpha = 0.78f),
                        topLeft = Offset(left, 0f),
                        size = Size(width, size.height)
                    )
                } else {
                    val left1 = (w.startMinute / totalMinutes) * size.width
                    drawRect(
                        color = barColor.copy(alpha = 0.78f),
                        topLeft = Offset(left1, 0f),
                        size = Size(size.width - left1, size.height)
                    )
                    val width2 = (w.endMinute / totalMinutes) * size.width
                    drawRect(
                        color = barColor.copy(alpha = 0.78f),
                        topLeft = Offset(0f, 0f),
                        size = Size(width2, size.height)
                    )
                }
            }
            val nowX = (nowMinute.coerceIn(0, 1439) / totalMinutes) * size.width
            drawLine(
                color = RecordingRed,
                start = Offset(nowX, 0f),
                end = Offset(nowX, size.height),
                strokeWidth = 2.dp.toPx()
            )
        }
    }
}

@Composable
private fun StorageQuotaCard(
    uiState: MonitorUiState,
    onOpenAllFilesAccess: () -> Unit
) {
    val usage = uiState.storageUsage
    val cfg = uiState.config
    val t = uiState.telemetry
    ConsoleCard(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = stringResource(R.string.console_storage_title),
                style = MaterialTheme.typography.titleMedium,
                color = TextPrimary
            )
            Text(
                text = "本机剩余 ${formatBytes(t.availableDiskBytes)}",
                style = MaterialTheme.typography.labelSmall,
                color = TextSecondary
            )
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = "存储目录：${t.activeStoragePath}/YYYY_MM_DD/",
            style = MaterialTheme.typography.labelSmall,
            color = if (t.allFilesAccessGranted) CyanPrimary else WarningOrange
        )
        if (!t.allFilesAccessGranted && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Spacer(modifier = Modifier.height(8.dp))
            OutlinedButton(
                onClick = onOpenAllFilesAccess,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("btn_grant_all_files_access"),
                border = BorderStroke(1.dp, WarningOrange.copy(alpha = 0.6f))
            ) {
                Icon(
                    imageVector = Icons.Filled.FolderOpen,
                    contentDescription = null,
                    tint = WarningOrange,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text("授权写入 /storage/emulated/0/BlackBox", color = WarningOrange)
            }
        }
        Spacer(modifier = Modifier.height(12.dp))
        DualStorageBar(
            videoBytes = usage.videoBytes,
            audioBytes = usage.audioBytes,
            totalCapGb = cfg.totalStorageCapGb
        )
        Spacer(modifier = Modifier.height(12.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            MetricCell(
                label = "视频分片",
                value = "${usage.videoCount} 段",
                subtext = "配额 ${String.format(Locale.US, "%.1f GB", cfg.effectiveVideoCapGb)}",
                modifier = Modifier.weight(1f)
            )
            MetricCell(
                label = "音频分片",
                value = "${usage.audioCount} 段",
                subtext = "独立配额 ${String.format(Locale.US, "%.1f GB", cfg.audioReservedCapGb)}",
                modifier = Modifier.weight(1f)
            )
        }
        uiState.runtime.lastCleanupNote?.let { note ->
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "循环守护：$note",
                style = MaterialTheme.typography.labelSmall,
                color = HealthyGreen
            )
        }
    }
}

@Composable
private fun TelemetryHealthCard(uiState: MonitorUiState) {
    val t = uiState.telemetry
    val tempColor = when {
        t.batteryTempC >= 42f -> RecordingRed
        t.batteryTempC >= 38f -> WarningOrange
        else -> HealthyGreen
    }
    ConsoleCard(modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = Icons.Filled.BatteryChargingFull,
                contentDescription = null,
                tint = HealthyGreen,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = stringResource(R.string.console_telemetry_title),
                style = MaterialTheme.typography.titleMedium,
                color = TextPrimary
            )
        }
        Spacer(modifier = Modifier.height(12.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            MetricCell(
                label = "平板电量",
                value = "${t.batteryLevelPct}%",
                accentColor = if (t.batteryLevelPct <= 20) WarningOrange else HealthyGreen,
                subtext = if (t.isCharging) "外接供电中" else "电池供电",
                modifier = Modifier.weight(1f)
            )
            MetricCell(
                label = "电池温度",
                value = String.format(Locale.US, "%.1f °C", t.batteryTempC),
                accentColor = tempColor,
                subtext = if (t.batteryTempC >= 40f) "偏热，建议降帧" else "散热正常",
                modifier = Modifier.weight(1f)
            )
        }
        Spacer(modifier = Modifier.height(8.dp))
        val srv = uiState.serverRuntime
        val srvSubtext = when {
            srv.isRunning -> "HTTP 运行中 · 活跃连接 ${srv.activeConnections} · 实时观看 ${srv.liveViewers}"
            srv.lastError != null -> srv.lastError
            else -> "内置远程服务当前关闭"
        }
        MetricCell(
            label = "局域网 Web 控制台",
            value = t.lanAddresses.firstOrNull()?.let { "http://$it:${uiState.config.serverPort}" }
                ?: "未检测到局域网 IP",
            accentColor = if (srv.isRunning) HealthyGreen else CyanPrimary,
            subtext = srvSubtext,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
private fun ColorOsKeepAliveCard(
    ignoringBatteryOpt: Boolean,
    onOpenBatteryOpt: () -> Unit,
    onOpenAppInfo: () -> Unit
) {
    ConsoleCard(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = stringResource(R.string.console_keepalive_title),
                style = MaterialTheme.typography.titleMedium,
                color = TextPrimary
            )
            StatusPill(
                label = if (ignoringBatteryOpt) "电池白名单已开" else "待配置白名单",
                dotColor = if (ignoringBatteryOpt) HealthyGreen else WarningOrange,
                backgroundColor = if (ignoringBatteryOpt) HealthyGreenBg else WarningOrangeBg
            )
        }
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = "ColorOS 13 建议三步保活：① 关闭电池优化；② 应用详情中开启「允许完全后台行为」与「允许自启动」；③ 最近任务卡片下拉加锁。若息屏仍被限制，请使用顶部「纯黑极暗待机」。",
            style = MaterialTheme.typography.bodySmall,
            color = TextSecondary
        )
        Spacer(modifier = Modifier.height(12.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedButton(
                onClick = onOpenBatteryOpt,
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("btn_battery_optimization"),
                border = BorderStroke(1.dp, HairlineBorder)
            ) {
                Icon(
                    imageVector = if (ignoringBatteryOpt) Icons.Outlined.CheckCircle else Icons.Outlined.OpenInNew,
                    contentDescription = null,
                    tint = if (ignoringBatteryOpt) HealthyGreen else CyanPrimary,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(stringResource(R.string.console_open_battery_opt), maxLines = 1)
            }
            OutlinedButton(
                onClick = onOpenAppInfo,
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("btn_app_info_settings"),
                border = BorderStroke(1.dp, HairlineBorder)
            ) {
                Icon(
                    imageVector = Icons.Outlined.SettingsApplications,
                    contentDescription = null,
                    tint = TextSecondary,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(stringResource(R.string.console_open_app_info), maxLines = 1)
            }
        }
    }
}

private fun formatLiveClock(): String {
    return SimpleDateFormat("HH:mm:ss", Locale.US).format(Date())
}

private fun formatDurationCompact(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val h = totalSec / 3600L
    val m = (totalSec % 3600L) / 60L
    val s = totalSec % 60L
    return if (h > 0) {
        String.format(Locale.US, "%dh%02dm", h, m)
    } else {
        String.format(Locale.US, "%02d:%02d", m, s)
    }
}

internal fun openBatteryOptimizationSettings(context: android.content.Context) {
    val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
        data = Uri.parse("package:${context.packageName}")
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    runCatching { context.startActivity(intent) }.onFailure {
        val fallback = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(fallback) }
    }
}

internal fun openAppInfoSettings(context: android.content.Context) {
    val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
        data = Uri.parse("package:${context.packageName}")
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    runCatching { context.startActivity(intent) }
}

internal fun openAllFilesAccessSettings(context: android.content.Context) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        val intent = Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION).apply {
            data = Uri.parse("package:${context.packageName}")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(intent) }.onFailure {
            val fallback = Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            runCatching { context.startActivity(fallback) }
        }
    }
}

/**
 * Computes an exact aspect-ratio-preserving fitCenter Matrix for TextureView with manual
 * rotation (0/90/180/270) and optional horizontal mirroring, eliminating preview distortion.
 */
private fun configurePreviewTransform(
    textureView: TextureView,
    viewWidth: Int,
    viewHeight: Int,
    bufferWidth: Int,
    bufferHeight: Int,
    rotationDeg: Int,
    mirrored: Boolean
) {
    if (viewWidth <= 0 || viewHeight <= 0 || bufferWidth <= 0 || bufferHeight <= 0) return

    val vw = viewWidth.toFloat()
    val vh = viewHeight.toFloat()
    val bw = bufferWidth.toFloat()
    val bh = bufferHeight.toFloat()
    val cx = vw / 2f
    val cy = vh / 2f

    val normRot = ((rotationDeg % 360) + 360) % 360
    val rotatedW = if (normRot == 90 || normRot == 270) bh else bw
    val rotatedH = if (normRot == 90 || normRot == 270) bw else bh
    val fitScale = minOf(vw / rotatedW, vh / rotatedH)

    val matrix = Matrix()
    // 1. Undo TextureView's implicit stretch so buffer renders at true pixel aspect ratio
    matrix.postScale(bw / vw, bh / vh, cx, cy)
    // 2. Apply manual rotation around center
    if (normRot != 0) {
        matrix.postRotate(normRot.toFloat(), cx, cy)
    }
    // 3. Apply uniform fitCenter scale + optional horizontal mirror around center
    matrix.postScale(if (mirrored) -fitScale else fitScale, fitScale, cx, cy)

    textureView.setTransform(matrix)
}
