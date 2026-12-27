package com.nearpulse.app

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle

enum class AppThemeId(val emoji: String, val label: String) {
    EMERALD_SLATE("🟢", "Emerald Slate"),
    WARM_PAPER("📄", "Warm Paper"),
    CYBER_INDIGO("🟣", "Cyber Indigo"),
}

@Immutable
data class Palette(
    val background: Color,
    val card: Color,
    val cardAlt: Color,
    val text: Color,
    val textMuted: Color,
    val accent: Color,
    val accent2: Color,
    val onAccent: Color,
    val border: Color,
    val open: Color,
    val closed: Color,
    val star: Color,
    val isDark: Boolean,
)

val EmeraldSlate = Palette(
    background = Color(0xFF0B1220),
    card = Color(0xFF131D31),
    cardAlt = Color(0xFF1A2640),
    text = Color(0xFFE5EDF7),
    textMuted = Color(0xFF8A9AB5),
    accent = Color(0xFF10B981),
    accent2 = Color(0xFF06B6D4),
    onAccent = Color(0xFF04130D),
    border = Color(0xFF22304A),
    open = Color(0xFF34D399),
    closed = Color(0xFFF87171),
    star = Color(0xFFFBBF24),
    isDark = true,
)

val WarmPaper = Palette(
    background = Color(0xFFF6F3EC),
    card = Color(0xFFFFFFFF),
    cardAlt = Color(0xFFEFEADF),
    text = Color(0xFF18181B),
    textMuted = Color(0xFF6B6760),
    accent = Color(0xFF059669),
    accent2 = Color(0xFF0E7490),
    onAccent = Color(0xFFFFFFFF),
    border = Color(0xFFE2DCCF),
    open = Color(0xFF047857),
    closed = Color(0xFFB91C1C),
    star = Color(0xFFB45309),
    isDark = false,
)

val CyberIndigo = Palette(
    background = Color(0xFF0D0F24),
    card = Color(0xFF171A38),
    cardAlt = Color(0xFF20244A),
    text = Color(0xFFE8E6FF),
    textMuted = Color(0xFF9A98C7),
    accent = Color(0xFF8B5CF6),
    accent2 = Color(0xFF38BDF8),
    onAccent = Color(0xFFFFFFFF),
    border = Color(0xFF2B2F5C),
    open = Color(0xFF4ADE80),
    closed = Color(0xFFFB7185),
    star = Color(0xFFFACC15),
    isDark = true,
)

fun AppThemeId.palette(): Palette = when (this) {
    AppThemeId.EMERALD_SLATE -> EmeraldSlate
    AppThemeId.WARM_PAPER -> WarmPaper
    AppThemeId.CYBER_INDIGO -> CyberIndigo
}

val LocalPalette = staticCompositionLocalOf { EmeraldSlate }

/** Tabular figures so distances, ratings and coordinates line up in columns. */
val TabularNums = TextStyle(fontFeatureSettings = "tnum")

private fun Palette.toColorScheme(): ColorScheme {
    val base = if (isDark) darkColorScheme() else lightColorScheme()
    return base.copy(
        primary = accent,
        onPrimary = onAccent,
        secondary = accent2,
        onSecondary = onAccent,
        background = background,
        onBackground = text,
        surface = card,
        onSurface = text,
        surfaceVariant = cardAlt,
        onSurfaceVariant = textMuted,
        surfaceContainerLow = card,
        surfaceContainer = card,
        surfaceContainerHigh = cardAlt,
        outline = border,
        outlineVariant = border,
        error = closed,
    )
}

@Composable
fun NearPulseTheme(themeId: AppThemeId, content: @Composable () -> Unit) {
    val palette = themeId.palette()
    androidx.compose.runtime.CompositionLocalProvider(LocalPalette provides palette) {
        MaterialTheme(colorScheme = palette.toColorScheme(), typography = Typography(), content = content)
    }
}
