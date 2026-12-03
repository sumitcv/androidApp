package com.local.nammametropulse.domain

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.MonthDay

enum class DayType { WEEKDAY_SATURDAY, SUNDAY_HOLIDAY }

/**
 * Decides which timetable a date uses. Sundays and fixed-date public holidays are automatic;
 * movable holidays (Diwali, Ugadi, Eid …) cannot be known offline, so the user can mark a day
 * as a holiday by hand in the app.
 */
object ServiceCalendar {

    /** Republic Day, Labour Day, Independence Day, Gandhi Jayanti, Kannada Rajyotsava, Christmas. */
    private val FIXED_HOLIDAYS = setOf(
        MonthDay.of(1, 26),
        MonthDay.of(5, 1),
        MonthDay.of(8, 15),
        MonthDay.of(10, 2),
        MonthDay.of(11, 1),
        MonthDay.of(12, 25),
    )

    fun isFixedHoliday(date: LocalDate): Boolean = MonthDay.from(date) in FIXED_HOLIDAYS

    fun isSundayOrHoliday(date: LocalDate, manualHolidays: Set<LocalDate> = emptySet()): Boolean =
        date.dayOfWeek == DayOfWeek.SUNDAY || isFixedHoliday(date) || date in manualHolidays

    fun dayTypeOf(isSundayOrHoliday: Boolean): DayType =
        if (isSundayOrHoliday) DayType.SUNDAY_HOLIDAY else DayType.WEEKDAY_SATURDAY
}
