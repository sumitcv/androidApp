package com.paperaqi.Domain

import kotlin.math.ceil
import kotlin.math.roundToInt

/**
 * One linear segment of the CPCB breakpoint table:
 * concentration [concLow, concHigh] maps to index [indexLow, indexHigh].
 */
data class Breakpoint(
    val concLow: Double,
    val concHigh: Double,
    val indexLow: Int,
    val indexHigh: Int
)

/**
 * CPCB pollutants with their averaging period and breakpoints.
 * Breakpoints are treated as continuous (the upper edge of one band equals the lower edge
 * of the next) so fractional model values interpolate smoothly. CPCB leaves the top band
 * open-ended; the upper concentration used here for the 401–500 band is a common
 * convention, and the result is capped at 500.
 */
enum class Pollutant(
    val label: String,
    val unit: String,
    val averagingHours: Int,
    val breakpoints: List<Breakpoint>
) {
    PM25(
        "PM2.5", "µg/m³", 24, bands(0.0, 30.0, 60.0, 90.0, 120.0, 250.0, 380.0)
    ),
    PM10(
        "PM10", "µg/m³", 24, bands(0.0, 50.0, 100.0, 250.0, 350.0, 430.0, 600.0)
    ),
    NO2(
        "NO2", "µg/m³", 24, bands(0.0, 40.0, 80.0, 180.0, 280.0, 400.0, 800.0)
    ),
    O3(
        "O3", "µg/m³", 8, bands(0.0, 50.0, 100.0, 168.0, 208.0, 748.0, 1000.0)
    ),
    SO2(
        "SO2", "µg/m³", 24, bands(0.0, 40.0, 80.0, 380.0, 800.0, 1600.0, 2400.0)
    ),
    CO(
        "CO", "mg/m³", 8, bands(0.0, 1.0, 2.0, 10.0, 17.0, 34.0, 50.0)
    );
}

private val INDEX_EDGES = intArrayOf(0, 50, 100, 200, 300, 400, 500)

private fun bands(vararg edges: Double): List<Breakpoint> =
    (0 until edges.size - 1).map { i ->
        Breakpoint(edges[i], edges[i + 1], INDEX_EDGES[i], INDEX_EDGES[i + 1])
    }

/** Hourly concentration series aligned to the same time axis. CO is in µg/m³ as delivered by Open-Meteo. */
data class HourlySeries(
    val pm25: List<Double?>,
    val pm10: List<Double?>,
    val no2: List<Double?>,
    val o3: List<Double?>,
    val so2: List<Double?>,
    val coMicrograms: List<Double?>
) {
    val size: Int get() = maxOf(pm25.size, pm10.size)

    fun seriesFor(pollutant: Pollutant): List<Double?> = when (pollutant) {
        Pollutant.PM25 -> pm25
        Pollutant.PM10 -> pm10
        Pollutant.NO2 -> no2
        Pollutant.O3 -> o3
        Pollutant.SO2 -> so2
        Pollutant.CO -> coMicrograms
    }
}

data class AQIReading(
    val aqi: Int,
    val dominant: Pollutant,
    val subIndices: Map<Pollutant, Int>
)

object CPCBAQICalculator {

    private const val MIN_COVERAGE = 0.5
    private const val MAX_AQI = 500

    /** Sub-index for a single averaged concentration (CO in mg/m³). */
    fun subIndex(pollutant: Pollutant, concentration: Double): Int {
        if (concentration <= 0.0) return 0
        val table = pollutant.breakpoints
        val band = table.firstOrNull { concentration <= it.concHigh } ?: table.last()
        val ratio = (concentration - band.concLow) / (band.concHigh - band.concLow)
        val index = band.indexLow + ratio * (band.indexHigh - band.indexLow)
        return index.roundToInt().coerceIn(0, MAX_AQI)
    }

    /**
     * CPCB AQI at hour [index], using a trailing 24 h mean for PM2.5, PM10, NO2, SO2
     * and a trailing 8 h mean for O3 and CO. Returns null when neither PM value is available.
     */
    fun readingAt(series: HourlySeries, index: Int): AQIReading? {
        if (index < 0) return null
        val subIndices = mutableMapOf<Pollutant, Int>()
        for (pollutant in Pollutant.entries) {
            val average = trailingMean(series.seriesFor(pollutant), index, pollutant.averagingHours)
                ?: continue
            val concentration = if (pollutant == Pollutant.CO) average / 1000.0 else average
            subIndices[pollutant] = subIndex(pollutant, concentration)
        }
        if (Pollutant.PM25 !in subIndices && Pollutant.PM10 !in subIndices) return null
        val dominant = subIndices.maxBy { it.value }
        return AQIReading(dominant.value, dominant.key, subIndices)
    }

    /** Min and max hourly AQI over the 24 hours ending at [index]. */
    fun range24h(series: HourlySeries, index: Int): Pair<Int, Int>? {
        val values = ((index - 23).coerceAtLeast(0)..index).mapNotNull { readingAt(series, it)?.aqi }
        if (values.isEmpty()) return null
        return values.min() to values.max()
    }

    private fun trailingMean(values: List<Double?>, endIndex: Int, hours: Int): Double? {
        if (endIndex >= values.size) return null
        val start = (endIndex - hours + 1).coerceAtLeast(0)
        val window = (start..endIndex).mapNotNull { values[it] }.filter { it >= 0.0 }
        val needed = ceil(hours * MIN_COVERAGE).toInt()
        if (window.size < needed) return null
        return window.average()
    }
}
