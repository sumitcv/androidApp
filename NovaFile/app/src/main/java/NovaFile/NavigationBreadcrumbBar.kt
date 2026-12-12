package com.novafile.app

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.AccountTree
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.Box

/** Splits [path] into (label, fullPath) pairs starting at the owning storage root. */
fun buildCrumbs(path: String, roots: List<StorageRoot>): List<Pair<String, String>> {
    val root = roots
        .filter { StoragePaths.isWithin(path, it.path) }
        .maxByOrNull { it.path.length }
    val chain = StoragePaths.chainFromRoot(path, root?.path ?: "/")
    return chain.mapIndexed { index, segmentPath ->
        val label = if (index == 0) root?.label ?: "/" else StoragePaths.nameOf(segmentPath)
        label to segmentPath
    }
}

/**
 * Two calm rows: (1) Back / Forward / Up + tap-to-jump breadcrumb, (2) Tree, `.*` Hidden,
 * View, New folder and Refresh.
 */
@Composable
fun NavigationBreadcrumbBar(
    currentPath: String,
    roots: List<StorageRoot>,
    canGoBack: Boolean,
    canGoForward: Boolean,
    canGoUp: Boolean,
    showHidden: Boolean,
    isTreeVisible: Boolean,
    viewMode: ViewMode,
    iconScale: Float,
    sortField: SortField,
    sortDescending: Boolean,
    showThumbnails: Boolean,
    onShowThumbnails: (Boolean) -> Unit,
    onSort: (SortField, Boolean) -> Unit,
    onBack: () -> Unit,
    onForward: () -> Unit,
    onUp: () -> Unit,
    onNavigate: (String) -> Unit,
    onToggleTree: () -> Unit,
    onToggleHidden: (Boolean) -> Unit,
    onViewMode: (ViewMode) -> Unit,
    onIconScale: (Float) -> Unit,
    onNewFolder: () -> Unit,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier
) {
    var viewMenuOpen by remember { mutableStateOf(false) }
    var sortMenuOpen by remember { mutableStateOf(false) }
    val crumbs = remember(currentPath, roots) { buildCrumbs(currentPath, roots) }
    val crumbState = rememberLazyListState()
    LaunchedEffect(currentPath) { crumbState.scrollToItem((crumbs.size - 1).coerceAtLeast(0)) }

    Surface(modifier = modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.surface) {
        androidx.compose.foundation.layout.Column(modifier = Modifier.padding(horizontal = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack, enabled = canGoBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
                IconButton(onClick = onForward, enabled = canGoForward) {
                    Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = "Forward")
                }
                IconButton(onClick = onUp, enabled = canGoUp) {
                    Icon(Icons.Filled.ArrowUpward, contentDescription = "Up")
                }
                Surface(
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant
                ) {
                    LazyRow(
                        state = crumbState,
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 4.dp)
                    ) {
                        itemsIndexed(crumbs) { index, (label, fullPath) ->
                            val isLast = index == crumbs.lastIndex
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (index > 0) Text("›", color = MaterialTheme.colorScheme.onSurfaceVariant)
                                TextButton(onClick = { onNavigate(fullPath) }) {
                                    Text(
                                        label,
                                        maxLines = 1,
                                        fontWeight = if (isLast) FontWeight.Bold else FontWeight.Normal
                                    )
                                }
                            }
                        }
                    }
                }
            }
            Row(
                modifier = Modifier.padding(bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = isTreeVisible,
                    onClick = onToggleTree,
                    label = { Text("Tree") },
                    leadingIcon = { Icon(Icons.Filled.AccountTree, contentDescription = null) }
                )
                FilterChip(
                    selected = showHidden,
                    onClick = { onToggleHidden(!showHidden) },
                    label = { Text(".* Hidden") }
                )
                Box {
                    FilterChip(
                        selected = viewMenuOpen,
                        onClick = { viewMenuOpen = true },
                        label = { Text("View ▾") },
                        leadingIcon = { Icon(viewModeIcon(viewMode), contentDescription = null) }
                    )
                    ViewOptionsPopover(
                        expanded = viewMenuOpen,
                        onDismiss = { viewMenuOpen = false },
                        viewMode = viewMode,
                        iconScale = iconScale,
                        showThumbnails = showThumbnails,
                        onViewMode = onViewMode,
                        onIconScale = onIconScale,
                        onShowThumbnails = onShowThumbnails
                    )
                }
                Box {
                    FilterChip(
                        selected = sortMenuOpen,
                        onClick = { sortMenuOpen = true },
                        label = { Text("Sort ${if (sortDescending) "↓" else "↑"}") }
                    )
                    SortOptionsPopover(
                        expanded = sortMenuOpen,
                        onDismiss = { sortMenuOpen = false },
                        field = sortField,
                        descending = sortDescending,
                        onSort = onSort
                    )
                }
                Box(modifier = Modifier.weight(1f))
                IconButton(onClick = onNewFolder) {
                    Icon(Icons.Filled.CreateNewFolder, contentDescription = "New folder")
                }
                IconButton(onClick = onRefresh) {
                    Icon(Icons.Filled.Refresh, contentDescription = "Refresh")
                }
            }
        }
    }
}
