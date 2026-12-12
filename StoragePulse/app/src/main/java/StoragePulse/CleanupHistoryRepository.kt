package com.astrome.storagepulse

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException

private val Context.pulseDataStore: DataStore<Preferences> by preferencesDataStore(name = "storagepulse_store")

private const val MAX_HISTORY_ENTRIES = 500

/** Persists theme, scan folders, cleanup session log and lifetime totals (all local, offline). */
class CleanupHistoryRepository(context: Context) {

    private val store: DataStore<Preferences> = context.applicationContext.pulseDataStore

    private object Keys {
        val theme = stringPreferencesKey("theme")
        val historyJson = stringPreferencesKey("history_json")
        val totalFiles = longPreferencesKey("total_files")
        val totalStorageBytes = longPreferencesKey("total_storage_bytes")
        val totalRamBytes = longPreferencesKey("total_ram_bytes")
        val totalSessions = longPreferencesKey("total_sessions")
        val folders = stringSetPreferencesKey("scan_folders")
    }

    private val safeData: Flow<Preferences> = store.data.catch { error ->
        if (error is IOException) emit(emptyPreferences()) else throw error
    }

    val theme: Flow<ThemeChoice> = safeData
        .map { prefs ->
            val saved = prefs[Keys.theme]
            ThemeChoice.entries.firstOrNull { it.name == saved } ?: ThemeChoice.EMERALD_SLATE
        }
        .distinctUntilChanged()

    /** Oldest first. */
    val history: Flow<List<CleanupLogEntry>> = safeData
        .map { prefs -> parseHistory(prefs[Keys.historyJson]) }
        .distinctUntilChanged()

    val totals: Flow<LifetimeTotals> = safeData
        .map { prefs ->
            LifetimeTotals(
                totalFiles = prefs[Keys.totalFiles] ?: 0L,
                totalStorageBytes = prefs[Keys.totalStorageBytes] ?: 0L,
                totalRamBytes = prefs[Keys.totalRamBytes] ?: 0L,
                totalSessions = prefs[Keys.totalSessions] ?: 0L,
            )
        }
        .distinctUntilChanged()

    val folders: Flow<Set<String>> = safeData
        .map { prefs -> prefs[Keys.folders] ?: emptySet() }
        .distinctUntilChanged()

    suspend fun setTheme(choice: ThemeChoice) {
        store.edit { it[Keys.theme] = choice.name }
    }

    suspend fun addFolder(uri: String) {
        store.edit { prefs -> prefs[Keys.folders] = (prefs[Keys.folders] ?: emptySet()) + uri }
    }

    suspend fun removeFolder(uri: String) {
        store.edit { prefs -> prefs[Keys.folders] = (prefs[Keys.folders] ?: emptySet()) - uri }
    }

    suspend fun addEntry(entry: CleanupLogEntry) {
        store.edit { prefs ->
            val updated = (parseHistory(prefs[Keys.historyJson]) + entry).takeLast(MAX_HISTORY_ENTRIES)
            prefs[Keys.historyJson] = serializeHistory(updated)
            prefs[Keys.totalFiles] = (prefs[Keys.totalFiles] ?: 0L) + entry.filesRemoved
            when (entry.type) {
                CleanupType.STORAGE ->
                    prefs[Keys.totalStorageBytes] = (prefs[Keys.totalStorageBytes] ?: 0L) + entry.bytesFreed
                CleanupType.RAM ->
                    prefs[Keys.totalRamBytes] = (prefs[Keys.totalRamBytes] ?: 0L) + entry.bytesFreed
            }
            prefs[Keys.totalSessions] = (prefs[Keys.totalSessions] ?: 0L) + 1L
        }
    }

    suspend fun clearHistory() {
        store.edit { prefs ->
            prefs.remove(Keys.historyJson)
            prefs.remove(Keys.totalFiles)
            prefs.remove(Keys.totalStorageBytes)
            prefs.remove(Keys.totalRamBytes)
            prefs.remove(Keys.totalSessions)
        }
    }

    private fun serializeHistory(entries: List<CleanupLogEntry>): String {
        val array = JSONArray()
        for (entry in entries) {
            array.put(
                JSONObject()
                    .put("id", entry.id)
                    .put("t", entry.timestampMillis)
                    .put("type", entry.type.name)
                    .put("files", entry.filesRemoved)
                    .put("bytes", entry.bytesFreed)
            )
        }
        return array.toString()
    }

    private fun parseHistory(json: String?): List<CleanupLogEntry> {
        if (json.isNullOrBlank()) return emptyList()
        return try {
            val array = JSONArray(json)
            val result = ArrayList<CleanupLogEntry>(array.length())
            for (index in 0 until array.length()) {
                val obj = array.getJSONObject(index)
                val type = CleanupType.entries.firstOrNull { it.name == obj.optString("type") } ?: continue
                result.add(
                    CleanupLogEntry(
                        id = obj.optString("id").ifBlank { "legacy_$index" },
                        timestampMillis = obj.optLong("t"),
                        type = type,
                        filesRemoved = obj.optInt("files"),
                        bytesFreed = obj.optLong("bytes"),
                    )
                )
            }
            result.distinctBy { it.id }
        } catch (e: JSONException) {
            emptyList()
        }
    }
}
