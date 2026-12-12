package com.novafile.app

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderZip
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.InsertDriveFile
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.VideoFile
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

private const val ICON_BASE_LIST = 28f
private const val ICON_BASE_DETAILED = 32f
private const val ICON_BASE_COMPACT = 18f
private const val ICON_BASE_GRID = 52f

fun iconFor(category: FileCategory): ImageVector = when (category) {
    FileCategory.FOLDER -> Icons.Filled.Folder
    FileCategory.IMAGE -> Icons.Filled.Image
    FileCategory.VIDEO -> Icons.Filled.VideoFile
    FileCategory.AUDIO -> Icons.Filled.AudioFile
    FileCategory.ARCHIVE -> Icons.Filled.FolderZip
    FileCategory.DOCUMENT -> Icons.Filled.Description
    FileCategory.PDF -> Icons.Filled.PictureAsPdf
    FileCategory.CODE -> Icons.Filled.Code
    FileCategory.APK -> Icons.Filled.Android
    FileCategory.OTHER -> Icons.Filled.InsertDriveFile
}

@Composable
private fun EntryIcon(entry: FileEntry, size: Float, folderColors: Map<String, Int>, allowThumbnail: Boolean = true) {
    val argb = if (entry.isDirectory) folderColors[entry.path] ?: DEFAULT_FOLDER_COLOR else categoryColor(entry.category)
    val plainIcon: @Composable () -> Unit = {
        Icon(
            imageVector = iconFor(entry.category),
            contentDescription = null,
            tint = Color(argb),
            modifier = Modifier.size(size.dp).alpha(if (entry.isHidden) 0.55f else 1f)
        )
    }
    if (allowThumbnail && LocalShowThumbnails.current && isThumbnailable(entry.category)) {
        Thumbnail(entry, sizeHintDp = size * 1.4f, modifier = Modifier.size((size * 1.1f).dp), fallback = plainIcon)
    } else {
        plainIcon()
    }
}

/**
 * Browsing area: List, Detailed, Compact and Folder(Grid) layouts. Icon/folder size follows
 * [iconScale]. The scroll position is restored from [initialScroll] and reported via [onScroll].
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun FileEntryListAndGrid(
    tabId: String,
    path: String,
    entries: List<FileEntry>,
    entriesReady: Boolean,
    isLoading: Boolean,
    errorMessage: String?,
    viewMode: ViewMode,
    iconScale: Float,
    folderColors: Map<String, Int>,
    selected: Set<String>,
    initialScroll: ScrollPos,
    onScroll: (Int, Int) -> Unit,
    onOpen: (FileEntry) -> Unit,
    onToggleSelect: (FileEntry) -> Unit,
    modifier: Modifier = Modifier
) {
    Box(modifier = modifier.fillMaxSize()) {
        when {
            !entriesReady -> CircularProgressIndicator(Modifier.align(Alignment.Center))
            errorMessage != null -> Column(
                Modifier.align(Alignment.Center).padding(32.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text("Can't open this folder", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.size(8.dp))
                Text(errorMessage, color = MaterialTheme.colorScheme.error, textAlign = TextAlign.Center)
            }
            entries.isEmpty() -> Text(
                "This folder is empty",
                modifier = Modifier.align(Alignment.Center),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            else -> key(tabId, path) {
                val selectionMode = selected.isNotEmpty()
                val handleClick: (FileEntry) -> Unit = { if (selectionMode) onToggleSelect(it) else onOpen(it) }
                if (viewMode == ViewMode.GRID) {
                    val gridState = rememberLazyGridState(initialScroll.index, initialScroll.offset)
                    LaunchedEffect(gridState) {
                        snapshotFlow { gridState.firstVisibleItemIndex to gridState.firstVisibleItemScrollOffset }
                            .collect { onScroll(it.first, it.second) }
                    }
                    LazyVerticalGrid(
                        state = gridState,
                        columns = GridCells.Fixed(if (iconScale < 1.2f) 3 else 2),
                        contentPadding = PaddingValues(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        items(entries, key = { it.path }) { entry ->
                            GridCard(entry, iconScale, folderColors, entry.path in selected, handleClick, onToggleSelect)
                        }
                    }
                } else {
                    val listState = rememberLazyListState(initialScroll.index, initialScroll.offset)
                    LaunchedEffect(listState) {
                        snapshotFlow { listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset }
                            .collect { onScroll(it.first, it.second) }
                    }
                    LazyColumn(
                        state = listState,
                        contentPadding = PaddingValues(vertical = 4.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        items(entries, key = { it.path }) { entry ->
                            val isSelected = entry.path in selected
                            when (viewMode) {
                                ViewMode.COMPACT -> CompactRow(entry, iconScale, folderColors, isSelected, selectionMode, handleClick, onToggleSelect)
                                ViewMode.DETAILED -> DetailedRow(entry, iconScale, folderColors, isSelected, selectionMode, handleClick, onToggleSelect)
                                else -> ListRow(entry, iconScale, folderColors, isSelected, selectionMode, handleClick, onToggleSelect)
                            }
                        }
                    }
                }
            }
        }
        if (isLoading && entriesReady) {
            CircularProgressIndicator(Modifier.align(Alignment.TopEnd).padding(12.dp).size(20.dp), strokeWidth = 2.dp)
        }
    }
}

/** Leading slot: a checkbox while selecting, otherwise the icon; tapping it always toggles selection. */
@Composable
private fun LeadingSlot(
    entry: FileEntry,
    iconSize: Float,
    folderColors: Map<String, Int>,
    isSelected: Boolean,
    selectionMode: Boolean,
    onToggleSelect: (FileEntry) -> Unit
) {
    Box(
        modifier = Modifier
            .size((iconSize + 16).dp)
            .clickable { onToggleSelect(entry) },
        contentAlignment = Alignment.Center
    ) {
        if (selectionMode) {
            Checkbox(checked = isSelected, onCheckedChange = { onToggleSelect(entry) })
        } else {
            EntryIcon(entry, iconSize, folderColors)
        }
    }
}

@Composable
private fun Modifier.rowBackground(isSelected: Boolean): Modifier =
    this.background(if (isSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f) else Color.Transparent)

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ListRow(
    entry: FileEntry,
    scale: Float,
    folderColors: Map<String, Int>,
    isSelected: Boolean,
    selectionMode: Boolean,
    onClick: (FileEntry) -> Unit,
    onToggleSelect: (FileEntry) -> Unit
) {
    val iconSize = ICON_BASE_LIST * scale
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .rowBackground(isSelected)
            .combinedClickable(onClick = { onClick(entry) }, onLongClick = { onToggleSelect(entry) })
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        LeadingSlot(entry, iconSize, folderColors, isSelected, selectionMode, onToggleSelect)
        Spacer(Modifier.width(12.dp))
        Text(
            entry.name,
            style = MaterialTheme.typography.bodyLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        Spacer(Modifier.width(12.dp))
        Text(
            entry.sizeOrCountLabel(),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CompactRow(
    entry: FileEntry,
    scale: Float,
    folderColors: Map<String, Int>,
    isSelected: Boolean,
    selectionMode: Boolean,
    onClick: (FileEntry) -> Unit,
    onToggleSelect: (FileEntry) -> Unit
) {
    val iconSize = ICON_BASE_COMPACT * scale
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .rowBackground(isSelected)
            .combinedClickable(onClick = { onClick(entry) }, onLongClick = { onToggleSelect(entry) })
            .padding(horizontal = 12.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier.size((iconSize + 8).dp).clickable { onToggleSelect(entry) },
            contentAlignment = Alignment.Center
        ) {
            if (isSelected) {
                Icon(Icons.Filled.CheckCircle, contentDescription = "Selected", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(iconSize.dp))
            } else {
                EntryIcon(entry, iconSize, folderColors)
            }
        }
        Spacer(Modifier.width(8.dp))
        Text(
            entry.name,
            style = MaterialTheme.typography.bodyMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        Text(
            entry.sizeOrCountLabel(),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DetailedRow(
    entry: FileEntry,
    scale: Float,
    folderColors: Map<String, Int>,
    isSelected: Boolean,
    selectionMode: Boolean,
    onClick: (FileEntry) -> Unit,
    onToggleSelect: (FileEntry) -> Unit
) {
    val iconSize = ICON_BASE_DETAILED * scale
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .rowBackground(isSelected)
            .combinedClickable(onClick = { onClick(entry) }, onLongClick = { onToggleSelect(entry) })
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.Top
    ) {
        LeadingSlot(entry, iconSize, folderColors, isSelected, selectionMode, onToggleSelect)
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(entry.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.size(2.dp))
            Text(
                "${entry.typeLabel}  •  ${formatDate(entry.lastModified)}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    entry.permissions,
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    if (entry.isDirectory) formatCount(entry.itemCount)
                    else "${formatSize(entry.sizeBytes)} (${entry.sizeBytes} B)",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun GridCard(
    entry: FileEntry,
    scale: Float,
    folderColors: Map<String, Int>,
    isSelected: Boolean,
    onClick: (FileEntry) -> Unit,
    onToggleSelect: (FileEntry) -> Unit
) {
    val iconSize = ICON_BASE_GRID * scale
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(onClick = { onClick(entry) }, onLongClick = { onToggleSelect(entry) }),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (isSelected) MaterialTheme.colorScheme.primaryContainer
            else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
        )
    ) {
        Box {
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                if (LocalShowThumbnails.current && isThumbnailable(entry.category)) {
                    Thumbnail(
                        entry,
                        sizeHintDp = 160f,
                        modifier = Modifier.fillMaxWidth().height((ICON_BASE_GRID * 1.5f * scale).dp),
                        fallback = { EntryIcon(entry, iconSize, folderColors, allowThumbnail = false) }
                    )
                } else {
                    EntryIcon(entry, iconSize, folderColors)
                }
                Spacer(Modifier.size(8.dp))
                Text(
                    entry.name,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 2,
                    minLines = 2,
                    textAlign = TextAlign.Center,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    entry.sizeOrCountLabel(),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (isSelected) {
                Icon(
                    Icons.Filled.CheckCircle,
                    contentDescription = "Selected",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.align(Alignment.TopEnd).padding(6.dp).size(22.dp)
                )
            }
        }
    }
}
