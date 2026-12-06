package com.paperaqi.Domain

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import kotlin.math.roundToInt

const val RETENTION_DAYS = 30
const val DAY_MILLIS = 24L * 60 * 60 * 1000
const val HOUR_MILLIS = 60L * 60 * 1000

data class ExposureSummary(
    val averageAQI: Int,
    val minAQI: Int,
    val peakAQI: Int,
    val readingCount: Int
) {
    val averageCategory: AQICategory get() = AQICategory.fromAQI(averageAQI)
}

/** All readings that fall inside one clock hour. */
data class HourExposure(
    val hourStartMillis: Long,
    val averageAQI: Int,
    val minAQI: Int,
    val peakAQI: Int,
    val averagePM25: Double?,
    /** Distinct areas in the order they were visited during this hour. */
    val areaNames: List<String>,
    /** Weather summary of the latest reading in the hour. */
    val weatherSummary: String,
    val readingCount: Int,
    /** True when every reading in the hour came from the last-known place, not a live fix. */
    val isLastKnownOnly: Boolean
)

data class DayExposure(
    val date: LocalDate,
    val averageAQI: Int,
    val minAQI: Int,
    val peakAQI: Int,
    val hoursLogged: Int,
    val areaNames: List<String>
)

/**
 * Pure aggregation over logged readings.
 *
 * Averages are taken over hourly means rather than raw readings, so opening the app ten times in
 * one hour doesn't outweigh the rest of the day.
 */
object ExposureStats {

    fun retentionCutoff(nowMillis: Long): Long = nowMillis - RETENTION_DAYS * DAY_MILLIS

    fun hourStart(timestampMillis: Long, zone: ZoneId): Long =
        Instant.ofEpochMilli(timestampMillis).atZone(zone).truncatedTo(ChronoUnit.HOURS).toInstant().toEpochMilli()

    fun dateOf(timestampMillis: Long, zone: ZoneId): LocalDate =
        Instant.ofEpochMilli(timestampMillis).atZone(zone).toLocalDate()

    /** Hourly buckets, newest hour first. */
    fun hourly(records: List<ExposureRecord>, zone: ZoneId): List<HourExposure> =
        records
            .groupBy { hourStart(it.timestampMillis, zone) }
            .map { (hourStartMillis, inHour) ->
                val chronological = inHour.sortedBy { it.timestampMillis }
                val pmValues = chronological.mapNotNull { it.pm25 }
                HourExposure(
                    hourStartMillis = hourStartMillis,
                    averageAQI = chronological.map { it.aqi }.average().roundToInt(),
                    minAQI = chronological.minOf { it.aqi },
                    peakAQI = chronological.maxOf { it.aqi },
                    averagePM25 = if (pmValues.isEmpty()) null else pmValues.average(),
                    areaNames = chronological.map { it.areaName }.distinct(),
                    weatherSummary = chronological.last().weatherSummary,
                    readingCount = chronological.size,
                    isLastKnownOnly = chronological.all { it.logSource == LogSource.LAST_KNOWN }
                )
            }
            .sortedByDescending { it.hourStartMillis }

    /** Readings from the last [hours] hours (inclusive of the current partial hour). */
    fun lastHours(records: List<ExposureRecord>, nowMillis: Long, zone: ZoneId, hours: Int = 24): List<ExposureRecord> {
        val windowStart = hourStart(nowMillis, zone) - (hours - 1) * HOUR_MILLIS
        return records.filter { it.timestampMillis in windowStart..nowMillis }
    }

    fun recordsOn(records: List<ExposureRecord>, date: LocalDate, zone: ZoneId): List<ExposureRecord> =
        records.filter { dateOf(it.timestampMillis, zone) == date }

    /** Summary over hourly buckets: average of hourly means, lowest hourly minimum, highest hourly peak. */
    fun summarize(hours: List<HourExposure>): ExposureSummary? {
        if (hours.isEmpty()) return null
        return ExposureSummary(
            averageAQI = hours.map { it.averageAQI }.average().roundToInt(),
            minAQI = hours.minOf { it.minAQI },
            peakAQI = hours.maxOf { it.peakAQI },
            readingCount = hours.sumOf { it.readingCount }
        )
    }

    /** Per-day summaries, newest day first. */
    fun daily(records: List<ExposureRecord>, zone: ZoneId): List<DayExposure> =
        records
            .groupBy { dateOf(it.timestampMillis, zone) }
            .map { (date, onDay) ->
                val hours = hourly(onDay, zone)
                val summary = summarize(hours)!!
                DayExposure(
                    date = date,
                    averageAQI = summary.averageAQI,
                    minAQI = summary.minAQI,
                    peakAQI = summary.peakAQI,
                    hoursLogged = hours.size,
                    areaNames = onDay.sortedBy { it.timestampMillis }.map { it.areaName }.distinct()
                )
            }
            .sortedByDescending { it.date }

    /** Summary across days: average of daily averages, so each logged day counts once. */
    fun summarizeDays(days: List<DayExposure>): ExposureSummary? {
        if (days.isEmpty()) return null
        return ExposureSummary(
            averageAQI = days.map { it.averageAQI }.average().roundToInt(),
            minAQI = days.minOf { it.minAQI },
            peakAQI = days.maxOf { it.peakAQI },
            readingCount = days.sumOf { it.hoursLogged }
        )
    }
}
