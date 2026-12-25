package com.hydropulse.UI

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.hydropulse.Data.CsvExporter
import com.hydropulse.Data.DayStatus
import com.hydropulse.Data.HealthLogic
import com.hydropulse.Data.MedEntity
import java.time.LocalDate
import java.time.temporal.ChronoUnit

private fun statusColor(status: DayStatus): Color = when (status) {
    DayStatus.DONE -> Color(0xFF1E8E3E)
    DayStatus.PARTIAL -> Color(0xFFE0A100)
    DayStatus.MISSED -> Color(0xFFC62828)
    DayStatus.PENDING -> Color(0xFF90CAF9)
    DayStatus.UPCOMING -> Color(0xFFE3E8EC)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MedsScreen(vm: MainViewModel) {
    val meds by vm.meds.collectAsStateWithLifecycle()
    val doses by vm.doses.collectAsStateWithLifecycle()
    val audit by vm.audit.collectAsStateWithLifecycle()
    val today by vm.today.collectAsStateWithLifecycle()
    val takenKeys = doses.map { "${it.medId}|${it.date}|${it.slot}" }.toSet()
    val takenPerDay = doses.groupBy { "${it.medId}|${it.date}" }.mapValues { it.value.size }
    var toDelete by remember { mutableStateOf<MedEntity?>(null) }

    AddMedicineForm(today) { vm.addMed(it) }

    val activeToday = meds.filter { HealthLogic.isActiveOn(it, today) }
    val (taken, due) = HealthLogic.dosesOn(meds, doses, today)
    Section("Today's checklist", trailing = { Text("$taken/$due", fontWeight = FontWeight.Bold) }) {
        if (activeToday.isEmpty()) Hint("No course is active today.")
        activeToday.forEach { med ->
            Text("${med.name} · ${med.dose}", fontWeight = FontWeight.SemiBold)
            Hint("${med.system} · ${med.timingRule}")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                med.slots.forEach { slot ->
                    val isTaken = "${med.id}|$today|$slot" in takenKeys
                    FilterChip(
                        selected = isTaken,
                        onClick = { vm.toggleDose(med, today, slot, isTaken) },
                        label = { Text(if (isTaken) "✓ $slot" else slot) }
                    )
                }
            }
        }
    }

    Section("Course grid") {
        if (meds.isEmpty()) Hint("No medicines added yet.")
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            listOf("Done" to DayStatus.DONE, "Partial" to DayStatus.PARTIAL, "Missed" to DayStatus.MISSED, "Today" to DayStatus.PENDING, "Ahead" to DayStatus.UPCOMING)
                .forEach { (label, status) ->
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                        Box(Modifier.size(10.dp)) { Surface(color = statusColor(status), shape = RoundedCornerShape(2.dp), modifier = Modifier.size(10.dp)) {} }
                        Text(label, fontSize = 11.sp)
                    }
                }
        }
        meds.forEach { med ->
            val start = LocalDate.parse(med.startDate)
            val dayNo = ChronoUnit.DAYS.between(start, today) + 1
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("${med.name} · ${med.frequency}x/day", fontWeight = FontWeight.SemiBold)
                    Hint(
                        "${med.startDate} → ${HealthLogic.endDate(med)} · " + when {
                            dayNo < 1 -> "starts in ${1 - dayNo} day(s)"
                            dayNo > med.durationDays -> "completed"
                            else -> "day $dayNo of ${med.durationDays}"
                        }
                    )
                }
                TextButton(onClick = { toDelete = med }) { Text("Remove", color = Color(0xFFC62828)) }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                (0 until med.durationDays).forEach { i ->
                    val date = start.plusDays(i.toLong())
                    val status = HealthLogic.dayStatus(med, date, takenPerDay["${med.id}|$date"] ?: 0, today)
                    Surface(
                        color = statusColor(status),
                        shape = RoundedCornerShape(4.dp),
                        border = if (date == today) BorderStroke(2.dp, MaterialTheme.colorScheme.primary) else null,
                        modifier = Modifier.size(28.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text("${i + 1}", fontSize = 11.sp, color = if (status == DayStatus.UPCOMING) Color.DarkGray else Color.White)
                        }
                    }
                }
            }
        }
        ExportBar(vm, ExportKind.MEDS)
    }

    Section("Audit log") {
        if (audit.isEmpty()) Hint("Every course change and dose is recorded here with a timestamp.")
        audit.forEach { Text("${CsvExporter.time(it.ts)}  ${it.message}", style = MaterialTheme.typography.bodySmall) }
    }

    toDelete?.let { med ->
        AlertDialog(
            onDismissRequest = { toDelete = null },
            title = { Text("Remove ${med.name}?") },
            text = { Text("The course and its dose history will be deleted. The audit log keeps a record.") },
            confirmButton = { TextButton(onClick = { vm.deleteMed(med); toDelete = null }) { Text("Remove") } },
            dismissButton = { TextButton(onClick = { toDelete = null }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun AddMedicineForm(today: LocalDate, onAdd: (MedEntity) -> Unit) {
    var name by remember { mutableStateOf("") }
    var system by remember { mutableStateOf(HealthLogic.MED_SYSTEMS.first()) }
    var start by remember(today) { mutableStateOf(today.toString()) }
    var days by remember { mutableStateOf("10") }
    var frequency by remember { mutableStateOf(2) }
    var slots by remember { mutableStateOf(HealthLogic.DEFAULT_SLOTS.getValue(2)) }
    var dose by remember { mutableStateOf("1 tablet") }
    var timing by remember { mutableStateOf(HealthLogic.TIMING_RULES.first()) }
    var error by remember { mutableStateOf("") }

    Section("Add medicine") {
        TextInput("Medicine name", name, { name = it.take(40) })
        Choices(HealthLogic.MED_SYSTEMS, system) { system = it }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextInput("Start (yyyy-MM-dd)", start, { start = it.take(10) }, Modifier.weight(1.4f))
            NumField("Days", days, { days = it.take(3) }, Modifier.weight(1f))
        }
        Text("Frequency")
        Choices((1..4).map { "${it}x/day" }, "${frequency}x/day") {
            frequency = it.first().digitToInt()
            slots = HealthLogic.DEFAULT_SLOTS.getValue(frequency)
        }
        TextInput("Slot times (HH:mm, comma-separated)", slots, { slots = it.take(30) })
        TextInput("Dose (e.g. 1 tablet, 5 ml, 4 pills)", dose, { dose = it.take(30) })
        Choices(HealthLogic.TIMING_RULES, timing) { timing = it }
        if (error.isNotEmpty()) Text(error, color = Color(0xFFC62828))
        Button(onClick = {
            val startDate = runCatching { LocalDate.parse(start) }.getOrNull()
            val dayCount = days.toIntOrNull()
            val normalised = HealthLogic.normaliseSlots(slots, frequency)
            error = when {
                name.isBlank() -> "Enter a medicine name."
                startDate == null -> "Start date must look like $today."
                dayCount == null || dayCount !in 1..365 -> "Duration must be 1-365 days."
                normalised == null -> "Enter exactly $frequency valid time(s) like 08:00."
                dose.isBlank() -> "Enter a dose."
                else -> ""
            }
            if (error.isEmpty() && startDate != null && dayCount != null && normalised != null) {
                onAdd(MedEntity(name = name.trim(), system = system, startDate = startDate.toString(), durationDays = dayCount, frequency = frequency, slotTimes = normalised, dose = dose.trim(), timingRule = timing))
                name = ""
            }
        }) { Text("Add course") }
    }
}
