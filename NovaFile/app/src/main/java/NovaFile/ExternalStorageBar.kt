package com.novafile.app

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Eject
import androidx.compose.material.icons.filled.SdCard
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Usb
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/** Status strip listing every storage volume with its mount state and Mount / Eject actions. */
@Composable
fun ExternalStorageBar(
    volumes: List<ExternalVolume>,
    currentPath: String,
    onOpen: (ExternalVolume) -> Unit,
    onMount: (ExternalVolume) -> Unit,
    onUnmount: (ExternalVolume) -> Unit,
    safRoots: List<StorageRoot>,
    onOpenSaf: (StorageRoot) -> Unit,
    onRemoveSaf: (StorageRoot) -> Unit,
    onAddSaf: () -> Unit,
    modifier: Modifier = Modifier
) {
    val hasExternal = volumes.any { !it.isPrimary }
    Surface(modifier = modifier, color = MaterialTheme.colorScheme.surface) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            LazyRow(
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                items(volumes, key = { it.id }) { volume ->
                    val isCurrent = volume.path != null && StoragePaths.isWithin(currentPath, volume.path)
                    Surface(
                        onClick = { onOpen(volume) },
                        shape = RoundedCornerShape(12.dp),
                        color = if (isCurrent) MaterialTheme.colorScheme.secondaryContainer
                        else MaterialTheme.colorScheme.surfaceVariant
                    ) {
                        Row(
                            modifier = Modifier.padding(start = 10.dp, end = if (volume.isRemovable) 2.dp else 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = when {
                                    !volume.isRemovable -> Icons.Filled.Storage
                                    volume.label.contains("usb", ignoreCase = true) -> Icons.Filled.Usb
                                    else -> Icons.Filled.SdCard
                                },
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = if (volume.isPrimary) "Internal storage" else volume.label,
                                    style = MaterialTheme.typography.labelLarge,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "  ●",
                                    color = if (volume.isMounted) Color(0xFF2E7D32) else MaterialTheme.colorScheme.outline,
                                    style = MaterialTheme.typography.labelSmall
                                )
                                Text(
                                    text = " ${volume.statusLabel}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1
                                )
                            }
                            if (volume.isRemovable) {
                                if (volume.isMounted) {
                                    IconButton(onClick = { onUnmount(volume) }, modifier = Modifier.size(32.dp)) {
                                        Icon(Icons.Filled.Eject, contentDescription = "Eject ${volume.label}", modifier = Modifier.size(18.dp))
                                    }
                                } else {
                                    TextButton(onClick = { onMount(volume) }) { Text("Mount") }
                                }
                            }
                        }
                    }
                }
                items(safRoots, key = { "saf_${it.path}" }) { root ->
                    val isCurrent = StoragePaths.isWithin(currentPath, root.path)
                    Surface(
                        onClick = { onOpenSaf(root) },
                        shape = RoundedCornerShape(12.dp),
                        color = if (isCurrent) MaterialTheme.colorScheme.secondaryContainer
                        else MaterialTheme.colorScheme.surfaceVariant
                    ) {
                        Row(
                            modifier = Modifier.padding(start = 10.dp, end = 2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Filled.SdCard, contentDescription = null, modifier = Modifier.size(18.dp))
                            Text(
                                text = root.label,
                                style = MaterialTheme.typography.labelLarge,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
                            )
                            Text(
                                text = "SAF",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            IconButton(onClick = { onRemoveSaf(root) }, modifier = Modifier.size(32.dp)) {
                                Icon(Icons.Filled.Close, contentDescription = "Remove access to ${root.label}", modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }
                item(key = "add_saf") {
                    TextButton(onClick = onAddSaf) { Text("+ Grant access") }
                }
            }
            if (!hasExternal && safRoots.isEmpty()) {
                Text(
                    "No external device",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 8.dp)
                )
            }
        }
    }
}
