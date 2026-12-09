package com.example.ui.components

import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.PlaybackParams
import android.view.SurfaceHolder
import android.view.SurfaceView
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material.icons.outlined.HistoryToggleOff
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.data.db.MediaSegmentEntity
import com.example.ui.theme.AmberContainer
import com.example.ui.theme.AmberSecondary
import com.example.ui.theme.CyanContainer
import com.example.ui.theme.CyanOnPrimary
import com.example.ui.theme.CyanPrimary
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.RecordingRed
import com.example.ui.theme.SurfaceElevated
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.viewmodel.MonitorViewModel
import kotlinx.coroutines.delay
import java.io.File
import kotlin.math.abs

/**
 * Synchronized dual-track playback engine for independent Video (.mp4) and Audio (.m4a) segments.
 * - Aligns both MediaPlayers to exact wall-clock timeline cursor.
 * - Seamlessly falls back to Audio-Only visualization when Video track is blank.
 * - Supports 1x / 2x / 4x speed, mute, +-15s skip, and auto-advance across contiguous segments.
 */
@Composable
fun DualTrackPlayerCard(
    dayStartMs: Long,
    cursorOffsetMs: Long,
    activeVideo: MediaSegmentEntity?,
    activeAudio: MediaSegmentEntity?,
    nextAvailableOffsetMs: Long?,
    onSeekOffsetMs: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    var isPlaying by remember { mutableStateOf(false) }
    var isMuted by remember { mutableStateOf(false) }
    var playbackSpeed by remember { mutableFloatStateOf(1.0f) }
    var playerError by remember { mutableStateOf<String?>(null) }

    var surfaceHolder by remember { mutableStateOf<SurfaceHolder?>(null) }
    val videoPlayerRef = remember { mutableStateOf<MediaPlayer?>(null) }
    val audioPlayerRef = remember { mutableStateOf<MediaPlayer?>(null) }
    var loadedVideoId by remember { mutableStateOf<Long?>(null) }
    var loadedAudioId by remember { mutableStateOf<Long?>(null) }
    var videoPrepared by remember { mutableStateOf(false) }
    var audioPrepared by remember { mutableStateOf(false) }
    var videoAspectRatio by remember { mutableFloatStateOf(4f / 3f) }

    val cursorAbsMs = dayStartMs + cursorOffsetMs

    fun releaseVideoPlayer() {
        videoPrepared = false
        loadedVideoId = null
        videoPlayerRef.value?.let { mp ->
            runCatching { mp.stop() }
            runCatching { mp.release() }
        }
        videoPlayerRef.value = null
    }

    fun releaseAudioPlayer() {
        audioPrepared = false
        loadedAudioId = null
        audioPlayerRef.value?.let { mp ->
            runCatching { mp.stop() }
            runCatching { mp.release() }
        }
        audioPlayerRef.value = null
    }

    DisposableEffect(Unit) {
        onDispose {
            releaseVideoPlayer()
            releaseAudioPlayer()
        }
    }

    // Load or swap Video segment when activeVideo or surfaceHolder changes
    LaunchedEffect(activeVideo?.id, surfaceHolder) {
        val seg = activeVideo
        val holder = surfaceHolder
        if (seg == null || holder == null || !File(seg.filePath).exists()) {
            releaseVideoPlayer()
            return@LaunchedEffect
        }
        if (loadedVideoId == seg.id && videoPlayerRef.value != null) {
            runCatching { videoPlayerRef.value?.setDisplay(holder) }
            return@LaunchedEffect
        }

        releaseVideoPlayer()
        playerError = null
        val mp = MediaPlayer()
        runCatching {
            mp.setDataSource(seg.filePath)
            mp.setDisplay(holder)
            mp.setVolume(0f, 0f) // Video track is silent; audio comes from independent track
            mp.setOnVideoSizeChangedListener { _, w, h ->
                if (w > 0 && h > 0) {
                    videoAspectRatio = w.toFloat() / h.toFloat()
                }
            }
            mp.setOnPreparedListener { preparedMp ->
                if (preparedMp.videoWidth > 0 && preparedMp.videoHeight > 0) {
                    videoAspectRatio = preparedMp.videoWidth.toFloat() / preparedMp.videoHeight.toFloat()
                }
                videoPrepared = true
                val seekMs = (cursorAbsMs - seg.startTimeMs).coerceIn(0L, preparedMp.duration.toLong().coerceAtLeast(0L)).toInt()
                runCatching { preparedMp.seekTo(seekMs) }
                applySpeedQuietly(preparedMp, playbackSpeed)
                if (isPlaying) {
                    runCatching { preparedMp.start() }
                }
            }
            mp.setOnErrorListener { _, what, extra ->
                playerError = "视频解码异常 ($what/$extra)"
                true
            }
            mp.prepareAsync()
            videoPlayerRef.value = mp
            loadedVideoId = seg.id
        }.onFailure { err ->
            runCatching { mp.release() }
            playerError = "无法加载视频分片：${err.message}"
        }
    }

    // Load or swap Audio segment when activeAudio changes
    LaunchedEffect(activeAudio?.id) {
        val seg = activeAudio
        if (seg == null || !File(seg.filePath).exists()) {
            releaseAudioPlayer()
            return@LaunchedEffect
        }
        if (loadedAudioId == seg.id && audioPlayerRef.value != null) {
            return@LaunchedEffect
        }

        releaseAudioPlayer()
        val mp = MediaPlayer()
        runCatching {
            mp.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            mp.setDataSource(seg.filePath)
            val vol = if (isMuted) 0f else 1f
            mp.setVolume(vol, vol)
            mp.setOnPreparedListener { preparedMp ->
                audioPrepared = true
                val seekMs = (cursorAbsMs - seg.startTimeMs).coerceIn(0L, preparedMp.duration.toLong().coerceAtLeast(0L)).toInt()
                runCatching { preparedMp.seekTo(seekMs) }
                applySpeedQuietly(preparedMp, playbackSpeed)
                if (isPlaying) {
                    runCatching { preparedMp.start() }
                }
            }
            mp.setOnErrorListener { _, _, _ -> true }
            mp.prepareAsync()
            audioPlayerRef.value = mp
            loadedAudioId = seg.id
        }.onFailure {
            runCatching { mp.release() }
        }
    }

    // Sync play/pause, mute, speed
    LaunchedEffect(isPlaying, isMuted, playbackSpeed, videoPrepared, audioPrepared) {
        val vol = if (isMuted) 0f else 1f
        videoPlayerRef.value?.let { vmp ->
            if (videoPrepared) {
                applySpeedQuietly(vmp, playbackSpeed)
                if (isPlaying && !vmp.isPlaying) runCatching { vmp.start() }
                else if (!isPlaying && vmp.isPlaying) runCatching { vmp.pause() }
            }
        }
        audioPlayerRef.value?.let { amp ->
            if (audioPrepared) {
                runCatching { amp.setVolume(vol, vol) }
                applySpeedQuietly(amp, playbackSpeed)
                if (isPlaying && !amp.isPlaying) runCatching { amp.start() }
                else if (!isPlaying && amp.isPlaying) runCatching { amp.pause() }
            }
        }
    }

    // Seek MediaPlayers whenever user scrubs cursor significantly away from current playback position
    LaunchedEffect(cursorOffsetMs) {
        val targetAbs = dayStartMs + cursorOffsetMs
        if (activeVideo != null && videoPrepared) {
            val vmp = videoPlayerRef.value
            if (vmp != null) {
                val desired = (targetAbs - activeVideo.startTimeMs).coerceIn(0L, vmp.duration.toLong().coerceAtLeast(0L)).toInt()
                if (abs(vmp.currentPosition - desired) > 900) {
                    runCatching { vmp.seekTo(desired) }
                }
            }
        }
        if (activeAudio != null && audioPrepared) {
            val amp = audioPlayerRef.value
            if (amp != null) {
                val desired = (targetAbs - activeAudio.startTimeMs).coerceIn(0L, amp.duration.toLong().coerceAtLeast(0L)).toInt()
                if (abs(amp.currentPosition - desired) > 900) {
                    runCatching { amp.seekTo(desired) }
                }
            }
        }
    }

    // Advance playhead smoothly while playing & keep audio synced to video
    LaunchedEffect(isPlaying, playbackSpeed, activeVideo?.id, activeAudio?.id) {
        if (!isPlaying) return@LaunchedEffect
        var currentOffset = cursorOffsetMs
        while (isPlaying) {
            delay(250L)
            val vSeg = activeVideo
            val aSeg = activeAudio
            val vmp = videoPlayerRef.value
            val amp = audioPlayerRef.value

            val nextOffset: Long? = when {
                vSeg != null && videoPrepared && vmp != null && vmp.isPlaying -> {
                    val absPos = vSeg.startTimeMs + vmp.currentPosition.toLong()
                    // Drift-correct audio to video within 450ms
                    if (aSeg != null && audioPrepared && amp != null && amp.isPlaying) {
                        val expectedAudioPos = (absPos - aSeg.startTimeMs).coerceIn(0L, amp.duration.toLong().coerceAtLeast(0L)).toInt()
                        if (abs(amp.currentPosition - expectedAudioPos) > 450) {
                            runCatching { amp.seekTo(expectedAudioPos) }
                        }
                    }
                    (absPos - dayStartMs).coerceIn(0L, MonitorViewModel.DAY_MS - 1_000L)
                }
                aSeg != null && audioPrepared && amp != null && amp.isPlaying -> {
                    val absPos = aSeg.startTimeMs + amp.currentPosition.toLong()
                    (absPos - dayStartMs).coerceIn(0L, MonitorViewModel.DAY_MS - 1_000L)
                }
                vSeg != null || aSeg != null -> {
                    // Preparing or just finished a segment -> step slightly forward to cross into next contiguous segment
                    (currentOffset + (250f * playbackSpeed).toLong()).coerceAtMost(MonitorViewModel.DAY_MS - 1_000L)
                }
                else -> {
                    // Empty gap reached -> pause automatically
                    isPlaying = false
                    null
                }
            }

            if (nextOffset != null) {
                currentOffset = nextOffset
                onSeekOffsetMs(nextOffset)
            }
        }
    }

    ConsoleCard(modifier = modifier.fillMaxWidth()) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .height(240.dp)
                .clip(MaterialTheme.shapes.small)
                .background(ObsidianBg)
        ) {
            if (activeVideo != null) {
                val containerAspect = if (maxHeight.value > 0f) maxWidth.value / maxHeight.value else 16f / 9f
                val targetRatio = videoAspectRatio.coerceIn(0.3f, 3.5f)
                val (fitW, fitH) = if (containerAspect > targetRatio) {
                    (maxHeight * targetRatio) to maxHeight
                } else {
                    maxWidth to (maxWidth / targetRatio)
                }
                AndroidView(
                    factory = { ctx ->
                        SurfaceView(ctx).apply {
                            holder.addCallback(object : SurfaceHolder.Callback {
                                override fun surfaceCreated(holder: SurfaceHolder) {
                                    surfaceHolder = holder
                                }

                                override fun surfaceChanged(holder: SurfaceHolder, f: Int, w: Int, h: Int) {
                                    surfaceHolder = holder
                                }

                                override fun surfaceDestroyed(holder: SurfaceHolder) {
                                    if (surfaceHolder == holder) surfaceHolder = null
                                }
                            })
                        }
                    },
                    modifier = Modifier
                        .align(Alignment.Center)
                        .size(width = fitW, height = fitH)
                )
            } else if (activeAudio != null) {
                AudioOnlyStage(
                    segment = activeAudio,
                    isPlaying = isPlaying,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Column(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(
                        imageVector = Icons.Outlined.HistoryToggleOff,
                        contentDescription = null,
                        tint = TextMuted,
                        modifier = Modifier.size(36.dp)
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "当前时间点无录制内容（留空）",
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary
                    )
                    if (nextAvailableOffsetMs != null) {
                        Spacer(modifier = Modifier.height(10.dp))
                        FilledTonalButton(
                            onClick = { onSeekOffsetMs(nextAvailableOffsetMs) },
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("btn_jump_next_segment"),
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = CyanContainer,
                                contentColor = CyanPrimary
                            )
                        ) {
                            Icon(Icons.Filled.SkipNext, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("跳至下一录制片段 (${formatOffsetHms(nextAvailableOffsetMs)})")
                        }
                    } else {
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "在监控台启动值守并落盘分片后，视频（青色）与音频（琥珀色）将自动出现在下方双轨时间轴。",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )
                    }
                }
            }

            // Top overlay status badges
            Row(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                StatusPill(
                    label = formatOffsetHms(cursorOffsetMs),
                    dotColor = RecordingRed
                )
                StatusPill(
                    label = if (activeVideo != null) "视频已对齐" else "视频留空",
                    dotColor = if (activeVideo != null) CyanPrimary else TextMuted,
                    backgroundColor = if (activeVideo != null) CyanContainer else SurfaceElevated
                )
                StatusPill(
                    label = if (activeAudio != null) "音频已对齐" else "音频留空",
                    dotColor = if (activeAudio != null) AmberSecondary else TextMuted,
                    backgroundColor = if (activeAudio != null) AmberContainer else SurfaceElevated
                )
            }

            if (playerError != null) {
                Text(
                    text = playerError!!,
                    style = MaterialTheme.typography.labelSmall,
                    color = RecordingRed,
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(12.dp)
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Playback Controls Row
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                IconButton(
                    onClick = { onSeekOffsetMs((cursorOffsetMs - 15_000L).coerceAtLeast(0L)) },
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("btn_seek_back_15s")
                ) {
                    Icon(Icons.Filled.Replay10, contentDescription = "后退15秒", tint = TextPrimary)
                }

                FilledIconButton(
                    onClick = {
                        if (!isPlaying && activeVideo == null && activeAudio == null && nextAvailableOffsetMs != null) {
                            onSeekOffsetMs(nextAvailableOffsetMs)
                            isPlaying = true
                        } else if (activeVideo != null || activeAudio != null) {
                            isPlaying = !isPlaying
                        }
                    },
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("btn_play_pause"),
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = CyanPrimary,
                        contentColor = CyanOnPrimary
                    )
                ) {
                    Icon(
                        imageVector = if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                        contentDescription = if (isPlaying) "暂停" else "播放"
                    )
                }

                IconButton(
                    onClick = { onSeekOffsetMs((cursorOffsetMs + 15_000L).coerceAtMost(MonitorViewModel.DAY_MS - 1_000L)) },
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("btn_seek_fwd_15s")
                ) {
                    Icon(Icons.Filled.Forward10, contentDescription = "前进15秒", tint = TextPrimary)
                }

                IconButton(
                    onClick = { isMuted = !isMuted },
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("btn_toggle_mute")
                ) {
                    Icon(
                        imageVector = if (isMuted) Icons.Filled.VolumeOff else Icons.Filled.VolumeUp,
                        contentDescription = if (isMuted) "取消静音" else "静音",
                        tint = if (isMuted) TextMuted else AmberSecondary
                    )
                }
            }

            // Speed cycle button (1x -> 2x -> 4x)
            OutlinedButton(
                onClick = {
                    playbackSpeed = when (playbackSpeed) {
                        1.0f -> 2.0f
                        2.0f -> 4.0f
                        else -> 1.0f
                    }
                },
                modifier = Modifier
                    .height(48.dp)
                    .testTag("btn_playback_speed"),
                border = BorderStroke(1.dp, HairlineBorder)
            ) {
                Text(
                    text = "${playbackSpeed.toInt()}x 倍速",
                    fontFamily = MonoFontFamily,
                    color = CyanPrimary
                )
            }
        }
    }
}

@Composable
private fun AudioOnlyStage(
    segment: MediaSegmentEntity,
    isPlaying: Boolean,
    modifier: Modifier = Modifier
) {
    val transition = rememberInfiniteTransition(label = "audio_wave")
    val pulse by transition.animateFloat(
        initialValue = 0.25f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 750, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "wave_pulse"
    )

    Column(
        modifier = modifier.padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = Icons.Filled.GraphicEq,
            contentDescription = null,
            tint = AmberSecondary,
            modifier = Modifier.size(34.dp)
        )
        Spacer(modifier = Modifier.height(10.dp))
        Row(
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.height(34.dp)
        ) {
            val weights = listOf(0.4f, 0.85f, 0.6f, 1.0f, 0.55f, 0.9f, 0.45f, 0.75f, 0.5f)
            weights.forEachIndexed { idx, base ->
                val factor = if (isPlaying) {
                    val shifted = if (idx % 2 == 0) pulse else (1.25f - pulse)
                    (base * shifted).coerceIn(0.2f, 1.0f)
                } else {
                    0.22f
                }
                Box(
                    modifier = Modifier
                        .width(5.dp)
                        .height((32f * factor).dp)
                        .clip(RoundedCornerShape(3.dp))
                        .background(AmberSecondary.copy(alpha = 0.85f))
                )
            }
        }
        Spacer(modifier = Modifier.height(10.dp))
        Text(
            text = "当前时段仅音频录制 · ${segment.codecSummary}",
            style = MaterialTheme.typography.titleSmall,
            color = AmberSecondary
        )
        Text(
            text = "文件大小 ${formatBytes(segment.fileSizeBytes)} · 视频轨处于休眠留空",
            style = MaterialTheme.typography.bodySmall,
            color = TextSecondary
        )
    }
}

private fun applySpeedQuietly(mp: MediaPlayer, speed: Float) {
    runCatching {
        val params = PlaybackParams().setSpeed(speed)
        mp.playbackParams = params
    }
}
