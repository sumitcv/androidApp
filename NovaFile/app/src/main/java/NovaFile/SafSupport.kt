package com.novafile.app

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import android.webkit.MimeTypeMap
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream

/** Extension (with dot) used when de-duplicating names: ".tar.gz" aware, none for folders/dotfiles. */
fun extensionOf(name: String, isDirectory: Boolean): String = when {
    isDirectory || name.startsWith(".") && name.count { it == '.' } == 1 -> ""
    name.lowercase().endsWith(".tar.gz") -> name.takeLast(7)
    name.contains('.') && name.lastIndexOf('.') > 0 -> name.substring(name.lastIndexOf('.'))
    else -> ""
}

/** "a.txt" -> "a (1).txt" style name that is not in [existing]. */
fun uniqueNameIn(existing: Set<String>, name: String, isDirectory: Boolean): String {
    if (name !in existing) return name
    val extension = extensionOf(name, isDirectory)
    val base = name.removeSuffix(extension)
    var counter = 1
    while ("$base ($counter)$extension" in existing) counter++
    return "$base ($counter)$extension"
}

/**
 * Path helpers that work for both plain file paths and SAF locations. A SAF location is
 * represented by its tree-based document URI string (`content://…/tree/<id>/document/<id>`),
 * so it can be stored and compared exactly like a path.
 */
object StoragePaths {

    fun isSaf(path: String): Boolean = path.startsWith("content://")

    private fun treeId(path: String): String = DocumentsContract.getTreeDocumentId(Uri.parse(path))

    private fun docId(path: String): String = DocumentsContract.getDocumentId(Uri.parse(path))

    /** Document URI of the root of a tree the user granted through the system picker. */
    fun rootDocumentPath(treeUri: Uri): String =
        DocumentsContract.buildDocumentUriUsingTree(treeUri, DocumentsContract.getTreeDocumentId(treeUri)).toString()

    /** Tree URI (for releasing permissions) of any document path inside a granted tree. */
    fun treeUriOf(path: String): Uri {
        val uri = Uri.parse(path)
        return DocumentsContract.buildTreeDocumentUri(uri.authority, DocumentsContract.getTreeDocumentId(uri))
    }

    fun childPath(parentPath: String, childDocId: String): String =
        DocumentsContract.buildDocumentUriUsingTree(Uri.parse(parentPath), childDocId).toString()

    fun parentPath(path: String): String? {
        if (!isSaf(path)) return File(path).parent
        val tree = treeId(path)
        val doc = docId(path)
        if (doc == tree) return null
        val parentId = if (doc.contains('/')) doc.substringBeforeLast('/') else doc.substringBefore(':') + ":"
        return childPath(path, parentId)
    }

    fun nameOf(path: String): String =
        if (isSaf(path)) docId(path).substringAfterLast('/').substringAfterLast(':') else File(path).name

    fun isWithin(path: String, rootPath: String): Boolean {
        if (isSaf(path) != isSaf(rootPath)) return false
        if (!isSaf(path)) return path == rootPath || path.startsWith("$rootPath/")
        val a = Uri.parse(path)
        val b = Uri.parse(rootPath)
        if (a.authority != b.authority || treeId(path) != treeId(rootPath)) return false
        val doc = docId(path)
        val root = docId(rootPath)
        return doc == root || if (root.endsWith(":")) doc.startsWith(root) else doc.startsWith("$root/")
    }

    /** [rootPath] … [path], inclusive, ordered from the root down. */
    fun chainFromRoot(path: String, rootPath: String): List<String> {
        val out = ArrayList<String>()
        var current: String? = path
        while (current != null) {
            out.add(0, current)
            if (current == rootPath) break
            current = parentPath(current)
        }
        return out
    }
}

data class ChildInfo(
    val path: String,
    val name: String,
    val isDirectory: Boolean,
    val sizeBytes: Long,
    val lastModified: Long
)

/** Thin, blocking wrappers over DocumentsContract; call from Dispatchers.IO. */
class SafOperations(context: Context) {

    private val resolver = context.applicationContext.contentResolver

    fun children(path: String): List<ChildInfo> {
        val uri = Uri.parse(path)
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(uri, DocumentsContract.getDocumentId(uri))
        val columns = arrayOf(
            Document.COLUMN_DOCUMENT_ID,
            Document.COLUMN_DISPLAY_NAME,
            Document.COLUMN_MIME_TYPE,
            Document.COLUMN_SIZE,
            Document.COLUMN_LAST_MODIFIED
        )
        val result = ArrayList<ChildInfo>()
        val cursor = resolver.query(childrenUri, columns, null, null, null)
            ?: throw IOException("Cannot read this folder (access was revoked or the device is gone)")
        cursor.use { c ->
            while (c.moveToNext()) {
                result += ChildInfo(
                    path = StoragePaths.childPath(path, c.getString(0)),
                    name = c.getString(1) ?: continue,
                    isDirectory = c.getString(2) == Document.MIME_TYPE_DIR,
                    sizeBytes = if (c.isNull(3)) 0L else c.getLong(3),
                    lastModified = if (c.isNull(4)) 0L else c.getLong(4)
                )
            }
        }
        return result
    }

    fun isDirectory(path: String): Boolean {
        val cursor = resolver.query(Uri.parse(path), arrayOf(Document.COLUMN_MIME_TYPE), null, null, null) ?: return false
        return cursor.use { it.moveToFirst() && it.getString(0) == Document.MIME_TYPE_DIR }
    }

    fun createDirectory(parentPath: String, name: String): String {
        val created = DocumentsContract.createDocument(resolver, Uri.parse(parentPath), Document.MIME_TYPE_DIR, name)
            ?: throw IOException("Could not create folder \"$name\"")
        return StoragePaths.childPath(parentPath, DocumentsContract.getDocumentId(created))
    }

    /** Creates an empty file and returns its path together with an open output stream. */
    fun createFile(parentPath: String, name: String): Pair<String, OutputStream> {
        val extension = name.substringAfterLast('.', "").lowercase()
        val mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(extension) ?: "application/octet-stream"
        val created = DocumentsContract.createDocument(resolver, Uri.parse(parentPath), mime, name)
            ?: throw IOException("Could not create \"$name\"")
        val path = StoragePaths.childPath(parentPath, DocumentsContract.getDocumentId(created))
        val stream = resolver.openOutputStream(Uri.parse(path), "wt") ?: throw IOException("Cannot write \"$name\"")
        return path to stream
    }

    fun open(path: String): InputStream =
        resolver.openInputStream(Uri.parse(path)) ?: throw IOException("Cannot read ${StoragePaths.nameOf(path)}")

    fun rename(path: String, newName: String): String {
        val renamed = DocumentsContract.renameDocument(resolver, Uri.parse(path), newName)
            ?: throw IOException("This storage does not allow renaming")
        return StoragePaths.childPath(path, DocumentsContract.getDocumentId(renamed))
    }

    fun delete(path: String): Boolean = runCatching { DocumentsContract.deleteDocument(resolver, Uri.parse(path)) }.getOrDefault(false)

    /** Provider-side move within one tree; null when unsupported so callers fall back to copy + delete. */
    fun move(path: String, sourceParent: String, destParent: String): String? = runCatching {
        DocumentsContract.moveDocument(resolver, Uri.parse(path), Uri.parse(sourceParent), Uri.parse(destParent))
            ?.let { StoragePaths.childPath(destParent, DocumentsContract.getDocumentId(it)) }
    }.getOrNull()
}
