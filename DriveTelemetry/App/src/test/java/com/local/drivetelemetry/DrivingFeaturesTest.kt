package com.local.drivetelemetry

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class DrivingEventDetectorTest {

    private fun fix(second: Int, bearing: Float? = null, latOffsetMicroDeg: Double = 0.0, lonOffsetMicroDeg: Double = 0.0) = GPSFix(
        elapsedRealtimeMillis = second * 1000L,
        latitude = 12.0 + latOffsetMicroDeg / 1_000_000.0,
        longitude = 77.0 + lonOffsetMicroDeg / 1_000_000.0,
        speedMps = null,
        altitudeMeters = 900.0,
        horizontalAccuracyMeters = 5f,
        bearingDegrees = bearing,
    )

    private fun detector(sensitivity: EventSensitivity = EventSensitivity.MEDIUM, useSensor: Boolean = false, noise: Double = 0.0) =
        DrivingEventDetector(sensitivity, useSensor, noise)

    /** Feeds two fixes one second apart and returns what the second one produced. */
    private fun twoFixes(d: DrivingEventDetector, from: Double, to: Double, bearings: Pair<Float?, Float?> = null to null, peak: Double? = null) =
        d.onFix(fix(0, bearings.first), from, null, 0L).let { d.onFix(fix(1, bearings.second), to, peak, 1_000L) }

    // ---- braking and acceleration ------------------------------------------------------------

    @Test
    fun aSuddenDropInSpeedIsHarshBraking() {
        val events = twoFixes(detector(), from = 60.0, to = 40.0) // 5.6 m/s²
        assertEquals(1, events.size)
        assertEquals(DrivingEventType.HARSH_BRAKING, events.single().type)
        assertEquals(5.56, events.single().magnitudeMps2, 0.05)
        assertEquals(40.0, events.single().speedKmh, 0.0)
    }

    @Test
    fun aGentleSlowDownIsNotAnEvent() {
        assertTrue(twoFixes(detector(), from = 60.0, to = 55.0).isEmpty()) // 1.4 m/s²
    }

    @Test
    fun brakingBelowFifteenKmhIsIgnored() {
        assertTrue(twoFixes(detector(), from = 14.0, to = 0.0).isEmpty()) // parking manoeuvre, not harsh braking
    }

    @Test
    fun aSuddenSurgeInSpeedIsHarshAcceleration() {
        val events = twoFixes(detector(), from = 20.0, to = 30.0) // 2.8 m/s²
        assertEquals(DrivingEventType.HARSH_ACCELERATION, events.single().type)
    }

    @Test
    fun sensitivityMovesTheThresholds() {
        // 2.8 m/s² of acceleration: counted at Medium and High, not at Low (threshold 3.25).
        assertEquals(1, twoFixes(detector(EventSensitivity.MEDIUM), 20.0, 30.0).size)
        assertEquals(1, twoFixes(detector(EventSensitivity.HIGH), 20.0, 30.0).size)
        assertTrue(twoFixes(detector(EventSensitivity.LOW), 20.0, 30.0).isEmpty())
        // 2.0 m/s² of braking: only High (threshold 2.25 is not reached either), so still none.
        assertTrue(twoFixes(detector(EventSensitivity.HIGH), 60.0, 52.8).isEmpty())
        // 2.5 m/s² of braking is gentle enough for Medium (3.0) but counts at High (2.25).
        assertTrue(twoFixes(detector(EventSensitivity.MEDIUM), 60.0, 51.0).isEmpty())
        assertEquals(1, twoFixes(detector(EventSensitivity.HIGH), 60.0, 51.0).size)
    }

    // ---- sharp turns -------------------------------------------------------------------------

    @Test
    fun aQuickChangeOfHeadingAtSpeedIsASharpTurn() {
        // 40 km/h and 40 degrees in one second: about 7.7 m/s² sideways.
        val events = twoFixes(detector(), from = 40.0, to = 40.0, bearings = 0f to 40f)
        assertEquals(DrivingEventType.SHARP_TURN, events.single().type)
        assertEquals(7.7, events.single().magnitudeMps2, 0.2)
    }

    @Test
    fun aGentleCurveIsNotASharpTurn() {
        // 60 km/h and 5 degrees in one second: 1.5 m/s² sideways.
        assertTrue(twoFixes(detector(), 60.0, 60.0, bearings = 10f to 15f).isEmpty())
    }

    @Test
    fun aTurnAtWalkingPaceIsIgnored() {
        assertTrue(twoFixes(detector(), 8.0, 8.0, bearings = 0f to 90f).isEmpty())
    }

    @Test
    fun theHeadingWrapsAroundNorth() {
        // 350 to 20 degrees is a 30 degree turn, not 330.
        val events = twoFixes(detector(), 40.0, 40.0, bearings = 350f to 20f)
        assertEquals(DrivingEventType.SHARP_TURN, events.single().type)
        assertEquals(5.8, events.single().magnitudeMps2, 0.2)
    }

    @Test
    fun withoutAGpsBearingTheHeadingComesFromThePositions() {
        val d = detector()
        d.onFix(fix(0), 40.0, null, 0L)
        d.onFix(fix(1, latOffsetMicroDeg = 100.0), 40.0, null, 1_000L) // 11 m north
        val events = d.onFix(fix(2, latOffsetMicroDeg = 100.0, lonOffsetMicroDeg = 100.0), 40.0, null, 2_000L) // then 11 m east
        assertEquals(DrivingEventType.SHARP_TURN, events.single().type)
    }

    // ---- the motion sensor and the other guards ----------------------------------------------

    @Test
    fun theMotionSensorMustConfirmWhenItIsUsed() {
        // Braking of 5.6 m/s² on GPS, but the phone felt almost nothing: a GPS glitch.
        assertTrue(twoFixes(detector(useSensor = true), 60.0, 40.0, peak = 0.5).isEmpty())
        // The same braking with a real jolt is logged.
        assertEquals(1, twoFixes(detector(useSensor = true), 60.0, 40.0, peak = 4.0).size)
        // No sensor data at all: GPS decides alone.
        assertEquals(1, twoFixes(detector(useSensor = true), 60.0, 40.0, peak = null).size)
        // Sensor switched off: the reading is ignored.
        assertEquals(1, twoFixes(detector(useSensor = false), 60.0, 40.0, peak = 0.1).size)
    }

    @Test
    fun aNoisyMountRaisesTheBarButNotAboveNinetyPercent() {
        val calm = detector(useSensor = true, noise = 0.0)
        val noisy = detector(useSensor = true, noise = 1.2)
        val veryNoisy = detector(useSensor = true, noise = 5.0)
        assertTrue(calm.isConfirmed(3.0, 1.9))      // needs 1.8
        assertFalse(noisy.isConfirmed(3.0, 2.0))    // needs 2.4
        assertTrue(noisy.isConfirmed(3.0, 2.5))
        assertFalse(veryNoisy.isConfirmed(3.0, 2.6)) // capped at 2.7
        assertTrue(veryNoisy.isConfirmed(3.0, 2.7))
    }

    @Test
    fun theSameKindOfEventIsNotRepeatedWithinFiveSeconds() {
        val d = detector()
        d.onFix(fix(0), 80.0, null, 0L)
        assertEquals(1, d.onFix(fix(1), 60.0, null, 1_000L).size)  // braking
        d.onFix(fix(2), 80.0, null, 2_000L)                        // speeds back up (an acceleration of its own)
        assertTrue(d.onFix(fix(3), 60.0, null, 3_000L).isEmpty())  // braking again only 2 s later
        d.onFix(fix(8), 80.0, null, 8_000L)
        assertTrue(d.onFix(fix(9), 60.0, null, 9_000L).isNotEmpty()) // 8 s after the first one
    }

    @Test
    fun aGapInTheGpsStreamProducesNoEvent() {
        val d = detector()
        d.onFix(fix(0), 90.0, null, 0L)
        assertTrue(d.onFix(fix(20), 30.0, null, 20_000L).isEmpty()) // 20 s apart: unknown what happened
    }

    @Test
    fun theFirstFixAndAResetNeverProduceAnEvent() {
        val d = detector()
        assertTrue(d.onFix(fix(0), 60.0, null, 0L).isEmpty())
        d.reset()
        assertTrue(d.onFix(fix(1), 20.0, null, 1_000L).isEmpty()) // no previous fix after the reset
    }

    // ---- helpers -----------------------------------------------------------------------------

    @Test
    fun anglesAndBearingsAreComputedCorrectly() {
        assertEquals(20.0, angleDifference(10.0, 350.0), 1e-9)
        assertEquals(-20.0, angleDifference(350.0, 10.0), 1e-9)
        assertEquals(0.0, bearingBetween(12.0, 77.0, 12.001, 77.0), 0.01)    // north
        assertEquals(90.0, bearingBetween(12.0, 77.0, 12.0, 77.001), 0.1)    // east
        assertEquals(180.0, bearingBetween(12.001, 77.0, 12.0, 77.0), 0.01)  // south
    }

    @Test
    fun motionMathGivesLengthAndNoiseLevel() {
        assertEquals(5.0, MotionMath.magnitude(3.0, 4.0, 0.0), 1e-9)
        assertEquals(3.5355, MotionMath.rms(listOf(3.0, 4.0)), 1e-3)
        assertEquals(0.0, MotionMath.rms(emptyList()), 0.0)
    }
}

class AlertRulesTest {

    @Test
    fun theLimitMovesInFiveAndOneKmhSteps() {
        assertEquals(105, SpeedLimitMath.adjust(100, 5))
        assertEquals(95, SpeedLimitMath.adjust(100, -5))
        assertEquals(101, SpeedLimitMath.adjust(100, 1))
        assertEquals(99, SpeedLimitMath.adjust(100, -1))
    }

    @Test
    fun goingBelowTheLowestLimitTurnsTheAlertOff() {
        assertEquals(20, SpeedLimitMath.adjust(21, -1))
        assertEquals(SpeedLimitMath.OFF, SpeedLimitMath.adjust(20, -1))
        assertEquals(SpeedLimitMath.OFF, SpeedLimitMath.adjust(22, -5))
        assertEquals(SpeedLimitMath.OFF, SpeedLimitMath.adjust(0, -5))
    }

    @Test
    fun anyStepUpFromOffStartsAtTheLowestLimit() {
        assertEquals(TripSettings.MIN_SPEED_LIMIT_KMH, SpeedLimitMath.adjust(0, 1))
        assertEquals(TripSettings.MIN_SPEED_LIMIT_KMH, SpeedLimitMath.adjust(0, 5))
    }

    @Test
    fun theLimitNeverPassesTheHighest() {
        assertEquals(200, SpeedLimitMath.adjust(198, 5))
        assertEquals(200, SpeedLimitMath.adjust(200, 1))
    }

    @Test
    fun theSliderMapsToALimitOrOff() {
        assertEquals(SpeedLimitMath.OFF, SpeedLimitMath.fromSlider(0f))
        assertEquals(SpeedLimitMath.OFF, SpeedLimitMath.fromSlider(19.9f))
        assertEquals(20, SpeedLimitMath.fromSlider(20f))
        assertEquals(87, SpeedLimitMath.fromSlider(87.4f))
        assertEquals(200, SpeedLimitMath.fromSlider(250f))
    }

    @Test
    fun theVoiceCooldownLetsOneAlertThroughPerInterval() {
        val cooldown = AlertCooldown { 20_000L }
        assertTrue(cooldown.tryFire(0L))
        assertFalse(cooldown.tryFire(1_000L))     // not every second
        assertFalse(cooldown.tryFire(19_999L))
        assertTrue(cooldown.tryFire(20_000L))
        assertFalse(cooldown.tryFire(25_000L))
        cooldown.reset()
        assertTrue(cooldown.tryFire(25_001L))
    }

    @Test
    fun theCooldownFollowsTheSettingAsItChanges() {
        var seconds = 20L
        val cooldown = AlertCooldown { seconds * 1000 }
        assertTrue(cooldown.tryFire(0L))
        seconds = 5L // the driver shortens it on the fly
        assertFalse(cooldown.tryFire(4_000L))
        assertTrue(cooldown.tryFire(5_000L))
    }

    @Test
    fun theSpokenSentenceHasTheSpeedAndTheLimit() {
        val phrase = SpeedAlertPhrase.build(87, 80)
        assertTrue(phrase.contains("87 kilometres per hour"))
        assertTrue(phrase.contains("limit is 80"))
    }
}

class MapsLinksTest {

    @Test
    fun theGeoLinkHasThePointAndTheEncodedLabel() {
        assertEquals(
            "geo:12.971600,77.594600?q=12.971600,77.594600(Parking%20spot)",
            MapsLinks.geoUri(12.9716, 77.5946, "Parking spot"),
        )
    }

    @Test
    fun specialCharactersInTheLabelAreEncoded() {
        assertEquals("geo:1.000000,2.000000?q=1.000000,2.000000(A%26B%20%281%29)", MapsLinks.geoUri(1.0, 2.0, "A&B (1)"))
        assertTrue(MapsLinks.geoUri(1.0, 2.0, "  ").endsWith("(%20%20)") || MapsLinks.geoUri(1.0, 2.0, "  ").endsWith("(Saved%20spot)"))
        assertTrue(MapsLinks.geoUri(1.0, 2.0, "").endsWith("(Saved%20spot)"))
    }

    @Test
    fun theWebAddressIsTheGoogleMapsSearchLink() {
        assertEquals(
            "https://www.google.com/maps/search/?api=1&query=12.971600,77.594600",
            MapsLinks.webUrl(12.9716, 77.5946),
        )
        assertEquals("https://www.google.com/maps/search/?api=1&query=-33.868800,151.209300", MapsLinks.webUrl(-33.8688, 151.2093))
    }

    @Test
    fun aPhoneWithCommaDecimalsStillGetsDots() {
        val saved = Locale.getDefault()
        try {
            Locale.setDefault(Locale.GERMANY)
            assertTrue(MapsLinks.geoUri(12.5, 77.25, "X").startsWith("geo:12.500000,77.250000?q="))
            assertEquals("https://www.google.com/maps/search/?api=1&query=12.500000,77.250000", MapsLinks.webUrl(12.5, 77.25))
        } finally {
            Locale.setDefault(saved)
        }
    }
}

class TripEventSummaryTest {

    private fun event(type: DrivingEventType) = TripEventEntity(
        tripId = 1, type = type.name, timestampMillis = 0, speedKmh = 50.0, magnitudeMps2 = 3.5, latitude = 12.0, longitude = 77.0,
    )

    @Test
    fun theSummaryCountsEachKindAndSkipsTheOnesThatDidNotHappen() {
        val events = listOf(
            event(DrivingEventType.HARSH_BRAKING), event(DrivingEventType.HARSH_BRAKING),
            event(DrivingEventType.SHARP_TURN), event(DrivingEventType.SHARP_TURN), event(DrivingEventType.SHARP_TURN),
        )
        assertEquals("Harsh braking 2 · Sharp turns 3", eventSummary(events))
        assertEquals("Sharp turn 1", eventSummary(listOf(event(DrivingEventType.SHARP_TURN))))
        assertEquals("", eventSummary(emptyList()))
    }

    @Test
    fun anUnknownStoredTypeDoesNotCrash() {
        val odd = event(DrivingEventType.HARSH_BRAKING).copy(type = "FROM_A_NEWER_VERSION")
        assertEquals(null, odd.eventType())
        assertEquals("", eventSummary(listOf(odd)))
    }
}
