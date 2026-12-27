package com.nearpulse.app

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun NearbyScreen(
    ui: NearbyUi,
    gps: GpsState,
    live: Boolean,
    radius: Int,
    prefs: UserPrefs,
    quota: QuotaStats,
    setupBanner: @Composable () -> Unit,
    onToggleLive: () -> Unit,
    onRefresh: () -> Unit,
    onRadius: (Int) -> Unit,
    onFilter: (String) -> Unit,
    onSubmitFilter: () -> Unit,
    onCategory: (PlaceCategory?) -> Unit,
    onViewMode: (ViewMode) -> Unit,
    onOpen: (Place) -> Unit,
    onRequestPermission: () -> Unit,
) {
    val bilingual = prefs.bilingual
    val focus = LocalFocusManager.current
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
        item(key = "setup") { setupBanner() }
        item(key = "gps") {
            GpsCard(gps, live, ui.loading || gps.locating, quota, bilingual, onToggleLive, onRefresh, onRequestPermission)
        }
        item(key = "radius") {
            Spacer(Modifier.height(10.dp))
            PillRow {
                RADIUS_OPTIONS.forEach { r ->
                    Pill(Format.radius(r), selected = r == radius, onClick = { onRadius(r) })
                }
            }
        }
        item(key = "filter") {
            val p = LocalPalette.current
            OutlinedTextField(
                value = ui.filterText,
                onValueChange = onFilter,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                placeholder = { Text(if (bilingual) "Filter nearby… (खोजें)" else "Filter nearby places…") },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = p.textMuted) },
                trailingIcon = {
                    if (ui.filterText.isNotEmpty()) {
                        IconButton(onClick = { onFilter("") }) { Icon(Icons.Default.Clear, contentDescription = "Clear filter", tint = p.textMuted) }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = {
                    onSubmitFilter()
                    focus.clearFocus()
                }),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = p.card,
                    unfocusedContainerColor = p.card,
                    focusedBorderColor = p.accent,
                    unfocusedBorderColor = p.border,
                ),
            )
        }
        item(key = "chips") {
            PillRow {
                ui.chips.forEach { chip ->
                    val label = chip.category?.let { "${it.emoji} ${it.label(bilingual)}" } ?: "🧭 ${Labels.allSubjects(bilingual)}"
                    Pill(label, selected = chip.category == ui.selectedCategory, onClick = { onCategory(chip.category) }, count = chip.count)
                }
            }
            Spacer(Modifier.height(10.dp))
        }
        item(key = "views") {
            ViewModeSwitcher(prefs.viewMode, onViewMode, trailing = "${ui.places.size} places")
            Spacer(Modifier.height(8.dp))
        }
        ui.error?.let { error ->
            item(key = "error") {
                InfoBanner("⚠️ Could not load places", error, LocalPalette.current.closed, "Try again", onRefresh)
                Spacer(Modifier.height(8.dp))
            }
        }
        placeItems(ui.places, prefs.viewMode, bilingual, onOpen)
        if (ui.places.isEmpty() && !ui.loading) {
            item(key = "empty") {
                EmptyNote(
                    when {
                        !gps.permissionGranted -> "Allow location to see what's around you."
                        gps.fix == null -> "Finding your GPS position…"
                        !ui.hasFetched -> "Add a Places API key (see the banner above) to load nearby places."
                        ui.filterText.isNotBlank() -> "Nothing nearby matches \"${ui.filterText}\". Press search on the keyboard to ask Google Places."
                        else -> "No places found within ${Format.radius(radius)}. Try a wider radius."
                    }
                )
            }
        }
    }
}

@Composable
private fun GpsCard(
    gps: GpsState,
    live: Boolean,
    busy: Boolean,
    quota: QuotaStats,
    bilingual: Boolean,
    onToggleLive: () -> Unit,
    onRefresh: () -> Unit,
    onRequestPermission: () -> Unit,
) {
    val p = LocalPalette.current
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(p.card)
            .border(1.dp, p.border, RoundedCornerShape(18.dp))
            .padding(14.dp)
    ) {
        if (!gps.permissionGranted) {
            Text(if (bilingual) "📍 लोकेशन की अनुमति चाहिए · Location needed" else "📍 Location permission needed", color = p.text, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(4.dp))
            Text("NearPulse uses GPS to find places around you. Nothing is stored or shared.", color = p.textMuted, fontSize = 13.sp)
            Spacer(Modifier.height(8.dp))
            Pill("Allow location", selected = true, onClick = onRequestPermission)
            return@Column
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    gps.addressLine ?: if (gps.fix != null) "Current location" else "Locating…",
                    color = p.text,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                gps.fix?.let { fix ->
                    Text(
                        "${Format.coordinates(fix.lat, fix.lng)}  ${Format.accuracy(fix.accuracyMeters)}",
                        style = TabularNums,
                        color = p.textMuted,
                        fontSize = 12.sp,
                    )
                }
            }
            IconButton(onClick = onRefresh) {
                Icon(Icons.Default.Refresh, contentDescription = "Refresh", tint = p.accent)
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            LiveToggle(live, bilingual, onToggleLive)
            Text(
                "API ${quota.networkCalls} · cache ${quota.cacheHits}",
                style = TabularNums,
                color = p.textMuted,
                fontSize = 11.sp,
                modifier = Modifier.weight(1f),
            )
            Text(
                "Refresh",
                color = p.accent,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(role = Role.Button, onClick = onRefresh)
                    .padding(horizontal = 8.dp, vertical = 4.dp),
            )
        }
        if (busy) {
            Spacer(Modifier.height(8.dp))
            LinearProgressIndicator(Modifier.fillMaxWidth(), color = p.accent, trackColor = p.cardAlt)
        }
    }
}

@Composable
private fun LiveToggle(live: Boolean, bilingual: Boolean, onToggle: () -> Unit) {
    val p = LocalPalette.current
    val color = if (live) p.open else p.textMuted
    Row(
        Modifier
            .clip(RoundedCornerShape(50))
            .background(color.copy(alpha = 0.15f))
            .clickable(role = Role.Switch, onClick = onToggle)
            .semantics { contentDescription = if (live) "Live updates on" else "Live updates paused" }
            .padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Spacer(
            Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(color)
        )
        Spacer(Modifier.width(6.dp))
        Text(if (live) Labels.liveOn(bilingual) else Labels.livePaused(bilingual), color = color, fontSize = 12.sp, fontWeight = FontWeight.Bold)
    }
}
