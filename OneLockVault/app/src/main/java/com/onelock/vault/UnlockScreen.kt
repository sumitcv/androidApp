package com.onelock.vault

import androidx.compose.foundation.background
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.LifecycleResumeEffect

@Composable
fun unlockScreen(vm: VaultViewModel, activity: FragmentActivity) {
    var password by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    val setup = !vm.vaultExists

    // Offer the biometric prompt once each time the lock screen appears and the app is in the foreground.
    LifecycleResumeEffect(vm.vaultExists, vm.biometricEnabled) {
        if (!setup && vm.biometricEnabled && !vm.biometricAutoPromptDone) {
            vm.biometricAutoPromptDone = true
            vm.unlockWithBiometric(activity)
        }
        onPauseOrDispose { }
    }

    fun submit() {
        if (password.isEmpty() || vm.busy) return
        if (setup) vm.createVault(password, confirm) else { vm.unlock(password); password = "" }
    }

    Scaffold { pad ->
        Column(
            Modifier.fillMaxSize().padding(pad).padding(24.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            androidx.compose.foundation.layout.Box(
                Modifier.size(88.dp)
                    .clip(androidx.compose.foundation.shape.CircleShape)
                    .background(MaterialTheme.colorScheme.primary),
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Default.Lock, contentDescription = null, tint = androidx.compose.ui.graphics.Color.White, modifier = Modifier.size(44.dp)) }
            Spacer(Modifier.height(8.dp))
            Text("OneLock Vault", style = MaterialTheme.typography.headlineMedium)
            Text(
                if (setup) "Create a master password (at least 10 characters).\nIt encrypts everything and cannot be recovered if you forget it."
                else "Enter your master password to unlock",
                textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(vertical = 12.dp),
            )

            OutlinedTextField(
                password, { password = it; vm.ping() }, label = { Text("Master password") }, singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = if (setup) ImeAction.Next else ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { submit() }),
                modifier = Modifier.fillMaxWidth(),
            )
            if (setup) {
                strengthMeter(password, Modifier.padding(top = 6.dp))
                OutlinedTextField(
                    confirm, { confirm = it }, label = { Text("Confirm master password") }, singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { submit() }),
                    modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                )
            }

            Button(
                onClick = { submit() }, enabled = !vm.busy && password.isNotEmpty(),
                modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
            ) { Text(if (setup) "Create vault" else "Unlock") }

            if (!setup && vm.biometricEnabled) {
                OutlinedButton(
                    onClick = { vm.unlockWithBiometric(activity) }, enabled = !vm.busy,
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                ) {
                    Icon(Icons.Default.Fingerprint, contentDescription = null)
                    Text("  Unlock with biometrics")
                }
            }

            if (!setup && vm.wipeEnabled && vm.failedAttempts > 0) {
                Text(
                    "${vm.failedAttempts} failed attempt(s). The vault is wiped after 10.",
                    color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(top = 12.dp),
                )
            }
            if (vm.busy) CircularProgressIndicator(Modifier.padding(top = 20.dp))
        }
    }
}
