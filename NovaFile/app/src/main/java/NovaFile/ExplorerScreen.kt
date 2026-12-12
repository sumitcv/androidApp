package com.novafile.app

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.webkit.MimeTypeMap
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import java.io.File

private enum class ScreenDialog { RENAME, DELETE, COLOR, NEW_FOLDER }

@Composable
fun ExplorerScreen(viewModel: ExplorerViewModel) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbarHost = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var dialog by remember { mutableStateOf<ScreenDialog?>(null) }
    val safPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) viewModel.addSafTree(uri)
    }

    LaunchedEffect(Unit) { viewModel.start() }
    LaunchedEffect(Unit) {
        viewModel.events.collect { event ->
            when (event) {
                is ExplorerEvent.Message -> scope.launch { snackbarHost.showSnackbar(event.text) }
                is ExplorerEvent.OpenFile -> openFile(context, event.path) { scope.launch { snackbarHost.showSnackbar(it) } }
                is ExplorerEvent.OpenSystemSettings -> try {
                    context.startActivity(Intent(event.action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                } catch (notFound: ActivityNotFoundException) {
                    scope.launch { snackbarHost.showSnackbar("Open your device's Storage settings to continue") }
                }
            }
        }
    }

    val tab = state.activeTab
    if (!state.isReady || tab == null) {
        Surface(Modifier.fillMaxSize()) {
            CircularProgressIndicator(Modifier.padding(48.dp))
        }
        return
    }

    val sortedEntries = remember(state.entries, state.prefs.sortField, state.prefs.sortDescending) {
        sortEntries(state.entries, state.prefs.sortField, state.prefs.sortDescending)
    }
    val selectedEntries = state.selectedEntries
    val operationRunning = state.operation?.isFinished == false

    BackHandler(enabled = tab.selected.isNotEmpty() || state.isTreeVisible || tab.canGoBack) {
        when {
            tab.selected.isNotEmpty() -> viewModel.clearSelection()
            state.isTreeVisible -> viewModel.hideTree()
            else -> viewModel.goBack()
        }
    }

    val thumbnailLoader = remember { ThumbnailLoader(context) }
    CompositionLocalProvider(
        LocalThumbnailLoader provides thumbnailLoader,
        LocalShowThumbnails provides state.prefs.showThumbnails
    ) {
    Scaffold(
        modifier = Modifier.fillMaxSize(),
        snackbarHost = { SnackbarHost(snackbarHost) },
        topBar = {
            Column(modifier = Modifier.statusBarsPadding()) {
                MultiTabBar(
                    tabs = state.tabs,
                    activeTabId = state.activeTabId,
                    titleFor = { tabTitle(it, state.roots) },
                    onSelect = viewModel::switchTab,
                    onClose = viewModel::closeTab,
                    onNewTab = viewModel::newTab
                )
                NavigationBreadcrumbBar(
                    currentPath = tab.currentPath,
                    roots = state.roots,
                    canGoBack = tab.canGoBack,
                    canGoForward = tab.canGoForward,
                    canGoUp = state.canGoUp,
                    showHidden = state.prefs.showHidden,
                    isTreeVisible = state.isTreeVisible,
                    viewMode = state.prefs.viewMode,
                    iconScale = state.prefs.iconScale,
                    sortField = state.prefs.sortField,
                    sortDescending = state.prefs.sortDescending,
                    showThumbnails = state.prefs.showThumbnails,
                    onShowThumbnails = viewModel::setShowThumbnails,
                    onSort = viewModel::setSort,
                    onBack = viewModel::goBack,
                    onForward = viewModel::goForward,
                    onUp = viewModel::goUp,
                    onNavigate = viewModel::navigateTo,
                    onToggleTree = viewModel::toggleTree,
                    onToggleHidden = viewModel::setShowHidden,
                    onViewMode = viewModel::setViewMode,
                    onIconScale = viewModel::setIconScale,
                    onNewFolder = { dialog = ScreenDialog.NEW_FOLDER },
                    onRefresh = viewModel::refresh
                )
                ExternalStorageBar(
                    volumes = state.volumes,
                    currentPath = tab.currentPath,
                    onOpen = viewModel::openVolume,
                    onMount = viewModel::mountVolume,
                    onUnmount = viewModel::unmountVolume,
                    safRoots = state.safRoots,
                    onOpenSaf = { viewModel.navigateTo(it.path) },
                    onRemoveSaf = viewModel::removeSafRoot,
                    onAddSaf = { safPicker.launch(null) }
                )
            }
        },
        bottomBar = {
            DirectActionAndArchiveDock(
                selected = selectedEntries,
                clipboard = state.clipboard,
                busy = operationRunning,
                onClearSelection = viewModel::clearSelection,
                onSelectAll = viewModel::selectAll,
                onColor = { dialog = ScreenDialog.COLOR },
                onToggleHidden = viewModel::toggleHiddenForSelection,
                onPin = viewModel::togglePinnedForSelection,
                onCut = viewModel::cutSelection,
                onCopy = viewModel::copySelection,
                onPaste = viewModel::paste,
                onRename = { dialog = ScreenDialog.RENAME },
                onDelete = { dialog = ScreenDialog.DELETE },
                onZip = viewModel::zipSelection,
                onUnzip = viewModel::unzipSelection,
                onTar = { viewModel.tarSelection(gzip = false) },
                onTarGz = { viewModel.tarSelection(gzip = true) },
                onUntar = viewModel::untarSelection,
                onGunzip = viewModel::gunzipSelection
            )
        }
    ) { padding ->
        BoxWithConstraints(modifier = Modifier.padding(padding).fillMaxSize()) {
            val wide = maxWidth >= 600.dp
            Row(modifier = Modifier.fillMaxSize()) {
                if (state.isTreeVisible && wide) {
                    FolderTreeSheetOrPanel(
                        asSheet = false,
                        nodes = state.treeNodes,
                        folderColors = state.folderColors,
                        activePath = tab.currentPath,
                        pinned = state.prefs.pinned,
                        recent = state.prefs.recent,
                        onToggleExpand = viewModel::toggleTreeExpanded,
                        onNavigate = viewModel::navigateTo,
                        onDismiss = viewModel::hideTree
                    )
                }
                FileEntryListAndGrid(
                    tabId = tab.id,
                    path = tab.currentPath,
                    entries = sortedEntries,
                    entriesReady = state.entriesPath == tab.currentPath,
                    isLoading = state.isLoading,
                    errorMessage = state.errorMessage,
                    viewMode = state.prefs.viewMode,
                    iconScale = state.prefs.iconScale,
                    folderColors = state.folderColors,
                    selected = tab.selected,
                    initialScroll = remember(tab.id, tab.currentPath) { viewModel.scrollFor(tab.id, tab.currentPath) },
                    onScroll = { index, offset -> viewModel.reportScroll(tab.id, tab.currentPath, index, offset) },
                    onOpen = viewModel::openEntry,
                    onToggleSelect = { viewModel.toggleSelection(it.path) },
                    modifier = Modifier.weight(1f)
                )
            }
            if (state.isTreeVisible && !wide) {
                FolderTreeSheetOrPanel(
                    asSheet = true,
                    nodes = state.treeNodes,
                    folderColors = state.folderColors,
                    activePath = tab.currentPath,
                    pinned = state.prefs.pinned,
                    recent = state.prefs.recent,
                    onToggleExpand = viewModel::toggleTreeExpanded,
                    onNavigate = viewModel::navigateTo,
                    onDismiss = viewModel::hideTree
                )
            }
        }
    }
    }

    when (dialog) {
        ScreenDialog.RENAME -> {
            val target = selectedEntries.singleOrNull()
            if (target == null) dialog = null
            else NameInputDialog(
                title = "Rename",
                initialName = target.name,
                confirmLabel = "Rename",
                selectBaseNameOnly = !target.isDirectory,
                onConfirm = { viewModel.renameSelected(it); dialog = null },
                onDismiss = { dialog = null }
            )
        }
        ScreenDialog.NEW_FOLDER -> NameInputDialog(
            title = "New folder",
            initialName = "New folder",
            confirmLabel = "Create",
            selectBaseNameOnly = false,
            onConfirm = { viewModel.createFolder(it); dialog = null },
            onDismiss = { dialog = null }
        )
        ScreenDialog.DELETE -> DeleteConfirmDialog(
            names = selectedEntries.map { it.name },
            onConfirm = { viewModel.deleteSelected(); dialog = null },
            onDismiss = { dialog = null }
        )
        ScreenDialog.COLOR -> FolderColorDialog(
            onPick = { viewModel.setFolderColorForSelection(it); dialog = null },
            onDismiss = { dialog = null }
        )
        null -> Unit
    }

    state.pendingPaste?.let { PasteConflictDialog(it, onResolve = viewModel::resolvePendingPaste) }
    state.operation?.let { OperationDialog(it, onCancel = viewModel::cancelOperation, onDismiss = viewModel::dismissOperation) }
}

private fun tabTitle(tab: TabState, roots: List<StorageRoot>): String {
    roots.firstOrNull { it.path == tab.currentPath }?.let { return it.label }
    return StoragePaths.nameOf(tab.currentPath).ifEmpty { "/" }
}

private fun openFile(context: Context, path: String, onError: (String) -> Unit) {
    val displayName = StoragePaths.nameOf(path)
    val extension = MimeTypeMap.getFileExtensionFromUrl(displayName.replace(" ", "_")).lowercase()
    val mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(extension) ?: "*/*"
    try {
        val uri = if (StoragePaths.isSaf(path)) Uri.parse(path)
        else FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", File(path))
        val intent = Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, mime)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
    } catch (notFound: ActivityNotFoundException) {
        onError("No app can open $displayName")
    } catch (e: Exception) {
        onError("Cannot open $displayName: ${e.message}")
    }
}
