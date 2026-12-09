package com.example.ui.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.db.AppDatabase
import com.example.data.db.MediaSegmentEntity
import com.example.data.db.MediaSegmentRepository
import com.example.data.db.StorageUsageSummary
import com.example.data.model.MonitorConfig
import com.example.data.model.ScheduleWindow
import com.example.data.model.TrackType
import com.example.data.prefs.MonitorConfigRepository
import com.example.domain.DeviceTelemetry
import com.example.domain.DeviceTelemetryMonitor
import com.example.domain.HardwareCapabilitiesInspector
import com.example.domain.HardwareCapabilitiesReport
import com.example.domain.StorageEstimate
import com.example.domain.StorageEstimator
import com.example.server.ServerRuntimeHub
import com.example.server.ServerRuntimeState
import com.example.service.MonitoringRuntimeHub
import com.example.service.MonitoringService
import com.example.service.ServiceRuntimeState
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.Calendar

enum class AppTab(val route: String) {
    CONSOLE("console"),
    TIMELINE("timeline"),
    SETTINGS("settings"),
    SERVER("server")
}

enum class TimelineZoom(val label: String, val visibleDurationMs: Long) {
    H24("24小时", 24L * 3600_000L),
    H6("6小时", 6L * 3600_000L),
    H1("1小时", 1L * 3600_000L),
    M15("15分钟", 15L * 60_000L),
    M5("5分钟", 5L * 60_000L)
}

data class MonitorUiState(
    val config: MonitorConfig = MonitorConfig(),
    val estimate: StorageEstimate = StorageEstimator.estimate(MonitorConfig()),
    val storageUsage: StorageUsageSummary = StorageUsageSummary(),
    val telemetry: DeviceTelemetry = DeviceTelemetry(),
    val runtime: ServiceRuntimeState = ServiceRuntimeState(),
    val serverRuntime: ServerRuntimeState = ServerRuntimeState(),
    val isVideoInScheduleNow: Boolean = true,
    val isAudioInScheduleNow: Boolean = true
)

@OptIn(ExperimentalCoroutinesApi::class)
class MonitorViewModel(application: Application) : AndroidViewModel(application) {

    private val configRepo = MonitorConfigRepository(application)
    private val segmentRepo = MediaSegmentRepository(
        AppDatabase.getInstance(application).mediaSegmentDao()
    )

    private val _selectedTab = MutableStateFlow(AppTab.CONSOLE)
    val selectedTab: StateFlow<AppTab> = _selectedTab.asStateFlow()

    private val _blackStandbyActive = MutableStateFlow(false)
    val blackStandbyActive: StateFlow<Boolean> = _blackStandbyActive.asStateFlow()

    private val _debugDialogVisible = MutableStateFlow(false)
    val debugDialogVisible: StateFlow<Boolean> = _debugDialogVisible.asStateFlow()

    private val _hardwareReport = MutableStateFlow(HardwareCapabilitiesInspector.inspect(application))
    val hardwareReport: StateFlow<HardwareCapabilitiesReport> = _hardwareReport.asStateFlow()

    private val _telemetry = MutableStateFlow(DeviceTelemetryMonitor.readSnapshot(application))

    private val _selectedDayStartMs = MutableStateFlow(startOfTodayMs())
    val selectedDayStartMs: StateFlow<Long> = _selectedDayStartMs.asStateFlow()

    private val _timelineVisibleMs = MutableStateFlow(TimelineZoom.H6.visibleDurationMs)
    val timelineVisibleMs: StateFlow<Long> = _timelineVisibleMs.asStateFlow()

    private val _cursorOffsetMs = MutableStateFlow(currentDayOffsetMs())
    val cursorOffsetMs: StateFlow<Long> = _cursorOffsetMs.asStateFlow()

    val uiState: StateFlow<MonitorUiState> = combine(
        configRepo.configFlow,
        segmentRepo.observeStorageUsage(),
        _telemetry,
        MonitoringRuntimeHub.state,
        ServerRuntimeHub.state
    ) { config, usage, telemetry, runtime, serverRuntime ->
        MonitorUiState(
            config = config,
            estimate = StorageEstimator.estimate(config),
            storageUsage = usage,
            telemetry = telemetry,
            runtime = runtime,
            serverRuntime = serverRuntime,
            isVideoInScheduleNow = config.videoEnabled &&
                StorageEstimator.isNowInSchedule(config.videoSchedules, telemetry.currentMinuteOfDay),
            isAudioInScheduleNow = config.audioEnabled &&
                StorageEstimator.isNowInSchedule(config.audioSchedules, telemetry.currentMinuteOfDay)
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = MonitorUiState(
            telemetry = _telemetry.value,
            runtime = MonitoringRuntimeHub.state.value,
            serverRuntime = ServerRuntimeHub.state.value
        )
    )

    val daySegments: StateFlow<List<MediaSegmentEntity>> = _selectedDayStartMs
        .flatMapLatest { dayStart ->
            segmentRepo.observeSegmentsInRange(dayStart, dayStart + DAY_MS)
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = emptyList()
        )

    init {
        viewModelScope.launch {
            while (isActive) {
                delay(5_000)
                refreshTelemetry()
            }
        }
    }

    fun selectTab(tab: AppTab) {
        _selectedTab.value = tab
    }

    fun setBlackStandby(active: Boolean) {
        _blackStandbyActive.value = active
    }

    fun setDebugDialogVisible(visible: Boolean) {
        if (visible) {
            refreshHardwareCapabilities()
        }
        _debugDialogVisible.value = visible
    }

    fun refreshHardwareCapabilities() {
        _hardwareReport.value = HardwareCapabilitiesInspector.inspect(getApplication())
    }

    fun refreshTelemetry() {
        _telemetry.value = DeviceTelemetryMonitor.readSnapshot(getApplication())
    }

    fun startMonitoring() {
        MonitoringService.start(getApplication())
    }

    fun stopMonitoring() {
        MonitoringService.stop(getApplication())
    }

    fun forceRolloverSegment() {
        MonitoringService.forceRollover(getApplication())
    }

    fun deleteSegment(segment: MediaSegmentEntity) {
        viewModelScope.launch {
            segmentRepo.deleteSegmentAndFile(segment)
        }
    }

    fun shiftSelectedDay(deltaDays: Int) {
        val next = _selectedDayStartMs.value + deltaDays * DAY_MS
        val maxDay = startOfTodayMs()
        _selectedDayStartMs.value = next.coerceAtMost(maxDay)
    }

    fun jumpToToday() {
        _selectedDayStartMs.value = startOfTodayMs()
        _cursorOffsetMs.value = currentDayOffsetMs()
    }

    fun setTimelineZoom(zoom: TimelineZoom) {
        _timelineVisibleMs.value = zoom.visibleDurationMs
    }

    fun setTimelineVisibleMs(durationMs: Long) {
        _timelineVisibleMs.value = durationMs.coerceIn(MIN_TIMELINE_VISIBLE_MS, DAY_MS)
    }

    fun setCursorOffsetMs(offsetMs: Long) {
        _cursorOffsetMs.value = offsetMs.coerceIn(0L, DAY_MS - 1_000L)
    }

    fun updateConfig(transform: (MonitorConfig) -> MonitorConfig) {
        viewModelScope.launch {
            configRepo.updateConfig(transform)
        }
    }

    fun addScheduleWindow(track: TrackType, window: ScheduleWindow) {
        updateConfig { cfg ->
            when (track) {
                TrackType.VIDEO -> cfg.copy(videoSchedules = cfg.videoSchedules + window)
                TrackType.AUDIO -> cfg.copy(audioSchedules = cfg.audioSchedules + window)
            }
        }
    }

    fun toggleScheduleWindow(track: TrackType, windowId: String) {
        updateConfig { cfg ->
            when (track) {
                TrackType.VIDEO -> cfg.copy(
                    videoSchedules = cfg.videoSchedules.map {
                        if (it.id == windowId) it.copy(enabled = !it.enabled) else it
                    }
                )
                TrackType.AUDIO -> cfg.copy(
                    audioSchedules = cfg.audioSchedules.map {
                        if (it.id == windowId) it.copy(enabled = !it.enabled) else it
                    }
                )
            }
        }
    }

    fun deleteScheduleWindow(track: TrackType, windowId: String) {
        updateConfig { cfg ->
            when (track) {
                TrackType.VIDEO -> cfg.copy(
                    videoSchedules = cfg.videoSchedules.filterNot { it.id == windowId }
                )
                TrackType.AUDIO -> cfg.copy(
                    audioSchedules = cfg.audioSchedules.filterNot { it.id == windowId }
                )
            }
        }
    }

    fun applySchedulePreset(track: TrackType, preset: List<ScheduleWindow>) {
        updateConfig { cfg ->
            when (track) {
                TrackType.VIDEO -> cfg.copy(videoSchedules = preset)
                TrackType.AUDIO -> cfg.copy(audioSchedules = preset)
            }
        }
    }

    fun saveServerPassword(rawPassword: String) {
        viewModelScope.launch {
            configRepo.setServerPassword(rawPassword)
        }
    }

    fun clearServerPassword() {
        viewModelScope.launch {
            configRepo.clearServerPassword()
        }
    }

    fun clearServerLogs() {
        ServerRuntimeHub.clearLogs()
    }

    companion object {
        const val DAY_MS = 24L * 3600_000L
        const val MIN_TIMELINE_VISIBLE_MS = 2L * 60_000L // 2 minutes max zoom-in

        fun startOfTodayMs(): Long {
            val cal = Calendar.getInstance()
            cal.set(Calendar.HOUR_OF_DAY, 0)
            cal.set(Calendar.MINUTE, 0)
            cal.set(Calendar.SECOND, 0)
            cal.set(Calendar.MILLISECOND, 0)
            return cal.timeInMillis
        }

        fun currentDayOffsetMs(): Long {
            val now = System.currentTimeMillis()
            return (now - startOfTodayMs()).coerceIn(0L, DAY_MS - 1_000L)
        }
    }
}
