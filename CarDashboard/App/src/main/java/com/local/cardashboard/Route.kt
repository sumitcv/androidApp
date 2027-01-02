package com.local.cardashboard

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.tan
import org.json.JSONObject

/** What to do at a turn. [angle] is the direction of the arrow: 0 is straight on, -90 is left. */
enum class Turn(val english: String, val hindi: String, val angle: Float) {
    Left("Turn left", "बाएँ मुड़ें", -90f), Right("Turn right", "दाएँ मुड़ें", 90f),
    SlightLeft("Slight left", "हल्का बाएँ मुड़ें", -45f), SlightRight("Slight right", "हल्का दाएँ मुड़ें", 45f),
    SharpLeft("Sharp left", "तीखा बाएँ मुड़ें", -135f), SharpRight("Sharp right", "तीखा दाएँ मुड़ें", 135f),
    KeepLeft("Keep left", "बाएँ रहें", -30f), KeepRight("Keep right", "दाएँ रहें", 30f),
    UTurn("Make a U-turn", "यू-टर्न लें", 180f), Merge("Join the road", "सड़क में मिलें", 0f),
    Circle("At the circle", "गोल चक्कर लें", 0f), Straight("Go straight", "सीधे चलें", 0f), Arrive("You arrive", "आपकी मंज़िल है", 0f);

    companion object {
        /** The route service numbers its turns; null means nothing to do there. */
        fun from(type: Int) = when (type) {
            4, 5, 6 -> Arrive; 9 -> SlightRight; 10 -> Right; 11 -> SharpRight; 12, 13 -> UTurn; 14 -> SharpLeft; 15 -> Left; 16 -> SlightLeft
            18, 20, 23 -> KeepRight; 19, 21, 24 -> KeepLeft; 25, 37, 38 -> Merge; 26 -> Circle; else -> null
        }
    }
}

/** A turn on the way, [at] metres from the start. */
class Step(val turn: Turn, val road: String, val at: Double)

/** The way to drive, as a line of points with the turns on it. */
class Route(val latitudes: DoubleArray, val longitudes: DoubleArray, val steps: List<Step>, private val timeMarks: DoubleArray, private val times: DoubleArray) {
    val size = latitudes.size
    /** Metres from the start to each point. */
    val along = DoubleArray(size).also { for (i in 1 until size) it[i] = it[i - 1] + getMeters(latitudes[i - 1], longitudes[i - 1], latitudes[i], longitudes[i]) }
    /** The same points as map positions from 0 to 1. */
    val mapX = DoubleArray(size) { getMapX(longitudes[it]) }
    val mapY = DoubleArray(size) { getMapY(latitudes[it]) }
    val meters = along.last()

    fun getSecondsLeft(from: Double): Double {
        var left = 0.0
        for (i in times.indices) {
            val start = timeMarks[i]; val end = timeMarks[i + 1]
            if (end <= from) continue
            left += if (from <= start || end - start < 1) times[i] else times[i] * (end - from) / (end - start)
        }
        return left
    }

    companion object {
        fun parse(text: String): Route {
            val leg = JSONObject(text).getJSONObject("trip").getJSONArray("legs").getJSONObject(0)
            val (latitudes, longitudes) = readShape(leg.getString("shape"))
            require(latitudes.size > 1) { "Empty route" }
            val moves = leg.getJSONArray("maneuvers"); val count = moves.length()
            val bare = Route(latitudes, longitudes, emptyList(), DoubleArray(1), DoubleArray(0))
            fun mark(index: Int) = bare.along[moves.getJSONObject(index).getInt("begin_shape_index").coerceIn(0, latitudes.size - 1)]
            fun road(index: Int) = moves.optJSONObject(index)?.optJSONArray("street_names")?.optString(0).orEmpty()
            val steps = (0 until count).mapNotNull { index ->
                val turn = Turn.from(moves.getJSONObject(index).getInt("type")) ?: return@mapNotNull null
                // After a circle the useful name is that of the road it leaves on.
                val name = if (turn == Turn.Circle) road(index + 1).ifEmpty { road(index) } else if (turn == Turn.Arrive) "" else road(index)
                Step(turn, name, mark(index))
            }
            val end = steps.lastOrNull()?.takeIf { it.turn == Turn.Arrive }
            val marks = DoubleArray(count + 1) { if (it == count) bare.meters else mark(it) }
            return Route(latitudes, longitudes, if (end == null) steps + Step(Turn.Arrive, "", bare.meters) else steps, marks, DoubleArray(count) { moves.getJSONObject(it).getDouble("time") })
        }
        /** Points come packed as differences in a short text, six digits after the point. */
        private fun readShape(text: String): Pair<DoubleArray, DoubleArray> {
            var latitudes = DoubleArray(1024); var longitudes = DoubleArray(1024); var count = 0; var at = 0; var latitude = 0; var longitude = 0
            fun next(): Int { var value = 0; var shift = 0; while (true) { val part = text[at++].code - 63; value = value or ((part and 31) shl shift); shift += 5; if (part < 32) break }; return if (value and 1 != 0) (value shr 1).inv() else value shr 1 }
            while (at < text.length) {
                latitude += next(); longitude += next()
                if (count == latitudes.size) { latitudes = latitudes.copyOf(count * 2); longitudes = longitudes.copyOf(count * 2) }
                latitudes[count] = latitude / 1e6; longitudes[count++] = longitude / 1e6
            }
            return latitudes.copyOf(count) to longitudes.copyOf(count)
        }
    }
}
fun getMapX(longitude: Double) = (longitude + 180) / 360
fun getMapY(latitude: Double) = (1 - ln(tan(latitude * PI / 180) + 1 / cos(latitude * PI / 180)) / PI) / 2

/** Follows the vehicle along a route. */
class RouteTracker(val route: Route) {
    enum class State { Following, Lost, Arrived }
    var done = 0.0; private set
    /** The point the vehicle has passed last. */
    var index = 0; private set
    private var strays = 0
    private var nearest = 0.0; private var nearestIndex = 0; private var nearestDone = 0.0

    fun move(latitude: Double, longitude: Double, speed: Double, heading: Float?, accuracy: Float): State {
        val allowed = max(40.0, accuracy * 1.5)
        // Look just ahead first, so that a road used twice does not confuse the order.
        search(latitude, longitude, max(0, index - 3), done + max(300.0, speed * 5))
        if (nearest > allowed) search(latitude, longitude, 0, Double.MAX_VALUE)
        if (nearest > allowed) { strays++; return if (strays >= 4) State.Lost else State.Following }
        val isBackwards = heading != null && speed > 12 && abs(turnBetween(getBearing(nearestIndex), heading)) > 120
        if (isBackwards) { strays++; if (strays >= 6) return State.Lost } else strays = 0
        index = nearestIndex; done = nearestDone
        val last = route.size - 1
        val left = route.meters - done
        val isNear = getMeters(latitude, longitude, route.latitudes[last], route.longitudes[last]) < 40
        return if (left < 30 || left < 150 && isNear) State.Arrived else State.Following
    }
    private var nextIndex = 0
    /** The turn ahead. It changes only after the turn is passed, and a shaking GPS does not bring the old one back. */
    val next: Step get() {
        while (nextIndex < route.steps.size - 1 && done > route.steps[nextIndex].at + 5) nextIndex++
        while (nextIndex > 0 && done < route.steps[nextIndex - 1].at - 120) nextIndex--
        return route.steps[nextIndex]
    }
    fun getAfter(step: Step) = route.steps.getOrNull(route.steps.indexOf(step) + 1)

    /** The vehicle's place on the line itself, and the direction of the road there; steadier than GPS, and right even while standing. */
    val latitude get() = between(route.latitudes, done); val longitude get() = between(route.longitudes, done)
    val direction: Float get() {
        val ahead = minOf(done + 18, route.meters); val back = minOf(done, ahead - 1).coerceAtLeast(0.0)
        val north = between(route.latitudes, ahead) - between(route.latitudes, back); val east = (between(route.longitudes, ahead) - between(route.longitudes, back)) * cos(Math.toRadians(route.latitudes[index]))
        return Math.toDegrees(atan2(east, north)).toFloat()
    }
    private fun between(values: DoubleArray, at: Double): Double {
        var i = index; while (i < route.size - 2 && route.along[i + 1] < at) i++; while (i > 0 && route.along[i] > at) i--
        val length = route.along[i + 1] - route.along[i]
        return if (length == 0.0) values[i] else values[i] + (values[i + 1] - values[i]) * ((at - route.along[i]) / length).coerceIn(0.0, 1.0)
    }
    private fun search(latitude: Double, longitude: Double, from: Int, until: Double) {
        nearest = Double.MAX_VALUE
        val east = 111_195 * cos(Math.toRadians(latitude)); var i = from
        while (i < route.size - 1 && route.along[i] <= until) {
            val startX = (route.longitudes[i] - longitude) * east; val startY = (route.latitudes[i] - latitude) * 111_195
            val lengthX = (route.longitudes[i + 1] - route.longitudes[i]) * east; val lengthY = (route.latitudes[i + 1] - route.latitudes[i]) * 111_195
            val square = lengthX * lengthX + lengthY * lengthY
            val part = if (square == 0.0) 0.0 else (-(startX * lengthX + startY * lengthY) / square).coerceIn(0.0, 1.0)
            val away = hypot(startX + lengthX * part, startY + lengthY * part)
            if (away < nearest) { nearest = away; nearestIndex = i; nearestDone = route.along[i] + (route.along[i + 1] - route.along[i]) * part }
            i++
        }
    }
    private fun getBearing(at: Int): Float {
        val north = route.latitudes[at + 1] - route.latitudes[at]; val east = (route.longitudes[at + 1] - route.longitudes[at]) * cos(Math.toRadians(route.latitudes[at]))
        return Math.toDegrees(atan2(east, north)).toFloat()
    }
    private fun turnBetween(a: Float, b: Float) = ((b - a) % 360 + 540) % 360 - 180
}

/** Decides what to say and when: once early, once at the turn. Faster driving gets an earlier word. */
class TurnCaller {
    private var step: Step? = null; private var saidEarly = false; private var saidNow = false
    /** With [isStraight] there is nothing to do for the next [meters]. */
    class Call(val step: Step, /** null means now. */ val meters: Int?, val then: Turn?, val isStraight: Boolean = false)

    /** The coming turn was just spoken; the word at the turn itself still follows. */
    fun skip(tracker: RouteTracker) { step = tracker.next; saidEarly = step!!.at - tracker.done < 400; saidNow = step!!.at - tracker.done < 30 }
    fun check(tracker: RouteTracker, speed: Double): Call? {
        val next = tracker.next; val away = next.at - tracker.done; val pace = speed / 3.6
        if (next !== step) {
            step = next; saidEarly = false; saidNow = false
            if (away > 1200 && pace * 25 < away) return Call(next, roundMeters(away), null, isStraight = true)
        }
        val after = tracker.getAfter(next)?.takeIf { it.at - next.at < 90 && it.turn != Turn.Arrive }?.turn
        if (!saidNow && away <= (pace * 6).coerceIn(35.0, 140.0)) { saidNow = true; saidEarly = true; return if (next.turn == Turn.Arrive) null else Call(next, null, after) }
        if (!saidEarly && away <= (pace * 25).coerceIn(250.0, 900.0)) { saidEarly = true; return if (away < 90) null else Call(next, roundMeters(away), after) }
        return null
    }
}
fun roundMeters(meters: Double) = when { meters < 300 -> Math.round(meters / 10).toInt() * 10; meters < 1000 -> Math.round(meters / 50).toInt() * 50; else -> Math.round(meters / 100).toInt() * 100 }
fun formatDistance(meters: Double): String { val round = roundMeters(meters); return if (round < 1000) "$round m" else "${formatNumber(round / 1000.0)} km" }
fun formatDuration(seconds: Double): String { val minutes = max(1, Math.round(seconds / 60).toInt()); return if (minutes < 60) "$minutes min" else "${minutes / 60} h ${minutes % 60} min" }

private fun speakHindi(meters: Int) = if (meters < 1000) "$meters मीटर" else "${formatNumber(meters / 1000.0)} किलोमीटर"
fun sayInHindi(call: TurnCaller.Call): String {
    if (call.isStraight) return "${speakHindi(call.meters!!)} सीधे चलें"
    val road = if (call.step.road.isEmpty()) "" else if (call.step.turn == Turn.Circle) "${call.step.road} की तरफ़ " else "${call.step.road} पर "
    val start = call.meters?.let { "${speakHindi(it)} बाद, " } ?: "अब "
    val act = if (call.step.turn == Turn.Circle && road.isNotEmpty()) "गोल चक्कर से $road" + "जाएँ" else road + call.step.turn.hindi
    return start + act + (call.then?.let { ", फिर तुरंत ${it.hindi}" } ?: "")
}
fun sayInEnglish(call: TurnCaller.Call): String {
    if (call.isStraight) return "Go straight for ${formatNumber(call.meters!! / 1000.0)} kilometres"
    val start = call.meters?.let { if (it < 1000) "In $it metres, " else "In ${formatNumber(it / 1000.0)} kilometres, " } ?: "Now "
    return start + call.step.turn.english.lowercase() + (if (call.step.road.isEmpty()) "" else if (call.step.turn == Turn.Circle) ", towards ${call.step.road}" else " onto ${call.step.road}") + (call.then?.let { ", then ${it.english.lowercase()}" } ?: "")
}
