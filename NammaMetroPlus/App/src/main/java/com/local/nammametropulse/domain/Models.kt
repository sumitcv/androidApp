package com.local.nammametropulse.domain

/** The two operating lines this app covers. "Start" is the first terminal in the order stations are stored. */
enum class MetroLine(val displayName: String, val startTerminal: String, val endTerminal: String) {
    PURPLE("Purple Line", "Whitefield (Kadugodi)", "Challaghatta"),
    GREEN("Green Line", "Madavara", "Silk Institute"),
}

/** TOWARDS_END = Purple: Challaghatta, Green: Silk Institute.  TOWARDS_START = Purple: Whitefield, Green: Madavara. */
enum class Direction { TOWARDS_END, TOWARDS_START }

fun MetroLine.destination(direction: Direction): String =
    if (direction == Direction.TOWARDS_END) endTerminal else startTerminal

/** A station's place on one line. [offsetFromStartMinutes] = travel time from that line's first terminal. */
data class LineStop(val line: MetroLine, val order: Int, val offsetFromStartMinutes: Double)

/** One physical station (an interchange has a stop on each line). [code] is BMRCL's station code. */
data class MetroStation(
    val code: String,
    val name: String,
    val latitude: Double,
    val longitude: Double,
    val stops: List<LineStop>,
) {
    val isInterchange: Boolean get() = stops.size > 1
    val lines: List<MetroLine> get() = stops.map { it.line }

    fun stopOn(line: MetroLine): LineStop? = stops.firstOrNull { it.line == line }
}

/**
 * Facts about one line used by the timetable.
 * [coreOrders] is the busiest stretch where morning-peak trains run closer together.
 */
data class LineSpec(
    val line: MetroLine,
    val stationCount: Int,
    val totalTravelMinutes: Double,
    val coreOrders: IntRange,
)

/**
 * One hop between two neighbouring stations of a line. [runSeconds] is the time spent moving, [dwellAtFromSeconds]
 * the halt at the station the train is leaving. Their sum is the timetable gap between the two stations.
 */
data class Hop(val runSeconds: Int, val dwellAtFromSeconds: Int) {
    val totalSeconds: Int get() = runSeconds + dwellAtFromSeconds
}

class MetroNetwork(val stations: List<MetroStation>, private val specs: Map<MetroLine, LineSpec>) {

    companion object {
        /** Average halt of a train at an ordinary station (BMRCL trains halt 25 to 30 seconds). */
        const val DWELL_SECONDS = 25

        /** Interchanges are busier, so trains halt a little longer. */
        const val INTERCHANGE_DWELL_SECONDS = 30
    }

    private val byCode: Map<String, MetroStation> = stations.associateBy { it.code }

    private val orderedByLine: Map<MetroLine, List<MetroStation>> by lazy {
        MetroLine.entries.associateWith { line ->
            stations.mapNotNull { station -> station.stopOn(line)?.let { station to it.order } }
                .sortedBy { it.second }
                .map { it.first }
        }
    }

    fun spec(line: MetroLine): LineSpec = specs.getValue(line)

    fun station(code: String): MetroStation? = byCode[code]

    /** Stations of [line] in running order (start terminal first). */
    fun stationsOn(line: MetroLine): List<MetroStation> = orderedByLine.getValue(line)

    fun stationAt(stop: LineStop): MetroStation = stationsOn(stop.line)[stop.order]

    /** Halt time of a train that continues past [station]. */
    fun dwellSeconds(station: MetroStation): Int = if (station.isInterchange) INTERCHANGE_DWELL_SECONDS else DWELL_SECONDS

    /**
     * The hop from the station at [fromOrder] to its neighbour at [toOrder] on [line]. The halt at the station being left
     * is zero at a terminal (the train starts there), so a whole trip adds up exactly to the timetable offsets.
     */
    fun hop(line: MetroLine, fromOrder: Int, toOrder: Int): Hop {
        require(kotlin.math.abs(fromOrder - toOrder) == 1) { "Stations $fromOrder and $toOrder are not neighbours" }
        val stations = stationsOn(line)
        val fromStop = stations[fromOrder].stopOn(line)!!
        val toStop = stations[toOrder].stopOn(line)!!
        val gapSeconds = kotlin.math.round(kotlin.math.abs(toStop.offsetFromStartMinutes - fromStop.offsetFromStartMinutes) * 60).toInt()
        val isTerminal = fromOrder == 0 || fromOrder == stations.lastIndex
        val dwell = if (isTerminal) 0 else dwellSeconds(stations[fromOrder])
        return Hop(runSeconds = gapSeconds - dwell, dwellAtFromSeconds = dwell)
    }

    /** A terminal only has one direction: trains cannot continue past the end of the line. */
    fun availableDirections(stop: LineStop): List<Direction> {
        val lastOrder = spec(stop.line).stationCount - 1
        return buildList {
            if (stop.order < lastOrder) add(Direction.TOWARDS_END)
            if (stop.order > 0) add(Direction.TOWARDS_START)
        }
    }

    /** Minutes a train takes from its origin terminal to [stop] when running in [direction]. */
    fun offsetMinutes(stop: LineStop, direction: Direction): Double =
        if (direction == Direction.TOWARDS_END) stop.offsetFromStartMinutes
        else spec(stop.line).totalTravelMinutes - stop.offsetFromStartMinutes

    fun isCoreStretch(stop: LineStop): Boolean = stop.order in spec(stop.line).coreOrders
}
