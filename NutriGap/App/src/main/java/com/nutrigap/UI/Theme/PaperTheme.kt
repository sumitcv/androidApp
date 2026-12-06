package com.nutrigap.UI.Theme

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

/** Colour ePaper (Kaleido-style) palette: muted inks on warm matte paper. */
object Paper {
    val background = Color(0xFFF4F1EA)
    val card = Color(0xFFFAF8F3)
    val ink = Color(0xFF22252A)
    val inkSoft = Color(0xFF5C6066)
    val inkFaint = Color(0xFFD9D4C8)
    val forestGreen = Color(0xFF1F6E43)
    val ochreAmber = Color(0xFFB86B00)
    val brickRed = Color(0xFFB82929)
    val slateBlue = Color(0xFF1E4E79)

    /** Light ink-tinted washes used behind badges and selected chips. */
    val greenWash = Color(0xFFE3EDE5)
    val amberWash = Color(0xFFF3E8D6)
    val redWash = Color(0xFFF3DEDA)
    val blueWash = Color(0xFFDEE6EE)
}

object PaperShapes {
    val card = RoundedCornerShape(18.dp)
    val item = RoundedCornerShape(14.dp)
    val input = RoundedCornerShape(14.dp)
    val button = RoundedCornerShape(16.dp)
    val chip = RoundedCornerShape(12.dp)
    val pill = RoundedCornerShape(50)
    val sheet = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
}

object PaperDimens {
    val border = 1.5.dp
}

private val headerFamily = FontFamily.Serif
private val bodyFamily = FontFamily.SansSerif

private val paperTypography = Typography(
    displayLarge = TextStyle(fontFamily = headerFamily, fontWeight = FontWeight.Bold, fontSize = 38.sp, lineHeight = 42.sp),
    displayMedium = TextStyle(fontFamily = headerFamily, fontWeight = FontWeight.Bold, fontSize = 28.sp, lineHeight = 32.sp),
    headlineLarge = TextStyle(fontFamily = headerFamily, fontWeight = FontWeight.Bold, fontSize = 24.sp, lineHeight = 30.sp),
    headlineMedium = TextStyle(fontFamily = headerFamily, fontWeight = FontWeight.Bold, fontSize = 20.sp, lineHeight = 26.sp),
    headlineSmall = TextStyle(fontFamily = headerFamily, fontWeight = FontWeight.Bold, fontSize = 18.sp, lineHeight = 24.sp),
    titleLarge = TextStyle(fontFamily = bodyFamily, fontWeight = FontWeight.SemiBold, fontSize = 17.sp, lineHeight = 22.sp),
    titleMedium = TextStyle(fontFamily = bodyFamily, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, lineHeight = 20.sp),
    titleSmall = TextStyle(fontFamily = bodyFamily, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 18.sp),
    bodyLarge = TextStyle(fontFamily = bodyFamily, fontSize = 15.sp, lineHeight = 21.sp),
    bodyMedium = TextStyle(fontFamily = bodyFamily, fontSize = 13.sp, lineHeight = 18.sp),
    bodySmall = TextStyle(fontFamily = bodyFamily, fontSize = 12.sp, lineHeight = 16.sp),
    labelLarge = TextStyle(fontFamily = bodyFamily, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 18.sp),
    labelMedium = TextStyle(fontFamily = bodyFamily, fontWeight = FontWeight.Medium, fontSize = 13.sp, lineHeight = 16.sp),
    labelSmall = TextStyle(fontFamily = bodyFamily, fontWeight = FontWeight.Medium, fontSize = 12.sp, lineHeight = 14.sp)
)

private val paperColors = lightColorScheme(
    primary = Paper.forestGreen,
    onPrimary = Paper.card,
    primaryContainer = Paper.greenWash,
    onPrimaryContainer = Paper.ink,
    secondary = Paper.ochreAmber,
    onSecondary = Paper.card,
    tertiary = Paper.slateBlue,
    onTertiary = Paper.card,
    error = Paper.brickRed,
    onError = Paper.card,
    background = Paper.background,
    onBackground = Paper.ink,
    surface = Paper.card,
    onSurface = Paper.ink,
    surfaceVariant = Paper.background,
    onSurfaceVariant = Paper.inkSoft,
    surfaceContainerLow = Paper.card,
    surfaceContainer = Paper.card,
    surfaceContainerHigh = Paper.card,
    outline = Paper.ink,
    outlineVariant = Paper.inkFaint
)

@Composable
fun PaperTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = paperColors,
        typography = paperTypography,
        shapes = Shapes(
            small = PaperShapes.chip,
            medium = PaperShapes.item,
            large = PaperShapes.card,
            extraLarge = PaperShapes.sheet
        ),
        content = content
    )
}
