package com.nutrigap.UI

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.nutrigap.Data.DaySummary
import com.nutrigap.Data.MealEntity
import com.nutrigap.Data.MealWithItems
import com.nutrigap.Data.NutriGapDatabase
import com.nutrigap.Data.NutriGapRepository
import com.nutrigap.Domain.FoodCatalog
import com.nutrigap.Domain.FoodItem
import com.nutrigap.Domain.MealDraft
import com.nutrigap.Domain.UserProfile
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate

sealed interface ProfileState {
    data object Loading : ProfileState
    data object Missing : ProfileState
    data class Ready(val profile: UserProfile) : ProfileState
}

@OptIn(ExperimentalCoroutinesApi::class)
class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val repository = NutriGapRepository(NutriGapDatabase.getInstance(application))

    /** Wall clock that ticks every 30 s; drives the live "time since last meal" timer and day rollover. */
    val nowMillis: StateFlow<Long> = flow {
        while (true) {
            emit(System.currentTimeMillis())
            delay(TICK_MILLIS)
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), System.currentTimeMillis())

    private val today: Flow<LocalDate> = nowMillis.map { LocalDate.now() }.distinctUntilChanged()

    val profileState: StateFlow<ProfileState> = repository.profile
        .map { if (it == null) ProfileState.Missing else ProfileState.Ready(it) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, ProfileState.Loading)

    val todayMeals: StateFlow<List<MealWithItems>> = today
        .flatMapLatest { repository.mealsOn(it.toEpochDay()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val latestMeal: StateFlow<MealEntity?> = repository.latestMeal
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val dailySummaries: StateFlow<List<DaySummary>> = today
        .flatMapLatest { repository.dailySummaries(it.toEpochDay()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    init {
        viewModelScope.launch { repository.pruneOldLogs() }
    }

    fun mealsOn(dayEpoch: Long): Flow<List<MealWithItems>> = repository.mealsOn(dayEpoch)

    fun lastMealBefore(dayEpoch: Long): Flow<MealEntity?> = repository.lastMealBefore(dayEpoch)

    fun saveProfile(profile: UserProfile) {
        viewModelScope.launch { repository.saveProfile(profile) }
    }

    val allFoods: StateFlow<List<FoodItem>> = repository.allFoods
        .stateIn(viewModelScope, SharingStarted.Eagerly, FoodCatalog.foods)

    val recentFoods: StateFlow<List<FoodItem>> = repository.recentFoods
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    fun saveMeal(draft: MealDraft, eatenAtMillis: Long, editingMealID: Long?) {
        viewModelScope.launch { repository.saveMeal(draft, eatenAtMillis, editingMealID) }
    }

    fun draftFrom(meal: MealWithItems): MealDraft = repository.draftFrom(meal, allFoods.value)

    fun addCustomFood(name: String, unit: String, kcal: Int, protein: Double, onCreated: (FoodItem) -> Unit) {
        viewModelScope.launch { onCreated(repository.addCustomFood(name, unit, kcal, protein)) }
    }

    fun deleteMeal(mealID: Long) {
        viewModelScope.launch { repository.deleteMeal(mealID) }
    }

    companion object {
        private const val TICK_MILLIS = 30_000L
    }
}
