package com.example.service

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.ImageFormat
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureRequest
import android.hardware.display.DisplayManager
import android.media.ImageReader
import android.media.MediaRecorder
import android.os.Handler
import android.os.HandlerThread
import android.util.Range
import android.util.Size
import android.view.Display
import android.view.Surface
import com.example.data.db.MediaSegmentEntity
import com.example.data.db.MediaSegmentRepository
import com.example.data.model.CameraLens
import com.example.data.model.MonitorConfig
import com.example.data.model.TrackType
import com.example.data.model.VideoCodec
import com.example.domain.AppLogHub
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.math.abs

/**
 * Hardware-direct Camera2 -> MediaRecorder Surface video-only segment recorder.
 * - Zero-cut Surface rebind: attaching/detaching local preview or remote MJPEG snapshot reader
 *   reconfigures only CameraCaptureSession while keeping MediaRecorder running continuously on
 *   the SAME .mp4 segment (no unwanted extra segments!).
 * - Completely closes CameraDevice outside video schedule so sensor draws 0 mW.
 */
class VideoSegmentRecorder(
    private val context: Context,
    private val quotaManager: StorageQuotaManager,
    private val repository: MediaSegmentRepository
) {
    private val cameraManager = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager

    private var handlerThread: HandlerThread? = null
    private var cameraHandler: Handler? = null

    private var cameraDevice: CameraDevice? = null
    private var captureSession: CameraCaptureSession? = null
    private var mediaRecorder: MediaRecorder? = null
    private var activeRecorderSurface: Surface? = null
    private var activeChosenSize: Size? = null
    private var activeFpsRange: Range<Int>? = null
    private var snapshotReader: ImageReader? = null

    private var currentFile: File? = null
    private var segmentStartMs: Long = 0L
    private var appliedSignature: String = ""
    private var appliedPreviewSurface: Surface? = null
    private var appliedLiveConsumerActive: Boolean = false
    private var lastSnapshotEmitMs: Long = 0L

    @Volatile
    private var recordingActive: Boolean = false

    val isRecording: Boolean
        get() = recordingActive

    val currentSegmentStartMs: Long?
        get() = if (recordingActive) segmentStartMs else null

    val activeFilePath: String?
        get() = currentFile?.absolutePath

    // Note: segment duration intentionally excluded so changing 15m->30m never slices the active file
    fun configSignature(config: MonitorConfig): String =
        "${config.videoWidth}x${config.videoHeight}_${config.videoFps}_${config.videoBitrateKbps}_" +
            "${config.videoCodec.name}_${config.cameraLens.name}"

    fun needsConfigRestart(config: MonitorConfig): Boolean =
        recordingActive && appliedSignature != configSignature(config)

    fun needsSurfaceRebind(previewSurface: Surface?, liveConsumerActive: Boolean): Boolean {
        if (!recordingActive) return false
        val validPreview = previewSurface?.takeIf { it.isValid }
        return validPreview != appliedPreviewSurface || liveConsumerActive != appliedLiveConsumerActive
    }

    fun shouldRollover(config: MonitorConfig, nowMs: Long = System.currentTimeMillis()): Boolean {
        if (!recordingActive) return false
        val limitMs = config.videoSegmentMinutes.coerceIn(1, 120) * 60_000L
        return (nowMs - segmentStartMs) >= limitMs
    }

    private fun ensureThread(): Handler {
        if (handlerThread == null || handlerThread?.isAlive == false) {
            handlerThread = HandlerThread("QuietGuardCam").apply { start() }
            cameraHandler = Handler(handlerThread!!.looper)
        }
        return cameraHandler!!
    }

    /**
     * Zero-cut dynamic rebind: swaps preview Surface or remote snapshot ImageReader on the
     * existing CameraDevice without stopping MediaRecorder or cutting a new segment.
     */
    @Synchronized
    fun rebindSurfaces(previewSurface: Surface?, enableRemoteSnapshot: Boolean): Boolean {
        if (!recordingActive) return false
        val device = cameraDevice ?: return false
        val recSurface = activeRecorderSurface?.takeIf { it.isValid } ?: return false
        val chosenSize = activeChosenSize ?: return false
        val fpsRange = activeFpsRange ?: return false
        val handler = ensureThread()

        val validPreview = previewSurface?.takeIf { it.isValid }
        if (validPreview == appliedPreviewSurface && enableRemoteSnapshot == appliedLiveConsumerActive) {
            return true
        }

        AppLogHub.i(
            "CAM",
            "无缝切换输出通道（不切分视频）: preview=${validPreview != null}, remoteLive=$enableRemoteSnapshot"
        )

        return runCatching {
            // Stop previous repeating session gently before creating new capture session
            runCatching { captureSession?.stopRepeating() }

            if (!enableRemoteSnapshot && snapshotReader != null) {
                runCatching { snapshotReader?.close() }
                snapshotReader = null
            } else if (enableRemoteSnapshot && snapshotReader == null) {
                snapshotReader = createSnapshotReader(chosenSize, handler)
            }

            val targets = buildList {
                add(recSurface)
                if (validPreview != null) add(validPreview)
                snapshotReader?.surface?.takeIf { it.isValid }?.let { add(it) }
            }

            val session = createSessionSync(device, targets, handler)
            val requestBuilder = device.createCaptureRequest(CameraDevice.TEMPLATE_RECORD).apply {
                addTarget(recSurface)
                if (validPreview != null) addTarget(validPreview)
                snapshotReader?.surface?.takeIf { it.isValid }?.let { addTarget(it) }
                set(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, fpsRange)
                set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_VIDEO)
                set(CaptureRequest.CONTROL_MODE, CaptureRequest.CONTROL_MODE_AUTO)
            }
            session.setRepeatingRequest(requestBuilder.build(), null, handler)

            captureSession = session
            appliedPreviewSurface = validPreview
            appliedLiveConsumerActive = enableRemoteSnapshot
            true
        }.onFailure { err ->
            AppLogHub.w("CAM", "无缝切换输出通道失败，将回退重载：${err.message}")
        }.getOrDefault(false)
    }

    @SuppressLint("MissingPermission")
    @Synchronized
    fun startSegment(
        config: MonitorConfig,
        previewSurface: Surface? = null,
        enableRemoteSnapshot: Boolean = false
    ): Result<Long> {
        if (recordingActive) return Result.success(segmentStartMs)

        val handler = ensureThread()
        val cameraId = selectCameraId(config.cameraLens)
            ?: return Result.failure(IllegalStateException("未找到可用摄像头"))

        val characteristics = cameraManager.getCameraCharacteristics(cameraId)
        val chosenSize = selectBestVideoSize(characteristics, config.videoWidth, config.videoHeight)
        val fpsRange = selectLowPowerFpsRange(characteristics, config.videoFps)
        val orientationHint = characteristics.get(CameraCharacteristics.SENSOR_ORIENTATION) ?: 0

        val now = System.currentTimeMillis()
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date(now))
        val outFile = File(quotaManager.videoDir(now), "VID_$stamp.mp4")

        val mp4Orientation = computeMp4OrientationHint(orientationHint, config)

        AppLogHub.i(
            "CAM",
            "启动视频分片: id=$cameraId 请求=${config.videoWidth}x${config.videoHeight}@${config.videoFps}fps " +
                "实际=${chosenSize.width}x${chosenSize.height} AE=[${fpsRange.lower}-${fpsRange.upper}] " +
                "${config.videoBitrateKbps}kbps ${config.videoCodec.label} 方向=${mp4Orientation}° 路径=${outFile.parentFile?.name}/${outFile.name}"
        )

        val mr = createMediaRecorder(context)
        return runCatching {
            mr.setVideoSource(MediaRecorder.VideoSource.SURFACE)
            mr.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            mr.setVideoEncoder(
                when (config.videoCodec) {
                    VideoCodec.H265 -> MediaRecorder.VideoEncoder.HEVC
                    VideoCodec.H264 -> MediaRecorder.VideoEncoder.H264
                }
            )
            mr.setVideoSize(chosenSize.width, chosenSize.height)
            // Use config.videoFps without setCaptureRate to avoid time-lapse HAL mismatch on ColorOS
            mr.setVideoFrameRate(config.videoFps.coerceIn(1, 60))
            mr.setVideoEncodingBitRate(config.videoBitrateKbps * 1000)
            mr.setOrientationHint(mp4Orientation)
            mr.setOutputFile(outFile.absolutePath)
            mr.setOnErrorListener { _, what, extra ->
                AppLogHub.e("CAM", "MediaRecorder 异常中断: what=$what, extra=$extra")
                recordingActive = false
            }
            mr.setOnInfoListener { _, what, extra ->
                AppLogHub.w("CAM", "MediaRecorder 信息事件: what=$what, extra=$extra")
            }
            mr.prepare()

            val recorderSurface = mr.surface

            val openLatch = CountDownLatch(1)
            var openedDevice: CameraDevice? = null
            var openError: Throwable? = null

            cameraManager.openCamera(
                cameraId,
                object : CameraDevice.StateCallback() {
                    override fun onOpened(camera: CameraDevice) {
                        openedDevice = camera
                        openLatch.countDown()
                    }

                    override fun onDisconnected(camera: CameraDevice) {
                        AppLogHub.w("CAM", "CameraDevice 被系统断开 (onDisconnected)")
                        runCatching { camera.close() }
                        if (openedDevice == null) {
                            openError = IllegalStateException("摄像头被系统断开")
                            openLatch.countDown()
                        } else {
                            recordingActive = false
                        }
                    }

                    override fun onError(camera: CameraDevice, error: Int) {
                        AppLogHub.e("CAM", "CameraDevice 错误回调: error=$error")
                        runCatching { camera.close() }
                        openError = IllegalStateException("摄像头错误码: $error")
                        recordingActive = false
                        openLatch.countDown()
                    }
                },
                handler
            )

            if (!openLatch.await(6, TimeUnit.SECONDS)) {
                throw IllegalStateException("打开摄像头超时")
            }
            openError?.let { throw it }
            val device = openedDevice ?: throw IllegalStateException("摄像头打开失败")

            val liveReader = if (enableRemoteSnapshot) {
                createSnapshotReader(chosenSize, handler)
            } else {
                null
            }

            val validPreview = previewSurface?.takeIf { it.isValid }
            val surfaces = buildList {
                add(recorderSurface)
                if (validPreview != null) add(validPreview)
                if (liveReader != null) add(liveReader.surface)
            }

            val session = try {
                createSessionSync(device, surfaces, handler)
            } catch (t: Throwable) {
                liveReader?.close()
                device.close()
                throw t
            }

            val requestBuilder = device.createCaptureRequest(CameraDevice.TEMPLATE_RECORD).apply {
                addTarget(recorderSurface)
                if (validPreview != null) addTarget(validPreview)
                if (liveReader != null) addTarget(liveReader.surface)
                set(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, fpsRange)
                set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_VIDEO)
                set(CaptureRequest.CONTROL_MODE, CaptureRequest.CONTROL_MODE_AUTO)
            }

            session.setRepeatingRequest(requestBuilder.build(), null, handler)
            mr.start()

            cameraDevice = device
            captureSession = session
            mediaRecorder = mr
            activeRecorderSurface = recorderSurface
            activeChosenSize = chosenSize
            activeFpsRange = fpsRange
            snapshotReader = liveReader
            currentFile = outFile
            segmentStartMs = now
            appliedSignature = configSignature(config)
            appliedPreviewSurface = validPreview
            appliedLiveConsumerActive = enableRemoteSnapshot
            recordingActive = true
            MonitoringRuntimeHub.updateState {
                it.copy(
                    activeVideoWidth = chosenSize.width,
                    activeVideoHeight = chosenSize.height,
                    activeSensorOrientation = orientationHint
                )
            }
            now
        }.onFailure { err ->
            AppLogHub.e("CAM", "启动视频分片失败：${err.message}")
            cleanupHardwareQuietly()
            runCatching { mr.reset() }
            runCatching { mr.release() }
            runCatching { if (outFile.exists()) outFile.delete() }
            recordingActive = false
            activeRecorderSurface = null
            activeChosenSize = null
            activeFpsRange = null
            currentFile = null
            segmentStartMs = 0L
        }
    }

    @Synchronized
    fun stopSegment(config: MonitorConfig, reason: String = "normal"): MediaSegmentEntity? {
        val mr = mediaRecorder
        val file = currentFile
        val startMs = segmentStartMs
        val wasActive = recordingActive || mr != null || cameraDevice != null
        val endMs = System.currentTimeMillis().coerceAtLeast(startMs + 1000L)

        recordingActive = false
        currentFile = null
        segmentStartMs = 0L
        appliedSignature = ""
        appliedPreviewSurface = null
        appliedLiveConsumerActive = false
        activeRecorderSurface = null
        activeChosenSize = null
        activeFpsRange = null

        runCatching { captureSession?.stopRepeating() }
        runCatching { captureSession?.abortCaptures() }
        runCatching { captureSession?.close() }
        captureSession = null

        if (mr != null) {
            runCatching { mr.stop() }
            runCatching { mr.reset() }
            runCatching { mr.release() }
        }
        mediaRecorder = null

        cleanupHardwareQuietly()

        if (!wasActive || file == null || !file.exists()) return null
        val sizeBytes = file.length()
        val durationSec = (endMs - startMs) / 1000L
        if (sizeBytes < 2048L) {
            AppLogHub.w("CAM", "丢弃过小视频分片 (${sizeBytes}B, reason=$reason)")
            runCatching { file.delete() }
            return null
        }

        AppLogHub.i(
            "CAM",
            "视频分片落盘: ${file.name} 时长=${durationSec}s 大小=${sizeBytes / 1024}KB 原因=$reason"
        )

        return MediaSegmentEntity(
            trackType = TrackType.VIDEO.key,
            startTimeMs = startMs,
            endTimeMs = endMs,
            durationMs = endMs - startMs,
            filePath = file.absolutePath,
            fileSizeBytes = sizeBytes,
            codecSummary = "${config.videoCodec.label} ${config.videoResolutionLabel} ${config.videoFps}fps ${config.videoBitrateKbps}kbps",
            isFinalized = true
        )
    }

    suspend fun stopAndPersist(config: MonitorConfig, reason: String = "normal"): MediaSegmentEntity? {
        val entity = stopSegment(config, reason) ?: return null
        val id = repository.insertSegment(entity)
        return entity.copy(id = id)
    }

    @Synchronized
    fun releaseThread() {
        cleanupHardwareQuietly()
        runCatching { handlerThread?.quitSafely() }
        handlerThread = null
        cameraHandler = null
    }

    private fun createSnapshotReader(chosenSize: Size, handler: Handler): ImageReader {
        return ImageReader.newInstance(
            minOf(chosenSize.width, 640),
            minOf(chosenSize.height, 480),
            ImageFormat.JPEG,
            2
        ).apply {
            setOnImageAvailableListener({ reader ->
                val image = reader.acquireLatestImage() ?: return@setOnImageAvailableListener
                try {
                    val nowTs = System.currentTimeMillis()
                    if (nowTs - lastSnapshotEmitMs >= 330L) {
                        val buffer = image.planes[0].buffer
                        val bytes = ByteArray(buffer.remaining())
                        buffer.get(bytes)
                        MonitoringRuntimeHub.latestLiveJpeg.set(bytes)
                        lastSnapshotEmitMs = nowTs
                    }
                } finally {
                    image.close()
                }
            }, handler)
        }
    }

    @Suppress("DEPRECATION")
    private fun createSessionSync(
        device: CameraDevice,
        surfaces: List<Surface>,
        handler: Handler
    ): CameraCaptureSession {
        val sessionLatch = CountDownLatch(1)
        var configuredSession: CameraCaptureSession? = null
        var sessionError: Throwable? = null

        device.createCaptureSession(
            surfaces,
            object : CameraCaptureSession.StateCallback() {
                override fun onConfigured(session: CameraCaptureSession) {
                    configuredSession = session
                    sessionLatch.countDown()
                }

                override fun onConfigureFailed(session: CameraCaptureSession) {
                    sessionError = IllegalStateException("相机录制会话配置失败")
                    sessionLatch.countDown()
                }
            },
            handler
        )

        if (!sessionLatch.await(6, TimeUnit.SECONDS)) {
            throw IllegalStateException("相机录制会话超时")
        }
        sessionError?.let { throw it }
        return configuredSession ?: throw IllegalStateException("未能创建录制会话")
    }

    private fun cleanupHardwareQuietly() {
        runCatching { captureSession?.close() }
        captureSession = null
        runCatching { snapshotReader?.close() }
        snapshotReader = null
        runCatching { cameraDevice?.close() }
        cameraDevice = null
    }

    private fun selectCameraId(lens: CameraLens): String? {
        val desiredFacing = when (lens) {
            CameraLens.BACK -> CameraCharacteristics.LENS_FACING_BACK
            CameraLens.FRONT -> CameraCharacteristics.LENS_FACING_FRONT
        }
        val ids = runCatching { cameraManager.cameraIdList }.getOrDefault(emptyArray())
        val exact = ids.firstOrNull { id ->
            cameraManager.getCameraCharacteristics(id)
                .get(CameraCharacteristics.LENS_FACING) == desiredFacing
        }
        return exact ?: ids.firstOrNull()
    }

    private fun selectBestVideoSize(
        characteristics: CameraCharacteristics,
        desiredW: Int,
        desiredH: Int
    ): Size {
        val map = characteristics.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
        val supported = map?.getOutputSizes(MediaRecorder::class.java)?.toList().orEmpty()
        if (supported.isEmpty()) return Size(desiredW, desiredH)

        // Exact match first
        supported.firstOrNull { it.width == desiredW && it.height == desiredH }?.let { return it }

        val targetPixels = desiredW.toLong() * desiredH.toLong()
        return supported.minByOrNull { abs(it.width.toLong() * it.height.toLong() - targetPixels) }
            ?: Size(desiredW, desiredH)
    }

    private fun selectLowPowerFpsRange(
        characteristics: CameraCharacteristics,
        desiredFps: Int
    ): Range<Int> {
        val ranges = characteristics.get(CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES)
            ?.toList().orEmpty()
        if (ranges.isEmpty()) return Range(desiredFps.coerceAtMost(15), desiredFps.coerceAtLeast(15))

        return ranges
            .filter { it.upper >= desiredFps }
            .minByOrNull { abs(it.upper - desiredFps) * 10 + abs(it.lower - desiredFps) }
            ?: ranges.minByOrNull { abs(it.upper - desiredFps) }
            ?: ranges.first()
    }

    private fun computeMp4OrientationHint(sensorOrientation: Int, config: MonitorConfig): Int {
        val dm = context.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager
        val rotation = dm?.getDisplay(Display.DEFAULT_DISPLAY)?.rotation ?: Surface.ROTATION_0
        val displayDeg = when (rotation) {
            Surface.ROTATION_90 -> 90
            Surface.ROTATION_180 -> 180
            Surface.ROTATION_270 -> 270
            else -> 0
        }
        val baseHint = when (config.cameraLens) {
            CameraLens.BACK -> (sensorOrientation - displayDeg + 360) % 360
            CameraLens.FRONT -> (sensorOrientation + displayDeg) % 360
        }
        val combined = ((baseHint + config.currentLensRotationDeg) % 360 + 360) % 360
        return ((combined / 90) * 90) % 360
    }
}
