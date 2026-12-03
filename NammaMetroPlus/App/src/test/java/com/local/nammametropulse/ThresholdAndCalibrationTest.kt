package com.local.nammametropulse

import com.local.nammametropulse.data.MetroGraphRepository
import com.local.nammametropulse.domain.BENGALURU_ZONE
import com.local.nammametropulse.domain.CalibrationAdvisor
import com.local.nammametropulse.domain.CatchStatus
import com.local.nammametropulse.domain.CatchabilityCalculator
import com.local.nammametropulse.domain.CaughtVerifier
import com.local.nammametropulse.domain.CommuteAttempt
import com.local.nammametropulse.domain.MetroLine
import com.local.nammametropulse.domain.SwitchMode
import com.local.nammametropulse.domain.SwitchPolicy
import com.local.nammametropulse.domain.TrainArrival
import com.local.nammametropulse.domain.UserLocation
import com.local.nammametropulse.domain.Verification
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZonedDateTime
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

class ThresholdAndCalibrationTest {

    private val network = MetroGraphRepository().network
    private val now: ZonedDateTime = LocalDate.of(2026, 12, 1).atTime(8, 0).atZone(BENGALURU_ZONE)
    private fun train(seconds: Long) = TrainArrival(now.plusSeconds(seconds), isLastOfDay = false)
    private fun trains(vararg seconds: Long) = seconds.map(::train)

    private fun haversine(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Float {
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val a = sin(dLat / 2) * sin(dLat / 2) + cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLon / 2) * sin(dLon / 2)
        return (2 * 6_371_000.0 * asin(sqrt(a))).toFloat()
    }

    // ---- switch threshold --------------------------------------------------------------------

    @Test
    fun theCountdownSwitchesToTheNextTrainOnlyBelowTheThreshold() {
        val walk = 90.0 // already at the station: just the gate
        // A train 100 s away: with a 60 s threshold it is still the target, with 120 s it is dropped.
        val keep = CatchabilityCalculator.assess(trains(100, 400), now, walk, SwitchPolicy(60))
        assertEquals(100L, keep.secondsToTarget)
        val skip = CatchabilityCalculator.assess(trains(100, 400), now, walk, SwitchPolicy(120))
        assertEquals(400L, skip.secondsToTarget)
        assertEquals(CatchStatus.TAKE_NEXT, skip.status)
        // Exactly at the threshold still counts.
        assertEquals(120L, CatchabilityCalculator.assess(trains(120, 400), now, walk, SwitchPolicy(120)).secondsToTarget)
    }

    @Test
    fun aTrainCloserThanTheWalkIsNotSkippedWhileAboveTheThreshold() {
        val result = CatchabilityCalculator.assess(trains(200, 700), now, walkSeconds = 300.0, policy = SwitchPolicy(45))
        assertEquals(200L, result.secondsToTarget)
        assertEquals(CatchStatus.TIGHT_CATCH, result.status)
    }

    @Test
    fun walkPlusBufferModeAddsTheThresholdOnTopOfTheWalk() {
        val policy = SwitchPolicy(60, SwitchMode.WALK_PLUS_BUFFER)
        assertEquals(360.0, policy.cutoffSeconds(300.0), 0.001)
        // 340 s away with a 300 s walk: fits the walk, but not the 60 s buffer, so the next train is chosen.
        assertEquals(900L, CatchabilityCalculator.assess(trains(340, 900), now, 300.0, policy).secondsToTarget)
        assertEquals(340L, CatchabilityCalculator.assess(trains(340, 900), now, 300.0, SwitchPolicy(60)).secondsToTarget)
    }

    @Test
    fun theStatusUsesTheThresholdAsTheComfortMargin() {
        val walk = 300.0
        assertEquals(CatchStatus.COMFORTABLE, CatchabilityCalculator.assess(trains(420), now, walk, SwitchPolicy(120)).status)
        assertEquals(CatchStatus.BRISK, CatchabilityCalculator.assess(trains(420), now, walk, SwitchPolicy(240)).status)
    }

    @Test
    fun aCountdownThatSwitchedNeverGoesBack() {
        val arrivals = trains(100, 400)
        val locked = arrivals[1].time
        val result = CatchabilityCalculator.assess(arrivals, now, 90.0, SwitchPolicy(45), notBefore = locked)
        assertEquals(400L, result.secondsToTarget)
    }

    @Test
    fun theThresholdIsKeptInsideTheSliderRange() {
        assertEquals(SwitchPolicy.MIN_SECONDS, SwitchPolicy.clamp(0))
        assertEquals(SwitchPolicy.MAX_SECONDS, SwitchPolicy.clamp(9_999))
        assertEquals(listOf(45, 60, 90, 120, 180, 240), SwitchPolicy.PRESETS_SECONDS)
        assertTrue(SwitchPolicy.PRESETS_SECONDS.all { (it - SwitchPolicy.MIN_SECONDS) % SwitchPolicy.STEP_SECONDS == 0 })
    }

    // ---- GPS verification of "Caught the Train" ----------------------------------------------

    private val verifier = CaughtVerifier(::haversine)
    private val indiranagar = network.station("IDN")!!
    private val neighbours = network.stationsOn(MetroLine.PURPLE).let { list ->
        val i = list.indexOfFirst { it.code == "IDN" }
        listOf(list[i - 1], list[i + 1])
    }
    private val nowMillis = 1_800_000_000_000L

    private fun fix(latitude: Double, longitude: Double, agoSeconds: Long = 0, accuracy: Float = 15f) =
        UserLocation(latitude, longitude, accuracy, nowMillis - agoSeconds * 1000)

    /** A point on the track [fraction] of the way from Indiranagar towards its neighbour. */
    private fun alongTrack(fraction: Double, neighbour: Int = 1): Pair<Double, Double> {
        val other = neighbours[neighbour]
        return (indiranagar.latitude + (other.latitude - indiranagar.latitude) * fraction) to
            (indiranagar.longitude + (other.longitude - indiranagar.longitude) * fraction)
    }

    @Test
    fun aTapInsideTheStationZoneIsGpsVerified() {
        val result = verifier.verify(listOf(fix(indiranagar.latitude + 0.0004, indiranagar.longitude)), indiranagar, neighbours, nowMillis)
        assertEquals(Verification.GPS_VERIFIED, result.verification)
    }

    @Test
    fun aTapFarAwayAndStandingStillStaysManual() {
        val (lat, lon) = alongTrack(0.5)
        val track = listOf(fix(lat, lon, agoSeconds = 20), fix(lat, lon, agoSeconds = 0))
        val result = verifier.verify(track, indiranagar, neighbours, nowMillis)
        assertEquals(Verification.MANUAL_UNVERIFIED, result.verification)
    }

    @Test
    fun movingAlongTheTrackJustOutsideTheZoneIsVerified() {
        val (lat1, lon1) = alongTrack(0.30)
        val (lat2, lon2) = alongTrack(0.35)
        val track = listOf(fix(lat1, lon1, agoSeconds = 10), fix(lat2, lon2, agoSeconds = 0))
        val result = verifier.verify(track, indiranagar, neighbours, nowMillis)
        assertEquals(result.reason, Verification.GPS_VERIFIED, result.verification)
    }

    @Test
    fun movingAcrossTheTrackFarFromTheStationIsNotVerified() {
        // 400 m east of the station, moving north at about 5 m/s: far from the alignment and the wrong heading.
        val lon = indiranagar.longitude + 0.0037
        val track = listOf(
            fix(indiranagar.latitude, lon, agoSeconds = 10),
            fix(indiranagar.latitude + 0.00045, lon, agoSeconds = 0),
        )
        assertEquals(Verification.MANUAL_UNVERIFIED, verifier.verify(track, indiranagar, neighbours, nowMillis).verification)
    }

    @Test
    fun noFixOrAStaleOrPoorFixIsNeverVerified() {
        assertEquals(Verification.MANUAL_UNVERIFIED, verifier.verify(emptyList(), indiranagar, neighbours, nowMillis).verification)
        val stale = fix(indiranagar.latitude, indiranagar.longitude, agoSeconds = 120)
        assertEquals(Verification.MANUAL_UNVERIFIED, verifier.verify(listOf(stale), indiranagar, neighbours, nowMillis).verification)
        val poor = fix(indiranagar.latitude, indiranagar.longitude, accuracy = 900f)
        assertEquals(Verification.MANUAL_UNVERIFIED, verifier.verify(listOf(poor), indiranagar, neighbours, nowMillis).verification)
    }

    // ---- calibration history -----------------------------------------------------------------

    private fun attempt(
        code: String = "WHTM",
        name: String = "Whitefield (Kadugodi)",
        caught: Boolean,
        verified: Boolean = true,
        delta: Int = 0,
        destination: String? = null,
    ) = CommuteAttempt(
        stationCode = code,
        stationName = name,
        timestampMillis = 1_000L,
        configuredThresholdSec = 120,
        scheduledArrivalMillis = 2_000L,
        reachedBeforeTimer = caught,
        caughtTrain = caught,
        verification = if (verified) Verification.GPS_VERIFIED else Verification.MANUAL_UNVERIFIED,
        actualDeltaSec = delta,
        destinationCode = destination,
    )

    @Test
    fun insightsCountAttemptsPerStation() {
        val list = listOf(
            attempt(caught = true), attempt(caught = true), attempt(caught = false),
            attempt(code = "IDN", name = "Indiranagar", caught = true),
        )
        val insights = CalibrationAdvisor.insights(list)
        assertEquals(listOf("WHTM", "IDN"), insights.map { it.stationCode })
        assertEquals(3, insights[0].attempts)
        assertEquals(2, insights[0].caught)
        assertEquals(2.0 / 3.0, insights[0].successRate, 0.0001)
    }

    @Test
    fun repeatedMissesProduceABufferSuggestionWithTheTypicalLateness() {
        // Three misses, 30 / 30 / 40 s late: median 30 s + 15 s margin = 45 s.
        val list = listOf(
            attempt(caught = true),
            attempt(caught = false, delta = -30),
            attempt(caught = false, delta = -30),
            attempt(caught = false, delta = -40),
        )
        val suggestion = CalibrationAdvisor.suggestions(list) { 120 }.single()
        assertEquals("WHTM", suggestion.stationCode)
        assertEquals(45, suggestion.extraBufferSec)
        assertEquals(165, suggestion.suggestedThresholdSec)
        assertTrue(suggestion.reason.contains("+45s"))
    }

    @Test
    fun noSuggestionWhenTheSuccessRateIsGoodOrThereIsTooLittleData() {
        val good = List(9) { attempt(caught = true) } + attempt(caught = false, delta = -20)
        assertTrue(CalibrationAdvisor.suggestions(good) { 120 }.isEmpty())
        val thin = listOf(attempt(caught = false, delta = -60), attempt(caught = false, delta = -60))
        assertTrue(CalibrationAdvisor.suggestions(thin) { 120 }.isEmpty())
    }

    @Test
    fun unverifiedTapsNeverInfluenceTheSuggestions() {
        val fake = List(6) { attempt(caught = false, verified = false, delta = -90) }
        assertTrue(CalibrationAdvisor.suggestions(fake) { 120 }.isEmpty())
        val mixed = fake + listOf(attempt(caught = true), attempt(caught = true), attempt(caught = true))
        assertTrue(CalibrationAdvisor.suggestions(mixed) { 120 }.isEmpty())
    }

    @Test
    fun theSuggestedThresholdStaysInsideTheAllowedRange() {
        val list = List(4) { attempt(caught = false, delta = -400) }
        val suggestion = CalibrationAdvisor.suggestions(list) { 280 }.single()
        assertEquals(SwitchPolicy.MAX_SECONDS, suggestion.suggestedThresholdSec)
        // Already at the maximum: nothing more to suggest.
        assertTrue(CalibrationAdvisor.suggestions(list) { SwitchPolicy.MAX_SECONDS }.isEmpty())
        assertFalse(suggestion.reason.isEmpty())
        assertNull(CalibrationAdvisor.suggestions(emptyList()) { 120 }.firstOrNull())
    }
}
