package com.local.drivetelemetry

import java.util.EnumMap
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

// ---------------------------------------------------------------------------------------------
// Harsh braking, harsh acceleration and sharp turns. Plain Kotlin, so it is unit-testable on the JVM.
// ---------------------------------------------------------------------------------------------

enum class DrivingEventType(val label: String) {
    HARSH_BRAKING("Harsh braking"),
    HARSH_ACCELERATION("Harsh acceleration"),
    SHARP_TURN("Sharp turn"),
}

/** How easily an event is triggered. High means gentler manoeuvres already count. */
enum class EventSensitivity(val label: String, val thresholdFactor: Double) {
    LOW("Low", 1.3),
    MEDIUM("Medium", 1.0),
    HIGH("High", 0.75),
}

data class DrivingEvent(
    val type: DrivingEventType,
    val wallMillis: Long,
    val speedKmh: Double,
    /** Strength in m/s²: slowing down, speeding up, or sideways force in the turn. */
    val magnitudeMps2: Double,
    val latitude: Double,
    val longitude: Double,
)

/**
 * Finds harsh events from the 1 Hz GPS stream and confirms them with the phone's motion sensor.
 *
 *  - Braking and acceleration come from the change in speed between two fixes (m/s²).
 *  - A sharp turn comes from the change of heading: sideways force = speed × turn rate.
 *  - The motion sensor (gravity removed, so it does not depend on how the phone is mounted) must show a jolt of at
 *    least a fraction of that force during the same second. That filters out GPS glitches. A loose mount that
 *    vibrates a lot raises the bar, using the noise level the commuter measured in Settings (calibration).
 *  - Without a sensor, or with the sensor switched off, GPS alone decides.
 *  - The same kind of event is not logged again for [COOLDOWN_MILLIS].
 */
class DrivingEventDetector(
    var sensitivity: EventSensitivity = EventSensitivity.MEDIUM,
    var useSensor: Boolean = true,
    /** Typical sensor noise (m/s²) when the car is still, from the calibration step. 0 when not calibrated. */
    var sensorNoiseFloor: Double = 0.0,
) {
    companion object {
        const val HARSH_BRAKING_MPS2 = 3.0
        const val HARSH_ACCELERATION_MPS2 = 2.5
        const val SHARP_TURN_LATERAL_MPS2 = 3.0

        const val MIN_SPEED_BRAKING_KMH = 15.0
        const val MIN_SPEED_ACCELERATION_KMH = 10.0
        const val MIN_SPEED_TURN_KMH = 15.0

        const val MIN_FIX_GAP_SECONDS = 0.5
        const val MAX_FIX_GAP_SECONDS = 2.5
        const val COOLDOWN_MILLIS = 5_000L

        /** The sensor jolt must reach this share of the threshold, but never more than [SENSOR_MAX_SHARE]. */
        const val SENSOR_SHARE = 0.6
        const val SENSOR_MAX_SHARE = 0.9
        const val NOISE_MULTIPLE = 2.0
        private const val KMH_TO_MPS = 1.0 / 3.6
        private const val MIN_SEGMENT_METERS = 3.0
    }

    private class Sample(val fix: GPSFix, val speedKmh: Double, val heading: Double?)

    private var previous: Sample? = null
    private val lastEventAtMillis = EnumMap<DrivingEventType, Long>(DrivingEventType::class.java)

    fun reset() {
        previous = null
        lastEventAtMillis.clear()
    }

    /**
     * [speedKmh] is the filtered speed of this fix. [peakSensorAccel] is the strongest jolt the motion sensor saw since
     * the previous fix (null when there is no sensor data). [wallMillis] stamps any event found.
     */
    fun onFix(fix: GPSFix, speedKmh: Double, peakSensorAccel: Double?, wallMillis: Long): List<DrivingEvent> {
        val before = previous
        val heading = headingOf(before?.fix, fix)
        previous = Sample(fix, speedKmh, heading)
        if (before == null) return emptyList()

        val seconds = (fix.elapsedRealtimeMillis - before.fix.elapsedRealtimeMillis) / 1000.0
        if (seconds < MIN_FIX_GAP_SECONDS || seconds > MAX_FIX_GAP_SECONDS) return emptyList() // a gap: do not guess

        val factor = sensitivity.thresholdFactor
        val events = ArrayList<DrivingEvent>(2)

        val speedChange = (speedKmh - before.speedKmh) * KMH_TO_MPS / seconds
        val fastest = max(speedKmh, before.speedKmh)
        if (speedChange <= -HARSH_BRAKING_MPS2 * factor && fastest >= MIN_SPEED_BRAKING_KMH) {
            record(DrivingEventType.HARSH_BRAKING, -speedChange, HARSH_BRAKING_MPS2 * factor, peakSensorAccel, fix, speedKmh, wallMillis)?.let(events::add)
        }
        if (speedChange >= HARSH_ACCELERATION_MPS2 * factor && speedKmh >= MIN_SPEED_ACCELERATION_KMH) {
            record(DrivingEventType.HARSH_ACCELERATION, speedChange, HARSH_ACCELERATION_MPS2 * factor, peakSensorAccel, fix, speedKmh, wallMillis)?.let(events::add)
        }

        val previousHeading = before.heading
        val averageSpeedKmh = (speedKmh + before.speedKmh) / 2.0
        if (heading != null && previousHeading != null && averageSpeedKmh >= MIN_SPEED_TURN_KMH) {
            val turnRate = Math.toRadians(abs(angleDifference(heading, previousHeading))) / seconds // rad/s
            val lateral = averageSpeedKmh * KMH_TO_MPS * turnRate
            if (lateral >= SHARP_TURN_LATERAL_MPS2 * factor) {
                record(DrivingEventType.SHARP_TURN, lateral, SHARP_TURN_LATERAL_MPS2 * factor, peakSensorAccel, fix, speedKmh, wallMillis)?.let(events::add)
            }
        }
        return events
    }

    private fun record(
        type: DrivingEventType,
        magnitude: Double,
        threshold: Double,
        peakSensorAccel: Double?,
        fix: GPSFix,
        speedKmh: Double,
        wallMillis: Long,
    ): DrivingEvent? {
        if (!isConfirmed(threshold, peakSensorAccel)) return null
        val last = lastEventAtMillis[type]
        if (last != null && fix.elapsedRealtimeMillis - last < COOLDOWN_MILLIS) return null
        lastEventAtMillis[type] = fix.elapsedRealtimeMillis
        return DrivingEvent(type, wallMillis, speedKmh, magnitude, fix.latitude, fix.longitude)
    }

    /** Whether the motion sensor backs up the GPS reading (always true when it is not used). */
    fun isConfirmed(threshold: Double, peakSensorAccel: Double?): Boolean {
        if (!useSensor || peakSensorAccel == null) return true
        val needed = min(SENSOR_MAX_SHARE * threshold, max(SENSOR_SHARE * threshold, NOISE_MULTIPLE * sensorNoiseFloor))
        return peakSensorAccel >= needed
    }

    // ---- heading ------------------------------------------------------------------------------

    /** Heading of the car at [fix]: the GPS bearing when given, else the direction from [from] (if it moved far enough). */
    private fun headingOf(from: GPSFix?, fix: GPSFix): Double? {
        fix.bearingDegrees?.let { return it.toDouble() }
        if (from == null) return null
        val meters = haversineMeters(from.latitude, from.longitude, fix.latitude, fix.longitude)
        if (meters < MIN_SEGMENT_METERS) return null
        return bearingBetween(from.latitude, from.longitude, fix.latitude, fix.longitude)
    }
}

/** Smallest signed angle from [b] to [a], in degrees, between -180 and 180. */
fun angleDifference(a: Double, b: Double): Double {
    var difference = (a - b) % 360.0
    if (difference > 180.0) difference -= 360.0
    if (difference < -180.0) difference += 360.0
    return difference
}

/** Initial compass bearing from point 1 to point 2, 0 to 360 degrees. */
fun bearingBetween(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
    val phi1 = Math.toRadians(lat1)
    val phi2 = Math.toRadians(lat2)
    val deltaLambda = Math.toRadians(lon2 - lon1)
    val y = sin(deltaLambda) * cos(phi2)
    val x = cos(phi1) * sin(phi2) - sin(phi1) * cos(phi2) * cos(deltaLambda)
    return (Math.toDegrees(atan2(y, x)) + 360.0) % 360.0
}

/** Helpers for the motion sensor, kept apart from the Android classes. */
object MotionMath {
    fun magnitude(x: Double, y: Double, z: Double): Double = sqrt(x * x + y * y + z * z)

    /** Root-mean-square of the readings: the noise level of a phone that is not really moving. */
    fun rms(values: List<Double>): Double =
        if (values.isEmpty()) 0.0 else sqrt(values.sumOf { it * it } / values.size)
}
