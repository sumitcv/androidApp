package com.hydropulse.Data

import java.time.LocalDate
import java.time.LocalTime
import java.util.Locale
import kotlin.math.roundToInt

/** Pure health rules: goals, range flags, course status and the report. No Android types. */

enum class Level(val label: String) { GOOD("Good"), WATCH("Watch"), ALERT("Needs Attention"), NONE("No Data") }

data class Flag(val label: String, val level: Level)

enum class DayStatus { DONE, PARTIAL, MISSED, PENDING, UPCOMING }

data class ReportCard(val title: String, val level: Level, val headline: String, val detail: String)

data class HealthReport(val verdict: Level, val narrative: String, val cards: List<ReportCard>)

object HealthLogic {
    const val MIN_GOAL_ML = 1800
    const val MAX_GOAL_ML = 4000
    const val ML_PER_KG = 33

    val BP_CONTEXTS = listOf("Morning Rested", "Evening", "After Coffee", "Post-Drive")
    val SUGAR_KINDS = listOf("Fasting", "Post-Meal (PP)", "Random")
    val MED_SYSTEMS = listOf("Allopathy", "Homeopathy", "Ayurveda/Supplement")
    val TIMING_RULES = listOf("After food", "Before food", "With food", "Empty stomach", "Bedtime")
    val DEFAULT_SLOTS = mapOf(
        1 to "09:00",
        2 to "09:00,21:00",
        3 to "08:00,14:00,20:00",
        4 to "08:00,12:00,16:00,20:00"
    )

    fun waterGoalMl(weightKg: Double): Int = (weightKg * ML_PER_KG).roundToInt().coerceIn(MIN_GOAL_ML, MAX_GOAL_ML)

    fun litres(ml: Int): String = String.format(Locale.US, "%.2f L", ml / 1000.0)

    fun bmi(weightKg: Double, heightCm: Double): Double =
        if (heightCm <= 0) 0.0 else weightKg / ((heightCm / 100) * (heightCm / 100))

    fun bmiFlag(bmi: Double): Flag = when {
        bmi <= 0 -> Flag("—", Level.NONE)
        bmi < 18.5 -> Flag("Underweight", Level.WATCH)
        bmi < 25 -> Flag("Normal", Level.GOOD)
        bmi < 30 -> Flag("Overweight", Level.WATCH)
        else -> Flag("Obese", Level.ALERT)
    }

    fun bpFlag(sys: Int, dia: Int): Flag = when {
        sys > 180 || dia > 120 -> Flag("Crisis", Level.ALERT)
        sys >= 140 || dia >= 90 -> Flag("Stage 2", Level.ALERT)
        sys >= 130 || dia >= 80 -> Flag("Stage 1", Level.WATCH)
        sys < 90 || dia < 60 -> Flag("Low", Level.WATCH)
        sys >= 120 -> Flag("Elevated", Level.WATCH)
        else -> Flag("Normal", Level.GOOD)
    }

    fun pulseFlag(pulse: Int): Flag = when {
        pulse < 50 -> Flag("Slow pulse", Level.WATCH)
        pulse > 100 -> Flag("Fast pulse", Level.WATCH)
        else -> Flag("Pulse OK", Level.GOOD)
    }

    fun sugarFlag(kind: String, mgdl: Int): Flag = when {
        mgdl < 70 -> Flag("Low", Level.ALERT)
        kind == "Fasting" -> when {
            mgdl < 100 -> Flag("Normal", Level.GOOD)
            mgdl < 126 -> Flag("Pre-diabetic", Level.WATCH)
            else -> Flag("High", Level.ALERT)
        }
        else -> when {
            mgdl < 140 -> Flag("Normal", Level.GOOD)
            mgdl < 200 -> Flag("Elevated", Level.WATCH)
            else -> Flag("High", Level.ALERT)
        }
    }

    fun spo2Flag(spo2: Int): Flag = when {
        spo2 >= 95 -> Flag("Normal", Level.GOOD)
        spo2 >= 92 -> Flag("Watch", Level.WATCH)
        else -> Flag("Low", Level.ALERT)
    }

    fun sleepFlag(hours: Double): Flag = when {
        hours < 6 -> Flag("Short", Level.WATCH)
        hours > 10 -> Flag("Long", Level.WATCH)
        else -> Flag("OK", Level.GOOD)
    }

    fun worst(levels: List<Level>): Level = when {
        Level.ALERT in levels -> Level.ALERT
        Level.WATCH in levels -> Level.WATCH
        Level.GOOD in levels -> Level.GOOD
        else -> Level.NONE
    }

    fun endDate(med: MedEntity): LocalDate = LocalDate.parse(med.startDate).plusDays(med.durationDays - 1L)

    fun isActiveOn(med: MedEntity, date: LocalDate): Boolean =
        !date.isBefore(LocalDate.parse(med.startDate)) && !date.isAfter(endDate(med))

    fun dayStatus(med: MedEntity, date: LocalDate, takenSlots: Int, today: LocalDate): DayStatus = when {
        date.isAfter(today) -> DayStatus.UPCOMING
        takenSlots >= med.slots.size -> DayStatus.DONE
        takenSlots > 0 -> DayStatus.PARTIAL
        date == today -> DayStatus.PENDING
        else -> DayStatus.MISSED
    }

    /** (taken, due) dose counts for the given day across active courses. */
    fun dosesOn(meds: List<MedEntity>, doses: List<DoseEntity>, date: LocalDate): Pair<Int, Int> {
        val active = meds.filter { isActiveOn(it, date) }
        val key = date.toString()
        val taken = active.sumOf { med -> minOf(doses.count { it.medId == med.id && it.date == key }, med.slots.size) }
        return taken to active.sumOf { it.slots.size }
    }

    fun normaliseSlots(raw: String, frequency: Int): String? {
        val slots = raw.split(',').map { it.trim() }.filter { it.isNotEmpty() }
        if (slots.size != frequency) return null
        val parsed = slots.map { runCatching { LocalTime.parse(if (it.length == 4) "0$it" else it) }.getOrNull() ?: return null }
        return parsed.sorted().joinToString(",") { it.toString() }
    }

    fun buildReport(
        profile: ProfileEntity,
        today: LocalDate,
        waterTotals: Map<String, Int>,
        bp: List<BpEntity>,
        sugar: List<SugarEntity>,
        meds: List<MedEntity>,
        doses: List<DoseEntity>,
        vitals: List<VitalEntity>
    ): HealthReport {
        val goal = waterGoalMl(profile.weightKg)
        val weekAgo = today.minusDays(7).toString()

        // Hydration: the 7 complete days before today, plus today's progress.
        val pastDays = (1..7).map { today.minusDays(it.toLong()).toString() }
        val loggedPast = pastDays.mapNotNull { waterTotals[it] }
        val todayMl = waterTotals[today.toString()] ?: 0
        val avgPct = if (loggedPast.isEmpty()) 0 else (loggedPast.sum() / 7.0 / goal * 100).roundToInt()
        val hydration = if (loggedPast.isEmpty() && todayMl == 0) {
            ReportCard("Hydration", Level.NONE, "No water logged", "Goal ${litres(goal)} per day.")
        } else {
            val level = if (loggedPast.isEmpty()) {
                if (todayMl >= goal) Level.GOOD else Level.WATCH
            } else when {
                avgPct >= 90 -> Level.GOOD
                avgPct >= 60 -> Level.WATCH
                else -> Level.ALERT
            }
            ReportCard(
                "Hydration", level, "Today ${litres(todayMl)} of ${litres(goal)}",
                "7-day average ${avgPct}% of goal; goal met on ${loggedPast.count { it >= goal }} of 7 days."
            )
        }

        val weekBp = bp.filter { it.date >= weekAgo }
        val bpCard = if (weekBp.isEmpty()) {
            ReportCard("Blood Pressure", Level.NONE, "No readings this week", "Log a morning rested reading daily.")
        } else {
            val avgSys = weekBp.map { it.systolic }.average().roundToInt()
            val avgDia = weekBp.map { it.diastolic }.average().roundToInt()
            val avgPulse = weekBp.map { it.pulse }.average().roundToInt()
            val flag = bpFlag(avgSys, avgDia)
            ReportCard(
                "Blood Pressure", worst(listOf(flag.level, pulseFlag(avgPulse).level)),
                "Avg $avgSys/$avgDia · ${flag.label}",
                "${weekBp.size} readings in 7 days, pulse avg $avgPulse bpm, highest ${weekBp.maxOf { it.systolic }}/${weekBp.maxOf { it.diastolic }}."
            )
        }

        val twoWeeksAgo = today.minusDays(14).toString()
        val latestSugar = sugar.filter { it.date >= twoWeeksAgo }.groupBy { it.kind }.mapValues { (_, v) -> v.maxBy { it.ts } }
        val sugarCard = if (latestSugar.isEmpty()) {
            ReportCard("Sugar", Level.NONE, "No readings in 14 days", "Log fasting and post-meal values.")
        } else {
            val flags = latestSugar.values.map { sugarFlag(it.kind, it.mgdl) }
            ReportCard(
                "Sugar", worst(flags.map { it.level }),
                latestSugar.values.joinToString(" · ") { "${it.kind.substringBefore(' ')} ${it.mgdl}" },
                latestSugar.values.joinToString("; ") { "${it.kind}: ${it.mgdl} mg/dL (${sugarFlag(it.kind, it.mgdl).label})" } + "."
            )
        }

        // Adherence over the last 7 complete days of active courses.
        val taken = doses.groupBy { "${it.medId}|${it.date}" }.mapValues { it.value.size }
        var due = 0
        var done = 0
        for (med in meds) for (d in pastDays) {
            val date = LocalDate.parse(d)
            if (isActiveOn(med, date)) {
                due += med.slots.size
                done += minOf(taken["${med.id}|$d"] ?: 0, med.slots.size)
            }
        }
        val activeToday = meds.filter { isActiveOn(it, today) }
        val dueToday = activeToday.sumOf { it.slots.size }
        val doneToday = activeToday.sumOf { minOf(taken["${it.id}|$today"] ?: 0, it.slots.size) }
        val medsCard = if (due == 0 && dueToday == 0) {
            ReportCard("Medicines", Level.NONE, "No active course", "Add a medicine course to track adherence.")
        } else {
            val pct = if (due == 0) 100 else done * 100 / due
            val level = when {
                pct >= 90 -> Level.GOOD
                pct >= 70 -> Level.WATCH
                else -> Level.ALERT
            }
            ReportCard(
                "Medicines", level, "Today $doneToday/$dueToday doses",
                if (due == 0) "${activeToday.size} active course(s); adherence starts counting tomorrow."
                else "7-day adherence $pct% ($done of $due doses) across ${meds.count { isActiveOn(it, today) }} active course(s)."
            )
        }

        val bmiValue = bmi(profile.weightKg, profile.heightCm)
        val bmiFlag = bmiFlag(bmiValue)
        val weekVitals = vitals.filter { it.date >= weekAgo }
        val latestSpo2 = vitals.filter { it.spo2 != null }.maxByOrNull { it.ts }?.spo2
        val sleeps = weekVitals.mapNotNull { it.sleepHours }
        val energies = weekVitals.mapNotNull { it.energy }
        val vitalLevels = buildList {
            add(bmiFlag.level)
            latestSpo2?.let { add(spo2Flag(it).level) }
            if (sleeps.isNotEmpty()) add(sleepFlag(sleeps.average()).level)
            if (energies.isNotEmpty()) add(if (energies.average() < 2.5) Level.WATCH else Level.GOOD)
        }
        val vitalsCard = ReportCard(
            "Vitals & BMI", worst(vitalLevels),
            String.format(Locale.US, "BMI %.1f · %s", bmiValue, bmiFlag.label),
            listOfNotNull(
                latestSpo2?.let { "SpO2 $it% (${spo2Flag(it).label})" },
                if (sleeps.isEmpty()) null else String.format(Locale.US, "sleep avg %.1f h", sleeps.average()),
                if (energies.isEmpty()) null else String.format(Locale.US, "energy avg %.1f/5", energies.average())
            ).joinToString(", ").ifEmpty { "No SpO2, sleep or energy logged this week" } + "."
        )

        val cards = listOf(hydration, bpCard, sugarCard, medsCard, vitalsCard)
        // BMI alone comes from the profile defaults, so it cannot make the overall verdict on its own.
        val hasLoggedData = cards.take(4).any { it.level != Level.NONE } || latestSpo2 != null || sleeps.isNotEmpty() || energies.isNotEmpty()
        val verdict = if (hasLoggedData) worst(cards.map { it.level }) else Level.NONE
        val narrative = buildString {
            append(
                when (verdict) {
                    Level.GOOD -> "Overall you are on track. "
                    Level.WATCH -> "Overall things are mostly fine, with a few areas to watch. "
                    Level.ALERT -> "Some readings need attention; consider discussing them with your doctor. "
                    Level.NONE -> "Not enough data yet; start logging to build your report. "
                }
            )
            cards.filter { it.level == Level.ALERT || it.level == Level.WATCH }.forEach {
                append("${it.title}: ${it.headline.lowercase(Locale.US)}. ")
            }
            cards.filter { it.level == Level.GOOD }.takeIf { it.isNotEmpty() }?.let { good ->
                append("Doing well on ${good.joinToString(", ") { it.title.lowercase(Locale.US) }}.")
            }
        }.trim()
        return HealthReport(verdict, narrative, cards)
    }
}
