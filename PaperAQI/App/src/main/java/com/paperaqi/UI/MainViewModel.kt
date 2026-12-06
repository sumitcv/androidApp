package com.paperaqi.UI

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.paperaqi.Data.AirWeatherRepository
import com.paperaqi.Data.DataUnavailableException
import com.paperaqi.Data.LocationProvider
import com.paperaqi.Data.NetworkModule
import com.paperaqi.Data.PinnedCityStore
import com.paperaqi.Domain.GeoPlace
import com.paperaqi.Domain.HeroData
import com.paperaqi.Domain.LocationIssue
import com.paperaqi.Domain.PinnedCity
import com.paperaqi.Domain.PinnedSort
import com.paperaqi.Domain.SortField
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import retrofit2.HttpException
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.Locale

data class UIState(
    val hero: HeroData? = null,
    val heroIsCached: Boolean = false,
    val isHeroLoading: Boolean = false,
    val heroError: String? = null,
    val locationIssue: LocationIssue? = null,
    val pinned: List<PinnedCity> = emptyList(),
    val pinnedSort: PinnedSort = PinnedSort(),
    val refreshingIds: Set<String> = emptySet(),
    val searchQuery: String = "",
    val isSearching: Boolean = false,
    val message: String? = null
)

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = AirWeatherRepository(NetworkModule.openMeteoAPI)
    private val store = PinnedCityStore(application)
    private val locationProvider = LocationProvider(application)

    private val _uiState = MutableStateFlow(UIState())
    val uiState: StateFlow<UIState> = _uiState.asStateFlow()

    private var heroJob: Job? = null
    private var searchJob: Job? = null
    private val pinnedJobs = mutableMapOf<String, Deferred<Boolean>>()

    init {
        viewModelScope.launch {
            val cached = store.loadHeroCache() ?: return@launch
            _uiState.update { state ->
                if (state.hero == null) state.copy(hero = cached, heroIsCached = true) else state
            }
        }
        viewModelScope.launch {
            var isFirstEmission = true
            store.pinnedCities.collect { list ->
                _uiState.update { it.copy(pinned = list) }
                if (isFirstEmission) {
                    isFirstEmission = false
                    list.forEach { launchPinnedRefresh(it, silent = true) }
                }
            }
        }
        viewModelScope.launch {
            store.pinnedSort.collect { sort -> _uiState.update { it.copy(pinnedSort = sort) } }
        }
    }

    fun onSortSelected(field: SortField) {
        val newSort = _uiState.value.pinnedSort.select(field)
        _uiState.update { it.copy(pinnedSort = newSort) }
        viewModelScope.launch { store.saveSort(newSort) }
    }

    // ---------------- Hero (GPS) ----------------

    fun onPermissionResult(granted: Boolean) {
        if (granted) {
            refreshHero()
        } else {
            _uiState.update { it.copy(locationIssue = LocationIssue.PERMISSION_DENIED) }
        }
    }

    /** Called on every resume once permission has been asked; refreshes only when needed. */
    fun onResumed(hasPermission: Boolean) {
        if (!hasPermission) {
            _uiState.update { it.copy(locationIssue = LocationIssue.PERMISSION_DENIED) }
            return
        }
        val state = _uiState.value
        val fetchedAt = state.hero?.snapshot?.fetchedAtMillis ?: 0L
        val isStale = System.currentTimeMillis() - fetchedAt > HERO_STALE_MS
        if (state.hero == null || state.heroIsCached || state.locationIssue != null || isStale) {
            refreshHero()
        }
    }

    fun refreshHero() {
        if (heroJob?.isActive == true) return
        heroJob = viewModelScope.launch {
            _uiState.update { it.copy(isHeroLoading = true, heroError = null) }
            try {
                if (!locationProvider.hasPermission()) {
                    _uiState.update { it.copy(locationIssue = LocationIssue.PERMISSION_DENIED) }
                    return@launch
                }
                if (!locationProvider.isLocationEnabled()) {
                    _uiState.update { it.copy(locationIssue = LocationIssue.LOCATION_OFF) }
                    return@launch
                }
                val location = locationProvider.currentLocation()
                if (location == null) {
                    _uiState.update { it.copy(locationIssue = LocationIssue.UNAVAILABLE) }
                    return@launch
                }
                val latitude = location.latitude
                val longitude = location.longitude
                val (snapshot, placeName) = coroutineScope {
                    val snapshotDeferred = async { repository.fetchSnapshot(latitude, longitude) }
                    val nameDeferred = async { locationProvider.placeName(latitude, longitude) }
                    snapshotDeferred.await() to nameDeferred.await()
                }
                val hero = HeroData(
                    placeName = placeName ?: String.format(Locale.US, "%.3f, %.3f", latitude, longitude),
                    latitude = latitude,
                    longitude = longitude,
                    snapshot = snapshot
                )
                _uiState.update {
                    it.copy(hero = hero, heroIsCached = false, locationIssue = null, heroError = null)
                }
                store.saveHeroCache(hero)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val reason = errorText(e)
                _uiState.update { state ->
                    if (state.hero != null) {
                        state.copy(heroIsCached = true, locationIssue = null, message = "$reason — showing cached data")
                    } else {
                        state.copy(heroError = reason, locationIssue = null)
                    }
                }
            } finally {
                _uiState.update { it.copy(isHeroLoading = false) }
            }
        }
    }

    // ---------------- Search & pin ----------------

    fun onSearchQueryChange(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
    }

    fun clearSearch() {
        _uiState.update { it.copy(searchQuery = "") }
    }

    fun search() {
        val query = _uiState.value.searchQuery.trim()
        if (query.length < 2) {
            postMessage("Type at least 2 letters of a city or area")
            return
        }
        if (searchJob?.isActive == true) return
        searchJob = viewModelScope.launch {
            _uiState.update { it.copy(isSearching = true) }
            try {
                val place = findPlace(query)
                if (place == null) {
                    postMessage("No place found for “$query”")
                    return@launch
                }
                val city = PinnedCity.fromPlace(place)
                val alreadyPinned = _uiState.value.pinned.firstOrNull { it.id == city.id }
                _uiState.update { it.copy(searchQuery = "") }
                if (alreadyPinned != null) {
                    postMessage("${alreadyPinned.name} is already pinned — refreshing")
                    launchPinnedRefresh(alreadyPinned, silent = false)
                } else {
                    store.update { list -> listOf(city) + list.filterNot { it.id == city.id } }
                    launchPinnedRefresh(city, silent = false)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                postMessage("Search failed: ${errorText(e)}")
            } finally {
                _uiState.update { it.copy(isSearching = false) }
            }
        }
    }

    /**
     * Open-Meteo's gazetteer misses common aliases ("Bangalore" only matches a town in Pakistan),
     * so a non-Indian Open-Meteo hit is cross-checked with the platform Geocoder, which knows them.
     */
    private suspend fun findPlace(query: String): GeoPlace? {
        val openMeteoMatch = repository.geocode(query)
        if (openMeteoMatch?.isPreferredCountry == true) return openMeteoMatch.place
        val platformMatch = locationProvider.geocodeName(query)
        return when {
            platformMatch?.isPreferredCountry == true -> platformMatch.place
            openMeteoMatch != null -> openMeteoMatch.place
            platformMatch != null -> platformMatch.place
            else -> query.substringBefore(',').trim()
                .takeIf { query.contains(',') && it.length >= 2 }
                ?.let { repository.geocode(it)?.place }
        }
    }

    // ---------------- Pinned table ----------------

    fun refreshPinned(id: String) {
        val city = _uiState.value.pinned.firstOrNull { it.id == id } ?: return
        launchPinnedRefresh(city, silent = false)
    }

    fun removePinned(id: String) {
        pinnedJobs.remove(id)?.cancel()
        _uiState.update { it.copy(refreshingIds = it.refreshingIds - id) }
        viewModelScope.launch {
            store.update { list -> list.filterNot { it.id == id } }
        }
    }

    /** Refreshes every pinned city in parallel and posts one summary if any of them failed. */
    fun refreshAllPinned() {
        val cities = _uiState.value.pinned
        if (cities.isEmpty()) return
        viewModelScope.launch {
            val failedCount = cities.map { launchPinnedRefresh(it, silent = true) }.awaitAll().count { !it }
            if (failedCount > 0) {
                postMessage("Couldn't refresh $failedCount of ${cities.size} pinned cities — check your connection")
            }
        }
    }

    /** Returns the refresh in flight for [city] (reusing one already running); completes with true on success. */
    private fun launchPinnedRefresh(city: PinnedCity, silent: Boolean): Deferred<Boolean> {
        pinnedJobs[city.id]?.takeIf { it.isActive }?.let { return it }
        val job = viewModelScope.async {
            _uiState.update { it.copy(refreshingIds = it.refreshingIds + city.id) }
            try {
                val snapshot = repository.fetchSnapshot(city.latitude, city.longitude)
                store.update { list ->
                    list.map {
                        if (it.id == city.id) {
                            it.copy(
                                aqi = snapshot.aqi,
                                category = snapshot.category,
                                temperatureC = snapshot.temperatureNow,
                                pm25 = snapshot.pollutants.pm25,
                                updatedAtMillis = snapshot.fetchedAtMillis
                            )
                        } else {
                            it
                        }
                    }
                }
                true
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (!silent) postMessage("Couldn't refresh ${city.name}: ${errorText(e)}")
                false
            } finally {
                _uiState.update { it.copy(refreshingIds = it.refreshingIds - city.id) }
                pinnedJobs.remove(city.id)
            }
        }
        pinnedJobs[city.id] = job
        return job
    }

    // ---------------- Messages ----------------

    fun consumeMessage() {
        _uiState.update { it.copy(message = null) }
    }

    private fun postMessage(text: String) {
        _uiState.update { it.copy(message = text) }
    }

    private fun errorText(error: Throwable): String = when (error) {
        is UnknownHostException, is ConnectException -> "No internet connection"
        is SocketTimeoutException -> "Connection timed out"
        is DataUnavailableException -> error.message ?: "Data unavailable"
        is HttpException -> "Server error (${error.code()})"
        is IOException -> "Network error"
        else -> error.message ?: "Something went wrong"
    }

    private companion object {
        const val HERO_STALE_MS = 10 * 60 * 1000L
    }
}
