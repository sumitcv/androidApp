package com.routefinderx.app

import android.Manifest
import android.app.Application
import android.content.Context
import android.content.pm.PackageManager
import android.location.LocationManager
import android.text.format.DateUtils
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import java.io.IOException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONException

enum class SearchField { SOURCE, DESTINATION }

enum class AppScreen { SEARCH, PATH, TRAFFIC }

data class FieldState(val text: String = "", val place: Place? = null)

data class RouteUIState(
    val screen: AppScreen = AppScreen.SEARCH,
    val source: FieldState = FieldState(),
    val destination: FieldState = FieldState(),
    val activeField: SearchField? = null,
    val suggestions: List<Place> = emptyList(),
    val suggestionNote: String = "",
    val isSearching: Boolean = false,
    val message: String = "",
    val routes: List<RouteOption> = emptyList(),
    val selectedRoute: RouteOption? = null,
    val hasTrafficKey: Boolean = false,
)

class RouteViewModel(application: Application) : AndroidViewModel(application) {
    private val placeService = PlaceService()
    private val tomTomService = TomTomService()
    private val osrmService = OSRMService()
    private val routeDAO = RouteDatabase.create(application).routeDAO()
    private val preferences = application.getSharedPreferences("settings", Context.MODE_PRIVATE)
    private val mutableState = MutableStateFlow(RouteUIState(hasTrafficKey = getTrafficKey().isNotEmpty()))
    val state = mutableState.asStateFlow()
    private var suggestionJob: Job? = null
    private var searchJob: Job? = null

    fun changeText(field: SearchField, text: String) {
        searchJob?.cancel()
        setField(field, FieldState(text))
        mutableState.update { it.copy(activeField = field, routes = emptyList(), message = "", isSearching = false) }
        loadSuggestions(text)
    }

    fun focusField(field: SearchField) {
        mutableState.update { it.copy(activeField = field, suggestions = emptyList(), suggestionNote = "") }
        val current = getField(field)
        loadSuggestions(if (current.place == null) current.text else "")
    }

    private fun loadSuggestions(text: String) {
        suggestionJob?.cancel()
        suggestionJob = viewModelScope.launch {
            val query = text.trim()
            val recent = routeDAO.getRecentPlaces().map { Place(it.name, it.detail, GeoPoint(it.latitude, it.longitude)) }
            val matches = recent.filter { it.name.contains(query, ignoreCase = true) }
            mutableState.update { it.copy(suggestions = matches, suggestionNote = "") }
            if (query.length < MIN_QUERY_LENGTH) return@launch
            delay(TYPING_PAUSE_MILLIS)
            try {
                val places = placeService.findPlaces(query, getNearPoint(recent))
                val all = (matches + places).distinctBy { it.name to it.detail }
                mutableState.update { it.copy(suggestions = all, suggestionNote = if (all.isEmpty()) "No place found. Try another spelling." else "") }
            } catch (_: IOException) {
                mutableState.update { it.copy(suggestionNote = "Could not load suggestions. Check your internet.") }
            } catch (_: JSONException) {
                mutableState.update { it.copy(suggestionNote = "Could not load suggestions. Try again.") }
            }
        }
    }

    fun choosePlace(place: Place) {
        val field = mutableState.value.activeField ?: return
        suggestionJob?.cancel()
        setField(field, FieldState(place.name, place))
        closeSuggestions()
        viewModelScope.launch { rememberPlace(place) }
    }

    fun closeSuggestions() {
        suggestionJob?.cancel()
        mutableState.update { it.copy(activeField = null, suggestions = emptyList(), suggestionNote = "") }
    }

    fun searchRoutes() {
        closeSuggestions()
        val current = mutableState.value
        if (current.source.text.isBlank() || current.destination.text.isBlank()) {
            mutableState.update { it.copy(message = "Enter both From and To.") }
            return
        }
        searchJob?.cancel()
        mutableState.update { it.copy(isSearching = true, routes = emptyList(), message = "Finding routes…") }
        searchJob = viewModelScope.launch {
            try {
                val source = resolvePlace(SearchField.SOURCE) ?: return@launch
                val destination = resolvePlace(SearchField.DESTINATION) ?: return@launch
                loadRoutes(source, destination)
            } catch (_: IOException) {
                mutableState.update { it.copy(message = "Could not connect. Check your internet and try again.") }
            } catch (_: JSONException) {
                mutableState.update { it.copy(message = "No driving route found between these places.") }
            } finally {
                if (searchJob?.isCancelled != true) mutableState.update { it.copy(isSearching = false) }
            }
        }
    }

    /** Uses the chosen suggestion, or the best match when the user typed a name and pressed Search. */
    private suspend fun resolvePlace(field: SearchField): Place? {
        val current = getField(field)
        current.place?.let { return it }
        val recent = routeDAO.getRecentPlaces().map { Place(it.name, it.detail, GeoPoint(it.latitude, it.longitude)) }
        val place = placeService.findPlaces(current.text, getNearPoint(recent)).firstOrNull()
        if (place == null) {
            mutableState.update { it.copy(message = "Could not find “${current.text}”. Pick a suggestion.") }
            return null
        }
        setField(field, FieldState(place.name, place))
        rememberPlace(place)
        return place
    }

    private suspend fun loadRoutes(source: Place, destination: Place) {
        val searchKey = "${source.point}|${destination.point}"
        try {
            var notice = "Without live traffic."
            val trafficKey = getTrafficKey()
            if (trafficKey.isNotEmpty()) {
                try {
                    val routes = tomTomService.findRoutes(source.point, destination.point, trafficKey)
                    showRoutes(routes, "With live traffic.")
                    saveRoutes(searchKey, routes)
                    return
                } catch (exception: HTTPStatusException) {
                    notice = if (exception.status == 401 || exception.status == 403) {
                        "Live traffic key not accepted, so these are without traffic."
                    } else {
                        "Live traffic not available now, so these are without traffic."
                    }
                }
            }
            osrmService.findRoutes(source.point, destination.point) { routes ->
                showRoutes(routes, "$notice Looking for more…")
                saveRoutes(searchKey, routes)
            }
            showRoutes(mutableState.value.routes, notice)
        } catch (exception: IOException) {
            val saved = routeDAO.getSearch(searchKey) ?: throw exception
            val age = DateUtils.getRelativeTimeSpanString(saved.savedAt)
            showRoutes(JSONArray(saved.routesJSON).mapObjects { it.toRouteOption() }, "Could not connect. Saved $age.")
        }
    }

    private fun showRoutes(routes: List<RouteOption>, note: String) {
        val count = if (routes.size == 1) "1 route." else "${routes.size} routes, fastest first."
        mutableState.update { it.copy(routes = routes, message = "$count $note") }
    }

    private suspend fun saveRoutes(searchKey: String, routes: List<RouteOption>) {
        routeDAO.saveSearch(SavedSearch(searchKey, JSONArray(routes.map { it.toJSON() }).toString(), System.currentTimeMillis()))
    }

    private suspend fun rememberPlace(place: Place) {
        routeDAO.savePlace(
            RecentPlace(place.point.toString(), place.name, place.detail, place.point.latitude, place.point.longitude, System.currentTimeMillis()),
        )
    }

    private fun getNearPoint(recent: List<Place>): GeoPoint? {
        val application = getApplication<Application>()
        if (application.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
            val manager = application.getSystemService(LocationManager::class.java)
            val location = manager.getProviders(true).mapNotNull { provider ->
                try {
                    manager.getLastKnownLocation(provider)
                } catch (_: SecurityException) {
                    null
                }
            }.maxByOrNull { it.time }
            if (location != null) return GeoPoint(location.latitude, location.longitude)
        }
        return recent.firstOrNull()?.point
    }

    fun openRoute(route: RouteOption) = mutableState.update { it.copy(screen = AppScreen.PATH, selectedRoute = route) }

    fun openTraffic() = mutableState.update { it.copy(screen = AppScreen.TRAFFIC) }

    fun goBack() = mutableState.update { it.copy(screen = AppScreen.SEARCH) }

    fun saveTrafficKey(key: String) {
        // Keys hold letters and digits only; dropping the rest removes stray spaces from pasting.
        val cleanKey = key.filter { it.isLetterOrDigit() }
        preferences.edit().putString(KEY_NAME, cleanKey).apply()
        mutableState.update { it.copy(hasTrafficKey = cleanKey.isNotEmpty(), screen = AppScreen.SEARCH, routes = emptyList(), message = "") }
    }

    private fun getTrafficKey(): String = preferences.getString(KEY_NAME, "").orEmpty()

    private fun getField(field: SearchField) = mutableState.value.run { if (field == SearchField.SOURCE) source else destination }

    private fun setField(field: SearchField, value: FieldState) = mutableState.update {
        if (field == SearchField.SOURCE) it.copy(source = value) else it.copy(destination = value)
    }

    private companion object {
        const val KEY_NAME = "tomTomKey"
        const val MIN_QUERY_LENGTH = 3
        const val TYPING_PAUSE_MILLIS = 350L
    }
}
