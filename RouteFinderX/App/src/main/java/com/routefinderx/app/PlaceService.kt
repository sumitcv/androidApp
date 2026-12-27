package com.routefinderx.app

import java.net.URLEncoder
import java.util.Locale

/** Type-ahead place search from Photon: free, no key, OpenStreetMap data. */
class PlaceService {
    suspend fun findPlaces(query: String, near: GeoPoint?): List<Place> {
        // One decimal is about 11 km: enough to prefer nearby places without sending an exact position.
        val bias = near?.let { String.format(Locale.US, "&lat=%.1f&lon=%.1f", it.latitude, it.longitude) }.orEmpty()
        val address = "$BASE_URL?q=${URLEncoder.encode(query.trim(), "UTF-8")}&limit=$FETCH_LIMIT&lang=en$bias"
        return NetworkClient.getJSON(address).getJSONArray("features").mapObjects { feature ->
            val properties = feature.getJSONObject("properties")
            val coordinates = feature.getJSONObject("geometry").getJSONArray("coordinates")
            val name = properties.optString("name").ifBlank {
                listOf(properties.optString("housenumber"), properties.optString("street")).filter { it.isNotBlank() }.joinToString(" ")
            }
            val detail = listOf("street", "district", "city", "state")
                .map { properties.optString(it) }.filter { it.isNotBlank() && it != name }.distinct().joinToString(", ")
            Place(name, detail, GeoPoint(coordinates.getDouble(1), coordinates.getDouble(0)))
        }.filter { it.name.isNotBlank() && !it.name.contains("(u/c)", ignoreCase = true) }
            .distinctBy { it.name to it.detail }
            .take(SHOWN_LIMIT)
    }

    private companion object {
        const val BASE_URL = "https://photon.komoot.io/api/"
        const val FETCH_LIMIT = 40
        const val SHOWN_LIMIT = 15
    }
}
