package com.local.nammametropulse.domain

import java.time.Duration
import java.time.ZonedDateTime

/** Everything the UI and the notification need for one station + direction at one moment. */
data class TripPlan(
    val station: MetroStation,
    val stop: LineStop,
    val direction: Direction,
    val destination: String,
    val schedule: ScheduleSnapshot,
    val distanceMeters: Double?,
    val walkSeconds: Double,
    /** Speed behind [walkSeconds]: live GPS speed, or the speed of the selected travel mode. */
    val speedMetersPerSecond: Double,
    val gateBufferSeconds: Int,
    /** Calibration applied to every train time: positive = trains run later than the timetable. */
    val offsetSeconds: Long,
    val policy: SwitchPolicy,
    val assessment: CatchAssessment,
    val computedAt: ZonedDateTime,
) {
    /**
     * A countdown only makes sense when a catchable train is near: running service, or first train within
     * 90 min. Never after the last train of the night (the service would stop at once).
     */
    val canStartCountdown: Boolean
        get() {
            if (schedule.phase == ServicePhase.AFTER_LAST_TRAIN) return false
            val first = schedule.arrivals.firstOrNull() ?: return false
            return assessment.target != null && Duration.between(computedAt, first.time).toMinutes() <= MAX_LEAD_MINUTES
        }

    companion object {
        const val MAX_LEAD_MINUTES = 90L
    }
}

class TripPlanner(private val scheduleCalculator: ScheduleCalculator, private val network: MetroNetwork) {

    /**
     * Returns null if [line] does not serve [station] or [direction] is not possible there (e.g. past a terminal).
     * [notBefore] keeps a countdown from going back to a train it already switched away from.
     * [mustReach] leaves out trains that end before that stop, for a commuter whose destination is known.
     */
    fun plan(
        station: MetroStation,
        line: MetroLine,
        direction: Direction,
        now: ZonedDateTime,
        distanceMeters: Double?,
        policy: SwitchPolicy = SwitchPolicy(),
        notBefore: ZonedDateTime? = null,
        speedMetersPerSecond: Double = TravelMode.WALK.metersPerSecond,
        gateBufferSeconds: Int = WalkingEstimator.DEFAULT_GATE_BUFFER_SECONDS,
        lockTarget: Boolean = false,
        offsetSeconds: Long = 0,
        mustReach: LineStop? = null,
    ): TripPlan? {
        val stop = station.stopOn(line) ?: return null
        if (direction !in network.availableDirections(stop)) return null
        // A train that really arrives at (timetable + offset) is found by asking the timetable at (now - offset).
        val schedule = scheduleCalculator.snapshot(stop, direction, now.minusSeconds(offsetSeconds), mustReach).shifted(offsetSeconds)
        val walkSeconds = WalkingEstimator.walkSeconds(distanceMeters, speedMetersPerSecond, gateBufferSeconds)
        return TripPlan(
            station = station,
            stop = stop,
            direction = direction,
            destination = line.destination(direction),
            schedule = schedule,
            distanceMeters = distanceMeters,
            walkSeconds = walkSeconds,
            speedMetersPerSecond = speedMetersPerSecond,
            gateBufferSeconds = gateBufferSeconds,
            offsetSeconds = offsetSeconds,
            policy = policy,
            assessment = CatchabilityCalculator.assess(schedule.arrivals, now, walkSeconds, policy, notBefore, lockTarget),
            computedAt = now,
        )
    }
}
