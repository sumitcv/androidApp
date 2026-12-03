package com.local.nammametropulse.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.local.nammametropulse.domain.CommuteAttempt
import com.local.nammametropulse.domain.StationInsight
import com.local.nammametropulse.domain.ThresholdSuggestion
import com.local.nammametropulse.domain.BENGALURU_ZONE
import java.time.Instant
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

private val ATTEMPT_TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("d MMM, h:mm a", Locale.ENGLISH)
private const val RECENT_LIMIT = 30

/** Catch rate per station, smart threshold suggestions and the list of recent attempts. */
@Composable
fun HistoryScreen(
    state: MainUiState,
    onApplySuggestion: (ThresholdSuggestion) -> Unit,
    onClearHistory: () -> Unit,
) {
    val history = state.history
    var isClearDialogOpen by remember { mutableStateOf(false) }

    LazyColumn(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Text("History & Insights", fontSize = 26.sp, fontWeight = FontWeight.Black, color = MaterialTheme.colorScheme.primary)
            Text("Stored only on this phone", fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        state.notice?.let { text -> item { Tag(text, MaterialTheme.colorScheme.secondary, MaterialTheme.colorScheme.onSecondary) } }

        if (history.attempts.isEmpty()) {
            item {
                AppCard {
                    Text("No attempts yet", fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Start a countdown, then tap Caught the Train or Missed It. After a few GPS-verified trips this page shows " +
                            "your catch rate and suggests a better switch threshold for each station.",
                        fontSize = 15.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            return@LazyColumn
        }

        item { SummaryCard(history.attempts) }

        if (history.suggestions.isNotEmpty()) {
            item { SectionLabel("SUGGESTIONS") }
            items(history.suggestions, key = { "suggestion_${it.stationCode}" }) { suggestion ->
                SuggestionCard(suggestion, onApply = { onApplySuggestion(suggestion) })
            }
        }

        item { SectionLabel("CATCH RATE BY STATION") }
        items(history.insights, key = { "insight_${it.stationCode}" }) { insight -> InsightRow(insight) }

        item { SectionLabel("RECENT ATTEMPTS") }
        items(history.attempts.take(RECENT_LIMIT), key = { "attempt_${it.id}" }) { attempt -> AttemptRow(attempt) }

        item {
            OutlinedButton(onClick = { isClearDialogOpen = true }, shape = RoundedCornerShape(14.dp)) {
                Text("Clear history", fontWeight = FontWeight.Bold)
            }
        }
    }

    if (isClearDialogOpen) {
        AlertDialog(
            onDismissRequest = { isClearDialogOpen = false },
            title = { Text("Clear all history?") },
            text = { Text("This removes every attempt from this phone. Saved routes and settings stay. It cannot be undone.") },
            confirmButton = {
                TextButton(onClick = { onClearHistory(); isClearDialogOpen = false }) { Text("CLEAR", fontWeight = FontWeight.Bold) }
            },
            dismissButton = { TextButton(onClick = { isClearDialogOpen = false }) { Text("KEEP") } },
        )
    }
}

@Composable
private fun SummaryCard(attempts: List<CommuteAttempt>) {
    val caught = attempts.count { it.caughtTrain }
    val verified = attempts.count { it.gpsVerified }
    AppCard {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Stat("${attempts.size}", "attempts")
            Stat("${(caught * 100.0 / attempts.size).roundToInt()}%", "caught")
            Stat("$verified", "GPS-verified")
        }
    }
}

@Composable
private fun Stat(value: String, label: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, fontSize = 32.sp, fontWeight = FontWeight.Black, color = MaterialTheme.colorScheme.primary)
        Text(label, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun SuggestionCard(suggestion: ThresholdSuggestion, onApply: () -> Unit) {
    AppCard {
        Text(suggestion.reason, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(6.dp))
        Text(
            "Threshold at ${suggestion.stationName}: ${suggestion.currentThresholdSec}s → ${suggestion.suggestedThresholdSec}s",
            fontSize = 14.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(10.dp))
        Button(onClick = onApply, shape = RoundedCornerShape(14.dp)) {
            Text("Apply ${suggestion.suggestedThresholdSec}s at ${suggestion.stationName}", fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun InsightRow(insight: StationInsight) {
    AppCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(insight.stationName, fontSize = 17.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            Text("${(insight.successRate * 100).roundToInt()}%", fontSize = 20.sp, fontWeight = FontWeight.Black)
        }
        Spacer(Modifier.height(8.dp))
        LinearProgressIndicator(
            progress = { insight.successRate.toFloat() },
            modifier = Modifier.fillMaxWidth().height(8.dp),
            color = if (insight.successRate >= 0.8) NammaGreen else Color(0xFFFFB300),
            trackColor = MaterialTheme.colorScheme.surfaceVariant,
        )
        Text(
            "${insight.caught} of ${insight.attempts} trains caught · ${insight.verifiedAttempts} GPS-verified",
            fontSize = 13.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 6.dp),
        )
    }
}

@Composable
private fun AttemptRow(attempt: CommuteAttempt) {
    val whenText = ATTEMPT_TIME.format(Instant.ofEpochMilli(attempt.timestampMillis).atZone(BENGALURU_ZONE))
    val delta = attempt.actualDeltaSec
    val deltaText = when {
        delta >= 0 -> "${delta}s before the train"
        else -> "${abs(delta)}s after the train"
    }
    Row(
        Modifier.fillMaxWidth().padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(attempt.stationName, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            Text("$whenText · threshold ${attempt.configuredThresholdSec}s · $deltaText", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Tag(if (attempt.caughtTrain) "Caught" else "Missed", if (attempt.caughtTrain) NammaGreen else Color(0xFF5F5A66))
        Spacer(Modifier.width(6.dp))
        Tag(
            if (attempt.gpsVerified) "GPS" else "Manual",
            if (attempt.gpsVerified) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
            if (attempt.gpsVerified) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
