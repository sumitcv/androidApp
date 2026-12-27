package com.nearpulse.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NearPulseLogicTest {

    private fun place(id: String, types: List<String>, lat: Double = 12.9716, lng: Double = 77.5946, name: String = id) = Place(
        id = id, name = name, address = "", lat = lat, lng = lng, types = types, primaryType = types.firstOrNull(),
        rating = 4.2, userRatingCount = 10, phone = null, openNow = null, summary = null, priceLevel = null,
    )

    @Test
    fun categoriesFollowTypeOrder() {
        val cats = PlaceCategory.matchAll(listOf("pharmacy", "atm", "store"))
        assertEquals(listOf(PlaceCategory.MEDICINE, PlaceCategory.ATM_BANK), cats)
        assertEquals(listOf(PlaceCategory.FOOD), PlaceCategory.matchAll(listOf("south_indian_restaurant", "food")))
    }

    @Test
    fun distanceFormatting() {
        assertEquals("240 m", Format.distance(237.0))
        assertEquals("1.4 km", Format.distance(1_420.0))
        assertEquals("23 km", Format.distance(23_400.0))
        assertEquals("⭐ 4.6", Format.rating(4.6))
    }

    @Test
    fun haversineIsAccurate() {
        // About 1 km north.
        val d = GeoMath.distanceMeters(12.9716, 77.5946, 12.9806, 77.5946)
        assertTrue(d in 995.0..1006.0)
    }

    @Test
    fun cacheExpiresAfterTtl() {
        var now = 0L
        val cache = ResponseCache(ttlMillis = 600_000, maxEntries = 2, clock = { now })
        val key = CacheKey.of(12.97161, 77.59461, 1000, "nearby:")
        cache.put(key, listOf(place("a", listOf("atm"))))
        // ~10 m of GPS jitter still hits the same key.
        assertEquals(1, cache.get(CacheKey.of(12.97165, 77.59458, 1000, "nearby:"))?.size)
        now = 600_001
        assertNull(cache.get(key))
    }

    @Test
    fun hotelStarsFromName() {
        val hotel = place("h", listOf("lodging"), name = "The Grand 5 Star Hotel")
        assertEquals(5, hotel.hotelStars)
        assertNull(place("p", listOf("pharmacy"), name = "5 star pharmacy").hotelStars)
    }

    @Test
    fun nearbyUiBuildsChipsAndSortsByDistance() {
        val fix = LocationFix(12.9716, 77.5946, 5f, 0)
        val far = place("far", listOf("pharmacy"), lat = 12.9766)
        val near = place("near", listOf("atm"), lat = 12.9726)
        val outside = place("out", listOf("atm"), lat = 13.1)
        val raw = NearbyRaw(places = listOf(far, near, outside).associateBy { it.id })
        val ui = NearPulseViewModel.buildNearbyUi(raw, fix, 1000)
        assertEquals(listOf("near", "far"), ui.places.map { it.place.id })
        assertEquals(2, ui.chips.first().count)
        assertTrue(ui.chips.any { it.category == PlaceCategory.MEDICINE && it.count == 1 })

        val filtered = NearPulseViewModel.buildNearbyUi(raw.copy(selectedCategory = PlaceCategory.ATM_BANK), fix, 1000)
        assertEquals(listOf("near"), filtered.places.map { it.place.id })
    }

    @Test
    fun parsesPlacesResponse() {
        val json = """
            {"places":[{"id":"abc","displayName":{"text":"Apollo"},"formattedAddress":"MG Road",
            "location":{"latitude":12.1,"longitude":77.2},"types":["pharmacy"],"rating":4.5,"userRatingCount":20,
            "nationalPhoneNumber":"080 123","regularOpeningHours":{"openNow":true},
            "editorialSummary":{"text":"24x7 chemist"}}]}
        """.trimIndent()
        val places = PlacesApiClient.parsePlaces(json)
        assertEquals(1, places.size)
        with(places.first()) {
            assertEquals("Apollo", name)
            assertEquals(true, openNow)
            assertEquals("24x7 chemist", specialty())
            assertEquals(PlaceCategory.MEDICINE, primaryCategory)
        }
    }
}
