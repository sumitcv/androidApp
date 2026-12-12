package com.astrome.storagepulse

import android.app.Application
import android.net.Uri
import androidx.compose.runtime.Immutable
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

private const val TELEMETRY_INTERVAL_MS = 2_000L
private const val STORAGE_REFRESH_EVERY_TICKS = 5
private const val STORAGE_RECONCILE_DELAY_MS = 1_500L

@Immutable
data class CleanProgress(val done: Int, val total: Int) {
    val fraction: Float get() = if (total <= 0) 0f else done.toFloat() / total
}

@Immutable
data class StorageCleanResult(
    val filesRemoved: Int,
    val bytesFreed: Long,
    val failedItems: Int,
)

@Immutable
data class DashboardState(
    val storage: StorageSnapshot? = null,
    val ram: RamSnapshot? = null,
    val mediaAccessGranted: Boolean = false,
    val categories: List<JunkCategory> = emptyList(),
    val hasScanned: Boolean = false,
    val scanning: Boolean = false,
    val scanEntries: Int = 0,
    val scanTruncated: Boolean = false,
    val cleaning: CleanProgress? = null,
    val lastStorageResult: StorageCleanResult? = null,
    val ramCleaning: Boolean = false,
    val ramProgress: Float = 0f,
    val lastRamResult: RamCleanResult? = null,
)

class StoragePulseViewModel(application: Application) : AndroidViewModel(application) {

    private val provider = SystemTelemetryProvider(application)
    private val repository = CleanupHistoryRepository(application)

    private val mutableState = MutableStateFlow(
        DashboardState(mediaAccessGranted = provider.hasMediaAccess())
    )
    val state: StateFlow<DashboardState> = mutableState.asStateFlow()

    private val mutableMessages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val messages: SharedFlow<String> = mutableMessages.asSharedFlow()

    val themeChoice: StateFlow<ThemeChoice> = repository.theme
        .stateIn(viewModelScope, SharingStarted.Eagerly, ThemeChoice.EMERALD_SLATE)

    val history: StateFlow<List<CleanupLogEntry>> = repository.history
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val totals: StateFlow<LifetimeTotals> = repository.totals
        .stateIn(viewModelScope, SharingStarted.Eagerly, LifetimeTotals())

    val folders: StateFlow<List<ScanFolder>> = repository.folders
        .map { set -> set.sorted().map { ScanFolder(it, provider.folderLabel(it)) } }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private var scanJob: Job? = null
    private var storageCleanJob: Job? = null
    private var ramCleanJob: Job? = null

    init {
        // Smart scan on launch: if folders were granted before, scan them without waiting for a tap.
        viewModelScope.launch {
            val saved = repository.folders.first()
            if (saved.isNotEmpty()) startScan(saved.sorted(), announceProblems = false)
        }
    }

    // ---------------------------------------------------------------------------------------
    // Live telemetry (collected only while the UI is STARTED)
    // ---------------------------------------------------------------------------------------

    suspend fun runTelemetryLoop() {
        var tick = 0
        while (true) {
            refreshRam()
            if (tick % STORAGE_REFRESH_EVERY_TICKS == 0) refreshStorage()
            tick++
            delay(TELEMETRY_INTERVAL_MS)
        }
    }

    private suspend fun refreshRam() {
        val ram = withContext(Dispatchers.IO) { provider.readRam() }
        mutableState.update { it.copy(ram = ram) }
    }

    private suspend fun refreshStorage(force: Boolean = false) {
        val storage = withContext(Dispatchers.IO) { provider.readStorage(force) }
        mutableState.update { it.copy(storage = storage, mediaAccessGranted = storage.mediaAccessGranted) }
    }

    fun onMediaPermissionResult() {
        viewModelScope.launch { refreshStorage(force = true) }
    }

    // ---------------------------------------------------------------------------------------
    // Theme
    // ---------------------------------------------------------------------------------------

    fun setTheme(choice: ThemeChoice) {
        viewModelScope.launch { repository.setTheme(choice) }
    }

    // ---------------------------------------------------------------------------------------
    // Folders (Storage Access Framework)
    // ---------------------------------------------------------------------------------------

    fun addFolder(uri: Uri) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { provider.persistFolder(uri) }
            repository.addFolder(uri.toString())
            startScan(repository.folders.first().sorted(), announceProblems = true)
        }
    }

    fun removeFolder(uri: String) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { provider.releaseFolder(Uri.parse(uri)) }
            repository.removeFolder(uri)
            val remaining = repository.folders.first()
            if (remaining.isEmpty()) {
                scanJob?.cancel()
                mutableState.update {
                    it.copy(categories = emptyList(), hasScanned = false, scanning = false, lastStorageResult = null)
                }
            } else {
                startScan(remaining.sorted(), announceProblems = false)
            }
        }
    }

    // ---------------------------------------------------------------------------------------
    // Junk scan & clean
    // ---------------------------------------------------------------------------------------

    fun toggleCategory(id: JunkCategoryId) {
        mutableState.update { current ->
            current.copy(categories = current.categories.map {
                if (it.id == id) it.copy(selected = !it.selected) else it
            })
        }
    }

    fun scanJunk() {
        startScan(folders.value.map { it.uri }, announceProblems = true)
    }

    private fun startScan(roots: List<String>, announceProblems: Boolean) {
        if (mutableState.value.cleaning != null) return
        if (roots.isEmpty()) {
            if (announceProblems) {
                mutableMessages.tryEmit(
                    "Tap a quick folder chip (Download, DCIM, Pictures, WhatsApp) or + Add folder to choose what to scan."
                )
            }
            return
        }
        scanJob?.cancel()
        scanJob = viewModelScope.launch {
            mutableState.update { it.copy(scanning = true, scanEntries = 0, lastStorageResult = null) }
            val result = provider.scanJunk(roots) { visited ->
                mutableState.update { it.copy(scanEntries = visited) }
            }
            val previousSelection = mutableState.value.categories.associate { it.id to it.selected }
            val categories = JunkCategoryId.entries.map { id ->
                JunkCategory(
                    id = id,
                    items = result.itemsByCategory[id].orEmpty(),
                    selected = previousSelection[id] ?: id.selectedByDefault,
                )
            }
            mutableState.update {
                it.copy(
                    categories = categories,
                    hasScanned = true,
                    scanning = false,
                    scanEntries = result.entriesVisited,
                    scanTruncated = result.truncated,
                )
            }
            if (result.entriesVisited == 0 && announceProblems) {
                mutableMessages.tryEmit("Could not read the selected folders. Try adding them again.")
            }
        }
    }

    fun cleanSelected() {
        val current = mutableState.value
        if (current.cleaning != null || current.scanning) return
        val selected = current.categories.filter { it.selected && it.items.isNotEmpty() }
        if (selected.isEmpty()) return
        val items = selected.flatMap { it.items }

        storageCleanJob?.cancel()
        storageCleanJob = viewModelScope.launch {
            val storageBefore = mutableState.value.storage
            mutableState.update { it.copy(cleaning = CleanProgress(0, items.size), lastStorageResult = null) }

            val outcome = provider.deleteItems(items) { done, total ->
                mutableState.update { it.copy(cleaning = CleanProgress(done, total)) }
            }

            // Drop deleted items from the lists so the junk segment shrinks right away.
            mutableState.update { state ->
                state.copy(
                    categories = state.categories.map { category ->
                        category.copy(items = category.items.filterNot { it.uri in outcome.removedUris })
                    },
                    cleaning = null,
                    lastStorageResult = StorageCleanResult(
                        filesRemoved = outcome.removedItems,
                        bytesFreed = outcome.removedBytes,
                        failedItems = outcome.failedItems,
                    ),
                )
            }

            // Re-read free space now; if the filesystem has not caught up yet, show the expected value
            // immediately and reconcile with a real reading shortly after.
            val fresh = withContext(Dispatchers.IO) { provider.readStorage() }
            val expectedFree = (storageBefore?.freeBytes ?: fresh.freeBytes) + outcome.removedBytes
            val shown = if (storageBefore != null && fresh.freeBytes < storageBefore.freeBytes + outcome.removedBytes / 2) {
                fresh.copy(freeBytes = expectedFree.coerceAtMost(fresh.totalBytes))
            } else {
                fresh
            }
            mutableState.update { it.copy(storage = shown) }

            if (outcome.removedItems > 0) {
                repository.addEntry(
                    CleanupLogEntry(
                        id = UUID.randomUUID().toString(),
                        timestampMillis = System.currentTimeMillis(),
                        type = CleanupType.STORAGE,
                        filesRemoved = outcome.removedItems,
                        bytesFreed = outcome.removedBytes,
                    )
                )
                mutableMessages.tryEmit(
                    "Removed ${formatCount(outcome.removedItems.toLong())} items, freed ${formatBytes(outcome.removedBytes)}."
                )
            }
            if (outcome.failedItems > 0) {
                mutableMessages.tryEmit("${outcome.failedItems} items could not be deleted (access denied or already gone).")
            }

            delay(STORAGE_RECONCILE_DELAY_MS)
            refreshStorage()
        }
    }

    // ---------------------------------------------------------------------------------------
    // RAM clean
    // ---------------------------------------------------------------------------------------

    fun cleanRam() {
        if (mutableState.value.ramCleaning) return
        ramCleanJob?.cancel()
        ramCleanJob = viewModelScope.launch {
            mutableState.update { it.copy(ramCleaning = true, ramProgress = 0f, lastRamResult = null) }
            val result = provider.cleanRam { progress ->
                mutableState.update { it.copy(ramProgress = progress) }
            }
            refreshRam()
            repository.addEntry(
                CleanupLogEntry(
                    id = UUID.randomUUID().toString(),
                    timestampMillis = System.currentTimeMillis(),
                    type = CleanupType.RAM,
                    filesRemoved = 0,
                    bytesFreed = result.freedBytes,
                )
            )
            mutableState.update { it.copy(ramCleaning = false, ramProgress = 1f, lastRamResult = result) }
        }
    }

    // ---------------------------------------------------------------------------------------
    // History
    // ---------------------------------------------------------------------------------------

    fun clearHistory() {
        viewModelScope.launch {
            repository.clearHistory()
            mutableMessages.tryEmit("History cleared.")
        }
    }
}
