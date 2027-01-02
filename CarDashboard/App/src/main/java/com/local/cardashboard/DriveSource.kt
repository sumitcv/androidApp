package com.local.cardashboard

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Geocoder
import android.location.GnssStatus
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import java.util.Locale
import java.util.concurrent.Executors

/** Speed, heading, position and street name. GPS runs only while the app is on the screen. */
class DriveSource(private val context: Context, private val onChange: () -> Unit) {
    private val manager = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
    private val meter = TripMeter()
    private var isRunning = false
    var position: Location? = null
        private set
    var heading = 0f
        private set
    var hasHeading = false
        private set
    var satellitesUsed = 0
        private set
    var satellitesSeen = 0
        private set
    var road = ""
        private set
    var area = ""
        private set
    private var lastFixAt = -FRESH

    val isFresh get() = position != null && SystemClock.elapsedRealtime() - lastFixAt < FRESH
    /** null while there is no GPS signal, so an old number never looks like the current speed. */
    val speed get() = if (isFresh) meter.speed else null
    val hasPermission get() = context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
    val isSwitchedOn get() = try { manager.isProviderEnabled(LocationManager.GPS_PROVIDER) } catch (error: Exception) { false }
    val addressText get() = listOf(road, area).filter { it.isNotEmpty() }.distinct().joinToString(", ")

    private val listener = object : LocationListener {
        override fun onLocationChanged(location: Location) = use(location)
        override fun onProviderEnabled(provider: String) = onChange()
        override fun onProviderDisabled(provider: String) = onChange()
        @Deprecated("Needed on Android 9 and older") override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) = Unit
    }
    private val satellites = object : GnssStatus.Callback() {
        override fun onSatelliteStatusChanged(status: GnssStatus) {
            satellitesSeen = status.satelliteCount
            satellitesUsed = (0 until status.satelliteCount).count { status.usedInFix(it) }
        }
    }

    @SuppressLint("MissingPermission")
    fun start() {
        if (isRunning || !hasPermission) return
        try {
            manager.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000, 0f, listener, Looper.getMainLooper())
            manager.registerGnssStatusCallback(satellites, Handler(Looper.getMainLooper()))
            isRunning = true
            if (position == null) manager.getLastKnownLocation(LocationManager.GPS_PROVIDER)?.let { position = it; findArea(it) } // only to open the map near the right town
        } catch (error: RuntimeException) { /* a device without GPS: everything else still works */ }
    }

    fun stop() {
        if (!isRunning) return
        manager.removeUpdates(listener); manager.unregisterGnssStatusCallback(satellites)
        isRunning = false; lastFixAt = -FRESH; satellitesUsed = 0; meter.pause()
    }

    fun use(location: Location) {
        val trip = Store.current?.trip ?: Trip()
        val kmh = if (location.hasSpeed()) location.speed * 3.6 else 0.0
        val fix = Fix(location.elapsedRealtimeNanos / 1_000_000, location.latitude, location.longitude, kmh, if (location.hasAccuracy()) location.accuracy else 0f)
        if (!meter.add(fix, trip, System.currentTimeMillis())) return
        position = location; lastFixAt = SystemClock.elapsedRealtime()
        if (location.hasBearing() && kmh > 5) { heading = location.bearing; hasHeading = true } // the direction is noise at walking pace
        findArea(location)
        onChange()
    }

    /* Street names come from Android's own address service, asked only after the vehicle has really moved on. */
    private var areaAt: Location? = null
    private var areaTime = -AREA_PAUSE
    private var isFinding = false
    private fun findArea(location: Location) {
        val now = SystemClock.elapsedRealtime()
        if (isFinding || now - areaTime < AREA_PAUSE || areaAt?.let { it.distanceTo(location) < AREA_STEP } == true) return
        isFinding = true; areaTime = now
        findAddress(context, location.latitude, location.longitude) { foundRoad, foundArea ->
            isFinding = false
            if (foundRoad.isNotEmpty() || foundArea.isNotEmpty()) { areaAt = location; road = foundRoad; area = foundArea; onChange() }
        }
    }

    companion object {
        private const val FRESH = 4_000L
        private const val AREA_PAUSE = 15_000L
        private const val AREA_STEP = 150f
        private val worker = Executors.newSingleThreadExecutor()
        private val main = Handler(Looper.getMainLooper())

        /** Answers on the main thread; empty texts when there is no internet or no address. */
        @Suppress("DEPRECATION")
        fun findAddress(context: Context, latitude: Double, longitude: Double, onFound: (String, String) -> Unit) {
            val appContext = context.applicationContext
            worker.execute {
                val address = try { if (Geocoder.isPresent()) Geocoder(appContext, Locale.ENGLISH).getFromLocation(latitude, longitude, 1)?.firstOrNull() else null } catch (error: Exception) { null }
                val road = address?.thoroughfare ?: address?.subLocality ?: ""
                val area = listOfNotNull(address?.subLocality.takeIf { it != road }, address?.locality ?: address?.subAdminArea).distinct().joinToString(", ")
                main.post { onFound(road, area) }
            }
        }
    }
}
