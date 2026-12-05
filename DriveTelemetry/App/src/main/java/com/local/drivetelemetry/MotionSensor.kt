package com.local.drivetelemetry

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.SystemClock
import kotlinx.coroutines.delay

/**
 * The phone's motion sensor, for confirming harsh events. It reads `TYPE_LINEAR_ACCELERATION` (gravity already
 * removed). A phone without that sensor falls back to the plain accelerometer with gravity filtered out here.
 * The strength is the length of the acceleration vector, so it does not matter how the phone is mounted.
 *
 * Use it from the main thread only (its callbacks arrive on the main thread too). It listens only between
 * [start] and [stop], so it costs no battery while no trip is running.
 */
class MotionSensor(context: Context) : SensorEventListener {

    private val manager: SensorManager? = context.applicationContext.getSystemService(SensorManager::class.java)
    private val linearSensor: Sensor? = manager?.getDefaultSensor(Sensor.TYPE_LINEAR_ACCELERATION)
    private val accelerometer: Sensor? = manager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)

    val isAvailable: Boolean get() = linearSensor != null || accelerometer != null

    private val samples = ArrayDeque<Pair<Long, Double>>() // (elapsed ms, strength in m/s²)
    private val gravity = DoubleArray(3)
    private var isListening = false

    fun start() {
        if (isListening) return
        val sensor = linearSensor ?: accelerometer ?: return
        manager?.registerListener(this, sensor, SensorManager.SENSOR_DELAY_GAME)
        isListening = true
    }

    fun stop() {
        if (!isListening) return
        manager?.unregisterListener(this)
        isListening = false
        samples.clear()
        gravity.fill(0.0)
    }

    override fun onSensorChanged(event: SensorEvent) {
        val x = event.values[0].toDouble()
        val y = event.values[1].toDouble()
        val z = event.values[2].toDouble()
        val strength = if (event.sensor.type == Sensor.TYPE_LINEAR_ACCELERATION) {
            MotionMath.magnitude(x, y, z)
        } else {
            // Plain accelerometer: a slow average is gravity, and what is left is the movement.
            gravity[0] = GRAVITY_SMOOTHING * gravity[0] + (1 - GRAVITY_SMOOTHING) * x
            gravity[1] = GRAVITY_SMOOTHING * gravity[1] + (1 - GRAVITY_SMOOTHING) * y
            gravity[2] = GRAVITY_SMOOTHING * gravity[2] + (1 - GRAVITY_SMOOTHING) * z
            MotionMath.magnitude(x - gravity[0], y - gravity[1], z - gravity[2])
        }
        val timeMillis = event.timestamp / 1_000_000L // sensor time uses the same clock as elapsedRealtime
        samples.addLast(timeMillis to strength)
        while (samples.isNotEmpty() && timeMillis - samples.first().first > KEEP_MILLIS) samples.removeFirst()
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    /** The strongest jolt since [sinceElapsedMillis] (the time of the previous GPS fix), or null when there is none. */
    fun peakSince(sinceElapsedMillis: Long): Double? =
        samples.asSequence().filter { it.first >= sinceElapsedMillis }.maxOfOrNull { it.second }

    /**
     * Calibration: listens for [durationMillis] while the car is still and returns the noise level (m/s²) of this phone
     * and mount, or null when there is no sensor or too few readings. Engine vibration and a loose holder show up here.
     */
    suspend fun measureNoiseFloor(durationMillis: Long = CALIBRATION_MILLIS): Double? {
        if (!isAvailable) return null
        val wasListening = isListening
        start()
        val begin = SystemClock.elapsedRealtime()
        delay(durationMillis)
        val readings = samples.filter { it.first >= begin }.map { it.second }
        if (!wasListening) stop()
        return if (readings.size < MIN_CALIBRATION_READINGS) null else MotionMath.rms(readings)
    }

    companion object {
        private const val GRAVITY_SMOOTHING = 0.9
        private const val KEEP_MILLIS = 6_000L
        const val CALIBRATION_MILLIS = 5_000L
        private const val MIN_CALIBRATION_READINGS = 25
    }
}
