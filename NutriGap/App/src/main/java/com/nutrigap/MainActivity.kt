package com.nutrigap

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nutrigap.Data.MealWithItems
import com.nutrigap.Domain.MealDraft
import com.nutrigap.UI.AddFood.AddFoodSheet
import com.nutrigap.UI.Dashboard.DashboardScreen
import com.nutrigap.UI.History.DayDetailScreen
import com.nutrigap.UI.History.HistoryScreen
import com.nutrigap.UI.MainViewModel
import com.nutrigap.UI.ProfileState
import com.nutrigap.UI.Setup.SetupScreen
import com.nutrigap.UI.Theme.Paper
import com.nutrigap.UI.Theme.PaperTheme
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

private enum class Route { DASHBOARD, SETTINGS, HISTORY, DAY_DETAIL }

/** What the food sheet is open for: a new meal on [day], or editing [editing]. */
private data class SheetRequest(
    val day: LocalDate,
    val draft: MealDraft,
    val time: LocalTime,
    val editing: MealWithItems? = null
)

private val DEFAULT_PAST_MEAL_TIME: LocalTime = LocalTime.of(13, 0)

class MainActivity : ComponentActivity() {
    private val viewModel: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            PaperTheme {
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(Paper.background)
                ) {
                    NutriGapApp(viewModel)
                }
            }
        }
    }
}

@Composable
private fun NutriGapApp(viewModel: MainViewModel) {
    val profileState by viewModel.profileState.collectAsStateWithLifecycle()
    var route by rememberSaveable { mutableStateOf(Route.DASHBOARD) }
    var detailDay by rememberSaveable { mutableLongStateOf(0L) }
    var sheet by remember { mutableStateOf<SheetRequest?>(null) }

    fun openNewMeal(day: LocalDate) {
        val time = if (day == LocalDate.now()) LocalTime.now().withSecond(0).withNano(0) else DEFAULT_PAST_MEAL_TIME
        sheet = SheetRequest(day, MealDraft(), time)
    }

    fun openEditMeal(meal: MealWithItems) {
        val eatenAt = Instant.ofEpochMilli(meal.meal.timestamp).atZone(ZoneId.systemDefault())
        sheet = SheetRequest(eatenAt.toLocalDate(), viewModel.draftFrom(meal), eatenAt.toLocalTime(), meal)
    }

    when (val state = profileState) {
        ProfileState.Loading -> Unit // Room answers in milliseconds; the paper background shows meanwhile.

        ProfileState.Missing -> SetupScreen(
            initial = null,
            onSave = viewModel::saveProfile,
            onBack = null
        )

        is ProfileState.Ready -> {
            val profile = state.profile
            BackHandler(enabled = route != Route.DASHBOARD) {
                route = if (route == Route.DAY_DETAIL) Route.HISTORY else Route.DASHBOARD
            }

            when (route) {
                Route.DASHBOARD -> {
                    val todayMeals by viewModel.todayMeals.collectAsStateWithLifecycle()
                    val latestMeal by viewModel.latestMeal.collectAsStateWithLifecycle()
                    val now by viewModel.nowMillis.collectAsStateWithLifecycle()
                    DashboardScreen(
                        profile = profile,
                        todayMeals = todayMeals,
                        latestMeal = latestMeal,
                        nowMillis = now,
                        onAddFood = { openNewMeal(LocalDate.now()) },
                        onEditMeal = ::openEditMeal,
                        onOpenHistory = { route = Route.HISTORY },
                        onOpenSettings = { route = Route.SETTINGS }
                    )
                }

                Route.SETTINGS -> SetupScreen(
                    initial = profile,
                    onSave = {
                        viewModel.saveProfile(it)
                        route = Route.DASHBOARD
                    },
                    onBack = { route = Route.DASHBOARD }
                )

                Route.HISTORY -> {
                    val summaries by viewModel.dailySummaries.collectAsStateWithLifecycle()
                    HistoryScreen(
                        summaries = summaries,
                        calorieTarget = profile.calorieTarget,
                        proteinTarget = profile.proteinTarget,
                        onBack = { route = Route.DASHBOARD },
                        onOpenDay = {
                            detailDay = it
                            route = Route.DAY_DETAIL
                        }
                    )
                }

                Route.DAY_DETAIL -> {
                    val mealsFlow = remember(detailDay) { viewModel.mealsOn(detailDay) }
                    val previousFlow = remember(detailDay) { viewModel.lastMealBefore(detailDay) }
                    val meals by mealsFlow.collectAsState(initial = emptyList())
                    val previousMeal by previousFlow.collectAsState(initial = null)
                    DayDetailScreen(
                        dayEpoch = detailDay,
                        meals = meals,
                        previousMeal = previousMeal,
                        profile = profile,
                        onBack = { route = Route.HISTORY },
                        onAddFood = { openNewMeal(LocalDate.ofEpochDay(detailDay)) },
                        onEditMeal = ::openEditMeal
                    )
                }
            }

            sheet?.let { request ->
                val allFoods by viewModel.allFoods.collectAsStateWithLifecycle()
                val recentFoods by viewModel.recentFoods.collectAsStateWithLifecycle()
                AddFoodSheet(
                    day = request.day,
                    initialDraft = request.draft,
                    initialTime = request.time,
                    isEditing = request.editing != null,
                    allFoods = allFoods,
                    recentFoods = recentFoods,
                    onDismiss = { sheet = null },
                    onSave = { draft, eatenAt ->
                        viewModel.saveMeal(draft, eatenAt, request.editing?.meal?.id)
                        sheet = null
                    },
                    onDelete = {
                        request.editing?.let { viewModel.deleteMeal(it.meal.id) }
                        sheet = null
                    },
                    onCreateCustomFood = viewModel::addCustomFood
                )
            }
        }
    }
}
