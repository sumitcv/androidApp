package com.local.cardlauncher

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** Everything the user chose, kept in one small preferences file. */
class Store(context: Context) {
    private val prefs = context.getSharedPreferences("Launcher", Context.MODE_PRIVATE)

    fun text(key: String, fallback: String): String = prefs.getString(key, fallback) ?: fallback
    fun put(key: String, value: String) = prefs.edit().putString(key, value).apply()
    fun number(key: String, fallback: Long = 0): Long = prefs.getLong(key, fallback)
    fun put(key: String, value: Long) = prefs.edit().putLong(key, value).apply()
    fun has(key: String) = prefs.contains(key)

    fun list(key: String, fallback: List<String>): List<String> {
        val saved = prefs.getString(key, null) ?: return fallback
        val array = JSONArray(saved)
        return List(array.length()) { array.getString(it) }
    }
    fun put(key: String, value: List<String>) = put(key, JSONArray(value).toString())

    fun map(key: String): MutableMap<String, String> {
        val json = JSONObject(text(key, "{}"))
        return json.keys().asSequence().associateWithTo(HashMap()) { json.getString(it) }
    }
    fun put(key: String, value: Map<String, String>) = put(key, JSONObject(value).toString())

    var paper by TextValue("paper", "light")
    var size by TextValue("size", "regular")
    var width by TextValue("width", "narrow")
    var icons by TextValue("icons", "original")
    var allApps by TextValue("allApps", "list")
    var goal by TextValue("goal", "8000")
    var routeApp by TextValue("routeApp", "Maps")
    var extra by TextValue("extra", "Steps")
    var openBox by TextValue("openBox", "Banking")

    private inner class TextValue(val key: String, val fallback: String) {
        operator fun getValue(owner: Any?, property: kotlin.reflect.KProperty<*>) = text(key, fallback)
        operator fun setValue(owner: Any?, property: kotlin.reflect.KProperty<*>, value: String) = put(key, value)
    }

    /** Quick dial: name and number, both picked by the user. */
    var dial: List<Pair<String, String>>
        get() = list("dial", emptyList()).map { it.substringBefore('\n') to it.substringAfter('\n') }
        set(value) = put("dial", value.map { it.first + "\n" + it.second })

    /** Cards the user ordered, plus any card added by a newer version. */
    var cards: List<String>
        get() = list("cards", CARD_NAMES.keys.toList()).filter { it in CARD_NAMES }.let { it + (CARD_NAMES.keys - it.toSet()) }
        set(value) = put("cards", value)

    var quick: List<String>
        get() = list("quick", listOf("Torch", "Hotspot", "Wi-Fi", "Bluetooth", "Rotate", "Airplane")).filter { it in QUICK_NAMES }
        set(value) = put("quick", value)

    companion object {
        const val MAX_FAVS = 12
        const val MAX_QUICK = 8
        const val MAX_DIAL = 3
        val CARD_NAMES = linkedMapOf(
            "place" to "Location", "phone" to "Battery, messages, quick dial", "weather" to "Weather", "network" to "Network",
            "steps" to "Steps", "quick" to "Quick buttons", "favs" to "Search and favourites",
        )
        val QUICK_NAMES = listOf("Torch", "Hotspot", "Wi-Fi", "Bluetooth", "Rotate", "Airplane", "Silent", "Mobile data", "Dark mode", "Scan QR")
        val EXTRAS = linkedMapOf(
            "Steps" to "From the step sensor", "Next alarm" to "From the clock", "Next meeting" to "From your calendar",
            "Distance" to "From the step sensor", "Sunset" to "From your location",
        )
    }
}
