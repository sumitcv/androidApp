package com.local.nammametropulse

import com.local.nammametropulse.data.MetroGraphRepository
import com.local.nammametropulse.domain.BENGALURU_ZONE
import com.local.nammametropulse.domain.Direction
import com.local.nammametropulse.domain.LineStop
import com.local.nammametropulse.domain.MetroLine
import com.local.nammametropulse.domain.ScheduleCalculator
import com.local.nammametropulse.domain.ServiceCalendar
import com.local.nammametropulse.domain.ServicePhase
import com.local.nammametropulse.domain.TripPlanner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Duration
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZonedDateTime

class ScheduleCalculatorTest {

    private val network = MetroGraphRepository().network
    private val calculator = ScheduleCalculator(network, { date -> ServiceCalendar.isSundayOrHoliday(date) })

    // Tuesday 1 Dec 2026 (weekday), Sunday 29 Nov 2026
    private val tuesday = LocalDate.of(2026, 12, 1)
    private val sunday = LocalDate.of(2026, 11, 29)

    private fun stop(code: String, line: MetroLine): LineStop = network.station(code)!!.stopOn(line)!!

    private fun at(date: LocalDate, hour: Int, minute: Int, second: Int = 0): ZonedDateTime =
        ZonedDateTime.of(date, LocalTime.of(hour, minute, second), BENGALURU_ZONE)

    private fun gapsInMinutes(arrivals: List<ZonedDateTime>): List<Long> =
        arrivals.zipWithNext { a, b -> Duration.between(a, b).toMinutes() }

    private fun arrivalsBetween(code: String, line: MetroLine, date: LocalDate, from: LocalTime, to: LocalTime, direction: Direction = Direction.TOWARDS_END) =
        calculator.arrivalsFor(date, stop(code, line), direction).map { it.time }
            .filter { !it.toLocalTime().isBefore(from) && !it.toLocalTime().isAfter(to) }

    // ---- first and last train ----------------------------------------------------------------

    @Test
    fun firstTrainIsFiveAmFromTheTerminalPlusStationOffset() {
        val whitefield = calculator.arrivalsFor(tuesday, stop("WHTM", MetroLine.PURPLE), Direction.TOWARDS_END)
        assertEquals(at(tuesday, 5, 0), whitefield.first().time)

        val majestic = stop("KGWA", MetroLine.PURPLE)
        val expectedOffsetSeconds = (majestic.offsetFromStartMinutes * 60).toLong()
        val firstAtMajestic = calculator.arrivalsFor(tuesday, majestic, Direction.TOWARDS_END).first().time
        assertEquals(at(tuesday, 5, 0).plusSeconds(expectedOffsetSeconds), firstAtMajestic)
    }

    @Test
    fun oppositeDirectionUsesTheFarTerminalAsOrigin() {
        val majestic = stop("KGWA", MetroLine.PURPLE)
        val offsetFromChallaghatta = network.spec(MetroLine.PURPLE).totalTravelMinutes - majestic.offsetFromStartMinutes
        val first = calculator.arrivalsFor(tuesday, majestic, Direction.TOWARDS_START).first().time
        assertEquals(at(tuesday, 5, 0).plusSeconds(Math.round(offsetFromChallaghatta * 60)), first)
    }

    @Test
    fun sundayAndFixedHolidaysStartAtSevenAm() {
        assertEquals(at(sunday, 7, 0), calculator.arrivalsFor(sunday, stop("WHTM", MetroLine.PURPLE), Direction.TOWARDS_END).first().time)
        val republicDay = LocalDate.of(2027, 1, 26) // a Tuesday
        assertEquals(at(republicDay, 7, 0), calculator.arrivalsFor(republicDay, stop("WHTM", MetroLine.PURPLE), Direction.TOWARDS_END).first().time)
    }

    @Test
    fun lastTrainLeavesTheTerminalAtElevenPmAndIsMarked() {
        val arrivals = calculator.arrivalsFor(tuesday, stop("WHTM", MetroLine.PURPLE), Direction.TOWARDS_END)
        assertEquals(at(tuesday, 23, 0), arrivals.last().time)
        assertTrue(arrivals.last().isLastOfDay)
        assertEquals(1, arrivals.count { it.isLastOfDay })
    }

    @Test
    fun lateTrainsAtFarStationsRunPastMidnight() {
        val kengeri = stop("KGIT", MetroLine.PURPLE)
        val last = calculator.arrivalsFor(tuesday, kengeri, Direction.TOWARDS_END).last().time
        assertEquals(tuesday.plusDays(1), last.toLocalDate())

        // Five minutes before it, the service is still running (yesterday's timetable).
        val running = calculator.snapshot(kengeri, Direction.TOWARDS_END, last.minusMinutes(5))
        assertEquals(ServicePhase.RUNNING, running.phase)
        assertTrue(running.arrivals.last().isLastOfDay)
        assertTrue(running.showLastTrainAlert)

        val after = calculator.snapshot(kengeri, Direction.TOWARDS_END, last.plusMinutes(1))
        assertEquals(ServicePhase.AFTER_LAST_TRAIN, after.phase)
    }

    // ---- frequency by time of day ------------------------------------------------------------

    @Test
    fun morningPeakIsEveryFiveMinutesOutsideTheCore() {
        val gaps = gapsInMinutes(arrivalsBetween("DKIA", MetroLine.PURPLE, tuesday, LocalTime.of(8, 30), LocalTime.of(11, 0)))
        assertTrue(gaps.isNotEmpty())
        assertTrue("gaps were $gaps", gaps.all { it == 5L })
    }

    @Test
    fun morningPeakIsThreeToFourMinutesOnTheCoreStretch() {
        val gaps = gapsInMinutes(arrivalsBetween("IDN", MetroLine.PURPLE, tuesday, LocalTime.of(8, 30), LocalTime.of(11, 0)))
        assertTrue("gaps were $gaps", gaps.all { it == 3L || it == 4L })
        assertTrue(gaps.size > 30)
    }

    @Test
    fun afternoonIsEightToTenMinutes() {
        val gaps = gapsInMinutes(arrivalsBetween("DKIA", MetroLine.PURPLE, tuesday, LocalTime.of(12, 0), LocalTime.of(16, 0)))
        assertTrue("gaps were $gaps", gaps.all { it == 8L || it == 10L })
    }

    @Test
    fun eveningPeakIsEveryFiveMinutes() {
        val gaps = gapsInMinutes(arrivalsBetween("IDN", MetroLine.PURPLE, tuesday, LocalTime.of(17, 10), LocalTime.of(20, 0)))
        assertTrue("gaps were $gaps", gaps.all { it == 5L })
    }

    @Test
    fun nightIsTenToFifteenMinutes() {
        val gaps = gapsInMinutes(arrivalsBetween("WHTM", MetroLine.PURPLE, tuesday, LocalTime.of(21, 0), LocalTime.of(22, 40)))
        assertTrue("gaps were $gaps", gaps.all { it == 10L || it == 15L })
    }

    @Test
    fun greenLineUsesTheSameTimetable() {
        val first = calculator.arrivalsFor(tuesday, stop("BIET", MetroLine.GREEN), Direction.TOWARDS_END).first().time
        assertEquals(at(tuesday, 5, 0), first)
    }

    // ---- phases, alert, "arriving now" -------------------------------------------------------

    @Test
    fun beforeTheFirstTrain() {
        val snapshot = calculator.snapshot(stop("WHTM", MetroLine.PURPLE), Direction.TOWARDS_END, at(tuesday, 4, 0))
        assertEquals(ServicePhase.BEFORE_FIRST_TRAIN, snapshot.phase)
        assertEquals(at(tuesday, 5, 0), snapshot.arrivals.first().time)
        assertFalse(snapshot.showLastTrainAlert)
    }

    @Test
    fun afterTheLastTrainTheNextOneIsTomorrowMorning() {
        val snapshot = calculator.snapshot(stop("WHTM", MetroLine.PURPLE), Direction.TOWARDS_END, at(tuesday, 23, 30))
        assertEquals(ServicePhase.AFTER_LAST_TRAIN, snapshot.phase)
        assertEquals(at(tuesday.plusDays(1), 5, 0), snapshot.arrivals.first().time)
    }

    @Test
    fun afterMidnightTheServiceIsEndedUntilThreeAmThenWaitingForTheFirstTrain() {
        val whitefield = stop("WHTM", MetroLine.PURPLE)
        val wednesday = tuesday.plusDays(1)
        val night = calculator.snapshot(whitefield, Direction.TOWARDS_END, at(wednesday, 0, 30))
        assertEquals(ServicePhase.AFTER_LAST_TRAIN, night.phase)
        assertEquals(at(wednesday, 5, 0), night.arrivals.first().time) // the same morning, not "tomorrow"

        val dawn = calculator.snapshot(whitefield, Direction.TOWARDS_END, at(wednesday, 3, 30))
        assertEquals(ServicePhase.BEFORE_FIRST_TRAIN, dawn.phase)
        assertEquals(at(wednesday, 5, 0), dawn.arrivals.first().time)
    }

    @Test
    fun lastTrainAlertStartsAtTenThirtyPm() {
        val whitefield = stop("WHTM", MetroLine.PURPLE)
        assertFalse(calculator.snapshot(whitefield, Direction.TOWARDS_END, at(tuesday, 22, 29)).showLastTrainAlert)
        assertTrue(calculator.snapshot(whitefield, Direction.TOWARDS_END, at(tuesday, 22, 30)).showLastTrainAlert)
        assertTrue(calculator.snapshot(whitefield, Direction.TOWARDS_END, at(tuesday, 22, 50)).showLastTrainAlert)
    }

    @Test
    fun nextAndFollowingTrainsAreInOrderAndNotInThePast() {
        val now = at(tuesday, 9, 7, 30)
        val snapshot = calculator.snapshot(stop("DKIA", MetroLine.PURPLE), Direction.TOWARDS_END, now)
        assertEquals(ScheduleCalculator.UPCOMING_COUNT, snapshot.arrivals.size)
        assertTrue(snapshot.arrivals.all { !it.time.isBefore(now) })
        assertEquals(snapshot.arrivals.sortedBy { it.time }, snapshot.arrivals)
    }

    @Test
    fun aTrainThatJustArrivedIsReportedForTwentySeconds() {
        val hoodi = stop("DKIA", MetroLine.PURPLE)
        val arrival = calculator.snapshot(hoodi, Direction.TOWARDS_END, at(tuesday, 9, 0)).arrivals.first().time
        assertEquals(arrival, calculator.snapshot(hoodi, Direction.TOWARDS_END, arrival.plusSeconds(10)).recentlyArrived?.time)
        assertNull(calculator.snapshot(hoodi, Direction.TOWARDS_END, arrival.plusSeconds(30)).recentlyArrived)
    }

    // ---- terminals and the planner -----------------------------------------------------------

    @Test
    fun terminalsOnlyHaveOneDirection() {
        assertEquals(listOf(Direction.TOWARDS_END), network.availableDirections(stop("WHTM", MetroLine.PURPLE)))
        assertEquals(listOf(Direction.TOWARDS_START), network.availableDirections(stop("CLGA", MetroLine.PURPLE)))
        assertEquals(listOf(Direction.TOWARDS_END), network.availableDirections(stop("BIET", MetroLine.GREEN)))
        assertEquals(listOf(Direction.TOWARDS_START), network.availableDirections(stop("APTS", MetroLine.GREEN)))
        assertEquals(2, network.availableDirections(stop("KGWA", MetroLine.GREEN)).size)
    }

    @Test
    fun plannerRejectsImpossibleDirectionsAndLines() {
        val planner = TripPlanner(calculator, network)
        val now = at(tuesday, 9, 0)
        val challaghatta = network.station("CLGA")!!
        assertNull(planner.plan(challaghatta, MetroLine.PURPLE, Direction.TOWARDS_END, now, 100.0))
        assertNotNull(planner.plan(challaghatta, MetroLine.PURPLE, Direction.TOWARDS_START, now, 100.0))
        assertNull(planner.plan(network.station("DKIA")!!, MetroLine.GREEN, Direction.TOWARDS_END, now, 100.0))
    }

    @Test
    fun countdownIsOnlyOfferedWhenATrainIsNear() {
        val planner = TripPlanner(calculator, network)
        val whitefield = network.station("WHTM")!!
        fun can(hour: Int, minute: Int) =
            planner.plan(whitefield, MetroLine.PURPLE, Direction.TOWARDS_END, at(tuesday, hour, minute), 0.0)!!.canStartCountdown
        assertTrue(can(9, 0))     // service running
        assertTrue(can(4, 0))     // first train in 60 minutes
        assertFalse(can(2, 0))    // first train in 3 hours
        assertFalse(can(23, 50))  // service over for the night
    }

    @Test
    fun countdownIsNeverOfferedAfterTheLastTrainEvenIfAFirstTrainIsClose() {
        val planner = TripPlanner(calculator, network)
        val whitefield = network.station("WHTM")!!
        // 00:30 is after the last train: closed, even though a 05:00 train exists later that morning.
        val plan = planner.plan(whitefield, MetroLine.PURPLE, Direction.TOWARDS_END, at(tuesday.plusDays(1), 0, 30), 0.0)!!
        assertEquals(ServicePhase.AFTER_LAST_TRAIN, plan.schedule.phase)
        assertFalse(plan.canStartCountdown)
    }
}
