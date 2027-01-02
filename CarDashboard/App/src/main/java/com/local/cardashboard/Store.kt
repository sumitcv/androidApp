package com.local.cardashboard

import android.content.Context
import android.util.AtomicFile
import java.io.File
import java.time.LocalDate
import org.json.JSONArray
import org.json.JSONObject

/** Everything the user saved, in one small file inside the app. The app itself sends it nowhere. */
object Store {
    var vehicles = listOf<Vehicle>()
    var currentId = 0
    var places = listOf<Place>()
    var home: Anchor? = null
    var work: Anchor? = null
    var palette = "highway"
    var isWarm = false
    var reminderDays = 30
    private var file: AtomicFile? = null

    val current get() = vehicles.firstOrNull { it.id == currentId } ?: vehicles.firstOrNull()

    fun load(context: Context) {
        if (file != null) return
        val saved = AtomicFile(File(context.filesDir, "Dashboard.json")); file = saved
        if (!saved.baseFile.exists()) return
        try { read(JSONObject(String(saved.readFully()))) } catch (error: Exception) {
            // Keep the unreadable file beside the new one instead of writing over the user's data.
            saved.baseFile.copyTo(File(context.filesDir, "DashboardUnread${System.currentTimeMillis()}.json"), true)
        }
    }

    fun save() {
        val target = file ?: return
        val stream = target.startWrite()
        try { stream.write(write().toString().toByteArray()); target.finishWrite(stream) } catch (error: Exception) { target.failWrite(stream) }
    }

    fun write(): JSONObject = JSONObject().put("version", 1).put("currentId", currentId).put("palette", palette).put("isWarm", isWarm).put("reminderDays", reminderDays)
        .put("home", home?.let(::writeAnchor)).put("work", work?.let(::writeAnchor))
        .put("vehicles", JSONArray(vehicles.map { vehicle ->
            JSONObject().put("id", vehicle.id).put("kind", vehicle.kind.name).put("name", vehicle.name).put("fuelType", vehicle.fuelType)
                .put("tyreTarget", vehicle.tyreTarget).put("rearTarget", vehicle.rearTarget).put("limit", vehicle.limit).put("isAutoVolume", vehicle.isAutoVolume).put("paperNoticeDay", vehicle.paperNoticeDay)
                .put("trip", vehicle.trip.let { JSONObject().put("meters", it.meters).put("movingMillis", it.movingMillis).put("maxSpeed", it.maxSpeed).put("lastMovedAt", it.lastMovedAt) })
                .put("fuelLogs", JSONArray(vehicle.fuelLogs.map { JSONObject().put("type", it.type).put("odometer", it.odometer).put("quantity", it.quantity).put("amount", it.amount).put("pump", it.pump).put("time", it.time) }))
                .put("papers", JSONObject().also { all -> vehicle.papers.forEach { (kind, paper) -> all.put(kind.name, JSONObject().put("date", paper.date).put("note", paper.note)) } })
        }))
        .put("places", JSONArray(places.map { JSONObject().put("id", it.id).put("kind", it.kind.name).put("name", it.name).put("note", it.note).put("area", it.area).put("latitude", it.latitude).put("longitude", it.longitude).put("savedAt", it.savedAt) }))

    fun read(json: JSONObject) {
        val readVehicles = json.getJSONArray("vehicles").objects().map { item ->
            Vehicle(item.getInt("id"), Kind.valueOf(item.getString("kind")), item.getString("name"), item.getString("fuelType"), item.getInt("tyreTarget"), item.getInt("rearTarget")).apply {
                limit = item.getInt("limit"); isAutoVolume = item.getBoolean("isAutoVolume"); paperNoticeDay = item.optString("paperNoticeDay")
                trip = item.getJSONObject("trip").let { Trip(it.getDouble("meters"), it.getLong("movingMillis"), it.getDouble("maxSpeed"), it.getLong("lastMovedAt")) }
                fuelLogs = item.getJSONArray("fuelLogs").objects().map { FuelLog(it.getString("type"), it.getDouble("odometer"), it.getDouble("quantity"), it.getDouble("amount"), it.getString("pump"), it.getString("time")) }
                val saved = item.getJSONObject("papers")
                papers = PaperKind.entries.filter { saved.has(it.name) }.associateWith { kind -> saved.getJSONObject(kind.name).let { Paper(LocalDate.parse(it.getString("date")).toString(), it.getString("note")) } }
            }
        }
        val readPlaces = json.getJSONArray("places").objects().map { Place(it.getInt("id"), PlaceKind.valueOf(it.getString("kind")), it.getString("name"), it.getString("note"), it.getString("area"), it.getDouble("latitude"), it.getDouble("longitude"), it.getString("savedAt")) }
        vehicles = readVehicles; places = readPlaces // only when all of it could be read
        currentId = json.getInt("currentId"); isWarm = json.getBoolean("isWarm"); reminderDays = json.getInt("reminderDays")
        palette = json.getString("palette").takeIf { id -> PALETTES.any { it.id == id } } ?: "highway"
        home = json.optJSONObject("home")?.let(::readAnchor); work = json.optJSONObject("work")?.let(::readAnchor)
    }

    private fun writeAnchor(anchor: Anchor) = JSONObject().put("address", anchor.address).put("latitude", anchor.latitude).put("longitude", anchor.longitude)
    private fun readAnchor(json: JSONObject) = Anchor(json.getString("address"), json.getDouble("latitude"), json.getDouble("longitude"))
    private fun JSONArray.objects() = (0 until length()).map { getJSONObject(it) }
}
