package com.novafile.app

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.apache.commons.compress.archivers.tar.TarArchiveEntry
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.archivers.tar.TarArchiveOutputStream
import org.apache.commons.compress.compressors.gzip.GzipCompressorInputStream
import org.apache.commons.compress.compressors.gzip.GzipCompressorOutputStream
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.file.Files
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

/** processedBytes, totalBytes, currentItem */
typealias ArchiveProgressCallback = (Long, Long, String) -> Unit

/** Returns a non-existing child of [dir], appending " (n)" before the extension when needed. */
fun uniqueChild(dir: File, name: String, isDirectory: Boolean = false): File {
    var candidate = File(dir, name)
    if (!candidate.exists()) return candidate
    val extension = extensionOf(name, isDirectory)
    val base = name.removeSuffix(extension)
    var counter = 1
    while (candidate.exists()) {
        candidate = File(dir, "$base ($counter)$extension")
        counter++
    }
    return candidate
}

/** "logs.tar.gz" -> "logs", "bundle.zip" -> "bundle". */
fun archiveBaseName(name: String): String {
    val lower = name.lowercase()
    val stripped = listOf(".tar.gz", ".tgz", ".tar", ".zip", ".gz").firstOrNull { lower.endsWith(it) }
        ?.let { name.dropLast(it.length) } ?: name
    return stripped.ifBlank { name }
}

private fun isSymlink(file: File): Boolean = Files.isSymbolicLink(file.toPath())

private class CountingInputStream(input: InputStream) : FilterInputStream(input) {
    var count: Long = 0L
        private set

    override fun read(): Int = super.read().also { if (it >= 0) count++ }

    override fun read(b: ByteArray, off: Int, len: Int): Int =
        super.read(b, off, len).also { if (it > 0) count += it }

    override fun skip(n: Long): Long = super.skip(n).also { if (it > 0) count += it }

    override fun markSupported(): Boolean = false
}

private class Progress(private val total: Long, private val callback: ArchiveProgressCallback) {
    private var processed = 0L

    fun advance(bytes: Long, item: String) {
        processed += bytes
        callback(processed, total, item)
    }

    fun set(absolute: Long, item: String) {
        processed = absolute
        callback(processed, total, item)
    }
}

/**
 * Real ZIP / TAR / TAR.GZ / GZ implementations with cooperative cancellation, progress
 * reporting and path-traversal ("Zip Slip") protection on every extraction path.
 */
class ArchiveEngine {

    private companion object {
        const val BUFFER_SIZE = 64 * 1024
    }

    // ---------------------------------------------------------------- creation

    /** Creates [destination] (.zip) from files and folders. */
    suspend fun zip(sources: List<File>, destination: File, onProgress: ArchiveProgressCallback): File =
        withContext(Dispatchers.IO) {
            val excluded = setOf(destination.absolutePath)
            val progress = Progress(sources.sumOf { treeSize(it, excluded) }, onProgress)
            val buffer = ByteArray(BUFFER_SIZE)
            try {
                ZipOutputStream(BufferedOutputStream(FileOutputStream(destination), BUFFER_SIZE)).use { zip ->
                    zip.setLevel(Deflater.DEFAULT_COMPRESSION)
                    for (source in sources) addToZip(zip, source, source.name, excluded, progress, buffer)
                }
            } catch (t: Throwable) {
                destination.delete()
                throw t
            }
            destination
        }

    /**
     * Folder-to-same-name workflow: creates `<FolderName>.tar` (or `.tar.gz`) directly INSIDE
     * [folder], e.g. `/…/ModemLogs/ModemLogs.tar`. The output file is excluded from its own content.
     */
    suspend fun tarFolder(folder: File, gzip: Boolean, onProgress: ArchiveProgressCallback): File {
        val extension = if (gzip) ".tar.gz" else ".tar"
        val destination = uniqueChild(folder, folder.name + extension)
        return createTar(listOf(folder), destination, gzip, onProgress)
    }

    /** Creates a .tar / .tar.gz at [destination] from arbitrary files and folders. */
    suspend fun createTar(
        sources: List<File>,
        destination: File,
        gzip: Boolean,
        onProgress: ArchiveProgressCallback
    ): File = withContext(Dispatchers.IO) {
        val excluded = setOf(destination.absolutePath)
        val progress = Progress(sources.sumOf { treeSize(it, excluded) }, onProgress)
        val buffer = ByteArray(BUFFER_SIZE)
        try {
            val raw: OutputStream = BufferedOutputStream(FileOutputStream(destination), BUFFER_SIZE)
            val wrapped: OutputStream = if (gzip) GzipCompressorOutputStream(raw) else raw
            TarArchiveOutputStream(wrapped).use { tar ->
                tar.setLongFileMode(TarArchiveOutputStream.LONGFILE_POSIX)
                tar.setBigNumberMode(TarArchiveOutputStream.BIGNUMBER_POSIX)
                for (source in sources) addToTar(tar, source, source.name, excluded, progress, buffer)
                tar.finish()
            }
        } catch (t: Throwable) {
            destination.delete()
            throw t
        }
        destination
    }

    // -------------------------------------------------------------- extraction

    /** Extracts a .zip into [destDir] (must exist). */
    suspend fun unzip(archive: File, destDir: File, onProgress: ArchiveProgressCallback): File =
        withContext(Dispatchers.IO) {
            val buffer = ByteArray(BUFFER_SIZE)
            ZipFile(archive).use { zip ->
                val entries = zip.entries().toList()
                val total = entries.sumOf { if (it.size > 0) it.size else 0L }
                val progress = Progress(total, onProgress)
                var done = 0L
                for (entry in entries) {
                    currentCoroutineContext().ensureActive()
                    val entryName = entry.name.replace('\\', '/')
                    val target = resolveSafe(destDir, entryName)
                    if (entry.isDirectory) {
                        target.mkdirs()
                        continue
                    }
                    target.parentFile?.mkdirs()
                    zip.getInputStream(entry).use { input ->
                        FileOutputStream(target).use { output ->
                            while (true) {
                                val read = input.read(buffer)
                                if (read < 0) break
                                output.write(buffer, 0, read)
                                done += read
                                progress.set(done, entryName)
                                currentCoroutineContext().ensureActive()
                            }
                        }
                    }
                    if (entry.time > 0) target.setLastModified(entry.time)
                }
            }
            destDir
        }

    /** Extracts .tar, .tar.gz or .tgz (gzip is auto-detected from magic bytes) into [destDir]. */
    suspend fun untar(archive: File, destDir: File, onProgress: ArchiveProgressCallback): File =
        withContext(Dispatchers.IO) {
            val buffer = ByteArray(BUFFER_SIZE)
            val progress = Progress(archive.length(), onProgress)
            FileInputStream(archive).use { fileStream ->
                val counting = CountingInputStream(fileStream)
                val buffered = BufferedInputStream(counting, BUFFER_SIZE)
                val source: InputStream = if (looksGzip(buffered)) GzipCompressorInputStream(buffered) else buffered
                TarArchiveInputStream(source).use { tar ->
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val entry = (tar.nextEntry ?: break) as TarArchiveEntry
                        if (!tar.canReadEntryData(entry)) continue
                        val target = resolveSafe(destDir, entry.name)
                        // Links and special files are never materialised: a classic traversal vector.
                        if (entry.isSymbolicLink || entry.isLink) continue
                        if (entry.isDirectory) {
                            target.mkdirs()
                            continue
                        }
                        if (!entry.isFile) continue
                        target.parentFile?.mkdirs()
                        FileOutputStream(target).use { output ->
                            while (true) {
                                val read = tar.read(buffer)
                                if (read < 0) break
                                output.write(buffer, 0, read)
                                progress.set(counting.count, entry.name)
                                currentCoroutineContext().ensureActive()
                            }
                        }
                        runCatching { target.setLastModified(entry.lastModifiedDate.time) }
                    }
                }
            }
            destDir
        }

    /**
     * `.tar.gz` / `.tgz` are extracted into [targetDir]; a plain `.gz` is decompressed to a
     * single file (name without `.gz`) inside [targetDir]. Returns the created file or folder.
     */
    suspend fun gunzip(archive: File, targetDir: File, onProgress: ArchiveProgressCallback): File {
        val lower = archive.name.lowercase()
        if (lower.endsWith(".tar.gz") || lower.endsWith(".tgz")) {
            return untar(archive, targetDir, onProgress)
        }
        if (!lower.endsWith(".gz")) throw IOException("${archive.name} is not a .gz file")
        return withContext(Dispatchers.IO) {
            val outputName = archive.name.dropLast(3).ifBlank { archive.name + ".out" }
            val output = uniqueChild(targetDir, outputName)
            val buffer = ByteArray(BUFFER_SIZE)
            val progress = Progress(archive.length(), onProgress)
            try {
                FileInputStream(archive).use { fileStream ->
                    val counting = CountingInputStream(fileStream)
                    GzipCompressorInputStream(BufferedInputStream(counting, BUFFER_SIZE)).use { gz ->
                        FileOutputStream(output).use { out ->
                            while (true) {
                                val read = gz.read(buffer)
                                if (read < 0) break
                                out.write(buffer, 0, read)
                                progress.set(counting.count, output.name)
                                currentCoroutineContext().ensureActive()
                            }
                        }
                    }
                }
            } catch (t: Throwable) {
                output.delete()
                throw t
            }
            output
        }
    }

    // ----------------------------------------------------------------- helpers

    /**
     * Zip Slip guard: resolves [entryName] under [destDir] and rejects anything whose
     * canonical path escapes it (../, absolute paths, symlink tricks).
     */
    fun resolveSafe(destDir: File, entryName: String): File {
        val root = destDir.canonicalFile
        val target = File(root, entryName).canonicalFile
        val inside = target.path == root.path || target.path.startsWith(root.path + File.separator)
        if (!inside) throw SecurityException("Blocked unsafe archive entry: $entryName")
        return target
    }

    private fun looksGzip(stream: BufferedInputStream): Boolean {
        stream.mark(2)
        val first = stream.read()
        val second = stream.read()
        stream.reset()
        return first == 0x1f && second == 0x8b
    }

    private fun treeSize(root: File, excluded: Set<String>): Long {
        if (isSymlink(root) || root.absolutePath in excluded) return 0L
        if (root.isFile) return root.length()
        return root.listFiles()?.sumOf { treeSize(it, excluded) } ?: 0L
    }

    private suspend fun pump(input: InputStream, output: OutputStream, progress: Progress, item: String, buffer: ByteArray) {
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            output.write(buffer, 0, read)
            progress.advance(read.toLong(), item)
            currentCoroutineContext().ensureActive()
        }
    }

    private suspend fun addToZip(
        zip: ZipOutputStream,
        file: File,
        entryName: String,
        excluded: Set<String>,
        progress: Progress,
        buffer: ByteArray
    ) {
        currentCoroutineContext().ensureActive()
        if (isSymlink(file) || file.absolutePath in excluded || !file.canRead()) return
        if (file.isDirectory) {
            zip.putNextEntry(ZipEntry("$entryName/").apply { time = file.lastModified() })
            zip.closeEntry()
            file.listFiles()?.sortedBy { it.name }?.forEach {
                addToZip(zip, it, "$entryName/${it.name}", excluded, progress, buffer)
            }
        } else {
            zip.putNextEntry(ZipEntry(entryName).apply { time = file.lastModified() })
            FileInputStream(file).use { pump(it, zip, progress, entryName, buffer) }
            zip.closeEntry()
        }
    }

    private suspend fun addToTar(
        tar: TarArchiveOutputStream,
        file: File,
        entryName: String,
        excluded: Set<String>,
        progress: Progress,
        buffer: ByteArray
    ) {
        currentCoroutineContext().ensureActive()
        if (isSymlink(file) || file.absolutePath in excluded || !file.canRead()) return
        val entry = TarArchiveEntry(file, entryName)
        if (file.isDirectory) {
            tar.putArchiveEntry(entry)
            tar.closeArchiveEntry()
            file.listFiles()?.sortedBy { it.name }?.forEach {
                addToTar(tar, it, "$entryName/${it.name}", excluded, progress, buffer)
            }
        } else {
            tar.putArchiveEntry(entry)
            FileInputStream(file).use { pump(it, tar, progress, entryName, buffer) }
            tar.closeArchiveEntry()
        }
    }
}
