package com.local.drivetelemetry

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale
import kotlin.math.roundToInt

// ---------------------------------------------------------------------------------------------
// Theme: pure AMOLED black, high-contrast cyan / amber / white (no glare at night)
// ---------------------------------------------------------------------------------------------

internal val AMOLED_BLACK = Color(0xFF000000)
internal val PANEL_COLOR = Color(0xFF0B0B0D)
internal val TRACK_COLOR = Color(0xFF17171B)
internal val CYAN = Color(0xFF00E5FF)
internal val AMBER = Color(0xFFFFC400)
internal val ALERT_RED = Color(0xFFFF1744)
internal val SAFE_GREEN = Color(0xFF00E676)
internal val MUTED_TEXT = Color(0xFF8C9199)
internal val WHITE = Color(0xFFFFFFFF)

/** Tabular (fixed-width) digits so numbers don't jiggle as they change. */
internal val TABULAR = TextStyle(fontFeatureSettings = "tnum")

@Composable
fun DriveTelemetryTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = CYAN,
            onPrimary = AMOLED_BLACK,
            secondary = AMBER,
            onSecondary = AMOLED_BLACK,
            background = AMOLED_BLACK,
            onBackground = WHITE,
            surface = AMOLED_BLACK,
            onSurface = WHITE,
            surfaceVariant = PANEL_COLOR,
            error = ALERT_RED,
        ),
        content = content,
    )
}

// ---------------------------------------------------------------------------------------------
// Dashboard: landscape = side by side (45% gauges / 55% zone chart),
//            portrait  = stacked (gauges on top, zone chart below)
// ---------------------------------------------------------------------------------------------

@Composable
fun DashboardScreen(
    snapshot: TelemetrySnapshot,
    locationProblem: LocationProblem,
    onFixLocationProblem: () -> Unit,
    speedLimitKmh: Int,
    isAutoMode: Boolean,
    onStart: () -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onStop: () -> Unit,
    onSpeedLimitAdjust: (Int) -> Unit,
    onAutoModeChange: (Boolean) -> Unit,
    onOpenHistory: () -> Unit,
    onSaveLocation: () -> Unit,
) {
    var isStopConfirmVisible by remember { mutableStateOf(false) }

    BoxWithConstraints(Modifier.fillMaxSize().background(AMOLED_BLACK)) {
        val isPortrait = maxHeight > maxWidth && maxWidth < WIDE_WIDTH
        val isNarrow = maxWidth < NARROW_WIDTH_THRESHOLD
        val gaugePanel: @Composable (Modifier) -> Unit = { panelModifier ->
            LeftPanel(
                snapshot = snapshot,
                locationProblem = locationProblem,
                onFixLocationProblem = onFixLocationProblem,
                speedLimitKmh = speedLimitKmh,
                isAutoMode = isAutoMode,
                onStart = onStart,
                onPause = onPause,
                onResume = onResume,
                onStop = { isStopConfirmVisible = true },
                onSpeedLimitAdjust = onSpeedLimitAdjust,
                onAutoModeChange = onAutoModeChange,
                onOpenHistory = onOpenHistory,
                onSaveLocation = onSaveLocation,
                modifier = panelModifier,
            )
        }

        if (isPortrait) {
            Column(Modifier.fillMaxSize().padding(if (isNarrow) 12.dp else 16.dp)) {
                gaugePanel(Modifier.weight(0.56f).fillMaxWidth())
                Spacer(Modifier.height(12.dp))
                SpeedZonePanel(snapshot, isNarrow, Modifier.weight(0.44f).fillMaxWidth())
            }
        } else {
            // A phone held sideways is only about 330 dp tall: give the gauges more width and the zone chart less.
            val isShort = maxHeight < COMPACT_HEIGHT_THRESHOLD
            Row(Modifier.fillMaxSize().padding(if (isShort) 10.dp else 16.dp)) {
                gaugePanel(Modifier.weight(if (isShort) 0.52f else 0.45f).fillMaxHeight())
                Spacer(Modifier.width(if (isShort) 10.dp else 16.dp))
                SpeedZonePanel(snapshot, isNarrow = isShort, Modifier.weight(if (isShort) 0.48f else 0.55f).fillMaxHeight())
            }
        }
        if (snapshot.isOverSpeedLimit) OverSpeedBorder()
    }

    if (isStopConfirmVisible) {
        AlertDialog(
            onDismissRequest = { isStopConfirmVisible = false },
            title = { Text("Stop and save this trip?") },
            text = { Text(String.format(Locale.US, "%.1f km in %s", snapshot.distanceKm, formatHMS(snapshot.elapsedSeconds))) },
            confirmButton = {
                TextButton(onClick = { isStopConfirmVisible = false; onStop() }) { Text("STOP & SAVE", color = ALERT_RED) }
            },
            dismissButton = { TextButton(onClick = { isStopConfirmVisible = false }) { Text("KEEP DRIVING") } },
            containerColor = PANEL_COLOR,
        )
    }
}

@Composable
private fun LeftPanel(
    snapshot: TelemetrySnapshot,
    locationProblem: LocationProblem,
    onFixLocationProblem: () -> Unit,
    speedLimitKmh: Int,
    isAutoMode: Boolean,
    onStart: () -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onStop: () -> Unit,
    onSpeedLimitAdjust: (Int) -> Unit,
    onAutoModeChange: (Boolean) -> Unit,
    onOpenHistory: () -> Unit,
    onSaveLocation: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // Phones in landscape are only ~400 dp tall: switch to a compact layout there, keep the big one on tablets.
    BoxWithConstraints(modifier) {
        val sizes = if (maxHeight < COMPACT_HEIGHT_THRESHOLD) COMPACT_SIZES else REGULAR_SIZES
        val panelWidth = maxWidth
        val tiles: List<Triple<String, String, Color>> = listOf(
            Triple("ALTITUDE", snapshot.altitudeMeters?.let { "${it.roundToInt()} m" } ?: "--", WHITE),
            Triple("MAX SPEED", "${snapshot.maxSpeedKmh.roundToInt()} km/h", AMBER),
            Triple("MOVING AVG", "${snapshot.movingAverageKmh.roundToInt()} km/h", CYAN),
            Triple("OVERALL AVG", "${snapshot.overallAverageKmh.roundToInt()} km/h", CYAN),
            Triple("MOVING TIME", formatHMS(snapshot.movingSeconds), WHITE),
            Triple("IDLE TIME", formatHMS(snapshot.idleSeconds), AMBER),
            Triple("DISTANCE", String.format(Locale.US, "%.2f km", snapshot.distanceKm), WHITE),
            Triple("ELAPSED", formatHMS(snapshot.elapsedSeconds), WHITE),
        )

        Column(Modifier.fillMaxSize()) {
            StatusRow(snapshot, onOpenHistory)
            LocationProblemBanner(locationProblem, onFixLocationProblem)

            // Huge speedometer takes all spare height. Unit sits beside the number (baseline-aligned)
            // so the digits can use the full height.
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                // Never taller than the space left, so the number is not cut off however crowded the screen is.
                val fontScale = LocalDensity.current.fontScale
                val fitted = (maxHeight.value * 0.8f / fontScale).sp
                val speedFont = if (fitted < sizes.speedFont) fitted else sizes.speedFont
                Row {
                    Text(
                        text = snapshot.liveSpeedKmh.roundToInt().toString(),
                        color = if (snapshot.isOverSpeedLimit) ALERT_RED else WHITE,
                        fontSize = speedFont,
                        fontWeight = FontWeight.Bold,
                        style = TABULAR,
                        modifier = Modifier.alignByBaseline(),
                    )
                    Spacer(Modifier.width(12.dp))
                    Text(
                        "km/h",
                        color = CYAN,
                        fontSize = sizes.unitFont,
                        fontWeight = FontWeight.Medium,
                        letterSpacing = 2.sp,
                        modifier = Modifier.alignByBaseline(),
                    )
                }
            }

            // Stat grid: 2 per row on tablets, 4 per row on phones.
            tiles.chunked(sizes.tilesPerRow).forEach { rowTiles ->
                StatRow {
                    rowTiles.forEach { (label, value, color) -> StatTile(label, value, color, sizes) }
                }
            }

            Spacer(Modifier.height(sizes.gap))
            TripControls(snapshot, onStart, onPause, onResume, onStop, onSaveLocation, sizes)
            Spacer(Modifier.height(sizes.gap))
            SettingsRow(speedLimitKmh, isAutoMode, onSpeedLimitAdjust, onAutoModeChange, sizes, isSingleRow = panelWidth >= SINGLE_ROW_MIN_WIDTH && sizes.tilesPerRow >= 4)
        }
    }
}

/** Size set for the left panel; [COMPACT_SIZES] is used on short (phone) screens. */
private data class PanelSizes(
    val speedFont: TextUnit,
    val unitFont: TextUnit,
    val tilesPerRow: Int,
    val tileLabelFont: TextUnit,
    val tileValueFont: TextUnit,
    val tileVerticalPadding: Dp,
    val buttonHeight: Dp,
    val buttonFont: TextUnit,
    val stepperSize: Dp,
    val gap: Dp,
)

private val COMPACT_HEIGHT_THRESHOLD = 560.dp

/** Wide enough for the auto switch and all four limit buttons in one row. */
private val SINGLE_ROW_MIN_WIDTH = 340.dp

private val REGULAR_SIZES = PanelSizes(
    speedFont = 150.sp, unitFont = 26.sp, tilesPerRow = 2,
    tileLabelFont = 11.sp, tileValueFont = 22.sp, tileVerticalPadding = 6.dp,
    buttonHeight = 68.dp, buttonFont = 22.sp, stepperSize = 48.dp, gap = 10.dp,
)

private val COMPACT_SIZES = PanelSizes(
    speedFont = 92.sp, unitFont = 20.sp, tilesPerRow = 4,
    tileLabelFont = 9.sp, tileValueFont = 15.sp, tileVerticalPadding = 4.dp,
    buttonHeight = 48.dp, buttonFont = 17.sp, stepperSize = 38.dp, gap = 6.dp,
)

/** Why the phone gives no position at all, so the dashboard can say it instead of just showing 0 km/h. */
enum class LocationProblem { NONE, PERMISSION, SERVICES_OFF }

@Composable
private fun LocationProblemBanner(problem: LocationProblem, onFix: () -> Unit) {
    if (problem == LocationProblem.NONE) return
    val message = when (problem) {
        LocationProblem.PERMISSION -> "Precise location is not allowed, so there is no speed."
        LocationProblem.SERVICES_OFF -> "Location is switched off on this phone, so there is no speed."
        LocationProblem.NONE -> ""
    }
    val action = if (problem == LocationProblem.PERMISSION) "ALLOW" else "TURN ON"
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0xFF3A2400))
            .padding(start = 12.dp, top = 2.dp, bottom = 2.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(message, color = AMBER, fontSize = 14.sp, modifier = Modifier.weight(1f))
        TextButton(onClick = onFix) { Text(action, color = CYAN, fontWeight = FontWeight.Bold) }
    }
}

@Composable
private fun StatusRow(snapshot: TelemetrySnapshot, onOpenHistory: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        val accuracy = snapshot.accuracyMeters
        val (gpsColor, gpsText) = when {
            !snapshot.hasGPSFix -> ALERT_RED to "NO GPS SIGNAL"
            accuracy == null -> AMBER to "GPS"
            accuracy <= 10f -> SAFE_GREEN to "GPS ±${accuracy.roundToInt()} m"
            else -> AMBER to "GPS ±${accuracy.roundToInt()} m"
        }
        Box(Modifier.size(10.dp).clip(CircleShape).background(gpsColor))
        Spacer(Modifier.width(8.dp))
        Text(gpsText, color = gpsColor, fontSize = 14.sp, style = TABULAR)
        Spacer(Modifier.width(16.dp))
        val (stateColor, stateText) = when (snapshot.tripState) {
            TripState.RUNNING -> SAFE_GREEN to "● RECORDING"
            TripState.PAUSED -> AMBER to if (snapshot.isAutoPaused) "❚❚ AUTO-PAUSED" else "❚❚ PAUSED"
            TripState.IDLE -> MUTED_TEXT to "READY"
        }
        Text(stateText, color = stateColor, fontSize = 14.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
        Spacer(Modifier.weight(1f))
        TextButton(onClick = onOpenHistory) { Text("TRIPS ›", color = CYAN, fontSize = 14.sp) }
    }
}

@Composable
private fun StatRow(content: @Composable RowScope.() -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), content = content)
}

@Composable
private fun RowScope.StatTile(label: String, value: String, valueColor: Color, sizes: PanelSizes) {
    Column(
        Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).background(PANEL_COLOR)
            .padding(horizontal = 10.dp, vertical = sizes.tileVerticalPadding),
    ) {
        Text(label, color = MUTED_TEXT, fontSize = sizes.tileLabelFont, letterSpacing = 1.sp, maxLines = 1)
        Text(value, color = valueColor, fontSize = sizes.tileValueFont, fontWeight = FontWeight.SemiBold, style = TABULAR, maxLines = 1)
    }
}

@Composable
private fun TripControls(
    snapshot: TelemetrySnapshot,
    onStart: () -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onStop: () -> Unit,
    onSaveLocation: () -> Unit,
    sizes: PanelSizes,
) {
    // The trip buttons and Save Location share one row, so the big speed number keeps its height on a phone.
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        when (snapshot.tripState) {
            TripState.IDLE -> BigButton("START TRIP", CYAN, sizes, onStart, weight = 1.1f)
            TripState.RUNNING -> {
                BigButton("PAUSE", AMBER, sizes, onPause)
                BigButton("STOP", ALERT_RED, sizes, onStop)
            }
            TripState.PAUSED -> {
                BigButton("RESUME", CYAN, sizes, onResume)
                BigButton("STOP", ALERT_RED, sizes, onStop)
            }
        }
        SaveLocationButton(onSaveLocation, sizes, weight = if (snapshot.tripState == TripState.IDLE) 1.2f else 1.3f)
    }
}

@Composable
private fun RowScope.BigButton(label: String, color: Color, sizes: PanelSizes, onClick: () -> Unit, weight: Float = 1f) {
    Button(
        onClick = onClick,
        modifier = Modifier.weight(weight).height(sizes.buttonHeight),
        shape = RoundedCornerShape(16.dp),
        colors = ButtonDefaults.buttonColors(containerColor = color, contentColor = AMOLED_BLACK),
    ) {
        Text(label, fontSize = sizes.buttonFont, fontWeight = FontWeight.Black, letterSpacing = 1.sp)
    }
}

@Composable
private fun SettingsRow(
    speedLimitKmh: Int,
    isAutoMode: Boolean,
    onSpeedLimitAdjust: (Int) -> Unit,
    onAutoModeChange: (Boolean) -> Unit,
    sizes: PanelSizes,
    isSingleRow: Boolean,
) {
    val autoSwitch: @Composable () -> Unit = {
        Switch(
            checked = isAutoMode,
            onCheckedChange = onAutoModeChange,
            colors = SwitchDefaults.colors(checkedTrackColor = CYAN, checkedThumbColor = AMOLED_BLACK),
        )
    }
    if (isSingleRow) {
        // Short screens: "Auto" and the limit buttons side by side to save a whole row of height.
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            autoSwitch()
            Spacer(Modifier.width(6.dp))
            Text("Auto", color = WHITE, fontSize = 14.sp)
            SpeedLimitStepper(speedLimitKmh, onSpeedLimitAdjust, buttonHeight = sizes.stepperSize, modifier = Modifier.weight(1f), showLabel = false)
        }
    } else {
        Column(Modifier.fillMaxWidth()) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                autoSwitch()
                Spacer(Modifier.width(8.dp))
                Text("Auto start / pause", color = WHITE, fontSize = 14.sp)
            }
            Spacer(Modifier.height(4.dp))
            SpeedLimitStepper(speedLimitKmh, onSpeedLimitAdjust, buttonHeight = sizes.stepperSize)
        }
    }
}

/** A prominent amber one-tap button: keeps the newest GPS position, without a dialog or a keyboard. */
@Composable
private fun RowScope.SaveLocationButton(onClick: () -> Unit, sizes: PanelSizes, weight: Float) {
    val isCompact = sizes.tilesPerRow >= COMPACT_SIZES.tilesPerRow
    Button(
        onClick = onClick,
        modifier = Modifier.weight(weight).height(sizes.buttonHeight),
        shape = RoundedCornerShape(16.dp),
        contentPadding = PaddingValues(horizontal = 6.dp),
        colors = ButtonDefaults.buttonColors(containerColor = AMBER, contentColor = AMOLED_BLACK),
    ) {
        Text(
            text = if (isCompact) "📍 SAVE\nLOCATION" else "📍  SAVE LOCATION",
            fontSize = if (isCompact) 13.sp else sizes.buttonFont,
            lineHeight = if (isCompact) 15.sp else sizes.buttonFont,
            fontWeight = FontWeight.Black,
            textAlign = TextAlign.Center,
            letterSpacing = 0.5.sp,
        )
    }
}

/** Subtle pulsing red frame while over the speed limit. */
@Composable
private fun BoxScope.OverSpeedBorder() {
    val pulse = rememberInfiniteTransition(label = "overSpeed")
    val alpha by pulse.animateFloat(
        initialValue = 0.25f,
        targetValue = 0.9f,
        animationSpec = infiniteRepeatable(tween(durationMillis = 500), RepeatMode.Reverse),
        label = "overSpeedAlpha",
    )
    Box(Modifier.matchParentSize().border(6.dp, ALERT_RED.copy(alpha = alpha)))
}

// ---------------------------------------------------------------------------------------------
// Right panel: time in each speed zone
// ---------------------------------------------------------------------------------------------

@Composable
private fun SpeedZonePanel(snapshot: TelemetrySnapshot, isNarrow: Boolean, modifier: Modifier = Modifier) {
    val columns = if (isNarrow) NARROW_ZONE_COLUMNS else REGULAR_ZONE_COLUMNS
    Column(modifier.clip(RoundedCornerShape(20.dp)).background(PANEL_COLOR).padding(if (isNarrow) 12.dp else 16.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (isNarrow) "SPEED ZONES (km/h)" else "TIME IN SPEED ZONE (km/h)",
                color = CYAN,
                fontSize = columns.headerFont,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.5.sp,
                modifier = Modifier.weight(1f),
                maxLines = 1,
            )
            Text("HH:MM:SS", color = MUTED_TEXT, fontSize = columns.captionFont, textAlign = TextAlign.End, modifier = Modifier.width(columns.timeWidth))
            Text("%", color = MUTED_TEXT, fontSize = columns.captionFont, textAlign = TextAlign.End, modifier = Modifier.width(columns.percentWidth))
        }
        Spacer(Modifier.height(if (isNarrow) 4.dp else 8.dp))

        // Bars are scaled to the largest zone so small zones stay visible; the % column is the exact share.
        val largestSeconds = snapshot.bucketSeconds.maxOrNull()?.takeIf { it > 0 } ?: 1.0
        for (index in 0 until SPEED_BUCKET_COUNT) {
            SpeedZoneRow(
                label = SPEED_BUCKET_LABELS[index],
                seconds = snapshot.bucketSeconds[index],
                percent = snapshot.bucketPercent(index),
                barFraction = (snapshot.bucketSeconds[index] / largestSeconds).toFloat(),
                color = zoneColor(index),
                isCurrent = snapshot.tripState == TripState.RUNNING && snapshot.currentBucket == index,
                columns = columns,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

/** Column widths/fonts for the zone chart; the narrow set fits a phone held upright. */
private data class ZoneColumns(
    val labelWidth: Dp,
    val labelFont: TextUnit,
    val timeWidth: Dp,
    val percentWidth: Dp,
    val valueFont: TextUnit,
    val headerFont: TextUnit,
    val captionFont: TextUnit,
)

private val NARROW_WIDTH_THRESHOLD = 600.dp

/** From this width (a tablet) screens use two panes. Phones keep a single column. */
internal val WIDE_WIDTH = 840.dp

private val REGULAR_ZONE_COLUMNS = ZoneColumns(
    labelWidth = 92.dp, labelFont = 16.sp, timeWidth = 108.dp, percentWidth = 64.dp,
    valueFont = 17.sp, headerFont = 15.sp, captionFont = 13.sp,
)

private val NARROW_ZONE_COLUMNS = ZoneColumns(
    labelWidth = 70.dp, labelFont = 13.sp, timeWidth = 84.dp, percentWidth = 50.dp,
    valueFont = 14.sp, headerFont = 13.sp, captionFont = 11.sp,
)

@Composable
private fun SpeedZoneRow(
    label: String,
    seconds: Double,
    percent: Double,
    barFraction: Float,
    color: Color,
    isCurrent: Boolean,
    columns: ZoneColumns,
    modifier: Modifier = Modifier,
) {
    val animatedFraction by animateFloatAsState(barFraction.coerceIn(0f, 1f), tween(400), label = "zoneBar")
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = label,
            color = if (isCurrent) color else WHITE,
            fontSize = columns.labelFont,
            fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Normal,
            style = TABULAR,
            maxLines = 1,
            modifier = Modifier.width(columns.labelWidth),
        )
        Box(
            Modifier
                .weight(1f)
                .fillMaxHeight(0.62f)
                .clip(RoundedCornerShape(8.dp))
                .background(TRACK_COLOR)
                .then(if (isCurrent) Modifier.border(1.5.dp, color, RoundedCornerShape(8.dp)) else Modifier),
        ) {
            Box(
                Modifier
                    .fillMaxHeight()
                    .fillMaxWidth(animatedFraction)
                    .clip(RoundedCornerShape(8.dp))
                    .background(Brush.horizontalGradient(listOf(color.copy(alpha = 0.55f), color))),
            )
        }
        MonoText(formatHMS(seconds), WHITE, columns.valueFont, Modifier.width(columns.timeWidth))
        MonoText(String.format(Locale.US, "%.1f", percent), color, columns.valueFont, Modifier.width(columns.percentWidth))
    }
}

@Composable
private fun MonoText(text: String, color: Color, size: TextUnit, modifier: Modifier = Modifier) {
    Text(text, color = color, fontSize = size, fontFamily = FontFamily.Monospace, textAlign = TextAlign.End, modifier = modifier)
}

/** Cool cyan for low speeds → amber → red for 100+. */
internal fun zoneColor(index: Int): Color = when {
    index == 0 -> MUTED_TEXT
    index <= 5 -> CYAN
    index <= 9 -> AMBER
    else -> ALERT_RED
}

// ---------------------------------------------------------------------------------------------
// Trip history
// ---------------------------------------------------------------------------------------------

@Composable
internal fun HistoryStat(label: String, value: String, color: Color) {
    Column {
        Text(label, color = MUTED_TEXT, fontSize = 10.sp, letterSpacing = 1.sp)
        Text(value, color = color, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, style = TABULAR)
    }
}

// ---------------------------------------------------------------------------------------------
// Preview (10.5" tablet in landscape)
// ---------------------------------------------------------------------------------------------

@Preview(widthDp = 1100, heightDp = 680, showBackground = true, backgroundColor = 0xFF000000)
@Composable
private fun DashboardPreview() {
    DriveTelemetryTheme {
        DashboardScreen(
            snapshot = TelemetrySnapshot(
                tripState = TripState.RUNNING,
                liveSpeedKmh = 96.0,
                altitudeMeters = 912.0,
                accuracyMeters = 4f,
                hasGPSFix = true,
                distanceMeters = 182_400.0,
                elapsedSeconds = 9_000.0,
                movingSeconds = 8_100.0,
                idleSeconds = 900.0,
                maxSpeedKmh = 118.0,
                bucketSeconds = listOf(900.0, 120.0, 180.0, 300.0, 420.0, 600.0, 900.0, 1500.0, 2100.0, 1500.0, 480.0),
                currentBucket = 9,
                speedLimitKmh = 100.0,
            ),
            locationProblem = LocationProblem.NONE,
            onFixLocationProblem = {},
            speedLimitKmh = 100,
            isAutoMode = true,
            onStart = {}, onPause = {}, onResume = {}, onStop = {},
            onSpeedLimitAdjust = {}, onAutoModeChange = {}, onOpenHistory = {}, onSaveLocation = {},
        )
    }
}
