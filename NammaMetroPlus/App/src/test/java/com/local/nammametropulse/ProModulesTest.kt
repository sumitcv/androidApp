package com.local.nammametropulse

import com.local.nammametropulse.data.MetroDataParser
import com.local.nammametropulse.data.MetroGraphRepository
import com.local.nammametropulse.data.YellowLineData
import com.local.nammametropulse.domain.BENGALURU_ZONE
import com.local.nammametropulse.domain.CardRules
import com.local.nammametropulse.domain.DayKind
import com.local.nammametropulse.domain.DayTimetable
import com.local.nammametropulse.domain.Direction
import com.local.nammametropulse.domain.FareCalculator
import com.local.nammametropulse.domain.FareDefaults
import com.local.nammametropulse.domain.FareSlab
import com.local.nammametropulse.domain.FareTable
import com.local.nammametropulse.domain.HeadwayWindow
import com.local.nammametropulse.domain.MapLine
import com.local.nammametropulse.domain.MetroLine
import com.local.nammametropulse.domain.MetroMapModel
import com.local.nammametropulse.domain.ParkingAvailability
import com.local.nammametropulse.domain.ParkingDefaults
import com.local.nammametropulse.domain.ParkingInfo
import com.local.nammametropulse.domain.RouteEtaEngine
import com.local.nammametropulse.domain.ScheduleCalculator
import com.local.nammametropulse.domain.TimetableData
import com.local.nammametropulse.domain.TimetableDefaults
import com.local.nammametropulse.domain.TimetableGenerator
import com.local.nammametropulse.domain.TimetableViewer
import com.local.nammametropulse.ui.autofillScript
import com.local.nammametropulse.ui.isPortalHost
import com.local.nammametropulse.util.formatAgo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.time.LocalDate
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

private fun haversine(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Float {
    val dLat = Math.toRadians(lat2 - lat1)
    val dLon = Math.toRadians(lon2 - lon1)
    val a = sin(dLat / 2) * sin(dLat / 2) + cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLon / 2) * sin(dLon / 2)
    return (2 * 6_371_000.0 * asin(sqrt(a))).toFloat()
}

private fun bundledJson(): String = File("src/main/assets/metro_data.json").readText()

class TimetableDataTest {

    private val network = MetroGraphRepository().network

    @Test
    fun theBundledJsonMatchesTheBuiltInTimetableAndFares() {
        val parsed = MetroDataParser.parse(bundledJson())
        assertTrue(parsed.problems.toString(), parsed.problems.isEmpty())
        val data = parsed.data!!
        assertEquals(3, data.dataVersion)
        assertEquals(TimetableDefaults.fallback, data.timetable!!.copy(trains = null))
        assertNotNull(data.timetable!!.trains)
        assertEquals(FareDefaults.fallback.copy(label = data.fares!!.label), data.fares)
        assertEquals(FareDefaults.fallback.slabs, data.fares!!.slabs)
        assertEquals(ParkingDefaults.seed.toSet(), data.parking!!.toSet())
    }

    @Test
    fun theBuiltInTimetableIsValid() {
        assertNull(TimetableGenerator.validate(TimetableDefaults.fallback))
    }

    @Test
    fun theGeneratorGivesTheDocumentedWeekdayPattern() {
        val weekday = TimetableDefaults.fallback.forDay(DayKind.WEEKDAY)
        val departures = TimetableGenerator.departures(weekday, isCore = false)
        assertEquals(5 * 60, departures.first())
        assertEquals(23 * 60, departures.last())
        // 05:00 to 07:00 every 15 minutes, then every 8 minutes from 07:00.
        assertEquals(listOf(300, 315, 330, 345, 360, 375, 390, 405, 420, 428, 436), departures.take(11))
        // The busy stretch runs closer together in the morning peak.
        assertTrue(TimetableGenerator.departures(weekday, true).size > departures.size)
    }

    @Test
    fun theViewerShowsTerminalDeparturesPlusTheTravelTime() {
        val whitefield = network.station("WHTM")!!.stopOn(MetroLine.PURPLE)!!
        val rows = TimetableViewer.rows(network, TimetableDefaults.fallback, whitefield, Direction.TOWARDS_END, DayKind.WEEKDAY)
        assertTrue(rows.first().isFirst && rows.last().isLast)
        assertEquals("05:00", rows.first().clock)
        assertEquals("23:00", rows.last().clock)

        val majestic = network.station("KGWA")!!.stopOn(MetroLine.PURPLE)!!
        val atMajestic = TimetableViewer.rows(network, TimetableDefaults.fallback, majestic, Direction.TOWARDS_END, DayKind.WEEKDAY)
        assertEquals("05:49", atMajestic.first().clock) // 49 minutes from Whitefield
        val sunday = TimetableViewer.rows(network, TimetableDefaults.fallback, whitefield, Direction.TOWARDS_END, DayKind.SUNDAY)
        assertEquals("07:00", sunday.first().clock)
    }

    @Test
    fun aLateTrainAtAFarStationIsShownPastMidnight() {
        val challaghatta = network.stationsOn(MetroLine.PURPLE).last().stopOn(MetroLine.PURPLE)!!
        val rows = TimetableViewer.rows(network, TimetableDefaults.fallback, challaghatta, Direction.TOWARDS_END, DayKind.WEEKDAY)
        assertTrue(rows.last().minuteOfDay > 24 * 60)
        assertTrue(rows.last().clock.startsWith("24:"))
    }

    @Test
    fun theScheduleEngineUsesTheTimetableItIsGiven() {
        val custom = TimetableData(
            mapOf(
                DayKind.WEEKDAY to DayTimetable(listOf(HeadwayWindow(6 * 60, 22 * 60, listOf(20))), 22 * 60),
                DayKind.SATURDAY to DayTimetable(listOf(HeadwayWindow(7 * 60, 21 * 60, listOf(30))), 21 * 60),
                DayKind.SUNDAY to TimetableDefaults.fallback.forDay(DayKind.SUNDAY),
            ),
        )
        val calculator = ScheduleCalculator(network, { false }, timetable = { custom })
        val stop = network.station("WHTM")!!.stopOn(MetroLine.PURPLE)!!
        val tuesday = LocalDate.of(2026, 12, 1)
        val saturday = LocalDate.of(2026, 12, 5)
        assertEquals(6, calculator.arrivalsFor(tuesday, stop, Direction.TOWARDS_END).first().time.hour)
        assertEquals(7, calculator.arrivalsFor(saturday, stop, Direction.TOWARDS_END).first().time.hour)
        assertEquals(30L, java.time.Duration.between(
            calculator.arrivalsFor(saturday, stop, Direction.TOWARDS_END)[0].time,
            calculator.arrivalsFor(saturday, stop, Direction.TOWARDS_END)[1].time,
        ).toMinutes())
        // And the default engine keeps Saturday on the weekday pattern.
        val standard = ScheduleCalculator(network, { false })
        assertEquals(5, standard.arrivalsFor(saturday, stop, Direction.TOWARDS_END).first().time.hour)
        assertEquals(BENGALURU_ZONE, standard.arrivalsFor(saturday, stop, Direction.TOWARDS_END).first().time.zone)
    }

    // ---- validation ----

    @Test
    fun brokenTimetablesAreRejected() {
        fun problem(day: DayTimetable) = TimetableGenerator.validate(day)
        assertNotNull(problem(DayTimetable(emptyList(), 1380)))
        assertNotNull(problem(DayTimetable(listOf(HeadwayWindow(420, 300, listOf(10))), 1380)))          // ends before it starts
        assertNotNull(problem(DayTimetable(listOf(HeadwayWindow(300, 420, listOf(0))), 1380)))           // zero headway
        assertNotNull(problem(DayTimetable(listOf(HeadwayWindow(300, 420, listOf(90))), 1380)))          // absurd headway
        assertNotNull(problem(DayTimetable(listOf(HeadwayWindow(300, 600, listOf(5)), HeadwayWindow(500, 700, listOf(5))), 1380))) // overlap
        assertNotNull(problem(DayTimetable(listOf(HeadwayWindow(300, 420, listOf(5))), 200)))            // last before first
        assertNull(problem(DayTimetable(listOf(HeadwayWindow(300, 420, listOf(5, 7))), 1380)))
    }
}

class MetroDataParserTest {

    private fun withTimetable(weekdayWindows: String, last: Int = 1380) = """
        {"schemaVersion":1,"dataVersion":3,"timetable":{
          "weekday":{"lastDepartureMinute":$last,"windows":[$weekdayWindows]},
          "sunday":{"lastDepartureMinute":1380,"windows":[{"from":"07:00","to":"23:00","headway":[10]}]}}}
    """.trimIndent()

    @Test
    fun aValidPartialDocumentIsAccepted() {
        val result = MetroDataParser.parse(withTimetable("""{"from":"05:00","to":"23:00","headway":[6]}"""))
        val data = result.data!!
        assertEquals(3, data.dataVersion)
        assertNull(data.fares)
        assertNull(data.parking)
        // Saturday was not given, so it follows the weekday pattern.
        assertEquals(data.timetable!!.forDay(DayKind.WEEKDAY), data.timetable!!.days[DayKind.SATURDAY])
    }

    @Test
    fun notJsonOrWrongSchemaIsRejected() {
        assertNull(MetroDataParser.parse("<html>502</html>").data)
        assertNull(MetroDataParser.parse("""{"schemaVersion":7,"dataVersion":2,"timetable":{}}""").data)
        assertNull(MetroDataParser.parse("""{"schemaVersion":1,"dataVersion":0,"timetable":{}}""").data)
        assertNull(MetroDataParser.parse("""{"schemaVersion":1,"dataVersion":2}""").data)
    }

    @Test
    fun aBadSectionIsDroppedButTheGoodOnesSurvive() {
        val text = """
            {"schemaVersion":1,"dataVersion":4,
             "timetable":{"weekday":{"lastDepartureMinute":1380,"windows":[{"from":"9:99","to":"23:00","headway":[5]}]},
                          "sunday":{"lastDepartureMinute":1380,"windows":[{"from":"07:00","to":"23:00","headway":[10]}]}},
             "fares":{"maxFare":50,"smartCardDiscountPercent":5,"slabs":[{"upToKm":2,"fare":10},{"upToKm":5,"fare":20}]}}
        """.trimIndent()
        val result = MetroDataParser.parse(text)
        val data = result.data!!
        assertNull(data.timetable)
        assertNotNull(data.fares)
        assertTrue(result.problems.single().startsWith("timetable ignored"))
    }

    @Test
    fun faresThatFallAsDistanceGrowsAreRejected() {
        val text = """{"schemaVersion":1,"dataVersion":2,"fares":{"maxFare":50,"slabs":[{"upToKm":2,"fare":30},{"upToKm":5,"fare":20}]}}"""
        assertNull(MetroDataParser.parse(text).data)
    }

    @Test
    fun parkingEntriesKeepUnknownAsNull() {
        val text = """{"schemaVersion":1,"dataVersion":2,"parking":{"stations":[
            {"code":"IDN","twoWheeler":true,"fourWheeler":false,"note":"x"},
            {"code":"HSLI","twoWheeler":null,"fourWheeler":false}]}}"""
        val parking = MetroDataParser.parse(text).data!!.parking!!
        assertEquals(true, parking[0].twoWheeler)
        assertNull(parking[1].twoWheeler)
        assertEquals("", parking[1].note)
    }

    @Test
    fun timesAfterMidnightAreAllowed() {
        assertEquals(24 * 60 + 30, MetroDataParser.parseClock("24:30", "t"))
    }
}

class FareTest {

    private val network = MetroGraphRepository().network
    private val engine = RouteEtaEngine(network, ScheduleCalculator(network, { false }))
    private val table = FareDefaults.fallback

    @Test
    fun theBuiltInFareTableIsValidAndGrowsWithDistance() {
        assertNull(table.validate())
        assertEquals(11, FareCalculator.fullFare(table, 1.0))
        assertEquals(11, FareCalculator.fullFare(table, 2.0))
        assertEquals(21, FareCalculator.fullFare(table, 2.1))
        assertEquals(53, FareCalculator.fullFare(table, 9.9))
        assertEquals(95, FareCalculator.fullFare(table, 30.0))
        assertEquals(95, FareCalculator.fullFare(table, 55.0))
    }

    @Test
    fun theSmartCardDiscountIsTakenOffAndRoundedToTheRupee() {
        assertEquals(10, FareCalculator.fare(table, 1.0, useSmartCardDiscount = true))   // 11 x 0.95 = 10.45
        assertEquals(11, FareCalculator.fare(table, 1.0, useSmartCardDiscount = false))
        assertEquals(90, FareCalculator.fare(table, 40.0, useSmartCardDiscount = true))  // 95 x 0.95 = 90.25
        val noDiscount = FareTable(listOf(FareSlab(5.0, 20)), 40, 0, "x")
        assertEquals(20, FareCalculator.fare(noDiscount, 3.0, true))
    }

    @Test
    fun aRouteLengthIsTheSumOfTheStationToStationDistances() {
        val short = engine.plan(network.station("IDN")!!, network.station("HLRU")!!)!!
        val km = FareCalculator.routeKilometres(short, ::haversine)
        assertTrue("IDN to Halasuru is about 1.3 km, was $km", km in 0.8..2.0)

        val full = engine.plan(network.station("WHTM")!!, network.stationsOn(MetroLine.PURPLE).last())!!
        assertTrue(FareCalculator.routeKilometres(full, ::haversine) > 30.0)

        val crossLine = engine.plan(network.station("WHTM")!!, network.station("BSNK")!!)!!
        val viaMajestic = FareCalculator.routeKilometres(crossLine, ::haversine)
        assertTrue(viaMajestic > FareCalculator.routeKilometres(engine.plan(network.station("WHTM")!!, network.station("KGWA")!!)!!, ::haversine))
    }
}

class WalletRulesTest {

    @Test
    fun cardNumbersNeedTenToTwelveDigits() {
        assertNull(CardRules.validateNumber("1234567890"))
        assertNull(CardRules.validateNumber("1234 5678 9012"))
        assertNotNull(CardRules.validateNumber("123456789"))
        assertNotNull(CardRules.validateNumber("1234567890123"))
        assertNotNull(CardRules.validateNumber("abcdefghij"))
        assertEquals("123456789012", CardRules.digitsOnly("1234-5678 9012"))
    }

    @Test
    fun nicknamesAreRequiredAndShort() {
        assertNotNull(CardRules.validateNickname("  "))
        assertNull(CardRules.validateNickname("Office card"))
        assertNotNull(CardRules.validateNickname("x".repeat(CardRules.MAX_NICKNAME + 1)))
        assertEquals(4, CardRules.MAX_CARDS)
    }

    @Test
    fun rupeesAreParsedExactlyToPaise() {
        assertEquals(12_000L, CardRules.parseRupees("120"))
        assertEquals(12_050L, CardRules.parseRupees("120.5"))
        assertEquals(12_005L, CardRules.parseRupees("120.05"))
        assertEquals(12_050L, CardRules.parseRupees("₹120.50"))
        assertNull(CardRules.parseRupees("-5"))
        assertNull(CardRules.parseRupees("12.345"))
        assertNull(CardRules.parseRupees("abc"))
        assertNull(CardRules.parseRupees("999999"))
        assertEquals(0L, CardRules.parseRupees("0"))
    }

    @Test
    fun moneyIsFormattedWithTwoDecimals() {
        assertEquals("₹120.50", CardRules.formatRupees(12_050))
        assertEquals("₹0.05", CardRules.formatRupees(5))
        assertEquals("-₹1.00", CardRules.formatRupees(-100))
    }

    @Test
    fun theNumberIsGroupedAndMasked() {
        assertEquals("1234 5678 9012", CardRules.grouped("123456789012"))
        assertEquals("•••• 9012", CardRules.masked("123456789012"))
    }
}

class ParkingAndMapTest {

    private val network = MetroGraphRepository().network

    @Test
    fun unknownParkingIsNeverPresentedAsNone() {
        val unknown = ParkingInfo.unknown("XYZ")
        assertEquals(ParkingAvailability.UNKNOWN, unknown.availability)
        assertEquals(ParkingAvailability.UNKNOWN, ParkingInfo("A", null, false, "").availability)
        assertEquals(ParkingAvailability.NO_PARKING, ParkingInfo("A", false, false, "").availability)
        assertEquals(ParkingAvailability.HAS_PARKING, ParkingInfo("A", null, true, "").availability)
    }

    @Test
    fun yourCorrectionWinsOverSyncedAndBundledFacts() {
        val mine = ParkingInfo("IDN", true, true, "mine")
        val synced = ParkingInfo("IDN", false, false, "synced")
        assertEquals(mine to true, ParkingDefaults.forStation("IDN", mapOf("IDN" to mine), mapOf("IDN" to synced)))
        assertEquals(synced to false, ParkingDefaults.forStation("IDN", emptyMap(), mapOf("IDN" to synced)))
        val seed = ParkingDefaults.forStation("IDN", emptyMap(), emptyMap())
        assertEquals(false, seed.first.fourWheeler)
        assertEquals(ParkingAvailability.UNKNOWN, ParkingDefaults.forStation("WHTM", emptyMap(), emptyMap()).first.availability)
    }

    @Test
    fun theSeedOnlyNamesStationsThatExist() {
        ParkingDefaults.seed.forEach { assertNotNull(it.stationCode, network.station(it.stationCode)) }
    }

    @Test
    fun updatedAgoReadsNaturally() {
        val now = 10_000_000_000L
        assertEquals("Updated just now", formatAgo(now - 20_000, now))
        assertEquals("Updated 1 min ago", formatAgo(now - 60_000, now))
        assertEquals("Updated 5 mins ago", formatAgo(now - 5 * 60_000, now))
        assertEquals("Updated 3 h ago", formatAgo(now - 3 * 3_600_000, now))
        assertEquals("Updated 2 d ago", formatAgo(now - 2 * 86_400_000, now))
        assertEquals("Updated just now", formatAgo(now + 5_000, now))
    }

    @Test
    fun theMapHasAllThreeLinesAndOneInterchangeAtRvRoad() {
        val model = MetroMapModel.build(network, YellowLineData.stops)
        assertEquals(3, model.lines.size)
        assertEquals(37, model.lines.first { it.line == MapLine.PURPLE }.stations.size)
        assertEquals(32, model.lines.first { it.line == MapLine.GREEN }.stations.size)
        assertEquals(16, model.lines.first { it.line == MapLine.YELLOW }.stations.size)
        assertEquals(68 + 15, model.stations.size) // RV Road is shared with the Green Line

        val rvRoad = model.stations.single { it.name == "RV Road" }
        assertEquals(setOf(MapLine.GREEN, MapLine.YELLOW), rvRoad.lines)
        assertTrue(rvRoad.isInterchange)
        assertEquals(setOf(MapLine.PURPLE, MapLine.GREEN), model.stationByCode("KGWA")!!.lines)
        assertNull(model.stations.single { it.name == "Bommanahalli" }.code)
    }

    @Test
    fun theProjectionPutsNorthAtTheTopAndFitsTheBounds() {
        val model = MetroMapModel.build(network, YellowLineData.stops)
        assertTrue(model.width > 0 && model.height > 0)
        val north = model.stations.maxByOrNull { it.latitude }!!
        val south = model.stations.minByOrNull { it.latitude }!!
        assertEquals(0.0, model.point(north).y, 1e-9)
        assertEquals(model.height, model.point(south).y, 1e-9)
        val west = model.stations.minByOrNull { it.longitude }!!
        assertEquals(0.0, model.point(west).x, 1e-9)
        model.stations.forEach {
            val p = model.point(it)
            assertTrue(p.x in -1e-9..model.width + 1e-9 && p.y in -1e-9..model.height + 1e-9)
        }
    }

    @Test
    fun theYellowLineRunsSouthEastFromRvRoad() {
        val stops = YellowLineData.stops
        assertEquals("RV Road", stops.first().name)
        assertTrue(stops.zipWithNext().all { (a, b) -> b.latitude <= a.latitude + 0.0001 || b.longitude > a.longitude })
        assertTrue(stops.last().latitude < stops.first().latitude)
        assertTrue(stops.last().longitude > stops.first().longitude)
    }
}

class PortalHelpersTest {

    @Test
    fun onlyThePortalHostAndItsSubdomainsAreAllowed() {
        assertTrue(isPortalHost("nammametro.agsindia.com", "nammametro.agsindia.com"))
        assertTrue(isPortalHost("pay.nammametro.agsindia.com", "nammametro.agsindia.com"))
        assertTrue(isPortalHost("NAMMAMETRO.AGSINDIA.COM", "nammametro.agsindia.com"))
        assertFalse(isPortalHost("evilnammametro.agsindia.com", "nammametro.agsindia.com"))
        assertFalse(isPortalHost("nammametro.agsindia.com.evil.example", "nammametro.agsindia.com"))
        assertFalse(isPortalHost("example.com", "nammametro.agsindia.com"))
        assertFalse(isPortalHost(null, "nammametro.agsindia.com"))
        assertFalse(isPortalHost("nammametro.agsindia.com", null))
    }

    @Test
    fun theFillScriptCarriesDigitsAndNothingElse() {
        val script = autofillScript("123456789012")
        assertTrue(script.contains("('123456789012')"))
        assertTrue(script.contains("type=password")) // password boxes are skipped
        assertFalse(script.contains("submit()"))
        var refused = false
        try {
            autofillScript("1234'); alert(1); ('")
        } catch (e: IllegalArgumentException) {
            refused = true
        }
        assertTrue("a non-digit value must be refused", refused)
    }
}
