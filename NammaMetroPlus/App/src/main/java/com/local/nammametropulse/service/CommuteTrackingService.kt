package com.local.nammametropulse.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.local.nammametropulse.MainActivity
import com.local.nammametropulse.R
import com.local.nammametropulse.data.DataStoreSettingsRepository
import com.local.nammametropulse.data.FusedLocationRepository
import com.local.nammametropulse.data.MetroGraphRepository
import com.local.nammametropulse.data.RoomCommuteRepository
import com.local.nammametropulse.data.RoomWalletRepository
import com.local.nammametropulse.data.TimetableSyncService
import com.local.nammametropulse.data.UserPreferences
import com.local.nammametropulse.data.androidDistanceMeters
import com.local.nammametropulse.domain.AppSettings
import com.local.nammametropulse.domain.BENGALURU_ZONE
import com.local.nammametropulse.domain.CardRules
import com.local.nammametropulse.domain.CaughtVerifier
import com.local.nammametropulse.domain.CommuteAttempt
import com.local.nammametropulse.domain.CommuteRepository
import com.local.nammametropulse.domain.Direction
import com.local.nammametropulse.domain.FareCalculator
import com.local.nammametropulse.domain.JourneyTimeline
import com.local.nammametropulse.domain.JourneyProgressCalculator
import com.local.nammametropulse.domain.JourneyResync
import com.local.nammametropulse.domain.LocationRepository
import com.local.nammametropulse.domain.MetroLine
import com.local.nammametropulse.domain.MetroNetwork
import com.local.nammametropulse.domain.LineStop
import com.local.nammametropulse.domain.MetroStation
import com.local.nammametropulse.domain.RouteEtaEngine
import com.local.nammametropulse.domain.ScheduleCalculator
import com.local.nammametropulse.domain.ServiceCalendar
import com.local.nammametropulse.domain.ServicePhase
import com.local.nammametropulse.domain.SettingsRepository
import com.local.nammametropulse.domain.SpeedTracker
import com.local.nammametropulse.domain.TravelSpeed
import com.local.nammametropulse.domain.StationOffsets
import com.local.nammametropulse.domain.StopKind
import com.local.nammametropulse.domain.StopState
import com.local.nammametropulse.domain.TrainArrival
import com.local.nammametropulse.domain.TripPlanner
import com.local.nammametropulse.domain.UserLocation
import com.local.nammametropulse.domain.WalletRepository
import com.local.nammametropulse.domain.VerificationResult
import com.local.nammametropulse.domain.destination
import com.local.nammametropulse.domain.hint
import com.local.nammametropulse.domain.title
import com.local.nammametropulse.util.formatClock
import com.local.nammametropulse.util.formatCountdown
import com.local.nammametropulse.util.formatOffset
import com.local.nammametropulse.util.lineColorArgb
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.time.Duration
import java.time.ZonedDateTime
import kotlin.math.ceil

/**
 * Foreground service behind the whole commute:
 *
 *  1. PRE_BOARDING: counts down to the train the commuter should aim for (using the user's switch threshold),
 *     asks for arrival feedback and records "Caught the Train" / "Missed It" with GPS verification.
 *  2. SELECT_DESTINATION: waits for the destination after "Caught the Train".
 *  3. ON_BOARD: runs the live station timeline. Times follow the timetable; GPS fixes re-align them, and when GPS
 *     disappears (tunnels) the timeline simply keeps going on the timetable until GPS returns.
 *
 * It publishes its state once a second through [CommuteController] and keeps an ongoing notification for the lock screen.
 */
class CommuteTrackingService : Service() {

    companion object {
        const val ACTION_START = "com.local.nammametropulse.action.START"
        const val ACTION_STOP = "com.local.nammametropulse.action.STOP"
        const val ACTION_FEEDBACK = "com.local.nammametropulse.action.FEEDBACK"
        const val ACTION_CAUGHT = "com.local.nammametropulse.action.CAUGHT"
        const val ACTION_MISSED = "com.local.nammametropulse.action.MISSED"
        const val ACTION_NUDGE = "com.local.nammametropulse.action.NUDGE"
        const val ACTION_RESET_OFFSET = "com.local.nammametropulse.action.RESET_OFFSET"
        const val ACTION_SAVE_OFFSET = "com.local.nammametropulse.action.SAVE_OFFSET"
        const val ACTION_LOCK = "com.local.nammametropulse.action.LOCK"
        const val ACTION_SWITCH_NEXT = "com.local.nammametropulse.action.SWITCH_NEXT"
        const val ACTION_DESTINATION = "com.local.nammametropulse.action.DESTINATION"
        const val ACTION_SKIP_DESTINATION = "com.local.nammametropulse.action.SKIP_DESTINATION"

        const val EXTRA_REACHED = "reached"
        const val EXTRA_LOCKED = "locked"
        const val EXTRA_DELTA = "delta"
        private const val EXTRA_OFFSET = "offset"
        const val EXTRA_DESTINATION = "destination"
        private const val EXTRA_STATION = "station"
        private const val EXTRA_LINE = "line"
        private const val EXTRA_DIRECTION = "direction"
        private const val EXTRA_DISTANCE = "distance"
        private const val EXTRA_PLANNED = "planned"

        private const val CHANNEL_ID = "metroCommute"
        private const val ALERT_CHANNEL_ID = "metroInterchangeAlert"
        private const val NOTIFICATION_ID = 4301
        private const val ALERT_NOTIFICATION_ID = 4302
        private const val ARRIVED_NOTIFICATION_ID = 4303
        private const val LOCATION_INTERVAL_MS = 3_000L
        private const val TRACK_SIZE = 20

        private const val MAX_PRE_BOARDING_MILLIS = 3 * 60 * 60 * 1000L
        private const val MAX_AFTER_TIMER_SECONDS = 10 * 60L
        private const val DESTINATION_WAIT_SECONDS = 10 * 60L
        private const val STATION_ZONE_METERS = 80.0
        private const val GPS_LOST_AFTER_MILLIS = 20_000L
        private const val MAX_JOURNEY_AGE_MILLIS = 4 * 60 * 60 * 1000L

        /** Outlives the service, so a fare is still written after the trip ends and the service has stopped. */
        private val chargeScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

        fun startIntent(context: Context, request: CountdownRequest): Intent =
            Intent(context, CommuteTrackingService::class.java)
                .setAction(ACTION_START)
                .putExtra(EXTRA_STATION, request.stationCode)
                .putExtra(EXTRA_LINE, request.line.name)
                .putExtra(EXTRA_DIRECTION, request.direction.name)
                .putExtra(EXTRA_DISTANCE, request.initialDistanceMeters ?: Double.NaN)
                .putExtra(EXTRA_PLANNED, request.plannedDestinationCode)
                .putExtra(EXTRA_OFFSET, request.initialOffsetSeconds)

        fun stopIntent(context: Context): Intent =
            Intent(context, CommuteTrackingService::class.java).setAction(ACTION_STOP)
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var tickJob: Job? = null
    private var locationJob: Job? = null

    private lateinit var network: MetroNetwork
    private lateinit var planner: TripPlanner
    private lateinit var routeEngine: RouteEtaEngine
    private lateinit var verifier: CaughtVerifier
    private lateinit var notificationManager: NotificationManager
    private lateinit var powerManager: PowerManager
    private lateinit var locationRepository: LocationRepository
    private lateinit var commuteRepository: CommuteRepository
    private lateinit var settingsRepository: SettingsRepository
    private lateinit var preferences: UserPreferences
    private lateinit var dataService: TimetableSyncService
    private lateinit var walletRepository: WalletRepository

    private var settings = AppSettings()
    private var state = CommuteState()
    private var messageCounter = 0L

    // GPS
    private val track = ArrayDeque<UserLocation>()
    private var lastFixWallMillis = 0L
    private var lastFixAccuracy = Float.MAX_VALUE

    // pre-boarding session
    private var request: CountdownRequest? = null
    private var station: MetroStation? = null
    private var distanceMeters: Double? = null
    private var startedAtMillis = 0L
    private var lockedTarget: TrainArrival? = null
    private var minTargetTime: ZonedDateTime? = null
    private var isTimerEnded = false
    private var feedbackAnswer: Boolean? = null
    private var isLocked = false
    private var offsetSeconds = 0
    private var savedOffsetSeconds = 0
    private val speedTracker = SpeedTracker()

    // boarding and journey
    private var attemptId = 0L
    private var boarding: BoardingState? = null
    private var boardingSinceMillis = 0L
    private var journeyTimeline: com.local.nammametropulse.domain.JourneyTimeline? = null
    private var shiftSeconds = 0L
    private var hasAlertedInterchange = false

    override fun onCreate() {
        super.onCreate()
        preferences = UserPreferences(this)
        network = MetroGraphRepository().network
        dataService = TimetableSyncService.get(this)
        val calculator = ScheduleCalculator(
            network,
            { date -> ServiceCalendar.isSundayOrHoliday(date, preferences.manualHolidayDates()) },
            timetable = { dataService.timetable() },
        )
        planner = TripPlanner(calculator, network)
        routeEngine = RouteEtaEngine(network, calculator)
        verifier = CaughtVerifier(::androidDistanceMeters)
        notificationManager = getSystemService(NotificationManager::class.java)
        powerManager = getSystemService(PowerManager::class.java)
        locationRepository = FusedLocationRepository(this)
        commuteRepository = RoomCommuteRepository(this)
        settingsRepository = DataStoreSettingsRepository(this)
        walletRepository = RoomWalletRepository(this)
        createNotificationChannels()
        scope.launch { settingsRepository.settings.collect { settings = it } }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                shutDown(keepArrivedState = false)
                return START_NOT_STICKY
            }
            ACTION_FEEDBACK -> {
                feedbackAnswer = intent.getBooleanExtra(EXTRA_REACHED, false)
                return START_STICKY
            }
            ACTION_CAUGHT -> {
                handleCaught()
                return START_STICKY
            }
            ACTION_MISSED -> {
                handleMissed()
                return START_STICKY
            }
            ACTION_NUDGE -> {
                if (state.phase == CommutePhase.PRE_BOARDING) applyOffset(offsetSeconds + intent.getIntExtra(EXTRA_DELTA, 0))
                return START_STICKY
            }
            ACTION_RESET_OFFSET -> {
                if (state.phase == CommutePhase.PRE_BOARDING) applyOffset(0)
                return START_STICKY
            }
            ACTION_SAVE_OFFSET -> {
                saveOffset()
                return START_STICKY
            }
            ACTION_LOCK -> {
                isLocked = intent.getBooleanExtra(EXTRA_LOCKED, false)
                if (state.phase == CommutePhase.PRE_BOARDING) tickPreBoarding(ZonedDateTime.now(BENGALURU_ZONE))
                return START_STICKY
            }
            ACTION_SWITCH_NEXT -> {
                handleSwitchNext()
                return START_STICKY
            }
            ACTION_DESTINATION -> {
                handleDestination(intent.getStringExtra(EXTRA_DESTINATION))
                return START_STICKY
            }
            ACTION_SKIP_DESTINATION -> {
                shutDown(keepArrivedState = false)
                return START_NOT_STICKY
            }
        }

        // Started with startForegroundService(): a notification must appear within seconds, whatever happens next.
        enterForeground(baseBuilder().setContentTitle("Starting metro tracker…").build())
        val newRequest = intent?.takeIf { it.action == ACTION_START }?.let(::readRequest)
        val started = if (newRequest != null) beginPreBoarding(newRequest) else restoreJourney()
        if (!started) {
            shutDown(keepArrivedState = false)
            return START_NOT_STICKY
        }
        return START_STICKY
    }

    override fun onDestroy() {
        scope.cancel()
        if (state.phase != CommutePhase.ARRIVED) CommuteController.publish(CommuteState())
        super.onDestroy()
    }

    // ---- phase 1: pre-boarding -----------------------------------------------------------------

    private fun beginPreBoarding(newRequest: CountdownRequest): Boolean {
        val newStation = network.station(newRequest.stationCode) ?: return false
        stopJobs()
        request = newRequest
        station = newStation
        distanceMeters = newRequest.initialDistanceMeters
        startedAtMillis = SystemClock.elapsedRealtime()
        lockedTarget = null
        minTargetTime = null
        isTimerEnded = false
        feedbackAnswer = null
        isLocked = false
        offsetSeconds = StationOffsets.clamp(newRequest.initialOffsetSeconds)
        savedOffsetSeconds = offsetSeconds
        speedTracker.reset()
        journeyTimeline = null
        track.clear()
        state = CommuteState(phase = CommutePhase.PRE_BOARDING)
        startLocationUpdates()
        startTicking()
        return true
    }

    /** Where a commuter with a known destination leaves this train, so trains that end sooner are not offered. */
    private fun plannedStop(origin: MetroStation, req: CountdownRequest): LineStop? {
        val destination = req.plannedDestinationCode?.let(network::station) ?: return null
        val firstLeg = routeEngine.plan(origin, destination, req.line)?.legs?.first() ?: return null
        return firstLeg.takeIf { it.line == req.line && it.direction == req.direction }?.alightingStop
    }

    private fun tickPreBoarding(now: ZonedDateTime) {
        val req = request ?: return
        val current = station ?: return
        var target = lockedTarget
        if (!isTimerEnded && target != null && !now.isBefore(target.time)) isTimerEnded = true

        val notBefore = if (isTimerEnded) target?.time?.plusSeconds(1) else minTargetTime
        val speed = TravelSpeed.effectiveMetersPerSecond(settings.travelMode, speedTracker.current)
        val plan = planner.plan(
            current, req.line, req.direction, now, distanceMeters, settings.policyFor(current.code), notBefore,
            speedMetersPerSecond = speed,
            gateBufferSeconds = settings.gateBufferSeconds,
            lockTarget = isLocked,
            offsetSeconds = offsetSeconds.toLong(),
            mustReach = plannedStop(current, req),
        )
        if (plan == null) {
            shutDown(keepArrivedState = false)
            return
        }
        if (!isTimerEnded) {
            val newTarget = plan.assessment.target
            if (newTarget?.time != target?.time) {
                target = newTarget
                lockedTarget = newTarget
                if (newTarget != null) minTargetTime = newTarget.time
            }
        }

        val secondsToTarget = target?.let { ceil(Duration.between(now, it.time).toMillis() / 1000.0).toLong() }
        val tooLong = SystemClock.elapsedRealtime() - startedAtMillis > MAX_PRE_BOARDING_MILLIS
        val waitedAfterTimer = isTimerEnded && secondsToTarget != null && -secondsToTarget > MAX_AFTER_TIMER_SECONDS
        val serviceOver = !isTimerEnded && plan.schedule.phase == ServicePhase.AFTER_LAST_TRAIN
        if (tooLong || waitedAfterTimer || serviceOver) {
            shutDown(keepArrivedState = false)
            return
        }

        val inZone = distanceMeters?.let { it <= STATION_ZONE_METERS } == true
        val pre = PreBoardingState(
            plan = plan,
            targetTime = target?.time,
            targetEndsAt = target?.endsAt,
            secondsToTarget = secondsToTarget,
            isTimerEnded = isTimerEnded,
            isInStationZone = inZone,
            hasLiveLocation = lastFixWallMillis > 0,
            reachedBeforeTimer = feedbackAnswer,
            plannedDestinationCode = req.plannedDestinationCode,
            isLocked = isLocked,
            isLiveSpeed = TravelSpeed.isLiveSpeedUsed(speedTracker.current),
            offsetSeconds = offsetSeconds,
            savedOffsetSeconds = savedOffsetSeconds,
        )
        publish(state.copy(phase = CommutePhase.PRE_BOARDING, preBoarding = pre, boarding = null, journey = null))
        if (powerManager.isInteractive) notify(buildPreBoardingNotification(pre))
    }

    private fun handleCaught() {
        val pre = state.preBoarding ?: return
        val current = station ?: return
        val req = request ?: return
        val now = ZonedDateTime.now(BENGALURU_ZONE)
        val verification = verifyTap(current, req.line)
        val scheduled = pre.targetTime ?: now
        val attempt = buildAttempt(current, now, scheduled, caught = true, reached = feedbackAnswer ?: true, verification = verification)
        boarding = BoardingState(current, req.line, req.direction, now, verification, req.plannedDestinationCode)
        boardingSinceMillis = SystemClock.elapsedRealtime()
        scope.launch {
            attemptId = commuteRepository.addAttempt(attempt)
        }
        val label = if (verification.isVerified) "GPS verified" else "not GPS-verified (${verification.reason})"
        publish(
            state.copy(
                phase = CommutePhase.SELECT_DESTINATION,
                preBoarding = null,
                boarding = boarding,
                message = nextMessage("Caught the Train recorded: $label."),
                destinationError = null,
            ),
        )
        vibrate(longArrayOf(0, 60))
    }

    private fun handleMissed() {
        val pre = state.preBoarding ?: return
        val current = station ?: return
        val req = request ?: return
        val now = ZonedDateTime.now(BENGALURU_ZONE)
        val verification = verifyTap(current, req.line)
        val scheduled = pre.targetTime ?: now
        val attempt = buildAttempt(current, now, scheduled, caught = false, reached = feedbackAnswer ?: false, verification = verification)
        scope.launch { commuteRepository.addAttempt(attempt) }
        // Carry on with the next train.
        lockedTarget = null
        minTargetTime = now.plusSeconds(1)
        isTimerEnded = false
        feedbackAnswer = null
        isLocked = false
        publish(state.copy(message = nextMessage("Missed It saved. Counting down to the next train.")))
        tickPreBoarding(now)
    }

    /**
     * Shifts the countdown target to [newOffset] seconds from the timetable. The train being counted down to,
     * and the "never go back" mark, move with it, so a nudge never makes the countdown jump to another train.
     */
    private fun applyOffset(newOffset: Int) {
        val clamped = StationOffsets.clamp(newOffset)
        val delta = (clamped - offsetSeconds).toLong()
        if (delta == 0L) return
        offsetSeconds = clamped
        lockedTarget = lockedTarget?.let { it.copy(time = it.time.plusSeconds(delta)) }
        minTargetTime = minTargetTime?.plusSeconds(delta)
        val now = ZonedDateTime.now(BENGALURU_ZONE)
        // A nudge later than the train that just passed brings it back; one that puts it in the past ends the timer.
        if (isTimerEnded && lockedTarget?.time?.isAfter(now) == true) isTimerEnded = false
        tickPreBoarding(now)
    }

    /** Stores the applied offset for this station and direction, so the next countdown starts with it. */
    private fun saveOffset() {
        val current = station ?: return
        val req = request ?: return
        if (state.phase != CommutePhase.PRE_BOARDING) return
        val toSave = offsetSeconds
        savedOffsetSeconds = toSave
        scope.launch { settingsRepository.setStationOffset(current.code, req.line, req.direction, toSave) }
        val text = if (toSave == 0) {
            "Saved offset cleared for ${current.name}."
        } else {
            "Saved ${formatOffset(toSave)} for ${current.name} (towards ${req.line.destination(req.direction)})."
        }
        publish(state.copy(message = nextMessage(text)))
        tickPreBoarding(ZonedDateTime.now(BENGALURU_ZONE))
    }

    /** Moves the countdown to the following train now, even if the current one is still above the threshold. */
    private fun handleSwitchNext() {
        val pre = state.preBoarding ?: return
        val target = lockedTarget ?: return
        if (!pre.canSwitchNext) return
        minTargetTime = target.time.plusSeconds(1)
        lockedTarget = null
        tickPreBoarding(ZonedDateTime.now(BENGALURU_ZONE))
    }

    private fun buildAttempt(
        at: MetroStation,
        now: ZonedDateTime,
        scheduled: ZonedDateTime,
        caught: Boolean,
        reached: Boolean,
        verification: VerificationResult,
    ) = CommuteAttempt(
        stationCode = at.code,
        stationName = at.name,
        timestampMillis = System.currentTimeMillis(),
        configuredThresholdSec = settings.thresholdFor(at.code),
        scheduledArrivalMillis = scheduled.toInstant().toEpochMilli(),
        reachedBeforeTimer = reached,
        caughtTrain = caught,
        verification = verification.verification,
        actualDeltaSec = Duration.between(now, scheduled).seconds.toInt(),
    )

    /** Checks the tap against the recent GPS track around the station on the line being used. */
    private fun verifyTap(at: MetroStation, line: MetroLine): VerificationResult {
        val ordered = network.stationsOn(line)
        val index = ordered.indexOfFirst { it.code == at.code }
        val neighbours = listOfNotNull(ordered.getOrNull(index - 1), ordered.getOrNull(index + 1))
        return verifier.verify(track.toList(), at, neighbours, System.currentTimeMillis())
    }

    // ---- phase 2 and 3: destination and journey ------------------------------------------------

    private fun handleDestination(code: String?) {
        val board = boarding ?: return
        val destination = code?.let(network::station) ?: return
        val route = routeEngine.plan(board.station, destination, board.line)
        val firstLeg = route?.legs?.firstOrNull()
        if (route == null || firstLeg == null || firstLeg.line != board.line || firstLeg.direction != board.direction) {
            val towards = board.line.destination(board.direction)
            publish(state.copy(destinationError = "${destination.name} is not on this train. You boarded the ${board.line.displayName} train towards $towards."))
            return
        }
        val timeline = routeEngine.timeline(route, board.boardedAt, settings.transferBufferSeconds)
        journeyTimeline = timeline
        shiftSeconds = 0
        hasAlertedInterchange = false
        scope.launch { if (attemptId != 0L) commuteRepository.setAttemptDestination(attemptId, destination.code) }
        persistJourney(destination.code)
        val progress = JourneyProgressCalculator.compute(timeline, ZonedDateTime.now(BENGALURU_ZONE), shiftSeconds)
        publish(
            state.copy(
                phase = CommutePhase.ON_BOARD,
                boarding = null,
                journey = JourneyState(timeline, progress, isGpsLost = isGpsLost(), shiftSeconds = shiftSeconds),
                destinationError = null,
            ),
        )
    }

    private fun tickOnBoard(now: ZonedDateTime) {
        val timeline = journeyTimeline ?: return
        val progress = JourneyProgressCalculator.compute(timeline, now, shiftSeconds)
        val journey = JourneyState(timeline, progress, isGpsLost = isGpsLost(), shiftSeconds = shiftSeconds)

        if (progress.isInterchangeAlertDue && !hasAlertedInterchange) {
            hasAlertedInterchange = true
            fireInterchangeAlert(timeline.stops[timeline.interchangeIndex].station.name)
        }
        if (progress.isFinished) {
            clearPersistedJourney()
            publish(state.copy(phase = CommutePhase.ARRIVED, journey = journey, message = nextMessage("You have arrived at ${timeline.stops.last().station.name}.")))
            vibrate(longArrayOf(0, 400, 200, 400))
            chargeFare(timeline)
            // The ongoing notification is no longer needed; the in-app arrival card stays until dismissed.
            shutDown(keepArrivedState = true)
            notificationManager.notify(ARRIVED_NOTIFICATION_ID, buildArrivedNotification(timeline.stops.last().station.name))
            return
        }
        publish(state.copy(phase = CommutePhase.ON_BOARD, journey = journey))
        if (powerManager.isInteractive) notify(buildJourneyNotification(journey))
    }

    /**
     * Takes the estimated fare of the finished trip off the active card. It runs in its own scope, because the service
     * is about to stop and the charge must still be written.
     */
    private fun chargeFare(timeline: JourneyTimeline) {
        val route = timeline.route
        val table = dataService.fares()
        val repository = walletRepository
        val settingsSource = settingsRepository
        chargeScope.launch {
            val config = settingsSource.settings.first()
            if (!config.autoDeductFare || config.activeCardId == 0L) return@launch
            val kilometres = FareCalculator.routeKilometres(route, ::androidDistanceMeters)
            val rupees = FareCalculator.fare(table, kilometres, useSmartCardDiscount = true)
            val note = "${route.origin.name} to ${route.destination.name}, about ${String.format(java.util.Locale.US, "%.1f", kilometres)} km"
            val result = repository.deductFare(config.activeCardId, rupees * 100L, note) ?: return@launch
            val text = buildString {
                append("Estimated fare ${CardRules.formatRupees(result.farePaise)} taken off ${result.cardNickname}. ")
                append("Balance now ${CardRules.formatRupees(result.balanceAfterPaise)}.")
                if (result.shortfallPaise > 0) append(" The balance did not cover the whole fare: check it.")
            }
            withContext(Dispatchers.Main) {
                val current = CommuteController.state.value
                if (current.phase == CommutePhase.ARRIVED) {
                    CommuteController.publish(current.copy(message = CommuteMessage(System.currentTimeMillis(), text)))
                }
            }
        }
    }

    private fun isGpsLost(): Boolean {
        val silentFor = System.currentTimeMillis() - lastFixWallMillis
        return lastFixWallMillis == 0L || silentFor > GPS_LOST_AFTER_MILLIS || lastFixAccuracy > JourneyResync.MAX_ACCURACY_METERS * 2
    }

    private fun fireInterchangeAlert(interchangeName: String) {
        vibrate(longArrayOf(0, 300, 150, 300))
        val openApp = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val alert = NotificationCompat.Builder(this, ALERT_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Change trains soon")
            .setContentText("Interchange at $interchangeName is two stations away.")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setAutoCancel(true)
            .setContentIntent(openApp)
            .build()
        notificationManager.notify(ALERT_NOTIFICATION_ID, alert)
    }

    // ---- GPS -----------------------------------------------------------------------------------

    private fun startLocationUpdates() {
        if (!locationRepository.hasPermission()) return
        locationJob?.cancel()
        locationJob = scope.launch {
            locationRepository.updates(LOCATION_INTERVAL_MS).collect(::onFix)
        }
    }

    private fun onFix(fix: UserLocation) {
        lastFixWallMillis = System.currentTimeMillis()
        lastFixAccuracy = fix.accuracyMeters
        speedTracker.update(fix.speedMetersPerSecond)
        track.addLast(fix)
        while (track.size > TRACK_SIZE) track.removeFirst()

        station?.let { distanceMeters = androidDistanceMeters(fix.latitude, fix.longitude, it.latitude, it.longitude).toDouble() }

        // On the train: GPS re-aligns the timetable. (Tunnels give no fixes, so the shift simply stays as it was.)
        val timeline = journeyTimeline
        if (timeline != null && state.phase == CommutePhase.ON_BOARD) {
            val progress = state.journey?.progress ?: return
            JourneyResync.correctedShift(timeline, progress.currentIndex, shiftSeconds, fix, ::androidDistanceMeters)
                ?.let { shiftSeconds = it }
        }
    }

    // ---- lifecycle helpers ---------------------------------------------------------------------

    private fun startTicking() {
        tickJob?.cancel()
        tickJob = scope.launch {
            while (isActive) {
                tick()
                // Wake right after each whole second so the on-screen seconds never skip or repeat.
                delay(1_000L - (System.currentTimeMillis() % 1_000L))
            }
        }
    }

    private fun tick() {
        val now = ZonedDateTime.now(BENGALURU_ZONE)
        when (state.phase) {
            CommutePhase.PRE_BOARDING -> tickPreBoarding(now)
            CommutePhase.SELECT_DESTINATION -> {
                val waited = (SystemClock.elapsedRealtime() - boardingSinceMillis) / 1000
                if (waited > DESTINATION_WAIT_SECONDS) shutDown(keepArrivedState = false)
            }
            CommutePhase.ON_BOARD -> tickOnBoard(now)
            CommutePhase.ARRIVED, CommutePhase.IDLE -> Unit
        }
    }

    private fun publish(newState: CommuteState) {
        state = newState
        CommuteController.publish(newState)
    }

    private fun nextMessage(text: String) = CommuteMessage(++messageCounter, text)

    private fun stopJobs() {
        tickJob?.cancel()
        locationJob?.cancel()
    }

    private fun shutDown(keepArrivedState: Boolean) {
        stopJobs()
        clearPersistedJourney()
        if (!(keepArrivedState && state.phase == CommutePhase.ARRIVED)) {
            state = CommuteState()
            CommuteController.publish(state)
        }
        notificationManager.cancel(ALERT_NOTIFICATION_ID)
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun readRequest(intent: Intent): CountdownRequest? {
        val code = intent.getStringExtra(EXTRA_STATION) ?: return null
        val line = MetroLine.entries.firstOrNull { it.name == intent.getStringExtra(EXTRA_LINE) } ?: return null
        val direction = Direction.entries.firstOrNull { it.name == intent.getStringExtra(EXTRA_DIRECTION) } ?: return null
        val distance = intent.getDoubleExtra(EXTRA_DISTANCE, Double.NaN).takeUnless { it.isNaN() }
        return CountdownRequest(code, line, direction, distance, intent.getStringExtra(EXTRA_PLANNED), intent.getIntExtra(EXTRA_OFFSET, 0))
    }

    // ---- surviving a process kill (journey only) -------------------------------------------------

    private val sessionPrefs get() = getSharedPreferences("commute_session", Context.MODE_PRIVATE)

    private fun persistJourney(destinationCode: String) {
        val board = boarding ?: return
        sessionPrefs.edit()
            .putString("origin", board.station.code)
            .putString("destination", destinationCode)
            .putString("line", board.line.name)
            .putString("direction", board.direction.name)
            .putLong("boardedAt", board.boardedAt.toInstant().toEpochMilli())
            .apply()
    }

    private fun clearPersistedJourney() = sessionPrefs.edit().clear().apply()

    /** After the system restarts the service, the journey is rebuilt from the boarding time and carries on. */
    private fun restoreJourney(): Boolean {
        val prefs = sessionPrefs
        val origin = prefs.getString("origin", null)?.let(network::station) ?: return false
        val destination = prefs.getString("destination", null)?.let(network::station) ?: return false
        val line = MetroLine.entries.firstOrNull { it.name == prefs.getString("line", null) } ?: return false
        val boardedMillis = prefs.getLong("boardedAt", 0L)
        if (System.currentTimeMillis() - boardedMillis > MAX_JOURNEY_AGE_MILLIS) return false
        val route = routeEngine.plan(origin, destination, line) ?: return false
        val boardedAt = java.time.Instant.ofEpochMilli(boardedMillis).atZone(BENGALURU_ZONE)
        val timeline = routeEngine.timeline(route, boardedAt, settings.transferBufferSeconds)
        if (!ZonedDateTime.now(BENGALURU_ZONE).isBefore(timeline.arrivalAtDestination)) return false
        stopJobs()
        station = origin
        journeyTimeline = timeline
        shiftSeconds = 0
        hasAlertedInterchange = false
        state = CommuteState(phase = CommutePhase.ON_BOARD)
        startLocationUpdates()
        startTicking()
        return true
    }

    // ---- foreground + notification -------------------------------------------------------------

    private fun enterForeground(notification: Notification) {
        // Android 14+: the declared type must match what the app is allowed to do right now.
        val type = when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE ->
                if (locationRepository.hasPermission()) ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
                else ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            else -> ServiceInfo.FOREGROUND_SERVICE_TYPE_MANIFEST
        }
        ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, type)
    }

    private fun createNotificationChannels() {
        val channel = NotificationChannel(CHANNEL_ID, "Metro commute", NotificationManager.IMPORTANCE_LOW).apply {
            description = "Live countdown and journey timeline, visible on the lock screen"
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            setShowBadge(false)
            enableVibration(false)
            setSound(null, null)
        }
        val alert = NotificationChannel(ALERT_CHANNEL_ID, "Interchange alert", NotificationManager.IMPORTANCE_HIGH).apply {
            description = "Reminder to change trains two stations before the interchange"
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            enableVibration(true)
        }
        notificationManager.createNotificationChannel(channel)
        notificationManager.createNotificationChannel(alert)
    }

    private fun notify(notification: Notification) = notificationManager.notify(NOTIFICATION_ID, notification)

    private fun vibrate(pattern: LongArray) {
        val vibrator = getSystemService(Vibrator::class.java) ?: return
        if (vibrator.hasVibrator()) vibrator.vibrate(VibrationEffect.createWaveform(pattern, -1))
    }

    private fun baseBuilder(): NotificationCompat.Builder {
        val openApp = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val stop = PendingIntent.getService(this, 1, stopIntent(this), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setShowWhen(false)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setContentIntent(openApp)
            .addAction(0, "Stop", stop)
    }

    private fun buildPreBoardingNotification(pre: PreBoardingState): Notification {
        val plan = pre.plan
        val seconds = pre.secondsToTarget
        val title = when {
            pre.isTimerEnded -> "Train arriving · open the app: Caught or Missed?"
            seconds != null -> "${formatCountdown(seconds)} · to ${pre.trainDestination}"
            else -> plan.assessment.status.title()
        }
        val adjusted = if (pre.offsetSeconds != 0) " · adjusted ${formatOffset(pre.offsetSeconds)}" else ""
        val text = if (seconds != null) {
            "${plan.station.name} · ${plan.stop.line.displayName} · ${plan.assessment.status.title()}$adjusted"
        } else {
            "${plan.station.name} · ${plan.assessment.status.hint()}"
        }
        return baseBuilder()
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setColor(lineColorArgb(plan.stop.line))
            .build()
    }

    private fun buildJourneyNotification(journey: JourneyState): Notification {
        val progress = journey.progress
        val timeline = journey.timeline
        val destination = timeline.stops.last().station.name
        val next = progress.next
        val title = when {
            next != null && next.stop.kind == StopKind.INTERCHANGE -> "Change at ${next.stop.station.name} in ${formatCountdown(next.secondsToArrival)}"
            next != null -> "Next · ${next.stop.station.name} in ${formatCountdown(next.secondsToArrival)}"
            else -> "Arriving at $destination"
        }
        val gps = if (journey.isGpsLost) " · timing from schedule (no GPS)" else ""
        val text = "To $destination · arrives ${formatClock(progress.stops.last().effectiveArrival)} (in ${formatCountdown(progress.secondsToDestination)})$gps"
        val upcoming = progress.stops.filter { it.state == StopState.NEXT || it.state == StopState.UPCOMING }.take(4)
            .joinToString("\n") { "${it.stop.station.name}  ${formatCountdown(it.secondsToArrival)}" }
        return baseBuilder()
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(listOf(text, upcoming).filter { it.isNotEmpty() }.joinToString("\n")))
            .setColor(lineColorArgb(progress.current.stop.line))
            .build()
    }

    private fun buildArrivedNotification(name: String): Notification =
        NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("You have arrived")
            .setContentText(name)
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .build()
}
