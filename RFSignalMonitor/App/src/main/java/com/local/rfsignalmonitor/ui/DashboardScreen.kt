package com.local.rfsignalmonitor.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.local.rfsignalmonitor.domain.LTEMetrics
import com.local.rfsignalmonitor.domain.NRMetrics
import com.local.rfsignalmonitor.domain.NetworkMode
import com.local.rfsignalmonitor.domain.PingMethod
import com.local.rfsignalmonitor.domain.RefreshLogEntry
import com.local.rfsignalmonitor.domain.SignalGrade
import com.local.rfsignalmonitor.domain.SignalMath
import com.local.rfsignalmonitor.domain.SimSnapshot
import com.local.rfsignalmonitor.domain.isFiveG
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun DashboardScreen(
    state: DashboardUiState,
    onSelectSlot: (Int) -> Unit,
    onOpenRadioMenu: () -> Unit,
    onSmartRefresh: () -> Unit,
    onCancelRefresh: () -> Unit,
    onTogglePing: () -> Unit,
    onSelectPingHost: (String) -> Unit,
    onMessageShown: () -> Unit,
) {
    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(state.message) {
        state.message?.let {
            snackbarHostState.showSnackbar(it)
            onMessageShown()
        }
    }

    Box(Modifier.fillMaxSize().background(BACKGROUND)) {
        LazyColumn(
            Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding(),
            contentPadding = PaddingValues(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item { Header(state, onSelectSlot) }
            val sim = state.selectedSim
            if (sim == null) {
                item { EmptyState(state.isMonitoring) }
            } else {
                item { NetworkSummary(sim) }
                item { GaugeRow(sim) }
                sim.lte?.let { lte -> item { LTECard(lte, isAnchor = sim.mode == NetworkMode.FIVE_G_NSA) } }
                sim.nr?.let { nr -> item { NRCard(nr, sim.mode) } }
                item { IdentityCard(sim) }
                item {
                    SectionCard("LAST 60 SECONDS", trailing = "every 2 s") {
                        SignalHistoryChart(state.history[sim.slotIndex].orEmpty(), MonitorViewModel.HISTORY_WINDOW_MS)
                    }
                }
                item { ModemLockedCard(sim) }
                item { RadioToolsCard(state, onOpenRadioMenu, onSmartRefresh, onCancelRefresh) }
                item { PingCard(state, sim, onTogglePing, onSelectPingHost) }
            }
            item { Spacer(Modifier.height(24.dp)) }
        }
        SnackbarHost(snackbarHostState, Modifier.align(Alignment.BottomCenter).navigationBarsPadding())
    }
}

// ---- header & summary --------------------------------------------------------------------------

@Composable
private fun Header(state: DashboardUiState, onSelectSlot: (Int) -> Unit) {
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("RF Signal & 5G Monitor", color = TEXT, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                Text(if (state.isMonitoring) "● Live · updates every 2 s" else "Starting…", color = GOOD_GREEN, fontSize = 12.sp)
            }
        }
        Spacer(Modifier.height(12.dp))
        // SIM 1 / SIM 2 switcher
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(CARD).padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            val slots = state.sims.map { it.slotIndex }.ifEmpty { listOf(0, 1) }
            slots.forEach { slot ->
                val sim = state.sims.firstOrNull { it.slotIndex == slot }
                val isSelected = state.selectedSim?.slotIndex == slot
                Column(
                    Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (isSelected) ACCENT_CYAN.copy(alpha = 0.16f) else Color.Transparent)
                        .clickable(enabled = sim != null) { onSelectSlot(slot) }
                        .padding(vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text("SIM ${slot + 1}", color = if (isSelected) ACCENT_CYAN else MUTED, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    Text(sim?.let { "${it.carrierName} · ${it.mode.label}" } ?: "Empty", color = if (isSelected) TEXT else MUTED, fontSize = 12.sp, maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun EmptyState(isMonitoring: Boolean) {
    SectionCard("NO ACTIVE SIM") {
        Text(
            if (isMonitoring) "No active SIM was found. Insert a SIM / enable an eSIM, then reopen the app." else "Waiting for the radio…",
            color = MUTED,
            fontSize = 14.sp,
        )
    }
}

@Composable
private fun NetworkSummary(sim: SimSnapshot) {
    val modeColor = when {
        sim.mode == NetworkMode.FIVE_G_SA -> ACCENT_VIOLET
        sim.mode == NetworkMode.FIVE_G_NSA -> ACCENT_CYAN
        sim.mode == NetworkMode.LTE || sim.mode == NetworkMode.LTE_ADVANCED -> GOOD_GREEN
        sim.mode == NetworkMode.NO_SERVICE -> POOR_RED
        else -> FAIR_YELLOW
    }
    SectionCard("NETWORK", trailing = if (sim.isInService) "In service" else "Not in service") {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                sim.mode.label,
                color = modeColor,
                fontSize = 28.sp,
                fontWeight = FontWeight.Black,
                modifier = Modifier.weight(1f),
            )
            val bands = listOfNotNull(sim.lte?.band, sim.nr?.band).joinToString(" + ")
            if (bands.isNotEmpty()) Badge(bands, modeColor)
        }
        Spacer(Modifier.height(6.dp))
        val arfcns = listOfNotNull(
            sim.lte?.earfcn?.let { "EARFCN $it" },
            sim.nr?.nrArfcn?.let { "NR-ARFCN $it (${"%.1f".format(Locale.US, SignalMath.nrArfcnToMhz(it))} MHz)" },
        ).joinToString("   ")
        if (arfcns.isNotEmpty()) Text(arfcns, color = TEXT, fontSize = 13.sp)
        if (sim.carrierBandwidthsMhz.isNotEmpty()) {
            Text(
                "Carriers: " + sim.carrierBandwidthsMhz.joinToString(" + ") { formatMhz(it) } + " MHz",
                color = MUTED,
                fontSize = 13.sp,
            )
        }
    }
}

@Composable
private fun GaugeRow(sim: SimSnapshot) {
    val legacy = sim.legacy
    if (sim.isLegacyOnly && legacy != null) {
        val is3G = legacy.generation.startsWith("3G")
        SectionCard("SIGNAL QUALITY", trailing = legacy.generation) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                ArcGauge(if (is3G) "RSCP" else "RSSI", legacy.signalDbm, "dBm", -120f, -50f, SignalMath.gradeLegacySignal(legacy.signalDbm), Modifier.weight(1f))
                if (is3G) {
                    ArcGauge("Ec/No", legacy.ecNoDb, "dB", -24f, 0f, SignalMath.gradeEcNo(legacy.ecNoDb), Modifier.weight(1f))
                } else {
                    ArcGauge("BER", legacy.bitErrorRate, "0–7", 7f, 0f, if (legacy.bitErrorRate == null) SignalGrade.UNKNOWN else if (legacy.bitErrorRate <= 2) SignalGrade.GOOD else SignalGrade.POOR, Modifier.weight(1f))
                }
            }
            Text(
                "This SIM is on ${legacy.generation}, so LTE/5G metrics (RSRP, SINR, CQI, band) do not apply.",
                color = MUTED,
                fontSize = 12.sp,
                modifier = Modifier.padding(top = 6.dp),
            )
        }
        return
    }
    val source = if (sim.mode.isFiveG() && sim.nr?.ssRsrpDbm != null) "5G NR (SS)" else "LTE"
    SectionCard("SIGNAL QUALITY", trailing = source) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            ArcGauge("RSRP", sim.primaryRsrp, "dBm", -140f, -44f, SignalMath.gradeRsrp(sim.primaryRsrp), Modifier.weight(1f))
            ArcGauge("SINR", sim.primarySinr, "dB", -20f, 30f, SignalMath.gradeSinr(sim.primarySinr), Modifier.weight(1f))
        }
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            LegendDot(GOOD_GREEN, "Good  RSRP ≥ -90 · SINR ≥ 13")
        }
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            LegendDot(FAIR_YELLOW, "Fair  ≥ -105 · ≥ 0")
            LegendDot(POOR_RED, "Poor  below")
        }
    }
}

// ---- per-RAT metric cards ----------------------------------------------------------------------

@Composable
private fun LTECard(lte: LTEMetrics, isAnchor: Boolean) {
    SectionCard(if (isAnchor) "4G LTE (5G NSA ANCHOR)" else "4G LTE", trailing = lte.band) {
        MetricGrid(
            listOf(
                { MetricTile("RSRP", lte.rsrpDbm?.toString(), "dBm", SignalMath.gradeRsrp(lte.rsrpDbm)) },
                { MetricTile("RSRQ", lte.rsrqDb?.toString(), "dB") },
                { MetricTile("SINR", lte.sinrDb?.toString(), "dB", SignalMath.gradeSinr(lte.sinrDb)) },
                { MetricTile("RSSI", lte.rssiDbm?.toString(), "dBm") },
                { MetricTile("CQI", lte.cqi?.toString(), "/15") },
                { MetricTile("Bandwidth", lte.bandwidthMhz?.let(::formatMhz), "MHz") },
                { MetricTile("TA", lte.timingAdvance?.toString()) },
                { MetricTile("Tower ≈", lte.towerDistanceMeters?.let(::formatDistance)) },
                { MetricTile("EARFCN", lte.earfcn?.toString()) },
            ),
        )
    }
}

@Composable
private fun NRCard(nr: NRMetrics, mode: NetworkMode) {
    val title = when (mode) {
        NetworkMode.FIVE_G_SA -> "5G NR (STANDALONE)"
        NetworkMode.FIVE_G_NSA -> "5G NR (NON-STANDALONE)"
        else -> "5G NR (NEIGHBOUR / IDLE)"
    }
    SectionCard(title, trailing = nr.band) {
        MetricGrid(
            listOf(
                { MetricTile("SS-RSRP", nr.ssRsrpDbm?.toString(), "dBm", SignalMath.gradeRsrp(nr.ssRsrpDbm)) },
                { MetricTile("SS-RSRQ", nr.ssRsrqDb?.toString(), "dB") },
                { MetricTile("SS-SINR", nr.ssSinrDb?.toString(), "dB", SignalMath.gradeSinr(nr.ssSinrDb)) },
                { MetricTile("CSI-RSRP", nr.csiRsrpDbm?.toString(), "dBm") },
                { MetricTile("CSI-SINR", nr.csiSinrDb?.toString(), "dB") },
                { MetricTile("CQI", nr.cqi?.toString(), "/15") },
                { MetricTile("Bandwidth", nr.bandwidthMhz?.let(::formatMhz), "MHz") },
                { MetricTile("Tower ≈", nr.towerDistanceMeters?.let(::formatDistance)) },
                { MetricTile("NR-ARFCN", nr.nrArfcn?.toString()) },
            ),
        )
    }
}

@Composable
private fun IdentityCard(sim: SimSnapshot) {
    SectionCard("CELL IDENTITY") {
        sim.lte?.let { lte ->
            Text("LTE", color = MUTED, fontSize = 12.sp)
            Spacer(Modifier.height(4.dp))
            MetricGrid(
                listOf(
                    { MetricTile("PCI", lte.pci?.toString()) },
                    { MetricTile("MCC-MNC", plmn(lte.mcc, lte.mnc)) },
                    { MetricTile("TAC", lte.tac?.toString()) },
                    { MetricTile("Cell ID (CI)", lte.cellId?.toString()) },
                    { MetricTile("eNB", lte.cellId?.let { (it shr 8).toString() }) },
                    { MetricTile("Sector", lte.cellId?.let { (it and 0xFF).toString() }) },
                ),
            )
        }
        sim.nr?.let { nr ->
            Spacer(Modifier.height(10.dp))
            Text("5G NR", color = MUTED, fontSize = 12.sp)
            Spacer(Modifier.height(4.dp))
            MetricGrid(
                listOf(
                    { MetricTile("PCI", nr.pci?.toString()) },
                    { MetricTile("MCC-MNC", plmn(nr.mcc, nr.mnc)) },
                    { MetricTile("TAC", nr.tac?.toString()) },
                    { MetricTile("NCI", nr.nci?.toString()) },
                ),
                perRow = 2,
            )
        }
        sim.legacy?.let { legacy ->
            val is3G = legacy.generation.startsWith("3G")
            Text(legacy.generation, color = MUTED, fontSize = 12.sp)
            Spacer(Modifier.height(4.dp))
            MetricGrid(
                listOf(
                    { MetricTile(if (is3G) "PSC" else "BSIC", legacy.code?.toString()) },
                    { MetricTile("MCC-MNC", plmn(legacy.mcc, legacy.mnc)) },
                    { MetricTile("LAC", legacy.lac?.toString()) },
                    { MetricTile("CID", legacy.cid?.toString()) },
                    { MetricTile(if (is3G) "UARFCN" else "ARFCN", legacy.channel?.toString()) },
                    { MetricTile(if (is3G) "RSCP" else "RSSI", legacy.signalDbm?.toString(), "dBm", SignalMath.gradeLegacySignal(legacy.signalDbm)) },
                ),
            )
        }
        if (sim.lte == null && sim.nr == null && sim.legacy == null) Text("No serving cell reported yet.", color = MUTED, fontSize = 13.sp)
    }
}

/** Metrics Android does not expose to normal apps: say so plainly, and show anything the OEM HAL leaks. */
@Composable
private fun ModemLockedCard(sim: SimSnapshot) {
    SectionCard("MODEM-LEVEL METRICS") {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Badge("🔒 ROOT / DIAG ONLY", FAIR_YELLOW)
        }
        Spacer(Modifier.height(8.dp))
        Text(
            "BER, BLER / FER, Rx/Tx AGC gain and MCS live inside the baseband modem. Android's public telephony API " +
                "does not expose them; reading them needs root or the vendor diagnostic (Diag/QXDM) port.",
            color = MUTED,
            fontSize = 13.sp,
        )
        Spacer(Modifier.height(10.dp))
        MetricGrid(
            listOf("BER", "BLER", "FER", "RXAGC", "TXAGC", "MCS").map { key ->
                val value = sim.oemDiagnostics.entries.firstOrNull { it.key.replace("_", "").uppercase().startsWith(key) }?.value
                val tile: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit = { MetricTile(key, value) }
                tile
            },
        )
        if (sim.oemDiagnostics.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            Text("Exposed by this phone's radio HAL:", color = GOOD_GREEN, fontSize = 12.sp)
            sim.oemDiagnostics.forEach { (key, value) -> Text("$key = $value", color = TEXT, fontSize = 12.sp) }
        } else {
            Spacer(Modifier.height(8.dp))
            Text("This phone's HAL exposes none of them (normal for OnePlus / Samsung retail firmware).", color = MUTED, fontSize = 12.sp)
        }
    }
}

// ---- tools -------------------------------------------------------------------------------------

@Composable
private fun RadioToolsCard(
    state: DashboardUiState,
    onOpenRadioMenu: () -> Unit,
    onSmartRefresh: () -> Unit,
    onCancelRefresh: () -> Unit,
) {
    SectionCard("SIGNAL RECOVERY TOOLS") {
        Text(
            "Apps cannot change modem RF gain. What actually helps is making the phone pick a better band/tower:",
            color = MUTED,
            fontSize = 13.sp,
        )
        Spacer(Modifier.height(10.dp))
        Button(
            onClick = onOpenRadioMenu,
            colors = ButtonDefaults.buttonColors(containerColor = ACCENT_CYAN, contentColor = Color.Black),
            modifier = Modifier.fillMaxWidth(),
        ) { Text("📻  OPEN HIDDEN RADIO MENU", fontWeight = FontWeight.Bold) }
        Text(
            "In \"Phone information\" → Set preferred network type: NR only (5G SA), LTE only (stable 4G) or NR/LTE. " +
                "Changes stay until reboot on most phones.",
            color = MUTED,
            fontSize = 12.sp,
            modifier = Modifier.padding(top = 4.dp),
        )
        Spacer(Modifier.height(14.dp))

        val refresh = state.refresh
        when {
            refresh.isMeasuring -> Text("⏳ Measuring the new connection (up to 25 s)…", color = FAIR_YELLOW, fontSize = 14.sp)
            refresh.pendingSlot != null -> {
                Text(
                    "Turn Airplane mode ON, wait 5 s, turn it OFF, then come back here. The app will compare before vs after.",
                    color = FAIR_YELLOW,
                    fontSize = 13.sp,
                )
                OutlinedButton(onClick = onCancelRefresh, modifier = Modifier.padding(top = 6.dp)) { Text("Cancel") }
            }
            else -> Button(
                onClick = onSmartRefresh,
                colors = ButtonDefaults.buttonColors(containerColor = ACCENT_VIOLET, contentColor = Color.Black),
                modifier = Modifier.fillMaxWidth(),
            ) { Text("🔄  SMART NETWORK REFRESH", fontWeight = FontWeight.Bold) }
        }
        refresh.log.take(5).forEach { entry -> RefreshLogRow(entry) }
    }
}

@Composable
private fun RefreshLogRow(entry: RefreshLogEntry) {
    val time = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date(entry.timestampMillis))
    Column(
        Modifier
            .padding(top = 8.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(BACKGROUND)
            .border(1.dp, CARD_BORDER, RoundedCornerShape(12.dp))
            .padding(10.dp),
    ) {
        Row {
            Text("$time · SIM ${entry.slotIndex + 1}", color = MUTED, fontSize = 12.sp, modifier = Modifier.weight(1f))
            Text(
                if (entry.didChangeCell) "NEW TOWER ✔" else "SAME TOWER",
                color = if (entry.didChangeCell) GOOD_GREEN else MUTED,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
            )
        }
        Text(
            "PCI ${entry.beforePci ?: "?"} → ${entry.afterPci ?: "?"}   ·   ${entry.beforeMode.label} → ${entry.afterMode.label}",
            color = TEXT,
            fontSize = 13.sp,
        )
        Text(
            "RSRP ${entry.beforeRsrp ?: "?"} → ${entry.afterRsrp ?: "?"} dBm ${delta(entry.rsrpDelta)}   ·   " +
                "SINR ${entry.beforeSinr ?: "?"} → ${entry.afterSinr ?: "?"} dB ${delta(entry.sinrDelta)}",
            color = when {
                (entry.sinrDelta ?: 0) > 0 || (entry.rsrpDelta ?: 0) > 3 -> GOOD_GREEN
                (entry.sinrDelta ?: 0) < 0 || (entry.rsrpDelta ?: 0) < -3 -> POOR_RED
                else -> TEXT
            },
            fontSize = 13.sp,
        )
    }
}

@Composable
private fun PingCard(state: DashboardUiState, sim: SimSnapshot, onTogglePing: () -> Unit, onSelectPingHost: (String) -> Unit) {
    val ping = state.ping
    val stats = ping.stats
    SectionCard("LIVE PING & JITTER", trailing = stats?.method?.let { if (it == PingMethod.ICMP) "ICMP" else "TCP handshake" }) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MonitorViewModel.PING_HOSTS.forEach { host ->
                val isSelected = host == ping.host
                Text(
                    host,
                    color = if (isSelected) Color.Black else TEXT,
                    fontSize = 13.sp,
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(if (isSelected) ACCENT_CYAN else BACKGROUND)
                        .clickable { onSelectPingHost(host) }
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        MetricGrid(
            listOf(
                { MetricTile("Last", stats?.lastMs?.let(::formatMs), "ms", latencyGrade(stats?.lastMs)) },
                { MetricTile("Average", stats?.averageMs?.let(::formatMs), "ms", latencyGrade(stats?.averageMs)) },
                { MetricTile("Jitter", stats?.jitterMs?.let(::formatMs), "ms", jitterGrade(stats?.jitterMs)) },
                { MetricTile("Loss", stats?.let { "%.0f".format(Locale.US, it.lossPercent) }, "%", lossGrade(stats?.lossPercent)) },
                // Whole numbers keep "min/max" on one line in a narrow tile.
                { MetricTile("Min/Max ms", stats?.let { s -> if (s.minMs != null && s.maxMs != null) "%.0f/%.0f".format(Locale.US, s.minMs, s.maxMs) else null }) },
                if (sim.isLegacyOnly) {
                    { MetricTile("Ec/No now", sim.legacy?.ecNoDb?.toString(), "dB", SignalMath.gradeEcNo(sim.legacy?.ecNoDb)) }
                } else {
                    { MetricTile("SINR now", sim.primarySinr?.toString(), "dB", SignalMath.gradeSinr(sim.primarySinr)) }
                },
            ),
        )
        Spacer(Modifier.height(10.dp))
        Button(
            onClick = onTogglePing,
            colors = ButtonDefaults.buttonColors(
                containerColor = if (ping.isRunning) POOR_RED else GOOD_GREEN,
                contentColor = Color.Black,
            ),
            modifier = Modifier.fillMaxWidth(),
        ) { Text(if (ping.isRunning) "■  STOP TEST" else "▶  START PING TEST (1/s)", fontWeight = FontWeight.Bold) }
        if (stats != null) {
            Text("Last ${stats.sampleCount} probes. Low SINR usually shows up here as jitter and loss.", color = MUTED, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
        }
    }
}

// ---- formatting helpers ------------------------------------------------------------------------

private fun formatMhz(mhz: Double): String = if (mhz % 1.0 == 0.0) mhz.toInt().toString() else "%.1f".format(Locale.US, mhz)

private fun formatMs(ms: Double): String = if (ms >= 100) "%.0f".format(Locale.US, ms) else "%.1f".format(Locale.US, ms)

private fun formatDistance(meters: Int): String = if (meters >= 1000) "%.1f km".format(Locale.US, meters / 1000.0) else "$meters m"

private fun plmn(mcc: String?, mnc: String?): String? = if (mcc != null && mnc != null) "$mcc-$mnc" else null

private fun delta(value: Int?): String = value?.let { if (it >= 0) "(+$it)" else "($it)" } ?: ""

private fun latencyGrade(ms: Double?): SignalGrade = when {
    ms == null -> SignalGrade.UNKNOWN
    ms <= 60 -> SignalGrade.GOOD
    ms <= 150 -> SignalGrade.FAIR
    else -> SignalGrade.POOR
}

private fun jitterGrade(ms: Double?): SignalGrade = when {
    ms == null -> SignalGrade.UNKNOWN
    ms <= 15 -> SignalGrade.GOOD
    ms <= 40 -> SignalGrade.FAIR
    else -> SignalGrade.POOR
}

private fun lossGrade(percent: Double?): SignalGrade = when {
    percent == null -> SignalGrade.UNKNOWN
    percent == 0.0 -> SignalGrade.GOOD
    percent <= 5 -> SignalGrade.FAIR
    else -> SignalGrade.POOR
}
