package com.novafile.app

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException

private val Context.novaDataStore: DataStore<Preferences> by preferencesDataStore(name = "novafile_store")

/**
 * Persists everything that must survive restarts: folder colors (path -> ARGB), the
 * hidden-file toggle, view mode, icon scale, pinned/recent paths and the open tabs.
 */
class FolderColorAndPrefsStore(context: Context) {

    private val dataStore: DataStore<Preferences> = context.applicationContext.novaDataStore

    private companion object {
        val SHOW_HIDDEN = booleanPreferencesKey("show_hidden")
        val VIEW_MODE = stringPreferencesKey("view_mode")
        val ICON_SCALE = floatPreferencesKey("icon_scale")
        val SORT_FIELD = stringPreferencesKey("sort_field")
        val SORT_DESC = booleanPreferencesKey("sort_descending")
        val THUMBNAILS = booleanPreferencesKey("show_thumbnails")
        val FOLDER_COLORS = stringSetPreferencesKey("folder_colors")
        val PINNED = stringPreferencesKey("pinned_paths")
        val RECENT = stringPreferencesKey("recent_paths")
        val TABS = stringPreferencesKey("tabs_json")
        val ACTIVE_TAB = stringPreferencesKey("active_tab")
        val SAF_ROOTS = stringSetPreferencesKey("saf_roots")
        const val FIELD_SEPARATOR = "\u001F"
        const val LIST_SEPARATOR = "\n"
    }

    private val safeData: Flow<Preferences> = dataStore.data.catch { error ->
        if (error is IOException) emit(emptyPreferences()) else throw error
    }

    val prefsFlow: Flow<ExplorerPrefs> = safeData.map { prefs ->
        ExplorerPrefs(
            showHidden = prefs[SHOW_HIDDEN] ?: false,
            viewMode = prefs[VIEW_MODE]?.let { name -> ViewMode.entries.firstOrNull { it.name == name } } ?: ViewMode.LIST,
            iconScale = (prefs[ICON_SCALE] ?: DEFAULT_ICON_SCALE).coerceIn(MIN_ICON_SCALE, MAX_ICON_SCALE),
            sortField = prefs[SORT_FIELD]?.let { name -> SortField.entries.firstOrNull { it.name == name } } ?: SortField.NAME,
            sortDescending = prefs[SORT_DESC] ?: false,
            showThumbnails = prefs[THUMBNAILS] ?: true,
            pinned = decodeList(prefs[PINNED]),
            recent = decodeList(prefs[RECENT])
        )
    }.distinctUntilChanged()

    val folderColorsFlow: Flow<Map<String, Int>> = safeData.map { prefs ->
        decodeColors(prefs[FOLDER_COLORS] ?: emptySet())
    }.distinctUntilChanged()

    /** Storage Access Framework grants (label + root document URI), sorted by label. */
    val safRootsFlow: Flow<List<StorageRoot>> = safeData.map { prefs ->
        (prefs[SAF_ROOTS] ?: emptySet()).mapNotNull { entry ->
            val split = entry.indexOf(FIELD_SEPARATOR)
            if (split <= 0) null
            else StorageRoot(entry.substring(0, split), entry.substring(split + 1), isRemovable = true)
        }.sortedBy { it.label.lowercase() }
    }.distinctUntilChanged()

    suspend fun addSafRoot(label: String, rootPath: String) {
        dataStore.edit { prefs ->
            val current = (prefs[SAF_ROOTS] ?: emptySet()).filterNot { it.endsWith("$FIELD_SEPARATOR$rootPath") }
            prefs[SAF_ROOTS] = (current + "$label$FIELD_SEPARATOR$rootPath").toSet()
        }
    }

    suspend fun removeSafRoot(rootPath: String) {
        dataStore.edit { prefs ->
            prefs[SAF_ROOTS] = (prefs[SAF_ROOTS] ?: emptySet()).filterNot { it.endsWith("$FIELD_SEPARATOR$rootPath") }.toSet()
        }
    }

    suspend fun setShowHidden(value: Boolean) {
        dataStore.edit { it[SHOW_HIDDEN] = value }
    }

    suspend fun setShowThumbnails(value: Boolean) {
        dataStore.edit { it[THUMBNAILS] = value }
    }

    suspend fun setSort(field: SortField, descending: Boolean) {
        dataStore.edit {
            it[SORT_FIELD] = field.name
            it[SORT_DESC] = descending
        }
    }

    suspend fun setViewMode(mode: ViewMode) {
        dataStore.edit { it[VIEW_MODE] = mode.name }
    }

    suspend fun setIconScale(scale: Float) {
        dataStore.edit { it[ICON_SCALE] = scale.coerceIn(MIN_ICON_SCALE, MAX_ICON_SCALE) }
    }

    /** Sets (or clears when [argb] is null) the color of every path in [paths]. */
    suspend fun setFolderColors(paths: Collection<String>, argb: Int?) {
        dataStore.edit { prefs ->
            val map = decodeColors(prefs[FOLDER_COLORS] ?: emptySet()).toMutableMap()
            paths.forEach { path -> if (argb == null) map.remove(path) else map[path] = argb }
            prefs[FOLDER_COLORS] = encodeColors(map)
        }
    }

    /** Re-keys colors after a rename/move so a colored folder (and colored children) keep their color. */
    suspend fun remapFolderColors(oldPath: String, newPath: String) {
        if (oldPath == newPath) return
        dataStore.edit { prefs ->
            val map = decodeColors(prefs[FOLDER_COLORS] ?: emptySet())
            val remapped = map.mapKeys { (path, _) ->
                when {
                    path == oldPath -> newPath
                    path.startsWith("$oldPath/") -> newPath + path.removePrefix(oldPath)
                    else -> path
                }
            }
            prefs[FOLDER_COLORS] = encodeColors(remapped)
        }
    }

    suspend fun removeFolderColors(path: String) {
        dataStore.edit { prefs ->
            val map = decodeColors(prefs[FOLDER_COLORS] ?: emptySet())
            prefs[FOLDER_COLORS] = encodeColors(map.filterKeys { it != path && !it.startsWith("$path/") })
        }
    }

    suspend fun togglePinned(path: String) {
        dataStore.edit { prefs ->
            val list = decodeList(prefs[PINNED])
            prefs[PINNED] = encodeList(if (path in list) list - path else list + path)
        }
    }

    suspend fun addRecent(path: String) {
        dataStore.edit { prefs ->
            val list = decodeList(prefs[RECENT])
            prefs[RECENT] = encodeList((listOf(path) + list.filter { it != path }).take(MAX_RECENT))
        }
    }

    suspend fun saveTabs(tabs: List<TabState>, activeTabId: String) {
        val array = JSONArray()
        tabs.forEach { tab ->
            val scroll = JSONObject()
            tab.scrollPositions.entries.toList().takeLast(40).forEach { (path, pos) ->
                scroll.put(path, JSONArray(listOf(pos.index, pos.offset)))
            }
            array.put(
                JSONObject()
                    .put("id", tab.id)
                    .put("path", tab.currentPath)
                    .put("back", JSONArray(tab.backStack))
                    .put("forward", JSONArray(tab.forwardStack))
                    .put("scroll", scroll)
            )
        }
        dataStore.edit {
            it[TABS] = array.toString()
            it[ACTIVE_TAB] = activeTabId
        }
    }

    /** Returns the saved tabs and the active tab id, or null when nothing (valid) was stored. */
    suspend fun loadTabs(): Pair<List<TabState>, String>? {
        val prefs = safeData.first()
        val raw = prefs[TABS] ?: return null
        return runCatching {
            val array = JSONArray(raw)
            val tabs = (0 until array.length()).map { index ->
                val obj = array.getJSONObject(index)
                val scrollObj = obj.optJSONObject("scroll") ?: JSONObject()
                val scroll = HashMap<String, ScrollPos>()
                scrollObj.keys().forEach { key ->
                    val pair = scrollObj.getJSONArray(key)
                    scroll[key] = ScrollPos(pair.getInt(0), pair.getInt(1))
                }
                TabState(
                    id = obj.getString("id"),
                    currentPath = obj.getString("path"),
                    backStack = jsonToList(obj.optJSONArray("back")),
                    forwardStack = jsonToList(obj.optJSONArray("forward")),
                    scrollPositions = scroll
                )
            }
            if (tabs.isEmpty()) null else tabs to (prefs[ACTIVE_TAB] ?: tabs.first().id)
        }.getOrNull()
    }

    private fun jsonToList(array: JSONArray?): List<String> =
        if (array == null) emptyList() else (0 until array.length()).map { array.getString(it) }

    private fun encodeColors(map: Map<String, Int>): Set<String> =
        map.entries.map { "${it.key}$FIELD_SEPARATOR${it.value}" }.toSet()

    private fun decodeColors(set: Set<String>): Map<String, Int> {
        val result = HashMap<String, Int>()
        set.forEach { entry ->
            val split = entry.lastIndexOf(FIELD_SEPARATOR)
            if (split > 0) {
                val color = entry.substring(split + 1).toIntOrNull()
                if (color != null) result[entry.substring(0, split)] = color
            }
        }
        return result
    }

    private fun encodeList(list: List<String>): String = list.joinToString(LIST_SEPARATOR)

    private fun decodeList(raw: String?): List<String> =
        if (raw.isNullOrEmpty()) emptyList() else raw.split(LIST_SEPARATOR).filter { it.isNotEmpty() }
}
