package com.nutrigap.UI.Setup

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.nutrigap.Domain.ActivityLevel
import com.nutrigap.Domain.Gender
import com.nutrigap.Domain.Goal
import com.nutrigap.Domain.MedicalCondition
import com.nutrigap.Domain.NutritionCalculator
import com.nutrigap.Domain.SuggestedTargets
import com.nutrigap.Domain.UserProfile
import com.nutrigap.Domain.WeightPace
import com.nutrigap.Domain.WeightRange
import com.nutrigap.UI.Caption
import com.nutrigap.UI.ChipGrid
import com.nutrigap.UI.PaperButton
import com.nutrigap.UI.PaperCard
import com.nutrigap.UI.PaperChip
import com.nutrigap.UI.PaperTextField
import com.nutrigap.UI.SectionTitle
import com.nutrigap.UI.StatBlock
import com.nutrigap.UI.Theme.Paper
import com.nutrigap.UI.formatKcal
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

private const val MIN_GAP_HOURS = 1
private const val MAX_GAP_HOURS = 16

@Composable
fun SetupScreen(
    initial: UserProfile?,
    onSave: (UserProfile) -> Unit,
    onBack: (() -> Unit)?
) {
    var ageText by rememberSaveable { mutableStateOf(initial?.ageYears?.toString() ?: "") }
    var heightText by rememberSaveable { mutableStateOf(initial?.heightCm?.let(::trimNumber) ?: "") }
    var weightText by rememberSaveable { mutableStateOf(initial?.weightKg?.let(::trimNumber) ?: "") }
    var targetWeightText by rememberSaveable { mutableStateOf(initial?.targetWeightKg?.let(::trimNumber) ?: "") }
    var gender by rememberSaveable { mutableStateOf(initial?.gender ?: Gender.MALE) }
    var activity by rememberSaveable { mutableStateOf(initial?.activityLevel ?: ActivityLevel.LIGHT) }
    var goal by rememberSaveable { mutableStateOf(initial?.goal ?: Goal.MAINTAIN) }
    var pace by rememberSaveable { mutableStateOf(initial?.weightPace ?: WeightPace.STEADY) }
    var conditions by remember { mutableStateOf(initial?.medicalConditions ?: emptySet()) }
    var mealGapText by rememberSaveable {
        mutableStateOf((initial?.mealGapHours ?: UserProfile.DEFAULT_MEAL_GAP_HOURS).toString())
    }
    // Custom targets: blank means "use the suggested value", so changing weight/pace updates them live.
    // Saved targets only show up here if the user had overridden the suggestion.
    val initialSuggestion = remember { initial?.let(::suggestionFor) }
    var customKcalText by rememberSaveable {
        mutableStateOf(initial?.calorieTarget?.takeIf { it != initialSuggestion?.calories && initial.targetWeightKg != null }?.toString() ?: "")
    }
    var customProteinText by rememberSaveable {
        mutableStateOf(initial?.proteinTarget?.takeIf { it != initialSuggestion?.proteinGrams && initial.targetWeightKg != null }?.toString() ?: "")
    }

    val age = ageText.toIntOrNull()?.takeIf { it in 10..100 }
    val height = heightText.toDoubleOrNull()?.takeIf { it in 100.0..250.0 }
    val weight = weightText.toDoubleOrNull()?.takeIf { it in 25.0..300.0 }
    val targetWeight = targetWeightText.toDoubleOrNull()?.takeIf { it in 25.0..300.0 }
    val mealGap = mealGapText.toIntOrNull()?.takeIf { it in MIN_GAP_HOURS..MAX_GAP_HOURS }
    val healthyRange = height?.let(NutritionCalculator::healthyWeightRange)
    val targetProblem = weight?.let { NutritionCalculator.targetProblem(goal, it, targetWeight) }
    val suggestion = if (age != null && height != null && weight != null && targetProblem == null) {
        NutritionCalculator.suggest(gender, age, height, weight, activity, goal, conditions, targetWeight, pace)
    } else null

    val customKcal = customKcalText.toIntOrNull()?.takeIf { it in 800..6000 }
    val customProtein = customProteinText.toIntOrNull()?.takeIf { it in 20..400 }
    val finalKcal = customKcal ?: suggestion?.calories
    val finalProtein = customProtein ?: suggestion?.proteinGrams
    val canSave = suggestion != null && finalKcal != null && finalProtein != null && mealGap != null

    /** Typing a target weight picks the matching goal automatically. */
    fun onTargetChanged(text: String) {
        targetWeightText = text
        val t = text.toDoubleOrNull() ?: return
        val w = weight ?: return
        goal = when {
            t < w - 0.4 -> Goal.FAT_LOSS
            t > w + 0.4 -> Goal.MUSCLE_GAIN
            else -> Goal.MAINTAIN
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (onBack != null) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Paper.ink)
                }
            }
            Column {
                Text(
                    if (initial == null) "Welcome to NutriGap" else "Profile & Targets",
                    style = MaterialTheme.typography.headlineLarge,
                    color = Paper.ink
                )
                Caption("Everything stays on this phone. No account, no internet.")
            }
        }

        // About you: four equal fields in a 2 × 2 grid, then gender in three equal cells.
        PaperCard(modifier = Modifier.fillMaxWidth()) {
            SectionTitle("About You")
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PaperTextField(ageText, { ageText = it }, "Age", Modifier.weight(1f), suffix = "yrs", numeric = true)
                PaperTextField(heightText, { heightText = it }, "Height", Modifier.weight(1f), suffix = "cm", numeric = true, decimal = true)
            }
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PaperTextField(weightText, { weightText = it }, "Current weight", Modifier.weight(1f), suffix = "kg", numeric = true, decimal = true)
                PaperTextField(targetWeightText, ::onTargetChanged, "Target weight", Modifier.weight(1f), suffix = "kg", numeric = true, decimal = true)
            }
            if (healthyRange != null) {
                Spacer(Modifier.height(8.dp))
                Caption("Healthy weight for your height: ${healthyRange.minKg.roundToInt()}–${healthyRange.maxKg.roundToInt()} kg")
                val quick = quickTargetFor(weight, healthyRange)
                if (quick != null && targetWeightText != quick.toString()) {
                    Text(
                        "Use $quick kg as target",
                        style = MaterialTheme.typography.labelLarge,
                        color = Paper.slateBlue,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .clickable { onTargetChanged(quick.toString()) }
                            .padding(vertical = 6.dp)
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            Text("Gender", style = MaterialTheme.typography.titleMedium, color = Paper.ink)
            Spacer(Modifier.height(6.dp))
            ChipGrid(Gender.entries, columns = 3) { option, cellModifier ->
                PaperChip(option.label, gender == option, { gender = option }, cellModifier)
            }
        }

        PaperCard(modifier = Modifier.fillMaxWidth()) {
            SectionTitle("Goal")
            ChipGrid(Goal.entries, columns = 3) { option, cellModifier ->
                PaperChip(option.label, goal == option, { goal = option }, cellModifier)
            }
            if (targetProblem != null && weight != null) {
                Spacer(Modifier.height(8.dp))
                Caption(targetProblem, color = Paper.brickRed)
            }
            if (goal != Goal.MAINTAIN) {
                Spacer(Modifier.height(12.dp))
                Text("How fast?", style = MaterialTheme.typography.titleMedium, color = Paper.ink)
                Spacer(Modifier.height(6.dp))
                ChipGrid(WeightPace.entries, columns = 3) { option, cellModifier ->
                    PaperChip(
                        label = option.label,
                        subLabel = "${formatKg(option.kgPerWeek(goal))} kg / wk",
                        selected = pace == option,
                        onClick = { pace = option },
                        modifier = cellModifier,
                        accent = Paper.ochreAmber,
                        wash = Paper.amberWash,
                        height = 56.dp
                    )
                }
            }
        }

        PaperCard(modifier = Modifier.fillMaxWidth()) {
            SectionTitle("Activity Level")
            ChipGrid(ActivityLevel.entries, columns = 1) { option, cellModifier ->
                PaperChip(
                    label = option.label,
                    subLabel = option.detail,
                    selected = activity == option,
                    onClick = { activity = option },
                    modifier = cellModifier,
                    height = 52.dp
                )
            }
        }

        PaperCard(modifier = Modifier.fillMaxWidth()) {
            SectionTitle("Medical Conditions")
            val options: List<MedicalCondition?> = listOf(null) + MedicalCondition.entries
            ChipGrid(options, columns = 2) { option, cellModifier ->
                PaperChip(
                    label = option?.label ?: "None",
                    selected = if (option == null) conditions.isEmpty() else option in conditions,
                    onClick = {
                        conditions = when {
                            option == null -> emptySet()
                            option in conditions -> conditions - option
                            else -> conditions + option
                        }
                    },
                    modifier = cellModifier,
                    accent = Paper.slateBlue,
                    wash = Paper.blueWash
                )
            }
            conditions.forEach { condition ->
                Spacer(Modifier.height(6.dp))
                Caption("• ${condition.advice}", color = Paper.slateBlue)
            }
        }

        PaperCard(modifier = Modifier.fillMaxWidth()) {
            SectionTitle("Target Meal Gap")
            PaperTextField(
                value = mealGapText,
                onValueChange = { mealGapText = it.take(2) },
                label = "Hours between meals",
                suffix = "hours",
                numeric = true,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(6.dp))
            Caption(
                if (mealGap == null) "Enter $MIN_GAP_HOURS–$MAX_GAP_HOURS hours" else "The dashboard timer counts toward this gap.",
                color = if (mealGap == null) Paper.brickRed else Paper.inkSoft
            )
        }

        PaperCard(modifier = Modifier.fillMaxWidth(), background = Paper.greenWash) {
            SectionTitle("Daily Targets")
            if (suggestion == null) {
                Caption(
                    if (targetProblem != null && weight != null) targetProblem
                    else "Enter age, height and weight to see your targets."
                )
            } else {
                Caption("Mifflin-St Jeor · BMR ${formatKcal(suggestion.bmr)} · TDEE ${formatKcal(suggestion.tdee)} kcal")
                Spacer(Modifier.height(8.dp))
                Row {
                    StatBlock("Calories", "${formatKcal(suggestion.calories)} kcal", Modifier.weight(1f), Paper.forestGreen)
                    StatBlock("Protein", "${suggestion.proteinGrams} g", Modifier.weight(1f), Paper.slateBlue)
                }
                if (goal != Goal.MAINTAIN && targetWeight != null) {
                    Spacer(Modifier.height(8.dp))
                    PlanSummary(suggestion, goal, targetWeight)
                }
                Spacer(Modifier.height(12.dp))
                Text("Your own targets (optional)", style = MaterialTheme.typography.titleMedium, color = Paper.ink)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    PaperTextField(customKcalText, { customKcalText = it }, "Calories", Modifier.weight(1f), suffix = "kcal", numeric = true)
                    PaperTextField(customProteinText, { customProteinText = it }, "Protein", Modifier.weight(1f), suffix = "g", numeric = true)
                }
                Spacer(Modifier.height(6.dp))
                if (customKcalText.isNotEmpty() || customProteinText.isNotEmpty()) {
                    Text(
                        "Use suggested instead",
                        style = MaterialTheme.typography.labelLarge,
                        color = Paper.slateBlue,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .clickable {
                                customKcalText = ""
                                customProteinText = ""
                            }
                            .padding(vertical = 6.dp)
                    )
                } else {
                    Caption("Leave blank to use the suggested targets.")
                }
            }
        }

        PaperButton(
            text = if (initial == null) "Start Tracking" else "Save",
            enabled = canSave,
            onClick = {
                if (canSave) {
                    onSave(
                        UserProfile(
                            ageYears = age!!,
                            gender = gender,
                            heightCm = height!!,
                            weightKg = weight!!,
                            activityLevel = activity,
                            goal = goal,
                            targetWeightKg = targetWeight,
                            weightPace = pace,
                            medicalConditions = conditions,
                            mealGapHours = mealGap!!,
                            calorieTarget = finalKcal!!,
                            proteinTarget = finalProtein!!
                        )
                    )
                }
            },
            modifier = Modifier.fillMaxWidth()
        )
        Caption("Estimates only, not medical advice. Check targets with your doctor if you have a condition.")
        Spacer(Modifier.height(8.dp))
    }
}

/** "Deficit 550 kcal/day → about 0.5 kg/week · 72 kg in ~16 weeks (by Mar 2027)". */
@Composable
private fun PlanSummary(suggestion: SuggestedTargets, goal: Goal, targetWeight: Double) {
    val word = if (suggestion.dailyDelta < 0) "Deficit" else "Surplus"
    Text(
        "$word ${formatKcal(abs(suggestion.dailyDelta))} kcal/day → about ${formatKg(abs(suggestion.weeklyChangeKg))} kg/week",
        style = MaterialTheme.typography.bodyLarge,
        color = Paper.ink
    )
    suggestion.weeksToTarget?.let { weeks ->
        val by = LocalDate.now().plusWeeks(weeks.toLong()).format(DateTimeFormatter.ofPattern("MMM yyyy", Locale.ENGLISH))
        Text(
            "${trimNumber(targetWeight)} kg in ~$weeks weeks (by $by)",
            style = MaterialTheme.typography.titleMedium,
            color = Paper.forestGreen
        )
    }
    if (suggestion.paceLimitedByFloor) {
        Caption(
            "This pace would push calories below a safe minimum, so the target was raised and progress will be slower.",
            color = Paper.ochreAmber
        )
    } else if (goal == Goal.FAT_LOSS && suggestion.dailyDelta <= -750) {
        Caption("Fast pace: keep protein high and check with a doctor if you feel weak.", color = Paper.ochreAmber)
    }
}

/** One-tap target: the healthy-BMI edge when outside it, otherwise none. */
private fun quickTargetFor(weight: Double?, range: WeightRange): Int? {
    if (weight == null) return null
    return when {
        weight > range.maxKg -> range.maxKg.roundToInt()
        weight < range.minKg -> range.minKg.roundToInt()
        else -> null
    }
}

private fun suggestionFor(p: UserProfile): SuggestedTargets = NutritionCalculator.suggest(
    p.gender, p.ageYears, p.heightCm, p.weightKg, p.activityLevel, p.goal, p.medicalConditions, p.targetWeightKg, p.weightPace
)

private fun formatKg(value: Double): String = String.format(Locale.ENGLISH, "%.2f", value).trimEnd('0').trimEnd('.')

private fun trimNumber(value: Double): String =
    if (value % 1.0 == 0.0) value.toInt().toString() else value.toString()
