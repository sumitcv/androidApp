package com.novafile.app

import android.app.Application
import android.content.Intent
import android.net.Uri
import android.os.SystemClock
import androidx.documentfile.provider.DocumentFile
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import java.io.IOException

class ExplorerViewModel(application: Application) : AndroidViewModel(application) {

    private val store = FolderColorAndPrefsStore(application)
    private val repository = FileSystemRepository(application)
    private val archiveEngine = ArchiveEngine()

    private val _uiState = MutableStateFlow(ExplorerUiState())
    val uiState: StateFlow<ExplorerUiState> = _uiState.asStateFlow()

    private val _events = MutableSharedFlow<ExplorerEvent>(extraBufferCapacity = 16)
    val events: SharedFlow<ExplorerEvent> = _events.asSharedFlow()

    /** tabId -> (directory -> scroll). Kept outside the state flow so scrolling never recomposes the screen. */
    private val scrollMemory = HashMap<String, HashMap<String, ScrollPos>>()

    private var started = false
    private var listJob: Job? = null
    private var treeJob: Job? = null
    private var operationJob: Job? = null
    private var scaleJob: Job? = null

    /** Called once the storage permission is granted. Safe to call repeatedly. */
    fun start() {
        if (started) return
        started = true
        viewModelScope.launch { bootstrap() }
    }

    private suspend fun bootstrap() {
        val prefs = store.prefsFlow.first()
        val colors = store.folderColorsFlow.first()
        val home = repository.primaryRootPath()
        val restored = store.loadTabs()
        val tabs = restored?.first
            ?.map { tab ->
                if (repository.isDirectory(tab.currentPath)) tab
                else tab.copy(currentPath = home, backStack = emptyList(), forwardStack = emptyList())
            }
            .orEmpty()
            .ifEmpty { listOf(TabState(currentPath = home)) }
        val activeId = restored?.second?.takeIf { id -> tabs.any { it.id == id } } ?: tabs.first().id
        tabs.forEach { scrollMemory[it.id] = HashMap(it.scrollPositions) }

        _uiState.update {
            it.copy(
                isReady = true,
                tabs = tabs,
                activeTabId = activeId,
                prefs = prefs,
                folderColors = colors,
                volumes = repository.detectVolumes(),
                safRoots = store.safRootsFlow.first()
            )
        }
        onLocationChanged(persist = false)

        viewModelScope.launch {
            store.prefsFlow.collect { incoming ->
                val current = _uiState.value.prefs
                // While the slider is being dragged the local value is newer than the stored one.
                val merged = if (scaleJob?.isActive == true) incoming.copy(iconScale = current.iconScale) else incoming
                _uiState.update { it.copy(prefs = merged) }
                if (current.showHidden != merged.showHidden) {
                    loadActiveDirectory()
                    rebuildTree()
                }
            }
        }
        viewModelScope.launch { store.folderColorsFlow.collect { colorMap -> _uiState.update { it.copy(folderColors = colorMap) } } }
        viewModelScope.launch { repository.observeVolumes().collect { onVolumesChanged(it) } }
        viewModelScope.launch {
            store.safRootsFlow.collect { roots ->
                _uiState.update { it.copy(safRoots = roots) }
                rebuildTree()
            }
        }
    }

    // ------------------------------------------------------------------ helpers

    private fun message(text: String) {
        _events.tryEmit(ExplorerEvent.Message(text))
    }

    private val activeTab: TabState? get() = _uiState.value.activeTab

    private fun mutateActiveTab(transform: (TabState) -> TabState) {
        _uiState.update { state ->
            state.copy(tabs = state.tabs.map { if (it.id == state.activeTabId) transform(it) else it })
        }
    }

    private fun selectedPaths(): List<String> = _uiState.value.selectedEntries.map { it.path }

    private fun ancestorsOf(path: String, roots: List<StorageRoot>): Set<String> {
        val root = roots
            .filter { StoragePaths.isWithin(path, it.path) }
            .maxByOrNull { it.path.length } ?: return emptySet()
        return StoragePaths.chainFromRoot(path, root.path).toSet()
    }

    private fun persistTabs() {
        val state = _uiState.value
        val tabs = state.tabs.map { tab ->
            tab.copy(scrollPositions = scrollMemory[tab.id]?.toMap() ?: tab.scrollPositions)
        }
        viewModelScope.launch { store.saveTabs(tabs, state.activeTabId) }
    }

    /** Called when the app goes to the background so scroll positions are saved too. */
    fun persistNow() {
        if (_uiState.value.isReady) persistTabs()
    }

    private fun onLocationChanged(persist: Boolean = true) {
        val state = _uiState.value
        val tab = state.activeTab ?: return
        val parent = repository.parentOf(tab.currentPath)
        _uiState.update {
            it.copy(
                canGoUp = parent != null,
                expandedPaths = it.expandedPaths + ancestorsOf(tab.currentPath, it.roots)
            )
        }
        loadActiveDirectory()
        rebuildTree()
        viewModelScope.launch { store.addRecent(tab.currentPath) }
        if (persist) persistTabs()
    }

    private fun loadActiveDirectory() {
        val state = _uiState.value
        val tab = state.activeTab ?: return
        listJob?.cancel()
        listJob = viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true) }
            val result = repository.listDirectory(tab.currentPath, state.prefs.showHidden)
            _uiState.update { current ->
                if (current.activeTab?.currentPath != tab.currentPath) return@update current
                result.fold(
                    onSuccess = { list ->
                        val valid = list.map { it.path }.toSet()
                        current.copy(
                            entries = list,
                            entriesPath = tab.currentPath,
                            isLoading = false,
                            errorMessage = null,
                            tabs = current.tabs.map { t ->
                                if (t.id == tab.id) t.copy(selected = t.selected.filter { it in valid }.toSet()) else t
                            }
                        )
                    },
                    onFailure = { error ->
                        current.copy(
                            entries = emptyList(),
                            entriesPath = tab.currentPath,
                            isLoading = false,
                            errorMessage = error.message ?: "Cannot open this folder"
                        )
                    }
                )
            }
        }
    }

    private fun rebuildTree() {
        val state = _uiState.value
        if (!state.isTreeVisible) return
        treeJob?.cancel()
        treeJob = viewModelScope.launch {
            val nodes = repository.buildTree(state.roots, state.expandedPaths, state.prefs.showHidden)
            _uiState.update { it.copy(treeNodes = nodes) }
        }
    }

    fun refresh() {
        viewModelScope.launch { onVolumesChanged(repository.detectVolumes()) }
        loadActiveDirectory()
        rebuildTree()
    }

    private fun onVolumesChanged(volumes: List<ExternalVolume>) {
        val home = repository.primaryRootPath()
        val state = _uiState.value
        var activeChanged = false
        val tabs = state.tabs.map { tab ->
            if (repository.isDirectory(tab.currentPath)) tab
            else {
                if (tab.id == state.activeTabId) activeChanged = true
                tab.copy(currentPath = home, selected = emptySet())
            }
        }
        _uiState.update { it.copy(volumes = volumes, tabs = tabs) }
        if (activeChanged) {
            message("A storage device was removed — returned to internal storage")
            onLocationChanged()
        } else {
            rebuildTree()
        }
    }

    // --------------------------------------------------------------- navigation

    fun navigateTo(path: String) {
        val tab = activeTab ?: return
        if (path == tab.currentPath) return
        if (!repository.isDirectory(path)) {
            message("That folder is not available")
            return
        }
        mutateActiveTab { it.navigateTo(path) }
        onLocationChanged()
    }

    fun goBack() {
        if (activeTab?.canGoBack != true) return
        mutateActiveTab { it.goBack() }
        onLocationChanged()
    }

    fun goForward() {
        if (activeTab?.canGoForward != true) return
        mutateActiveTab { it.goForward() }
        onLocationChanged()
    }

    fun goUp() {
        val tab = activeTab ?: return
        val parent = repository.parentOf(tab.currentPath) ?: return
        navigateTo(parent)
    }

    fun openEntry(entry: FileEntry) {
        if (entry.isDirectory) navigateTo(entry.path) else _events.tryEmit(ExplorerEvent.OpenFile(entry.path))
    }

    // --------------------------------------------------------------------- tabs

    fun newTab() {
        val base = activeTab?.currentPath ?: repository.primaryRootPath()
        val tab = TabState(currentPath = base)
        scrollMemory[tab.id] = HashMap()
        _uiState.update { it.copy(tabs = it.tabs + tab, activeTabId = tab.id) }
        onLocationChanged()
    }

    fun closeTab(id: String) {
        val state = _uiState.value
        if (state.tabs.size <= 1) return
        val index = state.tabs.indexOfFirst { it.id == id }
        if (index < 0) return
        val remaining = state.tabs.filterNot { it.id == id }
        val wasActive = id == state.activeTabId
        val newActive = if (wasActive) remaining[(index - 1).coerceAtLeast(0)].id else state.activeTabId
        scrollMemory.remove(id)
        _uiState.update { it.copy(tabs = remaining, activeTabId = newActive) }
        if (wasActive) onLocationChanged() else persistTabs()
    }

    fun switchTab(id: String) {
        if (id == _uiState.value.activeTabId) return
        if (_uiState.value.tabs.none { it.id == id }) return
        _uiState.update { it.copy(activeTabId = id) }
        onLocationChanged()
    }

    fun reportScroll(tabId: String, path: String, index: Int, offset: Int) {
        scrollMemory.getOrPut(tabId) { HashMap() }[path] = ScrollPos(index, offset)
    }

    fun scrollFor(tabId: String, path: String): ScrollPos = scrollMemory[tabId]?.get(path) ?: ScrollPos()

    // ---------------------------------------------------------------- selection

    fun toggleSelection(path: String) {
        mutateActiveTab { tab ->
            tab.copy(selected = if (path in tab.selected) tab.selected - path else tab.selected + path)
        }
    }

    fun selectAll() {
        val all = _uiState.value.entries.map { it.path }.toSet()
        mutateActiveTab { it.copy(selected = all) }
    }

    fun clearSelection() {
        mutateActiveTab { it.copy(selected = emptySet()) }
    }

    // ---------------------------------------------------------------- clipboard

    fun cutSelection() = stageClipboard(isCut = true)

    fun copySelection() = stageClipboard(isCut = false)

    private fun stageClipboard(isCut: Boolean) {
        val paths = selectedPaths()
        if (paths.isEmpty()) return
        _uiState.update { it.copy(clipboard = ClipboardState(paths, isCut)) }
        clearSelection()
        message("${paths.size} item(s) ${if (isCut) "cut" else "copied"} — open a folder and tap Paste")
    }

    fun paste() {
        val state = _uiState.value
        val clip = state.clipboard ?: return
        val tab = state.activeTab ?: return
        if (state.operation?.isFinished == false) return
        val destination = tab.currentPath
        if (!repository.canWrite(destination)) {
            message("This folder is read-only")
            return
        }
        viewModelScope.launch {
            val conflicts = repository.findConflicts(clip.paths, destination, clip.isCut)
            if (conflicts.isEmpty()) runPaste(clip, destination, ConflictPolicy.KEEP_BOTH)
            else _uiState.update { it.copy(pendingPaste = PendingPaste(conflicts, destination, clip)) }
        }
    }

    /** [policy] null means the user cancelled the conflict dialog. */
    fun resolvePendingPaste(policy: ConflictPolicy?) {
        val pending = _uiState.value.pendingPaste ?: return
        _uiState.update { it.copy(pendingPaste = null) }
        if (policy != null) runPaste(pending.clipboard, pending.destDir, policy)
    }

    private fun runPaste(clip: ClipboardState, destination: String, policy: ConflictPolicy) {
        val kind = if (clip.isCut) JobKind.MOVE else JobKind.COPY
        startJob(kind, "${kind.label} ${clip.paths.size} item(s)") { callback ->
            val result = repository.paste(clip.paths, destination, clip.isCut, policy, callback)
            result.movedPairs.forEach { (old, new) -> store.remapFolderColors(old, new) }
            if (clip.isCut && result.errors.isEmpty()) _uiState.update { it.copy(clipboard = null) }
            buildString {
                append("${result.completed} item(s) ${if (clip.isCut) "moved" else "copied"}")
                if (result.skipped > 0) append(", ${result.skipped} skipped")
                if (result.errors.isNotEmpty()) append("\n${result.errors.size} failed: ${result.errors.first()}")
            }
        }
    }

    // ------------------------------------------------------- rename/delete/hide

    fun renameSelected(newName: String) {
        val path = selectedPaths().singleOrNull() ?: return
        viewModelScope.launch {
            repository.rename(path, newName).fold(
                onSuccess = { renamed ->
                    store.remapFolderColors(path, renamed)
                    clearSelection()
                    loadActiveDirectory()
                    rebuildTree()
                    message("Renamed to ${StoragePaths.nameOf(renamed)}")
                },
                onFailure = { message(it.message ?: "Rename failed") }
            )
        }
    }

    fun createFolder(name: String) {
        val tab = activeTab ?: return
        viewModelScope.launch {
            repository.createFolder(tab.currentPath, name).fold(
                onSuccess = {
                    loadActiveDirectory()
                    rebuildTree()
                    message("Created folder ${StoragePaths.nameOf(it)}")
                },
                onFailure = { message(it.message ?: "Could not create folder") }
            )
        }
    }

    fun deleteSelected() {
        val paths = selectedPaths()
        if (paths.isEmpty()) return
        startJob(JobKind.DELETE, "Deleting ${paths.size} item(s)") { callback ->
            val result = repository.delete(paths, callback)
            result.deleted.forEach { store.removeFolderColors(it) }
            clearSelection()
            rebuildTree()
            buildString {
                append("${result.deleted.size} item(s) deleted")
                if (result.errors.isNotEmpty()) append("\n${result.errors.size} failed: ${result.errors.first()}")
            }
        }
    }

    /** Hides (adds a leading dot) or unhides (removes it) every selected item. */
    fun toggleHiddenForSelection() {
        val paths = selectedPaths()
        if (paths.isEmpty()) return
        viewModelScope.launch {
            var changed = 0
            var firstError: String? = null
            for (path in paths) {
                repository.toggleHidden(path).fold(
                    onSuccess = { renamed ->
                        store.remapFolderColors(path, renamed)
                        changed++
                    },
                    onFailure = { if (firstError == null) firstError = it.message }
                )
            }
            clearSelection()
            loadActiveDirectory()
            rebuildTree()
            val hiddenNote = if (!_uiState.value.prefs.showHidden) " Enable .* Hidden to see hidden items." else ""
            message(
                if (firstError == null) "Updated $changed item(s).$hiddenNote"
                else "Updated $changed item(s); $firstError"
            )
        }
    }

    // ------------------------------------------------------ colors/prefs/pinning

    fun setFolderColorForSelection(argb: Int?) {
        val folders = _uiState.value.selectedEntries.filter { it.isDirectory }.map { it.path }
        if (folders.isEmpty()) return
        viewModelScope.launch {
            store.setFolderColors(folders, argb)
            clearSelection()
        }
    }

    fun togglePinnedForSelection() {
        val folder = _uiState.value.selectedEntries.singleOrNull { it.isDirectory } ?: return
        viewModelScope.launch { store.togglePinned(folder.path) }
    }

    fun togglePinned(path: String) {
        viewModelScope.launch { store.togglePinned(path) }
    }

    fun setShowHidden(value: Boolean) {
        viewModelScope.launch { store.setShowHidden(value) }
    }

    fun setShowThumbnails(value: Boolean) {
        _uiState.update { it.copy(prefs = it.prefs.copy(showThumbnails = value)) }
        viewModelScope.launch { store.setShowThumbnails(value) }
    }

    fun setSort(field: SortField, descending: Boolean) {
        _uiState.update { it.copy(prefs = it.prefs.copy(sortField = field, sortDescending = descending)) }
        viewModelScope.launch { store.setSort(field, descending) }
    }

    fun setViewMode(mode: ViewMode) {
        _uiState.update { it.copy(prefs = it.prefs.copy(viewMode = mode)) }
        viewModelScope.launch { store.setViewMode(mode) }
    }

    fun setIconScale(scale: Float) {
        val clamped = scale.coerceIn(MIN_ICON_SCALE, MAX_ICON_SCALE)
        _uiState.update { it.copy(prefs = it.prefs.copy(iconScale = clamped)) }
        scaleJob?.cancel()
        scaleJob = viewModelScope.launch {
            delay(250)
            store.setIconScale(clamped)
        }
    }

    // --------------------------------------------------------------------- tree

    fun toggleTree() {
        _uiState.update { it.copy(isTreeVisible = !it.isTreeVisible) }
        rebuildTree()
    }

    fun hideTree() {
        _uiState.update { it.copy(isTreeVisible = false) }
    }

    fun toggleTreeExpanded(path: String) {
        _uiState.update {
            it.copy(expandedPaths = if (path in it.expandedPaths) it.expandedPaths - path else it.expandedPaths + path)
        }
        rebuildTree()
    }

    // ------------------------------------------------------------------ volumes

    fun openVolume(volume: ExternalVolume) {
        val path = volume.path
        if (volume.isMounted && path != null) navigateTo(path)
        else message("${volume.label} is ${volume.statusLabel.lowercase()} — tap Mount")
    }

    fun mountVolume(volume: ExternalVolume) {
        viewModelScope.launch { handleVolumeResult(repository.mountVolume(volume)) }
    }

    fun unmountVolume(volume: ExternalVolume) {
        viewModelScope.launch { handleVolumeResult(repository.unmountVolume(volume)) }
    }

    /** Called with the tree the user picked in the system document picker. */
    fun addSafTree(treeUri: Uri) {
        val app = getApplication<Application>()
        val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        try {
            app.contentResolver.takePersistableUriPermission(treeUri, flags)
        } catch (e: SecurityException) {
            message("Could not keep access to that folder")
            return
        }
        val rootPath = StoragePaths.rootDocumentPath(treeUri)
        val label = DocumentFile.fromTreeUri(app, treeUri)?.name?.takeIf { it.isNotBlank() } ?: "Granted folder"
        val root = StorageRoot(label, rootPath, isRemovable = true)
        _uiState.update { state -> state.copy(safRoots = (state.safRoots.filterNot { it.path == rootPath } + root)) }
        viewModelScope.launch {
            store.addSafRoot(label, rootPath)
            message("Access granted to $label")
            navigateTo(rootPath)
        }
    }

    /** Drops a SAF grant and moves any tab that was inside it back to internal storage. */
    fun removeSafRoot(root: StorageRoot) {
        val app = getApplication<Application>()
        val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        runCatching { app.contentResolver.releasePersistableUriPermission(StoragePaths.treeUriOf(root.path), flags) }
        val home = repository.primaryRootPath()
        val state = _uiState.value
        val activeAffected = state.activeTab?.let { StoragePaths.isWithin(it.currentPath, root.path) } == true
        val tabs = state.tabs.map { tab ->
            if (StoragePaths.isWithin(tab.currentPath, root.path)) {
                tab.copy(currentPath = home, backStack = emptyList(), forwardStack = emptyList(), selected = emptySet())
            } else tab
        }
        _uiState.update { it.copy(tabs = tabs, safRoots = it.safRoots.filterNot { r -> r.path == root.path }) }
        viewModelScope.launch {
            store.removeSafRoot(root.path)
            message("Access to ${root.label} removed")
        }
        if (activeAffected) onLocationChanged() else persistTabs()
    }

    private fun handleVolumeResult(result: VolumeActionResult) {
        message(result.message)
        result.openSettingsAction?.let { _events.tryEmit(ExplorerEvent.OpenSystemSettings(it)) }
    }

    // --------------------------------------------------------------------- jobs

    fun cancelOperation() {
        operationJob?.cancel()
    }

    fun dismissOperation() {
        if (_uiState.value.operation?.isFinished == true) _uiState.update { it.copy(operation = null) }
    }

    private fun throttledCallback(kind: JobKind, title: String): ArchiveProgressCallback {
        var lastEmit = 0L
        return { processed, total, item ->
            val now = SystemClock.elapsedRealtime()
            if (now - lastEmit >= 80L || processed >= total) {
                lastEmit = now
                _uiState.update { it.copy(operation = OperationProgress(kind, title, item, processed, total)) }
            }
        }
    }

    private fun startJob(kind: JobKind, title: String, block: suspend (ArchiveProgressCallback) -> String) {
        if (_uiState.value.operation?.isFinished == false) {
            message("Another operation is still running")
            return
        }
        operationJob = viewModelScope.launch {
            _uiState.update { it.copy(operation = OperationProgress(kind, title)) }
            try {
                val summary = block(throttledCallback(kind, title))
                _uiState.update { it.copy(operation = OperationProgress(kind, title, isFinished = true, resultMessage = summary)) }
            } catch (e: CancellationException) {
                _uiState.update { it.copy(operation = null) }
                message("$title cancelled")
                throw e
            } catch (t: Throwable) {
                val reason = t.message ?: t.javaClass.simpleName
                _uiState.update { it.copy(operation = OperationProgress(kind, title, isFinished = true, errorMessage = reason)) }
            } finally {
                loadActiveDirectory()
                rebuildTree()
            }
        }
    }

    // ----------------------------------------------------------------- archives

    private fun archiveBase(entry: FileEntry): String =
        if (entry.isDirectory) entry.name else entry.name.substringBeforeLast('.', entry.name).ifBlank { entry.name }

    /** Archive engines work on real files; SAF locations must be copied to device storage first. */
    private fun archivesAllowedHere(): Boolean {
        val path = activeTab?.currentPath ?: return false
        if (!StoragePaths.isSaf(path)) return true
        message("Archive tools need regular file access. Copy the items to device storage first.")
        return false
    }

    fun zipSelection() {
        if (!archivesAllowedHere()) return
        val selection = _uiState.value.selectedEntries
        val directory = File(activeTab?.currentPath ?: return)
        if (selection.isEmpty()) return
        val base = if (selection.size == 1) archiveBase(selection.first()) else "Archive"
        startJob(JobKind.ZIP, "Creating ZIP") { callback ->
            val destination = uniqueChild(directory, "$base.zip")
            archiveEngine.zip(selection.map { File(it.path) }, destination, callback)
            clearSelection()
            "Created ${destination.name} (${formatSize(destination.length())})"
        }
    }

    /**
     * One folder selected: creates `<Folder>/<Folder>.tar` inside that folder.
     * Otherwise archives the selection into the current directory. [gzip] produces `.tar.gz`.
     */
    fun tarSelection(gzip: Boolean = false) {
        if (!archivesAllowedHere()) return
        val selection = _uiState.value.selectedEntries
        val directory = File(activeTab?.currentPath ?: return)
        if (selection.isEmpty()) return
        val extension = if (gzip) ".tar.gz" else ".tar"
        val single = selection.singleOrNull()
        if (single != null && single.isDirectory) {
            val folder = File(single.path)
            startJob(JobKind.TAR, "Creating ${folder.name}$extension") { callback ->
                val output = archiveEngine.tarFolder(folder, gzip, callback)
                clearSelection()
                "Created ${output.name} inside ${folder.name}\n${output.absolutePath} (${formatSize(output.length())})"
            }
        } else {
            val base = if (single != null) archiveBase(single) else "Archive"
            startJob(JobKind.TAR, "Creating $base$extension") { callback ->
                val destination = uniqueChild(directory, "$base$extension")
                archiveEngine.createTar(selection.map { File(it.path) }, destination, gzip, callback)
                clearSelection()
                "Created ${destination.name} (${formatSize(destination.length())})"
            }
        }
    }

    fun unzipSelection() = extractSelection(JobKind.UNZIP, { it.isZip }) { archive, target, callback ->
        archiveEngine.unzip(archive, target, callback)
    }

    fun untarSelection() = extractSelection(JobKind.UNTAR, { it.isTar || it.isTarGz }) { archive, target, callback ->
        archiveEngine.untar(archive, target, callback)
    }

    private fun extractSelection(
        kind: JobKind,
        accepts: (FileEntry) -> Boolean,
        extractor: suspend (File, File, ArchiveProgressCallback) -> Unit
    ) {
        if (!archivesAllowedHere()) return
        val archives = _uiState.value.selectedEntries.filter(accepts)
        val directory = File(activeTab?.currentPath ?: return)
        if (archives.isEmpty()) {
            message("Select a matching archive first")
            return
        }
        startJob(kind, "${kind.label}: ${archives.first().name}") { callback ->
            var lastTarget = ""
            for (archive in archives) {
                lastTarget = extractInto(directory, archive, callback, extractor)
            }
            clearSelection()
            if (archives.size == 1) "Extracted to $lastTarget" else "Extracted ${archives.size} archives"
        }
    }

    fun gunzipSelection() {
        if (!archivesAllowedHere()) return
        val archives = _uiState.value.selectedEntries.filter { it.isGzip }
        val directory = File(activeTab?.currentPath ?: return)
        if (archives.isEmpty()) {
            message("Select a .gz, .tar.gz or .tgz file first")
            return
        }
        startJob(JobKind.GUNZIP, "Decompressing ${archives.first().name}") { callback ->
            var lastResult = ""
            for (archive in archives) {
                if (archive.isTarGz) {
                    lastResult = extractInto(directory, archive, callback) { file, target, cb ->
                        archiveEngine.untar(file, target, cb)
                    }
                } else {
                    lastResult = archiveEngine.gunzip(File(archive.path), directory, callback).name
                }
            }
            clearSelection()
            if (archives.size == 1) "Created $lastResult" else "Decompressed ${archives.size} files"
        }
    }

    /** Extracts into a fresh `<archive base name>` folder; a failed or cancelled run removes the partial folder. */
    private suspend fun extractInto(
        directory: File,
        archive: FileEntry,
        callback: ArchiveProgressCallback,
        extractor: suspend (File, File, ArchiveProgressCallback) -> Unit
    ): String {
        val target = uniqueChild(directory, archiveBaseName(archive.name), isDirectory = true)
        if (!target.mkdirs()) throw IOException("Cannot create folder ${target.name}")
        try {
            extractor(File(archive.path), target, callback)
        } catch (t: Throwable) {
            target.deleteRecursively()
            throw t
        }
        return target.name
    }
}
