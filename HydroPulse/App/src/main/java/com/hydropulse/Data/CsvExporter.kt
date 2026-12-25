package com.hydropulse.Data

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** Builds CSV text for every section and hands it to the share sheet or a user-picked file. */
object CsvExporter {
    private val TIME_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm").withZone(ZoneId.systemDefault())

    fun time(ts: Long): String = TIME_FORMAT.format(Instant.ofEpochMilli(ts))

    private fun cell(value: Any?): String {
        val text = value?.toString() ?: ""
        return if (text.any { it == ',' || it == '"' || it == '\n' }) "\"" + text.replace("\"", "\"\"") + "\"" else text
    }

    private fun csv(header: List<String>, rows: List<List<Any?>>): String =
        (listOf(header) + rows).joinToString("\n") { row -> row.joinToString(",") { cell(it) } } + "\n"

    fun water(logs: List<WaterLogEntity>, goalMl: Int, today: LocalDate): String {
        val totals = logs.groupBy { it.date }.mapValues { e -> e.value.sumOf { it.ml } }
        val week = (6 downTo 0).map { today.minusDays(it.toLong()).toString() }.map { d ->
            val ml = totals[d] ?: 0
            listOf(d, ml, HealthLogic.litres(ml), goalMl, ml * 100 / goalMl, if (ml >= goalMl) "Met" else "Short")
        }
        return "# Last 7 days\n" +
            csv(listOf("Date", "Total ml", "Total L", "Goal ml", "Percent", "Status"), week) +
            "\n# All entries\n" +
            csv(listOf("Date", "Time", "ml", "Source"), logs.map { listOf(it.date, time(it.ts), it.ml, it.source) })
    }

    fun bp(rows: List<BpEntity>): String = csv(
        listOf("Time", "Systolic", "Diastolic", "Pulse", "Context", "Flag"),
        rows.map { listOf(time(it.ts), it.systolic, it.diastolic, it.pulse, it.context, HealthLogic.bpFlag(it.systolic, it.diastolic).label) }
    )

    fun sugar(rows: List<SugarEntity>): String = csv(
        listOf("Time", "Type", "mg/dL", "Flag"),
        rows.map { listOf(time(it.ts), it.kind, it.mgdl, HealthLogic.sugarFlag(it.kind, it.mgdl).label) }
    )

    fun vitals(rows: List<VitalEntity>): String = csv(
        listOf("Time", "Weight kg", "SpO2 %", "Sleep h", "Energy 1-5"),
        rows.map { listOf(time(it.ts), it.weightKg, it.spo2, it.sleepHours, it.energy) }
    )

    fun meds(meds: List<MedEntity>, doses: List<DoseEntity>): String {
        val names = meds.associate { it.id to it.name }
        return "# Courses\n" + csv(
            listOf("Name", "System", "Start", "End", "Days", "Per day", "Slots", "Dose", "Timing"),
            meds.map { listOf(it.name, it.system, it.startDate, HealthLogic.endDate(it), it.durationDays, it.frequency, it.slotTimes, it.dose, it.timingRule) }
        ) + "\n# Doses taken\n" + csv(
            listOf("Medicine", "Date", "Slot", "Taken at"),
            doses.map { listOf(names[it.medId] ?: "#${it.medId}", it.date, it.slot, time(it.takenAt)) }
        )
    }

    fun report(report: HealthReport, today: LocalDate): String = "# HydroPulse health report $today\n" + csv(
        listOf("Section", "Status", "Headline", "Detail"),
        listOf(listOf("Overall", report.verdict.label, report.narrative, "")) +
            report.cards.map { listOf(it.title, it.level.label, it.headline, it.detail) }
    )

    fun share(context: Context, fileName: String, content: String) {
        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
        val file = File(dir, fileName).apply { writeText(content) }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
        val send = Intent(Intent.ACTION_SEND)
            .setType("text/csv")
            .putExtra(Intent.EXTRA_STREAM, uri)
            .putExtra(Intent.EXTRA_SUBJECT, fileName)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        context.startActivity(Intent.createChooser(send, "Export $fileName").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    fun save(context: Context, uri: Uri, content: String) {
        context.contentResolver.openOutputStream(uri)?.use { it.write(content.toByteArray()) }
    }
}
