package com.onelock.vault

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity

private val timeoutOptions = listOf(30_000L to "30 s", 60_000L to "60 s", 180_000L to "3 min")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun settingsScreen(vm: VaultViewModel, activity: FragmentActivity, onExport: () -> Unit, onRestore: () -> Unit) {
    var confirmWipe by remember { mutableStateOf(false) }
    BackHandler { vm.closeSettings() }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text("Settings") },
                colors = androidx.compose.material3.TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                navigationIcon = { IconButton(onClick = { vm.closeSettings() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") } },
            )
        },
    ) { pad ->
        Column(
            Modifier.padding(pad).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            sectionCard("Auto-lock") {
                Text("The vault always locks the moment the app leaves the screen. It also locks after this much inactivity:")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    timeoutOptions.forEach { (millis, label) ->
                        FilterChip(selected = vm.idleTimeoutMillis == millis, onClick = { vm.setIdleTimeout(millis) }, label = { Text(label) })
                    }
                }
            }

            sectionCard("Unlock") {
                settingRow(
                    "Biometric unlock", "Fingerprint or face, backed by the Android Keystore.",
                    checked = vm.biometricEnabled, enabled = vm.biometric.isAvailable,
                ) { on -> if (on) vm.enableBiometric(activity) else vm.disableBiometric() }
                if (!vm.biometric.isAvailable) {
                    Text("No strong biometric is enrolled on this device.", style = MaterialTheme.typography.labelSmall)
                }
                settingRow(
                    "Wipe after 10 failed attempts", "Deletes all local data after 10 wrong master passwords in a row. Off by default.",
                    checked = vm.wipeEnabled, enabled = true,
                ) { on -> if (on) confirmWipe = true else vm.changeWipeEnabled(false) }
            }

            sectionCard("Backup & restore") {
                Text(
                    if (vm.hasUnsavedBackupChanges) "You have changes that are not in a backup yet." else "Your latest backup is up to date.",
                    color = if (vm.hasUnsavedBackupChanges) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                )
                Button(onClick = onExport, modifier = Modifier.fillMaxWidth()) { Text("Export encrypted backup (.onelock)") }
                OutlinedButton(onClick = onRestore, modifier = Modifier.fillMaxWidth()) { Text("Restore from backup") }
                Text(
                    "Backups are encrypted with your master password. Store them in Google Drive or Downloads; the app itself never goes online.",
                    style = MaterialTheme.typography.labelSmall,
                )
            }
        }
    }

    if (confirmWipe) {
        AlertDialog(
            onDismissRequest = { confirmWipe = false },
            title = { Text("Enable wipe on failed attempts?") },
            text = { Text("After 10 consecutive wrong master passwords, ALL vault data on this phone is permanently deleted. Keep an up-to-date backup.") },
            confirmButton = { TextButton(onClick = { vm.changeWipeEnabled(true); confirmWipe = false }) { Text("Enable", color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton(onClick = { confirmWipe = false }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun settingRow(title: String, subtitle: String, checked: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        androidx.compose.foundation.layout.Spacer(Modifier.width(12.dp))
        Switch(checked = checked, onCheckedChange = onChange, enabled = enabled)
    }
}
