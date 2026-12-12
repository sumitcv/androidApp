package com.astrome.storagepulse

import android.Manifest
import android.app.ActivityManager
import android.app.usage.StorageStatsManager
import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Debug
import android.os.Environment
import android.os.StatFs
import android.os.storage.StorageManager
import android.provider.DocumentsContract
import android.provider.MediaStore
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.util.EnumMap
import java.util.Locale

private const val MAX_SCAN_ENTRIES = 150_000
private const val MAX_SCAN_DEPTH = 14
private const val BREAKDOWN_CACHE_MS = 30_000L
private const val DELETE_PROGRESS_STEP = 8
private const val RAM_CLEAN_MIN_ANIMATION_MS = 1_400L
private const val RAM_SETTLE_DELAY_MS = 900L

/** Permissions needed only for the optional Media portion of the storage breakdown. */
fun mediaPermissionsForDevice(): Array<String> =
    if (Build.VERSION.SDK_INT >= 33) {
        arrayOf(
            Manifest.permission.READ_MEDIA_IMAGES,
            Manifest.permission.READ_MEDIA_VIDEO,
            Manifest.permission.READ_MEDIA_AUDIO,
        )
    } else {
        arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
    }

/**
 * Reads real storage + memory telemetry, scans user-selected (SAF) folders for safe junk, and
 * performs deletions through the Storage Access Framework. No raw /sdcard paths are touched, so
 * nothing here breaks on scoped-storage restrictions (Android 11–15+).
 */
class SystemTelemetryProvider(context: Context) {

    private val appContext: Context = context.applicationContext
    private val resolver: ContentResolver = appContext.contentResolver

    private var cachedAppsBytes = 0L
    private var cachedMediaBytes = 0L
    private var breakdownStamp = 0L

    // ---------------------------------------------------------------------------------------
    // Storage
    // ---------------------------------------------------------------------------------------

    fun hasMediaAccess(): Boolean = mediaPermissionsForDevice().any {
        ContextCompat.checkSelfPermission(appContext, it) == PackageManager.PERMISSION_GRANTED
    }

    /** Blocking; call from a background dispatcher. */
    fun readStorage(forceBreakdown: Boolean = false): StorageSnapshot {
        var total = 0L
        var free = 0L

        try {
            val statsManager = appContext.getSystemService(StorageStatsManager::class.java)
            total = statsManager.getTotalBytes(StorageManager.UUID_DEFAULT)
            free = statsManager.getFreeBytes(StorageManager.UUID_DEFAULT)
        } catch (e: Exception) {
            total = 0L
        }

        if (total <= 0L) {
            try {
                val statFs = StatFs(Environment.getDataDirectory().path)
                total = statFs.blockCountLong * statFs.blockSizeLong
                free = statFs.availableBlocksLong * statFs.blockSizeLong
            } catch (e: Exception) {
                total = 0L
                free = 0L
            }
        }

        val now = System.currentTimeMillis()
        if (forceBreakdown || now - breakdownStamp > BREAKDOWN_CACHE_MS) {
            cachedAppsBytes = estimateAppsBytes()
            cachedMediaBytes = if (hasMediaAccess()) queryMediaBytes() else 0L
            breakdownStamp = now
        }

        return StorageSnapshot(
            totalBytes = total,
            freeBytes = free.coerceIn(0L, total),
            appsBytes = cachedAppsBytes,
            mediaBytes = cachedMediaBytes,
            mediaAccessGranted = hasMediaAccess(),
        )
    }

    private fun launcherApplications(): List<ApplicationInfo> {
        return try {
            val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            appContext.packageManager.queryIntentActivities(intent, 0)
                .mapNotNull { it.activityInfo?.applicationInfo }
                .distinctBy { it.packageName }
        } catch (e: Exception) {
            emptyList()
        }
    }

    /** Sum of installed APK sizes for apps visible to us (an estimate of the Apps segment). */
    private fun estimateAppsBytes(): Long {
        var sum = 0L
        for (info in launcherApplications()) {
            try {
                sum += File(info.sourceDir).length()
                info.splitSourceDirs?.forEach { sum += File(it).length() }
            } catch (e: Exception) {
                // Ignore unreadable APKs.
            }
        }
        return sum
    }

    private fun queryMediaBytes(): Long {
        var sum = 0L
        val sources = listOf(
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
        )
        for (source in sources) {
            try {
                resolver.query(source, arrayOf(MediaStore.MediaColumns.SIZE), null, null, null)?.use { cursor ->
                    while (cursor.moveToNext()) {
                        sum += cursor.getLong(0)
                    }
                }
            } catch (e: Exception) {
                // Permission may be partial (e.g. audio denied); keep what we could read.
            }
        }
        return sum
    }

    // ---------------------------------------------------------------------------------------
    // RAM
    // ---------------------------------------------------------------------------------------

    fun readRam(): RamSnapshot {
        val activityManager = appContext.getSystemService(ActivityManager::class.java)
        val memoryInfo = ActivityManager.MemoryInfo()
        activityManager.getMemoryInfo(memoryInfo)

        val total = memoryInfo.totalMem
        val available = memoryInfo.availMem.coerceIn(0L, total)

        val meminfo = readMemInfoKb()
        val reclaimable = ((meminfo["Cached"] ?: 0L) + (meminfo["Buffers"] ?: 0L)) * 1024L
        val cached = reclaimable.coerceIn(0L, available)

        val debugInfo = Debug.MemoryInfo()
        Debug.getMemoryInfo(debugInfo)

        return RamSnapshot(
            totalBytes = total,
            availableBytes = available,
            cachedBytes = cached,
            thresholdBytes = memoryInfo.threshold,
            lowMemory = memoryInfo.lowMemory,
            appPssBytes = debugInfo.totalPss * 1024L,
        )
    }

    private fun readMemInfoKb(): Map<String, Long> {
        return try {
            File("/proc/meminfo").useLines { lines ->
                lines.mapNotNull { line ->
                    val parts = line.split(":")
                    if (parts.size < 2) {
                        null
                    } else {
                        val number = parts[1].trim().split(" ").firstOrNull()?.toLongOrNull() ?: 0L
                        parts[0].trim() to number
                    }
                }.toMap()
            }
        } catch (e: Exception) {
            emptyMap()
        }
    }

    /**
     * Asks Android to stop *background* processes of ordinary (non-system) apps. The OS refuses to
     * kill foreground/visible apps, system apps are skipped here, and no app data or credentials
     * are touched. The result is the measured change in available RAM, so it can legitimately be 0.
     */
    suspend fun cleanRam(onProgress: (Float) -> Unit): RamCleanResult = withContext(Dispatchers.IO) {
        val activityManager = appContext.getSystemService(ActivityManager::class.java)
        val before = readRam().availableBytes
        val startedAt = System.currentTimeMillis()

        val targets = launcherApplications()
            .filter { (it.flags and ApplicationInfo.FLAG_SYSTEM) == 0 }
            .map { it.packageName }
            .filter { it != appContext.packageName }

        val perTargetDelay = if (targets.isEmpty()) 0L else (RAM_CLEAN_MIN_ANIMATION_MS / targets.size).coerceIn(4L, 60L)

        targets.forEachIndexed { index, packageName ->
            ensureActive()
            try {
                activityManager.killBackgroundProcesses(packageName)
            } catch (e: SecurityException) {
                // Permission revoked or app protected; skip.
            }
            onProgress(0.85f * (index + 1) / targets.size)
            delay(perTargetDelay)
        }

        val elapsed = System.currentTimeMillis() - startedAt
        if (elapsed < RAM_CLEAN_MIN_ANIMATION_MS) {
            onProgress(0.85f)
            delay(RAM_CLEAN_MIN_ANIMATION_MS - elapsed)
        }

        onProgress(0.92f)
        delay(RAM_SETTLE_DELAY_MS)
        val after = readRam().availableBytes
        onProgress(1f)

        RamCleanResult(
            freedBytes = (after - before).coerceAtLeast(0L),
            appsTrimmed = targets.size,
        )
    }

    // ---------------------------------------------------------------------------------------
    // SAF folders
    // ---------------------------------------------------------------------------------------

    fun persistFolder(uri: Uri) {
        try {
            resolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
            )
        } catch (e: Exception) {
            // Some providers do not support persistable grants; scanning still works this session.
        }
    }

    fun releaseFolder(uri: Uri) {
        try {
            resolver.releasePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
            )
        } catch (e: Exception) {
            // Already released.
        }
    }

    fun folderLabel(treeUri: String): String {
        return try {
            val documentId = DocumentsContract.getTreeDocumentId(Uri.parse(treeUri))
            val path = documentId.substringAfter(':', "")
            val volume = documentId.substringBefore(':')
            when {
                path.isBlank() -> "Storage root ($volume)"
                volume == "primary" -> path
                else -> "$path ($volume)"
            }
        } catch (e: Exception) {
            treeUri
        }
    }

    // ---------------------------------------------------------------------------------------
    // Junk scan
    // ---------------------------------------------------------------------------------------

    private class ScanState(val onProgress: (Int) -> Unit) {
        val buckets = EnumMap<JunkCategoryId, MutableList<JunkItem>>(JunkCategoryId::class.java)
        val emptyDirs = ArrayList<JunkItem>()
        var visited = 0
        var truncated = false
    }

    private data class DocEntry(
        val id: String,
        val name: String,
        val isDirectory: Boolean,
        val size: Long,
    )

    suspend fun scanJunk(treeUris: List<String>, onProgress: (Int) -> Unit): ScanResult =
        withContext(Dispatchers.IO) {
            val state = ScanState(onProgress)
            for (raw in treeUris) {
                currentCoroutineContext().ensureActive()
                try {
                    val tree = Uri.parse(raw)
                    val rootId = DocumentsContract.getTreeDocumentId(tree)
                    walkDirectory(tree, rootId, "", 0, null, false, state)
                } catch (e: Exception) {
                    if (e is kotlinx.coroutines.CancellationException) throw e
                    // Folder no longer accessible; skip it.
                }
            }
            state.buckets[JunkCategoryId.EMPTY_FOLDERS] = state.emptyDirs
            onProgress(state.visited)
            ScanResult(
                itemsByCategory = state.buckets.mapValues { it.value.toList() },
                entriesVisited = state.visited,
                truncated = state.truncated,
            )
        }

    private fun listChildren(tree: Uri, parentDocumentId: String): List<DocEntry>? {
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(tree, parentDocumentId)
        return try {
            resolver.query(
                childrenUri,
                arrayOf(
                    DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                    DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                    DocumentsContract.Document.COLUMN_MIME_TYPE,
                    DocumentsContract.Document.COLUMN_SIZE,
                ),
                null,
                null,
                null,
            )?.use { cursor ->
                val entries = ArrayList<DocEntry>(cursor.count.coerceAtLeast(0))
                while (cursor.moveToNext()) {
                    val mime = cursor.getString(2)
                    entries.add(
                        DocEntry(
                            id = cursor.getString(0),
                            name = cursor.getString(1) ?: "",
                            isDirectory = mime == DocumentsContract.Document.MIME_TYPE_DIR,
                            size = if (cursor.isNull(3)) 0L else cursor.getLong(3),
                        )
                    )
                }
                entries
            }
        } catch (e: Exception) {
            null
        }
    }

    private fun classifyFile(name: String): JunkCategoryId? {
        val lower = name.lowercase(Locale.ROOT)
        return when {
            lower == ".nomedia" -> null
            lower.endsWith(".apk") || lower.endsWith(".xapk") || lower.endsWith(".apks") ->
                JunkCategoryId.APK_INSTALLERS
            lower.endsWith(".log") || lower.endsWith(".tmp") || lower.endsWith(".temp") ||
                lower.endsWith(".part") || lower.endsWith(".crdownload") ->
                JunkCategoryId.LOG_TEMP_FILES
            else -> null
        }
    }

    /**
     * Walks one directory. Returns the number of file entries in its subtree; unknown or
     * unreadable content is reported as "1" so it is never mistaken for an empty folder.
     */
    private suspend fun walkDirectory(
        tree: Uri,
        directoryId: String,
        directoryName: String,
        depth: Int,
        inherited: JunkCategoryId?,
        insideWhatsApp: Boolean,
        state: ScanState,
    ): Int {
        val children = listChildren(tree, directoryId) ?: return 1
        var fileCount = 0
        val emptyMark = state.emptyDirs.size

        for (child in children) {
            currentCoroutineContext().ensureActive()
            state.visited++
            if (state.visited % 100 == 0) state.onProgress(state.visited)
            if (state.visited > MAX_SCAN_ENTRIES) {
                state.truncated = true
                return 1
            }

            if (child.isDirectory) {
                if (depth + 1 > MAX_SCAN_DEPTH) {
                    fileCount += 1
                    continue
                }
                val lower = child.name.lowercase(Locale.ROOT)
                val childInsideWhatsApp = insideWhatsApp || lower.contains("whatsapp")
                val childInherited = inherited ?: when {
                    lower == ".thumbnails" || lower == ".thumbs" -> JunkCategoryId.THUMBNAILS
                    lower == ".statuses" -> JunkCategoryId.WHATSAPP_STATUSES
                    lower == "sent" && insideWhatsApp -> JunkCategoryId.WHATSAPP_SENT
                    else -> null
                }
                fileCount += walkDirectory(
                    tree, child.id, child.name, depth + 1, childInherited, childInsideWhatsApp, state,
                )
            } else {
                fileCount += 1
                val category = if (child.name == ".nomedia") null else inherited ?: classifyFile(child.name)
                if (category != null) {
                    state.buckets.getOrPut(category) { ArrayList() }.add(
                        JunkItem(
                            uri = DocumentsContract.buildDocumentUriUsingTree(tree, child.id).toString(),
                            name = child.name,
                            sizeBytes = child.size,
                            itemCount = 1,
                            isDirectory = false,
                        )
                    )
                }
            }
        }

        if (fileCount == 0 && depth > 0 && inherited == null) {
            // Collapse nested empty folders into this one so deleting it removes the whole tree.
            var merged = 1
            while (state.emptyDirs.size > emptyMark) {
                merged += state.emptyDirs.removeAt(state.emptyDirs.lastIndex).itemCount
            }
            state.emptyDirs.add(
                JunkItem(
                    uri = DocumentsContract.buildDocumentUriUsingTree(tree, directoryId).toString(),
                    name = directoryName,
                    sizeBytes = 0L,
                    itemCount = merged,
                    isDirectory = true,
                )
            )
        }
        return fileCount
    }

    // ---------------------------------------------------------------------------------------
    // Deletion
    // ---------------------------------------------------------------------------------------

    suspend fun deleteItems(
        items: List<JunkItem>,
        onProgress: (done: Int, total: Int) -> Unit,
    ): DeleteOutcome = withContext(Dispatchers.IO) {
        val removedUris = HashSet<String>()
        var removedItems = 0
        var removedBytes = 0L
        var failed = 0

        items.forEachIndexed { index, item ->
            ensureActive()
            val deleted = try {
                DocumentsContract.deleteDocument(resolver, Uri.parse(item.uri))
            } catch (e: Exception) {
                false
            }
            if (deleted) {
                removedUris.add(item.uri)
                removedItems += item.itemCount
                removedBytes += item.sizeBytes
            } else {
                failed++
            }
            if (index % DELETE_PROGRESS_STEP == 0 || index == items.lastIndex) {
                onProgress(index + 1, items.size)
            }
        }

        DeleteOutcome(
            removedItems = removedItems,
            removedBytes = removedBytes,
            removedUris = removedUris,
            failedItems = failed,
        )
    }
}
