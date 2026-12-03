package com.local.nammametropulse.domain

import java.time.Duration
import java.time.ZonedDateTime
import kotlin.math.ceil
import kotlin.math.roundToLong

object WalkingEstimator {
    /** Security check and gate entry: the commuter can pick 0, 30, 60 or 90 seconds. */
    val GATE_BUFFER_OPTIONS_SECONDS = listOf(0, 30, 60, 90)
    const val DEFAULT_GATE_BUFFER_SECONDS = 30

    /**
     * Time to reach the platform: distance at [speedMetersPerSecond] plus the gate buffer. With no GPS fix
     * ([distanceMeters] null) the commuter is assumed to be at the station, so only the gate buffer counts.
     */
    fun walkSeconds(
        distanceMeters: Double?,
        speedMetersPerSecond: Double = TravelMode.WALK.metersPerSecond,
        gateBufferSeconds: Int = DEFAULT_GATE_BUFFER_SECONDS,
    ): Double = (distanceMeters ?: 0.0) / speedMetersPerSecond + gateBufferSeconds
}

enum class SwitchMode {
    /** Switch to the next train only when the current one is closer than the threshold. The commuter decides. */
    FIXED,

    /** Switch when the current train is closer than the reach time plus the threshold used as a buffer. */
    WALK_PLUS_BUFFER,
}

/**
 * The commuter's "next-train switch threshold": the countdown only jumps to the following train once the
 * current one is nearer than the cut-off. A threshold of 0 keeps the immediate train until 00:00.
 */
data class SwitchPolicy(val thresholdSeconds: Int = DEFAULT_SECONDS, val mode: SwitchMode = SwitchMode.FIXED) {

    /** Seconds before a train below which the countdown moves on to the next one. */
    fun cutoffSeconds(walkSeconds: Double): Double = when (mode) {
        SwitchMode.FIXED -> thresholdSeconds.toDouble()
        SwitchMode.WALK_PLUS_BUFFER -> walkSeconds + thresholdSeconds
    }

    companion object {
        const val DEFAULT_SECONDS = 120
        const val MIN_SECONDS = 0
        const val MAX_SECONDS = 300
        const val STEP_SECONDS = 15
        val PRESETS_SECONDS = listOf(45, 60, 90, 120, 180, 240)

        fun clamp(seconds: Int): Int = seconds.coerceIn(MIN_SECONDS, MAX_SECONDS)
    }
}

enum class CatchStatus {
    /** Reach time plus the threshold fits before the train. Green. */
    COMFORTABLE,

    /** The commuter should arrive in time, but with less than the threshold to spare. Amber. */
    BRISK,

    /** The train arrives sooner than the estimated reach time. It stays on screen; a hurry or a switch is the commuter's call. */
    TIGHT_CATCH,

    /** The countdown is on a later train, because the earlier one was switched away from. Blue. */
    TAKE_NEXT,

    /** No train is left to aim for. */
    CANNOT_CATCH,

    NO_TRAINS,
}

fun CatchStatus.title(): String = when (this) {
    CatchStatus.COMFORTABLE -> "Comfortable pace"
    CatchStatus.BRISK -> "Brisk walk needed"
    CatchStatus.TIGHT_CATCH -> "Tight Catch"
    CatchStatus.TAKE_NEXT -> "Take next train, no rush"
    CatchStatus.CANNOT_CATCH -> "No train left to aim for"
    CatchStatus.NO_TRAINS -> "No trains"
}

fun CatchStatus.hint(): String = when (this) {
    CatchStatus.COMFORTABLE -> "You have time to spare. Move at your normal pace."
    CatchStatus.BRISK -> "Move quickly, but don't run."
    CatchStatus.TIGHT_CATCH -> "This train comes before your estimated reach time. Hurry, or switch to the next train."
    CatchStatus.TAKE_NEXT -> "The countdown is on a later train. Stay calm and catch this one."
    CatchStatus.CANNOT_CATCH -> "There are no trains left to count down to."
    CatchStatus.NO_TRAINS -> "There are no trains to count down to right now."
}

data class CatchAssessment(
    val status: CatchStatus,
    /** The train the countdown is aimed at, or null when there is none. */
    val target: TrainArrival?,
    val secondsToTarget: Long?,
    /** Earlier trains the countdown has moved past (below the threshold, or switched away from by hand). */
    val missed: List<TrainArrival>,
    val following: TrainArrival?,
    val secondsToFollowing: Long?,
    /** Seconds to spare at the target train after the estimated reach time. Negative when the catch is tight. */
    val marginSeconds: Long?,
    /** True when the commuter locked the countdown on this train. */
    val isLocked: Boolean = false,
) {
    /** What "Switch to Next Train" gains: seconds between the target and the following train. */
    val switchGapSeconds: Long?
        get() = if (target != null && following != null) Duration.between(target.time, following.time).seconds else null
}

object CatchabilityCalculator {

    /** Whole seconds until [time], rounded up so the clock shows 00:01 until the very last moment. */
    fun secondsUntil(now: ZonedDateTime, time: ZonedDateTime): Long =
        ceil(Duration.between(now, time).toMillis() / 1000.0).toLong()

    /**
     * [arrivals] must be the upcoming trains (not earlier than [now]), earliest first.
     *
     * The immediate train is never hidden because it looks too close to reach: it stays the target, with a
     * [CatchStatus.TIGHT_CATCH] status, until it is nearer than the switch threshold (or reaches 00:00 with a
     * threshold of 0). Only then does the countdown move on, and only if a later train exists.
     *
     * Trains before [notBefore] are skipped for good (a manual switch, or an earlier automatic one), so the
     * countdown never jumps back. With [lockTarget] the first train at or after [notBefore] stays the target
     * whatever the distance or speed, until it has passed.
     */
    fun assess(
        arrivals: List<TrainArrival>,
        now: ZonedDateTime,
        walkSeconds: Double,
        policy: SwitchPolicy = SwitchPolicy(),
        notBefore: ZonedDateTime? = null,
        lockTarget: Boolean = false,
    ): CatchAssessment {
        if (arrivals.isEmpty()) {
            return CatchAssessment(CatchStatus.NO_TRAINS, null, null, emptyList(), null, null, null)
        }
        val seconds = arrivals.map { secondsUntil(now, it.time) }
        val eligible = arrivals.indices.filter { notBefore == null || !arrivals[it].time.isBefore(notBefore) }
        if (eligible.isEmpty()) {
            return CatchAssessment(CatchStatus.CANNOT_CATCH, null, null, arrivals, null, null, null)
        }
        val cutoff = policy.cutoffSeconds(walkSeconds)
        val targetIndex = when {
            lockTarget -> eligible.first()
            // No train clears the threshold: keep the immediate one rather than showing nothing.
            else -> eligible.firstOrNull { seconds[it] >= cutoff } ?: eligible.first()
        }
        val margin = seconds[targetIndex] - walkSeconds
        val status = when {
            targetIndex > 0 && !lockTarget -> CatchStatus.TAKE_NEXT
            margin < 0 -> CatchStatus.TIGHT_CATCH
            margin >= policy.thresholdSeconds -> CatchStatus.COMFORTABLE
            else -> CatchStatus.BRISK
        }
        return CatchAssessment(
            status = status,
            target = arrivals[targetIndex],
            secondsToTarget = seconds[targetIndex],
            missed = arrivals.take(targetIndex),
            following = arrivals.getOrNull(targetIndex + 1),
            secondsToFollowing = seconds.getOrNull(targetIndex + 1),
            marginSeconds = margin.roundToLong(),
            isLocked = lockTarget,
        )
    }
}
