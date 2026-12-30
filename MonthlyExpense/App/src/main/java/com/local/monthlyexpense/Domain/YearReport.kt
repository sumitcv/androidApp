package com.local.monthlyexpense.Domain

import java.time.YearMonth

data class YearRow(val category: Category, val trackId: String, val name: String, val paid: List<Long>) {
    val total get() = paid.sum()
}

data class YearReport(val year: Int, val rows: List<YearRow>, val entries: List<TrackEntry>) {
    val paid get() = rows.sumOf { it.total }
    val planned get() = entries.sumOf { it.entry.amt }
    fun paidIn(monthIndex: Int) = rows.sumOf { it.paid[monthIndex] }
}

fun monthsOf(year: Int): List<YearMonth> = (1..12).map { YearMonth.of(year, it) }

/** One row per item for a year. Only entries ticked as paid add to the amounts. */
fun Book.yearReport(year: Int): YearReport {
    val entries = categories.flatMap { cat ->
        monthsOf(year).flatMap { month ->
            if (categoriesIn(month).contains(cat)) entriesIn(month, cat.id).map { TrackEntry(month, cat, it) } else emptyList()
        }
    }
    val rows = entries.groupBy { it.category to it.entry.trackId }.map { (key, list) ->
        val paid = (1..12).map { number -> list.filter { it.month.monthValue == number }.map { it.entry }.paidTotal() }
        YearRow(key.first, key.second, list.last().entry.name, paid)
    }
    return YearReport(year, rows, entries.sortedBy { it.month })
}
