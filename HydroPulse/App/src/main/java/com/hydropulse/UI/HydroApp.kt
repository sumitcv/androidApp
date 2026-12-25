package com.hydropulse.UI

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.hydropulse.Data.HealthLogic

val TAB_TITLES = listOf("Water", "BP", "Sugar", "Meds & Course", "Health Report", "Vitals & Export", "Profile")

@Composable
fun HydroApp(vm: MainViewModel) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
        Column(Modifier.safeDrawingPadding()) {
            Text(
                "HydroPulse v5", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(start = 14.dp, top = 10.dp)
            )
            StatusStrip(vm)
            TabCards(tab) { tab = it }
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                when (tab) {
                    0 -> WaterScreen(vm)
                    1 -> BpScreen(vm)
                    2 -> SugarScreen(vm)
                    3 -> MedsScreen(vm)
                    4 -> ReportScreen(vm)
                    5 -> VitalsScreen(vm)
                    else -> ProfileScreen(vm)
                }
                Spacer(Modifier.height(24.dp))
            }
        }
    }
}

@Composable
private fun StatusStrip(vm: MainViewModel) {
    val todayMl by vm.todayMl.collectAsStateWithLifecycle()
    val bp by vm.bp.collectAsStateWithLifecycle()
    val sugar by vm.sugar.collectAsStateWithLifecycle()
    val meds by vm.meds.collectAsStateWithLifecycle()
    val doses by vm.doses.collectAsStateWithLifecycle()
    val today by vm.today.collectAsStateWithLifecycle()
    val report by vm.report.collectAsStateWithLifecycle()
    val (taken, due) = HealthLogic.dosesOn(meds, doses, today)
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Stat("Water Today", HealthLogic.litres(todayMl))
        Stat("BP", bp.firstOrNull()?.let { "${it.systolic}/${it.diastolic}" } ?: "—")
        Stat("Sugar", sugar.firstOrNull()?.let { "${it.mgdl} ${it.kind.take(1)}" } ?: "—")
        Stat("Meds Today", "$taken/$due")
        Pill(report.verdict.label, report.verdict)
    }
}

@Composable
private fun Stat(label: String, value: String) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.primaryContainer
    ) {
        Column(Modifier.padding(horizontal = 10.dp, vertical = 4.dp)) {
            Text(label, fontSize = 10.sp, color = MaterialTheme.colorScheme.onPrimaryContainer)
            Text(value, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onPrimaryContainer)
        }
    }
}

/** Separate bordered cards, one per tab; the active one is filled with a thicker border. */
@Composable
private fun TabCards(selected: Int, onSelect: (Int) -> Unit) {
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(start = 12.dp, end = 12.dp, bottom = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        TAB_TITLES.forEachIndexed { index, title ->
            val active = index == selected
            val colors = MaterialTheme.colorScheme
            Surface(
                onClick = { onSelect(index) },
                shape = RoundedCornerShape(12.dp),
                color = if (active) colors.primary else colors.surface,
                contentColor = if (active) colors.onPrimary else colors.onSurface,
                border = BorderStroke(if (active) 2.dp else 1.dp, if (active) colors.onPrimaryContainer else colors.outline),
                shadowElevation = if (active) 4.dp else 0.dp,
                modifier = Modifier.widthIn(min = 72.dp)
            ) {
                Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("${index + 1}", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    Text(title, fontSize = 13.sp, fontWeight = if (active) FontWeight.Bold else FontWeight.Medium)
                }
            }
        }
    }
}
