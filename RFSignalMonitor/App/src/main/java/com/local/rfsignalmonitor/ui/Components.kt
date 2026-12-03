package com.local.rfsignalmonitor.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.local.rfsignalmonitor.domain.SignalGrade
import com.local.rfsignalmonitor.domain.SignalSample

private val TABULAR = TextStyle(fontFeatureSettings = "tnum")

@Composable
fun SectionCard(title: String, modifier: Modifier = Modifier, trailing: String? = null, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(CARD)
            .border(1.dp, CARD_BORDER, RoundedCornerShape(18.dp))
            .padding(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, color = ACCENT_CYAN, fontSize = 13.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.5.sp, modifier = Modifier.weight(1f))
            if (trailing != null) Text(trailing, color = MUTED, fontSize = 12.sp)
        }
        Spacer(Modifier.height(10.dp))
        content()
    }
}

/** 270° arc gauge; the arc colour follows the signal grade. */
@Composable
fun ArcGauge(
    label: String,
    value: Int?,
    unit: String,
    min: Float,
    max: Float,
    grade: SignalGrade,
    modifier: Modifier = Modifier,
) {
    val fraction = value?.let { ((it - min) / (max - min)).coerceIn(0f, 1f) } ?: 0f
    val animated by animateFloatAsState(fraction, tween(600), label = "gauge")
    val color = gradeColor(grade)
    Box(modifier.aspectRatio(1f), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize().padding(6.dp)) {
            val strokeWidth = size.minDimension * 0.09f
            val arcSize = Size(size.width - strokeWidth, size.height - strokeWidth)
            val topLeft = Offset(strokeWidth / 2, strokeWidth / 2)
            drawArc(TRACK, 135f, 270f, false, topLeft, arcSize, style = Stroke(strokeWidth, cap = StrokeCap.Round))
            if (value != null) {
                drawArc(color, 135f, 270f * animated, false, topLeft, arcSize, style = Stroke(strokeWidth, cap = StrokeCap.Round))
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(label, color = MUTED, fontSize = 12.sp, letterSpacing = 1.sp)
            Text(value?.toString() ?: "--", color = TEXT, fontSize = 34.sp, fontWeight = FontWeight.Bold, style = TABULAR)
            Text(unit, color = color, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
fun RowScope.MetricTile(label: String, value: String?, unit: String = "", grade: SignalGrade? = null) {
    Column(
        Modifier
            .weight(1f)
            .clip(RoundedCornerShape(12.dp))
            .background(BACKGROUND)
            .padding(horizontal = 10.dp, vertical = 8.dp),
    ) {
        Text(label, color = MUTED, fontSize = 11.sp, maxLines = 1)
        Row(verticalAlignment = Alignment.Bottom) {
            Text(
                value ?: "N/A",
                color = if (value == null) MUTED else grade?.let(::gradeColor) ?: TEXT,
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold,
                style = TABULAR,
                maxLines = 1,
            )
            if (value != null && unit.isNotEmpty()) {
                Spacer(Modifier.width(3.dp))
                Text(unit, color = MUTED, fontSize = 11.sp, modifier = Modifier.padding(bottom = 2.dp))
            }
        }
    }
}

/** Lays tiles out in rows of [perRow]. */
@Composable
fun MetricGrid(items: List<@Composable RowScope.() -> Unit>, perRow: Int = 3) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items.chunked(perRow).forEach { rowItems ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                rowItems.forEach { item -> item(this) }
                repeat(perRow - rowItems.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
fun Badge(text: String, color: Color) {
    Text(
        text,
        color = color,
        fontSize = 11.sp,
        fontWeight = FontWeight.Bold,
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(color.copy(alpha = 0.15f))
            .border(1.dp, color.copy(alpha = 0.5f), RoundedCornerShape(50))
            .padding(horizontal = 10.dp, vertical = 3.dp),
    )
}

@Composable
fun LegendDot(color: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(color))
        Spacer(Modifier.width(6.dp))
        Text(label, color = MUTED, fontSize = 11.sp)
    }
}

/**
 * Scrolling 60-second chart with two independent scales:
 * RSRP (left, -140…-60 dBm, cyan) and SINR (right, -10…30 dB, violet). Gaps where a value is missing.
 */
@Composable
fun SignalHistoryChart(samples: List<SignalSample>, windowMillis: Long, modifier: Modifier = Modifier) {
    Column(modifier) {
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            LegendDot(ACCENT_CYAN, "RSRP  (-140…-60 dBm)")
            LegendDot(ACCENT_VIOLET, "SINR  (-10…30 dB)")
        }
        Spacer(Modifier.height(8.dp))
        Canvas(Modifier.fillMaxWidth().height(150.dp)) {
            val width = size.width
            val height = size.height
            val dash = PathEffect.dashPathEffect(floatArrayOf(8f, 8f))
            for (i in 1..3) {
                val y = height * i / 4f
                drawLine(CARD_BORDER, Offset(0f, y), Offset(width, y), strokeWidth = 1f, pathEffect = dash)
            }
            if (samples.isEmpty()) return@Canvas
            val end = samples.last().timestampMillis
            val start = end - windowMillis

            fun xFor(t: Long) = ((t - start).toFloat() / windowMillis) * width

            fun drawSeries(valueOf: (SignalSample) -> Int?, minValue: Float, maxValue: Float, color: Color) {
                val path = Path()
                var isDrawing = false
                samples.forEach { sample ->
                    val value = valueOf(sample)
                    if (value == null) {
                        isDrawing = false
                        return@forEach
                    }
                    val fraction = ((value - minValue) / (maxValue - minValue)).coerceIn(0f, 1f)
                    val point = Offset(xFor(sample.timestampMillis), height - fraction * height)
                    if (isDrawing) path.lineTo(point.x, point.y) else path.moveTo(point.x, point.y)
                    isDrawing = true
                }
                drawPath(path, color, style = Stroke(width = 4f, cap = StrokeCap.Round))
                samples.lastOrNull()?.let { last ->
                    valueOf(last)?.let { value ->
                        val fraction = ((value - minValue) / (maxValue - minValue)).coerceIn(0f, 1f)
                        drawCircle(color, 7f, Offset(xFor(last.timestampMillis), height - fraction * height))
                    }
                }
            }
            drawSeries({ it.rsrpDbm }, -140f, -60f, ACCENT_CYAN)
            drawSeries({ it.sinrDb }, -10f, 30f, ACCENT_VIOLET)
        }
        Row(Modifier.fillMaxWidth()) {
            Text("-60 s", color = MUTED, fontSize = 10.sp, modifier = Modifier.weight(1f))
            Text("now", color = MUTED, fontSize = 10.sp)
        }
    }
}
