package com.local.nammametropulse.data

import com.local.nammametropulse.domain.LineSpec
import com.local.nammametropulse.domain.LineStop
import com.local.nammametropulse.domain.MetroLine
import com.local.nammametropulse.domain.MetroNetwork
import com.local.nammametropulse.domain.MetroStation
import com.local.nammametropulse.domain.StationRepository

/** Builds the [MetroNetwork] from the bundled lists. Interchanges are merged by BMRCL station code. */
class MetroGraphRepository : StationRepository {

    override val network: MetroNetwork by lazy { build() }

    private class StationBuilder(val code: String, val name: String, val latitude: Double, val longitude: Double) {
        val stops = mutableListOf<LineStop>()
    }

    private fun build(): MetroNetwork {
        val builders = linkedMapOf<String, StationBuilder>()
        val specs = mutableMapOf<MetroLine, LineSpec>()

        fun addLine(line: MetroLine, rawStops: List<RawStop>, coreFromCode: String, coreToCode: String) {
            rawStops.forEachIndexed { order, raw ->
                val builder = builders.getOrPut(raw.code) { StationBuilder(raw.code, raw.name, raw.latitude, raw.longitude) }
                builder.stops += LineStop(line, order, raw.offsetMinutes)
            }
            specs[line] = LineSpec(
                line = line,
                stationCount = rawStops.size,
                totalTravelMinutes = rawStops.last().offsetMinutes,
                coreOrders = rawStops.indexOfFirst { it.code == coreFromCode }..rawStops.indexOfFirst { it.code == coreToCode },
            )
        }

        // Busiest stretches: Baiyappanahalli to Vijayanagar, and Yeshwantpur to Banashankari.
        addLine(MetroLine.PURPLE, MetroNetworkData.purpleStops, coreFromCode = "BYPH", coreToCode = "VJN")
        addLine(MetroLine.GREEN, MetroNetworkData.greenStops, coreFromCode = "YPM", coreToCode = "BSNK")

        val stations = builders.values.map { MetroStation(it.code, it.name, it.latitude, it.longitude, it.stops.toList()) }
        return MetroNetwork(stations, specs)
    }
}
