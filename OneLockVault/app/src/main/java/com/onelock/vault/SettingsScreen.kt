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
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity

private val timeoutOptions = listOf(30_000L to "30 s", 60_000L to "60 s", 180_000L to "3 min")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun settingsScreen(vm: VaultViewModel, activity: FragmentActivity, onExport: () -> Unit, onRestore: () -> Unit) {
    var confirmWipe by remember { mutableStateOf(false) }
    var askNewBackupPassword by remember { mutableStateOf(false) }
    var askNewMasterPassword by remember { mutableStateOf(false) }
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
                OutlinedButton(onClick = { askNewMasterPassword = true }, modifier = Modifier.fillMaxWidth()) { Text("Change master password") }
            }

            sectionCard("Backup & restore") {
                Text(
                    if (vm.hasUnsavedBackupChanges) "You have changes that are not in a backup yet." else "Your latest backup is up to date.",
                    color = if (vm.hasUnsavedBackupChanges) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                )
                Button(onClick = onExport, modifier = Modifier.fillMaxWidth()) { Text("Export encrypted backup (.onelock)") }
                OutlinedButton(onClick = onRestore, modifier = Modifier.fillMaxWidth()) { Text("Restore from backup") }
                TextButton(onClick = { askNewBackupPassword = true }, modifier = Modifier.fillMaxWidth()) { Text("Export backup with a new password") }
                Text(
                    "Backups are encrypted with your master password. Store them in Google Drive or Downloads; the app itself never goes online.",
                    style = MaterialTheme.typography.labelSmall,
                )
            }
        }
    }

    if (askNewBackupPassword) {
        newPasswordDialog(
            title = "Backup with a new password",
            explanation = "The backup file will open with this password, for example in OneLock Vault 2. Your vault's master password does not change.",
            passwordLabel = "New backup password",
            confirmText = "Create backup",
            busy = vm.busy,
            onDismiss = { askNewBackupPassword = false },
            onConfirm = { password, confirm ->
                vm.prepareBackupWithNewPassword(password, confirm) { askNewBackupPassword = false; onExport() }
            },
        )
    }

    if (askNewMasterPassword) {
        newPasswordDialog(
            title = "Change master password",
            explanation = "Your current password is not needed because the vault is already unlocked. Every credential is encrypted again with the new password. " +
                "Old backups still open only with the old password, so export a new backup afterwards." +
                if (vm.biometricEnabled) " Fingerprint unlock will be set up again for the new password." else "",
            passwordLabel = "New master password",
            confirmText = "Change password",
            busy = vm.busy,
            onDismiss = { askNewMasterPassword = false },
            onConfirm = { password, confirm ->
                vm.changeMasterPassword(activity, password, confirm) { askNewMasterPassword = false }
            },
        )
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

/** Asks for a new password twice, with a strength meter; used for a new master password or a one-off backup password. */
@Composable
private fun newPasswordDialog(
    title: String, explanation: String, passwordLabel: String, confirmText: String,
    busy: Boolean, onDismiss: () -> Unit, onConfirm: (String, String) -> Unit,
) {
    var password by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    explanation,
                    style = MaterialTheme.typography.bodySmall, color = MUTED,
                )
                OutlinedTextField(
                    password, { password = it }, label = { Text(passwordLabel) }, singleLine = true,
                    shape = SOFT_SHAPE, colors = softFieldColors(), visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password), modifier = Modifier.fillMaxWidth(),
                )
                strengthMeter(password)
                OutlinedTextField(
                    confirm, { confirm = it }, label = { Text("Confirm password") }, singleLine = true,
                    shape = SOFT_SHAPE, colors = softFieldColors(), visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password), modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(password, confirm) }, enabled = password.isNotEmpty() && !busy) {
                Text(if (busy) "Encrypting…" else confirmText)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !busy) { Text("Cancel") } },
    )
}
