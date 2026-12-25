package com.hydropulse.Data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class HealthLogicTest {
    @Test
    fun waterGoalIsClamped() {
        assertEquals(1800, HealthLogic.waterGoalMl(40.0))
        assertEquals(2310, HealthLogic.waterGoalMl(70.0))
        assertEquals(4000, HealthLogic.waterGoalMl(150.0))
    }

    @Test
    fun bpAndSugarFlags() {
        assertEquals("Normal", HealthLogic.bpFlag(115, 75).label)
        assertEquals("Elevated", HealthLogic.bpFlag(125, 78).label)
        assertEquals("Stage 1", HealthLogic.bpFlag(132, 85).label)
        assertEquals("Stage 2", HealthLogic.bpFlag(145, 92).label)
        assertEquals("Pre-diabetic", HealthLogic.sugarFlag("Fasting", 110).label)
        assertEquals("Elevated", HealthLogic.sugarFlag("Post-Meal (PP)", 160).label)
        assertEquals(Level.ALERT, HealthLogic.sugarFlag("Random", 65).level)
    }

    @Test
    fun emptyReportHasNoVerdict() {
        val report = HealthLogic.buildReport(ProfileEntity(), LocalDate.parse("2026-12-21"), emptyMap(), emptyList(), emptyList(), emptyList(), emptyList(), emptyList())
        assertEquals(Level.NONE, report.verdict)
    }

    @Test
    fun courseDaysAndSlots() {
        val med = MedEntity(name = "X", system = "Allopathy", startDate = "2026-12-01", durationDays = 10, frequency = 2, slotTimes = "09:00,21:00", dose = "1", timingRule = "After food")
        val today = LocalDate.parse("2026-12-05")
        assertEquals(LocalDate.parse("2026-12-10"), HealthLogic.endDate(med))
        assertEquals(DayStatus.MISSED, HealthLogic.dayStatus(med, LocalDate.parse("2026-12-02"), 0, today))
        assertEquals(DayStatus.PARTIAL, HealthLogic.dayStatus(med, LocalDate.parse("2026-12-03"), 1, today))
        assertEquals(DayStatus.DONE, HealthLogic.dayStatus(med, LocalDate.parse("2026-12-04"), 2, today))
        assertEquals(DayStatus.PENDING, HealthLogic.dayStatus(med, today, 0, today))
        assertEquals("08:00,20:00", HealthLogic.normaliseSlots("20:00, 8:00", 2))
        assertNull(HealthLogic.normaliseSlots("08:00", 2))
    }
}
