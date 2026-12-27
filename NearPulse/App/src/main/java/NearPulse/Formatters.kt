package com.nearpulse.app

import java.util.Locale
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

object GeoMath {
    private const val EARTH_RADIUS_M = 6_371_008.8

    /** Great-circle distance in metres (haversine). Pure maths, so it runs every GPS fix without any network. */
    fun distanceMeters(lat1: Double, lng1: Double, lat2: Double, lng2: Double): Double {
        val dLat = Math.toRadians(lat2 - lat1)
        val dLng = Math.toRadians(lng2 - lng1)
        val a = sin(dLat / 2) * sin(dLat / 2) +
            cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLng / 2) * sin(dLng / 2)
        return 2 * EARTH_RADIUS_M * asin(sqrt(a.coerceIn(0.0, 1.0)))
    }
}

object Format {
    // Rough city estimates: walking 4.8 km/h and driving 22 km/h, both over a 1.3x road-detour factor.
    private const val WALK_METERS_PER_MIN = 80.0
    private const val DRIVE_METERS_PER_MIN = 366.0
    private const val ROAD_DETOUR_FACTOR = 1.3

    fun distance(meters: Double?): String = when {
        meters == null -> "— km"
        meters < 1000 -> "${(meters / 10).roundToInt() * 10} m"
        meters < 10_000 -> String.format(Locale.US, "%.1f km", meters / 1000)
        else -> "${(meters / 1000).roundToInt()} km"
    }

    fun radius(meters: Int): String = if (meters < 1000) "${meters}m" else "${meters / 1000}km"

    fun rating(value: Double?): String = value?.let { String.format(Locale.US, "⭐ %.1f", it) } ?: "⭐ —"

    fun ratingCount(count: Int?): String = when {
        count == null -> ""
        count >= 1000 -> String.format(Locale.US, "(%.1fk)", count / 1000.0)
        else -> "($count)"
    }

    fun coordinates(lat: Double, lng: Double): String = String.format(Locale.US, "%.5f, %.5f", lat, lng)

    fun accuracy(meters: Float): String = "±${meters.roundToInt()} m"

    fun walkMinutes(meters: Double): Int = (meters * ROAD_DETOUR_FACTOR / WALK_METERS_PER_MIN).roundToInt().coerceAtLeast(1)

    fun driveMinutes(meters: Double): Int = (meters * ROAD_DETOUR_FACTOR / DRIVE_METERS_PER_MIN).roundToInt().coerceAtLeast(1)

    fun minutes(total: Int): String = if (total < 60) "$total min" else "${total / 60} h ${total % 60} min"

    /** Places API priceLevel → rupee tariff band. */
    fun tariff(priceLevel: String?): String? = when (priceLevel) {
        "PRICE_LEVEL_FREE" -> "Free"
        "PRICE_LEVEL_INEXPENSIVE" -> "₹ Budget"
        "PRICE_LEVEL_MODERATE" -> "₹₹ Moderate"
        "PRICE_LEVEL_EXPENSIVE" -> "₹₹₹ Premium"
        "PRICE_LEVEL_VERY_EXPENSIVE" -> "₹₹₹₹ Luxury"
        else -> null
    }
}
