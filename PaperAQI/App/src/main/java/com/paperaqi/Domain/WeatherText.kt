package com.paperaqi.Domain

import java.util.Locale
import kotlin.math.roundToInt

/** Turns raw numbers into short, plain-language phrases for the UI. */
object WeatherText {

    private val RAIN_CODES = setOf(51, 53, 55, 56, 57, 61, 63, 65, 66, 67, 80, 81, 82)
    private val STORM_CODES = setOf(95, 96, 99)
    private val COMPASS = arrayOf("N", "NE", "E", "SE", "S", "SW", "W", "NW")

    fun describeCode(code: Int?): String = when (code) {
        0 -> "Clear sky"
        1 -> "Mostly clear"
        2 -> "Partly cloudy"
        3 -> "Overcast"
        45, 48 -> "Fog"
        51, 53, 55 -> "Drizzle"
        56, 57 -> "Freezing drizzle"
        61 -> "Light rain"
        63 -> "Rain"
        65 -> "Heavy rain"
        66, 67 -> "Freezing rain"
        71, 73, 75, 77 -> "Snow"
        80, 81 -> "Rain showers"
        82 -> "Heavy showers"
        85, 86 -> "Snow showers"
        95 -> "Thunderstorm"
        96, 99 -> "Thunderstorm with hail"
        else -> "—"
    }

    /**
     * @param currentCode WMO weather code right now
     * @param remainingMaxProbability highest hourly rain chance for the rest of today (%)
     * @param firstLikelyHourLabel e.g. "4 PM" — first remaining hour with ≥ 50 % chance
     * @param dailyProbability daily max rain chance (%)
     * @param dailySumMm total expected precipitation today (mm)
     */
    fun rainSummary(
        currentCode: Int?,
        remainingMaxProbability: Int?,
        firstLikelyHourLabel: String?,
        dailyProbability: Int?,
        dailySumMm: Double?
    ): String {
        if (currentCode != null && currentCode in STORM_CODES) return "Thunderstorm now — stay indoors if you can"
        if (currentCode != null && currentCode in RAIN_CODES) return "Raining now — carry an umbrella"
        val chance = remainingMaxProbability ?: dailyProbability
        val sum = dailySumMm ?: 0.0
        return when {
            chance == null && sum <= 0.1 -> "No rain expected today"
            chance == null -> String.format(Locale.US, "Some rain expected today (%.1f mm)", sum)
            chance >= 70 -> {
                val whenText = firstLikelyHourLabel?.let { " around $it" } ?: " later today"
                "Rain likely$whenText ($chance%) — take an umbrella"
            }
            chance >= 50 -> {
                val whenText = firstLikelyHourLabel?.let { " from about $it" } ?: ""
                "Good chance of rain$whenText ($chance%)"
            }
            chance >= 25 -> "Small chance of a passing shower ($chance%)"
            else -> "No rain expected today ($chance%)"
        }
    }

    fun temperatureFeel(celsius: Double?): String = when {
        celsius == null -> ""
        celsius < 5 -> "very cold"
        celsius < 12 -> "cold"
        celsius < 18 -> "cool"
        celsius < 26 -> "pleasant"
        celsius < 32 -> "warm"
        celsius < 38 -> "hot"
        else -> "very hot"
    }

    fun windText(speedKmh: Double?, directionDeg: Double?): String {
        if (speedKmh == null) return "—"
        val speed = speedKmh.roundToInt()
        val direction = directionDeg?.let { " from ${compass(it)}" } ?: ""
        val feel = when {
            speedKmh < 2 -> "calm"
            speedKmh < 12 -> "light breeze"
            speedKmh < 29 -> "breezy"
            speedKmh < 50 -> "windy"
            else -> "very windy"
        }
        return "$speed km/h$direction · $feel"
    }

    fun visibilityText(km: Double?): String {
        if (km == null) return "—"
        val value = if (km >= 10) km.roundToInt().toString() else String.format(Locale.US, "%.1f", km)
        val feel = when {
            km < 1 -> "very poor (fog/smog)"
            km < 4 -> "hazy"
            km < 10 -> "fair"
            else -> "clear"
        }
        return "$value km · $feel"
    }

    fun uvText(uv: Double?): String {
        if (uv == null) return "—"
        val rounded = uv.roundToInt()
        val feel = when {
            uv < 3 -> "Low"
            uv < 6 -> "Moderate"
            uv < 8 -> "High"
            uv < 11 -> "Very high"
            else -> "Extreme"
        }
        return "$rounded · $feel"
    }

    fun outdoorTip(snapshot: AirWeatherSnapshot): String {
        val rainLikely = snapshot.rainSummary.startsWith("Rain") ||
            snapshot.rainSummary.startsWith("Thunder") ||
            snapshot.rainSummary.startsWith("Good chance")
        val uv = snapshot.uvIndex ?: 0.0
        val temp = snapshot.temperatureNow
        return when {
            snapshot.category == AQICategory.SEVERE || snapshot.category == AQICategory.VERY_POOR ->
                "Skip outdoor walks today; keep windows shut and wear an N95 if you must go out."
            snapshot.category == AQICategory.POOR ->
                "Keep walks short and easy; children, elders and asthmatics should stay indoors."
            rainLikely -> "Rain on the cards — plan a covered walk or carry an umbrella."
            temp != null && temp >= 36 -> "Very hot — walk only early morning or after sunset and carry water."
            uv >= 8 -> "Strong sun — walk before 10 AM or after 4 PM, and wear a cap."
            temp != null && temp < 8 -> "Chilly out — layer up before your walk."
            snapshot.category == AQICategory.MODERATE ->
                "Okay for a relaxed walk; sensitive groups should avoid long exertion."
            else -> "Good time for a walk or run outdoors."
        }
    }

    fun formatAgo(thenMillis: Long, nowMillis: Long): String {
        val minutes = ((nowMillis - thenMillis) / 60_000L).coerceAtLeast(0)
        return when {
            minutes < 1 -> "just now"
            minutes < 60 -> "${minutes}m ago"
            minutes < 60 * 24 -> "${minutes / 60}h ago"
            else -> "${minutes / (60 * 24)}d ago"
        }
    }

    fun formatTemp(celsius: Double?): String =
        celsius?.let { "${it.roundToInt()}°C" } ?: "—"

    private fun compass(degrees: Double): String {
        val index = (((degrees % 360) + 360) % 360 / 45.0).roundToInt() % 8
        return COMPASS[index]
    }
}
