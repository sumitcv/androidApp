package com.local.drivetelemetry

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.location.Location
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Build
import android.os.Looper
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.lifecycleScope
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationAvailability
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Foreground service that owns the GPS stream and the [TelemetryEngine].
 *
 * It runs while a trip is active, and also while Auto mode is on (so it can detect the car
 * starting to move). The UI never talks to the engine directly: it sends intent actions here
 * and observes [TelemetryHub].
 */
class LocationTrackingService : LifecycleService() {

    companion object {
        const val ACTION_START_MONITORING = "com.local.drivetelemetry.action.START_MONITORING"
        const val ACTION_START_TRIP = "com.local.drivetelemetry.action.START_TRIP"
        const val ACTION_PAUSE_TRIP = "com.local.drivetelemetry.action.PAUSE_TRIP"
        const val ACTION_RESUME_TRIP = "com.local.drivetelemetry.action.RESUME_TRIP"
        const val ACTION_STOP_TRIP = "com.local.drivetelemetry.action.STOP_TRIP"
        /** Stops GPS if no trip is running and Auto mode is off (e.g. the app went to background). */
        const val ACTION_STOP_IF_IDLE = "com.local.drivetelemetry.action.STOP_IF_IDLE"

        private const val GPS_INTERVAL_MS = 1000L
        /** No fix for this long: the dashboard says "no GPS" and shows 0 km/h instead of an old speed. */
        private const val SIGNAL_LOST_AFTER_MS = 5_000L
        /** No fix for this long: the GPS request is thrown away and made again (it can silently die). */
        private const val REREGISTER_AFTER_MS = 20_000L
        private const val NOTIFICATION_CHANNEL_ID = "tripTracking"
        private const val NOTIFICATION_ID = 1001
        private const val NOTIFICATION_THROTTLE_MS = 5_000L
        private const val BEEP_REPEAT_MS = 4_000L
        private const val BEEP_DURATION_MS = 250
        private const val PARKING_CHANNEL_ID = "parkingSpot"
        private const val PARKING_NOTIFICATION_ID = 1002
        /** How many parking spots that are not pinned are kept (the newest ones). */
        private const val MAX_UNPINNED_PARKING = 3
        /** A last fix older than this is mentioned in the note of the parking spot. */
        private const val OLD_FIX_NOTE_AFTER_MS = 60_000L
        /** Trips shorter than this (both distance and time) are discarded as accidental starts. */
        private const val MIN_SAVED_DISTANCE_M = 100.0
        private const val MIN_SAVED_SECONDS = 30.0

        fun send(context: Context, action: String) {
            val intent = Intent(context, LocationTrackingService::class.java).setAction(action)
            if (action == ACTION_STOP_IF_IDLE) {
                // Sent as the app leaves the screen: only talk to an already-running service, and use
                // startService so no new foreground start is attempted from the background.
                if (TelemetryHub.isServiceRunning.value) runCatching { context.startService(intent) }
                return
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun hasLocationPermission(context: Context): Boolean =
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
                PackageManager.PERMISSION_GRANTED
    }

    private val engine = TelemetryEngine()
    private lateinit var fusedClient: FusedLocationProviderClient
    private lateinit var settings: TripSettings
    private var toneGenerator: ToneGenerator? = null
    private lateinit var motionSensor: MotionSensor
    private var voiceSpeaker: VoiceAlertSpeaker? = null
    private val detector = DrivingEventDetector()
    private val tripEvents = mutableListOf<DrivingEvent>()
    private var wasTripActive = false
    private var isMotionSensorOn = false
    private var previousFixElapsedMs = 0L
    private var lastLocation: Location? = null
    /** The voice says the alert at most once per this many seconds (a setting), so it never repeats every second. */
    private val voiceCooldown = AlertCooldown { settings.voiceCooldownSeconds.value * 1000L }

    private var isReceivingUpdates = false
    private var registeredAtMs = 0L
    private var lastFixAtMs = 0L
    private var lastReregisterAtMs = 0L
    private var isShuttingDown = false
    private var lastNotificationAtMs = 0L
    private var lastBeepAtMs = 0L
    private var wasOverLimit = false

    private val locationCallback = object : LocationCallback() {
        override fun onLocationResult(result: LocationResult) {
            result.locations.forEach(::onLocation)
        }

        override fun onLocationAvailability(availability: LocationAvailability) {
            // The phone itself says there is no position (GPS off, no sky): do not keep showing the old one.
            if (!availability.isLocationAvailable && engine.currentSnapshot.hasGPSFix) publish(engine.onSignalLost(), forceNotification = false)
        }
    }

    override fun onCreate() {
        super.onCreate()
        fusedClient = LocationServices.getFusedLocationProviderClient(this)
        settings = TripSettings.get(this)
        motionSensor = MotionSensor(this)
        toneGenerator = runCatching { ToneGenerator(AudioManager.STREAM_NOTIFICATION, 90) }.getOrNull()
        createNotificationChannel()
        TelemetryHub.setServiceRunning(true)

        // Keep the engine in sync with settings (StateFlow emits the current value immediately).
        lifecycleScope.launch {
            settings.speedLimitKmh.collect { limit ->
                engine.speedLimitKmh = limit.toDouble()
                TelemetryHub.publish(engine.refresh())
            }
        }
        engine.autoModeEnabled = settings.isAutoMode.value
        // The voice engine is only started while the voice alert is switched on.
        lifecycleScope.launch {
            settings.isVoiceEnabled.collect { isEnabled ->
                if (isEnabled && voiceSpeaker == null) {
                    voiceSpeaker = VoiceAlertSpeaker(this@LocationTrackingService)
                } else if (!isEnabled) {
                    voiceSpeaker?.release()
                    voiceSpeaker = null
                }
            }
        }
        // The motion sensor listens only during a running trip with event detection switched on.
        lifecycleScope.launch {
            combine(settings.isEventDetectionEnabled, settings.useMotionSensor) { events, sensor -> events && sensor }
                .collect { syncMotionSensor(engine.currentSnapshot) }
        }
        // Watchdog: notices when fixes stop arriving, and makes the GPS request again if it has gone quiet.
        lifecycleScope.launch {
            while (true) {
                delay(1_000L)
                checkSignal()
            }
        }
        lifecycleScope.launch {
            // drop(1): react only to later changes, never during creation (before startForeground).
            settings.isAutoMode.drop(1).collect { isAuto ->
                engine.autoModeEnabled = isAuto
                if (!isAuto && !engine.currentSnapshot.isTripActive && !TelemetryHub.isDashboardVisible) shutDown()
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        isShuttingDown = false // a new command can arrive after stopSelf() but before onDestroy()
        // Must enter the foreground quickly after startForegroundService().
        startInForeground()

        if (!hasLocationPermission(this)) {
            shutDown()
            return START_NOT_STICKY
        }

        when (intent?.action) {
            ACTION_START_TRIP -> {
                engine.startTrip()
                trackTripState(engine.currentSnapshot)
            }
            ACTION_PAUSE_TRIP -> {
                engine.pauseTrip()
                trackTripState(engine.currentSnapshot)
            }
            ACTION_RESUME_TRIP -> {
                engine.resumeTrip()
                trackTripState(engine.currentSnapshot)
            }
            ACTION_STOP_TRIP -> {
                finishAndSaveTrip()
                // Keep GPS on if Auto mode needs it or the dashboard is still showing live speed.
                if (!engine.autoModeEnabled && !TelemetryHub.isDashboardVisible) {
                    shutDown()
                    return START_NOT_STICKY
                }
            }
            ACTION_STOP_IF_IDLE -> if (!engine.currentSnapshot.isTripActive && !engine.autoModeEnabled) {
                shutDown()
                return START_NOT_STICKY
            }
            // ACTION_START_MONITORING, or null when the system restarts the service: just keep GPS on.
        }

        ensureLocationUpdates()
        publish(engine.currentSnapshot, forceNotification = true)
        // Not sticky: if the system kills the service and restarts it in the background, it gets no GPS and has lost the
        // trip anyway. Opening the app starts it again properly, from the foreground.
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        isShuttingDown = true
        stopLocationUpdates()
        // Never lose a drive: if the service is killed mid-trip, save what we have.
        finishAndSaveTrip()
        motionSensor.stop()
        isMotionSensorOn = false
        voiceSpeaker?.release()
        voiceSpeaker = null
        toneGenerator?.release()
        toneGenerator = null
        TelemetryHub.setServiceRunning(false)
        super.onDestroy()
    }

    // ---- GPS --------------------------------------------------------------------------------

    @Suppress("MissingPermission") // checked in onStartCommand before calling
    private fun startLocationUpdates() {
        if (isReceivingUpdates) return
        val request = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, GPS_INTERVAL_MS)
            .setMinUpdateIntervalMillis(GPS_INTERVAL_MS)
            .setMaxUpdateDelayMillis(0) // deliver every fix immediately, no batching
            .setWaitForAccurateLocation(false)
            .build()
        fusedClient.requestLocationUpdates(request, locationCallback, Looper.getMainLooper())
        isReceivingUpdates = true
        registeredAtMs = SystemClock.elapsedRealtime()
    }

    /**
     * Starts GPS if it is not on. If it is "on" but nothing has arrived for a while, the old request is replaced: a service
     * that lives for days (Auto mode) can be left holding a request that no longer delivers anything.
     */
    private fun ensureLocationUpdates() {
        if (isReceivingUpdates && millisWithoutFix() >= SIGNAL_LOST_AFTER_MS) stopLocationUpdates()
        startLocationUpdates()
    }

    private fun millisWithoutFix(): Long = SystemClock.elapsedRealtime() - maxOf(lastFixAtMs, registeredAtMs)

    private fun checkSignal() {
        if (!isReceivingUpdates || isShuttingDown) return
        val silentMs = millisWithoutFix()
        if (silentMs >= SIGNAL_LOST_AFTER_MS && engine.currentSnapshot.hasGPSFix) {
            publish(engine.onSignalLost(), forceNotification = false)
        }
        val now = SystemClock.elapsedRealtime()
        if (silentMs >= REREGISTER_AFTER_MS && now - lastReregisterAtMs >= REREGISTER_AFTER_MS) {
            lastReregisterAtMs = now
            stopLocationUpdates()
            if (hasLocationPermission(this)) startLocationUpdates()
        }
    }

    private fun stopLocationUpdates() {
        if (!isReceivingUpdates) return
        fusedClient.removeLocationUpdates(locationCallback)
        isReceivingUpdates = false
    }

    private fun onLocation(location: Location) {
        val previousFixElapsed = previousFixElapsedMs
        previousFixElapsedMs = location.elapsedRealtimeNanos / 1_000_000L
        lastFixAtMs = SystemClock.elapsedRealtime()
        lastLocation = location
        val fix = GPSFix(
            elapsedRealtimeMillis = location.elapsedRealtimeNanos / 1_000_000L,
            latitude = location.latitude,
            longitude = location.longitude,
            speedMps = if (location.hasSpeed()) location.speed else null,
            altitudeMeters = if (location.hasAltitude()) location.altitude else null,
            horizontalAccuracyMeters = if (location.hasAccuracy()) location.accuracy else null,
            bearingDegrees = if (location.hasBearing()) location.bearing else null,
        )
        // The newest position, so the "Save Location" button can store it in one tap.
        TelemetryHub.publishFix(
            LatestFix(
                latitude = location.latitude,
                longitude = location.longitude,
                altitudeMeters = if (location.hasAltitude()) location.altitude else null,
                accuracyMeters = if (location.hasAccuracy()) location.accuracy else null,
                timeMillis = if (location.time > 0) location.time else System.currentTimeMillis(),
            ),
        )
        val snapshot = engine.onFix(fix)
        trackTripState(snapshot)
        detectEvents(fix, snapshot, previousFixElapsed)
        handleSpeedAlert(snapshot)
        publish(snapshot, forceNotification = false)
    }

    // ---- harsh driving events ---------------------------------------------------------------

    /** A new trip starts with an empty event list; the motion sensor follows the trip state. */
    private fun trackTripState(snapshot: TelemetrySnapshot) {
        if (!wasTripActive && snapshot.isTripActive) {
            tripEvents.clear()
            detector.reset()
        }
        wasTripActive = snapshot.isTripActive
        syncMotionSensor(snapshot)
    }

    private fun syncMotionSensor(snapshot: TelemetrySnapshot) {
        val isWanted = snapshot.tripState == TripState.RUNNING && settings.isEventDetectionEnabled.value && settings.useMotionSensor.value
        if (isWanted && !isMotionSensorOn) {
            motionSensor.start()
            isMotionSensorOn = true
        } else if (!isWanted && isMotionSensorOn) {
            motionSensor.stop()
            isMotionSensorOn = false
        }
    }

    private fun detectEvents(fix: GPSFix, snapshot: TelemetrySnapshot, previousFixElapsed: Long) {
        if (snapshot.tripState != TripState.RUNNING || !settings.isEventDetectionEnabled.value) {
            detector.reset()
            return
        }
        detector.sensitivity = settings.eventSensitivity.value
        detector.useSensor = settings.useMotionSensor.value && motionSensor.isAvailable
        detector.sensorNoiseFloor = settings.sensorNoiseFloor.value.toDouble()
        val peak = if (detector.useSensor && previousFixElapsed > 0) motionSensor.peakSince(previousFixElapsed) else null
        tripEvents += detector.onFix(fix, snapshot.liveSpeedKmh, peak, System.currentTimeMillis())
    }

    // ---- trip end ---------------------------------------------------------------------------

    private fun finishAndSaveTrip() {
        val finalSnapshot = engine.stopTrip() ?: return
        val events = tripEvents.toList()
        tripEvents.clear()
        detector.reset()
        trackTripState(engine.currentSnapshot)
        publish(engine.currentSnapshot, forceNotification = true)

        // The car is parked now, even if the trip was too short to keep: remember where.
        saveParkingSpot()

        if (finalSnapshot.distanceMeters < MIN_SAVED_DISTANCE_M && finalSnapshot.elapsedSeconds < MIN_SAVED_SECONDS) return
        val trip = TripEntity.fromSnapshot(finalSnapshot, endTimeMillis = System.currentTimeMillis())
        val database = TripDatabase.get(applicationContext)
        // App-wide scope: the insert must survive this service being destroyed.
        TripDatabase.writeScope.launch {
            val tripId = database.tripDao().insert(trip)
            if (events.isNotEmpty()) database.eventDao().insertAll(events.map { TripEventEntity.from(it, tripId) })
        }
    }

    /** Saves the last GPS position as the parking spot (the newest few that are not pinned are kept). */
    private fun saveParkingSpot() {
        val location = lastLocation ?: return
        val ageMs = SystemClock.elapsedRealtime() - lastFixAtMs
        val note = if (ageMs > OLD_FIX_NOTE_AFTER_MS) {
            "The last GPS position was ${ageMs / 60_000L + 1} min old when the trip ended."
        } else {
            ""
        }
        val spot = SavedSpotEntity(
            kind = SpotKind.PARKING,
            label = "Parking spot",
            note = note,
            latitude = location.latitude,
            longitude = location.longitude,
            altitudeMeters = if (location.hasAltitude()) location.altitude else null,
            accuracyMeters = if (location.hasAccuracy()) location.accuracy else null,
            timestampMillis = if (location.time > 0) location.time else System.currentTimeMillis(),
            isPinned = false,
        )
        val appContext = applicationContext
        val dao = TripDatabase.get(appContext).spotDao()
        TripDatabase.writeScope.launch {
            dao.insert(spot)
            dao.trimUnpinnedParking(MAX_UNPINNED_PARKING)
            TelemetryHub.postMessage("Parking spot saved")
            notifyParkingSaved(appContext)
        }
    }

    private fun notifyParkingSaved(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        val open = PendingIntent.getActivity(
            context, 10,
            Intent(context, MainActivity::class.java)
                .putExtra(MainActivity.EXTRA_OPEN_TAB, MainActivity.TAB_SAVED_SPOTS)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val notification = NotificationCompat.Builder(context, PARKING_CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_menu_mylocation)
            .setContentTitle("Parking spot saved")
            .setContentText("Open the app to see it or to find your car in Google Maps.")
            .setAutoCancel(true)
            .setSilent(true)
            .setContentIntent(open)
            .build()
        manager.notify(PARKING_NOTIFICATION_ID, notification)
    }

    private fun shutDown() {
        isShuttingDown = true
        stopLocationUpdates()
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    // ---- speed alert ------------------------------------------------------------------------

    private fun handleSpeedAlert(snapshot: TelemetrySnapshot) {
        if (!snapshot.isOverSpeedLimit) {
            wasOverLimit = false
            return
        }
        val now = SystemClock.elapsedRealtime()
        var shouldBeep = settings.isBeepEnabled.value

        if (settings.isVoiceEnabled.value) {
            val speaker = voiceSpeaker
            if (speaker != null && speaker.status.value == VoiceStatus.READY) {
                // At most once per cooldown, never every second.
                if (voiceCooldown.tryFire(now)) {
                    speaker.speak(SpeedAlertPhrase.build(snapshot.liveSpeedKmh.roundToInt(), settings.speedLimitKmh.value))
                }
            } else {
                shouldBeep = true // the voice is not ready (or has no offline voice): never leave the driver without an alert
            }
        }

        if (shouldBeep && (!wasOverLimit || now - lastBeepAtMs >= BEEP_REPEAT_MS)) {
            toneGenerator?.startTone(ToneGenerator.TONE_PROP_BEEP, BEEP_DURATION_MS)
            lastBeepAtMs = now
        }
        wasOverLimit = true
    }

    // ---- notification -----------------------------------------------------------------------

    private fun publish(snapshot: TelemetrySnapshot, forceNotification: Boolean) {
        TelemetryHub.publish(snapshot)
        if (isShuttingDown) return // don't re-post the ongoing notification after it was removed
        val now = SystemClock.elapsedRealtime()
        if (forceNotification || now - lastNotificationAtMs >= NOTIFICATION_THROTTLE_MS) {
            lastNotificationAtMs = now
            getSystemService(NotificationManager::class.java)?.notify(NOTIFICATION_ID, buildNotification(snapshot))
        }
    }

    private fun startInForeground() {
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION else 0
        ServiceCompat.startForeground(this, NOTIFICATION_ID, buildNotification(engine.currentSnapshot), type)
    }

    private fun createNotificationChannel() {
        val channel = NotificationChannel(NOTIFICATION_CHANNEL_ID, "Trip tracking", NotificationManager.IMPORTANCE_LOW).apply {
            description = "Shows live speed and distance while a trip is recorded"
            setShowBadge(false)
        }
        getSystemService(NotificationManager::class.java)?.createNotificationChannel(channel)
        val parkingChannel = NotificationChannel(PARKING_CHANNEL_ID, "Parking spot", NotificationManager.IMPORTANCE_LOW).apply {
            description = "Confirms that the parking spot was saved when a trip ends"
            setShowBadge(false)
        }
        getSystemService(NotificationManager::class.java)?.createNotificationChannel(parkingChannel)
    }

    private fun buildNotification(snapshot: TelemetrySnapshot): Notification {
        val title = when (snapshot.tripState) {
            TripState.RUNNING -> "Trip running · ${snapshot.liveSpeedKmh.roundToInt()} km/h"
            TripState.PAUSED -> if (snapshot.isAutoPaused) "Trip auto-paused" else "Trip paused"
            TripState.IDLE -> "Waiting for the car to move (Auto mode)"
        }
        val text = if (snapshot.isTripActive) {
            String.format(Locale.US, "%.1f km · moving %s · avg %.0f km/h",
                snapshot.distanceKm, formatHMS(snapshot.movingSeconds), snapshot.movingAverageKmh)
        } else {
            "GPS is on. A trip starts automatically above ${TelemetryEngine.AUTO_START_KMH.roundToInt()} km/h."
        }
        val openApp = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val builder = NotificationCompat.Builder(this, NOTIFICATION_CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_menu_mylocation)
            .setContentTitle(title)
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_NAVIGATION)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setContentIntent(openApp)

        when (snapshot.tripState) {
            TripState.RUNNING -> builder.addAction(0, "Pause", actionIntent(ACTION_PAUSE_TRIP, 1))
            TripState.PAUSED -> builder.addAction(0, "Resume", actionIntent(ACTION_RESUME_TRIP, 2))
            TripState.IDLE -> builder.addAction(0, "Start trip", actionIntent(ACTION_START_TRIP, 3))
        }
        if (snapshot.isTripActive) builder.addAction(0, "Stop & save", actionIntent(ACTION_STOP_TRIP, 4))
        return builder.build()
    }

    private fun actionIntent(action: String, requestCode: Int): PendingIntent =
        PendingIntent.getService(
            this, requestCode,
            Intent(this, LocationTrackingService::class.java).setAction(action),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
}
