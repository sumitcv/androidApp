package com.local.nammametropulse.data

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.os.Looper
import androidx.core.content.ContextCompat
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.local.nammametropulse.domain.LocationRepository
import com.local.nammametropulse.domain.UserLocation
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await

/** GPS through Google Play Services' FusedLocationProviderClient. */
class FusedLocationRepository(context: Context) : LocationRepository {

    private val appContext = context.applicationContext
    private val client = LocationServices.getFusedLocationProviderClient(appContext)

    override fun hasPermission(): Boolean =
        isGranted(Manifest.permission.ACCESS_FINE_LOCATION) || isGranted(Manifest.permission.ACCESS_COARSE_LOCATION)

    @SuppressLint("MissingPermission") // checked by hasPermission() just above
    override fun updates(intervalMillis: Long): Flow<UserLocation> = callbackFlow {
        if (!hasPermission()) {
            close()
            return@callbackFlow
        }
        val request = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, intervalMillis)
            .setMinUpdateIntervalMillis(MIN_UPDATE_INTERVAL_MS)
            .build()
        val callback = object : LocationCallback() {
            override fun onLocationResult(result: LocationResult) {
                result.locations.forEach { trySend(it.toUserLocation()) }
            }
        }
        client.requestLocationUpdates(request, callback, Looper.getMainLooper())
        awaitClose { client.removeLocationUpdates(callback) }
    }

    @SuppressLint("MissingPermission") // checked by hasPermission() just below
    override suspend fun lastKnown(): UserLocation? {
        if (!hasPermission()) return null
        return try {
            client.lastLocation.await()?.toUserLocation()
        } catch (e: Exception) {
            null
        }
    }

    private fun isGranted(permission: String): Boolean =
        ContextCompat.checkSelfPermission(appContext, permission) == PackageManager.PERMISSION_GRANTED

    private companion object {
        const val MIN_UPDATE_INTERVAL_MS = 1_000L
    }
}

fun Location.toUserLocation() =
    UserLocation(latitude, longitude, if (hasAccuracy()) accuracy else Float.MAX_VALUE, time, if (hasSpeed()) speed else null)

/** The platform's own great-circle distance, as the requirement asks for (`Location.distanceBetween`). */
fun androidDistanceMeters(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Float {
    val result = FloatArray(1)
    Location.distanceBetween(lat1, lon1, lat2, lon2, result)
    return result[0]
}
