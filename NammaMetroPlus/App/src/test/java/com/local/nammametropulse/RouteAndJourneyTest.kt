package com.local.nammametropulse

import com.local.nammametropulse.data.MetroGraphRepository
import com.local.nammametropulse.domain.BENGALURU_ZONE
import com.local.nammametropulse.domain.Direction
import com.local.nammametropulse.domain.JourneyProgressCalculator
import com.local.nammametropulse.domain.JourneyResync
import com.local.nammametropulse.domain.MetroLine
import com.local.nammametropulse.domain.MetroNetwork
import com.local.nammametropulse.domain.MetroStation
import com.local.nammametropulse.domain.RouteEtaEngine
import com.local.nammametropulse.domain.ScheduleCalculator
import com.local.nammametropulse.domain.StopKind
import com.local.nammametropulse.domain.StopState
import com.local.nammametropulse.domain.UserLocation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Duration
import java.time.LocalDate
import java.time.ZonedDateTime
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

class RouteAndJourneyTest {

    private val network: MetroNetwork = MetroGraphRepository().network
    private val calculator = ScheduleCalculator(network, { false })
    private val engine = RouteEtaEngine(network, calculator)

    // A Tuesday morning, so the weekday timetable applies and trains run every 5 minutes.
    private val tuesday = LocalDate.of(2026, 12, 1)
    private fun at(hour: Int, minute: Int, second: Int = 0): ZonedDateTime = tuesday.atTime(hour, minute, second).atZone(BENGALURU_ZONE)

    private fun station(code: String): MetroStation = network.station(code)!!

    private fun haversine(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Float {
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val a = sin(dLat / 2) * sin(dLat / 2) + cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLon / 2) * sin(dLon / 2)
        return (2 * 6_371_000.0 * asin(sqrt(a))).toFloat()
    }

    // ---- graph: hops, dwell ------------------------------------------------------------------

    @Test
    fun everyHopHasARealisticRunTimeAndTheHopsAddUpToTheTimetable() {
        MetroLine.entries.forEach { line ->
            val stations = network.stationsOn(line)
            var total = 0
            for (order in 0 until stations.lastIndex) {
                val hop = network.hop(line, order, order + 1)
                assertTrue("$line hop $order run ${hop.runSeconds}s", hop.runSeconds in 40..400)
                total += hop.totalSeconds
            }
            val expected = Math.round(network.spec(line).totalTravelMinutes * 60).toInt()
            assertEquals("$line end to end", expected, total)
        }
    }

    @Test
    fun dwellIsTwentyFiveSecondsOrThirtyAtInterchangeAndNothingAtATerminalStart() {
        assertEquals(25, network.dwellSeconds(station("IDN")))
        assertEquals(30, network.dwellSeconds(station("KGWA")))
        assertEquals(0, network.hop(MetroLine.PURPLE, 0, 1).dwellAtFromSeconds)
        val last = network.stationsOn(MetroLine.PURPLE).lastIndex
        assertEquals(0, network.hop(MetroLine.PURPLE, last, last - 1).dwellAtFromSeconds)
        assertEquals(25, network.hop(MetroLine.PURPLE, 5, 6).dwellAtFromSeconds)
    }

    @Test
    fun theHopTableIsTheSameInBothDirections() {
        val forward = network.hop(MetroLine.GREEN, 10, 11).runSeconds
        val backToo = network.hop(MetroLine.GREEN, 12, 11).runSeconds
        assertEquals(network.hop(MetroLine.GREEN, 11, 12).runSeconds, backToo)
        assertTrue(forward > 0)
    }

    // ---- route solver ------------------------------------------------------------------------

    @Test
    fun aTripOnOneLineIsASingleLegInTheRightDirection() {
        val route = engine.plan(station("WHTM"), station("KGWA"))!!
        assertEquals(1, route.legs.size)
        assertEquals(MetroLine.PURPLE, route.legs[0].line)
        assertEquals(Direction.TOWARDS_END, route.legs[0].direction)
        assertEquals("WHTM", route.legs[0].stations.first().code)
        assertEquals("KGWA", route.legs[0].stations.last().code)
        assertNull(route.interchange)

        val back = engine.plan(station("KGWA"), station("WHTM"), MetroLine.PURPLE)!!
        assertEquals(Direction.TOWARDS_START, back.legs[0].direction)
        assertEquals("KGWA", back.legs[0].stations.first().code)
        assertEquals("WHTM", back.legs[0].stations.last().code)
    }

    @Test
    fun aCrossLineTripChangesAtMajestic() {
        val route = engine.plan(station("WHTM"), station("BSNK"))!!
        assertEquals(2, route.legs.size)
        assertTrue(route.isCrossLine)
        assertEquals("KGWA", route.interchange!!.code)
        assertEquals(MetroLine.PURPLE, route.legs[0].line)
        assertEquals(MetroLine.GREEN, route.legs[1].line)
        assertEquals(Direction.TOWARDS_END, route.legs[1].direction) // Majestic to Banashankari runs towards Silk Institute
        assertEquals("BSNK", route.legs[1].stations.last().code)
    }

    @Test
    fun theSameStationHasNoRoute() {
        assertNull(engine.plan(station("IDN"), station("IDN")))
    }

    @Test
    fun anInterchangeOriginUsesTheSharedLineOfTheDestination() {
        val toGreen = engine.plan(station("KGWA"), station("BSNK"))!!
        assertEquals(MetroLine.GREEN, toGreen.legs.single().line)
        val toPurple = engine.plan(station("KGWA"), station("IDN"))!!
        assertEquals(MetroLine.PURPLE, toPurple.legs.single().line)
        assertEquals(Direction.TOWARDS_START, toPurple.legs.single().direction)
    }

    // ---- ETA and timeline --------------------------------------------------------------------

    @Test
    fun theOneLineEtaEqualsTheTimetableGapPlusTheBoardingHalt() {
        val route = engine.plan(station("WHTM"), station("KGWA"))!!
        val boarded = at(8, 0)
        val timeline = engine.timeline(route, boarded)
        val gapSeconds = Math.round(station("KGWA").stopOn(MetroLine.PURPLE)!!.offsetFromStartMinutes * 60)
        assertEquals(boarded.plusSeconds(RouteEtaEngine.BOARDING_REMAINING_DWELL_SECONDS + gapSeconds), timeline.arrivalAtDestination)
        assertEquals(StopKind.ORIGIN, timeline.stops.first().kind)
        assertEquals(StopKind.DESTINATION, timeline.stops.last().kind)
        assertEquals(route.legs[0].stations.size, timeline.stops.size)
        assertTrue(timeline.stops.zipWithNext().all { (a, b) -> b.arrival.isAfter(a.arrival) })
    }

    @Test
    fun theCrossLineEtaIncludesTheTransferWalkAndTheWaitForTheNextTrain() {
        val route = engine.plan(station("WHTM"), station("BSNK"))!!
        val boarded = at(8, 0)
        val timeline = engine.timeline(route, boarded, transferBufferSeconds = 270)

        val interchange = timeline.stops[timeline.interchangeIndex]
        assertEquals("KGWA", interchange.station.code)
        val transfer = interchange.transfer!!
        assertEquals(MetroLine.GREEN, transfer.toLine)
        assertEquals(270, transfer.bufferSeconds)
        assertFalse(transfer.isWaitEstimated)
        // The wait is shorter than a train interval, and the new train leaves after the walk is over.
        assertTrue(transfer.waitSeconds in 0..600)
        assertTrue(transfer.nextTrainDeparture.isAfter(interchange.arrival.plusSeconds(270)))
        assertEquals(transfer.nextTrainDeparture, interchange.departure)

        // Stations are listed once each, Majestic included once.
        assertEquals(route.stationCount + 1, timeline.stops.size)
        assertEquals(1, timeline.stops.count { it.station.code == "KGWA" })
        assertEquals(StopKind.DESTINATION, timeline.stops.last().kind)
        assertEquals(MetroLine.GREEN, timeline.stops.last().line)
        assertTrue(timeline.stops.zipWithNext().all { (a, b) -> b.arrival.isAfter(a.arrival) })
        // Total is at least ride time on both lines plus the walk.
        assertTrue(timeline.totalSeconds > 270)
    }

    @Test
    fun withNoMoreTrainsTheInterchangeUsesAnEstimatedWait() {
        val route = engine.plan(station("WHTM"), station("BSNK"))!!
        // Boarding at 22:55 reaches Majestic after the last Green train has gone.
        val timeline = engine.timeline(route, at(22, 55))
        assertTrue(timeline.stops[timeline.interchangeIndex].transfer!!.isWaitEstimated)
    }

    @Test
    fun theTransferBufferShiftsTheArrival() {
        val route = engine.plan(station("WHTM"), station("BSNK"))!!
        val short = engine.timeline(route, at(8, 0), 240)
        val long = engine.timeline(route, at(8, 0), 300)
        assertFalse(short.arrivalAtDestination.isAfter(long.arrivalAtDestination))
    }

    // ---- live progress -----------------------------------------------------------------------

    @Test
    fun theTimelineMarksPassedCurrentNextAndUpcomingStations() {
        val route = engine.plan(station("WHTM"), station("KGWA"))!!
        val boarded = at(8, 0)
        val timeline = engine.timeline(route, boarded)

        val start = JourneyProgressCalculator.compute(timeline, boarded.plusSeconds(1))
        assertEquals(0, start.currentIndex)
        assertEquals(StopState.CURRENT, start.stops[0].state)
        assertEquals(StopState.NEXT, start.stops[1].state)
        assertTrue(start.stops.drop(2).all { it.state == StopState.UPCOMING })
        assertTrue(start.isTrainAtStation)

        val midTime = timeline.stops[5].arrival.plusSeconds(60) // the train has left station 5
        val mid = JourneyProgressCalculator.compute(timeline, midTime)
        assertEquals(5, mid.currentIndex)
        assertFalse(mid.isTrainAtStation)
        assertEquals(StopState.PASSED, mid.stops[4].state)
        assertEquals(StopState.CURRENT, mid.stops[5].state)
        assertEquals(StopState.NEXT, mid.stops[6].state)
        assertEquals(6, mid.nextIndex)
        // Every future station has its own countdown.
        assertTrue(mid.stops.drop(6).all { it.secondsToArrival > 0 })
        assertEquals(mid.stops[6].secondsToArrival < mid.stops[7].secondsToArrival, true)
    }

    @Test
    fun theJourneyFinishesAtTheDestination() {
        val route = engine.plan(station("WHTM"), station("KGWA"))!!
        val timeline = engine.timeline(route, at(8, 0))
        val done = JourneyProgressCalculator.compute(timeline, timeline.arrivalAtDestination)
        assertTrue(done.isFinished)
        assertNull(done.nextIndex)
        assertEquals(0L, done.secondsToDestination)
        assertTrue(done.stops.all { it.state == StopState.PASSED })
    }

    @Test
    fun aPositiveShiftDelaysEveryCountdown() {
        val route = engine.plan(station("WHTM"), station("KGWA"))!!
        val timeline = engine.timeline(route, at(8, 0))
        val now = at(8, 3)
        val onTime = JourneyProgressCalculator.compute(timeline, now, 0)
        val late = JourneyProgressCalculator.compute(timeline, now, 90)
        assertEquals(90, late.secondsToDestination - onTime.secondsToDestination)
    }

    @Test
    fun theInterchangeAlertIsDueTwoStationsBeforeTheInterchange() {
        val route = engine.plan(station("WHTM"), station("BSNK"))!!
        val timeline = engine.timeline(route, at(8, 0))
        val interchange = timeline.interchangeIndex
        val farBefore = JourneyProgressCalculator.compute(timeline, timeline.stops[interchange - 3].arrival.plusSeconds(5))
        val twoBefore = JourneyProgressCalculator.compute(timeline, timeline.stops[interchange - 2].arrival.plusSeconds(5))
        val atInterchange = JourneyProgressCalculator.compute(timeline, timeline.stops[interchange].arrival.plusSeconds(5))
        val afterChange = JourneyProgressCalculator.compute(timeline, timeline.stops[interchange + 1].arrival.plusSeconds(5))
        assertFalse(farBefore.isInterchangeAlertDue)
        assertTrue(twoBefore.isInterchangeAlertDue)
        assertTrue(atInterchange.isInterchangeAlertDue)
        assertFalse(afterChange.isInterchangeAlertDue)
    }

    @Test
    fun aTripWithNoChangeNeverRaisesTheInterchangeAlert() {
        val route = engine.plan(station("WHTM"), station("KGWA"))!!
        val timeline = engine.timeline(route, at(8, 0))
        assertEquals(-1, timeline.interchangeIndex)
        assertFalse(JourneyProgressCalculator.compute(timeline, at(8, 20)).isInterchangeAlertDue)
    }

    // ---- GPS re-sync and the underground fallback --------------------------------------------

    @Test
    fun aFixNearAStationRealignsTheTimetable() {
        val route = engine.plan(station("WHTM"), station("KGWA"))!!
        val timeline = engine.timeline(route, at(8, 0))
        val target = timeline.stops[3]
        val fixTime = target.arrival.plusSeconds(60)
        val fix = UserLocation(target.station.latitude, target.station.longitude, 10f, fixTime.toInstant().toEpochMilli())

        val shift = JourneyResync.correctedShift(timeline, currentIndex = 2, currentShiftSeconds = 0, fix = fix, distanceMeters = ::haversine)
        assertNotNull(shift)
        val halfHalt = Duration.between(target.arrival, target.departure).seconds / 2
        assertEquals(60 - halfHalt, shift)
    }

    @Test
    fun withoutAUsableFixTheScheduleKeepsItsLastShift() {
        val route = engine.plan(station("WHTM"), station("KGWA"))!!
        val timeline = engine.timeline(route, at(8, 0))
        val target = timeline.stops[3]
        val now = target.arrival.toInstant().toEpochMilli()
        // Poor accuracy (tunnel), far away, or a station the train cannot be at yet: no change.
        val poor = UserLocation(target.station.latitude, target.station.longitude, 400f, now)
        val far = UserLocation(target.station.latitude + 0.05, target.station.longitude, 10f, now)
        val tooFarAhead = timeline.stops[9].station.let { UserLocation(it.latitude, it.longitude, 10f, now) }
        listOf(poor, far, tooFarAhead).forEach {
            assertNull(JourneyResync.correctedShift(timeline, 2, 0, it, ::haversine))
        }
        // The progress keeps moving on the timetable.
        val progress = JourneyProgressCalculator.compute(timeline, target.arrival.plusSeconds(10), 0)
        assertEquals(3, progress.currentIndex)
    }
}
