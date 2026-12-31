package com.local.monthlyexpense

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasScrollAction
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.local.monthlyexpense.UI.Look
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.shadows.ShadowDialog
import java.io.File
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale
import com.local.monthlyexpense.Domain.dueDate
import com.local.monthlyexpense.Domain.shortText

@RunWith(AndroidJUnit4::class)
class ScreenTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val app get() = ApplicationProvider.getApplicationContext<ExpenseApp>()
    private val model get() = ViewModelProvider(rule.activity)[ExpenseModel::class.java]
    private val month = YearMonth.now()

    private fun fill() {
        val source = sampleBook()
        app.store.update { source.copy(months = mapOf(month to source.months.getValue(DEC), month.minusMonths(1) to source.months.getValue(DEC)), limits = mapOf("loan" to 15_000_00L)) }.get()
        rule.waitForIdle()
    }

    private fun shoot(name: String, view: View = rule.activity.window.decorView) {
        rule.waitForIdle()
        rule.runOnUiThread {
            val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
            view.draw(Canvas(bitmap))
            File("build/Screens").mkdirs()
            File("build/Screens/$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 90, it) }
        }
    }

    @Test fun addingAnExpenseThroughTheScreen() {
        fill()
        rule.onNodeWithText("Add expense").performClick()
        rule.onNodeWithText("Save").performClick()
        rule.onNodeWithText("Enter an amount. Use 0 if there is no bill yet.").assertExists()
        rule.onAllNodesWithText("0")[0].performTextInput("250")
        rule.onNodeWithText("Save").performClick()
        rule.onNodeWithText("Write what this expense is for.").assertExists()
        rule.onNode(hasText("Groceries") and androidx.compose.ui.test.hasSetTextAction()).performTextInput("Milk")
        rule.onNodeWithText("Save").performClick()
        rule.waitForIdle()
        assertEquals(250_00L, app.store.book.value.entriesIn(month, "current").last().amt)
        rule.onNodeWithText("Undo").performClick()
        rule.waitForIdle()
        assertTrue(app.store.book.value.entriesIn(month, "current").none { it.name == "Milk" })
    }

    @Test fun choosingADueDateInTheCalendar() {
        fill()
        val entry = app.store.book.value.entriesIn(month, "current")[1]
        rule.runOnUiThread { model.sheet = Sheet.EntryForm(entry, "current") }
        rule.onNodeWithText("No due date").performClick()
        rule.waitForIdle()
        shoot("Calendar", ShadowDialog.getLatestDialog().window!!.decorView)
        // The calendar opens on the month that holds the day a week from now.
        val target = LocalDate.now().plusDays(7)
        rule.onNode(hasText(target.dayOfMonth.toString(), substring = false) or hasText(target.format(DateTimeFormatter.ofPattern("EEEE, MMMM d, yyyy", Locale.US)))).performClick()
        rule.onNodeWithText("Set date").performClick()
        rule.onNodeWithText(target.shortText()).assertExists()
        rule.onNodeWithText("Save").performClick()
        rule.waitForIdle()
        val saved = app.store.book.value.find(month, entry.id)!!.entry
        assertEquals(target, dueDate(saved, month))
        assertTrue(app.store.book.value.alerts(LocalDate.now()).none { it.entry.id == entry.id })
    }

    @Test fun salaryOfZeroShowsExpensesNotSalary() {
        fill()
        rule.runOnUiThread { model.saveSalary(1_00_000_00) }
        rule.onNodeWithText("Left after all expenses").assertExists()
        rule.onNodeWithText("₹15,499.50").assertExists()
        rule.runOnUiThread { model.sheet = Sheet.Salary }
        rule.onNode(hasSetTextAction()).performTextReplacement("0")
        rule.onNodeWithText("Save").performClick()
        rule.waitForIdle()
        assertEquals(0L, app.store.book.value.salaryFor(month))
        rule.onNodeWithText("Not set").assertExists()
        rule.onNodeWithText("Total expenses this month").assertExists()
        rule.onNodeWithText("₹84,500.50").assertExists()
        rule.onNodeWithText("₹56,000").assertExists()
        rule.onNodeWithText("₹28,500.50").assertExists()
        shoot("NoSalary")
    }

    @Test fun draggingAnItemToAnotherCategory() {
        fill()
        val before = app.store.book.value
        val loan = before.entriesIn(month, "loan")[0]
        fun row() = rule.onNode(hasText("HDFC bank", substring = true) and hasClickAction())
        // Holding without moving changes nothing and does not open the form.
        row().performTouchInput { down(center); advanceEventTime(800); up() }
        rule.waitForIdle()
        assertEquals(before, app.store.book.value); assertEquals(null, model.sheet)
        row().performTouchInput { down(center); advanceEventTime(800); moveBy(Offset(0f, 60f)) }
        rule.onNodeWithText("Drop Home loan on a category").assertExists()
        val from = row().fetchSemanticsNode().boundsInRoot
        val to = rule.onAllNodesWithText("Security / Insurance", useUnmergedTree = true).fetchSemanticsNodes().last().boundsInRoot.center
        row().performTouchInput { moveTo(to - from.topLeft) }
        rule.onNodeWithText("Drop here").assertExists()
        shoot("Move")
        row().performTouchInput { up() }
        rule.waitForIdle()
        assertEquals(loan, app.store.book.value.entriesIn(month, "security").single())
        rule.onNodeWithText("Home loan moved to Security / Insurance").assertExists()
        rule.onNodeWithText("Undo").performClick()
        rule.waitForIdle()
        assertEquals(before, app.store.book.value)
    }

    @Test fun lockAsksForThePIN() {
        fill()
        fun type(pin: String) { pin.forEach { rule.onNodeWithText("$it").performClick() } }
        rule.onNodeWithText("Settings").performClick()
        rule.onNode(hasScrollAction()).performScrollToNode(hasText("Turn on app lock"))
        rule.onNodeWithText("Turn on app lock").performClick()
        type("2580"); type("2580")
        rule.waitUntil(10_000) { rule.onAllNodesWithText("I have written it down").fetchSemanticsNodes().isNotEmpty() }
        assertTrue(app.lock.isOn)
        app.lock.turnOff()
    }

    @Test fun drawEveryScreen() {
        fill()
        rule.onNodeWithText("2 payments not done yet").assertIsDisplayed()
        for (look in Look.entries) { rule.runOnUiThread { Look.choose(app, look) }; shoot("Month-${look.title}") }
        rule.onNodeWithText("Chart").performClick(); shoot("Chart-Dark blue")
        rule.runOnUiThread { Look.choose(app, Look.LIGHT) }; shoot("Chart")
        rule.onNodeWithText("Year").performClick(); shoot("Year")
        rule.runOnUiThread { model.openItem(app.store.book.value.entriesIn(month, "saving")[0].trackId) }; shoot("Item")
        rule.onNodeWithContentDescription("Back").performClick()
        rule.onNodeWithText("Settings").performClick(); shoot("Settings")
        rule.runOnUiThread { model.openPad(PadMode.CREATE) }; shoot("Lock")
        rule.runOnUiThread { model.closePad(); model.openTab(Screen.MONTH); model.sheet = Sheet.EntryForm(app.store.book.value.entriesIn(month, "current")[1], "current") }
        rule.onNodeWithText("Edit expense").assertExists()
    }
}
