package com.nearpulse.app

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun CityExplorerScreen(
    ui: CityUi,
    gps: GpsState,
    prefs: UserPrefs,
    setupBanner: @Composable () -> Unit,
    onCityInput: (String) -> Unit,
    onSearch: () -> Unit,
    onTopic: (CityTopic) -> Unit,
    onViewMode: (ViewMode) -> Unit,
    onOpen: (Place) -> Unit,
) {
    val p = LocalPalette.current
    val bilingual = prefs.bilingual
    val focus = LocalFocusManager.current
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
        item(key = "setup") { setupBanner() }
        item(key = "search") {
            OutlinedTextField(
                value = ui.cityInput,
                onValueChange = onCityInput,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                placeholder = {
                    val current = gps.city?.let { " (now: $it)" }.orEmpty()
                    Text(if (bilingual) "शहर / इलाका · City or area$current" else "City or area$current")
                },
                trailingIcon = {
                    IconButton(onClick = {
                        onSearch()
                        focus.clearFocus()
                    }) { Icon(Icons.Default.Search, contentDescription = "Search city", tint = p.accent) }
                },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = {
                    onSearch()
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
        item(key = "topics") {
            PillRow {
                CityTopic.entries.forEach { topic ->
                    Pill("${topic.emoji} ${topic.label(bilingual)}", selected = topic == ui.topic, onClick = { onTopic(topic) })
                }
            }
            Spacer(Modifier.height(10.dp))
        }
        item(key = "views") {
            val heading = ui.searchedFor?.let { "${ui.places.size} in $it" }
            ViewModeSwitcher(prefs.viewMode, onViewMode, trailing = heading)
            Spacer(Modifier.height(6.dp))
            Text(
                "Whole-city search — no 5 km limit. Distances are from your GPS position.",
                color = p.textMuted,
                fontSize = 12.sp,
                modifier = Modifier.padding(horizontal = 16.dp),
            )
            Spacer(Modifier.height(6.dp))
            if (ui.loading) LinearProgressIndicator(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp), color = p.accent, trackColor = p.cardAlt
            )
        }
        ui.error?.let { error ->
            item(key = "error") {
                InfoBanner("⚠️ Search problem", error, p.closed, "Try again", onSearch)
                Spacer(Modifier.height(8.dp))
            }
        }
        placeItems(ui.places, prefs.viewMode, bilingual, onOpen)
        if (ui.places.isEmpty() && !ui.loading && ui.error == null) {
            item(key = "empty") {
                EmptyNote(
                    if (ui.searchedFor == null) "Type a city (e.g. Jaipur, Lucknow) or tap a topic to explore your own city."
                    else "No results for this topic. Try another topic or city."
                )
            }
        }
    }
}
