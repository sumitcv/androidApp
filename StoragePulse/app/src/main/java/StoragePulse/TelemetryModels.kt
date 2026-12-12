package com.astrome.storagepulse

import androidx.compose.runtime.Immutable

/** Raw device storage numbers plus the (estimated) Apps and Media portions. */
@Immutable
data class StorageSnapshot(
    val totalBytes: Long,
    val freeBytes: Long,
    val appsBytes: Long,
    val mediaBytes: Long,
    val mediaAccessGranted: Boolean,
) {
    val usedBytes: Long get() = (totalBytes - freeBytes).coerceAtLeast(0L)

    /**
     * Splits used space into Apps / Media / System / Junk. Junk is carved out first so the
     * segments always add up to exactly the used space.
     */
    fun breakdown(junkBytes: Long): StorageBreakdown {
        val used = usedBytes
        val junk = junkBytes.coerceIn(0L, used)
        val nonJunk = used - junk
        val apps = appsBytes.coerceIn(0L, nonJunk)
        val media = mediaBytes.coerceIn(0L, nonJunk - apps)
        val system = nonJunk - apps - media
        return StorageBreakdown(
            totalBytes = totalBytes,
            appsBytes = apps,
            mediaBytes = media,
            systemBytes = system,
            junkBytes = junk,
            freeBytes = freeBytes.coerceIn(0L, totalBytes),
        )
    }
}

@Immutable
data class StorageBreakdown(
    val totalBytes: Long,
    val appsBytes: Long,
    val mediaBytes: Long,
    val systemBytes: Long,
    val junkBytes: Long,
    val freeBytes: Long,
) {
    val usedBytes: Long get() = appsBytes + mediaBytes + systemBytes + junkBytes

    private fun fraction(value: Long): Float =
        if (totalBytes <= 0L) 0f else (value.toDouble() / totalBytes).toFloat().coerceIn(0f, 1f)

    val usedFraction: Float get() = fraction(usedBytes)
    val appsFraction: Float get() = fraction(appsBytes)
    val mediaFraction: Float get() = fraction(mediaBytes)
    val systemFraction: Float get() = fraction(systemBytes)
    val junkFraction: Float get() = fraction(junkBytes)
    val freeFraction: Float get() = fraction(freeBytes)
}

/**
 * Live memory numbers. [cachedBytes] is the reclaimable cache/buffer portion that Android already
 * counts as available, so Available = Cached + Free.
 */
@Immutable
data class RamSnapshot(
    val totalBytes: Long,
    val availableBytes: Long,
    val cachedBytes: Long,
    val thresholdBytes: Long,
    val lowMemory: Boolean,
    val appPssBytes: Long,
) {
    val usedBytes: Long get() = (totalBytes - availableBytes).coerceAtLeast(0L)
    val freeBytes: Long get() = (availableBytes - cachedBytes).coerceAtLeast(0L)

    private fun fraction(value: Long): Float =
        if (totalBytes <= 0L) 0f else (value.toDouble() / totalBytes).toFloat().coerceIn(0f, 1f)

    val usedFraction: Float get() = fraction(usedBytes)
    val cachedFraction: Float get() = fraction(cachedBytes)
    val freeFraction: Float get() = fraction(freeBytes)
}

@Immutable
data class RamCleanResult(
    val freedBytes: Long,
    val appsTrimmed: Int,
)

enum class JunkCategoryId(
    val title: String,
    val description: String,
    val selectedByDefault: Boolean,
) {
    THUMBNAILS(
        "Thumbnail caches",
        "Hidden .thumbnails folders; the gallery rebuilds them automatically",
        true,
    ),
    WHATSAPP_STATUSES(
        "WhatsApp statuses",
        "Cached .Statuses media you have already viewed",
        false,
    ),
    WHATSAPP_SENT(
        "WhatsApp sent duplicates",
        "Copies kept in Sent/ folders; review before cleaning",
        false,
    ),
    APK_INSTALLERS(
        "Leftover installers",
        ".apk / .xapk / .apks files already installed or no longer needed",
        false,
    ),
    EMPTY_FOLDERS(
        "Empty folders",
        "Folders that contain no files at all",
        true,
    ),
    LOG_TEMP_FILES(
        "Logs & temp files",
        ".log, .tmp, .temp, .part and .crdownload leftovers",
        true,
    ),
}

/** One deletable thing found by the scanner (a file, or an empty folder tree). */
@Immutable
data class JunkItem(
    val uri: String,
    val name: String,
    val sizeBytes: Long,
    val itemCount: Int,
    val isDirectory: Boolean,
)

@Immutable
data class JunkCategory(
    val id: JunkCategoryId,
    val items: List<JunkItem>,
    val selected: Boolean,
) {
    val fileCount: Int = items.sumOf { it.itemCount }
    val totalBytes: Long = items.sumOf { it.sizeBytes }
}

@Immutable
data class ScanFolder(
    val uri: String,
    val label: String,
)

data class ScanResult(
    val itemsByCategory: Map<JunkCategoryId, List<JunkItem>>,
    val entriesVisited: Int,
    val truncated: Boolean,
)

data class DeleteOutcome(
    val removedItems: Int,
    val removedBytes: Long,
    val removedUris: Set<String>,
    val failedItems: Int,
)

enum class CleanupType(val label: String) {
    STORAGE("Storage Clean"),
    RAM("RAM Clean"),
}

@Immutable
data class CleanupLogEntry(
    val id: String,
    val timestampMillis: Long,
    val type: CleanupType,
    val filesRemoved: Int,
    val bytesFreed: Long,
)

@Immutable
data class LifetimeTotals(
    val totalFiles: Long = 0L,
    val totalStorageBytes: Long = 0L,
    val totalRamBytes: Long = 0L,
    val totalSessions: Long = 0L,
)
