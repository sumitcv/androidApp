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
 * offsetMinutes is an ESTIMATE: straight-line distance between consecutive stations x 1.10,
 * at 0.75 km/min cruising speed, plus 0.5 min stopping time per station, rounded to 0.5 min.
 * It gives about 77.5 min end to end on the Purple Line and 62 min on the Green Line.
 * Replace these numbers with BMRCL's published running times if you have them.
 *
 * Purple Line order: Whitefield (Kadugodi) -> Challaghatta.   Green Line order: Madavara -> Silk Institute.
 * Majestic (KGWA) is the interchange and appears in both lists.
 */
internal object MetroNetworkData {
    val purpleStops: List<RawStop> = listOf(
        RawStop("WHTM", "Whitefield (Kadugodi)", 12.99574, 77.75795, 0.0),
        RawStop("UWVL", "Hopefarm Channasandra", 12.98730, 77.75388, 2.0),
        RawStop("KDGD", "Kadugodi Tree Park", 12.98565, 77.74701, 3.5),
        RawStop("ITPL", "Pattandur Agrahara", 12.98764, 77.73777, 5.5),
        RawStop("SSHP", "Sri Sathya Sai Hospital", 12.98119, 77.72754, 8.0),
        RawStop("VDHP", "Nallurhalli", 12.97664, 77.72488, 9.5),
        RawStop("KDNH", "Kundalahalli", 12.97759, 77.71556, 11.5),
        RawStop("VWIA", "Seetharampalya", 12.98086, 77.70879, 13.0),
        RawStop("DKIA", "Hoodi", 12.98880, 77.71133, 15.0),
        RawStop("GDCP", "Garudacharpalya", 12.99345, 77.70368, 17.0),
        RawStop("MDVP", "Singayyanapalya", 12.99654, 77.69272, 19.0),
        RawStop("KRAM", "KR Puram", 12.99990, 77.67767, 22.0),
        RawStop("JTPM", "Benniganahalli", 12.99652, 77.66846, 24.5),
        RawStop("BYPH", "Baiyappanahalli", 12.99076, 77.65236, 27.5),
        RawStop("SVRD", "SV Road", 12.98593, 77.64490, 29.5),
        RawStop("IDN", "Indiranagar", 12.97833, 77.63866, 31.5),
        RawStop("HLRU", "Halasuru", 12.97650, 77.62669, 34.0),
        RawStop("TTY", "Trinity", 12.97302, 77.61702, 36.0),
        RawStop("MAGR", "MG Road", 12.97553, 77.60679, 38.0),
        RawStop("CBPK", "Cubbon Park", 12.98096, 77.59758, 40.5),
        RawStop("VDSA", "Vidhana Soudha", 12.97874, 77.59164, 42.0),
        RawStop("VSWA", "Sir M. Visvesvaraya", 12.97452, 77.58422, 44.0),
        RawStop("KGWA", "Majestic (Nadaprabhu Kempegowda)", 12.97571, 77.57288, 46.0),
        RawStop("SRCS", "City Railway Station", 12.97588, 77.56538, 48.0),
        RawStop("MIRD", "Magadi Road", 12.97563, 77.55535, 50.0),
        RawStop("HSLI", "Hosahalli", 12.97429, 77.54562, 52.0),
        RawStop("VJN", "Vijayanagar", 12.97096, 77.53740, 54.0),
        RawStop("AGPP", "Attiguppe", 12.96189, 77.53358, 56.0),
        RawStop("DJNR", "Deepanjali Nagar", 12.95206, 77.53701, 58.0),
        RawStop("MYRD", "Mysuru Road", 12.94672, 77.53016, 60.0),
        RawStop("NYHM", "Nayandahalli", 12.94167, 77.52512, 61.5),
        RawStop("RRRN", "Rajarajeshwari Nagar", 12.93660, 77.51968, 63.5),
        RawStop("BGUC", "Jnanabharathi", 12.93542, 77.51218, 65.0),
        RawStop("PATG", "Pattanagere", 12.92430, 77.49828, 68.5),
        RawStop("MLSD", "Kengeri Bus Terminal", 12.91479, 77.48777, 71.5),
        RawStop("KGIT", "Kengeri", 12.90791, 77.47658, 74.0),
        RawStop("CLGA", "Challaghatta", 12.89735, 77.46129, 77.5),
    )

    val greenStops: List<RawStop> = listOf(
        RawStop("BIET", "Madavara", 13.05742, 77.47281, 0.0),
        RawStop("JIDL", "Chikkabidarakallu", 13.05236, 77.48792, 3.0),
        RawStop("MNJN", "Manjunathanagara", 13.05009, 77.49445, 4.5),
        RawStop("NGSA", "Nagasandra", 13.04795, 77.50014, 6.0),
        RawStop("DSH", "Dasarahalli", 13.04326, 77.51255, 8.5),
        RawStop("JLHL", "Jalahalli", 13.03941, 77.51974, 10.5),
        RawStop("PYID", "Peenya Industry", 13.03632, 77.52549, 12.0),
        RawStop("PEYA", "Peenya", 13.03302, 77.53320, 14.0),
        RawStop("YPI", "Goraguntepalya", 13.02825, 77.54119, 16.0),
        RawStop("YPM", "Yeshwantpur", 13.02327, 77.54988, 18.0),
        RawStop("SSFY", "Sandal Soap Factory", 13.01465, 77.55398, 20.0),
        RawStop("MHLI", "Mahalakshmi", 13.00805, 77.54881, 22.0),
        RawStop("RJNR", "Rajajinagar", 13.00052, 77.54966, 23.5),
        RawStop("KVPR", "Mahakavi Kuvempu Road", 12.99853, 77.55690, 25.5),
        RawStop("SPRU", "Srirampura", 12.99653, 77.56320, 27.0),
        RawStop("SPGD", "Mantri Square Sampige Road", 12.99046, 77.57073, 29.0),
        RawStop("KGWA", "Majestic (Nadaprabhu Kempegowda)", 12.97571, 77.57288, 32.0),
        RawStop("CKPE", "Chickpete", 12.96690, 77.57456, 34.0),
        RawStop("KRMT", "KR Market", 12.96088, 77.57466, 35.5),
        RawStop("NLC", "National College", 12.95053, 77.57369, 37.5),
        RawStop("LBGH", "Lalbagh", 12.94653, 77.58002, 39.0),
        RawStop("SECE", "South End Circle", 12.93826, 77.58006, 41.0),
        RawStop("JYN", "Jayanagar", 12.92951, 77.58014, 43.0),
        RawStop("RVR", "RV Road", 12.92158, 77.58020, 45.0),
        RawStop("BSNK", "Banashankari", 12.91522, 77.57360, 47.0),
        RawStop("JPN", "JP Nagar", 12.90747, 77.57313, 48.5),
        RawStop("PUTH", "Yelachenahalli", 12.89605, 77.57012, 51.0),
        RawStop("APRC", "Konanakunte Cross", 12.88897, 77.56267, 53.0),
        RawStop("KLPK", "Doddakallasandra", 12.88464, 77.55275, 55.5),
        RawStop("VJRH", "Vajarahalli", 12.87744, 77.54474, 57.5),
        RawStop("TGTP", "Thalaghattapura", 12.87141, 77.53840, 59.5),
        RawStop("APTS", "Silk Institute", 12.86173, 77.52995, 62.0),
    )
}
