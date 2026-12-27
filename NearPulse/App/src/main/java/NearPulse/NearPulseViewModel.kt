package com.nearpulse.app

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class GpsState(
    val permissionGranted: Boolean = false,
    val fix: LocationFix? = null,
    val addressLine: String? = null,
    val city: String? = null,
    val locating: Boolean = false,
)

data class QuotaStats(val networkCalls: Int = 0, val cacheHits: Int = 0, val lastFetchMillis: Long? = null)

data class NearbyRaw(
    val places: Map<String, Place> = emptyMap(),
    val fetchOrigin: LocationFix? = null,
    val loading: Boolean = false,
    val error: String? = null,
    val selectedCategory: PlaceCategory? = null,
    val filterText: String = "",
    val submittedQuery: String = "",
    val queryMatchIds: Set<String> = emptySet(),
)

data class CategoryChip(val category: PlaceCategory?, val count: Int)

data class NearbyUi(
    val places: List<PlaceWithDistance> = emptyList(),
    val chips: List<CategoryChip> = emptyList(),
    val selectedCategory: PlaceCategory? = null,
    val filterText: String = "",
    val loading: Boolean = false,
    val error: String? = null,
    val hasFetched: Boolean = false,
)

data class CityRaw(
    val cityInput: String = "",
    val topic: CityTopic = CityTopic.HIGHLIGHTS,
    val places: List<Place> = emptyList(),
    val searchedFor: String? = null,
    val loading: Boolean = false,
    val error: String? = null,
)

data class CityUi(
    val cityInput: String = "",
    val topic: CityTopic = CityTopic.HIGHLIGHTS,
    val places: List<PlaceWithDistance> = emptyList(),
    val searchedFor: String? = null,
    val loading: Boolean = false,
    val error: String? = null,
)

class NearPulseViewModel(app: Application) : AndroidViewModel(app) {

    private val prefsStore = PrefsStore(app)
    private val tracker = LocationTracker(app)
    private val api = PlacesApiClient(app, BuildConfig.PLACES_API_KEY)

    val hasApiKey: Boolean = api.hasKey
    val canUseDemo: Boolean = !api.hasKey && BuildConfig.DEBUG

    val prefs: StateFlow<UserPrefs> = prefsStore.prefs.stateIn(viewModelScope, SharingStarted.Eagerly, UserPrefs())

    private val _tab = MutableStateFlow(AppTab.NEARBY)
    val tab: StateFlow<AppTab> = _tab.asStateFlow()

    private val _live = MutableStateFlow(true)
    val live: StateFlow<Boolean> = _live.asStateFlow()

    private val _radius = MutableStateFlow(1000)
    val radius: StateFlow<Int> = _radius.asStateFlow()

    private val _demoMode = MutableStateFlow(false)
    val demoMode: StateFlow<Boolean> = _demoMode.asStateFlow()

    private val _gps = MutableStateFlow(GpsState(permissionGranted = tracker.hasPermission()))
    val gps: StateFlow<GpsState> = _gps.asStateFlow()

    private val _quota = MutableStateFlow(QuotaStats())
    val quota: StateFlow<QuotaStats> = _quota.asStateFlow()

    private val _selectedPlace = MutableStateFlow<Place?>(null)
    val selectedPlace: StateFlow<Place?> = _selectedPlace.asStateFlow()

    private val nearbyRaw = MutableStateFlow(NearbyRaw())
    private val cityRaw = MutableStateFlow(CityRaw())

    /** Tier 1: every GPS fix re-runs this combine, recomputing distances locally with zero network use. */
    val nearby: StateFlow<NearbyUi> = combine(nearbyRaw, _gps, _radius) { raw, gps, radius ->
        buildNearbyUi(raw, gps.fix, radius)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), NearbyUi())

    val city: StateFlow<CityUi> = combine(cityRaw, _gps) { raw, gps ->
        CityUi(
            cityInput = raw.cityInput,
            topic = raw.topic,
            places = raw.places.map { PlaceWithDistance(it, gps.fix?.distanceTo(it)) },
            searchedFor = raw.searchedFor,
            loading = raw.loading,
            error = raw.error,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), CityUi())

    private var foreground = false
    private var trackingJob: Job? = null
    private var nearbyJob: Job? = null
    private var cityJob: Job? = null
    private var lastGeocodeFix: LocationFix? = null

    init {
        viewModelScope.launch {
            val stored = prefsStore.prefs.first()
            _live.value = stored.live
            _radius.value = stored.radiusMeters
            if (_gps.value.permissionGranted) bootstrapLocation()
            updateTracking()
        }
    }

    // ---- Lifecycle & permission ----

    fun setForeground(value: Boolean) {
        foreground = value
        updateTracking()
    }

    fun onPermissionResult() {
        val granted = tracker.hasPermission()
        val wasGranted = _gps.value.permissionGranted
        _gps.update { it.copy(permissionGranted = granted) }
        if (granted && !wasGranted) {
            viewModelScope.launch { bootstrapLocation() }
        }
        updateTracking()
    }

    private suspend fun bootstrapLocation() {
        _gps.update { it.copy(locating = true) }
        tracker.lastKnown()?.let { onFix(it) }
        tracker.currentFix()?.let { onFix(it) }
        _gps.update { it.copy(locating = false) }
    }

    private fun updateTracking() {
        val shouldTrack = foreground && _live.value && _gps.value.permissionGranted
        if (shouldTrack && trackingJob?.isActive != true) {
            trackingJob = viewModelScope.launch {
                runCatching { tracker.updates().collect { onFix(it) } }
            }
        } else if (!shouldTrack) {
            trackingJob?.cancel()
            trackingJob = null
        }
    }

    private fun onFix(fix: LocationFix) {
        _gps.update { it.copy(fix = fix) }
        maybeReverseGeocode(fix)
        val origin = nearbyRaw.value.fetchOrigin
        // Tier 2: only hit the Places API on the first fix, or after a 200 m move while Live is ON.
        val movedEnough = origin != null && GeoMath.distanceMeters(origin.lat, origin.lng, fix.lat, fix.lng) >= REFETCH_DISTANCE_METERS
        if (origin == null && !nearbyRaw.value.loading) {
            fetchNearby(force = false)
        } else if (_live.value && movedEnough) {
            fetchNearby(force = false)
        }
    }

    private fun maybeReverseGeocode(fix: LocationFix) {
        val last = lastGeocodeFix
        if (last != null && GeoMath.distanceMeters(last.lat, last.lng, fix.lat, fix.lng) < GEOCODE_DISTANCE_METERS) return
        lastGeocodeFix = fix
        viewModelScope.launch {
            val result = runCatching { tracker.reverseGeocode(fix.lat, fix.lng) }.getOrNull() ?: return@launch
            _gps.update { it.copy(addressLine = result.first, city = result.second ?: it.city) }
        }
    }

    // ---- User actions ----

    fun selectTab(tab: AppTab) {
        _tab.value = tab
        when (tab) {
            AppTab.NEARBY -> if (nearbyRaw.value.fetchOrigin == null) fetchNearby(force = false)
            AppTab.CITY -> if (cityRaw.value.searchedFor == null) searchCity()
        }
    }

    fun setTheme(theme: AppThemeId) = viewModelScope.launch { prefsStore.setTheme(theme) }

    fun toggleLanguage() = viewModelScope.launch { prefsStore.setBilingual(!prefs.value.bilingual) }

    fun setViewMode(mode: ViewMode) = viewModelScope.launch { prefsStore.setViewMode(mode) }

    fun toggleLive() {
        _live.value = !_live.value
        viewModelScope.launch { prefsStore.setLive(_live.value) }
        updateTracking()
    }

    fun setRadius(meters: Int) {
        if (meters == _radius.value) return
        _radius.value = meters
        viewModelScope.launch { prefsStore.setRadius(meters) }
        fetchNearby(force = false)
    }

    fun refresh() {
        viewModelScope.launch {
            if (_gps.value.permissionGranted) {
                _gps.update { it.copy(locating = true) }
                tracker.currentFix()?.let { fix ->
                    _gps.update { it.copy(fix = fix) }
                    maybeReverseGeocode(fix)
                }
                _gps.update { it.copy(locating = false) }
            }
            if (_tab.value == AppTab.NEARBY) fetchNearby(force = true) else searchCity(force = true)
        }
    }

    fun selectCategory(category: PlaceCategory?) {
        nearbyRaw.update { it.copy(selectedCategory = category) }
        if (category != null) fetchCategory(category)
    }

    fun setFilterText(text: String) {
        nearbyRaw.update {
            it.copy(filterText = text, queryMatchIds = if (text.trim() == it.submittedQuery) it.queryMatchIds else emptySet())
        }
    }

    /** Search-key on the filter bar: also asks Places for that text near you (one call, cached). */
    fun submitFilter() {
        val query = nearbyRaw.value.filterText.trim()
        if (query.length < 2) return
        nearbyRaw.update { it.copy(submittedQuery = query) }
        fetchQuery(query)
    }

    fun setCityInput(text: String) = cityRaw.update { it.copy(cityInput = text) }

    fun selectTopic(topic: CityTopic) {
        cityRaw.update { it.copy(topic = topic) }
        searchCity()
    }

    fun openPlace(place: Place) {
        _selectedPlace.value = place
    }

    fun closePlace() {
        _selectedPlace.value = null
    }

    fun enableDemo() {
        if (!canUseDemo) return
        _demoMode.value = true
        fetchNearby(force = true)
        if (cityRaw.value.searchedFor != null || _tab.value == AppTab.CITY) searchCity(force = true)
    }

    // ---- Fetching ----

    private fun fetchNearby(force: Boolean) {
        val fix = _gps.value.fix ?: return
        if (!api.hasKey && !_demoMode.value) {
            nearbyRaw.update { it.copy(error = null, loading = false) }
            return
        }
        val radius = _radius.value
        val snapshot = nearbyRaw.value
        nearbyJob?.cancel()
        nearbyJob = viewModelScope.launch {
            nearbyRaw.update { it.copy(loading = true, error = null) }
            try {
                val (merged, queryIds) = coroutineScope {
                    val base = async { loadNearby(fix, radius, emptyList(), force) }
                    val category = snapshot.selectedCategory?.let { async { loadNearby(fix, radius, it.searchTypes, false) } }
                    val query = snapshot.submittedQuery.takeIf { it.isNotBlank() }?.let { async { loadText(it, fix, radius) } }
                    val queryResults = query?.await().orEmpty()
                    val all = LinkedHashMap<String, Place>().apply {
                        base.await().forEach { put(it.id, it) }
                        category?.await()?.forEach { put(it.id, it) }
                        queryResults.forEach { put(it.id, it) }
                    }
                    all to queryResults.map { it.id }.toSet()
                }
                nearbyRaw.update { it.copy(places = merged, fetchOrigin = fix, loading = false, queryMatchIds = queryIds) }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                nearbyRaw.update { it.copy(loading = false, error = e.message ?: "Could not load places", fetchOrigin = fix) }
            }
            publishQuota()
        }
    }

    private fun fetchCategory(category: PlaceCategory) {
        val fix = nearbyRaw.value.fetchOrigin ?: _gps.value.fix ?: return
        if (!api.hasKey && !_demoMode.value) return
        val radius = _radius.value
        viewModelScope.launch {
            nearbyRaw.update { it.copy(loading = true) }
            try {
                val extra = loadNearby(fix, radius, category.searchTypes, false)
                nearbyRaw.update { raw -> raw.copy(places = raw.places + extra.associateBy { it.id }, loading = false) }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                nearbyRaw.update { it.copy(loading = false, error = e.message) }
            }
            publishQuota()
        }
    }

    private fun fetchQuery(query: String) {
        val fix = _gps.value.fix ?: return
        if (!api.hasKey && !_demoMode.value) return
        val radius = _radius.value
        viewModelScope.launch {
            nearbyRaw.update { it.copy(loading = true) }
            try {
                val found = loadText(query, fix, radius)
                nearbyRaw.update { raw ->
                    raw.copy(
                        places = raw.places + found.associateBy { it.id },
                        queryMatchIds = found.map { it.id }.toSet(),
                        loading = false,
                    )
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                nearbyRaw.update { it.copy(loading = false, error = e.message) }
            }
            publishQuota()
        }
    }

    fun searchCity(force: Boolean = false) {
        val raw = cityRaw.value
        val fix = _gps.value.fix
        val cityName = raw.cityInput.trim().ifBlank { _gps.value.city.orEmpty() }
        if (cityName.isBlank() && fix == null) {
            cityRaw.update { it.copy(error = "Type a city name, or allow location to explore your own city.") }
            return
        }
        if (!api.hasKey && !_demoMode.value) return
        val query = raw.topic.query(cityName)
        cityJob?.cancel()
        cityJob = viewModelScope.launch {
            cityRaw.update { it.copy(loading = true, error = null) }
            try {
                val places = if (_demoMode.value) {
                    DemoPlaces.city(fix?.lat ?: 12.9716, fix?.lng ?: 77.5946, raw.topic)
                } else if (cityName.isBlank() && fix != null) {
                    // No city known: lean towards the GPS point with a wide 40 km bias (a bias, not a bound).
                    api.searchText(query, fix.lat, fix.lng, CITY_BIAS_METERS, force)
                } else {
                    // Whole-city search: no location bounds, so landmarks 10–40 km away still show up.
                    api.searchText(query, null, null, null, force)
                }
                cityRaw.update { it.copy(places = places, searchedFor = cityName.ifBlank { "your area" }, loading = false) }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                cityRaw.update { it.copy(loading = false, error = e.message ?: "Search failed", searchedFor = cityName) }
            }
            publishQuota()
        }
    }

    private suspend fun loadNearby(fix: LocationFix, radius: Int, types: List<String>, force: Boolean): List<Place> =
        if (_demoMode.value) DemoPlaces.around(fix.lat, fix.lng, radius, types)
        else api.searchNearby(fix.lat, fix.lng, radius, types, force)

    private suspend fun loadText(query: String, fix: LocationFix, radius: Int): List<Place> =
        if (_demoMode.value) DemoPlaces.around(fix.lat, fix.lng, radius, emptyList()).filter { it.matchesText(query) }
        else api.searchText(query, fix.lat, fix.lng, radius)

    private fun publishQuota() {
        _quota.value = QuotaStats(api.networkCalls, api.cacheHits, System.currentTimeMillis())
    }

    companion object {
        const val REFETCH_DISTANCE_METERS = 200.0
        private const val GEOCODE_DISTANCE_METERS = 150.0
        private const val CITY_BIAS_METERS = 40_000

        fun buildNearbyUi(raw: NearbyRaw, fix: LocationFix?, radius: Int): NearbyUi {
            val withDistance = raw.places.values
                .map { PlaceWithDistance(it, fix?.distanceTo(it)) }
                // Keep a small margin so places near the edge do not flicker while walking.
                .filter { it.distanceMeters == null || it.distanceMeters <= radius * 1.15 }
            val text = raw.filterText.trim()
            val textFiltered = if (text.isEmpty()) withDistance else withDistance.filter {
                it.place.matchesText(text) || it.place.id in raw.queryMatchIds
            }
            val counts = PlaceCategory.entries.mapNotNull { category ->
                val count = textFiltered.count { category in it.place.categories }
                if (count > 0) CategoryChip(category, count) else null
            }.sortedByDescending { it.count }
            val chips = listOf(CategoryChip(null, textFiltered.size)) + counts
            val visible = textFiltered
                .filter { raw.selectedCategory == null || raw.selectedCategory in it.place.categories }
                .sortedBy { it.distanceMeters ?: Double.MAX_VALUE }
            return NearbyUi(
                places = visible,
                chips = chips,
                selectedCategory = raw.selectedCategory,
                filterText = raw.filterText,
                loading = raw.loading,
                error = raw.error,
                hasFetched = raw.fetchOrigin != null,
            )
        }
    }
}

fun LocationFix.distanceTo(place: Place): Double = GeoMath.distanceMeters(lat, lng, place.lat, place.lng)

fun Place.matchesText(text: String): Boolean {
    val needle = text.trim().lowercase()
    if (needle.isEmpty()) return true
    return name.lowercase().contains(needle) ||
        address.lowercase().contains(needle) ||
        summary.orEmpty().lowercase().contains(needle) ||
        types.any { it.replace('_', ' ').contains(needle) } ||
        categories.any { it.english.lowercase().contains(needle) || it.hindi.contains(needle) }
}
