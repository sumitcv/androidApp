package com.routefinderx.app

import org.json.JSONArray
import org.json.JSONObject

data class GeoPoint(val latitude: Double, val longitude: Double)

data class Place(val name: String, val detail: String, val point: GeoPoint)

data class RouteStep(val name: String, val meters: Double)

data class RouteOption(
    val seconds: Double,
    val meters: Double,
    val via: String,
    val steps: List<RouteStep>,
    /** A few points on the path, so that Google Maps follows this route. */
    val guidePoints: List<GeoPoint>,
    /** Null when the time does not include live traffic. */
    val trafficDelaySeconds: Double?,
)

fun RouteOption.toJSON(): JSONObject = JSONObject()
    .put("seconds", seconds).put("meters", meters).put("via", via)
    .put("delay", trafficDelaySeconds ?: JSONObject.NULL)
    .put("steps", JSONArray(steps.map { JSONObject().put("name", it.name).put("meters", it.meters) }))
    .put("points", JSONArray(guidePoints.map { JSONArray(listOf(it.latitude, it.longitude)) }))

fun JSONObject.toRouteOption() = RouteOption(
    seconds = getDouble("seconds"),
    meters = getDouble("meters"),
    via = getString("via"),
    steps = getJSONArray("steps").mapObjects { RouteStep(it.getString("name"), it.getDouble("meters")) },
    guidePoints = getJSONArray("points").let { points ->
        List(points.length()) { index -> points.getJSONArray(index).let { GeoPoint(it.getDouble(0), it.getDouble(1)) } }
    },
    trafficDelaySeconds = if (isNull("delay")) null else getDouble("delay"),
)

fun <T> JSONArray.mapObjects(transform: (JSONObject) -> T): List<T> =
    List(length()) { transform(getJSONObject(it)) }
