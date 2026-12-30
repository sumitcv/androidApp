package com.local.monthlyexpense.UI

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.local.monthlyexpense.Domain.Entry
import com.local.monthlyexpense.Domain.label
import com.local.monthlyexpense.Domain.money
import com.local.monthlyexpense.Domain.monthName
import com.local.monthlyexpense.Domain.monthsOf
import com.local.monthlyexpense.Domain.paidTotal
import com.local.monthlyexpense.Domain.total
import com.local.monthlyexpense.Domain.yearReport
import com.local.monthlyexpense.ExpenseModel
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
private fun RowScope.pageTitle(text: String, hasBack: Boolean = false) = label(text, Modifier.weight(1f).padding(end = if (hasBack) 48.dp else 0.dp), 17.sp, isBold = true, align = TextAlign.Center)

@Composable
fun chartScreen(model: ExpenseModel) {
    val book = model.book
    val month = model.month
    val before = month.minusMonths(1)
    val total = book.total(month)
    val oldTotal = book.total(before)
    fun change(now: Long, old: Long) = if (now == old) "Same as ${before.monthName()}" else "${money(abs(now - old))} ${if (now > old) "more" else "less"} than ${before.monthName()}"
    val rows = book.categories.map { cat ->
        Triple(cat, if (cat in book.categoriesIn(month)) book.entriesIn(month, cat.id).total() else 0L, if (cat in book.categoriesIn(before)) book.entriesIn(before, cat.id).total() else 0L)
    }.filter { it.second > 0 || it.third > 0 }.sortedByDescending { it.second }
    val top = rows.maxOfOrNull { maxOf(it.second, it.third) } ?: 1L
    page(top = {
        iconButton(Icons.LEFT, "Previous month") { model.shiftMonth(-1) }
        pageTitle(month.label())
        iconButton(Icons.RIGHT, "Next month") { model.shiftMonth(1) }
    }, place = month, bottom = 16) {
        item {
            Column(Modifier.padding(horizontal = 4.dp)) {
                soft("Expenses this month")
                amount(total, size = 32.sp)
                soft(if (total == 0L) "Nothing added for this month yet" else if (oldTotal > 0) change(total, oldTotal) else "No ${before.monthName()} list to compare with yet")
            }
        }
        if (rows.isNotEmpty()) item {
            plainCard {
                title("Where the money goes")
                if (oldTotal > 0) Row(Modifier.padding(top = 4.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
                    bar(14.dp, 8.dp, INK); soft(month.monthName()); Spacer(Modifier.width(6.dp)); bar(14.dp, 8.dp, OLD_BAR); soft(before.monthName())
                }
                for ((cat, now, old) in rows) Column(Modifier.padding(top = 10.dp)) {
                    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
                        label(cat.name, Modifier.weight(1f)); amount(now); if (total > 0) soft("${(now * 100f / total).roundToInt()}%")
                    }
                    shareBar(now.toFloat() / top, 12.dp, cat.tone)
                    if (oldTotal > 0) { shareBar(old.toFloat() / top, 6.dp, OLD_BAR); soft(change(now, old)) }
                }
            }
        }
        val biggest = book.categoriesIn(month).flatMap { cat -> book.entriesIn(month, cat.id).map { cat to it } }.filter { it.second.amt > 0 }.sortedByDescending { it.second.amt }.take(5)
        if (biggest.isNotEmpty()) item {
            plainCard {
                title("Biggest expenses")
                for ((cat, entry) in biggest) Row(Modifier.padding(vertical = 7.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) { dot(cat.tone); label(entry.name, Modifier.weight(1f)); amount(entry.amt) }
            }
        }
    }
}

@Composable
private fun bar(width: Dp, height: Dp, color: Color) = Box(Modifier.size(width, height).background(color, RoundedCornerShape(2.dp)))

@Composable
private fun shareBar(part: Float, height: Dp, color: Color) {
    if (part > 0) Box(Modifier.padding(top = 3.dp).fillMaxWidth(part.coerceAtMost(1f)).height(height).background(color, RoundedCornerShape(topEnd = 4.dp, bottomEnd = 4.dp)))
}

@Composable
private fun yearStepper(model: ExpenseModel) = Row(Modifier.fillMaxWidth(), Arrangement.Center, Alignment.CenterVertically) {
    iconButton(Icons.LEFT, "Previous year") { model.shiftYear(-1) }
    label("${model.year}", Modifier.padding(horizontal = 16.dp), 17.sp, isBold = true)
    iconButton(Icons.RIGHT, "Next year") { model.shiftYear(1) }
}

/** Twelve bars: the light part is planned, the dark part is ticked as paid. Tapping one opens that month. */
@Composable
private fun monthBars(model: ExpenseModel, lists: List<List<Entry>>, color: Color) {
    val top = lists.maxOf { it.total() }.coerceAtLeast(1L).toFloat()
    Row(Modifier.fillMaxWidth().padding(top = 8.dp), Arrangement.spacedBy(4.dp), Alignment.Bottom) {
        monthsOf(model.year).forEachIndexed { i, month ->
            val all = lists[i].total()
            val paid = lists[i].paidTotal()
            Column(Modifier.weight(1f).clip(RoundedCornerShape(6.dp)).clickable(role = Role.Button) { model.openMonth(month) }.semantics(mergeDescendants = true) { contentDescription = "${month.label()}, ${money(paid)} paid of ${money(all)}" }.height(118.dp), Arrangement.Bottom, Alignment.CenterHorizontally) {
                Box(Modifier.fillMaxWidth(.85f).height((all / top * 88).dp.coerceAtLeast(2.dp)).clip(RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp)).background(PLANNED_BAR), Alignment.BottomCenter) {
                    if (all > 0) Box(Modifier.fillMaxWidth().height((paid / top * 88).dp).background(color))
                }
                label(month.monthName().take(1), Modifier.padding(top = 4.dp), 14.sp, isBold = month == model.month)
            }
        }
    }
}

@Composable
private fun paidHead(model: ExpenseModel, paid: Long, left: Long, isEmpty: Boolean, lists: List<List<Entry>>, color: Color) = Column(Modifier.padding(horizontal = 4.dp)) {
    soft("Paid in ${model.year}")
    amount(paid, size = 32.sp)
    soft(if (isEmpty) "No entries this year yet" else if (left > 0) "${money(left)} not ticked as paid yet" else "Everything is ticked as paid")
    monthBars(model, lists, color)
}

@Composable
fun yearScreen(model: ExpenseModel, actions: PhoneActions) {
    val report = model.book.yearReport(model.year)
    page(top = { pageTitle("Yearly report") }, place = "year", bottom = 16) {
        item { yearStepper(model) }
        item { paidHead(model, report.paid, report.planned - report.paid, report.entries.isEmpty(), monthsOf(model.year).map(model.book::allEntries), INK) }
        if (report.rows.isNotEmpty()) {
            item { Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { secondButton("Save as Excel", Modifier.weight(1f)) { actions.saveExcel() }; secondButton("Save as PDF", Modifier.weight(1f)) { actions.savePDF() } } }
            item { soft("Tap an item to see its full history.", Modifier.padding(horizontal = 4.dp)) }
        }
        for ((cat, rows) in report.rows.groupBy { it.category }) item(cat.id) {
            colorCard(cat.tone) {
                val isOpen = cat.id !in model.closed
                Row(Modifier.fillMaxWidth().background(cat.tone.wash()).clickable(role = Role.Button) { model.toggle(cat.id) }.heightIn(min = 48.dp).padding(start = 8.dp, end = 12.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
                    signBox(isOpen, cat.tone); label(cat.name, Modifier.weight(1f), isBold = true); amount(rows.sumOf { it.total })
                }
                if (isOpen) for (row in rows) Row(Modifier.fillMaxWidth().lineAbove().clickable(role = Role.Button) { model.openItem(row.trackId) }.heightIn(min = 48.dp).padding(start = 42.dp, end = 12.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                    label(row.name, Modifier.weight(1f)); amount(row.total); Icon(Icons.RIGHT, null, Modifier.size(16.dp), tint = SOFT)
                }
            }
        }
    }
}

@Composable
fun itemScreen(model: ExpenseModel) {
    val entries = model.book.trackEntries(model.trackId)
    val last = entries.lastOrNull()
    page(top = { iconButton(Icons.BACK, "Back") { model.goBack() }; pageTitle(last?.entry?.name ?: "History", hasBack = true) }, place = model.trackId, bottom = 16) {
        if (last == null) { item { soft("This item was deleted.", Modifier.padding(4.dp)) }; return@page }
        val total = entries.map { it.entry }.paidTotal()
        val tone = last.category.tone
        model.book.goals[model.trackId]?.let { goal ->
            item {
                val left = goal - total
                val monthly = entries.lastOrNull { it.entry.amt > 0 }?.entry?.amt ?: 0L
                Column(Modifier.padding(horizontal = 4.dp)) {
                    soft("Saved so far")
                    amount(total, size = 32.sp)
                    progress(total.toFloat() / goal, tone, Modifier.padding(vertical = 8.dp))
                    soft(if (left <= 0) "Goal of ${money(goal)} reached" else "${money(left)} to go for ${money(goal)}" + if (monthly > 0) ". At ${money(monthly)} a month, ${(left + monthly - 1) / monthly} more ${if (left <= monthly) "month" else "months"}" else "")
                }
            }
        }
        item { yearStepper(model) }
        item {
            val lists = monthsOf(model.year).map { month -> entries.filter { it.month == month }.map { it.entry } }
            val all = lists.flatten()
            paidHead(model, all.paidTotal(), all.total() - all.paidTotal(), all.isEmpty(), lists, tone)
        }
        item {
            colorCard(tone) {
                title("Every year", Modifier.padding(12.dp, 10.dp))
                for ((year, list) in entries.groupBy { it.month.year }.toSortedMap(reverseOrder())) {
                    val isOn = year == model.year
                    Row(Modifier.fillMaxWidth().background(if (isOn) tone.wash() else CARD).lineAbove().selectable(isOn) { model.pickYear(year) }.heightIn(min = 48.dp).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        label("$year", Modifier.weight(1f), isBold = isOn); amount(list.map { it.entry }.paidTotal())
                    }
                }
                Row(Modifier.fillMaxWidth().lineAbove().heightIn(min = 48.dp).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) { label("Total so far", Modifier.weight(1f), isBold = true); amount(total) }
            }
        }
        item { soft("Only months ticked as paid are counted.", Modifier.padding(horizontal = 4.dp)) }
    }
}
