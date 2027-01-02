package com.local.cardashboard

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

enum class Kind(val fuelTypes: List<String>) { Car(listOf("Petrol", "Diesel", "CNG")), Bike(listOf("Petrol", "CNG")) }

class FuelLog(val type: String, val odometer: Double, val quantity: Double, val amount: Double, val pump: String, val time: String)

data class Paper(val date: String, val note: String)

/** Dates that run out. The names are also the keys in the saved file. */
enum class PaperKind(val title: String, val icon: Int, val dateLabel: String) {
    Insurance("Insurance", R.drawable.icon_insurance, "Insurance ends on"),
    PUC("PUC", R.drawable.icon_air, "PUC ends on"),
    Registration("RC registration", R.drawable.icon_registration, "RC valid until"),
    Service("Service", R.drawable.icon_service, "Next service on"),
}

enum class PlaceKind(val title: String, val icon: Int) {
    Shop("Shop", R.drawable.icon_shop), Food("Food", R.drawable.icon_food), Fuel("Fuel", R.drawable.icon_fuel),
    Parking("Parking", R.drawable.icon_parking), Other("Other", R.drawable.icon_maps),
}

class Place(val id: Int, var kind: PlaceKind, var name: String, var note: String, var area: String, val latitude: Double, val longitude: Double, val savedAt: String)

/** Home or Work: an address the user typed, or a spot they stood on. */
class Anchor(val address: String, val latitude: Double, val longitude: Double)

class Trip(var meters: Double = 0.0, var movingMillis: Long = 0, var maxSpeed: Double = 0.0, var lastMovedAt: Long = 0) {
    val averageSpeed get() = if (movingMillis < 10_000) null else meters / movingMillis * 3600
    fun copy() = Trip(meters, movingMillis, maxSpeed, lastMovedAt)
}

class Vehicle(val id: Int, val kind: Kind, var name: String, var fuelType: String, var tyreTarget: Int, var rearTarget: Int) {
    var limit = if (kind == Kind.Bike) 60 else 80
    var isAutoVolume = false
    var trip = Trip()
    var fuelLogs = listOf<FuelLog>()
    var papers = mapOf<PaperKind, Paper>()
    var paperNoticeDay = ""
}

/** Average from full-tank fill-ups: the distance between the first and last, divided by all fuel after the first. */
class FuelSummary(allLogs: List<FuelLog>, type: String) {
    val logs = allLogs.filter { it.type == type }.sortedByDescending { it.odometer }
    val distance = if (logs.size > 1) logs.first().odometer - logs.last().odometer else 0.0
    private val used = logs.dropLast(1).sumOf { it.quantity }
    val average get() = if (distance > 0 && used > 0) distance / used else null
}

class DuePaper(val kind: PaperKind, val days: Int)

fun getDaysLeft(date: String, today: LocalDate) = ChronoUnit.DAYS.between(today, LocalDate.parse(date)).toInt()

/** The papers that need attention now, most urgent first. */
fun getDuePapers(vehicle: Vehicle, reminderDays: Int, today: LocalDate) =
    vehicle.papers.map { (kind, paper) -> DuePaper(kind, getDaysLeft(paper.date, today)) }.filter { it.days <= reminderDays }.sortedBy { it.days }

fun formatDays(days: Int) = if (days >= 730) "${(days / 365.25).toInt()} years" else "${formatNumber(days.toDouble())} day${if (days == 1) "" else "s"}"

fun describePaper(kind: PaperKind, days: Int): String {
    val isService = kind == PaperKind.Service
    return when {
        days < 0 -> if (isService) "Overdue by ${formatDays(-days)}" else "Expired ${formatDays(-days)} ago"
        days == 0 -> if (isService) "Due today" else "Ends today"
        else -> "${formatDays(days)} ${if (isService) "to go" else "left"}"
    }
}

/** Indian grouping: 1,25,000. At most one decimal. */
fun formatNumber(value: Double): String {
    val rounded = Math.round(Math.abs(value) * 10)
    val whole = (rounded / 10).toString()
    val grouped = if (whole.length <= 3) whole else whole.dropLast(3).reversed().chunked(2).joinToString(",").reversed() + "," + whole.takeLast(3)
    return (if (value < 0 && rounded > 0) "-" else "") + grouped + if (rounded % 10 == 0L) "" else ".${rounded % 10}"
}

private val DAY_TIME = DateTimeFormatter.ofPattern("d MMM, h:mm a", Locale.ENGLISH)
private val FULL_DAY = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH)
fun formatTime(time: String): String = LocalDateTime.parse(time).format(DAY_TIME).replace("AM", "am").replace("PM", "pm")
fun formatDay(date: String): String = LocalDate.parse(date).format(FULL_DAY)
fun getTimeNow(): String = LocalDateTime.now().truncatedTo(ChronoUnit.MINUTES).toString()
