package com.local.nammametropulse.ui

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.local.nammametropulse.domain.StopKind
import com.local.nammametropulse.domain.StopProgress
import com.local.nammametropulse.domain.StopState
import com.local.nammametropulse.service.CommutePhase
import com.local.nammametropulse.service.JourneyState
import com.local.nammametropulse.util.formatClock
import com.local.nammametropulse.util.formatCountdown

private val NextGreen = Color(0xFF2E7D32)

/** Total-journey countdown and the live station timeline (passed, current, next, upcoming). */
@Composable
fun JourneyScreen(state: MainUiState, onFinish: () -> Unit, onStop: () -> Unit) {
    val commute = state.commute
    val journey = commute.journey ?: return
    val progress = journey.progress
    val isArrived = commute.phase == CommutePhase.ARRIVED
    val listState = rememberLazyListState()

    // Keep the current station near the top as the train moves.
    LaunchedEffect(progress.currentIndex) {
        listState.animateScrollToItem((progress.currentIndex - 1).coerceAtLeast(0))
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            MessageBanner(commute.message)
            EtaCard(journey, isArrived)
            if (!isArrived) {
                if (progress.isInterchangeAlertDue) InterchangeBanner(journey)
                GpsChip(journey.isGpsLost)
            }
        }

        LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
        ) {
            itemsIndexed(progress.stops, key = { index, item -> "${index}_${item.stop.station.code}" }) { index, item ->
                TimelineRow(item, isFirst = index == 0, isLast = index == progress.stops.lastIndex, journey = journey)
            }
        }

        Surface(color = MaterialTheme.colorScheme.surface, shadowElevation = 10.dp) {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
                if (isArrived) {
                    Button(onClick = onFinish, modifier = Modifier.fillMaxWidth().height(60.dp), shape = RoundedCornerShape(20.dp)) {
                        Text("Done", fontSize = 20.sp, fontWeight = FontWeight.Black)
                    }
                } else {
                    TextButton(onClick = onStop, modifier = Modifier.fillMaxWidth()) { Text("End journey tracking", fontWeight = FontWeight.Bold) }
                }
            }
        }
    }
}

@Composable
private fun EtaCard(journey: JourneyState, isArrived: Boolean) {
    val progress = journey.progress
    val destination = journey.timeline.stops.last()
    AppCard {
        SectionLabel(if (isArrived) "JOURNEY COMPLETE" else "ARRIVING AT")
        Text(destination.station.name, fontSize = 24.sp, fontWeight = FontWeight.Black)
        if (isArrived) {
            Text("You have arrived.", fontSize = 18.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            Text(
                text = formatCountdown(progress.secondsToDestination),
                fontSize = 54.sp,
                fontWeight = FontWeight.Black,
                color = MaterialTheme.colorScheme.primary,
                style = TabularFigures,
            )
            Text(
                text = "ETA ${formatClock(progress.stops.last().effectiveArrival)} · ${journey.timeline.route.stationCount} stops" +
                    if (journey.timeline.route.isCrossLine) " · change at ${journey.timeline.route.interchange?.name?.substringBefore(" (")}" else "",
                fontSize = 15.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun InterchangeBanner(journey: JourneyState) {
    val index = journey.timeline.interchangeIndex
    if (index < 0) return
    val stop = journey.progress.stops[index]
    val transfer = stop.stop.transfer ?: return
    val atInterchange = journey.progress.currentIndex >= index
    Surface(shape = RoundedCornerShape(18.dp), color = Color(0xFFFFE0B2), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp)) {
            Text(
                text = if (atInterchange) "Change here: ${transfer.toLine.displayName} towards ${transfer.toTowards}" else "Change trains soon at ${stop.stop.station.name.substringBefore(" (")}",
                color = Color(0xFF4A2800),
                fontWeight = FontWeight.Black,
                fontSize = 17.sp,
            )
            Text(
                text = if (atInterchange) "Walk about ${formatCountdown(transfer.bufferSeconds.toLong())}; the next train leaves ${formatClock(transfer.nextTrainDeparture)}."
                else "Interchange in ${formatCountdown(stop.secondsToArrival)}. Get ready to move to the ${transfer.toLine.displayName} platform.",
                color = Color(0xFF4A2800),
                fontSize = 14.sp,
            )
        }
    }
}

@Composable
private fun GpsChip(isGpsLost: Boolean) {
    Tag(
        text = if (isGpsLost) "Underground: timing follows the schedule until GPS returns" else "GPS locked: times are aligned with your position",
        background = if (isGpsLost) Color(0xFF5F5A66) else MaterialTheme.colorScheme.secondary,
        content = Color.White,
    )
}

// ---- timeline ----------------------------------------------------------------------------------

@Composable
private fun TimelineRow(item: StopProgress, isFirst: Boolean, isLast: Boolean, journey: JourneyState) {
    val stop = item.stop
    val color = lineColor(stop.line)
    val passed = item.state == StopState.PASSED
    Row(Modifier.fillMaxWidth().height(androidx.compose.foundation.layout.IntrinsicSize.Min)) {
        // Rail: a line through the node, coloured once the train has gone past.
        Box(Modifier.width(44.dp).fillMaxHeight(), contentAlignment = Alignment.TopCenter) {
            Box(
                Modifier
                    .width(4.dp)
                    .fillMaxHeight()
                    .alpha(if (isFirst || isLast) 0.0f else 1f)
                    .background(if (passed) MaterialTheme.colorScheme.outlineVariant else color),
            )
            if (isFirst || isLast) {
                Box(
                    Modifier
                        .width(4.dp)
                        .fillMaxHeight(0.5f)
                        .align(if (isFirst) Alignment.BottomCenter else Alignment.TopCenter)
                        .background(if (passed) MaterialTheme.colorScheme.outlineVariant else color),
                )
            }
            Node(item.state, color, Modifier.padding(top = 18.dp))
        }
        Spacer(Modifier.width(8.dp))
        Box(Modifier.weight(1f).padding(vertical = 5.dp)) { StopCard(item, journey) }
    }
}

@Composable
private fun Node(state: StopState, color: Color, modifier: Modifier) {
    when (state) {
        StopState.PASSED -> Box(
            modifier.size(22.dp).clip(CircleShape).background(MaterialTheme.colorScheme.outlineVariant),
            contentAlignment = Alignment.Center,
        ) { Text("✓", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, fontWeight = FontWeight.Black) }

        StopState.CURRENT -> {
            val pulse = rememberInfiniteTransition(label = "pulse")
            val scale by pulse.animateFloat(0.8f, 1.35f, infiniteRepeatable(tween(800), RepeatMode.Reverse), label = "scale")
            val glow by pulse.animateFloat(0.25f, 0.9f, infiniteRepeatable(tween(800), RepeatMode.Reverse), label = "glow")
            Box(modifier.size(30.dp), contentAlignment = Alignment.Center) {
                Box(Modifier.size(30.dp).scale(scale).alpha(glow).clip(CircleShape).background(color))
                Box(Modifier.size(16.dp).clip(CircleShape).background(color))
            }
        }

        StopState.NEXT -> Box(modifier.size(24.dp).clip(CircleShape).background(NextGreen))
        StopState.UPCOMING -> Box(modifier.size(16.dp).clip(CircleShape).background(color.copy(alpha = 0.55f)))
    }
}

@Composable
private fun StopCard(item: StopProgress, journey: JourneyState) {
    val stop = item.stop
    val name = stop.station.name
    when (item.state) {
        StopState.PASSED -> Row(Modifier.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(name, fontSize = 17.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
            Text("Passed", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }

        StopState.CURRENT -> Surface(
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.primaryContainer,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(Modifier.padding(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(name, fontSize = 20.sp, fontWeight = FontWeight.Black, modifier = Modifier.weight(1f), color = MaterialTheme.colorScheme.onPrimaryContainer)
                    Tag("Current", lineColor(stop.line))
                }
                Text(
                    text = if (journey.progress.isTrainAtStation) "Train is at this station" else "Left this station, between stations",
                    fontSize = 14.sp,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                )
                if (stop.kind == StopKind.INTERCHANGE) TransferText(stop)
            }
        }

        StopState.NEXT -> Surface(shape = RoundedCornerShape(18.dp), color = NextGreen, modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(name, fontSize = 20.sp, fontWeight = FontWeight.Black, color = Color.White, modifier = Modifier.weight(1f))
                    Text(
                        "Next • in ${formatCountdown(item.secondsToArrival)}",
                        color = Color.White,
                        fontWeight = FontWeight.Black,
                        fontSize = 17.sp,
                        style = TabularFigures,
                        textAlign = TextAlign.End,
                    )
                }
                if (stop.kind == StopKind.INTERCHANGE) TransferText(stop, Color.White)
                if (stop.kind == StopKind.DESTINATION) Text("Your destination", color = Color.White, fontSize = 14.sp)
            }
        }

        StopState.UPCOMING -> Column(Modifier.padding(vertical = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(name, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                Text(
                    "in ${formatCountdown(item.secondsToArrival)}",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    style = TabularFigures,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            if (stop.kind == StopKind.INTERCHANGE) TransferText(stop, MaterialTheme.colorScheme.onSurfaceVariant)
            if (stop.kind == StopKind.DESTINATION) {
                Text("Destination · ${formatClock(item.effectiveArrival)}", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun TransferText(stop: com.local.nammametropulse.domain.TimelineStop, color: Color = MaterialTheme.colorScheme.onPrimaryContainer) {
    val transfer = stop.transfer ?: return
    Column(Modifier.padding(top = 6.dp)) {
        Text(
            text = "Change to ${transfer.toLine.displayName} towards ${transfer.toTowards}",
            color = color,
            fontWeight = FontWeight.Bold,
            fontSize = 15.sp,
        )
        Text(
            text = "Transfer walk about ${formatCountdown(transfer.bufferSeconds.toLong())}, then " +
                (if (transfer.isWaitEstimated) "an estimated wait" else "wait ${formatCountdown(transfer.waitSeconds)}") +
                ". Next train leaves ${formatClock(transfer.nextTrainDeparture)}.",
            color = color,
            fontSize = 13.sp,
        )
    }
}
