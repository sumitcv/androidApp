package com.local.nammametropulse

import com.local.nammametropulse.data.MetroGraphRepository
import com.local.nammametropulse.domain.AppSettings
import com.local.nammametropulse.domain.BENGALURU_ZONE
import com.local.nammametropulse.domain.CatchStatus
import com.local.nammametropulse.domain.Direction
import com.local.nammametropulse.domain.MetroLine
import com.local.nammametropulse.domain.ScheduleCalculator
import com.local.nammametropulse.domain.StationOffsets
import com.local.nammametropulse.domain.SwitchPolicy
import com.local.nammametropulse.domain.TripPlanner
import com.local.nammametropulse.util.formatOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Duration
import java.time.LocalDate
import java.time.ZonedDateTime

class StationOffsetTest {

    private val network = MetroGraphRepository().network
    private val calculator = ScheduleCalculator(network, { false })
    private val planner = TripPlanner(calculator, network)
    private val station = network.station("IDN")!!
    private val morning: ZonedDateTime = LocalDate.of(2026, 12, 1).atTime(9, 0, 7).atZone(BENGALURU_ZONE)

    // Forty seconds after a train, so the next one is minutes away and a nudge of up to 30 s changes neither train.
    private val now: ZonedDateTime = planner
        .plan(station, MetroLine.PURPLE, Direction.TOWARDS_END, morning, 0.0)!!
        .schedule.arrivals.first().time.plusSeconds(40)

    private fun plan(offset: Long, policy: SwitchPolicy = SwitchPolicy(0)) =
        planner.plan(station, MetroLine.PURPLE, Direction.TOWARDS_END, now, 0.0, policy, offsetSeconds = offset)!!

    // ---- storage format ----------------------------------------------------------------------

    @Test
    fun theKeyNamesStationLineAndDirection() {
        assertEquals("IDN:PURPLE:TOWARDS_END", StationOffsets.key("IDN", MetroLine.PURPLE, Direction.TOWARDS_END))
        // Majestic has two lines, so the same direction name must give two different keys.
        val purple = StationOffsets.key("KGWA", MetroLine.PURPLE, Direction.TOWARDS_END)
        val green = StationOffsets.key("KGWA", MetroLine.GREEN, Direction.TOWARDS_END)
        assertTrue(purple != green)
    }

    @Test
    fun offsetsSurviveAnEncodeDecodeRoundTrip() {
        val offsets = mapOf(
            StationOffsets.key("WHTM", MetroLine.PURPLE, Direction.TOWARDS_END) to -70,
            StationOffsets.key("KGWA", MetroLine.GREEN, Direction.TOWARDS_START) to 30,
        )
        assertEquals(offsets, StationOffsets.decode(StationOffsets.encode(offsets)))
    }

    @Test
    fun zeroAndBrokenEntriesAreDropped() {
        assertEquals("", StationOffsets.encode(mapOf("A:PURPLE:TOWARDS_END" to 0)))
        val decoded = StationOffsets.decode("IDN:PURPLE:TOWARDS_END=20,garbage,IDN:GREEN=5,X:PURPLE:TOWARDS_END=abc,Y:GREEN:TOWARDS_START=0")
        assertEquals(mapOf("IDN:PURPLE:TOWARDS_END" to 20), decoded)
        assertEquals(emptyMap<String, Int>(), StationOffsets.decode(null))
    }

    @Test
    fun offsetsAreKeptWithinFifteenMinutes() {
        assertEquals(900, StationOffsets.clamp(5_000))
        assertEquals(-900, StationOffsets.clamp(-5_000))
        assertEquals(listOf(-30, -10, 10, 30), StationOffsets.NUDGE_STEPS_SECONDS)
        assertEquals(900, StationOffsets.decode("A:PURPLE:TOWARDS_END=99999")["A:PURPLE:TOWARDS_END"])
    }

    @Test
    fun settingsLookTheOffsetUpPerStationLineAndDirection() {
        val settings = AppSettings(stationOffsets = mapOf(StationOffsets.key("IDN", MetroLine.PURPLE, Direction.TOWARDS_END) to 40))
        assertEquals(40, settings.offsetFor("IDN", MetroLine.PURPLE, Direction.TOWARDS_END))
        assertEquals(0, settings.offsetFor("IDN", MetroLine.PURPLE, Direction.TOWARDS_START))
        assertEquals(0, settings.offsetFor("IDN", MetroLine.GREEN, Direction.TOWARDS_END))
        assertEquals(0, settings.offsetFor("WHTM", MetroLine.PURPLE, Direction.TOWARDS_END))
    }

    // ---- applying the offset -----------------------------------------------------------------

    @Test
    fun aNegativeOffsetBringsEveryTrainSooner() {
        val plain = plan(0).schedule.arrivals
        val sooner = plan(-30).schedule.arrivals
        assertEquals(plain.size, sooner.size)
        plain.zip(sooner).forEach { (a, b) -> assertEquals(-30L, Duration.between(a.time, b.time).seconds) }
    }

    @Test
    fun aPositiveOffsetPushesTrainsLaterAndBringsBackOneThatJustLeft() {
        val plain = plan(0)
        val later = plan(30)
        assertEquals(30L, Duration.between(plain.schedule.arrivals.first().time, later.schedule.arrivals.first().time).seconds)
        // Find a moment where a scheduled train passed 20 s ago: with +30 s it has not arrived yet.
        val firstTrain = plain.schedule.arrivals.first().time
        val justAfter = firstTrain.plusSeconds(20)
        val shifted = planner.plan(station, MetroLine.PURPLE, Direction.TOWARDS_END, justAfter, 0.0, SwitchPolicy(0), offsetSeconds = 30)!!
        assertEquals(firstTrain.plusSeconds(30), shifted.schedule.arrivals.first().time)
        val unshifted = planner.plan(station, MetroLine.PURPLE, Direction.TOWARDS_END, justAfter, 0.0, SwitchPolicy(0))!!
        assertTrue(unshifted.schedule.arrivals.first().time.isAfter(firstTrain))
    }

    @Test
    fun theCountdownSecondsMoveByExactlyTheOffset() {
        val seconds = plan(0).assessment.secondsToTarget!!
        assertEquals(seconds - 30, plan(-30).assessment.secondsToTarget)
        assertEquals(seconds + 10, plan(10).assessment.secondsToTarget)
        assertEquals(30L, plan(30).offsetSeconds)
    }

    @Test
    fun theCatchabilityBadgeIsRecalculatedFromTheShiftedTime() {
        val plain = plan(0)
        val base = plain.assessment.secondsToTarget!!
        assertTrue(base > 100)
        assertEquals(CatchStatus.COMFORTABLE, plain.assessment.status)
        // Pull the same train to 10 s away: only the 30 s gate buffer is needed, so it is now a tight catch.
        val tight = plan(10 - base)
        assertEquals(10L, tight.assessment.secondsToTarget)
        assertEquals(CatchStatus.TIGHT_CATCH, tight.assessment.status)
    }

    @Test
    fun theOffsetIsShownAsMinutesAndSeconds() {
        assertEquals("0s", formatOffset(0))
        assertEquals("+30s", formatOffset(30))
        assertEquals("-10s", formatOffset(-10))
        assertEquals("-1m 10s", formatOffset(-70))
        assertEquals("+2m", formatOffset(120))
    }
}
