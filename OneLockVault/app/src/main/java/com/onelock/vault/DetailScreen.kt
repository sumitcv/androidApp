package com.onelock.vault

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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

    Scaffold(containerColor = MaterialTheme.colorScheme.background, contentWindowInsets = WindowInsets(0)) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState())) {
            detailHeader(
                entry,
                onBack = { vm.closeDetail() },
                onPin = { vm.togglePin(entry) },
                onEdit = { vm.editEntry(entry) },
                onDelete = { showDelete = true },
            )

            Column(
                Modifier.padding(horizontal = 20.dp, vertical = 16.dp).navigationBarsPadding(),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                sections.forEach { (section, sectionRows) ->
                    sectionCard(section ?: "Credentials", emoji = when (section) { "Website" -> "🌐"; "App" -> "📱"; else -> "🔐" }) {
                        sectionRows.forEachIndexed { index, row ->
                            if (index > 0) HorizontalDivider(color = HAIRLINE)
                            credentialRow(row.label, row.value, row.secret) { vm.copySecret(row.label, row.value) }
                        }
                    }
                }

                if (entry.extras.isNotEmpty()) {
                    sectionCard("More credentials", emoji = "🗝️") {
                        entry.extras.forEachIndexed { index, extra ->
                            if (index > 0) HorizontalDivider(color = HAIRLINE)
                            val label = if (extra.type == ExtraType.QA) extra.label.ifBlank { "Security question" } else extra.label.ifBlank { "Credential" }
                            credentialRow(label, extra.value, secret = true) { vm.copySecret(label, extra.value) }
                        }
                    }
                }

                if (entry.history.isNotEmpty()) {
                    sectionCard("Password history", emoji = "🕘") {
                        Row(
                            Modifier.fillMaxWidth().clickable { historyOpen = !historyOpen },
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text("${entry.history.size} archived", style = MaterialTheme.typography.bodyMedium, color = MUTED)
                            Icon(if (historyOpen) Icons.Default.ExpandLess else Icons.Default.ExpandMore, contentDescription = "Toggle history", tint = MUTED)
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
                    "Created ${formatTime(entry.createdAt)} • Updated ${formatTime(entry.updatedAt)}",
                    style = MaterialTheme.typography.labelSmall, color = MUTED,
                    modifier = Modifier.padding(top = 4.dp, bottom = 8.dp),
                )
            }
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

/** Category-coloured header with rounded bottom corners: actions, emoji tile, title and tags. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun detailHeader(entry: Entry, onBack: () -> Unit, onPin: () -> Unit, onEdit: () -> Unit, onDelete: () -> Unit) {
    val colors = categoryColors(entry.category)
    Column(
        Modifier.fillMaxWidth()
            .background(colors.background, RoundedCornerShape(bottomStart = 32.dp, bottomEnd = 32.dp))
            .statusBarsPadding()
            .padding(start = 8.dp, end = 8.dp, bottom = 24.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = INK) }
            Spacer(Modifier.weight(1f))
            IconButton(onClick = onPin) {
                Icon(if (entry.pinned) Icons.Default.Star else Icons.Default.StarBorder, contentDescription = "Pin to top", tint = if (entry.pinned) ORANGE else INK)
            }
            IconButton(onClick = onEdit) { Icon(Icons.Default.Edit, contentDescription = "Edit", tint = INK) }
            IconButton(onClick = onDelete) { Icon(Icons.Default.Delete, contentDescription = "Delete", tint = MaterialTheme.colorScheme.error) }
        }
        Column(Modifier.padding(horizontal = 12.dp)) {
            categoryAvatar(entry.category, 56.dp, background = CARD_WHITE)
            Text(
                entry.title, style = MaterialTheme.typography.headlineSmall, color = INK,
                modifier = Modifier.padding(top = 12.dp),
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 8.dp)) {
                pillTag(entry.category.label, colors.foreground, CARD_WHITE)
                if (entry.category == Category.WEBSITE_APP) pillTag(entry.accessKind.label, colors.foreground, CARD_WHITE)
                if (entry.password.isNotEmpty()) {
                    val strength = PasswordTools.strengthOf(entry.password)
                    pillTag(if (strength == Strength.STRONG) "Strong ✓" else strength.label, strengthColor(strength), CARD_WHITE)
                }
            }
        }
    }
}
