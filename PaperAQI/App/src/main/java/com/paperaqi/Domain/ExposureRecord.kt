package com.paperaqi.Domain

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/** Where a history reading came from. */
enum class LogSource {
    /** The app was opened or refreshed: live GPS fix. */
    APP,

    /** Hourly background logger with a live GPS fix ("Allow all the time" granted). */
    BACKGROUND,

    /** Hourly background logger without background location: uses the last place the app was opened. */
    LAST_KNOWN
}

/** One logged exposure reading. Kept for [RETENTION_DAYS] days, then pruned. */
@Entity(tableName = "exposure_records", indices = [Index("timestampMillis")])
data class ExposureRecord(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val timestampMillis: Long,
    val areaName: String,
    val latitude: Double,
    val longitude: Double,
    val aqi: Int,
    val pm25: Double?,
    val temperatureC: Double?,
    val weatherSummary: String,
    val source: String
) {
    val logSource: LogSource get() = LogSource.entries.firstOrNull { it.name == source } ?: LogSource.APP

    companion object {
        fun from(hero: HeroData, source: LogSource, timestampMillis: Long): ExposureRecord {
            val snapshot = hero.snapshot
            return ExposureRecord(
                timestampMillis = timestampMillis,
                areaName = hero.placeName,
                latitude = hero.latitude,
                longitude = hero.longitude,
                aqi = snapshot.aqi,
                pm25 = snapshot.pollutants.pm25,
                temperatureC = snapshot.temperatureNow,
                weatherSummary = "${WeatherText.formatTemp(snapshot.temperatureNow)} · ${snapshot.weatherDescription}",
                source = source.name
            )
        }
    }
}
