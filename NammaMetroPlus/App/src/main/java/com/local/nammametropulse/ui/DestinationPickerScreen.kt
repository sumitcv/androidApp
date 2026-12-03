package com.local.nammametropulse.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.local.nammametropulse.domain.MetroLine
import com.local.nammametropulse.domain.MetroStation
import com.local.nammametropulse.domain.destination

/**
 * Opens right after "Caught the Train": a searchable list of every Purple and Green station, with the planned and
 * most-used destinations on top. Stations the boarded train does not go to are greyed out.
 */
@Composable
fun DestinationPickerScreen(
    state: MainUiState,
    onChoose: (stationCode: String) -> Unit,
    onSkip: () -> Unit,
) {
    val boarding = state.commute.boarding ?: return
    val picker = state.picker
    var query by rememberSaveable { mutableStateOf("") }
    val trimmed = query.trim()

    fun matches(station: MetroStation) =
        trimmed.isEmpty() || station.name.contains(trimmed, ignoreCase = true) || station.code.contains(trimmed, ignoreCase = true)

    fun isReachable(station: MetroStation) = picker?.reachableCodes?.contains(station.code) ?: true

    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 16.dp),
    ) {
        Spacer(Modifier.height(12.dp))
        Text("Where are you going?", fontSize = 28.sp, fontWeight = FontWeight.Black, color = MaterialTheme.colorScheme.primary)
        Text(
            text = "Boarded at ${boarding.station.name} · ${boarding.line.displayName} towards ${boarding.line.destination(boarding.direction)}",
            fontSize = 15.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(8.dp))
        MessageBanner(state.commute.message)
        state.commute.destinationError?.let { error ->
            Spacer(Modifier.height(8.dp))
            Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.errorContainer, modifier = Modifier.fillMaxWidth()) {
                Text(error, color = MaterialTheme.colorScheme.onErrorContainer, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(14.dp))
            }
        }
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            label = { Text("Search destination") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )

        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            val frequent = picker?.frequent.orEmpty().filter(::matches)
            if (frequent.isNotEmpty()) {
                item(key = "frequentHeader") { SectionLabel("FREQUENT DESTINATIONS", Modifier.padding(top = 8.dp, bottom = 4.dp)) }
                items(frequent, key = { "frequent_${it.code}" }) { station ->
                    val line = boarding.line.takeIf { it in station.lines } ?: station.lines.first()
                    DestinationRow(station, line, enabled = isReachable(station), onClick = { onChoose(station.code) })
                }
            }
            MetroLine.entries.forEach { line ->
                val stations = state.network.stationsOn(line).filter { it.code != boarding.station.code && matches(it) }
                if (stations.isNotEmpty()) {
                    item(key = "header_${line.name}") {
                        Row(Modifier.padding(top = 14.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            LineBadge(line)
                            Spacer(Modifier.width(10.dp))
                            Text("${stations.size} stations", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp)
                        }
                    }
                    items(stations, key = { "${line.name}_${it.code}" }) { station ->
                        DestinationRow(station, line, enabled = isReachable(station), onClick = { onChoose(station.code) })
                    }
                }
            }
        }
        TextButton(onClick = onSkip, modifier = Modifier.fillMaxWidth()) {
            Text("Skip: I will just ride", fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun DestinationRow(station: MetroStation, line: MetroLine, enabled: Boolean, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .alpha(if (enabled) 1f else 0.45f)
            .clip(RoundedCornerShape(14.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(12.dp).clip(CircleShape).background(lineColor(line)))
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(station.name, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
            val note = when {
                !enabled -> "Not on this train"
                station.isInterchange -> "Interchange · Purple + Green"
                else -> null
            }
            if (note != null) Text(note, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text(station.code, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
