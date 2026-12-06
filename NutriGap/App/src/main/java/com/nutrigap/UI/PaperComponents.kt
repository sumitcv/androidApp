package com.nutrigap.UI

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nutrigap.Domain.CalorieStatus
import com.nutrigap.UI.Theme.Paper
import com.nutrigap.UI.Theme.PaperDimens
import com.nutrigap.UI.Theme.PaperShapes

/** Every chip and text field shares this height so rows line up. */
val CONTROL_HEIGHT = 48.dp

/** Soft paper card with a crisp ink border and no drop shadow. */
@Composable
fun PaperCard(
    modifier: Modifier = Modifier,
    shape: Shape = PaperShapes.card,
    background: Color = Paper.card,
    borderColor: Color = Paper.ink,
    onClick: (() -> Unit)? = null,
    contentPadding: PaddingValues = PaddingValues(16.dp),
    content: @Composable ColumnScope.() -> Unit
) {
    val clickModifier = if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier
    Column(
        modifier = modifier
            .clip(shape)
            .background(background)
            .border(PaperDimens.border, borderColor, shape)
            .then(clickModifier)
            .padding(contentPadding),
        content = content
    )
}

/**
 * Rounded 12dp chip with centred text. Selected chips get an ink wash and a coloured border.
 * Give it a width modifier (e.g. weight(1f)) when used in a grid so every cell matches.
 */
@Composable
fun PaperChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    accent: Color = Paper.forestGreen,
    wash: Color = Paper.greenWash,
    subLabel: String? = null,
    height: Dp = CONTROL_HEIGHT
) {
    val border = if (selected) accent else Paper.ink.copy(alpha = 0.45f)
    Column(
        modifier = modifier
            .height(height)
            .clip(PaperShapes.chip)
            .background(if (selected) wash else Paper.card)
            .border(if (selected) 2.dp else PaperDimens.border, border, PaperShapes.chip)
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = if (selected) accent else Paper.ink,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            textAlign = TextAlign.Center,
            maxLines = if (subLabel == null) 2 else 1,
            overflow = TextOverflow.Ellipsis
        )
        if (subLabel != null) {
            Text(
                text = subLabel,
                style = MaterialTheme.typography.bodySmall,
                color = if (selected) accent else Paper.inkSoft,
                textAlign = TextAlign.Center,
                maxLines = 1
            )
        }
    }
}

/**
 * Lays items out in equal-width columns so chips never wrap unevenly.
 * Empty cells at the end of the last row are padded so widths stay identical.
 */
@Composable
fun <T> ChipGrid(
    items: List<T>,
    columns: Int,
    modifier: Modifier = Modifier,
    spacing: Dp = 8.dp,
    cell: @Composable (item: T, cellModifier: Modifier) -> Unit
) {
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(spacing)) {
        items.chunked(columns).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(spacing), modifier = Modifier.fillMaxWidth()) {
                row.forEach { item -> cell(item, Modifier.weight(1f)) }
                repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

/** Big filled button with 16dp corners. */
@Composable
fun PaperButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    filled: Boolean = true,
    color: Color = Paper.forestGreen
) {
    val bg = when {
        !enabled -> Paper.inkFaint
        filled -> color
        else -> Paper.card
    }
    val fg = when {
        !enabled -> Paper.inkSoft
        filled -> Paper.card
        else -> color
    }
    Box(
        modifier = modifier
            .heightIn(min = 52.dp)
            .clip(PaperShapes.button)
            .background(bg)
            .border(PaperDimens.border, if (enabled) Paper.ink else Paper.inkSoft, PaperShapes.button)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(text = text, style = MaterialTheme.typography.titleLarge, color = fg, textAlign = TextAlign.Center)
    }
}

/** Outlined paper text field used everywhere for consistent height and colours. */
@Composable
fun PaperTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    suffix: String? = null,
    numeric: Boolean = false,
    decimal: Boolean = false,
    placeholder: String? = null,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null
) {
    OutlinedTextField(
        value = value,
        onValueChange = { input ->
            if (numeric) {
                onValueChange(input.filter { it.isDigit() || (decimal && it == '.') }.take(6))
            } else {
                onValueChange(input.take(60))
            }
        },
        label = { Text(label, style = MaterialTheme.typography.bodyMedium) },
        placeholder = placeholder?.let { { Text(it, style = MaterialTheme.typography.bodyLarge, color = Paper.inkSoft) } },
        suffix = suffix?.let { { Text(it, style = MaterialTheme.typography.bodyMedium, color = Paper.inkSoft) } },
        leadingIcon = leading,
        trailingIcon = trailing,
        singleLine = true,
        textStyle = MaterialTheme.typography.bodyLarge,
        keyboardOptions = KeyboardOptions(
            keyboardType = when {
                decimal -> KeyboardType.Decimal
                numeric -> KeyboardType.Number
                else -> KeyboardType.Text
            }
        ),
        shape = PaperShapes.input,
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = Paper.forestGreen,
            unfocusedBorderColor = Paper.ink,
            focusedLabelColor = Paper.forestGreen,
            unfocusedLabelColor = Paper.inkSoft,
            focusedContainerColor = Paper.card,
            unfocusedContainerColor = Paper.card,
            cursorColor = Paper.forestGreen
        ),
        modifier = modifier
    )
}

/** Rounded progress bar. */
@Composable
fun PaperProgressBar(
    fraction: Float,
    color: Color,
    modifier: Modifier = Modifier,
    height: Dp = 12.dp
) {
    val shape = RoundedCornerShape(50)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .clip(shape)
            .background(Paper.background)
            .border(PaperDimens.border, Paper.ink, shape)
    ) {
        val clamped = fraction.coerceIn(0f, 1f)
        if (clamped > 0f) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(clamped)
                    .fillMaxHeight()
                    .clip(shape)
                    .background(color)
            )
        }
    }
}

@Composable
fun StatusBadge(status: CalorieStatus, modifier: Modifier = Modifier) {
    val (ink, wash) = statusColors(status)
    Box(
        modifier = modifier
            .clip(PaperShapes.pill)
            .background(wash)
            .border(PaperDimens.border, ink, PaperShapes.pill)
            .padding(horizontal = 10.dp, vertical = 3.dp)
    ) {
        Text(status.label, style = MaterialTheme.typography.labelMedium, color = ink, fontWeight = FontWeight.Bold)
    }
}

fun statusColors(status: CalorieStatus): Pair<Color, Color> = when (status) {
    CalorieStatus.WITHIN -> Paper.forestGreen to Paper.greenWash
    CalorieStatus.NEAR_LIMIT -> Paper.ochreAmber to Paper.amberWash
    CalorieStatus.OVER -> Paper.brickRed to Paper.redWash
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = MaterialTheme.typography.headlineSmall,
        color = Paper.ink,
        modifier = modifier.padding(bottom = 8.dp)
    )
}

/** Small grey caption under a section title. */
@Composable
fun Caption(text: String, modifier: Modifier = Modifier, color: Color = Paper.inkSoft) {
    Text(text = text, style = MaterialTheme.typography.bodyMedium, color = color, modifier = modifier)
}

/** "Label over value" block used inside stat cards. */
@Composable
fun StatBlock(label: String, value: String, modifier: Modifier = Modifier, valueColor: Color = Paper.ink) {
    Column(modifier = modifier) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = Paper.inkSoft)
        Text(value, style = MaterialTheme.typography.headlineMedium, color = valueColor)
    }
}
