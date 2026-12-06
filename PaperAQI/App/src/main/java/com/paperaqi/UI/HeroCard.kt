package com.paperaqi.UI

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.foundation.BorderStroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.paperaqi.Domain.AQICategory
import com.paperaqi.Domain.HeroData
import com.paperaqi.Domain.LocationIssue
import com.paperaqi.Domain.Pollutant
import com.paperaqi.Domain.WeatherText
import com.paperaqi.UI.Theme.LABEL_STYLE
import com.paperaqi.UI.Theme.NUMERIC_STYLE
import com.paperaqi.UI.Theme.PaperColors
import com.paperaqi.UI.Theme.categoryColor
import java.util.Locale
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

private val CARD_SHAPE = RoundedCornerShape(8.dp)
private val GAUGE_BANDS = listOf(
    50 to AQICategory.GOOD,
    100 to AQICategory.SATISFACTORY,
    200 to AQICategory.MODERATE,
    300 to AQICategory.POOR,
    400 to AQICategory.VERY_POOR,
    500 to AQICategory.SEVERE
)

@Composable
fun HeroCard(
    hero: HeroData?,
    isCached: Boolean,
    isLoading: Boolean,
    heroError: String?,
    locationIssue: LocationIssue?,
    nowMillis: Long,
    onRefresh: () -> Unit,
    onRequestPermission: () -> Unit,
    onOpenAppSettings: () -> Unit,
    onOpenLocationSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .border(1.5.dp, PaperColors.INK_BORDER, CARD_SHAPE)
            .background(PaperColors.PAPER, CARD_SHAPE)
            .padding(16.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("◉ CURRENT LOCATION", style = LABEL_STYLE)
                Spacer(Modifier.height(2.dp))
                Text(
                    text = hero?.placeName ?: if (isLoading) "Locating you…" else "Your location",
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    color = PaperColors.INK_TEXT,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            GlyphButton(
                glyph = "↻",
                description = "Refresh current location",
                onClick = onRefresh,
                size = 40.dp,
                isBusy = isLoading
            )
        }

        if (locationIssue != null) {
            Spacer(Modifier.height(12.dp))
            LocationPrompt(locationIssue, onRequestPermission, onOpenAppSettings, onOpenLocationSettings, onRefresh)
        }

        if (hero == null) {
            Spacer(Modifier.height(12.dp))
            when {
                heroError != null -> {
                    Text(
                        "Couldn't load air quality: $heroError.",
                        fontSize = 14.sp,
                        color = PaperColors.INK_TEXT
                    )
                    Spacer(Modifier.height(8.dp))
                    InkButton("Try again", onRefresh)
                }
                locationIssue == null -> Text(
                    "Fetching GPS position and live air quality…",
                    fontSize = 14.sp,
                    color = PaperColors.INK_MUTED
                )
            }
        } else {
            HeroDetails(hero = hero, isCached = isCached, nowMillis = nowMillis)
        }
    }
}

@Composable
private fun HeroDetails(hero: HeroData, isCached: Boolean, nowMillis: Long) {
    val snapshot = hero.snapshot
    Column(Modifier.fillMaxWidth()) {
        Spacer(Modifier.height(8.dp))
        AQIGauge(aqi = snapshot.aqi, modifier = Modifier.fillMaxWidth().height(120.dp))
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = snapshot.aqi.toString(),
                style = NUMERIC_STYLE,
                fontSize = 64.sp,
                fontWeight = FontWeight.Black,
                lineHeight = 66.sp
            )
            Text("CPCB AQI", style = LABEL_STYLE)
            Spacer(Modifier.height(6.dp))
            StatusBadge(snapshot.category)
            Spacer(Modifier.height(6.dp))
            Text(
                text = "Dominant pollutant: ${snapshot.dominantPollutant.label}",
                fontSize = 13.sp,
                color = PaperColors.INK_TEXT
            )
        }

        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("24H RANGE", style = LABEL_STYLE)
                val range = if (snapshot.minAQI24h != null && snapshot.maxAQI24h != null) {
                    "Min ${snapshot.minAQI24h} · Max ${snapshot.maxAQI24h}"
                } else {
                    "—"
                }
                Text(range, style = NUMERIC_STYLE, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            }
            Column(horizontalAlignment = Alignment.End) {
                if (isCached) {
                    Text(
                        "CACHED",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.sp,
                        color = PaperColors.AQI_POOR,
                        modifier = Modifier
                            .border(1.dp, PaperColors.AQI_POOR, RoundedCornerShape(3.dp))
                            .padding(horizontal = 4.dp, vertical = 1.dp)
                    )
                }
                Text(
                    "Updated ${WeatherText.formatAgo(snapshot.fetchedAtMillis, nowMillis)}",
                    fontSize = 12.sp,
                    color = PaperColors.INK_MUTED
                )
            }
        }

        Spacer(Modifier.height(12.dp))
        PollutantGrid(hero)

        Spacer(Modifier.height(14.dp))
        HorizontalDivider(color = PaperColors.RULE, thickness = 1.dp)
        Spacer(Modifier.height(10.dp))

        val feel = WeatherText.temperatureFeel(snapshot.temperatureNow)
        InfoRow(
            label = "TEMP",
            primary = "${WeatherText.formatTemp(snapshot.temperatureNow)} now" +
                (if (feel.isNotEmpty()) " · $feel" else "") +
                " · ${snapshot.weatherDescription}",
            secondary = "Today: low ${WeatherText.formatTemp(snapshot.temperatureMin)}, " +
                "high ${WeatherText.formatTemp(snapshot.temperatureMax)}"
        )
        InfoRow(label = "RAIN", primary = snapshot.rainSummary)
        InfoRow(label = "WIND", primary = WeatherText.windText(snapshot.windSpeedKmh, snapshot.windDirectionDeg))
        InfoRow(label = "VISIBILITY", primary = WeatherText.visibilityText(snapshot.visibilityKm))
        InfoRow(label = "UV INDEX", primary = WeatherText.uvText(snapshot.uvIndex))

        Spacer(Modifier.height(10.dp))
        Row(
            Modifier
                .fillMaxWidth()
                .background(PaperColors.PAPER_DEEP, RoundedCornerShape(4.dp))
                .border(1.dp, PaperColors.INK_BORDER, RoundedCornerShape(4.dp))
                .padding(horizontal = 10.dp, vertical = 8.dp)
        ) {
            Text("→ ", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = categoryColor(snapshot.category))
            Text(WeatherText.outdoorTip(snapshot), fontSize = 13.sp, color = PaperColors.INK_TEXT)
        }
    }
}

/** Semicircular speedometer gauge across CPCB bands with an animated ink needle. */
@Composable
private fun AQIGauge(aqi: Int, modifier: Modifier = Modifier) {
    val animatedAQI by animateFloatAsState(
        targetValue = aqi.coerceIn(0, 500).toFloat(),
        animationSpec = tween(durationMillis = 650),
        label = "gaugeNeedle"
    )
    Canvas(modifier) {
        val strokeWidth = 14.dp.toPx()
        val hubRadius = 7.dp.toPx()
        val topInset = strokeWidth / 2f + 4.dp.toPx()
        val diameter = min(size.width - strokeWidth - 8.dp.toPx(), (size.height - topInset - hubRadius) * 2f)
        val radius = diameter / 2f
        val center = Offset(size.width / 2f, topInset + radius)
        val arcTopLeft = Offset(center.x - radius, center.y - radius)
        val arcSize = Size(diameter, diameter)
        val gapDegrees = 1.2f

        var previousUpper = 0
        var startAngle = 180f
        for ((upper, category) in GAUGE_BANDS) {
            val sweep = (upper - previousUpper) / 500f * 180f
            drawArc(
                color = categoryColor(category),
                startAngle = startAngle + gapDegrees / 2f,
                sweepAngle = sweep - gapDegrees,
                useCenter = false,
                topLeft = arcTopLeft,
                size = arcSize,
                style = Stroke(width = strokeWidth, cap = StrokeCap.Butt)
            )
            startAngle += sweep
            previousUpper = upper
        }

        val outerRadius = radius + strokeWidth / 2f + 2.dp.toPx()
        drawArc(
            color = PaperColors.INK_BORDER,
            startAngle = 180f,
            sweepAngle = 180f,
            useCenter = false,
            topLeft = Offset(center.x - outerRadius, center.y - outerRadius),
            size = Size(outerRadius * 2f, outerRadius * 2f),
            style = Stroke(width = 1.2.dp.toPx())
        )

        val needleAngle = Math.toRadians((180.0 + animatedAQI / 500.0 * 180.0))
        val needleLength = radius - strokeWidth / 2f - 4.dp.toPx()
        val needleEnd = Offset(
            x = center.x + (cos(needleAngle) * needleLength).toFloat(),
            y = center.y + (sin(needleAngle) * needleLength).toFloat()
        )
        drawLine(PaperColors.INK_BORDER, center, needleEnd, strokeWidth = 3.dp.toPx(), cap = StrokeCap.Round)
        drawCircle(PaperColors.INK_BORDER, radius = hubRadius, center = center)
        drawCircle(PaperColors.PAPER, radius = hubRadius * 0.4f, center = center)
    }
}

@Composable
private fun PollutantGrid(hero: HeroData) {
    val snapshot = hero.snapshot
    val rows = listOf(
        listOf(Pollutant.PM25, Pollutant.PM10, Pollutant.NO2),
        listOf(Pollutant.O3, Pollutant.SO2, Pollutant.CO)
    )
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        rows.forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                row.forEach { pollutant ->
                    val isDominant = pollutant == snapshot.dominantPollutant
                    val shape = RoundedCornerShape(4.dp)
                    val accent = categoryColor(snapshot.category)
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .background(if (isDominant) accent.copy(alpha = 0.12f) else PaperColors.PAPER, shape)
                            .border(
                                width = if (isDominant) 1.5.dp else 1.dp,
                                color = if (isDominant) PaperColors.INK_BORDER else PaperColors.RULE,
                                shape = shape
                            )
                            .padding(horizontal = 8.dp, vertical = 6.dp)
                    ) {
                        Text(pollutant.label, style = LABEL_STYLE, fontSize = 10.sp)
                        Text(
                            text = formatConcentration(pollutant, snapshot.pollutants.valueOf(pollutant)),
                            style = NUMERIC_STYLE,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1
                        )
                        Text(pollutant.unit, fontSize = 10.sp, color = PaperColors.INK_MUTED)
                    }
                }
            }
        }
    }
}

@Composable
private fun InfoRow(label: String, primary: String, secondary: String? = null) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Text(label, style = LABEL_STYLE, fontSize = 10.sp, modifier = Modifier.width(78.dp).padding(top = 2.dp))
        Column(Modifier.weight(1f)) {
            Text(primary, fontSize = 14.sp, color = PaperColors.INK_TEXT)
            if (secondary != null) {
                Text(secondary, fontSize = 12.sp, color = PaperColors.INK_MUTED)
            }
        }
    }
}

@Composable
private fun LocationPrompt(
    issue: LocationIssue,
    onRequestPermission: () -> Unit,
    onOpenAppSettings: () -> Unit,
    onOpenLocationSettings: () -> Unit,
    onRetry: () -> Unit
) {
    val shape = RoundedCornerShape(4.dp)
    Column(
        Modifier
            .fillMaxWidth()
            .background(PaperColors.AQI_MODERATE.copy(alpha = 0.12f), shape)
            .border(1.dp, PaperColors.INK_BORDER, shape)
            .padding(12.dp)
    ) {
        val (title, body) = when (issue) {
            LocationIssue.PERMISSION_DENIED ->
                "Location permission needed" to
                    "Allow location access so the hero card can show air quality where you are. Pinned cities work without it."
            LocationIssue.LOCATION_OFF ->
                "Location is turned off" to
                    "Turn on device location (GPS) to get air quality for your current area."
            LocationIssue.UNAVAILABLE ->
                "Couldn't get your position" to
                    "No GPS fix yet. Step near a window or try again in a moment."
        }
        Text(title, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = PaperColors.INK_TEXT)
        Spacer(Modifier.height(4.dp))
        Text(body, fontSize = 13.sp, color = PaperColors.INK_TEXT)
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            when (issue) {
                LocationIssue.PERMISSION_DENIED -> {
                    InkButton("Allow location", onRequestPermission)
                    InkButton("App settings", onOpenAppSettings)
                }
                LocationIssue.LOCATION_OFF -> {
                    InkButton("Turn on location", onOpenLocationSettings)
                    InkButton("Retry", onRetry)
                }
                LocationIssue.UNAVAILABLE -> InkButton("Try again", onRetry)
            }
        }
    }
}

@Composable
private fun InkButton(text: String, onClick: () -> Unit) {
    OutlinedButton(
        onClick = onClick,
        shape = RoundedCornerShape(4.dp),
        border = BorderStroke(1.dp, PaperColors.INK_BORDER),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = PaperColors.INK_TEXT),
        contentPadding = ButtonDefaults.ContentPadding
    ) {
        Text(text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
    }
}

fun formatConcentration(pollutant: Pollutant, value: Double?): String {
    if (value == null) return "—"
    return when {
        pollutant == Pollutant.CO -> String.format(Locale.US, "%.2f", value)
        value >= 100 -> String.format(Locale.US, "%.0f", value)
        else -> String.format(Locale.US, "%.1f", value)
    }
}
