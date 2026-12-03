package com.local.nammametropulse.domain

/** Commuter-reported crowd level of a station's parking. */
enum class ParkingCrowd(val label: String) {
    AVAILABLE("Available"),
    FILLING_FAST("Filling Fast"),
    FULL("Full"),
}

enum class ParkingAvailability { HAS_PARKING, NO_PARKING, UNKNOWN }

/**
 * Parking facts for one station. `null` means "not known", which is different from "no": most stations are not
 * verified, and the screen says so instead of guessing.
 */
data class ParkingInfo(
    val stationCode: String,
    val twoWheeler: Boolean?,
    val fourWheeler: Boolean?,
    val note: String,
) {
    val availability: ParkingAvailability
        get() = when {
            twoWheeler == true || fourWheeler == true -> ParkingAvailability.HAS_PARKING
            twoWheeler == false && fourWheeler == false -> ParkingAvailability.NO_PARKING
            else -> ParkingAvailability.UNKNOWN
        }

    companion object {
        fun unknown(stationCode: String) = ParkingInfo(stationCode, null, null, "Parking not verified. Check at the station.")
    }
}

/** Parking info plus the latest commuter-reported crowd status. */
data class ParkingEntry(
    val info: ParkingInfo,
    val crowd: ParkingCrowd?,
    val crowdUpdatedMillis: Long?,
    /** True when the commuter edited the facts on this phone. */
    val isEdited: Boolean,
)

/**
 * The few facts found in press reports and BMRCL documents. Every other station starts as "not verified". These are
 * older snapshots, so the notes say to check on site; a data sync or the commuter can correct them.
 */
object ParkingDefaults {
    val seed: List<ParkingInfo> = listOf(
        ParkingInfo("IDN", twoWheeler = true, fourWheeler = false, note = "Two-wheelers only, up to about 155 (older BMRCL tender report). Check on site."),
        ParkingInfo("KGWA", twoWheeler = true, fourWheeler = true, note = "About 500 two-wheelers and 82 cars (older tender report). Check on site."),
        ParkingInfo("HSLI", twoWheeler = null, fourWheeler = false, note = "No four-wheeler parking reported."),
        ParkingInfo("AGPP", twoWheeler = null, fourWheeler = true, note = "Car parking reported. Check on site."),
    )

    fun forStation(code: String, overrides: Map<String, ParkingInfo>, remote: Map<String, ParkingInfo>): Pair<ParkingInfo, Boolean> {
        overrides[code]?.let { return it to true }
        remote[code]?.let { return it to false }
        seed.firstOrNull { it.stationCode == code }?.let { return it to false }
        return ParkingInfo.unknown(code) to false
    }
}
