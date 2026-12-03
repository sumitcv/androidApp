package com.local.nammametropulse.domain

import java.time.Duration
import java.time.ZonedDateTime
import kotlin.math.abs
import kotlin.math.ceil

enum class StopState { PASSED, CURRENT, NEXT, UPCOMING }

data class StopProgress(
    val stop: TimelineStop,
    val state: StopState,
    /** Seconds until the train reaches this station (negative once passed), including any live correction. */
    val secondsToArrival: Long,
    val effectiveArrival: ZonedDateTime,
)

data class JourneyProgress(
    val stops: List<StopProgress>,
    /** The last station the train has reached. */
    val currentIndex: Int,
    val nextIndex: Int?,
    val secondsToDestination: Long,
    val isFinished: Boolean,
    /** True while the train is still halted at the current station; false when it is between stations. */
    val isTrainAtStation: Boolean,
    /** True from two stations before the interchange until the commuter has changed trains. */
    val isInterchangeAlertDue: Boolean,
) {
    val current: StopProgress get() = stops[currentIndex]
    val next: StopProgress? get() = nextIndex?.let { stops[it] }
}

/** Turns a [JourneyTimeline] and the clock into the passed / current / next / upcoming states shown on screen. */
object JourneyProgressCalculator {

    /** The interchange alert fires when the train reaches the station this many stops before the interchange. */
    const val INTERCHANGE_ALERT_STATIONS_BEFORE = 2

    /**
     * [shiftSeconds] moves every scheduled time (positive = the train runs late). It is how a GPS fix corrects the
     * schedule; without GPS (tunnels) it stays at its last value and the journey keeps running on the timetable.
     */
    fun compute(timeline: JourneyTimeline, now: ZonedDateTime, shiftSeconds: Long = 0): JourneyProgress {
        val stops = timeline.stops
        val arrivals = stops.map { it.arrival.plusSeconds(shiftSeconds) }
        val lastIndex = stops.lastIndex
        val isFinished = !now.isBefore(arrivals[lastIndex])
        val currentIndex = if (isFinished) lastIndex else arrivals.indexOfLast { !it.isAfter(now) }.coerceAtLeast(0)
        val nextIndex = if (isFinished || currentIndex >= lastIndex) null else currentIndex + 1

        val progress = stops.mapIndexed { index, stop ->
            val state = when {
                isFinished -> StopState.PASSED
                index < currentIndex -> StopState.PASSED
                index == currentIndex -> StopState.CURRENT
                index == nextIndex -> StopState.NEXT
                else -> StopState.UPCOMING
            }
            StopProgress(stop, state, secondsUntil(now, arrivals[index]), arrivals[index])
        }

        val current = stops[currentIndex]
        val isAtStation = !isFinished && now.isBefore(current.departure.plusSeconds(shiftSeconds))
        val interchangeIndex = timeline.interchangeIndex
        val isAlertDue = !isFinished && interchangeIndex >= 0 &&
            currentIndex >= (interchangeIndex - INTERCHANGE_ALERT_STATIONS_BEFORE).coerceAtLeast(0) &&
            currentIndex <= interchangeIndex

        return JourneyProgress(
            stops = progress,
            currentIndex = currentIndex,
            nextIndex = nextIndex,
            secondsToDestination = secondsUntil(now, arrivals[lastIndex]).coerceAtLeast(0),
            isFinished = isFinished,
            isTrainAtStation = isAtStation,
            isInterchangeAlertDue = isAlertDue,
        )
    }

    private fun secondsUntil(now: ZonedDateTime, time: ZonedDateTime): Long =
        ceil(Duration.between(now, time).toMillis() / 1000.0).toLong()
}

/**
 * Re-aligns the timetable with reality when GPS is available. Near a station that the train could plausibly be at,
 * the difference between the real time and the scheduled time becomes the new shift.
 */
object JourneyResync {
    const val MAX_ACCURACY_METERS = 80f
    const val STATION_RADIUS_METERS = 180.0
    const val MAX_SHIFT_SECONDS = 600L
    const val MIN_CHANGE_SECONDS = 8L

    /** Returns the corrected shift, or null when this fix gives no reliable information. */
    fun correctedShift(
        timeline: JourneyTimeline,
        currentIndex: Int,
        currentShiftSeconds: Long,
        fix: UserLocation,
        distanceMeters: (Double, Double, Double, Double) -> Float,
    ): Long? {
        if (fix.accuracyMeters > MAX_ACCURACY_METERS) return null
        val fixTime = java.time.Instant.ofEpochMilli(fix.timeMillis)
        val candidates = timeline.stops.indices.filter { it in (currentIndex - 1)..(currentIndex + 2) }
        val best = candidates
            .map { it to distanceMeters(fix.latitude, fix.longitude, timeline.stops[it].station.latitude, timeline.stops[it].station.longitude).toDouble() }
            .filter { it.second <= STATION_RADIUS_METERS }
            .minByOrNull { it.second } ?: return null
        val stop = timeline.stops[best.first]
        val haltMiddle = Duration.between(stop.arrival, stop.departure).seconds / 2
        val scheduled = stop.arrival.plusSeconds(haltMiddle).toInstant()
        val newShift = Duration.between(scheduled, fixTime).seconds.coerceIn(-MAX_SHIFT_SECONDS, MAX_SHIFT_SECONDS)
        return if (abs(newShift - currentShiftSeconds) >= MIN_CHANGE_SECONDS) newShift else null
    }
}
