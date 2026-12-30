package com.local.monthlyexpense.Domain

import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.abs

private const val MAX_RUPEES = 1_000_000_000_000L

/** Rupees with Indian grouping: 1,23,45,678. */
fun money(paise: Long): String {
    val rupees = (abs(paise) / 100).toString()
    val part = abs(paise) % 100
    val head = rupees.dropLast(3)
    val grouped = if (head.isEmpty()) rupees else head.reversed().chunked(2).joinToString(",").reversed() + "," + rupees.takeLast(3)
    return (if (paise < 0) "−" else "") + "₹" + grouped + if (part > 0) "." + part.toString().padStart(2, '0') else ""
}

/** Typed text to paise, or null when it is not a usable amount. */
fun parseAmount(text: String): Long? {
    val plain = text.filterNot { it == ',' || it == '₹' || it.isWhitespace() }
    val value = plain.toBigDecimalOrNull() ?: return null
    if (value.signum() < 0 || value > BigDecimal(MAX_RUPEES)) return null
    return value.setScale(2, RoundingMode.HALF_UP).movePointRight(2).toLong()
}

/** The plain number shown inside an edit box. */
fun amountText(paise: Long): String = if (paise == 0L) "" else BigDecimal(paise).movePointLeft(2).stripTrailingZeros().toPlainString()

fun YearMonth.label() = "${monthName()} $year"
fun YearMonth.monthName(): String = month.getDisplayName(TextStyle.FULL, Locale.ENGLISH)
fun YearMonth.shortName(): String = month.getDisplayName(TextStyle.SHORT, Locale.ENGLISH)
fun LocalDate.shortText() = "$dayOfMonth ${YearMonth.from(this).shortName()}"
fun count(number: Int, noun: String) = "$number $noun" + if (number == 1) "" else "s"

fun dueText(entry: Entry, month: YearMonth, today: LocalDate): String = when (val days = daysLeft(entry, month, today)) {
    0 -> "Due today"
    1 -> "Due tomorrow"
    else -> if (days < 0) "${count(-days, "day")} late" else "Due ${dueDate(entry, month).shortText()}"
}
