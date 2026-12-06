package com.paperaqi.Data.History

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.paperaqi.Data.AirWeatherRepository
import com.paperaqi.Data.LocationProvider
import com.paperaqi.Data.NetworkModule
import com.paperaqi.Data.PinnedCityStore
import com.paperaqi.Domain.HeroData
import com.paperaqi.Domain.LogSource
import kotlinx.coroutines.CancellationException
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * Hourly background logger. Uses a live GPS fix when "Allow all the time" location is granted;
 * otherwise logs the air at the last place the app was opened (marked as last-known).
 */
class ExposureLogWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val logger = ExposureLogger(applicationContext)
        val store = PinnedCityStore(applicationContext)
        val locationProvider = LocationProvider(applicationContext)
        val repository = AirWeatherRepository(NetworkModule.openMeteoAPI)

        return try {
            logger.prune()
            val cachedHero = store.loadHeroCache()
            val liveLocation = if (canUseBackgroundLocation(applicationContext) && locationProvider.isLocationEnabled()) {
                locationProvider.currentLocation()
            } else {
                null
            }

            val latitude: Double
            val longitude: Double
            val source: LogSource
            when {
                liveLocation != null -> {
                    latitude = liveLocation.latitude
                    longitude = liveLocation.longitude
                    source = LogSource.BACKGROUND
                }
                cachedHero != null -> {
                    latitude = cachedHero.latitude
                    longitude = cachedHero.longitude
                    source = LogSource.LAST_KNOWN
                }
                else -> return Result.success() // Never had a location: nothing to log yet.
            }

            val snapshot = repository.fetchSnapshot(latitude, longitude)
            val placeName = if (liveLocation != null) {
                locationProvider.placeName(latitude, longitude)
                    ?: String.format(Locale.US, "%.3f, %.3f", latitude, longitude)
            } else {
                cachedHero!!.placeName
            }
            logger.log(HeroData(placeName, latitude, longitude, snapshot), source, ExposureLogger.BACKGROUND_GAP_MS)
            Result.success()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (runAttemptCount < MAX_RETRIES) Result.retry() else Result.success()
        }
    }

    companion object {
        private const val UNIQUE_WORK_NAME = "hourlyExposureLog"
        private const val MAX_RETRIES = 3

        /** Idempotent: keeps the existing schedule if one is already queued. */
        fun schedule(context: Context) {
            val request = PeriodicWorkRequestBuilder<ExposureLogWorker>(1, TimeUnit.HOURS)
                .setConstraints(
                    Constraints.Builder()
                        .setRequiredNetworkType(NetworkType.CONNECTED)
                        .build()
                )
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 10, TimeUnit.MINUTES)
                .build()
            WorkManager.getInstance(context)
                .enqueueUniquePeriodicWork(UNIQUE_WORK_NAME, ExistingPeriodicWorkPolicy.KEEP, request)
        }

        fun canUseBackgroundLocation(context: Context): Boolean {
            val hasForeground = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
                PackageManager.PERMISSION_GRANTED ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) ==
                PackageManager.PERMISSION_GRANTED
            if (!hasForeground) return false
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return true
            return ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_BACKGROUND_LOCATION) ==
                PackageManager.PERMISSION_GRANTED
        }
    }
}
