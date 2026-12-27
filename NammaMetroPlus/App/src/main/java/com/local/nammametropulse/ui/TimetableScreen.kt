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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.local.nammametropulse.data.DataOrigin
import com.local.nammametropulse.domain.DayKind
import com.local.nammametropulse.domain.Direction
import com.local.nammametropulse.domain.MetroLine
import com.local.nammametropulse.domain.TimetableViewer
import com.local.nammametropulse.domain.destination
import com.local.nammametropulse.util.formatAgo

/**
 * Read-only timetable: filter by line, station, direction and day. The data is the bundled BMRCL-pattern JSON or the
 * last successful server sync, whichever is newer; the card on top says which, and lets the commuter sync.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TimetableScreen(pro: ProUiState, onSetEndpoint: (String) -> Unit, onSyncNow: () -> Unit) {
    val network = pro.network
    var lineName by rememberSaveable { mutableStateOf(MetroLine.PURPLE.name) }
    var stationCode by rememberSaveable { mutableStateOf(network.stationsOn(MetroLine.PURPLE).first().code) }
    var directionName by rememberSaveable { mutableStateOf(Direction.TOWARDS_END.name) }
    var dayName by rememberSaveable { mutableStateOf(DayKind.WEEKDAY.name) }
    var isPickerOpen by remember { mutableStateOf(false) }

    val line = MetroLine.valueOf(lineName)
    val station = network.station(stationCode)?.takeIf { it.stopOn(line) != null } ?: network.stationsOn(line).first()
    val stop = station.stopOn(line)!!
    val directions = network.availableDirections(stop)
    val direction = Direction.valueOf(directionName).takeIf { it in directions } ?: directions.first()
    val day = DayKind.valueOf(dayName)

    val rows = remember(pro.data, line, station.code, direction, day) {
        TimetableViewer.rows(network, pro.data.timetable, stop, direction, day)
    }
    val byHour = remember(rows) { rows.groupBy { it.minuteOfDay / 60 } }

    LazyColumn(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item { SyncCard(pro, onSetEndpoint, onSyncNow) }

        item {
            AppCard {
                SectionLabel("LINE")
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MetroLine.entries.forEach { option ->
                        FilterChip(
                            selected = option == line,
                            onClick = {
                                lineName = option.name
                                // Keep the station when the other line serves it too (Majestic), else start at the terminal.
                                if (station.stopOn(option) == null) stationCode = network.stationsOn(option).first().code
                            },
                            label = { Text(option.displayName, fontWeight = FontWeight.Bold) },
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
                SectionLabel("STATION")
                Spacer(Modifier.height(6.dp))
                OutlinedButton(onClick = { isPickerOpen = true }, shape = RoundedCornerShape(14.dp)) {
                    Text(station.name, fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.height(12.dp))
                SectionLabel("DIRECTION")
                Spacer(Modifier.height(6.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    directions.forEach { option ->
                        FilterChip(
                            selected = option == direction,
                            onClick = { directionName = option.name },
                            label = { Text("Towards ${line.destination(option)}", fontWeight = FontWeight.Bold) },
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
                SectionLabel("DAY")
                Spacer(Modifier.height(6.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DayKind.entries.forEach { option ->
                        FilterChip(
                            selected = option == day,
                            onClick = { dayName = option.name },
                            label = { Text(option.label, fontWeight = FontWeight.Bold) },
                        )
                    }
                }
            }
        }

        item {
            AppCard {
                Text("${station.name} · ${line.displayName}", fontSize = 18.sp, fontWeight = FontWeight.Black)
                Text("Towards ${line.destination(direction)} · ${day.label}", fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Summary("First train", rows.first().clock)
                    Summary("Last train", rows.last().clock)
                    Summary("Trains", "${rows.size}")
                }
                Text(
                    "Times are when trains reach this station, from the BMRCL timetable. They are not live and can be a few minutes off. \"to …\" marks a train that ends before the end of the line.",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
        }

        byHour.forEach { (hour, hourRows) ->
            item(key = "hour_$hour") {
                AppCard {
                    Text("%02d:00".format(hour), fontSize = 15.sp, fontWeight = FontWeight.Black, color = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.height(6.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        hourRows.forEach { row ->
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = if (row.isLast) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.surfaceVariant,
                            ) {
                                Text(
                                    text = row.clock + (row.endsAt?.let { " to $it" } ?: "") + if (row.isLast) " last" else "",
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    style = TabularFigures,
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (isPickerOpen) {
        StationPickerDialog(
            network = network,
            title = "Timetable station",
            onSelect = { picked, pickedLine ->
                isPickerOpen = false
                stationCode = picked.code
                lineName = pickedLine.name
                directionName = Direction.TOWARDS_END.name
            },
            onDismiss = { isPickerOpen = false },
        )
    }
}

@Composable
private fun Summary(label: String, value: String) {
    Column {
        Text(value, fontSize = 22.sp, fontWeight = FontWeight.Black, style = TabularFigures)
        Text(label, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Data version, last sync time, the sync address and "Sync Now". */
@Composable
private fun SyncCard(pro: ProUiState, onSetEndpoint: (String) -> Unit, onSyncNow: () -> Unit) {
    val data = pro.data
    val settings = pro.settings
    var address by remember(settings.dataEndpointUrl) { mutableStateOf(settings.dataEndpointUrl) }
    // Re-draws the "x mins ago" text every minute.
    var now by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            kotlinx.coroutines.delay(30_000)
            now = System.currentTimeMillis()
        }
    }

    AppCard {
        SectionLabel("SCHEDULE DATA")
        Spacer(Modifier.height(6.dp))
        Text(
            text = (if (data.origin == DataOrigin.SYNCED) "Synced data" else "Built-in data") + " · version ${data.dataVersion}",
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold,
        )
        if (data.publishedAt.isNotBlank()) {
            Text("Published ${data.publishedAt}", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text(
            text = if (settings.lastSyncMillis > 0) {
                formatAgo(settings.lastSyncMillis, now).replace("Updated", "Last synced") + ". " + settings.lastSyncMessage
            } else {
                "Never synced. The built-in timetable is in use, and the app works fully offline."
            },
            fontSize = 14.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 4.dp),
        )
        Spacer(Modifier.height(10.dp))
        OutlinedTextField(
            value = address,
            onValueChange = { address = it },
            label = { Text("Sync address (https://…/metro-data.json)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Button(
                onClick = {
                    if (address.trim() != settings.dataEndpointUrl) onSetEndpoint(address)
                    onSyncNow()
                },
                enabled = !pro.isSyncing && address.isNotBlank(),
                shape = RoundedCornerShape(14.dp),
            ) { Text("Sync Now", fontWeight = FontWeight.Bold) }
            if (pro.isSyncing) CircularProgressIndicator(Modifier.height(26.dp))
            if (address.trim() != settings.dataEndpointUrl) {
                OutlinedButton(onClick = { onSetEndpoint(address) }, shape = RoundedCornerShape(14.dp)) { Text("Save address") }
            }
        }
        Text(
            "The file is checked before use; a bad or older file is ignored and the data in use stays as it is.",
            fontSize = 12.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 8.dp),
        )
    }
}
