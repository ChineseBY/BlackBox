package com.example.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import com.example.data.model.AppThemeAccent

@Immutable
data class BlackBoxPalette(
    val isDark: Boolean,
    val obsidianBg: Color,
    val surfaceLow: Color,
    val surfaceBase: Color,
    val surfaceElevated: Color,
    val surfaceHighest: Color,
    val hairlineBorder: Color,
    val hairlineStrong: Color,
    val primary: Color,
    val onPrimary: Color,
    val primaryContainer: Color,
    val onPrimaryContainer: Color,
    val secondary: Color,
    val onSecondary: Color,
    val secondaryContainer: Color,
    val onSecondaryContainer: Color,
    val healthyGreen: Color,
    val healthyGreenBg: Color,
    val recordingRed: Color,
    val recordingRedBg: Color,
    val warningOrange: Color,
    val warningOrangeBg: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textMuted: Color
)

/**
 * Resolves the full semantic color palette for Dark mode (original Obsidian surveillance console)
 * or Light mode (crisp Porcelain Mist daylight theme with distinct high-contrast accent colors).
 */
fun resolveBlackBoxPalette(isDark: Boolean, accent: AppThemeAccent): BlackBoxPalette {
    return if (isDark) {
        val (pri, onPri, priCont, onPriCont, sec, onSec, secCont, onSecCont) = when (accent) {
            AppThemeAccent.DEFAULT -> AccentTuple(
                Color(0xFF2DD4BF), Color(0xFF03201C), Color(0xFF0E3834), Color(0xFF99F6E4),
                Color(0xFFF59E0B), Color(0xFF241600), Color(0xFF3A2706), Color(0xFFFDE68A)
            )
            AppThemeAccent.EMERALD -> AccentTuple(
                Color(0xFF10B981), Color(0xFF022014), Color(0xFF0B3526), Color(0xFFA7F3D0),
                Color(0xFFF59E0B), Color(0xFF241600), Color(0xFF3A2706), Color(0xFFFDE68A)
            )
            AppThemeAccent.VIOLET -> AccentTuple(
                Color(0xFFA78BFA), Color(0xFF1C0F3B), Color(0xFF2D1E57), Color(0xFFEDE9FE),
                Color(0xFFF59E0B), Color(0xFF241600), Color(0xFF3A2706), Color(0xFFFDE68A)
            )
            AppThemeAccent.SUNSET -> AccentTuple(
                Color(0xFFFB923C), Color(0xFF2B1200), Color(0xFF431E07), Color(0xFFFED7AA),
                Color(0xFF38BDF8), Color(0xFF031F2D), Color(0xFF0C2F44), Color(0xFFBAE6FD)
            )
        }
        BlackBoxPalette(
            isDark = true,
            obsidianBg = Color(0xFF0B0F14),
            surfaceLow = Color(0xFF10161D),
            surfaceBase = Color(0xFF131A22),
            surfaceElevated = Color(0xFF1A232E),
            surfaceHighest = Color(0xFF222D3B),
            hairlineBorder = Color(0xFF24303F),
            hairlineStrong = Color(0xFF334357),
            primary = pri,
            onPrimary = onPri,
            primaryContainer = priCont,
            onPrimaryContainer = onPriCont,
            secondary = sec,
            onSecondary = onSec,
            secondaryContainer = secCont,
            onSecondaryContainer = onSecCont,
            healthyGreen = Color(0xFF22C55E),
            healthyGreenBg = Color(0xFF0D2B1B),
            recordingRed = Color(0xFFEF4444),
            recordingRedBg = Color(0xFF361215),
            warningOrange = Color(0xFFFB923C),
            warningOrangeBg = Color(0xFF381F0A),
            textPrimary = Color(0xFFE6EDF5),
            textSecondary = Color(0xFF94A3B8),
            textMuted = Color(0xFF64748B)
        )
    } else {
        // Distinct Light Mode daylight palette: Porcelain Mist + Crisp White cards + Royal Cobalt / custom accent
        val (pri, onPri, priCont, onPriCont, sec, onSec, secCont, onSecCont) = when (accent) {
            AppThemeAccent.DEFAULT -> AccentTuple(
                Color(0xFF2563EB), Color(0xFFFFFFFF), Color(0xFFDBEAFE), Color(0xFF1E3A8A),
                Color(0xFFD97706), Color(0xFFFFFFFF), Color(0xFFFEF3C7), Color(0xFF78350F)
            )
            AppThemeAccent.EMERALD -> AccentTuple(
                Color(0xFF0F766E), Color(0xFFFFFFFF), Color(0xFFCCFBF1), Color(0xFF115E59),
                Color(0xFFC2410C), Color(0xFFFFFFFF), Color(0xFFFFEDD5), Color(0xFF7C2D12)
            )
            AppThemeAccent.VIOLET -> AccentTuple(
                Color(0xFF6D28D9), Color(0xFFFFFFFF), Color(0xFFEDE9FE), Color(0xFF4C1D95),
                Color(0xFFD97706), Color(0xFFFFFFFF), Color(0xFFFEF3C7), Color(0xFF78350F)
            )
            AppThemeAccent.SUNSET -> AccentTuple(
                Color(0xFFEA580C), Color(0xFFFFFFFF), Color(0xFFFFEDD5), Color(0xFF7C2D12),
                Color(0xFF0284C7), Color(0xFFFFFFFF), Color(0xFFE0F2FE), Color(0xFF075985)
            )
        }
        BlackBoxPalette(
            isDark = false,
            obsidianBg = Color(0xFFF1F5F9),
            surfaceLow = Color(0xFFFFFFFF),
            surfaceBase = Color(0xFFFFFFFF),
            surfaceElevated = Color(0xFFEBF0F6),
            surfaceHighest = Color(0xFFE2E8F0),
            hairlineBorder = Color(0xFFD5DFEA),
            hairlineStrong = Color(0xFF94A3B8),
            primary = pri,
            onPrimary = onPri,
            primaryContainer = priCont,
            onPrimaryContainer = onPriCont,
            secondary = sec,
            onSecondary = onSec,
            secondaryContainer = secCont,
            onSecondaryContainer = onSecCont,
            healthyGreen = Color(0xFF16A34A),
            healthyGreenBg = Color(0xFFDCFCE7),
            recordingRed = Color(0xFFDC2626),
            recordingRedBg = Color(0xFFFEE2E2),
            warningOrange = Color(0xFFEA580C),
            warningOrangeBg = Color(0xFFFFEDD5),
            textPrimary = Color(0xFF0F172A),
            textSecondary = Color(0xFF475569),
            textMuted = Color(0xFF64748B)
        )
    }
}

private data class AccentTuple(
    val primary: Color,
    val onPrimary: Color,
    val primaryContainer: Color,
    val onPrimaryContainer: Color,
    val secondary: Color,
    val onSecondary: Color,
    val secondaryContainer: Color,
    val onSecondaryContainer: Color
)

val LocalBlackBoxPalette = staticCompositionLocalOf {
    resolveBlackBoxPalette(isDark = true, accent = AppThemeAccent.DEFAULT)
}

// Reactive semantic color tokens backed by LocalBlackBoxPalette so every screen adapts automatically
val ObsidianBg: Color @Composable get() = LocalBlackBoxPalette.current.obsidianBg
val SurfaceLow: Color @Composable get() = LocalBlackBoxPalette.current.surfaceLow
val SurfaceBase: Color @Composable get() = LocalBlackBoxPalette.current.surfaceBase
val SurfaceElevated: Color @Composable get() = LocalBlackBoxPalette.current.surfaceElevated
val SurfaceHighest: Color @Composable get() = LocalBlackBoxPalette.current.surfaceHighest
val HairlineBorder: Color @Composable get() = LocalBlackBoxPalette.current.hairlineBorder
val HairlineStrong: Color @Composable get() = LocalBlackBoxPalette.current.hairlineStrong

val CyanPrimary: Color @Composable get() = LocalBlackBoxPalette.current.primary
val CyanOnPrimary: Color @Composable get() = LocalBlackBoxPalette.current.onPrimary
val CyanContainer: Color @Composable get() = LocalBlackBoxPalette.current.primaryContainer
val CyanOnContainer: Color @Composable get() = LocalBlackBoxPalette.current.onPrimaryContainer

val AmberSecondary: Color @Composable get() = LocalBlackBoxPalette.current.secondary
val AmberOnSecondary: Color @Composable get() = LocalBlackBoxPalette.current.onSecondary
val AmberContainer: Color @Composable get() = LocalBlackBoxPalette.current.secondaryContainer
val AmberOnContainer: Color @Composable get() = LocalBlackBoxPalette.current.onSecondaryContainer

val HealthyGreen: Color @Composable get() = LocalBlackBoxPalette.current.healthyGreen
val HealthyGreenBg: Color @Composable get() = LocalBlackBoxPalette.current.healthyGreenBg
val RecordingRed: Color @Composable get() = LocalBlackBoxPalette.current.recordingRed
val RecordingRedBg: Color @Composable get() = LocalBlackBoxPalette.current.recordingRedBg
val WarningOrange: Color @Composable get() = LocalBlackBoxPalette.current.warningOrange
val WarningOrangeBg: Color @Composable get() = LocalBlackBoxPalette.current.warningOrangeBg

val TextPrimary: Color @Composable get() = LocalBlackBoxPalette.current.textPrimary
val TextSecondary: Color @Composable get() = LocalBlackBoxPalette.current.textSecondary
val TextMuted: Color @Composable get() = LocalBlackBoxPalette.current.textMuted

// Constant OLED true black (always pure black for BlackStandbyOverlay)
val PureBlack = Color(0xFF000000)
