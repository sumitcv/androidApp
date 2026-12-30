package com.local.monthlyexpense.UI

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.local.monthlyexpense.Domain.Book
import com.local.monthlyexpense.Domain.Entry
import com.local.monthlyexpense.Domain.Part
import com.local.monthlyexpense.Domain.RecentItem
import com.local.monthlyexpense.Domain.amountText
import com.local.monthlyexpense.Domain.count
import com.local.monthlyexpense.Domain.dueDate
import com.local.monthlyexpense.Domain.label
import com.local.monthlyexpense.Domain.money
import com.local.monthlyexpense.Domain.newId
import com.local.monthlyexpense.Domain.parseAmount
import com.local.monthlyexpense.Domain.shortName
import com.local.monthlyexpense.Domain.shortText
import com.local.monthlyexpense.Domain.total
import com.local.monthlyexpense.ExpenseModel
import com.local.monthlyexpense.Sheet
import java.time.LocalDate
import java.time.YearMonth

private const val MAX_NAME = 60
private const val DAY_MILLIS = 86_400_000L

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun sheets(model: ExpenseModel, actions: PhoneActions) {
    val sheet = model.sheet ?: return
    key(sheet) {
        // The recovery code is shown only once, so a stray tap or swipe must not close it.
        val mustConfirm = sheet is Sheet.RecoveryCode
        val state = rememberModalBottomSheetState(skipPartiallyExpanded = true, confirmValueChange = { !mustConfirm || it != SheetValue.Hidden })
        ModalBottomSheet({ if (!mustConfirm) model.sheet = null }, sheetState = state, containerColor = CARD, dragHandle = null) {
            Column(Modifier.imePadding().padding(horizontal = 16.dp).padding(bottom = 12.dp)) {
                when (sheet) {
                    is Sheet.EntryForm -> entryForm(model, sheet, actions)
                    is Sheet.CategoryForm -> categoryForm(model, sheet.catId)
                    Sheet.CopyMonth -> copyForm(model)
                    Sheet.Salary -> salaryForm(model)
                    Sheet.Limits -> limitsForm(model)
                    Sheet.DeleteMonth -> deleteForm(model)
                    is Sheet.Restore -> restoreForm(model, sheet.book)
                    is Sheet.RecoveryCode -> recoveryCode(model, sheet.code)
                }
            }
        }
    }
}

@Composable
private fun ColumnScope.head(model: ExpenseModel, text: String, canClose: Boolean = true) = Row(Modifier.fillMaxWidth().heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
    label(text, Modifier.weight(1f).semantics { heading() }, 18.sp, isBold = true)
    if (canClose) iconButton(Icons.CLOSE, "Close") { model.sheet = null }
}

@Composable
private fun ColumnScope.body(content: @Composable ColumnScope.() -> Unit) = Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()), content = content)

@Composable
private fun fieldName(text: String) = label(text, Modifier.padding(top = 10.dp, bottom = 4.dp), 14.sp, isBold = true)

@Composable
private fun errorText(text: String) { if (text.isNotEmpty()) label(text, Modifier.padding(vertical = 6.dp).semantics { liveRegion = LiveRegionMode.Assertive }, 14.sp, DANGER, isBold = true) }

@Composable
private fun field(value: String, hint: String, modifier: Modifier = Modifier, isAmount: Boolean = false, size: TextUnit = 16.sp, isLocked: Boolean = false, onChange: (String) -> Unit) = OutlinedTextField(
    value, { onChange(it.take(MAX_NAME)) }, modifier.fillMaxWidth(), readOnly = isLocked, singleLine = true, shape = ROUND,
    textStyle = TextStyle(color = INK, fontSize = size, fontWeight = if (size > 20.sp) FontWeight.SemiBold else FontWeight.Normal),
    placeholder = { Text(hint, fontSize = size, color = SOFT) }, prefix = if (isAmount) ({ Text("₹ ", fontSize = size, color = INK) }) else null,
    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, keyboardType = if (isAmount) KeyboardType.Decimal else KeyboardType.Text),
    colors = OutlinedTextFieldDefaults.colors(unfocusedBorderColor = EDGE))

/** A box that opens a list of choices. */
@Composable
private fun <T> picker(chosen: T, options: List<T>, name: (T) -> String, modifier: Modifier = Modifier, onPick: (T) -> Unit) = Box(modifier) {
    var isOpen by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().clip(ROUND).border(1.dp, EDGE, ROUND).clickable(role = Role.DropdownList) { isOpen = true }.heightIn(min = 56.dp).padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) { label(name(chosen), size = 16.sp) }
    DropdownMenu(isOpen, { isOpen = false }, Modifier.heightIn(max = 360.dp), containerColor = CARD) {
        for (option in options) DropdownMenuItem({ label(name(option), size = 16.sp, isBold = option == chosen) }, { isOpen = false; onPick(option) })
    }
}

/** Opens a calendar. A bill can fall due in its own month or the one after. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun dateField(chosen: LocalDate?, model: ExpenseModel, onPick: (LocalDate?) -> Unit) {
    var isOpen by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().clip(ROUND).border(1.dp, EDGE, ROUND).clickable(role = Role.Button) { isOpen = true }.heightIn(min = 56.dp).padding(horizontal = 14.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
        label(chosen?.shortText() ?: "No due date", size = 16.sp)
        Icon(Icons.MONTH, null, Modifier.size(20.dp), tint = SOFT)
    }
    if (!isOpen) return
    val first = model.month.atDay(1)
    val last = model.month.plusMonths(1).atEndOfMonth()
    // Near the end of a month the next date is most likely in the following one.
    val shown = chosen ?: if (model.month == model.thisMonth) model.today.plusDays(7) else first
    val state = rememberDatePickerState(chosen?.toMillis(), shown.toMillis(), first.year..last.year, selectableDates = object : SelectableDates {
        override fun isSelectableDate(utcTimeMillis: Long) = toDate(utcTimeMillis) in first..last
    })
    val colors = DatePickerDefaults.colors(containerColor = CARD)
    DatePickerDialog({ isOpen = false }, { textButton("Set date") { state.selectedDateMillis?.let { onPick(toDate(it)) }; isOpen = false } },
        dismissButton = { textButton("No due date", SOFT) { onPick(null); isOpen = false } }, colors = colors) {
        DatePicker(state, title = null, headline = null, showModeToggle = false, colors = colors)
    }
}

private fun LocalDate.toMillis() = toEpochDay() * DAY_MILLIS
private fun toDate(millis: Long): LocalDate = LocalDate.ofEpochDay(millis / DAY_MILLIS)

private data class PartText(val id: String, val name: String, val amt: String)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ColumnScope.entryForm(model: ExpenseModel, sheet: Sheet.EntryForm, actions: PhoneActions) {
    val book = model.book
    val old = sheet.entry
    val cats = book.categoriesIn(model.month)
    if (cats.isEmpty()) { head(model, "Add a category first"); mainButton("New category") { model.sheet = Sheet.CategoryForm(null) }; return }
    val recent = remember { book.recentItems(model.month) }
    var catId by remember { mutableStateOf(sheet.catId ?: (cats.find { it.id == "current" } ?: cats[0]).id) }
    var name by remember { mutableStateOf(old?.name.orEmpty()) }
    var amount by remember { mutableStateOf(amountText(old?.amt ?: 0)) }
    var paidTo by remember { mutableStateOf(old?.paidTo.orEmpty()) }
    var dueDate by remember { mutableStateOf(old?.takeIf { it.dueDay > 0 }?.let { dueDate(it, model.month) }) }
    var isPaid by remember { mutableStateOf(old?.paid ?: false) }
    var trackId by remember { mutableStateOf(old?.trackId.orEmpty()) }
    var parts by remember { mutableStateOf(old?.parts.orEmpty().map { PartText(it.id, it.name, amountText(it.amt)) }) }
    var goal by remember { mutableStateOf(amountText(book.goals[old?.trackId] ?: 0)) }
    var hasGoal by remember { mutableStateOf(goal.isNotEmpty()) }
    var error by remember { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    val partsTotal = parts.sumOf { parseAmount(it.amt) ?: 0L }

    fun useRecent(item: RecentItem) {
        name = item.name; amount = amountText(item.amt); paidTo = item.paidTo; catId = item.catId; trackId = item.trackId; parts = emptyList()
        goal = amountText(book.goals[item.trackId] ?: 0); hasGoal = goal.isNotEmpty()
    }
    fun save() {
        val used = parts.filter { it.name.isNotBlank() || it.amt.isNotBlank() }
        if (used.any { it.amt.isNotBlank() && parseAmount(it.amt) == null }) { error = "Enter each part's amount as a number."; return }
        val typed = if (used.isNotEmpty()) used.sumOf { parseAmount(it.amt) ?: 0L } else if (amount.isBlank() && old != null) 0L else parseAmount(amount)
        if (typed == null) { error = "Enter an amount. Use 0 if there is no bill yet."; return }
        if (name.isBlank()) { error = "Write what this expense is for."; return }
        val goalAmount = if (!hasGoal) null else if (goal.isBlank()) 0L else parseAmount(goal)
        if (hasGoal && goalAmount == null) { error = "Enter the goal amount as a number."; return }
        model.saveEntry(catId, Entry(old?.id ?: newId(), trackId, name.trim(), typed, paidTo.trim(), dueDate?.dayOfMonth ?: 0, dueDate?.let { YearMonth.from(it) > model.month } ?: false, isPaid, used.map { Part(it.id, it.name.trim().ifEmpty { "Part" }, parseAmount(it.amt) ?: 0L) }), goalAmount)
        if (dueDate != null && !model.canRemind) actions.allowReminders()
    }
    if (old == null) LaunchedEffect(Unit) { focus.requestFocus() }

    head(model, if (old == null) "Add expense" else "Edit expense")
    body {
        val quick = if (old != null) emptyList() else recent.filter { sheet.catId == null || it.catId == sheet.catId }.take(12)
        if (quick.isNotEmpty()) {
            label("Use a recent one", Modifier.padding(bottom = 4.dp), 14.sp, isBold = true)
            Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
                for (item in quick) Column(Modifier.clip(ROUND).outlined().clickable(role = Role.Button) { useRecent(item) }.heightIn(min = 48.dp).padding(horizontal = 12.dp), Arrangement.Center) { label(item.name, size = 14.sp); soft(money(item.amt)) }
            }
        }
        fieldName(if (parts.isEmpty()) "Amount" else "Amount (adds up from the parts)")
        field(if (parts.isEmpty()) amount else amountText(partsTotal), "0", Modifier.focusRequester(focus), isAmount = true, size = 28.sp, isLocked = parts.isNotEmpty()) { amount = it }
        fieldName("What is it for?")
        field(name, "Groceries") { name = it }
        fieldName("Category")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            for (cat in cats) {
                val isOn = cat.id == catId
                Row(Modifier.clip(ROUND).background(if (isOn) cat.tone.wash(.1f) else CARD).outlined(if (isOn) cat.tone else LINE).selectable(isOn, role = Role.RadioButton) { catId = cat.id }.heightIn(min = 48.dp).padding(horizontal = 12.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) { dot(cat.tone); label(cat.name, size = 14.sp, isBold = isOn) }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(Modifier.weight(1f)) { fieldName("Paid to"); field(paidTo, "HDFC bank") { paidTo = it } }
            Column(Modifier.weight(1f)) { fieldName("Due date"); dateField(dueDate, model) { dueDate = it } }
        }
        if (parts.isNotEmpty()) fieldName("Parts")
        for (part in parts) key(part.id) {
            fun change(next: PartText) { parts = parts.map { if (it.id == part.id) next else it } }
            Row(Modifier.padding(bottom = 6.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
                field(part.name, "Part name", Modifier.weight(1f)) { change(part.copy(name = it)) }
                field(part.amt, "0", Modifier.width(124.dp), isAmount = true) { change(part.copy(amt = it)) }
                iconButton(Icons.CLOSE, "Remove part") { if (parts.size == 1) amount = part.amt; parts = parts.filter { it.id != part.id } }
            }
        }
        Row(Modifier.padding(top = 10.dp), Arrangement.spacedBy(8.dp)) {
            secondButton(if (parts.isEmpty()) "+ Split into parts" else "+ Add a part", Modifier) {
                val first = if (parts.isEmpty() && (parseAmount(amount) ?: 0L) > 0) listOf(PartText(newId(), "Main amount", amount)) else emptyList()
                parts = parts + first + PartText(newId(), "", "")
            }
            if (!hasGoal) secondButton("+ Set a goal", Modifier) { hasGoal = true }
        }
        if (hasGoal) { fieldName("Goal amount to save up"); field(goal, "3,00,000", isAmount = true) { goal = it } }
        Row(Modifier.fillMaxWidth().padding(top = 4.dp).toggleable(isPaid, role = Role.Switch) { isPaid = it }.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
            label("Already paid", Modifier.weight(1f), 14.sp, isBold = true)
            Switch(isPaid, null, colors = SwitchDefaults.colors(checkedTrackColor = PAID))
        }
        if (old != null) {
            secondButton("See yearly history") { model.openItem(old.trackId) }
            secondButton("Delete expense", color = DANGER) { model.deleteEntry(old) }
        }
    }
    errorText(error)
    mainButton("Save", Modifier.padding(top = 6.dp)) { save() }
}

@Composable
private fun ColumnScope.categoryForm(model: ExpenseModel, catId: String?) {
    val old = model.book.categories.find { it.id == catId }
    var name by remember { mutableStateOf(old?.name.orEmpty()) }
    var error by remember { mutableStateOf("") }
    head(model, if (old == null) "New category" else "Edit category")
    fieldName("Category name")
    field(name, "Travel") { name = it }
    errorText(error)
    mainButton("Save", Modifier.padding(top = 10.dp)) {
        val isTaken = model.book.categoriesIn(model.month).any { it.id != catId && it.name.equals(name.trim(), ignoreCase = true) }
        if (name.isBlank()) error = "Give the category a name." else if (isTaken) error = "You already have a category with this name." else model.saveCategory(catId, name.trim())
    }
    if (old != null) {
        secondButton("Set monthly limit") { model.sheet = Sheet.Limits }
        secondButton("Delete from ${model.month.label()} onwards", color = DANGER) { model.deleteCategory(old.id) }
        soft("Earlier months and their yearly totals stay as they are.")
    }
}

@Composable
private fun ColumnScope.copyForm(model: ExpenseModel) {
    val book = model.book
    val target = model.month
    val sources = book.filledMonths().filter { it != target }.reversed()
    if (sources.isEmpty()) return
    var source by remember { mutableStateOf(book.lastFilledBefore(target) ?: sources[0]) }
    var isReplacing by remember { mutableStateOf(false) }
    val here = book.allEntries(target).size
    val plan = book.copyPlan(source, target, isReplacing)
    val entries = plan.flatMap { it.entries }
    val skipped = book.categoriesIn(target).sumOf { book.entriesIn(source, it.id).size } - entries.size
    head(model, "Copy to ${target.label()}")
    body {
        fieldName("Copy from")
        picker(source, sources, { it.label() }) { source = it }
        if (here > 0) {
            fieldName("This month already has ${count(here, "item")}")
            for ((mode, name, detail) in listOf(Triple(false, "Merge", "Keep them and add only what is missing"), Triple(true, "Replace", "Remove them and use the copied list"))) {
                val isOn = mode == isReplacing
                Column(Modifier.padding(bottom = 6.dp).fillMaxWidth().clip(ROUND).background(if (isOn) TINT else CARD).outlined(if (isOn) INK else LINE).selectable(isOn, role = Role.RadioButton) { isReplacing = mode }.padding(14.dp, 10.dp)) { label(name, isBold = true); soft(detail) }
            }
        }
        fieldName("${count(entries.size, "item")} · ${money(entries.total())}" + if (skipped > 0) " · $skipped already here" else "")
        for ((cat, list) in plan) {
            label(cat.name, Modifier.padding(top = 8.dp), 14.sp, isBold = true)
            for (entry in list) Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) { label(entry.name, Modifier.weight(1f), 14.sp); label(money(entry.amt), size = 14.sp) }
        }
        soft("All copied items start as unpaid.", Modifier.padding(vertical = 8.dp))
    }
    mainButton(if (entries.isEmpty()) "Nothing new to copy" else "Copy ${count(entries.size, "item")}", enabled = entries.isNotEmpty()) { model.copyMonth(source, isReplacing) }
}

@Composable
private fun ColumnScope.salaryForm(model: ExpenseModel) {
    var text by remember { mutableStateOf(amountText(model.book.salaryFor(model.month))) }
    var error by remember { mutableStateOf("") }
    head(model, "Monthly salary")
    fieldName("Salary from ${model.month.label()}")
    field(text, "0", isAmount = true, size = 28.sp) { text = it }
    soft("Used for later months too, until you change it.", Modifier.padding(vertical = 8.dp))
    errorText(error)
    mainButton("Save") { val value = if (text.isBlank()) 0L else parseAmount(text); if (value == null) error = "Enter the salary as a number." else model.saveSalary(value) }
}

@Composable
private fun ColumnScope.limitsForm(model: ExpenseModel) {
    val cats = model.book.categoriesIn(model.month)
    var texts by remember { mutableStateOf(cats.associate { it.id to amountText(model.book.limits[it.id] ?: 0) }) }
    var error by remember { mutableStateOf("") }
    head(model, "Category limits")
    body {
        soft("The most you want to spend in a month. Leave empty for no limit.")
        for (cat in cats) {
            fieldName("${cat.name} · ${money(model.book.entriesIn(model.month, cat.id).total())} in ${model.month.shortName()}")
            field(texts[cat.id].orEmpty(), "No limit", isAmount = true) { texts = texts + (cat.id to it) }
        }
    }
    errorText(error)
    mainButton("Save", Modifier.padding(top = 10.dp)) {
        if (texts.values.any { it.isNotBlank() && parseAmount(it) == null }) error = "Enter each limit as a number."
        else model.saveLimits(model.book.limits - texts.keys + texts.mapNotNull { (id, text) -> parseAmount(text)?.takeIf { it > 0 }?.let { id to it } })
    }
}

@Composable
private fun ColumnScope.deleteForm(model: ExpenseModel) {
    val book = model.book
    var month by remember { mutableStateOf<YearMonth?>(null) }
    var catIds by remember { mutableStateOf(emptySet<String>()) }
    var isAsking by remember { mutableStateOf(false) }
    val chosen = month
    val filled = chosen?.let { m -> book.categoriesIn(m).filter { book.entriesIn(m, it.id).isNotEmpty() } }.orEmpty()
    val entries = chosen?.let { m -> catIds.flatMap { book.entriesIn(m, it) } }.orEmpty()
    if (isAsking && chosen != null) {
        head(model, "Delete from ${chosen.label()}?")
        label("This removes ${count(entries.size, "item")} worth ${money(entries.total())}:")
        for (cat in filled.filter { it.id in catIds }) { val list = book.entriesIn(chosen, cat.id); Row(Modifier.fillMaxWidth().padding(vertical = 5.dp)) { label(cat.name, Modifier.weight(1f), 14.sp); label("${list.size} · ${money(list.total())}", size = 14.sp) } }
        soft("Other months stay as they are.", Modifier.padding(vertical = 8.dp))
        mainButton("Keep them") { model.sheet = null }
        secondButton("Delete ${count(entries.size, "item")}", color = DANGER) { model.deleteFrom(chosen, catIds) }
        return
    }
    head(model, "Delete a month")
    body {
        fieldName("Which month?")
        picker(month, book.filledMonths().reversed(), { it?.label() ?: "Choose a month" }) { picked -> month = picked; catIds = picked?.let { m -> book.categoriesIn(m).filter { book.entriesIn(m, it.id).isNotEmpty() }.map { it.id }.toSet() }.orEmpty() }
        if (chosen != null) fieldName("What to delete")
        for (cat in filled) {
            val isOn = cat.id in catIds
            val list = book.entriesIn(chosen!!, cat.id)
            Row(Modifier.fillMaxWidth().lineAbove().toggleable(isOn, role = Role.Checkbox) { catIds = if (it) catIds + cat.id else catIds - cat.id }.heightIn(min = 52.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                tickBox(isOn, DANGER); Column(Modifier.weight(1f)) { label(cat.name); soft(count(list.size, "item")) }; amount(list.total())
            }
        }
    }
    if (chosen != null) mainButton(if (entries.isEmpty()) "Choose what to delete" else "Continue with ${count(entries.size, "item")}", Modifier.padding(top = 10.dp), entries.isNotEmpty()) { isAsking = true }
}

@Composable
private fun ColumnScope.restoreForm(model: ExpenseModel, next: Book) {
    val months = next.filledMonths()
    head(model, "Restore this backup?")
    label("The backup has ${count(months.sumOf { next.allEntries(it).size }, "item")} in ${count(months.size, "month")}. It replaces everything in the app now.", Modifier.padding(bottom = 12.dp))
    mainButton("Keep what I have") { model.sheet = null }
    secondButton("Restore backup", color = DANGER) { model.restore(next) }
}

@Composable
private fun ColumnScope.recoveryCode(model: ExpenseModel, code: String) {
    head(model, "App lock is on", canClose = false)
    label("If you forget your PIN, this code opens the app. Write it down somewhere safe. It is shown only once.")
    label(code.chunked(4).joinToString(" "), Modifier.fillMaxWidth().padding(vertical = 16.dp), 32.sp, isBold = true, align = TextAlign.Center)
    mainButton("I have written it down") { model.sheet = null }
}
