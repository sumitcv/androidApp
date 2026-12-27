package com.nearpulse.app

/** One place as returned by Places API (New), trimmed to the fields in the field mask. */
data class Place(
    val id: String,
    val name: String,
    val address: String,
    val lat: Double,
    val lng: Double,
    val types: List<String>,
    val primaryType: String?,
    val rating: Double?,
    val userRatingCount: Int?,
    val phone: String?,
    val openNow: Boolean?,
    val summary: String?,
    val priceLevel: String?,
) {
    val categories: List<PlaceCategory> by lazy { PlaceCategory.matchAll(types) }
    val primaryCategory: PlaceCategory? get() = categories.firstOrNull()
    val icon: String get() = primaryCategory?.emoji ?: "📍"

    /** Hotel class ("5-Star") when the name or summary states it; Places API has no dedicated hotel-class field. */
    val hotelStars: Int? by lazy {
        if (PlaceCategory.HOTEL !in categories) return@lazy null
        val text = "$name ${summary.orEmpty()}"
        HOTEL_STAR_REGEX.find(text)?.groupValues?.get(1)?.toIntOrNull()?.takeIf { it in 1..7 }
    }

    /** Short "what's here" line: the editorial summary, else readable type names. */
    fun specialty(): String = summary?.takeIf { it.isNotBlank() }
        ?: types.asSequence()
            .filterNot { it in GENERIC_TYPES }
            .take(3)
            .joinToString(" · ") { readableType(it) }
            .ifBlank { "Place" }

    companion object {
        private val HOTEL_STAR_REGEX = Regex("""(\d)\s*[- ]?\s*(?:star|स्टार|★)""", RegexOption.IGNORE_CASE)
        private val GENERIC_TYPES = setOf("point_of_interest", "establishment", "store", "food", "health", "finance")

        fun readableType(type: String): String =
            type.split('_').joinToString(" ") { part -> part.replaceFirstChar { it.uppercase() } }
    }
}

/** A place plus its distance from the latest GPS fix (recomputed on-device on every fix). */
data class PlaceWithDistance(val place: Place, val distanceMeters: Double?)

/**
 * Subjects shown as auto-discovered chips. [matchTypes] decides membership from any returned type;
 * [searchTypes] is the Table A subset that is safe to send as includedTypes in a targeted Nearby Search.
 */
enum class PlaceCategory(
    val emoji: String,
    val english: String,
    val hindi: String,
    val matchTypes: Set<String>,
    val searchTypes: List<String>,
) {
    MEDICINE("💊", "Medicine", "दवाई", setOf("pharmacy", "drugstore"), listOf("pharmacy", "drugstore")),
    HOSPITAL(
        "🏥", "Hospital", "अस्पताल",
        setOf("hospital", "doctor", "dental_clinic", "medical_lab", "physiotherapist", "dentist"),
        listOf("hospital", "doctor"),
    ),
    ATM_BANK("🏧", "ATM / Bank", "एटीएम / बैंक", setOf("atm", "bank"), listOf("atm", "bank")),
    PETROL("⛽", "Petrol Pump", "पेट्रोल पंप", setOf("gas_station", "electric_vehicle_charging_station"), listOf("gas_station")),
    FOOD(
        "🍲", "Food", "खाना",
        setOf("restaurant", "cafe", "bakery", "meal_takeaway", "meal_delivery", "fast_food_restaurant", "food_court", "coffee_shop", "ice_cream_shop", "sweets_and_dessert_shop"),
        listOf("restaurant", "cafe", "bakery", "meal_takeaway"),
    ),
    MARKET(
        "🛍️", "Market", "बाज़ार",
        setOf("supermarket", "shopping_mall", "grocery_store", "market", "department_store", "convenience_store", "store"),
        listOf("supermarket", "shopping_mall", "grocery_store", "department_store"),
    ),
    CLOTHING("👕", "Clothing", "कपड़े", setOf("clothing_store", "shoe_store", "jewelry_store"), listOf("clothing_store", "shoe_store")),
    GARAGE("🔧", "Garage", "गैराज", setOf("car_repair", "car_wash", "car_dealer"), listOf("car_repair")),
    HISTORIC(
        "🏛️", "Historic / Spot", "ऐतिहासिक / स्थल",
        setOf("tourist_attraction", "historical_landmark", "historical_place", "museum", "monument", "cultural_landmark", "art_gallery"),
        listOf("tourist_attraction", "historical_landmark", "museum"),
    ),
    HOTEL("🏨", "Hotels", "होटल", setOf("lodging", "hotel", "guest_house", "resort_hotel", "motel", "hostel", "bed_and_breakfast"), listOf("lodging", "hotel")),
    WORSHIP("🛕", "Temple / Worship", "मंदिर / धर्मस्थल", setOf("hindu_temple", "place_of_worship", "church", "mosque", "synagogue"), listOf("hindu_temple", "church", "mosque")),
    PARK("🌳", "Park", "पार्क", setOf("park", "garden", "playground", "national_park"), listOf("park")),
    TRANSIT("🚉", "Transit", "यातायात", setOf("bus_station", "train_station", "subway_station", "transit_station", "light_rail_station"), listOf("bus_station", "train_station", "subway_station", "transit_station")),
    EDUCATION("🏫", "Education", "शिक्षा", setOf("school", "university", "secondary_school", "primary_school"), listOf("school", "university"));

    fun label(bilingual: Boolean): String = if (bilingual) "$hindi · $english" else english

    companion object {
        /** Categories in the place's own type order, so the first one matches its main type. */
        fun matchAll(types: List<String>): List<PlaceCategory> {
            val result = LinkedHashSet<PlaceCategory>()
            for (type in types) {
                for (category in entries) {
                    if (type in category.matchTypes || (category == FOOD && type.endsWith("_restaurant"))) {
                        result += category
                    }
                }
            }
            // "store" is generic: keep MARKET only when nothing more specific matched.
            if (result.size > 1 && MARKET in result && types.none { it in MARKET.matchTypes && it != "store" }) {
                result -= MARKET
            }
            return result.toList()
        }
    }
}

enum class ViewMode(val emoji: String, val label: String) {
    COMPACT("☰", "Compact"),
    CARD("🗂", "Card"),
    TABLE("📊", "Table"),
}

enum class AppTab { NEARBY, CITY }

enum class CityTopic(val emoji: String, val english: String, val hindi: String, private val template: String) {
    HIGHLIGHTS("✨", "All Highlights", "मुख्य आकर्षण", "top tourist attractions and famous places"),
    MARKETS("🛍️", "Famous Markets", "प्रसिद्ध बाज़ार", "famous markets and shopping streets"),
    HISTORIC("🏛️", "Historic Places", "ऐतिहासिक स्थल", "historic places, forts and monuments"),
    FOOD_STREETS("🍲", "Food Streets", "खाऊ गली", "famous food streets and street food");

    fun label(bilingual: Boolean): String = if (bilingual) "$english · $hindi" else english

    fun query(city: String): String = if (city.isBlank()) "$template near me" else "$template in $city"
}

val RADIUS_OPTIONS = listOf(500, 1000, 2000, 5000)

/** Bilingual status strings. */
object Labels {
    fun open(bilingual: Boolean) = if (bilingual) "खुला · Open" else "Open"
    fun closed(bilingual: Boolean) = if (bilingual) "बंद · Closed" else "Closed"
    fun allSubjects(bilingual: Boolean) = if (bilingual) "सभी · All Subjects" else "All Subjects"
    fun nearbyTab(bilingual: Boolean) = if (bilingual) "📍 Nearby GPS · आसपास" else "📍 Nearby GPS"
    fun cityTab(bilingual: Boolean) = if (bilingual) "🏙️ City Explorer · शहर" else "🏙️ City Explorer"
    fun liveOn(bilingual: Boolean) = if (bilingual) "Live: ON · चालू" else "Live: ON"
    fun livePaused(bilingual: Boolean) = if (bilingual) "PAUSED · रुका" else "Live: PAUSED"
}
