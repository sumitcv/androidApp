package com.local.nammametropulse.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.local.nammametropulse.domain.CatchAssessment
import com.local.nammametropulse.domain.CatchStatus
import com.local.nammametropulse.domain.CatchabilityCalculator
import com.local.nammametropulse.domain.Direction
import com.local.nammametropulse.domain.MetroLine
import com.local.nammametropulse.domain.ServicePhase
import com.local.nammametropulse.domain.TrainArrival
import com.local.nammametropulse.domain.TravelMode
import com.local.nammametropulse.domain.TripPlan
import com.local.nammametropulse.domain.destination
import com.local.nammametropulse.util.formatClock
import com.local.nammametropulse.util.formatDistance
import com.local.nammametropulse.util.formatMinutes
import com.local.nammametropulse.util.formatOffset
import com.local.nammametropulse.util.formatRelative
import java.time.ZonedDateTime
import kotlin.math.roundToInt

@Composable
fun HomeScreen(
    state: MainUiState,
    permissions: PermissionSnapshot,
    onSelectStation: (code: String, line: MetroLine?) -> Unit,
    onUseGps: () -> Unit,
    onSelectLine: (MetroLine) -> Unit,
    onSelectDirection: (Direction) -> Unit,
    onHolidayChange: (Boolean) -> Unit,
    onStartCountdown: () -> Unit,
    onTravelMode: (TravelMode) -> Unit,
    onGateBuffer: (Int) -> Unit,
    onLaunchSavedRoute: (Long) -> Unit,
    onDeleteSavedRoute: (Long) -> Unit,
    onSaveRoute: (destinationCode: String) -> Unit,
    onDismissNotice: () -> Unit,
    onRequestPermissions: () -> Unit,
    onOpenAppSettings: () -> Unit,
    onOpenLocationSettings: () -> Unit,
) {
    var isPickerOpen by remember { mutableStateOf(false) }
    var isRoutePickerOpen by remember { mutableStateOf(false) }
    val haptics = LocalHapticFeedback.current
    val plan = state.plan

    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding(),
    ) {
        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item { Header(state) }
            state.notice?.let { text -> item { NoticeCard(text, onDismissNotice) } }
            if (permissions.needsAttention) {
                item { PermissionBanners(permissions, onRequestPermissions, onOpenAppSettings, onOpenLocationSettings) }
            }
            item { StationCard(state, permissions, onChange = { isPickerOpen = true }, onUseGps = onUseGps) }
            val station = state.station
            val line = state.line
            if (station != null && line != null) {
                if (station.isInterchange) {
                    item { LineSelector(station.lines, line, onSelectLine) }
                }
                item { DirectionSelector(line, state.direction, state.availableDirections, onSelectDirection) }
            }
            item {
                SavedRoutesCard(
                    routes = state.savedRoutes,
                    canAdd = station != null,
                    originName = station?.name,
                    onLaunch = onLaunchSavedRoute,
                    onDelete = onDeleteSavedRoute,
                    onAdd = { isRoutePickerOpen = true },
                )
            }
            item {
                TravelCard(
                    travelMode = state.settings.travelMode,
                    gateBufferSeconds = state.settings.gateBufferSeconds,
                    liveSpeedMetersPerSecond = state.liveSpeedMetersPerSecond,
                    onTravelMode = onTravelMode,
                    onGateBuffer = onGateBuffer,
                )
            }
            if (plan != null) item { TrainsCard(plan) }
            item { HolidayRow(state.holiday, onHolidayChange) }
            item { Footer() }
        }
        StartBar(plan) {
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
            onStartCountdown()
        }
    }

    if (isRoutePickerOpen) {
        StationPickerDialog(
            network = state.network,
            title = "Save route to…",
            onSelect = { destination, _ ->
                isRoutePickerOpen = false
                onSaveRoute(destination.code)
            },
            onDismiss = { isRoutePickerOpen = false },
        )
    }

    if (isPickerOpen) {
        StationPickerDialog(
            network = state.network,
            onSelect = { station, line ->
                isPickerOpen = false
                onSelectStation(station.code, line)
            },
            onDismiss = { isPickerOpen = false },
        )
    }
}

// ---- header and station ------------------------------------------------------------------------

@Composable
private fun Header(state: MainUiState) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("Namma Metro Pulse", fontSize = 26.sp, fontWeight = FontWeight.Black, color = MaterialTheme.colorScheme.primary)
            Text("Catch your train without the rush", fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        val gpsText = when {
            !state.hasLocationFix -> "No GPS fix"
            (state.locationAccuracyMeters ?: Float.MAX_VALUE) < 1_000f -> "GPS ±${state.locationAccuracyMeters?.roundToInt()} m"
            else -> "GPS weak"
        }
        Tag(
            text = gpsText,
            background = if (state.hasLocationFix) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.surfaceVariant,
            content = if (state.hasLocationFix) MaterialTheme.colorScheme.onSecondary else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun StationCard(state: MainUiState, permissions: PermissionSnapshot, onChange: () -> Unit, onUseGps: () -> Unit) {
    val station = state.station
    AppCard {
        SectionLabel(if (state.isAutoMode) "NEAREST STATION" else "SELECTED STATION")
        Spacer(Modifier.height(6.dp))
        if (station == null) {
            Text(
                text = if (permissions.hasLocation && state.isAutoMode) "Finding your nearest station…" else "Pick your station to begin",
                fontSize = 24.sp,
                fontWeight = FontWeight.Bold,
            )
        } else {
            Text(station.name, fontSize = 32.sp, fontWeight = FontWeight.Black, lineHeight = 38.sp)
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                station.lines.forEach { LineBadge(it) }
                if (station.isInterchange) {
                    Text("Interchange", fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Spacer(Modifier.height(10.dp))
            val plan = state.plan
            val distance = state.distanceMeters
            Text(
                text = when {
                    plan != null && distance != null ->
                        "${formatDistance(distance)} away · about ${formatMinutes(plan.walkSeconds)} to the platform (includes ${plan.gateBufferSeconds}s at the gate)"
                    plan != null ->
                        "No GPS fix, so you are assumed to be at the station: ${plan.gateBufferSeconds}s for security and gate."
                    else -> ""
                },
                fontSize = 16.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedButton(onClick = onChange, shape = RoundedCornerShape(14.dp)) {
                Text(if (station == null) "Choose station" else "Change station", fontWeight = FontWeight.Bold)
            }
            if (!state.isAutoMode) {
                TextButton(onClick = onUseGps) { Text("📍 Use my location", fontWeight = FontWeight.Bold) }
            }
        }
    }
}

// ---- line and direction ------------------------------------------------------------------------

@Composable
private fun LineSelector(lines: List<MetroLine>, selected: MetroLine, onSelect: (MetroLine) -> Unit) {
    Column {
        SectionLabel("LINE (INTERCHANGE)")
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            lines.forEach { line ->
                FilterChip(
                    selected = line == selected,
                    onClick = { onSelect(line) },
                    label = { Text(line.displayName, fontSize = 17.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(vertical = 8.dp)) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = lineColor(line),
                        selectedLabelColor = Color.White,
                    ),
                )
            }
        }
    }
}

@Composable
private fun DirectionSelector(line: MetroLine, selected: Direction?, available: List<Direction>, onSelect: (Direction) -> Unit) {
    val color = lineColor(line)
    Column {
        SectionLabel("DIRECTION")
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            available.forEach { direction ->
                val shape = RoundedCornerShape(18.dp)
                val modifier = Modifier.weight(1f).heightIn(min = 68.dp)
                if (direction == selected) {
                    Button(
                        onClick = { onSelect(direction) },
                        modifier = modifier,
                        shape = shape,
                        colors = ButtonDefaults.buttonColors(containerColor = color, contentColor = Color.White),
                    ) { DirectionLabel(line.destination(direction)) }
                } else {
                    OutlinedButton(
                        onClick = { onSelect(direction) },
                        modifier = modifier,
                        shape = shape,
                        border = BorderStroke(2.dp, color),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = color),
                    ) { DirectionLabel(line.destination(direction)) }
                }
            }
        }
        if (available.size == 1) {
            Text(
                text = "This is a terminal: trains only run towards ${line.destination(available.first())}.",
                fontSize = 14.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 6.dp),
            )
        }
    }
}

@Composable
private fun DirectionLabel(destination: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text("Towards", fontSize = 12.sp)
        Text(destination, fontSize = 18.sp, fontWeight = FontWeight.Black, textAlign = TextAlign.Center, lineHeight = 22.sp)
    }
}

// ---- trains ------------------------------------------------------------------------------------

@Composable
private fun TrainsCard(plan: TripPlan) {
    val schedule = plan.schedule
    val assessment = plan.assessment
    AppCard {
        SectionLabel("NEXT TRAINS · TOWARDS ${plan.destination.uppercase()}")
        Spacer(Modifier.height(10.dp))
        if (plan.offsetSeconds != 0L) {
            Text(
                text = "Saved offset ${formatOffset(plan.offsetSeconds.toInt())} is applied to these times.",
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 10.dp),
            )
        }

        when (schedule.phase) {
            ServicePhase.BEFORE_FIRST_TRAIN -> InfoLine("Service has not started yet. The first train reaches ${plan.station.name} at ${schedule.firstTrainOfDay?.let(::formatClock)}.")
            ServicePhase.AFTER_LAST_TRAIN -> {
                val first = schedule.firstTrainOfDay
                val day = if (first != null && first.toLocalDate() == plan.computedAt.toLocalDate()) "this morning" else "tomorrow"
                InfoLine("The last train has gone. The first train $day reaches ${plan.station.name} at ${first?.let(::formatClock)}.")
            }
            ServicePhase.RUNNING -> Unit
        }

        // "Your train" / comfortable-brisk-next only make sense while service is running or about to open;
        // in the middle of the night the list is just the first trains of the morning.
        val showStatus = schedule.phase == ServicePhase.RUNNING || plan.canStartCountdown

        // Always show the immediate train and the following one; show further down only if the target is later.
        val shown = schedule.arrivals.take(if (showStatus) maxOf(2, assessment.missed.size + 1) else 2)
        shown.forEachIndexed { index, arrival ->
            if (index > 0) Spacer(Modifier.height(8.dp))
            TrainRow(arrival, plan.computedAt, assessment, showStatus)
        }
        if (shown.isEmpty()) InfoLine("No trains to show.")

        if (schedule.showLastTrainAlert && schedule.lastTrainOfDay != null) {
            Spacer(Modifier.height(12.dp))
            Surface(shape = RoundedCornerShape(16.dp), color = Color(0xFFFFE0B2)) {
                Text(
                    text = "⚠ Last train alert — the last train reaches ${plan.station.name} at ${formatClock(schedule.lastTrainOfDay)}.",
                    color = Color(0xFF4A2800),
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp,
                    modifier = Modifier.padding(14.dp),
                )
            }
        }

        if (showStatus && (assessment.target != null || assessment.status == CatchStatus.CANNOT_CATCH)) {
            Spacer(Modifier.height(12.dp))
            StatusBanner(assessment.status, large = false)
            Text(
                text = "Switches to the next train when one is closer than ${formatThreshold(plan)} (change in Settings).",
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 8.dp),
            )
        }
    }
}

@Composable
private fun InfoLine(text: String) {
    Text(text, fontSize = 16.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(bottom = 10.dp))
}

@Composable
private fun TrainRow(arrival: TrainArrival, now: ZonedDateTime, assessment: CatchAssessment, showStatus: Boolean) {
    val seconds = CatchabilityCalculator.secondsUntil(now, arrival.time)
    val isTarget = showStatus && arrival == assessment.target
    val isMissed = showStatus && arrival in assessment.missed
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(
                text = formatClock(arrival.time),
                fontSize = 28.sp,
                fontWeight = FontWeight.Black,
                style = TabularFigures,
                color = if (isMissed) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                textDecoration = if (isMissed) TextDecoration.LineThrough else TextDecoration.None,
            )
            Text(
                text = formatRelative(seconds) + if (arrival.isLastOfDay) " · LAST TRAIN" else "",
                fontSize = 15.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontWeight = if (arrival.isLastOfDay) FontWeight.Bold else FontWeight.Normal,
            )
            arrival.endsAt?.let {
                Text("Only up to $it", fontSize = 15.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, fontWeight = FontWeight.Bold)
            }
        }
        when {
            isTarget -> statusStyle(assessment.status).let {
                Tag(if (assessment.status == CatchStatus.TIGHT_CATCH) "Tight Catch" else "Your train", it.container, it.content)
            }
            isMissed -> Tag("Below switch threshold", MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

// ---- holiday, footer, start --------------------------------------------------------------------

@Composable
private fun HolidayRow(holiday: HolidayState, onChange: (Boolean) -> Unit) {
    AppCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Sunday / holiday timetable", fontSize = 17.sp, fontWeight = FontWeight.Bold)
                Text(
                    text = when {
                        holiday.isSunday -> "Sunday: applied automatically (first train 7:00 AM)."
                        holiday.isFixedHoliday -> "Public holiday: applied automatically."
                        else -> "Switch on if today is a public holiday (Diwali, Ugadi, Eid …) — the app cannot know movable dates offline."
                    },
                    fontSize = 14.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.width(12.dp))
            Switch(
                checked = holiday.usesHolidayTimetable,
                onCheckedChange = onChange,
                enabled = !holiday.isAutomatic,
            )
        }
    }
}

@Composable
private fun Footer() {
    Text(
        text = "Train times follow BMRCL's typical frequency pattern and are estimates, not live data. " +
            "Check BMRCL notices for disruptions. Station positions © OpenStreetMap contributors. Timetable: BMRCL, via bmrcl-gtfs (ODbL).",
        fontSize = 13.sp,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 4.dp),
    )
}

@Composable
private fun StartBar(plan: TripPlan?, onStart: () -> Unit) {
    val isEnabled = plan?.canStartCountdown == true
    Surface(color = MaterialTheme.colorScheme.surface, shadowElevation = 10.dp) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
            Button(
                onClick = onStart,
                enabled = isEnabled,
                modifier = Modifier.fillMaxWidth().height(70.dp),
                shape = RoundedCornerShape(22.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = plan?.let { lineColor(it.stop.line) } ?: MaterialTheme.colorScheme.primary,
                    contentColor = Color.White,
                ),
            ) {
                Text("Start Countdown", fontSize = 24.sp, fontWeight = FontWeight.Black)
            }
            if (!isEnabled) {
                Text(
                    text = when {
                        plan == null -> "Choose a station to begin."
                        plan.schedule.phase == ServicePhase.AFTER_LAST_TRAIN -> "Service has ended for today."
                        plan.schedule.phase == ServicePhase.BEFORE_FIRST_TRAIN -> "Countdown unlocks 90 minutes before the first train."
                        else -> "No train can be reached in time from here."
                    },
                    fontSize = 14.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 6.dp).fillMaxWidth(),
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

private fun formatThreshold(plan: TripPlan): String {
    val seconds = plan.policy.cutoffSeconds(plan.walkSeconds).roundToInt()
    return "${seconds / 60}:${(seconds % 60).toString().padStart(2, '0')} min"
}

// ---- notice and saved routes -------------------------------------------------------------------

@Composable
private fun NoticeCard(text: String, onDismiss: () -> Unit) {
    Surface(shape = RoundedCornerShape(18.dp), color = MaterialTheme.colorScheme.secondaryContainer, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(start = 16.dp, top = 6.dp, bottom = 6.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(text, modifier = Modifier.weight(1f), fontSize = 15.sp, color = MaterialTheme.colorScheme.onSecondaryContainer)
            TextButton(onClick = onDismiss) { Text("OK", fontWeight = FontWeight.Bold) }
        }
    }
}

@Composable
private fun SavedRoutesCard(
    routes: List<SavedRouteView>,
    canAdd: Boolean,
    originName: String?,
    onLaunch: (Long) -> Unit,
    onDelete: (Long) -> Unit,
    onAdd: () -> Unit,
) {
    var deleteTarget by remember { mutableStateOf<SavedRouteView?>(null) }
    val haptics = LocalHapticFeedback.current
    AppCard {
        SectionLabel("SAVED ROUTES")
        Spacer(Modifier.height(8.dp))
        if (routes.isEmpty()) {
            Text(
                "Pin a trip you make often. One tap selects the station and direction and starts the countdown.",
                fontSize = 15.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        routes.forEach { view ->
            Surface(
                onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    onLaunch(view.route.id)
                },
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            ) {
                Row(Modifier.padding(start = 14.dp, top = 8.dp, bottom = 8.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("${view.origin.name} → ${view.destination.name}", fontSize = 17.sp, fontWeight = FontWeight.Bold)
                        Text(
                            if (view.isCrossLine) "Changes line at Majestic · tap to start" else "Tap to start the countdown",
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    TextButton(onClick = { deleteTarget = view }) { Text("✕", fontSize = 18.sp) }
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        OutlinedButton(onClick = onAdd, enabled = canAdd, shape = RoundedCornerShape(14.dp)) {
            Text(if (originName != null) "＋ Save a route from $originName" else "＋ Save a route", fontWeight = FontWeight.Bold)
        }
    }
    deleteTarget?.let { view ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("Remove saved route?") },
            text = { Text("${view.origin.name} → ${view.destination.name}") },
            confirmButton = { TextButton(onClick = { onDelete(view.route.id); deleteTarget = null }) { Text("REMOVE", fontWeight = FontWeight.Bold) } },
            dismissButton = { TextButton(onClick = { deleteTarget = null }) { Text("KEEP") } },
        )
    }
}
