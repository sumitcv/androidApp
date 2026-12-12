package com.novafile.app

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.SdCard
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.io.File

/**
 * Collapsible folder tree. Rendered as a side panel on wide screens and as a bottom sheet on
 * phones. Shows mounted volumes as roots, custom folder colors, hidden folders (when `.*` is
 * on), pinned and recent locations, and highlights the active path.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FolderTreeSheetOrPanel(
    asSheet: Boolean,
    nodes: List<TreeNode>,
    folderColors: Map<String, Int>,
    activePath: String,
    pinned: List<String>,
    recent: List<String>,
    onToggleExpand: (String) -> Unit,
    onNavigate: (String) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (asSheet) {
        ModalBottomSheet(onDismissRequest = onDismiss) {
            TreeContent(
                nodes, folderColors, activePath, pinned, recent, onToggleExpand,
                onNavigate = { onNavigate(it); onDismiss() },
                modifier = Modifier.fillMaxWidth().padding(bottom = 24.dp)
            )
        }
    } else {
        Surface(
            modifier = modifier.width(270.dp).fillMaxHeight(),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 1.dp
        ) {
            TreeContent(nodes, folderColors, activePath, pinned, recent, onToggleExpand, onNavigate, Modifier.fillMaxHeight())
        }
    }
}

@Composable
private fun TreeContent(
    nodes: List<TreeNode>,
    folderColors: Map<String, Int>,
    activePath: String,
    pinned: List<String>,
    recent: List<String>,
    onToggleExpand: (String) -> Unit,
    onNavigate: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    LazyColumn(modifier = modifier) {
        if (pinned.isNotEmpty()) {
            item(key = "pinned_header") { SectionLabel("Pinned") }
            items(pinned, key = { "pin_$it" }) { path -> ShortcutRow(path, pinned = true, onClick = onNavigate) }
        }
        if (recent.isNotEmpty()) {
            item(key = "recent_header") { SectionLabel("Recent") }
            items(recent.take(5), key = { "recent_$it" }) { path -> ShortcutRow(path, pinned = false, onClick = onNavigate) }
        }
        item(key = "folders_header") { SectionLabel("Folders") }
        items(nodes, key = { "node_${it.path}" }) { node ->
            val isActive = node.path == activePath
            val onActivePath = StoragePaths.isWithin(activePath, node.path)
            val iconColor = folderColors[node.path]?.let { Color(it) } ?: Color(DEFAULT_FOLDER_COLOR)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 1.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (isActive) MaterialTheme.colorScheme.primaryContainer else Color.Transparent)
                    .clickable { onNavigate(node.path) }
                    .padding(start = (node.depth * 16).dp, top = 6.dp, bottom = 6.dp, end = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = when {
                        !node.hasChildren -> " "
                        node.isExpanded -> "▾"
                        else -> "▸"
                    },
                    modifier = Modifier
                        .width(28.dp)
                        .clickable(enabled = node.hasChildren) { onToggleExpand(node.path) },
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Icon(
                    imageVector = when {
                        node.isVolumeRoot && node.isRemovable -> Icons.Filled.SdCard
                        node.isVolumeRoot -> Icons.Filled.Storage
                        else -> Icons.Filled.Folder
                    },
                    contentDescription = null,
                    tint = if (node.isVolumeRoot) MaterialTheme.colorScheme.primary else iconColor,
                    modifier = Modifier.size(22.dp).alpha(if (node.isHidden) 0.55f else 1f)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    node.name,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = if (onActivePath) FontWeight.SemiBold else FontWeight.Normal,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.alpha(if (node.isHidden) 0.65f else 1f)
                )
            }
        }
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 16.dp, top = 12.dp, bottom = 4.dp)
    )
}

@Composable
private fun ShortcutRow(path: String, pinned: Boolean, onClick: (String) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick(path) }
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            if (pinned) Icons.Filled.PushPin else Icons.Filled.Folder,
            contentDescription = null,
            modifier = Modifier.size(18.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.width(10.dp))
        Text(
            StoragePaths.nameOf(path).ifEmpty { path },
            style = MaterialTheme.typography.bodyMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
