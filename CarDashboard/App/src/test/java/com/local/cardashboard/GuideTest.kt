package com.local.cardashboard

import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** A real way through Delhi, driven second by second. */
@RunWith(RobolectricTestRunner::class)
class GuideTest {
    private val route = Route.parse(javaClass.getResource("/RouteDelhi.json")!!.readText())
    private fun at(meters: Double): Pair<Double, Double> {
        val i = (1 until route.size).first { route.along[it] >= meters || it == route.size - 1 }; val length = route.along[i] - route.along[i - 1]
        val part = if (length == 0.0) 0.0 else ((meters - route.along[i - 1]) / length).coerceIn(0.0, 1.0)
        return route.latitudes[i - 1] + (route.latitudes[i] - route.latitudes[i - 1]) * part to route.longitudes[i - 1] + (route.longitudes[i] - route.longitudes[i - 1]) * part
    }
    @Test fun routeIsReadRight() {
        assertEquals(7288.0, route.meters, 40.0); assertEquals(1597.0, route.getSecondsLeft(0.0), 1.0); assertEquals(0.0, route.getSecondsLeft(route.meters), .1)
        assertTrue(route.getSecondsLeft(3000.0) in 500.0..1300.0); assertEquals(Turn.Arrive, route.steps.last().turn); assertTrue(route.steps.zipWithNext().all { (a, b) -> a.at <= b.at })
        assertTrue(route.steps.any { it.turn == Turn.Circle && it.road == "Kasturba Gandhi Marg" })
    }
    @Test fun aWholeDriveIsFollowedAndEveryTurnIsSpoken() {
        val tracker = RouteTracker(route); val caller = TurnCaller(); var meters = 0.0; var before = 0.0; val said = ArrayList<String>(); val called = HashSet<Step>(); var state = RouteTracker.State.Following; var second = 0
        while (state != RouteTracker.State.Arrived) {
            val (latitude, longitude) = at(meters); val shake = (if (second % 2 == 0) 1 else -1) * .00007 // about 8 m, as real GPS
            state = tracker.move(latitude + shake, longitude - shake, 43.0, null, 8f); assertNotEquals("lost at $meters", RouteTracker.State.Lost, state)
            assertEquals("at $meters", meters, tracker.done, 45.0); assertTrue(tracker.done > before - 25); before = tracker.done
            caller.check(tracker, 43.0)?.let { said += sayInHindi(it); if (it.meters == null) called += it.step }
            meters += 12; second++; assertTrue(second < 1000)
        }
        assertTrue(meters > route.meters - 80)
        val turns = route.steps.dropLast(1).filterIndexed { index, step -> route.steps[index + 1].at - step.at > 40 }
        assertTrue("not spoken: ${turns.filter { it !in called }.map { "${it.turn} ${it.at}" }}", called.containsAll(turns))
        println("SAID " + said.joinToString(" | ")); assertTrue(said.size <= route.steps.size * 2)
    }
    @Test fun leavingTheWayIsNoticedAndComingBackToo() {
        val tracker = RouteTracker(route); val (latitude, longitude) = at(2000.0)
        assertEquals(RouteTracker.State.Following, tracker.move(latitude, longitude, 30.0, null, 5f)); assertEquals(2000.0, tracker.done, 5.0)
        val states = (1..4).map { tracker.move(latitude + .003, longitude + .003, 30.0, null, 5f) }; assertEquals(listOf(RouteTracker.State.Following, RouteTracker.State.Following, RouteTracker.State.Following, RouteTracker.State.Lost), states)
        assertEquals(RouteTracker.State.Following, tracker.move(latitude, longitude, 30.0, null, 5f))
    }
    @Test fun wordsAndNumbers() {
        val step = Step(Turn.Left, "MG Road", 0.0)
        assertEquals("300 मीटर बाद, MG Road पर बाएँ मुड़ें", sayInHindi(TurnCaller.Call(step, 300, null))); assertEquals("अब MG Road पर बाएँ मुड़ें, फिर तुरंत दाएँ मुड़ें", sayInHindi(TurnCaller.Call(step, null, Turn.Right)))
        assertEquals("अब गोल चक्कर से MG Road की तरफ़ जाएँ", sayInHindi(TurnCaller.Call(Step(Turn.Circle, "MG Road", 0.0), null, null))); assertEquals("In 300 metres, turn left onto MG Road", sayInEnglish(TurnCaller.Call(step, 300, null)))
        assertEquals("1.2 km", formatDistance(1234.0)); assertEquals("350 m", formatDistance(340.0)); assertEquals("1 h 5 min", formatDuration(3900.0)); assertEquals("1 min", formatDuration(3.0))
        assertEquals(Order.Stop, readOrder("रास्ता बंद करो")); assertEquals(Order.Home, readOrder("घर का रास्ता दिखाओ"))
    }
    @Test fun theMapTurnsWithTheRoad() {
        val tracker = RouteTracker(route); var before: Float? = null; var meters = 3000.0; var jumps = 0
        while (meters < 7000) {
            val (latitude, longitude) = at(meters); tracker.move(latitude + .0001, longitude, 40.0, null, 8f) // 11 m beside the road
            assertTrue(getMeters(tracker.latitude, tracker.longitude, latitude, longitude) < 16)
            val (aheadLatitude, aheadLongitude) = at(tracker.done + 18); val moved = getMeters(tracker.latitude, tracker.longitude, aheadLatitude, aheadLongitude)
            if (moved > 10) { val expected = Math.toDegrees(Math.atan2((aheadLongitude - tracker.longitude) * Math.cos(Math.toRadians(latitude)), aheadLatitude - tracker.latitude)); assertEquals("at $meters", 0.0, ((expected - tracker.direction) % 360 + 540) % 360 - 180, 3.0) }
            before?.let { if (Math.abs(((tracker.direction - it) % 360 + 540) % 360 - 180) > 100) jumps++ }; before = tracker.direction; meters += 11
        }
        assertTrue("jumps $jumps", jumps < 4)
    }
    @Test fun aLongStraightRoadIsSpoken() = assertEquals("2.7 किलोमीटर सीधे चलें", sayInHindi(TurnCaller.Call(Step(Turn.Left, "", 0.0), 2700, null, isStraight = true)))
}
