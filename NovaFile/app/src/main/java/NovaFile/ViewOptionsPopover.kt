package com.novafile.app

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ViewList
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.TableRows
import androidx.compose.material.icons.filled.ViewHeadline
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp

fun viewModeIcon(mode: ViewMode): ImageVector = when (mode) {
    ViewMode.LIST -> Icons.AutoMirrored.Filled.ViewList
    ViewMode.DETAILED -> Icons.Filled.TableRows
    ViewMode.COMPACT -> Icons.Filled.ViewHeadline
    ViewMode.GRID -> Icons.Filled.GridView
}

private fun viewModeHint(mode: ViewMode): String = when (mode) {
    ViewMode.LIST -> "Airy rows with size / item count"
    ViewMode.DETAILED -> "Type, date, permissions, exact size"
    ViewMode.COMPACT -> "High density, see more at once"
    ViewMode.GRID -> "2–3 column cards"
}

/** `Sort` popover: sort field (name, date, size, type) and ascending / descending. */
@Composable
fun SortOptionsPopover(
    expanded: Boolean,
    onDismiss: () -> Unit,
    field: SortField,
    descending: Boolean,
    onSort: (SortField, Boolean) -> Unit
) {
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        Column(modifier = Modifier.widthIn(min = 240.dp).padding(horizontal = 16.dp, vertical = 8.dp)) {
            Text("Sort by", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
            SortField.entries.forEach { option ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onSort(option, descending) }
                        .padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    RadioButton(selected = field == option, onClick = null)
                    Text(option.label, style = MaterialTheme.typography.bodyLarge)
                }
            }
            HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = !descending,
                    onClick = { onSort(field, false) },
                    label = { Text(if (field == SortField.DATE) "Oldest first" else if (field == SortField.SIZE) "Smallest first" else "A → Z") }
                )
                FilterChip(
                    selected = descending,
                    onClick = { onSort(field, true) },
                    label = { Text(if (field == SortField.DATE) "Newest first" else if (field == SortField.SIZE) "Largest first" else "Z → A") }
                )
            }
            Text(
                "Folders always stay on top",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 8.dp)
            )
        }
    }
}

/** `View` popover: 4 view modes plus a live icon-size slider with S / M / L / XL presets. */
@Composable
fun ViewOptionsPopover(
    expanded: Boolean,
    onDismiss: () -> Unit,
    viewMode: ViewMode,
    iconScale: Float,
    showThumbnails: Boolean,
    onViewMode: (ViewMode) -> Unit,
    onIconScale: (Float) -> Unit,
    onShowThumbnails: (Boolean) -> Unit
) {
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        Column(modifier = Modifier.widthIn(min = 300.dp, max = 340.dp).padding(horizontal = 16.dp, vertical = 8.dp)) {
            Text("View mode", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.height(4.dp))
            ViewMode.entries.forEach { mode ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onViewMode(mode) }
                        .padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    RadioButton(selected = viewMode == mode, onClick = null)
                    Icon(viewModeIcon(mode), contentDescription = null)
                    Column {
                        Text(mode.label, style = MaterialTheme.typography.bodyLarge)
                        Text(
                            viewModeHint(mode),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
            HorizontalDivider(modifier = Modifier.padding(vertical = 10.dp))
            Text("Folder & icon size", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
            Slider(
                value = iconScale,
                onValueChange = onIconScale,
                valueRange = MIN_ICON_SCALE..MAX_ICON_SCALE
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                IconSizePreset.entries.forEach { preset ->
                    FilterChip(
                        selected = IconSizePreset.matching(iconScale) == preset,
                        onClick = { onIconScale(preset.scale) },
                        label = { Text(preset.label) }
                    )
                }
            }
            HorizontalDivider(modifier = Modifier.padding(vertical = 10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Thumbnails", style = MaterialTheme.typography.bodyLarge)
                    Text(
                        "Preview images, videos and PDFs",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(checked = showThumbnails, onCheckedChange = onShowThumbnails)
            }
            Spacer(Modifier.height(6.dp))
        }
    }
}
