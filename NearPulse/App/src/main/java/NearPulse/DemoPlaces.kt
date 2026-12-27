package com.nearpulse.app

import kotlin.math.cos
import kotlin.math.sin

/**
 * Debug-only sample data, offered when no PLACES_API_KEY is set so the UI can be tried end to end.
 * Every place is generated around the current GPS point and is clearly marked "DEMO" in its summary.
 */
object DemoPlaces {

    private data class Seed(
        val name: String,
        val types: List<String>,
        val rating: Double,
        val count: Int,
        val phone: String?,
        val open: Boolean?,
        val summary: String?,
        val price: String? = null,
    )

    private val nearbySeeds = listOf(
        Seed("Apollo Pharmacy", listOf("pharmacy", "health", "store"), 4.3, 812, "080 4000 1234", true, null),
        Seed("MedPlus Chemist", listOf("drugstore", "pharmacy"), 4.1, 233, "080 4111 2233", true, null),
        Seed("SBI ATM", listOf("atm", "finance"), 3.9, 54, null, true, null),
        Seed("HDFC Bank", listOf("bank", "atm", "finance"), 4.2, 640, "1800 202 6161", false, null),
        Seed("Indian Oil Petrol Pump", listOf("gas_station"), 4.0, 1290, "080 2555 0101", true, null),
        Seed("FabIndia", listOf("clothing_store", "store"), 4.4, 980, "080 2222 4567", true, "Handloom kurtas, sarees and home linen."),
        Seed("City Care Hospital", listOf("hospital", "health"), 4.5, 2210, "080 6666 7777", true, "24x7 emergency and multi-speciality OPD."),
        Seed("Quick Fix Car Garage", listOf("car_repair"), 4.6, 145, "98450 11223", false, null),
        Seed("Udupi Grand Restaurant", listOf("restaurant", "food"), 4.4, 5120, "080 2345 6789", true, "Classic South Indian thalis and filter coffee."),
        Seed("Third Wave Cafe", listOf("cafe", "food"), 4.2, 1430, null, true, null),
        Seed("Iyengar Bakery", listOf("bakery", "food"), 4.5, 760, null, true, "Fresh honey cakes and khara buns."),
        Seed("Big Bazaar Supermarket", listOf("supermarket", "grocery_store"), 4.0, 3300, "080 3030 4040", true, null),
        Seed("Phoenix Mall", listOf("shopping_mall"), 4.6, 41_200, "080 6726 6726", true, "Large mall with brands, food court and cinema."),
        Seed("Old Fort Gate", listOf("historical_landmark", "tourist_attraction"), 4.4, 3100, null, null, "18th-century stone gateway with carved arches."),
        Seed("Hotel Grand Residency (3-Star)", listOf("lodging", "hotel"), 4.1, 2040, "080 4545 4545", true, "3-star business hotel with rooftop restaurant.", "PRICE_LEVEL_MODERATE"),
        Seed("The Royal Palace 5 Star Hotel", listOf("lodging", "hotel"), 4.7, 8800, "080 7171 7171", true, "5-star luxury hotel with spa and fine dining.", "PRICE_LEVEL_VERY_EXPENSIVE"),
        Seed("Sri Ganesha Temple", listOf("hindu_temple", "place_of_worship"), 4.7, 2900, null, true, null),
        Seed("Lalbagh Corner Park", listOf("park"), 4.5, 1800, null, true, null),
    )

    private val citySeeds = mapOf(
        CityTopic.HIGHLIGHTS to listOf(
            Seed("Grand Palace", listOf("tourist_attraction", "historical_landmark"), 4.6, 92_000, null, true, "Royal palace with Tudor-style towers and gardens."),
            Seed("Botanical Garden", listOf("park", "tourist_attraction"), 4.5, 78_000, null, true, "240-acre garden with a glass house and lake."),
        ),
        CityTopic.MARKETS to listOf(
            Seed("Commercial Street", listOf("market", "clothing_store", "tourist_attraction"), 4.3, 61_000, null, true, "Busy street for clothes, footwear and jewellery."),
            Seed("KR Market", listOf("market", "grocery_store"), 4.1, 33_000, null, true, "Wholesale flower and vegetable market since 1928."),
        ),
        CityTopic.HISTORIC to listOf(
            Seed("Tipu Sultan's Summer Palace", listOf("historical_landmark", "museum"), 4.3, 40_000, null, true, "Teak-wood palace from 1791."),
            Seed("Old Fort Ruins", listOf("historical_landmark", "tourist_attraction"), 4.2, 9_000, null, null, "Remains of a 16th-century mud fort."),
        ),
        CityTopic.FOOD_STREETS to listOf(
            Seed("VV Puram Food Street", listOf("restaurant", "tourist_attraction"), 4.4, 25_000, null, true, "Evening street lined with dosa, holige and chaat stalls."),
            Seed("Church Street Eats", listOf("restaurant", "cafe"), 4.3, 12_000, null, true, "Cafes, pubs and bakeries in one walkable lane."),
        ),
    )

    fun around(lat: Double, lng: Double, radius: Int, includedTypes: List<String>): List<Place> =
        nearbySeeds.mapIndexed { index, seed ->
            // Spread places on a spiral from 120 m out to ~95% of the radius.
            val fraction = (index + 1).toDouble() / nearbySeeds.size
            val distance = 120 + fraction * (radius * 0.95 - 120).coerceAtLeast(0.0)
            val angle = index * 2.4
            build("demo-near-$index", seed, lat, lng, distance, angle)
        }.filter { place -> includedTypes.isEmpty() || place.types.any { it in includedTypes } }

    fun city(lat: Double, lng: Double, topic: CityTopic): List<Place> {
        val seeds = if (topic == CityTopic.HIGHLIGHTS) citySeeds.values.flatten() else citySeeds.getValue(topic)
        return seeds.mapIndexed { index, seed ->
            build("demo-city-${topic.name}-$index", seed, lat, lng, 6_000.0 + index * 7_500.0, index * 1.7 + 0.4)
        }
    }

    private fun build(id: String, seed: Seed, lat: Double, lng: Double, distance: Double, angle: Double): Place {
        val dLat = distance * cos(angle) / 111_320.0
        val dLng = distance * sin(angle) / (111_320.0 * cos(Math.toRadians(lat)))
        return Place(
            id = id,
            name = seed.name,
            address = "DEMO address near ${Format.coordinates(lat + dLat, lng + dLng)}",
            lat = lat + dLat,
            lng = lng + dLng,
            types = seed.types + listOf("point_of_interest", "establishment"),
            primaryType = seed.types.first(),
            rating = seed.rating,
            userRatingCount = seed.count,
            phone = seed.phone,
            openNow = seed.open,
            summary = "DEMO · " + (seed.summary ?: seed.types.first().replace('_', ' ')),
            priceLevel = seed.price,
        )
    }
}
