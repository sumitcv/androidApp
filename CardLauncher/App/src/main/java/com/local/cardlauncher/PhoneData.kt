package com.local.cardlauncher

import android.Manifest
import android.annotation.SuppressLint
import android.app.ActivityManager
import android.app.AlarmManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.location.Geocoder
import android.location.Location
import android.location.LocationManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.TrafficStats
import android.os.BatteryManager
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.StatFs
import android.os.SystemClock
import android.provider.CalendarContract
import android.telephony.CellInfo
import android.telephony.CellSignalStrengthLte
import android.telephony.CellSignalStrengthNr
import android.telephony.SubscriptionManager
import android.telephony.TelephonyManager
import android.text.format.DateFormat
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.time.LocalDate
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors
import kotlin.math.roundToInt

/** One value on a card: text, unit and level (0 good, 1 fair, 2 poor, -1 plain). */
class Reading(val value: String, val unit: String = "", val level: Int = -1)

/** Live phone facts. Works only between [start] and [stop], so it uses no battery while Home is hidden. */
class PhoneData(private val context: Context, private val store: Store, private val onChange: () -> Unit) {
    private val main = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor()
    private val telephony = context.getSystemService(TelephonyManager::class.java)
    private val sensors = context.getSystemService(SensorManager::class.java)
    private val locations = context.getSystemService(LocationManager::class.java)
    private var isRunning = false

    var batteryPercent = 0; private set
    var batteryHeat = ""; private set
    var batteryTime = ""; private set
    var ramUsed = ""; private set
    var ramTotal = ""; private set
    var storageUsed = ""; private set
    var storageTotal = ""; private set
    var cpuSpeed = "–"; private set
    var cpuTop = ""; private set
    var internet = Reading("–"); private set
    var calling = Reading("–"); private set
    var signal = Reading("–"); private set
    var signalToNoise = Reading("–"); private set
    var networkName = "No network"; private set
    private val stepCounter = DayCounter("steps")
    private val dataCounter = DayCounter("data")
    val dataToday: String get() = bytes(dataCounter.total)
    val steps: Long get() = stepCounter.total
    val distance: String get() = String.format(Locale.ENGLISH, "%.1f km", steps * .00071)

    fun can(permission: String) = context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED
    val canCountSteps get() = can(Manifest.permission.ACTIVITY_RECOGNITION)
    val canLocate get() = can(Manifest.permission.ACCESS_COARSE_LOCATION)

    // region start and stop
    private val batteryReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) { readBattery(intent); onChange() }
    }
    private val tick = object : Runnable {
        override fun run() {
            readMemory(); readNetwork(); onChange()
            main.postDelayed(this, TICK_MS)
        }
    }
    private val stepListener = object : SensorEventListener {
        override fun onSensorChanged(event: SensorEvent) { stepCounter.add(event.values[0].toLong()); onChange() }
        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
    }

    fun start() {
        if (isRunning) return
        isRunning = true
        context.registerReceiver(batteryReceiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        readStorage()
        lastTime = 0
        tick.run()
        startSteps()
        refreshPlace()
    }

    fun stop() {
        if (!isRunning) return
        isRunning = false
        context.unregisterReceiver(batteryReceiver)
        main.removeCallbacks(tick)
        sensors.unregisterListener(stepListener)
        stepCounter.save()
        dataCounter.save()
    }

    fun startSteps() {
        val sensor = sensors.getDefaultSensor(Sensor.TYPE_STEP_COUNTER) ?: return
        sensors.unregisterListener(stepListener)
        if (canCountSteps) sensors.registerListener(stepListener, sensor, SensorManager.SENSOR_DELAY_NORMAL)
    }
    // endregion

    /**
     * Step and data counters run since the last restart. Each reading adds only what is new;
     * a smaller number than before means the phone was restarted. Kept in memory and written
     * once when Home is left, to spare the storage.
     */
    private inner class DayCounter(private val name: String) {
        private var day = store.number(name + "Day")
        private var last = store.number(name + "Last", -1)
        private var savedLast = last
        var total = store.number(name + "Today"); private set

        fun add(counter: Long) {
            val today = LocalDate.now().toEpochDay()
            val added = if (last < 0) 0 else if (counter >= last) counter - last else counter
            total = if (day == today) total + added else added
            day = today
            last = counter
        }
        fun save() {
            if (last == savedLast) return
            store.put(name + "Day", day); store.put(name + "Today", total); store.put(name + "Last", last)
            savedLast = last
        }
    }

    private fun readBattery(intent: Intent) {
        val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
        batteryPercent = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, 0) * 100 / scale
        batteryHeat = "${(intent.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) / 10f).roundToInt()}°C"
        val isPlugged = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0
        val power = context.getSystemService(PowerManager::class.java)
        val charge = context.getSystemService(BatteryManager::class.java)
        batteryTime = if (isPlugged) {
            val left = charge.computeChargeTimeRemaining()
            if (batteryPercent >= 100) "Full" else if (left > 0) "Full in ${span(left / 60000)}" else "Charging"
        } else power.batteryDischargePrediction?.toMinutes()?.takeIf { it > 0 }?.let { if (it >= 60) "${it / 60} h left" else "$it min left" } ?: "On battery"
    }
    private fun span(minutes: Long) = if (minutes >= 60) "${minutes / 60}h ${minutes % 60}m" else "$minutes min"

    private fun readMemory() {
        val info = ActivityManager.MemoryInfo()
        context.getSystemService(ActivityManager::class.java).getMemoryInfo(info)
        ramUsed = gigabytes(info.totalMem - info.availMem)
        ramTotal = gigabytes(info.totalMem)
        var now = 0L
        var top = 0L
        for (core in 0 until Runtime.getRuntime().availableProcessors()) {
            now = maxOf(now, readNumber("/sys/devices/system/cpu/cpu$core/cpufreq/scaling_cur_freq"))
            if (cpuTop.isEmpty()) top = maxOf(top, readNumber("/sys/devices/system/cpu/cpu$core/cpufreq/cpuinfo_max_freq"))
        }
        if (now > 0) cpuSpeed = gigahertz(now)
        if (top > 0) cpuTop = gigahertz(top)
    }
    private fun readNumber(path: String) = try { File(path).readText().trim().toLong() } catch (error: Exception) { 0L }
    private fun gigahertz(kilohertz: Long) = String.format(Locale.ENGLISH, "%.1f GHz", kilohertz / 1e6)
    private fun gigabytes(value: Long) = String.format(Locale.ENGLISH, "%.1f GB", value / 1073741824.0)

    private fun readStorage() {
        val stats = StatFs(Environment.getDataDirectory().path)
        storageUsed = "${(stats.totalBytes - stats.availableBytes) / 1_000_000_000} GB"
        storageTotal = "${stats.totalBytes / 1_000_000_000} GB"
    }

    // region network
    private var lastBytes = 0L
    private var lastTime = 0L

    @SuppressLint("MissingPermission")
    private fun readNetwork() {
        val now = SystemClock.elapsedRealtime()
        val received = TrafficStats.getTotalRxBytes()
        val mobile = TrafficStats.getMobileRxBytes() + TrafficStats.getMobileTxBytes()
        if (mobile >= 0) dataCounter.add(mobile)
        val manager = context.getSystemService(ConnectivityManager::class.java)
        val abilities = manager.getNetworkCapabilities(manager.activeNetwork)
        val isOnline = abilities?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true
        val level = if (isOnline) 0 else if (abilities != null) 1 else 2
        if (abilities == null) internet = Reading("Off", "", level)
        else if (lastTime > 0 && now > lastTime) {
            val rate = (received - lastBytes) * 1000 / (now - lastTime)
            internet = if (rate >= 100_000) Reading(String.format(Locale.ENGLISH, "%.1f", rate / 1e6), "MB/s", level) else Reading("${rate / 1000}", "KB/s", level)
        }
        lastBytes = received
        lastTime = now

        val data = telephony.createForSubscriptionId(SubscriptionManager.getDefaultDataSubscriptionId())
        val mobileName = kindOf(typeOrUnknown { data.dataNetworkType })
        networkName = when {
            abilities == null -> "No network"
            abilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
            abilities.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> mobileName
            else -> "Online"
        }
        calling = when (typeOrUnknown { telephony.voiceNetworkType }) {
            TelephonyManager.NETWORK_TYPE_LTE -> Reading("VoLTE", "", 0)
            TelephonyManager.NETWORK_TYPE_NR -> Reading("VoNR", "", 0)
            TelephonyManager.NETWORK_TYPE_IWLAN -> Reading("VoWiFi", "", 0)
            TelephonyManager.NETWORK_TYPE_UNKNOWN -> Reading("–", "", -1)
            TelephonyManager.NETWORK_TYPE_GSM, TelephonyManager.NETWORK_TYPE_EDGE, TelephonyManager.NETWORK_TYPE_GPRS -> Reading("2G", "", 1)
            else -> Reading("3G", "", 1)
        }
        readSignal(data)
    }

    private fun typeOrUnknown(read: () -> Int) = try { read() } catch (error: RuntimeException) { TelephonyManager.NETWORK_TYPE_UNKNOWN }
    private fun kindOf(type: Int) = when (type) {
        TelephonyManager.NETWORK_TYPE_NR -> "5G"
        TelephonyManager.NETWORK_TYPE_LTE -> if (telephony.signalStrength?.getCellSignalStrengths(CellSignalStrengthNr::class.java)?.any { it.ssRsrp != CellInfo.UNAVAILABLE } == true) "5G" else "4G"
        TelephonyManager.NETWORK_TYPE_UNKNOWN -> "Mobile"
        TelephonyManager.NETWORK_TYPE_EDGE, TelephonyManager.NETWORK_TYPE_GPRS, TelephonyManager.NETWORK_TYPE_GSM -> "2G"
        else -> "3G"
    }

    private fun readSignal(manager: TelephonyManager) {
        val cells = manager.signalStrength?.cellSignalStrengths.orEmpty()
        val nr = cells.filterIsInstance<CellSignalStrengthNr>().firstOrNull { it.ssRsrp != CellInfo.UNAVAILABLE }
        val lte = cells.filterIsInstance<CellSignalStrengthLte>().firstOrNull { it.rsrp != CellInfo.UNAVAILABLE }
        val power = lte?.rsrp ?: nr?.ssRsrp ?: cells.firstOrNull()?.dbm ?: CellInfo.UNAVAILABLE
        val ratio = lte?.rssnr?.takeIf { it != CellInfo.UNAVAILABLE } ?: nr?.ssSinr ?: CellInfo.UNAVAILABLE
        signal = if (power == CellInfo.UNAVAILABLE) Reading("–") else Reading("$power", "dBm", if (power >= -90) 0 else if (power >= -105) 1 else 2)
        signalToNoise = if (ratio == CellInfo.UNAVAILABLE) Reading("–") else Reading("$ratio", "dB", if (ratio >= 13) 0 else if (ratio >= 3) 1 else 2)
    }
    // endregion

    // region place and weather
    var placeName = store.text("placeName", ""); private set
    var placeDetail = store.text("placeDetail", ""); private set
    val point: String get() = store.text("point", "")
    private var isPlaceBusy = false
    private var sky: Map<String, String> = store.map("weather")
    val hasWeather get() = sky.isNotEmpty()
    fun weather(key: String) = sky[key] ?: "–"
    val airLevel: Int get() = weather("air").toIntOrNull()?.let { if (it <= 50) 0 else if (it <= 150) 1 else 2 } ?: -1

    @SuppressLint("MissingPermission")
    fun refreshPlace(isForced: Boolean = false) {
        if (!canLocate || isPlaceBusy) return
        val now = System.currentTimeMillis()
        if (!isForced && now - store.number("placeTime") < PLACE_MS) return refreshWeather()
        val provider = listOf(LocationManager.FUSED_PROVIDER, LocationManager.NETWORK_PROVIDER).firstOrNull { locations.isProviderEnabled(it) }
        if (provider == null) { if (placeName.isEmpty()) placeDetail = "Location is off"; return }
        isPlaceBusy = true
        locations.getCurrentLocation(provider, null, worker) { found ->
            val place = found ?: locations.getLastKnownLocation(provider)
            if (place != null) namePlace(place)
            main.post { isPlaceBusy = false; onChange(); refreshWeather() }
        }
    }

    @Suppress("DEPRECATION")
    private fun namePlace(place: Location) {
        store.put("point", "${place.latitude},${place.longitude}")
        val address = try { Geocoder(context, Locale.ENGLISH).getFromLocation(place.latitude, place.longitude, 1)?.firstOrNull() } catch (error: Exception) { null } ?: return
        val town = address.locality ?: address.subAdminArea ?: address.adminArea ?: ""
        val area = address.subLocality ?: town.ifEmpty { address.featureName ?: "Here" }
        val detail = listOfNotNull(address.thoroughfare?.takeIf { it != area }, town.takeIf { it.isNotEmpty() && it != area }).joinToString(", ").ifEmpty { address.adminArea ?: "" }
        store.put("placeName", area)
        store.put("placeDetail", detail)
        store.put("placeTime", System.currentTimeMillis())
        main.post { placeName = area; placeDetail = detail }
    }

    /** Open-Meteo gets the position rounded to about 11 km, nothing else. */
    private fun refreshWeather() {
        val parts = point.split(',')
        if (parts.size != 2 || System.currentTimeMillis() - store.number("weatherTry") < WEATHER_MS) return
        store.put("weatherTry", System.currentTimeMillis())
        val where = String.format(Locale.ENGLISH, "latitude=%.1f&longitude=%.1f&timezone=auto", parts[0].toDouble(), parts[1].toDouble())
        worker.execute {
            try {
                val sky = load("https://api.open-meteo.com/v1/forecast?$where&current=temperature_2m,relative_humidity_2m,weather_code&daily=precipitation_probability_max,sunset&forecast_days=1")
                val air = try { load("https://air-quality-api.open-meteo.com/v1/air-quality?$where&current=us_aqi").getJSONObject("current").optDouble("us_aqi") } catch (error: Exception) { Double.NaN }
                val current = sky.getJSONObject("current")
                val daily = sky.getJSONObject("daily")
                store.put("weather", mapOf(
                    "sky" to skyName(current.getInt("weather_code")),
                    "heat" to "${current.getDouble("temperature_2m").roundToInt()}°",
                    "damp" to "${current.getInt("relative_humidity_2m")}%",
                    "rain" to (daily.getJSONArray("precipitation_probability_max").opt(0)?.toString()?.toDoubleOrNull()?.let { "${it.roundToInt()}%" } ?: "–"),
                    "air" to if (air.isNaN()) "–" else "${air.roundToInt()}",
                    "sunset" to daily.getJSONArray("sunset").getString(0).substringAfter('T'),
                ))
            } catch (error: Exception) {
                // Offline: try again in a few minutes and keep the last known weather.
                store.put("weatherTry", System.currentTimeMillis() - WEATHER_MS + RETRY_MS)
            }
            main.post { sky = store.map("weather"); onChange() }
        }
    }

    private fun load(address: String): JSONObject {
        val connection = URL(address).openConnection() as HttpURLConnection
        connection.connectTimeout = 10_000
        connection.readTimeout = 10_000
        connection.setRequestProperty("User-Agent", "CardLauncher")
        try { return JSONObject(connection.inputStream.bufferedReader().readText()) } finally { connection.disconnect() }
    }
    private fun skyName(code: Int) = when (code) {
        0 -> "Clear now"; 1, 2 -> "Some cloud"; 3 -> "Cloudy"; 45, 48 -> "Fog"; in 51..57 -> "Drizzle"
        in 61..67, in 80..82 -> "Rain now"; in 71..77, 85, 86 -> "Snow"; else -> "Storm"
    }
    // endregion

    /** Value and note for the row that shows steps by default. */
    fun extra(name: String): Pair<String, String> = when (name) {
        "Next alarm" -> (context.getSystemService(AlarmManager::class.java).nextAlarmClock?.let { DateFormat.format("EEE h:mm a", Date(it.triggerTime)).toString() } ?: "None") to "From the clock"
        "Next meeting" -> nextMeeting()
        "Distance" -> (if (canCountSteps) distance else "–") to "Walked today"
        "Sunset" -> weather("sunset") to "At your location"
        else -> String.format(Locale("en", "IN"), "%,d", steps) to "Today"
    }

    private var meeting = "–" to "Tap to allow calendar"
    private var meetingTime = 0L
    private fun nextMeeting(): Pair<String, String> {
        if (!can(Manifest.permission.READ_CALENDAR)) return "–" to "Allow the calendar first"
        if (SystemClock.elapsedRealtime() - meetingTime < 60_000 && meetingTime > 0) return meeting
        meetingTime = SystemClock.elapsedRealtime()
        val now = System.currentTimeMillis()
        val address = CalendarContract.Instances.CONTENT_URI.buildUpon().appendPath("$now").appendPath("${now + 86_400_000}").build()
        val columns = arrayOf(CalendarContract.Instances.BEGIN, CalendarContract.Instances.TITLE)
        meeting = try {
            context.contentResolver.query(address, columns, "allDay = 0 AND begin >= $now", null, "begin ASC")?.use { if (it.moveToFirst()) DateFormat.format("h:mm a", Date(it.getLong(0))).toString() to (it.getString(1) ?: "Meeting") else null }
        } catch (error: RuntimeException) { null } ?: ("None" to "Next 24 hours")
        return meeting
    }

    private fun bytes(value: Long) = if (value >= 1_000_000_000) String.format(Locale.ENGLISH, "%.1f GB", value / 1e9) else "${value / 1_000_000} MB"

    private companion object {
        const val TICK_MS = 3000L
        const val PLACE_MS = 5 * 60_000L
        const val WEATHER_MS = 30 * 60_000L
        const val RETRY_MS = 3 * 60_000L
    }
}
