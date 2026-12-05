package com.local.drivetelemetry

import android.app.Application
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** A short message under the tabs. [actionLabel] adds a button, for example RENAME after a spot was saved. */
data class UiMessage(
    val id: Long,
    val text: String,
    val actionLabel: String? = null,
    val spotId: Long? = null,
)

/** Opens a place in Google Maps: the `geo:` link first, then the Google Maps web address. */
object MapsLauncher {
    /** True when something was opened; false when neither a map app nor a browser answered. */
    fun open(context: Context, latitude: Double, longitude: Double, label: String): Boolean {
        val geo = Intent(Intent.ACTION_VIEW, Uri.parse(MapsLinks.geoUri(latitude, longitude, label))).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            context.startActivity(geo)
            return true
        } catch (e: ActivityNotFoundException) {
            // No map app handles geo: links, so try the web address.
        }
        val web = Intent(Intent.ACTION_VIEW, Uri.parse(MapsLinks.webUrl(latitude, longitude))).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return try {
            context.startActivity(web)
            true
        } catch (e: ActivityNotFoundException) {
            false
        }
    }
}

/**
 * State and actions behind the four tabs: trips (with their harsh events), saved spots, and the one-tap
 * "Save Location". Live driving data still comes from [TelemetryHub]; settings from [TripSettings].
 */
class DriveViewModel(application: Application) : AndroidViewModel(application) {

    val settings: TripSettings = TripSettings.get(application)

    private val database = TripDatabase.get(application)
    private val tripDao = database.tripDao()
    private val spotDao = database.spotDao()
    private val eventDao = database.eventDao()

    val trips: StateFlow<List<TripEntity>> =
        tripDao.observeAll().stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyList())

    val eventsByTrip: StateFlow<Map<Long, List<TripEventEntity>>> =
        eventDao.observeAll().map { events -> events.groupBy { it.tripId } }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyMap())

    val spots: StateFlow<List<SavedSpotEntity>> =
        spotDao.observeAll().stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyList())

    private var messageCounter = 0L
    private val mutableMessages = MutableSharedFlow<UiMessage>(extraBufferCapacity = 8)
    val messages: SharedFlow<UiMessage> = mutableMessages.asSharedFlow()

    private fun say(text: String, actionLabel: String? = null, spotId: Long? = null) {
        mutableMessages.tryEmit(UiMessage(++messageCounter, text, actionLabel, spotId))
    }

    /** The newest fix if it is recent enough to mean "here, now". Otherwise tells the driver and returns null. */
    private fun freshFixOrExplain(): LatestFix? {
        val fix = TelemetryHub.latestFix.value
        val isFresh = fix != null && System.currentTimeMillis() - fix.timeMillis <= MAX_FIX_AGE_MS
        if (!isFresh) say("No GPS position yet. Wait for the GPS signal, then try again.")
        return fix.takeIf { isFresh }
    }

    // ---- saved spots --------------------------------------------------------------------------

    /** One tap: stores the newest GPS position with no questions asked. A rename can follow from the message. */
    fun saveCurrentLocation() {
        val fix = freshFixOrExplain() ?: return
        viewModelScope.launch(Dispatchers.IO) {
            val id = spotDao.insert(
                SavedSpotEntity(
                    kind = SpotKind.SAVED,
                    label = "Saved " + SimpleDateFormat("dd MMM, HH:mm", Locale.getDefault()).format(Date(fix.timeMillis)),
                    note = "",
                    latitude = fix.latitude,
                    longitude = fix.longitude,
                    altitudeMeters = fix.altitudeMeters,
                    accuracyMeters = fix.accuracyMeters,
                    timestampMillis = fix.timeMillis,
                    isPinned = false,
                ),
            )
            say("Location saved", actionLabel = "RENAME", spotId = id)
        }
    }

    fun renameSpot(id: Long, label: String, note: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val spot = spotDao.getById(id) ?: return@launch
            spotDao.update(spot.copy(label = label.trim().ifBlank { spot.label }, note = note.trim()))
        }
    }

    fun deleteSpot(id: Long) {
        viewModelScope.launch(Dispatchers.IO) { spotDao.delete(id) }
    }

    fun togglePin(spot: SavedSpotEntity) {
        viewModelScope.launch(Dispatchers.IO) { spotDao.update(spot.copy(isPinned = !spot.isPinned)) }
    }

    /** Moves a saved spot (typically the parking spot) to where the car is now. */
    fun updateSpotToCurrentLocation(spot: SavedSpotEntity) {
        val fix = freshFixOrExplain() ?: return
        viewModelScope.launch(Dispatchers.IO) {
            spotDao.update(
                spot.copy(
                    latitude = fix.latitude,
                    longitude = fix.longitude,
                    altitudeMeters = fix.altitudeMeters,
                    accuracyMeters = fix.accuracyMeters,
                    timestampMillis = fix.timeMillis,
                ),
            )
            say(if (spot.kind == SpotKind.PARKING) "Parking spot updated" else "Spot updated")
        }
    }

    fun openInMaps(context: Context, spot: SavedSpotEntity) {
        if (!MapsLauncher.open(context, spot.latitude, spot.longitude, spot.label)) say("No map app or browser was found to open this place.")
    }

    // ---- trips --------------------------------------------------------------------------------

    fun deleteTrip(trip: TripEntity) {
        TripDatabase.writeScope.launch { tripDao.delete(trip) }
    }

    fun exportTrip(trip: TripEntity) {
        viewModelScope.launch { TripCSVExporter.share(getApplication(), trip) }
    }

    private companion object {
        const val STOP_TIMEOUT_MS = 5_000L

        /** A saved position must not be older than this, or it would not mean "here". */
        const val MAX_FIX_AGE_MS = 120_000L
    }
}
