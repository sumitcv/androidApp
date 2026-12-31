package com.local.monthlyexpense.UI

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.local.monthlyexpense.Domain.Alert
import com.local.monthlyexpense.Domain.Category
import com.local.monthlyexpense.Domain.Entry
import com.local.monthlyexpense.Domain.count
import com.local.monthlyexpense.Domain.dueDate
import com.local.monthlyexpense.Domain.dueText
import com.local.monthlyexpense.Domain.label
import com.local.monthlyexpense.Domain.money
import com.local.monthlyexpense.Domain.paidTotal
import com.local.monthlyexpense.Domain.shortName
import com.local.monthlyexpense.Domain.total
import com.local.monthlyexpense.ExpenseModel
import com.local.monthlyexpense.Filter
import com.local.monthlyexpense.Screen
import com.local.monthlyexpense.Sheet
import kotlin.math.abs

@Composable
fun monthScreen(model: ExpenseModel) {
    val book = model.book
    val month = model.month
    val cats = book.categoriesIn(month)
    val entries = book.allEntries(month)
    val move = remember { ItemMove() }
    Box { page(top = {
        iconButton(Icons.LEFT, "Previous month") { model.shiftMonth(-1) }
        Column(Modifier.weight(1f).clip(ROUND).clickable(role = Role.Button) { model.openTab(Screen.YEAR) }.heightIn(min = 48.dp), Arrangement.Center, Alignment.CenterHorizontally) {
            label(month.label(), size = 17.sp, isBold = true)
            soft("See full year")
        }
        iconButton(Icons.RIGHT, "Next month") { model.shiftMonth(1) }
        iconButton(Icons.COPY, "Copy another month here") { if (book.filledMonths().any { it != month }) model.sheet = Sheet.CopyMonth else model.show("There is no other month to copy from yet.") }
    }, place = month) {
        val alerts = model.openAlerts
        // One item, so a notice that appears later pushes the summary down instead of hiding above it.
        item("summary") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (alerts.isNotEmpty()) notice(model, alerts)
                summary(model, entries)
            }
        }
        if (entries.isEmpty()) item("empty") { emptyMonth(model) }
        item("filters") { filters(model, entries) }
        val shown = if (model.filter == Filter.ALL) cats else cats.filter { cat -> book.entriesIn(month, cat.id).any(model::matches) }
        for (cat in shown) item(cat.id) { categoryCard(model, cat, move) }
        if (model.filter == Filter.ALL) item("new") {
            Column {
            Box(Modifier.fillMaxWidth().border(1.dp, EDGE, ROUND).clip(ROUND).clickable(role = Role.Button) { model.sheet = Sheet.CategoryForm(null) }.heightIn(min = 48.dp), Alignment.Center) {
                label("+ New category", size = 14.sp, isBold = true)
            }
            if (cats.size > 1 && entries.isNotEmpty()) soft("To move an item, hold it and drag it to another category.", Modifier.fillMaxWidth().padding(top = 8.dp), TextAlign.Center)
            }
        } else if (shown.isEmpty()) item("none") {
            soft(if (model.filter == Filter.PAID) "Nothing paid yet this month. Tick an item when you pay it." else "Nothing left to pay this month.", Modifier.fillMaxWidth().padding(24.dp), TextAlign.Center)
        }
    }
        moveTargets(model, move)
    }
}

@Composable
private fun notice(model: ExpenseModel, alerts: List<Alert>) = Column(Modifier.fillMaxWidth().background(Look.current.noticeBack, ROUND).outlined(Look.current.noticeLine).padding(12.dp, 2.dp, 8.dp, 8.dp)) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Icon(Icons.BELL, null, Modifier.size(20.dp), tint = DANGER)
        label(if (alerts.size == 1) "Payment not done yet" else "${count(alerts.size, "payment")} not done yet", Modifier.weight(1f), color = DANGER, isBold = true)
        textButton("Later", DANGER) { model.hideAlerts() }
    }
    for (alert in alerts.take(3)) Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).clickable(role = Role.Button) { model.openAlert(alert) }.heightIn(min = 48.dp), Arrangement.Center) {
            label(alert.entry.name, isBold = true)
            soft("${money(alert.entry.amt)} · ${dueText(alert.entry, alert.month, model.today)}" + if (alert.month == model.thisMonth) "" else " · ${alert.month.shortName()} bill")
        }
        Box(Modifier.clip(ROUND).background(ACTION).clickable(role = Role.Button) { model.payAlert(alert) }.semantics { contentDescription = "Mark ${alert.entry.name} as paid" }.heightIn(min = 44.dp).padding(horizontal = 16.dp), Alignment.Center) {
            label("Paid", size = 14.sp, color = ON_ACTION, isBold = true)
        }
    }
    if (alerts.size > 3) soft("And ${alerts.size - 3} more")
}

@Composable
private fun summary(model: ExpenseModel, entries: List<Entry>) = Column(Modifier.padding(horizontal = 4.dp)) {
    val book = model.book
    val total = entries.total()
    val salary = book.salaryFor(model.month)
    val left = salary - total
    val unpaid = entries.filter { it.isDue }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            soft(if (salary == 0L) "Total expenses this month" else if (left < 0) "Over your salary by" else "Left after all expenses")
            amount(if (salary == 0L) total else abs(left), size = 32.sp)
        }
        secondButton(if (salary == 0L) "Add salary" else "Edit salary", Modifier) { model.sheet = Sheet.Salary }
    }
    val scale = maxOf(salary, total, 1L).toFloat()
    Row(Modifier.padding(vertical = 8.dp).fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)).background(PLANNED_BAR), Arrangement.spacedBy(2.dp)) {
        var used = 0f
        for (cat in book.categoriesIn(model.month)) {
            val part = book.entriesIn(model.month, cat.id).total() / scale
            if (part > .004f) { Box(Modifier.weight(part).fillMaxHeight().background(cat.tone)); used += part }
        }
        if (used < .996f) Box(Modifier.weight(1f - used))
    }
    Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
        Column { soft("Salary"); if (salary == 0L) label("Not set", isBold = true) else amount(salary) }
        // Without a salary the large number is already the expenses, so show the paid part instead of repeating it.
        if (salary == 0L) Column { soft("Paid"); amount(entries.paidTotal()) } else Column { soft("Expenses"); amount(total) }
        Column { soft("Still to pay"); amount(unpaid.total()) }
    }
    val next = unpaid.filter { it.dueDay > 0 && (!model.isAlert(it) || it.id in model.hiddenAlerts) }.minByOrNull { dueDate(it, model.month) }
    if (next != null) Row(Modifier.padding(top = 8.dp).fillMaxWidth().clip(ROUND).background(ACTION).clickable(role = Role.Button) { edit(model, next) }.heightIn(min = 48.dp).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) { label(next.name, color = ON_ACTION); label(dueText(next, model.month, model.today), size = 13.sp, color = ON_ACTION.copy(alpha = .8f)) }
        amount(next.amt, color = ON_ACTION)
    } else if (total > 0 && unpaid.isEmpty()) Box(Modifier.padding(top = 8.dp).fillMaxWidth().background(ACTION, ROUND).padding(12.dp)) { label("Everything is paid for ${model.month.label()}", color = ON_ACTION) }
}

private fun edit(model: ExpenseModel, entry: Entry) { model.sheet = Sheet.EntryForm(entry, model.book.find(model.month, entry.id)?.category?.id) }

@Composable
private fun emptyMonth(model: ExpenseModel) = plainCard {
    val source = model.book.lastFilledBefore(model.month)
    label("Nothing in ${model.month.label()} yet", Modifier.fillMaxWidth(), isBold = true, align = TextAlign.Center)
    soft(if (source != null) "Bring over your ${source.label()} list. Amounts and details stay, and everything starts as unpaid." else "Add your first expense to start this month.", Modifier.fillMaxWidth().padding(vertical = 8.dp), TextAlign.Center)
    if (source != null) mainButton("Copy from ${source.label()}") { model.sheet = Sheet.CopyMonth } else mainButton("Add expense") { model.sheet = Sheet.EntryForm(null, null) }
}

@Composable
private fun filters(model: ExpenseModel, entries: List<Entry>) = Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
    Row(Modifier.clip(ROUND).background(TINT)) {
        for ((filter, name) in listOf(Filter.ALL to "All", Filter.UNPAID to "Unpaid (${entries.count { it.isDue }})", Filter.PAID to "Paid (${entries.count { it.paid }})")) {
            val isOn = model.filter == filter
            Box(Modifier.clip(ROUND).background(if (!isOn) TINT else if (Look.current.isDark) PLANNED_BAR else CARD).selectable(isOn, role = Role.Tab) { model.pickFilter(filter) }.heightIn(min = 44.dp).padding(horizontal = 12.dp), Alignment.Center) { label(name, size = 14.sp, isBold = isOn) }
        }
    }
    if (model.filter == Filter.ALL) textButton(if (model.book.categoriesIn(model.month).none { it.id in model.closed }) "Close all" else "Open all") { model.toggleAll() }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun categoryCard(model: ExpenseModel, cat: Category, move: ItemMove) = colorCard(cat.tone) {
    val book = model.book
    val entries = book.entriesIn(model.month, cat.id)
    val billed = entries.filter { it.amt > 0 }
    val paid = billed.count { it.paid }
    val isOpen = cat.id !in model.closed
    val status = when {
        entries.isEmpty() -> "No items"
        billed.isEmpty() -> "${count(entries.size, "item")} · nothing to pay"
        paid == billed.size -> "All paid"
        else -> "$paid of ${billed.size} paid"
    }
    Row(Modifier.background(cat.tone.wash()), verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f).clickable(role = Role.Button) { model.toggle(cat.id) }.semantics { stateDescription = if (isOpen) "Open" else "Closed" }.heightIn(min = 52.dp).padding(start = 8.dp, top = 4.dp, bottom = 4.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
            signBox(isOpen, cat.tone)
            Column(Modifier.weight(1f)) {
                label(cat.name, isBold = true)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    soft(status)
                    limitText(book.limits[cat.id], entries.total())
                    val due = entries.count { model.isAlert(it) }
                    if (due > 0) marked(Icons.BELL, "$due due")
                }
            }
            amount(entries.total())
        }
        iconButton(Icons.MORE, "Edit category ${cat.name}") { model.sheet = Sheet.CategoryForm(cat.id) }
    }
    if (!isOpen) return@colorCard
    for (entry in entries.filter(model::matches)) key(entry.id) { entryRow(model, cat, entry, move) }
    if (model.filter == Filter.ALL) Box(Modifier.fillMaxWidth().lineAbove().clickable(role = Role.Button) { model.sheet = Sheet.EntryForm(null, cat.id) }.heightIn(min = 48.dp).padding(start = 42.dp, end = 12.dp), Alignment.CenterStart) {
        label("+ Add to ${cat.name}", size = 14.sp, isBold = true)
    }
}

@Composable
private fun limitText(limit: Long?, total: Long) {
    if (limit == null) return
    val left = limit - total
    if (left < 0) marked(Icons.WARN, "${money(-left)} over limit") else if (left <= limit / 10) marked(Icons.WARN, "${money(left)} left of limit", NEAR) else soft("· ${money(left)} left of limit")
}

@Composable
private fun entryRow(model: ExpenseModel, cat: Category, entry: Entry, move: ItemMove) = Column(Modifier.lineAbove().movable(move, entry, cat.id, model::moveEntry)) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        // The box sits under the category name; the tap area around it is larger.
        Box(Modifier.padding(start = 29.dp).size(48.dp).toggleable(entry.paid, role = Role.Checkbox) { if (move.entry == null) model.togglePaid(entry) }.semantics { contentDescription = "${entry.name} paid" }, Alignment.Center) { tickBox(entry.paid) }
        Row(Modifier.weight(1f).clickable(role = Role.Button) { if (move.entry == null) edit(model, entry) }.heightIn(min = 48.dp).padding(end = 12.dp, top = 4.dp, bottom = 4.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                label(entry.name, color = if (entry.paid) SOFT else INK, isBold = !entry.paid)
                val isLate = model.isAlert(entry)
                val detail = listOf(entry.paidTo, if (!entry.paid && entry.dueDay > 0 && !isLate) dueText(entry, model.month, model.today) else "").filter { it.isNotEmpty() }.joinToString(" · ")
                if (detail.isNotEmpty()) soft(detail)
                if (isLate) marked(Icons.BELL, dueText(entry, model.month, model.today))
                model.book.goals[entry.trackId]?.let { goal ->
                    val saved = model.book.trackPaid(entry.trackId)
                    progress(saved.toFloat() / goal, cat.tone, Modifier.padding(vertical = 4.dp))
                    soft("${money(saved)} saved · " + if (saved >= goal) "goal reached" else "${money(goal - saved)} to go")
                }
            }
            amount(entry.amt)
        }
    }
    for (part in entry.parts) Row(Modifier.fillMaxWidth().padding(start = 77.dp, end = 12.dp, bottom = 4.dp), Arrangement.SpaceBetween) { soft(part.name, Modifier.weight(1f)); soft(money(part.amt)) }
}
