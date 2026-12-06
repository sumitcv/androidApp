package com.nutrigap.UI.History

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.nutrigap.Data.MealEntity
import com.nutrigap.Data.MealWithItems
import com.nutrigap.Domain.CalorieStatus
import com.nutrigap.Domain.UserProfile
import com.nutrigap.UI.GapConnector
import com.nutrigap.UI.Caption
import com.nutrigap.UI.PaperButton
import com.nutrigap.UI.MealTimelineCard
import com.nutrigap.UI.PaperCard
import com.nutrigap.UI.PaperProgressBar
import com.nutrigap.UI.SectionTitle
import com.nutrigap.UI.StatBlock
import com.nutrigap.UI.StatusBadge
import com.nutrigap.UI.Theme.Paper
import com.nutrigap.UI.formatDuration
import com.nutrigap.UI.formatKcal
import com.nutrigap.UI.formatLongDate
import com.nutrigap.UI.formatProtein
import com.nutrigap.UI.statusColors
import java.time.LocalDate

/** Only show the "since previous day" gap when it is a plausible overnight fast. */
private const val MAX_OVERNIGHT_GAP_MILLIS = 24 * 3_600_000L

@Composable
fun DayDetailScreen(
    dayEpoch: Long,
    meals: List<MealWithItems>,
    previousMeal: MealEntity?,
    profile: UserProfile,
    onBack: () -> Unit,
    onAddFood: () -> Unit,
    onEditMeal: (MealWithItems) -> Unit
) {
    val date = LocalDate.ofEpochDay(dayEpoch)
    val totalKcal = meals.sumOf { it.meal.calories }
    val totalProtein = meals.sumOf { it.meal.protein }
    val status = CalorieStatus.from(totalKcal, profile.calorieTarget)
    val gaps = meals.zipWithNext { a, b -> b.meal.timestamp - a.meal.timestamp }
    val longestGap = gaps.maxOrNull()
    val gapsMet = gaps.count { it >= profile.mealGapHours * 3_600_000L }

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
                Text(formatLongDate(date), style = MaterialTheme.typography.headlineMedium, color = Paper.ink)
            }
        }

        item {
            PaperCard(modifier = Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Total", style = MaterialTheme.typography.titleMedium, color = Paper.inkSoft)
                        Text(
                            "${formatKcal(totalKcal)} kcal",
                            style = MaterialTheme.typography.displayMedium,
                            color = statusColors(status).first
                        )
                        Text("of ${formatKcal(profile.calorieTarget)} kcal target", style = MaterialTheme.typography.bodyMedium, color = Paper.inkSoft)
                    }
                    StatusBadge(status)
                }
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Protein", style = MaterialTheme.typography.titleMedium, color = Paper.ink, modifier = Modifier.weight(1f))
                    Text("${formatProtein(totalProtein)} / ${profile.proteinTarget} g", style = MaterialTheme.typography.titleMedium, color = Paper.slateBlue)
                }
                Spacer(Modifier.height(6.dp))
                PaperProgressBar(
                    fraction = if (profile.proteinTarget > 0) (totalProtein / profile.proteinTarget).toFloat() else 0f,
                    color = Paper.slateBlue
                )
                Spacer(Modifier.height(10.dp))
                Row {
                    StatBlock("Meals", "${meals.size}", Modifier.weight(1f))
                    StatBlock("Longest gap", longestGap?.let(::formatDuration) ?: "—", Modifier.weight(1f), Paper.ochreAmber)
                }
                if (gaps.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "$gapsMet of ${gaps.size} gaps reached ${profile.mealGapHours}h",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Paper.inkSoft
                    )
                }
            }
        }

        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                SectionTitle("Meals", Modifier.weight(1f))
                if (meals.isNotEmpty()) Caption("Tap a meal to edit")
            }
        }

        if (meals.isEmpty()) {
            item { Caption("No meals on this day.") }
        }

        itemsIndexed(meals, key = { _, meal -> meal.meal.id }) { index, meal ->
            Column {
                if (index == 0 && previousMeal != null) {
                    val overnight = meal.meal.timestamp - previousMeal.timestamp
                    if (overnight in 1..MAX_OVERNIGHT_GAP_MILLIS) {
                        GapConnector(overnight, profile.mealGapHours, prefix = "Since previous day")
                        Spacer(Modifier.height(6.dp))
                    }
                }
                if (index > 0) {
                    GapConnector(meal.meal.timestamp - meals[index - 1].meal.timestamp, profile.mealGapHours)
                    Spacer(Modifier.height(6.dp))
                }
                MealTimelineCard(meal = meal, onClick = { onEditMeal(meal) }, showItems = true)
            }
        }
        item {
            PaperButton(
                text = "+ Add Missed Food",
                onClick = onAddFood,
                filled = false,
                modifier = Modifier.fillMaxWidth()
            )
        }
        item { Spacer(Modifier.height(12.dp)) }
    }
}
