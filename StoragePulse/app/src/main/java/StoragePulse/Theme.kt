package com.astrome.storagepulse

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.core.view.WindowCompat

enum class ThemeChoice(val displayName: String) {
    EMERALD_SLATE("Emerald Slate"),
    CYBER_INDIGO("Cyber Indigo"),
    WARM_PAPER("Warm Paper"),
}

/** Every colour the custom UI needs, resolved per theme. */
@Immutable
class PulsePalette(
    val isLight: Boolean,
    val background: Color,
    val card: Color,
    val border: Color,
    val primary: Color,
    val onPrimary: Color,
    val secondary: Color,
    val junk: Color,
    val warning: Color,
    val textPrimary: Color,
    val textMuted: Color,
    val appsColor: Color,
    val mediaColor: Color,
    val systemColor: Color,
    val freeTrack: Color,
)

private val emeraldSlatePalette = PulsePalette(
    isLight = false,
    background = Color(0xFF090E1A),
    card = Color(0xFF111827),
    border = Color(0xFF1F2937),
    primary = Color(0xFF10B981),
    onPrimary = Color(0xFF04120D),
    secondary = Color(0xFF06B6D4),
    junk = Color(0xFFF59E0B),
    warning = Color(0xFFF43F5E),
    textPrimary = Color(0xFFF3F4F6),
    textMuted = Color(0xFF9CA3AF),
    appsColor = Color(0xFF06B6D4),
    mediaColor = Color(0xFF10B981),
    systemColor = Color(0xFF64748B),
    freeTrack = Color(0xFF1F2937),
)

private val cyberIndigoPalette = PulsePalette(
    isLight = false,
    background = Color(0xFF0D0B1E),
    card = Color(0xFF17132E),
    border = Color(0xFF2A2450),
    primary = Color(0xFF818CF8),
    onPrimary = Color(0xFF0D0B1E),
    secondary = Color(0xFFC084FC),
    junk = Color(0xFFFBBF24),
    warning = Color(0xFFFB7185),
    textPrimary = Color(0xFFEDEBFF),
    textMuted = Color(0xFFA39FC9),
    appsColor = Color(0xFFC084FC),
    mediaColor = Color(0xFF818CF8),
    systemColor = Color(0xFF6D6A9C),
    freeTrack = Color(0xFF2A2450),
)

private val warmPaperPalette = PulsePalette(
    isLight = true,
    background = Color(0xFFF7F5F0),
    card = Color(0xFFFFFFFF),
    border = Color(0xFFE6E1D6),
    primary = Color(0xFF0F766E),
    onPrimary = Color(0xFFFFFFFF),
    secondary = Color(0xFF059669),
    junk = Color(0xFFD97706),
    warning = Color(0xFFE11D48),
    textPrimary = Color(0xFF111827),
    textMuted = Color(0xFF6B7280),
    appsColor = Color(0xFF059669),
    mediaColor = Color(0xFF0F766E),
    systemColor = Color(0xFF9CA3AF),
    freeTrack = Color(0xFFE9E4D8),
)

fun paletteFor(choice: ThemeChoice): PulsePalette = when (choice) {
    ThemeChoice.EMERALD_SLATE -> emeraldSlatePalette
    ThemeChoice.CYBER_INDIGO -> cyberIndigoPalette
    ThemeChoice.WARM_PAPER -> warmPaperPalette
}

val LocalPulsePalette = staticCompositionLocalOf { emeraldSlatePalette }

object PulseTheme {
    val palette: PulsePalette
        @Composable
        @ReadOnlyComposable
        get() = LocalPulsePalette.current
}

/** Tabular (fixed-width) figures so live counters never jitter. */
fun TextStyle.tabular(): TextStyle = copy(fontFeatureSettings = "tnum")

private fun buildTabularTypography(): Typography {
    val base = Typography()
    return Typography(
        displayLarge = base.displayLarge.tabular(),
        displayMedium = base.displayMedium.tabular(),
        displaySmall = base.displaySmall.tabular(),
        headlineLarge = base.headlineLarge.tabular(),
        headlineMedium = base.headlineMedium.tabular(),
        headlineSmall = base.headlineSmall.tabular(),
        titleLarge = base.titleLarge.tabular(),
        titleMedium = base.titleMedium.tabular(),
        titleSmall = base.titleSmall.tabular(),
        bodyLarge = base.bodyLarge.tabular(),
        bodyMedium = base.bodyMedium.tabular(),
        bodySmall = base.bodySmall.tabular(),
        labelLarge = base.labelLarge.tabular(),
        labelMedium = base.labelMedium.tabular(),
        labelSmall = base.labelSmall.tabular(),
    )
}

private val tabularTypography = buildTabularTypography()

private fun Context.findActivity(): Activity? {
    var current: Context = this
    while (current is ContextWrapper) {
        if (current is Activity) return current
        current = current.baseContext
    }
    return null
}

@Composable
fun storagePulseTheme(choice: ThemeChoice, content: @Composable () -> Unit) {
    val palette = paletteFor(choice)
    val colorScheme = if (palette.isLight) {
        lightColorScheme(
            primary = palette.primary,
            onPrimary = palette.onPrimary,
            secondary = palette.secondary,
            onSecondary = palette.onPrimary,
            background = palette.background,
            onBackground = palette.textPrimary,
            surface = palette.card,
            onSurface = palette.textPrimary,
            surfaceVariant = palette.background,
            onSurfaceVariant = palette.textMuted,
            outline = palette.border,
            error = palette.warning,
        )
    } else {
        darkColorScheme(
            primary = palette.primary,
            onPrimary = palette.onPrimary,
            secondary = palette.secondary,
            onSecondary = palette.onPrimary,
            background = palette.background,
            onBackground = palette.textPrimary,
            surface = palette.card,
            onSurface = palette.textPrimary,
            surfaceVariant = palette.background,
            onSurfaceVariant = palette.textMuted,
            outline = palette.border,
            error = palette.warning,
        )
    }

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = view.context.findActivity()?.window
            if (window != null) {
                val controller = WindowCompat.getInsetsController(window, view)
                controller.isAppearanceLightStatusBars = palette.isLight
                controller.isAppearanceLightNavigationBars = palette.isLight
            }
        }
    }

    CompositionLocalProvider(LocalPulsePalette provides palette) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = tabularTypography,
            content = content,
        )
    }
}
