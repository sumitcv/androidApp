package com.novafile.app

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp

@Composable
fun NameInputDialog(
    title: String,
    initialName: String,
    confirmLabel: String,
    selectBaseNameOnly: Boolean,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var field by remember {
        val end = if (selectBaseNameOnly && initialName.lastIndexOf('.') > 0) initialName.lastIndexOf('.') else initialName.length
        mutableStateOf(TextFieldValue(initialName, TextRange(0, end)))
    }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = field,
                onValueChange = { field = it },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().focusRequester(focus)
            )
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(field.text) }, enabled = field.text.isNotBlank()) { Text(confirmLabel) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
fun DeleteConfirmDialog(names: List<String>, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (names.size == 1) "Delete \"${names.first()}\"?" else "Delete ${names.size} items?") },
        text = {
            Text(
                "This permanently removes ${if (names.size == 1) "the item" else "the items"} " +
                    "(folders include everything inside). It cannot be undone."
            )
        },
        confirmButton = {
            TextButton(onClick = onConfirm) { Text("Delete", color = MaterialTheme.colorScheme.error) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

/** Swatch picker; [onPick] receives null for "Default" (clears the custom color). */
@Composable
fun FolderColorDialog(onPick: (Int?) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Folder color") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                FOLDER_COLOR_OPTIONS.chunked(5).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        row.forEach { option ->
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(CircleShape)
                                    .background(Color(option.argb))
                                    .clickable { onPick(option.argb) },
                                contentAlignment = Alignment.Center
                            ) {}
                        }
                    }
                }
                TextButton(onClick = { onPick(null) }) { Text("Reset to default") }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
fun PasteConflictDialog(pending: PendingPaste, onResolve: (ConflictPolicy?) -> Unit) {
    AlertDialog(
        onDismissRequest = { onResolve(null) },
        title = { Text("Items already exist") },
        text = {
            Column {
                Text("${pending.conflictNames.size} item(s) already exist in the destination:")
                Spacer(Modifier.height(8.dp))
                pending.conflictNames.take(5).forEach { Text("• $it", style = MaterialTheme.typography.bodyMedium) }
                if (pending.conflictNames.size > 5) Text("… and ${pending.conflictNames.size - 5} more")
            }
        },
        confirmButton = {
            Row {
                TextButton(onClick = { onResolve(ConflictPolicy.SKIP) }) { Text("Skip") }
                TextButton(onClick = { onResolve(ConflictPolicy.KEEP_BOTH) }) { Text("Keep both") }
                TextButton(onClick = { onResolve(ConflictPolicy.OVERWRITE) }) {
                    Text("Overwrite", color = MaterialTheme.colorScheme.error)
                }
            }
        },
        dismissButton = { TextButton(onClick = { onResolve(null) }) { Text("Cancel") } }
    )
}

/** Live progress while running; completion / error confirmation once finished. */
@Composable
fun OperationDialog(operation: OperationProgress, onCancel: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = { if (operation.isFinished) onDismiss() },
        title = {
            Text(
                when {
                    operation.errorMessage != null -> "${operation.kind.label} failed"
                    operation.isFinished -> "Done"
                    else -> operation.title
                }
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                when {
                    operation.errorMessage != null ->
                        Text(operation.errorMessage, color = MaterialTheme.colorScheme.error)
                    operation.isFinished ->
                        Text(operation.resultMessage ?: "Completed")
                    else -> {
                        val fraction = operation.fraction
                        if (fraction == null) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        else LinearProgressIndicator(progress = { fraction }, modifier = Modifier.fillMaxWidth())
                        if (operation.currentItem.isNotEmpty()) {
                            Text(operation.currentItem, style = MaterialTheme.typography.bodySmall, maxLines = 1)
                        }
                        if (operation.totalBytes > 0) {
                            val isBytes = operation.kind != JobKind.DELETE
                            Text(
                                if (isBytes) "${formatSize(operation.processedBytes)} of ${formatSize(operation.totalBytes)}"
                                else "${operation.processedBytes} of ${operation.totalBytes} items",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (operation.isFinished) TextButton(onClick = onDismiss) { Text("OK") }
        },
        dismissButton = {
            if (!operation.isFinished) TextButton(onClick = onCancel) { Text("Cancel") }
        }
    )
}
