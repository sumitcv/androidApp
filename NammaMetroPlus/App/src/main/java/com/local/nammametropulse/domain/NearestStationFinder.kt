package com.local.nammametropulse.domain

data class StationDistance(val station: MetroStation, val meters: Double)

/**
 * Ranks stations by distance. The distance function is injected: the app passes
 * `Location.distanceBetween`, unit tests pass a pure-Kotlin haversine.
 */
class NearestStationFinder(
    private val distanceMeters: (lat1: Double, lon1: Double, lat2: Double, lon2: Double) -> Float,
) {
    companion object {
        /** In automatic mode the current station is kept unless another one is this much closer (stops GPS jitter flip-flopping). */
        const val SWITCH_HYSTERESIS_METERS = 75.0
    }

    fun rank(latitude: Double, longitude: Double, stations: List<MetroStation>): List<StationDistance> =
        stations
            .map { StationDistance(it, distanceMeters(latitude, longitude, it.latitude, it.longitude).toDouble()) }
            .sortedBy { it.meters }

    fun nearest(latitude: Double, longitude: Double, stations: List<MetroStation>): StationDistance? =
        rank(latitude, longitude, stations).firstOrNull()

    /** Nearest station, but stay on [current] while it is within [SWITCH_HYSTERESIS_METERS] of the best one. */
    fun resolve(latitude: Double, longitude: Double, stations: List<MetroStation>, current: MetroStation?): StationDistance? {
        val ranked = rank(latitude, longitude, stations)
        val best = ranked.firstOrNull() ?: return null
        val currentDistance = current?.let { c -> ranked.firstOrNull { it.station.code == c.code } }
        return if (currentDistance != null && currentDistance.meters <= best.meters + SWITCH_HYSTERESIS_METERS) currentDistance else best
    }
}
