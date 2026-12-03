package com.local.nammametropulse.data

import com.local.nammametropulse.domain.MapStop

/**
 * Yellow Line (RV Road to Bommasandra) stops, for the offline map only. The route and timetable engines cover the
 * Purple and Green lines.
 *
 * Positions: OpenStreetMap contributors (ODbL), station nodes downloaded on 2026-12-01. The first stop uses the name
 * "RV Road" so the map draws it as the Green Line interchange. Jayadeva Hospital is also where the Pink Line will
 * cross, which the map does not show.
 */
internal object YellowLineData {
    val stops: List<MapStop> = listOf(
        MapStop("RV Road", 12.92158, 77.58020),
        MapStop("Ragigudda", 12.91708, 77.58830),
        MapStop("Jayadeva Hospital", 12.91673, 77.59997),
        MapStop("BTM Layout", 12.91659, 77.60812),
        MapStop("Central Silk Board", 12.91658, 77.62057),
        MapStop("Bommanahalli", 12.91062, 77.62648),
        MapStop("Hongasandra", 12.90170, 77.63199),
        MapStop("Kudlu Gate", 12.88993, 77.63922),
        MapStop("Singasandra", 12.88082, 77.64485),
        MapStop("Hosa Road", 12.87075, 77.65245),
        MapStop("Beratena Agrahara", 12.86388, 77.65790),
        MapStop("Electronic City", 12.85651, 77.66352),
        MapStop("Infosys Foundation Konappana Agrahara", 12.84644, 77.67119),
        MapStop("Huskur Road", 12.83916, 77.67737),
        MapStop("Biocon Hebbagodi", 12.82903, 77.68137),
        MapStop("Delta Electronics Bommasandra", 12.81939, 77.68835),
    )
}
