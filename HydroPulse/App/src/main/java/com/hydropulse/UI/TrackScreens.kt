package com.hydropulse.UI

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.hydropulse.Data.CsvExporter
import com.hydropulse.Data.HealthLogic
import java.util.Locale

private val WATER_PRESETS = listOf("1 Sip" to 30, "Half Glass" to 125, "Cup" to 180, "Glass" to 250, "Bottle" to 500)

private fun toast(context: android.content.Context, text: String) = Toast.makeText(context, text, Toast.LENGTH_SHORT).show()

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WaterScreen(vm: MainViewModel) {
    val profile by vm.profile.collectAsStateWithLifecycle()
    val goal by vm.goalMl.collectAsStateWithLifecycle()
    val date by vm.waterDate.collectAsStateWithLifecycle()
    val today by vm.today.collectAsStateWithLifecycle()
    val logs by vm.waterLogs.collectAsStateWithLifecycle()
    val totals by vm.waterTotals.collectAsStateWithLifecycle()
    val dayMl = logs.sumOf { it.ml }
    var custom by remember { mutableStateOf("") }

    Section("Daily goal") {
        Text("${HealthLogic.litres(dayMl)} / ${HealthLogic.litres(goal)}  (${dayMl * 100 / goal}%)", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        LinearProgressIndicator(progress = { (dayMl.toFloat() / goal).coerceIn(0f, 1f) }, trackColor = MaterialTheme.colorScheme.primaryContainer, modifier = Modifier.fillMaxWidth().height(10.dp))
        Hint("Goal = weight ${profile.weightKg} kg × 33 ml, kept between 1.8 L and 4.0 L.")
    }

    Section("Log water") {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = { vm.shiftWaterDate(-1) }) { Text("◀") }
            Text(if (date == today) "Today · $date" else date.toString(), fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
            TextButton(onClick = { vm.shiftWaterDate(1) }, enabled = date.isBefore(today)) { Text("▶") }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            WATER_PRESETS.forEach { (name, ml) ->
                OutlinedButton(onClick = { vm.addWater(ml) }) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(name, fontWeight = FontWeight.SemiBold)
                        Text("$ml ml", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            NumField("Custom ml", custom, { custom = it.take(4) }, Modifier.weight(1f))
            Text("= ${HealthLogic.litres(custom.toIntOrNull() ?: 0)}", fontWeight = FontWeight.SemiBold)
            Button(onClick = { custom.toIntOrNull()?.takeIf { it in 1..5000 }?.let { vm.addWater(it); custom = "" } }) { Text("Add") }
        }
        if (logs.isEmpty()) Hint("No entries for this day.")
        logs.forEach { log ->
            HistoryRow("${log.ml} ml  (${HealthLogic.litres(log.ml)})", "${CsvExporter.time(log.ts).substringAfter(' ')} · ${log.source}", null) { vm.deleteWater(log.id) }
        }
    }

    Section("30-min reminder", trailing = { Switch(checked = profile.reminderOn, onCheckedChange = vm::setReminder) }) {
        Hint("Every 30 minutes from 07:00 to 22:00 until the goal is met. The notification has +180 ml, +250 ml and Snooze 30m buttons.")
    }

    Section("Last 7 days") {
        Row {
            listOf("Date", "Litres", "% goal", "Status").forEach { Text(it, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f)) }
        }
        HorizontalDivider()
        (0..6).map { today.minusDays(it.toLong()) }.forEach { d ->
            val ml = totals[d.toString()] ?: 0
            Row {
                Text(d.toString().substring(5), modifier = Modifier.weight(1f))
                Text(HealthLogic.litres(ml), modifier = Modifier.weight(1f))
                Text("${ml * 100 / goal}%", modifier = Modifier.weight(1f))
                Text(if (ml >= goal) "✓ Met" else "Short", color = levelColor(if (ml >= goal) com.hydropulse.Data.Level.GOOD else com.hydropulse.Data.Level.WATCH), modifier = Modifier.weight(1f))
            }
        }
        ExportBar(vm, ExportKind.WATER)
    }
}

@Composable
fun BpScreen(vm: MainViewModel) {
    val context = LocalContext.current
    val history by vm.bp.collectAsStateWithLifecycle()
    var sys by remember { mutableStateOf("") }
    var dia by remember { mutableStateOf("") }
    var pulse by remember { mutableStateOf("") }
    var ctx by remember { mutableStateOf(HealthLogic.BP_CONTEXTS.first()) }

    Section("Blood pressure") {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            NumField("Systolic", sys, { sys = it.take(3) }, Modifier.weight(1f))
            NumField("Diastolic", dia, { dia = it.take(3) }, Modifier.weight(1f))
            NumField("Pulse", pulse, { pulse = it.take(3) }, Modifier.weight(1f))
        }
        Choices(HealthLogic.BP_CONTEXTS, ctx) { ctx = it }
        val s = sys.toIntOrNull()
        val d = dia.toIntOrNull()
        if (s != null && d != null) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Range:")
            FlagPill(HealthLogic.bpFlag(s, d))
            pulse.toIntOrNull()?.let { FlagPill(HealthLogic.pulseFlag(it)) }
        }
        Button(onClick = {
            val p = pulse.toIntOrNull()
            if (s == null || d == null || p == null || s !in 60..260 || d !in 30..160 || p !in 30..220 || d >= s) {
                toast(context, "Enter systolic 60-260, diastolic 30-160 (below systolic), pulse 30-220")
            } else {
                vm.addBp(s, d, p, ctx)
                sys = ""; dia = ""; pulse = ""
            }
        }) { Text("Save reading") }
        Hint("Normal < 120/80 · Elevated 120-129 · Stage 1 130-139 or 80-89 · Stage 2 ≥ 140 or ≥ 90.")
    }
    Section("History") {
        if (history.isEmpty()) Hint("No readings yet.")
        history.forEach {
            HistoryRow("${it.systolic}/${it.diastolic} · ${it.pulse} bpm", "${CsvExporter.time(it.ts)} · ${it.context}", HealthLogic.bpFlag(it.systolic, it.diastolic)) { vm.deleteBp(it.id) }
        }
        ExportBar(vm, ExportKind.BP)
    }
}

@Composable
fun SugarScreen(vm: MainViewModel) {
    val context = LocalContext.current
    val history by vm.sugar.collectAsStateWithLifecycle()
    var kind by remember { mutableStateOf(HealthLogic.SUGAR_KINDS.first()) }
    var value by remember { mutableStateOf("") }

    Section("Blood sugar (mg/dL)") {
        Choices(HealthLogic.SUGAR_KINDS, kind) { kind = it }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            NumField("mg/dL", value, { value = it.take(3) }, Modifier.weight(1f))
            value.toIntOrNull()?.let { FlagPill(HealthLogic.sugarFlag(kind, it)) }
        }
        Button(onClick = {
            val v = value.toIntOrNull()
            if (v == null || v !in 20..600) toast(context, "Enter a value between 20 and 600") else { vm.addSugar(kind, v); value = "" }
        }) { Text("Save reading") }
        Hint("Fasting: < 100 normal, 100-125 pre-diabetic, ≥ 126 high. Post-meal / random: < 140 normal, 140-199 elevated, ≥ 200 high. < 70 is low.")
    }
    Section("History") {
        if (history.isEmpty()) Hint("No readings yet.")
        history.forEach {
            HistoryRow("${it.mgdl} mg/dL · ${it.kind}", CsvExporter.time(it.ts), HealthLogic.sugarFlag(it.kind, it.mgdl)) { vm.deleteSugar(it.id) }
        }
        ExportBar(vm, ExportKind.SUGAR)
    }
}

@Composable
fun VitalsScreen(vm: MainViewModel) {
    val context = LocalContext.current
    val history by vm.vitals.collectAsStateWithLifecycle()
    var weight by remember { mutableStateOf("") }
    var spo2 by remember { mutableStateOf("") }
    var sleep by remember { mutableStateOf("") }
    var energy by remember { mutableStateOf("") }

    Section("Vitals") {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            NumField("Weight kg", weight, { weight = it.take(5) }, Modifier.weight(1f), decimal = true)
            NumField("SpO2 %", spo2, { spo2 = it.take(3) }, Modifier.weight(1f))
            NumField("Sleep h", sleep, { sleep = it.take(4) }, Modifier.weight(1f), decimal = true)
        }
        Text("Energy (1 = drained, 5 = great)")
        Choices(listOf("1", "2", "3", "4", "5"), energy) { energy = if (energy == it) "" else it }
        Button(onClick = {
            val w = weight.toDoubleOrNull()?.takeIf { it in 20.0..300.0 }
            val o = spo2.toIntOrNull()?.takeIf { it in 70..100 }
            val s = sleep.toDoubleOrNull()?.takeIf { it in 0.0..24.0 }
            val e = energy.toIntOrNull()
            val typedBad = (weight.isNotEmpty() && w == null) || (spo2.isNotEmpty() && o == null) || (sleep.isNotEmpty() && s == null)
            when {
                typedBad -> toast(context, "Weight 20-300 kg, SpO2 70-100 %, sleep 0-24 h")
                w == null && o == null && s == null && e == null -> toast(context, "Enter at least one value")
                else -> {
                    vm.addVital(w, o, s, e)
                    weight = ""; spo2 = ""; sleep = ""; energy = ""
                }
            }
        }) { Text("Save vitals") }
        Hint("Saving a weight also updates your profile, BMI and water goal.")
    }
    Section("History") {
        if (history.isEmpty()) Hint("No vitals yet.")
        history.forEach { v ->
            val parts = listOfNotNull(
                v.weightKg?.let { "$it kg" }, v.spo2?.let { "SpO2 $it%" },
                v.sleepHours?.let { "sleep ${it}h" }, v.energy?.let { "energy $it/5" }
            )
            HistoryRow(parts.joinToString(" · "), CsvExporter.time(v.ts), v.spo2?.let { HealthLogic.spo2Flag(it) }) { vm.deleteVital(v.id) }
        }
    }
    Section("Export all data") {
        Hint("Save a CSV to Files/Drive or share it to any app.")
        listOf(
            "Water" to ExportKind.WATER, "Blood pressure" to ExportKind.BP, "Sugar" to ExportKind.SUGAR,
            "Vitals" to ExportKind.VITALS, "Medicines & doses" to ExportKind.MEDS, "Health report" to ExportKind.REPORT
        ).forEach { (title, kind) ->
            Text(title, fontWeight = FontWeight.SemiBold)
            ExportBar(vm, kind)
        }
    }
}

@Composable
fun ProfileScreen(vm: MainViewModel) {
    val context = LocalContext.current
    val profile by vm.profile.collectAsStateWithLifecycle()
    var age by remember(profile) { mutableStateOf(profile.age.toString()) }
    var weight by remember(profile) { mutableStateOf(profile.weightKg.toString()) }
    var height by remember(profile) { mutableStateOf(profile.heightCm.toString()) }
    val w = weight.toDoubleOrNull() ?: 0.0
    val h = height.toDoubleOrNull() ?: 0.0
    val bmi = HealthLogic.bmi(w, h)

    Section("Profile") {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            NumField("Age", age, { age = it.take(3) }, Modifier.weight(1f))
            NumField("Weight kg", weight, { weight = it.take(5) }, Modifier.weight(1f), decimal = true)
            NumField("Height cm", height, { height = it.take(5) }, Modifier.weight(1f), decimal = true)
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(String.format(Locale.US, "BMI %.1f", bmi), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            FlagPill(HealthLogic.bmiFlag(bmi))
            androidx.compose.foundation.layout.Spacer(Modifier.width(8.dp))
            Text("Water goal ${HealthLogic.litres(HealthLogic.waterGoalMl(w))}", fontWeight = FontWeight.SemiBold)
        }
        Button(onClick = {
            val a = age.toIntOrNull()
            if (a == null || a !in 1..120 || w !in 20.0..300.0 || h !in 80.0..250.0) {
                toast(context, "Age 1-120, weight 20-300 kg, height 80-250 cm")
            } else {
                vm.saveProfile(a, w, h)
                toast(context, "Profile saved")
            }
        }) { Text("Save profile") }
        Hint("BMI = weight ÷ height². Water goal = weight × 33 ml, kept between 1.8 L and 4.0 L.")
    }
}
