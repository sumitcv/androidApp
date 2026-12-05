package com.onelock.vault

import androidx.compose.foundation.BorderStroke
import androidx.compose.material3.CardColors
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CardElevation
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp

// "White paper" palette
val PAPER = Color(0xFFFAF9F6)
val PAPER_SURFACE = Color(0xFFFFFFFF)
val HAIRLINE = Color(0xFFE2E8F0)
val INK = Color(0xFF1E293B)
val SLATE = Color(0xFF475569)
val TEAL = Color(0xFF0F766E)
val INK_BLUE = Color(0xFF2563EB)

private val paperScheme = lightColorScheme(
    primary = TEAL,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE6F2F0),
    onPrimaryContainer = Color(0xFF134E4A),
    secondary = INK_BLUE,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFEAF1FF),
    onSecondaryContainer = Color(0xFF1E3A8A),
    tertiary = INK_BLUE,
    background = PAPER,
    onBackground = INK,
    surface = PAPER_SURFACE,
    onSurface = INK,
    surfaceVariant = Color(0xFFF1F5F9),
    onSurfaceVariant = SLATE,
    outline = Color(0xFFCBD5E1),
    outlineVariant = HAIRLINE,
    surfaceTint = Color.Transparent,
    surfaceContainerLowest = PAPER_SURFACE,
    surfaceContainerLow = PAPER_SURFACE,
    surfaceContainer = PAPER_SURFACE,
    surfaceContainerHigh = Color(0xFFF8FAFC),
    surfaceContainerHighest = Color(0xFFF1F5F9),
    inverseSurface = INK,
    inverseOnSurface = PAPER,
    inversePrimary = Color(0xFF5EEAD4),
    error = Color(0xFFB91C1C),
)

/** Every text style in a monospace face so 0/O and 1/l/I stay distinguishable. */
private fun monoTypography(): Typography {
    val base = Typography()
    fun TextStyle.mono() = copy(fontFamily = FontFamily.Monospace)
    return Typography(
        displayLarge = base.displayLarge.mono(), displayMedium = base.displayMedium.mono(), displaySmall = base.displaySmall.mono(),
        headlineLarge = base.headlineLarge.mono(), headlineMedium = base.headlineMedium.mono(), headlineSmall = base.headlineSmall.mono(),
        titleLarge = base.titleLarge.mono(), titleMedium = base.titleMedium.mono(), titleSmall = base.titleSmall.mono(),
        bodyLarge = base.bodyLarge.mono(), bodyMedium = base.bodyMedium.mono(), bodySmall = base.bodySmall.mono(),
        labelLarge = base.labelLarge.mono(), labelMedium = base.labelMedium.mono(), labelSmall = base.labelSmall.mono(),
    )
}

@Composable
fun oneLockTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = paperScheme, typography = monoTypography(), content = content)
}

/** Flat white card with a 1dp hairline border: no shadow, no tint. */
@Composable
fun paperCardColors(): CardColors = CardDefaults.cardColors(containerColor = PAPER_SURFACE)

@Composable
fun paperCardElevation(): CardElevation = CardDefaults.cardElevation(defaultElevation = 0.dp)

fun paperBorder(): BorderStroke = BorderStroke(1.dp, HAIRLINE)
