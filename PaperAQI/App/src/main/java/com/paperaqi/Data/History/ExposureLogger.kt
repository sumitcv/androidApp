package com.paperaqi.Data.History

import android.content.Context
import com.paperaqi.Domain.ExposureRecord
import com.paperaqi.Domain.ExposureStats
import com.paperaqi.Domain.HeroData
import com.paperaqi.Domain.LogSource

/** Writes exposure readings to the local history, skipping near-duplicates and pruning anything past 30 days. */
class ExposureLogger(context: Context) {

    private val dao = ExposureDatabase.get(context).exposureDAO()

    /**
     * Logs [hero] unless the newest reading is for the same area and less than [minGapMillis] old.
     * Returns true when a row was written.
     */
    suspend fun log(
        hero: HeroData,
        source: LogSource,
        minGapMillis: Long,
        nowMillis: Long = System.currentTimeMillis()
    ): Boolean {
        prune(nowMillis)
        val latest = dao.latest()
        // A live fix always beats a last-known guess, even moments later, so it is never throttled by one.
        val upgradesLastKnown = latest?.logSource == LogSource.LAST_KNOWN && source != LogSource.LAST_KNOWN
        val isDuplicate = latest != null &&
            !upgradesLastKnown &&
            latest.areaName == hero.placeName &&
            nowMillis - latest.timestampMillis < minGapMillis
        if (isDuplicate) return false
        dao.insert(ExposureRecord.from(hero, source, nowMillis))
        return true
    }

    suspend fun prune(nowMillis: Long = System.currentTimeMillis()): Int =
        dao.deleteOlderThan(ExposureStats.retentionCutoff(nowMillis))

    companion object {
        /** App opened / resumed: one reading per place every 5 minutes is plenty. */
        const val APP_OPEN_GAP_MS = 5L * 60 * 1000

        /** User pressed refresh: log it unless it is a double tap. */
        const val MANUAL_REFRESH_GAP_MS = 60L * 1000

        /** Hourly worker: skip if the app already logged this place in the last 30 minutes. */
        const val BACKGROUND_GAP_MS = 30L * 60 * 1000
    }
}
