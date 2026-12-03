package com.local.nammametropulse.domain

import kotlin.math.PI
import kotlin.math.cos

/** Lines drawn on the map. Yellow is map-only: the route and timetable engines cover Purple and Green. */
enum class MapLine(val displayName: String, val argb: Long) {
    PURPLE("Purple Line", 0xFF6A1B9A),
    GREEN("Green Line", 0xFF2E7D32),
    YELLOW("Yellow Line", 0xFFF9A825),
}

/** A stop on the map. [code] is the BMRCL code for Purple and Green stations, null for Yellow-only stops. */
data class MapStation(val key: String, val name: String, val latitude: Double, val longitude: Double, val lines: Set<MapLine>, val code: String?) {
    val isInterchange: Boolean get() = lines.size > 1
}

data class MapLinePath(val line: MapLine, val stations: List<MapStation>)

/** A point in map units: 1.0 is one degree of latitude, x is corrected for how narrow longitude degrees are here. */
data class MapPoint(val x: Double, val y: Double)

/** A Yellow Line stop as stored in the data file. */
data class MapStop(val name: String, val latitude: Double, val longitude: Double)

class MetroMapModel(val lines: List<MapLinePath>, val stations: List<MapStation>) {
    private val minLat = stations.minOf { it.latitude }
    private val maxLat = stations.maxOf { it.latitude }
    private val minLon = stations.minOf { it.longitude }
    private val maxLon = stations.maxOf { it.longitude }
    private val lonScale = cos((minLat + maxLat) / 2 * PI / 180.0)

    /** Size of the whole map in map units. */
    val width: Double = (maxLon - minLon) * lonScale
    val height: Double = maxLat - minLat

    /** North is up: larger latitude gives a smaller y. */
    fun point(latitude: Double, longitude: Double): MapPoint = MapPoint((longitude - minLon) * lonScale, maxLat - latitude)

    fun point(station: MapStation): MapPoint = point(station.latitude, station.longitude)

    fun stationByKey(key: String): MapStation? = stations.firstOrNull { it.key == key }

    fun stationByCode(code: String): MapStation? = stations.firstOrNull { it.code == code }

    companion object {
        /**
         * Builds the map from the routing network (Purple, Green) and the map-only Yellow stops. A Yellow stop whose name
         * matches a Green or Purple station is that station, so the interchange (RV Road) is drawn once.
         */
        fun build(network: MetroNetwork, yellowStops: List<MapStop>): MetroMapModel {
            val byKey = linkedMapOf<String, MapStation>()
            val paths = mutableListOf<MapLinePath>()

            fun networkStation(station: MetroStation, extra: Set<MapLine>): MapStation {
                val lines = station.lines.map { if (it == MetroLine.PURPLE) MapLine.PURPLE else MapLine.GREEN }.toSet() + extra
                return MapStation(station.code, station.name, station.latitude, station.longitude, lines, station.code)
            }

            val yellowNames = yellowStops.map { it.name }.toSet()
            for (line in MetroLine.entries) {
                val mapLine = if (line == MetroLine.PURPLE) MapLine.PURPLE else MapLine.GREEN
                val stations = network.stationsOn(line).map { station ->
                    val extra = if (station.name in yellowNames) setOf(MapLine.YELLOW) else emptySet()
                    networkStation(station, extra).also { byKey[it.key] = it }
                }
                paths += MapLinePath(mapLine, stations)
            }

            val yellowPath = yellowStops.map { stop ->
                val shared = byKey.values.firstOrNull { it.name == stop.name }
                shared ?: MapStation("YEL_" + stop.name, stop.name, stop.latitude, stop.longitude, setOf(MapLine.YELLOW), null).also { byKey[it.key] = it }
            }
            if (yellowPath.isNotEmpty()) paths += MapLinePath(MapLine.YELLOW, yellowPath)
            return MetroMapModel(paths, byKey.values.toList())
        }
    }
}
