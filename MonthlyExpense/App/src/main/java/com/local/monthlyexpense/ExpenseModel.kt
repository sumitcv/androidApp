package com.local.monthlyexpense

import android.app.Application
import android.net.Uri
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.local.monthlyexpense.Data.BookCodec
import com.local.monthlyexpense.Data.ExcelWriter
import com.local.monthlyexpense.Data.LockResult
import com.local.monthlyexpense.Data.PDFWriter
import com.local.monthlyexpense.Domain.Alert
import com.local.monthlyexpense.Domain.Book
import com.local.monthlyexpense.Domain.Entry
import com.local.monthlyexpense.Domain.count
import com.local.monthlyexpense.Domain.label
import com.local.monthlyexpense.Domain.money
import com.local.monthlyexpense.Domain.needsAlert
import com.local.monthlyexpense.Domain.yearReport
import com.local.monthlyexpense.Reminders.Reminders
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONException
import java.io.IOException
import java.io.OutputStream
import java.time.LocalDate
import java.time.YearMonth

enum class Screen { MONTH, CHART, YEAR, SETTINGS, ITEM }
enum class Filter { ALL, UNPAID, PAID }
enum class PadMode { UNLOCK, RECOVER, CREATE, REPEAT, TURN_OFF }

sealed interface Sheet {
    data class EntryForm(val entry: Entry?, val catId: String?) : Sheet
    data class CategoryForm(val catId: String?) : Sheet
    data object CopyMonth : Sheet
    data object Salary : Sheet
    data object Limits : Sheet
    data object DeleteMonth : Sheet
    data class Restore(val book: Book) : Sheet
    data class RecoveryCode(val code: String) : Sheet
}

data class Message(val text: String, val undo: Book? = null)
data class Pad(val mode: PadMode, val typed: String = "", val error: String = "", val first: String = "", val isBusy: Boolean = false)

class ExpenseModel(app: Application) : AndroidViewModel(app) {
    private val expenseApp = app as ExpenseApp
    private val store = expenseApp.store
    private val lock = expenseApp.lock
    private var messageJob: Job? = null
    private var leftAt = 0L

    var book by mutableStateOf(store.book.value); private set
    var today: LocalDate by mutableStateOf(LocalDate.now()); private set
    val thisMonth: YearMonth get() = YearMonth.from(today)
    var month: YearMonth by mutableStateOf(YearMonth.now()); private set
    var year by mutableStateOf(LocalDate.now().year); private set
    var screen by mutableStateOf(Screen.MONTH); private set
    var itemFrom by mutableStateOf(Screen.YEAR); private set
    var trackId by mutableStateOf(""); private set
    var filter by mutableStateOf(Filter.ALL); private set
    var closed by mutableStateOf(emptySet<String>()); private set
    var hiddenAlerts by mutableStateOf(emptySet<String>()); private set
    var sheet by mutableStateOf<Sheet?>(null)
    var message by mutableStateOf<Message?>(null); private set
    var isLockOn by mutableStateOf(lock.isOn); private set
    var isLocked by mutableStateOf(lock.isOn); private set
    var pad by mutableStateOf(if (lock.isOn) Pad(PadMode.UNLOCK) else null); private set
    var canRemind by mutableStateOf(true); private set

    val openAlerts: List<Alert> get() = book.alerts(today).filterNot { it.entry.id in hiddenAlerts }

    init {
        viewModelScope.launch { store.book.collect { book = it; if (it.alerts(LocalDate.now()).isEmpty()) Reminders.clear(expenseApp) } }
        startMonth()
    }

    // --- Changes

    private fun commit(text: String?, undoTime: Long = UNDO_TIME, change: (Book) -> Book) {
        val before = store.book.value
        val wasOver = before.overLimits(month).map { it.category.id }.toSet()
        val saving = store.update(change)
        book = store.book.value
        val newlyOver = book.overLimits(month).find { it.category.id !in wasOver }
        if (text != null) show(text + (newlyOver?.let { ". ${it.category.name} is ${money(it.by)} over its limit" } ?: ""), before, undoTime)
        viewModelScope.launch {
            if (!withContext(Dispatchers.IO) { saving.get() }) show("Could not save on this phone. Free some space and try again.")
        }
    }

    fun show(text: String, undo: Book? = null, time: Long = UNDO_TIME) {
        messageJob?.cancel()
        message = Message(text, undo)
        messageJob = viewModelScope.launch { delay(time); message = null }
    }

    fun undo() {
        val before = message?.undo ?: return
        message = null
        commit(null) { before }
    }

    private fun startMonth() {
        val current = store.book.value
        if (current.startMonth(thisMonth) == current) return
        val source = current.lastFilledBefore(thisMonth)
        val isFilling = source != null && current.allEntries(thisMonth).isEmpty()
        if (!isFilling) { commit(null) { it.startMonth(thisMonth) }; return }
        // Undo must keep the "already filled" mark, or the list would come straight back.
        commit(null) { it.copy(autoCopied = thisMonth) }
        commit("${thisMonth.label()} filled from ${source!!.label()}", LONG_UNDO) { it.copyMonth(source, thisMonth, replace = false) }
    }

    fun togglePaid(entry: Entry) {
        val cat = book.find(month, entry.id)?.category ?: return
        val isLast = !entry.paid && book.entriesIn(month, cat.id).all { !it.isDue || it.id == entry.id }
        val text = if (entry.paid) "${entry.name} marked unpaid" else if (isLast) "${cat.name}: all paid" else "${entry.name} paid"
        commit(text) { it.setPaid(month, entry.id, !entry.paid) }
    }

    fun payAlert(alert: Alert) = commit("${alert.entry.name} paid") { it.setPaid(alert.month, alert.entry.id, true) }

    /** [goal] is null when the goal box was not shown, so an existing goal stays as it is. */
    fun saveEntry(catId: String, entry: Entry, goal: Long?) {
        val old = book.find(month, entry.id)?.entry
        val hasNewDate = old != null && book.carryDueDate(month, old, entry) != book
        sheet = null
        closed = closed - catId
        commit(if (old == null) "${entry.name} added" else if (hasNewDate) "Saved. Later months get this due date too" else "Changes saved") { current ->
            val saved = (if (old == null) current else current.carryDueDate(month, old, entry).moveEntry(month, entry.id, catId)).saveEntry(month, catId, entry)
            val trackId = saved.entriesIn(month, catId).first { it.id == entry.id }.trackId
            if (goal == null) saved else saved.setGoal(trackId, goal)
        }
    }

    fun moveEntry(entry: Entry, catId: String) {
        val cat = book.categoriesIn(month).find { it.id == catId } ?: return
        closed = closed - catId
        commit("${entry.name} moved to ${cat.name}") { it.moveEntry(month, entry.id, catId) }
    }

    fun deleteEntry(entry: Entry) { sheet = null; commit("Expense deleted") { it.removeEntry(month, entry.id) } }

    fun saveCategory(id: String?, name: String) { sheet = null; commit(if (id == null) "$name added" else "Category renamed") { it.saveCategory(id, name) } }
    fun deleteCategory(id: String) { sheet = null; commit("Category deleted") { it.hideCategory(id, month) } }
    fun saveSalary(amount: Long) { sheet = null; commit("Salary saved") { it.copy(salaries = it.salaries + (month to amount)) } }
    fun saveLimits(limits: Map<String, Long>) { sheet = null; commit("Limits saved") { it.copy(limits = limits) } }
    fun toggleAutoCopy() = commit(if (book.autoCopy) "New months will start empty" else "New months will be filled for you") { it.copy(autoCopy = !it.autoCopy) }

    fun copyMonth(source: YearMonth, replace: Boolean) {
        val number = book.copyPlan(source, month, replace).sumOf { it.entries.size }
        sheet = null
        commit("${count(number, "item")} copied", LONG_UNDO) { it.copyMonth(source, month, replace) }
    }

    fun deleteFrom(from: YearMonth, catIds: Set<String>) {
        val number = catIds.sumOf { book.entriesIn(from, it).size }
        sheet = null
        commit("${count(number, "item")} deleted from ${from.label()}", LONG_UNDO) { it.deleteFrom(from, catIds) }
    }

    fun restore(next: Book) { sheet = null; commit("Backup restored", LONG_UNDO) { next } }

    // --- Files

    fun writeBackup(uri: Uri) = write(uri, "Backup saved") { it.write(BookCodec.encode(book).toByteArray()) }
    fun writeExcel(uri: Uri) = write(uri, "Excel file saved") { ExcelWriter.write(book.yearReport(year), it) }
    fun writePDF(uri: Uri) = write(uri, "PDF saved") { PDFWriter(book.yearReport(year)).write(it) }

    private fun write(uri: Uri, done: String, write: (OutputStream) -> Unit) {
        viewModelScope.launch {
            val isSaved = withContext(Dispatchers.IO) {
                try {
                    expenseApp.contentResolver.openOutputStream(uri, "wt")?.use(write) != null
                } catch (error: IOException) { false } catch (error: SecurityException) { false }
            }
            show(if (isSaved) done else "The file could not be saved. Try another folder.")
        }
    }

    fun readBackup(uri: Uri) {
        viewModelScope.launch {
            val next = withContext(Dispatchers.IO) {
                try {
                    expenseApp.contentResolver.openInputStream(uri)?.use { BookCodec.decode(it.readBytes().decodeToString()) }
                } catch (error: IOException) { null } catch (error: JSONException) { null } catch (error: SecurityException) { null }
            }
            if (next == null) show("This file is not an expense backup. Nothing was changed.") else sheet = Sheet.Restore(next)
        }
    }

    // --- Moving around

    fun openTab(next: Screen) {
        if (next == Screen.YEAR) year = month.year
        if (next == Screen.SETTINGS) month = thisMonth
        screen = next
    }
    fun shiftMonth(by: Long) { month = month.plusMonths(by) }
    fun shiftYear(by: Int) { year += by }
    fun pickYear(next: Int) { year = next }
    fun openMonth(next: YearMonth) { month = next; screen = Screen.MONTH }
    fun openItem(id: String) { itemFrom = if (screen == Screen.YEAR) Screen.YEAR else Screen.MONTH; if (screen != Screen.YEAR) year = month.year; trackId = id; sheet = null; screen = Screen.ITEM }
    fun goBack() { screen = if (screen == Screen.ITEM) itemFrom else Screen.MONTH }
    fun toggle(catId: String) { closed = if (catId in closed) closed - catId else closed + catId }
    fun toggleAll() { val ids = book.categoriesIn(month).map { it.id }.toSet(); closed = if (ids.none { it in closed }) closed + ids else closed - ids }
    fun pickFilter(next: Filter) { filter = next; if (next != Filter.ALL) closed = emptySet() }
    fun matches(entry: Entry) = when (filter) { Filter.ALL -> true; Filter.PAID -> entry.paid; Filter.UNPAID -> entry.isDue }
    fun isAlert(entry: Entry, inMonth: YearMonth = month) = needsAlert(entry, inMonth, today)
    fun hideAlerts() { hiddenAlerts = hiddenAlerts + openAlerts.map { it.entry.id } }
    fun openAlert(alert: Alert) { openMonth(alert.month); sheet = Sheet.EntryForm(alert.entry, book.find(alert.month, alert.entry.id)?.category?.id) }

    // --- Lock

    fun onShown() {
        canRemind = Reminders.isAllowed(expenseApp)
        val now = LocalDate.now()
        if (now != today) {
            if (month == thisMonth) month = YearMonth.from(now)
            today = now
            hiddenAlerts = emptySet()
            startMonth()
        }
        if (isLockOn && !isLocked && leftAt > 0 && SystemClock.elapsedRealtime() - leftAt > LOCK_AFTER) {
            isLocked = true
            sheet = null
            message = null
            pad = Pad(PadMode.UNLOCK)
        }
    }

    fun onHidden() { leftAt = SystemClock.elapsedRealtime() }

    fun openPad(mode: PadMode) { pad = Pad(mode) }
    fun closePad() { if (!isLocked) pad = null else pad = Pad(PadMode.UNLOCK) }
    fun eraseKey() { pad = pad?.let { if (it.isBusy) it else it.copy(typed = it.typed.dropLast(1)) } }

    fun pressKey(digit: Char) {
        val now = pad ?: return
        val size = if (now.mode == PadMode.RECOVER) 8 else 4
        if (now.isBusy || now.typed.length >= size) return
        val next = now.copy(typed = now.typed + digit, error = "")
        pad = next
        if (next.typed.length == size) finishPad(next)
    }

    private fun finishPad(done: Pad) {
        when (done.mode) {
            PadMode.CREATE -> pad = Pad(PadMode.REPEAT, first = done.typed)
            PadMode.REPEAT -> if (done.typed != done.first) pad = Pad(PadMode.CREATE, error = "The two PINs did not match. Try again.") else work(done) {
                val code = withContext(Dispatchers.Default) { lock.turnOn(done.typed) }
                isLockOn = true
                pad = null
                sheet = Sheet.RecoveryCode(code)
            }
            else -> work(done) {
                val result = withContext(Dispatchers.Default) { if (done.mode == PadMode.RECOVER) lock.checkCode(done.typed) else lock.checkPIN(done.typed) }
                when (result) {
                    LockResult.Right -> if (done.mode == PadMode.UNLOCK) unlock() else {
                        lock.turnOff()
                        isLockOn = false
                        unlock()
                        show(if (done.mode == PadMode.RECOVER) "App lock is off. Set a new PIN in Settings." else "App lock is off")
                    }
                    LockResult.Wrong -> pad = Pad(done.mode, error = if (done.mode == PadMode.RECOVER) "That code is not right." else "That PIN is not right.")
                    is LockResult.Wait -> pad = Pad(done.mode, error = "Too many wrong tries. Wait ${result.seconds} seconds.")
                }
            }
        }
    }

    private fun work(done: Pad, block: suspend () -> Unit) { pad = done.copy(isBusy = true); viewModelScope.launch { block() } }
    fun unlock() { isLocked = false; pad = null; leftAt = 0 }

    private companion object {
        const val UNDO_TIME = 6_000L
        const val LONG_UNDO = 15_000L
        const val LOCK_AFTER = 60_000L
    }
}
