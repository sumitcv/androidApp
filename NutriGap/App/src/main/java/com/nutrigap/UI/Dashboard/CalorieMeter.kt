package com.nutrigap.UI.Dashboard

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.layout
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nutrigap.Domain.CalorieStatus
import com.nutrigap.UI.Theme.Paper
import com.nutrigap.UI.formatKcal
import com.nutrigap.UI.statusColors

private const val START_ANGLE = 135f
private const val SWEEP_ANGLE = 270f
private const val RING_VISIBLE_HEIGHT = 0.9f

/** 270° ePaper ring: green under 80 %, amber 80–100 %, red over the limit. */
@Composable
fun CalorieMeter(consumed: Int, target: Int, modifier: Modifier = Modifier, diameter: Dp = 200.dp) {
    val status = CalorieStatus.from(consumed, target)
    val (inkColor, _) = statusColors(status)
    val fraction = if (target > 0) (consumed.toFloat() / target).coerceIn(0f, 1f) else 0f
    val animated by animateFloatAsState(fraction, tween(600), label = "calorieRing")

    // The 270° ring leaves the bottom of its square empty, so report a shorter height to the parent.
    Box(
        modifier = modifier
            .size(diameter)
            .layout { measurable, constraints ->
                val placeable = measurable.measure(constraints)
                layout(placeable.width, (placeable.height * RING_VISIBLE_HEIGHT).toInt()) { placeable.place(0, 0) }
            },
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.size(diameter)) {
            val strokeWidth = 18.dp.toPx()
            val inset = strokeWidth / 2 + 2.dp.toPx()
            val arcSize = Size(size.width - inset * 2, size.height - inset * 2)
            val topLeft = Offset(inset, inset)
            // Ink outline around the track so the ring reads crisply on paper.
            drawArc(
                color = Paper.ink,
                startAngle = START_ANGLE,
                sweepAngle = SWEEP_ANGLE,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = strokeWidth + 3.dp.toPx(), cap = StrokeCap.Round)
            )
            drawArc(
                color = Paper.background,
                startAngle = START_ANGLE,
                sweepAngle = SWEEP_ANGLE,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
            )
            if (animated > 0f) {
                drawArc(
                    color = inkColor,
                    startAngle = START_ANGLE,
                    sweepAngle = SWEEP_ANGLE * animated,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
                )
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(formatKcal(consumed), style = MaterialTheme.typography.displayLarge, color = Paper.ink)
            Text("of ${formatKcal(target)} kcal", style = MaterialTheme.typography.bodyLarge, color = Paper.inkSoft)
            val remaining = target - consumed
            Text(
                text = if (remaining >= 0) "${formatKcal(remaining)} left" else "${formatKcal(-remaining)} over",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = inkColor
            )
        }
    }
}
