package com.local.drivetelemetry

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

/** What the Saved Spots tab can do with a spot. */
class SpotActions(
    val onOpenInMaps: (SavedSpotEntity) -> Unit,
    val onRename: (SavedSpotEntity) -> Unit,
    val onTogglePin: (SavedSpotEntity) -> Unit,
    val onUpdateToHere: (SavedSpotEntity) -> Unit,
    val onDelete: (SavedSpotEntity) -> Unit,
)

/**
 * The Saved Spots tab. Tapping a spot opens it in Google Maps. On a phone: the latest parking spot on top, then the
 * other spots. On a wide screen (a tablet): the parking spot in a left pane and the saved spots on the right.
 */
@Composable
fun SavedSpotsScreen(spots: List<SavedSpotEntity>, actions: SpotActions) {
    val parking = spots.filter { it.kind == SpotKind.PARKING }
    val latestParking = parking.firstOrNull()
    val otherParking = parking.drop(1)
    val saved = spots.filter { it.kind != SpotKind.PARKING }

    BoxWithConstraints(Modifier.fillMaxSize().background(AMOLED_BLACK)) {
        val isWide = maxWidth >= WIDE_WIDTH
        if (isWide) {
            Row(Modifier.fillMaxSize().padding(16.dp)) {
                Column(Modifier.weight(0.42f).fillMaxHeight().verticalScroll(rememberScrollState())) {
                    ParkingSection(latestParking, actions)
                }
                Spacer(Modifier.width(16.dp))
                LazyColumn(Modifier.weight(0.58f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    item { SectionTitle("SAVED SPOTS", saved.size) }
                    if (saved.isEmpty()) item { EmptyNote("Tap SAVE LOCATION on the Drive tab to keep a place here.") }
                    items(saved, key = { it.id }) { SpotCard(it, actions) }
                    if (otherParking.isNotEmpty()) {
                        item { SectionTitle("EARLIER PARKING", otherParking.size) }
                        items(otherParking, key = { it.id }) { SpotCard(it, actions) }
                    }
                }
            }
        } else {
            LazyColumn(
                Modifier.fillMaxSize().padding(horizontal = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                item { Spacer(Modifier.height(2.dp)); ParkingSection(latestParking, actions) }
                item { SectionTitle("SAVED SPOTS", saved.size) }
                if (saved.isEmpty()) item { EmptyNote("Tap SAVE LOCATION on the Drive tab to keep a place here.") }
                items(saved, key = { it.id }) { SpotCard(it, actions) }
                if (otherParking.isNotEmpty()) {
                    item { SectionTitle("EARLIER PARKING", otherParking.size) }
                    items(otherParking, key = { it.id }) { SpotCard(it, actions) }
                }
                item { Spacer(Modifier.height(12.dp)) }
            }
        }
    }
}

@Composable
private fun SectionTitle(text: String, count: Int) {
    Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, color = WHITE, fontSize = 18.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp)
        Spacer(Modifier.weight(1f))
        Text("$count", color = MUTED_TEXT, fontSize = 14.sp)
    }
}

@Composable
private fun EmptyNote(text: String) {
    Text(text, color = MUTED_TEXT, fontSize = 16.sp, modifier = Modifier.padding(vertical = 12.dp))
}

/** The latest parking spot, big, with every action in reach. Saved automatically when a trip stops. */
@Composable
private fun ParkingSection(parking: SavedSpotEntity?, actions: SpotActions) {
    SectionTitle("PARKING SPOT", if (parking == null) 0 else 1)
    Spacer(Modifier.height(8.dp))
    if (parking == null) {
        EmptyNote("When a trip stops, the place where you stopped is saved here automatically.")
    } else {
        SpotCard(parking, actions, isFeatured = true)
    }
}

/**
 * One saved place. The whole card opens Google Maps. Rename, pin and delete are buttons at the bottom; a parking spot
 * can also be moved to where the car is now.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SpotCard(spot: SavedSpotEntity, actions: SpotActions, isFeatured: Boolean = false) {
    var isDeleteAsked by remember(spot.id) { mutableStateOf(false) }
    val accent = if (spot.kind == SpotKind.PARKING) AMBER else CYAN

    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(PANEL_COLOR)
            .padding(bottom = 4.dp),
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .clickable { actions.onOpenInMaps(spot) }
                .padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(if (spot.kind == SpotKind.PARKING) "🅿" else "📍", fontSize = if (isFeatured) 30.sp else 24.sp)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = spot.label + if (spot.isPinned) "  ★" else "",
                        color = accent,
                        fontSize = if (isFeatured) 22.sp else 18.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(spotTimeText(spot.timestampMillis), color = MUTED_TEXT, fontSize = 13.sp)
                }
            }
            Spacer(Modifier.height(6.dp))
            Text(spotCoordinateText(spot), color = WHITE, fontSize = 15.sp, style = TABULAR)
            if (spot.note.isNotBlank()) Text(spot.note, color = MUTED_TEXT, fontSize = 14.sp, modifier = Modifier.padding(top = 2.dp))
            Spacer(Modifier.height(6.dp))
            Text("TAP TO OPEN IN GOOGLE MAPS ›", color = CYAN, fontSize = 13.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
        }
        FlowRow(Modifier.padding(horizontal = 8.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            SpotButton("RENAME") { actions.onRename(spot) }
            SpotButton(if (spot.isPinned) "UNPIN" else "PIN") { actions.onTogglePin(spot) }
            if (spot.kind == SpotKind.PARKING) SpotButton("UPDATE TO HERE") { actions.onUpdateToHere(spot) }
            SpotButton("DELETE", ALERT_RED) { isDeleteAsked = true }
        }
    }

    if (isDeleteAsked) {
        AlertDialog(
            onDismissRequest = { isDeleteAsked = false },
            title = { Text("Delete ${spot.label}?") },
            text = { Text("This place is removed from this phone.") },
            confirmButton = { TextButton(onClick = { isDeleteAsked = false; actions.onDelete(spot) }) { Text("DELETE", color = ALERT_RED) } },
            dismissButton = { TextButton(onClick = { isDeleteAsked = false }) { Text("KEEP") } },
            containerColor = PANEL_COLOR,
        )
    }
}

@Composable
private fun SpotButton(label: String, color: Color = CYAN, onClick: () -> Unit) {
    TextButton(onClick = onClick, modifier = Modifier.height(48.dp)) {
        Text(label, color = color, fontSize = 13.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.5.sp)
    }
}

/** Rename and note for a spot. The keyboard only appears here, when asked for, never right after a save. */
@Composable
fun RenameSpotDialog(spot: SavedSpotEntity, onSave: (label: String, note: String) -> Unit, onDismiss: () -> Unit) {
    var label by remember(spot.id) { mutableStateOf(spot.label) }
    var note by remember(spot.id) { mutableStateOf(spot.note) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Name this place") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(value = label, onValueChange = { label = it.take(40) }, label = { Text("Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = note, onValueChange = { note = it.take(120) }, label = { Text("Note (optional)") }, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = { TextButton(onClick = { onSave(label, note) }) { Text("SAVE", color = CYAN, fontWeight = FontWeight.Bold) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("CANCEL") } },
        containerColor = PANEL_COLOR,
    )
}

/** "12.984260, 77.757950 · ±18 m · 816 m". */
fun spotCoordinateText(spot: SavedSpotEntity): String = buildString {
    append(String.format(Locale.US, "%.6f, %.6f", spot.latitude, spot.longitude))
    spot.accuracyMeters?.let { append(String.format(Locale.US, "  ·  ±%d m", it.roundToInt())) }
    spot.altitudeMeters?.let { append(String.format(Locale.US, "  ·  %d m high", it.roundToInt())) }
}

private fun spotTimeText(millis: Long): String =
    SimpleDateFormat("EEE dd MMM yyyy, HH:mm", Locale.getDefault()).format(Date(millis))
