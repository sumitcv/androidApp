package com.hydropulse.UI

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.hydropulse.Data.AuditEntity
import com.hydropulse.Data.BpEntity
import com.hydropulse.Data.CsvExporter
import com.hydropulse.Data.DoseEntity
import com.hydropulse.Data.HealthLogic
import com.hydropulse.Data.HealthReport
import com.hydropulse.Data.HydroDatabase
import com.hydropulse.Data.MedEntity
import com.hydropulse.Data.ProfileEntity
import com.hydropulse.Data.SugarEntity
import com.hydropulse.Data.VitalEntity
import com.hydropulse.Data.WaterLogEntity
import com.hydropulse.Work.Reminders
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate

enum class ExportKind(val fileStem: String) { WATER("water"), BP("bp"), SUGAR("sugar"), VITALS("vitals"), MEDS("meds"), REPORT("health_report") }

@OptIn(ExperimentalCoroutinesApi::class)
class MainViewModel(app: Application) : AndroidViewModel(app) {
    private val dao = HydroDatabase.get(app).dao()

    private fun <T> Flow<T>.state(initial: T): StateFlow<T> = stateIn(viewModelScope, SharingStarted.Eagerly, initial)

    /** Refreshed every minute so the app rolls over to the new day at midnight. */
    val today = MutableStateFlow(LocalDate.now())
    val waterDate = MutableStateFlow(LocalDate.now())

    val profile = dao.profile().map { it ?: ProfileEntity() }.state(ProfileEntity())
    val goalMl = profile.map { HealthLogic.waterGoalMl(it.weightKg) }.state(HealthLogic.waterGoalMl(70.0))
    val waterLogs = waterDate.flatMapLatest { dao.waterOn(it.toString()) }.state(emptyList())
    val waterTotals = today.flatMapLatest { d -> dao.waterTotalsSince(d.minusDays(30).toString()) }
        .map { list -> list.associate { it.date to it.totalMl } }.state(emptyMap())
    val todayMl = combine(waterTotals, today) { totals, d -> totals[d.toString()] ?: 0 }.state(0)
    val bp = dao.recentBp().state(emptyList())
    val sugar = dao.recentSugar().state(emptyList())
    val vitals = dao.recentVitals().state(emptyList())
    val meds = dao.meds().state(emptyList())
    val doses = dao.doses().state(emptyList())
    val audit = dao.recentAudit().state(emptyList())

    val report: StateFlow<HealthReport> = combine(
        combine(profile, today, waterTotals, ::Triple),
        combine(bp, sugar, vitals, ::Triple),
        combine(meds, doses, ::Pair)
    ) { (p, d, w), (b, s, v), (m, ds) ->
        HealthLogic.buildReport(p, d, w, b, s, m, ds, v)
    }.state(HealthLogic.buildReport(ProfileEntity(), LocalDate.now(), emptyMap(), emptyList(), emptyList(), emptyList(), emptyList(), emptyList()))

    init {
        viewModelScope.launch {
            Reminders.apply(getApplication(), (dao.profileNow() ?: ProfileEntity()).reminderOn)
            while (true) {
                delay(60_000)
                val now = LocalDate.now()
                if (now != today.value) {
                    if (waterDate.value == today.value) waterDate.value = now
                    today.value = now
                }
            }
        }
    }

    private fun io(block: suspend () -> Unit) = viewModelScope.launch { block() }

    private suspend fun audit(message: String) = dao.addAudit(AuditEntity(ts = System.currentTimeMillis(), message = message))

    fun shiftWaterDate(days: Long) {
        val next = waterDate.value.plusDays(days)
        if (!next.isAfter(today.value)) waterDate.value = next
    }

    fun addWater(ml: Int) = io {
        if (ml in 1..5000) dao.addWater(WaterLogEntity(date = waterDate.value.toString(), ts = System.currentTimeMillis(), ml = ml))
    }

    fun deleteWater(id: Long) = io { dao.deleteWater(id) }

    fun addBp(sys: Int, dia: Int, pulse: Int, context: String) = io {
        dao.addBp(BpEntity(date = today.value.toString(), ts = System.currentTimeMillis(), systolic = sys, diastolic = dia, pulse = pulse, context = context))
    }

    fun deleteBp(id: Long) = io { dao.deleteBp(id) }

    fun addSugar(kind: String, mgdl: Int) = io {
        dao.addSugar(SugarEntity(date = today.value.toString(), ts = System.currentTimeMillis(), kind = kind, mgdl = mgdl))
    }

    fun deleteSugar(id: Long) = io { dao.deleteSugar(id) }

    fun addVital(weightKg: Double?, spo2: Int?, sleepHours: Double?, energy: Int?) = io {
        dao.addVital(VitalEntity(date = today.value.toString(), ts = System.currentTimeMillis(), weightKg = weightKg, spo2 = spo2, sleepHours = sleepHours, energy = energy))
        // The latest weighed-in value also drives BMI and the water goal.
        if (weightKg != null) dao.saveProfile(profile.value.copy(weightKg = weightKg))
    }

    fun deleteVital(id: Long) = io { dao.deleteVital(id) }

    fun saveProfile(age: Int, weightKg: Double, heightCm: Double) = io {
        dao.saveProfile(profile.value.copy(age = age, weightKg = weightKg, heightCm = heightCm))
    }

    fun setReminder(on: Boolean) = io {
        dao.saveProfile(profile.value.copy(reminderOn = on))
        Reminders.apply(getApplication(), on)
    }

    fun addMed(med: MedEntity) = io {
        val id = dao.addMed(med)
        audit("Added ${med.name} (${med.system}) ${med.dose}, ${med.frequency}x/day at ${med.slotTimes}, ${med.durationDays} days from ${med.startDate} [#$id]")
    }

    fun deleteMed(med: MedEntity) = io {
        dao.deleteDosesFor(med.id)
        dao.deleteMed(med.id)
        audit("Removed course ${med.name} [#${med.id}]")
    }

    fun toggleDose(med: MedEntity, date: LocalDate, slot: String, taken: Boolean) = io {
        if (taken) {
            dao.deleteDose(med.id, date.toString(), slot)
            audit("Undid ${med.name} $slot dose for $date")
        } else {
            dao.addDose(DoseEntity(medId = med.id, date = date.toString(), slot = slot, takenAt = System.currentTimeMillis()))
            audit("Took ${med.name} ${med.dose} ($slot slot) for $date")
        }
    }

    suspend fun csv(kind: ExportKind): Pair<String, String> {
        val d = today.value
        val content = when (kind) {
            ExportKind.WATER -> CsvExporter.water(dao.allWater(), goalMl.value, d)
            ExportKind.BP -> CsvExporter.bp(dao.allBp())
            ExportKind.SUGAR -> CsvExporter.sugar(dao.allSugar())
            ExportKind.VITALS -> CsvExporter.vitals(dao.allVitals())
            ExportKind.MEDS -> CsvExporter.meds(dao.allMeds(), dao.allDoses())
            ExportKind.REPORT -> CsvExporter.report(report.value, d)
        }
        return "hydropulse_${kind.fileStem}_$d.csv" to content
    }
}
