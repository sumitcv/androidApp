package com.local.drivetelemetry

import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToLong
import kotlin.math.sin
import kotlin.math.sqrt

// ---------------------------------------------------------------------------------------------
// Speed zones
// ---------------------------------------------------------------------------------------------

const val SPEED_BUCKET_COUNT = 11
const val SPEED_BUCKET_WIDTH_KMH = 10.0

val SPEED_BUCKET_LABELS: List<String> = listOf(
    "0 – 10", "10 – 20", "20 – 30", "30 – 40", "40 – 50", "50 – 60",
    "60 – 70", "70 – 80", "80 – 90", "90 – 100", "100+",
)

/** 0–9.99 → 0, 10–19.99 → 1, … 100+ → 10. */
fun speedBucketFor(speedKmh: Double): Int =
    (speedKmh / SPEED_BUCKET_WIDTH_KMH).toInt().coerceIn(0, SPEED_BUCKET_COUNT - 1)

// ---------------------------------------------------------------------------------------------
// Input / output models (no Android types, so the engine is plain-JVM unit-testable)
// ---------------------------------------------------------------------------------------------

/** One GPS fix. Time must be monotonic (use Location.elapsedRealtimeNanos, never wall-clock time). */
data class GPSFix(
    val elapsedRealtimeMillis: Long,
    val latitude: Double,
    val longitude: Double,
    /** Doppler speed from the GPS chip, or null if the fix has none. */
    val speedMps: Float?,
    val altitudeMeters: Double?,
    val horizontalAccuracyMeters: Float?,
    /** Direction of travel in degrees from north, or null if the fix has none (used to spot sharp turns). */
    val bearingDegrees: Float? = null,
)

enum class TripState { IDLE, RUNNING, PAUSED }

/** Immutable picture of the trip, published after every fix and every control action. */
data class TelemetrySnapshot(
    val tripState: TripState = TripState.IDLE,
    val isAutoPaused: Boolean = false,
    val tripStartWallMillis: Long = 0L,

    val liveSpeedKmh: Double = 0.0,
    val altitudeMeters: Double? = null,
    val accuracyMeters: Float? = null,
    val hasGPSFix: Boolean = false,

    val distanceMeters: Double = 0.0,
    val elapsedSeconds: Double = 0.0,
    val movingSeconds: Double = 0.0,
    val idleSeconds: Double = 0.0,
    val maxSpeedKmh: Double = 0.0,
    val minAltitudeMeters: Double? = null,
    val maxAltitudeMeters: Double? = null,

    val bucketSeconds: List<Double> = List(SPEED_BUCKET_COUNT) { 0.0 },
    val currentBucket: Int = 0,

    val speedLimitKmh: Double = 0.0,
    val isOverSpeedLimit: Boolean = false,
) {
    val distanceKm: Double get() = distanceMeters / 1000.0

    /** Total distance ÷ total elapsed (active) time, stops included. */
    val overallAverageKmh: Double
        get() = if (elapsedSeconds > 0) distanceKm / (elapsedSeconds / 3600.0) else 0.0

    /** Total distance ÷ moving time only. */
    val movingAverageKmh: Double
        get() = if (movingSeconds > 0) distanceKm / (movingSeconds / 3600.0) else 0.0

    fun bucketPercent(index: Int): Double =
        if (elapsedSeconds > 0) bucketSeconds[index] / elapsedSeconds * 100.0 else 0.0

    val isTripActive: Boolean get() = tripState != TripState.IDLE
}

// ---------------------------------------------------------------------------------------------
// Engine
// ---------------------------------------------------------------------------------------------

/**
 * Turns a stream of 1 Hz GPS fixes into trip telemetry.
 *
 * Rules:
 *  - Speed below [IDLE_THRESHOLD_KMH] is treated as 0 (GPS jitter while parked).
 *  - The time since the previous fix (delta-time) is credited to the speed zone of the current
 *    speed, and to either moving or idle time. So the zone times always add up to elapsed time.
 *  - Distance is only added while moving and from fixes with good accuracy, so a parked car
 *    does not "drift" kilometres.
 *  - Gaps longer than [MAX_SAMPLE_GAP_SECONDS] (tunnel, GPS lost) still add the straight-line
 *    distance once the signal returns, but the gap time is credited to the last known speed zone.
 *
 * Not thread-safe: call it from one thread (the service's main thread).
 */
class TelemetryEngine(
    private val wallClockMillis: () -> Long = System::currentTimeMillis,
) {
    companion object {
        const val IDLE_THRESHOLD_KMH = 2.0
        const val AUTO_START_KMH = 10.0
        const val AUTO_PAUSE_AFTER_SECONDS = 180.0
        const val MAX_ACCURACY_FOR_DISTANCE_M = 30f
        const val MAX_SAMPLE_GAP_SECONDS = 30.0
        const val MAX_PLAUSIBLE_KMH = 300.0
        private const val MPS_TO_KMH = 3.6
    }

    var autoModeEnabled: Boolean = false
    var speedLimitKmh: Double = 0.0 // 0 = alert off

    private var state = TripState.IDLE
    private var isAutoPaused = false
    private var tripStartWallMillis = 0L

    private var lastFix: GPSFix? = null
    private var lastDistanceAnchor: GPSFix? = null
    private var lastSpeedKmh = 0.0
    private var stationarySeconds = 0.0
    private var isSignalLost = false

    private var distanceMeters = 0.0
    private var elapsedSeconds = 0.0
    private var movingSeconds = 0.0
    private var idleSeconds = 0.0
    private var maxSpeedKmh = 0.0
    private var minAltitude: Double? = null
    private var maxAltitude: Double? = null
    private val bucketSeconds = DoubleArray(SPEED_BUCKET_COUNT)

    private var snapshot = TelemetrySnapshot()
    val currentSnapshot: TelemetrySnapshot get() = snapshot

    // ---- trip controls ----------------------------------------------------------------------

    fun startTrip(): TelemetrySnapshot {
        when (state) {
            TripState.IDLE -> beginTrip()
            TripState.PAUSED -> resumeInternal()
            TripState.RUNNING -> Unit
        }
        return publish()
    }

    fun pauseTrip(): TelemetrySnapshot {
        if (state == TripState.RUNNING) pauseInternal(isAuto = false)
        return publish()
    }

    fun resumeTrip(): TelemetrySnapshot {
        if (state == TripState.PAUSED) resumeInternal()
        return publish()
    }

    /** Ends the trip. Returns the final snapshot to save, or null if no trip was active. */
    fun stopTrip(): TelemetrySnapshot? {
        if (state == TripState.IDLE) return null
        val finalSnapshot = snapshot.copy(tripState = TripState.IDLE, isAutoPaused = false)
        resetAccumulators()
        state = TripState.IDLE
        isAutoPaused = false
        publish()
        return finalSnapshot
    }

    // ---- GPS input --------------------------------------------------------------------------

    fun onFix(fix: GPSFix): TelemetrySnapshot {
        val previous = lastFix
        val deltaSeconds = previous?.let { (fix.elapsedRealtimeMillis - it.elapsedRealtimeMillis) / 1000.0 } ?: 0.0
        if (deltaSeconds < 0) return snapshot // out-of-order fix: ignore
        lastFix = fix
        isSignalLost = false

        val speedKmh = filteredSpeedKmh(fix, previous, deltaSeconds)

        // Auto-start a new trip, or auto-resume an auto-paused one.
        if (autoModeEnabled && speedKmh > AUTO_START_KMH) {
            if (state == TripState.IDLE) beginTrip()
            else if (state == TripState.PAUSED && isAutoPaused) resumeInternal()
        }

        if (state == TripState.RUNNING) {
            if (deltaSeconds > 0) {
                // Long gap: we don't know what happened, assume the last known speed held.
                val zoneSpeed = if (deltaSeconds > MAX_SAMPLE_GAP_SECONDS) lastSpeedKmh else speedKmh
                accumulateTime(deltaSeconds, zoneSpeed)
            }
            updateDistance(fix, speedKmh)
            updateAltitude(fix)
            if (speedKmh > maxSpeedKmh) maxSpeedKmh = speedKmh

            stationarySeconds = if (speedKmh == 0.0) stationarySeconds + deltaSeconds else 0.0
            if (autoModeEnabled && stationarySeconds >= AUTO_PAUSE_AFTER_SECONDS) pauseInternal(isAuto = true)
        } else {
            // Not recording: forget the anchor so distance driven while paused is never added.
            lastDistanceAnchor = null
            stationarySeconds = 0.0
        }

        lastSpeedKmh = speedKmh
        return publish(fix, speedKmh)
    }

    /** Re-publishes after a settings change (e.g. new speed limit) without waiting for a fix. */
    fun refresh(): TelemetrySnapshot = publish()

    /**
     * Called by the service when no fix has arrived for a few seconds. The dashboard then shows "no GPS" and a speed of 0
     * instead of the last value, while the trip keeps its totals. The first new fix brings the signal back, and the
     * gap is credited as before (to the last known speed zone, with the straight-line distance).
     */
    fun onSignalLost(): TelemetrySnapshot {
        isSignalLost = true
        return publish(null, 0.0)
    }

    // ---- internals --------------------------------------------------------------------------

    private fun filteredSpeedKmh(fix: GPSFix, previous: GPSFix?, deltaSeconds: Double): Double {
        val rawKmh = when {
            fix.speedMps != null -> fix.speedMps * MPS_TO_KMH
            previous != null && deltaSeconds > 0 ->
                haversineMeters(previous.latitude, previous.longitude, fix.latitude, fix.longitude) / deltaSeconds * MPS_TO_KMH
            else -> 0.0
        }
        return when {
            rawKmh.isNaN() || rawKmh > MAX_PLAUSIBLE_KMH -> lastSpeedKmh // glitch: keep last good value
            rawKmh < IDLE_THRESHOLD_KMH -> 0.0
            else -> rawKmh
        }
    }

    private fun accumulateTime(deltaSeconds: Double, speedKmh: Double) {
        elapsedSeconds += deltaSeconds
        bucketSeconds[speedBucketFor(speedKmh)] += deltaSeconds
        if (speedKmh > 0.0) movingSeconds += deltaSeconds else idleSeconds += deltaSeconds
    }

    private fun updateDistance(fix: GPSFix, speedKmh: Double) {
        val accuracy = fix.horizontalAccuracyMeters
        if (accuracy != null && accuracy > MAX_ACCURACY_FOR_DISTANCE_M) return // too fuzzy to trust

        val anchor = lastDistanceAnchor
        if (anchor != null && speedKmh > 0.0) {
            val meters = haversineMeters(anchor.latitude, anchor.longitude, fix.latitude, fix.longitude)
            val seconds = (fix.elapsedRealtimeMillis - anchor.elapsedRealtimeMillis) / 1000.0
            val impliedKmh = if (seconds > 0) meters / seconds * MPS_TO_KMH else Double.MAX_VALUE
            if (impliedKmh <= MAX_PLAUSIBLE_KMH) distanceMeters += meters // reject teleport jumps
        }
        // Move the anchor even while stopped, so parked jitter never turns into distance later.
        lastDistanceAnchor = fix
    }

    private fun updateAltitude(fix: GPSFix) {
        val altitude = fix.altitudeMeters ?: return
        minAltitude = minAltitude?.let { min(it, altitude) } ?: altitude
        maxAltitude = maxAltitude?.let { max(it, altitude) } ?: altitude
    }

    private fun beginTrip() {
        resetAccumulators()
        state = TripState.RUNNING
        isAutoPaused = false
        tripStartWallMillis = wallClockMillis()
    }

    private fun pauseInternal(isAuto: Boolean) {
        state = TripState.PAUSED
        isAutoPaused = isAuto
        stationarySeconds = 0.0
        lastDistanceAnchor = null
    }

    private fun resumeInternal() {
        state = TripState.RUNNING
        isAutoPaused = false
        stationarySeconds = 0.0
        lastDistanceAnchor = null
    }

    private fun resetAccumulators() {
        distanceMeters = 0.0
        elapsedSeconds = 0.0
        movingSeconds = 0.0
        idleSeconds = 0.0
        maxSpeedKmh = 0.0
        minAltitude = null
        maxAltitude = null
        bucketSeconds.fill(0.0)
        stationarySeconds = 0.0
        lastDistanceAnchor = null
        tripStartWallMillis = 0L
    }

    private fun publish(fix: GPSFix? = null, speedKmh: Double = snapshot.liveSpeedKmh): TelemetrySnapshot {
        snapshot = TelemetrySnapshot(
            tripState = state,
            isAutoPaused = isAutoPaused,
            tripStartWallMillis = tripStartWallMillis,
            liveSpeedKmh = speedKmh,
            altitudeMeters = fix?.altitudeMeters ?: snapshot.altitudeMeters,
            accuracyMeters = fix?.horizontalAccuracyMeters ?: snapshot.accuracyMeters,
            hasGPSFix = fix != null || (snapshot.hasGPSFix && !isSignalLost),
            distanceMeters = distanceMeters,
            elapsedSeconds = elapsedSeconds,
            movingSeconds = movingSeconds,
            idleSeconds = idleSeconds,
            maxSpeedKmh = maxSpeedKmh,
            minAltitudeMeters = minAltitude,
            maxAltitudeMeters = maxAltitude,
            bucketSeconds = bucketSeconds.toList(),
            currentBucket = speedBucketFor(speedKmh),
            speedLimitKmh = speedLimitKmh,
            isOverSpeedLimit = speedLimitKmh > 0 && speedKmh > speedLimitKmh,
        )
        return snapshot
    }
}

// ---------------------------------------------------------------------------------------------
// Shared state between the foreground service and the UI
// ---------------------------------------------------------------------------------------------

/** Process-wide hub: the service publishes, the UI collects. */
object TelemetryHub {
    private val mutableSnapshot = MutableStateFlow(TelemetrySnapshot())
    val snapshot: StateFlow<TelemetrySnapshot> = mutableSnapshot.asStateFlow()

    private val mutableLatestFix = MutableStateFlow<LatestFix?>(null)

    /** The newest GPS position, so "Save Location" can save it in one tap. */
    val latestFix: StateFlow<LatestFix?> = mutableLatestFix.asStateFlow()

    private val mutableMessages = MutableSharedFlow<String>(extraBufferCapacity = 8)

    /** Short confirmations from the service, such as "Parking spot saved". */
    val messages: SharedFlow<String> = mutableMessages.asSharedFlow()

    private val mutableIsServiceRunning = MutableStateFlow(false)
    val isServiceRunning: StateFlow<Boolean> = mutableIsServiceRunning.asStateFlow()

    /** True while the dashboard is on screen; the service keeps GPS on for live speed then. */
    @Volatile var isDashboardVisible: Boolean = false

    fun publish(value: TelemetrySnapshot) {
        mutableSnapshot.value = value
    }

    fun publishFix(fix: LatestFix) {
        mutableLatestFix.value = fix
    }

    fun postMessage(text: String) {
        mutableMessages.tryEmit(text)
    }

    fun setServiceRunning(isRunning: Boolean) {
        mutableIsServiceRunning.value = isRunning
        if (!isRunning) {
            mutableSnapshot.value = mutableSnapshot.value.copy(hasGPSFix = false, liveSpeedKmh = 0.0)
            mutableLatestFix.value = null
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Helpers
// ---------------------------------------------------------------------------------------------

private const val EARTH_RADIUS_M = 6_371_008.8

/** Great-circle distance in metres. Accurate to well under 0.5% at road-trip scales. */
fun haversineMeters(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
    val dLat = Math.toRadians(lat2 - lat1)
    val dLon = Math.toRadians(lon2 - lon1)
    val a = sin(dLat / 2).let { it * it } +
        cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLon / 2).let { it * it }
    return 2 * EARTH_RADIUS_M * asin(sqrt(a.coerceIn(0.0, 1.0)))
}

/** 3725.4 s → "01:02:05". */
fun formatHMS(seconds: Double): String {
    val total = seconds.coerceAtLeast(0.0).roundToLong()
    return String.format(Locale.US, "%02d:%02d:%02d", total / 3600, (total % 3600) / 60, total % 60)
}
