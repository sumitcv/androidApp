package com.local.nammametropulse.domain

import kotlinx.coroutines.flow.Flow

data class UserLocation(
    val latitude: Double,
    val longitude: Double,
    val accuracyMeters: Float,
    val timeMillis: Long,
    /** Speed reported with the fix (`Location.hasSpeed()`), or null when the fix has none. */
    val speedMetersPerSecond: Float? = null,
)

/** The bundled, offline station dataset. */
interface StationRepository {
    val network: MetroNetwork
}

interface LocationRepository {
    /** True when the user granted fine or coarse location. */
    fun hasPermission(): Boolean

    /** High-accuracy fixes every [intervalMillis]. Completes immediately if permission is missing. */
    fun updates(intervalMillis: Long): Flow<UserLocation>

    /** The device's most recent fix, if any. */
    suspend fun lastKnown(): UserLocation?
}

/** Commute history and saved routes, kept on the device. */
interface CommuteRepository {
    val attempts: Flow<List<CommuteAttempt>>
    val savedRoutes: Flow<List<SavedRoute>>

    suspend fun addAttempt(attempt: CommuteAttempt): Long
    suspend fun setAttemptDestination(attemptId: Long, destinationCode: String)
    suspend fun clearHistory()
    suspend fun saveRoute(originCode: String, destinationCode: String)
    suspend fun deleteRoute(id: Long)
}

/** What the commuter can configure. */
data class AppSettings(
    val thresholdSeconds: Int = SwitchPolicy.DEFAULT_SECONDS,
    val switchMode: SwitchMode = SwitchMode.FIXED,
    val transferBufferSeconds: Int = RouteEtaEngine.DEFAULT_TRANSFER_BUFFER_SECONDS,
    val travelMode: TravelMode = TravelMode.WALK,
    /** Time allowed for security and the gate. */
    val gateBufferSeconds: Int = WalkingEstimator.DEFAULT_GATE_BUFFER_SECONDS,
    /** Calibrated offsets per station, line and direction (see [StationOffsets.key]). */
    val stationOffsets: Map<String, Int> = emptyMap(),
    /** https address of the JSON that "Sync Now" downloads. Empty until the commuter sets one. */
    val dataEndpointUrl: String = "",
    val lastSyncMillis: Long = 0L,
    val lastSyncMessage: String = "",
    /** The card a finished trip is charged to; 0 when none is chosen. */
    val activeCardId: Long = 0L,
    val autoDeductFare: Boolean = true,
    /** Web page opened by "Check Official Balance". */
    val balancePortalUrl: String = DEFAULT_BALANCE_PORTAL_URL,
    /** Per-station thresholds, set when a calibration suggestion is applied. */
    val stationOverrides: Map<String, Int> = emptyMap(),
) {
    fun thresholdFor(stationCode: String): Int = stationOverrides[stationCode] ?: thresholdSeconds

    companion object {
        const val DEFAULT_BALANCE_PORTAL_URL = "https://nammametro.agsindia.com"
    }

    fun offsetFor(stationCode: String, line: MetroLine, direction: Direction): Int =
        stationOffsets[StationOffsets.key(stationCode, line, direction)] ?: 0
    fun policyFor(stationCode: String): SwitchPolicy = SwitchPolicy(thresholdFor(stationCode), switchMode)
}

interface SettingsRepository {
    val settings: Flow<AppSettings>

    suspend fun setThreshold(seconds: Int)
    suspend fun setSwitchMode(mode: SwitchMode)
    suspend fun setTransferBuffer(seconds: Int)
    suspend fun setTravelMode(mode: TravelMode)
    suspend fun setGateBuffer(seconds: Int)
    suspend fun setDataEndpoint(url: String)
    suspend fun recordSync(millis: Long, message: String)
    suspend fun setActiveCard(cardId: Long)
    suspend fun setAutoDeductFare(enabled: Boolean)
    suspend fun setBalancePortalUrl(url: String)

    /** Saves the calibration for one station, line and direction. Zero removes it. */
    suspend fun setStationOffset(stationCode: String, line: MetroLine, direction: Direction, seconds: Int)
    suspend fun setStationOverride(stationCode: String, seconds: Int?)
}
