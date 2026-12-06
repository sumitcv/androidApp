package com.nutrigap.Data

import com.nutrigap.Domain.ActivityLevel
import com.nutrigap.Domain.FoodCatalog
import com.nutrigap.Domain.FoodCategory
import com.nutrigap.Domain.FoodItem
import com.nutrigap.Domain.Gender
import com.nutrigap.Domain.Goal
import com.nutrigap.Domain.MealDraft
import kotlinx.coroutines.flow.combine
import com.nutrigap.Domain.MedicalCondition
import com.nutrigap.Domain.UserProfile
import com.nutrigap.Domain.WeightPace
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.roundToInt

class NutriGapRepository(private val db: NutriGapDatabase) {
    private val profileDAO = db.profileDAO()
    private val mealDAO = db.mealDAO()
    private val customFoodDAO = db.customFoodDAO()

    val profile: Flow<UserProfile?> = profileDAO.observe().map { it?.toDomain() }
    val latestMeal: Flow<MealEntity?> = mealDAO.observeLatestMeal()

    fun mealsOn(dayEpoch: Long): Flow<List<MealWithItems>> = mealDAO.observeDay(dayEpoch)

    /** Last meal of the previous day, so the first gap of a day can be shown. */
    fun lastMealBefore(dayEpoch: Long): Flow<MealEntity?> = mealDAO.observeLastMealBefore(dayEpoch)

    fun dailySummaries(today: Long): Flow<List<DaySummary>> =
        mealDAO.observeDailySummaries(today - (RETENTION_DAYS - 1))

    suspend fun saveProfile(profile: UserProfile) = profileDAO.upsert(profile.toEntity())

    val customFoods: Flow<List<FoodItem>> = customFoodDAO.observeAll().map { list -> list.map { it.toFoodItem() } }

    /** Catalog + the user's own foods, for search. */
    val allFoods: Flow<List<FoodItem>> = customFoods.map { custom -> custom + FoodCatalog.foods }

    /** Foods the user logged most recently, newest first. */
    val recentFoods: Flow<List<FoodItem>> = combine(mealDAO.observeRecentFoodIDs(RECENT_LIMIT), customFoods) { ids, custom ->
        val customByID = custom.associateBy { it.id }
        ids.mapNotNull { id -> FoodCatalog.find(id) ?: customByID[id] }
    }

    suspend fun addCustomFood(name: String, unit: String, kcalPerUnit: Int, proteinPerUnit: Double): FoodItem {
        val entity = CustomFoodEntity(
            name = name.trim(),
            unit = unit,
            kcalPerUnit = kcalPerUnit,
            proteinPerUnit = proteinPerUnit,
            createdAt = System.currentTimeMillis()
        )
        return entity.copy(id = customFoodDAO.insert(entity)).toFoodItem()
    }

    /** Inserts a new meal, or replaces [editingMealID] when editing. */
    suspend fun saveMeal(draft: MealDraft, eatenAtMillis: Long, editingMealID: Long?) {
        if (draft.isEmpty) return
        val day = Instant.ofEpochMilli(eatenAtMillis).atZone(ZoneId.systemDefault()).toLocalDate().toEpochDay()
        val meal = MealEntity(
            id = editingMealID ?: 0,
            timestamp = eatenAtMillis,
            dayEpoch = day,
            title = draft.title(),
            calories = draft.totalKcal,
            protein = roundOne(draft.totalProtein)
        )
        val items = draft.lines.map { line ->
            MealItemEntity(
                mealID = 0,
                description = line.detailText,
                calories = line.kcal,
                protein = roundOne(line.protein),
                foodID = line.foodID.takeUnless { line.food.isLegacy },
                quantity = line.quantity,
                addOnIDs = line.addOnIDs.joinToString(",")
            )
        }
        if (editingMealID == null) mealDAO.insertMealWithItems(meal, items) else mealDAO.replaceMeal(meal, items)
    }

    /** Rebuilds an editable draft from a saved meal. Items from before v3 come back as fixed lines. */
    fun draftFrom(meal: MealWithItems, foods: List<FoodItem>): MealDraft {
        val byID = foods.associateBy { it.id }
        var draft = MealDraft()
        meal.items.forEach { item ->
            val food = item.foodID?.let { byID[it] }
            draft = if (food != null) {
                draft.addFood(food, item.quantity, item.addOnIDs.split(',').filter { it.isNotBlank() }.toSet())
            } else {
                val legacy = FoodItem(
                    id = "legacy_${item.id}", name = item.description, shortName = item.description,
                    category = FoodCategory.CUSTOM, unit = "Serving",
                    kcalPerUnit = item.calories, proteinPerUnit = item.protein, isLegacy = true
                )
                draft.addFood(legacy, 1.0, emptySet())
            }
        }
        return draft.copy(activeKey = null)
    }

    suspend fun deleteMeal(mealID: Long) = mealDAO.deleteMeal(mealID)

    /** Keeps exactly [RETENTION_DAYS] days of logs, today included. */
    suspend fun pruneOldLogs(today: LocalDate = LocalDate.now()) {
        mealDAO.deleteOlderThan(today.toEpochDay() - (RETENTION_DAYS - 1))
    }

    private fun roundOne(value: Double): Double = (value * 10).roundToInt() / 10.0

    companion object {
        const val RETENTION_DAYS = 180
        private const val RECENT_LIMIT = 10
        const val CUSTOM_ID_PREFIX = "custom_"
    }
}

private fun CustomFoodEntity.toFoodItem(): FoodItem = FoodItem(
    id = "${NutriGapRepository.CUSTOM_ID_PREFIX}$id",
    name = name,
    shortName = name,
    category = FoodCategory.CUSTOM,
    unit = unit,
    kcalPerUnit = kcalPerUnit,
    proteinPerUnit = proteinPerUnit,
    portions = listOf(1.0)
)

private fun UserProfileEntity.toDomain(): UserProfile = UserProfile(
    ageYears = ageYears,
    gender = enumValueOrDefault(gender, Gender.OTHER),
    heightCm = heightCm,
    weightKg = weightKg,
    activityLevel = enumValueOrDefault(activityLevel, ActivityLevel.SEDENTARY),
    goal = enumValueOrDefault(goal, Goal.MAINTAIN),
    targetWeightKg = targetWeightKg,
    weightPace = enumValueOrDefault(weightPace, WeightPace.STEADY),
    medicalConditions = medicalConditions.split(',')
        .mapNotNull { name -> MedicalCondition.entries.firstOrNull { it.name == name.trim() } }
        .toSet(),
    mealGapHours = mealGapHours,
    calorieTarget = calorieTarget,
    proteinTarget = proteinTarget
)

private fun UserProfile.toEntity(): UserProfileEntity = UserProfileEntity(
    ageYears = ageYears,
    gender = gender.name,
    heightCm = heightCm,
    weightKg = weightKg,
    activityLevel = activityLevel.name,
    goal = goal.name,
    targetWeightKg = targetWeightKg,
    weightPace = weightPace.name,
    medicalConditions = medicalConditions.joinToString(",") { it.name },
    mealGapHours = mealGapHours,
    calorieTarget = calorieTarget,
    proteinTarget = proteinTarget
)

private inline fun <reified T : Enum<T>> enumValueOrDefault(name: String, default: T): T =
    enumValues<T>().firstOrNull { it.name == name } ?: default
