package com.nearpulse.app

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Address
import android.location.Geocoder
import android.location.Location
import android.os.Build
import android.os.Looper
import androidx.core.content.ContextCompat
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume

data class LocationFix(val lat: Double, val lng: Double, val accuracyMeters: Float, val timeMillis: Long)

/** Fused location wrapper: a 4-second update stream, one-shot fixes and free on-device reverse geocoding. */
class LocationTracker(private val context: Context) {

    private val client = LocationServices.getFusedLocationProviderClient(context)

    fun hasPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

    @SuppressLint("MissingPermission")
    fun updates(intervalMillis: Long = UPDATE_INTERVAL_MILLIS): Flow<LocationFix> = callbackFlow {
        val request = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, intervalMillis)
            .setMinUpdateIntervalMillis(intervalMillis)
            .setWaitForAccurateLocation(false)
            .build()
        val callback = object : LocationCallback() {
            override fun onLocationResult(result: LocationResult) {
                result.lastLocation?.let { trySend(it.toFix()) }
            }
        }
        if (hasPermission()) {
            client.requestLocationUpdates(request, callback, Looper.getMainLooper())
        } else {
            close(SecurityException("Location permission missing"))
        }
        awaitClose { client.removeLocationUpdates(callback) }
    }

    @SuppressLint("MissingPermission")
    suspend fun lastKnown(): LocationFix? {
        if (!hasPermission()) return null
        return runCatching { client.lastLocation.await()?.toFix() }.getOrNull()
    }

    @SuppressLint("MissingPermission")
    suspend fun currentFix(): LocationFix? {
        if (!hasPermission()) return null
        val token = CancellationTokenSource()
        return try {
            client.getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, token.token).await()?.toFix()
        } catch (_: Exception) {
            null
        } finally {
            token.cancel()
        }
    }

    /** Locality line such as "Indiranagar, Bengaluru" plus the city name on its own. */
    suspend fun reverseGeocode(lat: Double, lng: Double): Pair<String, String?>? {
        if (!Geocoder.isPresent()) return null
        val geocoder = Geocoder(context)
        val address: Address? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            suspendCancellableCoroutine { cont ->
                geocoder.getFromLocation(lat, lng, 1, object : Geocoder.GeocodeListener {
                    override fun onGeocode(addresses: MutableList<Address>) {
                        if (cont.isActive) cont.resume(addresses.firstOrNull())
                    }

                    override fun onError(errorMessage: String?) {
                        if (cont.isActive) cont.resume(null)
                    }
                })
            }
        } else {
            withContext(Dispatchers.IO) {
                runCatching {
                    @Suppress("DEPRECATION")
                    geocoder.getFromLocation(lat, lng, 1)?.firstOrNull()
                }.getOrNull()
            }
        }
        address ?: return null
        val city = address.locality ?: address.subAdminArea
        val area = address.subLocality ?: address.thoroughfare
        val line = listOfNotNull(area, city).distinct().joinToString(", ")
            .ifBlank { address.getAddressLine(0).orEmpty() }
        return line to city
    }

    private fun Location.toFix() = LocationFix(latitude, longitude, accuracy, time)

    companion object {
        const val UPDATE_INTERVAL_MILLIS = 4_000L
    }
}
