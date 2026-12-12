package com.astrome.storagepulse

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.background
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun pulseCard(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val palette = PulseTheme.palette
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = palette.card),
        border = BorderStroke(1.dp, palette.border),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            content = content,
        )
    }
}

@Composable
fun sectionHeader(
    icon: ImageVector,
    title: String,
    subtitle: String? = null,
    modifier: Modifier = Modifier,
    trailing: @Composable (() -> Unit)? = null,
) {
    val palette = PulseTheme.palette
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = palette.primary,
            modifier = Modifier
                .size(36.dp)
                .clip(CircleShape)
                .background(palette.primary.copy(alpha = 0.14f))
                .padding(8.dp),
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = palette.textPrimary)
            if (subtitle != null) {
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = palette.textMuted)
            }
        }
        trailing?.invoke()
    }
}

/** Single-line text that never wraps; shrinks its font until it fits the available width. */
@Composable
fun fitText(
    text: String,
    baseSize: TextUnit,
    modifier: Modifier = Modifier,
    color: Color = PulseTheme.palette.textPrimary,
    fontWeight: FontWeight = FontWeight.Bold,
    minSize: TextUnit = 12.sp,
) {
    var size by remember(text.length, baseSize) { mutableStateOf(baseSize) }
    Text(
        text = text,
        modifier = modifier,
        color = color,
        fontWeight = fontWeight,
        fontSize = size,
        maxLines = 1,
        softWrap = false,
        overflow = TextOverflow.Clip,
        style = MaterialTheme.typography.headlineSmall,
        onTextLayout = { result ->
            if (result.didOverflowWidth && size.value > minSize.value) {
                size = (size.value * 0.92f).sp
            }
        },
    )
}

/** A number with a smaller muted unit beside it, e.g. "42.10 GB". The unit never wraps. */
@Composable
fun metricText(
    parts: ByteParts,
    valueSize: TextUnit = 26.sp,
    color: Color = PulseTheme.palette.textPrimary,
) {
    Row(verticalAlignment = Alignment.Bottom) {
        fitText(
            text = parts.value,
            baseSize = valueSize,
            modifier = Modifier.weight(1f, fill = false),
            color = color,
        )
        Spacer(Modifier.width(4.dp))
        Text(
            text = parts.unit,
            style = MaterialTheme.typography.labelLarge,
            color = PulseTheme.palette.textMuted,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.padding(bottom = 3.dp),
        )
    }
}

@Composable
fun statTile(
    label: String,
    parts: ByteParts,
    accent: Color,
    modifier: Modifier = Modifier,
) {
    val palette = PulseTheme.palette
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(palette.background)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Spacer(Modifier.size(8.dp).clip(CircleShape).background(accent))
            Text(
                label,
                style = MaterialTheme.typography.labelMedium,
                color = palette.textMuted,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
            )
        }
        metricText(parts, valueSize = 22.sp)
    }
}

@Composable
fun legendDot(color: Color, label: String, value: String, modifier: Modifier = Modifier) {
    val palette = PulseTheme.palette
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Spacer(Modifier.size(10.dp).clip(CircleShape).background(color))
        Text(label, style = MaterialTheme.typography.bodySmall, color = palette.textMuted)
        Text(value, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold, color = palette.textPrimary)
    }
}

class BarSegment(val fraction: Float, val color: Color)

/** A horizontal multi-segment bar whose segments animate smoothly as the data changes. */
@Composable
fun segmentedBar(
    segments: List<BarSegment>,
    modifier: Modifier = Modifier,
    barHeight: Dp = 14.dp,
    alpha: Float = 1f,
) {
    val palette = PulseTheme.palette
    val animated = segments.map { segment ->
        animateFloatAsState(
            targetValue = segment.fraction.coerceIn(0f, 1f),
            animationSpec = tween(durationMillis = 700),
            label = "barSegment",
        ).value
    }
    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(barHeight)
            .clip(RoundedCornerShape(barHeight / 2)),
    ) {
        drawRect(color = palette.freeTrack)
        var x = 0f
        animated.forEachIndexed { index, fraction ->
            val width = size.width * fraction
            if (width > 0f) {
                drawRect(
                    color = segments[index].color.copy(alpha = alpha),
                    topLeft = Offset(x, 0f),
                    size = Size(width, size.height),
                )
            }
            x += width
        }
    }
}
