package com.local.drivetelemetry

import android.content.Context
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * User settings, persisted in SharedPreferences and observable: speed limit, auto start/pause, how the speed alert
 * sounds (beep and/or voice, with a cooldown), and how harsh driving events are detected.
 */
class TripSettings private constructor(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    // ---- speed limit and auto mode (as before) -------------------------------------------------

    private val mutableSpeedLimitKmh = MutableStateFlow(prefs.getInt(KEY_SPEED_LIMIT, DEFAULT_SPEED_LIMIT_KMH))
    val speedLimitKmh: StateFlow<Int> = mutableSpeedLimitKmh.asStateFlow()

    private val mutableIsAutoMode = MutableStateFlow(prefs.getBoolean(KEY_AUTO_MODE, false))
    val isAutoMode: StateFlow<Boolean> = mutableIsAutoMode.asStateFlow()

    /** 0 turns the alert off; otherwise clamped to [MIN_SPEED_LIMIT_KMH]..[MAX_SPEED_LIMIT_KMH]. */
    fun setSpeedLimitKmh(value: Int) {
        val clamped = if (value <= 0) 0 else value.coerceIn(MIN_SPEED_LIMIT_KMH, MAX_SPEED_LIMIT_KMH)
        prefs.edit {
            putInt(KEY_SPEED_LIMIT, clamped)
            if (clamped > 0) putInt(KEY_LAST_LIMIT, clamped)
        }
        mutableSpeedLimitKmh.value = clamped
    }

    /** Steps the limit by [deltaKmh] (-5, -1, +1, +5 on the buttons). */
    fun adjustSpeedLimit(deltaKmh: Int) = setSpeedLimitKmh(SpeedLimitMath.adjust(mutableSpeedLimitKmh.value, deltaKmh))

    /** Switches the alert on at the last limit that was used (or the default), or off. */
    fun setSpeedAlertEnabled(isEnabled: Boolean) {
        if (!isEnabled) {
            setSpeedLimitKmh(0)
        } else {
            setSpeedLimitKmh(prefs.getInt(KEY_LAST_LIMIT, DEFAULT_SPEED_LIMIT_KMH))
        }
    }

    fun setAutoMode(isEnabled: Boolean) {
        prefs.edit { putBoolean(KEY_AUTO_MODE, isEnabled) }
        mutableIsAutoMode.value = isEnabled
    }

    // ---- how the speed alert sounds ------------------------------------------------------------

    private val mutableIsBeepEnabled = MutableStateFlow(prefs.getBoolean(KEY_BEEP, true))
    val isBeepEnabled: StateFlow<Boolean> = mutableIsBeepEnabled.asStateFlow()

    private val mutableIsVoiceEnabled = MutableStateFlow(prefs.getBoolean(KEY_VOICE, false))
    val isVoiceEnabled: StateFlow<Boolean> = mutableIsVoiceEnabled.asStateFlow()

    private val mutableVoiceCooldownSeconds = MutableStateFlow(prefs.getInt(KEY_VOICE_COOLDOWN, DEFAULT_VOICE_COOLDOWN_SECONDS))
    val voiceCooldownSeconds: StateFlow<Int> = mutableVoiceCooldownSeconds.asStateFlow()

    fun setBeepEnabled(isEnabled: Boolean) {
        prefs.edit { putBoolean(KEY_BEEP, isEnabled) }
        mutableIsBeepEnabled.value = isEnabled
    }

    fun setVoiceEnabled(isEnabled: Boolean) {
        prefs.edit { putBoolean(KEY_VOICE, isEnabled) }
        mutableIsVoiceEnabled.value = isEnabled
    }

    fun setVoiceCooldownSeconds(seconds: Int) {
        val clamped = seconds.coerceIn(MIN_VOICE_COOLDOWN_SECONDS, MAX_VOICE_COOLDOWN_SECONDS)
        prefs.edit { putInt(KEY_VOICE_COOLDOWN, clamped) }
        mutableVoiceCooldownSeconds.value = clamped
    }

    // ---- harsh driving events ------------------------------------------------------------------

    private val mutableIsEventDetectionEnabled = MutableStateFlow(prefs.getBoolean(KEY_EVENTS, true))
    val isEventDetectionEnabled: StateFlow<Boolean> = mutableIsEventDetectionEnabled.asStateFlow()

    private val mutableEventSensitivity = MutableStateFlow(
        EventSensitivity.entries.firstOrNull { it.name == prefs.getString(KEY_SENSITIVITY, null) } ?: EventSensitivity.MEDIUM,
    )
    val eventSensitivity: StateFlow<EventSensitivity> = mutableEventSensitivity.asStateFlow()

    private val mutableUseMotionSensor = MutableStateFlow(prefs.getBoolean(KEY_USE_SENSOR, true))
    val useMotionSensor: StateFlow<Boolean> = mutableUseMotionSensor.asStateFlow()

    /** Noise level of the phone and mount in m/s², from the calibration step. 0 means not calibrated. */
    private val mutableSensorNoiseFloor = MutableStateFlow(prefs.getFloat(KEY_NOISE_FLOOR, 0f))
    val sensorNoiseFloor: StateFlow<Float> = mutableSensorNoiseFloor.asStateFlow()

    fun setEventDetectionEnabled(isEnabled: Boolean) {
        prefs.edit { putBoolean(KEY_EVENTS, isEnabled) }
        mutableIsEventDetectionEnabled.value = isEnabled
    }

    fun setEventSensitivity(sensitivity: EventSensitivity) {
        prefs.edit { putString(KEY_SENSITIVITY, sensitivity.name) }
        mutableEventSensitivity.value = sensitivity
    }

    fun setUseMotionSensor(isEnabled: Boolean) {
        prefs.edit { putBoolean(KEY_USE_SENSOR, isEnabled) }
        mutableUseMotionSensor.value = isEnabled
    }

    fun setSensorNoiseFloor(value: Float) {
        val clamped = value.coerceIn(0f, MAX_NOISE_FLOOR)
        prefs.edit { putFloat(KEY_NOISE_FLOOR, clamped) }
        mutableSensorNoiseFloor.value = clamped
    }

    companion object {
        const val DEFAULT_SPEED_LIMIT_KMH = 100
        const val MIN_SPEED_LIMIT_KMH = 20
        const val MAX_SPEED_LIMIT_KMH = 200
        const val SPEED_LIMIT_STEP_KMH = 5

        const val DEFAULT_VOICE_COOLDOWN_SECONDS = 20
        const val MIN_VOICE_COOLDOWN_SECONDS = 5
        const val MAX_VOICE_COOLDOWN_SECONDS = 120
        const val VOICE_COOLDOWN_STEP_SECONDS = 5

        const val MAX_NOISE_FLOOR = 5f

        private const val PREFS_NAME = "tripSettings"
        private const val KEY_SPEED_LIMIT = "speedLimitKmh"
        private const val KEY_LAST_LIMIT = "lastSpeedLimitKmh"
        private const val KEY_AUTO_MODE = "isAutoMode"
        private const val KEY_BEEP = "isBeepEnabled"
        private const val KEY_VOICE = "isVoiceEnabled"
        private const val KEY_VOICE_COOLDOWN = "voiceCooldownSeconds"
        private const val KEY_EVENTS = "isEventDetectionEnabled"
        private const val KEY_SENSITIVITY = "eventSensitivity"
        private const val KEY_USE_SENSOR = "useMotionSensor"
        private const val KEY_NOISE_FLOOR = "sensorNoiseFloor"

        @Volatile private var instance: TripSettings? = null

        fun get(context: Context): TripSettings =
            instance ?: synchronized(this) { instance ?: TripSettings(context).also { instance = it } }
    }
}
