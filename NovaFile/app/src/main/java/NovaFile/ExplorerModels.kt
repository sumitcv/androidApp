package com.novafile.app

import android.os.Environment
import java.util.UUID
import kotlin.math.abs

const val MIN_ICON_SCALE = 0.6f
const val MAX_ICON_SCALE = 2.0f
const val DEFAULT_ICON_SCALE = 1.0f
const val DEFAULT_FOLDER_COLOR: Int = 0xFFFFB300.toInt()
const val MAX_HISTORY = 100
const val MAX_RECENT = 15

/** The four browsing layouts. */
enum class ViewMode(val label: String) {
    LIST("List"),
    DETAILED("Detailed"),
    COMPACT("Compact"),
    GRID("Folder grid")
}

enum class SortField(val label: String) {
    NAME("Name"),
    DATE("Date modified"),
    SIZE("Size"),
    TYPE("Type")
}

/** Folders always come first; [descending] only flips the order inside each group. */
fun sortEntries(entries: List<FileEntry>, field: SortField, descending: Boolean): List<FileEntry> {
    val base: Comparator<FileEntry> = when (field) {
        SortField.NAME -> compareBy(String.CASE_INSENSITIVE_ORDER) { it.name }
        SortField.DATE -> compareBy<FileEntry> { it.lastModified }
        SortField.SIZE -> compareBy<FileEntry> { it.sizeBytes }
        SortField.TYPE -> compareBy(String.CASE_INSENSITIVE_ORDER) { it.name.substringAfterLast('.', "") }
    }
    val directed = if (descending) base.reversed() else base
    return entries.sortedWith(
        compareByDescending<FileEntry> { it.isDirectory }
            .then(directed)
            .thenBy(String.CASE_INSENSITIVE_ORDER) { it.name }
    )
}

/** Quick presets for the live icon-size slider. */
enum class IconSizePreset(val label: String, val scale: Float) {
    S("S", 0.8f),
    M("M", 1.0f),
    L("L", 1.35f),
    XL("XL", 1.8f);

    companion object {
        fun matching(scale: Float): IconSizePreset? =
            entries.firstOrNull { abs(it.scale - scale) < 0.02f }
    }
}

data class FolderColorOption(val label: String, val argb: Int)

val FOLDER_COLOR_OPTIONS: List<FolderColorOption> = listOf(
    FolderColorOption("Amber", 0xFFFFB300.toInt()),
    FolderColorOption("Red", 0xFFE53935.toInt()),
    FolderColorOption("Orange", 0xFFFB8C00.toInt()),
    FolderColorOption("Green", 0xFF43A047.toInt()),
    FolderColorOption("Teal", 0xFF00897B.toInt()),
    FolderColorOption("Blue", 0xFF1E88E5.toInt()),
    FolderColorOption("Indigo", 0xFF3949AB.toInt()),
    FolderColorOption("Purple", 0xFF8E24AA.toInt()),
    FolderColorOption("Pink", 0xFFD81B60.toInt()),
    FolderColorOption("Grey", 0xFF757575.toInt())
)

enum class FileCategory { FOLDER, IMAGE, VIDEO, AUDIO, ARCHIVE, DOCUMENT, PDF, CODE, APK, OTHER }

fun categoryOf(name: String, isDirectory: Boolean): FileCategory {
    if (isDirectory) return FileCategory.FOLDER
    val lower = name.lowercase()
    val ext = lower.substringAfterLast('.', "")
    return when {
        lower.endsWith(".tar.gz") -> FileCategory.ARCHIVE
        ext in setOf("jpg", "jpeg", "png", "gif", "webp", "bmp", "heic", "heif", "svg") -> FileCategory.IMAGE
        ext in setOf("mp4", "mkv", "avi", "mov", "webm", "3gp", "m4v") -> FileCategory.VIDEO
        ext in setOf("mp3", "wav", "flac", "ogg", "m4a", "aac", "opus") -> FileCategory.AUDIO
        ext in setOf("zip", "tar", "gz", "tgz", "rar", "7z", "bz2", "xz") -> FileCategory.ARCHIVE
        ext == "pdf" -> FileCategory.PDF
        ext == "apk" || ext == "aab" -> FileCategory.APK
        ext in setOf("txt", "doc", "docx", "odt", "rtf", "md", "xls", "xlsx", "ppt", "pptx", "csv") -> FileCategory.DOCUMENT
        ext in setOf("kt", "java", "js", "ts", "py", "c", "cpp", "h", "xml", "json", "html", "css", "sh", "log", "yml", "yaml") -> FileCategory.CODE
        else -> FileCategory.OTHER
    }
}

/** One row in a directory listing. */
data class FileEntry(
    val path: String,
    val name: String,
    val isDirectory: Boolean,
    val sizeBytes: Long,
    /** Number of children for folders, -1 when unknown/unreadable. */
    val itemCount: Int,
    val lastModified: Long,
    /** Unix style string such as `drwxrwx--x` or `-rw-rw----`. */
    val permissions: String,
    val isHidden: Boolean,
    val typeLabel: String,
    val category: FileCategory
) {
    private val lowerName: String get() = name.lowercase()
    val isZip: Boolean get() = !isDirectory && lowerName.endsWith(".zip")
    val isTar: Boolean get() = !isDirectory && lowerName.endsWith(".tar")
    val isTarGz: Boolean get() = !isDirectory && (lowerName.endsWith(".tar.gz") || lowerName.endsWith(".tgz"))
    val isGzip: Boolean get() = !isDirectory && (lowerName.endsWith(".gz") || lowerName.endsWith(".tgz"))
}

data class ScrollPos(val index: Int = 0, val offset: Int = 0)

/**
 * Fully independent workspace tab: location, back/forward stacks, selection and
 * remembered scroll positions (per directory).
 */
data class TabState(
    val id: String = UUID.randomUUID().toString(),
    val currentPath: String,
    val backStack: List<String> = emptyList(),
    val forwardStack: List<String> = emptyList(),
    val selected: Set<String> = emptySet(),
    val scrollPositions: Map<String, ScrollPos> = emptyMap()
) {
    val canGoBack: Boolean get() = backStack.isNotEmpty()
    val canGoForward: Boolean get() = forwardStack.isNotEmpty()

    fun navigateTo(path: String): TabState =
        if (path == currentPath) this
        else copy(
            currentPath = path,
            backStack = (backStack + currentPath).takeLast(MAX_HISTORY),
            forwardStack = emptyList(),
            selected = emptySet()
        )

    fun goBack(): TabState =
        if (!canGoBack) this
        else copy(
            currentPath = backStack.last(),
            backStack = backStack.dropLast(1),
            forwardStack = forwardStack + currentPath,
            selected = emptySet()
        )

    fun goForward(): TabState =
        if (!canGoForward) this
        else copy(
            currentPath = forwardStack.last(),
            forwardStack = forwardStack.dropLast(1),
            backStack = (backStack + currentPath).takeLast(MAX_HISTORY),
            selected = emptySet()
        )
}

data class ExternalVolume(
    val id: String,
    val label: String,
    val path: String?,
    val state: String,
    val isPrimary: Boolean,
    val isRemovable: Boolean
) {
    val isMounted: Boolean
        get() = path != null && (state == Environment.MEDIA_MOUNTED || state == Environment.MEDIA_MOUNTED_READ_ONLY)
    val isReadOnly: Boolean get() = state == Environment.MEDIA_MOUNTED_READ_ONLY
    val statusLabel: String
        get() = when (state) {
            Environment.MEDIA_MOUNTED -> "Mounted"
            Environment.MEDIA_MOUNTED_READ_ONLY -> "Mounted (read-only)"
            Environment.MEDIA_UNMOUNTED -> "Not mounted"
            Environment.MEDIA_CHECKING -> "Checking…"
            Environment.MEDIA_EJECTING -> "Ejecting…"
            Environment.MEDIA_REMOVED -> "Removed"
            Environment.MEDIA_BAD_REMOVAL -> "Unsafely removed"
            Environment.MEDIA_UNMOUNTABLE -> "Unmountable"
            else -> state.replaceFirstChar { it.uppercase() }
        }
}

/** Outcome of a mount/eject attempt; [openSettingsAction] is set when the OS needs the user to finish it. */
data class VolumeActionResult(
    val success: Boolean,
    val message: String,
    val openSettingsAction: String? = null
)

data class StorageRoot(val label: String, val path: String, val isRemovable: Boolean)

data class ClipboardState(val paths: List<String>, val isCut: Boolean)

enum class ConflictPolicy { OVERWRITE, KEEP_BOTH, SKIP }

data class PendingPaste(
    val conflictNames: List<String>,
    val destDir: String,
    val clipboard: ClipboardState
)

enum class JobKind(val label: String) {
    COPY("Copying"),
    MOVE("Moving"),
    DELETE("Deleting"),
    ZIP("Creating ZIP"),
    UNZIP("Extracting ZIP"),
    TAR("Creating TAR"),
    UNTAR("Extracting TAR"),
    GUNZIP("Decompressing")
}

/** Live progress/completion model for paste, delete and every archive job. */
data class OperationProgress(
    val kind: JobKind,
    val title: String,
    val currentItem: String = "",
    val processedBytes: Long = 0L,
    val totalBytes: Long = 0L,
    val isFinished: Boolean = false,
    val errorMessage: String? = null,
    val resultMessage: String? = null
) {
    val fraction: Float?
        get() = when {
            isFinished -> 1f
            totalBytes > 0 -> (processedBytes.toFloat() / totalBytes).coerceIn(0f, 1f)
            else -> null
        }
}

data class TreeNode(
    val path: String,
    val name: String,
    val depth: Int,
    val isExpanded: Boolean,
    val hasChildren: Boolean,
    val isVolumeRoot: Boolean,
    val isHidden: Boolean,
    val isRemovable: Boolean = false
)

data class ExplorerPrefs(
    val showHidden: Boolean = false,
    val viewMode: ViewMode = ViewMode.LIST,
    val iconScale: Float = DEFAULT_ICON_SCALE,
    val sortField: SortField = SortField.NAME,
    val sortDescending: Boolean = false,
    val showThumbnails: Boolean = true,
    val pinned: List<String> = emptyList(),
    val recent: List<String> = emptyList()
)

data class ExplorerUiState(
    val isReady: Boolean = false,
    val tabs: List<TabState> = emptyList(),
    val activeTabId: String = "",
    val entries: List<FileEntry> = emptyList(),
    /** Directory the current [entries] belong to (guards against showing stale listings). */
    val entriesPath: String? = null,
    val isLoading: Boolean = false,
    val errorMessage: String? = null,
    val canGoUp: Boolean = false,
    val prefs: ExplorerPrefs = ExplorerPrefs(),
    val folderColors: Map<String, Int> = emptyMap(),
    val clipboard: ClipboardState? = null,
    val isTreeVisible: Boolean = false,
    val treeNodes: List<TreeNode> = emptyList(),
    val expandedPaths: Set<String> = emptySet(),
    val volumes: List<ExternalVolume> = emptyList(),
    /** Folders the user granted through the Storage Access Framework picker. */
    val safRoots: List<StorageRoot> = emptyList(),
    val operation: OperationProgress? = null,
    val pendingPaste: PendingPaste? = null
) {
    val activeTab: TabState? get() = tabs.firstOrNull { it.id == activeTabId }

    val selectedEntries: List<FileEntry>
        get() {
            val selected = activeTab?.selected ?: return emptyList()
            return entries.filter { it.path in selected }
        }

    val roots: List<StorageRoot>
        get() {
            val fromVolumes = volumes.filter { it.isMounted }.mapNotNull { volume ->
                volume.path?.let { StorageRoot(if (volume.isPrimary) "Internal storage" else volume.label, it, volume.isRemovable) }
            }
            val fileRoots = fromVolumes.ifEmpty {
                listOf(StorageRoot("Internal storage", Environment.getExternalStorageDirectory().absolutePath, false))
            }
            return fileRoots + safRoots
        }
}

sealed interface ExplorerEvent {
    data class Message(val text: String) : ExplorerEvent
    data class OpenFile(val path: String) : ExplorerEvent
    data class OpenSystemSettings(val action: String) : ExplorerEvent
}
