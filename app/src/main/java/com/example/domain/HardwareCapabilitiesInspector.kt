package com.example.domain

import android.content.Context
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.MediaCodecList
import android.media.MediaFormat
import android.media.MediaRecorder
import android.os.Build
import android.util.Range
import android.util.Size
import com.example.data.model.CameraLens
import com.example.data.model.VideoCodec

data class CameraCapabilityInfo(
    val cameraId: String,
    val lensLabel: String,
    val facing: CameraLens?,
    val hardwareLevel: String,
    val sensorOrientation: Int,
    val videoSizes: List<Size>,
    val fpsRanges: List<Range<Int>>
)

data class CodecCapabilityInfo(
    val codecName: String,
    val mimeType: String,
    val isHardwareAccelerated: Boolean,
    val detail: String,
    val maxWidth: Int? = null,
    val maxHeight: Int? = null,
    val maxFps: Int? = null,
    val supportedSampleRates: List<Int> = emptyList()
)

data class HardwareCapabilitiesReport(
    val deviceSummary: String,
    val androidVersion: String,
    val cameras: List<CameraCapabilityInfo>,
    val codecs: List<CodecCapabilityInfo>
) {
    fun cameraForLens(lens: CameraLens): CameraCapabilityInfo? {
        return cameras.firstOrNull { it.facing == lens } ?: cameras.firstOrNull()
    }

    fun sizesForLens(lens: CameraLens): List<Size> {
        return cameraForLens(lens)?.videoSizes.orEmpty()
    }

    /**
     * Returns Camera2 sizes that are also within the selected codec's hardware encoder bounds
     * (falling back to any encoder for that MIME if no hardware encoder exists).
     */
    fun encoderCompatibleSizes(lens: CameraLens, codec: VideoCodec): List<Size> {
        val rawSizes = sizesForLens(lens)
        if (rawSizes.isEmpty()) return emptyList()
        val targetMime = when (codec) {
            VideoCodec.H264 -> MediaFormat.MIMETYPE_VIDEO_AVC
            VideoCodec.H265 -> MediaFormat.MIMETYPE_VIDEO_HEVC
        }
        val enc = codecs.firstOrNull { it.mimeType == targetMime && it.isHardwareAccelerated }
            ?: codecs.firstOrNull { it.mimeType == targetMime }
        val maxW = enc?.maxWidth ?: Int.MAX_VALUE
        val maxH = enc?.maxHeight ?: Int.MAX_VALUE
        val filtered = rawSizes.filter { s ->
            (s.width <= maxW && s.height <= maxH) || (s.height <= maxW && s.width <= maxH)
        }
        return if (filtered.isNotEmpty()) filtered else rawSizes
    }

    fun fpsRangesForLens(lens: CameraLens): List<Range<Int>> {
        return cameraForLens(lens)?.fpsRanges.orEmpty()
    }

    /**
     * Derives device-specific FPS quick choices directly from the selected lens's real AE FPS ranges.
     */
    fun nativeFpsOptionsForLens(lens: CameraLens): List<Int> {
        val ranges = fpsRangesForLens(lens)
        if (ranges.isEmpty()) return listOf(5, 10, 15, 24, 30)
        val set = sortedSetOf<Int>()
        for (r in ranges) {
            if (r.lower in 1..60) set.add(r.lower)
            if (r.upper in 1..60) set.add(r.upper)
        }
        return set.toList()
    }

    fun maxVideoEncoderLimits(codec: VideoCodec): Pair<Int, Int>? {
        val targetMime = when (codec) {
            VideoCodec.H264 -> MediaFormat.MIMETYPE_VIDEO_AVC
            VideoCodec.H265 -> MediaFormat.MIMETYPE_VIDEO_HEVC
        }
        val enc = codecs.firstOrNull { it.mimeType == targetMime && it.isHardwareAccelerated }
            ?: codecs.firstOrNull { it.mimeType == targetMime }
        val w = enc?.maxWidth ?: return null
        val h = enc.maxHeight ?: return null
        return w to h
    }

    fun supportedAudioSampleRates(): List<Int> {
        val rates = codecs
            .filter { it.mimeType == MediaFormat.MIMETYPE_AUDIO_AAC }
            .flatMap { it.supportedSampleRates }
            .distinct()
            .sorted()
        return if (rates.isNotEmpty()) rates else listOf(8000, 16000, 22050, 44100, 48000)
    }

    fun toPlainText(): String = buildString {
        appendLine("=== BlackBox 硬件能力探测报告 ===")
        appendLine("设备：$deviceSummary")
        appendLine("系统：$androidVersion")
        appendLine()
        appendLine("--- Camera2 摄像头能力 ---")
        if (cameras.isEmpty()) {
            appendLine("未检测到摄像头或无权限")
        }
        cameras.forEach { cam ->
            appendLine("Camera[${cam.cameraId}] ${cam.lensLabel} | Level=${cam.hardwareLevel} | 方向=${cam.sensorOrientation}°")
            appendLine("  支持录像分辨率(${cam.videoSizes.size}): ${cam.videoSizes.joinToString(", ") { "${it.width}x${it.height}" }}")
            appendLine("  支持 AE 帧率档位(${cam.fpsRanges.size}): ${cam.fpsRanges.joinToString(", ") { "[${it.lower}-${it.upper}]" }}")
        }
        appendLine()
        appendLine("--- MediaCodec 编码器能力 ---")
        codecs.forEach { c ->
            val hwTag = if (c.isHardwareAccelerated) "HW" else "SW"
            appendLine("[$hwTag] ${c.mimeType} (${c.codecName}): ${c.detail}")
        }
    }
}

/**
 * Inspects actual Camera2 output sizes, AE FPS ranges, and MediaCodec H.264/H.265/AAC encoder
 * capabilities on the current device so Settings dynamically adapt per hardware.
 */
object HardwareCapabilitiesInspector {

    fun inspect(context: Context): HardwareCapabilitiesReport {
        val deviceSummary = "${Build.MANUFACTURER} ${Build.MODEL} (${Build.HARDWARE}, ABI=${Build.SUPPORTED_ABIS.firstOrNull() ?: "?"})"
        val androidVersion = "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})"

        val cameras = inspectCameras(context)
        val codecs = inspectEncoders()

        return HardwareCapabilitiesReport(
            deviceSummary = deviceSummary,
            androidVersion = androidVersion,
            cameras = cameras,
            codecs = codecs
        )
    }

    private fun inspectCameras(context: Context): List<CameraCapabilityInfo> {
        val list = mutableListOf<CameraCapabilityInfo>()
        runCatching {
            val cm = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
            for (id in cm.cameraIdList) {
                val chars = cm.getCameraCharacteristics(id)
                val facingRaw = chars.get(CameraCharacteristics.LENS_FACING)
                val (lensLabel, facingEnum) = when (facingRaw) {
                    CameraCharacteristics.LENS_FACING_BACK -> "后置摄像头" to CameraLens.BACK
                    CameraCharacteristics.LENS_FACING_FRONT -> "前置摄像头" to CameraLens.FRONT
                    CameraCharacteristics.LENS_FACING_EXTERNAL -> "外接摄像头" to null
                    else -> "未知镜头" to null
                }
                val hwLevel = when (chars.get(CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL)) {
                    CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_3 -> "LEVEL_3"
                    CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_FULL -> "FULL"
                    CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_LIMITED -> "LIMITED"
                    CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_LEGACY -> "LEGACY"
                    CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_EXTERNAL -> "EXTERNAL"
                    else -> "UNKNOWN"
                }
                val orientation = chars.get(CameraCharacteristics.SENSOR_ORIENTATION) ?: 0
                val map = chars.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
                val sizes = map?.getOutputSizes(MediaRecorder::class.java)
                    ?.sortedWith(compareBy<Size> { it.width * it.height }.thenBy { it.width })
                    .orEmpty()
                val fps = chars.get(CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES)
                    ?.sortedWith(compareBy<Range<Int>> { it.upper }.thenBy { it.lower })
                    .orEmpty()

                list.add(
                    CameraCapabilityInfo(
                        cameraId = id,
                        lensLabel = lensLabel,
                        facing = facingEnum,
                        hardwareLevel = hwLevel,
                        sensorOrientation = orientation,
                        videoSizes = sizes,
                        fpsRanges = fps
                    )
                )
            }
        }
        return list
    }

    private fun inspectEncoders(): List<CodecCapabilityInfo> {
        val targetMimes = listOf(
            MediaFormat.MIMETYPE_VIDEO_AVC,
            MediaFormat.MIMETYPE_VIDEO_HEVC,
            MediaFormat.MIMETYPE_AUDIO_AAC
        )
        val result = mutableListOf<CodecCapabilityInfo>()
        runCatching {
            val codecList = MediaCodecList(MediaCodecList.REGULAR_CODECS)
            for (info in codecList.codecInfos) {
                if (!info.isEncoder) continue
                for (mime in info.supportedTypes) {
                    val matchedMime = targetMimes.firstOrNull { it.equals(mime, ignoreCase = true) }
                        ?: continue
                    val isHw = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        info.isHardwareAccelerated
                    } else {
                        !info.name.startsWith("OMX.google.", ignoreCase = true) &&
                            !info.name.startsWith("c2.android.", ignoreCase = true)
                    }
                    val caps = runCatching { info.getCapabilitiesForType(mime) }.getOrNull()
                    val vc = caps?.videoCapabilities
                    val ac = caps?.audioCapabilities
                    val maxW = vc?.supportedWidths?.upper
                    val maxH = vc?.supportedHeights?.upper
                    val maxFps = vc?.supportedFrameRates?.upper
                    val sampleRates = ac?.supportedSampleRates?.toList().orEmpty()
                    val detail = when {
                        vc != null -> {
                            val w = vc.supportedWidths
                            val h = vc.supportedHeights
                            val br = vc.bitrateRange
                            val fr = vc.supportedFrameRates
                            "宽 ${w.lower}-${w.upper}, 高 ${h.lower}-${h.upper} | " +
                                "码率 ${br.lower / 1000}-${br.upper / 1000} kbps | 帧率 ${fr.lower}-${fr.upper} fps"
                        }
                        ac != null -> {
                            val br = ac.bitrateRange
                            val rates = ac.supportedSampleRates?.joinToString("/") { "${it / 1000}k" }
                                ?: ac.supportedSampleRateRanges?.joinToString(",") { "${it.lower}-${it.upper}Hz" }
                                ?: "?"
                            "码率 ${br.lower / 1000}-${br.upper / 1000} kbps | 采样率 $rates"
                        }
                        else -> "已注册编码器"
                    }
                    result.add(
                        CodecCapabilityInfo(
                            codecName = info.name,
                            mimeType = matchedMime,
                            isHardwareAccelerated = isHw,
                            detail = detail,
                            maxWidth = maxW,
                            maxHeight = maxH,
                            maxFps = maxFps,
                            supportedSampleRates = sampleRates
                        )
                    )
                }
            }
        }
        return result.sortedWith(
            compareBy<CodecCapabilityInfo> { it.mimeType }
                .thenByDescending { it.isHardwareAccelerated }
                .thenBy { it.codecName }
        )
    }
}
