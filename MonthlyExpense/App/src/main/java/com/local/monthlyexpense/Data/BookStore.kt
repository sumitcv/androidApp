package com.local.monthlyexpense.Data

import android.util.AtomicFile
import android.util.Log
import com.local.monthlyexpense.Domain.Book
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONException
import java.io.File
import java.io.IOException
import java.util.concurrent.Executors
import java.util.concurrent.Future

/** Holds the book in memory and writes every change to one file. Each write either finishes or leaves the old file whole. */
class BookStore(private val folder: File) {
    private val file = AtomicFile(File(folder, "Book.json"))
    private val writer = Executors.newSingleThreadExecutor()
    private val state = MutableStateFlow(load())
    val book: StateFlow<Book> = state.asStateFlow()

    /** Returns whether the change reached the disk, once it has been written. */
    @Synchronized
    fun update(change: (Book) -> Book): Future<Boolean> {
        val next = change(state.value)
        if (next == state.value) return writer.submit<Boolean> { true }
        state.value = next
        return writer.submit<Boolean> { write(next) }
    }

    private fun write(book: Book): Boolean = try {
        val stream = file.startWrite()
        try {
            stream.write(BookCodec.encode(book).toByteArray())
            file.finishWrite(stream)
            true
        } catch (error: IOException) {
            file.failWrite(stream)
            throw error
        }
    } catch (error: IOException) {
        Log.e(TAG, "Could not save", error)
        false
    }

    private fun load(): Book {
        if (!file.baseFile.exists() && !File(folder, "Book.json.bak").exists()) return Book()
        return try {
            BookCodec.decode(String(file.readFully()))
        } catch (error: IOException) {
            keepDamaged(error)
        } catch (error: JSONException) {
            keepDamaged(error)
        }
    }

    /** Never overwrite a file that could not be read: set it aside and start empty. */
    private fun keepDamaged(error: Exception): Book {
        Log.e(TAG, "Could not read saved data", error)
        file.baseFile.renameTo(File(folder, "Damaged-${System.currentTimeMillis()}.json"))
        return Book()
    }

    private companion object { const val TAG = "BookStore" }
}
