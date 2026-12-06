package com.nutrigap.Domain

enum class FoodCategory(val label: String) {
    DRINKS("Chai & Drinks"),
    BREAKFAST("Breakfast"),
    ROTI_RICE("Roti & Rice"),
    SABZI_DAL("Sabzi & Dal"),
    PROTEIN("Protein"),
    FRUIT_SNACKS("Fruit & Snacks"),
    SWEETENERS("Sugar & Jaggery"),
    MEALS("Meals & Curries"),
    CHINESE("Chinese"),
    STREET_FAST("Street & Fast Food"),
    CUSTOM("My Foods")
}

/**
 * A contextual chip for a base food. Values are per unit of the base food.
 * Add-ons that share a [group] are mutually exclusive (e.g. Sugar / Jaggery / No Sugar).
 */
data class AddOn(
    val id: String,
    val label: String,
    val kcal: Int,
    val protein: Double,
    val group: String? = null
)

/** A suggested companion food, e.g. "+ 2 Roti" next to a sabzi. */
data class Pairing(val foodID: String, val quantity: Double)

data class FoodItem(
    val id: String,
    val name: String,
    val shortName: String,
    val category: FoodCategory,
    /** Serving unit such as "Katori" or "Cup"; null means the food is counted by itself ("2 Roti"). */
    val unit: String?,
    val kcalPerUnit: Int,
    val proteinPerUnit: Double,
    val portions: List<Double> = listOf(1.0, 2.0),
    val addOns: List<AddOn> = emptyList(),
    val defaultAddOnIDs: Set<String> = emptySet(),
    val pairings: List<Pairing> = emptyList(),
    /** Other names people type: "tea" for Chai, "baingan" for Bhate. */
    val aliases: List<String> = emptyList(),
    /** A frozen line rebuilt from an old log entry; shown by name only. */
    val isLegacy: Boolean = false
) {
    val isCustom: Boolean get() = category == FoodCategory.CUSTOM

    /** Quantity step for the − / + stepper: whole pieces for counted foods, halves for servings. */
    val step: Double get() = if (unit == null || unit == "Piece" || unit == "Slice") 1.0 else 0.5

    /** "70 kcal / Cup" */
    val perUnitText: String get() = "$kcalPerUnit kcal / ${unit ?: shortName}"

    fun portionLabel(quantity: Double): String {
        val q = formatQuantity(quantity)
        return if (unit == null) "$q $shortName" else "$q $unit"
    }

    fun pairingLabel(quantity: Double): String {
        val q = formatQuantity(quantity)
        return if (unit == null) "+ $q $shortName" else "+ $q $unit $shortName"
    }
}

fun formatQuantity(quantity: Double): String {
    val whole = quantity.toInt()
    val half = quantity - whole >= 0.5
    return when {
        whole == 0 && half -> "½"
        half -> "$whole½"
        else -> whole.toString()
    }
}

/**
 * Preloaded offline Indian food database. Values are typical home-style portions
 * (1 katori ≈ 150 g cooked, 1 cup ≈ 150 ml) and are estimates, not lab values.
 */
object FoodCatalog {
    private const val SWEETENER_GROUP = "sweetener"

    private val sweetenerAddOns = listOf(
        AddOn("sugar", "+ Sugar", 20, 0.0, SWEETENER_GROUP),
        AddOn("jaggery", "+ Jaggery", 20, 0.0, SWEETENER_GROUP),
        AddOn("no_sugar", "+ No Sugar", 0, 0.0, SWEETENER_GROUP)
    )

    private val baseFoods: List<FoodItem> = listOf(
        // Chai & drinks
        FoodItem(
            id = "chai", name = "Chai", shortName = "Chai", category = FoodCategory.DRINKS,
            unit = "Cup", kcalPerUnit = 50, proteinPerUnit = 1.6,
            portions = listOf(1.0, 2.0),
            addOns = sweetenerAddOns + listOf(
                AddOn("ginger", "+ Ginger", 2, 0.0),
                AddOn("elaichi", "+ Elaichi", 1, 0.0),
                AddOn("extra_milk", "+ Extra Milk", 25, 1.3)
            ),
            defaultAddOnIDs = setOf("sugar"),
            pairings = listOf(Pairing("marie_biscuit", 2.0), Pairing("rusk", 1.0), Pairing("poha", 1.0))
        ),
        FoodItem(
            id = "coffee", name = "Milk Coffee", shortName = "Coffee", category = FoodCategory.DRINKS,
            unit = "Cup", kcalPerUnit = 60, proteinPerUnit = 2.5,
            addOns = sweetenerAddOns,
            defaultAddOnIDs = setOf("sugar"),
            pairings = listOf(Pairing("marie_biscuit", 2.0), Pairing("rusk", 1.0))
        ),
        FoodItem(
            id = "milk", name = "Milk (Toned)", shortName = "Milk", category = FoodCategory.DRINKS,
            unit = "Glass", kcalPerUnit = 150, proteinPerUnit = 8.0,
            addOns = listOf(
                AddOn("haldi", "+ Haldi", 3, 0.0),
                AddOn("milk_sugar", "+ Sugar", 20, 0.0, SWEETENER_GROUP),
                AddOn("bournvita", "+ Malt Powder", 40, 0.7, SWEETENER_GROUP)
            ),
            pairings = listOf(Pairing("banana", 1.0))
        ),
        FoodItem(
            id = "buttermilk", name = "Chaas / Buttermilk", shortName = "Chaas", category = FoodCategory.DRINKS,
            unit = "Glass", kcalPerUnit = 60, proteinPerUnit = 3.0
        ),
        FoodItem(
            id = "lassi", name = "Sweet Lassi", shortName = "Lassi", category = FoodCategory.DRINKS,
            unit = "Glass", kcalPerUnit = 220, proteinPerUnit = 7.0
        ),

        // Breakfast
        FoodItem(
            id = "poha", name = "Poha", shortName = "Poha", category = FoodCategory.BREAKFAST,
            unit = "Plate", kcalPerUnit = 250, proteinPerUnit = 5.0,
            portions = listOf(0.5, 1.0, 1.5),
            addOns = listOf(
                AddOn("peanuts", "+ Peanuts", 60, 2.5),
                AddOn("sev", "+ Sev", 50, 1.0),
                AddOn("lemon", "+ Lemon", 2, 0.0)
            ),
            pairings = listOf(Pairing("chai", 1.0), Pairing("banana", 1.0))
        ),
        FoodItem(
            id = "upma", name = "Upma", shortName = "Upma", category = FoodCategory.BREAKFAST,
            unit = "Plate", kcalPerUnit = 250, proteinPerUnit = 6.0,
            portions = listOf(0.5, 1.0, 1.5),
            addOns = listOf(AddOn("upma_veg", "+ Veggies", 20, 1.0), AddOn("upma_ghee", "+ Ghee", 45, 0.0)),
            pairings = listOf(Pairing("chai", 1.0), Pairing("coconut_chutney", 1.0))
        ),
        FoodItem(
            id = "idli", name = "Idli", shortName = "Idli", category = FoodCategory.BREAKFAST,
            unit = null, kcalPerUnit = 60, proteinPerUnit = 2.0,
            portions = listOf(2.0, 3.0, 4.0),
            addOns = listOf(AddOn("idli_ghee", "+ Ghee", 15, 0.0), AddOn("podi", "+ Podi", 15, 0.6)),
            pairings = listOf(Pairing("sambar", 1.0), Pairing("coconut_chutney", 1.0), Pairing("coffee", 1.0))
        ),
        FoodItem(
            id = "dosa", name = "Plain Dosa", shortName = "Dosa", category = FoodCategory.BREAKFAST,
            unit = null, kcalPerUnit = 170, proteinPerUnit = 4.0,
            portions = listOf(1.0, 2.0),
            addOns = listOf(AddOn("masala", "+ Aloo Masala", 100, 2.0), AddOn("dosa_ghee", "+ Ghee Roast", 45, 0.0)),
            pairings = listOf(Pairing("sambar", 1.0), Pairing("coconut_chutney", 1.0))
        ),
        FoodItem(
            id = "paratha", name = "Aloo Paratha", shortName = "Paratha", category = FoodCategory.BREAKFAST,
            unit = null, kcalPerUnit = 250, proteinPerUnit = 5.0,
            portions = listOf(1.0, 2.0),
            addOns = listOf(AddOn("butter", "+ Butter", 35, 0.0), AddOn("pickle", "+ Pickle", 15, 0.0)),
            pairings = listOf(Pairing("curd", 1.0), Pairing("chai", 1.0))
        ),
        FoodItem(
            id = "oats", name = "Masala Oats", shortName = "Oats", category = FoodCategory.BREAKFAST,
            unit = "Bowl", kcalPerUnit = 200, proteinPerUnit = 7.0,
            pairings = listOf(Pairing("boiled_egg", 2.0))
        ),

        // Roti & rice
        FoodItem(
            id = "roti", name = "Roti / Chapati", shortName = "Roti", category = FoodCategory.ROTI_RICE,
            unit = null, kcalPerUnit = 85, proteinPerUnit = 3.0,
            portions = listOf(1.0, 2.0, 3.0, 4.0),
            addOns = listOf(AddOn("roti_ghee", "+ Ghee", 30, 0.0)),
            pairings = listOf(Pairing("dal", 1.0), Pairing("bhate_sabzi", 1.0), Pairing("curd", 1.0))
        ),
        FoodItem(
            id = "rice", name = "Steamed Rice", shortName = "Rice", category = FoodCategory.ROTI_RICE,
            unit = "Katori", kcalPerUnit = 170, proteinPerUnit = 3.5,
            portions = listOf(0.5, 1.0, 2.0),
            pairings = listOf(Pairing("dal", 1.0), Pairing("rajma", 1.0), Pairing("curd", 1.0))
        ),
        FoodItem(
            id = "jeera_rice", name = "Jeera Rice", shortName = "Jeera Rice", category = FoodCategory.ROTI_RICE,
            unit = "Katori", kcalPerUnit = 210, proteinPerUnit = 3.5,
            portions = listOf(0.5, 1.0, 2.0),
            pairings = listOf(Pairing("dal", 1.0), Pairing("paneer_sabzi", 1.0))
        ),
        FoodItem(
            id = "khichdi", name = "Khichdi", shortName = "Khichdi", category = FoodCategory.ROTI_RICE,
            unit = "Katori", kcalPerUnit = 200, proteinPerUnit = 7.0,
            portions = listOf(1.0, 2.0),
            addOns = listOf(AddOn("khichdi_ghee", "+ Ghee", 45, 0.0)),
            pairings = listOf(Pairing("curd", 1.0), Pairing("papad", 1.0))
        ),

        // Sabzi & dal
        FoodItem(
            id = "bhate_sabzi", name = "Bhate ki Sabzi (Baingan)", shortName = "Bhate Sabzi",
            category = FoodCategory.SABZI_DAL, unit = "Katori", kcalPerUnit = 120, proteinPerUnit = 2.5,
            portions = listOf(1.0, 2.0),
            pairings = listOf(
                Pairing("roti", 1.0), Pairing("roti", 2.0), Pairing("dal", 1.0), Pairing("rice", 1.0)
            )
        ),
        FoodItem(
            id = "aloo_sabzi", name = "Aloo Sabzi", shortName = "Aloo Sabzi",
            category = FoodCategory.SABZI_DAL, unit = "Katori", kcalPerUnit = 150, proteinPerUnit = 2.5,
            portions = listOf(1.0, 2.0),
            pairings = listOf(Pairing("roti", 1.0), Pairing("roti", 2.0), Pairing("dal", 1.0))
        ),
        FoodItem(
            id = "bhindi_sabzi", name = "Bhindi Sabzi", shortName = "Bhindi",
            category = FoodCategory.SABZI_DAL, unit = "Katori", kcalPerUnit = 110, proteinPerUnit = 2.5,
            portions = listOf(1.0, 2.0),
            pairings = listOf(Pairing("roti", 1.0), Pairing("roti", 2.0), Pairing("dal", 1.0))
        ),
        FoodItem(
            id = "mix_veg", name = "Mixed Veg Sabzi", shortName = "Mix Veg",
            category = FoodCategory.SABZI_DAL, unit = "Katori", kcalPerUnit = 100, proteinPerUnit = 3.0,
            portions = listOf(1.0, 2.0),
            pairings = listOf(Pairing("roti", 1.0), Pairing("roti", 2.0), Pairing("dal", 1.0))
        ),
        FoodItem(
            id = "dal", name = "Dal (Toor / Moong)", shortName = "Dal",
            category = FoodCategory.SABZI_DAL, unit = "Katori", kcalPerUnit = 150, proteinPerUnit = 7.0,
            portions = listOf(1.0, 2.0),
            addOns = listOf(AddOn("tadka", "+ Ghee Tadka", 45, 0.0)),
            pairings = listOf(Pairing("rice", 1.0), Pairing("roti", 2.0), Pairing("bhate_sabzi", 1.0))
        ),
        FoodItem(
            id = "rajma", name = "Rajma", shortName = "Rajma",
            category = FoodCategory.SABZI_DAL, unit = "Katori", kcalPerUnit = 210, proteinPerUnit = 9.0,
            portions = listOf(1.0, 2.0),
            pairings = listOf(Pairing("rice", 1.0), Pairing("roti", 2.0))
        ),
        FoodItem(
            id = "chole", name = "Chole", shortName = "Chole",
            category = FoodCategory.SABZI_DAL, unit = "Katori", kcalPerUnit = 220, proteinPerUnit = 9.0,
            portions = listOf(1.0, 2.0),
            pairings = listOf(Pairing("rice", 1.0), Pairing("roti", 2.0))
        ),
        FoodItem(
            id = "sambar", name = "Sambar", shortName = "Sambar",
            category = FoodCategory.SABZI_DAL, unit = "Katori", kcalPerUnit = 110, proteinPerUnit = 5.0,
            portions = listOf(1.0, 2.0),
            pairings = listOf(Pairing("idli", 2.0), Pairing("rice", 1.0))
        ),
        FoodItem(
            id = "curd", name = "Curd / Dahi", shortName = "Curd",
            category = FoodCategory.SABZI_DAL, unit = "Katori", kcalPerUnit = 100, proteinPerUnit = 5.0,
            portions = listOf(0.5, 1.0),
            addOns = listOf(AddOn("raita", "+ Boondi Raita", 50, 1.0))
        ),

        // Protein
        FoodItem(
            id = "boiled_egg", name = "Boiled Egg", shortName = "Egg", category = FoodCategory.PROTEIN,
            unit = null, kcalPerUnit = 78, proteinPerUnit = 6.3,
            portions = listOf(1.0, 2.0, 3.0, 4.0),
            pairings = listOf(Pairing("roti", 1.0), Pairing("chai", 1.0))
        ),
        FoodItem(
            id = "omelette", name = "Omelette (2 eggs)", shortName = "Omelette", category = FoodCategory.PROTEIN,
            unit = null, kcalPerUnit = 190, proteinPerUnit = 13.0,
            portions = listOf(1.0, 2.0),
            addOns = listOf(AddOn("omelette_cheese", "+ Cheese", 70, 4.0), AddOn("omelette_veg", "+ Onion & Chilli", 10, 0.3)),
            pairings = listOf(Pairing("bread", 2.0), Pairing("roti", 1.0), Pairing("chai", 1.0))
        ),
        FoodItem(
            id = "paneer_sabzi", name = "Paneer Sabzi", shortName = "Paneer Sabzi", category = FoodCategory.PROTEIN,
            unit = "Katori", kcalPerUnit = 250, proteinPerUnit = 12.0,
            portions = listOf(1.0, 2.0),
            pairings = listOf(Pairing("roti", 1.0), Pairing("roti", 2.0), Pairing("rice", 1.0))
        ),
        FoodItem(
            id = "paneer", name = "Paneer (Plain, 50 g)", shortName = "Paneer", category = FoodCategory.PROTEIN,
            unit = "Serving", kcalPerUnit = 130, proteinPerUnit = 9.0,
            portions = listOf(1.0, 2.0)
        ),
        FoodItem(
            id = "chicken_curry", name = "Chicken Curry", shortName = "Chicken", category = FoodCategory.PROTEIN,
            unit = "Katori", kcalPerUnit = 250, proteinPerUnit = 22.0,
            portions = listOf(1.0, 2.0),
            pairings = listOf(Pairing("rice", 1.0), Pairing("roti", 2.0))
        ),
        FoodItem(
            id = "sprouts", name = "Sprouts Chaat", shortName = "Sprouts", category = FoodCategory.PROTEIN,
            unit = "Katori", kcalPerUnit = 100, proteinPerUnit = 7.0,
            portions = listOf(1.0, 2.0)
        ),
        FoodItem(
            id = "whey", name = "Whey Protein", shortName = "Whey", category = FoodCategory.PROTEIN,
            unit = "Scoop", kcalPerUnit = 120, proteinPerUnit = 24.0,
            portions = listOf(1.0, 2.0),
            addOns = listOf(AddOn("whey_milk", "+ In Milk", 150, 8.0)),
            pairings = listOf(Pairing("banana", 1.0))
        ),

        // Fruit & snacks
        FoodItem(
            id = "banana", name = "Banana", shortName = "Banana", category = FoodCategory.FRUIT_SNACKS,
            unit = null, kcalPerUnit = 105, proteinPerUnit = 1.3,
            portions = listOf(1.0, 2.0)
        ),
        FoodItem(
            id = "apple", name = "Apple", shortName = "Apple", category = FoodCategory.FRUIT_SNACKS,
            unit = null, kcalPerUnit = 95, proteinPerUnit = 0.5,
            portions = listOf(1.0, 2.0)
        ),
        FoodItem(
            id = "peanuts", name = "Roasted Peanuts", shortName = "Peanuts", category = FoodCategory.FRUIT_SNACKS,
            unit = "Handful", kcalPerUnit = 160, proteinPerUnit = 7.0,
            portions = listOf(0.5, 1.0)
        ),
        FoodItem(
            id = "marie_biscuit", name = "Marie Biscuit", shortName = "Biscuit", category = FoodCategory.FRUIT_SNACKS,
            unit = null, kcalPerUnit = 25, proteinPerUnit = 0.4,
            portions = listOf(2.0, 4.0)
        ),
        FoodItem(
            id = "rusk", name = "Rusk / Toast", shortName = "Rusk", category = FoodCategory.FRUIT_SNACKS,
            unit = null, kcalPerUnit = 50, proteinPerUnit = 1.2,
            portions = listOf(1.0, 2.0)
        ),
        FoodItem(
            id = "bread", name = "Bread Slice", shortName = "Bread", category = FoodCategory.FRUIT_SNACKS,
            unit = null, kcalPerUnit = 70, proteinPerUnit = 2.5,
            portions = listOf(1.0, 2.0),
            addOns = listOf(AddOn("bread_butter", "+ Butter", 35, 0.0))
        ),
        FoodItem(
            id = "samosa", name = "Samosa", shortName = "Samosa", category = FoodCategory.FRUIT_SNACKS,
            unit = null, kcalPerUnit = 260, proteinPerUnit = 4.0,
            portions = listOf(1.0, 2.0),
            pairings = listOf(Pairing("chai", 1.0))
        ),
        FoodItem(
            id = "papad", name = "Papad (Roasted)", shortName = "Papad", category = FoodCategory.FRUIT_SNACKS,
            unit = null, kcalPerUnit = 35, proteinPerUnit = 2.0,
            portions = listOf(1.0, 2.0)
        ),
        FoodItem(
            id = "coconut_chutney", name = "Coconut Chutney", shortName = "Chutney", category = FoodCategory.FRUIT_SNACKS,
            unit = "Serving", kcalPerUnit = 70, proteinPerUnit = 1.0,
            portions = listOf(1.0, 2.0)
        ),

        // Sweeteners on their own
        FoodItem(
            id = "sugar", name = "Sugar", shortName = "Sugar", category = FoodCategory.SWEETENERS,
            unit = "Tsp", kcalPerUnit = 20, proteinPerUnit = 0.0,
            portions = listOf(1.0, 2.0, 3.0)
        ),
        FoodItem(
            id = "jaggery", name = "Jaggery (Gur)", shortName = "Jaggery", category = FoodCategory.SWEETENERS,
            unit = "Piece", kcalPerUnit = 38, proteinPerUnit = 0.0,
            portions = listOf(1.0, 2.0)
        ),
        FoodItem(
            id = "sweet", name = "Mithai (Laddoo / Barfi)", shortName = "Mithai", category = FoodCategory.SWEETENERS,
            unit = "Piece", kcalPerUnit = 180, proteinPerUnit = 3.0,
            portions = listOf(1.0, 2.0)
        )
    )

    private val baseAliases: Map<String, List<String>> = mapOf(
        "chai" to listOf("tea", "chay", "cha", "masala chai", "ginger tea"),
        "coffee" to listOf("kaafi", "filter coffee", "cappuccino", "latte"),
        "milk" to listOf("doodh", "haldi doodh"),
        "buttermilk" to listOf("chhach", "mattha"),
        "poha" to listOf("pohe", "chivda"),
        "idli" to listOf("idly"),
        "dosa" to listOf("dosai", "masala dosa"),
        "paratha" to listOf("parantha", "prantha"),
        "roti" to listOf("chapati", "chapatti", "phulka", "fulka"),
        "rice" to listOf("chawal", "bhaat", "plain rice"),
        "bhate_sabzi" to listOf("baingan", "brinjal", "eggplant", "bharta", "vangi"),
        "aloo_sabzi" to listOf("potato", "batata"),
        "bhindi_sabzi" to listOf("okra", "ladyfinger", "lady finger"),
        "mix_veg" to listOf("sabji", "sabzi", "vegetable"),
        "dal" to listOf("daal", "lentil", "toor", "arhar", "moong"),
        "rajma" to listOf("kidney beans"),
        "chole" to listOf("chana", "chickpea", "chhole"),
        "curd" to listOf("dahi", "yogurt", "yoghurt", "raita"),
        "boiled_egg" to listOf("anda", "ande", "eggs"),
        "omelette" to listOf("omlet", "omelet", "anda"),
        "paneer" to listOf("cottage cheese"),
        "chicken_curry" to listOf("murgh", "chicken"),
        "whey" to listOf("protein shake", "protein powder"),
        "banana" to listOf("kela"),
        "apple" to listOf("seb"),
        "peanuts" to listOf("moongphali", "groundnut"),
        "marie_biscuit" to listOf("biscuits", "cookie"),
        "bread" to listOf("toast", "pav"),
        "sugar" to listOf("cheeni", "chini", "shakkar"),
        "jaggery" to listOf("gur", "gud"),
        "sweet" to listOf("laddu", "ladoo", "barfi", "sweets", "dessert")
    )

    val foods: List<FoodItem> = baseFoods.map { it.copy(aliases = baseAliases[it.id] ?: emptyList()) } + MoreFoods.items

    private val byID: Map<String, FoodItem> = foods.associateBy { it.id }

    fun find(id: String): FoodItem? = byID[id]

    /** Shown before the user has any history. */
    val popularIDs = listOf("chai", "roti", "dal", "rice", "poha", "boiled_egg", "banana", "paneer_sabzi")
}

/**
 * Search-as-you-type over names, short names and aliases.
 * Ranking: whole-name prefix → word prefix → anywhere in the text.
 */
object FoodSearch {
    fun search(query: String, foods: List<FoodItem>, limit: Int = 12): List<FoodItem> {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return emptyList()
        return foods.mapNotNull { food ->
            val names = listOf(food.name, food.shortName) + food.aliases
            val lower = names.map { it.lowercase() }
            val score = when {
                lower.any { it.startsWith(q) } -> 0
                lower.any { name -> name.split(' ', '/', '(', '-').any { it.startsWith(q) } } -> 1
                lower.any { it.contains(q) } -> 2
                else -> return@mapNotNull null
            }
            // Custom foods first within a rank: the user made them for a reason.
            Triple(food, score, if (food.isCustom) 0 else 1)
        }
            .sortedWith(compareBy({ it.second }, { it.third }, { it.first.name.length }))
            .take(limit)
            .map { it.first }
    }
}
