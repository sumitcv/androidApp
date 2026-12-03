package com.local.nammametropulse.data

import android.content.Context
import com.local.nammametropulse.domain.FareDefaults
import com.local.nammametropulse.domain.FareTable
import com.local.nammametropulse.domain.ParkingInfo
import com.local.nammametropulse.domain.SettingsRepository
import com.local.nammametropulse.domain.TimetableData
import com.local.nammametropulse.domain.TimetableDefaults
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit

enum class DataOrigin { BUNDLED, SYNCED }

/** The data the app is using right now: bundled, with any valid sections from the last sync laid on top. */
data class MetroDataSnapshot(
    val dataVersion: Int,
    val publishedAt: String,
    val source: String,
    val origin: DataOrigin,
    val timetable: TimetableData,
    val fares: FareTable,
    val remoteParking: Map<String, ParkingInfo>,
)

sealed interface SyncResult {
    data class Updated(val version: Int, val problems: List<String>) : SyncResult
    data class UpToDate(val version: Int) : SyncResult
    data object NoEndpoint : SyncResult
    data class Failed(val reason: String) : SyncResult

    fun message(): String = when (this) {
        is Updated -> "Updated to data version $version." + if (problems.isEmpty()) "" else " Skipped: ${problems.joinToString("; ")}."
        is UpToDate -> "Already up to date (version $version)."
        NoEndpoint -> "Set a sync address first."
        is Failed -> "Sync failed: $reason"
    }
}

/**
 * Keeps the timetable, fares and parking facts up to date. The app always starts from the bundled
 * `assets/metro_data.json`; "Sync Now" downloads the JSON from the configured https address, checks it, and keeps
 * a copy on the phone for offline use. If anything is wrong with the download, the data in use stays as it was.
 */
class TimetableSyncService private constructor(
    context: Context,
    private val settings: SettingsRepository,
) {
    private val appContext = context.applicationContext
    private val cacheFile = File(appContext.filesDir, CACHE_NAME)
    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .callTimeout(25, TimeUnit.SECONDS)
        .build()

    private val mutableCurrent = MutableStateFlow(loadInitial())
    val current: StateFlow<MetroDataSnapshot> = mutableCurrent.asStateFlow()

    /** The timetable now in force, for the schedule engine. */
    fun timetable(): TimetableData = mutableCurrent.value.timetable

    fun fares(): FareTable = mutableCurrent.value.fares

    suspend fun syncNow(): SyncResult = withContext(Dispatchers.IO) {
        val result = download()
        val now = System.currentTimeMillis()
        // Only a real attempt is remembered; a missing address is not a sync.
        if (result !is SyncResult.NoEndpoint) settings.recordSync(now, result.message())
        result
    }

    private suspend fun download(): SyncResult {
        val address = settings.settings.first().dataEndpointUrl.trim()
        if (address.isEmpty()) return SyncResult.NoEndpoint
        if (!address.startsWith("https://", ignoreCase = true)) return SyncResult.Failed("the address must start with https://")

        val request = try {
            Request.Builder().url(address).header("Accept", "application/json").build()
        } catch (e: IllegalArgumentException) {
            return SyncResult.Failed("the address is not valid")
        }
        val body = try {
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return SyncResult.Failed("the server answered ${response.code}")
                val source = response.body ?: return SyncResult.Failed("the server sent nothing")
                val buffered = source.source()
                buffered.request(MAX_BYTES + 1L)
                if (buffered.buffer.size > MAX_BYTES) return SyncResult.Failed("the file is larger than ${MAX_BYTES / 1024} KB")
                String(buffered.readByteArray(), Charsets.UTF_8)
            }
        } catch (e: IOException) {
            return SyncResult.Failed("no connection (${e.javaClass.simpleName})")
        }

        val parsed = MetroDataParser.parse(body)
        val data = parsed.data ?: return SyncResult.Failed(parsed.problems.joinToString("; "))
        val inUse = mutableCurrent.value.dataVersion
        if (data.dataVersion <= inUse) return SyncResult.UpToDate(inUse)

        writeCache(body)
        mutableCurrent.value = merge(bundled(), data, DataOrigin.SYNCED)
        return SyncResult.Updated(data.dataVersion, parsed.problems)
    }

    // ---- loading -------------------------------------------------------------------------------

    private fun loadInitial(): MetroDataSnapshot {
        val bundled = bundled()
        val cached = runCatching { cacheFile.takeIf { it.exists() }?.readText() }.getOrNull()
            ?.let { MetroDataParser.parse(it).data }
            ?.takeIf { it.dataVersion > bundled.dataVersion }
        return if (cached != null) merge(bundled, cached, DataOrigin.SYNCED) else bundled
    }

    private fun bundled(): MetroDataSnapshot {
        val data = runCatching { appContext.assets.open(ASSET_NAME).bufferedReader().use { it.readText() } }
            .getOrNull()
            ?.let { MetroDataParser.parse(it).data }
        return MetroDataSnapshot(
            dataVersion = data?.dataVersion ?: 1,
            publishedAt = data?.publishedAt.orEmpty(),
            source = data?.source ?: "Built into the app",
            origin = DataOrigin.BUNDLED,
            timetable = data?.timetable ?: TimetableDefaults.fallback,
            fares = data?.fares ?: FareDefaults.fallback,
            remoteParking = data?.parking.orEmpty().associateBy { it.stationCode },
        )
    }

    private fun merge(base: MetroDataSnapshot, data: MetroData, origin: DataOrigin): MetroDataSnapshot = base.copy(
        dataVersion = data.dataVersion,
        publishedAt = data.publishedAt,
        source = data.source.ifBlank { "Synced from the server" },
        origin = origin,
        timetable = data.timetable ?: base.timetable,
        fares = data.fares ?: base.fares,
        remoteParking = base.remoteParking + data.parking.orEmpty().associateBy { it.stationCode },
    )

    /** Written to a temporary file first, so a crash mid-write cannot leave a broken cache. */
    private fun writeCache(text: String) {
        val temp = File(appContext.filesDir, "$CACHE_NAME.tmp")
        temp.writeText(text)
        if (!temp.renameTo(cacheFile)) {
            cacheFile.writeText(text)
            temp.delete()
        }
    }

    companion object {
        const val ASSET_NAME = "metro_data.json"
        private const val CACHE_NAME = "metro_data_cache.json"
        private const val MAX_BYTES = 512 * 1024

        @Volatile private var instance: TimetableSyncService? = null

        /** One instance for the whole process, shared by the screens and the tracking service. */
        fun get(context: Context): TimetableSyncService =
            instance ?: synchronized(this) {
                instance ?: TimetableSyncService(context, DataStoreSettingsRepository(context)).also { instance = it }
            }
    }
}
