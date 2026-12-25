package com.onelock.vault

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Calendar

private val BADGE_WEAK = Color(0xFFB91C1C)
private val BADGE_REUSED = Color(0xFFB45309)
private val BADGE_OLD = Color(0xFF92400E)
private val STAR_OFF = Color(0xFFD6C7B8)

/** One square tile in the category grid: a real category, or the "needs attention" shortcut. */
private class HomeTile(val category: Category?, val emoji: String, val name: String, val count: Int, val colors: CategoryColors)

@Composable
fun homeScreen(vm: VaultViewModel, onExport: () -> Unit) {
    var showGenerator by remember { mutableStateOf(false) }
    val attentionCount = vm.healthMap.values.count { it.needsAttention }
    val q = vm.query.trim()

    // Recomputed only when the inputs change, not on every recomposition (e.g. the clipboard countdown).
    val filtered = remember(vm.entries, vm.healthMap, vm.categoryFilter, vm.attentionOnly, q) {
        vm.entries.filter { e ->
            (vm.categoryFilter == null || e.category == vm.categoryFilter) &&
                (!vm.attentionOnly || vm.healthMap[e.entryID]?.needsAttention == true) &&
                (q.isEmpty() || e.title.contains(q, true) || e.username.contains(q, true) || e.appUsername.contains(q, true) ||
                    e.appName.contains(q, true) || e.webURL.contains(q, true) || e.category.label.contains(q, true))
        }.sortedBy { it.title.lowercase() }
    }
    val pinned = filtered.filter { it.pinned }
    val others = filtered.filter { !it.pinned }
    val filtering = vm.categoryFilter != null || vm.attentionOnly

    val tiles = remember(vm.entries, attentionCount) {
        val counts = vm.entries.groupingBy { it.category }.eachCount()
        Category.entries.map { HomeTile(it, categoryEmoji(it), it.label, counts[it] ?: 0, categoryColors(it)) } +
            listOfNotNull(
                if (attentionCount > 0) HomeTile(null, "⚠️", "Needs attention", attentionCount, CategoryColors(Color(0xFFFEE2E2), Color(0xFF7F1D1D))) else null,
            )
    }

    fun clearFilters() { vm.categoryFilter = null; vm.attentionOnly = false; vm.query = "" }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            homeBottomBar(
                onHome = { clearFilters() },
                onGenerator = { showGenerator = true },
                onAdd = { vm.startNewEntry() },
                onSettings = { vm.openSettings() },
                onLock = { vm.lock() },
            )
        },
    ) { pad ->
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = pad.calculateTopPadding() + 8.dp, bottom = pad.calculateBottomPadding() + 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item(key = "header") {
                Column(Modifier.padding(bottom = 6.dp)) {
                    Text(greeting(), style = MaterialTheme.typography.bodyMedium, color = MUTED)
                    Text("Your Vault", style = MaterialTheme.typography.headlineMedium)
                }
            }

            if (vm.hasUnsavedBackupChanges) item(key = "backup") {
                Card(
                    onClick = onExport, shape = SOFT_SHAPE,
                    colors = CardDefaults.cardColors(containerColor = PEACH_LIGHT),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("☁️", fontSize = 20.sp)
                        Column(Modifier.weight(1f)) {
                            Text("Vault updated", style = MaterialTheme.typography.titleSmall)
                            Text("Tap to save an encrypted backup", style = MaterialTheme.typography.bodySmall, color = MUTED)
                        }
                    }
                }
            }

            item(key = "search") {
                OutlinedTextField(
                    value = vm.query, onValueChange = { vm.query = it; vm.ping() },
                    placeholder = { Text("Search title, username, category") },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = MUTED) },
                    trailingIcon = {
                        if (vm.query.isNotEmpty()) IconButton(onClick = { vm.query = "" }) { Icon(Icons.Default.Close, contentDescription = "Clear search") }
                    },
                    singleLine = true, shape = SOFT_SHAPE, colors = softFieldColors(),
                    keyboardOptions = privateKeyboard(),
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            if (q.isEmpty()) item(key = "tiles") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(vertical = 6.dp)) {
                    tiles.chunked(2).forEach { pair ->
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            pair.forEach { tile ->
                                val selected = if (tile.category == null) vm.attentionOnly else vm.categoryFilter == tile.category
                                categoryTile(tile, selected, Modifier.weight(1f)) {
                                    if (tile.category == null) {
                                        vm.attentionOnly = !vm.attentionOnly; vm.categoryFilter = null
                                    } else {
                                        vm.categoryFilter = if (selected) null else tile.category; vm.attentionOnly = false
                                    }
                                }
                            }
                            if (pair.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }

            item(key = "listHeader") {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        when {
                            vm.attentionOnly -> "Needs attention"
                            vm.categoryFilter != null -> vm.categoryFilter!!.label
                            q.isNotEmpty() -> "Results"
                            pinned.isNotEmpty() -> "Pinned"
                            else -> "All credentials"
                        },
                        style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f),
                    )
                    if (filtering || q.isNotEmpty()) TextButton(onClick = { clearFilters() }) { Text("Show all", color = ORANGE) }
                }
            }

            if (filtered.isEmpty()) {
                item(key = "empty") {
                    Text(
                        if (vm.entries.isEmpty()) "Nothing saved yet.\nTap + to store your first credential."
                        else "Nothing matches your search or filter.",
                        style = MaterialTheme.typography.bodyMedium, color = MUTED,
                        modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp),
                    )
                }
            } else {
                items(pinned, key = { it.entryID }) { e -> entryCard(e, vm.healthMap[e.entryID], { vm.openDetail(e) }, { vm.togglePin(e) }) }
                if (pinned.isNotEmpty() && others.isNotEmpty() && !filtering && q.isEmpty()) {
                    item(key = "allHeader") { Text("All credentials", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 8.dp)) }
                }
                items(others, key = { it.entryID }) { e -> entryCard(e, vm.healthMap[e.entryID], { vm.openDetail(e) }, { vm.togglePin(e) }) }
            }

            item(key = "summary") {
                Text(
                    "${vm.entries.size} saved • encrypted on this device • offline",
                    style = MaterialTheme.typography.labelSmall, color = MUTED,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
        }
    }

    if (showGenerator) {
        generatorSheet(startInPINMode = false, onUse = null, onCopy = { vm.copySecret("Generated", it) }, onDismiss = { showGenerator = false })
    }
}

private fun greeting(): String = when (Calendar.getInstance().get(Calendar.HOUR_OF_DAY)) {
    in 5..11 -> "Good morning"
    in 12..16 -> "Good afternoon"
    else -> "Good evening"
}

@Composable
private fun categoryTile(tile: HomeTile, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Card(
        onClick = onClick,
        shape = TILE_SHAPE,
        colors = CardDefaults.cardColors(containerColor = tile.colors.background, contentColor = tile.colors.foreground),
        border = if (selected) BorderStroke(2.dp, tile.colors.foreground) else null,
        modifier = modifier.height(92.dp),
    ) {
        Column(Modifier.fillMaxSize().padding(14.dp), verticalArrangement = Arrangement.SpaceBetween) {
            Text(tile.emoji, fontSize = 22.sp)
            Column {
                Text(tile.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("${tile.count} saved", style = MaterialTheme.typography.labelSmall, color = tile.colors.foreground.copy(alpha = 0.7f))
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun entryCard(entry: Entry, health: Health?, onClick: () -> Unit, onTogglePin: () -> Unit) {
    Card(
        onClick = onClick, shape = SOFT_SHAPE, colors = softCardColors(), elevation = softCardElevation(),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(Modifier.padding(start = 12.dp, top = 10.dp, bottom = 10.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            categoryAvatar(entry.category, 42.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(entry.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val subtitle = if (entry.category == Category.EMAIL) entry.category.label else entry.username.ifEmpty { entry.appUsername }.ifEmpty { entry.category.label }
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MUTED, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (health?.needsAttention == true) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 2.dp)) {
                        if (health.weak) pillTag("weak", BADGE_WEAK)
                        if (health.reused) pillTag("reused", BADGE_REUSED)
                        if (health.old) pillTag("${PasswordTools.OLD_AFTER_DAYS}d+ old", BADGE_OLD)
                    }
                }
            }
            IconButton(onClick = onTogglePin) {
                Icon(
                    if (entry.pinned) Icons.Default.Star else Icons.Default.StarBorder,
                    contentDescription = if (entry.pinned) "Unpin" else "Pin",
                    tint = if (entry.pinned) ORANGE else STAR_OFF,
                )
            }
        }
    }
}

/** White bar with rounded top corners and a raised orange "+" in the middle. */
@Composable
private fun homeBottomBar(onHome: () -> Unit, onGenerator: () -> Unit, onAdd: () -> Unit, onSettings: () -> Unit, onLock: () -> Unit) {
    Surface(color = CARD_WHITE, shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp), shadowElevation = 12.dp) {
        Row(
            Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 8.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceAround, verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onHome) { Icon(Icons.Default.Home, contentDescription = "Home", tint = ORANGE) }
            IconButton(onClick = onGenerator) { Icon(Icons.Default.Key, contentDescription = "Password generator", tint = MUTED) }
            FilledIconButton(
                onClick = onAdd, shape = RoundedCornerShape(16.dp),
                colors = IconButtonDefaults.filledIconButtonColors(containerColor = ORANGE, contentColor = CARD_WHITE),
                modifier = Modifier.size(52.dp),
            ) { Icon(Icons.Default.Add, contentDescription = "Add credential", modifier = Modifier.size(28.dp)) }
            IconButton(onClick = onSettings) { Icon(Icons.Default.Settings, contentDescription = "Settings", tint = MUTED) }
            IconButton(onClick = onLock) { Icon(Icons.Default.Lock, contentDescription = "Lock now", tint = MUTED) }
        }
    }
}
