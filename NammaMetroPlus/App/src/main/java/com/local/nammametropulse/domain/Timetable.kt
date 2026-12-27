package com.local.nammametropulse.domain

/** The four timetables BMRCL runs. Public holidays use [SUNDAY]. */
enum class DayKind(val label: String) {
    MONDAY("Monday"),
    WEEKDAY("Tuesday to Friday"),
    SATURDAY("Saturday"),
    SUNDAY("Sunday / holiday"),
}

/**
 * Trains leave a terminal every `pattern[i]` minutes, cycling through the list (so "8 to 10 minutes" is written as
 * [8, 10]). [corePattern] is used on the busy core stretch of the line instead.
 */
data class HeadwayWindow(
    val fromMinute: Int,
    val toMinute: Int,
    val pattern: List<Int>,
    val corePattern: List<Int> = pattern,
)

/** One day's timetable: the windows, and the minute (after midnight) the last train leaves the terminal. */
data class DayTimetable(val windows: List<HeadwayWindow>, val lastDepartureMinute: Int)

/**
 * The timetable for all day kinds, from the bundled JSON or from a server sync. [trains] lists every train and is used
 * when present; the headway windows in [days] are the estimate for a document without it.
 */
data class TimetableData(val days: Map<DayKind, DayTimetable>, val trains: TrainSchedule? = null) {
    fun forDay(kind: DayKind): DayTimetable = days[kind] ?: days.getValue(DayKind.WEEKDAY)
}

object TimetableGenerator {

    /**
     * Minutes after midnight at which trains leave the origin terminal on one service day. The last train always
     * leaves at exactly [DayTimetable.lastDepartureMinute].
     */
    fun departures(day: DayTimetable, isCore: Boolean): List<Int> {
        val windows = day.windows
        val departures = mutableListOf<Int>()
        var minute = windows.first().fromMinute
        var currentWindow: HeadwayWindow? = null
        var stepIndex = 0
        while (minute <= day.lastDepartureMinute) {
            departures += minute
            val window = windows.firstOrNull { minute >= it.fromMinute && minute < it.toMinute } ?: windows.last()
            if (window !== currentWindow) {
                currentWindow = window
                stepIndex = 0
            }
            val pattern = if (isCore) window.corePattern else window.pattern
            minute += pattern[stepIndex % pattern.size]
            stepIndex++
        }
        val last = departures.last()
        if (last < day.lastDepartureMinute) {
            if (day.lastDepartureMinute - last < 3) departures[departures.lastIndex] = day.lastDepartureMinute
            else departures += day.lastDepartureMinute
        }
        return departures
    }

    /** Returns a problem description, or null when the timetable can be used safely. */
    fun validate(day: DayTimetable): String? {
        if (day.windows.isEmpty()) return "no time windows"
        if (day.lastDepartureMinute !in 0..MAX_MINUTE) return "last train time out of range"
        var previousEnd = -1
        for (window in day.windows) {
            if (window.fromMinute !in 0..MAX_MINUTE || window.toMinute !in 1..MAX_MINUTE) return "window time out of range"
            if (window.fromMinute >= window.toMinute) return "window starts after it ends"
            if (window.fromMinute < previousEnd) return "windows overlap or are out of order"
            if (window.pattern.isEmpty() || window.corePattern.isEmpty()) return "empty headway pattern"
            if ((window.pattern + window.corePattern).any { it !in MIN_HEADWAY..MAX_HEADWAY }) return "headway outside $MIN_HEADWAY..$MAX_HEADWAY minutes"
            previousEnd = window.toMinute
        }
        if (day.lastDepartureMinute < day.windows.first().fromMinute) return "last train before the first"
        return null
    }

    fun validate(data: TimetableData): String? {
        for (kind in DayKind.entries) {
            // Monday may be left out: it then follows the weekday windows.
            val day = data.days[kind] ?: if (kind == DayKind.MONDAY) continue else return "${kind.label} timetable is missing"
            validate(day)?.let { return "${kind.label}: $it" }
        }
        return data.trains?.validate()
    }

    private const val MAX_MINUTE = 1_560 // 02:00 the next morning
    private const val MIN_HEADWAY = 1
    private const val MAX_HEADWAY = 60
}

/** Headway windows for when no train list can be read. They match `assets/metro_data.json`, and a unit test keeps the two equal. */
object TimetableDefaults {

    private fun minute(hour: Int, minute: Int = 0) = hour * 60 + minute

    private val weekday = DayTimetable(
        windows = listOf(
            HeadwayWindow(minute(5), minute(7), listOf(15)),
            HeadwayWindow(minute(7), minute(8), listOf(8)),
            HeadwayWindow(minute(8), minute(11, 30), listOf(5), corePattern = listOf(4, 3)),
            HeadwayWindow(minute(11, 30), minute(16, 30), listOf(8, 10)),
            HeadwayWindow(minute(16, 30), minute(20, 30), listOf(5)),
            HeadwayWindow(minute(20, 30), minute(23), listOf(10, 15)),
        ),
        lastDepartureMinute = minute(23),
    )

    private val sunday = DayTimetable(
        windows = listOf(
            HeadwayWindow(minute(7), minute(11), listOf(10)),
            HeadwayWindow(minute(11), minute(20), listOf(8, 10)),
            HeadwayWindow(minute(20), minute(23), listOf(10, 15)),
        ),
        lastDepartureMinute = minute(23),
    )

    val fallback = TimetableData(mapOf(DayKind.WEEKDAY to weekday, DayKind.SATURDAY to weekday, DayKind.SUNDAY to sunday))
}

/** One row of the timetable viewer. [endsAt] names the last stop of a train that does not run the whole line. */
data class TimetableRow(val minuteOfDay: Int, val isFirst: Boolean, val isLast: Boolean, val endsAt: String? = null) {
    /** Hours and minutes as shown to the commuter; times after midnight are written as 24:xx, 25:xx. */
    val clock: String get() = "%02d:%02d".format(minuteOfDay / 60, minuteOfDay % 60)
}

/** Read-only timetable of one station, line, direction and day kind. */
object TimetableViewer {

    /** Train arrival times at [stop]: terminal departures plus the travel time to the station. */
    fun rows(network: MetroNetwork, data: TimetableData, stop: LineStop, direction: Direction, kind: DayKind): List<TimetableRow> {
        data.trains?.let { trains ->
            val calls = trains.calls(network.stationAt(stop).code, stop.line, direction, kind)
            return calls.mapIndexed { index, call ->
                val endsAt = call.endsAtCode?.let { network.station(it)?.name }
                TimetableRow(call.secondOfDay / 60, index == 0, index == calls.lastIndex, endsAt)
            }
        }
        val offsetMinutes = network.offsetMinutes(stop, direction)
        val offsetSeconds = Math.round(offsetMinutes * 60)
        val departures = TimetableGenerator.departures(data.forDay(kind), network.isCoreStretch(stop))
        val arrivals = departures.map { departure -> (departure * 60L + offsetSeconds) / 60 }
        return arrivals.mapIndexed { index, minute -> TimetableRow(minute.toInt(), index == 0, index == arrivals.lastIndex) }
    }
}
