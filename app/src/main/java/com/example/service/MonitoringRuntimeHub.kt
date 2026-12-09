package com.example.service

import android.view.Surface
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

enum class TrackRunState(val label: String) {
    STOPPED("已停止"),
    SCHEDULE_SLEEPING("时段休眠"),
    RECORDING("录制中"),
    ERROR("异常重试")
}

data class ServiceRuntimeState(
    val isServiceRunning: Boolean = false,
    val startedAtMs: Long = 0L,
    val videoState: TrackRunState = TrackRunState.STOPPED,
    val audioState: TrackRunState = TrackRunState.STOPPED,
    val videoSegmentStartMs: Long? = null,
    val audioSegmentStartMs: Long? = null,
    val activeVideoWidth: Int = 0,
    val activeVideoHeight: Int = 0,
    val activeSensorOrientation: Int = 0,
    val videoError: String? = null,
    val audioError: String? = null,
    val lastCleanupNote: String? = null,
    val completedSegmentsSinceStart: Int = 0
)

/**
 * Process-local reactive bridge between MonitoringService, UI ViewModel,
 * local optional Camera2 preview Surface, and Phase 3 on-demand JPEG snapshot feed.
 */
object MonitoringRuntimeHub {

    private val _state = MutableStateFlow(ServiceRuntimeState())
    val state: StateFlow<ServiceRuntimeState> = _state.asStateFlow()

    private val previewSurfaceRef = AtomicReference<Surface?>(null)
    private val previewSurfaceListenerRef = AtomicReference<((Surface?) -> Unit)?>(null)

    // Phase 3: zero-overhead on-demand JPEG frame buffer (only populated when consumers > 0)
    val latestLiveJpeg = AtomicReference<ByteArray?>(null)
    val liveStreamConsumers = AtomicInteger(0)
    private val liveConsumerListenerRef = AtomicReference<((Int) -> Unit)?>(null)

    fun updateState(transform: (ServiceRuntimeState) -> ServiceRuntimeState) {
        _state.update(transform)
    }

    fun resetStopped() {
        _state.value = ServiceRuntimeState()
        latestLiveJpeg.set(null)
    }

    fun attachPreviewSurface(surface: Surface?) {
        previewSurfaceRef.set(surface)
        previewSurfaceListenerRef.get()?.invoke(surface)
    }

    fun currentPreviewSurface(): Surface? = previewSurfaceRef.get()

    fun setPreviewSurfaceListener(listener: ((Surface?) -> Unit)?) {
        previewSurfaceListenerRef.set(listener)
    }

    fun setLiveConsumerListener(listener: ((Int) -> Unit)?) {
        liveConsumerListenerRef.set(listener)
    }

    fun onLiveViewerConnected(): Int {
        val count = liveStreamConsumers.incrementAndGet()
        liveConsumerListenerRef.get()?.invoke(count)
        return count
    }

    fun onLiveViewerDisconnected(): Int {
        val count = liveStreamConsumers.updateAndGet { (it - 1).coerceAtLeast(0) }
        if (count == 0) {
            latestLiveJpeg.set(null)
        }
        liveConsumerListenerRef.get()?.invoke(count)
        return count
    }
}
