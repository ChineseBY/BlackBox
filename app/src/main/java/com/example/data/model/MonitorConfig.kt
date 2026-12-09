package com.example.data.model

import java.util.Locale

enum class TrackType(val key: String, val label: String) {
    VIDEO("VIDEO", "视频"),
    AUDIO("AUDIO", "音频")
}

enum class VideoResolution(
    val width: Int,
    val height: Int,
    val label: String,
    val hint: String
) {
    P240(320, 240, "240p", "超低带宽 · 极省存储"),
    P480(640, 480, "480p", "极致省电 · 推荐 7 天以上"),
    P720(1280, 720, "720p", "清晰均衡 · 推荐按时段录制"),
    P1080(1920, 1080, "1080p", "高清细节 · 存储消耗较高")
}

enum class VideoCodec(val label: String, val detail: String) {
    H264("H.264", "兼容性极佳 · 浏览器原生播放"),
    H265("H.265", "高效压缩 · 同画质省约 35% 码率")
}

enum class CameraLens(val label: String) {
    BACK("后置摄像头"),
    FRONT("前置摄像头")
}

enum class AppThemeMode(val label: String, val desc: String) {
    DARK("暗色模式", "当前专业暗夜监控台配色，夜间护眼省电"),
    LIGHT("亮色模式", "清爽日间高对比配色，室内明亮环境清晰易读"),
    SYSTEM("跟随系统", "自动随设备深浅色模式切换")
}

enum class AppThemeAccent(val label: String, val desc: String) {
    DEFAULT("经典双色", "暗色青光 · 亮色钴蓝"),
    EMERALD("青松碧", "沉稳松石绿调"),
    VIOLET("星云紫", "现代靛紫高亮"),
    SUNSET("暖阳橙", "高辨识琥珀橙")
}

/**
 * Daily recording window in minutes since midnight [0..1440].
 * Supports normal windows (start < end), full-day (0..1440), and cross-midnight (start > end).
 */
data class ScheduleWindow(
    val id: String,
    val label: String,
    val startMinute: Int,
    val endMinute: Int,
    val enabled: Boolean = true
) {
    fun isFullDay(): Boolean = startMinute == 0 && endMinute == 1440

    fun isCrossMidnight(): Boolean = startMinute > endMinute

    fun isActiveAt(minuteOfDay: Int): Boolean {
        if (!enabled) return false
        val m = minuteOfDay.coerceIn(0, 1439)
        if (isFullDay()) return true
        return if (startMinute < endMinute) {
            m in startMinute until endMinute
        } else {
            m >= startMinute || m < endMinute
        }
    }

    fun durationMinutes(): Int {
        if (!enabled) return 0
        if (isFullDay()) return 1440
        return if (startMinute < endMinute) {
            endMinute - startMinute
        } else {
            (1440 - startMinute) + endMinute
        }
    }

    fun formatRange(): String {
        if (isFullDay()) return "00:00 - 24:00 (全天)"
        val suffix = if (isCrossMidnight()) " (次日)" else ""
        return "${formatMinute(startMinute)} - ${formatMinute(endMinute)}$suffix"
    }

    companion object {
        fun formatMinute(minute: Int): String {
            val clamped = minute.coerceIn(0, 1440)
            val h = clamped / 60
            val m = clamped % 60
            return String.format(Locale.US, "%02d:%02d", h, m)
        }
    }
}

data class MonitorConfig(
    // Video track settings (supports any custom width x height, fps, bitrate)
    val videoEnabled: Boolean = true,
    val videoWidth: Int = 640,
    val videoHeight: Int = 480,
    val videoFps: Int = 10,
    val videoBitrateKbps: Int = 240,
    val autoRecommendedBitrate: Boolean = true,
    val videoCodec: VideoCodec = VideoCodec.H264,
    val cameraLens: CameraLens = CameraLens.BACK,
    val videoSegmentMinutes: Int = 15,
    val videoSchedules: List<ScheduleWindow> = defaultVideoSchedules(),

    // Independent continuous audio track settings
    val audioEnabled: Boolean = true,
    val audioBitrateKbps: Int = 16,
    val audioSampleRateHz: Int = 16000,
    val audioSegmentMinutes: Int = 30,
    val audioSchedules: List<ScheduleWindow> = defaultAudioSchedules(),

    // Storage quota & retention policy
    val totalStorageCapGb: Float = 20.0f,
    val audioReservedCapGb: Float = 2.5f,
    val targetVideoRetentionDays: Int = 7,
    val targetAudioRetentionDays: Int = 14,
    val autoCleanupEnabled: Boolean = true,

    // Power & ColorOS 13 stability options
    val localPreviewEnabled: Boolean = false,
    val keepPartialWakeLock: Boolean = true,
    val autoStartOnBoot: Boolean = true,

    // Per-lens manual preview orientation & mirror (remembered independently for Back & Front)
    val backRotationDeg: Int = 0,
    val backMirrored: Boolean = false,
    val frontRotationDeg: Int = 0,
    val frontMirrored: Boolean = true,

    // App appearance (Dark mode = current console UI; Light mode = fresh daylight palette)
    val themeMode: AppThemeMode = AppThemeMode.DARK,
    val themeAccent: AppThemeAccent = AppThemeAccent.DEFAULT,

    // Embedded lightweight HTTP server settings
    val serverEnabled: Boolean = false,
    val serverPort: Int = 8088,
    val serverPasswordHash: String = "",
    val serverPasswordSalt: String = "",
    val allowRemoteLivePreview: Boolean = true
) {
    val videoResolutionLabel: String
        get() = "${videoWidth}×${videoHeight}"

    val currentLensRotationDeg: Int
        get() = when (cameraLens) {
            CameraLens.BACK -> backRotationDeg
            CameraLens.FRONT -> frontRotationDeg
        }

    val currentLensMirrored: Boolean
        get() = when (cameraLens) {
            CameraLens.BACK -> backMirrored
            CameraLens.FRONT -> frontMirrored
        }

    fun withRotatedCurrentLens(): MonitorConfig {
        val next = (currentLensRotationDeg + 90) % 360
        return when (cameraLens) {
            CameraLens.BACK -> copy(backRotationDeg = next)
            CameraLens.FRONT -> copy(frontRotationDeg = next)
        }
    }

    fun withToggledMirrorCurrentLens(): MonitorConfig {
        return when (cameraLens) {
            CameraLens.BACK -> copy(backMirrored = !backMirrored)
            CameraLens.FRONT -> copy(frontMirrored = !frontMirrored)
        }
    }

    val hasServerPassword: Boolean
        get() = serverPasswordHash.isNotBlank()

    val effectiveVideoCapGb: Float
        get() = (totalStorageCapGb - audioReservedCapGb).coerceAtLeast(1.0f)

    companion object {
        fun defaultVideoSchedules(): List<ScheduleWindow> = listOf(
            ScheduleWindow(
                id = "video_all_day",
                label = "全天视频值守",
                startMinute = 0,
                endMinute = 1440,
                enabled = true
            )
        )

        fun defaultAudioSchedules(): List<ScheduleWindow> = listOf(
            ScheduleWindow(
                id = "audio_all_day",
                label = "24 小时持续音频",
                startMinute = 0,
                endMinute = 1440,
                enabled = true
            )
        )
    }
}
