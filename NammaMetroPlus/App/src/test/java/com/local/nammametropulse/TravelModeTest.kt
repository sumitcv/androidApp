package com.local.nammametropulse

import com.local.nammametropulse.data.MetroGraphRepository
import com.local.nammametropulse.domain.BENGALURU_ZONE
import com.local.nammametropulse.domain.CatchStatus
import com.local.nammametropulse.domain.Direction
import com.local.nammametropulse.domain.MetroLine
import com.local.nammametropulse.domain.ScheduleCalculator
import com.local.nammametropulse.domain.SpeedTracker
import com.local.nammametropulse.domain.SwitchPolicy
import com.local.nammametropulse.domain.TravelMode
import com.local.nammametropulse.domain.TravelSpeed
import com.local.nammametropulse.domain.TripPlanner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZonedDateTime

class TravelModeTest {

    @Test
    fun theThreeModesHaveTheRequestedSpeeds() {
        assertEquals(4.5, TravelMode.WALK.kmPerHour, 0.0)
        assertEquals(8.0, TravelMode.FAST_WALK.kmPerHour, 0.0)
        assertEquals(25.0, TravelMode.VEHICLE.kmPerHour, 0.0)
        assertEquals(1.25, TravelMode.WALK.metersPerSecond, 1e-9)
        assertTrue(TravelMode.WALK.label.startsWith("Walk (4.5"))
    }

    @Test
    fun liveGpsSpeedAboveThreeMetresPerSecondReplacesTheModeSpeed() {
        assertEquals(1.25, TravelSpeed.effectiveMetersPerSecond(TravelMode.WALK, null), 1e-9)
        assertEquals(1.25, TravelSpeed.effectiveMetersPerSecond(TravelMode.WALK, 3.0), 1e-9) // exactly 3.0 is not "faster"
        assertEquals(5.0, TravelSpeed.effectiveMetersPerSecond(TravelMode.WALK, 5.0), 1e-9)
        assertEquals(5.0, TravelSpeed.effectiveMetersPerSecond(TravelMode.VEHICLE, 5.0), 1e-9) // live wins over the mode
        assertTrue(TravelSpeed.isLiveSpeedUsed(3.1))
        assertFalse(TravelSpeed.isLiveSpeedUsed(2.9))
    }

    @Test
    fun liveSpeedIsClampedToAReasonableRange() {
        assertEquals(TravelSpeed.LIVE_SPEED_MAX, TravelSpeed.effectiveMetersPerSecond(TravelMode.WALK, 90.0), 1e-9)
        assertEquals(TravelSpeed.LIVE_SPEED_THRESHOLD, TravelSpeed.effectiveMetersPerSecond(TravelMode.WALK, 3.0001), 0.001)
    }

    @Test
    fun theSpeedTrackerSmoothsAndDropsBackWhenYouStop() {
        val tracker = SpeedTracker()
        assertNull(tracker.update(null))          // a fix with no speed
        assertNull(tracker.update(2.0f))          // slow: not "moving"
        assertEquals(6.0, tracker.update(6.0f)!!, 1e-6)
        val smoothed = tracker.update(8.0f)!!     // 0.6 * 6 + 0.4 * 8
        assertEquals(6.8, smoothed, 1e-6)
        assertNull(tracker.update(1.0f))          // stopped: back to the selected mode at once
        assertNull(tracker.current)
        tracker.update(7.0f)
        tracker.reset()
        assertNull(tracker.current)
    }

    // ---- through the trip planner ------------------------------------------------------------

    private val network = MetroGraphRepository().network
    private val planner = TripPlanner(ScheduleCalculator(network, { false }), network)
    private val station = network.station("IDN")!!
    private val now: ZonedDateTime = LocalDate.of(2026, 12, 1).atTime(9, 0, 7).atZone(BENGALURU_ZONE)

    private fun plan(distance: Double?, speed: Double = TravelMode.WALK.metersPerSecond, gate: Int = 30, policy: SwitchPolicy = SwitchPolicy(), lock: Boolean = false) =
        planner.plan(station, MetroLine.PURPLE, Direction.TOWARDS_END, now, distance, policy, null, speed, gate, lock)!!

    @Test
    fun theGateBufferAndSpeedFeedTheReachTimeOfThePlan() {
        val walking = plan(500.0)
        assertEquals(500.0 / 1.25 + 30, walking.walkSeconds, 1e-6)
        assertEquals(30, walking.gateBufferSeconds)

        val noBuffer = plan(500.0, gate = 0)
        assertEquals(400.0, noBuffer.walkSeconds, 1e-6)

        val vehicle = plan(500.0, speed = TravelMode.VEHICLE.metersPerSecond, gate = 60)
        assertEquals(500.0 / TravelMode.VEHICLE.metersPerSecond + 60, vehicle.walkSeconds, 1e-6)
        assertTrue(vehicle.walkSeconds < walking.walkSeconds)
    }

    @Test
    fun aFarAwayCommuterStillSeesTheImmediateTrainWithATightCatchBadge() {
        // 2 km away on foot is about 27 minutes, far more than the time to the next train.
        val result = plan(2000.0, policy = SwitchPolicy(0))
        assertNotNull(result.assessment.target)
        assertEquals(CatchStatus.TIGHT_CATCH, result.assessment.status)
        assertTrue(result.assessment.missed.isEmpty())
        assertEquals(result.schedule.arrivals.first(), result.assessment.target)
    }

    @Test
    fun travellingByVehicleTurnsTheSameDistanceIntoAComfortableCatch() {
        val onFoot = plan(2000.0, policy = SwitchPolicy(0))
        val byVehicle = plan(2000.0, speed = TravelMode.VEHICLE.metersPerSecond, policy = SwitchPolicy(0))
        assertEquals(CatchStatus.TIGHT_CATCH, onFoot.assessment.status)
        assertTrue(byVehicle.walkSeconds < onFoot.walkSeconds)
    }

    @Test
    fun lockingKeepsTheImmediateTrainEvenBelowTheThreshold() {
        // 09:00:07 on a 5-minute timetable: some train comes within the next five minutes; a 300 s threshold would skip it.
        val locked = plan(0.0, policy = SwitchPolicy(300), lock = true)
        assertTrue(locked.assessment.isLocked)
        assertEquals(locked.schedule.arrivals.first(), locked.assessment.target)
        assertTrue(locked.assessment.missed.isEmpty())
    }
}
