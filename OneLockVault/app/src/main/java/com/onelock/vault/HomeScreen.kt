package com.onelock.vault

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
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

private val badgeWeak = Color(0xFFB91C1C)
private val badgeReused = Color(0xFFB45309)
private val badgeOld = Color(0xFF92400E)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun homeScreen(vm: VaultViewModel, onExport: () -> Unit) {
    var showGenerator by remember { mutableStateOf(false) }
    val attentionCount = vm.healthMap.values.count { it.needsAttention }
    val q = vm.query.trim()

    val filtered = vm.entries.filter { e ->
        (vm.categoryFilter == null || e.category == vm.categoryFilter) &&
            (!vm.attentionOnly || vm.healthMap[e.entryID]?.needsAttention == true) &&
            (q.isEmpty() || e.title.contains(q, true) || e.username.contains(q, true) || e.appUsername.contains(q, true) ||
                e.appName.contains(q, true) || e.webURL.contains(q, true) || e.category.label.contains(q, true))
    }.sortedBy { it.title.lowercase() }
    val pinned = filtered.filter { it.pinned }
    val others = filtered.filter { !it.pinned }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text("OneLock Vault") },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                actions = {
                    IconButton(onClick = { showGenerator = true }) { Icon(Icons.Default.Key, contentDescription = "Password generator") }
                    IconButton(onClick = { vm.openSettings() }) { Icon(Icons.Default.Settings, contentDescription = "Settings") }
                    IconButton(onClick = { vm.lock() }) { Icon(Icons.Default.Lock, contentDescription = "Lock now") }
                },
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { vm.startNewEntry() },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                icon = { Icon(Icons.Default.Add, contentDescription = null) },
                text = { Text("Add") },
            )
        },
    ) { pad ->
        Column(Modifier.padding(pad)) {
            AnimatedVisibility(vm.hasUnsavedBackupChanges) {
                Card(
                    onClick = onExport, shape = RoundedCornerShape(10.dp), colors = paperCardColors(),
                    elevation = paperCardElevation(), border = paperBorder(),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                ) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Icon(Icons.Default.Backup, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Text("Vault updated — Tap to save encrypted backup", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }

            OutlinedTextField(
                value = vm.query, onValueChange = { vm.query = it; vm.ping() },
                placeholder = { Text("search title, username, category") },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                trailingIcon = {
                    if (vm.query.isNotEmpty()) IconButton(onClick = { vm.query = "" }) { Icon(Icons.Default.Close, contentDescription = "Clear search") }
                },
                singleLine = true, shape = RoundedCornerShape(10.dp),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
            )

            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    FilterChip(selected = vm.categoryFilter == null && !vm.attentionOnly,
                        onClick = { vm.categoryFilter = null; vm.attentionOnly = false }, label = { Text("All") })
                }
                if (attentionCount > 0) item {
                    FilterChip(selected = vm.attentionOnly, onClick = { vm.attentionOnly = !vm.attentionOnly },
                        leadingIcon = { Icon(Icons.Default.Warning, contentDescription = null, tint = badgeReused) },
                        label = { Text("attention ($attentionCount)") })
                }
                items(Category.entries.toList()) { c ->
                    FilterChip(selected = vm.categoryFilter == c,
                        onClick = { vm.categoryFilter = if (vm.categoryFilter == c) null else c }, label = { Text(c.shortLabel) })
                }
            }

            if (filtered.isEmpty()) {
                Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
                    Text(
                        if (vm.entries.isEmpty()) "Nothing saved yet.\nTap \"Add\" to store your first credential."
                        else "Nothing matches your search or filter.",
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 96.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (pinned.isNotEmpty()) {
                        item(key = "pinnedHeader") { Text("PINNED", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary) }
                        items(pinned, key = { it.entryID }) { e -> entryCard(e, vm.healthMap[e.entryID], { vm.openDetail(e) }, { vm.togglePin(e) }) }
                        item(key = "allHeader") { Text("ALL", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary) }
                    }
                    items(others, key = { it.entryID }) { e -> entryCard(e, vm.healthMap[e.entryID], { vm.openDetail(e) }, { vm.togglePin(e) }) }
                    item(key = "summary") {
                        Text(
                            "${vm.entries.size} saved • encrypted on this device • offline",
                            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                    }
                }
            }
        }
    }

    if (showGenerator) {
        generatorSheet(startInPINMode = false, onUse = null, onCopy = { vm.copySecret("Generated", it) }, onDismiss = { showGenerator = false })
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun entryCard(entry: Entry, health: Health?, onClick: () -> Unit, onTogglePin: () -> Unit) {
    Card(
        onClick = onClick, shape = RoundedCornerShape(12.dp), colors = paperCardColors(),
        elevation = paperCardElevation(), border = paperBorder(),
        modifier = Modifier.fillMaxWidth().animateContentSize(),
    ) {
        Row(Modifier.padding(start = 14.dp, top = 12.dp, bottom = 12.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            categoryAvatar(entry.category)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(entry.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val subtitle = if (entry.category == Category.EMAIL) "" else entry.username.ifEmpty { entry.appUsername }
                if (subtitle.isNotEmpty()) {
                    Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    badge(entry.category.shortLabel, MaterialTheme.colorScheme.primary)
                    if (health?.weak == true) badge("weak", badgeWeak)
                    if (health?.reused == true) badge("reused", badgeReused)
                    if (health?.old == true) badge("${PasswordTools.OLD_AFTER_DAYS}d+ old", badgeOld)
                }
            }
            IconButton(onClick = onTogglePin) {
                Icon(
                    if (entry.pinned) Icons.Default.Star else Icons.Default.StarBorder,
                    contentDescription = if (entry.pinned) "Unpin" else "Pin",
                    tint = if (entry.pinned) INK_BLUE else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun badge(text: String, color: Color) {
    Surface(shape = RoundedCornerShape(6.dp), color = color.copy(alpha = 0.10f)) {
        Text(text, Modifier.padding(horizontal = 8.dp, vertical = 2.dp), style = MaterialTheme.typography.labelSmall, color = color)
    }
}
