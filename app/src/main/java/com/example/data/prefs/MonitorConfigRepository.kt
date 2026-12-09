package com.example.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.data.model.AppThemeAccent
import com.example.data.model.AppThemeMode
import com.example.data.model.CameraLens
import com.example.data.model.MonitorConfig
import com.example.data.model.ScheduleWindow
import com.example.data.model.VideoCodec
import com.example.data.model.VideoResolution
import com.example.domain.StorageEstimator
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

private val Context.monitorDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "quietguard_monitor_config"
)

class MonitorConfigRepository(private val context: Context) {

    private object Keys {
        val VIDEO_ENABLED = booleanPreferencesKey("video_enabled")
        val VIDEO_RESOLUTION = stringPreferencesKey("video_resolution") // Legacy migration fallback
        val VIDEO_WIDTH = intPreferencesKey("video_width")
        val VIDEO_HEIGHT = intPreferencesKey("video_height")
        val VIDEO_FPS = intPreferencesKey("video_fps")
        val VIDEO_BITRATE_KBPS = intPreferencesKey("video_bitrate_kbps")
        val AUTO_REC_BITRATE = booleanPreferencesKey("auto_rec_bitrate")
        val VIDEO_CODEC = stringPreferencesKey("video_codec")
        val CAMERA_LENS = stringPreferencesKey("camera_lens")
        val VIDEO_SEGMENT_MIN = intPreferencesKey("video_segment_min")
        val VIDEO_SCHEDULES = stringPreferencesKey("video_schedules")

        val AUDIO_ENABLED = booleanPreferencesKey("audio_enabled")
        val AUDIO_BITRATE_KBPS = intPreferencesKey("audio_bitrate_kbps")
        val AUDIO_SAMPLE_RATE = intPreferencesKey("audio_sample_rate")
        val AUDIO_SEGMENT_MIN = intPreferencesKey("audio_segment_min")
        val AUDIO_SCHEDULES = stringPreferencesKey("audio_schedules")

        val TOTAL_CAP_GB = floatPreferencesKey("total_cap_gb")
        val AUDIO_RESERVED_CAP_GB = floatPreferencesKey("audio_reserved_cap_gb")
        val TARGET_VIDEO_DAYS = intPreferencesKey("target_video_days")
        val TARGET_AUDIO_DAYS = intPreferencesKey("target_audio_days")
        val AUTO_CLEANUP = booleanPreferencesKey("auto_cleanup")

        val LOCAL_PREVIEW_ENABLED = booleanPreferencesKey("local_preview_enabled")
        val KEEP_WAKELOCK = booleanPreferencesKey("keep_wakelock")
        val AUTO_START_BOOT = booleanPreferencesKey("auto_start_boot")

        val BACK_ROTATION_DEG = intPreferencesKey("back_rotation_deg")
        val BACK_MIRRORED = booleanPreferencesKey("back_mirrored")
        val FRONT_ROTATION_DEG = intPreferencesKey("front_rotation_deg")
        val FRONT_MIRRORED = booleanPreferencesKey("front_mirrored")

        val THEME_MODE = stringPreferencesKey("theme_mode")
        val THEME_ACCENT = stringPreferencesKey("theme_accent")

        val SERVER_ENABLED = booleanPreferencesKey("server_enabled")
        val SERVER_PORT = intPreferencesKey("server_port")
        val SERVER_PASS_HASH = stringPreferencesKey("server_pass_hash")
        val SERVER_PASS_SALT = stringPreferencesKey("server_pass_salt")
        val ALLOW_REMOTE_LIVE = booleanPreferencesKey("allow_remote_live")
    }

    val configFlow: Flow<MonitorConfig> = context.monitorDataStore.data.map(::readConfig)

    private fun readConfig(p: Preferences): MonitorConfig {
        val default = MonitorConfig()
        val legacyRes = p[Keys.VIDEO_RESOLUTION]?.let { name ->
            VideoResolution.entries.firstOrNull { it.name == name }
        }
        val width = (p[Keys.VIDEO_WIDTH] ?: legacyRes?.width ?: default.videoWidth).coerceIn(160, 3840)
        val height = (p[Keys.VIDEO_HEIGHT] ?: legacyRes?.height ?: default.videoHeight).coerceIn(120, 2160)
        val fps = (p[Keys.VIDEO_FPS] ?: default.videoFps).coerceIn(1, 60)
        val codec = p[Keys.VIDEO_CODEC]?.let { name ->
            VideoCodec.entries.firstOrNull { it.name == name }
        } ?: default.videoCodec
        val autoBitrate = p[Keys.AUTO_REC_BITRATE] ?: default.autoRecommendedBitrate
        val storedBitrate = (p[Keys.VIDEO_BITRATE_KBPS] ?: default.videoBitrateKbps).coerceIn(50, 8000)
        val effectiveBitrate = if (autoBitrate) {
            StorageEstimator.recommendedVideoBitrateKbps(width, height, fps, codec)
        } else {
            storedBitrate
        }

        return MonitorConfig(
            videoEnabled = p[Keys.VIDEO_ENABLED] ?: default.videoEnabled,
            videoWidth = width,
            videoHeight = height,
            videoFps = fps,
            videoBitrateKbps = effectiveBitrate,
            autoRecommendedBitrate = autoBitrate,
            videoCodec = codec,
            cameraLens = p[Keys.CAMERA_LENS]?.let { name ->
                CameraLens.entries.firstOrNull { it.name == name }
            } ?: default.cameraLens,
            videoSegmentMinutes = (p[Keys.VIDEO_SEGMENT_MIN] ?: default.videoSegmentMinutes).coerceIn(1, 120),
            videoSchedules = p[Keys.VIDEO_SCHEDULES]?.let(::decodeSchedules)
                ?: default.videoSchedules,

            audioEnabled = p[Keys.AUDIO_ENABLED] ?: default.audioEnabled,
            audioBitrateKbps = (p[Keys.AUDIO_BITRATE_KBPS] ?: default.audioBitrateKbps).coerceIn(8, 128),
            audioSampleRateHz = (p[Keys.AUDIO_SAMPLE_RATE] ?: default.audioSampleRateHz).coerceIn(8000, 48000),
            audioSegmentMinutes = (p[Keys.AUDIO_SEGMENT_MIN] ?: default.audioSegmentMinutes).coerceIn(5, 180),
            audioSchedules = p[Keys.AUDIO_SCHEDULES]?.let(::decodeSchedules)
                ?: default.audioSchedules,

            totalStorageCapGb = (p[Keys.TOTAL_CAP_GB] ?: default.totalStorageCapGb).coerceIn(5f, 256f),
            audioReservedCapGb = (p[Keys.AUDIO_RESERVED_CAP_GB] ?: default.audioReservedCapGb).coerceIn(0.5f, 32f),
            targetVideoRetentionDays = (p[Keys.TARGET_VIDEO_DAYS] ?: default.targetVideoRetentionDays).coerceIn(1, 60),
            targetAudioRetentionDays = (p[Keys.TARGET_AUDIO_DAYS] ?: default.targetAudioRetentionDays).coerceIn(1, 180),
            autoCleanupEnabled = p[Keys.AUTO_CLEANUP] ?: default.autoCleanupEnabled,

            localPreviewEnabled = p[Keys.LOCAL_PREVIEW_ENABLED] ?: default.localPreviewEnabled,
            keepPartialWakeLock = p[Keys.KEEP_WAKELOCK] ?: default.keepPartialWakeLock,
            autoStartOnBoot = p[Keys.AUTO_START_BOOT] ?: default.autoStartOnBoot,

            backRotationDeg = ((p[Keys.BACK_ROTATION_DEG] ?: default.backRotationDeg) % 360 + 360) % 360,
            backMirrored = p[Keys.BACK_MIRRORED] ?: default.backMirrored,
            frontRotationDeg = ((p[Keys.FRONT_ROTATION_DEG] ?: default.frontRotationDeg) % 360 + 360) % 360,
            frontMirrored = p[Keys.FRONT_MIRRORED] ?: default.frontMirrored,

            themeMode = p[Keys.THEME_MODE]?.let { name ->
                AppThemeMode.entries.firstOrNull { it.name == name }
            } ?: default.themeMode,
            themeAccent = p[Keys.THEME_ACCENT]?.let { name ->
                AppThemeAccent.entries.firstOrNull { it.name == name }
            } ?: default.themeAccent,

            serverEnabled = p[Keys.SERVER_ENABLED] ?: default.serverEnabled,
            serverPort = (p[Keys.SERVER_PORT] ?: default.serverPort).coerceIn(1024, 65535),
            serverPasswordHash = p[Keys.SERVER_PASS_HASH] ?: default.serverPasswordHash,
            serverPasswordSalt = p[Keys.SERVER_PASS_SALT] ?: default.serverPasswordSalt,
            allowRemoteLivePreview = p[Keys.ALLOW_REMOTE_LIVE] ?: default.allowRemoteLivePreview
        )
    }

    suspend fun updateConfig(transform: (MonitorConfig) -> MonitorConfig) {
        context.monitorDataStore.edit { prefs ->
            val current = readConfig(prefs)
            val updated = transform(current)
            val safeAudioCap = updated.audioReservedCapGb
                .coerceIn(0.5f, (updated.totalStorageCapGb - 1.0f).coerceAtLeast(0.5f))
            val resolvedBitrate = if (updated.autoRecommendedBitrate) {
                StorageEstimator.recommendedVideoBitrateKbps(
                    updated.videoWidth,
                    updated.videoHeight,
                    updated.videoFps,
                    updated.videoCodec
                )
            } else {
                updated.videoBitrateKbps.coerceIn(50, 8000)
            }

            prefs[Keys.VIDEO_ENABLED] = updated.videoEnabled
            prefs[Keys.VIDEO_WIDTH] = updated.videoWidth.coerceIn(160, 3840)
            prefs[Keys.VIDEO_HEIGHT] = updated.videoHeight.coerceIn(120, 2160)
            prefs[Keys.VIDEO_FPS] = updated.videoFps.coerceIn(1, 60)
            prefs[Keys.AUTO_REC_BITRATE] = updated.autoRecommendedBitrate
            prefs[Keys.VIDEO_BITRATE_KBPS] = resolvedBitrate
            prefs[Keys.VIDEO_CODEC] = updated.videoCodec.name
            prefs[Keys.CAMERA_LENS] = updated.cameraLens.name
            prefs[Keys.VIDEO_SEGMENT_MIN] = updated.videoSegmentMinutes.coerceIn(1, 120)
            prefs[Keys.VIDEO_SCHEDULES] = encodeSchedules(updated.videoSchedules)

            prefs[Keys.AUDIO_ENABLED] = updated.audioEnabled
            prefs[Keys.AUDIO_BITRATE_KBPS] = updated.audioBitrateKbps.coerceIn(8, 128)
            prefs[Keys.AUDIO_SAMPLE_RATE] = updated.audioSampleRateHz.coerceIn(8000, 48000)
            prefs[Keys.AUDIO_SEGMENT_MIN] = updated.audioSegmentMinutes.coerceIn(5, 180)
            prefs[Keys.AUDIO_SCHEDULES] = encodeSchedules(updated.audioSchedules)

            prefs[Keys.TOTAL_CAP_GB] = updated.totalStorageCapGb.coerceIn(5f, 256f)
            prefs[Keys.AUDIO_RESERVED_CAP_GB] = safeAudioCap
            prefs[Keys.TARGET_VIDEO_DAYS] = updated.targetVideoRetentionDays.coerceIn(1, 60)
            prefs[Keys.TARGET_AUDIO_DAYS] = updated.targetAudioRetentionDays.coerceIn(1, 180)
            prefs[Keys.AUTO_CLEANUP] = updated.autoCleanupEnabled

            prefs[Keys.LOCAL_PREVIEW_ENABLED] = updated.localPreviewEnabled
            prefs[Keys.KEEP_WAKELOCK] = updated.keepPartialWakeLock
            prefs[Keys.AUTO_START_BOOT] = updated.autoStartOnBoot

            prefs[Keys.BACK_ROTATION_DEG] = ((updated.backRotationDeg % 360) + 360) % 360
            prefs[Keys.BACK_MIRRORED] = updated.backMirrored
            prefs[Keys.FRONT_ROTATION_DEG] = ((updated.frontRotationDeg % 360) + 360) % 360
            prefs[Keys.FRONT_MIRRORED] = updated.frontMirrored

            prefs[Keys.THEME_MODE] = updated.themeMode.name
            prefs[Keys.THEME_ACCENT] = updated.themeAccent.name

            prefs[Keys.SERVER_ENABLED] = updated.serverEnabled
            prefs[Keys.SERVER_PORT] = updated.serverPort.coerceIn(1024, 65535)
            prefs[Keys.SERVER_PASS_HASH] = updated.serverPasswordHash
            prefs[Keys.SERVER_PASS_SALT] = updated.serverPasswordSalt
            prefs[Keys.ALLOW_REMOTE_LIVE] = updated.allowRemoteLivePreview
        }
    }

    suspend fun setServerPassword(rawPassword: String) {
        val trimmed = rawPassword.trim()
        if (trimmed.isEmpty()) {
            clearServerPassword()
            return
        }
        val saltBytes = ByteArray(16)
        SecureRandom().nextBytes(saltBytes)
        val saltHex = saltBytes.joinToString("") { "%02x".format(it) }
        val hashHex = pbkdf2Hex(trimmed, saltHex)
        updateConfig { it.copy(serverPasswordSalt = saltHex, serverPasswordHash = "pbkdf2:$hashHex") }
    }

    suspend fun clearServerPassword() {
        updateConfig { it.copy(serverPasswordSalt = "", serverPasswordHash = "") }
    }

    companion object {
        private const val PBKDF2_ITERATIONS = 40_000
        private const val PBKDF2_KEY_BITS = 256

        fun pbkdf2Hex(rawPassword: String, saltHex: String): String {
            val spec = PBEKeySpec(
                rawPassword.toCharArray(),
                saltHex.toByteArray(Charsets.UTF_8),
                PBKDF2_ITERATIONS,
                PBKDF2_KEY_BITS
            )
            val skf = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
            val key = skf.generateSecret(spec).encoded
            spec.clearPassword()
            return key.joinToString("") { "%02x".format(it) }
        }

        fun sha256Hex(input: String): String {
            val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
            return digest.joinToString("") { "%02x".format(it) }
        }

        fun verifyPassword(rawPassword: String, salt: String, expectedHash: String): Boolean {
            if (expectedHash.isBlank()) return true
            val actual = if (expectedHash.startsWith("pbkdf2:")) {
                "pbkdf2:${pbkdf2Hex(rawPassword, salt)}"
            } else {
                sha256Hex("$salt:$rawPassword")
            }
            return MessageDigest.isEqual(actual.toByteArray(Charsets.UTF_8), expectedHash.toByteArray(Charsets.UTF_8))
        }

        private fun encodeSchedules(list: List<ScheduleWindow>): String {
            return list.joinToString(";") { w ->
                val safeLabel = w.label.replace("|", " ").replace(";", " ")
                "${w.id}|$safeLabel|${w.startMinute}|${w.endMinute}|${w.enabled}"
            }
        }

        private fun decodeSchedules(raw: String): List<ScheduleWindow> {
            if (raw.isBlank()) return emptyList()
            return raw.split(";").mapNotNull { entry ->
                val parts = entry.split("|")
                if (parts.size < 5) return@mapNotNull null
                val start = parts[2].toIntOrNull()?.coerceIn(0, 1440) ?: return@mapNotNull null
                val end = parts[3].toIntOrNull()?.coerceIn(0, 1440) ?: return@mapNotNull null
                val enabled = parts[4].toBooleanStrictOrNull() ?: true
                ScheduleWindow(
                    id = parts[0],
                    label = parts[1].ifBlank { "自定义时段" },
                    startMinute = start,
                    endMinute = end,
                    enabled = enabled
                )
            }
        }
    }
}
