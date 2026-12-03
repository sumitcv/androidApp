package com.local.nammametropulse.domain

/** How the commuter is getting to the station. The speed is used for the "time to reach the platform" estimate. */
enum class TravelMode(val label: String, val kmPerHour: Double) {
    WALK("Walk (4.5 km/h)", 4.5),
    FAST_WALK("Fast Walk/Run (8 km/h)", 8.0),
    VEHICLE("Vehicle/Auto/Bike (25 km/h)", 25.0),
    ;

    val metersPerSecond: Double get() = kmPerHour / 3.6
}

/** Chooses the speed used for the ETA: live GPS speed when clearly moving, otherwise the selected travel mode. */
object TravelSpeed {
    /** Live GPS speed is trusted only above this, in metres per second. */
    const val LIVE_SPEED_THRESHOLD = 3.0

    /** Live speed is clamped, so a GPS glitch cannot produce an absurd arrival time. */
    const val LIVE_SPEED_MAX = 12.0

    fun effectiveMetersPerSecond(mode: TravelMode, liveMetersPerSecond: Double?): Double =
        if (liveMetersPerSecond != null && liveMetersPerSecond > LIVE_SPEED_THRESHOLD) {
            liveMetersPerSecond.coerceIn(LIVE_SPEED_THRESHOLD, LIVE_SPEED_MAX)
        } else {
            mode.metersPerSecond
        }

    /** True when the live GPS speed is the one in use. */
    fun isLiveSpeedUsed(liveMetersPerSecond: Double?): Boolean = liveMetersPerSecond != null && liveMetersPerSecond > LIVE_SPEED_THRESHOLD
}

/**
 * Smooths the speed reported with each GPS fix. A fix without a speed, or one at or below [TravelSpeed.LIVE_SPEED_THRESHOLD],
 * ends the "moving" state at once, so the ETA falls back to the selected travel mode.
 */
class SpeedTracker {
    var current: Double? = null
        private set

    fun update(speedMetersPerSecond: Float?): Double? {
        val speed = speedMetersPerSecond?.toDouble()
        current = if (speed == null || speed <= TravelSpeed.LIVE_SPEED_THRESHOLD) {
            null
        } else {
            current?.let { SMOOTHING * it + (1 - SMOOTHING) * speed } ?: speed
        }
        return current
    }

    fun reset() {
        current = null
    }

    private companion object {
        const val SMOOTHING = 0.6
    }
}
