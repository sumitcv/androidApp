package com.paperaqi.Data

import com.google.gson.annotations.SerializedName
import retrofit2.http.GET
import retrofit2.http.Query

const val OPEN_METEO_FORECAST_BASE_URL = "https://api.open-meteo.com/"
const val OPEN_METEO_AIR_QUALITY_URL = "https://air-quality-api.open-meteo.com/v1/air-quality"
const val OPEN_METEO_GEOCODING_URL = "https://geocoding-api.open-meteo.com/v1/search"

const val AIR_QUALITY_HOURLY_FIELDS =
    "pm10,pm2_5,carbon_monoxide,nitrogen_dioxide,sulphur_dioxide,ozone"
const val WEATHER_CURRENT_FIELDS =
    "temperature_2m,weather_code,wind_speed_10m,wind_direction_10m"
const val WEATHER_HOURLY_FIELDS =
    "visibility,uv_index,precipitation_probability"
const val WEATHER_DAILY_FIELDS =
    "temperature_2m_max,temperature_2m_min,precipitation_probability_max,precipitation_sum,uv_index_max"

/** Open-Meteo endpoints (free, no API key). */
interface OpenMeteoAPI {

    @GET(OPEN_METEO_AIR_QUALITY_URL)
    suspend fun airQuality(
        @Query("latitude") latitude: Double,
        @Query("longitude") longitude: Double,
        @Query("hourly") hourly: String,
        @Query("timezone") timezone: String,
        @Query("past_days") pastDays: Int,
        @Query("forecast_days") forecastDays: Int
    ): AirQualityResponse

    @GET("v1/forecast")
    suspend fun forecast(
        @Query("latitude") latitude: Double,
        @Query("longitude") longitude: Double,
        @Query("current") current: String,
        @Query("hourly") hourly: String,
        @Query("daily") daily: String,
        @Query("timezone") timezone: String,
        @Query("forecast_days") forecastDays: Int
    ): ForecastResponse

    @GET(OPEN_METEO_GEOCODING_URL)
    suspend fun searchPlace(
        @Query("name") name: String,
        @Query("count") count: Int,
        @Query("language") language: String,
        @Query("format") format: String
    ): GeocodingResponse
}

// ---------- Air quality ----------

data class AirQualityResponse(
    @SerializedName("utc_offset_seconds") val utcOffsetSeconds: Int?,
    @SerializedName("hourly") val hourly: AirQualityHourly?
)

data class AirQualityHourly(
    @SerializedName("time") val time: List<String>?,
    @SerializedName("pm10") val pm10: List<Double?>?,
    @SerializedName("pm2_5") val pm25: List<Double?>?,
    @SerializedName("carbon_monoxide") val carbonMonoxide: List<Double?>?,
    @SerializedName("nitrogen_dioxide") val nitrogenDioxide: List<Double?>?,
    @SerializedName("sulphur_dioxide") val sulphurDioxide: List<Double?>?,
    @SerializedName("ozone") val ozone: List<Double?>?
)

// ---------- Weather ----------

data class ForecastResponse(
    @SerializedName("utc_offset_seconds") val utcOffsetSeconds: Int?,
    @SerializedName("current") val current: WeatherCurrent?,
    @SerializedName("hourly") val hourly: WeatherHourly?,
    @SerializedName("daily") val daily: WeatherDaily?
)

data class WeatherCurrent(
    @SerializedName("time") val time: String?,
    @SerializedName("temperature_2m") val temperature: Double?,
    @SerializedName("weather_code") val weatherCode: Int?,
    @SerializedName("wind_speed_10m") val windSpeed: Double?,
    @SerializedName("wind_direction_10m") val windDirection: Double?
)

data class WeatherHourly(
    @SerializedName("time") val time: List<String>?,
    @SerializedName("visibility") val visibility: List<Double?>?,
    @SerializedName("uv_index") val uvIndex: List<Double?>?,
    @SerializedName("precipitation_probability") val precipitationProbability: List<Int?>?
)

data class WeatherDaily(
    @SerializedName("time") val time: List<String>?,
    @SerializedName("temperature_2m_max") val temperatureMax: List<Double?>?,
    @SerializedName("temperature_2m_min") val temperatureMin: List<Double?>?,
    @SerializedName("precipitation_probability_max") val precipitationProbabilityMax: List<Int?>?,
    @SerializedName("precipitation_sum") val precipitationSum: List<Double?>?,
    @SerializedName("uv_index_max") val uvIndexMax: List<Double?>?
)

// ---------- Geocoding ----------

data class GeocodingResponse(
    @SerializedName("results") val results: List<GeocodingResult>?
)

data class GeocodingResult(
    @SerializedName("name") val name: String?,
    @SerializedName("latitude") val latitude: Double?,
    @SerializedName("longitude") val longitude: Double?,
    @SerializedName("country") val country: String?,
    @SerializedName("country_code") val countryCode: String?,
    @SerializedName("admin1") val admin1: String?
)
