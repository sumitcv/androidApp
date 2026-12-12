package com.astrome.storagepulse

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle

private const val CHART_MAX_BARS = 14

/** History & Impact tab. */
@Composable
fun historyImpactScreen(vm: StoragePulseViewModel, modifier: Modifier = Modifier) {
    val history by vm.history.collectAsStateWithLifecycle()
    val totals by vm.totals.collectAsStateWithLifecycle()
    val palette = PulseTheme.palette
    var showClearConfirm by remember { mutableStateOf(false) }

    val newestFirst = remember(history) { history.asReversed() }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "summary") { lifetimeSummary(totals) }
        item(key = "chart") { cleanupTrendChart(history) }
        item(key = "logHeader") {
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "Cleanup log",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.textPrimary,
                    modifier = Modifier.weight(1f),
                )
                OutlinedButton(
                    onClick = { showClearConfirm = true },
                    enabled = history.isNotEmpty(),
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Icon(Icons.Default.Delete, null, modifier = Modifier.size(16.dp))
                    Text("  Clear History")
                }
            }
        }
        if (newestFirst.isEmpty()) {
            item(key = "empty") {
                pulseCard {
                    Text(
                        "No cleanups yet. Run a storage or RAM clean from the Overview tab and it will show up here.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = palette.textMuted,
                    )
                }
            }
        } else {
            items(newestFirst, key = { "log_${it.id}" }) { entry -> logRow(entry) }
        }
    }

    if (showClearConfirm) {
        AlertDialog(
            onDismissRequest = { showClearConfirm = false },
            containerColor = palette.card,
            title = { Text("Clear all history?", color = palette.textPrimary) },
            text = {
                Text(
                    "This removes the cleanup log and resets your lifetime totals. Deleted files are not affected.",
                    color = palette.textMuted,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    showClearConfirm = false
                    vm.clearHistory()
                }) { Text("Clear", color = palette.warning, fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                TextButton(onClick = { showClearConfirm = false }) { Text("Cancel", color = palette.textMuted) }
            },
        )
    }
}

@Composable
private fun lifetimeSummary(totals: LifetimeTotals) {
    val palette = PulseTheme.palette
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            summaryCard(
                label = "Files deleted",
                value = formatCount(totals.totalFiles),
                unit = "",
                accent = palette.junk,
                modifier = Modifier.weight(1f),
            )
            val freed = formatByteParts(totals.totalStorageBytes)
            summaryCard("Storage freed", freed.value, freed.unit, palette.primary, Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            val ram = formatByteParts(totals.totalRamBytes)
            summaryCard("RAM freed", ram.value, ram.unit, palette.secondary, Modifier.weight(1f))
            summaryCard("Cleanup sessions", formatCount(totals.totalSessions), "", palette.textPrimary, Modifier.weight(1f))
        }
    }
}

@Composable
private fun summaryCard(
    label: String,
    value: String,
    unit: String,
    accent: Color,
    modifier: Modifier = Modifier,
) {
    val palette = PulseTheme.palette
    pulseCard(modifier = modifier) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = palette.textMuted)
        Row(verticalAlignment = Alignment.Bottom) {
            fitText(value, 28.sp, Modifier.weight(1f, fill = false), accent)
            if (unit.isNotEmpty()) {
                Text(
                    "  $unit",
                    style = MaterialTheme.typography.labelLarge,
                    color = palette.textMuted,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.padding(bottom = 3.dp),
                )
            }
        }
    }
}

@Composable
fun cleanupTrendChart(history: List<CleanupLogEntry>) {
    val palette = PulseTheme.palette
    val recent = remember(history) { history.takeLast(CHART_MAX_BARS) }
    val maxBytes = remember(recent) { recent.maxOfOrNull { it.bytesFreed }?.coerceAtLeast(1L) ?: 1L }

    pulseCard {
        sectionHeader(
            icon = Icons.Default.BarChart,
            title = "Recent sessions",
            subtitle = if (recent.isEmpty()) "Space reclaimed per cleanup" else "Peak ${formatBytes(maxBytes)}",
        )

        if (recent.isEmpty()) {
            Box(Modifier.fillMaxWidth().height(120.dp), contentAlignment = Alignment.Center) {
                Text("Nothing to chart yet", style = MaterialTheme.typography.bodyMedium, color = palette.textMuted)
            }
        } else {
            val fractions = recent.map { entry ->
                animateFloatAsState(
                    targetValue = (entry.bytesFreed.toDouble() / maxBytes).toFloat().coerceIn(0f, 1f),
                    animationSpec = tween(700),
                    label = "trendBar",
                ).value
            }
            val barColors = recent.map { if (it.type == CleanupType.STORAGE) palette.primary else palette.secondary }

            Canvas(Modifier.fillMaxWidth().height(140.dp)) {
                val slot = size.width / CHART_MAX_BARS
                val barWidth = slot * 0.6f
                val corner = CornerRadius(6.dp.toPx())
                val minHeight = 3.dp.toPx()

                for (step in 0..2) {
                    val y = size.height * step / 2f
                    drawLine(
                        color = palette.border,
                        start = Offset(0f, y),
                        end = Offset(size.width, y),
                        strokeWidth = 1.dp.toPx(),
                    )
                }

                // Right-align so the newest session sits at the right edge.
                val offsetSlots = CHART_MAX_BARS - recent.size
                recent.indices.forEach { index ->
                    val height = (size.height * fractions[index]).coerceAtLeast(minHeight)
                    val x = (offsetSlots + index) * slot + (slot - barWidth) / 2f
                    drawRoundRect(
                        color = barColors[index],
                        topLeft = Offset(x, size.height - height),
                        size = Size(barWidth, height),
                        cornerRadius = corner,
                    )
                }
            }

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(formatShortDate(recent.first().timestampMillis), style = MaterialTheme.typography.labelSmall, color = palette.textMuted)
                Text(formatShortDate(recent.last().timestampMillis), style = MaterialTheme.typography.labelSmall, color = palette.textMuted)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                legendDot(palette.primary, "Storage", "")
                legendDot(palette.secondary, "RAM", "")
            }
        }
    }
}

@Composable
private fun logRow(entry: CleanupLogEntry) {
    val palette = PulseTheme.palette
    val isStorage = entry.type == CleanupType.STORAGE
    val accent = if (isStorage) palette.primary else palette.secondary
    pulseCard {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(
                imageVector = if (isStorage) Icons.Default.Storage else Icons.Default.Memory,
                contentDescription = null,
                tint = accent,
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(accent.copy(alpha = 0.14f))
                    .padding(8.dp),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    entry.type.label,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.textPrimary,
                )
                Text(formatTimestamp(entry.timestampMillis), style = MaterialTheme.typography.bodySmall, color = palette.textMuted)
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    formatBytes(entry.bytesFreed),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = accent,
                    textAlign = TextAlign.End,
                )
                if (isStorage) {
                    Text(
                        "${formatCount(entry.filesRemoved.toLong())} files",
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.textMuted,
                        textAlign = TextAlign.End,
                    )
                }
            }
        }
    }
}
