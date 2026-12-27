package com.local.nammametropulse.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.local.nammametropulse.domain.RouteEtaEngine
import com.local.nammametropulse.domain.SwitchMode
import com.local.nammametropulse.domain.SwitchPolicy
import kotlin.math.roundToInt

/** Next-train switch threshold (slider and quick presets), switch mode and interchange walk time. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    state: MainUiState,
    onThreshold: (Int) -> Unit,
    onSwitchMode: (SwitchMode) -> Unit,
    onTransferBuffer: (Int) -> Unit,
    onClearOverride: (String) -> Unit,
) {
    val settings = state.settings
    // Moves smoothly while dragging; the value is saved when the finger lifts.
    var dragValue by remember(settings.thresholdSeconds) { mutableFloatStateOf(settings.thresholdSeconds.toFloat()) }

    LazyColumn(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item { Text("Settings", fontSize = 26.sp, fontWeight = FontWeight.Black, color = MaterialTheme.colorScheme.primary) }

        item {
            AppCard {
                SectionLabel("NEXT-TRAIN SWITCH THRESHOLD")
                Spacer(Modifier.height(6.dp))
                Text(secondsText(dragValue.roundToInt()), fontSize = 40.sp, fontWeight = FontWeight.Black, color = MaterialTheme.colorScheme.primary, style = TabularFigures)
                Text(
                    "The countdown jumps to the following train only when the current one is closer than this. " +
                        "Choose Until 00:00 to stay on the immediate train to the end. You can also lock a train or switch by hand on the countdown screen.",
                    fontSize = 14.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Slider(
                    value = dragValue,
                    onValueChange = { dragValue = it },
                    onValueChangeFinished = { onThreshold(snap(dragValue)) },
                    valueRange = SwitchPolicy.MIN_SECONDS.toFloat()..SwitchPolicy.MAX_SECONDS.toFloat(),
                    steps = (SwitchPolicy.MAX_SECONDS - SwitchPolicy.MIN_SECONDS) / SwitchPolicy.STEP_SECONDS - 1,
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = settings.thresholdSeconds == 0,
                        onClick = { onThreshold(0) },
                        label = { Text("Until 00:00", fontWeight = FontWeight.Bold) },
                    )
                    SwitchPolicy.PRESETS_SECONDS.forEach { seconds ->
                        FilterChip(
                            selected = settings.thresholdSeconds == seconds,
                            onClick = { onThreshold(seconds) },
                            label = { Text("${seconds}s", fontWeight = FontWeight.Bold) },
                        )
                    }
                }
            }
        }

        item {
            AppCard {
                SectionLabel("HOW THE THRESHOLD IS USED")
                Spacer(Modifier.height(8.dp))
                ModeRow(
                    title = "Threshold only (you decide)",
                    detail = "The immediate train stays on screen until it is closer than the threshold, however far you are. A tight catch is shown as Tight Catch, never hidden.",
                    selected = settings.switchMode == SwitchMode.FIXED,
                    onClick = { onSwitchMode(SwitchMode.FIXED) },
                )
                ModeRow(
                    title = "Walking time + threshold",
                    detail = "The threshold is a spare buffer on top of your reach time. Far from the station the switch happens earlier.",
                    selected = settings.switchMode == SwitchMode.WALK_PLUS_BUFFER,
                    onClick = { onSwitchMode(SwitchMode.WALK_PLUS_BUFFER) },
                )
            }
        }

        item {
            AppCard {
                SectionLabel("INTERCHANGE WALK AT MAJESTIC")
                Spacer(Modifier.height(6.dp))
                Text(
                    "Time allowed to walk between the Purple and Green platforms, used when a trip changes lines.",
                    fontSize = 14.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(RouteEtaEngine.MIN_TRANSFER_BUFFER_SECONDS, RouteEtaEngine.DEFAULT_TRANSFER_BUFFER_SECONDS, RouteEtaEngine.MAX_TRANSFER_BUFFER_SECONDS)
                        .forEach { seconds ->
                            FilterChip(
                                selected = settings.transferBufferSeconds == seconds,
                                onClick = { onTransferBuffer(seconds) },
                                label = { Text(secondsText(seconds), fontWeight = FontWeight.Bold) },
                            )
                        }
                }
            }
        }

        if (settings.stationOverrides.isNotEmpty()) {
            item {
                AppCard {
                    SectionLabel("STATION-SPECIFIC THRESHOLDS")
                    Text(
                        "Set by applying a suggestion from History. These replace the general threshold at that station.",
                        fontSize = 14.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 6.dp, bottom = 6.dp),
                    )
                    settings.stationOverrides.entries.sortedBy { it.key }.forEach { (code, seconds) ->
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                "${state.network.station(code)?.name ?: code}: ${seconds}s",
                                fontSize = 16.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(onClick = { onClearOverride(code) }) { Text("RESET", fontWeight = FontWeight.Bold) }
                        }
                    }
                }
            }
        }

        item {
            Text(
                "Namma Metro Pulse v2 works offline. Train times follow the typical BMRCL pattern and are not live. " +
                    "Station positions © OpenStreetMap contributors. Timetable: BMRCL, via bmrcl-gtfs (ODbL).",
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun ModeRow(title: String, detail: String, selected: Boolean, onClick: () -> Unit) {
    androidx.compose.material3.Surface(
        onClick = onClick,
        shape = androidx.compose.foundation.shape.RoundedCornerShape(16.dp),
        color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
    ) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            androidx.compose.material3.RadioButton(selected = selected, onClick = onClick)
            Column(Modifier.weight(1f)) {
                Text(title, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                Text(detail, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

private fun snap(value: Float): Int {
    val step = SwitchPolicy.STEP_SECONDS
    val snapped = (value / step).roundToInt() * step
    return SwitchPolicy.clamp(snapped)
}

private fun secondsText(seconds: Int): String = "${seconds / 60}:${(seconds % 60).toString().padStart(2, '0')} (${seconds}s)"
