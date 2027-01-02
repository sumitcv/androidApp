package com.local.cardashboard

import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/** One GPS reading. [time] is the clock since the phone started, in milliseconds; [speed] is km/h. */
class Fix(val time: Long, val latitude: Double, val longitude: Double, val speed: Double, val accuracy: Float)

/**
 * Turns GPS readings into a steady speed and a trip.
 * Distance comes from speed multiplied by time, because GPS positions wander even while the vehicle stands still.
 */
class TripMeter {
    var speed = 0.0
        private set
    private var last: Fix? = null

    /** Returns false for a reading too rough to use. */
    fun add(fix: Fix, trip: Trip, wallTime: Long): Boolean {
        if (fix.accuracy > ROUGHEST) return false
        val before = last
        val now = if (fix.speed < STANDING) 0.0 else fix.speed
        if (before != null && fix.time <= before.time) return false
        last = fix; speed = now
        if (now > 0 && trip.lastMovedAt > 0 && wallTime - trip.lastMovedAt > NEW_TRIP_AFTER) { trip.meters = 0.0; trip.movingMillis = 0; trip.maxSpeed = 0.0 }
        if (now > 0) trip.lastMovedAt = wallTime
        if (before == null) return true
        val elapsed = fix.time - before.time
        val previous = if (before.speed < STANDING) 0.0 else before.speed
        if (now == 0.0 && previous == 0.0) return true
        if (elapsed <= SHORT_GAP) {
            trip.meters += (now + previous) / 2 / 3.6 * elapsed / 1000
            trip.movingMillis += elapsed
            trip.maxSpeed = max(trip.maxSpeed, min(now, previous)) // one wild reading does not become the top speed
        } else if (elapsed <= TUNNEL && now > 0 && previous > 0) { // no signal for a while, still driving
            trip.meters += getMeters(before.latitude, before.longitude, fix.latitude, fix.longitude)
            trip.movingMillis += elapsed
        }
        return true
    }

    /** The app was away: the next reading starts fresh, so nothing is invented for the time between. */
    fun pause() { last = null; speed = 0.0 }

    companion object {
        const val STANDING = 2.0 // km/h; GPS shows a little speed even at rest
        const val ROUGHEST = 60f // metres
        const val SHORT_GAP = 5_000L
        const val TUNNEL = 180_000L
        const val NEW_TRIP_AFTER = 2 * 3_600_000L // a longer stop starts a new trip
    }
}

/** Flat-earth distance; exact enough below a few hundred kilometres and much cheaper than the full formula. */
fun getMeters(latitudeA: Double, longitudeA: Double, latitudeB: Double, longitudeB: Double): Double {
    val north = (latitudeB - latitudeA) * 111_195
    val east = (longitudeB - longitudeA) * 111_195 * cos(Math.toRadians((latitudeA + latitudeB) / 2))
    return hypot(north, east)
}
