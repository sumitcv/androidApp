package com.routefinderx.app

import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

class RouteServiceTest {
    private fun makePath(offset: Double) = List(10) { GeoPoint(12.9 + offset, 77.5 + it * 0.01) }
    private fun makeRoute(seconds: Double, path: List<GeoPoint>) = RawRoute(seconds, 10_000.0, listOf(RouteStep("A", 10_000.0)), path)

    @Test
    fun rejectsSameSlowAndBacktrackingRoutes() {
        val known = listOf(makeRoute(600.0, makePath(0.0)))
        assertFalse(isUseful(makeRoute(650.0, makePath(0.0)), known))
        assertFalse(isUseful(makeRoute(1200.0, makePath(0.01)), known))
        assertFalse(isUseful(makeRoute(700.0, makePath(0.01) + makePath(0.01).reversed()), known))
        assertTrue(isUseful(makeRoute(700.0, makePath(0.01)), known))
    }

    @Test
    fun mergesOneRoadWithoutLosingDistance() {
        val merged = mergeSteps(listOf(RouteStep("A", 500.0), RouteStep("Unnamed road", 50.0), RouteStep("A", 200.0), RouteStep("B", 100.0)))
        assertEquals(listOf(RouteStep("A", 750.0), RouteStep("B", 100.0)), merged)
    }

    @Test
    fun readsTomTomTrafficAndSurvivesCache() {
        val response = JSONObject(
            """{"routes":[{"summary":{"lengthInMeters":3000,"travelTimeInSeconds":900,"trafficDelayInSeconds":240},
            "legs":[{"points":[{"latitude":12.9,"longitude":77.5},{"latitude":12.91,"longitude":77.51}]}],
            "guidance":{"instructions":[{"routeOffsetInMeters":0,"street":"MG Road"},{"routeOffsetInMeters":2000,"roadNumbers":["NH44"]},{"routeOffsetInMeters":3000}]}}]}""",
        )
        val route = finishRoutes(TomTomService().parseRoutes(response)).single()
        assertEquals(240.0, route.trafficDelaySeconds!!, 0.0)
        assertEquals(listOf(RouteStep("MG Road", 2000.0), RouteStep("NH44", 1000.0)), route.steps)
        assertEquals(route, JSONObject(route.toJSON().toString()).toRouteOption())
    }

    /** Uses the real servers. Runs only when LIVE_TEST=1 is set. */
    @Test
    fun findsRealPlacesAndRoutes() = runBlocking {
        assumeTrue(System.getenv("LIVE_TEST") == "1")
        val near = GeoPoint(13.0, 77.6)
        for (query in listOf("bri", "brigade", "brigade t", "brigade tech")) {
            println("PLACES $query: " + PlaceService().findPlaces(query, near).map { it.name })
        }
        val source = PlaceService().findPlaces("brigade tech gardens", near).first()
        val destination = PlaceService().findPlaces("cubbon park", near).first()
        println("FROM $source TO $destination")
        var routes = emptyList<RouteOption>()
        OSRMService().findRoutes(source.point, destination.point) { routes = it }
        routes.forEach { println("ROUTE ${it.seconds / 60} min ${it.meters} via ${it.via}, ${it.steps.size} steps\n  " + getMapsURL(source.point, destination.point, it)) }
        assertTrue(routes.isNotEmpty())
    }
}
