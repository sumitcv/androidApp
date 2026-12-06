package com.paperaqi.Domain

import java.util.Locale

/** CPCB (India) National AQI categories. */
enum class AQICategory(
    val label: String,
    val shortLabel: String,
    val lowerBound: Int,
    val upperBound: Int
) {
    GOOD("Good", "GOOD", 0, 50),
    SATISFACTORY("Satisfactory", "SAT", 51, 100),
    MODERATE("Moderate", "MOD", 101, 200),
    POOR("Poor", "POOR", 201, 300),
    VERY_POOR("Very Poor", "V.POOR", 301, 400),
    SEVERE("Severe", "SEV", 401, 500);

    companion object {
        fun fromAQI(aqi: Int): AQICategory = when {
            aqi <= 50 -> GOOD
            aqi <= 100 -> SATISFACTORY
            aqi <= 200 -> MODERATE
            aqi <= 300 -> POOR
            aqi <= 400 -> VERY_POOR
            else -> SEVERE
        }
    }
}

/** Instantaneous pollutant concentrations. µg/m³ for all except [co], which is mg/m³. */
data class PollutantValues(
    val pm25: Double?,
    val pm10: Double?,
    val no2: Double?,
    val o3: Double?,
    val so2: Double?,
    val co: Double?
) {
    fun valueOf(pollutant: Pollutant): Double? = when (pollutant) {
        Pollutant.PM25 -> pm25
        Pollutant.PM10 -> pm10
        Pollutant.NO2 -> no2
        Pollutant.O3 -> o3
        Pollutant.SO2 -> so2
        Pollutant.CO -> co
    }
}

/** Everything the UI needs for one location, computed once per fetch (also cached on disk). */
data class AirWeatherSnapshot(
    val aqi: Int,
    val category: AQICategory,
    val dominantPollutant: Pollutant,
    val minAQI24h: Int?,
    val maxAQI24h: Int?,
    val pollutants: PollutantValues,
    val temperatureNow: Double?,
    val temperatureMin: Double?,
    val temperatureMax: Double?,
    val weatherDescription: String,
    val rainSummary: String,
    val windSpeedKmh: Double?,
    val windDirectionDeg: Double?,
    val visibilityKm: Double?,
    val uvIndex: Double?,
    val fetchedAtMillis: Long
)

data class HeroData(
    val placeName: String,
    val latitude: Double,
    val longitude: Double,
    val snapshot: AirWeatherSnapshot
)

data class GeoPlace(
    val name: String,
    val region: String,
    val latitude: Double,
    val longitude: Double
)

/** CPCB AQI is an Indian index, so city search prefers Indian matches ("Bangalore" → Bengaluru, not Pakistan). */
const val PREFERRED_COUNTRY_CODE = "IN"

data class GeocodeMatch(val place: GeoPlace, val countryCode: String?) {
    val isPreferredCountry: Boolean get() = countryCode.equals(PREFERRED_COUNTRY_CODE, ignoreCase = true)
}

data class PinnedCity(
    val id: String,
    val name: String,
    val region: String,
    val latitude: Double,
    val longitude: Double,
    val aqi: Int?,
    val category: AQICategory?,
    val temperatureC: Double?,
    val pm25: Double?,
    val updatedAtMillis: Long?
) {
    companion object {
        fun idFor(latitude: Double, longitude: Double): String =
            String.format(Locale.US, "%.3f,%.3f", latitude, longitude)

        fun fromPlace(place: GeoPlace): PinnedCity = PinnedCity(
            id = idFor(place.latitude, place.longitude),
            name = place.name,
            region = place.region,
            latitude = place.latitude,
            longitude = place.longitude,
            aqi = null,
            category = null,
            temperatureC = null,
            pm25 = null,
            updatedAtMillis = null
        )
    }
}

enum class LocationIssue { PERMISSION_DENIED, LOCATION_OFF, UNAVAILABLE }

/** Pinned-table sort key. [ADDED] keeps the order cities were pinned in (newest first). */
enum class SortField(val label: String) {
    ADDED("Added"),
    AQI("AQI"),
    TEMP("Temp"),
    PM25("PM2.5")
}

data class PinnedSort(val field: SortField = SortField.ADDED, val isDescending: Boolean = true) {

    /** Tapping the active field flips direction; a new field starts high-to-low (worst first). */
    fun select(newField: SortField): PinnedSort = when {
        newField == SortField.ADDED -> PinnedSort(SortField.ADDED, true)
        newField == field -> copy(isDescending = !isDescending)
        else -> PinnedSort(newField, true)
    }

    /** Cities with no value yet always sink to the bottom, whatever the direction. */
    fun apply(cities: List<PinnedCity>): List<PinnedCity> {
        val selector: (PinnedCity) -> Double? = when (field) {
            SortField.ADDED -> return cities
            SortField.AQI -> { city -> city.aqi?.toDouble() }
            SortField.TEMP -> { city -> city.temperatureC }
            SortField.PM25 -> { city -> city.pm25 }
        }
        val (withValue, withoutValue) = cities.partition { selector(it) != null }
        val sorted = if (isDescending) {
            withValue.sortedByDescending { selector(it) }
        } else {
            withValue.sortedBy { selector(it) }
        }
        return sorted + withoutValue
    }

    fun encode(): String = "${field.name}:${if (isDescending) "desc" else "asc"}"

    companion object {
        fun decode(raw: String?): PinnedSort {
            if (raw.isNullOrBlank()) return PinnedSort()
            val field = SortField.entries.firstOrNull { it.name == raw.substringBefore(':') } ?: return PinnedSort()
            return PinnedSort(field, raw.substringAfter(':') != "asc")
        }
    }
}
