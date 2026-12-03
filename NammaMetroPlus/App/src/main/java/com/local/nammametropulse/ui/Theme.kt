package com.local.nammametropulse.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import com.local.nammametropulse.domain.CatchStatus
import com.local.nammametropulse.domain.MetroLine
import com.local.nammametropulse.util.lineColorArgb

val NammaPurple = Color(0xFF6A1B9A)
val NammaGreen = Color(0xFF2E7D32)

private val LightColors = lightColorScheme(
    primary = NammaPurple,
    onPrimary = Color.White,
    secondary = NammaGreen,
    onSecondary = Color.White,
    background = Color(0xFFFAF8FC),
    onBackground = Color(0xFF16131A),
    surface = Color.White,
    onSurface = Color(0xFF16131A),
    surfaceVariant = Color(0xFFEFE8F4),
    onSurfaceVariant = Color(0xFF4A4452),
    outlineVariant = Color(0xFFD8CFE0),
    error = Color(0xFFB3261E),
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFFD9A7EE),
    onPrimary = Color(0xFF2B0A3D),
    secondary = Color(0xFF8BD18F),
    onSecondary = Color(0xFF0A2E0D),
    background = Color(0xFF100E13),
    onBackground = Color(0xFFF4EFF7),
    surface = Color(0xFF1B1820),
    onSurface = Color(0xFFF4EFF7),
    surfaceVariant = Color(0xFF2A2630),
    onSurfaceVariant = Color(0xFFCFC6D6),
    outlineVariant = Color(0xFF3F3A47),
    error = Color(0xFFFFB4AB),
)

@Composable
fun NammaMetroTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (isSystemInDarkTheme()) DarkColors else LightColors,
        content = content,
    )
}

fun lineColor(line: MetroLine): Color = Color(lineColorArgb(line))

/** Colours and icon for the three commuter states: Green = comfortable, Amber = brisk, Blue = take the next one. */
data class StatusStyle(val container: Color, val content: Color, val icon: String)

fun statusStyle(status: CatchStatus): StatusStyle = when (status) {
    CatchStatus.COMFORTABLE -> StatusStyle(Color(0xFF2E7D32), Color.White, "✔")
    CatchStatus.BRISK -> StatusStyle(Color(0xFFFFB300), Color(0xFF1B1400), "🚶")
    CatchStatus.TIGHT_CATCH -> StatusStyle(Color(0xFFEF6C00), Color.White, "⏱")
    CatchStatus.TAKE_NEXT -> StatusStyle(Color(0xFF1565C0), Color.White, "🕊")
    CatchStatus.CANNOT_CATCH -> StatusStyle(Color(0xFF5F5A66), Color.White, "⚠")
    CatchStatus.NO_TRAINS -> StatusStyle(Color(0xFF5F5A66), Color.White, "—")
}
