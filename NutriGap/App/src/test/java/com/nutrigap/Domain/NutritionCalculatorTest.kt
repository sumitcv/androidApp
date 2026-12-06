package com.nutrigap.Domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NutritionCalculatorTest {

    @Test
    fun bmrMatchesMifflinStJeor() {
        // 10*70 + 6.25*175 - 5*30 + 5 = 1648.75
        assertEquals(1648.75, NutritionCalculator.calculateBMR(Gender.MALE, 30, 175.0, 70.0), 0.001)
        // 10*60 + 6.25*165 - 5*30 - 161 = 1320.25
        assertEquals(1320.25, NutritionCalculator.calculateBMR(Gender.FEMALE, 30, 165.0, 60.0), 0.001)
    }

    @Test
    fun maintainUsesActivityMultiplier() {
        val t = NutritionCalculator.suggest(Gender.MALE, 30, 175.0, 70.0, ActivityLevel.MODERATE, Goal.MAINTAIN, emptySet())
        assertEquals(2560, t.calories) // 1648.75 * 1.55 = 2555.6 -> 2560
        assertEquals(84, t.proteinGrams) // 70 * 1.2
    }

    @Test
    fun fatLossNeverGoesBelowFloor() {
        val t = NutritionCalculator.suggest(Gender.FEMALE, 60, 150.0, 45.0, ActivityLevel.SEDENTARY, Goal.FAT_LOSS, emptySet())
        assertTrue(t.calories >= 1200)
        assertTrue(t.calories >= t.bmr - 5)
    }

    @Test
    fun fatLossDeficitComesFromPaceAndTargetWeight() {
        val t = NutritionCalculator.suggest(
            Gender.MALE, 30, 175.0, 70.0, ActivityLevel.MODERATE, Goal.FAT_LOSS, emptySet(), 65.0, WeightPace.STEADY
        )
        assertEquals(2010, t.calories) // 2555.6 - 550 (0.5 kg × 7700 / 7)
        assertEquals(-0.5, t.weeklyChangeKg, 0.01)
        assertEquals(11, t.weeksToTarget) // 5 kg / ~0.496 kg per week
        assertEquals(104, t.proteinGrams) // 65 kg target × 1.6
        assertFalse(t.paceLimitedByFloor)

        val fast = NutritionCalculator.suggest(
            Gender.MALE, 30, 175.0, 70.0, ActivityLevel.MODERATE, Goal.FAT_LOSS, emptySet(), 65.0, WeightPace.FAST
        )
        assertTrue(fast.calories < t.calories)
        assertTrue(fast.weeksToTarget!! < t.weeksToTarget!!)
    }

    @Test
    fun floorSlowsAnUnsafePace() {
        val t = NutritionCalculator.suggest(
            Gender.FEMALE, 50, 155.0, 60.0, ActivityLevel.SEDENTARY, Goal.FAT_LOSS, emptySet(), 52.0, WeightPace.FAST
        )
        assertEquals(1200, t.calories)
        assertTrue(t.paceLimitedByFloor)
    }

    @Test
    fun targetMustMatchGoalDirection() {
        assertTrue(NutritionCalculator.targetProblem(Goal.FAT_LOSS, 70.0, 75.0) != null)
        assertTrue(NutritionCalculator.targetProblem(Goal.MUSCLE_GAIN, 70.0, 65.0) != null)
        assertTrue(NutritionCalculator.targetProblem(Goal.FAT_LOSS, 70.0, null) != null)
        assertEquals(null, NutritionCalculator.targetProblem(Goal.MAINTAIN, 70.0, null))
    }

    @Test
    fun kidneyDiseaseCapsProtein() {
        val t = NutritionCalculator.suggest(
            Gender.MALE, 40, 170.0, 80.0, ActivityLevel.LIGHT, Goal.MUSCLE_GAIN, setOf(MedicalCondition.KIDNEY_DISEASE)
        )
        assertEquals(64, t.proteinGrams) // 80 * 0.8
    }

    @Test
    fun calorieStatusBands() {
        assertEquals(CalorieStatus.WITHIN, CalorieStatus.from(1500, 2000))
        assertEquals(CalorieStatus.NEAR_LIMIT, CalorieStatus.from(1600, 2000))
        assertEquals(CalorieStatus.NEAR_LIMIT, CalorieStatus.from(2000, 2000))
        assertEquals(CalorieStatus.OVER, CalorieStatus.from(2001, 2000))
    }
}

class MealDraftTest {

    private fun food(id: String) = FoodCatalog.find(id)!!

    @Test
    fun chaiStartsWithSugarAndJaggerySwapsIt() {
        var draft = MealDraft().addFood(food("chai"))
        val line = draft.activeLine!!
        assertEquals(setOf("sugar"), line.addOnIDs)
        assertEquals(70, line.kcal)

        val jaggery = food("chai").addOns.first { it.id == "jaggery" }
        draft = draft.toggleAddOn(line.key, jaggery)
        assertEquals(setOf("jaggery"), draft.activeLine!!.addOnIDs)
    }

    @Test
    fun sabziPairingsBuildAMealInThreeTaps() {
        var draft = MealDraft().addFood(food("bhate_sabzi"))
        draft = draft.togglePairing(Pairing("roti", 2.0))
        draft = draft.togglePairing(Pairing("dal", 1.0))
        assertEquals(3, draft.lines.size)
        assertEquals(120 + 170 + 150, draft.totalKcal)
        assertEquals("Bhate Sabzi + 2 Roti + Dal", draft.title())
    }

    @Test
    fun tappingSamePairingAgainRemovesIt_otherQuantitySwitches() {
        var draft = MealDraft().addFood(food("bhate_sabzi")).togglePairing(Pairing("roti", 1.0))
        draft = draft.togglePairing(Pairing("roti", 2.0))
        assertEquals(2.0, draft.lines.first { it.foodID == "roti" }.quantity, 0.0)
        draft = draft.togglePairing(Pairing("roti", 2.0))
        assertFalse(draft.containsFood("roti"))
    }

    @Test
    fun everyPairingPointsToARealFood() {
        FoodCatalog.foods.forEach { item ->
            item.pairings.forEach { assertTrue("${item.id} -> ${it.foodID}", FoodCatalog.find(it.foodID) != null) }
            item.defaultAddOnIDs.forEach { id -> assertTrue(item.addOns.any { it.id == id }) }
        }
    }

    @Test
    fun catalogIDsAreUnique() {
        val ids = FoodCatalog.foods.map { it.id }
        assertEquals(ids.size, ids.toSet().size)
    }

    @Test
    fun stepperUsesWholePiecesForCountedFoods() {
        var draft = MealDraft().addFood(food("roti"))
        val key = draft.activeLine!!.key
        draft = draft.stepQuantity(key, up = true)
        assertEquals(2.0, draft.activeLine!!.quantity, 0.0)
        draft = draft.stepQuantity(key, up = false).stepQuantity(key, up = false)
        assertEquals(1.0, draft.activeLine!!.quantity, 0.0) // never below one step
    }
}

class FoodSearchTest {
    @Test
    fun aliasesFindIndianNames() {
        assertEquals("chai", FoodSearch.search("tea", FoodCatalog.foods).first().id)
        assertEquals("bhate_sabzi", FoodSearch.search("baingan", FoodCatalog.foods).first().id)
        assertTrue(FoodSearch.search("chinese", FoodCatalog.foods).any { it.id == "veg_noodles" })
    }

    @Test
    fun partialTypingSuggests() {
        assertTrue(FoodSearch.search("te", FoodCatalog.foods).any { it.id == "chai" })
        assertTrue(FoodSearch.search("", FoodCatalog.foods).isEmpty())
    }

    @Test
    fun customFoodsRankFirst() {
        val custom = FoodItem("custom_1", "Chai Latte", "Chai Latte", FoodCategory.CUSTOM, "Glass", 180, 6.0)
        assertEquals("custom_1", FoodSearch.search("chai", listOf(custom) + FoodCatalog.foods).first().id)
    }
}
