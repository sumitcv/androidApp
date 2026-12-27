package com.local.nammametropulse.data

/** One station on one line, in running order. [offsetMinutes] is measured from that line's first terminal. */
internal data class RawStop(
    val code: String,
    val name: String,
    val latitude: Double,
    val longitude: Double,
    val offsetMinutes: Double,
)

/**
 * Bundled, offline Namma Metro (BMRCL) station data for the Purple and Green lines.
 *
 * Positions and station codes: OpenStreetMap contributors (ODbL), station nodes downloaded on
 * 2026-11-30. The `code` values are BMRCL's own station codes as tagged in OpenStreetMap.
 * Goraguntepalya ("YPI") is a transit stop rather than a station node in OpenStreetMap, so its
 * stop node is used. Positions are within a few metres of the station building, not of the gate.
 *
 * offsetMinutes is the running time from the first terminal, averaged over both directions, from the bmrcl-gtfs dataset
 * (github.com/Vonter/bmrcl-gtfs, ODbL). BMRCL publishes times at the terminals only, so that dataset models the run
 * between stations and corrects it with measured trains. Expect an error of up to a couple of minutes.
 * The exact times of each direction are in the "trains" part of `assets/metro_data.json`.
 *
 * Purple Line order: Whitefield (Kadugodi) -> Challaghatta.   Green Line order: Madavara -> Silk Institute.
 * Majestic (KGWA) is the interchange and appears in both lists.
 */
internal object MetroNetworkData {
    val purpleStops: List<RawStop> = listOf(
        RawStop("WHTM", "Whitefield (Kadugodi)", 12.99574, 77.75795, 0.0),
        RawStop("UWVL", "Hopefarm Channasandra", 12.98730, 77.75388, 2.8),
        RawStop("KDGD", "Kadugodi Tree Park", 12.98565, 77.74701, 4.5),
        RawStop("ITPL", "Pattandur Agrahara", 12.98764, 77.73777, 6.6),
        RawStop("SSHP", "Sri Sathya Sai Hospital", 12.98119, 77.72754, 9.1),
        RawStop("VDHP", "Nallurhalli", 12.97664, 77.72488, 10.6),
        RawStop("KDNH", "Kundalahalli", 12.97759, 77.71556, 12.6),
        RawStop("VWIA", "Seetharampalya", 12.98086, 77.70879, 14.4),
        RawStop("DKIA", "Hoodi", 12.98880, 77.71133, 16.4),
        RawStop("GDCP", "Garudacharpalya", 12.99345, 77.70368, 19.1),
        RawStop("MDVP", "Singayyanapalya", 12.99654, 77.69272, 21.4),
        RawStop("KRAM", "KR Puram", 12.99990, 77.67767, 23.9),
        RawStop("JTPM", "Benniganahalli", 12.99652, 77.66846, 26.0),
        RawStop("BYPH", "Baiyappanahalli", 12.99076, 77.65236, 28.6),
        RawStop("SVRD", "SV Road", 12.98593, 77.64490, 30.6),
        RawStop("IDN", "Indiranagar", 12.97833, 77.63866, 33.7),
        RawStop("HLRU", "Halasuru", 12.97650, 77.62669, 36.2),
        RawStop("TTY", "Trinity", 12.97302, 77.61702, 38.4),
        RawStop("MAGR", "MG Road", 12.97553, 77.60679, 40.7),
        RawStop("CBPK", "Cubbon Park", 12.98096, 77.59758, 43.0),
        RawStop("VDSA", "Vidhana Soudha", 12.97874, 77.59164, 44.6),
        RawStop("VSWA", "Sir M. Visvesvaraya", 12.97452, 77.58422, 46.5),
        RawStop("KGWA", "Majestic (Nadaprabhu Kempegowda)", 12.97571, 77.57288, 49.0),
        RawStop("SRCS", "City Railway Station", 12.97588, 77.56538, 50.9),
        RawStop("MIRD", "Magadi Road", 12.97563, 77.55535, 53.0),
        RawStop("HSLI", "Hosahalli", 12.97429, 77.54562, 55.2),
        RawStop("VJN", "Vijayanagar", 12.97096, 77.53740, 57.2),
        RawStop("AGPP", "Attiguppe", 12.96189, 77.53358, 59.4),
        RawStop("DJNR", "Deepanjali Nagar", 12.95206, 77.53701, 61.6),
        RawStop("MYRD", "Mysuru Road", 12.94672, 77.53016, 63.6),
        RawStop("NYHM", "Nayandahalli", 12.94167, 77.52512, 65.3),
        RawStop("RRRN", "Rajarajeshwari Nagar", 12.93660, 77.51968, 67.2),
        RawStop("BGUC", "Jnanabharathi", 12.93542, 77.51218, 68.9),
        RawStop("PATG", "Pattanagere", 12.92430, 77.49828, 72.3),
        RawStop("MLSD", "Kengeri Bus Terminal", 12.91479, 77.48777, 75.2),
        RawStop("KGIT", "Kengeri", 12.90791, 77.47658, 77.8),
        RawStop("CLGA", "Challaghatta", 12.89735, 77.46129, 81.1),
    )

    val greenStops: List<RawStop> = listOf(
        RawStop("BIET", "Madavara", 13.05742, 77.47281, 0.0),
        RawStop("JIDL", "Chikkabidarakallu", 13.05236, 77.48792, 2.5),
        RawStop("MNJN", "Manjunathanagara", 13.05009, 77.49445, 4.1),
        RawStop("NGSA", "Nagasandra", 13.04795, 77.50014, 5.6),
        RawStop("DSH", "Dasarahalli", 13.04326, 77.51255, 8.1),
        RawStop("JLHL", "Jalahalli", 13.03941, 77.51974, 9.8),
        RawStop("PYID", "Peenya Industry", 13.03632, 77.52549, 11.4),
        RawStop("PEYA", "Peenya", 13.03302, 77.53320, 13.1),
        RawStop("YPI", "Goraguntepalya", 13.02825, 77.54119, 15.0),
        RawStop("YPM", "Yeshwantpur", 13.02327, 77.54988, 17.1),
        RawStop("SSFY", "Sandal Soap Factory", 13.01465, 77.55398, 19.0),
        RawStop("MHLI", "Mahalakshmi", 13.00805, 77.54881, 20.8),
        RawStop("RJNR", "Rajajinagar", 13.00052, 77.54966, 22.5),
        RawStop("KVPR", "Mahakavi Kuvempu Road", 12.99853, 77.55690, 24.2),
        RawStop("SPRU", "Srirampura", 12.99653, 77.56320, 25.7),
        RawStop("SPGD", "Mantri Square Sampige Road", 12.99046, 77.57073, 27.7),
        RawStop("KGWA", "Majestic (Nadaprabhu Kempegowda)", 12.97571, 77.57288, 30.4),
        RawStop("CKPE", "Chickpete", 12.96690, 77.57456, 32.4),
        RawStop("KRMT", "KR Market", 12.96088, 77.57466, 33.9),
        RawStop("NLC", "National College", 12.95053, 77.57369, 36.0),
        RawStop("LBGH", "Lalbagh", 12.94653, 77.58002, 37.6),
        RawStop("SECE", "South End Circle", 12.93826, 77.58006, 39.4),
        RawStop("JYN", "Jayanagar", 12.92951, 77.58014, 41.3),
        RawStop("RVR", "RV Road", 12.92158, 77.58020, 43.1),
        RawStop("BSNK", "Banashankari", 12.91522, 77.57360, 45.8),
        RawStop("JPN", "JP Nagar", 12.90747, 77.57313, 47.5),
        RawStop("PUTH", "Yelachenahalli", 12.89605, 77.57012, 49.7),
        RawStop("APRC", "Konanakunte Cross", 12.88897, 77.56267, 51.8),
        RawStop("KLPK", "Doddakallasandra", 12.88464, 77.55275, 53.9),
        RawStop("VJRH", "Vajarahalli", 12.87744, 77.54474, 56.0),
        RawStop("TGTP", "Thalaghattapura", 12.87141, 77.53840, 57.9),
        RawStop("APTS", "Silk Institute", 12.86173, 77.52995, 60.0),
    )
}
