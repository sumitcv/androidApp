package com.local.nammametropulse.data

import android.content.Context
import com.local.nammametropulse.domain.Direction
import com.local.nammametropulse.domain.MetroLine
import java.time.LocalDate

/** Small on-device settings: last direction per line, a "today is a holiday" switch, permission bookkeeping. */
class UserPreferences(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(FILE_NAME, Context.MODE_PRIVATE)

    fun lastDirection(line: MetroLine): Direction? =
        prefs.getString(KEY_DIRECTION_PREFIX + line.name, null)?.let { name -> Direction.values().firstOrNull { it.name == name } }

    fun setLastDirection(line: MetroLine, direction: Direction) {
        prefs.edit().putString(KEY_DIRECTION_PREFIX + line.name, direction.name).apply()
    }

    /** The one day the user marked as a holiday (it only counts for that date, so it resets by itself). */
    fun manualHolidayDates(): Set<LocalDate> =
        prefs.getString(KEY_HOLIDAY_DATE, null)?.let { runCatching { LocalDate.parse(it) }.getOrNull() }?.let { setOf(it) }.orEmpty()

    fun setManualHoliday(date: LocalDate, isHoliday: Boolean) {
        prefs.edit().apply {
            if (isHoliday) putString(KEY_HOLIDAY_DATE, date.toString()) else remove(KEY_HOLIDAY_DATE)
        }.apply()
    }

    var hasRequestedPermissions: Boolean
        get() = prefs.getBoolean(KEY_REQUESTED_PERMISSIONS, false)
        set(value) = prefs.edit().putBoolean(KEY_REQUESTED_PERMISSIONS, value).apply()

    private companion object {
        const val FILE_NAME = "namma_metro_pulse"
        const val KEY_DIRECTION_PREFIX = "direction_"
        const val KEY_HOLIDAY_DATE = "manualHolidayDate"
        const val KEY_REQUESTED_PERMISSIONS = "requestedPermissions"
    }
}
