package com.local.nammametropulse.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import androidx.core.content.FileProvider
import androidx.exifinterface.media.ExifInterface
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

/**
 * Card photos live in the app's private storage (`files/cards`), where no other app can read them. Photos from the
 * camera or the gallery are scaled down and re-saved as JPEG, so four cards never take more than a few megabytes.
 */
class CardImageStore(context: Context) {

    private val appContext = context.applicationContext
    private val directory = File(appContext.filesDir, DIRECTORY).apply { mkdirs() }

    /** An empty file for the camera to write into. */
    fun newCameraFile(): File = File(directory, "capture_${System.currentTimeMillis()}.jpg")

    /** A content address the camera app may write to, through the app's FileProvider. */
    fun uriFor(file: File): Uri = FileProvider.getUriForFile(appContext, "${appContext.packageName}.fileprovider", file)

    /** Scales a finished camera photo down in place and returns its path, or null when no photo was taken. */
    suspend fun finishCameraFile(file: File): String? = withContext(Dispatchers.IO) {
        if (!file.exists() || file.length() == 0L) {
            file.delete()
            return@withContext null
        }
        val bitmap = decodeScaled(file, rotationOf(file)) ?: return@withContext null
        save(bitmap, file)
        file.absolutePath
    }

    /** Copies a picture picked from the gallery into private storage and returns its path. */
    suspend fun importFromUri(uri: Uri): String? = withContext(Dispatchers.IO) {
        val target = File(directory, "card_${System.currentTimeMillis()}.jpg")
        val temp = File(directory, "import_${System.currentTimeMillis()}.tmp")
        try {
            appContext.contentResolver.openInputStream(uri)?.use { input -> FileOutputStream(temp).use { input.copyTo(it) } }
                ?: return@withContext null
            val bitmap = decodeScaled(temp, rotationOf(temp)) ?: return@withContext null
            save(bitmap, target)
            target.absolutePath
        } catch (e: Exception) {
            null
        } finally {
            temp.delete()
        }
    }

    fun delete(path: String?) {
        if (path == null) return
        val file = File(path)
        // Only ever delete inside the card folder.
        if (file.parentFile?.canonicalPath == directory.canonicalPath) file.delete()
    }

    private fun save(bitmap: Bitmap, file: File) {
        FileOutputStream(file).use { bitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, it) }
    }

    private fun rotationOf(file: File): Int =
        try {
            when (ExifInterface(file.absolutePath).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                ExifInterface.ORIENTATION_ROTATE_90 -> 90
                ExifInterface.ORIENTATION_ROTATE_180 -> 180
                ExifInterface.ORIENTATION_ROTATE_270 -> 270
                else -> 0
            }
        } catch (e: Exception) {
            0
        }

    private fun decodeScaled(file: File, rotationDegrees: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= MAX_EDGE) sample *= 2
        val decoded = BitmapFactory.decodeFile(file.absolutePath, BitmapFactory.Options().apply { inSampleSize = sample }) ?: return null
        if (rotationDegrees == 0) return decoded
        val matrix = Matrix().apply { postRotate(rotationDegrees.toFloat()) }
        return Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
    }

    companion object {
        private const val DIRECTORY = "cards"
        private const val MAX_EDGE = 1280
        private const val JPEG_QUALITY = 85

        /** A small bitmap for showing a card photo on screen. */
        fun loadForDisplay(path: String, maxEdge: Int = 720): Bitmap? {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(path, bounds)
            if (bounds.outWidth <= 0) return null
            var sample = 1
            while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxEdge) sample *= 2
            return BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = sample })
        }
    }
}
