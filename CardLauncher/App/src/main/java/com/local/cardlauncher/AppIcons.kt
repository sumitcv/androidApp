package com.local.cardlauncher

import android.content.Context
import android.content.Intent
import android.content.pm.LauncherApps
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.os.Handler
import android.os.Looper
import android.util.LruCache
import android.view.View
import java.io.File
import java.io.IOException
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit

/**
 * The icons the apps came with. Each is read off the main thread when it is first drawn, and kept small.
 * The least used ones are dropped once the cache is full.
 * Reading an icon opens that app's whole file, which costs a lot of memory, so a small copy is saved the first
 * time and only the copy is read from then on.
 */
object AppIcons {
    private const val MAX_BYTES = 4 * 1024 * 1024
    private val cache = object : LruCache<String, Bitmap>(MAX_BYTES) {
        override fun sizeOf(key: String, value: Bitmap) = value.allocationByteCount
    }
    // Everything below is used on the main thread only.
    private val waiting = HashMap<String, MutableList<View>>()
    private val failed = HashSet<String>()
    private val main = Handler(Looper.getMainLooper())
    private val worker = ThreadPoolExecutor(2, 2, 5, TimeUnit.SECONDS, LinkedBlockingQueue()).apply { allowCoreThreadTimeOut(true) }

    fun hasFailed(app: App) = app.key in failed

    /** Null while the icon is being read; [view] is drawn again when it is ready. */
    fun get(app: App, view: View, side: Int): Bitmap? {
        cache.get(app.key)?.let { return it }
        if (hasFailed(app)) return null
        waiting[app.key]?.let { views -> if (view !in views) views += view; return null }
        waiting[app.key] = mutableListOf(view)
        val context = view.context.applicationContext
        worker.execute {
            val icon = try { read(context, app, side) } catch (error: Exception) { null } catch (error: OutOfMemoryError) { null }
            main.post {
                if (icon != null) cache.put(app.key, icon) else failed += app.key
                waiting.remove(app.key)?.forEach(View::invalidate)
            }
        }
        return null
    }

    private fun folder(context: Context) = File(context.cacheDir, "Icons")

    private fun read(context: Context, app: App, side: Int): Bitmap? {
        val start = app.packageId + "-" + app.key.hashCode().toString(16) + "-"
        val saved = File(folder(context), start + app.stamp.toString(16) + "-" + side)
        if (saved.exists()) BitmapFactory.decodeFile(saved.path)?.let { return it }
        val icon = readFromApp(context, app, side) ?: return null
        try {
            folder(context).mkdirs()
            folder(context).listFiles { file -> file.name.startsWith(start) }?.forEach(File::delete)
            saved.outputStream().use { icon.compress(Bitmap.CompressFormat.WEBP_LOSSLESS, 50, it) }
        } catch (error: IOException) { saved.delete() }
        // The opened apps are only let go by a clean-up, so ask for one when the last of a batch is done.
        main.removeCallbacks(cleanUp)
        main.postDelayed(cleanUp, 1500)
        return icon
    }
    private val cleanUp = Runnable { worker.execute { Runtime.getRuntime().gc() } }

    /** The user picked original icons again: read them afresh, for example after a new icon style on the phone. */
    fun renew(context: Context) { folder(context).deleteRecursively(); cache.evictAll(); failed.clear() }

    private fun readFromApp(context: Context, app: App, side: Int): Bitmap? {
        val info = context.getSystemService(LauncherApps::class.java).resolveActivity(Intent().setComponent(app.component), app.user) ?: return null
        val icon = info.getIcon(0) ?: return null
        val bitmap = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
        icon.setBounds(0, 0, side, side)
        icon.draw(Canvas(bitmap))
        return bitmap
    }

    /** An app was installed or updated: its icon may be new. */
    fun forget(packageId: String) {
        cache.snapshot().keys.filter { it.startsWith("$packageId/") }.forEach(cache::remove)
        failed.removeAll { it.startsWith("$packageId/") }
    }
}
