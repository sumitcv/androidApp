package com.local.nammametropulse.data

import com.local.nammametropulse.domain.DayKind
import com.local.nammametropulse.domain.DayTimetable
import com.local.nammametropulse.domain.Direction
import com.local.nammametropulse.domain.DirectionSchedule
import com.local.nammametropulse.domain.FareSlab
import com.local.nammametropulse.domain.FareTable
import com.local.nammametropulse.domain.HeadwayWindow
import com.local.nammametropulse.domain.MetroLine
import com.local.nammametropulse.domain.ParkingInfo
import com.local.nammametropulse.domain.StopTiming
import com.local.nammametropulse.domain.TimetableData
import com.local.nammametropulse.domain.TimetableGenerator
import com.local.nammametropulse.domain.TrainSchedule
import com.local.nammametropulse.domain.TrainService
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/**
 * One data document, bundled in `assets/metro_data.json` or fetched from the sync address. Every section is optional,
 * so a server can update only the timetable, say. A section that fails validation is dropped and reported.
 */
data class MetroData(
    val dataVersion: Int,
    val publishedAt: String,
    val source: String,
    val timetable: TimetableData?,
    val fares: FareTable?,
    val parking: List<ParkingInfo>?,
)

data class ParseResult(val data: MetroData?, val problems: List<String>)

object MetroDataParser {
    const val SCHEMA_VERSION = 1
    private const val MAX_NOTE = 240

    fun parse(text: String): ParseResult {
        val problems = mutableListOf<String>()
        val root = try {
            JSONObject(text)
        } catch (e: JSONException) {
            return ParseResult(null, listOf("Not valid JSON"))
        }
        if (root.optInt("schemaVersion", -1) != SCHEMA_VERSION) {
            return ParseResult(null, listOf("Unsupported schemaVersion (this app reads $SCHEMA_VERSION)"))
        }
        val version = root.optInt("dataVersion", -1)
        if (version < 1) return ParseResult(null, listOf("dataVersion must be a whole number of 1 or more"))

        val timetable = root.optJSONObject("timetable")?.let { section ->
            runSection("timetable", problems) { parseTimetable(section) }
        }
        val fares = root.optJSONObject("fares")?.let { section -> runSection("fares", problems) { parseFares(section) } }
        val parking = root.optJSONObject("parking")?.let { section -> runSection("parking", problems) { parseParking(section) } }

        if (timetable == null && fares == null && parking == null) {
            return ParseResult(null, problems.ifEmpty { listOf("The document has no timetable, fares or parking section") })
        }
        val data = MetroData(
            dataVersion = version,
            publishedAt = root.optString("publishedAt", ""),
            source = root.optString("source", "").take(MAX_NOTE),
            timetable = timetable,
            fares = fares,
            parking = parking,
        )
        return ParseResult(data, problems)
    }

    private fun <T> runSection(name: String, problems: MutableList<String>, block: () -> T): T? =
        try {
            block()
        } catch (e: SectionException) {
            problems += "$name ignored: ${e.message}"
            null
        } catch (e: JSONException) {
            problems += "$name ignored: ${e.message}"
            null
        }

    private class SectionException(message: String) : Exception(message)

    // ---- timetable -----------------------------------------------------------------------------

    private fun parseTimetable(section: JSONObject): TimetableData {
        val weekday = parseDay(section.optJSONObject("weekday") ?: throw SectionException("weekday is missing"), "weekday")
        val saturday = section.optJSONObject("saturday")?.let { parseDay(it, "saturday") } ?: weekday
        val sunday = parseDay(section.optJSONObject("sunday") ?: throw SectionException("sunday is missing"), "sunday")
        val data = TimetableData(
            mapOf(DayKind.WEEKDAY to weekday, DayKind.SATURDAY to saturday, DayKind.SUNDAY to sunday),
            section.optJSONObject("trains")?.let(::parseTrains),
        )
        TimetableGenerator.validate(data)?.let { throw SectionException(it) }
        return data
    }

    private fun parseTrains(section: JSONObject): TrainSchedule = TrainSchedule(
        MetroLine.entries.flatMap { line ->
            val lineJson = section.getJSONObject(line.name)
            Direction.entries.map { direction -> (line to direction) to parseDirection(lineJson.getJSONObject(direction.name)) }
        }.toMap(),
    )

    private fun parseDirection(json: JSONObject): DirectionSchedule {
        val stops = json.getJSONArray("stops")
        val timings = (0 until stops.length()).associate { index ->
            val stop = stops.getJSONArray(index)
            stop.getString(0) to StopTiming(stop.getInt(1), stop.getInt(2))
        }
        val days = json.getJSONObject("days")
        val services = DayKind.entries.associateWith { kind ->
            val list = days.getJSONArray(kind.name.lowercase())
            (0 until list.length()).map { index ->
                val service = list.getJSONObject(index)
                val departures = service.getJSONArray("departures")
                TrainService(
                    fromCode = service.getString("from"),
                    toCode = service.getString("to"),
                    departures = (0 until departures.length()).map { parseClockSeconds(departures.getString(it)) },
                )
            }
        }
        return DirectionSchedule(timings, services)
    }

    /** "05:30" or "05:30:15" to seconds after midnight. */
    private fun parseClockSeconds(text: String): Int {
        val seconds = if (text.length == 8 && text[5] == ':') text.substring(6).toIntOrNull()?.takeIf { it in 0..59 } else 0
        return parseClock(if (text.length == 8) text.take(5) else text, "departure") * 60 +
            (seconds ?: throw SectionException("departure must look like 05:30 or 05:30:15"))
    }

    private fun parseDay(day: JSONObject, name: String): DayTimetable {
        val windowsJson = day.optJSONArray("windows") ?: throw SectionException("$name has no windows")
        val windows = (0 until windowsJson.length()).map { index ->
            val w = windowsJson.optJSONObject(index) ?: throw SectionException("$name window $index is not an object")
            HeadwayWindow(
                fromMinute = parseClock(w.optString("from"), "$name from"),
                toMinute = parseClock(w.optString("to"), "$name to"),
                pattern = intList(w.optJSONArray("headway"), "$name headway"),
                corePattern = w.optJSONArray("coreHeadway")?.let { intList(it, "$name coreHeadway") }
                    ?: intList(w.optJSONArray("headway"), "$name headway"),
            )
        }
        if (!day.has("lastDepartureMinute")) throw SectionException("$name has no lastDepartureMinute")
        return DayTimetable(windows, day.getInt("lastDepartureMinute"))
    }

    /** "05:30" to 330. Hours up to 26 are allowed for times after midnight. */
    fun parseClock(text: String, what: String): Int {
        val match = Regex("""(\d{1,2}):(\d{2})""").matchEntire(text.trim()) ?: throw SectionException("$what must look like 05:30")
        val hours = match.groupValues[1].toInt()
        val minutes = match.groupValues[2].toInt()
        if (hours > 26 || minutes > 59) throw SectionException("$what is not a valid time")
        return hours * 60 + minutes
    }

    private fun intList(array: JSONArray?, what: String): List<Int> {
        if (array == null || array.length() == 0) throw SectionException("$what is missing")
        return (0 until array.length()).map { array.getInt(it) }
    }

    // ---- fares ---------------------------------------------------------------------------------

    private fun parseFares(section: JSONObject): FareTable {
        val slabsJson = section.optJSONArray("slabs") ?: throw SectionException("slabs are missing")
        val slabs = (0 until slabsJson.length()).map { index ->
            val slab = slabsJson.getJSONObject(index)
            FareSlab(slab.getDouble("upToKm"), slab.getInt("fare"))
        }
        val table = FareTable(
            slabs = slabs,
            maxFare = section.getInt("maxFare"),
            smartCardDiscountPercent = section.optInt("smartCardDiscountPercent", 0),
            label = section.optString("label", "").take(MAX_NOTE),
        )
        table.validate()?.let { throw SectionException(it) }
        return table
    }

    // ---- parking -------------------------------------------------------------------------------

    private fun parseParking(section: JSONObject): List<ParkingInfo> {
        val stations = section.optJSONArray("stations") ?: throw SectionException("stations are missing")
        return (0 until stations.length()).map { index ->
            val s = stations.getJSONObject(index)
            val code = s.optString("code").trim()
            if (code.isEmpty()) throw SectionException("station $index has no code")
            ParkingInfo(
                stationCode = code,
                twoWheeler = if (s.isNull("twoWheeler")) null else s.getBoolean("twoWheeler"),
                fourWheeler = if (s.isNull("fourWheeler")) null else s.getBoolean("fourWheeler"),
                note = s.optString("note", "").take(MAX_NOTE),
            )
        }
    }
}
