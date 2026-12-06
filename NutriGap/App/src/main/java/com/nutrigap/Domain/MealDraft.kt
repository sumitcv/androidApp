package com.nutrigap.Domain

import kotlin.math.roundToInt

/** One food inside a meal being built or edited. */
data class MealLine(
    val key: Int,
    val food: FoodItem,
    val quantity: Double,
    val addOnIDs: Set<String>
) {
    val foodID: String get() = food.id

    val selectedAddOns: List<AddOn> get() = food.addOns.filter { it.id in addOnIDs }

    val kcal: Int
        get() = ((food.kcalPerUnit + selectedAddOns.sumOf { it.kcal }) * quantity).roundToInt()

    val protein: Double
        get() = (food.proteinPerUnit + selectedAddOns.sumOf { it.protein }) * quantity

    /** e.g. "Chai · 1 Cup · Jaggery, Ginger" */
    val detailText: String
        get() {
            if (food.isLegacy) return food.name
            val extras = selectedAddOns.joinToString(", ") { it.label.removePrefix("+ ") }
            val base = "${food.shortName} · ${food.portionLabel(quantity)}"
            return if (extras.isEmpty()) base else "$base · $extras"
        }
}

/** Immutable meal builder. Every tap returns a new draft so Compose state stays simple. */
data class MealDraft(
    val lines: List<MealLine> = emptyList(),
    val activeKey: Int? = null,
    private val nextKey: Int = 1
) {
    val activeLine: MealLine? get() = lines.firstOrNull { it.key == activeKey }
    val totalKcal: Int get() = lines.sumOf { it.kcal }
    val totalProtein: Double get() = lines.sumOf { it.protein }
    val isEmpty: Boolean get() = lines.isEmpty()

    fun containsFood(foodID: String): Boolean = lines.any { it.foodID == foodID }

    /** Adding a food (or focusing it if it is already in the meal). */
    fun addFood(food: FoodItem, quantity: Double? = null, addOnIDs: Set<String>? = null): MealDraft {
        val existing = lines.firstOrNull { it.foodID == food.id }
        if (existing != null) return copy(activeKey = existing.key)
        val line = MealLine(nextKey, food, quantity ?: defaultPortion(food), addOnIDs ?: food.defaultAddOnIDs)
        return copy(lines = lines + line, activeKey = line.key, nextKey = nextKey + 1)
    }

    fun setQuantity(key: Int, quantity: Double): MealDraft =
        copy(lines = lines.map { if (it.key == key) it.copy(quantity = quantity) else it })

    /** − / + stepper; never goes below one step. */
    fun stepQuantity(key: Int, up: Boolean): MealDraft {
        val line = lines.firstOrNull { it.key == key } ?: return this
        val step = line.food.step
        val next = if (up) line.quantity + step else line.quantity - step
        return setQuantity(key, next.coerceIn(step, 50.0))
    }

    fun toggleAddOn(key: Int, addOn: AddOn): MealDraft = copy(lines = lines.map { line ->
        if (line.key != key) return@map line
        val ids = line.addOnIDs.toMutableSet()
        if (addOn.id in ids) {
            ids.remove(addOn.id)
        } else {
            if (addOn.group != null) {
                val sameGroup = line.food.addOns.filter { it.group == addOn.group }.map { it.id }
                ids.removeAll(sameGroup.toSet())
            }
            ids.add(addOn.id)
        }
        line.copy(addOnIDs = ids)
    })

    fun isPairingSelected(pairing: Pairing): Boolean =
        lines.any { it.foodID == pairing.foodID && it.quantity == pairing.quantity }

    /** "+ 2 Roti": adds Roti, switches an existing Roti line to 2, or removes it when tapped again. */
    fun togglePairing(pairing: Pairing): MealDraft {
        val food = FoodCatalog.find(pairing.foodID) ?: return this
        val existing = lines.firstOrNull { it.foodID == food.id }
        return when {
            existing == null -> {
                val line = MealLine(nextKey, food, pairing.quantity, food.defaultAddOnIDs)
                copy(lines = lines + line, nextKey = nextKey + 1)
            }
            existing.quantity == pairing.quantity -> remove(existing.key)
            else -> setQuantity(existing.key, pairing.quantity)
        }
    }

    fun remove(key: Int): MealDraft {
        val remaining = lines.filterNot { it.key == key }
        val newActive = if (activeKey == key) remaining.lastOrNull()?.key else activeKey
        return copy(lines = remaining, activeKey = newActive)
    }

    fun focus(key: Int): MealDraft = copy(activeKey = if (activeKey == key) null else key)

    /** Short meal name for the timeline, e.g. "Bhate Sabzi + 2 Roti + Dal". */
    fun title(): String = lines.joinToString(" + ") { line ->
        when {
            line.food.isLegacy -> line.food.name
            line.food.unit == null -> "${formatQuantity(line.quantity)} ${line.food.shortName}"
            else -> line.food.shortName
        }
    }

    private fun defaultPortion(food: FoodItem): Double =
        if (1.0 in food.portions) 1.0 else food.portions.first()
}
