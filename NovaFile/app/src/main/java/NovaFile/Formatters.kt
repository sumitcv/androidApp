package com.novafile.app

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

fun formatSize(bytes: Long): String {
    if (bytes < 1024) return "$bytes B"
    val units = arrayOf("KB", "MB", "GB", "TB")
    var value = bytes / 1024.0
    var index = 0
    while (value >= 1024 && index < units.lastIndex) {
        value /= 1024
        index++
    }
    return String.format(Locale.getDefault(), "%.1f %s", value, units[index])
}

private val dateFormatter = ThreadLocal.withInitial {
    SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault())
}

fun formatDate(millis: Long): String =
    if (millis <= 0L) "—" else dateFormatter.get()!!.format(Date(millis))

fun formatCount(count: Int): String = when {
    count < 0 -> "—"
    count == 1 -> "1 item"
    else -> "$count items"
}

/** Subtitle used by list/grid rows: item count for folders, size for files. */
fun FileEntry.sizeOrCountLabel(): String =
    if (isDirectory) formatCount(itemCount) else formatSize(sizeBytes)

fun categoryColor(category: FileCategory): Int = when (category) {
    FileCategory.FOLDER -> DEFAULT_FOLDER_COLOR
    FileCategory.IMAGE -> 0xFF43A047.toInt()
    FileCategory.VIDEO -> 0xFFE53935.toInt()
    FileCategory.AUDIO -> 0xFF8E24AA.toInt()
    FileCategory.ARCHIVE -> 0xFFFB8C00.toInt()
    FileCategory.DOCUMENT -> 0xFF1E88E5.toInt()
    FileCategory.PDF -> 0xFFD32F2F.toInt()
    FileCategory.CODE -> 0xFF00897B.toInt()
    FileCategory.APK -> 0xFF7CB342.toInt()
    FileCategory.OTHER -> 0xFF78909C.toInt()
}
