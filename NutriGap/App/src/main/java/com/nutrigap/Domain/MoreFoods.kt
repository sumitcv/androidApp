package com.nutrigap.Domain

/**
 * Extra foods beyond the home-style basics: restaurant curries, Chinese, street food,
 * South Indian, fruit, drinks and sweets. Values are typical Indian restaurant/home portions.
 */
internal object MoreFoods {
    private fun food(
        id: String,
        name: String,
        shortName: String,
        category: FoodCategory,
        unit: String?,
        kcal: Int,
        protein: Double,
        aliases: List<String> = emptyList(),
        pairings: List<Pairing> = emptyList(),
        addOns: List<AddOn> = emptyList(),
        portions: List<Double> = listOf(1.0, 2.0)
    ) = FoodItem(
        id = id, name = name, shortName = shortName, category = category, unit = unit,
        kcalPerUnit = kcal, proteinPerUnit = protein, aliases = aliases, pairings = pairings, addOns = addOns, portions = portions
    )

    private val ROTI_2 = Pairing("roti", 2.0)
    private val RICE_1 = Pairing("rice", 1.0)
    private val NAAN_1 = Pairing("naan", 1.0)

    val items: List<FoodItem> = listOf(
        // Chinese
        food("veg_noodles", "Veg Hakka Noodles", "Veg Noodles", FoodCategory.CHINESE, "Plate", 350, 8.0,
            listOf("chowmein", "chow mein", "noodles", "chinese"), listOf(Pairing("manchurian", 1.0))),
        food("chicken_noodles", "Chicken Hakka Noodles", "Chicken Noodles", FoodCategory.CHINESE, "Plate", 430, 20.0,
            listOf("chowmein", "noodles", "chinese")),
        food("veg_fried_rice", "Veg Fried Rice", "Fried Rice", FoodCategory.CHINESE, "Plate", 330, 7.0,
            listOf("fried rice", "chinese rice", "chinese"), listOf(Pairing("manchurian", 1.0), Pairing("chilli_paneer", 1.0))),
        food("egg_fried_rice", "Egg Fried Rice", "Egg Fried Rice", FoodCategory.CHINESE, "Plate", 390, 13.0,
            listOf("fried rice", "chinese")),
        food("schezwan_rice", "Schezwan Fried Rice", "Schezwan Rice", FoodCategory.CHINESE, "Plate", 380, 7.0,
            listOf("szechuan", "fried rice", "chinese")),
        food("manchurian", "Veg Manchurian (Gravy)", "Manchurian", FoodCategory.CHINESE, "Katori", 250, 5.0,
            listOf("gobi manchurian", "chinese")),
        food("chilli_paneer", "Chilli Paneer", "Chilli Paneer", FoodCategory.CHINESE, "Katori", 320, 14.0,
            listOf("paneer chilli", "chinese")),
        food("chilli_chicken", "Chilli Chicken", "Chilli Chicken", FoodCategory.CHINESE, "Katori", 330, 22.0,
            listOf("chicken chilli", "chinese")),
        food("veg_momos", "Veg Momos", "Veg Momos", FoodCategory.CHINESE, null, 40, 1.2,
            listOf("momo", "dumpling", "dimsum", "chinese"), portions = listOf(6.0)),
        food("chicken_momos", "Chicken Momos", "Chicken Momos", FoodCategory.CHINESE, null, 50, 3.0,
            listOf("momo", "dumpling", "dimsum", "chinese"), portions = listOf(6.0)),
        food("spring_roll", "Spring Roll", "Spring Roll", FoodCategory.CHINESE, null, 150, 3.0, listOf("chinese")),
        food("hot_sour_soup", "Hot & Sour Soup", "Hot & Sour Soup", FoodCategory.CHINESE, "Bowl", 90, 3.0, listOf("soup", "chinese")),
        food("manchow_soup", "Manchow Soup", "Manchow Soup", FoodCategory.CHINESE, "Bowl", 120, 3.0, listOf("soup", "chinese")),

        // Meals & curries
        food("veg_biryani", "Veg Biryani", "Veg Biryani", FoodCategory.MEALS, "Plate", 450, 10.0,
            listOf("biriyani", "pulao"), listOf(Pairing("curd", 1.0))),
        food("chicken_biryani", "Chicken Biryani", "Chicken Biryani", FoodCategory.MEALS, "Plate", 550, 25.0,
            listOf("biriyani", "murgh"), listOf(Pairing("curd", 1.0))),
        food("pulao", "Veg Pulao", "Pulao", FoodCategory.MEALS, "Katori", 250, 5.0, listOf("pulav", "pilaf")),
        food("butter_chicken", "Butter Chicken", "Butter Chicken", FoodCategory.MEALS, "Katori", 380, 25.0,
            listOf("murgh makhani", "chicken"), listOf(NAAN_1, RICE_1)),
        food("dal_makhani", "Dal Makhani", "Dal Makhani", FoodCategory.MEALS, "Katori", 300, 10.0,
            listOf("daal", "dal"), listOf(NAAN_1, RICE_1)),
        food("palak_paneer", "Palak Paneer", "Palak Paneer", FoodCategory.MEALS, "Katori", 280, 13.0,
            listOf("spinach", "saag"), listOf(ROTI_2, NAAN_1)),
        food("shahi_paneer", "Shahi / Kadai Paneer", "Kadai Paneer", FoodCategory.MEALS, "Katori", 340, 14.0,
            listOf("paneer butter masala", "matar paneer"), listOf(ROTI_2, NAAN_1)),
        food("kadhi", "Kadhi", "Kadhi", FoodCategory.MEALS, "Katori", 180, 6.0, listOf("kadhi pakora"), listOf(RICE_1)),
        food("egg_curry", "Egg Curry", "Egg Curry", FoodCategory.MEALS, "Katori", 240, 14.0, listOf("anda curry"), listOf(RICE_1, ROTI_2)),
        food("fish_curry", "Fish Curry", "Fish Curry", FoodCategory.MEALS, "Katori", 230, 22.0, listOf("machli", "machhi"), listOf(RICE_1)),
        food("mutton_curry", "Mutton Curry", "Mutton", FoodCategory.MEALS, "Katori", 340, 24.0, listOf("gosht", "lamb"), listOf(RICE_1, ROTI_2)),
        food("grilled_chicken", "Grilled / Tandoori Chicken (100 g)", "Tandoori Chicken", FoodCategory.PROTEIN, "Serving", 190, 28.0,
            listOf("chicken breast", "tikka", "tandoori")),
        food("soya_chunks", "Soya Chunks Sabzi", "Soya Chunks", FoodCategory.PROTEIN, "Katori", 180, 18.0, listOf("nutrela", "soybean")),
        food("tofu", "Tofu (100 g)", "Tofu", FoodCategory.PROTEIN, "Serving", 145, 15.0, listOf("soy paneer")),
        food("greek_yogurt", "Greek Yogurt / Hung Curd", "Greek Yogurt", FoodCategory.PROTEIN, "Katori", 100, 10.0, listOf("hung curd", "dahi")),
        food("naan", "Naan", "Naan", FoodCategory.ROTI_RICE, null, 260, 8.0, listOf("nan", "butter naan", "kulcha")),
        food("tandoori_roti", "Tandoori Roti", "Tandoori Roti", FoodCategory.ROTI_RICE, null, 120, 4.0, listOf("roti")),
        food("puri", "Puri", "Puri", FoodCategory.ROTI_RICE, null, 100, 2.0, listOf("poori"), listOf(Pairing("aloo_sabzi", 1.0))),
        food("bhatura", "Bhatura", "Bhatura", FoodCategory.ROTI_RICE, null, 300, 6.0, listOf("chole bhature"), listOf(Pairing("chole", 1.0))),
        food("thepla", "Thepla", "Thepla", FoodCategory.ROTI_RICE, null, 120, 3.0, listOf("methi thepla")),
        food("curd_rice", "Curd Rice", "Curd Rice", FoodCategory.ROTI_RICE, "Katori", 220, 6.0, listOf("dahi chawal", "thayir sadam")),
        food("lemon_rice", "Lemon Rice", "Lemon Rice", FoodCategory.ROTI_RICE, "Katori", 260, 5.0, listOf("chitranna")),

        // South Indian extras
        food("medu_vada", "Medu Vada", "Vada", FoodCategory.BREAKFAST, null, 140, 4.0, listOf("vadai", "wada"),
            listOf(Pairing("sambar", 1.0), Pairing("coconut_chutney", 1.0))),
        food("uttapam", "Uttapam", "Uttapam", FoodCategory.BREAKFAST, null, 250, 6.0, listOf("uthappam"),
            listOf(Pairing("sambar", 1.0))),
        food("pongal", "Ven Pongal", "Pongal", FoodCategory.BREAKFAST, "Katori", 280, 8.0, listOf("khara pongal")),
        food("dhokla", "Dhokla", "Dhokla", FoodCategory.BREAKFAST, null, 40, 1.5, listOf("khaman"), portions = listOf(4.0)),
        food("besan_chilla", "Besan Chilla", "Chilla", FoodCategory.BREAKFAST, null, 150, 7.0, listOf("cheela", "pudla")),
        food("cornflakes", "Cornflakes with Milk", "Cornflakes", FoodCategory.BREAKFAST, "Bowl", 230, 8.0, listOf("cereal", "muesli")),

        // Street & fast food
        food("maggi", "Maggi / Instant Noodles", "Maggi", FoodCategory.STREET_FAST, "Pack", 350, 7.0, listOf("instant noodles", "noodles")),
        food("pizza", "Pizza Slice", "Pizza", FoodCategory.STREET_FAST, "Slice", 270, 11.0, listOf("margherita", "domino")),
        food("veg_burger", "Veg Burger", "Burger", FoodCategory.STREET_FAST, null, 350, 10.0, listOf("aloo tikki burger")),
        food("chicken_burger", "Chicken Burger", "Chicken Burger", FoodCategory.STREET_FAST, null, 430, 22.0, listOf("burger")),
        food("sandwich", "Veg Sandwich", "Sandwich", FoodCategory.STREET_FAST, null, 250, 7.0, listOf("grilled sandwich", "toast")),
        food("fries", "French Fries (Medium)", "Fries", FoodCategory.STREET_FAST, "Serving", 320, 4.0, listOf("chips", "finger chips")),
        food("pav_bhaji", "Pav Bhaji", "Pav Bhaji", FoodCategory.STREET_FAST, "Plate", 400, 9.0, listOf("bhaji pav")),
        food("vada_pav", "Vada Pav", "Vada Pav", FoodCategory.STREET_FAST, null, 290, 6.0, listOf("wada pav")),
        food("pani_puri", "Pani Puri (6 pcs)", "Pani Puri", FoodCategory.STREET_FAST, "Plate", 200, 3.0, listOf("golgappa", "puchka")),
        food("bhel_puri", "Bhel Puri", "Bhel", FoodCategory.STREET_FAST, "Plate", 250, 6.0, listOf("bhelpuri", "sev puri")),
        food("kachori", "Kachori", "Kachori", FoodCategory.STREET_FAST, null, 280, 5.0, listOf("khasta")),
        food("pakora", "Pakora (Plate)", "Pakora", FoodCategory.STREET_FAST, "Plate", 300, 6.0, listOf("pakoda", "bhajji", "bhajiya")),
        food("aloo_tikki", "Aloo Tikki", "Tikki", FoodCategory.STREET_FAST, null, 180, 3.0, listOf("tikki chaat")),
        food("roll", "Kathi Roll / Frankie", "Roll", FoodCategory.STREET_FAST, null, 380, 14.0, listOf("frankie", "wrap", "kathi")),

        // Fruit & snacks
        food("mango", "Mango", "Mango", FoodCategory.FRUIT_SNACKS, null, 150, 1.4, listOf("aam")),
        food("orange", "Orange", "Orange", FoodCategory.FRUIT_SNACKS, null, 60, 1.2, listOf("santra", "mosambi")),
        food("papaya", "Papaya", "Papaya", FoodCategory.FRUIT_SNACKS, "Bowl", 60, 0.7, listOf("papita")),
        food("watermelon", "Watermelon", "Watermelon", FoodCategory.FRUIT_SNACKS, "Bowl", 45, 0.9, listOf("tarbooz")),
        food("grapes", "Grapes", "Grapes", FoodCategory.FRUIT_SNACKS, "Bowl", 100, 1.0, listOf("angoor")),
        food("guava", "Guava", "Guava", FoodCategory.FRUIT_SNACKS, null, 70, 2.5, listOf("amrood")),
        food("almonds", "Almonds (10 pcs)", "Almonds", FoodCategory.FRUIT_SNACKS, "Serving", 70, 2.6, listOf("badam", "nuts", "dry fruits")),
        food("namkeen", "Namkeen / Bhujia", "Namkeen", FoodCategory.FRUIT_SNACKS, "Handful", 150, 4.0, listOf("bhujia", "mixture", "chivda")),
        food("chips_pack", "Potato Chips (Small Pack)", "Chips", FoodCategory.FRUIT_SNACKS, "Pack", 160, 2.0, listOf("lays", "wafers")),
        food("makhana", "Roasted Makhana", "Makhana", FoodCategory.FRUIT_SNACKS, "Bowl", 110, 3.5, listOf("fox nuts", "lotus seeds")),
        food("chocolate", "Chocolate Bar (Small)", "Chocolate", FoodCategory.FRUIT_SNACKS, "Piece", 200, 2.5, listOf("dairy milk", "kitkat")),

        // Drinks
        food("green_tea", "Green Tea", "Green Tea", FoodCategory.DRINKS, "Cup", 2, 0.0, listOf("tea")),
        food("black_coffee", "Black Coffee", "Black Coffee", FoodCategory.DRINKS, "Cup", 5, 0.3, listOf("americano", "coffee")),
        food("cold_drink", "Soft Drink (Can)", "Cold Drink", FoodCategory.DRINKS, "Can", 140, 0.0, listOf("coke", "pepsi", "soda", "sprite")),
        food("juice", "Fresh Fruit Juice", "Juice", FoodCategory.DRINKS, "Glass", 120, 1.0, listOf("orange juice", "mosambi juice")),
        food("coconut_water", "Coconut Water", "Nariyal Pani", FoodCategory.DRINKS, "Glass", 45, 1.7, listOf("nariyal", "tender coconut")),
        food("nimbu_pani", "Nimbu Pani", "Nimbu Pani", FoodCategory.DRINKS, "Glass", 60, 0.0, listOf("lemonade", "shikanji")),
        food("cold_coffee", "Cold Coffee", "Cold Coffee", FoodCategory.DRINKS, "Glass", 220, 6.0, listOf("iced coffee", "coffee")),
        food("protein_shake_milk", "Banana Milkshake", "Milkshake", FoodCategory.DRINKS, "Glass", 250, 9.0, listOf("shake", "smoothie")),

        // Sweets
        food("gulab_jamun", "Gulab Jamun", "Gulab Jamun", FoodCategory.SWEETENERS, null, 150, 2.0, listOf("jamun", "sweet")),
        food("jalebi", "Jalebi (100 g)", "Jalebi", FoodCategory.SWEETENERS, "Serving", 300, 3.0, listOf("imarti", "sweet")),
        food("kheer", "Kheer", "Kheer", FoodCategory.SWEETENERS, "Katori", 250, 7.0, listOf("payasam", "rice pudding", "sweet")),
        food("halwa", "Halwa", "Halwa", FoodCategory.SWEETENERS, "Katori", 300, 4.0, listOf("sooji halwa", "gajar halwa", "sheera")),
        food("ice_cream", "Ice Cream", "Ice Cream", FoodCategory.SWEETENERS, "Scoop", 140, 2.5, listOf("kulfi")),
        food("rasgulla", "Rasgulla", "Rasgulla", FoodCategory.SWEETENERS, null, 120, 3.0, listOf("rosogolla", "sweet"))
    )
}
