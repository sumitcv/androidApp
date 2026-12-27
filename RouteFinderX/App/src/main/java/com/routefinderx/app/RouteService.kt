package com.routefinderx.app

import java.io.IOException
import java.util.Locale
import kotlin.math.cos
import kotlin.math.hypot
import kotlinx.coroutines.delay
import org.json.JSONException
import org.json.JSONObject

private const val MAX_ROUTES = 4
private const val UNNAMED_ROAD = "Unnamed road"

/** A route with its full path, before it is reduced to what the app shows and stores. */
data class RawRoute(
    val seconds: Double,
    val meters: Double,
    val steps: List<RouteStep>,
    val path: List<GeoPoint>,
    val trafficDelaySeconds: Double? = null,
)

/** Live-traffic routes from TomTom. Needs the user's own free key. */
class TomTomService {
    suspend fun findRoutes(source: GeoPoint, destination: GeoPoint, apiKey: String): List<RouteOption> {
        val address = "https://api.tomtom.com/routing/1/calculateRoute/" +
            "${source.latitude},${source.longitude}:${destination.latitude},${destination.longitude}/json" +
            "?key=$apiKey&traffic=true&travelMode=car&maxAlternatives=${MAX_ROUTES - 1}&instructionsType=text&language=en-GB"
        return finishRoutes(parseRoutes(NetworkClient.getJSON(address)))
    }

    fun parseRoutes(response: JSONObject): List<RawRoute> = response.getJSONArray("routes").mapObjects { route ->
        val summary = route.getJSONObject("summary")
        val meters = summary.getDouble("lengthInMeters")
        val instructions = route.optJSONObject("guidance")?.optJSONArray("instructions")?.mapObjects { it }.orEmpty()
        val steps = instructions.mapIndexed { index, instruction ->
            val start = instruction.optDouble("routeOffsetInMeters", 0.0)
            val end = instructions.getOrNull(index + 1)?.optDouble("routeOffsetInMeters", start) ?: meters
            val name = instruction.optString("street").ifBlank { instruction.optJSONArray("roadNumbers")?.optString(0).orEmpty() }
            RouteStep(name.ifBlank { UNNAMED_ROAD }, end - start)
        }
        val path = route.getJSONArray("legs").mapObjects { it }.flatMap { leg ->
            leg.getJSONArray("points").mapObjects { GeoPoint(it.getDouble("latitude"), it.getDouble("longitude")) }
        }
        RawRoute(summary.getDouble("travelTimeInSeconds"), meters, steps, path, summary.optDouble("trafficDelayInSeconds", 0.0))
    }
}

/** Free routes from the public OSRM server. No key and no traffic. */
class OSRMService {
    /** Calls [onRoutes] each time another usable route is found, so the list can fill in as it goes. */
    suspend fun findRoutes(source: GeoPoint, destination: GeoPoint, onRoutes: suspend (List<RouteOption>) -> Unit) {
        val found = fetchRoutes(listOf(source, destination), alternatives = MAX_ROUTES - 1).take(MAX_ROUTES).toMutableList()
        if (found.isEmpty()) throw JSONException("No route")
        onRoutes(finishRoutes(found))
        // The server often knows only one route, so try passing through points on either side of the straight line.
        for (viaPoint in getDetourPoints(source, destination)) {
            if (found.size >= MAX_ROUTES) break
            delay(REQUEST_GAP_MILLIS)
            val candidate = try {
                fetchRoutes(listOf(source, viaPoint, destination), alternatives = 0).firstOrNull()
            } catch (_: IOException) {
                null
            } catch (_: JSONException) {
                null
            }
            if (candidate != null && isUseful(candidate, found)) {
                found += candidate
                onRoutes(finishRoutes(found))
            }
        }
    }

    private suspend fun fetchRoutes(points: List<GeoPoint>, alternatives: Int): List<RawRoute> {
        val coordinates = points.joinToString(";") { "${it.longitude},${it.latitude}" }
        val address = "https://router.project-osrm.org/route/v1/driving/$coordinates" +
            "?alternatives=${if (alternatives > 0) alternatives else "false"}&steps=true&overview=full&geometries=geojson&continue_straight=true"
        return parseRoutes(NetworkClient.getJSON(address))
    }

    fun parseRoutes(response: JSONObject): List<RawRoute> = response.getJSONArray("routes").mapObjects { route ->
        val steps = route.getJSONArray("legs").mapObjects { it }.flatMap { leg ->
            leg.getJSONArray("steps").mapObjects { step ->
                RouteStep(step.optString("name").ifBlank { step.optString("ref") }.ifBlank { UNNAMED_ROAD }, step.getDouble("distance"))
            }
        }
        val coordinates = route.getJSONObject("geometry").getJSONArray("coordinates")
        val path = List(coordinates.length()) { index -> coordinates.getJSONArray(index).let { GeoPoint(it.getDouble(1), it.getDouble(0)) } }
        RawRoute(route.getDouble("duration"), route.getDouble("distance"), steps, path)
    }

    private companion object {
        // The public server allows about one request per second.
        const val REQUEST_GAP_MILLIS = 1_100L
    }
}

fun getDetourPoints(source: GeoPoint, destination: GeoPoint): List<GeoPoint> {
    val scale = cos(Math.toRadians((source.latitude + destination.latitude) / 2))
    val north = destination.latitude - source.latitude
    val east = (destination.longitude - source.longitude) * scale
    return listOf(0.15, -0.15, 0.3, -0.3, 0.08, -0.08).map { share ->
        GeoPoint(
            (source.latitude + destination.latitude) / 2 + east * share,
            (source.longitude + destination.longitude) / 2 - north * share / scale,
        )
    }
}

private fun getDistance(first: GeoPoint, second: GeoPoint): Double {
    val scale = cos(Math.toRadians((first.latitude + second.latitude) / 2))
    return hypot(second.latitude - first.latitude, (second.longitude - first.longitude) * scale) * 111_320
}

/** False for a much slower route, one that goes into a road and back out, or one nearly the same as another. */
fun isUseful(candidate: RawRoute, known: List<RawRoute>): Boolean {
    if (candidate.seconds > known.minOf { it.seconds } * 1.8) return false
    val segments = candidate.path.zipWithNext()
    val total = segments.sumOf { getDistance(it.first, it.second) }
    if (total == 0.0) return false
    val seen = mutableSetOf<Set<GeoPoint>>()
    val repeated = segments.sumOf { if (seen.add(setOf(it.first, it.second))) 0.0 else getDistance(it.first, it.second) }
    if (repeated / total > 0.02) return false
    return known.all { other ->
        val otherSegments = other.path.zipWithNext().toSet()
        segments.filter { it in otherSegments }.sumOf { getDistance(it.first, it.second) } / total < 0.75
    }
}

/** Joins consecutive pieces of one road, and folds very short unnamed pieces into the road before them. */
fun mergeSteps(steps: List<RouteStep>): List<RouteStep> {
    val merged = mutableListOf<RouteStep>()
    for (step in steps.filter { it.meters > 0 }) {
        val last = merged.lastOrNull()
        if (last != null && (last.name == step.name || (step.name == UNNAMED_ROAD && step.meters < 150))) {
            merged[merged.lastIndex] = last.copy(meters = last.meters + step.meters)
        } else {
            merged += step
        }
    }
    return merged
}

private fun getGuidePoints(path: List<GeoPoint>): List<GeoPoint> {
    if (path.size < 5) return emptyList()
    val lengths = path.zipWithNext().runningFold(0.0) { sum, pair -> sum + getDistance(pair.first, pair.second) }
    return listOf(0.25, 0.5, 0.75).map { share -> path[lengths.indexOfFirst { it >= lengths.last() * share }] }.distinct()
}

/** Sorts fastest first and gives each route a different "via" road where it can. */
fun finishRoutes(routes: List<RawRoute>): List<RouteOption> {
    val usedNames = mutableSetOf<String>()
    return routes.sortedBy { it.seconds }.map { route ->
        val steps = mergeSteps(route.steps)
        val roads = steps.filter { it.name != UNNAMED_ROAD }.groupBy { it.name }
            .mapValues { entry -> entry.value.sumOf { it.meters } }.entries.sortedByDescending { it.value }.map { it.key }
        val via = roads.firstOrNull { it !in usedNames } ?: roads.firstOrNull() ?: "inner roads"
        usedNames += via
        RouteOption(route.seconds, route.meters, via, steps, getGuidePoints(route.path), route.trafficDelaySeconds)
    }
}

fun getMapsURL(source: GeoPoint, destination: GeoPoint, route: RouteOption): String {
    val format = { point: GeoPoint -> String.format(Locale.US, "%.6f,%.6f", point.latitude, point.longitude) }
    val waypoints = if (route.guidePoints.isEmpty()) "" else "&waypoints=" + route.guidePoints.joinToString("%7C") { format(it) }
    return "https://www.google.com/maps/dir/?api=1&origin=${format(source)}&destination=${format(destination)}$waypoints&travelmode=driving"
}
