package com.paperaqi.UI.Theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.paperaqi.Domain.AQICategory

/** "Colored ePaper" palette: warm paper, dark ink, soft muted ink accents. */
object PaperColors {
    val PAPER = Color(0xFFF6F3EC)
    val PAPER_DEEP = Color(0xFFECE7DC)
    val INK_BORDER = Color(0xFF1E2226)
    val INK_TEXT = Color(0xFF181A1C)
    val INK_MUTED = Color(0xFF5B6066)
    val RULE = Color(0xFFD6CFC1)

    val AQI_GOOD = Color(0xFF4F8A5B)
    val AQI_SATISFACTORY = Color(0xFF8FA34A)
    val AQI_MODERATE = Color(0xFFC99A2E)
    val AQI_POOR = Color(0xFFC56A2D)
    val AQI_VERY_POOR = Color(0xFFA8423A)
    val AQI_SEVERE = Color(0xFF6E3550)
    val AQI_UNKNOWN = Color(0xFF9A958B)
}

fun categoryColor(category: AQICategory?): Color = when (category) {
    AQICategory.GOOD -> PaperColors.AQI_GOOD
    AQICategory.SATISFACTORY -> PaperColors.AQI_SATISFACTORY
    AQICategory.MODERATE -> PaperColors.AQI_MODERATE
    AQICategory.POOR -> PaperColors.AQI_POOR
    AQICategory.VERY_POOR -> PaperColors.AQI_VERY_POOR
    AQICategory.SEVERE -> PaperColors.AQI_SEVERE
    null -> PaperColors.AQI_UNKNOWN
}

/** Monospace with tabular figures so numbers never jitter while updating. */
val NUMERIC_STYLE = TextStyle(
    fontFamily = FontFamily.Monospace,
    fontFeatureSettings = "tnum",
    color = PaperColors.INK_TEXT
)

val LABEL_STYLE = TextStyle(
    fontSize = 11.sp,
    fontWeight = FontWeight.SemiBold,
    letterSpacing = 1.sp,
    color = PaperColors.INK_MUTED
)

private val PAPER_COLOR_SCHEME = lightColorScheme(
    primary = PaperColors.INK_BORDER,
    onPrimary = PaperColors.PAPER,
    secondary = PaperColors.INK_MUTED,
    onSecondary = PaperColors.PAPER,
    background = PaperColors.PAPER,
    onBackground = PaperColors.INK_TEXT,
    surface = PaperColors.PAPER,
    onSurface = PaperColors.INK_TEXT,
    surfaceVariant = PaperColors.PAPER_DEEP,
    onSurfaceVariant = PaperColors.INK_MUTED,
    outline = PaperColors.INK_BORDER,
    outlineVariant = PaperColors.RULE,
    error = PaperColors.AQI_VERY_POOR,
    onError = PaperColors.PAPER
)

private val PAPER_SHAPES = Shapes(
    small = RoundedCornerShape(4.dp),
    medium = RoundedCornerShape(6.dp),
    large = RoundedCornerShape(8.dp)
)

@Composable
fun PaperTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = PAPER_COLOR_SCHEME,
        typography = Typography(),
        shapes = PAPER_SHAPES,
        content = content
    )
}
