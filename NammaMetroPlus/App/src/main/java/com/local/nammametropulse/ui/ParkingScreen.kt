package com.local.nammametropulse.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.local.nammametropulse.domain.MetroLine
import com.local.nammametropulse.domain.MetroStation
import com.local.nammametropulse.domain.ParkingAvailability
import com.local.nammametropulse.domain.ParkingCrowd
import com.local.nammametropulse.domain.ParkingEntry
import com.local.nammametropulse.domain.ParkingInfo
import com.local.nammametropulse.util.formatAgo

private fun crowdColor(crowd: ParkingCrowd): Color = when (crowd) {
    ParkingCrowd.AVAILABLE -> Color(0xFF2E7D32)
    ParkingCrowd.FILLING_FAST -> Color(0xFFEF6C00)
    ParkingCrowd.FULL -> Color(0xFFC62828)
}

private fun facility(value: Boolean?): String = when (value) {
    true -> "yes"
    false -> "none"
    null -> "not verified"
}

/**
 * Parking facts per station, and commuter-reported crowd chips with "Updated X mins ago". Facts that nobody has
 * confirmed are shown as "not verified" rather than guessed; the commuter can correct them on this phone.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ParkingScreen(
    pro: ProUiState,
    onSetCrowd: (String, ParkingCrowd) -> Unit,
    onClearCrowd: (String) -> Unit,
    onSaveParking: (ParkingInfo) -> Unit,
    onResetParking: (String) -> Unit,
) {
    var query by rememberSaveable { mutableStateOf("") }
    var onlyWithParking by rememberSaveable { mutableStateOf(false) }
    var editing by remember { mutableStateOf<MetroStation?>(null) }
    var now by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            kotlinx.coroutines.delay(30_000)
            now = System.currentTimeMillis()
        }
    }

    val trimmed = query.trim()
    val stations = pro.network.stations.filter { station ->
        val entry = pro.parking[station.code]
        (trimmed.isEmpty() || station.name.contains(trimmed, ignoreCase = true) || station.code.contains(trimmed, ignoreCase = true)) &&
            (!onlyWithParking || entry?.info?.availability == ParkingAvailability.HAS_PARKING)
    }.sortedBy { it.name }

    LazyColumn(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            AppCard {
                Text(
                    "Most stations are not verified yet. Facts come from press reports and BMRCL documents (older snapshots), " +
                        "from a data sync, or from corrections you make here. Crowd chips are reports by commuters on this phone.",
                    fontSize = 14.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    label = { Text("Search station") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                FilterChip(
                    selected = onlyWithParking,
                    onClick = { onlyWithParking = !onlyWithParking },
                    label = { Text("Only stations with parking", fontWeight = FontWeight.Bold) },
                )
            }
        }
        if (stations.isEmpty()) {
            item { Text("No station matches.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        items(stations, key = { it.code }) { station ->
            val entry = pro.parking[station.code] ?: return@items
            StationParkingCard(
                station = station,
                entry = entry,
                now = now,
                onSetCrowd = { onSetCrowd(station.code, it) },
                onClearCrowd = { onClearCrowd(station.code) },
                onEdit = { editing = station },
            )
        }
    }

    editing?.let { station ->
        val entry = pro.parking[station.code]
        if (entry != null) {
            ParkingEditDialog(
                station = station,
                entry = entry,
                onSave = {
                    onSaveParking(it)
                    editing = null
                },
                onReset = {
                    onResetParking(station.code)
                    editing = null
                },
                onDismiss = { editing = null },
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StationParkingCard(
    station: MetroStation,
    entry: ParkingEntry,
    now: Long,
    onSetCrowd: (ParkingCrowd) -> Unit,
    onClearCrowd: () -> Unit,
    onEdit: () -> Unit,
) {
    val info = entry.info
    AppCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(station.name, fontSize = 18.sp, fontWeight = FontWeight.Black)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 4.dp)) {
                    station.lines.forEach { LineBadge(it) }
                }
            }
            val summary = when (info.availability) {
                ParkingAvailability.HAS_PARKING -> "Parking" to Color(0xFF2E7D32)
                ParkingAvailability.NO_PARKING -> "No parking" to Color(0xFF5F5A66)
                ParkingAvailability.UNKNOWN -> "Not verified" to Color(0xFF8D6E63)
            }
            Tag(summary.first, summary.second)
        }
        Spacer(Modifier.height(8.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FactChip("Two-wheeler", info.twoWheeler)
            FactChip("Four-wheeler", info.fourWheeler)
        }
        Text(info.note, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
        if (entry.isEdited) {
            Text("Edited by you on this phone", fontSize = 12.sp, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
        }

        Spacer(Modifier.height(10.dp))
        SectionLabel("PARKING NOW (REPORTED BY COMMUTERS)")
        Spacer(Modifier.height(6.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ParkingCrowd.entries.forEach { crowd ->
                FilterChip(
                    selected = entry.crowd == crowd,
                    onClick = { onSetCrowd(crowd) },
                    label = { Text(crowd.label, fontWeight = FontWeight.Bold) },
                )
            }
        }
        val updated = entry.crowdUpdatedMillis
        if (entry.crowd != null && updated != null) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = formatAgo(updated, now),
                    fontSize = 13.sp,
                    color = crowdColor(entry.crowd),
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = onClearCrowd) { Text("Clear") }
            }
        } else {
            Text("No report yet.", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
        }
        OutlinedButton(onClick = onEdit, shape = RoundedCornerShape(14.dp)) { Text("Correct the facts", fontWeight = FontWeight.Bold) }
    }
}

@Composable
private fun FactChip(label: String, value: Boolean?) {
    val color = when (value) {
        true -> Color(0xFF2E7D32)
        false -> Color(0xFF5F5A66)
        null -> Color(0xFF8D6E63)
    }
    Tag("$label: ${facility(value)}", color)
}

/** Yes / No / Not verified for each vehicle type, and a short note. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ParkingEditDialog(
    station: MetroStation,
    entry: ParkingEntry,
    onSave: (ParkingInfo) -> Unit,
    onReset: () -> Unit,
    onDismiss: () -> Unit,
) {
    var twoWheeler by remember { mutableStateOf(entry.info.twoWheeler) }
    var fourWheeler by remember { mutableStateOf(entry.info.fourWheeler) }
    var note by remember { mutableStateOf(entry.info.note) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(station.name, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                TriChoice("Two-wheeler parking", twoWheeler) { twoWheeler = it }
                TriChoice("Four-wheeler parking", fourWheeler) { fourWheeler = it }
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it.take(240) },
                    label = { Text("Note (capacity, timings, fee)") },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(ParkingInfo(station.code, twoWheeler, fourWheeler, note.trim())) }) { Text("SAVE", fontWeight = FontWeight.Bold) }
        },
        dismissButton = {
            Row {
                if (entry.isEdited) TextButton(onClick = onReset) { Text("RESET") }
                TextButton(onClick = onDismiss) { Text("CANCEL") }
            }
        },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TriChoice(label: String, value: Boolean?, onChange: (Boolean?) -> Unit) {
    Column {
        Text(label, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = value == true, onClick = { onChange(true) }, label = { Text("Yes") })
            FilterChip(selected = value == false, onClick = { onChange(false) }, label = { Text("None") })
            FilterChip(selected = value == null, onClick = { onChange(null) }, label = { Text("Not verified") })
        }
    }
}

/** Which line badge to use for a station: its first line. */
internal fun MetroStation.primaryLine(): MetroLine = lines.first()
