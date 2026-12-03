package com.local.drivetelemetry

import android.content.Context
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** User settings (speed limit, auto start/pause), persisted in SharedPreferences and observable. */
class TripSettings private constructor(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val mutableSpeedLimitKmh = MutableStateFlow(prefs.getInt(KEY_SPEED_LIMIT, DEFAULT_SPEED_LIMIT_KMH))
    val speedLimitKmh: StateFlow<Int> = mutableSpeedLimitKmh.asStateFlow()

    private val mutableIsAutoMode = MutableStateFlow(prefs.getBoolean(KEY_AUTO_MODE, false))
    val isAutoMode: StateFlow<Boolean> = mutableIsAutoMode.asStateFlow()

    /** 0 turns the alert off; otherwise clamped to [MIN_SPEED_LIMIT_KMH]..[MAX_SPEED_LIMIT_KMH]. */
    fun setSpeedLimitKmh(value: Int) {
        val clamped = if (value <= 0) 0 else value.coerceIn(MIN_SPEED_LIMIT_KMH, MAX_SPEED_LIMIT_KMH)
        prefs.edit { putInt(KEY_SPEED_LIMIT, clamped) }
        mutableSpeedLimitKmh.value = clamped
    }

    fun setAutoMode(isEnabled: Boolean) {
        prefs.edit { putBoolean(KEY_AUTO_MODE, isEnabled) }
        mutableIsAutoMode.value = isEnabled
    }

    companion object {
        const val DEFAULT_SPEED_LIMIT_KMH = 100
        const val MIN_SPEED_LIMIT_KMH = 20
        const val MAX_SPEED_LIMIT_KMH = 200
        const val SPEED_LIMIT_STEP_KMH = 5
        private const val PREFS_NAME = "tripSettings"
        private const val KEY_SPEED_LIMIT = "speedLimitKmh"
        private const val KEY_AUTO_MODE = "isAutoMode"

        @Volatile private var instance: TripSettings? = null

        fun get(context: Context): TripSettings =
            instance ?: synchronized(this) { instance ?: TripSettings(context).also { instance = it } }
    }
}
