package com.nutrigap.UI.History

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.nutrigap.Data.DaySummary
import com.nutrigap.Data.NutriGapRepository
import com.nutrigap.Domain.CalorieStatus
import com.nutrigap.UI.PaperCard
import com.nutrigap.UI.SectionTitle
import com.nutrigap.UI.StatBlock
import com.nutrigap.UI.StatusBadge
import com.nutrigap.UI.Theme.Paper
import com.nutrigap.UI.Theme.PaperDimens
import com.nutrigap.UI.Theme.PaperShapes
import com.nutrigap.UI.formatDayName
import com.nutrigap.UI.formatKcal
import com.nutrigap.UI.formatProtein
import com.nutrigap.UI.formatShortDate
import com.nutrigap.UI.statusColors
import java.time.LocalDate
import kotlin.math.roundToInt

private const val WEEK_DAYS = 7

@Composable
fun HistoryScreen(
    summaries: List<DaySummary>,
    calorieTarget: Int,
    proteinTarget: Int,
    onBack: () -> Unit,
    onOpenDay: (Long) -> Unit
) {
    val today = LocalDate.now()
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding(),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Paper.ink)
                }
                Column {
                    Text("History", style = MaterialTheme.typography.headlineLarge, color = Paper.ink)
                    Text(
                        "Last ${NutriGapRepository.RETENTION_DAYS} days, stored on this phone",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Paper.inkSoft
                    )
                }
            }
        }

        item { WeeklySummaryCard(summaries, today, calorieTarget, proteinTarget) }

        item { SectionTitle("Daily Log") }

        // Show the last week even on days with nothing logged, so missed meals can be added.
        val recentEmpty = (0 until WEEK_DAYS).map { today.minusDays(it.toLong()).toEpochDay() }
            .filter { day -> summaries.none { it.dayEpoch == day } }
            .map { DaySummary(it, 0, 0.0, 0) }
        val days = (summaries + recentEmpty).sortedByDescending { it.dayEpoch }

        if (days.isEmpty()) {
            item {
                PaperCard(modifier = Modifier.fillMaxWidth(), shape = PaperShapes.item) {
                    Text(
                        "No meals logged yet. Your days will appear here.",
                        style = MaterialTheme.typography.bodyLarge,
                        color = Paper.inkSoft,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        } else {
            items(days, key = { it.dayEpoch }) { summary ->
                DateCard(summary, calorieTarget, today, onClick = { onOpenDay(summary.dayEpoch) })
            }
        }
        item { Spacer(Modifier.height(12.dp)) }
    }
}

@Composable
private fun WeeklySummaryCard(
    summaries: List<DaySummary>,
    today: LocalDate,
    calorieTarget: Int,
    proteinTarget: Int
) {
    val weekStart = today.minusDays((WEEK_DAYS - 1).toLong()).toEpochDay()
    val byDay = summaries.associateBy { it.dayEpoch }
    val week = summaries.filter { it.dayEpoch >= weekStart }
    val loggedDays = week.size
    val avgKcal = if (loggedDays > 0) week.sumOf { it.calories } / loggedDays else 0
    val avgProtein = if (loggedDays > 0) week.sumOf { it.protein } / loggedDays else 0.0
    val avgMeals = if (loggedDays > 0) week.sumOf { it.mealCount }.toDouble() / loggedDays else 0.0
    val onTargetDays = week.count { CalorieStatus.from(it.calories, calorieTarget) != CalorieStatus.OVER }

    PaperCard(modifier = Modifier.fillMaxWidth()) {
        Text("This Week", style = MaterialTheme.typography.headlineSmall, color = Paper.ink)
        Text("$loggedDays of 7 days logged", style = MaterialTheme.typography.bodyMedium, color = Paper.inkSoft)
        Spacer(Modifier.height(12.dp))
        Row {
            StatBlock("Avg kcal", formatKcal(avgKcal), Modifier.weight(1f), statusColors(CalorieStatus.from(avgKcal, calorieTarget)).first)
            StatBlock("Avg protein", "${avgProtein.roundToInt()} / $proteinTarget g", Modifier.weight(1f), Paper.slateBlue)
        }
        Spacer(Modifier.height(10.dp))
        Row {
            StatBlock("Within limit", "$onTargetDays days", Modifier.weight(1f), Paper.forestGreen)
            StatBlock("Meals / day", String.format(java.util.Locale.ENGLISH, "%.1f", avgMeals), Modifier.weight(1f))
        }
        Spacer(Modifier.height(16.dp))

        // Seven mini bars, oldest on the left, scaled to 130 % of the target.
        val scaleMax = (calorieTarget * 1.3f).coerceAtLeast(1f)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(90.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.Bottom
        ) {
            for (offset in (WEEK_DAYS - 1) downTo 0) {
                val date = today.minusDays(offset.toLong())
                val summary = byDay[date.toEpochDay()]
                val kcal = summary?.calories ?: 0
                val color = statusColors(CalorieStatus.from(kcal, calorieTarget)).first
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Bottom
                ) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        contentAlignment = Alignment.BottomCenter
                    ) {
                        val fraction = (kcal / scaleMax).coerceIn(0f, 1f)
                        if (fraction > 0f) {
                            Box(
                                Modifier
                                    .fillMaxWidth()
                                    .fillMaxHeight(fraction)
                                    .background(color, PaperShapes.chip)
                                    .border(PaperDimens.border, Paper.ink, PaperShapes.chip)
                            )
                        } else {
                            Box(
                                Modifier
                                    .fillMaxWidth()
                                    .height(4.dp)
                                    .background(Paper.inkFaint, PaperShapes.pill)
                            )
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        formatDayName(date).take(2),
                        style = MaterialTheme.typography.labelMedium,
                        color = if (offset == 0) Paper.ink else Paper.inkSoft
                    )
                }
            }
        }
    }
}

@Composable
private fun DateCard(summary: DaySummary, calorieTarget: Int, today: LocalDate, onClick: () -> Unit) {
    val date = LocalDate.ofEpochDay(summary.dayEpoch)
    val status = CalorieStatus.from(summary.calories, calorieTarget)
    val dayLabel = when (date) {
        today -> "Today"
        today.minusDays(1) -> "Yesterday"
        else -> formatDayName(date)
    }
    PaperCard(
        modifier = Modifier.fillMaxWidth(),
        onClick = onClick,
        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 14.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    if (summary.mealCount == 0) "${formatShortDate(date)} • Nothing logged"
                    else "${formatShortDate(date)} • ${formatKcal(summary.calories)} kcal • ${summary.mealCount} meals",
                    style = MaterialTheme.typography.titleMedium,
                    color = Paper.ink
                )
                Text(
                    if (summary.mealCount == 0) "$dayLabel · tap to add food" else "$dayLabel · ${formatProtein(summary.protein)} protein",
                    style = MaterialTheme.typography.bodyMedium,
                    color = Paper.inkSoft
                )
            }
            if (summary.mealCount > 0) StatusBadge(status)
        }
    }
}
