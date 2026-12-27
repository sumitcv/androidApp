package com.local.nammametropulse.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.local.nammametropulse.domain.AppSettings
import com.local.nammametropulse.domain.Direction
import com.local.nammametropulse.domain.MetroLine
import com.local.nammametropulse.domain.StationOffsets
import com.local.nammametropulse.domain.RouteEtaEngine
import com.local.nammametropulse.domain.SettingsRepository
import com.local.nammametropulse.domain.SwitchMode
import com.local.nammametropulse.domain.SwitchPolicy
import com.local.nammametropulse.domain.TravelMode
import com.local.nammametropulse.domain.WalkingEstimator
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(name = "namma_metro_settings")

/** [SettingsRepository] backed by Jetpack DataStore. */
class DataStoreSettingsRepository(context: Context) : SettingsRepository {

    private val store = context.applicationContext.settingsDataStore

    override val settings: Flow<AppSettings> = store.data.map { prefs ->
        AppSettings(
            thresholdSeconds = SwitchPolicy.clamp(prefs[THRESHOLD] ?: SwitchPolicy.DEFAULT_SECONDS),
            switchMode = SwitchMode.entries.firstOrNull { it.name == prefs[MODE] } ?: SwitchMode.FIXED,
            transferBufferSeconds = (prefs[TRANSFER_BUFFER] ?: RouteEtaEngine.DEFAULT_TRANSFER_BUFFER_SECONDS)
                .coerceIn(RouteEtaEngine.MIN_TRANSFER_BUFFER_SECONDS, RouteEtaEngine.MAX_TRANSFER_BUFFER_SECONDS),
            stationOverrides = decodeOverrides(prefs[OVERRIDES]),
            travelMode = TravelMode.entries.firstOrNull { it.name == prefs[TRAVEL_MODE] } ?: TravelMode.WALK,
            gateBufferSeconds = (prefs[GATE_BUFFER] ?: WalkingEstimator.DEFAULT_GATE_BUFFER_SECONDS)
                .takeIf { it in WalkingEstimator.GATE_BUFFER_OPTIONS_SECONDS } ?: WalkingEstimator.DEFAULT_GATE_BUFFER_SECONDS,
            stationOffsets = StationOffsets.decode(prefs[STATION_OFFSETS]),
            dataEndpointUrl = prefs[DATA_ENDPOINT].orEmpty(),
            lastSyncMillis = prefs[LAST_SYNC_MILLIS] ?: 0L,
            lastSyncMessage = prefs[LAST_SYNC_MESSAGE].orEmpty(),
            activeCardId = prefs[ACTIVE_CARD] ?: 0L,
            autoDeductFare = prefs[AUTO_DEDUCT] ?: true,
            balancePortalUrl = prefs[BALANCE_PORTAL]?.takeIf { it.isNotBlank() } ?: AppSettings.DEFAULT_BALANCE_PORTAL_URL,
        )
    }

    override suspend fun setThreshold(seconds: Int) {
        store.edit { it[THRESHOLD] = SwitchPolicy.clamp(seconds) }
    }

    override suspend fun setSwitchMode(mode: SwitchMode) {
        store.edit { it[MODE] = mode.name }
    }

    override suspend fun setTransferBuffer(seconds: Int) {
        store.edit {
            it[TRANSFER_BUFFER] = seconds.coerceIn(RouteEtaEngine.MIN_TRANSFER_BUFFER_SECONDS, RouteEtaEngine.MAX_TRANSFER_BUFFER_SECONDS)
        }
    }

    override suspend fun setTravelMode(mode: TravelMode) {
        store.edit { it[TRAVEL_MODE] = mode.name }
    }

    override suspend fun setGateBuffer(seconds: Int) {
        if (seconds in WalkingEstimator.GATE_BUFFER_OPTIONS_SECONDS) store.edit { it[GATE_BUFFER] = seconds }
    }

    override suspend fun setDataEndpoint(url: String) {
        store.edit { it[DATA_ENDPOINT] = url.trim() }
    }

    override suspend fun recordSync(millis: Long, message: String) {
        store.edit {
            it[LAST_SYNC_MILLIS] = millis
            it[LAST_SYNC_MESSAGE] = message.take(300)
        }
    }

    override suspend fun setActiveCard(cardId: Long) {
        store.edit { it[ACTIVE_CARD] = cardId }
    }

    override suspend fun setAutoDeductFare(enabled: Boolean) {
        store.edit { it[AUTO_DEDUCT] = enabled }
    }

    override suspend fun setBalancePortalUrl(url: String) {
        store.edit { it[BALANCE_PORTAL] = url.trim() }
    }

    override suspend fun setStationOffset(stationCode: String, line: MetroLine, direction: Direction, seconds: Int) {
        store.edit { prefs ->
            val offsets = StationOffsets.decode(prefs[STATION_OFFSETS]).toMutableMap()
            val key = StationOffsets.key(stationCode, line, direction)
            val clamped = StationOffsets.clamp(seconds)
            if (clamped == 0) offsets.remove(key) else offsets[key] = clamped
            prefs[STATION_OFFSETS] = StationOffsets.encode(offsets)
        }
    }

    override suspend fun setStationOverride(stationCode: String, seconds: Int?) {
        store.edit { prefs ->
            val overrides = decodeOverrides(prefs[OVERRIDES]).toMutableMap()
            if (seconds == null) overrides.remove(stationCode) else overrides[stationCode] = SwitchPolicy.clamp(seconds)
            prefs[OVERRIDES] = overrides.entries.joinToString(",") { "${it.key}:${it.value}" }
        }
    }

    private fun decodeOverrides(text: String?): Map<String, Int> =
        text.orEmpty().split(',').mapNotNull { pair ->
            val parts = pair.split(':')
            val seconds = parts.getOrNull(1)?.toIntOrNull()
            if (parts.size == 2 && parts[0].isNotBlank() && seconds != null) parts[0] to SwitchPolicy.clamp(seconds) else null
        }.toMap()

    private companion object {
        val THRESHOLD = intPreferencesKey("switchThresholdSeconds")
        val MODE = stringPreferencesKey("switchMode")
        val TRANSFER_BUFFER = intPreferencesKey("transferBufferSeconds")
        val OVERRIDES = stringPreferencesKey("stationThresholdOverrides")
        // A new key for the train-by-train timetable: offsets saved against the old estimate would make it wrong.
        val STATION_OFFSETS = stringPreferencesKey("stationTrainOffsets")
        val DATA_ENDPOINT = stringPreferencesKey("dataEndpointUrl")
        val LAST_SYNC_MILLIS = longPreferencesKey("lastSyncMillis")
        val LAST_SYNC_MESSAGE = stringPreferencesKey("lastSyncMessage")
        val ACTIVE_CARD = longPreferencesKey("activeCardId")
        val AUTO_DEDUCT = booleanPreferencesKey("autoDeductFare")
        val BALANCE_PORTAL = stringPreferencesKey("balancePortalUrl")
        val TRAVEL_MODE = stringPreferencesKey("travelMode")
        val GATE_BUFFER = intPreferencesKey("gateBufferSeconds")
    }
}
