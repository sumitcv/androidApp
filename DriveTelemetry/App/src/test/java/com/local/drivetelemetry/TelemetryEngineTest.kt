package com.local.drivetelemetry

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TelemetryEngineTest {

    // ~0.0001° latitude ≈ 11.1 m
    private val metersPerMicroDegreeLat = 0.111195

    private fun fix(second: Int, latOffsetMicroDeg: Double, speedKmh: Double?, accuracy: Float = 5f) = GPSFix(
        elapsedRealtimeMillis = second * 1000L,
        latitude = 12.0 + latOffsetMicroDeg / 1_000_000.0,
        longitude = 77.0,
        speedMps = speedKmh?.let { (it / 3.6).toFloat() },
        altitudeMeters = 900.0,
        horizontalAccuracyMeters = accuracy,
    )

    @Test
    fun speedBelowTwoKmhIsTreatedAsIdle() {
        val engine = TelemetryEngine { 0L }
        engine.startTrip()
        engine.onFix(fix(0, 0.0, 1.5))
        val s = engine.onFix(fix(1, 1.0, 1.9))
        assertEquals(0.0, s.liveSpeedKmh, 0.0)
        assertEquals(1.0, s.idleSeconds, 1e-9)
        assertEquals(0.0, s.distanceMeters, 0.0) // parked jitter adds no distance
    }

    @Test
    fun timeIsCreditedToTheRightBucketAndBucketsSumToElapsed() {
        val engine = TelemetryEngine { 0L }
        engine.startTrip()
        var lat = 0.0
        engine.onFix(fix(0, lat, 0.0))
        for (second in 1..10) { // 10 s at 85 km/h ≈ 23.6 m/s
            lat += 23.6 / metersPerMicroDegreeLat
            engine.onFix(fix(second, lat, 85.0))
        }
        val s = engine.currentSnapshot
        assertEquals(10.0, s.bucketSeconds[8], 1e-9) // 80–90 zone
        assertEquals(s.elapsedSeconds, s.bucketSeconds.sum(), 1e-9)
        assertEquals(10.0, s.movingSeconds, 1e-9)
        assertEquals(236.0, s.distanceMeters, 3.0)
        assertEquals(85.0, s.movingAverageKmh, 1.5)
        assertEquals(85.0, s.maxSpeedKmh, 0.01)
    }

    @Test
    fun overallAverageIncludesIdleTimeButMovingAverageDoesNot() {
        val engine = TelemetryEngine { 0L }
        engine.startTrip()
        var lat = 0.0
        engine.onFix(fix(0, lat, 0.0))
        for (second in 1..10) {
            lat += 10.0 / metersPerMicroDegreeLat // 36 km/h
            engine.onFix(fix(second, lat, 36.0))
        }
        for (second in 11..20) engine.onFix(fix(second, lat, 0.0)) // 10 s parked
        val s = engine.currentSnapshot
        assertEquals(36.0, s.movingAverageKmh, 1.0)
        assertEquals(18.0, s.overallAverageKmh, 1.0)
    }

    @Test
    fun autoModeStartsAboveTenAndPausesAfterThreeMinutesStopped() {
        val engine = TelemetryEngine { 0L }.apply { autoModeEnabled = true }
        assertEquals(TripState.IDLE, engine.onFix(fix(0, 0.0, 8.0)).tripState)
        assertEquals(TripState.RUNNING, engine.onFix(fix(1, 3.0, 15.0)).tripState)
        var s = engine.currentSnapshot
        for (second in 2..182) s = engine.onFix(fix(second, 3.0, 0.0))
        assertEquals(TripState.PAUSED, s.tripState)
        assertTrue(s.isAutoPaused)
        assertEquals(TripState.RUNNING, engine.onFix(fix(183, 10.0, 25.0)).tripState)
    }

    @Test
    fun badAccuracyFixesAddNoDistance() {
        val engine = TelemetryEngine { 0L }
        engine.startTrip()
        engine.onFix(fix(0, 0.0, 50.0, accuracy = 80f))
        val s = engine.onFix(fix(1, 125.0, 50.0, accuracy = 80f))
        assertEquals(0.0, s.distanceMeters, 0.0)
    }

    @Test
    fun speedLimitFlag() {
        val engine = TelemetryEngine { 0L }.apply { speedLimitKmh = 80.0 }
        assertFalse(engine.onFix(fix(0, 0.0, 79.0)).isOverSpeedLimit)
        assertTrue(engine.onFix(fix(1, 220.0, 81.0)).isOverSpeedLimit)
    }

    @Test
    fun formatsHms() {
        assertEquals("01:02:05", formatHMS(3725.4))
        assertEquals("00:00:00", formatHMS(-3.0))
    }

    // ---- GPS signal lost: never keep showing an old position or speed ------------------------

    @Test
    fun whenTheSignalIsLostTheDashboardShowsNoGpsAndZeroSpeedButKeepsTheTrip() {
        val engine = TelemetryEngine { 0L }
        engine.startTrip()
        var lat = 0.0
        engine.onFix(fix(0, lat, 65.0))
        for (second in 1..5) {
            lat += 18.06 / metersPerMicroDegreeLat // 65 km/h
            engine.onFix(fix(second, lat, 65.0))
        }
        val before = engine.currentSnapshot
        assertTrue(before.hasGPSFix)
        assertEquals(65.0, before.liveSpeedKmh, 0.5)

        val lost = engine.onSignalLost()
        assertFalse(lost.hasGPSFix)
        assertEquals(0.0, lost.liveSpeedKmh, 0.0)
        assertEquals(before.distanceMeters, lost.distanceMeters, 1e-9) // the trip totals are untouched
        assertEquals(before.elapsedSeconds, lost.elapsedSeconds, 1e-9)
        assertEquals(TripState.RUNNING, lost.tripState)

        // Other updates (a settings change) must not bring the old signal back.
        assertFalse(engine.refresh().hasGPSFix)
    }

    @Test
    fun theFirstFixAfterALostSignalBringsTheSignalBackAndTheGapStillCounts() {
        val engine = TelemetryEngine { 0L }
        engine.startTrip()
        var lat = 0.0
        engine.onFix(fix(0, lat, 65.0))
        for (second in 1..5) {
            lat += 18.06 / metersPerMicroDegreeLat
            engine.onFix(fix(second, lat, 65.0))
        }
        engine.onSignalLost()

        lat += 18.06 * 55 / metersPerMicroDegreeLat // 55 s in a tunnel at the same pace
        val back = engine.onFix(fix(60, lat, 65.0))
        assertTrue(back.hasGPSFix)
        assertEquals(65.0, back.liveSpeedKmh, 0.5)
        assertEquals(60.0, back.elapsedSeconds, 0.5) // 5 s driven + the 55 s gap
        // The long gap was credited to the last known zone (60 to 70 km/h), not to standing still. 65 km/h sits inside the zone.
        assertEquals(60.0, back.bucketSeconds[6], 0.5)
        assertEquals(0.0, back.idleSeconds, 1e-9)
    }

    @Test
    fun losingTheSignalBeforeAnyFixChangesNothing() {
        val engine = TelemetryEngine { 0L }
        val lost = engine.onSignalLost()
        assertFalse(lost.hasGPSFix)
        assertEquals(0.0, lost.liveSpeedKmh, 0.0)
        assertTrue(engine.onFix(fix(0, 0.0, 0.0)).hasGPSFix)
    }
}
