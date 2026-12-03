package com.local.rfsignalmonitor.domain

import kotlin.math.roundToInt

enum class SignalGrade { GOOD, FAIR, POOR, UNKNOWN }

/** Pure helpers (no Android types) so they are unit-testable. */
object SignalMath {

    // ---- quality thresholds (same for LTE RSRP and NR SS-RSRP; SINR likewise) ----------------

    const val RSRP_GOOD_DBM = -90
    const val RSRP_FAIR_DBM = -105
    const val SINR_GOOD_DB = 13
    const val SINR_FAIR_DB = 0

    fun gradeRsrp(rsrpDbm: Int?): SignalGrade = when {
        rsrpDbm == null -> SignalGrade.UNKNOWN
        rsrpDbm >= RSRP_GOOD_DBM -> SignalGrade.GOOD
        rsrpDbm >= RSRP_FAIR_DBM -> SignalGrade.FAIR
        else -> SignalGrade.POOR
    }

    fun gradeSinr(sinrDb: Int?): SignalGrade = when {
        sinrDb == null -> SignalGrade.UNKNOWN
        sinrDb >= SINR_GOOD_DB -> SignalGrade.GOOD
        sinrDb >= SINR_FAIR_DB -> SignalGrade.FAIR
        else -> SignalGrade.POOR
    }

    /** 3G RSCP / 2G RSSI: ≥ -85 good, ≥ -100 fair. */
    fun gradeLegacySignal(dbm: Int?): SignalGrade = when {
        dbm == null -> SignalGrade.UNKNOWN
        dbm >= -85 -> SignalGrade.GOOD
        dbm >= -100 -> SignalGrade.FAIR
        else -> SignalGrade.POOR
    }

    /** 3G Ec/No: ≥ -10 good, ≥ -15 fair. */
    fun gradeEcNo(db: Int?): SignalGrade = when {
        db == null -> SignalGrade.UNKNOWN
        db >= -10 -> SignalGrade.GOOD
        db >= -15 -> SignalGrade.FAIR
        else -> SignalGrade.POOR
    }

    // ---- timing advance → distance --------------------------------------------------------------

    /** LTE: TA is counted in 16·Ts steps; one step ≈ 78.12 m of one-way distance. */
    const val LTE_METERS_PER_TA_STEP = 78.12

    fun lteTimingAdvanceToMeters(timingAdvance: Int): Int? =
        if (timingAdvance in 0..1282) (timingAdvance * LTE_METERS_PER_TA_STEP).roundToInt() else null

    /** NR: TA reported as round-trip time in microseconds → one-way distance = t · c / 2. */
    fun nrTimingAdvanceMicrosToMeters(micros: Int): Int? =
        if (micros >= 0) (micros * 299.792458 / 2.0).roundToInt() else null

    // ---- LTE EARFCN → band (downlink ranges, 3GPP TS 36.101) ------------------------------------

    private data class EarfcnRange(val band: Int, val first: Int, val last: Int)

    private val LTE_DOWNLINK_RANGES = listOf(
        EarfcnRange(1, 0, 599), EarfcnRange(2, 600, 1199), EarfcnRange(3, 1200, 1949),
        EarfcnRange(4, 1950, 2399), EarfcnRange(5, 2400, 2649), EarfcnRange(7, 2750, 3449),
        EarfcnRange(8, 3450, 3799), EarfcnRange(12, 5010, 5179), EarfcnRange(13, 5180, 5279),
        EarfcnRange(14, 5280, 5379), EarfcnRange(17, 5730, 5849), EarfcnRange(18, 5850, 5999),
        EarfcnRange(19, 6000, 6149), EarfcnRange(20, 6150, 6449), EarfcnRange(25, 8040, 8689),
        EarfcnRange(26, 8690, 9039), EarfcnRange(28, 9210, 9659), EarfcnRange(29, 9660, 9769),
        EarfcnRange(30, 9770, 9869), EarfcnRange(32, 9920, 10359), EarfcnRange(38, 37750, 38249),
        EarfcnRange(39, 38250, 38649), EarfcnRange(40, 38650, 39649), EarfcnRange(41, 39650, 41589),
        EarfcnRange(42, 41590, 43589), EarfcnRange(43, 43590, 45589), EarfcnRange(46, 46790, 54539),
        EarfcnRange(48, 55240, 56739), EarfcnRange(66, 66436, 67335), EarfcnRange(71, 68586, 68935),
    )

    fun lteBandFromEarfcn(earfcn: Int?): Int? =
        earfcn?.let { value -> LTE_DOWNLINK_RANGES.firstOrNull { value in it.first..it.last }?.band }

    // ---- NR-ARFCN → frequency → band (3GPP TS 38.104) -------------------------------------------

    fun nrArfcnToMhz(nrArfcn: Int): Double = when {
        nrArfcn < 600_000 -> 0.005 * nrArfcn
        nrArfcn < 2_016_667 -> 3000.0 + 0.015 * (nrArfcn - 600_000)
        else -> 24250.08 + 0.06 * (nrArfcn - 2_016_667)
    }

    private data class NRBandRange(val band: Int, val lowMhz: Double, val highMhz: Double)

    /** Ordered so that the band most common in India wins where ranges overlap (n78 before n77). */
    private val NR_DOWNLINK_RANGES = listOf(
        NRBandRange(78, 3300.0, 3800.0), NRBandRange(77, 3300.0, 4200.0), NRBandRange(28, 758.0, 803.0),
        NRBandRange(1, 2110.0, 2170.0), NRBandRange(3, 1805.0, 1880.0), NRBandRange(5, 869.0, 894.0),
        NRBandRange(8, 925.0, 960.0), NRBandRange(20, 791.0, 821.0), NRBandRange(71, 617.0, 652.0),
        NRBandRange(40, 2300.0, 2400.0), NRBandRange(38, 2570.0, 2620.0), NRBandRange(41, 2496.0, 2690.0),
        NRBandRange(7, 2620.0, 2690.0), NRBandRange(66, 2110.0, 2200.0), NRBandRange(79, 4400.0, 5000.0),
        NRBandRange(258, 24250.0, 27500.0), NRBandRange(261, 27500.0, 28350.0), NRBandRange(260, 37000.0, 40000.0),
    )

    fun nrBandFromArfcn(nrArfcn: Int?): Int? {
        val mhz = nrArfcn?.let(::nrArfcnToMhz) ?: return null
        return NR_DOWNLINK_RANGES.firstOrNull { mhz >= it.lowMhz && mhz <= it.highMhz }?.band
    }

    fun lteBandLabel(bands: IntArray?, earfcn: Int?): String? =
        bands?.firstOrNull { it > 0 }?.let { "B$it" } ?: lteBandFromEarfcn(earfcn)?.let { "B$it" }

    fun nrBandLabel(bands: IntArray?, nrArfcn: Int?): String? =
        bands?.firstOrNull { it > 0 }?.let { "n$it" } ?: nrBandFromArfcn(nrArfcn)?.let { "n$it" }

    // ---- ping statistics ------------------------------------------------------------------------

    fun pingStats(samples: List<PingSample>): PingStats {
        val ok = samples.mapNotNull { it.latencyMs }
        val jitter = if (ok.size >= 2) ok.zipWithNext { a, b -> kotlin.math.abs(b - a) }.average() else null
        return PingStats(
            lastMs = samples.lastOrNull()?.latencyMs,
            averageMs = ok.takeIf { it.isNotEmpty() }?.average(),
            minMs = ok.minOrNull(),
            maxMs = ok.maxOrNull(),
            jitterMs = jitter,
            lossPercent = if (samples.isEmpty()) 0.0 else (samples.size - ok.size) * 100.0 / samples.size,
            sampleCount = samples.size,
            method = samples.lastOrNull()?.method,
        )
    }
}
