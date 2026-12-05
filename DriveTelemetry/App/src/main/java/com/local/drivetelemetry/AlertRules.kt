package com.local.drivetelemetry

import java.net.URLEncoder
import java.util.Locale

// ---------------------------------------------------------------------------------------------
// Small pure rules: the speed-limit steps, the voice cooldown, the spoken sentence, the Maps links.
// ---------------------------------------------------------------------------------------------

object SpeedLimitMath {
    const val OFF = 0

    /**
     * Moves the limit by [delta] km/h (for example -5, -1, +1, +5). Going below the lowest limit turns the alert
     * off, and any step up from off starts at the lowest limit. The result is never above the highest limit.
     */
    fun adjust(current: Int, delta: Int): Int {
        val minimum = TripSettings.MIN_SPEED_LIMIT_KMH
        val maximum = TripSettings.MAX_SPEED_LIMIT_KMH
        if (current <= OFF) return if (delta > 0) minimum else OFF
        val next = current + delta
        return when {
            next < minimum -> if (delta < 0) OFF else minimum
            next > maximum -> maximum
            else -> next
        }
    }

    /** A slider position (0 means off) as a limit; positions under the lowest limit mean off. */
    fun fromSlider(position: Float): Int {
        val value = position.toInt()
        return if (value < TripSettings.MIN_SPEED_LIMIT_KMH) OFF else value.coerceAtMost(TripSettings.MAX_SPEED_LIMIT_KMH)
    }
}

/** Lets an alert through at most once per interval, so a voice does not repeat every second. */
class AlertCooldown(private val intervalMillis: () -> Long) {
    private var lastFiredAt: Long? = null

    /** True (and the clock restarts) when the interval has passed since the last time it said true. */
    fun tryFire(nowMillis: Long): Boolean {
        val last = lastFiredAt
        if (last != null && nowMillis - last < intervalMillis()) return false
        lastFiredAt = nowMillis
        return true
    }

    fun reset() {
        lastFiredAt = null
    }
}

object SpeedAlertPhrase {
    /** The sentence the voice says: short, in plain words, with the speed first. */
    fun build(speedKmh: Int, limitKmh: Int): String =
        "Slow down. $speedKmh kilometres per hour. The limit is $limitKmh."

    const val TEST = "Voice alert is on. Slow down. 80 kilometres per hour. The limit is 60."
}

object MapsLinks {
    private fun coordinate(value: Double): String = String.format(Locale.US, "%.6f", value)

    /** `geo:lat,lon?q=lat,lon(Label)`, which Google Maps and most map apps open straight away. */
    fun geoUri(latitude: Double, longitude: Double, label: String): String {
        val encoded = URLEncoder.encode(label.ifBlank { "Saved spot" }, "UTF-8").replace("+", "%20")
        val point = "${coordinate(latitude)},${coordinate(longitude)}"
        return "geo:$point?q=$point($encoded)"
    }

    /** The web address that opens Google Maps in a browser when no map app answers the geo link. */
    fun webUrl(latitude: Double, longitude: Double): String =
        "https://www.google.com/maps/search/?api=1&query=${coordinate(latitude)},${coordinate(longitude)}"
}

/** Kinds of saved place. */
object SpotKind {
    const val PARKING = "PARKING"
    const val SAVED = "SAVED"
}

/** The newest GPS position, shared with the screen so a button can save it in one tap. */
data class LatestFix(
    val latitude: Double,
    val longitude: Double,
    val altitudeMeters: Double?,
    val accuracyMeters: Float?,
    /** Wall-clock time of the fix. */
    val timeMillis: Long,
)
