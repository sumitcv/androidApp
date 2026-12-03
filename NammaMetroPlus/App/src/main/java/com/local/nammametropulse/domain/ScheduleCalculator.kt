package com.local.nammametropulse.domain

import java.time.DayOfWeek
import java.time.Duration
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlin.math.roundToLong

val BENGALURU_ZONE: ZoneId = ZoneId.of("Asia/Kolkata")

enum class ServicePhase { BEFORE_FIRST_TRAIN, RUNNING, AFTER_LAST_TRAIN }

/** One train reaching the station. [isLastOfDay] marks the final train of that service day. */
data class TrainArrival(val time: ZonedDateTime, val isLastOfDay: Boolean)

data class ScheduleSnapshot(
    val phase: ServicePhase,
    val dayType: DayType,
    /** Trains still to come (arrival time at or after "now"), earliest first. */
    val arrivals: List<TrainArrival>,
    /** A train that reached the station in the last few seconds, for an "arriving now" message. */
    val recentlyArrived: TrainArrival?,
    val firstTrainOfDay: ZonedDateTime?,
    val lastTrainOfDay: ZonedDateTime?,
    /** True from 10:30 PM until the last train of the night has gone. */
    val showLastTrainAlert: Boolean,
)

/**
 * Minutes after midnight at which trains leave the origin terminal on one service day, from the timetable that ships
 * with the app. The last train always leaves at exactly 23:00 there.
 */
internal fun terminalDepartureMinutes(isSundayOrHoliday: Boolean, isCore: Boolean): List<Int> =
    TimetableGenerator.departures(
        TimetableDefaults.fallback.forDay(if (isSundayOrHoliday) DayKind.SUNDAY else DayKind.WEEKDAY),
        isCore,
    )

/**
 * Offline BMRCL-style timetable: turns "first train 05:00 from the terminal, then every N minutes"
 * plus a station's travel offset into the arrival times at that station.
 */
class ScheduleCalculator(
    private val network: MetroNetwork,
    private val isSundayOrHoliday: (LocalDate) -> Boolean,
    private val zone: ZoneId = BENGALURU_ZONE,
    /** The timetable in force: the bundled one, or the one from the last successful server sync. */
    private val timetable: () -> TimetableData = { TimetableDefaults.fallback },
) {
    companion object {
        const val UPCOMING_COUNT = 6
        const val RECENT_ARRIVAL_SECONDS = 20L
        val LAST_TRAIN_ALERT_FROM: LocalTime = LocalTime.of(22, 30)

        /** Between the last train of the night and this time of the morning, the service counts as "ended", not "not started". */
        val NIGHT_CLOSED_UNTIL: LocalTime = LocalTime.of(3, 0)
    }

    /** Arrival times at [stop] for trains running in [direction] on [serviceDate] (may run past midnight). */
    fun arrivalsFor(serviceDate: LocalDate, stop: LineStop, direction: Direction): List<TrainArrival> {
        val offsetSeconds = (network.offsetMinutes(stop, direction) * 60).roundToLong()
        val midnight = serviceDate.atStartOfDay(zone)
        val kind = when {
            isSundayOrHoliday(serviceDate) -> DayKind.SUNDAY
            serviceDate.dayOfWeek == DayOfWeek.SATURDAY -> DayKind.SATURDAY
            else -> DayKind.WEEKDAY
        }
        val times = TimetableGenerator.departures(timetable().forDay(kind), network.isCoreStretch(stop))
            .map { midnight.plusMinutes(it.toLong()).plusSeconds(offsetSeconds) }
        return times.mapIndexed { index, time -> TrainArrival(time, isLastOfDay = index == times.lastIndex) }
    }

    fun snapshot(stop: LineStop, direction: Direction, now: ZonedDateTime): ScheduleSnapshot {
        val local = now.withZoneSameInstant(zone)
        val today = local.toLocalDate()
        val yesterday = today.minusDays(1)
        val yesterdayArrivals = arrivalsFor(yesterday, stop, direction)
        val todayArrivals = arrivalsFor(today, stop, direction)

        // Late trains of yesterday's timetable can still be running just after midnight.
        val runningService = listOf(yesterday to yesterdayArrivals, today to todayArrivals).firstOrNull { (_, arrivals) ->
            !local.isBefore(arrivals.first().time) && !local.isAfter(arrivals.last().time)
        }

        val serviceDate: LocalDate
        val serviceArrivals: List<TrainArrival>
        val phase: ServicePhase
        when {
            runningService != null -> {
                serviceDate = runningService.first
                serviceArrivals = runningService.second
                phase = ServicePhase.RUNNING
            }
            local.isBefore(todayArrivals.first().time) -> {
                serviceDate = today
                serviceArrivals = todayArrivals
                // Shortly after midnight the last train of the night has just gone; later it is the pre-dawn wait.
                phase = if (local.toLocalTime().isBefore(NIGHT_CLOSED_UNTIL)) ServicePhase.AFTER_LAST_TRAIN else ServicePhase.BEFORE_FIRST_TRAIN
            }
            else -> {
                serviceDate = today.plusDays(1)
                serviceArrivals = arrivalsFor(serviceDate, stop, direction)
                phase = ServicePhase.AFTER_LAST_TRAIN
            }
        }

        val upcoming = serviceArrivals.filter { !it.time.isBefore(local) }.take(UPCOMING_COUNT)
        val recent = if (phase == ServicePhase.RUNNING) {
            serviceArrivals.lastOrNull { it.time.isBefore(local) && Duration.between(it.time, local).seconds <= RECENT_ARRIVAL_SECONDS }
        } else {
            null
        }
        val isAfterAlertTime = !local.toLocalTime().isBefore(LAST_TRAIN_ALERT_FROM) || serviceDate.isBefore(today)

        return ScheduleSnapshot(
            phase = phase,
            dayType = ServiceCalendar.dayTypeOf(isSundayOrHoliday(serviceDate)),
            arrivals = upcoming,
            recentlyArrived = recent,
            firstTrainOfDay = serviceArrivals.first().time,
            lastTrainOfDay = serviceArrivals.last().time,
            showLastTrainAlert = phase == ServicePhase.RUNNING && isAfterAlertTime,
        )
    }
}
