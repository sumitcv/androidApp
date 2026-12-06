package com.paperaqi.Domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

class ExposureStatsTest {

    private val zone: ZoneId = ZoneId.of("Asia/Kolkata")

    private fun at(year: Int, month: Int, day: Int, hour: Int, minute: Int = 0): Long =
        LocalDateTime.of(year, month, day, hour, minute).atZone(zone).toInstant().toEpochMilli()

    private fun reading(
        timestampMillis: Long,
        aqi: Int,
        area: String = "Kadugodi, Bengaluru",
        pm25: Double? = 20.0,
        source: LogSource = LogSource.APP
    ) = ExposureRecord(
        timestampMillis = timestampMillis,
        areaName = area,
        latitude = 12.99,
        longitude = 77.76,
        aqi = aqi,
        pm25 = pm25,
        temperatureC = 27.0,
        weatherSummary = "27°C · Overcast",
        source = source.name
    )

    @Test
    fun hourlyGroupsReadingsByClockHourNewestFirst() {
        val records = listOf(
            reading(at(2026, 12, 6, 9, 5), 100, area = "Home"),
            reading(at(2026, 12, 6, 9, 50), 140, area = "Office"),
            reading(at(2026, 12, 6, 10, 10), 90, area = "Office")
        )

        val hours = ExposureStats.hourly(records, zone)

        assertEquals(2, hours.size)
        assertEquals(at(2026, 12, 6, 10), hours[0].hourStartMillis)
        val nineOClock = hours[1]
        assertEquals(120, nineOClock.averageAQI)
        assertEquals(100, nineOClock.minAQI)
        assertEquals(140, nineOClock.peakAQI)
        assertEquals(listOf("Home", "Office"), nineOClock.areaNames)
        assertEquals(2, nineOClock.readingCount)
    }

    @Test
    fun summaryAveragesHourlyMeansSoManyReadingsInOneHourDoNotDominate() {
        val records = List(10) { reading(at(2026, 12, 6, 8, it * 5), 300) } +
            reading(at(2026, 12, 6, 9, 0), 100)

        val summary = ExposureStats.summarize(ExposureStats.hourly(records, zone))!!

        assertEquals(200, summary.averageAQI)
        assertEquals(100, summary.minAQI)
        assertEquals(300, summary.peakAQI)
        assertEquals(11, summary.readingCount)
    }

    @Test
    fun summaryOfNothingIsNull() {
        assertNull(ExposureStats.summarize(emptyList()))
        assertNull(ExposureStats.summarizeDays(emptyList()))
    }

    @Test
    fun dailySplitsAtLocalMidnight() {
        val records = listOf(
            reading(at(2026, 12, 5, 23, 30), 200),
            reading(at(2026, 12, 6, 0, 30), 100)
        )

        val days = ExposureStats.daily(records, zone)

        assertEquals(listOf(LocalDate.of(2026, 12, 6), LocalDate.of(2026, 12, 5)), days.map { it.date })
        assertEquals(100, days[0].averageAQI)
        assertEquals(200, days[1].averageAQI)
    }

    @Test
    fun lastHoursKeepsTheCurrentHourAndThePrevious23() {
        val now = at(2026, 12, 6, 16, 30)
        val records = listOf(
            reading(at(2026, 12, 5, 16, 59), 50),
            reading(at(2026, 12, 5, 17, 0), 60),
            reading(at(2026, 12, 6, 16, 10), 70)
        )

        val recent = ExposureStats.lastHours(records, now, zone)

        assertEquals(listOf(60, 70), recent.map { it.aqi })
    }

    @Test
    fun lastKnownFlagOnlyWhenEveryReadingInTheHourIsLastKnown() {
        val records = listOf(
            reading(at(2026, 12, 6, 3, 0), 80, source = LogSource.LAST_KNOWN),
            reading(at(2026, 12, 6, 4, 0), 80, source = LogSource.LAST_KNOWN),
            reading(at(2026, 12, 6, 4, 20), 80, source = LogSource.APP)
        )

        val hours = ExposureStats.hourly(records, zone)

        assertTrue(hours.first { it.hourStartMillis == at(2026, 12, 6, 3) }.isLastKnownOnly)
        assertTrue(!hours.first { it.hourStartMillis == at(2026, 12, 6, 4) }.isLastKnownOnly)
    }

    @Test
    fun retentionCutoffIsThirtyDaysBack() {
        val now = at(2026, 12, 6, 12)
        assertEquals(at(2026, 11, 6, 12), ExposureStats.retentionCutoff(now))
    }

    @Test
    fun missingPm25IsIgnoredInTheHourlyMean() {
        val records = listOf(
            reading(at(2026, 12, 6, 7, 0), 100, pm25 = null),
            reading(at(2026, 12, 6, 7, 30), 100, pm25 = 40.0)
        )

        assertEquals(40.0, ExposureStats.hourly(records, zone).single().averagePM25!!, 0.001)
    }
}
