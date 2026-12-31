package com.local.monthlyexpense

import com.local.monthlyexpense.Domain.Book
import com.local.monthlyexpense.Domain.Entry
import com.local.monthlyexpense.Domain.Part
import com.local.monthlyexpense.Domain.dueDate
import com.local.monthlyexpense.Domain.dueText
import com.local.monthlyexpense.Domain.money
import com.local.monthlyexpense.Domain.parseAmount
import com.local.monthlyexpense.Domain.yearReport
import com.local.monthlyexpense.Reminders.Reminders
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth

val DEC: YearMonth = YearMonth.of(2026, 12)
val JAN: YearMonth = YearMonth.of(2027, 1)

fun sampleBook() = Book()
    .saveEntry(DEC, "loan", Entry("e1", "", "Home loan", 20_000_00, "HDFC bank", 5))
    .saveEntry(DEC, "loan", Entry("e2", "", "Credit card", 0))
    .saveEntry(DEC, "current", Entry("e3", "", "Cook", 6_000_00, paid = true))
    .saveEntry(DEC, "current", Entry("e4", "", "Groceries", 8_500_50, "D-Mart", parts = listOf(Part("p1", "Shop", 8_000_00), Part("p2", "Market", 500_50))))
    .saveEntry(DEC, "saving", Entry("e5", "", "Bike", 50_000_00, paid = true))
    .let { it.setGoal(it.entriesIn(DEC, "saving")[0].trackId, 3_00_000_00) }

class BookTest {
    private val book = sampleBook()
    private fun track(name: String) = book.allEntries(DEC).first { it.name == name }.trackId

    @Test fun moneyUsesIndianGrouping() {
        assertEquals("₹0", money(0)); assertEquals("₹999", money(999_00)); assertEquals("₹1,000", money(1_000_00))
        assertEquals("₹2,50,963", money(2_50_963_00)); assertEquals("₹1,23,45,678.05", money(1_23_45_678_05)); assertEquals("−₹5,000", money(-5_000_00))
    }

    @Test fun amountsAreReadSafely() {
        assertEquals(1_23_456_70L, parseAmount("₹ 1,23,456.7")); assertEquals(0L, parseAmount("0"))
        for (bad in listOf("", "abc", "-5", "1.2.3", "9999999999999999")) assertNull(bad, parseAmount(bad))
    }

    @Test fun copyKeepsDetailsAndStartsUnpaid() {
        val next = book.copyMonth(DEC, JAN, replace = false)
        assertEquals(book.total(DEC), next.total(JAN)); assertTrue(next.allEntries(JAN).none { it.paid })
        val old = book.allEntries(DEC); val new = next.allEntries(JAN)
        assertEquals(old.map { it.trackId }, new.map { it.trackId }); assertTrue(new.none { n -> old.any { it.id == n.id } })
        assertEquals(listOf("Shop", "Market"), new.first { it.name == "Groceries" }.parts.map { it.name })
        assertNotEquals("p1", new.first { it.name == "Groceries" }.parts[0].id)
    }

    @Test fun mergeSkipsWhatIsThereAndReplaceDoesNot() {
        val started = book.saveEntry(JAN, "current", Entry("n1", "", "cook", 7_000_00))
        assertEquals(4, started.copyPlan(DEC, JAN, false).sumOf { it.entries.size })
        assertEquals(7_000_00L, started.copyMonth(DEC, JAN, false).entriesIn(JAN, "current").first().amt)
        val replaced = started.copyMonth(DEC, JAN, true)
        assertEquals(5, replaced.allEntries(JAN).size); assertEquals(6_000_00L, replaced.entriesIn(JAN, "current").first { it.name == "Cook" }.amt)
    }

    @Test fun newMonthFillsOnlyOnce() {
        val filled = book.startMonth(JAN)
        assertEquals(5, filled.allEntries(JAN).size)
        val emptied = filled.deleteFrom(JAN, filled.categories.map { it.id }.toSet())
        assertEquals(0, emptied.startMonth(JAN).allEntries(JAN).size)
        assertEquals(0, book.copy(autoCopy = false).startMonth(JAN).allEntries(JAN).size)
        assertEquals(book.allEntries(DEC), book.startMonth(DEC).allEntries(DEC))
    }

    @Test fun historyFollowsAnItemAcrossYearsAndRenames() {
        val next = book.copyMonth(DEC, JAN, false)
        val cook = next.entriesIn(JAN, "current").first { it.name == "Cook" }
        val renamed = next.saveEntry(JAN, "current", cook.copy(name = "Cook aunty", paid = true))
        assertEquals(12_000_00L, renamed.trackPaid(track("Cook"))); assertEquals(6_000_00L, renamed.yearReport(2027).paid)
        assertEquals(56_000_00L, renamed.yearReport(2026).paid)
        assertEquals("a new entry with the same name joins it", track("Cook"), book.saveEntry(JAN, "current", Entry("x", "", "COOK", 1)).allEntries(JAN)[0].trackId)
    }

    @Test fun movingToAnotherCategoryKeepsOneEntry() {
        val moved = book.saveEntry(DEC, "current", book.entriesIn(DEC, "loan")[0])
        assertEquals(book.total(DEC), moved.total(DEC)); assertEquals(1, moved.entriesIn(DEC, "loan").size); assertEquals(3, moved.entriesIn(DEC, "current").size)
    }

    @Test fun alertsCoverLateAndTodayOnly() {
        assertTrue(book.alerts(LocalDate.of(2026, 12, 4)).isEmpty())
        val today = book.alerts(LocalDate.of(2026, 12, 5)); assertEquals(1, today.size); assertEquals(0, today[0].daysLeft)
        val late = book.alerts(LocalDate.of(2027, 1, 2)); assertEquals("28 days late", dueText(late[0].entry, late[0].month, LocalDate.of(2027, 1, 2)))
        assertTrue(book.setPaid(DEC, "e1", true).alerts(LocalDate.of(2027, 1, 2)).isEmpty())
        assertFalse("a bill of 0 is never due", book.saveEntry(DEC, "loan", Entry("e2", "", "Credit card", 0, dueDay = 1)).alerts(LocalDate.of(2026, 12, 4)).isNotEmpty())
        assertEquals(LocalDate.of(2027, 2, 28), dueDate(Entry("a", "a", "a", 1, dueDay = 31), YearMonth.of(2027, 2)))
    }

    @Test fun billCanFallDueInTheNextMonth() {
        val loan = book.entriesIn(DEC, "loan")[0]
        val moved = loan.copy(dueDay = 9, isDueNext = true)
        val next = book.saveEntry(DEC, "loan", moved)
        val lastDay = LocalDate.of(2026, 12, 31)
        assertTrue(next.alerts(lastDay).isEmpty()); assertEquals("Due 9 Jan", dueText(moved, DEC, lastDay))
        assertTrue(next.alerts(LocalDate.of(2027, 1, 8)).isEmpty())
        assertEquals("Due today", dueText(moved, DEC, LocalDate.of(2027, 1, 9))); assertEquals(1, next.alerts(LocalDate.of(2027, 1, 9)).size)
        assertEquals(LocalDate.of(2027, 2, 9), dueDate(next.copyMonth(DEC, JAN, false).entriesIn(JAN, "loan")[0], JAN))
    }

    @Test fun newDueDateReachesLaterMonths() {
        val both = book.copyMonth(DEC, JAN, false)
        val loan = both.entriesIn(DEC, "loan")[0]
        val moved = loan.copy(dueDay = 9, isDueNext = true)
        assertEquals(9 to true, both.carryDueDate(DEC, loan, moved).entriesIn(JAN, "loan")[0].let { it.dueDay to it.isDueNext })
        val own = both.saveEntry(JAN, "loan", both.entriesIn(JAN, "loan")[0].copy(dueDay = 20))
        assertEquals("a date set by hand stays", 20, own.carryDueDate(DEC, loan, moved).entriesIn(JAN, "loan")[0].dueDay)
        assertEquals("earlier months stay", 5, both.carryDueDate(JAN, both.entriesIn(JAN, "loan")[0], moved).entriesIn(DEC, "loan")[0].dueDay)
    }

    @Test fun movingAnItemKeepsItWholeAndLeavesThePastAlone() {
        val both = book.copyMonth(DEC, JAN, false).saveCategory(null, "Investment")
        val target = both.categories.last().id
        val bike = both.entriesIn(DEC, "saving")[0]
        val moved = both.moveEntry(DEC, bike.id, target)
        assertEquals(listOf(bike), moved.entriesIn(DEC, target)); assertTrue(moved.entriesIn(DEC, "saving").isEmpty())
        assertEquals("later months follow", "Bike", moved.entriesIn(JAN, target).single().name)
        assertEquals(both.total(DEC) to both.total(JAN), moved.total(DEC) to moved.total(JAN))
        assertEquals("goal and history stay", 50_000_00L, moved.trackPaid(bike.trackId)); assertEquals(both.goals, moved.goals)
        val later = both.moveEntry(JAN, both.entriesIn(JAN, "saving")[0].id, target)
        assertEquals("earlier months stay", listOf(bike), later.entriesIn(DEC, "saving"))
        assertTrue("a merge does not bring it back twice", later.copyPlan(DEC, JAN, false).isEmpty())
        assertEquals(both, both.moveEntry(DEC, bike.id, "saving")); assertEquals(both, both.moveEntry(DEC, "missing", target))
    }

    @Test fun hiddenCategoryKeepsItsPast() {
        val hidden = book.copyMonth(DEC, JAN, false).hideCategory("saving", JAN)
        assertEquals(50_000_00L, hidden.total(DEC) - hidden.total(JAN)); assertEquals(50_000_00L, hidden.yearReport(2026).rows.first { it.name == "Bike" }.total)
    }

    @Test fun salaryAndLimits() {
        val set = book.copy(salaries = mapOf(DEC to 1_00_000_00L), limits = mapOf("loan" to 15_000_00L, "current" to 90_000_00L))
        assertEquals(1_00_000_00L, set.salaryFor(JAN)); assertEquals(0L, set.salaryFor(DEC.minusMonths(1)))
        assertEquals(listOf(5_000_00L), set.overLimits(DEC).map { it.by })
    }

    @Test fun nextCheckIsNineInTheMorning() {
        assertEquals(LocalDateTime.of(2026, 12, 31, 9, 0), Reminders.nextCheck(LocalDateTime.of(2026, 12, 31, 8, 59)))
        assertEquals(LocalDateTime.of(2027, 1, 1, 9, 0), Reminders.nextCheck(LocalDateTime.of(2026, 12, 31, 9, 0)))
    }
}
