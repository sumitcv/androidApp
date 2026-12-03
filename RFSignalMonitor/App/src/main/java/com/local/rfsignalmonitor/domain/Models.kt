package com.local.rfsignalmonitor.domain

/** Radio access technology the SIM is using right now (from TelephonyDisplayInfo + data network type). */
enum class NetworkMode(val label: String) {
    FIVE_G_SA("5G SA"),
    FIVE_G_NSA("5G NSA"),
    LTE_ADVANCED("4G LTE+"),
    LTE("4G LTE"),
    THREE_G("3G"),
    TWO_G("2G"),
    NO_SERVICE("No service"),
    UNKNOWN("Unknown"),
}

/** Serving LTE cell. Every value is null when the modem/OEM does not report it. */
data class LTEMetrics(
    val rsrpDbm: Int?,
    val rsrqDb: Int?,
    val sinrDb: Int?,
    val rssiDbm: Int?,
    val cqi: Int?,
    val timingAdvance: Int?,
    val bandwidthMhz: Double?,
    val earfcn: Int?,
    val band: String?,
    val pci: Int?,
    val tac: Int?,
    val cellId: Long?,
    val mcc: String?,
    val mnc: String?,
) {
    /** One-way distance to the tower estimated from LTE timing advance (1 TA step ≈ 78.12 m). */
    val towerDistanceMeters: Int? get() = timingAdvance?.let { SignalMath.lteTimingAdvanceToMeters(it) }
}

/** 5G NR cell (serving in SA, secondary/anchor-paired in NSA). */
data class NRMetrics(
    val ssRsrpDbm: Int?,
    val ssRsrqDb: Int?,
    val ssSinrDb: Int?,
    val csiRsrpDbm: Int?,
    val csiSinrDb: Int?,
    val cqi: Int?,
    val timingAdvanceMicros: Int?,
    val bandwidthMhz: Double?,
    val nrArfcn: Int?,
    val band: String?,
    val pci: Int?,
    val tac: Int?,
    val nci: Long?,
    val mcc: String?,
    val mnc: String?,
) {
    val towerDistanceMeters: Int? get() = timingAdvanceMicros?.let { SignalMath.nrTimingAdvanceMicrosToMeters(it) }
}

/** 3G (WCDMA) or 2G (GSM) cell, for SIMs that are not on LTE/NR (e.g. BSNL 3G). */
data class LegacyMetrics(
    val generation: String,
    /** RSCP for 3G, RSSI for 2G. */
    val signalDbm: Int?,
    /** Ec/No for 3G (Android 11+); null on 2G. */
    val ecNoDb: Int?,
    /** GSM bit error rate 0–7; null on 3G. */
    val bitErrorRate: Int?,
    /** UARFCN (3G) or ARFCN (2G). */
    val channel: Int?,
    /** PSC (3G) or BSIC (2G). */
    val code: Int?,
    val lac: Int?,
    val cid: Int?,
    val mcc: String?,
    val mnc: String?,
)

/** Live snapshot for one SIM slot. */
data class SimSnapshot(
    val slotIndex: Int,
    val subscriptionId: Int,
    val carrierName: String,
    val mode: NetworkMode,
    val isInService: Boolean,
    val lte: LTEMetrics?,
    val nr: NRMetrics?,
    val legacy: LegacyMetrics? = null,
    /** All component-carrier bandwidths the network reports (LTE CA + NR), in MHz. */
    val carrierBandwidthsMhz: List<Double>,
    /** Low-level values some OEM HALs expose in SignalStrength.toString(), e.g. "BER" → "0". */
    val oemDiagnostics: Map<String, String>,
    val timestampMillis: Long,
) {
    /** The value shown on the main gauges: NR when 5G is active and reported, otherwise LTE. */
    val primaryRsrp: Int? get() = if (mode.isFiveG() && nr?.ssRsrpDbm != null) nr.ssRsrpDbm else lte?.rsrpDbm ?: nr?.ssRsrpDbm
    val primarySinr: Int? get() = if (mode.isFiveG() && nr?.ssSinrDb != null) nr.ssSinrDb else lte?.sinrDb ?: nr?.ssSinrDb
    val servingPci: Int? get() = if (mode == NetworkMode.FIVE_G_SA) nr?.pci else lte?.pci ?: nr?.pci ?: legacy?.code
    /** True when only a 3G/2G cell is known, so the gauges show RSCP/RSSI and Ec/No instead. */
    val isLegacyOnly: Boolean get() = lte == null && nr == null && legacy != null
}

fun NetworkMode.isFiveG(): Boolean = this == NetworkMode.FIVE_G_SA || this == NetworkMode.FIVE_G_NSA

/** One point of the 60-second graph. */
data class SignalSample(val timestampMillis: Long, val rsrpDbm: Int?, val sinrDb: Int?)

enum class PingMethod { ICMP, TCP }

data class PingSample(val timestampMillis: Long, val latencyMs: Double?, val method: PingMethod)

data class PingStats(
    val lastMs: Double?,
    val averageMs: Double?,
    val minMs: Double?,
    val maxMs: Double?,
    /** Mean absolute difference between consecutive successful samples. */
    val jitterMs: Double?,
    val lossPercent: Double,
    val sampleCount: Int,
    val method: PingMethod?,
)

/** Result of a Smart Network Refresh: what the SIM looked like before and after. */
data class RefreshLogEntry(
    val timestampMillis: Long,
    val slotIndex: Int,
    val beforePci: Int?,
    val afterPci: Int?,
    val beforeRsrp: Int?,
    val afterRsrp: Int?,
    val beforeSinr: Int?,
    val afterSinr: Int?,
    val beforeMode: NetworkMode,
    val afterMode: NetworkMode,
) {
    val didChangeCell: Boolean get() = beforePci != null && afterPci != null && beforePci != afterPci
    val rsrpDelta: Int? get() = if (beforeRsrp != null && afterRsrp != null) afterRsrp - beforeRsrp else null
    val sinrDelta: Int? get() = if (beforeSinr != null && afterSinr != null) afterSinr - beforeSinr else null
}

/** What happened when we tried to open the hidden radio menu. */
sealed interface RadioMenuResult {
    data class Opened(val via: String) : RadioMenuResult
    /** Nothing could be opened directly; the dialer was opened with the code for the user to confirm. */
    data object DialerCodeOpened : RadioMenuResult
    data object NotAvailable : RadioMenuResult
}
