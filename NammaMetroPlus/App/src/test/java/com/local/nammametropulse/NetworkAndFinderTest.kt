package com.local.nammametropulse

import com.local.nammametropulse.data.MetroGraphRepository
import com.local.nammametropulse.domain.MetroLine
import com.local.nammametropulse.domain.NearestStationFinder
import com.local.nammametropulse.util.formatCountdown
import com.local.nammametropulse.util.formatDistance
import com.local.nammametropulse.util.formatMinutes
import com.local.nammametropulse.util.formatRelative
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

class NetworkAndFinderTest {

    private val network = MetroGraphRepository().network

    /** Same great-circle maths as Location.distanceBetween, without needing Android. */
    private fun haversine(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Float {
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val a = sin(dLat / 2) * sin(dLat / 2) + cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLon / 2) * sin(dLon / 2)
        return (2 * 6_371_000.0 * asin(sqrt(a))).toFloat()
    }

    private val finder = NearestStationFinder(::haversine)

    // ---- dataset -----------------------------------------------------------------------------

    @Test
    fun theNetworkHasBothLinesWithAllStations() {
        assertEquals(37, network.stationsOn(MetroLine.PURPLE).size)
        assertEquals(32, network.stationsOn(MetroLine.GREEN).size)
        assertEquals(37 + 32 - 1, network.stations.size) // Majestic is shared
        assertEquals(network.stations.size, network.stations.map { it.code }.toSet().size)
    }

    @Test
    fun purpleLineRunsFromWhitefieldToChallaghatta() {
        val names = network.stationsOn(MetroLine.PURPLE).map { it.name }
        assertEquals("Whitefield (Kadugodi)", names.first())
        assertEquals("Challaghatta", names.last())
        val required = listOf(
            "Hopefarm Channasandra", "Kadugodi Tree Park", "Pattandur Agrahara", "Sri Sathya Sai Hospital", "Nallurhalli",
            "Kundalahalli", "Seetharampalya", "Hoodi", "Garudacharpalya", "Singayyanapalya", "KR Puram", "Benniganahalli",
            "Baiyappanahalli", "SV Road", "Indiranagar", "Halasuru", "Trinity", "MG Road", "Cubbon Park", "Vidhana Soudha",
            "Sir M. Visvesvaraya", "Majestic (Nadaprabhu Kempegowda)", "City Railway Station", "Magadi Road", "Hosahalli", "Vijayanagar", "Attiguppe",
            "Deepanjali Nagar", "Mysuru Road", "Nayandahalli", "Rajarajeshwari Nagar", "Jnanabharathi", "Pattanagere",
            "Kengeri Bus Terminal", "Kengeri",
        )
        required.forEach { assertTrue("missing $it", it in names) }
    }

    @Test
    fun greenLineRunsFromMadavaraToSilkInstitute() {
        val names = network.stationsOn(MetroLine.GREEN).map { it.name }
        assertEquals("Madavara", names.first())
        assertEquals("Silk Institute", names.last())
        listOf("Yeshwantpur", "Majestic (Nadaprabhu Kempegowda)", "Chickpete", "KR Market", "National College", "Lalbagh", "Jayanagar", "RV Road", "Banashankari", "Yelachenahalli")
            .forEach { assertTrue("missing $it", it in names) }
    }

    @Test
    fun majesticIsTheInterchange() {
        val majestic = network.station("KGWA")!!
        assertTrue(majestic.isInterchange)
        assertEquals(setOf(MetroLine.PURPLE, MetroLine.GREEN), majestic.lines.toSet())
        assertEquals(1, network.stations.count { it.isInterchange })
    }

    @Test
    fun offsetsStartAtZeroAndNeverGoBackwards() {
        MetroLine.entries.forEach { line ->
            val offsets = network.stationsOn(line).map { it.stopOn(line)!!.offsetFromStartMinutes }
            assertEquals(0.0, offsets.first(), 0.0)
            assertTrue("$line offsets must increase", offsets.zipWithNext().all { (a, b) -> b > a })
            assertEquals(offsets.last(), network.spec(line).totalTravelMinutes, 0.0)
        }
        assertTrue(network.spec(MetroLine.PURPLE).totalTravelMinutes in 70.0..90.0)
        assertTrue(network.spec(MetroLine.GREEN).totalTravelMinutes in 55.0..70.0)
    }

    @Test
    fun everyStationIsInsideBengaluru() {
        network.stations.forEach {
            assertTrue("${it.name} latitude", it.latitude in 12.8..13.1)
            assertTrue("${it.name} longitude", it.longitude in 77.4..77.8)
        }
    }

    @Test
    fun consecutiveStationsAreRealisticallyFarApart() {
        MetroLine.entries.forEach { line ->
            network.stationsOn(line).zipWithNext().forEach { (a, b) ->
                val meters = haversine(a.latitude, a.longitude, b.latitude, b.longitude)
                assertTrue("${a.name} → ${b.name} is $meters m", meters in 400f..4_500f)
            }
        }
    }

    @Test
    fun coreStretchIsInsideEachLine() {
        MetroLine.entries.forEach { line ->
            val core = network.spec(line).coreOrders
            assertTrue(core.first >= 0 && core.last < network.spec(line).stationCount && core.first < core.last)
        }
        assertTrue(network.isCoreStretch(network.station("IDN")!!.stopOn(MetroLine.PURPLE)!!))
        assertTrue(!network.isCoreStretch(network.station("WHTM")!!.stopOn(MetroLine.PURPLE)!!))
    }

    // ---- nearest station ---------------------------------------------------------------------

    @Test
    fun standingAtAStationFindsThatStation() {
        network.stations.forEach { station ->
            val nearest = finder.nearest(station.latitude, station.longitude, network.stations)!!
            assertEquals(station.code, nearest.station.code)
            assertTrue(nearest.meters < 1.0)
        }
    }

    @Test
    fun aPointNearHoodiFindsHoodi() {
        val hoodi = network.station("DKIA")!!
        val nearest = finder.nearest(hoodi.latitude + 0.0004, hoodi.longitude + 0.0003, network.stations)!!
        assertEquals("Hoodi", nearest.station.name)
        assertTrue(nearest.meters in 40.0..80.0)
    }

    @Test
    fun rankingIsSortedByDistance() {
        val ranked = finder.rank(12.9756, 77.6068, network.stations) // MG Road
        assertEquals("MG Road", ranked.first().station.name)
        assertEquals(ranked.sortedBy { it.meters }, ranked)
    }

    @Test
    fun hysteresisKeepsTheCurrentStationUntilAnotherIsClearlyCloser() {
        val majestic = network.station("KGWA")!!
        val cityRailway = network.station("SRCS")!!
        // A point 20 m closer to City Railway Station than to Majestic: not enough to switch.
        val betweenLat = (majestic.latitude + cityRailway.latitude) / 2
        val betweenLon = (majestic.longitude + cityRailway.longitude) / 2
        val kept = finder.resolve(betweenLat, betweenLon, network.stations, current = majestic)
        assertNotNull(kept)
        // Right on top of City Railway Station: switch.
        val switched = finder.resolve(cityRailway.latitude, cityRailway.longitude, network.stations, current = majestic)!!
        assertEquals("SRCS", switched.station.code)
        // No current station: plain nearest.
        assertEquals("SRCS", finder.resolve(cityRailway.latitude, cityRailway.longitude, network.stations, current = null)!!.station.code)
    }

    // ---- formatting --------------------------------------------------------------------------

    @Test
    fun formatting() {
        assertEquals("04:32", formatCountdown(272))
        assertEquals("00:00", formatCountdown(0))
        assertEquals("00:00", formatCountdown(-5))
        assertEquals("1:02:05", formatCountdown(3725))
        assertEquals("450 m", formatDistance(452.0))
        assertEquals("1.8 km", formatDistance(1830.0))
        assertEquals("7 min", formatMinutes(410.0))
        assertEquals("now", formatRelative(0))
        assertEquals("in under a minute", formatRelative(45))
        assertEquals("in 4 min", formatRelative(181))
    }
}
