package com.novafile.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.pdf.PdfRenderer
import android.media.ExifInterface
import android.media.MediaMetadataRetriever
import android.media.ThumbnailUtils
import android.net.Uri
import android.os.Build
import android.os.ParcelFileDescriptor
import android.util.LruCache
import android.util.Size
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.InputStream

val LocalThumbnailLoader = compositionLocalOf<ThumbnailLoader?> { null }
val LocalShowThumbnails = compositionLocalOf { true }

fun isThumbnailable(category: FileCategory): Boolean =
    category == FileCategory.IMAGE || category == FileCategory.VIDEO || category == FileCategory.PDF

/**
 * Decodes small previews for images, video frames and the first page of PDFs, for plain files
 * and SAF documents alike. Results live in a memory-bounded LRU cache; decoding is capped to
 * three concurrent jobs so fast scrolling stays smooth.
 */
class ThumbnailLoader(context: Context) {

    private val appContext = context.applicationContext
    private val resolver = appContext.contentResolver
    private val gate = Semaphore(3)
    private val cache = object : LruCache<String, Bitmap>(
        maxOf(8 * 1024, (Runtime.getRuntime().maxMemory() / 1024 / 8).toInt())
    ) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount / 1024
    }

    private fun keyOf(entry: FileEntry, px: Int) = "${entry.path}|${entry.lastModified}|${entry.sizeBytes}|$px"

    fun peek(entry: FileEntry, px: Int): Bitmap? = cache.get(keyOf(entry, px))

    suspend fun load(entry: FileEntry, px: Int): Bitmap? = withContext(Dispatchers.IO) {
        val key = keyOf(entry, px)
        cache.get(key)?.let { return@withContext it }
        gate.withPermit {
            ensureActive()
            val bitmap = runCatching {
                when (entry.category) {
                    FileCategory.IMAGE -> decodeImage(entry, px)
                    FileCategory.VIDEO -> decodeVideo(entry, px)
                    FileCategory.PDF -> decodePdf(entry, px)
                    else -> null
                }
            }.getOrNull()
            if (bitmap != null) cache.put(key, bitmap)
            bitmap
        }
    }

    private fun openStream(path: String): InputStream? =
        if (StoragePaths.isSaf(path)) resolver.openInputStream(Uri.parse(path)) else FileInputStream(path)

    private fun decodeImage(entry: FileEntry, target: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        openStream(entry.path)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= target && bounds.outHeight / (sample * 2) >= target) sample *= 2
        val options = BitmapFactory.Options().apply { inSampleSize = sample }
        val decoded = openStream(entry.path)?.use { BitmapFactory.decodeStream(it, null, options) } ?: return null
        val degrees = rotationOf(entry)
        if (degrees == 0) return decoded
        val matrix = Matrix().apply { postRotate(degrees.toFloat()) }
        return Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
    }

    private fun rotationOf(entry: FileEntry): Int = runCatching {
        val exif = if (StoragePaths.isSaf(entry.path)) {
            openStream(entry.path)!!.use { ExifInterface(it) }
        } else ExifInterface(entry.path)
        when (exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90
            ExifInterface.ORIENTATION_ROTATE_180 -> 180
            ExifInterface.ORIENTATION_ROTATE_270 -> 270
            else -> 0
        }
    }.getOrDefault(0)

    private fun decodeVideo(entry: FileEntry, target: Int): Bitmap? {
        if (!StoragePaths.isSaf(entry.path) && Build.VERSION.SDK_INT >= 29) {
            return ThumbnailUtils.createVideoThumbnail(File(entry.path), Size(target, target), null)
        }
        val retriever = MediaMetadataRetriever()
        try {
            if (StoragePaths.isSaf(entry.path)) retriever.setDataSource(appContext, Uri.parse(entry.path))
            else retriever.setDataSource(entry.path)
            val frame = retriever.frameAtTime ?: return null
            val scale = target.toFloat() / maxOf(frame.width, frame.height)
            return if (scale >= 1f) frame
            else Bitmap.createScaledBitmap(frame, (frame.width * scale).toInt().coerceAtLeast(1), (frame.height * scale).toInt().coerceAtLeast(1), true)
        } finally {
            retriever.release()
        }
    }

    private fun decodePdf(entry: FileEntry, target: Int): Bitmap? {
        val descriptor: ParcelFileDescriptor? = if (StoragePaths.isSaf(entry.path)) {
            resolver.openFileDescriptor(Uri.parse(entry.path), "r")
        } else {
            ParcelFileDescriptor.open(File(entry.path), ParcelFileDescriptor.MODE_READ_ONLY)
        }
        if (descriptor == null) return null
        return PdfRenderer(descriptor).use { renderer ->
            if (renderer.pageCount == 0) {
                null
            } else {
                renderer.openPage(0).use { page ->
                    val scale = target.toFloat() / maxOf(page.width, page.height)
                    val width = (page.width * scale).toInt().coerceAtLeast(1)
                    val height = (page.height * scale).toInt().coerceAtLeast(1)
                    val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                    Canvas(bitmap).drawColor(android.graphics.Color.WHITE)
                    page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    bitmap
                }
            }
        }
    }
}

/**
 * Square-or-any-shape preview for [entry]. Layout comes from [modifier]; [sizeHintDp] only
 * decides how many pixels are decoded. Shows [fallback] until (or unless) a preview exists.
 */
@Composable
fun Thumbnail(
    entry: FileEntry,
    sizeHintDp: Float,
    modifier: Modifier,
    fallback: @Composable () -> Unit
) {
    val loader = LocalThumbnailLoader.current
    val density = LocalDensity.current
    val px = with(density) { sizeHintDp.dp.toPx() }.toInt().let { ((it + 31) / 32) * 32 }.coerceIn(64, 512)
    val bitmap by produceState<Bitmap?>(loader?.peek(entry, px), entry.path, entry.lastModified, px) {
        if (value == null && loader != null) value = loader.load(entry, px)
    }
    val ready = bitmap
    if (ready == null) {
        Box(modifier, contentAlignment = Alignment.Center) { fallback() }
    } else {
        Box(modifier.clip(RoundedCornerShape(6.dp)), contentAlignment = Alignment.Center) {
            Image(
                bitmap = ready.asImageBitmap(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            if (entry.category == FileCategory.VIDEO) {
                Icon(
                    Icons.Filled.PlayCircle,
                    contentDescription = null,
                    tint = Color.White.copy(alpha = 0.9f),
                    modifier = Modifier.align(Alignment.BottomEnd).padding(2.dp).size(18.dp)
                )
            }
        }
    }
}
