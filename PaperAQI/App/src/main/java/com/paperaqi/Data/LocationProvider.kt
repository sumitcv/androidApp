package com.paperaqi.Data

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Address
import android.location.Geocoder
import android.location.Location
import android.location.LocationManager
import android.os.Build
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import com.paperaqi.Domain.GeoPlace
import com.paperaqi.Domain.GeocodeMatch
import com.paperaqi.Domain.PREFERRED_COUNTRY_CODE
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale
import kotlin.coroutines.resume

class LocationProvider(context: Context) {

    private val appContext = context.applicationContext
    private val fusedClient = LocationServices.getFusedLocationProviderClient(appContext)
    private val locationManager = appContext.getSystemService(Context.LOCATION_SERVICE) as LocationManager

    fun hasPermission(): Boolean =
        ContextCompat.checkSelfPermission(appContext, Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(appContext, Manifest.permission.ACCESS_COARSE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED

    fun isLocationEnabled(): Boolean = LocationManagerCompat.isLocationEnabled(locationManager)

    /** Fresh fix (balanced power, ~city-block accuracy is plenty for AQI) with last-known fallback. */
    @SuppressLint("MissingPermission")
    suspend fun currentLocation(): Location? {
        if (!hasPermission()) return null
        val tokenSource = CancellationTokenSource()
        val fresh = try {
            withTimeoutOrNull(LOCATION_TIMEOUT_MS) {
                fusedClient.getCurrentLocation(Priority.PRIORITY_BALANCED_POWER_ACCURACY, tokenSource.token).await()
            }
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            null
        } finally {
            tokenSource.cancel()
        }
        if (fresh != null) return fresh
        return try {
            fusedClient.lastLocation.await()
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            null
        }
    }

    /** Reverse-geocodes to "Area, City" using the platform Geocoder (no API key). */
    suspend fun placeName(latitude: Double, longitude: Double): String? {
        val address = reverseGeocode(latitude, longitude) ?: return null
        val area = address.subLocality
        val city = address.locality ?: address.subAdminArea ?: address.adminArea
        return when {
            area != null && city != null && area != city -> "$area, $city"
            city != null -> city
            area != null -> area
            else -> address.featureName
        }
    }

    /** Fallback forward geocoder for neighbourhood names Open-Meteo doesn't know. */
    suspend fun geocodeName(query: String): GeocodeMatch? {
        val address = forwardGeocode(query) ?: return null
        val name = address.subLocality ?: address.locality ?: address.featureName ?: query
        val region = listOfNotNull(
            address.locality.takeIf { it != name },
            address.adminArea,
            address.countryName
        ).filter { it.isNotBlank() }.distinct().joinToString(", ")
        return GeocodeMatch(GeoPlace(name, region, address.latitude, address.longitude), address.countryCode)
    }

    private suspend fun reverseGeocode(latitude: Double, longitude: Double): Address? {
        if (!Geocoder.isPresent()) return null
        val geocoder = Geocoder(appContext, Locale.getDefault())
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            withTimeoutOrNull(GEOCODER_TIMEOUT_MS) {
                suspendCancellableCoroutine { continuation ->
                    geocoder.getFromLocation(latitude, longitude, 1, object : Geocoder.GeocodeListener {
                        override fun onGeocode(addresses: MutableList<Address>) {
                            if (continuation.isActive) continuation.resume(addresses.firstOrNull())
                        }

                        override fun onError(errorMessage: String?) {
                            if (continuation.isActive) continuation.resume(null)
                        }
                    })
                }
            }
        } else {
            withContext(Dispatchers.IO) {
                runCatching {
                    @Suppress("DEPRECATION")
                    geocoder.getFromLocation(latitude, longitude, 1)?.firstOrNull()
                }.getOrNull()
            }
        }
    }

    private suspend fun forwardGeocode(query: String): Address? {
        if (!Geocoder.isPresent()) return null
        val geocoder = Geocoder(appContext, Locale.getDefault())
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            withTimeoutOrNull(GEOCODER_TIMEOUT_MS) {
                suspendCancellableCoroutine { continuation ->
                    geocoder.getFromLocationName(query, GEOCODER_CANDIDATES, object : Geocoder.GeocodeListener {
                        override fun onGeocode(addresses: MutableList<Address>) {
                            if (continuation.isActive) {
                                continuation.resume(pickAddress(addresses))
                            }
                        }

                        override fun onError(errorMessage: String?) {
                            if (continuation.isActive) continuation.resume(null)
                        }
                    })
                }
            }
        } else {
            withContext(Dispatchers.IO) {
                runCatching {
                    @Suppress("DEPRECATION")
                    geocoder.getFromLocationName(query, GEOCODER_CANDIDATES)?.let { pickAddress(it) }
                }.getOrNull()
            }
        }
    }

    private fun pickAddress(addresses: List<Address>): Address? {
        val located = addresses.filter { it.hasLatitude() && it.hasLongitude() }
        return located.firstOrNull { it.countryCode.equals(PREFERRED_COUNTRY_CODE, ignoreCase = true) }
            ?: located.firstOrNull()
    }

    private companion object {
        const val GEOCODER_CANDIDATES = 5
        const val LOCATION_TIMEOUT_MS = 15_000L
        const val GEOCODER_TIMEOUT_MS = 8_000L
    }
}
