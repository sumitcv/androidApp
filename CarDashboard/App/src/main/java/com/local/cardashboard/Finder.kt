package com.local.cardashboard

import android.content.Context
import android.location.Geocoder
import android.net.Uri
import android.os.Handler
import android.os.Looper
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import org.json.JSONArray
import org.json.JSONObject

/** Somewhere to go. */
class Spot(val name: String, val detail: String, val latitude: Double, val longitude: Double)

/** Asks the free OpenStreetMap services for ways and places. They get only the positions or the words searched for, never a name or an id. */
object Finder {
    private val worker = Executors.newCachedThreadPool()
    private val main = Handler(Looper.getMainLooper())
    /** Replaced in the tests, so that they need no internet. */
    var fetch: (String, String?) -> String = ::download

    /** [onDone] gets null when there is no internet or no way. */
    fun findRoute(kind: Kind, latitude: Double, longitude: Double, heading: Float?, target: Spot, onDone: (Route?) -> Unit) = run(onDone) {
        val start = JSONObject().put("lat", latitude).put("lon", longitude)
        if (heading != null) start.put("heading", Math.round(heading) % 360).put("heading_tolerance", 60)
        val body = JSONObject().put("locations", JSONArray().put(start).put(JSONObject().put("lat", target.latitude).put("lon", target.longitude)))
            .put("costing", if (kind == Kind.Bike) "motorcycle" else "auto").put("units", "kilometers").put("language", "en-US")
        Route.parse(fetch("https://valhalla1.openstreetmap.de/route", body.toString()))
    }

    /** Words typed by the user. Android's own address search knows Indian addresses best, OpenStreetMap adds shops and sights. */
    fun findPlaces(context: Context, words: String, latitude: Double?, longitude: Double?, onDone: (List<Spot>?) -> Unit) {
        val appContext = context.applicationContext
        run(onDone) {
            var failures = 0
            val addresses = worker.submit<List<Spot>> { findAddresses(appContext, words, latitude, longitude) } // both are asked at the same time
            // About a kilometre is exact enough to put near places first.
            val near = if (latitude == null || longitude == null) "" else String.format(Locale.ENGLISH, "&lat=%.2f&lon=%.2f", latitude, longitude)
            val second = try { readPlaces(fetch("https://photon.komoot.io/api/?q=${Uri.encode(words)}$near&limit=6&lang=en", null), words) } catch (error: Exception) { failures++; emptyList() }
            val first = try { addresses.get(6, TimeUnit.SECONDS) } catch (error: Exception) { failures++; addresses.cancel(true); emptyList() } // a phone service that hangs must not hold up the rest
            if (failures == 2) null else mergeSpots(first, second)
        }
    }
    fun findNear(tags: List<String>, title: String, latitude: Double, longitude: Double, onDone: (List<Spot>?) -> Unit) = run(onDone) {
        val query = String.format(Locale.ENGLISH, "https://photon.komoot.io/reverse?lat=%.3f&lon=%.3f&radius=15&limit=8&lang=en", latitude, longitude) + tags.joinToString("") { "&osm_tag=$it" }
        readPlaces(fetch(query, null), title).sortedBy { getMeters(latitude, longitude, it.latitude, it.longitude) }
    }

    private fun <T> run(onDone: (T?) -> Unit, work: () -> T?) { worker.execute { val result = try { work() } catch (error: Exception) { null }; main.post { onDone(result) } } }

    @Suppress("DEPRECATION")
    private fun findAddresses(context: Context, words: String, latitude: Double?, longitude: Double?): List<Spot> {
        check(Geocoder.isPresent())
        val coder = Geocoder(context, Locale.ENGLISH)
        val near = if (latitude != null && longitude != null) coder.getFromLocationName(words, 4, latitude - .5, longitude - .5, latitude + .5, longitude + .5).orEmpty() else emptyList()
        return near.ifEmpty { coder.getFromLocationName(words, 4).orEmpty() }.filter { it.hasLatitude() && it.hasLongitude() }.map { found ->
            val line = found.getAddressLine(0).orEmpty(); val name = found.featureName?.takeIf { it.any(Char::isLetter) && '+' !in it } ?: words
            Spot(name, line.ifEmpty { listOfNotNull(found.subLocality, found.locality, found.adminArea).joinToString(", ") }, found.latitude, found.longitude)
        }
    }
    fun readPlaces(text: String, title: String): List<Spot> {
        val all = JSONObject(text).getJSONArray("features")
        return (0 until all.length()).map { index ->
            val item = all.getJSONObject(index); val facts = item.getJSONObject("properties"); val point = item.getJSONObject("geometry").getJSONArray("coordinates")
            val detail = listOf("street", "locality", "district", "city").map { facts.optString(it) }.filter { it.isNotEmpty() }.distinct().take(3).joinToString(", ")
            Spot(facts.optString("name").ifEmpty { facts.optString("street").ifEmpty { title } }, detail, point.getDouble(1), point.getDouble(0))
        }
    }
    fun mergeSpots(first: List<Spot>, second: List<Spot>): List<Spot> {
        val all = ArrayList<Spot>()
        (first + second).forEach { spot -> if (all.none { getMeters(it.latitude, it.longitude, spot.latitude, spot.longitude) < 80 }) all += spot }
        return all.take(7)
    }

    private fun download(address: String, body: String?): String {
        val connection = URL(address).openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = 10_000; connection.readTimeout = 20_000; connection.setRequestProperty("User-Agent", "CarDashboardAndroid/1.0")
            if (body != null) { connection.doOutput = true; connection.setRequestProperty("Content-Type", "application/json"); connection.outputStream.use { it.write(body.toByteArray()) } }
            if (connection.responseCode != 200) throw java.io.IOException("Answer ${connection.responseCode}")
            return connection.inputStream.use { it.readBytes() }.toString(Charsets.UTF_8)
        } finally { connection.disconnect() }
    }
}
