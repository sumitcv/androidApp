package com.local.nammametropulse.domain

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot

/** Whether a "Caught the Train" / "Missed It" tap is backed by the phone's GPS. */
enum class Verification { GPS_VERIFIED, MANUAL_UNVERIFIED }

data class VerificationResult(val verification: Verification, val reason: String) {
    val isVerified: Boolean get() = verification == Verification.GPS_VERIFIED
}

/**
 * Cross-checks a tap against the recent GPS track. A tap counts as verified when the commuter is inside the station
 * zone, or is moving along the track alignment next to the station. A tap from far away, or with no usable fix,
 * stays [Verification.MANUAL_UNVERIFIED] and is kept out of the calibration suggestions.
 */
class CaughtVerifier(
    private val distanceMeters: (lat1: Double, lon1: Double, lat2: Double, lon2: Double) -> Float,
) {
    companion object {
        const val ZONE_RADIUS_METERS = 150.0
        const val CORRIDOR_METERS = 120.0
        const val MAX_FIX_AGE_MILLIS = 45_000L
        const val MAX_ACCURACY_METERS = 120f
        const val TRAJECTORY_WINDOW_MILLIS = 60_000L
        const val MIN_SPEED_METERS_PER_SECOND = 2.5
        const val MAX_BEARING_DIFFERENCE_DEGREES = 40.0
    }

    /**
     * [track] is the recent fixes, oldest first. [neighbours] are the stations next to [station] on its line(s); the
     * segments between them and the station give the track alignment.
     */
    fun verify(track: List<UserLocation>, station: MetroStation, neighbours: List<MetroStation>, nowMillis: Long): VerificationResult {
        val usable = track.filter { it.accuracyMeters <= MAX_ACCURACY_METERS }
        val latest = usable.lastOrNull() ?: return unverified("No accurate GPS fix")
        if (nowMillis - latest.timeMillis > MAX_FIX_AGE_MILLIS) return unverified("GPS fix is out of date")

        val distance = distanceMeters(latest.latitude, latest.longitude, station.latitude, station.longitude).toDouble()
        if (distance <= ZONE_RADIUS_METERS) {
            return VerificationResult(Verification.GPS_VERIFIED, "Inside the station zone (${distance.toInt()} m from ${station.name})")
        }

        val window = usable.filter { nowMillis - it.timeMillis <= TRAJECTORY_WINDOW_MILLIS }
        val first = window.firstOrNull()
        if (first != null && window.size >= 2 && latest.timeMillis > first.timeMillis) {
            val seconds = (latest.timeMillis - first.timeMillis) / 1000.0
            val travelled = distanceMeters(first.latitude, first.longitude, latest.latitude, latest.longitude).toDouble()
            val speed = travelled / seconds
            val heading = bearingDegrees(first.latitude, first.longitude, latest.latitude, latest.longitude, station)
            val segments = neighbours.map { Segment(station, it) }
            val onTrack = segments.any { segment ->
                segment.distanceFrom(latest.latitude, latest.longitude) <= CORRIDOR_METERS &&
                    angleBetweenLines(heading, segment.bearingDegrees()) <= MAX_BEARING_DIFFERENCE_DEGREES
            }
            if (speed >= MIN_SPEED_METERS_PER_SECOND && onTrack) {
                return VerificationResult(Verification.GPS_VERIFIED, "Moving along the track near ${station.name}")
            }
        }
        return unverified("${distance.toInt()} m from ${station.name} and not moving along the line")
    }

    private fun unverified(reason: String) = VerificationResult(Verification.MANUAL_UNVERIFIED, reason)

    // ---- geometry (flat-earth approximation, accurate to a few metres over a few hundred metres) ----

    private class Point(val x: Double, val y: Double)

    private fun project(lat: Double, lon: Double, origin: MetroStation): Point {
        val metersPerDegreeLat = 110_540.0
        val metersPerDegreeLon = 111_320.0 * cos(origin.latitude * PI / 180.0)
        return Point((lon - origin.longitude) * metersPerDegreeLon, (lat - origin.latitude) * metersPerDegreeLat)
    }

    private fun bearingDegrees(lat1: Double, lon1: Double, lat2: Double, lon2: Double, origin: MetroStation): Double {
        val a = project(lat1, lon1, origin)
        val b = project(lat2, lon2, origin)
        return atan2(b.x - a.x, b.y - a.y) * 180.0 / PI
    }

    /** Angle between two undirected lines, 0..90 degrees. */
    private fun angleBetweenLines(a: Double, b: Double): Double {
        val difference = abs(a - b) % 180.0
        return if (difference > 90.0) 180.0 - difference else difference
    }

    private inner class Segment(private val station: MetroStation, private val neighbour: MetroStation) {
        private val end = project(neighbour.latitude, neighbour.longitude, station)

        fun bearingDegrees(): Double = atan2(end.x, end.y) * 180.0 / PI

        fun distanceFrom(lat: Double, lon: Double): Double {
            val p = project(lat, lon, station)
            val lengthSquared = end.x * end.x + end.y * end.y
            if (lengthSquared == 0.0) return hypot(p.x, p.y)
            val t = ((p.x * end.x + p.y * end.y) / lengthSquared).coerceIn(0.0, 1.0)
            return hypot(p.x - t * end.x, p.y - t * end.y)
        }
    }
}
