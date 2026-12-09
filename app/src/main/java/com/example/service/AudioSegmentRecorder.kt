package com.example.service

import android.content.Context
import android.media.MediaRecorder
import android.os.Build
import com.example.data.db.MediaSegmentEntity
import com.example.data.db.MediaSegmentRepository
import com.example.data.model.MonitorConfig
import com.example.data.model.TrackType
import com.example.domain.AppLogHub
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Independent low-power 24/7 audio segment recorder using Android native MediaRecorder (AAC-LC .m4a).
 */
class AudioSegmentRecorder(
    private val context: Context,
    private val quotaManager: StorageQuotaManager,
    private val repository: MediaSegmentRepository
) {
    private var recorder: MediaRecorder? = null
    private var currentFile: File? = null
    private var segmentStartMs: Long = 0L
    private var appliedSignature: String = ""

    @Volatile
    private var recordingActive: Boolean = false

    val isRecording: Boolean
        get() = recordingActive && recorder != null

    val currentSegmentStartMs: Long?
        get() = if (isRecording) segmentStartMs else null

    val activeFilePath: String?
        get() = currentFile?.absolutePath

    // Segment duration excluded so changing 30m->60m won't prematurely slice the active audio file
    fun configSignature(config: MonitorConfig): String =
        "${config.audioBitrateKbps}_${config.audioSampleRateHz}"

    fun needsConfigRestart(config: MonitorConfig): Boolean =
        isRecording && appliedSignature != configSignature(config)

    fun shouldRollover(config: MonitorConfig, nowMs: Long = System.currentTimeMillis()): Boolean {
        if (!isRecording) return false
        val limitMs = config.audioSegmentMinutes.coerceIn(5, 180) * 60_000L
        return (nowMs - segmentStartMs) >= limitMs
    }

    @Synchronized
    fun startSegment(config: MonitorConfig): Result<Long> {
        if (isRecording) return Result.success(segmentStartMs)

        val now = System.currentTimeMillis()
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date(now))
        val outFile = File(quotaManager.audioDir(now), "AUD_$stamp.m4a")

        AppLogHub.i(
            "AUD",
            "启动音频分片: AAC ${config.audioBitrateKbps}kbps ${config.audioSampleRateHz}Hz 分片=${config.audioSegmentMinutes}min"
        )

        val mr = createMediaRecorder(context)
        return runCatching {
            mr.setAudioSource(MediaRecorder.AudioSource.MIC)
            mr.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            mr.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            mr.setAudioChannels(1)
            mr.setAudioSamplingRate(config.audioSampleRateHz)
            mr.setAudioEncodingBitRate(config.audioBitrateKbps * 1000)
            mr.setOutputFile(outFile.absolutePath)
            mr.setOnErrorListener { _, what, extra ->
                AppLogHub.e("AUD", "音频 MediaRecorder 异常中断: what=$what, extra=$extra")
                recordingActive = false
            }
            mr.prepare()
            mr.start()

            recorder = mr
            currentFile = outFile
            segmentStartMs = now
            appliedSignature = configSignature(config)
            recordingActive = true
            now
        }.onFailure { err ->
            AppLogHub.e("AUD", "启动音频分片失败：${err.message}")
            runCatching { mr.reset() }
            runCatching { mr.release() }
            runCatching { if (outFile.exists()) outFile.delete() }
            recorder = null
            currentFile = null
            segmentStartMs = 0L
            recordingActive = false
        }
    }

    @Synchronized
    fun stopSegment(config: MonitorConfig, reason: String = "normal"): MediaSegmentEntity? {
        val mr = recorder ?: return null
        val file = currentFile
        val startMs = segmentStartMs
        val endMs = System.currentTimeMillis().coerceAtLeast(startMs + 1000L)

        recordingActive = false
        recorder = null
        currentFile = null
        segmentStartMs = 0L
        appliedSignature = ""

        runCatching { mr.stop() }
        runCatching { mr.reset() }
        runCatching { mr.release() }

        if (file == null || !file.exists()) return null
        val sizeBytes = file.length()
        val durationSec = (endMs - startMs) / 1000L
        if (sizeBytes < 512L) {
            AppLogHub.w("AUD", "丢弃过小音频分片 (${sizeBytes}B, reason=$reason)")
            runCatching { file.delete() }
            return null
        }

        AppLogHub.i(
            "AUD",
            "音频分片落盘: ${file.name} 时长=${durationSec}s 大小=${sizeBytes / 1024}KB 原因=$reason"
        )

        return MediaSegmentEntity(
            trackType = TrackType.AUDIO.key,
            startTimeMs = startMs,
            endTimeMs = endMs,
            durationMs = endMs - startMs,
            filePath = file.absolutePath,
            fileSizeBytes = sizeBytes,
            codecSummary = "AAC ${config.audioBitrateKbps}kbps ${config.audioSampleRateHz / 1000}kHz",
            isFinalized = true
        )
    }

    suspend fun stopAndPersist(config: MonitorConfig, reason: String = "normal"): MediaSegmentEntity? {
        val entity = stopSegment(config, reason) ?: return null
        val id = repository.insertSegment(entity)
        return entity.copy(id = id)
    }
}

@Suppress("DEPRECATION")
internal fun createMediaRecorder(context: Context): MediaRecorder {
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        MediaRecorder(context)
    } else {
        MediaRecorder()
    }
}
