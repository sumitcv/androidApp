package com.onelock.vault

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CardColors
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CardElevation
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Shapes
import androidx.compose.material3.TextFieldColors
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

// "Soft cards" palette: warm cream base, white cards, orange accent.
val CREAM = Color(0xFFFBF7F2)
val CARD_WHITE = Color(0xFFFFFFFF)
val HAIRLINE = Color(0xFFF0E6DA)
val INK = Color(0xFF2B2118)
val MUTED = Color(0xFF8A7A6C)
val ORANGE = Color(0xFFF97316)
val ORANGE_DARK = Color(0xFFEA580C)
val PEACH = Color(0xFFFFE3CC)
val PEACH_LIGHT = Color(0xFFFFF1E5)
val PEACH_DEEP = Color(0xFFFFD0A8)
val GOOD_GREEN = Color(0xFF15803D)

val SOFT_SHAPE = RoundedCornerShape(18.dp)
val TILE_SHAPE = RoundedCornerShape(20.dp)

/** Soft background and dark foreground for each category's tiles and icons. */
class CategoryColors(val background: Color, val foreground: Color)

fun categoryColors(category: Category): CategoryColors = when (category) {
    Category.BANK -> CategoryColors(Color(0xFFDBEAFE), Color(0xFF1E3A8A))
    Category.EMAIL -> CategoryColors(Color(0xFFFCE7F3), Color(0xFF831843))
    Category.INVESTMENT -> CategoryColors(Color(0xFFDCFCE7), Color(0xFF14532D))
    Category.WEBSITE_APP -> CategoryColors(Color(0xFFFEF3C7), Color(0xFF78350F))
    Category.OTHER -> CategoryColors(Color(0xFFEDE9FE), Color(0xFF4C1D95))
}

fun categoryEmoji(category: Category): String = when (category) {
    Category.BANK -> "🏦"
    Category.EMAIL -> "✉️"
    Category.INVESTMENT -> "📈"
    Category.WEBSITE_APP -> "🌐"
    Category.OTHER -> "🔑"
}

private val softScheme = lightColorScheme(
    primary = ORANGE,
    onPrimary = Color.White,
    primaryContainer = PEACH,
    onPrimaryContainer = Color(0xFF7C2D12),
    secondary = ORANGE_DARK,
    onSecondary = Color.White,
    secondaryContainer = PEACH_LIGHT,
    onSecondaryContainer = Color(0xFF7C2D12),
    tertiary = GOOD_GREEN,
    background = CREAM,
    onBackground = INK,
    surface = CARD_WHITE,
    onSurface = INK,
    surfaceVariant = PEACH_LIGHT,
    onSurfaceVariant = MUTED,
    outline = Color(0xFFE2D3C3),
    outlineVariant = HAIRLINE,
    surfaceTint = Color.Transparent,
    surfaceContainerLowest = CARD_WHITE,
    surfaceContainerLow = CARD_WHITE,
    surfaceContainer = CARD_WHITE,
    surfaceContainerHigh = CREAM,
    surfaceContainerHighest = PEACH_LIGHT,
    inverseSurface = INK,
    inverseOnSurface = CREAM,
    inversePrimary = Color(0xFFFDBA74),
    error = Color(0xFFB91C1C),
)

/** Default sans-serif with bold headings; secret values switch to monospace where they are shown. */
private fun softTypography(): Typography {
    val base = Typography()
    return base.copy(
        headlineMedium = base.headlineMedium.copy(fontWeight = FontWeight.ExtraBold),
        headlineSmall = base.headlineSmall.copy(fontWeight = FontWeight.ExtraBold),
        titleLarge = base.titleLarge.copy(fontWeight = FontWeight.ExtraBold),
        titleMedium = base.titleMedium.copy(fontWeight = FontWeight.Bold),
        titleSmall = base.titleSmall.copy(fontWeight = FontWeight.Bold),
        labelLarge = base.labelLarge.copy(fontWeight = FontWeight.Bold),
    )
}

private val softShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = SOFT_SHAPE,
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp),
)

@Composable
fun oneLockTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = softScheme, typography = softTypography(), shapes = softShapes, content = content)
}

/** White card with a very soft shadow, no tint. */
@Composable
fun softCardColors(): CardColors = CardDefaults.cardColors(containerColor = CARD_WHITE)

@Composable
fun softCardElevation(): CardElevation = CardDefaults.cardElevation(defaultElevation = 1.dp)

fun softBorder(): BorderStroke = BorderStroke(1.dp, HAIRLINE)

/** White, rounded text fields with a warm hairline that turns orange on focus. */
@Composable
fun softFieldColors(): TextFieldColors = OutlinedTextFieldDefaults.colors(
    focusedContainerColor = CARD_WHITE,
    unfocusedContainerColor = CARD_WHITE,
    disabledContainerColor = CARD_WHITE,
    focusedBorderColor = ORANGE,
    unfocusedBorderColor = HAIRLINE,
    focusedLabelColor = ORANGE_DARK,
    cursorColor = ORANGE_DARK,
)
