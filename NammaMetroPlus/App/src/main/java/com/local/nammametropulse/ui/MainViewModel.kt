package com.local.nammametropulse.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.local.nammametropulse.data.DataStoreSettingsRepository
import com.local.nammametropulse.data.FusedLocationRepository
import com.local.nammametropulse.data.MetroGraphRepository
import com.local.nammametropulse.data.RoomCommuteRepository
import com.local.nammametropulse.data.TimetableSyncService
import com.local.nammametropulse.data.UserPreferences
import com.local.nammametropulse.data.androidDistanceMeters
import com.local.nammametropulse.domain.AppSettings
import com.local.nammametropulse.domain.BENGALURU_ZONE
import com.local.nammametropulse.domain.CalibrationAdvisor
import com.local.nammametropulse.domain.CommuteAttempt
import com.local.nammametropulse.domain.CommuteRepository
import com.local.nammametropulse.domain.Direction
import com.local.nammametropulse.domain.LocationRepository
import com.local.nammametropulse.domain.MetroLine
import com.local.nammametropulse.domain.MetroNetwork
import com.local.nammametropulse.domain.MetroStation
import com.local.nammametropulse.domain.NearestStationFinder
import com.local.nammametropulse.domain.RouteEtaEngine
import com.local.nammametropulse.domain.SavedRoute
import com.local.nammametropulse.domain.ScheduleCalculator
import com.local.nammametropulse.domain.ServiceCalendar
import com.local.nammametropulse.domain.SettingsRepository
import com.local.nammametropulse.domain.SpeedTracker
import com.local.nammametropulse.domain.StationInsight
import com.local.nammametropulse.domain.SwitchMode
import com.local.nammametropulse.domain.ThresholdSuggestion
import com.local.nammametropulse.domain.TravelMode
import com.local.nammametropulse.domain.TravelSpeed
import com.local.nammametropulse.domain.TripPlan
import com.local.nammametropulse.domain.TripPlanner
import com.local.nammametropulse.domain.UserLocation
import com.local.nammametropulse.service.BoardingState
import com.local.nammametropulse.service.CommuteController
import com.local.nammametropulse.service.CommutePhase
import com.local.nammametropulse.service.CommuteState
import com.local.nammametropulse.service.CountdownRequest
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZonedDateTime

/** Why today uses the Sunday/holiday timetable (or not). */
data class HolidayState(val isSunday: Boolean, val isFixedHoliday: Boolean, val isManualHoliday: Boolean) {
    val isAutomatic: Boolean get() = isSunday || isFixedHoliday
    val usesHolidayTimetable: Boolean get() = isAutomatic || isManualHoliday
}

/** A saved route with its stations resolved, ready to show as a 1-tap card. */
data class SavedRouteView(val route: SavedRoute, val origin: MetroStation, val destination: MetroStation, val isCrossLine: Boolean)

/** What the destination picker needs once "Caught the Train" has been tapped. */
data class DestinationPickerData(
    /** Planned destination (from a saved route) first, then the destinations used most often. */
    val frequent: List<MetroStation>,
    /** Stations the boarded train actually goes to (the rest are behind it or on the other line's far side). */
    val reachableCodes: Set<String>,
)

data class HistoryData(
    val attempts: List<CommuteAttempt>,
    val insights: List<StationInsight>,
    val suggestions: List<ThresholdSuggestion>,
)

data class MainUiState(
    val network: MetroNetwork,
    val isAutoMode: Boolean,
    val station: MetroStation?,
    val line: MetroLine?,
    val direction: Direction?,
    val availableDirections: List<Direction>,
    val plan: TripPlan?,
    val distanceMeters: Double?,
    val locationAccuracyMeters: Float?,
    val hasLocationFix: Boolean,
    val holiday: HolidayState,
    val settings: AppSettings,
    /** Smoothed live GPS speed when it is above 3 m/s and so replaces the travel-mode speed, otherwise null. */
    val liveSpeedMetersPerSecond: Double?,
    val savedRoutes: List<SavedRouteView>,
    val history: HistoryData,
    val picker: DestinationPickerData?,
    val commute: CommuteState,
    val notice: String?,
)

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private companion object {
        const val LOCATION_INTERVAL_MS = 2_000L
        const val LOCATION_MAX_AGE_MS = 10 * 60 * 1000L
        const val MAX_FREQUENT_DESTINATIONS = 5
    }

    private data class Selection(
        val isAutoMode: Boolean = true,
        val autoStationCode: String? = null,
        val manualStationCode: String? = null,
        val line: MetroLine? = null,
        val direction: Direction? = null,
    )

    /** Everything that comes from storage, recomputed only when it changes. */
    private data class Stored(
        val settings: AppSettings,
        val savedRoutes: List<SavedRoute>,
        val history: HistoryData,
    )

    private val context = application
    private val preferences = UserPreferences(application)
    private val network: MetroNetwork = MetroGraphRepository().network
    private val locationRepository: LocationRepository = FusedLocationRepository(application)
    private val commuteRepository: CommuteRepository = RoomCommuteRepository(application)
    private val settingsRepository: SettingsRepository = DataStoreSettingsRepository(application)
    private val finder = NearestStationFinder(::androidDistanceMeters)
    private val dataService = TimetableSyncService.get(application)
    private val scheduleCalculator = ScheduleCalculator(
        network,
        { date -> ServiceCalendar.isSundayOrHoliday(date, preferences.manualHolidayDates()) },
        timetable = { dataService.timetable() },
    )
    private val planner = TripPlanner(scheduleCalculator, network)
    private val routeEngine = RouteEtaEngine(network, scheduleCalculator)

    private val selection = MutableStateFlow(Selection())
    private val location = MutableStateFlow<UserLocation?>(null)
    private val notice = MutableStateFlow<String?>(null)
    private val speedTracker = SpeedTracker()
    private var locationJob: Job? = null

    private var cachedPicker: Pair<Long, DestinationPickerData>? = null
    private var latestStored: Stored = Stored(AppSettings(), emptyList(), HistoryData(emptyList(), emptyList(), emptyList()))

    /** Emits once per second, right after each whole second, so every clock on screen moves in step. */
    private val ticker = flow {
        while (true) {
            emit(System.currentTimeMillis())
            delay(1_000L - System.currentTimeMillis() % 1_000L)
        }
    }

    private val stored = combine(settingsRepository.settings, commuteRepository.savedRoutes, commuteRepository.attempts) { settings, routes, attempts ->
        val insights = CalibrationAdvisor.insights(attempts)
        val suggestions = CalibrationAdvisor.suggestions(attempts) { settings.thresholdFor(it) }
        Stored(settings, routes, HistoryData(attempts, insights, suggestions)).also { latestStored = it }
    }

    val uiState: StateFlow<MainUiState> =
        combine(selection, location, ticker, CommuteController.state, stored) { sel, fix, _, commute, data ->
            buildState(sel, fix, commute, data, notice.value)
        }.let { flow ->
            combine(flow, notice) { state, note -> state.copy(notice = note) }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), buildState(Selection(), null, CommuteState(), latestStored, null))

    // ---- station selection --------------------------------------------------------------------

    fun selectStation(code: String, preferredLine: MetroLine?) {
        selection.update { it.copy(isAutoMode = false, manualStationCode = code, line = preferredLine, direction = null) }
    }

    fun useGps() {
        selection.update { it.copy(isAutoMode = true, line = null, direction = null) }
        location.value?.let(::applyToAutoSelection)
    }

    fun selectLine(line: MetroLine) {
        selection.update { it.copy(line = line, direction = null) }
    }

    fun selectDirection(direction: Direction) {
        uiState.value.line?.let { preferences.setLastDirection(it, direction) }
        selection.update { it.copy(direction = direction) }
    }

    /** Marks today as a public holiday (or clears it). The next one-second tick picks it up. */
    fun setHolidayToday(isHoliday: Boolean) {
        preferences.setManualHoliday(LocalDate.now(BENGALURU_ZONE), isHoliday)
    }

    fun dismissNotice() {
        notice.value = null
    }

    // ---- pre-boarding ------------------------------------------------------------------------

    fun startCountdown() {
        val plan = uiState.value.plan ?: return
        if (!plan.canStartCountdown) return
        preferences.setLastDirection(plan.stop.line, plan.direction)
        val offset = uiState.value.settings.offsetFor(plan.station.code, plan.stop.line, plan.direction)
        CommuteController.start(
            context,
            CountdownRequest(plan.station.code, plan.stop.line, plan.direction, plan.distanceMeters, initialOffsetSeconds = offset),
        )
    }

    /** One tap on a saved route: selects its origin and direction and starts the countdown at once. */
    fun launchSavedRoute(id: Long) {
        val saved = uiState.value.savedRoutes.firstOrNull { it.route.id == id } ?: return
        val route = routeEngine.plan(saved.origin, saved.destination) ?: return
        val firstLeg = route.legs.first()
        selection.update {
            it.copy(isAutoMode = false, manualStationCode = saved.origin.code, line = firstLeg.line, direction = firstLeg.direction)
        }
        val distance = location.value?.let { fix ->
            androidDistanceMeters(fix.latitude, fix.longitude, saved.origin.latitude, saved.origin.longitude).toDouble()
        }
        val settings = latestStored.settings
        val offset = settings.offsetFor(saved.origin.code, firstLeg.line, firstLeg.direction)
        val plan = planner.plan(
            saved.origin, firstLeg.line, firstLeg.direction, ZonedDateTime.now(BENGALURU_ZONE), distance,
            settings.policyFor(saved.origin.code),
            offsetSeconds = offset.toLong(),
            mustReach = firstLeg.alightingStop,
            speedMetersPerSecond = TravelSpeed.effectiveMetersPerSecond(settings.travelMode, speedTracker.current),
            gateBufferSeconds = settings.gateBufferSeconds,
        )
        if (plan != null && plan.canStartCountdown) {
            preferences.setLastDirection(firstLeg.line, firstLeg.direction)
            CommuteController.start(
                context,
                CountdownRequest(saved.origin.code, firstLeg.line, firstLeg.direction, distance, saved.destination.code, offset),
            )
        } else {
            notice.value = "${saved.origin.name} to ${saved.destination.name} selected, but no train can be counted down to right now."
        }
    }

    /** Saves "current station → [destinationCode]" as a 1-tap route. */
    fun saveRouteFromCurrentStation(destinationCode: String) {
        val origin = uiState.value.station ?: return
        if (origin.code == destinationCode) {
            notice.value = "Pick a station other than ${origin.name}."
            return
        }
        viewModelScope.launch {
            commuteRepository.saveRoute(origin.code, destinationCode)
            notice.value = "Saved ${origin.name} to ${network.station(destinationCode)?.name.orEmpty()}."
        }
    }

    fun deleteRoute(id: Long) {
        viewModelScope.launch { commuteRepository.deleteRoute(id) }
    }

    fun answerFeedback(reached: Boolean) = CommuteController.answerFeedback(context, reached)
    fun caughtTheTrain() = CommuteController.caughtTheTrain(context)
    fun missedIt() = CommuteController.missedIt(context)
    fun stopCommute() = CommuteController.stop(context)

    /** Live fine-tuning: shifts the countdown target by [deltaSeconds] (-30, -10, +10 or +30). */
    fun nudgeCountdown(deltaSeconds: Int) = CommuteController.nudge(context, deltaSeconds)

    /** Takes the applied offset back to 0 s. */
    fun resetOffset() = CommuteController.resetOffset(context)

    /** Stores the applied offset for the station and direction being counted down to. */
    fun saveOffset() = CommuteController.saveOffset(context)

    /** "Lock Current Train": the countdown stays on the train now shown, whatever the distance or speed says. */
    fun setLocked(locked: Boolean) = CommuteController.setLocked(context, locked)

    /** "Switch to Next Train": the commuter moves the countdown on whenever they choose. */
    fun switchToNext() = CommuteController.switchToNext(context)

    // ---- on board -----------------------------------------------------------------------------

    fun chooseDestination(code: String) = CommuteController.chooseDestination(context, code)
    fun skipDestination() = CommuteController.skipDestination(context)
    fun finishJourney() = CommuteController.finish(context)

    // ---- settings and history -----------------------------------------------------------------

    fun setThreshold(seconds: Int) {
        viewModelScope.launch { settingsRepository.setThreshold(seconds) }
    }

    fun setSwitchMode(mode: SwitchMode) {
        viewModelScope.launch { settingsRepository.setSwitchMode(mode) }
    }

    fun setTransferBuffer(seconds: Int) {
        viewModelScope.launch { settingsRepository.setTransferBuffer(seconds) }
    }

    fun setTravelMode(mode: TravelMode) {
        viewModelScope.launch { settingsRepository.setTravelMode(mode) }
    }

    fun setGateBuffer(seconds: Int) {
        viewModelScope.launch { settingsRepository.setGateBuffer(seconds) }
    }

    fun applySuggestion(suggestion: ThresholdSuggestion) {
        viewModelScope.launch {
            settingsRepository.setStationOverride(suggestion.stationCode, suggestion.suggestedThresholdSec)
            notice.value = "Threshold at ${suggestion.stationName} set to ${suggestion.suggestedThresholdSec}s."
        }
    }

    fun clearStationOverride(stationCode: String) {
        viewModelScope.launch { settingsRepository.setStationOverride(stationCode, null) }
    }

    fun clearHistory() {
        viewModelScope.launch { commuteRepository.clearHistory() }
    }

    // ---- location -----------------------------------------------------------------------------

    /** GPS runs only while the screen is visible; the tracking service has its own GPS while it runs. */
    fun onScreenVisible(isVisible: Boolean) {
        if (isVisible) {
            startLocation()
        } else {
            locationJob?.cancel()
            locationJob = null
        }
    }

    /** Call after permissions change. Safe to call repeatedly. */
    fun refreshLocation() = startLocation()

    private fun startLocation() {
        if (locationJob?.isActive == true || !locationRepository.hasPermission()) return
        locationJob = viewModelScope.launch {
            locationRepository.lastKnown()
                ?.takeIf { System.currentTimeMillis() - it.timeMillis <= LOCATION_MAX_AGE_MS }
                ?.let(::onLocation)
            locationRepository.updates(LOCATION_INTERVAL_MS).collect(::onLocation)
        }
    }

    private fun onLocation(fix: UserLocation) {
        speedTracker.update(fix.speedMetersPerSecond)
        location.value = fix
        applyToAutoSelection(fix)
    }

    private fun applyToAutoSelection(fix: UserLocation) {
        val current = selection.value.autoStationCode?.let(network::station)
        val resolved = finder.resolve(fix.latitude, fix.longitude, network.stations, current) ?: return
        if (resolved.station.code != selection.value.autoStationCode) {
            selection.update { it.copy(autoStationCode = resolved.station.code) }
        }
    }

    // ---- state --------------------------------------------------------------------------------

    private fun buildState(sel: Selection, fix: UserLocation?, commute: CommuteState, data: Stored, note: String?): MainUiState {
        val now = ZonedDateTime.now(BENGALURU_ZONE)
        val today = now.toLocalDate()
        val holiday = HolidayState(
            isSunday = today.dayOfWeek == DayOfWeek.SUNDAY,
            isFixedHoliday = ServiceCalendar.isFixedHoliday(today),
            isManualHoliday = today in preferences.manualHolidayDates(),
        )
        val freshFix = fix?.takeIf { System.currentTimeMillis() - it.timeMillis <= LOCATION_MAX_AGE_MS }
        val liveSpeed = speedTracker.current?.takeIf { TravelSpeed.isLiveSpeedUsed(it) }
        val stationCode = if (sel.isAutoMode) sel.autoStationCode else sel.manualStationCode
        val station = stationCode?.let(network::station)
        val savedViews = data.savedRoutes.mapNotNull { saved ->
            val origin = network.station(saved.originCode) ?: return@mapNotNull null
            val destination = network.station(saved.destinationCode) ?: return@mapNotNull null
            SavedRouteView(saved, origin, destination, isCrossLine = routeEngine.plan(origin, destination)?.isCrossLine == true)
        }
        val picker = if (commute.phase == CommutePhase.SELECT_DESTINATION) commute.boarding?.let { pickerFor(it, data) } else null

        if (station == null) {
            return MainUiState(
                network = network, isAutoMode = sel.isAutoMode, station = null, line = null, direction = null,
                availableDirections = emptyList(), plan = null, distanceMeters = null,
                locationAccuracyMeters = freshFix?.accuracyMeters, hasLocationFix = freshFix != null,
                holiday = holiday, settings = data.settings, liveSpeedMetersPerSecond = liveSpeed,
                savedRoutes = savedViews, history = data.history,
                picker = picker, commute = commute, notice = note,
            )
        }

        val line = sel.line?.takeIf { it in station.lines } ?: station.lines.first()
        val stop = station.stopOn(line) ?: station.stops.first()
        val directions = network.availableDirections(stop)
        val direction = sel.direction?.takeIf { it in directions }
            ?: preferences.lastDirection(line)?.takeIf { it in directions }
            ?: directions.first()
        val distance = freshFix?.let { androidDistanceMeters(it.latitude, it.longitude, station.latitude, station.longitude).toDouble() }

        return MainUiState(
            network = network,
            isAutoMode = sel.isAutoMode,
            station = station,
            line = line,
            direction = direction,
            availableDirections = directions,
            plan = planner.plan(
                station, line, direction, now, distance, data.settings.policyFor(station.code),
                speedMetersPerSecond = TravelSpeed.effectiveMetersPerSecond(data.settings.travelMode, speedTracker.current),
                gateBufferSeconds = data.settings.gateBufferSeconds,
                offsetSeconds = data.settings.offsetFor(station.code, line, direction).toLong(),
            ),
            distanceMeters = distance,
            locationAccuracyMeters = freshFix?.accuracyMeters,
            hasLocationFix = freshFix != null,
            holiday = holiday,
            settings = data.settings,
            liveSpeedMetersPerSecond = liveSpeed,
            savedRoutes = savedViews,
            history = data.history,
            picker = picker,
            commute = commute,
            notice = note,
        )
    }

    /** Cached per boarding, because it plans a route to every station. */
    private fun pickerFor(boarding: BoardingState, data: Stored): DestinationPickerData {
        val key = boarding.boardedAt.toInstant().toEpochMilli()
        cachedPicker?.takeIf { it.first == key }?.let { return it.second }

        val reachable = network.stations.filter { destination ->
            val firstLeg = routeEngine.plan(boarding.station, destination, boarding.line)?.legs?.firstOrNull()
            firstLeg != null && firstLeg.line == boarding.line && firstLeg.direction == boarding.direction
        }.map { it.code }.toSet()

        val counts = data.history.attempts.mapNotNull { it.destinationCode }.groupingBy { it }.eachCount()
        val savedDestinations = data.savedRoutes.filter { it.originCode == boarding.station.code }.map { it.destinationCode }
        val ordered = buildList {
            boarding.plannedDestinationCode?.let(::add)
            addAll(savedDestinations)
            addAll(counts.entries.sortedByDescending { it.value }.map { it.key })
        }.distinct().filter { it in reachable }.take(MAX_FREQUENT_DESTINATIONS).mapNotNull(network::station)

        return DestinationPickerData(ordered, reachable).also { cachedPicker = key to it }
    }
}
