package com.local.nammametropulse

import com.local.nammametropulse.data.MetroDataParser
import com.local.nammametropulse.data.MetroGraphRepository
import com.local.nammametropulse.domain.BENGALURU_ZONE
import com.local.nammametropulse.domain.DayKind
import com.local.nammametropulse.domain.Direction
import com.local.nammametropulse.domain.LineStop
import com.local.nammametropulse.domain.MetroLine
import com.local.nammametropulse.domain.RouteEtaEngine
import com.local.nammametropulse.domain.ScheduleCalculator
import com.local.nammametropulse.domain.ServiceCalendar
import com.local.nammametropulse.domain.TimetableViewer
import com.local.nammametropulse.domain.TripPlanner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZonedDateTime

/** The bundled train-by-train timetable, checked against BMRCL's published tables (June 2026). */
class TrainScheduleTest {

    private val network = MetroGraphRepository().network
    private val text = File("src/main/assets/metro_data.json").readText()
    private val timetable = MetroDataParser.parse(text).data!!.timetable!!
    private val calculator = ScheduleCalculator(network, { ServiceCalendar.isSundayOrHoliday(it) }, timetable = { timetable })

    private val monday = LocalDate.of(2026, 12, 7)
    private val tuesday = LocalDate.of(2026, 12, 8)
    private val saturday = LocalDate.of(2026, 12, 12)
    private val sunday = LocalDate.of(2026, 12, 13)

    private fun stop(code: String, line: MetroLine = MetroLine.PURPLE): LineStop = network.station(code)!!.stopOn(line)!!

    private fun at(date: LocalDate, hour: Int, minute: Int) = ZonedDateTime.of(date, LocalTime.of(hour, minute), BENGALURU_ZONE)

    private fun ends(date: LocalDate, code: String, line: MetroLine, direction: Direction): Pair<String, String> {
        val arrivals = calculator.arrivalsFor(date, stop(code, line), direction)
        return arrivals.first().time.toLocalTime().toString() to arrivals.last().time.toLocalTime().toString()
    }

    @Test
    fun theStopsMatchTheAppsStations() {
        for (line in MetroLine.entries) for (direction in Direction.entries) {
            val codes = network.stationsOn(line).map { it.code }
            val expected = if (direction == Direction.TOWARDS_END) codes else codes.reversed()
            assertEquals(expected, timetable.trains!!.directions.getValue(line to direction).timings.keys.toList())
        }
    }

    @Test
    fun firstAndLastTrainsAreTheOnesBmrclPublishes() {
        assertEquals("05:00" to "22:45", ends(tuesday, "WHTM", MetroLine.PURPLE, Direction.TOWARDS_END))
        assertEquals("05:00" to "23:05", ends(tuesday, "CLGA", MetroLine.PURPLE, Direction.TOWARDS_START))
        assertEquals("05:00" to "22:57", ends(tuesday, "BIET", MetroLine.GREEN, Direction.TOWARDS_END))
        assertEquals("05:00" to "23:05", ends(tuesday, "APTS", MetroLine.GREEN, Direction.TOWARDS_START))
        assertEquals("04:15", ends(monday, "WHTM", MetroLine.PURPLE, Direction.TOWARDS_END).first)
        assertEquals("05:00" to "23:00", ends(saturday, "BIET", MetroLine.GREEN, Direction.TOWARDS_END))
        assertEquals("07:00" to "22:45", ends(sunday, "WHTM", MetroLine.PURPLE, Direction.TOWARDS_END))
    }

    @Test
    fun everyStationHasTrainsInOrderEveryDay() {
        for (kind in DayKind.entries) for (line in MetroLine.entries) for (station in network.stationsOn(line)) {
            val here = station.stopOn(line)!!
            for (direction in network.availableDirections(here)) {
                val calls = timetable.trains!!.calls(station.code, line, direction, kind)
                assertTrue("${station.name} $direction $kind has ${calls.size}", calls.size > 90)
                assertEquals(calls.sortedBy { it.secondOfDay }, calls)
                val longestGap = calls.zipWithNext { a, b -> b.secondOfDay - a.secondOfDay }.max()
                assertTrue("${station.name} $direction $kind gap ${longestGap}s", longestGap <= 25 * 60)
            }
        }
    }

    /** BMRCL's Tuesday to Friday table: every 10 minutes from Whitefield, and every 5 from Garudacharpalya in the peak. */
    @Test
    fun peakTrainsFillTheGapsBetweenTheWholeLineTrains() {
        fun gaps(code: String) = calculator.arrivalsFor(tuesday, stop(code), Direction.TOWARDS_END).map { it.time }
            .filter { it.isAfter(at(tuesday, 8, 0)) && it.isBefore(at(tuesday, 10, 0)) }
            .zipWithNext { a, b -> java.time.Duration.between(a, b).seconds }
        assertTrue("${gaps("WHTM")}", gaps("WHTM").all { it in 590L..610L })
        // The one published extra train at 09:01 from Baiyappanahalli is further down the line.
        assertTrue("${gaps("GDCP")}", gaps("GDCP").all { it in 290L..310L })
    }

    @Test
    fun aTrainIsNotOfferedWhereItEnds() {
        // Peak trains from Garudacharpalya end at Mysuru Road, so nobody can board them there.
        val atMysuruRoad = calculator.arrivalsFor(tuesday, stop("MYRD"), Direction.TOWARDS_END)
        assertTrue(atMysuruRoad.all { it.endsAt == null })
        val atIndiranagar = calculator.arrivalsFor(tuesday, stop("IDN"), Direction.TOWARDS_END)
        assertTrue(atIndiranagar.any { it.endsAt == "Mysuru Road" })
        assertTrue(atIndiranagar.any { it.endsAt == null })
    }

    @Test
    fun aKnownDestinationLeavesOutTrainsThatEndSooner() {
        val planner = TripPlanner(calculator, network)
        fun arrivals(mustReach: LineStop?) = planner.plan(
            network.station("IDN")!!, MetroLine.PURPLE, Direction.TOWARDS_END, at(tuesday, 8, 30), 0.0, mustReach = mustReach,
        )!!.schedule.arrivals
        assertTrue(arrivals(null).any { it.endsAt != null })
        assertTrue(arrivals(stop("KGIT")).all { it.endsAt == null })
        // A destination before the short train's last stop keeps it.
        assertTrue(arrivals(stop("KGWA")).any { it.endsAt != null })
    }

    @Test
    fun theInterchangeWaitsForATrainThatReachesTheDestination() {
        val engine = RouteEtaEngine(network, calculator)
        val route = engine.plan(network.station("YPM")!!, network.station("KGIT")!!)!!
        for (minute in 0 until 60 step 5) {
            val transfer = engine.timeline(route, at(tuesday, 8, minute)).stops.firstNotNullOf { it.transfer }
            assertFalse(transfer.isWaitEstimated)
            val arrival = transfer.nextTrainDeparture.minusSeconds(network.dwellSeconds(network.station("KGWA")!!).toLong())
            val train = calculator.arrivalsFor(tuesday, stop("KGWA"), Direction.TOWARDS_END, stop("KGIT")).firstOrNull { it.time == arrival }
            assertNotNull("no through train at $arrival", train)
        }
    }

    @Test
    fun theViewerShowsTheSameTrains() {
        val rows = TimetableViewer.rows(network, timetable, stop("IDN"), Direction.TOWARDS_END, DayKind.WEEKDAY)
        val arrivals = calculator.arrivalsFor(tuesday, stop("IDN"), Direction.TOWARDS_END)
        assertEquals(arrivals.map { it.endsAt }, rows.map { it.endsAt })
        assertEquals("05:32", rows.first().clock)
    }

    @Test
    fun aBrokenTrainListDropsTheTimetable() {
        fun parse(from: String, to: String): MetroDataParserResult {
            assertTrue(from in text)
            val result = MetroDataParser.parse(text.replaceFirst(from, to))
            return MetroDataParserResult(result.data!!.timetable == null, result.problems)
        }
        for ((from, to) in listOf("\"05:00\"" to "\"soon\"", "\"to\":\"CLGA\"" to "\"to\":\"NOPE\"", "[\"UWVL\",100," to "[\"UWVL\",9000,")) {
            val result = parse(from, to)
            assertTrue("$to was accepted", result.isDropped)
            assertTrue(result.problems.single().startsWith("timetable ignored"))
        }
        assertNull(timetable.trains!!.validate())
    }

    private data class MetroDataParserResult(val isDropped: Boolean, val problems: List<String>)
}
