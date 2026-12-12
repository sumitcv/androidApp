package com.novafile.app

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.Compress
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DriveFileRenameOutline
import androidx.compose.material.icons.filled.FolderZip
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Unarchive
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AssistChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp

/**
 * Bottom dock. A slim selection helper bar appears only while items are selected (count, clear,
 * contextual Color / Hide / Pin), above two rows: core file operations and archive operations.
 */
@Composable
fun DirectActionAndArchiveDock(
    selected: List<FileEntry>,
    clipboard: ClipboardState?,
    busy: Boolean,
    onClearSelection: () -> Unit,
    onSelectAll: () -> Unit,
    onColor: () -> Unit,
    onToggleHidden: () -> Unit,
    onPin: () -> Unit,
    onCut: () -> Unit,
    onCopy: () -> Unit,
    onPaste: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
    onZip: () -> Unit,
    onUnzip: () -> Unit,
    onTar: () -> Unit,
    onTarGz: () -> Unit,
    onUntar: () -> Unit,
    onGunzip: () -> Unit,
    modifier: Modifier = Modifier
) {
    val hasSelection = selected.isNotEmpty()
    val allFolders = hasSelection && selected.all { it.isDirectory }
    val allHidden = hasSelection && selected.all { it.isHidden }
    val canUnzip = hasSelection && selected.any { it.isZip }
    val canUntar = hasSelection && selected.any { it.isTar || it.isTarGz }
    val canGunzip = hasSelection && selected.any { it.isGzip }

    Surface(modifier = modifier, color = MaterialTheme.colorScheme.surface, tonalElevation = 3.dp, shadowElevation = 6.dp) {
        Column(modifier = Modifier.navigationBarsPadding()) {
            AnimatedVisibility(visible = hasSelection) {
                Column {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            "${selected.size} selected",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                        TextButton(onClick = onSelectAll) { Text("All") }
                        TextButton(onClick = onClearSelection) { Text("Clear") }
                        if (allFolders) {
                            AssistChip(
                                onClick = onColor,
                                label = { Text("Color") },
                                leadingIcon = { Icon(Icons.Filled.Palette, contentDescription = null, modifier = Modifier.size(18.dp)) }
                            )
                        }
                        if (selected.size == 1 && allFolders) {
                            AssistChip(
                                onClick = onPin,
                                label = { Text("Pin") },
                                leadingIcon = { Icon(Icons.Filled.PushPin, contentDescription = null, modifier = Modifier.size(18.dp)) }
                            )
                        }
                        AssistChip(
                            onClick = onToggleHidden,
                            label = { Text(if (allHidden) "Unhide" else "Hide") },
                            leadingIcon = {
                                Icon(
                                    if (allHidden) Icons.Filled.Visibility else Icons.Filled.VisibilityOff,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        )
                    }
                    HorizontalDivider()
                }
            }

            // Row 1: core file operations
            Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 2.dp)) {
                DockButton(Icons.Filled.ContentCut, "Cut", hasSelection && !busy, onCut)
                DockButton(Icons.Filled.ContentCopy, "Copy", hasSelection && !busy, onCopy)
                DockButton(
                    Icons.Filled.ContentPaste,
                    if (clipboard != null) "Paste (${clipboard.paths.size})" else "Paste",
                    clipboard != null && !busy,
                    onPaste
                )
                DockButton(Icons.Filled.DriveFileRenameOutline, "Rename", selected.size == 1 && !busy, onRename)
                DockButton(Icons.Filled.Delete, "Delete", hasSelection && !busy, onDelete)
            }
            HorizontalDivider(modifier = Modifier.padding(horizontal = 12.dp))
            // Row 2: archive operations (long-press TAR for .tar.gz)
            Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 2.dp)) {
                DockButton(Icons.Filled.FolderZip, "ZIP", hasSelection && !busy, onZip)
                DockButton(Icons.Filled.Unarchive, "UNZIP", canUnzip && !busy, onUnzip)
                DockButton(Icons.Filled.Inventory2, "TAR", hasSelection && !busy, onTar, onLongClick = onTarGz)
                DockButton(Icons.Filled.Archive, "UNTAR", canUntar && !busy, onUntar)
                DockButton(Icons.Filled.Compress, "GUNZIP", canGunzip && !busy, onGunzip)
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun RowScope.DockButton(
    icon: ImageVector,
    label: String,
    enabled: Boolean,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null
) {
    val tint = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.35f)
    Column(
        modifier = Modifier
            .weight(1f)
            .clip(RoundedCornerShape(12.dp))
            .combinedClickable(enabled = enabled, onClick = onClick, onLongClick = onLongClick)
            .padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(22.dp))
        Text(label, style = MaterialTheme.typography.labelSmall, color = tint, maxLines = 1)
    }
}
