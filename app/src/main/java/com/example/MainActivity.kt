package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.Videocam
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.domain.AppLogHub
import com.example.domain.HardwareCapabilitiesReport
import com.example.domain.LogLevel
import com.example.ui.components.BlackStandbyOverlay
import com.example.ui.components.DebugDiagnosticsDialog
import com.example.ui.components.FloatingDebugBall
import com.example.ui.screens.ConsoleScreen
import com.example.ui.screens.ServerScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.TimelineScreen
import com.example.ui.theme.CyanContainer
import com.example.ui.theme.CyanPrimary
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.QuietGuardTheme
import com.example.ui.theme.SurfaceLow
import com.example.ui.theme.TextSecondary
import com.example.ui.viewmodel.AppTab
import com.example.ui.viewmodel.MonitorViewModel

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        com.example.server.EmbeddedServerController.ensureInitialized(applicationContext)
        enableEdgeToEdge()
        setContent {
            QuietGuardTheme {
                QuietGuardApp()
            }
        }
    }
}

private data class NavDestination(
    val tab: AppTab,
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
)

private val appDestinations = listOf(
    NavDestination(AppTab.CONSOLE, R.string.nav_console, Icons.Filled.Videocam, Icons.Outlined.Videocam, "nav_console"),
    NavDestination(AppTab.TIMELINE, R.string.nav_timeline, Icons.Filled.History, Icons.Outlined.History, "nav_timeline"),
    NavDestination(AppTab.SETTINGS, R.string.nav_settings, Icons.Filled.Tune, Icons.Outlined.Tune, "nav_settings"),
    NavDestination(AppTab.SERVER, R.string.nav_server, Icons.Filled.Dns, Icons.Outlined.Dns, "nav_server")
)

@Composable
fun QuietGuardApp(
    viewModel: MonitorViewModel = viewModel()
) {
    val selectedTab by viewModel.selectedTab.collectAsStateWithLifecycle()
    val blackStandby by viewModel.blackStandbyActive.collectAsStateWithLifecycle()
    val debugDialogVisible by viewModel.debugDialogVisible.collectAsStateWithLifecycle()
    val hardwareReport by viewModel.hardwareReport.collectAsStateWithLifecycle()
    val appLogs by AppLogHub.logs.collectAsStateWithLifecycle()
    val hasLogErrors = appLogs.any { it.level == LogLevel.ERROR }

    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val selectedDayStartMs by viewModel.selectedDayStartMs.collectAsStateWithLifecycle()
    val timelineVisibleMs by viewModel.timelineVisibleMs.collectAsStateWithLifecycle()
    val cursorOffsetMs by viewModel.cursorOffsetMs.collectAsStateWithLifecycle()
    val daySegments by viewModel.daySegments.collectAsStateWithLifecycle()

    if (selectedTab != AppTab.CONSOLE && !blackStandby && !debugDialogVisible) {
        BackHandler {
            viewModel.selectTab(AppTab.CONSOLE)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianBg)
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val useNavigationRail = maxWidth >= 600.dp

            if (useNavigationRail) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .windowInsetsPadding(WindowInsets.safeDrawing)
                ) {
                    NavigationRail(
                        containerColor = SurfaceLow,
                        modifier = Modifier.fillMaxHeight()
                    ) {
                        Spacer(modifier = Modifier.height(12.dp))
                        appDestinations.forEach { dest ->
                            val selected = selectedTab == dest.tab
                            NavigationRailItem(
                                selected = selected,
                                onClick = { viewModel.selectTab(dest.tab) },
                                modifier = Modifier.testTag(dest.testTag),
                                icon = {
                                    Icon(
                                        imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                        contentDescription = stringResource(dest.labelRes)
                                    )
                                },
                                label = {
                                    Text(
                                        text = stringResource(dest.labelRes),
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                },
                                colors = NavigationRailItemDefaults.colors(
                                    selectedIconColor = CyanPrimary,
                                    selectedTextColor = CyanPrimary,
                                    indicatorColor = CyanContainer,
                                    unselectedIconColor = TextSecondary,
                                    unselectedTextColor = TextSecondary
                                )
                            )
                        }
                    }
                    VerticalDivider(color = HairlineBorder)
                    Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                        ActiveTabContent(
                            selectedTab = selectedTab,
                            uiState = uiState,
                            hardwareReport = hardwareReport,
                            selectedDayStartMs = selectedDayStartMs,
                            timelineVisibleMs = timelineVisibleMs,
                            cursorOffsetMs = cursorOffsetMs,
                            daySegments = daySegments,
                            viewModel = viewModel
                        )
                    }
                }
            } else {
                Scaffold(
                    containerColor = ObsidianBg,
                    contentWindowInsets = WindowInsets.safeDrawing,
                    bottomBar = {
                        NavigationBar(
                            containerColor = SurfaceLow,
                            windowInsets = WindowInsets.navigationBars
                        ) {
                            appDestinations.forEach { dest ->
                                val selected = selectedTab == dest.tab
                                NavigationBarItem(
                                    selected = selected,
                                    onClick = { viewModel.selectTab(dest.tab) },
                                    modifier = Modifier.testTag(dest.testTag),
                                    icon = {
                                        Icon(
                                            imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                            contentDescription = stringResource(dest.labelRes)
                                        )
                                    },
                                    label = {
                                        Text(
                                            text = stringResource(dest.labelRes),
                                            style = MaterialTheme.typography.labelSmall
                                        )
                                    },
                                    colors = NavigationBarItemDefaults.colors(
                                        selectedIconColor = CyanPrimary,
                                        selectedTextColor = CyanPrimary,
                                        indicatorColor = CyanContainer,
                                        unselectedIconColor = TextSecondary,
                                        unselectedTextColor = TextSecondary
                                    )
                                )
                            }
                        }
                    }
                ) { innerPadding ->
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding)
                    ) {
                        ActiveTabContent(
                            selectedTab = selectedTab,
                            uiState = uiState,
                            hardwareReport = hardwareReport,
                            selectedDayStartMs = selectedDayStartMs,
                            timelineVisibleMs = timelineVisibleMs,
                            cursorOffsetMs = cursorOffsetMs,
                            daySegments = daySegments,
                            viewModel = viewModel
                        )
                    }
                }
            }

            if (!blackStandby) {
                FloatingDebugBall(
                    hasErrors = hasLogErrors,
                    onClick = { viewModel.setDebugDialogVisible(true) },
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .windowInsetsPadding(WindowInsets.navigationBars)
                        .padding(
                            start = 14.dp,
                            bottom = if (useNavigationRail) 18.dp else 92.dp
                        )
                )
            }
        }

        if (debugDialogVisible && !blackStandby) {
            DebugDiagnosticsDialog(
                hardwareReport = hardwareReport,
                onRefreshHardware = { viewModel.refreshHardwareCapabilities() },
                onDismiss = { viewModel.setDebugDialogVisible(false) }
            )
        }

        if (blackStandby) {
            BlackStandbyOverlay(
                uiState = uiState,
                onExit = { viewModel.setBlackStandby(false) }
            )
        }
    }
}

@Composable
private fun ActiveTabContent(
    selectedTab: AppTab,
    uiState: com.example.ui.viewmodel.MonitorUiState,
    hardwareReport: HardwareCapabilitiesReport,
    selectedDayStartMs: Long,
    timelineVisibleMs: Long,
    cursorOffsetMs: Long,
    daySegments: List<com.example.data.db.MediaSegmentEntity>,
    viewModel: MonitorViewModel
) {
    when (selectedTab) {
        AppTab.CONSOLE -> ConsoleScreen(
            uiState = uiState,
            onStartMonitoring = { viewModel.startMonitoring() },
            onStopMonitoring = { viewModel.stopMonitoring() },
            onForceRollover = { viewModel.forceRolloverSegment() },
            onToggleLocalPreview = {
                viewModel.updateConfig { it.copy(localPreviewEnabled = !it.localPreviewEnabled) }
            },
            onRotatePreview = {
                viewModel.updateConfig { it.withRotatedCurrentLens() }
            },
            onToggleMirrorPreview = {
                viewModel.updateConfig { it.withToggledMirrorCurrentLens() }
            },
            onEnterBlackStandby = { viewModel.setBlackStandby(true) },
            onPermissionsUpdated = { viewModel.refreshTelemetry() },
            onOpenSettingsTab = { viewModel.selectTab(AppTab.SETTINGS) }
        )
        AppTab.TIMELINE -> TimelineScreen(
            selectedDayStartMs = selectedDayStartMs,
            visibleDurationMs = timelineVisibleMs,
            cursorOffsetMs = cursorOffsetMs,
            segments = daySegments,
            onShiftDay = { viewModel.shiftSelectedDay(it) },
            onJumpToday = { viewModel.jumpToToday() },
            onSelectZoom = { viewModel.setTimelineZoom(it) },
            onZoomVisibleMs = { viewModel.setTimelineVisibleMs(it) },
            onSeekOffsetMs = { viewModel.setCursorOffsetMs(it) },
            onDeleteSegment = { viewModel.deleteSegment(it) }
        )
        AppTab.SETTINGS -> SettingsScreen(
            uiState = uiState,
            hardwareReport = hardwareReport,
            onUpdateConfig = { viewModel.updateConfig(it) },
            onAddSchedule = { track, w -> viewModel.addScheduleWindow(track, w) },
            onToggleSchedule = { track, id -> viewModel.toggleScheduleWindow(track, id) },
            onDeleteSchedule = { track, id -> viewModel.deleteScheduleWindow(track, id) },
            onApplySchedulePreset = { track, preset -> viewModel.applySchedulePreset(track, preset) },
            onOpenDebugConsole = { viewModel.setDebugDialogVisible(true) }
        )
        AppTab.SERVER -> ServerScreen(
            uiState = uiState,
            onUpdateConfig = { viewModel.updateConfig(it) },
            onSavePassword = { viewModel.saveServerPassword(it) },
            onClearPassword = { viewModel.clearServerPassword() },
            onClearServerLogs = { viewModel.clearServerLogs() }
        )
    }
}
