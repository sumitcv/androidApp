package com.astrome.storagepulse

import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private const val BYTES_PER_KB = 1024L
private const val BYTES_PER_MB = BYTES_PER_KB * 1024L
private const val BYTES_PER_GB = BYTES_PER_MB * 1024L

/** A byte quantity split into a numeric string and a unit so the UI can style them separately. */
data class ByteParts(val value: String, val unit: String) {
    val combined: String get() = "$value $unit"
}

fun formatByteParts(bytes: Long): ByteParts {
    val safe = bytes.coerceAtLeast(0L)
    val locale = Locale.getDefault()
    return when {
        safe >= BYTES_PER_GB -> ByteParts(String.format(locale, "%.2f", safe / BYTES_PER_GB.toDouble()), "GB")
        safe >= BYTES_PER_MB -> ByteParts(String.format(locale, "%.1f", safe / BYTES_PER_MB.toDouble()), "MB")
        safe >= BYTES_PER_KB -> ByteParts(String.format(locale, "%.0f", safe / BYTES_PER_KB.toDouble()), "KB")
        else -> ByteParts(safe.toString(), "B")
    }
}

fun formatBytes(bytes: Long): String = formatByteParts(bytes).combined

fun formatCount(count: Long): String = NumberFormat.getIntegerInstance().format(count)

fun formatPercent(fraction: Float): String =
    String.format(Locale.getDefault(), "%.0f%%", fraction.coerceIn(0f, 1f) * 100f)

fun formatTimestamp(millis: Long): String =
    SimpleDateFormat("MMM d, yyyy  HH:mm", Locale.getDefault()).format(Date(millis))

fun formatShortDate(millis: Long): String =
    SimpleDateFormat("MMM d", Locale.getDefault()).format(Date(millis))
