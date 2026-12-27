package com.local.nammametropulse.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AssistChip
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.local.nammametropulse.domain.CatchabilityCalculator
import com.local.nammametropulse.domain.StationOffsets
import com.local.nammametropulse.domain.TravelMode
import com.local.nammametropulse.service.PreBoardingState
import com.local.nammametropulse.util.formatClock
import com.local.nammametropulse.util.formatCountdown
import com.local.nammametropulse.util.formatDistance
import com.local.nammametropulse.util.formatMinutes
import com.local.nammametropulse.util.formatOffset

/** Large countdown, arrival feedback and the "Caught the Train" / "Missed It" buttons. */
@Composable
fun PreBoardingScreen(
    state: MainUiState,
    onFeedback: (Boolean) -> Unit,
    onCaught: () -> Unit,
    onMissed: () -> Unit,
    onStop: () -> Unit,
    onLock: (Boolean) -> Unit,
    onSwitchNext: () -> Unit,
    onTravelMode: (TravelMode) -> Unit,
    onNudge: (Int) -> Unit,
    onResetOffset: () -> Unit,
    onSaveOffset: () -> Unit,
) {
    val commute = state.commute
    val pre = commute.preBoarding ?: return
    val plan = pre.plan
    val haptics = LocalHapticFeedback.current
    val color = lineColor(plan.stop.line)

    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item { MessageBanner(commute.message) }
            item { CountdownCard(pre, color, onNudge, onResetOffset, onSaveOffset) }
            if (!pre.isTimerEnded && (plan.assessment.target != null)) {
                item { StatusBanner(plan.assessment.status, large = true) }
            }
            if (!pre.isTimerEnded) {
                item { ControlsCard(pre, state.settings.travelMode, onLock, onSwitchNext, onTravelMode) }
            }
            item { DetailsCard(pre, state) }
            if (pre.showFeedbackCard) {
                item { FeedbackCard(pre.reachedBeforeTimer, onFeedback) }
            }
        }

        Surface(color = MaterialTheme.colorScheme.surface, shadowElevation = 10.dp) {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Button(
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            onCaught()
                        },
                        modifier = Modifier.weight(1.6f).height(70.dp),
                        shape = RoundedCornerShape(22.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = NammaGreen, contentColor = Color.White),
                    ) { Text("Caught the Train", fontSize = 19.sp, fontWeight = FontWeight.Black, textAlign = TextAlign.Center) }
                    OutlinedButton(
                        onClick = onMissed,
                        modifier = Modifier.weight(1f).height(70.dp),
                        shape = RoundedCornerShape(22.dp),
                    ) { Text("Missed It", fontSize = 17.sp, fontWeight = FontWeight.Bold) }
                }
                TextButton(onClick = onStop, modifier = Modifier.fillMaxWidth()) {
                    Text("Stop countdown", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun CountdownCard(pre: PreBoardingState, color: Color, onNudge: (Int) -> Unit, onResetOffset: () -> Unit, onSaveOffset: () -> Unit) {
    val plan = pre.plan
    val seconds = pre.secondsToTarget
    AppCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            LineBadge(plan.stop.line)
            Spacer(Modifier.height(0.dp))
            Text(
                "  to ${pre.trainDestination}",
                fontSize = 16.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.height(6.dp))
        Text(plan.station.name, fontSize = 24.sp, fontWeight = FontWeight.Black)
        Spacer(Modifier.height(8.dp))
        Text(
            text = when {
                pre.isTimerEnded -> "00:00"
                seconds != null -> formatCountdown(seconds)
                else -> "--:--"
            },
            fontSize = 92.sp,
            fontWeight = FontWeight.Black,
            color = color,
            style = TabularFigures,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
        Text(
            text = when {
                pre.isTimerEnded -> "The train has reached the station."
                pre.targetTime != null -> "Your train arrives at ${formatClock(pre.targetTime)}"
                else -> "No train can be reached in time."
            },
            fontSize = 17.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
        NudgeControls(pre, onNudge, onResetOffset, onSaveOffset)
    }
}

@Composable
private fun DetailsCard(pre: PreBoardingState, state: MainUiState) {
    val plan = pre.plan
    AppCard {
        SectionLabel("DETAILS")
        Spacer(Modifier.height(8.dp))
        val distance = plan.distanceMeters
        DetailLine(
            "Walk",
            if (distance != null) "${formatDistance(distance)} · about ${formatMinutes(plan.walkSeconds)}" else "No GPS: about ${formatMinutes(plan.walkSeconds)} to the platform",
        )
        val policy = plan.policy
        val cutoff = policy.cutoffSeconds(plan.walkSeconds).toInt()
        DetailLine(
            "Speed used",
            if (pre.isLiveSpeed) "Live GPS ${(plan.speedMetersPerSecond * 3.6).toInt()} km/h" else "${state.settings.travelMode.label} (selected)",
        )
        DetailLine("Gate and security", "${plan.gateBufferSeconds}s")
        DetailLine(
            "Auto-switch to next train",
            if (pre.isLocked) "Off: locked on this train" else if (cutoff <= 0) "Never (only at 00:00)" else "below ${formatCountdown(cutoff.toLong())}",
        )
        plan.assessment.following?.let { following ->
            val inSeconds = CatchabilityCalculator.secondsUntil(plan.computedAt, following.time)
            DetailLine("Following train", "${formatClock(following.time)} · in ${formatCountdown(inSeconds)}")
        }
        DetailLine("Location", if (pre.hasLiveLocation) "Live GPS" else "Waiting for GPS")
        pre.plannedDestinationCode?.let { code ->
            state.network.station(code)?.let { DetailLine("Planned destination", it.name) }
        }
    }
}

@Composable
private fun DetailLine(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.Top) {
        Text(label, modifier = Modifier.weight(1f), fontSize = 15.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, modifier = Modifier.weight(1.3f), fontSize = 15.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.End)
    }
}

/** Shown when the timer finishes or the commuter is in the station zone. Quiet by design: two buttons, no pop-up. */
@Composable
private fun FeedbackCard(answer: Boolean?, onAnswer: (Boolean) -> Unit) {
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(18.dp)) {
            SectionLabel("QUICK CHECK")
            Spacer(Modifier.height(6.dp))
            Text("Did you reach the platform before the timer ended?", fontSize = 19.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                AnswerButton("Yes", selected = answer == true, modifier = Modifier.weight(1f)) { onAnswer(true) }
                AnswerButton("No", selected = answer == false, modifier = Modifier.weight(1f)) { onAnswer(false) }
            }
            if (answer != null) {
                Text(
                    text = "Noted. Now tap Caught the Train or Missed It below.",
                    fontSize = 14.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 10.dp),
                )
            }
        }
    }
}

@Composable
private fun AnswerButton(label: String, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    if (selected) {
        Button(onClick = onClick, modifier = modifier.height(52.dp), shape = shape) { Text(label, fontWeight = FontWeight.Bold, fontSize = 17.sp) }
    } else {
        OutlinedButton(onClick = onClick, modifier = modifier.height(52.dp), shape = shape) { Text(label, fontWeight = FontWeight.Bold, fontSize = 17.sp) }
    }
}

/** Lock the countdown on this train, switch to the next one by hand, and pick how you are travelling. */
@Composable
private fun ControlsCard(
    pre: PreBoardingState,
    travelMode: TravelMode,
    onLock: (Boolean) -> Unit,
    onSwitchNext: () -> Unit,
    onTravelMode: (TravelMode) -> Unit,
) {
    val gap = pre.plan.assessment.switchGapSeconds
    AppCard {
        SectionLabel("YOU DECIDE")
        Spacer(Modifier.height(8.dp))
        val shape = RoundedCornerShape(16.dp)
        if (pre.isLocked) {
            Button(onClick = { onLock(false) }, modifier = Modifier.fillMaxWidth().height(52.dp), shape = shape) {
                Text("🔒 Locked on this train · tap to unlock", fontWeight = FontWeight.Bold, fontSize = 16.sp)
            }
        } else {
            OutlinedButton(onClick = { onLock(true) }, modifier = Modifier.fillMaxWidth().height(52.dp), shape = shape) {
                Text("🔓 Lock Current Train", fontWeight = FontWeight.Bold, fontSize = 16.sp)
            }
        }
        Text(
            text = if (pre.isLocked) "The countdown stays on this train whatever the distance or speed says." else
                "Lock it if you are taking a vehicle, a shortcut, or running.",
            fontSize = 13.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 6.dp, bottom = 10.dp),
        )
        AssistChip(
            onClick = onSwitchNext,
            enabled = pre.canSwitchNext,
            label = {
                Text(
                    text = if (gap != null) "Switch to Next Train (+${formatCountdown(gap)})" else "Switch to Next Train",
                    fontWeight = FontWeight.Bold,
                )
            },
        )
        Spacer(Modifier.height(12.dp))
        TravelModeChips(travelMode, onTravelMode)
    }
}

/**
 * Fine-tuning under the countdown: -30s, -10s, +10s, +30s move the target time. Minus means the train comes sooner,
 * plus means later. The pill shows the adjustment in force, and one tap saves it for this station and direction.
 */
@Composable
private fun NudgeControls(pre: PreBoardingState, onNudge: (Int) -> Unit, onReset: () -> Unit, onSave: () -> Unit) {
    val haptics = LocalHapticFeedback.current
    val name = pre.plan.station.name
    val towards = pre.plan.destination
    Column(Modifier.fillMaxWidth().padding(top = 14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StationOffsets.NUDGE_STEPS_SECONDS.forEach { step ->
                FilledTonalButton(
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onNudge(step)
                    },
                    modifier = Modifier.weight(1f).height(48.dp),
                    shape = RoundedCornerShape(14.dp),
                    contentPadding = PaddingValues(0.dp),
                ) {
                    Text(if (step > 0) "+${step}s" else "${step}s", fontWeight = FontWeight.Black, fontSize = 16.sp)
                }
            }
        }
        Text(
            text = "Minus: train comes sooner · Plus: train comes later",
            fontSize = 12.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 4.dp),
        )

        if (pre.offsetSeconds != 0) {
            Spacer(Modifier.height(8.dp))
            Surface(
                onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    onReset()
                },
                shape = RoundedCornerShape(50),
                color = MaterialTheme.colorScheme.secondaryContainer,
            ) {
                Row(Modifier.padding(horizontal = 14.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "Adjusted: ${formatOffset(pre.offsetSeconds)}",
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                    Text(
                        "   ↺ Reset",
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                }
            }
        }

        when {
            pre.offsetSeconds != 0 && pre.hasUnsavedOffset -> {
                Spacer(Modifier.height(6.dp))
                AssistChip(
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        onSave()
                    },
                    label = { Text("Save offset for $name ($towards)", fontWeight = FontWeight.Bold) },
                )
            }
            pre.offsetSeconds == 0 && pre.savedOffsetSeconds != 0 -> {
                Spacer(Modifier.height(6.dp))
                AssistChip(
                    onClick = onSave,
                    label = { Text("Clear saved offset (${formatOffset(pre.savedOffsetSeconds)}) for $name ($towards)", fontWeight = FontWeight.Bold) },
                )
            }
            pre.offsetSeconds != 0 -> {
                Text(
                    text = "Saved for $name ($towards): used automatically next time.",
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }
        }
    }
}
