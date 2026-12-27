package com.nearpulse.app

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.Locale

class PlacesApiException(message: String) : IOException(message)

/**
 * Minimal client for Places API (New): Nearby Search and Text Search with a tight field mask and a
 * 10-minute in-memory cache so repeat lookups cost no quota.
 */
class PlacesApiClient(context: Context, private val apiKey: String) {

    private val packageName = context.packageName
    private val certSha1: String? = signingCertSha1(context)
    private val cache = ResponseCache(ttlMillis = CACHE_TTL_MILLIS, maxEntries = 40)

    @Volatile var networkCalls = 0
        private set
    @Volatile var cacheHits = 0
        private set

    val hasKey: Boolean get() = apiKey.isNotBlank()

    /** Places within [radiusMeters] of the point. [includedTypes] empty = whatever is popular there. */
    suspend fun searchNearby(
        lat: Double,
        lng: Double,
        radiusMeters: Int,
        includedTypes: List<String> = emptyList(),
        forceNetwork: Boolean = false,
    ): List<Place> {
        val key = CacheKey.of(lat, lng, radiusMeters, "nearby:" + includedTypes.joinToString(","))
        return cachedOrFetch(key, forceNetwork) {
            val body = JSONObject().apply {
                put("maxResultCount", 20)
                put("languageCode", "en")
                if (includedTypes.isNotEmpty()) put("includedTypes", JSONArray(includedTypes))
                put("locationRestriction", JSONObject().put("circle", circle(lat, lng, radiusMeters)))
            }
            post(NEARBY_URL, body)
        }
    }

    /**
     * Free-text search. With [biasRadiusMeters] the results lean towards the point; without it there are no
     * bounds at all, which is what City Explorer wants for landmarks 10–40 km away.
     */
    suspend fun searchText(
        query: String,
        lat: Double?,
        lng: Double?,
        biasRadiusMeters: Int?,
        forceNetwork: Boolean = false,
    ): List<Place> {
        val key = CacheKey.of(lat ?: 0.0, lng ?: 0.0, biasRadiusMeters ?: 0, "text:" + query.trim().lowercase(Locale.ROOT))
        return cachedOrFetch(key, forceNetwork) {
            val body = JSONObject().apply {
                put("textQuery", query)
                put("pageSize", 20)
                put("languageCode", "en")
                if (lat != null && lng != null && biasRadiusMeters != null) {
                    put("locationBias", JSONObject().put("circle", circle(lat, lng, biasRadiusMeters)))
                }
            }
            post(TEXT_URL, body)
        }
    }

    private suspend fun cachedOrFetch(key: CacheKey, forceNetwork: Boolean, fetch: suspend () -> List<Place>): List<Place> {
        if (!forceNetwork) {
            cache.get(key)?.let {
                cacheHits++
                return it
            }
        }
        val result = fetch()
        cache.put(key, result)
        return result
    }

    private fun circle(lat: Double, lng: Double, radius: Int) = JSONObject()
        .put("center", JSONObject().put("latitude", lat).put("longitude", lng))
        .put("radius", radius.toDouble().coerceIn(1.0, 50_000.0))

    private suspend fun post(url: String, body: JSONObject): List<Place> = withContext(Dispatchers.IO) {
        if (!hasKey) throw PlacesApiException("PLACES_API_KEY is not set")
        networkCalls++
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 12_000
            readTimeout = 15_000
            doOutput = true
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
            setRequestProperty("X-Goog-Api-Key", apiKey)
            setRequestProperty("X-Goog-FieldMask", FIELD_MASK)
            // Lets keys restricted to "Android apps" accept the call.
            setRequestProperty("X-Android-Package", packageName)
            certSha1?.let { setRequestProperty("X-Android-Cert", it) }
        }
        try {
            connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            if (code !in 200..299) throw PlacesApiException(describeError(code, text))
            parsePlaces(text)
        } finally {
            connection.disconnect()
        }
    }

    companion object {
        const val CACHE_TTL_MILLIS = 10 * 60 * 1000L
        private const val NEARBY_URL = "https://places.googleapis.com/v1/places:searchNearby"
        private const val TEXT_URL = "https://places.googleapis.com/v1/places:searchText"

        const val FIELD_MASK = "places.id,places.displayName,places.formattedAddress,places.location,places.types," +
            "places.primaryType,places.rating,places.userRatingCount,places.nationalPhoneNumber," +
            "places.regularOpeningHours.openNow,places.editorialSummary,places.priceLevel"

        fun parsePlaces(json: String): List<Place> {
            if (json.isBlank()) return emptyList()
            val array = JSONObject(json).optJSONArray("places") ?: return emptyList()
            return (0 until array.length()).mapNotNull { index -> parsePlace(array.optJSONObject(index)) }
        }

        private fun parsePlace(obj: JSONObject?): Place? {
            obj ?: return null
            val location = obj.optJSONObject("location") ?: return null
            val types = obj.optJSONArray("types")?.let { arr -> (0 until arr.length()).map { arr.optString(it) } }.orEmpty()
            return Place(
                id = obj.optString("id").ifBlank { return null },
                name = obj.optJSONObject("displayName")?.optString("text").orEmpty().ifBlank { "Unnamed place" },
                address = obj.optString("formattedAddress"),
                lat = location.optDouble("latitude"),
                lng = location.optDouble("longitude"),
                types = types,
                primaryType = obj.optString("primaryType").ifBlank { null },
                rating = if (obj.has("rating")) obj.optDouble("rating") else null,
                userRatingCount = if (obj.has("userRatingCount")) obj.optInt("userRatingCount") else null,
                phone = obj.optString("nationalPhoneNumber").ifBlank { null },
                openNow = obj.optJSONObject("regularOpeningHours")?.let { if (it.has("openNow")) it.optBoolean("openNow") else null },
                summary = obj.optJSONObject("editorialSummary")?.optString("text")?.ifBlank { null },
                priceLevel = obj.optString("priceLevel").ifBlank { null },
            )
        }

        private fun describeError(code: Int, body: String): String {
            val message = runCatching { JSONObject(body).getJSONObject("error").optString("message") }.getOrNull()
            val hint = when (code) {
                400 -> "Bad request"
                401, 403 -> "Key rejected — enable Places API (New) and billing, and check key restrictions"
                429 -> "Quota exceeded — try again later"
                else -> "Places API error"
            }
            return if (message.isNullOrBlank()) "$hint (HTTP $code)" else "$hint (HTTP $code): $message"
        }

        private fun signingCertSha1(context: Context): String? = runCatching {
            val pm = context.packageManager
            val signatures = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
                    .signingInfo?.apkContentsSigners
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNATURES).signatures
            }
            val bytes = signatures?.firstOrNull()?.toByteArray() ?: return@runCatching null
            MessageDigest.getInstance("SHA-1").digest(bytes).joinToString("") { "%02X".format(it) }
        }.getOrNull()
    }
}

/** Cache key with coordinates rounded to ~110 m so small GPS jitter still hits the cache. */
data class CacheKey(val latE3: Long, val lngE3: Long, val radius: Int, val query: String) {
    companion object {
        fun of(lat: Double, lng: Double, radius: Int, query: String) =
            CacheKey(Math.round(lat * 1000), Math.round(lng * 1000), radius, query)
    }
}

class ResponseCache(
    private val ttlMillis: Long,
    private val maxEntries: Int,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private data class Entry(val places: List<Place>, val storedAt: Long)

    private val map = object : LinkedHashMap<CacheKey, Entry>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<CacheKey, Entry>?) = size > maxEntries
    }

    @Synchronized
    fun get(key: CacheKey): List<Place>? {
        val entry = map[key] ?: return null
        if (clock() - entry.storedAt > ttlMillis) {
            map.remove(key)
            return null
        }
        return entry.places
    }

    @Synchronized
    fun put(key: CacheKey, places: List<Place>) {
        map[key] = Entry(places, clock())
    }
}
