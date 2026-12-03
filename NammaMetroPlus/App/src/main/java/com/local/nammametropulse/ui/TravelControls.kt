package com.local.nammametropulse.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.local.nammametropulse.domain.TravelMode
import com.local.nammametropulse.domain.WalkingEstimator
import kotlin.math.roundToInt

/** Quick selector: Walk (4.5 km/h), Fast Walk/Run (8 km/h), Vehicle/Auto/Bike (25 km/h). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TravelModeChips(selected: TravelMode, onSelect: (TravelMode) -> Unit, modifier: Modifier = Modifier) {
    FlowRow(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        TravelMode.entries.forEach { mode ->
            FilterChip(
                selected = mode == selected,
                onClick = { onSelect(mode) },
                label = { Text(mode.label, fontWeight = FontWeight.Bold, fontSize = 14.sp) },
            )
        }
    }
}

/** How long security and the gate take: 0, 30, 60 or 90 seconds. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GateBufferChips(selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    FlowRow(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        WalkingEstimator.GATE_BUFFER_OPTIONS_SECONDS.forEach { seconds ->
            FilterChip(
                selected = seconds == selected,
                onClick = { onSelect(seconds) },
                label = { Text("${seconds}s", fontWeight = FontWeight.Bold) },
            )
        }
    }
}

/** Travel mode, live speed note and gate buffer in one card (Trains tab). */
@Composable
fun TravelCard(
    travelMode: TravelMode,
    gateBufferSeconds: Int,
    liveSpeedMetersPerSecond: Double?,
    onTravelMode: (TravelMode) -> Unit,
    onGateBuffer: (Int) -> Unit,
) {
    AppCard {
        SectionLabel("HOW ARE YOU TRAVELLING?")
        Spacer(Modifier.height(8.dp))
        TravelModeChips(travelMode, onTravelMode)
        Text(
            text = if (liveSpeedMetersPerSecond != null) {
                "Moving at ${(liveSpeedMetersPerSecond * 3.6).roundToInt()} km/h: the live GPS speed is used for the ETA."
            } else {
                "When GPS shows you moving faster than 3 m/s (11 km/h), that live speed is used instead."
            },
            fontSize = 13.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 8.dp),
        )
        Spacer(Modifier.height(14.dp))
        SectionLabel("GATE AND SECURITY BUFFER")
        Spacer(Modifier.height(8.dp))
        GateBufferChips(gateBufferSeconds, onGateBuffer)
    }
}
