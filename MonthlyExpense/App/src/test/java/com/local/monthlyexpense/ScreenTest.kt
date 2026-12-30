package com.local.monthlyexpense

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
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
import java.io.File
import java.time.YearMonth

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

    private fun shoot(name: String) {
        rule.waitForIdle()
        rule.runOnUiThread {
            val view = rule.activity.window.decorView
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
