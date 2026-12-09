package com.example.ui.screens

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.outlined.Today
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.db.MediaSegmentEntity
import com.example.data.model.TrackType
import com.example.ui.components.ConsoleCard
import com.example.ui.components.DualTrackPlayerCard
import com.example.ui.components.StatusPill
import com.example.ui.components.formatBytes
import com.example.ui.components.formatOffsetHms
import com.example.ui.theme.AmberSecondary
import com.example.ui.theme.CyanContainer
import com.example.ui.theme.CyanPrimary
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.RecordingRed
import com.example.ui.theme.RecordingRedBg
import com.example.ui.theme.SurfaceElevated
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.viewmodel.MonitorViewModel
import com.example.ui.viewmodel.TimelineZoom
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TimelineScreen(
    selectedDayStartMs: Long,
    visibleDurationMs: Long,
    cursorOffsetMs: Long,
    segments: List<MediaSegmentEntity>,
    onShiftDay: (Int) -> Unit,
    onJumpToday: () -> Unit,
    onSelectZoom: (TimelineZoom) -> Unit,
    onZoomVisibleMs: (Long) -> Unit,
    onSeekOffsetMs: (Long) -> Unit,
    onDeleteSegment: (MediaSegmentEntity) -> Unit,
    modifier: Modifier = Modifier
) {
    val videoSegments = remember(segments) { segments.filter { it.trackType == TrackType.VIDEO.key } }
    val audioSegments = remember(segments) { segments.filter { it.trackType == TrackType.AUDIO.key } }

    val cursorAbsMs = selectedDayStartMs + cursorOffsetMs
    val activeVideo = remember(videoSegments, cursorAbsMs) {
        videoSegments.firstOrNull { cursorAbsMs in it.startTimeMs..it.endTimeMs }
    }
    val activeAudio = remember(audioSegments, cursorAbsMs) {
        audioSegments.firstOrNull { cursorAbsMs in it.startTimeMs..it.endTimeMs }
    }

    val nextAvailableOffsetMs = remember(segments, cursorAbsMs, selectedDayStartMs) {
        val nextSeg = segments.firstOrNull { it.startTimeMs > cursorAbsMs }
            ?: segments.firstOrNull()
        nextSeg?.let {
            (it.startTimeMs - selectedDayStartMs).coerceIn(0L, MonitorViewModel.DAY_MS - 1_000L)
        }
    }

    val dateLabel = remember(selectedDayStartMs) {
        SimpleDateFormat("yyyy_MM_dd (EEE)", Locale.CHINA).format(Date(selectedDayStartMs))
    }
    val isToday = selectedDayStartMs >= MonitorViewModel.startOfTodayMs()

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Header + Date Controls
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    text = stringResource(R.string.timeline_title),
                    style = MaterialTheme.typography.headlineSmall,
                    color = TextPrimary
                )
                Text(
                    text = "视频 ${videoSegments.size} 段 · 音频 ${audioSegments.size} 段",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                IconButton(
                    onClick = { onShiftDay(-1) },
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("btn_timeline_prev_day")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                        contentDescription = "前一天",
                        tint = TextPrimary
                    )
                }
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = SurfaceElevated,
                    border = BorderStroke(1.dp, HairlineBorder)
                ) {
                    Text(
                        text = dateLabel,
                        style = MaterialTheme.typography.labelMedium,
                        fontFamily = MonoFontFamily,
                        color = TextPrimary,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                    )
                }
                IconButton(
                    onClick = { onShiftDay(1) },
                    enabled = !isToday,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("btn_timeline_next_day")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = "后一天",
                        tint = if (isToday) TextMuted else TextPrimary
                    )
                }
                OutlinedButton(
                    onClick = onJumpToday,
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("btn_timeline_today"),
                    border = BorderStroke(1.dp, HairlineBorder)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Today,
                        contentDescription = null,
                        tint = CyanPrimary,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(stringResource(R.string.timeline_today))
                }
            }
        }

        // Real Synchronized Video + Audio Player Card
        DualTrackPlayerCard(
            dayStartMs = selectedDayStartMs,
            cursorOffsetMs = cursorOffsetMs,
            activeVideo = activeVideo,
            activeAudio = activeAudio,
            nextAvailableOffsetMs = nextAvailableOffsetMs,
            onSeekOffsetMs = onSeekOffsetMs
        )

        // Video-Editor-Style Dual-Track Timeline Card (Fixed Center Playhead + Pinch-to-Zoom + Free Pan)
        ConsoleCard(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    StatusPill(
                        label = formatOffsetHms(cursorOffsetMs),
                        dotColor = RecordingRed,
                        backgroundColor = RecordingRedBg
                    )
                    val trackStatus = when {
                        activeVideo != null && activeAudio != null -> "音视频同步"
                        activeVideo != null -> "仅视频"
                        activeAudio != null -> "仅音频"
                        else -> "留空区域"
                    }
                    Text(
                        text = "$trackStatus · 视野 ${formatVisibleSpan(visibleDurationMs)}",
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = MonoFontFamily,
                        color = TextSecondary
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    TrackLegendDot(label = "视频轨", color = CyanPrimary)
                    TrackLegendDot(label = "音频轨", color = AmberSecondary)
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                TimelineZoom.entries.forEach { z ->
                    val isNearPreset = abs(visibleDurationMs - z.visibleDurationMs) < z.visibleDurationMs / 10L
                    FilterChip(
                        selected = isNearPreset,
                        onClick = { onSelectZoom(z) },
                        label = { Text(z.label, style = MaterialTheme.typography.labelSmall) },
                        modifier = Modifier.testTag("chip_zoom_${z.name.lowercase()}"),
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = CyanContainer,
                            selectedLabelColor = CyanPrimary
                        )
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            VideoEditorTimelineCanvas(
                dayStartMs = selectedDayStartMs,
                visibleDurationMs = visibleDurationMs,
                cursorOffsetMs = cursorOffsetMs,
                videoSegments = videoSegments,
                audioSegments = audioSegments,
                onZoomVisibleMs = onZoomVisibleMs,
                onSeekOffsetMs = onSeekOffsetMs
            )

            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "剪辑轨道操作：单指左右滑动轨道定位任意时刻（含留空区域），双指捏合自由缩放刻度（2分钟–24小时），轻点轨道可直接跳转。",
                style = MaterialTheme.typography.bodySmall,
                color = TextMuted
            )
        }

        // Day Segment List (Quick Jump & Delete)
        if (segments.isNotEmpty()) {
            ConsoleCard(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = "当日已落盘分片清单（点击跳转播放）",
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary
                )
                Spacer(modifier = Modifier.height(10.dp))
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    segments.reversed().take(40).forEach { seg ->
                        val isVideo = seg.trackType == TrackType.VIDEO.key
                        val accent = if (isVideo) CyanPrimary else AmberSecondary
                        val startFmt = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date(seg.startTimeMs))
                        val endFmt = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date(seg.endTimeMs))

                        Surface(
                            shape = MaterialTheme.shapes.small,
                            color = SurfaceElevated,
                            border = BorderStroke(1.dp, HairlineBorder),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    val targetOffset = (seg.startTimeMs - selectedDayStartMs)
                                        .coerceIn(0L, MonitorViewModel.DAY_MS - 1_000L)
                                    onSeekOffsetMs(targetOffset)
                                }
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(
                                        imageVector = if (isVideo) Icons.Filled.Videocam else Icons.Filled.GraphicEq,
                                        contentDescription = null,
                                        tint = accent,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Column {
                                        Text(
                                            text = "$startFmt - $endFmt",
                                            style = MaterialTheme.typography.labelMedium,
                                            fontFamily = MonoFontFamily,
                                            color = TextPrimary
                                        )
                                        Text(
                                            text = "${seg.codecSummary} · ${formatBytes(seg.fileSizeBytes)}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = TextSecondary
                                        )
                                    }
                                }

                                IconButton(
                                    onClick = { onDeleteSegment(seg) },
                                    modifier = Modifier.size(48.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.DeleteOutline,
                                        contentDescription = "删除分片",
                                        tint = TextSecondary
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(72.dp))
    }
}

@Composable
private fun TrackLegendDot(label: String, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(9.dp)
                .clip(CircleShape)
                .background(color)
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(text = label, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
    }
}

/**
 * Video-editor-style NLE dual-track timeline:
 * - Fixed red playhead at horizontal center; tracks slide smoothly underneath across both
 *   recorded blocks and blank gaps all the way from 00:00:00 to 23:59:59.
 * - Single-finger drag pans tracks smoothly; two-finger pinch zooms continuously (2 min .. 24 h);
 *   tap jumps directly to tapped timestamp.
 */
@Composable
private fun VideoEditorTimelineCanvas(
    dayStartMs: Long,
    visibleDurationMs: Long,
    cursorOffsetMs: Long,
    videoSegments: List<MediaSegmentEntity>,
    audioSegments: List<MediaSegmentEntity>,
    onZoomVisibleMs: (Long) -> Unit,
    onSeekOffsetMs: (Long) -> Unit
) {
    val dayDurationMs = MonitorViewModel.DAY_MS
    val minVisibleMs = MonitorViewModel.MIN_TIMELINE_VISIBLE_MS
    val density = LocalDensity.current

    // Always up-to-date references so pointerInput(Unit) NEVER cancels mid-drag or mid-pinch!
    val currentCursorState by rememberUpdatedState(cursorOffsetMs)
    val currentVisibleState by rememberUpdatedState(visibleDurationMs)
    val currentOnSeek by rememberUpdatedState(onSeekOffsetMs)
    val currentOnZoom by rememberUpdatedState(onZoomVisibleMs)

    val rulerTextPaint = remember(density) {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = TextMuted.toArgb()
            textSize = with(density) { 10.5.dp.toPx() }
            typeface = Typeface.MONOSPACE
            textAlign = Paint.Align.CENTER
        }
    }

    val windowStartMs = cursorOffsetMs - visibleDurationMs / 2L
    val windowEndMs = windowStartMs + visibleDurationMs

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(142.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(ObsidianBg)
            .testTag("dual_track_timeline_canvas")
            .pointerInput(Unit) {
                awaitEachGesture {
                    val firstDown = awaitFirstDown(requireUnconsumed = false)
                    var activeCursor = currentCursorState.toDouble()
                    var activeVisible = currentVisibleState.toDouble()
                    var interacted = false
                    var horizontalLocked = false
                    var totalAbsDx = 0f
                    var totalAbsDy = 0f
                    val downPos = firstDown.position
                    val canvasW = size.width.coerceAtLeast(1).toDouble()

                    while (true) {
                        val event = awaitPointerEvent()
                        val pressed = event.changes.filter { it.pressed }
                        if (pressed.isEmpty()) break

                        if (pressed.size >= 2) {
                            interacted = true
                            horizontalLocked = true
                            val zoom = event.calculateZoom()
                            val pan = event.calculatePan()

                            if (zoom.isFinite() && zoom > 0.01f && abs(zoom - 1f) > 0.002f) {
                                activeVisible = (activeVisible / zoom.toDouble())
                                    .coerceIn(minVisibleMs.toDouble(), dayDurationMs.toDouble())
                                currentOnZoom(activeVisible.toLong())
                            }
                            if (abs(pan.x) > 0.1f) {
                                val deltaMs = (-pan.x.toDouble() / canvasW) * activeVisible
                                activeCursor = (activeCursor + deltaMs)
                                    .coerceIn(0.0, (dayDurationMs - 1_000L).toDouble())
                                currentOnSeek(activeCursor.toLong())
                            }
                            event.changes.forEach { it.consume() }
                        } else {
                            val change = pressed.first()
                            val dx = change.position.x - change.previousPosition.x
                            val dy = change.position.y - change.previousPosition.y
                            totalAbsDx += abs(dx)
                            totalAbsDy += abs(dy)

                            if (!horizontalLocked && (totalAbsDx > 10f || totalAbsDy > 10f)) {
                                if (totalAbsDx >= totalAbsDy * 0.75f) {
                                    horizontalLocked = true
                                    interacted = true
                                } else {
                                    // Vertical scroll intent -> yield cleanly to parent ScrollView
                                    interacted = true
                                    break
                                }
                            }

                            if (horizontalLocked) {
                                change.consume()
                                if (abs(dx) > 0.05f) {
                                    // Video editor pan: drag tracks left -> advance time forward; drag right -> go earlier
                                    val deltaMs = (-dx.toDouble() / canvasW) * activeVisible
                                    activeCursor = (activeCursor + deltaMs)
                                        .coerceIn(0.0, (dayDurationMs - 1_000L).toDouble())
                                    currentOnSeek(activeCursor.toLong())
                                }
                            }
                        }
                    }

                    // Clean tap -> seek playhead directly to tapped timestamp (works in blank gaps too!)
                    if (!interacted) {
                        val fracFromCenter = (downPos.x.toDouble() - canvasW / 2.0) / canvasW
                        val target = (activeCursor + fracFromCenter * activeVisible)
                            .toLong()
                            .coerceIn(0L, dayDurationMs - 1_000L)
                        currentOnSeek(target)
                    }
                }
            }
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val spanF = visibleDurationMs.coerceAtLeast(1L).toFloat()

            val rulerHeight = 28.dp.toPx()
            val laneTopPad = 8.dp.toPx()
            val laneHeight = 38.dp.toPx()
            val laneGap = 12.dp.toPx()
            val videoTop = rulerHeight + laneTopPad
            val audioTop = videoTop + laneHeight + laneGap
            val corner = CornerRadius(5.dp.toPx(), 5.dp.toPx())

            fun msToX(offsetMs: Long): Float = ((offsetMs - windowStartMs).toFloat() / spanF) * w

            // 1. Ruler background strip
            drawRect(
                color = SurfaceElevated.copy(alpha = 0.45f),
                topLeft = Offset.Zero,
                size = Size(w, rulerHeight)
            )
            drawLine(
                color = HairlineBorder,
                start = Offset(0f, rulerHeight),
                end = Offset(w, rulerHeight),
                strokeWidth = 1f
            )

            // 2. Active day region [00:00..24:00] lanes (blank areas stay clean SurfaceElevated)
            val dayLeftX = msToX(0L).coerceIn(0f, w)
            val dayRightX = msToX(dayDurationMs).coerceIn(0f, w)
            val dayWidthPx = (dayRightX - dayLeftX).coerceAtLeast(0f)

            if (dayWidthPx > 0f) {
                drawRoundRect(
                    color = SurfaceElevated.copy(alpha = 0.65f),
                    topLeft = Offset(dayLeftX, videoTop),
                    size = Size(dayWidthPx, laneHeight),
                    cornerRadius = corner
                )
                drawRoundRect(
                    color = SurfaceElevated.copy(alpha = 0.65f),
                    topLeft = Offset(dayLeftX, audioTop),
                    size = Size(dayWidthPx, laneHeight),
                    cornerRadius = corner
                )
            }

            // 3. Out-of-day boundary shading (< 00:00 or > 24:00)
            val outOfBoundsColor = Color(0xFF05070A).copy(alpha = 0.72f)
            if (dayLeftX > 0f) {
                drawRect(outOfBoundsColor, Offset(0f, rulerHeight), Size(dayLeftX, h - rulerHeight))
                drawLine(HairlineBorder, Offset(dayLeftX, rulerHeight), Offset(dayLeftX, h), strokeWidth = 1.5f)
            }
            if (dayRightX < w) {
                drawRect(outOfBoundsColor, Offset(dayRightX, rulerHeight), Size(w - dayRightX, h - rulerHeight))
                drawLine(HairlineBorder, Offset(dayRightX, rulerHeight), Offset(dayRightX, h), strokeWidth = 1.5f)
            }

            // 4. Adaptive scrolling time ruler ticks & vertical gridlines
            val (majorStepMs, minorStepMs, showSeconds) = chooseRulerStep(visibleDurationMs)
            val firstMinor = ((windowStartMs.coerceAtLeast(0L) / minorStepMs) * minorStepMs)
            val lastTick = windowEndMs.coerceAtMost(dayDurationMs)
            var t = firstMinor
            while (t <= lastTick) {
                if (t in 0L..dayDurationMs) {
                    val x = msToX(t)
                    val isMajor = t % majorStepMs == 0L
                    if (isMajor) {
                        drawLine(
                            color = HairlineBorder.copy(alpha = 0.55f),
                            start = Offset(x, rulerHeight - 8.dp.toPx()),
                            end = Offset(x, h),
                            strokeWidth = 1f
                        )
                        val label = formatRulerTick(t, showSeconds)
                        drawIntoCanvas { canvas ->
                            canvas.nativeCanvas.drawText(
                                label,
                                x,
                                rulerHeight - 11.dp.toPx(),
                                rulerTextPaint
                            )
                        }
                    } else {
                        drawLine(
                            color = HairlineBorder.copy(alpha = 0.5f),
                            start = Offset(x, rulerHeight - 5.dp.toPx()),
                            end = Offset(x, rulerHeight),
                            strokeWidth = 1f
                        )
                    }
                }
                t += minorStepMs
            }

            // 5. Video & Audio recorded blocks (unrecorded regions remain blank!)
            drawTrackSegments(
                segments = videoSegments,
                dayStartMs = dayStartMs,
                windowStartOffset = windowStartMs,
                windowEndOffset = windowEndMs,
                trackTop = videoTop,
                trackHeight = laneHeight,
                color = CyanPrimary,
                corner = corner
            )
            drawTrackSegments(
                segments = audioSegments,
                dayStartMs = dayStartMs,
                windowStartOffset = windowStartMs,
                windowEndOffset = windowEndMs,
                trackTop = audioTop,
                trackHeight = laneHeight,
                color = AmberSecondary,
                corner = corner
            )

            // 6. Fixed center red NLE playhead
            val centerX = w / 2f
            drawLine(
                color = RecordingRed,
                start = Offset(centerX, 6.dp.toPx()),
                end = Offset(centerX, h),
                strokeWidth = 2.dp.toPx()
            )
            val headR = 6.dp.toPx()
            val diamond = Path().apply {
                moveTo(centerX, 1.dp.toPx())
                lineTo(centerX + headR, 1.dp.toPx() + headR)
                lineTo(centerX, 1.dp.toPx() + headR * 2f)
                lineTo(centerX - headR, 1.dp.toPx() + headR)
                close()
            }
            drawPath(path = diamond, color = RecordingRed)
        }
    }
}

private data class RulerStep(val majorMs: Long, val minorMs: Long, val showSeconds: Boolean)

private fun chooseRulerStep(visibleMs: Long): RulerStep = when {
    visibleMs >= 16L * 3600_000L -> RulerStep(4L * 3600_000L, 1L * 3600_000L, false)
    visibleMs >= 8L * 3600_000L -> RulerStep(2L * 3600_000L, 30L * 60_000L, false)
    visibleMs >= 3L * 3600_000L -> RulerStep(1L * 3600_000L, 15L * 60_000L, false)
    visibleMs >= 1L * 3600_000L -> RulerStep(15L * 60_000L, 5L * 60_000L, false)
    visibleMs >= 20L * 60_000L -> RulerStep(5L * 60_000L, 1L * 60_000L, false)
    visibleMs >= 6L * 60_000L -> RulerStep(2L * 60_000L, 30_000L, false)
    else -> RulerStep(30_000L, 10_000L, true)
}

private fun formatRulerTick(offsetMs: Long, showSeconds: Boolean): String {
    if (offsetMs >= MonitorViewModel.DAY_MS) return if (showSeconds) "24:00:00" else "24:00"
    val full = formatOffsetHms(offsetMs.coerceAtLeast(0L))
    return if (showSeconds) full else full.substring(0, 5)
}

private fun formatVisibleSpan(ms: Long): String {
    val totalMin = (ms / 60_000L).coerceAtLeast(1L)
    return if (totalMin >= 60L) {
        val hours = ms / 3600_000f
        String.format(Locale.US, "%.1fh", hours)
    } else {
        "${totalMin}m"
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawTrackSegments(
    segments: List<MediaSegmentEntity>,
    dayStartMs: Long,
    windowStartOffset: Long,
    windowEndOffset: Long,
    trackTop: Float,
    trackHeight: Float,
    color: Color,
    corner: CornerRadius
) {
    val visibleSpan = (windowEndOffset - windowStartOffset).coerceAtLeast(1L).toFloat()
    for (seg in segments) {
        val segStart = (seg.startTimeMs - dayStartMs).coerceIn(0L, MonitorViewModel.DAY_MS)
        val segEnd = (seg.endTimeMs - dayStartMs).coerceIn(segStart, MonitorViewModel.DAY_MS)
        if (segEnd <= windowStartOffset || segStart >= windowEndOffset) continue

        val clampedStart = segStart.coerceAtLeast(windowStartOffset)
        val clampedEnd = segEnd.coerceAtMost(windowEndOffset)
        val leftX = ((clampedStart - windowStartOffset) / visibleSpan) * size.width
        val rightX = ((clampedEnd - windowStartOffset) / visibleSpan) * size.width
        val barWidth = (rightX - leftX).coerceAtLeast(3.dp.toPx())

        drawRoundRect(
            color = color.copy(alpha = 0.86f),
            topLeft = Offset(leftX, trackTop + 3.dp.toPx()),
            size = Size(barWidth, trackHeight - 6.dp.toPx()),
            cornerRadius = corner
        )
    }
}
