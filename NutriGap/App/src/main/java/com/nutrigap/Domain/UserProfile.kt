package com.nutrigap.Domain

data class UserProfile(
    val ageYears: Int,
    val gender: Gender,
    val heightCm: Double,
    val weightKg: Double,
    val activityLevel: ActivityLevel,
    val goal: Goal,
    /** Null when the goal is Maintain. */
    val targetWeightKg: Double?,
    val weightPace: WeightPace,
    val medicalConditions: Set<MedicalCondition>,
    val mealGapHours: Int,
    val calorieTarget: Int,
    val proteinTarget: Int
) {
    companion object {
        const val DEFAULT_MEAL_GAP_HOURS = 6
    }
}
