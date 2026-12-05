package com.local.drivetelemetry

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.border
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

/**
 * The Trips tab. On a phone: one column of trip cards. On a wide screen (a tablet): the list on the left and the
 * chosen trip, with its harsh-event list, on the right.
 */
@Composable
fun TripsScreen(
    trips: List<TripEntity>,
    eventsByTrip: Map<Long, List<TripEventEntity>>,
    onExport: (TripEntity) -> Unit,
    onDelete: (TripEntity) -> Unit,
) {
    var pendingDelete by remember { mutableStateOf<TripEntity?>(null) }
    var selectedId by rememberSaveable { mutableStateOf<Long?>(null) }

    BoxWithConstraints(Modifier.fillMaxSize().background(AMOLED_BLACK)) {
        val isWide = maxWidth >= WIDE_WIDTH
        Column(Modifier.fillMaxSize().padding(horizontal = if (isWide) 16.dp else 12.dp)) {
            Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("TRIP HISTORY", color = WHITE, fontSize = 20.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp)
                Spacer(Modifier.weight(1f))
                Text(if (trips.size == 1) "1 trip" else "${trips.size} trips", color = MUTED_TEXT, fontSize = 14.sp)
            }
            when {
                trips.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("No saved trips yet. Stop a trip to save it here.", color = MUTED_TEXT, fontSize = 18.sp)
                }
                isWide -> {
                    val selected = trips.firstOrNull { it.id == selectedId } ?: trips.first()
                    Row(Modifier.fillMaxSize()) {
                        LazyColumn(Modifier.weight(0.4f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(trips, key = { it.id }) { trip ->
                                TripListRow(trip, eventsByTrip[trip.id].orEmpty().size, trip.id == selected.id) { selectedId = trip.id }
                            }
                        }
                        Spacer(Modifier.width(16.dp))
                        LazyColumn(Modifier.weight(0.6f).fillMaxHeight()) {
                            item(key = selected.id) {
                                TripCard(
                                    trip = selected,
                                    events = eventsByTrip[selected.id].orEmpty(),
                                    isAlwaysExpanded = true,
                                    onExport = { onExport(selected) },
                                    onDelete = { pendingDelete = selected },
                                )
                            }
                        }
                    }
                }
                else -> LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(trips, key = { it.id }) { trip ->
                        TripCard(
                            trip = trip,
                            events = eventsByTrip[trip.id].orEmpty(),
                            isAlwaysExpanded = false,
                            onExport = { onExport(trip) },
                            onDelete = { pendingDelete = trip },
                        )
                    }
                }
            }
        }
    }

    pendingDelete?.let { trip ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("Delete this trip?") },
            text = { Text("${TripCSVExporter.dateLabel(trip.startTimeMillis)} · ${String.format(Locale.US, "%.1f", trip.distanceKm())} km. This cannot be undone.") },
            confirmButton = { TextButton(onClick = { pendingDelete = null; onDelete(trip) }) { Text("DELETE", color = ALERT_RED) } },
            dismissButton = { TextButton(onClick = { pendingDelete = null }) { Text("CANCEL") } },
            containerColor = PANEL_COLOR,
        )
    }
}

/** One line per trip for the list on a wide screen. */
@Composable
private fun TripListRow(trip: TripEntity, eventCount: Int, isSelected: Boolean, onClick: () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(PANEL_COLOR)
            .then(if (isSelected) Modifier.border(2.dp, CYAN, RoundedCornerShape(14.dp)) else Modifier)
            .clickable(onClick = onClick)
            .padding(14.dp),
    ) {
        Text(TripCSVExporter.dateLabel(trip.startTimeMillis), color = WHITE, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
        Text(
            text = String.format(Locale.US, "%.1f km · %s · max %d km/h", trip.distanceKm(), formatHMS(trip.elapsedSeconds), trip.maxSpeedKmh.roundToInt()) +
                if (eventCount > 0) " · $eventCount events" else "",
            color = MUTED_TEXT,
            fontSize = 13.sp,
        )
    }
}

/**
 * A trip with its totals and zone strip. The harsh events appear as one quiet summary line; the full list (time,
 * speed, strength) opens on request, so the driving screen and the card stay uncluttered.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TripCard(
    trip: TripEntity,
    events: List<TripEventEntity>,
    isAlwaysExpanded: Boolean,
    onExport: () -> Unit,
    onDelete: () -> Unit,
) {
    var isExpanded by rememberSaveable(trip.id) { mutableStateOf(false) }
    val showList = isAlwaysExpanded || isExpanded

    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(PANEL_COLOR).padding(16.dp)) {
        Text(TripCSVExporter.dateLabel(trip.startTimeMillis), color = WHITE, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(8.dp))
        // Wraps onto two lines on a phone held upright.
        FlowRow(horizontalArrangement = Arrangement.spacedBy(18.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            HistoryStat("DISTANCE", String.format(Locale.US, "%.1f km", trip.distanceKm()), WHITE)
            HistoryStat("TIME", formatHMS(trip.elapsedSeconds), WHITE)
            HistoryStat("MOVING AVG", "${trip.movingAverageKmh.roundToInt()} km/h", CYAN)
            HistoryStat("OVERALL", "${trip.overallAverageKmh.roundToInt()} km/h", CYAN)
            HistoryStat("MAX", "${trip.maxSpeedKmh.roundToInt()} km/h", AMBER)
        }
        Spacer(Modifier.height(10.dp))
        // Mini zone strip: share of the trip in each zone.
        Row(Modifier.fillMaxWidth().height(10.dp).clip(RoundedCornerShape(5.dp)).background(TRACK_COLOR)) {
            for (index in 0 until SPEED_BUCKET_COUNT) {
                val share = (trip.bucketPercent(index) / 100.0).toFloat()
                if (share > 0f) Box(Modifier.weight(share).fillMaxHeight().background(zoneColor(index)))
            }
        }

        if (events.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
            Text(eventSummary(events), color = AMBER, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            if (!isAlwaysExpanded) {
                TextButton(onClick = { isExpanded = !isExpanded }) {
                    Text(if (isExpanded) "HIDE EVENTS" else "SHOW EVENTS", color = CYAN, fontSize = 13.sp)
                }
            }
            if (showList) {
                Spacer(Modifier.height(4.dp))
                events.forEach { event -> EventRow(event) }
            }
        }

        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            ActionButton("EXPORT TO CSV", onExport)
            OutlinedButton(onClick = onDelete, shape = RoundedCornerShape(14.dp), modifier = Modifier.height(52.dp)) {
                Text("DELETE", color = ALERT_RED, fontWeight = FontWeight.Bold)
            }
        }
    }
}

/** "Harsh braking 2 · Harsh acceleration 1 · Sharp turns 3", leaving out the kinds that did not happen. */
fun eventSummary(events: List<TripEventEntity>): String {
    val counts = DrivingEventType.entries.map { type -> type to events.count { it.type == type.name } }.filter { it.second > 0 }
    return counts.joinToString(" · ") { (type, count) ->
        val name = if (type == DrivingEventType.SHARP_TURN && count != 1) "Sharp turns" else type.label
        "$name $count"
    }
}

@Composable
private fun EventRow(event: TripEventEntity) {
    val time = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date(event.timestampMillis))
    val label = event.eventType()?.label ?: event.type
    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(time, color = MUTED_TEXT, fontSize = 14.sp, style = TABULAR, modifier = Modifier.width(78.dp))
        Text(label, color = WHITE, fontSize = 15.sp, modifier = Modifier.weight(1f))
        Text(
            String.format(Locale.US, "%d km/h · %.1f m/s²", event.speedKmh.roundToInt(), event.magnitudeMps2),
            color = AMBER,
            fontSize = 13.sp,
            style = TABULAR,
        )
    }
}
