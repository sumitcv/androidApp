package com.local.monthlyexpense

import android.app.Notification
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.local.monthlyexpense.Data.BookCodec
import com.local.monthlyexpense.Data.BookStore
import com.local.monthlyexpense.Data.ExcelWriter
import com.local.monthlyexpense.Data.LockResult
import com.local.monthlyexpense.Data.LockStore
import com.local.monthlyexpense.Domain.Entry
import com.local.monthlyexpense.Domain.yearReport
import com.local.monthlyexpense.Reminders.Reminders
import org.json.JSONException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.time.LocalDate

@RunWith(AndroidJUnit4::class)
class PhoneTest {
    private val app get() = ApplicationProvider.getApplicationContext<ExpenseApp>()

    @Test fun backupComesBackTheSame() {
        val book = sampleBook().copyMonth(DEC, JAN, false).copy(salaries = mapOf(DEC to 5_00L), limits = mapOf("loan" to 7_00L), autoCopied = JAN).hideCategory("security", JAN).saveEntry(DEC, "loan", Entry("e9", "", "Next month bill", 9_00, dueDay = 9, isDueNext = true))
        val back = BookCodec.decode(BookCodec.encode(book))
        fun plain(b: com.local.monthlyexpense.Domain.Book) = b.copy(months = b.months.mapValues { (_, box) -> box.filterValues { it.isNotEmpty() }.mapValues { (_, list) -> list.map { e -> e.copy(parts = e.parts.map { it.copy(id = "") }) } } })
        assertEquals(plain(book), plain(back))
        assertThrows(JSONException::class.java) { BookCodec.decode("{\"a\":1}") }
        assertThrows(JSONException::class.java) { BookCodec.decode("junk") }
        val old = BookCodec.decode("""{"categories":[{"id":"c","name":"C"}],"months":{"2026-11":{"c":[{"name":"Rent","amt":5}]},"2026-12":{"c":[{"name":"rent","amt":"6.5","paid":true}]},"bad":{}}}""")
        assertEquals("older files are linked by name", 1, old.months.keys.flatMap { old.allEntries(it) }.map { it.trackId }.distinct().size)
        assertEquals(6_50L, old.total(DEC))
    }

    @Test fun storeKeepsDataAndNeverDropsADamagedFile() {
        val folder = File(app.cacheDir, "Store").apply { deleteRecursively(); mkdirs() }
        assertTrue(BookStore(folder).update { sampleBook() }.get())
        assertEquals(sampleBook().total(DEC), BookStore(folder).book.value.total(DEC))
        File(folder, "Book.json").writeText("{broken")
        assertTrue(BookStore(folder).book.value.months.isEmpty())
        assertEquals("{broken", folder.listFiles()!!.single { it.name.startsWith("Damaged") }.readText())
    }

    @Test fun lockSlowsGuessing() {
        var now = 1_000_000L
        val lock = LockStore(app) { now }
        val code = lock.turnOn("1234")
        repeat(4) { assertEquals(LockResult.Wrong, lock.checkPIN("0000")) }
        assertEquals(LockResult.Wait(30), lock.checkPIN("0000")); assertEquals(LockResult.Wait(30), lock.checkPIN("1234"))
        now += 30_001; assertEquals(LockResult.Right, lock.checkPIN("1234")); assertEquals(LockResult.Right, lock.checkCode(code))
        assertFalse(app.getSharedPreferences("Lock", 0).all.values.any { it.toString().contains(code) || it.toString() == "1234" })
        lock.turnOff(); assertFalse(lock.isOn)
    }

    @Test fun excelFileIsWritten() {
        val book = sampleBook().saveEntry(DEC, "current", Entry("f", "", "=1+1 <&> ₹", 10_00, paid = true))
        File("build/Report.xlsx").outputStream().use { ExcelWriter.write(book.yearReport(2026), it) }
        assertTrue(File("build/Report.xlsx").length() > 1000)
    }

    @Test fun noticeOffersPaidForOneBill() {
        val day = LocalDate.of(2026, 12, 8)
        val one = Reminders.build(app, sampleBook().alerts(day), day)
        assertEquals("Home loan is not paid yet", one.extras.getString(Notification.EXTRA_TITLE)); assertEquals("₹20,000 · 3 days late", one.extras.getString(Notification.EXTRA_TEXT))
        assertEquals("Mark as paid", one.actions.single().title)
        val two = sampleBook().saveEntry(DEC, "loan", Entry("z", "", "Car loan", 5_00, dueDay = 8))
        assertEquals("2 payments not done yet", Reminders.build(app, two.alerts(day), day).extras.getString(Notification.EXTRA_TITLE))
    }
}
