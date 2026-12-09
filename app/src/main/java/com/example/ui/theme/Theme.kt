package com.example.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import com.example.data.model.AppThemeAccent
import com.example.data.model.AppThemeMode

val QuietGuardShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(18.dp),
    extraLarge = RoundedCornerShape(24.dp)
)

@Composable
fun QuietGuardTheme(
    themeMode: AppThemeMode = AppThemeMode.DARK,
    themeAccent: AppThemeAccent = AppThemeAccent.DEFAULT,
    content: @Composable () -> Unit
) {
    val systemDark = isSystemInDarkTheme()
    val useDark = when (themeMode) {
        AppThemeMode.DARK -> true
        AppThemeMode.LIGHT -> false
        AppThemeMode.SYSTEM -> systemDark
    }

    val palette = remember(useDark, themeAccent) {
        resolveBlackBoxPalette(isDark = useDark, accent = themeAccent)
    }

    val colorScheme = remember(palette) {
        if (palette.isDark) {
            darkColorScheme(
                primary = palette.primary,
                onPrimary = palette.onPrimary,
                primaryContainer = palette.primaryContainer,
                onPrimaryContainer = palette.onPrimaryContainer,
                secondary = palette.secondary,
                onSecondary = palette.onSecondary,
                secondaryContainer = palette.secondaryContainer,
                onSecondaryContainer = palette.onSecondaryContainer,
                tertiary = palette.healthyGreen,
                onTertiary = palette.obsidianBg,
                tertiaryContainer = palette.healthyGreenBg,
                onTertiaryContainer = palette.textPrimary,
                background = palette.obsidianBg,
                onBackground = palette.textPrimary,
                surface = palette.surfaceBase,
                onSurface = palette.textPrimary,
                surfaceVariant = palette.surfaceElevated,
                onSurfaceVariant = palette.textSecondary,
                surfaceContainerLowest = palette.obsidianBg,
                surfaceContainerLow = palette.surfaceLow,
                surfaceContainer = palette.surfaceBase,
                surfaceContainerHigh = palette.surfaceElevated,
                surfaceContainerHighest = palette.surfaceHighest,
                outline = palette.hairlineStrong,
                outlineVariant = palette.hairlineBorder,
                error = palette.recordingRed,
                onError = palette.textPrimary,
                errorContainer = palette.recordingRedBg,
                onErrorContainer = palette.textPrimary
            )
        } else {
            lightColorScheme(
                primary = palette.primary,
                onPrimary = palette.onPrimary,
                primaryContainer = palette.primaryContainer,
                onPrimaryContainer = palette.onPrimaryContainer,
                secondary = palette.secondary,
                onSecondary = palette.onSecondary,
                secondaryContainer = palette.secondaryContainer,
                onSecondaryContainer = palette.onSecondaryContainer,
                tertiary = palette.healthyGreen,
                onTertiary = palette.surfaceBase,
                tertiaryContainer = palette.healthyGreenBg,
                onTertiaryContainer = palette.textPrimary,
                background = palette.obsidianBg,
                onBackground = palette.textPrimary,
                surface = palette.surfaceBase,
                onSurface = palette.textPrimary,
                surfaceVariant = palette.surfaceElevated,
                onSurfaceVariant = palette.textSecondary,
                surfaceContainerLowest = palette.surfaceBase,
                surfaceContainerLow = palette.surfaceLow,
                surfaceContainer = palette.surfaceBase,
                surfaceContainerHigh = palette.surfaceElevated,
                surfaceContainerHighest = palette.surfaceHighest,
                outline = palette.hairlineStrong,
                outlineVariant = palette.hairlineBorder,
                error = palette.recordingRed,
                onError = palette.surfaceBase,
                errorContainer = palette.recordingRedBg,
                onErrorContainer = palette.textPrimary
            )
        }
    }

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            val controller = WindowCompat.getInsetsController(window, view)
            controller.isAppearanceLightStatusBars = !useDark
            controller.isAppearanceLightNavigationBars = !useDark
        }
    }

    CompositionLocalProvider(LocalBlackBoxPalette provides palette) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = AppTypography,
            shapes = QuietGuardShapes,
            content = content
        )
    }
}
