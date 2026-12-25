package com.onelock.vault

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.LifecycleResumeEffect

@Composable
fun unlockScreen(vm: VaultViewModel, activity: FragmentActivity) {
    var password by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    val setup = !vm.vaultExists
    val showBiometric = !setup && vm.biometricEnabled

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

    Scaffold(containerColor = MaterialTheme.colorScheme.background) { pad ->
        Column(
            Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 24.dp),
        ) {
            lockIllustration()

            Spacer(Modifier.height(32.dp))
            Text(if (setup) "Create your vault" else "Welcome back 👋", style = MaterialTheme.typography.headlineMedium)
            Text(
                if (setup) "Pick a master password of at least 10 characters. It encrypts everything and cannot be recovered if you forget it."
                else "Unlock to see your vault",
                style = MaterialTheme.typography.bodyMedium, color = MUTED,
                modifier = Modifier.padding(top = 4.dp, bottom = 24.dp),
            )

            OutlinedTextField(
                password, { password = it; vm.ping() }, label = { Text("Master password") }, singleLine = true,
                shape = SOFT_SHAPE, colors = softFieldColors(),
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = if (setup) ImeAction.Next else ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { submit() }),
                modifier = Modifier.fillMaxWidth(),
            )
            if (setup) {
                strengthMeter(password, Modifier.padding(top = 8.dp, start = 4.dp, end = 4.dp))
                OutlinedTextField(
                    confirm, { confirm = it }, label = { Text("Confirm master password") }, singleLine = true,
                    shape = SOFT_SHAPE, colors = softFieldColors(),
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { submit() }),
                    modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                )
            }

            Row(Modifier.fillMaxWidth().padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    onClick = { submit() }, enabled = !vm.busy && password.isNotEmpty(),
                    shape = SOFT_SHAPE,
                    colors = ButtonDefaults.buttonColors(containerColor = ORANGE, contentColor = CARD_WHITE),
                    modifier = Modifier.weight(1f).height(56.dp),
                ) { Text(if (setup) "Create vault" else "Unlock", style = MaterialTheme.typography.titleMedium) }

                if (showBiometric) {
                    FilledTonalIconButton(
                        onClick = { vm.unlockWithBiometric(activity) }, enabled = !vm.busy,
                        shape = SOFT_SHAPE,
                        colors = IconButtonDefaults.filledTonalIconButtonColors(containerColor = PEACH, contentColor = ORANGE_DARK),
                        modifier = Modifier.size(56.dp),
                    ) { Icon(Icons.Default.Fingerprint, contentDescription = "Unlock with biometrics", modifier = Modifier.size(28.dp)) }
                }
            }

            if (!setup && vm.wipeEnabled && vm.failedAttempts > 0) {
                Text(
                    "${vm.failedAttempts} failed attempt(s). The vault is wiped after 10.",
                    color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(top = 12.dp),
                )
            }
            if (vm.busy) {
                Box(Modifier.fillMaxWidth().padding(top = 20.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = ORANGE)
                }
            }
        }
    }
}

/** Peach card with two soft circles and a lock emoji. */
@Composable
private fun lockIllustration() {
    Box(
        Modifier.fillMaxWidth().height(170.dp).clip(RoundedCornerShape(32.dp)).background(PEACH),
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.size(140.dp).align(Alignment.TopEnd).offset(x = 30.dp, y = (-40).dp).clip(CircleShape).background(PEACH_DEEP))
        Box(Modifier.size(90.dp).align(Alignment.BottomStart).offset(x = (-20).dp, y = 30.dp).clip(CircleShape).background(PEACH_LIGHT))
        Text("🔐", fontSize = 56.sp)
    }
}
