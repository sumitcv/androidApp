package com.local.cardashboard

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Handler
import android.os.Looper
import android.util.LruCache
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.LinkedBlockingDeque
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit

/** Map pictures from OpenStreetMap: at most 8 MB in memory, and kept on the device so a known road also works offline. */
class TileStore(context: Context) {
    private val folder = File(context.cacheDir, "Tiles").apply { mkdirs() }
    private val memory = object : LruCache<Long, Bitmap>(MEMORY_LIMIT) { override fun sizeOf(key: Long, value: Bitmap) = value.byteCount }
    private val waiting = HashSet<Long>()
    private val failed = HashMap<Long, Long>()
    private val main = Handler(Looper.getMainLooper())
    /* Newest request first: what is on the screen now matters more than what was passed. */
    private val queue = object : LinkedBlockingDeque<Runnable>() {
        override fun offer(item: Runnable) = offerFirst(item)
    }
    private val workers = ThreadPoolExecutor(2, 2, 20, TimeUnit.SECONDS, queue).apply { allowCoreThreadTimeOut(true) }
    var onArrived: (() -> Unit)? = null

    init { workers.execute(::prune) }

    /** Returns the picture when it is in memory, otherwise fetches it in the background. */
    fun get(zoom: Int, x: Int, y: Int): Bitmap? {
        val key = (zoom.toLong() shl 48) or (x.toLong() shl 24) or y.toLong()
        memory.get(key)?.let { return it }
        if (key in waiting || (failed[key] ?: 0) > System.currentTimeMillis()) return null
        waiting += key
        workers.execute {
            val picture = try { read(zoom, x, y) } catch (error: Exception) { null } catch (error: OutOfMemoryError) { null }
            main.post {
                waiting -= key
                if (picture != null) { memory.put(key, picture); failed -= key; onArrived?.invoke() } else failed[key] = System.currentTimeMillis() + RETRY_AFTER
            }
        }
        return null
    }
    fun peek(zoom: Int, x: Int, y: Int): Bitmap? = memory.get((zoom.toLong() shl 48) or (x.toLong() shl 24) or y.toLong())
    fun clearMemory() = memory.evictAll()

    private fun read(zoom: Int, x: Int, y: Int): Bitmap? {
        val file = File(folder, "${zoom}_${x}_$y.png")
        val isOld = System.currentTimeMillis() - file.lastModified() > KEEP_FRESH
        if (file.exists() && !isOld) decode(file)?.let { return it }
        try { download(URL("https://tile.openstreetmap.org/$zoom/$x/$y.png"), file) } catch (error: Exception) { if (!file.exists()) throw error }
        return decode(file)
    }
    /** RGB_565 needs half the memory of a normal picture and looks the same on a map. */
    private fun decode(file: File) = BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.RGB_565 })

    private fun download(url: URL, file: File) {
        val connection = url.openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = 8000; connection.readTimeout = 8000
            connection.setRequestProperty("User-Agent", "CarDashboardAndroid/1.0")
            if (connection.responseCode != 200) throw java.io.IOException("Map server answered ${connection.responseCode}")
            val part = File(folder, file.name + Thread.currentThread().id + ".part")
            connection.inputStream.use { input -> part.outputStream().use { input.copyTo(it) } }
            if (!part.renameTo(file)) part.delete()
        } finally { connection.disconnect() }
    }

    /** Oldest pictures go first once the folder grows past its limit. */
    private fun prune() {
        val files = folder.listFiles()?.sortedByDescending { it.lastModified() } ?: return
        var total = 0L
        files.forEach { file -> total += file.length(); if (total > DISK_LIMIT) file.delete() }
    }

    companion object {
        private const val MEMORY_LIMIT = 8 * 1024 * 1024
        private const val DISK_LIMIT = 60L * 1024 * 1024
        private const val KEEP_FRESH = 30L * 24 * 3_600_000
        private const val RETRY_AFTER = 20_000L
    }
}
