package com.nutrigap.UI.Dashboard

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.nutrigap.Data.MealEntity
import com.nutrigap.Data.MealWithItems
import com.nutrigap.Domain.UserProfile
import com.nutrigap.UI.Caption
import com.nutrigap.UI.GapConnector
import com.nutrigap.UI.MealTimelineCard
import com.nutrigap.UI.PaperButton
import com.nutrigap.UI.PaperCard
import com.nutrigap.UI.PaperProgressBar
import com.nutrigap.UI.SectionTitle
import com.nutrigap.UI.Theme.Paper
import com.nutrigap.UI.Theme.PaperShapes
import com.nutrigap.UI.formatClock
import com.nutrigap.UI.formatDuration
import com.nutrigap.UI.formatLongDate
import com.nutrigap.UI.formatProtein
import java.time.LocalDate

@Composable
fun DashboardScreen(
    profile: UserProfile,
    todayMeals: List<MealWithItems>,
    latestMeal: MealEntity?,
    nowMillis: Long,
    onAddFood: () -> Unit,
    onEditMeal: (MealWithItems) -> Unit,
    onOpenHistory: () -> Unit,
    onOpenSettings: () -> Unit
) {
    val totalKcal = todayMeals.sumOf { it.meal.calories }
    val totalProtein = todayMeals.sumOf { it.meal.protein }

    Scaffold(
        containerColor = Paper.background,
        topBar = {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(start = 16.dp, end = 4.dp, top = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text("NutriGap", style = MaterialTheme.typography.headlineLarge, color = Paper.ink)
                    Caption(formatLongDate(LocalDate.now()))
                }
                IconButton(onClick = onOpenHistory) {
                    Icon(Icons.Filled.DateRange, contentDescription = "History", tint = Paper.ink)
                }
                IconButton(onClick = onOpenSettings) {
                    Icon(Icons.Filled.Settings, contentDescription = "Profile and targets", tint = Paper.ink)
                }
            }
        },
        bottomBar = {
            PaperButton(
                text = "+ Add Food",
                onClick = onAddFood,
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 10.dp)
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                PaperCard(modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                        CalorieMeter(consumed = totalKcal, target = profile.calorieTarget)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Protein", style = MaterialTheme.typography.titleLarge, color = Paper.ink, modifier = Modifier.weight(1f))
                        Text(
                            "${formatProtein(totalProtein)} / ${profile.proteinTarget} g",
                            style = MaterialTheme.typography.titleLarge,
                            color = Paper.slateBlue
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    PaperProgressBar(
                        fraction = if (profile.proteinTarget > 0) (totalProtein / profile.proteinTarget).toFloat() else 0f,
                        color = Paper.slateBlue
                    )
                }
            }

            item {
                // Equal-height stat cards.
                Row(
                    modifier = Modifier.height(IntrinsicSize.Min),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    MealsTodayCard(todayMeals, Modifier.weight(1f).fillMaxHeight())
                    MealGapCard(latestMeal, nowMillis, profile.mealGapHours, Modifier.weight(1f).fillMaxHeight())
                }
            }

            item {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 6.dp)) {
                    SectionTitle("Today's Meals", Modifier.weight(1f))
                    if (todayMeals.isNotEmpty()) Caption("Tap a meal to edit")
                }
            }

            if (todayMeals.isEmpty()) {
                item {
                    PaperCard(modifier = Modifier.fillMaxWidth(), shape = PaperShapes.item) {
                        Text(
                            "Nothing logged yet today.\nTap “+ Add Food” to log a meal.",
                            style = MaterialTheme.typography.bodyLarge,
                            color = Paper.inkSoft,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            } else {
                itemsIndexed(todayMeals, key = { _, meal -> meal.meal.id }) { index, meal ->
                    Column {
                        if (index > 0) {
                            GapConnector(
                                gapMillis = meal.meal.timestamp - todayMeals[index - 1].meal.timestamp,
                                targetGapHours = profile.mealGapHours
                            )
                            Spacer(Modifier.height(4.dp))
                        }
                        MealTimelineCard(meal = meal, onClick = { onEditMeal(meal) })
                    }
                }
            }
            item { Spacer(Modifier.height(4.dp)) }
        }
    }
}

@Composable
private fun MealsTodayCard(todayMeals: List<MealWithItems>, modifier: Modifier = Modifier) {
    PaperCard(modifier = modifier) {
        Caption("Meals Today")
        Text("${todayMeals.size}", style = MaterialTheme.typography.displayMedium, color = Paper.ink)
        Spacer(Modifier.height(4.dp))
        Caption(todayMeals.lastOrNull()?.let { "Last at ${formatClock(it.meal.timestamp)}" } ?: "None yet")
    }
}

@Composable
private fun MealGapCard(latestMeal: MealEntity?, nowMillis: Long, targetGapHours: Int, modifier: Modifier = Modifier) {
    PaperCard(modifier = modifier) {
        Caption("Since Last Meal")
        if (latestMeal == null) {
            Text("—", style = MaterialTheme.typography.displayMedium, color = Paper.ink)
            Spacer(Modifier.height(4.dp))
            Caption("No meals logged")
            return@PaperCard
        }
        val elapsed = (nowMillis - latestMeal.timestamp).coerceAtLeast(0)
        val targetMillis = targetGapHours * 3_600_000L
        val reached = elapsed >= targetMillis
        val color = if (reached) Paper.forestGreen else Paper.ochreAmber
        Text(formatDuration(elapsed), style = MaterialTheme.typography.displayMedium, color = color)
        Spacer(Modifier.height(6.dp))
        PaperProgressBar(fraction = elapsed.toFloat() / targetMillis, color = color, height = 10.dp)
        Spacer(Modifier.height(4.dp))
        Caption(
            if (reached) "${targetGapHours}h gap reached" else "${formatDuration(targetMillis - elapsed)} to ${targetGapHours}h",
            color = color
        )
    }
}
