package com.local.nammametropulse.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.local.nammametropulse.domain.MapLine
import com.local.nammametropulse.domain.MapStation
import com.local.nammametropulse.domain.MetroMapModel
import kotlin.math.hypot
import kotlin.math.pow

/** Stations to ring on the map: where the commuter boards (green) and where they get off (red). */
data class MapHighlight(val boardingKey: String?, val destinationKey: String?)

private const val MIN_ZOOM = 0.8f
private const val MAX_ZOOM = 14f
private const val LABELS_FROM_ZOOM = 2.4f

/**
 * The whole network, drawn as vectors from the station coordinates: it stays sharp at any zoom and needs no image or
 * network. Pinch to zoom, drag to pan, double-tap to zoom in, tap a station for details.
 */
@Composable
fun MetroMapScreen(model: MetroMapModel, highlight: MapHighlight, onUseStation: (stationCode: String) -> Unit) {
    var zoom by remember { mutableFloatStateOf(1f) }
    var pan by remember { mutableStateOf(Offset.Zero) }
    var canvasSize by remember { mutableStateOf(IntSize.Zero) }
    var selected by remember { mutableStateOf<MapStation?>(null) }
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val labelColor = MaterialTheme.colorScheme.onBackground
    val background = MaterialTheme.colorScheme.background

    val paddingPx = with(density) { 36.dp.toPx() }
    val labelStyle = remember(labelColor) { TextStyle(color = labelColor, fontSize = 11.sp, fontWeight = FontWeight.SemiBold) }

    // Map units to screen pixels at zoom 1, so the whole network fits the canvas.
    fun fitScale(): Float {
        if (canvasSize.width == 0 || canvasSize.height == 0) return 1f
        val sx = (canvasSize.width - 2 * paddingPx) / model.width.toFloat()
        val sy = (canvasSize.height - 2 * paddingPx) / model.height.toFloat()
        return minOf(sx, sy)
    }

    fun toScreen(station: MapStation): Offset {
        val p = model.point(station)
        val fit = fitScale()
        val baseX = (canvasSize.width - model.width.toFloat() * fit) / 2f
        val baseY = (canvasSize.height - model.height.toFloat() * fit) / 2f
        return Offset(baseX + p.x.toFloat() * fit, baseY + p.y.toFloat() * fit) * zoom + pan
    }

    fun zoomAround(point: Offset, factor: Float) {
        val newZoom = (zoom * factor).coerceIn(MIN_ZOOM, MAX_ZOOM)
        val applied = newZoom / zoom
        pan = point - (point - pan) * applied
        zoom = newZoom
    }

    Box(Modifier.fillMaxSize().background(background)) {
        Canvas(
            Modifier
                .fillMaxSize()
                .clipToBounds()
                .onSizeChanged { canvasSize = it }
                .pointerInput(Unit) {
                    detectTransformGestures { centroid, panChange, zoomChange, _ ->
                        zoomAround(centroid, zoomChange)
                        pan += panChange
                    }
                }
                .pointerInput(Unit) {
                    detectTapGestures(
                        onDoubleTap = { zoomAround(it, 2f) },
                        onTap = { tap ->
                            val limit = with(density) { 28.dp.toPx() }
                            selected = model.stations
                                .map { it to hypot((toScreen(it) - tap).x, (toScreen(it) - tap).y) }
                                .filter { it.second <= limit }
                                .minByOrNull { it.second }?.first
                        },
                    )
                },
        ) {
            val lineWidth = 5.dp.toPx() * zoom.coerceIn(1f, 3f).pow(0.5f)
            val dotRadius = 3.6.dp.toPx() * zoom.coerceIn(1f, 4f).pow(0.4f)

            // Lines first, so the station dots sit on top.
            for (path in model.lines) {
                val drawn = Path()
                path.stations.forEachIndexed { index, station ->
                    val point = toScreen(station)
                    if (index == 0) drawn.moveTo(point.x, point.y) else drawn.lineTo(point.x, point.y)
                }
                drawPath(drawn, Color(path.line.argb), style = Stroke(width = lineWidth, cap = StrokeCap.Round, join = StrokeJoin.Round))
            }

            val showAllLabels = zoom >= LABELS_FROM_ZOOM
            for (station in model.stations) {
                val center = toScreen(station)
                if (center.x < -40 || center.y < -40 || center.x > size.width + 40 || center.y > size.height + 40) continue

                val isBoarding = station.key == highlight.boardingKey
                val isDestination = station.key == highlight.destinationKey
                val isSelected = station.key == selected?.key

                if (isBoarding || isDestination || isSelected) {
                    val ring = when {
                        isDestination -> Color(0xFFC62828)
                        isBoarding -> Color(0xFF2E7D32)
                        else -> Color(0xFF1565C0)
                    }
                    drawCircle(ring.copy(alpha = 0.25f), radius = dotRadius * 3.2f, center = center)
                    drawCircle(ring, radius = dotRadius * 2.2f, center = center, style = Stroke(width = 3.dp.toPx()))
                }
                if (station.isInterchange) {
                    drawCircle(Color.White, radius = dotRadius * 1.7f, center = center)
                    drawCircle(Color(0xFF212121), radius = dotRadius * 1.7f, center = center, style = Stroke(width = 2.2.dp.toPx()))
                } else {
                    val lineColor = Color(station.lines.first().argb)
                    drawCircle(Color.White, radius = dotRadius, center = center)
                    drawCircle(lineColor, radius = dotRadius, center = center, style = Stroke(width = 2.dp.toPx()))
                }

                val wantsLabel = showAllLabels || station.isInterchange || isBoarding || isDestination || isSelected
                if (wantsLabel) {
                    drawText(
                        textMeasurer = measurer,
                        text = station.name.substringBefore(" ("),
                        topLeft = Offset(center.x + dotRadius * 2.2f, center.y - 8.dp.toPx()),
                        style = labelStyle,
                    )
                }
            }
        }

        // Top: tapped station details.
        selected?.let { station ->
            Surface(
                modifier = Modifier.align(Alignment.TopCenter).padding(12.dp).fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surface,
                shadowElevation = 6.dp,
            ) {
                Column(Modifier.padding(14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(station.name, fontSize = 18.sp, fontWeight = FontWeight.Black, modifier = Modifier.weight(1f))
                        TextButton(onClick = { selected = null }) { Text("CLOSE", fontWeight = FontWeight.Bold) }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        station.lines.forEach { line -> Tag(line.displayName, Color(line.argb), if (line == MapLine.YELLOW) Color(0xFF1B1400) else Color.White) }
                        if (station.isInterchange) Text("Interchange", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    val code = station.code
                    if (code != null) {
                        Spacer(Modifier.padding(top = 8.dp))
                        Button(onClick = { onUseStation(code) }, shape = RoundedCornerShape(14.dp)) {
                            Text("Use as my station", fontWeight = FontWeight.Bold)
                        }
                    } else {
                        Text(
                            "Yellow Line stations are on the map only. Routes and timetables cover the Purple and Green lines.",
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 8.dp),
                        )
                    }
                }
            }
        }

        // Bottom left: legend. Bottom right: zoom buttons.
        Legend(Modifier.align(Alignment.BottomStart).padding(12.dp), highlight)
        Column(Modifier.align(Alignment.BottomEnd).padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val center = Offset(canvasSize.width / 2f, canvasSize.height / 2f)
            FilledTonalButton(onClick = { zoomAround(center, 1.6f) }, modifier = Modifier.size(48.dp), contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp)) {
                Text("+", fontSize = 22.sp, fontWeight = FontWeight.Black)
            }
            FilledTonalButton(onClick = { zoomAround(center, 1f / 1.6f) }, modifier = Modifier.size(48.dp), contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp)) {
                Text("−", fontSize = 22.sp, fontWeight = FontWeight.Black)
            }
            FilledTonalButton(
                onClick = {
                    zoom = 1f
                    pan = Offset.Zero
                },
                modifier = Modifier.size(48.dp),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp),
            ) { Text("⟲", fontSize = 20.sp, fontWeight = FontWeight.Black) }
        }
    }
}

@Composable
private fun Legend(modifier: Modifier, highlight: MapHighlight) {
    Surface(modifier = modifier, shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f), shadowElevation = 4.dp) {
        Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            MapLine.entries.forEach { line ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(width = 22.dp, height = 6.dp).clip(RoundedCornerShape(3.dp)).background(Color(line.argb)))
                    Spacer(Modifier.width(8.dp))
                    Text(line.displayName, fontSize = 12.sp)
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(12.dp).clip(CircleShape).background(Color.White).padding(2.dp).clip(CircleShape).background(Color(0xFF212121)))
                Spacer(Modifier.width(8.dp))
                Text("Interchange", fontSize = 12.sp)
            }
            if (highlight.boardingKey != null) LegendDot(Color(0xFF2E7D32), "You / boarding")
            if (highlight.destinationKey != null) LegendDot(Color(0xFFC62828), "Destination")
        }
    }
}

@Composable
private fun LegendDot(color: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(12.dp).clip(CircleShape).background(color))
        Spacer(Modifier.width(8.dp))
        Text(label, fontSize = 12.sp)
    }
}
