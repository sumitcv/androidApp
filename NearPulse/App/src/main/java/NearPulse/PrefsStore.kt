package com.nearpulse.app

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(name = "NearPulsePrefs")

data class UserPrefs(
    val theme: AppThemeId = AppThemeId.EMERALD_SLATE,
    val bilingual: Boolean = true,
    val viewMode: ViewMode = ViewMode.COMPACT,
    val live: Boolean = true,
    val radiusMeters: Int = 1000,
)

class PrefsStore(private val context: Context) {

    val prefs: Flow<UserPrefs> = context.dataStore.data.map { p ->
        UserPrefs(
            theme = p[THEME]?.let { name -> AppThemeId.entries.firstOrNull { it.name == name } } ?: AppThemeId.EMERALD_SLATE,
            bilingual = p[BILINGUAL] ?: true,
            viewMode = p[VIEW_MODE]?.let { name -> ViewMode.entries.firstOrNull { it.name == name } } ?: ViewMode.COMPACT,
            live = p[LIVE] ?: true,
            radiusMeters = p[RADIUS]?.takeIf { it in RADIUS_OPTIONS } ?: 1000,
        )
    }

    suspend fun setTheme(theme: AppThemeId) = context.dataStore.edit { it[THEME] = theme.name }
    suspend fun setBilingual(value: Boolean) = context.dataStore.edit { it[BILINGUAL] = value }
    suspend fun setViewMode(mode: ViewMode) = context.dataStore.edit { it[VIEW_MODE] = mode.name }
    suspend fun setLive(value: Boolean) = context.dataStore.edit { it[LIVE] = value }
    suspend fun setRadius(meters: Int) = context.dataStore.edit { it[RADIUS] = meters }

    private companion object {
        val THEME = stringPreferencesKey("theme")
        val BILINGUAL = booleanPreferencesKey("bilingual")
        val VIEW_MODE = stringPreferencesKey("viewMode")
        val LIVE = booleanPreferencesKey("live")
        val RADIUS = intPreferencesKey("radius")
    }
}
