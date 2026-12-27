package com.nearpulse.app

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle

@Composable
fun NearPulseApp(viewModel: NearPulseViewModel, onRequestPermission: () -> Unit) {
    val p = LocalPalette.current
    val prefs by viewModel.prefs.collectAsStateWithLifecycle()
    val tab by viewModel.tab.collectAsStateWithLifecycle()
    val gps by viewModel.gps.collectAsStateWithLifecycle()
    val live by viewModel.live.collectAsStateWithLifecycle()
    val radius by viewModel.radius.collectAsStateWithLifecycle()
    val quota by viewModel.quota.collectAsStateWithLifecycle()
    val nearby by viewModel.nearby.collectAsStateWithLifecycle()
    val city by viewModel.city.collectAsStateWithLifecycle()
    val demo by viewModel.demoMode.collectAsStateWithLifecycle()
    val selected by viewModel.selectedPlace.collectAsStateWithLifecycle()

    val setupBanner: @Composable () -> Unit = {
        if (!viewModel.hasApiKey) {
            Spacer(Modifier.height(8.dp))
            if (demo) {
                InfoBanner(
                    "🧪 DEMO data",
                    "Showing sample places around your GPS position because PLACES_API_KEY is not set. Real results need a key.",
                    p.star,
                )
            } else {
                InfoBanner(
                    "🔑 Places API key needed",
                    "Add PLACES_API_KEY=your_key to NearPulse/local.properties, enable \"Places API (New)\" for it in Google Cloud, then rebuild.",
                    p.star,
                    actionLabel = if (viewModel.canUseDemo) "Preview with demo places" else null,
                    onAction = if (viewModel.canUseDemo) viewModel::enableDemo else null,
                )
            }
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(p.background)
            .statusBarsPadding()
    ) {
        Header(prefs, viewModel::setTheme, viewModel::toggleLanguage)
        TabBar(tab, prefs.bilingual, viewModel::selectTab)
        Box(Modifier.weight(1f)) {
            when (tab) {
                AppTab.NEARBY -> NearbyScreen(
                    ui = nearby,
                    gps = gps,
                    live = live,
                    radius = radius,
                    prefs = prefs,
                    quota = quota,
                    setupBanner = setupBanner,
                    onToggleLive = viewModel::toggleLive,
                    onRefresh = viewModel::refresh,
                    onRadius = viewModel::setRadius,
                    onFilter = viewModel::setFilterText,
                    onSubmitFilter = viewModel::submitFilter,
                    onCategory = viewModel::selectCategory,
                    onViewMode = { viewModel.setViewMode(it) },
                    onOpen = viewModel::openPlace,
                    onRequestPermission = onRequestPermission,
                )
                AppTab.CITY -> CityExplorerScreen(
                    ui = city,
                    gps = gps,
                    prefs = prefs,
                    setupBanner = setupBanner,
                    onCityInput = { viewModel.setCityInput(it) },
                    onSearch = { viewModel.searchCity() },
                    onTopic = viewModel::selectTopic,
                    onViewMode = { viewModel.setViewMode(it) },
                    onOpen = viewModel::openPlace,
                )
            }
        }
    }

    selected?.let { place ->
        PlaceDetailSheet(place = place, fix = gps.fix, bilingual = prefs.bilingual, onDismiss = viewModel::closePlace)
    }
}

@Composable
private fun Header(prefs: UserPrefs, onTheme: (AppThemeId) -> Unit, onLanguage: () -> Unit) {
    val p = LocalPalette.current
    Row(
        Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 12.dp, top = 10.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(30.dp)
                .clip(CircleShape)
                .background(Brush.linearGradient(listOf(p.accent, p.accent2))),
            contentAlignment = Alignment.Center,
        ) { Text("📍", fontSize = 15.sp) }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text("NearPulse", color = p.text, fontSize = 19.sp, fontWeight = FontWeight.Bold)
            Text("आसपास · Live radar", color = p.textMuted, fontSize = 11.sp)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            AppThemeId.entries.forEach { theme ->
                val swatch = theme.palette()
                val selected = theme == prefs.theme
                Box(
                    Modifier
                        .size(26.dp)
                        .clip(CircleShape)
                        .background(Brush.linearGradient(listOf(swatch.background, swatch.accent)))
                        .border(if (selected) 2.dp else 1.dp, if (selected) p.accent2 else p.border, CircleShape)
                        .clickable(role = Role.RadioButton) { onTheme(theme) }
                        .semantics {
                            this.selected = selected
                            contentDescription = "${theme.label} theme"
                        }
                )
            }
            Spacer(Modifier.width(2.dp))
            Text(
                if (prefs.bilingual) "हिन्दी + EN" else "EN Only",
                color = p.accent,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .border(1.dp, p.accent, RoundedCornerShape(50))
                    .clickable(role = Role.Button, onClick = onLanguage)
                    .semantics { contentDescription = "Language mode" }
                    .padding(horizontal = 9.dp, vertical = 5.dp),
            )
        }
    }
}

@Composable
private fun TabBar(tab: AppTab, bilingual: Boolean, onSelect: (AppTab) -> Unit) {
    val p = LocalPalette.current
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(p.card)
            .border(1.dp, p.border, RoundedCornerShape(14.dp))
            .padding(4.dp)
    ) {
        listOf(AppTab.NEARBY to Labels.nearbyTab(bilingual), AppTab.CITY to Labels.cityTab(bilingual)).forEach { (value, label) ->
            val selected = value == tab
            Box(
                Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (selected) Brush.linearGradient(listOf(p.accent, p.accent2)) else Brush.linearGradient(listOf(p.card, p.card)))
                    .clickable(role = Role.Tab) { onSelect(value) }
                    .semantics { this.selected = selected }
                    .padding(vertical = 10.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(label, color = if (selected) p.onAccent else p.text, fontSize = 14.sp, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium, maxLines = 1)
            }
        }
    }
}
