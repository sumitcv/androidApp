package com.local.rfsignalmonitor.data

import android.os.Build
import android.telephony.CellIdentityNr
import android.telephony.CellInfo
import android.telephony.CellInfoGsm
import android.telephony.CellInfoLte
import android.telephony.CellInfoNr
import android.telephony.CellInfoWcdma
import android.telephony.CellSignalStrengthGsm
import android.telephony.CellSignalStrengthWcdma
import com.local.rfsignalmonitor.domain.LegacyMetrics
import android.telephony.CellSignalStrengthLte
import android.telephony.CellSignalStrengthNr
import android.telephony.ServiceState
import android.telephony.SignalStrength
import android.telephony.TelephonyDisplayInfo
import android.telephony.TelephonyManager
import com.local.rfsignalmonitor.domain.LTEMetrics
import com.local.rfsignalmonitor.domain.NRMetrics
import com.local.rfsignalmonitor.domain.NetworkMode
import com.local.rfsignalmonitor.domain.SignalMath
import com.local.rfsignalmonitor.domain.SimSnapshot

/** Everything the radio callbacks/polls have told us about one SIM. */
data class RawSimState(
    val slotIndex: Int,
    val subscriptionId: Int,
    val carrierName: String,
    val simMcc: String?,
    val simMnc: String?,
    val cellInfos: List<CellInfo> = emptyList(),
    val signalStrength: SignalStrength? = null,
    val displayInfo: TelephonyDisplayInfo? = null,
    val serviceState: ServiceState? = null,
    val dataNetworkType: Int = TelephonyManager.NETWORK_TYPE_UNKNOWN,
)

/** Turns raw Android telephony objects into the app's domain model. */
object CellInfoParser {

    private const val UNAVAILABLE = CellInfo.UNAVAILABLE
    private const val UNAVAILABLE_LONG = CellInfo.UNAVAILABLE_LONG

    // TelephonyDisplayInfo override types (literal values so they also work on API 30).
    private const val OVERRIDE_LTE_CA = 1
    private const val OVERRIDE_LTE_ADVANCED_PRO = 2
    private const val OVERRIDE_NR_NSA = 3
    private const val OVERRIDE_NR_NSA_MMWAVE = 4
    private const val OVERRIDE_NR_ADVANCED = 5

    fun toSnapshot(raw: RawSimState, nowMillis: Long): SimSnapshot {
        val mode = detectMode(raw)
        val lteCell = pickCell<CellInfoLte>(raw)
        val nrCell = pickCell<CellInfoNr>(raw)

        // Live signal values come from SignalStrength (always per-SIM); CellInfo fills identity + gaps.
        val lteSignal = raw.signalStrength?.getCellSignalStrengths(CellSignalStrengthLte::class.java)?.firstOrNull()
            ?: lteCell?.cellSignalStrength
        val nrSignal = raw.signalStrength?.getCellSignalStrengths(CellSignalStrengthNr::class.java)?.firstOrNull()
            ?: nrCell?.cellSignalStrength as? CellSignalStrengthNr

        val bandwidths = raw.serviceState?.cellBandwidths
            ?.filter { it > 0 && it != UNAVAILABLE }
            ?.map { it / 1000.0 }
            .orEmpty()

        val lte = if (lteCell != null || lteSignal.hasLteValues()) buildLte(lteCell, lteSignal) else null
        val nr = if (nrCell != null || nrSignal.hasNrValues()) buildNr(nrCell, nrSignal, bandwidths, lte) else null
        val legacy = if (lte == null && nr == null) buildLegacy(raw) else null

        return SimSnapshot(
            slotIndex = raw.slotIndex,
            subscriptionId = raw.subscriptionId,
            carrierName = raw.carrierName,
            mode = mode,
            isInService = raw.serviceState?.state == ServiceState.STATE_IN_SERVICE,
            lte = lte,
            nr = nr,
            legacy = legacy,
            carrierBandwidthsMhz = bandwidths,
            oemDiagnostics = OEMDiagnosticsParser.parse(raw.signalStrength),
            timestampMillis = nowMillis,
        )
    }

    fun detectMode(raw: RawSimState): NetworkMode {
        val serviceState = raw.serviceState
        if (serviceState != null && serviceState.state != ServiceState.STATE_IN_SERVICE &&
            raw.dataNetworkType == TelephonyManager.NETWORK_TYPE_UNKNOWN
        ) {
            return NetworkMode.NO_SERVICE
        }
        val networkType = raw.displayInfo?.networkType ?: raw.dataNetworkType
        val override = raw.displayInfo?.overrideNetworkType ?: 0
        return when {
            networkType == TelephonyManager.NETWORK_TYPE_NR -> NetworkMode.FIVE_G_SA
            override == OVERRIDE_NR_NSA || override == OVERRIDE_NR_NSA_MMWAVE || override == OVERRIDE_NR_ADVANCED -> NetworkMode.FIVE_G_NSA
            override == OVERRIDE_LTE_CA || override == OVERRIDE_LTE_ADVANCED_PRO -> NetworkMode.LTE_ADVANCED
            networkType == TelephonyManager.NETWORK_TYPE_LTE || networkType == TelephonyManager.NETWORK_TYPE_IWLAN -> NetworkMode.LTE
            networkType in THREE_G_TYPES -> NetworkMode.THREE_G
            networkType in TWO_G_TYPES -> NetworkMode.TWO_G
            serviceState?.state == ServiceState.STATE_IN_SERVICE -> NetworkMode.UNKNOWN
            else -> NetworkMode.NO_SERVICE
        }
    }

    /**
     * Picks this SIM's cell: the registered cell whose PLMN matches the SIM, else any registered cell,
     * else (for NR in NSA, where the NR leg is often reported unregistered) the strongest of that type.
     */
    private inline fun <reified T : CellInfo> pickCell(raw: RawSimState): T? {
        val cells = raw.cellInfos.filterIsInstance<T>()
        val registered = cells.filter { it.isRegistered }
        return registered.firstOrNull { plmnMatches(it, raw) } ?: registered.firstOrNull() ?: cells.firstOrNull()
    }

    private fun plmnMatches(cell: CellInfo, raw: RawSimState): Boolean {
        val identity = cell.cellIdentity
        val mcc = identity.mccStringCompat()
        val mnc = identity.mncStringCompat()
        return mcc != null && mcc == raw.simMcc && mnc == raw.simMnc
    }

    private fun buildLte(cell: CellInfoLte?, signal: CellSignalStrengthLte?): LTEMetrics {
        val identity = cell?.cellIdentity
        val earfcn = identity?.earfcn?.valid()
        return LTEMetrics(
            rsrpDbm = signal?.rsrp?.valid(),
            rsrqDb = signal?.rsrq?.valid(),
            sinrDb = signal?.rssnr?.valid(),
            rssiDbm = signal?.rssi?.valid(),
            cqi = signal?.cqi?.valid(),
            timingAdvance = signal?.timingAdvance?.valid(),
            bandwidthMhz = identity?.bandwidth?.valid()?.let { it / 1000.0 },
            earfcn = earfcn,
            band = SignalMath.lteBandLabel(identity?.bands, earfcn),
            pci = identity?.pci?.valid(),
            tac = identity?.tac?.valid(),
            cellId = identity?.ci?.valid()?.toLong(),
            mcc = identity?.mccString,
            mnc = identity?.mncString,
        )
    }

    private fun buildNr(cell: CellInfoNr?, signal: CellSignalStrengthNr?, bandwidthsMhz: List<Double>, lte: LTEMetrics?): NRMetrics {
        val identity = cell?.cellIdentity as? CellIdentityNr
        val nrArfcn = identity?.nrarfcn?.valid()
        val cqi = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            signal?.csiCqiReport?.firstOrNull { it in 0..15 }
        } else {
            null
        }
        val timingAdvanceMicros = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            signal?.timingAdvanceMicros?.valid()
        } else {
            null
        }
        // NR carriers are wider than LTE's 20 MHz maximum, so anything above that belongs to NR.
        val nrBandwidth = bandwidthsMhz.filter { it > 20.0 }.maxOrNull()
            ?: bandwidthsMhz.takeIf { lte == null }?.maxOrNull()
        return NRMetrics(
            ssRsrpDbm = signal?.ssRsrp?.valid(),
            ssRsrqDb = signal?.ssRsrq?.valid(),
            ssSinrDb = signal?.ssSinr?.valid(),
            csiRsrpDbm = signal?.csiRsrp?.valid(),
            csiSinrDb = signal?.csiSinr?.valid(),
            cqi = cqi,
            timingAdvanceMicros = timingAdvanceMicros,
            bandwidthMhz = nrBandwidth,
            nrArfcn = nrArfcn,
            band = SignalMath.nrBandLabel(identity?.bands, nrArfcn),
            pci = identity?.pci?.valid(),
            tac = identity?.tac?.valid(),
            nci = identity?.nci?.takeIf { it != UNAVAILABLE_LONG },
            mcc = identity?.mccString,
            mnc = identity?.mncString,
        )
    }

    /** 3G first, then 2G: signal from SignalStrength (per SIM), identity from CellInfo. */
    private fun buildLegacy(raw: RawSimState): LegacyMetrics? {
        val wcdmaCell = pickCell<CellInfoWcdma>(raw)
        val wcdmaSignal = raw.signalStrength?.getCellSignalStrengths(CellSignalStrengthWcdma::class.java)?.firstOrNull()
            ?: wcdmaCell?.cellSignalStrength
        if (wcdmaCell != null || (wcdmaSignal != null && wcdmaSignal.dbm != UNAVAILABLE)) {
            val identity = wcdmaCell?.cellIdentity
            return LegacyMetrics(
                generation = "3G WCDMA",
                signalDbm = wcdmaSignal?.dbm?.valid(),
                ecNoDb = wcdmaSignal?.ecNo?.valid(),
                bitErrorRate = null,
                channel = identity?.uarfcn?.valid(),
                code = identity?.psc?.valid(),
                lac = identity?.lac?.valid(),
                cid = identity?.cid?.valid(),
                mcc = identity?.mccString,
                mnc = identity?.mncString,
            )
        }
        val gsmCell = pickCell<CellInfoGsm>(raw)
        val gsmSignal = raw.signalStrength?.getCellSignalStrengths(CellSignalStrengthGsm::class.java)?.firstOrNull()
            ?: gsmCell?.cellSignalStrength
        if (gsmCell != null || (gsmSignal != null && gsmSignal.dbm != UNAVAILABLE)) {
            val identity = gsmCell?.cellIdentity
            return LegacyMetrics(
                generation = "2G GSM",
                signalDbm = gsmSignal?.dbm?.valid(),
                ecNoDb = null,
                bitErrorRate = gsmSignal?.bitErrorRate?.takeIf { it in 0..7 },
                channel = identity?.arfcn?.valid(),
                code = identity?.bsic?.valid(),
                lac = identity?.lac?.valid(),
                cid = identity?.cid?.valid(),
                mcc = identity?.mccString,
                mnc = identity?.mncString,
            )
        }
        return null
    }

    private fun CellSignalStrengthLte?.hasLteValues(): Boolean = this != null && rsrp != UNAVAILABLE

    private fun CellSignalStrengthNr?.hasNrValues(): Boolean = this != null && ssRsrp != UNAVAILABLE

    private fun Int.valid(): Int? = takeIf { it != UNAVAILABLE }

    private fun android.telephony.CellIdentity.mccStringCompat(): String? = when (this) {
        is android.telephony.CellIdentityLte -> mccString
        is CellIdentityNr -> mccString
        is android.telephony.CellIdentityGsm -> mccString
        is android.telephony.CellIdentityWcdma -> mccString
        else -> null
    }

    private fun android.telephony.CellIdentity.mncStringCompat(): String? = when (this) {
        is android.telephony.CellIdentityLte -> mncString
        is CellIdentityNr -> mncString
        is android.telephony.CellIdentityGsm -> mncString
        is android.telephony.CellIdentityWcdma -> mncString
        else -> null
    }

    private val THREE_G_TYPES = setOf(
        TelephonyManager.NETWORK_TYPE_UMTS, TelephonyManager.NETWORK_TYPE_HSDPA, TelephonyManager.NETWORK_TYPE_HSUPA,
        TelephonyManager.NETWORK_TYPE_HSPA, TelephonyManager.NETWORK_TYPE_HSPAP, TelephonyManager.NETWORK_TYPE_EVDO_0,
        TelephonyManager.NETWORK_TYPE_EVDO_A, TelephonyManager.NETWORK_TYPE_EVDO_B, TelephonyManager.NETWORK_TYPE_TD_SCDMA,
    )

    private val TWO_G_TYPES = setOf(
        TelephonyManager.NETWORK_TYPE_GPRS, TelephonyManager.NETWORK_TYPE_EDGE, TelephonyManager.NETWORK_TYPE_CDMA,
        TelephonyManager.NETWORK_TYPE_1xRTT, TelephonyManager.NETWORK_TYPE_GSM,
    )
}

/**
 * Some OEM radio HALs put extra fields (BER, BLER, AGC, MCS …) into SignalStrength.toString().
 * Android has no public API for them, so we only show what the string actually contains.
 */
object OEMDiagnosticsParser {

    private val KEY_VALUE = Regex("""(?i)\b(m?(?:bit_?error_?rate|ber|bler|fer|rx_?agc|tx_?agc|agc|mcs|rx_?power|tx_?power)\w*)\s*[=:]\s*(-?\d+(?:\.\d+)?)""")
    private val INVALID_VALUES = setOf("2147483647", "-2147483648", "99")

    fun parse(signalStrength: SignalStrength?): Map<String, String> {
        if (signalStrength == null) return emptyMap()
        val found = linkedMapOf<String, String>()
        // GSM bit-error-rate is public (API 29) when a GSM leg is present.
        signalStrength.getCellSignalStrengths(CellSignalStrengthGsm::class.java).firstOrNull()?.bitErrorRate
            ?.takeIf { it in 0..7 }?.let { found["GSM BER (0–7)"] = it.toString() }
        val text = buildString {
            append(signalStrength.toString())
            signalStrength.cellSignalStrengths.forEach { append(' ').append(it.toString()) }
        }
        KEY_VALUE.findAll(text).forEach { match ->
            val raw = match.groupValues[1]
            // Strip Java field prefix "mBler" → "Bler", but keep real names like "mcs".
            val key = if (raw.length > 1 && raw[0] == 'm' && raw[1].isUpperCase()) raw.substring(1) else raw
            val value = match.groupValues[2]
            if (value !in INVALID_VALUES && key.isNotBlank()) found.putIfAbsent(key.uppercase(), value)
        }
        return found
    }
}
