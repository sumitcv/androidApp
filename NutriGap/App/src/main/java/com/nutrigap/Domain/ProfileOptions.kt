package com.nutrigap.Domain

enum class Gender(val label: String) {
    MALE("Male"),
    FEMALE("Female"),
    OTHER("Other")
}

enum class ActivityLevel(val label: String, val detail: String, val multiplier: Double) {
    SEDENTARY("Sedentary", "Desk job, little exercise", 1.2),
    LIGHT("Light", "Exercise 1–3 days a week", 1.375),
    MODERATE("Moderate", "Exercise 3–5 days a week", 1.55),
    ACTIVE("Active", "Hard exercise 6–7 days", 1.725),
    VERY_ACTIVE("Very Active", "Physical job + training", 1.9)
}

enum class Goal(val label: String, val proteinPerKg: Double) {
    FAT_LOSS("Fat Loss", 1.6),
    MAINTAIN("Maintain", 1.2),
    MUSCLE_GAIN("Muscle Gain", 1.8)
}

/**
 * How fast to move toward the target weight. Gaining is slower on purpose:
 * beyond ~0.5 kg/week most of the extra weight is fat, not muscle.
 */
enum class WeightPace(val label: String, val lossKgPerWeek: Double, val gainKgPerWeek: Double) {
    GENTLE("Gentle", 0.25, 0.125),
    STEADY("Steady", 0.5, 0.25),
    FAST("Fast", 0.75, 0.5);

    fun kgPerWeek(goal: Goal): Double = when (goal) {
        Goal.FAT_LOSS -> lossKgPerWeek
        Goal.MUSCLE_GAIN -> gainKgPerWeek
        Goal.MAINTAIN -> 0.0
    }
}

enum class MedicalCondition(val label: String, val advice: String) {
    DIABETES(
        "Diabetes / Prediabetes",
        "Prefer jaggery-free, low-sugar options and spread carbs across meals."
    ),
    HYPERTENSION("Hypertension", "Watch salty sabzis, pickles and namkeen."),
    THYROID("Thyroid", "Keep meal timings steady; targets may need your doctor's tuning."),
    PCOS("PCOS", "Protein at every meal helps; keep sugar low."),
    KIDNEY_DISEASE(
        "Kidney Disease",
        "Protein is capped at 0.8 g/kg. Follow your nephrologist's advice."
    ),
    HEART_DISEASE("Heart Disease", "Limit ghee, fried snacks and added salt.")
}
