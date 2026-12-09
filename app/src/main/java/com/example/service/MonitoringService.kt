package com.example.service

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.data.db.AppDatabase
import com.example.data.db.MediaSegmentRepository
import com.example.data.model.MonitorConfig
import com.example.data.prefs.MonitorConfigRepository
import com.example.domain.AppLogHub
import com.example.domain.StorageEstimator
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

class MonitoringService : Service() {

    companion object {
        const val ACTION_START = "com.example.quietguard.ACTION_START"
        const val ACTION_STOP = "com.example.quietguard.ACTION_STOP"
        const val ACTION_FORCE_ROLLOVER = "com.example.quietguard.ACTION_FORCE_ROLLOVER"

        private const val CHANNEL_ID = "quietguard_monitoring_channel"
        private const val NOTIFICATION_ID = 1001

        fun start(context: Context) {
            val intent = Intent(context, MonitoringService::class.java).apply {
                action = ACTION_START
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: Context) {
            val intent = Intent(context, MonitoringService::class.java).apply {
                action = ACTION_STOP
            }
            context.startService(intent)
        }

        fun forceRollover(context: Context) {
            val intent = Intent(context, MonitoringService::class.java).apply {
                action = ACTION_FORCE_ROLLOVER
            }
            context.startService(intent)
        }
    }

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val reconcileMutex = Mutex()

    private lateinit var configRepo: MonitorConfigRepository
    private lateinit var segmentRepo: MediaSegmentRepository
    private lateinit var quotaManager: StorageQuotaManager
    private lateinit var videoRecorder: VideoSegmentRecorder
    private lateinit var audioRecorder: AudioSegmentRecorder

    private var wakeLock: PowerManager.WakeLock? = null
    private var coordinatorJob: Job? = null
    private var configObserverJob: Job? = null

    @Volatile
    private var latestConfig: MonitorConfig = MonitorConfig()

    private var videoBackoffUntilMs: Long = 0L
    private var audioBackoffUntilMs: Long = 0L
    private var videoRetryCount: Int = 0
    private var audioRetryCount: Int = 0
    private var lastQuotaCheckMs: Long = 0L
    private var pendingVideoCfgSinceMs: Long = 0L
    private var pendingAudioCfgSinceMs: Long = 0L

    override fun onCreate() {
        super.onCreate()
        val db = AppDatabase.getInstance(applicationContext)
        configRepo = MonitorConfigRepository(applicationContext)
        segmentRepo = MediaSegmentRepository(db.mediaSegmentDao())
        quotaManager = StorageQuotaManager(applicationContext, db.mediaSegmentDao(), segmentRepo)
        videoRecorder = VideoSegmentRecorder(applicationContext, quotaManager, segmentRepo)
        audioRecorder = AudioSegmentRecorder(applicationContext, quotaManager, segmentRepo)

        createNotificationChannel()
        com.example.server.EmbeddedServerController.ensureInitialized(applicationContext)
        MonitoringRuntimeHub.setPreviewSurfaceListener {
            serviceScope.launch { reconcileOnce() }
        }
        MonitoringRuntimeHub.setLiveConsumerListener {
            serviceScope.launch { reconcileOnce() }
        }
        AppLogHub.i("SVC", "MonitoringService 已创建")
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                AppLogHub.i("SVC", "收到停止值守指令")
                stopMonitoringAndSelf()
                return START_NOT_STICKY
            }
            ACTION_FORCE_ROLLOVER -> {
                AppLogHub.i("SVC", "收到手动立即切片指令")
                serviceScope.launch { forceRolloverNow() }
                return START_STICKY
            }
        }

        startInForegroundCompat("BlackBox 正在初始化双轨值守...")

        if (!MonitoringRuntimeHub.state.value.isServiceRunning) {
            AppLogHub.i("SVC", "后台值守服务启动")
            MonitoringRuntimeHub.updateState {
                it.copy(
                    isServiceRunning = true,
                    startedAtMs = System.currentTimeMillis(),
                    videoError = null,
                    audioError = null
                )
            }
        }

        ensureCoordinatorRunning()
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        MonitoringRuntimeHub.setPreviewSurfaceListener(null)
        MonitoringRuntimeHub.setLiveConsumerListener(null)
        coordinatorJob?.cancel()
        configObserverJob?.cancel()

        runCatching {
            val vSeg = videoRecorder.stopSegment(latestConfig, "service_destroy")
            val aSeg = audioRecorder.stopSegment(latestConfig, "service_destroy")
            if (vSeg != null || aSeg != null) {
                val db = AppDatabase.getInstance(applicationContext)
                kotlinx.coroutines.runBlocking(Dispatchers.IO) {
                    if (vSeg != null) db.mediaSegmentDao().insert(vSeg)
                    if (aSeg != null) db.mediaSegmentDao().insert(aSeg)
                }
            }
        }
        videoRecorder.releaseThread()
        releaseWakeLock()
        MonitoringRuntimeHub.resetStopped()
        AppLogHub.i("SVC", "MonitoringService 已销毁")
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun ensureCoordinatorRunning() {
        if (configObserverJob?.isActive != true) {
            configObserverJob = serviceScope.launch {
                configRepo.configFlow.collect { cfg ->
                    latestConfig = cfg
                    syncWakeLock(cfg.keepPartialWakeLock)
                    reconcileOnce()
                }
            }
        }
        if (coordinatorJob?.isActive != true) {
            coordinatorJob = serviceScope.launch {
                latestConfig = configRepo.configFlow.first()
                syncWakeLock(latestConfig.keepPartialWakeLock)
                runQuotaSweep(latestConfig)

                while (isActive) {
                    reconcileOnce()
                    delay(10_000)
                }
            }
        }
    }

    private suspend fun forceRolloverNow() = reconcileMutex.withLock {
        val cfg = latestConfig
        var persisted = 0
        if (videoRecorder.isRecording) {
            if (videoRecorder.stopAndPersist(cfg, "manual_rollover") != null) persisted++
        }
        if (audioRecorder.isRecording) {
            if (audioRecorder.stopAndPersist(cfg, "manual_rollover") != null) persisted++
        }
        if (persisted > 0) {
            MonitoringRuntimeHub.updateState {
                it.copy(completedSegmentsSinceStart = it.completedSegmentsSinceStart + persisted)
            }
            runQuotaSweep(cfg)
        }
        reconcileUnlocked(cfg)
    }

    private suspend fun reconcileOnce() = reconcileMutex.withLock {
        reconcileUnlocked(latestConfig)
    }

    private suspend fun reconcileUnlocked(cfg: MonitorConfig) {
        val nowMs = System.currentTimeMillis()
        val cal = Calendar.getInstance().apply { timeInMillis = nowMs }
        val minuteOfDay = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)

        val camPerm = hasPermission(Manifest.permission.CAMERA)
        val micPerm = hasPermission(Manifest.permission.RECORD_AUDIO)

        val videoWanted = cfg.videoEnabled &&
            camPerm &&
            StorageEstimator.isNowInSchedule(cfg.videoSchedules, minuteOfDay)
        val audioWanted = cfg.audioEnabled &&
            micPerm &&
            StorageEstimator.isNowInSchedule(cfg.audioSchedules, minuteOfDay)

        val previewSurface = if (cfg.localPreviewEnabled) {
            MonitoringRuntimeHub.currentPreviewSurface()
        } else {
            null
        }
        val remoteLiveNeeded = cfg.allowRemoteLivePreview &&
            MonitoringRuntimeHub.liveStreamConsumers.get() > 0

        var segmentFinalizedCount = 0

        // --- VIDEO TRACK RECONCILE ---
        var nextVideoState = TrackRunState.STOPPED
        var nextVideoError: String? = null

        if (!cfg.videoEnabled) {
            if (videoRecorder.isRecording) {
                if (videoRecorder.stopAndPersist(cfg, "video_disabled") != null) segmentFinalizedCount++
            }
            pendingVideoCfgSinceMs = 0L
            nextVideoState = TrackRunState.STOPPED
        } else if (!camPerm) {
            if (videoRecorder.isRecording) {
                if (videoRecorder.stopAndPersist(cfg, "no_camera_perm") != null) segmentFinalizedCount++
            }
            pendingVideoCfgSinceMs = 0L
            nextVideoState = TrackRunState.ERROR
            nextVideoError = "缺少相机权限"
        } else if (!videoWanted) {
            if (videoRecorder.isRecording) {
                if (videoRecorder.stopAndPersist(cfg, "schedule_sleep") != null) segmentFinalizedCount++
            }
            videoRetryCount = 0
            pendingVideoCfgSinceMs = 0L
            nextVideoState = TrackRunState.SCHEDULE_SLEEPING
        } else {
            val rolloverDue = videoRecorder.shouldRollover(cfg, nowMs)
            val cfgChanged = videoRecorder.needsConfigRestart(cfg)

            // 3-second debounce for encoder config edits so rapid tuning only restarts once
            val cfgRestartReady = if (cfgChanged) {
                if (pendingVideoCfgSinceMs == 0L) {
                    pendingVideoCfgSinceMs = nowMs
                    serviceScope.launch {
                        delay(3_200)
                        reconcileOnce()
                    }
                    false
                } else {
                    (nowMs - pendingVideoCfgSinceMs) >= 3_000L
                }
            } else {
                pendingVideoCfgSinceMs = 0L
                false
            }

            if (videoRecorder.isRecording && (rolloverDue || cfgRestartReady)) {
                val reason = if (rolloverDue) "duration_${cfg.videoSegmentMinutes}m" else "config_changed"
                pendingVideoCfgSinceMs = 0L
                if (videoRecorder.stopAndPersist(cfg, reason) != null) segmentFinalizedCount++
            } else if (videoRecorder.isRecording && videoRecorder.needsSurfaceRebind(previewSurface, remoteLiveNeeded)) {
                // Zero-cut surface rebind: keeps recording into the SAME 15-minute file!
                val rebound = videoRecorder.rebindSurfaces(previewSurface, remoteLiveNeeded)
                if (!rebound) {
                    if (videoRecorder.stopAndPersist(cfg, "surface_rebind_fallback") != null) segmentFinalizedCount++
                }
            }

            if (!videoRecorder.isRecording) {
                if (nowMs >= videoBackoffUntilMs) {
                    val result = videoRecorder.startSegment(
                        config = cfg,
                        previewSurface = previewSurface,
                        enableRemoteSnapshot = remoteLiveNeeded
                    )
                    if (result.isSuccess) {
                        videoRetryCount = 0
                        nextVideoState = TrackRunState.RECORDING
                    } else {
                        videoRetryCount = (videoRetryCount + 1).coerceAtMost(5)
                        val backoffSec = (3L shl (videoRetryCount - 1)).coerceAtMost(30L)
                        videoBackoffUntilMs = nowMs + backoffSec * 1000L
                        nextVideoState = TrackRunState.ERROR
                        nextVideoError = result.exceptionOrNull()?.message ?: "视频启动失败，${backoffSec}s 后重试"
                    }
                } else {
                    nextVideoState = TrackRunState.ERROR
                    nextVideoError = MonitoringRuntimeHub.state.value.videoError ?: "等待相机恢复..."
                }
            } else {
                nextVideoState = TrackRunState.RECORDING
            }
        }

        // --- AUDIO TRACK RECONCILE ---
        var nextAudioState = TrackRunState.STOPPED
        var nextAudioError: String? = null

        if (!cfg.audioEnabled) {
            if (audioRecorder.isRecording) {
                if (audioRecorder.stopAndPersist(cfg, "audio_disabled") != null) segmentFinalizedCount++
            }
            pendingAudioCfgSinceMs = 0L
            nextAudioState = TrackRunState.STOPPED
        } else if (!micPerm) {
            if (audioRecorder.isRecording) {
                if (audioRecorder.stopAndPersist(cfg, "no_mic_perm") != null) segmentFinalizedCount++
            }
            pendingAudioCfgSinceMs = 0L
            nextAudioState = TrackRunState.ERROR
            nextAudioError = "缺少麦克风权限"
        } else if (!audioWanted) {
            if (audioRecorder.isRecording) {
                if (audioRecorder.stopAndPersist(cfg, "schedule_sleep") != null) segmentFinalizedCount++
            }
            audioRetryCount = 0
            pendingAudioCfgSinceMs = 0L
            nextAudioState = TrackRunState.SCHEDULE_SLEEPING
        } else {
            val rolloverDue = audioRecorder.shouldRollover(cfg, nowMs)
            val cfgChanged = audioRecorder.needsConfigRestart(cfg)
            val cfgRestartReady = if (cfgChanged) {
                if (pendingAudioCfgSinceMs == 0L) {
                    pendingAudioCfgSinceMs = nowMs
                    serviceScope.launch {
                        delay(3_200)
                        reconcileOnce()
                    }
                    false
                } else {
                    (nowMs - pendingAudioCfgSinceMs) >= 3_000L
                }
            } else {
                pendingAudioCfgSinceMs = 0L
                false
            }

            if (audioRecorder.isRecording && (rolloverDue || cfgRestartReady)) {
                val reason = if (rolloverDue) "duration_${cfg.audioSegmentMinutes}m" else "config_changed"
                pendingAudioCfgSinceMs = 0L
                if (audioRecorder.stopAndPersist(cfg, reason) != null) segmentFinalizedCount++
            }

            if (!audioRecorder.isRecording) {
                if (nowMs >= audioBackoffUntilMs) {
                    val result = audioRecorder.startSegment(cfg)
                    if (result.isSuccess) {
                        audioRetryCount = 0
                        nextAudioState = TrackRunState.RECORDING
                    } else {
                        audioRetryCount = (audioRetryCount + 1).coerceAtMost(5)
                        val backoffSec = (3L shl (audioRetryCount - 1)).coerceAtMost(30L)
                        audioBackoffUntilMs = nowMs + backoffSec * 1000L
                        nextAudioState = TrackRunState.ERROR
                        nextAudioError = result.exceptionOrNull()?.message ?: "音频启动失败，${backoffSec}s 后重试"
                    }
                } else {
                    nextAudioState = TrackRunState.ERROR
                    nextAudioError = MonitoringRuntimeHub.state.value.audioError ?: "等待麦克风恢复..."
                }
            } else {
                nextAudioState = TrackRunState.RECORDING
            }
        }

        if (segmentFinalizedCount > 0 || (nowMs - lastQuotaCheckMs >= 30 * 60_000L)) {
            runQuotaSweep(cfg)
        }

        MonitoringRuntimeHub.updateState { prev ->
            prev.copy(
                isServiceRunning = true,
                videoState = nextVideoState,
                audioState = nextAudioState,
                videoSegmentStartMs = videoRecorder.currentSegmentStartMs,
                audioSegmentStartMs = audioRecorder.currentSegmentStartMs,
                videoError = nextVideoError,
                audioError = nextAudioError,
                completedSegmentsSinceStart = prev.completedSegmentsSinceStart + segmentFinalizedCount
            )
        }

        val notifSummary = "视频:${nextVideoState.label} · 音频:${nextAudioState.label} · 上限 ${cfg.totalStorageCapGb.toInt()}GB"
        updateNotification(notifSummary)
    }

    private suspend fun runQuotaSweep(cfg: MonitorConfig) {
        lastQuotaCheckMs = System.currentTimeMillis()
        val activePaths = setOfNotNull(videoRecorder.activeFilePath, audioRecorder.activeFilePath)
        val result = quotaManager.enforceQuota(cfg, activePaths)
        if (result.deletedSegments > 0 || result.deletedOrphans > 0) {
            val stamp = SimpleDateFormat("HH:mm", Locale.US).format(Date())
            val mb = result.freedBytes / (1024.0 * 1024.0)
            val note = String.format(
                Locale.US,
                "%s 自动清理 %d 分片 / %d 残留（释放 %.1f MB）",
                stamp,
                result.deletedSegments,
                result.deletedOrphans,
                mb
            )
            AppLogHub.i("QUOTA", note)
            MonitoringRuntimeHub.updateState { it.copy(lastCleanupNote = note) }
        }
    }

    private fun stopMonitoringAndSelf() {
        coordinatorJob?.cancel()
        configObserverJob?.cancel()
        serviceScope.launch {
            reconcileMutex.withLock {
                val cfg = latestConfig
                videoRecorder.stopAndPersist(cfg)
                audioRecorder.stopAndPersist(cfg)
                runQuotaSweep(cfg)
            }
            ServiceCompat.stopForeground(this@MonitoringService, ServiceCompat.STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
    }

    private fun startInForegroundCompat(statusText: String) {
        val notification = buildNotification(statusText)
        val fgsType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            var type = 0
            if (hasPermission(Manifest.permission.CAMERA)) {
                type = type or ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA
            }
            if (hasPermission(Manifest.permission.RECORD_AUDIO)) {
                type = type or ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            }
            type
        } else {
            0
        }
        ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, fgsType)
    }

    private fun updateNotification(statusText: String) {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.notify(NOTIFICATION_ID, buildNotification(statusText))
    }

    private fun buildNotification(statusText: String): Notification {
        val launchIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentPending = PendingIntent.getActivity(
            this,
            0,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = Intent(this, MonitoringService::class.java).apply {
            action = ACTION_STOP
        }
        val stopPending = PendingIntent.getService(
            this,
            1,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val rolloverIntent = Intent(this, MonitoringService::class.java).apply {
            action = ACTION_FORCE_ROLLOVER
        }
        val rolloverPending = PendingIntent.getService(
            this,
            2,
            rolloverIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("BlackBox · 后台低功耗值守中")
            .setContentText(statusText)
            .setOngoing(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setContentIntent(contentPending)
            .addAction(0, "立即落盘切片", rolloverPending)
            .addAction(0, "停止值守", stopPending)
            .build()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "后台低功耗监控服务",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "保持息屏双轨视频与音频录制稳定运行"
                setShowBadge(false)
            }
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.createNotificationChannel(channel)
        }
    }

    private fun syncWakeLock(shouldHold: Boolean) {
        if (shouldHold) {
            if (wakeLock == null) {
                val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
                wakeLock = pm.newWakeLock(
                    PowerManager.PARTIAL_WAKE_LOCK,
                    "QuietGuard::LowPowerMonitoringWakeLock"
                ).apply {
                    setReferenceCounted(false)
                }
            }
            if (wakeLock?.isHeld == false) {
                wakeLock?.acquire()
            }
        } else {
            releaseWakeLock()
        }
    }

    private fun releaseWakeLock() {
        runCatching {
            if (wakeLock?.isHeld == true) {
                wakeLock?.release()
            }
        }
        wakeLock = null
    }

    private fun hasPermission(permission: String): Boolean {
        return ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED
    }
}
