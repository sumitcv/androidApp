package com.nutrigap.UI.AddFood

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TimePickerDefaults
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.nutrigap.UI.Caption
import com.nutrigap.UI.ChipGrid
import com.nutrigap.UI.PaperChip
import com.nutrigap.UI.PaperTextField
import com.nutrigap.UI.Theme.Paper
import com.nutrigap.UI.Theme.PaperShapes

private val CUSTOM_UNITS = listOf("Plate", "Bowl", "Katori", "Piece", "Glass", "Serving")

/** Create a food that's missing from the catalog, e.g. a local dish or a restaurant item. */
@Composable
fun CustomFoodDialog(
    initialName: String,
    onDismiss: () -> Unit,
    onSave: (name: String, unit: String, kcal: Int, protein: Double) -> Unit
) {
    var name by remember { mutableStateOf(initialName.replaceFirstChar { it.uppercase() }) }
    var unit by remember { mutableStateOf("Plate") }
    var kcalText by remember { mutableStateOf("") }
    var proteinText by remember { mutableStateOf("") }
    val kcal = kcalText.toIntOrNull()?.takeIf { it in 1..3000 }
    val protein = if (proteinText.isBlank()) 0.0 else proteinText.toDoubleOrNull()?.takeIf { it in 0.0..200.0 }
    val valid = name.isNotBlank() && kcal != null && protein != null

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Paper.card,
        shape = PaperShapes.card,
        title = { Text("Create Food", style = MaterialTheme.typography.headlineMedium, color = Paper.ink) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                PaperTextField(name, { name = it }, "Food name", Modifier.fillMaxWidth())
                Caption("Serving unit")
                ChipGrid(CUSTOM_UNITS, columns = 3) { option, cellModifier ->
                    PaperChip(option, unit == option, { unit = option }, cellModifier, height = 40.dp)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PaperTextField(kcalText, { kcalText = it }, "Calories", Modifier.weight(1f), suffix = "kcal", numeric = true)
                    PaperTextField(proteinText, { proteinText = it }, "Protein", Modifier.weight(1f), suffix = "g", numeric = true, decimal = true)
                }
                Caption("Per 1 ${unit.lowercase()}. Saved on this phone and shows up in search next time.")
            }
        },
        confirmButton = {
            TextButton(enabled = valid, onClick = { onSave(name.trim(), unit, kcal!!, protein!!) }) {
                Text("Save & Add", style = MaterialTheme.typography.labelLarge, color = if (valid) Paper.forestGreen else Paper.inkSoft)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", style = MaterialTheme.typography.labelLarge, color = Paper.inkSoft)
            }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MealTimeDialog(hour: Int, minute: Int, onDismiss: () -> Unit, onConfirm: (Int, Int) -> Unit) {
    val state = rememberTimePickerState(initialHour = hour, initialMinute = minute, is24Hour = false)
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Paper.card,
        shape = PaperShapes.card,
        title = { Text("When did you eat?", style = MaterialTheme.typography.headlineMedium, color = Paper.ink) },
        text = {
            Column {
                Spacer(Modifier.height(4.dp))
                TimePicker(
                    state = state,
                    colors = TimePickerDefaults.colors(
                        clockDialColor = Paper.background,
                        selectorColor = Paper.forestGreen,
                        containerColor = Paper.card,
                        periodSelectorSelectedContainerColor = Paper.greenWash,
                        periodSelectorSelectedContentColor = Paper.forestGreen,
                        periodSelectorBorderColor = Paper.ink,
                        timeSelectorSelectedContainerColor = Paper.greenWash,
                        timeSelectorSelectedContentColor = Paper.forestGreen,
                        timeSelectorUnselectedContainerColor = Paper.background
                    )
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(state.hour, state.minute) }) {
                Text("OK", style = MaterialTheme.typography.labelLarge, color = Paper.forestGreen)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", style = MaterialTheme.typography.labelLarge, color = Paper.inkSoft)
            }
        }
    )
}
