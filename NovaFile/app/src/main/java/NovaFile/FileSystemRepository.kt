package com.novafile.app

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Environment
import android.os.storage.StorageManager
import android.os.storage.StorageVolume
import android.provider.Settings
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.file.Files
import java.nio.file.attribute.PosixFilePermission

data class PasteResult(
    val movedPairs: List<Pair<String, String>>,
    val completed: Int,
    val skipped: Int,
    val errors: List<String>
)

data class DeleteResult(val deleted: List<String>, val errors: List<String>)

/** Rethrows cancellation so cancelled jobs are never reported as ordinary failures. */
private inline fun <T> catchingIo(block: () -> T): Result<T> =
    try {
        Result.success(block())
    } catch (e: CancellationException) {
        throw e
    } catch (t: Throwable) {
        Result.failure(t)
    }

/**
 * All file-system work. Locations are plain `File` paths (all-files access) or SAF document
 * URIs (Storage Access Framework grants, see [StoragePaths]); both are accepted everywhere a
 * path is, except archive tools which need real files.
 */
class FileSystemRepository(context: Context) {

    private val appContext = context.applicationContext
    private val saf = SafOperations(appContext)

    private companion object {
        const val BUFFER_SIZE = 64 * 1024
        const val MAX_NAME_LENGTH = 255
    }

    fun primaryRootPath(): String = Environment.getExternalStorageDirectory().absolutePath

    fun isDirectory(path: String): Boolean = StoragePaths.isSaf(path) || File(path).isDirectory

    fun canWrite(path: String): Boolean = StoragePaths.isSaf(path) || File(path).canWrite()

    /** Parent location the user may navigate to, or null at a root / when unreadable. */
    fun parentOf(path: String): String? =
        if (StoragePaths.isSaf(path)) StoragePaths.parentPath(path)
        else File(path).parentFile?.takeIf { it.canRead() }?.absolutePath

    // ----------------------------------------------------------------- listing

    suspend fun listDirectory(path: String, showHidden: Boolean): Result<List<FileEntry>> =
        withContext(Dispatchers.IO) {
            catchingIo {
                if (StoragePaths.isSaf(path)) return@catchingIo listSaf(path, showHidden)
                val dir = File(path)
                if (!dir.exists()) throw IOException("This folder no longer exists")
                if (!dir.isDirectory) throw IOException("Not a folder")
                val children = dir.listFiles() ?: throw IOException("Cannot read this folder (permission denied)")
                children.asSequence()
                    .filter { showHidden || !it.name.startsWith(".") }
                    .map { toEntry(it, showHidden) }
                    .sortedWith(entryOrder)
                    .toList()
            }
        }

    private val entryOrder: Comparator<FileEntry> =
        compareByDescending<FileEntry> { it.isDirectory }.thenBy(String.CASE_INSENSITIVE_ORDER) { it.name }

    private fun typeLabelFor(name: String, isDir: Boolean): String {
        val extension = name.substringAfterLast('.', "")
        return when {
            isDir -> "Folder"
            extension.isEmpty() || name.startsWith(".") && name.count { it == '.' } == 1 -> "File"
            else -> extension.uppercase() + " file"
        }
    }

    /** SAF listings have no Unix modes or cheap child counts, so those fields are placeholders. */
    private fun listSaf(path: String, showHidden: Boolean): List<FileEntry> =
        saf.children(path)
            .asSequence()
            .filter { showHidden || !it.name.startsWith(".") }
            .map { child ->
                FileEntry(
                    path = child.path,
                    name = child.name,
                    isDirectory = child.isDirectory,
                    sizeBytes = if (child.isDirectory) 0L else child.sizeBytes,
                    itemCount = -1,
                    lastModified = child.lastModified,
                    permissions = (if (child.isDirectory) "d" else "-") + "?????????",
                    isHidden = child.name.startsWith("."),
                    typeLabel = typeLabelFor(child.name, child.isDirectory),
                    category = categoryOf(child.name, child.isDirectory)
                )
            }
            .sortedWith(entryOrder)
            .toList()

    private fun toEntry(file: File, showHidden: Boolean): FileEntry {
        val isDir = file.isDirectory
        val count = if (isDir) {
            file.list()?.count { showHidden || !it.startsWith(".") } ?: -1
        } else -1
        return FileEntry(
            path = file.absolutePath,
            name = file.name,
            isDirectory = isDir,
            sizeBytes = if (isDir) 0L else file.length(),
            itemCount = count,
            lastModified = file.lastModified(),
            permissions = permissionString(file, isDir),
            isHidden = file.name.startsWith("."),
            typeLabel = typeLabelFor(file.name, isDir),
            category = categoryOf(file.name, isDir)
        )
    }

    private fun permissionString(file: File, isDir: Boolean): String {
        val symlink = runCatching { Files.isSymbolicLink(file.toPath()) }.getOrDefault(false)
        val prefix = when {
            symlink -> 'l'
            isDir -> 'd'
            else -> '-'
        }
        return runCatching {
            val perms = Files.getPosixFilePermissions(file.toPath())
            val order = listOf(
                PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE, PosixFilePermission.OWNER_EXECUTE,
                PosixFilePermission.GROUP_READ, PosixFilePermission.GROUP_WRITE, PosixFilePermission.GROUP_EXECUTE,
                PosixFilePermission.OTHERS_READ, PosixFilePermission.OTHERS_WRITE, PosixFilePermission.OTHERS_EXECUTE
            )
            val symbols = "rwxrwxrwx"
            prefix + order.mapIndexed { i, p -> if (p in perms) symbols[i] else '-' }.joinToString("")
        }.getOrElse {
            // Some FUSE-backed volumes refuse POSIX queries: derive the owner bits from access checks.
            prefix.toString() + (if (file.canRead()) "r" else "-") + (if (file.canWrite()) "w" else "-") +
                (if (file.canExecute()) "x" else "-") + "------"
        }
    }

    // ------------------------------------------------- location-agnostic helpers

    private fun uChildren(path: String): List<ChildInfo> =
        if (StoragePaths.isSaf(path)) saf.children(path)
        else (File(path).listFiles() ?: throw IOException("Cannot read ${File(path).name}")).map {
            ChildInfo(it.absolutePath, it.name, it.isDirectory, if (it.isDirectory) 0L else it.length(), it.lastModified())
        }

    private fun uIsDirectory(path: String): Boolean =
        if (StoragePaths.isSaf(path)) saf.isDirectory(path) else File(path).isDirectory

    private fun uCreateDirectory(parent: String, name: String): String =
        if (StoragePaths.isSaf(parent)) saf.createDirectory(parent, name)
        else {
            val dir = File(parent, name)
            if (!dir.exists() && !dir.mkdirs()) throw IOException("Cannot create $name")
            dir.absolutePath
        }

    private fun uCreateFile(parent: String, name: String): Pair<String, OutputStream> =
        if (StoragePaths.isSaf(parent)) saf.createFile(parent, name)
        else {
            val file = File(parent, name)
            file.absolutePath to FileOutputStream(file)
        }

    private fun uOpen(path: String): InputStream =
        if (StoragePaths.isSaf(path)) saf.open(path) else FileInputStream(path)

    private fun uDelete(path: String): Boolean =
        if (StoragePaths.isSaf(path)) saf.delete(path) else deleteTree(File(path), null)

    private fun uBytes(path: String): Long =
        if (StoragePaths.isSaf(path)) {
            if (saf.isDirectory(path)) saf.children(path).sumOf { if (it.isDirectory) uBytes(it.path) else it.sizeBytes } else 0L
        } else treeBytes(File(path))

    // -------------------------------------------------------------- operations

    private fun validateName(name: String): String {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) throw IOException("Name cannot be empty")
        if (trimmed == "." || trimmed == "..") throw IOException("Invalid name")
        if (trimmed.contains('/') || trimmed.contains('\u0000')) throw IOException("Name cannot contain '/'")
        if (trimmed.length > MAX_NAME_LENGTH) throw IOException("Name is too long")
        return trimmed
    }

    /** Returns the new folder's path (file path or SAF document URI). */
    suspend fun createFolder(parent: String, name: String): Result<String> = withContext(Dispatchers.IO) {
        catchingIo {
            val valid = validateName(name)
            if (StoragePaths.isSaf(parent)) {
                if (saf.children(parent).any { it.name == valid }) throw IOException("\"$valid\" already exists")
                saf.createDirectory(parent, valid)
            } else {
                val target = File(parent, valid)
                if (target.exists()) throw IOException("\"${target.name}\" already exists")
                if (!target.mkdirs()) throw IOException("Could not create folder")
                target.absolutePath
            }
        }
    }

    private fun isProtectedPath(path: String): Boolean =
        if (StoragePaths.isSaf(path)) StoragePaths.parentPath(path) == null else isProtectedRoot(File(path))

    /** Returns the renamed item's new path. */
    suspend fun rename(path: String, newName: String): Result<String> = withContext(Dispatchers.IO) {
        catchingIo {
            if (isProtectedPath(path)) throw IOException("Storage roots cannot be renamed")
            val valid = validateName(newName)
            if (StoragePaths.isSaf(path)) {
                if (valid == StoragePaths.nameOf(path)) return@catchingIo path
                val parent = StoragePaths.parentPath(path) ?: throw IOException("Cannot rename this item")
                if (saf.children(parent).any { it.name == valid }) throw IOException("\"$valid\" already exists")
                saf.rename(path, valid)
            } else {
                val source = File(path)
                val target = File(source.parentFile, valid)
                if (target.path == source.path) return@catchingIo path
                val onlyCaseChange = target.path.equals(source.path, ignoreCase = true)
                if (target.exists() && !onlyCaseChange) throw IOException("\"${target.name}\" already exists")
                if (!source.renameTo(target)) throw IOException("Rename failed (check permissions)")
                target.absolutePath
            }
        }
    }

    /** Adds or removes the leading dot of [path]'s name so an item is hidden/unhidden safely. */
    suspend fun toggleHidden(path: String): Result<String> {
        val name = StoragePaths.nameOf(path)
        val newName = if (name.startsWith(".")) name.trimStart('.') else ".$name"
        if (newName.isEmpty()) return Result.failure(IOException("Cannot unhide \"$name\""))
        return rename(path, newName)
    }

    suspend fun findConflicts(paths: List<String>, destDir: String, isCut: Boolean): List<String> =
        withContext(Dispatchers.IO) {
            val destNames: Set<String> = runCatching { uChildren(destDir).map { it.name }.toSet() }.getOrDefault(emptySet())
            paths.filter { source ->
                val sameFolder = StoragePaths.parentPath(source) == destDir
                // Cut into the same folder is a no-op; copy into the same folder auto-renames.
                !sameFolder && StoragePaths.nameOf(source) in destNames
            }.map { StoragePaths.nameOf(it) }
        }

    private fun isSymlink(file: File): Boolean = Files.isSymbolicLink(file.toPath())

    private fun treeBytes(file: File): Long {
        if (isSymlink(file)) return 0L
        if (file.isFile) return file.length()
        return file.listFiles()?.sumOf { treeBytes(it) } ?: 0L
    }

    private fun isProtectedRoot(file: File): Boolean {
        if (file.parentFile == null) return true
        val roots = detectVolumes().mapNotNull { it.path } + primaryRootPath()
        return file.absolutePath in roots
    }

    suspend fun paste(
        paths: List<String>,
        destDirPath: String,
        isCut: Boolean,
        policy: ConflictPolicy,
        onProgress: ArchiveProgressCallback
    ): PasteResult = withContext(Dispatchers.IO) {
        if (StoragePaths.isSaf(destDirPath) || paths.any { StoragePaths.isSaf(it) }) {
            return@withContext pasteGeneric(paths, destDirPath, isCut, policy, onProgress)
        }
        val destDir = File(destDirPath)
        val sources = paths.map { File(it) }.filter { it.exists() }
        var total = 0L
        sources.forEach { total += treeBytes(it) }
        var done = 0L
        val buffer = ByteArray(BUFFER_SIZE)
        val moved = ArrayList<Pair<String, String>>()
        val errors = ArrayList<String>()
        var completed = 0
        var skipped = 0
        val destCanonical = destDir.canonicalFile

        for (source in sources) {
            currentCoroutineContext().ensureActive()
            val sourceCanonical = source.canonicalFile
            if (source.isDirectory && (destCanonical.path == sourceCanonical.path ||
                    destCanonical.path.startsWith(sourceCanonical.path + File.separator))
            ) {
                errors += "Cannot put \"${source.name}\" inside itself"
                continue
            }
            var target = File(destDir, source.name)
            val sameLocation = target.exists() && target.canonicalPath == sourceCanonical.path
            if (sameLocation) {
                if (isCut) {
                    skipped++
                    continue
                }
                target = uniqueChild(destDir, source.name, source.isDirectory)
            } else if (target.exists()) {
                when (policy) {
                    ConflictPolicy.SKIP -> {
                        skipped++
                        continue
                    }
                    ConflictPolicy.KEEP_BOTH -> target = uniqueChild(destDir, source.name, source.isDirectory)
                    ConflictPolicy.OVERWRITE -> if (!deleteTree(target, null)) {
                        errors += "Could not replace \"${source.name}\""
                        continue
                    }
                }
            }

            val size = treeBytes(source)
            try {
                if (isCut && source.renameTo(target)) {
                    done += size
                    onProgress(done, total, source.name)
                } else {
                    val progressBase = done
                    copyTree(source, target, buffer) { chunk ->
                        done += chunk
                        onProgress(done, total, source.name)
                    }
                    if (isCut && !deleteTree(source, null)) {
                        errors += "Copied \"${source.name}\" but could not remove the original"
                    }
                    if (done < progressBase + size) done = progressBase + size
                }
                moved += source.absolutePath to target.absolutePath
                completed++
            } catch (e: CancellationException) {
                deleteTree(target, null)
                throw e
            } catch (t: Throwable) {
                deleteTree(target, null)
                errors += "\"${source.name}\": ${t.message ?: t.javaClass.simpleName}"
            }
        }
        PasteResult(if (isCut) moved else emptyList(), completed, skipped, errors)
    }

    /** Copy/move when a SAF location is the source and/or destination (stream based, any combination). */
    private suspend fun pasteGeneric(
        paths: List<String>,
        destDir: String,
        isCut: Boolean,
        policy: ConflictPolicy,
        onProgress: ArchiveProgressCallback
    ): PasteResult {
        val buffer = ByteArray(BUFFER_SIZE)
        val moved = ArrayList<Pair<String, String>>()
        val errors = ArrayList<String>()
        var completed = 0
        var skipped = 0
        var done = 0L
        val total = paths.sumOf { runCatching { uBytes(it) }.getOrDefault(0L) }

        for (source in paths) {
            currentCoroutineContext().ensureActive()
            val name = StoragePaths.nameOf(source)
            val sourceIsDir = runCatching { uIsDirectory(source) }.getOrDefault(false)
            if (sourceIsDir && StoragePaths.isWithin(destDir, source)) {
                errors += "Cannot put \"$name\" inside itself"
                continue
            }
            val existing = runCatching { uChildren(destDir) }.getOrDefault(emptyList())
            val existingNames = existing.map { it.name }.toSet()
            var targetName = name
            var skip = false
            var replaceFailed = false
            if (StoragePaths.parentPath(source) == destDir) {
                if (isCut) skip = true else targetName = uniqueNameIn(existingNames, name, sourceIsDir)
            } else if (name in existingNames) {
                when (policy) {
                    ConflictPolicy.SKIP -> skip = true
                    ConflictPolicy.KEEP_BOTH -> targetName = uniqueNameIn(existingNames, name, sourceIsDir)
                    ConflictPolicy.OVERWRITE -> {
                        val clash = existing.firstOrNull { it.name == name }
                        if (clash == null || !uDelete(clash.path)) replaceFailed = true
                    }
                }
            }
            if (skip) {
                skipped++
                continue
            }
            if (replaceFailed) {
                errors += "Could not replace \"$name\""
                continue
            }

            // Same SAF tree: let the provider move it without copying any bytes.
            if (isCut && targetName == name && StoragePaths.isSaf(source) && StoragePaths.isSaf(destDir)) {
                val sourceParent = StoragePaths.parentPath(source)
                val providerMoved = sourceParent?.let { withContext(Dispatchers.IO) { saf.move(source, it, destDir) } }
                if (providerMoved != null) {
                    moved += source to providerMoved
                    completed++
                    continue
                }
            }

            var createdRoot: String? = null
            try {
                val newPath = copyGeneric(source, destDir, targetName, buffer, { createdRoot = it }) { chunk ->
                    done += chunk
                    onProgress(done, total, name)
                }
                if (isCut && !uDelete(source)) errors += "Copied \"$name\" but could not remove the original"
                moved += source to newPath
                completed++
            } catch (e: CancellationException) {
                createdRoot?.let { uDelete(it) }
                throw e
            } catch (t: Throwable) {
                createdRoot?.let { uDelete(it) }
                errors += "\"$name\": ${t.message ?: t.javaClass.simpleName}"
            }
        }
        return PasteResult(if (isCut) moved else emptyList(), completed, skipped, errors)
    }

    private suspend fun copyGeneric(
        source: String,
        destDir: String,
        name: String,
        buffer: ByteArray,
        onRoot: ((String) -> Unit)?,
        onBytes: (Long) -> Unit
    ): String {
        currentCoroutineContext().ensureActive()
        if (!StoragePaths.isSaf(source) && isSymlink(File(source))) return source
        if (uIsDirectory(source)) {
            val dirPath = uCreateDirectory(destDir, name)
            onRoot?.invoke(dirPath)
            for (child in uChildren(source)) {
                copyGeneric(child.path, dirPath, child.name, buffer, null, onBytes)
            }
            return dirPath
        }
        val (filePath, output) = uCreateFile(destDir, name)
        onRoot?.invoke(filePath)
        uOpen(source).use { input ->
            output.use { out ->
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    out.write(buffer, 0, read)
                    onBytes(read.toLong())
                    currentCoroutineContext().ensureActive()
                }
            }
        }
        return filePath
    }

    private suspend fun copyTree(src: File, dst: File, buffer: ByteArray, onBytes: (Long) -> Unit) {
        currentCoroutineContext().ensureActive()
        if (isSymlink(src)) return
        if (src.isDirectory) {
            if (!dst.exists() && !dst.mkdirs()) throw IOException("Cannot create ${dst.name}")
            src.listFiles()?.forEach { copyTree(it, File(dst, it.name), buffer, onBytes) }
            dst.setLastModified(src.lastModified())
        } else {
            FileInputStream(src).use { input ->
                FileOutputStream(dst).use { output ->
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        output.write(buffer, 0, read)
                        onBytes(read.toLong())
                        currentCoroutineContext().ensureActive()
                    }
                }
            }
            dst.setLastModified(src.lastModified())
        }
    }

    /** Deletes a tree without ever following symlinks; [onItem] is invoked per removed entry. */
    private fun deleteTree(file: File, onItem: ((String) -> Unit)?): Boolean {
        if (!isSymlink(file) && file.isDirectory) {
            file.listFiles()?.forEach { if (!deleteTree(it, onItem)) return false }
        }
        val ok = file.delete() || !file.exists()
        if (ok) onItem?.invoke(file.name)
        return ok
    }

    private fun countItems(file: File): Long {
        if (isSymlink(file) || !file.isDirectory) return 1L
        return 1L + (file.listFiles()?.sumOf { countItems(it) } ?: 0L)
    }

    suspend fun delete(paths: List<String>, onProgress: ArchiveProgressCallback): DeleteResult =
        withContext(Dispatchers.IO) {
            val total = paths.sumOf { if (StoragePaths.isSaf(it)) 1L else countItems(File(it)) }
            var done = 0L
            val deleted = ArrayList<String>()
            val errors = ArrayList<String>()
            for (path in paths) {
                currentCoroutineContext().ensureActive()
                val name = StoragePaths.nameOf(path)
                if (isProtectedPath(path)) {
                    errors += "\"$name\" is a storage root and cannot be deleted"
                    continue
                }
                val ok = if (StoragePaths.isSaf(path)) {
                    saf.delete(path).also {
                        done++
                        onProgress(done, total, name)
                    }
                } else {
                    deleteTree(File(path)) { removed ->
                        done++
                        onProgress(done, total, removed)
                    }
                }
                if (ok) deleted += path else errors += "Could not delete \"$name\""
            }
            DeleteResult(deleted, errors)
        }

    // -------------------------------------------------------------------- tree

    /** (path, name) of the sub-folders of [path], sorted by name. */
    private fun subFolders(path: String, showHidden: Boolean): List<Pair<String, String>> =
        if (StoragePaths.isSaf(path)) {
            runCatching {
                saf.children(path)
                    .filter { it.isDirectory && (showHidden || !it.name.startsWith(".")) }
                    .sortedBy { it.name.lowercase() }
                    .map { it.path to it.name }
            }.getOrDefault(emptyList())
        } else {
            File(path).listFiles { f -> f.isDirectory && (showHidden || !f.name.startsWith(".")) }
                ?.sortedBy { it.name.lowercase() }
                ?.map { it.absolutePath to it.name } ?: emptyList()
        }

    /** Flattened, expand-aware folder tree rooted at every mounted volume and SAF grant. */
    suspend fun buildTree(roots: List<StorageRoot>, expanded: Set<String>, showHidden: Boolean): List<TreeNode> =
        withContext(Dispatchers.IO) {
            val out = ArrayList<TreeNode>()
            for (root in roots) appendNode(out, root.path, root.label, 0, true, root.isRemovable, expanded, showHidden)
            out
        }

    private suspend fun appendNode(
        out: MutableList<TreeNode>,
        path: String,
        label: String,
        depth: Int,
        isRoot: Boolean,
        isRemovable: Boolean,
        expanded: Set<String>,
        showHidden: Boolean
    ) {
        currentCoroutineContext().ensureActive()
        val children = subFolders(path, showHidden)
        val isExpanded = path in expanded && children.isNotEmpty()
        out += TreeNode(
            path = path,
            name = label,
            depth = depth,
            isExpanded = isExpanded,
            hasChildren = children.isNotEmpty(),
            isVolumeRoot = isRoot,
            isHidden = !isRoot && label.startsWith("."),
            isRemovable = isRemovable
        )
        if (isExpanded) {
            children.forEach { (childPath, childName) ->
                appendNode(out, childPath, childName, depth + 1, false, false, expanded, showHidden)
            }
        }
    }

    // ----------------------------------------------------------------- volumes

    fun detectVolumes(): List<ExternalVolume> {
        val manager = appContext.getSystemService(Context.STORAGE_SERVICE) as StorageManager
        val volumes = manager.storageVolumes.map { volume ->
            ExternalVolume(
                id = volume.uuid ?: if (volume.isPrimary) "primary" else volume.getDescription(appContext),
                label = volume.getDescription(appContext) ?: "Storage",
                path = volumePath(volume),
                state = volume.state,
                isPrimary = volume.isPrimary,
                isRemovable = volume.isRemovable
            )
        }
        return if (volumes.any { it.isPrimary }) volumes
        else listOf(
            ExternalVolume("primary", "Internal storage", primaryRootPath(), Environment.MEDIA_MOUNTED, true, false)
        ) + volumes
    }

    private fun volumePath(volume: StorageVolume): String? {
        if (Build.VERSION.SDK_INT >= 30) return volume.directory?.absolutePath
        return runCatching {
            StorageVolume::class.java.getMethod("getPath").invoke(volume) as? String
        }.getOrNull() ?: if (volume.isPrimary) primaryRootPath() else null
    }

    /** Emits the current volume list immediately and again on every mount/unmount/eject/removal. */
    fun observeVolumes(): Flow<List<ExternalVolume>> = callbackFlow {
        trySend(detectVolumes())
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                trySend(detectVolumes())
            }
        }
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_MEDIA_MOUNTED)
            addAction(Intent.ACTION_MEDIA_UNMOUNTED)
            addAction(Intent.ACTION_MEDIA_EJECT)
            addAction(Intent.ACTION_MEDIA_REMOVED)
            addAction(Intent.ACTION_MEDIA_BAD_REMOVAL)
            addAction(Intent.ACTION_MEDIA_CHECKING)
            addAction(Intent.ACTION_MEDIA_UNMOUNTABLE)
            addDataScheme("file")
        }
        ContextCompat.registerReceiver(appContext, receiver, filter, ContextCompat.RECEIVER_EXPORTED)

        val manager = appContext.getSystemService(Context.STORAGE_SERVICE) as StorageManager
        var callback: StorageManager.StorageVolumeCallback? = null
        if (Build.VERSION.SDK_INT >= 30) {
            callback = object : StorageManager.StorageVolumeCallback() {
                override fun onStateChanged(volume: StorageVolume) {
                    trySend(detectVolumes())
                }
            }
            manager.registerStorageVolumeCallback(ContextCompat.getMainExecutor(appContext), callback)
        }
        awaitClose {
            runCatching { appContext.unregisterReceiver(receiver) }
            if (Build.VERSION.SDK_INT >= 30) {
                callback?.let { registered -> runCatching { manager.unregisterStorageVolumeCallback(registered) } }
            }
        }
    }.distinctUntilChanged().flowOn(Dispatchers.IO)

    /**
     * Regular apps cannot mount volumes. We try the privileged API through reflection (works only
     * for system apps) and otherwise hand the user over to the system Storage settings.
     */
    suspend fun mountVolume(volume: ExternalVolume): VolumeActionResult = withContext(Dispatchers.IO) {
        if (volume.isMounted) return@withContext VolumeActionResult(true, "${volume.label} is already mounted")
        val ok = invokeStorageManager("mount", volume)
        if (ok) VolumeActionResult(true, "Mounting ${volume.label}…")
        else VolumeActionResult(
            false,
            "Android only lets the system mount ${volume.label}. Re-insert the device or mount it from Storage settings.",
            Settings.ACTION_INTERNAL_STORAGE_SETTINGS
        )
    }

    suspend fun unmountVolume(volume: ExternalVolume): VolumeActionResult = withContext(Dispatchers.IO) {
        if (!volume.isRemovable) {
            return@withContext VolumeActionResult(false, "Internal storage cannot be ejected")
        }
        if (!volume.isMounted) return@withContext VolumeActionResult(true, "${volume.label} is already unmounted")
        val ok = invokeStorageManager("unmount", volume)
        if (ok) VolumeActionResult(true, "${volume.label} can be removed safely")
        else VolumeActionResult(
            false,
            "Android doesn't let regular apps eject ${volume.label}. Opening Storage settings — tap Eject there.",
            Settings.ACTION_INTERNAL_STORAGE_SETTINGS
        )
    }

    private fun invokeStorageManager(methodName: String, volume: ExternalVolume): Boolean = runCatching {
        val manager = appContext.getSystemService(Context.STORAGE_SERVICE) as StorageManager
        val storageVolume = manager.storageVolumes.firstOrNull {
            (it.uuid ?: "primary") == volume.id || it.getDescription(appContext) == volume.label
        } ?: return false
        val volumeId = StorageVolume::class.java.getMethod("getId").invoke(storageVolume) as String
        StorageManager::class.java.getMethod(methodName, String::class.java).invoke(manager, volumeId)
        true
    }.getOrDefault(false)
}
