package com.paperaqi.Data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.paperaqi.Domain.HeroData
import com.paperaqi.Domain.PinnedCity
import com.paperaqi.Domain.PinnedSort
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.io.IOException

private const val DATASTORE_NAME = "paper_aqi_store"

private val Context.paperDataStore: DataStore<Preferences> by preferencesDataStore(name = DATASTORE_NAME)

/** Persists user-pinned cities (with their last values) and the last GPS hero snapshot. */
class PinnedCityStore(context: Context) {

    private val dataStore = context.applicationContext.paperDataStore
    private val gson = Gson()
    private val pinnedListType = object : TypeToken<List<PinnedCity>>() {}.type

    val pinnedCities: Flow<List<PinnedCity>> = dataStore.data
        .catch { error -> if (error is IOException) emit(emptyPreferences()) else throw error }
        .map { prefs -> decodePinned(prefs[PINNED_CITIES_KEY]) }

    suspend fun update(transform: (List<PinnedCity>) -> List<PinnedCity>) {
        dataStore.edit { prefs ->
            val updated = transform(decodePinned(prefs[PINNED_CITIES_KEY]))
            prefs[PINNED_CITIES_KEY] = gson.toJson(updated, pinnedListType)
        }
    }

    val pinnedSort: Flow<PinnedSort> = dataStore.data
        .catch { error -> if (error is IOException) emit(emptyPreferences()) else throw error }
        .map { prefs -> PinnedSort.decode(prefs[PINNED_SORT_KEY]) }

    suspend fun saveSort(sort: PinnedSort) {
        dataStore.edit { prefs -> prefs[PINNED_SORT_KEY] = sort.encode() }
    }

    suspend fun loadHeroCache(): HeroData? {
        val json = runCatching { dataStore.data.first()[HERO_CACHE_KEY] }.getOrNull() ?: return null
        return runCatching { gson.fromJson(json, HeroData::class.java) }.getOrNull()
    }

    suspend fun saveHeroCache(hero: HeroData) {
        dataStore.edit { prefs -> prefs[HERO_CACHE_KEY] = gson.toJson(hero) }
    }

    private fun decodePinned(json: String?): List<PinnedCity> {
        if (json.isNullOrBlank()) return emptyList()
        return runCatching { gson.fromJson<List<PinnedCity>>(json, pinnedListType) }
            .getOrNull()
            .orEmpty()
    }

    private companion object {
        val PINNED_CITIES_KEY = stringPreferencesKey("pinned_cities_json")
        val HERO_CACHE_KEY = stringPreferencesKey("hero_cache_json")
        val PINNED_SORT_KEY = stringPreferencesKey("pinned_sort")
    }
}
