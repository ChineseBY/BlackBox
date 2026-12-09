package com.example.domain

import com.example.data.model.MonitorConfig
import com.example.data.model.ScheduleWindow
import com.example.data.model.VideoCodec
import kotlin.math.pow
import kotlin.math.roundToInt

data class StorageEstimate(
    val videoActiveHoursPerDay: Float,
    val audioActiveHoursPerDay: Float,
    val videoGbPerDay: Float,
    val audioGbPerDay: Float,
    val totalGbPerDay: Float,
    val videoCapGb: Float,
    val audioCapGb: Float,
    val estimatedVideoDays: Float,
    val estimatedAudioDays: Float,
    val meetsVideoTarget: Boolean,
    val meetsAudioTarget: Boolean
)

object StorageEstimator {

    private const val CONTAINER_OVERHEAD = 1.04 // ~4% MP4/M4A container & index overhead
    private const val BYTES_PER_GB = 1024.0 * 1024.0 * 1024.0

    /**
     * Computes a realistic low-power surveillance target bitrate (kbps) based on resolution,
     * frame rate, and codec so changing Resolution / FPS / Codec immediately updates both
     * encoder target bitrate and storage retention estimates when autoRecommendedBitrate is ON.
     * Baseline calibrated so 640x480 @ 10fps H.264 = 240 kbps (~2.5 GB/day -> ~7 days in 17.5 GB).
     */
    fun recommendedVideoBitrateKbps(
        width: Int,
        height: Int,
        fps: Int,
        codec: VideoCodec
    ): Int {
        val pixels = (width.coerceAtLeast(160) * height.coerceAtLeast(120)).toDouble()
        val basePixels = 640.0 * 480.0
        val pixelScale = (pixels / basePixels).pow(0.82)
        val fpsScale = (fps.coerceIn(1, 60) / 10.0).pow(0.68)
        val codecFactor = when (codec) {
            VideoCodec.H264 -> 1.0
            VideoCodec.H265 -> 0.68
        }
        val raw = 240.0 * pixelScale * fpsScale * codecFactor
        val snapped = ((raw / 10.0).roundToInt() * 10).coerceIn(60, 8000)
        return snapped
    }

    fun activeMinutesPerDay(windows: List<ScheduleWindow>): Int {
        val activeBitmap = BooleanArray(1440)
        for (window in windows) {
            if (!window.enabled) continue
            for (minute in 0 until 1440) {
                if (window.isActiveAt(minute)) {
                    activeBitmap[minute] = true
                }
            }
        }
        return activeBitmap.count { it }
    }

    fun isNowInSchedule(windows: List<ScheduleWindow>, minuteOfDay: Int): Boolean {
        return windows.any { it.isActiveAt(minuteOfDay) }
    }

    fun estimate(config: MonitorConfig): StorageEstimate {
        val videoMinutes = if (config.videoEnabled) activeMinutesPerDay(config.videoSchedules) else 0
        val audioMinutes = if (config.audioEnabled) activeMinutesPerDay(config.audioSchedules) else 0

        val videoHours = videoMinutes / 60f
        val audioHours = audioMinutes / 60f

        val effectiveVideoKbps = if (config.autoRecommendedBitrate) {
            recommendedVideoBitrateKbps(
                config.videoWidth,
                config.videoHeight,
                config.videoFps,
                config.videoCodec
            )
        } else {
            config.videoBitrateKbps
        }

        val videoBytesPerSec = (effectiveVideoKbps * 1000.0 / 8.0) * CONTAINER_OVERHEAD
        val audioBytesPerSec = (config.audioBitrateKbps * 1000.0 / 8.0) * CONTAINER_OVERHEAD

        val videoGbPerDay = ((videoBytesPerSec * videoMinutes * 60.0) / BYTES_PER_GB).toFloat()
        val audioGbPerDay = ((audioBytesPerSec * audioMinutes * 60.0) / BYTES_PER_GB).toFloat()

        val videoCap = config.effectiveVideoCapGb
        val audioCap = config.audioReservedCapGb

        val estVideoDays = if (videoGbPerDay > 0.0001f) videoCap / videoGbPerDay else 999f
        val estAudioDays = if (audioGbPerDay > 0.0001f) audioCap / audioGbPerDay else 999f

        return StorageEstimate(
            videoActiveHoursPerDay = videoHours,
            audioActiveHoursPerDay = audioHours,
            videoGbPerDay = videoGbPerDay,
            audioGbPerDay = audioGbPerDay,
            totalGbPerDay = videoGbPerDay + audioGbPerDay,
            videoCapGb = videoCap,
            audioCapGb = audioCap,
            estimatedVideoDays = estVideoDays,
            estimatedAudioDays = estAudioDays,
            meetsVideoTarget = !config.videoEnabled || estVideoDays >= config.targetVideoRetentionDays,
            meetsAudioTarget = !config.audioEnabled || estAudioDays >= config.targetAudioRetentionDays
        )
    }
}
