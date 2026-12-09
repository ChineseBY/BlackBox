package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.model.CameraLens
import com.example.data.model.MonitorConfig
import com.example.data.model.ScheduleWindow
import com.example.data.model.TrackType
import com.example.data.model.VideoCodec
import com.example.data.model.VideoResolution
import com.example.domain.HardwareCapabilitiesReport
import com.example.domain.StorageEstimate
import com.example.domain.StorageEstimator
import com.example.ui.components.ConsoleCard
import com.example.ui.components.MetricCell
import com.example.ui.components.StatusPill
import com.example.ui.theme.AmberContainer
import com.example.ui.theme.AmberSecondary
import com.example.ui.theme.CyanContainer
import com.example.ui.theme.CyanOnPrimary
import com.example.ui.theme.CyanPrimary
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.HealthyGreen
import com.example.ui.theme.HealthyGreenBg
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.SurfaceElevated
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.WarningOrange
import com.example.ui.theme.WarningOrangeBg
import com.example.ui.viewmodel.MonitorUiState
import java.util.Locale
import java.util.UUID
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    uiState: MonitorUiState,
    hardwareReport: HardwareCapabilitiesReport,
    onUpdateConfig: ((MonitorConfig) -> MonitorConfig) -> Unit,
    onAddSchedule: (TrackType, ScheduleWindow) -> Unit,
    onToggleSchedule: (TrackType, String) -> Unit,
    onDeleteSchedule: (TrackType, String) -> Unit,
    onApplySchedulePreset: (TrackType, List<ScheduleWindow>) -> Unit,
    onOpenDebugConsole: () -> Unit,
    modifier: Modifier = Modifier
) {
    val cfg = uiState.config
    var addingTrackDialog by remember { mutableStateOf<TrackType?>(null) }
    var showCustomResolutionDialog by remember { mutableStateOf(false) }
    var showCustomFpsDialog by remember { mutableStateOf(false) }
    var showCustomBitrateDialog by remember { mutableStateOf(false) }

    // Local draft states for sliders so the sticky estimator updates at 60fps while dragging,
    // without spamming DataStore writes or cutting active video segments mid-drag.
    var draftBitrateKbps by remember { mutableStateOf<Int?>(null) }
    var draftTotalCapGb by remember { mutableStateOf<Float?>(null) }
    var draftAudioCapGb by remember { mutableStateOf<Float?>(null) }

    val draftConfig = remember(cfg, draftBitrateKbps, draftTotalCapGb, draftAudioCapGb) {
        val nextTotal = draftTotalCapGb ?: cfg.totalStorageCapGb
        val nextAudio = (draftAudioCapGb ?: cfg.audioReservedCapGb)
            .coerceIn(0.5f, (nextTotal - 1f).coerceAtLeast(0.5f))
        val nextAutoBitrate = if (draftBitrateKbps != null) false else cfg.autoRecommendedBitrate
        val nextBitrate = draftBitrateKbps ?: if (nextAutoBitrate) {
            StorageEstimator.recommendedVideoBitrateKbps(
                cfg.videoWidth,
                cfg.videoHeight,
                cfg.videoFps,
                cfg.videoCodec
            )
        } else {
            cfg.videoBitrateKbps
        }
        cfg.copy(
            videoBitrateKbps = nextBitrate,
            autoRecommendedBitrate = nextAutoBitrate,
            totalStorageCapGb = nextTotal,
            audioReservedCapGb = nextAudio
        )
    }

    val liveEstimate = remember(draftConfig) { StorageEstimator.estimate(draftConfig) }
    val effectiveBitrateKbps = draftConfig.videoBitrateKbps

    // Hardware-supported resolutions (filtered by encoder max bounds) & AE FPS ranges for the selected camera lens
    val lensSizes = remember(hardwareReport, cfg.cameraLens, cfg.videoCodec) {
        hardwareReport.encoderCompatibleSizes(cfg.cameraLens, cfg.videoCodec)
    }
    val allLensSizes = remember(hardwareReport, cfg.cameraLens) {
        hardwareReport.sizesForLens(cfg.cameraLens)
    }
    val encoderLimits = remember(hardwareReport, cfg.videoCodec) {
        hardwareReport.maxVideoEncoderLimits(cfg.videoCodec)
    }
    val lensFpsRanges = remember(hardwareReport, cfg.cameraLens) {
        hardwareReport.fpsRangesForLens(cfg.cameraLens)
    }
    val nativeFpsOptions = remember(hardwareReport, cfg.cameraLens, cfg.videoFps) {
        val hw = hardwareReport.nativeFpsOptionsForLens(cfg.cameraLens)
        val merged = (hw + cfg.videoFps).distinct().sorted()
        merged
    }
    val supportedAudioRates = remember(hardwareReport, cfg.audioSampleRateHz) {
        val hw = hardwareReport.supportedAudioSampleRates()
        val preferred = listOf(8000, 16000, 22050, 32000, 44100, 48000).filter { it in hw }
        val base = if (preferred.isNotEmpty()) preferred else hw
        if (cfg.audioSampleRateHz in base) base else (base + cfg.audioSampleRateHz).sorted()
    }
    val resolutionOptions = remember(lensSizes, cfg.videoWidth, cfg.videoHeight) {
        val hwPractical = lensSizes
            .filter { it.width >= it.height && it.width >= 320 && it.height >= 240 }
            .map { it.width to it.height }
            .distinct()
        val base = if (hwPractical.isNotEmpty()) {
            val preferred = listOf(
                320 to 240, 352 to 288, 640 to 480, 720 to 480, 800 to 600,
                1280 to 720, 1280 to 960, 1440 to 1080, 1920 to 1080
            )
            val ordered = buildList {
                preferred.forEach { if (it in hwPractical) add(it) }
                hwPractical.forEach { if (it !in this && size < 10) add(it) }
            }.sortedBy { it.first * it.second }
            ordered
        } else {
            VideoResolution.entries.map { it.width to it.height }
        }
        val currentPair = cfg.videoWidth to cfg.videoHeight
        if (currentPair in base) base else (base + currentPair).sortedBy { it.first * it.second }
    }

    Column(modifier = modifier.fillMaxSize()) {
        // Sticky Header + Live Storage Estimator Banner (always visible when tuning options below)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(ObsidianBg)
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.settings_title),
                    style = MaterialTheme.typography.headlineSmall,
                    color = TextPrimary
                )
                OutlinedButton(
                    onClick = onOpenDebugConsole,
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("btn_settings_open_debug"),
                    border = BorderStroke(1.dp, HairlineBorder),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.BugReport,
                        contentDescription = null,
                        tint = CyanPrimary,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("硬件范围 / 日志", style = MaterialTheme.typography.labelMedium, color = TextPrimary)
                }
            }

            StorageEstimateBanner(config = draftConfig, estimate = liveEstimate)
        }

        HorizontalDivider(color = HairlineBorder)

        // Scrollable Settings Body
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Video Settings Section
            ConsoleCard(modifier = Modifier.fillMaxWidth()) {
                SectionHeaderWithSwitch(
                    icon = Icons.Filled.Videocam,
                    iconTint = CyanPrimary,
                    title = stringResource(R.string.settings_video_section),
                    checked = cfg.videoEnabled,
                    testTag = "switch_video_enabled",
                    onCheckedChange = { enabled -> onUpdateConfig { it.copy(videoEnabled = enabled) } }
                )

                if (cfg.videoEnabled) {
                    Spacer(modifier = Modifier.height(14.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        SettingLabel(
                            if (encoderLimits != null)
                                "分辨率（已按当前设备镜头与 ${cfg.videoCodec.label} 硬件上限 ${encoderLimits.first}×${encoderLimits.second} 自动适配）"
                            else
                                "分辨率（已自动读取当前镜头支持档位，也可自定义）"
                        )
                        Text(
                            text = cfg.videoResolutionLabel,
                            style = MaterialTheme.typography.labelMedium,
                            fontFamily = MonoFontFamily,
                            color = CyanPrimary
                        )
                    }
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        resolutionOptions.forEach { (w, h) ->
                            val selected = cfg.videoWidth == w && cfg.videoHeight == h
                            FilterChip(
                                selected = selected,
                                onClick = {
                                    onUpdateConfig { it.copy(videoWidth = w, videoHeight = h) }
                                },
                                label = { Text("${w}×${h}", fontFamily = MonoFontFamily) },
                                modifier = Modifier.testTag("chip_res_${w}x${h}"),
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = CyanContainer,
                                    selectedLabelColor = CyanPrimary
                                )
                            )
                        }
                        FilterChip(
                            selected = false,
                            onClick = { showCustomResolutionDialog = true },
                            leadingIcon = {
                                Icon(Icons.Filled.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                            },
                            label = { Text("全部 ${allLensSizes.size.coerceAtLeast(resolutionOptions.size)} 档 / 自定义") },
                            modifier = Modifier.testTag("btn_custom_resolution")
                        )
                    }

                    Spacer(modifier = Modifier.height(14.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        SettingLabel("帧率 FPS（已按当前镜头硬件 AE 档位自动生成，也支持自定义）")
                        Text(
                            text = "${cfg.videoFps} fps",
                            style = MaterialTheme.typography.labelMedium,
                            fontFamily = MonoFontFamily,
                            color = CyanPrimary
                        )
                    }
                    if (lensFpsRanges.isNotEmpty()) {
                        val rangeSummary = remember(lensFpsRanges) {
                            lensFpsRanges.joinToString(", ") { "[${it.lower}-${it.upper}]" }
                        }
                        Text(
                            text = "本机${cfg.cameraLens.label}原生 AE 档位：$rangeSummary",
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = MonoFontFamily,
                            color = TextMuted,
                            modifier = Modifier.padding(bottom = 6.dp)
                        )
                    }
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        nativeFpsOptions.forEach { fps ->
                            FilterChip(
                                selected = cfg.videoFps == fps,
                                onClick = { onUpdateConfig { it.copy(videoFps = fps) } },
                                label = { Text("$fps fps", fontFamily = MonoFontFamily) },
                                modifier = Modifier.testTag("chip_fps_$fps"),
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = CyanContainer,
                                    selectedLabelColor = CyanPrimary
                                )
                            )
                        }
                        FilterChip(
                            selected = false,
                            onClick = { showCustomFpsDialog = true },
                            leadingIcon = {
                                Icon(Icons.Filled.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                            },
                            label = { Text("自定义帧率") },
                            modifier = Modifier.testTag("btn_custom_fps")
                        )
                    }

                    Spacer(modifier = Modifier.height(14.dp))
                    ToggleRow(
                        title = "智能推荐码率（联动分辨率 / 帧率 / 编码）",
                        subtitle = "开启后切换分辨率、帧率或 H.265 时自动匹配低功耗码率并实时更新容量估算",
                        checked = draftConfig.autoRecommendedBitrate,
                        testTag = "switch_auto_bitrate",
                        onCheckedChange = { auto ->
                            draftBitrateKbps = null
                            onUpdateConfig { it.copy(autoRecommendedBitrate = auto) }
                        }
                    )

                    Spacer(modifier = Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        SettingLabel(
                            if (draftConfig.autoRecommendedBitrate) "当前目标码率（智能联动中，拖动滑块切换手动）"
                            else "当前目标码率（手动固定）"
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = "$effectiveBitrateKbps kbps",
                                style = MaterialTheme.typography.labelMedium,
                                fontFamily = MonoFontFamily,
                                color = CyanPrimary
                            )
                            TextButton(
                                onClick = { showCustomBitrateDialog = true },
                                modifier = Modifier.testTag("btn_custom_bitrate")
                            ) {
                                Text("精确输入", style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                    Slider(
                        value = effectiveBitrateKbps.toFloat().coerceIn(60f, 4000f),
                        onValueChange = { v ->
                            val snapped = ((v / 20f).roundToInt() * 20).coerceIn(60, 4000)
                            draftBitrateKbps = snapped
                        },
                        onValueChangeFinished = {
                            val committed = draftBitrateKbps ?: return@Slider
                            draftBitrateKbps = null
                            onUpdateConfig {
                                it.copy(
                                    autoRecommendedBitrate = false,
                                    videoBitrateKbps = committed
                                )
                            }
                        },
                        valueRange = 60f..4000f,
                        modifier = Modifier.testTag("slider_video_bitrate"),
                        colors = SliderDefaults.colors(
                            thumbColor = CyanPrimary,
                            activeTrackColor = CyanPrimary
                        )
                    )

                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            SettingLabel("硬件编码格式")
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                VideoCodec.entries.forEach { codec ->
                                    FilterChip(
                                        selected = cfg.videoCodec == codec,
                                        onClick = { onUpdateConfig { it.copy(videoCodec = codec) } },
                                        label = { Text(codec.label) },
                                        modifier = Modifier.testTag("chip_codec_${codec.name.lowercase()}"),
                                        colors = FilterChipDefaults.filterChipColors(
                                            selectedContainerColor = CyanContainer,
                                            selectedLabelColor = CyanPrimary
                                        )
                                    )
                                }
                            }
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            SettingLabel("镜头选择")
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                CameraLens.entries.forEach { lens ->
                                    FilterChip(
                                        selected = cfg.cameraLens == lens,
                                        onClick = { onUpdateConfig { it.copy(cameraLens = lens) } },
                                        label = { Text(lens.label) },
                                        modifier = Modifier.testTag("chip_lens_${lens.name.lowercase()}"),
                                        colors = FilterChipDefaults.filterChipColors(
                                            selectedContainerColor = CyanContainer,
                                            selectedLabelColor = CyanPrimary
                                        )
                                    )
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        SettingLabel("单个视频分片时长（1–120 分钟，修改不打断当前分片）")
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(
                                onClick = {
                                    onUpdateConfig {
                                        it.copy(videoSegmentMinutes = (it.videoSegmentMinutes - 5).coerceIn(1, 120))
                                    }
                                },
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(Icons.Filled.Remove, contentDescription = "减少5分钟", tint = TextSecondary)
                            }
                            Text(
                                text = "${cfg.videoSegmentMinutes} min",
                                style = MaterialTheme.typography.labelMedium,
                                fontFamily = MonoFontFamily,
                                color = CyanPrimary
                            )
                            IconButton(
                                onClick = {
                                    onUpdateConfig {
                                        it.copy(videoSegmentMinutes = (it.videoSegmentMinutes + 5).coerceIn(1, 120))
                                    }
                                },
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(Icons.Filled.Add, contentDescription = "增加5分钟", tint = TextSecondary)
                            }
                        }
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(5, 10, 15, 30, 60).forEach { min ->
                            FilterChip(
                                selected = cfg.videoSegmentMinutes == min,
                                onClick = { onUpdateConfig { it.copy(videoSegmentMinutes = min) } },
                                label = { Text("${min} 分钟") },
                                modifier = Modifier.testTag("chip_vid_seg_$min"),
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = CyanContainer,
                                    selectedLabelColor = CyanPrimary
                                )
                            )
                        }
                    }
                }
            }

            // Audio Settings Section
            ConsoleCard(modifier = Modifier.fillMaxWidth()) {
                SectionHeaderWithSwitch(
                    icon = Icons.Filled.GraphicEq,
                    iconTint = AmberSecondary,
                    title = stringResource(R.string.settings_audio_section),
                    checked = cfg.audioEnabled,
                    testTag = "switch_audio_enabled",
                    onCheckedChange = { enabled -> onUpdateConfig { it.copy(audioEnabled = enabled) } }
                )

                if (cfg.audioEnabled) {
                    Spacer(modifier = Modifier.height(14.dp))
                    SettingLabel("音频码率（低功耗语音清晰推荐 12–16 kbps）")
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf(8, 12, 16, 24, 32, 48, 64).forEach { kbps ->
                            FilterChip(
                                selected = cfg.audioBitrateKbps == kbps,
                                onClick = { onUpdateConfig { it.copy(audioBitrateKbps = kbps) } },
                                label = { Text("$kbps kbps", fontFamily = MonoFontFamily) },
                                modifier = Modifier.testTag("chip_audio_bitrate_$kbps"),
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = AmberContainer,
                                    selectedLabelColor = AmberSecondary
                                )
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            SettingLabel("采样率（已按本机 AAC 编码器适配）")
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                supportedAudioRates.forEach { hz ->
                                    val txt = if (hz % 1000 == 0) "${hz / 1000} kHz" else String.format(Locale.US, "%.1f kHz", hz / 1000f)
                                    FilterChip(
                                        selected = cfg.audioSampleRateHz == hz,
                                        onClick = { onUpdateConfig { it.copy(audioSampleRateHz = hz) } },
                                        label = { Text(txt, fontFamily = MonoFontFamily) },
                                        colors = FilterChipDefaults.filterChipColors(
                                            selectedContainerColor = AmberContainer,
                                            selectedLabelColor = AmberSecondary
                                        )
                                    )
                                }
                            }
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            SettingLabel("音频分片时长")
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                listOf(15, 30, 60, 120).forEach { min ->
                                    FilterChip(
                                        selected = cfg.audioSegmentMinutes == min,
                                        onClick = { onUpdateConfig { it.copy(audioSegmentMinutes = min) } },
                                        label = { Text("${min} 分钟") },
                                        colors = FilterChipDefaults.filterChipColors(
                                            selectedContainerColor = AmberContainer,
                                            selectedLabelColor = AmberSecondary
                                        )
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Custom Schedules Section (Video & Audio independent)
            ConsoleCard(modifier = Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Filled.Schedule,
                        contentDescription = null,
                        tint = CyanPrimary,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.settings_schedule_section),
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary
                    )
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "视频在非时段内彻底关闭摄像头省电；音频占用极小，默认 24 小时持续独立录制。",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )

                Spacer(modifier = Modifier.height(14.dp))
                ScheduleTrackEditor(
                    title = "视频录制时段",
                    accentColor = CyanPrimary,
                    windows = cfg.videoSchedules,
                    trackType = TrackType.VIDEO,
                    onAddClick = { addingTrackDialog = TrackType.VIDEO },
                    onToggle = { onToggleSchedule(TrackType.VIDEO, it) },
                    onDelete = { onDeleteSchedule(TrackType.VIDEO, it) },
                    onApplyPreset = { onApplySchedulePreset(TrackType.VIDEO, it) }
                )

                Spacer(modifier = Modifier.height(14.dp))
                HorizontalDivider(color = HairlineBorder)
                Spacer(modifier = Modifier.height(14.dp))

                ScheduleTrackEditor(
                    title = "音频录制时段",
                    accentColor = AmberSecondary,
                    windows = cfg.audioSchedules,
                    trackType = TrackType.AUDIO,
                    onAddClick = { addingTrackDialog = TrackType.AUDIO },
                    onToggle = { onToggleSchedule(TrackType.AUDIO, it) },
                    onDelete = { onDeleteSchedule(TrackType.AUDIO, it) },
                    onApplyPreset = { onApplySchedulePreset(TrackType.AUDIO, it) }
                )
            }

            // Storage Quota & Retention Section
            ConsoleCard(modifier = Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Filled.Storage,
                        contentDescription = null,
                        tint = CyanPrimary,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.settings_storage_section),
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary
                    )
                }
                Spacer(modifier = Modifier.height(14.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    SettingLabel("总存储空间上限")
                    Text(
                        text = String.format(Locale.US, "%.0f GB", draftConfig.totalStorageCapGb),
                        style = MaterialTheme.typography.labelMedium,
                        fontFamily = MonoFontFamily,
                        color = CyanPrimary
                    )
                }
                Slider(
                    value = draftConfig.totalStorageCapGb.coerceIn(5f, 128f),
                    onValueChange = { v ->
                        draftTotalCapGb = v.roundToInt().toFloat()
                    },
                    onValueChangeFinished = {
                        val committed = draftTotalCapGb ?: return@Slider
                        draftTotalCapGb = null
                        onUpdateConfig { it.copy(totalStorageCapGb = committed) }
                    },
                    valueRange = 5f..128f,
                    modifier = Modifier.testTag("slider_total_cap_gb"),
                    colors = SliderDefaults.colors(
                        thumbColor = CyanPrimary,
                        activeTrackColor = CyanPrimary
                    )
                )

                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    SettingLabel("音频独立保底配额（保障音频留存更久）")
                    Text(
                        text = String.format(Locale.US, "%.1f GB", draftConfig.audioReservedCapGb),
                        style = MaterialTheme.typography.labelMedium,
                        fontFamily = MonoFontFamily,
                        color = AmberSecondary
                    )
                }
                val maxAudioSlider = (draftConfig.totalStorageCapGb - 2f).coerceIn(1f, 20f)
                Slider(
                    value = draftConfig.audioReservedCapGb.coerceIn(0.5f, maxAudioSlider),
                    onValueChange = { v ->
                        val snapped = ((v * 2f).roundToInt() / 2f).coerceIn(0.5f, maxAudioSlider)
                        draftAudioCapGb = snapped
                    },
                    onValueChangeFinished = {
                        val committed = draftAudioCapGb ?: return@Slider
                        draftAudioCapGb = null
                        onUpdateConfig { it.copy(audioReservedCapGb = committed) }
                    },
                    valueRange = 0.5f..maxAudioSlider,
                    modifier = Modifier.testTag("slider_audio_cap_gb"),
                    colors = SliderDefaults.colors(
                        thumbColor = AmberSecondary,
                        activeTrackColor = AmberSecondary
                    )
                )

                Spacer(modifier = Modifier.height(8.dp))
                SettingLabel("视频最低期望留存天数（用于超额提醒）")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(3, 7, 14, 30).forEach { days ->
                        FilterChip(
                            selected = cfg.targetVideoRetentionDays == days,
                            onClick = { onUpdateConfig { it.copy(targetVideoRetentionDays = days) } },
                            label = { Text("${days} 天") },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = CyanContainer,
                                selectedLabelColor = CyanPrimary
                            )
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))
                ToggleRow(
                    title = "超出上限自动 FIFO 循环覆盖",
                    subtitle = "优先清理最旧的同轨道分片，防止撑满平板存储",
                    checked = cfg.autoCleanupEnabled,
                    testTag = "switch_auto_cleanup",
                    onCheckedChange = { checked -> onUpdateConfig { it.copy(autoCleanupEnabled = checked) } }
                )
                ToggleRow(
                    title = "息屏持锁防中断（PARTIAL_WAKE_LOCK）",
                    subtitle = "保证息屏后分片切换与时段调度准点触发",
                    checked = cfg.keepPartialWakeLock,
                    testTag = "switch_keep_wakelock",
                    onCheckedChange = { checked -> onUpdateConfig { it.copy(keepPartialWakeLock = checked) } }
                )
                ToggleRow(
                    title = "平板重启后自动恢复值守",
                    subtitle = "配合 ColorOS 自启动权限实现长期无人值守",
                    checked = cfg.autoStartOnBoot,
                    testTag = "switch_auto_boot",
                    onCheckedChange = { checked -> onUpdateConfig { it.copy(autoStartOnBoot = checked) } }
                )
            }

            // Extra bottom clearance so floating bottom-left debug ball never blocks the last switch
            Spacer(modifier = Modifier.height(72.dp))
        }
    }

    addingTrackDialog?.let { track ->
        AddScheduleWindowDialog(
            trackType = track,
            onDismiss = { addingTrackDialog = null },
            onConfirm = { newWindow ->
                onAddSchedule(track, newWindow)
                addingTrackDialog = null
            }
        )
    }

    if (showCustomResolutionDialog) {
        CustomResolutionDialog(
            initialWidth = cfg.videoWidth,
            initialHeight = cfg.videoHeight,
            supportedSizes = lensSizes.map { it.width to it.height }.distinct(),
            onDismiss = { showCustomResolutionDialog = false },
            onConfirm = { w, h ->
                onUpdateConfig { it.copy(videoWidth = w, videoHeight = h) }
                showCustomResolutionDialog = false
            }
        )
    }

    if (showCustomFpsDialog) {
        CustomIntValueDialog(
            title = "自定义视频帧率 (FPS)",
            hint = "允许范围 1–60 fps（最终由摄像头硬件 AE 档位就近匹配）",
            unit = "fps",
            initialValue = cfg.videoFps,
            minValue = 1,
            maxValue = 60,
            onDismiss = { showCustomFpsDialog = false },
            onConfirm = { fps ->
                onUpdateConfig { it.copy(videoFps = fps) }
                showCustomFpsDialog = false
            }
        )
    }

    if (showCustomBitrateDialog) {
        CustomIntValueDialog(
            title = "自定义视频目标码率",
            hint = "允许范围 50–8000 kbps（保存后将切换为手动码率模式）",
            unit = "kbps",
            initialValue = effectiveBitrateKbps,
            minValue = 50,
            maxValue = 8000,
            onDismiss = { showCustomBitrateDialog = false },
            onConfirm = { kbps ->
                draftBitrateKbps = null
                onUpdateConfig {
                    it.copy(
                        autoRecommendedBitrate = false,
                        videoBitrateKbps = kbps
                    )
                }
                showCustomBitrateDialog = false
            }
        )
    }
}

@Composable
private fun StorageEstimateBanner(
    config: MonitorConfig,
    estimate: StorageEstimate
) {
    val healthy = estimate.meetsVideoTarget && estimate.meetsAudioTarget
    ConsoleCard(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("card_storage_estimator"),
        borderColor = if (healthy) HealthyGreen.copy(alpha = 0.45f) else WarningOrange.copy(alpha = 0.6f)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                Text(
                    text = stringResource(R.string.settings_estimator_title),
                    style = MaterialTheme.typography.titleSmall,
                    color = TextPrimary
                )
                Text(
                    text = "${config.videoResolutionLabel} · ${config.videoFps}fps · ${config.videoBitrateKbps}kbps (${config.videoCodec.label}) · 音频 ${config.audioBitrateKbps}kbps",
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = MonoFontFamily,
                    color = TextSecondary
                )
            }
            StatusPill(
                label = if (healthy) "满足 ${config.targetVideoRetentionDays} 天目标" else "留存不足",
                dotColor = if (healthy) HealthyGreen else WarningOrange,
                backgroundColor = if (healthy) HealthyGreenBg else WarningOrangeBg
            )
        }
        Spacer(modifier = Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            MetricCell(
                label = "视频预计可存",
                value = if (config.videoEnabled) String.format(Locale.US, "%.1f 天", estimate.estimatedVideoDays) else "停用",
                accentColor = if (estimate.meetsVideoTarget) CyanPrimary else WarningOrange,
                subtext = "${String.format(Locale.US, "%.2f", estimate.videoGbPerDay)} GB/天 · ${String.format(Locale.US, "%.1f", estimate.videoActiveHoursPerDay)}h",
                modifier = Modifier.weight(1f)
            )
            MetricCell(
                label = "音频预计可存",
                value = if (config.audioEnabled) String.format(Locale.US, "%.1f 天", estimate.estimatedAudioDays) else "停用",
                accentColor = AmberSecondary,
                subtext = "${String.format(Locale.US, "%.2f", estimate.audioGbPerDay)} GB/天 · ${String.format(Locale.US, "%.1f", estimate.audioActiveHoursPerDay)}h",
                modifier = Modifier.weight(1f)
            )
            MetricCell(
                label = "合计日消耗",
                value = String.format(Locale.US, "%.2f GB", estimate.totalGbPerDay),
                subtext = "配额 ${String.format(Locale.US, "%.0f", config.totalStorageCapGb)} GB",
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CustomResolutionDialog(
    initialWidth: Int,
    initialHeight: Int,
    supportedSizes: List<Pair<Int, Int>>,
    onDismiss: () -> Unit,
    onConfirm: (Int, Int) -> Unit
) {
    var widthText by remember { mutableStateOf(initialWidth.toString()) }
    var heightText by remember { mutableStateOf(initialHeight.toString()) }

    val parsedW = widthText.toIntOrNull()
    val parsedH = heightText.toIntOrNull()
    val valid = parsedW != null && parsedH != null && parsedW in 160..3840 && parsedH in 120..2160

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("自定义录像分辨率") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "可输入任意宽×高（宽 160–3840，高 120–2160），录像启动时若硬件不支持精确尺寸，会自动匹配最接近的摄像头原生档位。",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = widthText,
                        onValueChange = { widthText = it.filter(Char::isDigit).take(4) },
                        label = { Text("宽度 (px)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = heightText,
                        onValueChange = { heightText = it.filter(Char::isDigit).take(4) },
                        label = { Text("高度 (px)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f)
                    )
                }
                if (supportedSizes.isNotEmpty()) {
                    Text(
                        text = "当前摄像头探测到的原生支持尺寸（点选填入）：",
                        style = MaterialTheme.typography.labelSmall,
                        color = CyanPrimary
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        supportedSizes.forEach { (w, h) ->
                            FilterChip(
                                selected = parsedW == w && parsedH == h,
                                onClick = {
                                    widthText = w.toString()
                                    heightText = h.toString()
                                },
                                label = { Text("${w}×${h}", style = MaterialTheme.typography.labelSmall, fontFamily = MonoFontFamily) }
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                enabled = valid,
                onClick = {
                    if (parsedW != null && parsedH != null) {
                        onConfirm(parsedW, parsedH)
                    }
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = CyanPrimary,
                    contentColor = CyanOnPrimary
                )
            ) {
                Text("应用尺寸")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        }
    )
}

@Composable
private fun CustomIntValueDialog(
    title: String,
    hint: String,
    unit: String,
    initialValue: Int,
    minValue: Int,
    maxValue: Int,
    onDismiss: () -> Unit,
    onConfirm: (Int) -> Unit
) {
    var input by remember { mutableStateOf(initialValue.toString()) }
    val parsed = input.toIntOrNull()
    val valid = parsed != null && parsed in minValue..maxValue

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(text = hint, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                OutlinedTextField(
                    value = input,
                    onValueChange = { input = it.filter(Char::isDigit).take(5) },
                    label = { Text("数值 ($minValue–$maxValue $unit)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                enabled = valid,
                onClick = { parsed?.let(onConfirm) },
                colors = ButtonDefaults.buttonColors(
                    containerColor = CyanPrimary,
                    contentColor = CyanOnPrimary
                )
            ) {
                Text("确定")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ScheduleTrackEditor(
    title: String,
    accentColor: Color,
    windows: List<ScheduleWindow>,
    trackType: TrackType,
    onAddClick: () -> Unit,
    onToggle: (String) -> Unit,
    onDelete: (String) -> Unit,
    onApplyPreset: (List<ScheduleWindow>) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(text = title, style = MaterialTheme.typography.titleSmall, color = accentColor)
            OutlinedButton(
                onClick = onAddClick,
                modifier = Modifier
                    .height(48.dp)
                    .testTag("btn_add_schedule_${trackType.name.lowercase()}"),
                border = BorderStroke(1.dp, HairlineBorder)
            ) {
                Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text(stringResource(R.string.settings_add_window))
            }
        }

        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PresetChip("全天 24h") {
                onApplyPreset(
                    listOf(
                        ScheduleWindow("${trackType.key}_all", "全天 24 小时", 0, 1440, true)
                    )
                )
            }
            PresetChip("白天 08:00-20:00") {
                onApplyPreset(
                    listOf(
                        ScheduleWindow("${trackType.key}_day", "白天时段", 8 * 60, 20 * 60, true)
                    )
                )
            }
            PresetChip("夜间 22:00-07:00") {
                onApplyPreset(
                    listOf(
                        ScheduleWindow("${trackType.key}_night", "夜间跨日值守", 22 * 60, 7 * 60, true)
                    )
                )
            }
        }

        if (windows.isEmpty()) {
            Text(
                text = "当前未设置时段（此轨道不会自动录制）",
                style = MaterialTheme.typography.bodySmall,
                color = TextMuted
            )
        } else {
            windows.forEach { w ->
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = SurfaceElevated,
                    border = BorderStroke(1.dp, HairlineBorder)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = w.label,
                                style = MaterialTheme.typography.titleSmall,
                                color = if (w.enabled) TextPrimary else TextMuted
                            )
                            Text(
                                text = w.formatRange(),
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = MonoFontFamily,
                                color = if (w.enabled) accentColor else TextMuted
                            )
                        }
                        Switch(
                            checked = w.enabled,
                            onCheckedChange = { onToggle(w.id) },
                            colors = SwitchDefaults.colors(checkedTrackColor = accentColor)
                        )
                        IconButton(
                            onClick = { onDelete(w.id) },
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.DeleteOutline,
                                contentDescription = "删除时段",
                                tint = TextSecondary
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PresetChip(label: String, onClick: () -> Unit) {
    FilterChip(
        selected = false,
        onClick = onClick,
        label = { Text(label, style = MaterialTheme.typography.labelSmall) }
    )
}

@Composable
private fun AddScheduleWindowDialog(
    trackType: TrackType,
    onDismiss: () -> Unit,
    onConfirm: (ScheduleWindow) -> Unit
) {
    var label by remember { mutableStateOf(if (trackType == TrackType.VIDEO) "自定义视频时段" else "自定义音频时段") }
    var startHour by remember { mutableIntStateOf(22) }
    var startMinute by remember { mutableIntStateOf(0) }
    var endHour by remember { mutableIntStateOf(7) }
    var endMinute by remember { mutableIntStateOf(0) }

    val startTotal = startHour * 60 + startMinute
    val endTotal = endHour * 60 + endMinute
    val previewWindow = ScheduleWindow("preview", label, startTotal, endTotal, true)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("添加${trackType.label}录制时段") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = label,
                    onValueChange = { label = it },
                    label = { Text("时段名称") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                TimeStepRow(
                    title = "开始时间",
                    hour = startHour,
                    minute = startMinute,
                    onHourDelta = { startHour = (startHour + it + 24) % 24 },
                    onMinuteDelta = { startMinute = (startMinute + it + 60) % 60 }
                )
                TimeStepRow(
                    title = "结束时间",
                    hour = endHour,
                    minute = endMinute,
                    onHourDelta = { endHour = (endHour + it + 24) % 24 },
                    onMinuteDelta = { endMinute = (endMinute + it + 60) % 60 }
                )
                Text(
                    text = "生效区间：${previewWindow.formatRange()}" +
                        if (previewWindow.isCrossMidnight()) "（自动支持跨午夜）" else "",
                    style = MaterialTheme.typography.labelMedium,
                    color = CyanPrimary
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val safeEnd = if (startTotal == endTotal) 1440 else endTotal
                    val safeStart = if (startTotal == endTotal) 0 else startTotal
                    onConfirm(
                        ScheduleWindow(
                            id = UUID.randomUUID().toString().take(8),
                            label = label.ifBlank { "自定义时段" },
                            startMinute = safeStart,
                            endMinute = safeEnd,
                            enabled = true
                        )
                    )
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = CyanPrimary,
                    contentColor = CyanOnPrimary
                )
            ) {
                Icon(Icons.Filled.Save, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("保存时段")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        }
    )
}

@Composable
private fun TimeStepRow(
    title: String,
    hour: Int,
    minute: Int,
    onHourDelta: (Int) -> Unit,
    onMinuteDelta: (Int) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(text = title, style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            TextButton(onClick = { onHourDelta(-1) }) { Text("-1h") }
            Text(
                text = String.format(Locale.US, "%02d:%02d", hour, minute),
                style = MaterialTheme.typography.titleMedium,
                fontFamily = MonoFontFamily,
                color = TextPrimary
            )
            TextButton(onClick = { onHourDelta(1) }) { Text("+1h") }
            TextButton(onClick = { onMinuteDelta(15) }) { Text("+15m") }
        }
    }
}

@Composable
private fun SectionHeaderWithSwitch(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    iconTint: Color,
    title: String,
    checked: Boolean,
    testTag: String,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
            Icon(icon, contentDescription = null, tint = iconTint, modifier = Modifier.size(20.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text(text = title, style = MaterialTheme.typography.titleMedium, color = TextPrimary)
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(testTag),
            colors = SwitchDefaults.colors(checkedTrackColor = iconTint)
        )
    }
}

@Composable
private fun SettingLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = TextSecondary,
        modifier = Modifier.padding(bottom = 6.dp)
    )
}

@Composable
private fun ToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    testTag: String,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(text = title, style = MaterialTheme.typography.titleSmall, color = TextPrimary)
            Text(text = subtitle, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(testTag),
            colors = SwitchDefaults.colors(checkedTrackColor = CyanPrimary)
        )
    }
}
