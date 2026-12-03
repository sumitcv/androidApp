package com.local.rfsignalmonitor.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import com.local.rfsignalmonitor.domain.SignalGrade

val BACKGROUND = Color(0xFF070A10)
val CARD = Color(0xFF111723)
val CARD_BORDER = Color(0xFF1E2636)
val TRACK = Color(0xFF1C2433)
val ACCENT_CYAN = Color(0xFF00E5FF)
val ACCENT_VIOLET = Color(0xFFB388FF)
val GOOD_GREEN = Color(0xFF00E676)
val FAIR_YELLOW = Color(0xFFFFD600)
val POOR_RED = Color(0xFFFF5252)
val MUTED = Color(0xFF8A93A6)
val TEXT = Color(0xFFE8ECF3)

fun gradeColor(grade: SignalGrade): Color = when (grade) {
    SignalGrade.GOOD -> GOOD_GREEN
    SignalGrade.FAIR -> FAIR_YELLOW
    SignalGrade.POOR -> POOR_RED
    SignalGrade.UNKNOWN -> MUTED
}

@Composable
fun RFTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = ACCENT_CYAN,
            onPrimary = Color.Black,
            secondary = ACCENT_VIOLET,
            background = BACKGROUND,
            onBackground = TEXT,
            surface = CARD,
            onSurface = TEXT,
            surfaceVariant = CARD,
            error = POOR_RED,
        ),
        content = content,
    )
}
