package com.example.ui.components

import android.app.Activity
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.example.R
import com.example.ui.theme.AmberSecondary
import com.example.ui.theme.CyanPrimary
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.PureBlack
import com.example.ui.viewmodel.MonitorUiState
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Pure-black ultra-dim fallback standby mode for ColorOS 13.
 * Drops window brightness to 0.01f, keeps screen awake with pure #000000 pixels,
 * shifts the minimal indicator every 60s to prevent burn-in, and requires a 1.2s
 * long-press to exit so accidental touches won't wake the console.
 */
@Composable
fun BlackStandbyOverlay(
    uiState: MonitorUiState,
    onExit: () -> Unit
) {
    val view = LocalView.current
    BackHandler(onBack = onExit)

    DisposableEffect(view) {
        val window = (view.context as? Activity)?.window
        val originalBrightness = window?.attributes?.screenBrightness
            ?: WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
        val insetsController = window?.let { WindowCompat.getInsetsController(it, view) }

        window?.let { w ->
            w.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            val lp = w.attributes
            lp.screenBrightness = 0.01f
            w.attributes = lp
        }
        insetsController?.apply {
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(WindowInsetsCompat.Type.systemBars())
        }

        onDispose {
            window?.let { w ->
                w.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                val lp = w.attributes
                lp.screenBrightness = originalBrightness
                w.attributes = lp
            }
            insetsController?.show(WindowInsetsCompat.Type.systemBars())
        }
    }

    var nowText by remember { mutableStateOf(formatStandbyClock()) }
    var shiftStep by remember { mutableIntStateOf(0) }
    var isHolding by remember { mutableStateOf(false) }
    var holdProgress by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(Unit) {
        var tick = 0
        while (true) {
            nowText = formatStandbyClock()
            if (tick % 60 == 0) {
                shiftStep = (shiftStep + 1) % 6
            }
            tick++
            delay(1_000)
        }
    }

    LaunchedEffect(isHolding) {
        if (!isHolding) {
            holdProgress = 0f
            return@LaunchedEffect
        }
        val stepMs = 40L
        val totalMs = 1200L
        var elapsed = 0L
        while (isHolding && elapsed < totalMs) {
            delay(stepMs)
            elapsed += stepMs
            holdProgress = (elapsed.toFloat() / totalMs).coerceIn(0f, 1f)
        }
        if (isHolding && elapsed >= totalMs) {
            onExit()
        }
    }

    // Subtle anti-burn-in offset positions
    val shiftOffsets = remember {
        listOf(
            IntOffset(-32, -24),
            IntOffset(28, -18),
            IntOffset(36, 22),
            IntOffset(-24, 30),
            IntOffset(0, -34),
            IntOffset(12, 16)
        )
    }
    val activeOffset = shiftOffsets[shiftStep]
    val animatedProgress by animateFloatAsState(targetValue = holdProgress, label = "standby_hold")

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(PureBlack)
            .testTag("black_standby_overlay")
            .pointerInput(Unit) {
                detectTapGestures(
                    onPress = {
                        isHolding = true
                        tryAwaitRelease()
                        isHolding = false
                    }
                )
            },
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .offset { activeOffset }
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                text = nowText,
                style = MaterialTheme.typography.displaySmall,
                fontFamily = MonoFontFamily,
                color = Color(0xFF334155)
            )
            Spacer(modifier = Modifier.height(10.dp))
            val rt = uiState.runtime
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(
                                if (rt.videoState == com.example.service.TrackRunState.RECORDING)
                                    CyanPrimary.copy(alpha = 0.55f)
                                else Color(0xFF1E293B)
                            )
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (rt.isServiceRunning) "视频:${rt.videoState.label}" else "值守未启动",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color(0xFF334155)
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(
                                if (rt.audioState == com.example.service.TrackRunState.RECORDING)
                                    AmberSecondary.copy(alpha = 0.55f)
                                else Color(0xFF1E293B)
                            )
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (rt.isServiceRunning) "音频:${rt.audioState.label}" else "音频待机",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color(0xFF334155)
                    )
                }
                Text(
                    text = "${uiState.telemetry.batteryLevelPct}% · ${String.format(Locale.US, "%.1f°C", uiState.telemetry.batteryTempC)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color(0xFF334155)
                )
            }

            Spacer(modifier = Modifier.height(22.dp))
            if (isHolding) {
                CircularProgressIndicator(
                    progress = { animatedProgress },
                    modifier = Modifier.size(34.dp),
                    color = CyanPrimary.copy(alpha = 0.65f),
                    trackColor = Color(0xFF1E293B),
                    strokeWidth = 3.dp
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "继续长按退出待机...",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color(0xFF475569)
                )
            } else {
                Text(
                    text = stringResource(R.string.console_black_standby_hint),
                    style = MaterialTheme.typography.labelSmall,
                    color = Color(0xFF1F2937)
                )
            }
        }
    }
}

private fun formatStandbyClock(): String {
    return SimpleDateFormat("HH:mm", Locale.US).format(Date())
}
