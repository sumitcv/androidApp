package com.local.nammametropulse.domain

import kotlin.math.ceil

/** One commute attempt as stored in the local history. */
data class CommuteAttempt(
    val id: Long = 0,
    val stationCode: String,
    val stationName: String,
    val timestampMillis: Long,
    val configuredThresholdSec: Int,
    val scheduledArrivalMillis: Long,
    val reachedBeforeTimer: Boolean,
    val caughtTrain: Boolean,
    val verification: Verification,
    /** Scheduled train time minus the moment of the tap, in seconds. Negative means the commuter was late. */
    val actualDeltaSec: Int,
    val destinationCode: String? = null,
) {
    val gpsVerified: Boolean get() = verification == Verification.GPS_VERIFIED
}

data class SavedRoute(val id: Long, val originCode: String, val destinationCode: String, val createdAtMillis: Long)

data class StationInsight(
    val stationCode: String,
    val stationName: String,
    val attempts: Int,
    val caught: Int,
    val verifiedAttempts: Int,
) {
    val successRate: Double get() = if (attempts == 0) 0.0 else caught.toDouble() / attempts
}

data class ThresholdSuggestion(
    val stationCode: String,
    val stationName: String,
    val currentThresholdSec: Int,
    val suggestedThresholdSec: Int,
    val extraBufferSec: Int,
    val reason: String,
)

/** Reads the commute history and proposes a better switch threshold per station. */
object CalibrationAdvisor {
    /** Fewer verified attempts than this give no suggestion. */
    const val MIN_VERIFIED_ATTEMPTS = 3
    const val GOOD_SUCCESS_RATE = 0.8
    private const val SAFETY_MARGIN_SECONDS = 15
    private const val ROUND_TO_SECONDS = 15

    fun insights(attempts: List<CommuteAttempt>): List<StationInsight> =
        attempts.groupBy { it.stationCode }
            .map { (code, list) ->
                StationInsight(code, list.first().stationName, list.size, list.count { it.caughtTrain }, list.count { it.gpsVerified })
            }
            .sortedWith(compareByDescending<StationInsight> { it.attempts }.thenBy { it.stationName })

    /**
     * Only GPS-verified attempts count, so a stray or fake tap cannot skew the advice. When a station's success rate
     * is below [GOOD_SUCCESS_RATE], the typical lateness of the missed trains (plus a small margin) is the extra
     * buffer to add to the threshold now in use there.
     */
    fun suggestions(attempts: List<CommuteAttempt>, thresholdFor: (stationCode: String) -> Int): List<ThresholdSuggestion> =
        attempts.filter { it.gpsVerified }
            .groupBy { it.stationCode }
            .mapNotNull { (code, list) ->
                if (list.size < MIN_VERIFIED_ATTEMPTS) return@mapNotNull null
                val misses = list.filter { !it.caughtTrain }
                val rate = (list.size - misses.size).toDouble() / list.size
                if (misses.isEmpty() || rate >= GOOD_SUCCESS_RATE) return@mapNotNull null

                val lateness = misses.map { (-it.actualDeltaSec).coerceAtLeast(0) }.sorted()
                val median = lateness[lateness.size / 2]
                val extra = roundUp(median + SAFETY_MARGIN_SECONDS).coerceAtLeast(ROUND_TO_SECONDS)
                val current = thresholdFor(code)
                val suggested = SwitchPolicy.clamp(current + extra)
                if (suggested <= current) return@mapNotNull null
                val name = list.first().stationName
                ThresholdSuggestion(
                    stationCode = code,
                    stationName = name,
                    currentThresholdSec = current,
                    suggestedThresholdSec = suggested,
                    extraBufferSec = suggested - current,
                    reason = "At $name you caught ${list.size - misses.size} of ${list.size} trains. " +
                        "You usually need +${suggested - current}s buffer.",
                )
            }
            .sortedBy { it.stationName }

    private fun roundUp(seconds: Int): Int = (ceil(seconds / ROUND_TO_SECONDS.toDouble()) * ROUND_TO_SECONDS).toInt()
}
