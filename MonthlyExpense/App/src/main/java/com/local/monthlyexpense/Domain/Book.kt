package com.local.monthlyexpense.Domain

import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit
import java.util.UUID

/** All money is held in paise, so adding never drifts. */
data class Part(val id: String, val name: String, val amt: Long)

/**
 * [trackId] stays the same when an entry is copied to another month; it links one item across years.
 * [dueDay] is 0 without a due date. With [isDueNext] the bill falls due in the month after its own.
 */
data class Entry(
    val id: String,
    val trackId: String,
    val name: String,
    val amt: Long,
    val paidTo: String = "",
    val dueDay: Int = 0,
    val isDueNext: Boolean = false,
    val paid: Boolean = false,
    val parts: List<Part> = emptyList(),
) {
    /** A card with no bill yet (amount 0) is never waiting for payment. */
    val isDue get() = !paid && amt > 0
}

/** Deleting a category only hides it from [hiddenFrom] on, so earlier totals stay true. */
data class Category(val id: String, val name: String, val color: Long, val hiddenFrom: YearMonth? = null)

data class Alert(val month: YearMonth, val entry: Entry, val daysLeft: Int)
data class TrackEntry(val month: YearMonth, val category: Category, val entry: Entry)
data class RecentItem(val name: String, val amt: Long, val paidTo: String, val catId: String, val trackId: String)
data class OverLimit(val category: Category, val by: Long)
data class CopyGroup(val category: Category, val entries: List<Entry>)

data class Book(
    val categories: List<Category> = DEFAULT_CATEGORIES,
    val months: Map<YearMonth, Map<String, List<Entry>>> = emptyMap(),
    val salaries: Map<YearMonth, Long> = emptyMap(),
    val goals: Map<String, Long> = emptyMap(),
    val limits: Map<String, Long> = emptyMap(),
    val autoCopy: Boolean = true,
    val autoCopied: YearMonth? = null,
) {
    fun categoriesIn(month: YearMonth) = categories.filter { it.hiddenFrom == null || month < it.hiddenFrom }
    fun entriesIn(month: YearMonth, catId: String) = months[month]?.get(catId).orEmpty()
    fun allEntries(month: YearMonth) = categoriesIn(month).flatMap { entriesIn(month, it.id) }
    fun total(month: YearMonth) = allEntries(month).total()
    fun filledMonths() = months.keys.filter { allEntries(it).isNotEmpty() }.sorted()
    fun lastFilledBefore(month: YearMonth) = filledMonths().lastOrNull { it < month }

    /** A salary counts from its month on, until a later one replaces it. */
    fun salaryFor(month: YearMonth) = salaries.filterKeys { it <= month }.maxByOrNull { it.key }?.value ?: 0L

    fun find(month: YearMonth, entryId: String): TrackEntry? = categoriesIn(month).firstNotNullOfOrNull { cat ->
        entriesIn(month, cat.id).find { it.id == entryId }?.let { TrackEntry(month, cat, it) }
    }

    fun trackEntries(trackId: String) = months.keys.sorted().flatMap { month ->
        categoriesIn(month).flatMap { cat -> entriesIn(month, cat.id).filter { it.trackId == trackId }.map { TrackEntry(month, cat, it) } }
    }

    fun trackPaid(trackId: String) = trackEntries(trackId).map { it.entry }.paidTotal()

    /** Unpaid bills whose date has come, from any month, oldest first. */
    fun alerts(today: LocalDate): List<Alert> = months.keys.filter { it <= YearMonth.from(today) }.flatMap { month ->
        allEntries(month).filter { needsAlert(it, month, today) }.map { Alert(month, it, daysLeft(it, month, today)) }
    }.sortedBy { it.daysLeft }

    fun overLimits(month: YearMonth) = categoriesIn(month).mapNotNull { cat ->
        val limit = limits[cat.id] ?: return@mapNotNull null
        (entriesIn(month, cat.id).total() - limit).takeIf { it > 0 }?.let { OverLimit(cat, it) }
    }

    fun recentItems(month: YearMonth): List<RecentItem> = months.keys.sortedDescending().flatMap { key ->
        categoriesIn(month).flatMap { cat -> entriesIn(key, cat.id).map { RecentItem(it.name, it.amt, it.paidTo, cat.id, it.trackId) } }
    }.distinctBy { it.name.lowercase() }

    fun withEntries(month: YearMonth, catId: String, entries: List<Entry>): Book =
        copy(months = months + (month to (months[month].orEmpty() + (catId to entries))))

    fun removeEntry(month: YearMonth, entryId: String): Book {
        val box = months[month] ?: return this
        return copy(months = months + (month to box.mapValues { (_, list) -> list.filter { it.id != entryId } }))
    }

    fun setPaid(month: YearMonth, entryId: String, paid: Boolean): Book {
        val box = months[month] ?: return this
        return copy(months = months + (month to box.mapValues { (_, list) -> list.map { if (it.id == entryId) it.copy(paid = paid) else it } }))
    }

    /** Adds or updates an entry. The same name in the same category always continues the same history. */
    fun saveEntry(month: YearMonth, catId: String, entry: Entry): Book {
        val sameName = months.values.flatMap { it[catId].orEmpty() }.filter { it.name.equals(entry.name, ignoreCase = true) }
        val trackId = when {
            sameName.any { it.trackId == entry.trackId } -> entry.trackId
            sameName.isNotEmpty() -> sameName.first().trackId
            else -> entry.trackId.ifEmpty { newId() }
        }
        val saved = entry.copy(trackId = trackId)
        val list = entriesIn(month, catId)
        if (list.any { it.id == entry.id }) return withEntries(month, catId, list.map { if (it.id == entry.id) saved else it })
        val cleared = removeEntry(month, entry.id)
        return cleared.withEntries(month, catId, cleared.entriesIn(month, catId) + saved)
    }

    /** Moves an item to another category from [month] on. Earlier months keep it where it was, so their totals stay true. */
    fun moveEntry(month: YearMonth, entryId: String, toId: String): Book {
        val found = find(month, entryId) ?: return this
        val fromId = found.category.id
        if (fromId == toId) return this
        return copy(months = months.mapValues { (key, box) ->
            val moving = box[fromId].orEmpty().filter { if (key == month) it.id == entryId else it.trackId == found.entry.trackId }
            if (key < month || moving.isEmpty() || categoriesIn(key).none { it.id == toId }) box
            else box + (fromId to box[fromId].orEmpty() - moving.toSet()) + (toId to box[toId].orEmpty() + moving)
        })
    }

    /** Gives a changed due date to the same item in later months too, unless it was set differently there or is already paid. */
    fun carryDueDate(month: YearMonth, before: Entry, after: Entry): Book {
        if (before.dueDay == after.dueDay && before.isDueNext == after.isDueNext) return this
        return copy(months = months.mapValues { (key, box) ->
            if (key <= month) box else box.mapValues { (_, list) ->
                list.map { if (it.trackId == before.trackId && !it.paid && it.dueDay == before.dueDay && it.isDueNext == before.isDueNext) it.copy(dueDay = after.dueDay, isDueNext = after.isDueNext) else it }
            }
        })
    }

    fun setGoal(trackId: String, goal: Long) = copy(goals = if (goal > 0) goals + (trackId to goal) else goals - trackId)

    /** What a copy would add. Merging leaves out items the target month already has. */
    fun copyPlan(source: YearMonth, target: YearMonth, replace: Boolean): List<CopyGroup> = categoriesIn(target).map { cat ->
        val here = entriesIn(target, cat.id)
        val hereIds = allEntries(target).map { it.trackId }.toSet()
        CopyGroup(cat, entriesIn(source, cat.id).filter { from ->
            replace || (from.trackId !in hereIds && here.none { it.name.equals(from.name, ignoreCase = true) })
        })
    }.filter { it.entries.isNotEmpty() }

    fun copyMonth(source: YearMonth, target: YearMonth, replace: Boolean): Book {
        val plan = copyPlan(source, target, replace)
        var next = this
        if (replace) categoriesIn(target).forEach { next = next.withEntries(target, it.id, emptyList()) }
        for ((cat, entries) in plan) next = next.withEntries(target, cat.id, next.entriesIn(target, cat.id) + entries.map { it.freshCopy() })
        return next
    }

    /** Fills a new month from the last list, once. Undoing or emptying that month does not fill it again. */
    fun startMonth(month: YearMonth): Book {
        if (!autoCopy || autoCopied == month) return this
        val marked = copy(autoCopied = month)
        val source = lastFilledBefore(month)
        return if (source == null || allEntries(month).isNotEmpty()) marked else marked.copyMonth(source, month, replace = false)
    }

    fun deleteFrom(month: YearMonth, catIds: Set<String>): Book =
        catIds.fold(this) { book, id -> book.withEntries(month, id, emptyList()) }

    fun saveCategory(id: String?, name: String): Book = if (id != null) {
        copy(categories = categories.map { if (it.id == id) it.copy(name = name) else it })
    } else {
        copy(categories = categories + Category(newId(), name, EXTRA_COLORS[categories.size % EXTRA_COLORS.size]))
    }

    fun hideCategory(id: String, from: YearMonth) = copy(categories = categories.map { if (it.id == id) it.copy(hiddenFrom = from) else it })
}

val EXTRA_COLORS = listOf(0xFF6D28D9, 0xFF0F766E, 0xFFBE185D, 0xFF4D5B6B)
val DEFAULT_CATEGORIES = listOf(
    Category("loan", "Loan / EMI / Debt", 0xFFD9485F),
    Category("current", "Current Expenses", 0xFFD97706),
    Category("security", "Security / Insurance", 0xFF2563EB),
    Category("saving", "Saving / Future", 0xFF15803D),
)

fun newId(): String = UUID.randomUUID().toString()
fun List<Entry>.total() = sumOf { it.amt }
fun List<Entry>.paidTotal() = sumOf { if (it.paid) it.amt else 0L }
fun Entry.freshCopy() = copy(id = newId(), paid = false, parts = parts.map { it.copy(id = newId()) })

/** Day 31 means the last day in a shorter month. */
fun dueDate(entry: Entry, month: YearMonth): LocalDate = dueDate(entry.dueDay, entry.isDueNext, month)
fun dueDate(day: Int, isNext: Boolean, month: YearMonth): LocalDate = month.plusMonths(if (isNext) 1 else 0).let { it.atDay(day.coerceIn(1, it.lengthOfMonth())) }
fun daysLeft(entry: Entry, month: YearMonth, today: LocalDate) = ChronoUnit.DAYS.between(today, dueDate(entry, month)).toInt()
fun needsAlert(entry: Entry, month: YearMonth, today: LocalDate) = entry.dueDay > 0 && entry.isDue && daysLeft(entry, month, today) <= 0
