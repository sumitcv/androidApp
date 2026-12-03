package com.local.nammametropulse

import com.local.nammametropulse.domain.BENGALURU_ZONE
import com.local.nammametropulse.domain.CatchStatus
import com.local.nammametropulse.domain.CatchabilityCalculator
import com.local.nammametropulse.domain.SwitchPolicy
import com.local.nammametropulse.domain.TrainArrival
import com.local.nammametropulse.domain.TravelMode
import com.local.nammametropulse.domain.WalkingEstimator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZonedDateTime

class CatchabilityTest {

    private val now: ZonedDateTime = ZonedDateTime.of(2026, 12, 1, 9, 0, 0, 0, BENGALURU_ZONE)
    private val walk = 300.0 // 5 minutes to reach the platform

    private fun train(secondsFromNow: Long) = TrainArrival(now.plusSeconds(secondsFromNow), isLastOfDay = false)

    private fun assess(vararg seconds: Long, policy: SwitchPolicy = SwitchPolicy(), lock: Boolean = false) =
        CatchabilityCalculator.assess(seconds.map(::train), now, walk, policy, lockTarget = lock)

    // ---- reach time --------------------------------------------------------------------------

    @Test
    fun reachTimeIsDistanceOverSpeedPlusTheGateBuffer() {
        assertEquals(30.0, WalkingEstimator.walkSeconds(0.0), 1e-9)     // default 30 s gate buffer
        assertEquals(30.0, WalkingEstimator.walkSeconds(null), 1e-9)    // no GPS: assume at the station
        assertEquals(630.0, WalkingEstimator.walkSeconds(750.0), 1e-9)  // 600 s at 4.5 km/h + 30 s
        assertEquals(600.0, WalkingEstimator.walkSeconds(750.0, gateBufferSeconds = 0), 1e-9)
        assertEquals(690.0, WalkingEstimator.walkSeconds(750.0, gateBufferSeconds = 90), 1e-9)
    }

    @Test
    fun theGateBufferOffersZeroThirtySixtyAndNinetySecondsWithThirtyAsDefault() {
        assertEquals(listOf(0, 30, 60, 90), WalkingEstimator.GATE_BUFFER_OPTIONS_SECONDS)
        assertEquals(30, WalkingEstimator.DEFAULT_GATE_BUFFER_SECONDS)
    }

    @Test
    fun fasterTravelModesShortenTheReachTime() {
        val walking = WalkingEstimator.walkSeconds(2000.0, TravelMode.WALK.metersPerSecond)
        val running = WalkingEstimator.walkSeconds(2000.0, TravelMode.FAST_WALK.metersPerSecond)
        val vehicle = WalkingEstimator.walkSeconds(2000.0, TravelMode.VEHICLE.metersPerSecond)
        assertEquals(1630.0, walking, 0.001)
        assertEquals(930.0, running, 0.001)
        assertEquals(318.0, vehicle, 0.001)
        assertTrue(walking > running && running > vehicle)
    }

    // ---- status ------------------------------------------------------------------------------

    @Test
    fun greenWhenTheReachTimePlusTheThresholdFitsBeforeTheTrain() {
        val result = assess(420, 720)
        assertEquals(CatchStatus.COMFORTABLE, result.status)
        assertEquals(420L, result.secondsToTarget)
        assertEquals(120L, result.marginSeconds)
        assertEquals(720L, result.secondsToFollowing)
    }

    @Test
    fun amberWhenYouShouldArriveButWithLessThanTheThresholdToSpare() {
        assertEquals(CatchStatus.BRISK, assess(419, 720).status)
        assertEquals(CatchStatus.BRISK, assess(300, 600).status) // exactly the reach time still counts
    }

    @Test
    fun aTrainCloserThanTheReachTimeStaysOnScreenAsATightCatch() {
        val result = assess(240, 540) // 240 s away, 300 s needed
        assertEquals(CatchStatus.TIGHT_CATCH, result.status)
        assertEquals(240L, result.secondsToTarget)
        assertEquals(-60L, result.marginSeconds)
        assertTrue(result.missed.isEmpty())
        assertEquals(300L, result.switchGapSeconds)
    }

    @Test
    fun theCountdownMovesOnOnlyWhenTheTrainIsNearerThanTheThreshold() {
        val result = assess(100, 540) // 100 s is below the 120 s threshold
        assertEquals(CatchStatus.TAKE_NEXT, result.status)
        assertEquals(540L, result.secondsToTarget)
        assertEquals(1, result.missed.size)
        assertEquals(100L, result.missed.first().time.toEpochSecond() - now.toEpochSecond())
    }

    @Test
    fun withAThresholdOfZeroTheImmediateTrainStaysUntilItReachesZero() {
        val result = assess(5, 300, policy = SwitchPolicy(0))
        assertEquals(CatchStatus.TIGHT_CATCH, result.status)
        assertEquals(5L, result.secondsToTarget)
        assertTrue(result.missed.isEmpty())
    }

    @Test
    fun theImmediateTrainIsKeptEvenWhenNoTrainClearsTheThreshold() {
        val result = assess(60, policy = SwitchPolicy(120))
        assertEquals(60L, result.secondsToTarget)
        assertEquals(CatchStatus.TIGHT_CATCH, result.status)
        assertNull(result.following)
    }

    @Test
    fun severalTrainsBelowTheThresholdAreSkippedNotHidden() {
        val result = CatchabilityCalculator.assess(listOf(30L, 90L, 360L, 660L).map(::train), now, walkSeconds = 500.0)
        assertEquals(CatchStatus.TAKE_NEXT, result.status)
        assertEquals(360L, result.secondsToTarget)
        assertEquals(2, result.missed.size)
        assertEquals(660L, result.secondsToFollowing)
    }

    // ---- lock and manual switch --------------------------------------------------------------

    @Test
    fun aLockedCountdownStaysOnTheImmediateTrainWhateverTheDistance() {
        val result = assess(100, 540, lock = true) // 100 s is under the threshold and the reach time
        assertTrue(result.isLocked)
        assertEquals(100L, result.secondsToTarget)
        assertEquals(CatchStatus.TIGHT_CATCH, result.status)
        assertEquals(540L, result.secondsToFollowing)
    }

    @Test
    fun aManualSwitchSkipsTheEarlierTrainForGood() {
        val arrivals = listOf(600L, 900L).map(::train)
        val result = CatchabilityCalculator.assess(arrivals, now, walk, notBefore = arrivals[0].time.plusSeconds(1))
        assertEquals(900L, result.secondsToTarget)
        assertEquals(CatchStatus.TAKE_NEXT, result.status)
        assertEquals(1, result.missed.size)
    }

    @Test
    fun aLockedCountdownAfterASwitchStaysOnTheNewTrain() {
        val arrivals = listOf(150L, 450L, 750L).map(::train)
        val result = CatchabilityCalculator.assess(arrivals, now, walk, notBefore = arrivals[0].time.plusSeconds(1), lockTarget = true)
        assertEquals(450L, result.secondsToTarget)
        assertTrue(result.isLocked)
    }

    @Test
    fun nothingLeftToAimForWhenEveryTrainWasSwitchedAway() {
        val arrivals = listOf(150L, 450L).map(::train)
        val result = CatchabilityCalculator.assess(arrivals, now, walk, notBefore = arrivals[1].time.plusSeconds(1))
        assertEquals(CatchStatus.CANNOT_CATCH, result.status)
        assertNull(result.target)
        assertFalse(result.isLocked)
    }

    @Test
    fun noTrainsAtAll() {
        assertEquals(CatchStatus.NO_TRAINS, CatchabilityCalculator.assess(emptyList(), now, walk).status)
    }

    @Test
    fun secondsAreRoundedUpSoTheClockNeverShowsZeroEarly() {
        val almost = TrainArrival(now.plusNanos(200_000_000), false)
        assertEquals(1L, CatchabilityCalculator.secondsUntil(now, almost.time))
        assertEquals(0L, CatchabilityCalculator.secondsUntil(now, now))
    }
}
