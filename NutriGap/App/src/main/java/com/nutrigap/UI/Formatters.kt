package com.nutrigap.UI

import java.text.NumberFormat
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

private val timeFormatter = DateTimeFormatter.ofPattern("h:mm a", Locale.ENGLISH)
private val shortDateFormatter = DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH)
private val longDateFormatter = DateTimeFormatter.ofPattern("EEEE, d MMMM", Locale.ENGLISH)
private val dayNameFormatter = DateTimeFormatter.ofPattern("EEE", Locale.ENGLISH)
private val numberFormat = NumberFormat.getIntegerInstance(Locale("en", "IN"))

fun formatKcal(value: Int): String = numberFormat.format(value)

fun formatProtein(value: Double): String = "${value.roundToInt()} g"

fun formatClock(epochMillis: Long): String =
    Instant.ofEpochMilli(epochMillis).atZone(ZoneId.systemDefault()).format(timeFormatter)

fun formatShortDate(date: LocalDate): String = date.format(shortDateFormatter)

fun formatLongDate(date: LocalDate): String = date.format(longDateFormatter)

fun formatDayName(date: LocalDate): String = date.format(dayNameFormatter)

/** "4h 12m", "35m". */
fun formatDuration(millis: Long): String {
    val totalMinutes = (millis / 60_000L).coerceAtLeast(0)
    val hours = totalMinutes / 60
    val minutes = totalMinutes % 60
    return if (hours > 0) "${hours}h ${minutes}m" else "${minutes}m"
}
