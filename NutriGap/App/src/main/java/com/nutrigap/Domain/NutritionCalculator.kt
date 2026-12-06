package com.nutrigap.Domain

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.roundToInt

data class SuggestedTargets(
    val bmr: Int,
    val tdee: Int,
    val calories: Int,
    val proteinGrams: Int,
    /** Daily calories versus TDEE after safety limits (negative = deficit). */
    val dailyDelta: Int,
    /** Expected weight change per week at [calories] (negative = loss). */
    val weeklyChangeKg: Double,
    /** Weeks to reach the target weight, or null when maintaining / no target. */
    val weeksToTarget: Int?,
    /** True when the chosen pace was slowed down by the calorie floor. */
    val paceLimitedByFloor: Boolean
)

/** Healthy weight band for a height, from BMI 18.5–24.9. */
data class WeightRange(val minKg: Double, val maxKg: Double)

/** Mifflin-St Jeor BMR × activity, then a deficit/surplus sized from target weight and pace. */
object NutritionCalculator {
    /** Energy in ~1 kg of body weight change. */
    const val KCAL_PER_KG = 7700.0
    const val KIDNEY_PROTEIN_CAP_PER_KG = 0.8
    private const val MIN_CALORIES_FEMALE = 1200
    private const val MIN_CALORIES_MALE = 1500
    private const val BMI_MIN = 18.5
    private const val BMI_MAX = 24.9

    fun calculateBMR(gender: Gender, ageYears: Int, heightCm: Double, weightKg: Double): Double {
        val base = 10.0 * weightKg + 6.25 * heightCm - 5.0 * ageYears
        return when (gender) {
            Gender.MALE -> base + 5
            Gender.FEMALE -> base - 161
            Gender.OTHER -> base - 78 // midpoint of the two published constants
        }
    }

    fun healthyWeightRange(heightCm: Double): WeightRange {
        val m = heightCm / 100.0
        return WeightRange(BMI_MIN * m * m, BMI_MAX * m * m)
    }

    /** Null when the target fits the goal; otherwise a short reason. */
    fun targetProblem(goal: Goal, currentKg: Double, targetKg: Double?): String? = when {
        goal == Goal.MAINTAIN -> null
        targetKg == null -> "Enter your target weight"
        goal == Goal.FAT_LOSS && targetKg >= currentKg -> "For fat loss, target must be below current weight"
        goal == Goal.MUSCLE_GAIN && targetKg <= currentKg -> "For muscle gain, target must be above current weight"
        else -> null
    }

    fun suggest(
        gender: Gender,
        ageYears: Int,
        heightCm: Double,
        weightKg: Double,
        activity: ActivityLevel,
        goal: Goal,
        conditions: Set<MedicalCondition>,
        targetWeightKg: Double? = null,
        pace: WeightPace = WeightPace.STEADY
    ): SuggestedTargets {
        val bmr = calculateBMR(gender, ageYears, heightCm, weightKg)
        val tdee = bmr * activity.multiplier

        val wantedDelta = when (goal) {
            Goal.FAT_LOSS -> -pace.lossKgPerWeek * KCAL_PER_KG / 7
            Goal.MUSCLE_GAIN -> pace.gainKgPerWeek * KCAL_PER_KG / 7
            Goal.MAINTAIN -> 0.0
        }
        val floor = if (gender == Gender.MALE) MIN_CALORIES_MALE else MIN_CALORIES_FEMALE
        val wanted = tdee + wantedDelta
        // Never suggest less than the safety floor or below BMR when cutting.
        val calories = if (goal == Goal.FAT_LOSS) max(wanted, max(bmr, floor.toDouble())) else wanted
        val roundedCalories = roundToTen(calories)
        val delta = roundedCalories - tdee
        val weeklyChange = delta * 7 / KCAL_PER_KG

        val weeks = if (goal != Goal.MAINTAIN && targetWeightKg != null && abs(weeklyChange) > 0.01 &&
            targetProblem(goal, weightKg, targetWeightKg) == null
        ) ceil(abs(weightKg - targetWeightKg) / abs(weeklyChange)).toInt() else null

        // When losing, size protein to the goal weight so a heavier body doesn't inflate it.
        val proteinBaseKg = if (goal == Goal.FAT_LOSS && targetWeightKg != null && targetWeightKg < weightKg) {
            targetWeightKg
        } else weightKg
        var proteinPerKg = goal.proteinPerKg
        if (MedicalCondition.KIDNEY_DISEASE in conditions) {
            proteinPerKg = minOf(proteinPerKg, KIDNEY_PROTEIN_CAP_PER_KG)
        }

        return SuggestedTargets(
            bmr = bmr.roundToInt(),
            tdee = tdee.roundToInt(),
            calories = roundedCalories,
            proteinGrams = (proteinBaseKg * proteinPerKg).roundToInt(),
            dailyDelta = delta.roundToInt(),
            weeklyChangeKg = weeklyChange,
            weeksToTarget = weeks,
            paceLimitedByFloor = goal == Goal.FAT_LOSS && calories > wanted + 1
        )
    }

    private fun roundToTen(value: Double): Int = (value / 10.0).roundToInt() * 10
}

/** Colour band for calorie progress, shared by the dashboard meter and history badges. */
enum class CalorieStatus(val label: String) {
    WITHIN("Within"),
    NEAR_LIMIT("Near Limit"),
    OVER("Over");

    companion object {
        fun from(consumed: Int, target: Int): CalorieStatus {
            if (target <= 0) return WITHIN
            val ratio = consumed.toDouble() / target
            return when {
                ratio > 1.0 -> OVER
                ratio >= 0.8 -> NEAR_LIMIT
                else -> WITHIN
            }
        }
    }
}
