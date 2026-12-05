package com.onelock.vault

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** Read-only view: shows only what was saved. No empty boxes. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun detailScreen(vm: VaultViewModel) {
    val entry = vm.entries.firstOrNull { it.entryID == vm.viewingID }
    if (entry == null) {
        LaunchedEffect(Unit) { vm.closeDetail() }
        return
    }
    var showDelete by remember { mutableStateOf(false) }
    var historyOpen by remember { mutableStateOf(false) }
    BackHandler { vm.closeDetail() }

    val rows = entry.coreRows()
    val sections = rows.groupBy { it.section }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text(entry.title, maxLines = 1) },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                navigationIcon = { IconButton(onClick = { vm.closeDetail() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") } },
                actions = {
                    IconButton(onClick = { vm.togglePin(entry) }) {
                        Icon(if (entry.pinned) Icons.Default.Star else Icons.Default.StarBorder, contentDescription = "Pin to top",
                            tint = if (entry.pinned) INK_BLUE else MaterialTheme.colorScheme.onSurface)
                    }
                    IconButton(onClick = { vm.editEntry(entry) }) { Icon(Icons.Default.Edit, contentDescription = "Edit") }
                    IconButton(onClick = { showDelete = true }) { Icon(Icons.Default.Delete, contentDescription = "Delete", tint = MaterialTheme.colorScheme.error) }
                },
            )
        },
    ) { pad ->
        Column(
            Modifier.padding(pad).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                categoryAvatar(entry.category, 48.dp)
                Column {
                    Text(entry.title, style = MaterialTheme.typography.titleLarge)
                    Text(
                        if (entry.category == Category.WEBSITE_APP) "${entry.category.label} • ${entry.accessKind.label}" else entry.category.label,
                        style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            if (rows.isNotEmpty()) {
                sections.forEach { (section, sectionRows) ->
                    sectionCard(section ?: "Credentials", icon = Icons.Default.Key) {
                        sectionRows.forEachIndexed { index, row ->
                            if (index > 0) HorizontalDivider(color = HAIRLINE)
                            credentialRow(row.label, row.value, row.secret) { vm.copySecret(row.label, row.value) }
                        }
                    }
                }
            }

            if (entry.extras.isNotEmpty()) {
                sectionCard("More credentials", icon = Icons.Default.Key) {
                    entry.extras.forEachIndexed { index, extra ->
                        if (index > 0) HorizontalDivider(color = HAIRLINE)
                        val label = if (extra.type == ExtraType.QA) extra.label.ifBlank { "Security question" } else extra.label.ifBlank { "Credential" }
                        credentialRow(label, extra.value, secret = true) { vm.copySecret(label, extra.value) }
                    }
                }
            }

            if (entry.history.isNotEmpty()) {
                sectionCard("Password history", icon = Icons.Default.History) {
                    Row(
                        Modifier.fillMaxWidth().clickable { historyOpen = !historyOpen },
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text("${entry.history.size} archived", style = MaterialTheme.typography.bodyMedium)
                        Icon(if (historyOpen) Icons.Default.ExpandLess else Icons.Default.ExpandMore, contentDescription = "Toggle history")
                    }
                    if (historyOpen) {
                        entry.history.reversed().forEachIndexed { index, item ->
                            if (index > 0) HorizontalDivider(color = HAIRLINE)
                            credentialRow("${item.kind} • ${formatTime(item.archivedAt)}", item.value, secret = true) {
                                vm.copySecret(item.kind, item.value)
                            }
                        }
                    }
                }
            }

            Text(
                "created ${formatTime(entry.createdAt)} • updated ${formatTime(entry.updatedAt)}",
                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
    }

    if (showDelete) {
        AlertDialog(
            onDismissRequest = { showDelete = false },
            title = { Text("Delete \"${entry.title}\"?") },
            text = { Text("This permanently removes the credential and its password history. You can only get it back from a backup.") },
            confirmButton = { TextButton(onClick = { showDelete = false; vm.deleteEntry(entry.entryID) }) { Text("Delete", color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton(onClick = { showDelete = false }) { Text("Cancel") } },
        )
    }
}
