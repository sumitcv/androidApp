package com.local.nammametropulse.domain

import kotlin.math.roundToInt

/** One fare band: trips up to [upToKm] kilometres cost [fare] rupees. */
data class FareSlab(val upToKm: Double, val fare: Int)

/**
 * Fare structure. Trips longer than the last slab pay [maxFare]. [smartCardDiscountPercent] applies when paying with a
 * smart card or NCMC. These are estimates for the balance tracker, never an official fare.
 */
data class FareTable(
    val slabs: List<FareSlab>,
    val maxFare: Int,
    val smartCardDiscountPercent: Int,
    val label: String,
) {
    fun validate(): String? = when {
        slabs.isEmpty() -> "no fare slabs"
        slabs.zipWithNext().any { (a, b) -> b.upToKm <= a.upToKm } -> "slabs are not in increasing distance order"
        slabs.any { it.fare <= 0 || it.fare > MAX_REASONABLE_FARE } || maxFare !in 1..MAX_REASONABLE_FARE -> "fare out of range"
        slabs.zipWithNext().any { (a, b) -> b.fare < a.fare } -> "fares fall as distance grows"
        smartCardDiscountPercent !in 0..50 -> "discount out of range"
        else -> null
    }

    private companion object {
        const val MAX_REASONABLE_FARE = 500
    }
}

object FareCalculator {

    /** Length of a route, summing the straight lines between neighbouring stations. */
    fun routeKilometres(route: RoutePlan, distanceMeters: (Double, Double, Double, Double) -> Float): Double {
        var meters = 0.0
        for (leg in route.legs) {
            leg.stations.zipWithNext().forEach { (a, b) ->
                meters += distanceMeters(a.latitude, a.longitude, b.latitude, b.longitude)
            }
        }
        return meters / 1000.0
    }

    /** Full fare in whole rupees for a trip of [kilometres]. */
    fun fullFare(table: FareTable, kilometres: Double): Int =
        table.slabs.firstOrNull { kilometres <= it.upToKm }?.fare ?: table.maxFare

    /** Fare in whole rupees; with [useSmartCardDiscount] the card discount is taken off and the result rounded to the rupee. */
    fun fare(table: FareTable, kilometres: Double, useSmartCardDiscount: Boolean): Int {
        val full = fullFare(table, kilometres)
        return if (useSmartCardDiscount) (full * (100 - table.smartCardDiscountPercent) / 100.0).roundToInt() else full
    }
}

/** Fares that ship with the app (estimated 2026 structure). The bundled JSON repeats them and a test keeps them equal. */
object FareDefaults {
    val fallback = FareTable(
        slabs = listOf(
            FareSlab(2.0, 11), FareSlab(4.0, 21), FareSlab(6.0, 32), FareSlab(8.0, 42), FareSlab(10.0, 53),
            FareSlab(15.0, 63), FareSlab(20.0, 74), FareSlab(25.0, 84), FareSlab(30.0, 95),
        ),
        maxFare = 95,
        smartCardDiscountPercent = 5,
        label = "Estimate: the February 2025 slabs plus the 5% revision of February 2026. Not checked against BMRCL.",
    )
}
