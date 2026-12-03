package com.local.nammametropulse.domain

/**
 * Per-station schedule calibration. A positive offset means the real train runs later than the timetable says,
 * a negative one that it comes sooner. The offset belongs to one station, line and direction, because the two
 * directions at a station (and the two lines at Majestic) are different trains.
 */
object StationOffsets {
    const val MAX_ABS_SECONDS = 900
    val NUDGE_STEPS_SECONDS = listOf(-30, -10, 10, 30)

    fun key(stationCode: String, line: MetroLine, direction: Direction): String = "$stationCode:${line.name}:${direction.name}"

    fun clamp(seconds: Int): Int = seconds.coerceIn(-MAX_ABS_SECONDS, MAX_ABS_SECONDS)

    /** "WHTM:PURPLE:TOWARDS_END=-30,KGWA:GREEN:TOWARDS_START=20". Zero offsets are not stored. */
    fun encode(offsets: Map<String, Int>): String =
        offsets.filterValues { it != 0 }.entries.sortedBy { it.key }.joinToString(",") { "${it.key}=${it.value}" }

    fun decode(text: String?): Map<String, Int> =
        text.orEmpty().split(',').mapNotNull { pair ->
            val separator = pair.lastIndexOf('=')
            if (separator <= 0) return@mapNotNull null
            val seconds = pair.substring(separator + 1).toIntOrNull() ?: return@mapNotNull null
            val key = pair.substring(0, separator)
            if (key.count { it == ':' } == 2 && clamp(seconds) != 0) key to clamp(seconds) else null
        }.toMap()
}

/** Moves every train time by [seconds]; the service phase is unchanged. */
fun ScheduleSnapshot.shifted(seconds: Long): ScheduleSnapshot =
    if (seconds == 0L) {
        this
    } else {
        copy(
            arrivals = arrivals.map { it.copy(time = it.time.plusSeconds(seconds)) },
            recentlyArrived = recentlyArrived?.let { it.copy(time = it.time.plusSeconds(seconds)) },
            firstTrainOfDay = firstTrainOfDay?.plusSeconds(seconds),
            lastTrainOfDay = lastTrainOfDay?.plusSeconds(seconds),
        )
    }
