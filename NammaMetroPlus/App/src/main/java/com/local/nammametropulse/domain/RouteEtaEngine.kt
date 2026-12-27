package com.local.nammametropulse.domain

import java.time.Duration
import java.time.ZonedDateTime

/** One stretch on a single train: [stations] in running order, boarding station first, alighting station last. */
data class RouteLeg(val line: MetroLine, val direction: Direction, val stations: List<MetroStation>) {
    val boardingStation: MetroStation get() = stations.first()
    val alightingStation: MetroStation get() = stations.last()
    val towards: String get() = line.destination(direction)
    val alightingStop: LineStop get() = alightingStation.stopOn(line)!!
}

/** A trip of one leg (same line) or two legs (changing at the shared interchange). */
data class RoutePlan(val origin: MetroStation, val destination: MetroStation, val legs: List<RouteLeg>) {
    val interchange: MetroStation? get() = if (legs.size > 1) legs.first().alightingStation else null
    val isCrossLine: Boolean get() = legs.size > 1
    val stationCount: Int get() = legs.sumOf { it.stations.size - 1 }
}

enum class StopKind { ORIGIN, INTERMEDIATE, INTERCHANGE, DESTINATION }

/** Details of the line change shown on the interchange row. */
data class TransferInfo(
    val toLine: MetroLine,
    val toDirection: Direction,
    val bufferSeconds: Int,
    /** When the next train on the new line leaves the interchange. */
    val nextTrainDeparture: ZonedDateTime,
    /** Seconds spent waiting for that train after the walk. */
    val waitSeconds: Long,
    /** True when the timetable had no further train, so a typical 5-minute wait was assumed. */
    val isWaitEstimated: Boolean,
) {
    val toTowards: String get() = toLine.destination(toDirection)
}

/** One row of the on-board timeline. Times are the schedule, before any live correction. */
data class TimelineStop(
    val station: MetroStation,
    val line: MetroLine,
    val kind: StopKind,
    val arrival: ZonedDateTime,
    val departure: ZonedDateTime,
    val transfer: TransferInfo? = null,
)

data class JourneyTimeline(val route: RoutePlan, val stops: List<TimelineStop>, val boardedAt: ZonedDateTime) {
    val arrivalAtDestination: ZonedDateTime get() = stops.last().arrival
    val interchangeIndex: Int get() = stops.indexOfFirst { it.kind == StopKind.INTERCHANGE }
    val totalSeconds: Long get() = Duration.between(boardedAt, arrivalAtDestination).seconds
}

/**
 * Offline multi-line route and ETA solver for the Purple and Green lines.
 * A cross-line trip changes at the shared interchange (Majestic) after a transfer walk of the configured buffer.
 */
class RouteEtaEngine(
    private val network: MetroNetwork,
    private val scheduleCalculator: ScheduleCalculator,
) {
    companion object {
        const val DEFAULT_TRANSFER_BUFFER_SECONDS = 270
        const val MIN_TRANSFER_BUFFER_SECONDS = 240
        const val MAX_TRANSFER_BUFFER_SECONDS = 300

        /** The commuter steps on during the halt, so only part of it is left when "Caught the Train" is tapped. */
        const val BOARDING_REMAINING_DWELL_SECONDS = 15L

        /** Wait assumed at the interchange when the timetable has no more trains. */
        const val FALLBACK_WAIT_SECONDS = 300L
    }

    /** Finds the route, or null when [origin] and [destination] are the same station. */
    fun plan(origin: MetroStation, destination: MetroStation, preferredLine: MetroLine? = null): RoutePlan? {
        if (origin.code == destination.code) return null
        val shared = origin.lines.filter { it in destination.lines }
        if (shared.isNotEmpty()) {
            val line = preferredLine?.takeIf { it in shared } ?: shared.first()
            return RoutePlan(origin, destination, listOf(leg(line, origin, destination)))
        }
        // Different lines: change at the station that both lines serve.
        for (lineA in origin.lines) for (lineB in destination.lines) {
            val hub = network.stationsOn(lineA).firstOrNull { it.stopOn(lineB) != null } ?: continue
            return RoutePlan(origin, destination, listOf(leg(lineA, origin, hub), leg(lineB, hub, destination)))
        }
        return null
    }

    private fun leg(line: MetroLine, from: MetroStation, to: MetroStation): RouteLeg {
        val ordered = network.stationsOn(line)
        val fromIndex = ordered.indexOfFirst { it.code == from.code }
        val toIndex = ordered.indexOfFirst { it.code == to.code }
        return if (toIndex > fromIndex) {
            RouteLeg(line, Direction.TOWARDS_END, ordered.subList(fromIndex, toIndex + 1))
        } else {
            RouteLeg(line, Direction.TOWARDS_START, ordered.subList(toIndex, fromIndex + 1).reversed())
        }
    }

    /**
     * Station-by-station times for a commuter who boards at [boardedAt]. Run times and halts come from the hop table
     * ([MetroNetwork.hop]); at the interchange the transfer walk is added and the next scheduled train on the new
     * line is awaited.
     */
    fun timeline(
        route: RoutePlan,
        boardedAt: ZonedDateTime,
        transferBufferSeconds: Int = DEFAULT_TRANSFER_BUFFER_SECONDS,
    ): JourneyTimeline {
        val stops = mutableListOf<TimelineStop>()
        var departure = boardedAt.plusSeconds(BOARDING_REMAINING_DWELL_SECONDS)

        route.legs.forEachIndexed { legIndex, leg ->
            val isLastLeg = legIndex == route.legs.lastIndex
            // A later leg starts at the interchange, which the previous leg already listed.
            val firstIndex = if (legIndex == 0) 0 else 1
            for (i in firstIndex until leg.stations.size) {
                val station = leg.stations[i]
                val stop = station.stopOn(leg.line)!!
                var arrival = boardedAt
                if (i > 0) {
                    val previous = leg.stations[i - 1].stopOn(leg.line)!!
                    arrival = departure.plusSeconds(network.hop(leg.line, previous.order, stop.order).runSeconds.toLong())
                }
                val isLastOfLeg = i == leg.stations.lastIndex
                val kind = when {
                    isLastOfLeg && isLastLeg -> StopKind.DESTINATION
                    isLastOfLeg -> StopKind.INTERCHANGE
                    i == 0 && legIndex == 0 -> StopKind.ORIGIN
                    else -> StopKind.INTERMEDIATE
                }
                when (kind) {
                    StopKind.INTERCHANGE -> {
                        val next = route.legs[legIndex + 1]
                        val ready = arrival.plusSeconds(transferBufferSeconds.toLong())
                        val nextStop = station.stopOn(next.line)!!
                        // Only a train of the same service day counts; after the last train the next one is hours away.
                        val snapshot = scheduleCalculator.snapshot(nextStop, next.direction, ready, next.alightingStop)
                        val upcoming = snapshot.arrivals.firstOrNull()?.takeIf { snapshot.phase == ServicePhase.RUNNING }
                        val trainTime = upcoming?.time ?: ready.plusSeconds(FALLBACK_WAIT_SECONDS)
                        val waitSeconds = Duration.between(ready, trainTime).seconds.coerceAtLeast(0)
                        val leaves = trainTime.plusSeconds(network.dwellSeconds(station).toLong())
                        val transfer = TransferInfo(next.line, next.direction, transferBufferSeconds, leaves, waitSeconds, upcoming == null)
                        stops += TimelineStop(station, leg.line, kind, arrival, leaves, transfer)
                        departure = leaves
                    }
                    StopKind.DESTINATION -> stops += TimelineStop(station, leg.line, kind, arrival, arrival)
                    StopKind.ORIGIN -> stops += TimelineStop(station, leg.line, kind, boardedAt, departure)
                    StopKind.INTERMEDIATE -> {
                        departure = arrival.plusSeconds(network.dwellSeconds(station).toLong())
                        stops += TimelineStop(station, leg.line, kind, arrival, departure)
                    }
                }
            }
        }
        return JourneyTimeline(route, stops, boardedAt)
    }
}
