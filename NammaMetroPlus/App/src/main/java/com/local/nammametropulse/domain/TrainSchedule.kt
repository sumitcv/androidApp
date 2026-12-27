package com.local.nammametropulse.domain

/** When a train that left its line's terminal at second 0 reaches and leaves one station. */
data class StopTiming(val arriveSecond: Int, val departSecond: Int)

/** Trains that run from [fromCode] to [toCode]. [departures] are seconds after midnight at [fromCode]. */
data class TrainService(val fromCode: String, val toCode: String, val departures: List<Int>)

/** One line in one direction. [timings] is keyed by station code, in running order. */
data class DirectionSchedule(val timings: Map<String, StopTiming>, val services: Map<DayKind, List<TrainService>>)

/** One train at one station. [endsAtCode] is null when the train runs to the end of the line. */
data class TrainCall(val secondOfDay: Int, val endsAtCode: String?)

/**
 * The timetable train by train. Unlike the headway windows of [DayTimetable] it knows that the two directions run to
 * different times, and that peak-hour trains start and end part-way along the line.
 */
data class TrainSchedule(val directions: Map<Pair<MetroLine, Direction>, DirectionSchedule>) {

    /**
     * Trains to board at [stationCode], earliest first. A train that ends at the station is left out, except at the
     * end of the line. With [mustReachCode], trains that end before that station are left out too.
     */
    fun calls(
        stationCode: String,
        line: MetroLine,
        direction: Direction,
        kind: DayKind,
        mustReachCode: String? = null,
    ): List<TrainCall> {
        val schedule = directions[line to direction] ?: return emptyList()
        val here = schedule.timings[stationCode] ?: return emptyList()
        val lastCode = schedule.timings.keys.last()
        val mustReachSecond = mustReachCode?.let { schedule.timings[it]?.arriveSecond } ?: 0
        return schedule.services[kind].orEmpty().flatMap { service ->
            val start = schedule.timings.getValue(service.fromCode)
            val end = schedule.timings.getValue(service.toCode)
            val isServed = here.arriveSecond >= start.arriveSecond &&
                (here.arriveSecond < end.arriveSecond || (stationCode == service.toCode && stationCode == lastCode)) &&
                end.arriveSecond >= mustReachSecond
            if (!isServed) return@flatMap emptyList()
            // A train starts its trip at the departure time; everywhere else the arrival counts.
            val offset = if (stationCode == service.fromCode) 0 else here.arriveSecond - start.departSecond
            val endsAtCode = service.toCode.takeIf { it != lastCode }
            service.departures.map { TrainCall(it + offset, endsAtCode) }
        }.sortedBy { it.secondOfDay }
    }

    /** Returns a problem description, or null when the schedule can be used safely. */
    fun validate(): String? {
        for (line in MetroLine.entries) for (direction in Direction.entries) {
            val name = "${line.name} ${direction.name}"
            val schedule = directions[line to direction] ?: return "$name trains are missing"
            if (schedule.timings.size < 2) return "$name has too few stops"
            val moments = schedule.timings.values.flatMap { listOf(it.arriveSecond, it.departSecond) }
            if (moments.first() != 0 || moments.zipWithNext().any { (a, b) -> b < a }) return "$name stop times are out of order"
            if (schedule.timings.values.zipWithNext().any { (a, b) -> b.arriveSecond <= a.departSecond }) return "$name stop times are out of order"
            val codes = schedule.timings.keys.toList()
            for (kind in DayKind.entries) {
                val services = schedule.services[kind].orEmpty()
                for (service in services) {
                    val from = codes.indexOf(service.fromCode)
                    val to = codes.indexOf(service.toCode)
                    if (from < 0 || to <= from) return "$name ${kind.label}: ${service.fromCode} to ${service.toCode} is not a trip"
                    if (service.departures.any { it !in 0..MAX_SECOND }) return "$name ${kind.label}: departure out of range"
                }
                // Every station needs at least one train a day, and every destination has to be reachable.
                if (services.none { it.fromCode == codes.first() && it.toCode == codes.last() && it.departures.isNotEmpty() }) {
                    return "$name ${kind.label}: no train runs the whole line"
                }
            }
        }
        return null
    }

    private companion object {
        const val MAX_SECOND = 26 * 3_600
    }
}
