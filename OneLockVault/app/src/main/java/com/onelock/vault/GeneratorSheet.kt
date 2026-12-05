package com.onelock.vault

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

/** Password / PIN generator bottom sheet. [onUse] is null when opened from the home screen (copy only). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun generatorSheet(
    startInPINMode: Boolean,
    onUse: ((String) -> Unit)?,
    onCopy: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var pinMode by remember { mutableStateOf(startInPINMode) }
    var length by remember { mutableFloatStateOf(20f) }
    var pinDigits by remember { mutableIntStateOf(6) }
    var upper by remember { mutableStateOf(true) }
    var lower by remember { mutableStateOf(true) }
    var digits by remember { mutableStateOf(true) }
    var symbols by remember { mutableStateOf(true) }
    var ambiguous by remember { mutableStateOf(true) }
    var nonce by remember { mutableIntStateOf(0) }

    val result = remember(pinMode, length, pinDigits, upper, lower, digits, symbols, ambiguous, nonce) {
        if (pinMode) PasswordTools.generatePIN(pinDigits)
        else PasswordTools.generatePassword(length.roundToInt(), upper, lower, digits, symbols, ambiguous)
    }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 16.dp).navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Generator", style = MaterialTheme.typography.titleLarge)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = !pinMode, onClick = { pinMode = false }, label = { Text("Password") })
                FilterChip(selected = pinMode, onClick = { pinMode = true }, label = { Text("PIN") })
            }

            Text(result, style = MaterialTheme.typography.headlineSmall, fontFamily = FontFamily.Monospace, modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp))
            if (!pinMode) strengthMeter(result)

            if (pinMode) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = pinDigits == 4, onClick = { pinDigits = 4 }, label = { Text("4-digit") })
                    FilterChip(selected = pinDigits == 6, onClick = { pinDigits = 6 }, label = { Text("6-digit") })
                }
            } else {
                Text("Length: ${length.roundToInt()}")
                Slider(value = length, onValueChange = { length = it }, valueRange = 8f..32f, steps = 23)
                toggleRow("Uppercase (A-Z)", upper) { upper = it }
                toggleRow("Lowercase (a-z)", lower) { lower = it }
                toggleRow("Digits (0-9)", digits) { digits = it }
                toggleRow("Symbols (!@#\$...)", symbols) { symbols = it }
                toggleRow("Exclude ambiguous (0/O, 1/l/I)", ambiguous) { ambiguous = it }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                FilledTonalButton(onClick = { nonce++ }) {
                    Icon(Icons.Default.Refresh, contentDescription = null)
                    Text("  Regenerate")
                }
                FilledTonalButton(onClick = { onCopy(result) }) {
                    Icon(Icons.Default.ContentCopy, contentDescription = null)
                    Text("  Copy")
                }
                if (onUse != null) Button(onClick = { onUse(result) }) { Text("Use") }
            }
        }
    }
}

@Composable
private fun toggleRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label)
        Switch(checked = checked, onCheckedChange = onChange)
    }
}
