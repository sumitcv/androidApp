package com.local.nammametropulse.util

import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.roundToInt

private val CLOCK_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("h:mm a", Locale.ENGLISH)

/** 272 → "04:32", 3725 → "1:02:05". */
fun formatCountdown(totalSeconds: Long): String {
    val seconds = totalSeconds.coerceAtLeast(0)
    val hours = seconds / 3600
    val minutes = (seconds % 3600) / 60
    val secs = seconds % 60
    return if (hours > 0) String.format(Locale.US, "%d:%02d:%02d", hours, minutes, secs)
    else String.format(Locale.US, "%02d:%02d", minutes, secs)
}

/** -70 -> "-1m 10s", 30 -> "+30s", 0 -> "0s". */
fun formatOffset(seconds: Int): String {
    if (seconds == 0) return "0s"
    val sign = if (seconds < 0) "-" else "+"
    val absolute = kotlin.math.abs(seconds)
    val minutes = absolute / 60
    val rest = absolute % 60
    val text = when {
        minutes == 0 -> "${rest}s"
        rest == 0 -> "${minutes}m"
        else -> "${minutes}m ${rest}s"
    }
    return sign + text
}

/** "8:42 AM". */
fun formatClock(time: ZonedDateTime): String = CLOCK_FORMAT.format(time)

/** 450.0 → "450 m", 1830.0 → "1.8 km". */
fun formatDistance(meters: Double): String =
    if (meters >= 1000) String.format(Locale.US, "%.1f km", meters / 1000.0) else "${(meters / 10.0).roundToInt() * 10} m"

/** 410.0 → "7 min" (rounded up). */
fun formatMinutes(seconds: Double): String = "${ceil(seconds / 60.0).toInt()} min"

/** "in 4 min", "in under a minute", "now". */
fun formatRelative(seconds: Long): String = when {
    seconds <= 0 -> "now"
    seconds < 60 -> "in under a minute"
    else -> "in ${(seconds + 59) / 60} min"
}

/** "Updated just now", "Updated 5 mins ago", "Updated 3 h ago", "Updated 2 d ago". */
fun formatAgo(thenMillis: Long, nowMillis: Long): String {
    val minutes = ((nowMillis - thenMillis) / 60_000).coerceAtLeast(0)
    return when {
        minutes < 1 -> "Updated just now"
        minutes < 60 -> "Updated $minutes ${if (minutes == 1L) "min" else "mins"} ago"
        minutes < 24 * 60 -> "Updated ${minutes / 60} h ago"
        else -> "Updated ${minutes / (24 * 60)} d ago"
    }
}
