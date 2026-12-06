package com.paperaqi.Data

import com.paperaqi.Domain.AQICategory
import com.paperaqi.Domain.AirWeatherSnapshot
import com.paperaqi.Domain.CPCBAQICalculator
import com.paperaqi.Domain.GeoPlace
import com.paperaqi.Domain.GeocodeMatch
import com.paperaqi.Domain.PREFERRED_COUNTRY_CODE
import com.paperaqi.Domain.HourlySeries
import com.paperaqi.Domain.PollutantValues
import com.paperaqi.Domain.WeatherText
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import java.io.IOException
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

class DataUnavailableException(message: String) : IOException(message)

class AirWeatherRepository(private val api: OpenMeteoAPI) {

    private val hourKeyFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH", Locale.US)

    suspend fun fetchSnapshot(latitude: Double, longitude: Double): AirWeatherSnapshot = coroutineScope {
        val airDeferred = async {
            api.airQuality(
                latitude = latitude,
                longitude = longitude,
                hourly = AIR_QUALITY_HOURLY_FIELDS,
                timezone = "auto",
                pastDays = 2,
                forecastDays = 1
            )
        }
        val weatherDeferred = async {
            api.forecast(
                latitude = latitude,
                longitude = longitude,
                current = WEATHER_CURRENT_FIELDS,
                hourly = WEATHER_HOURLY_FIELDS,
                daily = WEATHER_DAILY_FIELDS,
                timezone = "auto",
                forecastDays = 1
            )
        }
        buildSnapshot(airDeferred.await(), weatherDeferred.await())
    }

    /** Best Open-Meteo match: the top Indian result if any, else the top result overall. */
    suspend fun geocode(query: String): GeocodeMatch? {
        val candidates = api.searchPlace(name = query, count = GEOCODE_CANDIDATES, language = "en", format = "json")
            .results
            .orEmpty()
            .filter { it.latitude != null && it.longitude != null && !it.name.isNullOrBlank() }
        val result = candidates.firstOrNull { it.countryCode.equals(PREFERRED_COUNTRY_CODE, ignoreCase = true) }
            ?: candidates.firstOrNull()
            ?: return null
        val name = result.name.orEmpty()
        val region = listOfNotNull(result.admin1, result.country)
            .filter { it.isNotBlank() && it != name }
            .distinct()
            .joinToString(", ")
        return GeocodeMatch(GeoPlace(name, region, result.latitude ?: 0.0, result.longitude ?: 0.0), result.countryCode)
    }

    private fun buildSnapshot(air: AirQualityResponse, weather: ForecastResponse): AirWeatherSnapshot {
        val hourly = air.hourly ?: throw DataUnavailableException("No air-quality data for this place")
        val times = hourly.time.orEmpty()
        val series = HourlySeries(
            pm25 = hourly.pm25.orEmpty(),
            pm10 = hourly.pm10.orEmpty(),
            no2 = hourly.nitrogenDioxide.orEmpty(),
            o3 = hourly.ozone.orEmpty(),
            so2 = hourly.sulphurDioxide.orEmpty(),
            coMicrograms = hourly.carbonMonoxide.orEmpty()
        )

        var nowIndex = currentHourIndex(times, air.utcOffsetSeconds ?: 0)
        while (nowIndex > 0 && series.pm25.getOrNull(nowIndex) == null && series.pm10.getOrNull(nowIndex) == null) {
            nowIndex--
        }
        val reading = CPCBAQICalculator.readingAt(series, nowIndex)
            ?: throw DataUnavailableException("Air-quality data unavailable for this place")
        val range = CPCBAQICalculator.range24h(series, nowIndex)

        val pollutants = PollutantValues(
            pm25 = series.pm25.getOrNull(nowIndex),
            pm10 = series.pm10.getOrNull(nowIndex),
            no2 = series.no2.getOrNull(nowIndex),
            o3 = series.o3.getOrNull(nowIndex),
            so2 = series.so2.getOrNull(nowIndex),
            co = series.coMicrograms.getOrNull(nowIndex)?.div(1000.0)
        )

        val current = weather.current
        val wxHourly = weather.hourly
        val wxTimes = wxHourly?.time.orEmpty()
        val wxIndex = currentHourIndex(wxTimes, weather.utcOffsetSeconds ?: 0)
        val daily = weather.daily

        val remainingProbabilities = wxHourly?.precipitationProbability.orEmpty()
            .withIndex()
            .filter { it.index >= wxIndex && it.value != null }
        val remainingMax = remainingProbabilities.maxOfOrNull { it.value ?: 0 }
        val firstLikely = remainingProbabilities.firstOrNull { (it.value ?: 0) >= 50 }
            ?.let { hourLabel(wxTimes.getOrNull(it.index)) }

        val rainSummary = WeatherText.rainSummary(
            currentCode = current?.weatherCode,
            remainingMaxProbability = remainingMax,
            firstLikelyHourLabel = firstLikely,
            dailyProbability = daily?.precipitationProbabilityMax?.firstOrNull(),
            dailySumMm = daily?.precipitationSum?.firstOrNull()
        )

        val visibilityMeters = wxHourly?.visibility?.getOrNull(wxIndex)
        val uv = wxHourly?.uvIndex?.getOrNull(wxIndex) ?: daily?.uvIndexMax?.firstOrNull()

        return AirWeatherSnapshot(
            aqi = reading.aqi,
            category = AQICategory.fromAQI(reading.aqi),
            dominantPollutant = reading.dominant,
            minAQI24h = range?.first,
            maxAQI24h = range?.second,
            pollutants = pollutants,
            temperatureNow = current?.temperature,
            temperatureMin = daily?.temperatureMin?.firstOrNull(),
            temperatureMax = daily?.temperatureMax?.firstOrNull(),
            weatherDescription = WeatherText.describeCode(current?.weatherCode),
            rainSummary = rainSummary,
            windSpeedKmh = current?.windSpeed,
            windDirectionDeg = current?.windDirection,
            visibilityKm = visibilityMeters?.div(1000.0),
            uvIndex = uv,
            fetchedAtMillis = System.currentTimeMillis()
        )
    }

    /** Index of the hourly slot for "now" in the location's local time (ISO strings sort lexically). */
    private fun currentHourIndex(times: List<String>, utcOffsetSeconds: Int): Int {
        if (times.isEmpty()) return -1
        val key = LocalDateTime.now(ZoneOffset.ofTotalSeconds(utcOffsetSeconds)).format(hourKeyFormatter)
        val exact = times.indexOfFirst { it.startsWith(key) }
        if (exact >= 0) return exact
        val before = times.indexOfLast { it.take(13) <= key }
        return if (before >= 0) before else 0
    }

    private companion object {
        const val GEOCODE_CANDIDATES = 10
    }

    private fun hourLabel(isoTime: String?): String? {
        val hour = isoTime?.substringAfter('T')?.take(2)?.toIntOrNull() ?: return null
        return when {
            hour == 0 -> "midnight"
            hour == 12 -> "noon"
            hour < 12 -> "$hour AM"
            else -> "${hour - 12} PM"
        }
    }
}
